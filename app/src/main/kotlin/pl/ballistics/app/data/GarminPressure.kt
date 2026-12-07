package pl.ballistics.app.data

import android.content.ActivityNotFoundException
import android.content.Context
import android.content.Intent
import android.net.Uri
import com.garmin.android.connectiq.ConnectIQ
import com.garmin.android.connectiq.IQApp
import com.garmin.android.connectiq.IQDevice
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.coroutines.resume

/**
 * Station pressure from a Garmin watch's barometer, through the Station Pressure Connect IQ app
 * (source in `garmin/`) and Garmin Connect on the phone.
 */
object GarminPressure {
    /** The public store app's id from `garmin/manifest.xml`. */
    private const val APP_ID = "8479255366624599996860607684e2eb"

    /**
     * The id of the earlier beta upload. A beta can't become a public app, so the public one has a new
     * id; watches that still carry the beta keep working. CI builds the beta package with this id.
     */
    private const val BETA_APP_ID = "d8c4bc4d63d94a6cb0071345dc138c56"

    /** An id as a dashed UUID, the form Garmin's samples use; messages are matched on either form. */
    private fun dashed(id: String) =
        "${id.substring(0, 8)}-${id.substring(8, 12)}-${id.substring(12, 16)}-${id.substring(16, 20)}-${id.substring(20)}"
    private const val CONNECT_PACKAGE = "com.garmin.android.apps.connectmobile"

    sealed interface Result {
        /** [headingDeg]: the watch compass, when asked for with the heading (0–359, from north). */
        data class Pressure(val hPa: Double, val watch: String, val headingDeg: Double? = null) : Result
        data object NoGarminConnect : Result
        data object NoWatch : Result
        /** Stealth mode keeps the app off the watch link. */
        data object Blocked : Result
        data object AppNotInstalled : Result
        /** Asked for the heading, the watch app keeps answering without one: a version from before the compass. */
        data object NoHeading : Result

        /** What Garmin Connect reported on the way, to tell where it stopped. */
        data class NoAnswer(val details: String) : Result
    }

    fun garminConnectInstalled(context: Context): Boolean =
        runCatching { context.packageManager.getPackageInfo(CONNECT_PACKAGE, 0) }.isSuccess

    /**
     * Opens Garmin Connect's page in the Play Store, or on the web when there is no Play Store app (GitHub
     * builds can be on such phones).
     */
    fun openGarminConnectInPlayStore(context: Context) {
        val market = Intent(Intent.ACTION_VIEW, Uri.parse("market://details?id=$CONNECT_PACKAGE"))
        val web = Intent(Intent.ACTION_VIEW, Uri.parse("https://play.google.com/store/apps/details?id=$CONNECT_PACKAGE"))
        for (intent in listOf(market, web)) {
            try {
                context.startActivity(intent.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
                return
            } catch (_: ActivityNotFoundException) {
            }
        }
    }

    /**
     * Opens Station Pressure in the Connect IQ store through Garmin Connect, so it can be installed on the
     * watch. Falls back to opening Garmin Connect itself. Returns false when neither could be opened.
     */
    suspend fun openWatchAppInStore(context: Context): Boolean {
        val app = context.applicationContext
        if (garminConnectInstalled(app)) {
            val ciq = ConnectIQ.getInstance(app, ConnectIQ.IQConnectType.WIRELESS)
            try {
                if (withTimeoutOrNull(10_000) { initialize(ciq, app) } == true &&
                    runCatching { ciq.openStore(APP_ID) }.getOrDefault(false)
                ) return true
            } finally {
                runCatching { ciq.shutdown(app) }
            }
        }
        val launch = app.packageManager.getLaunchIntentForPackage(CONNECT_PACKAGE) ?: return false
        return runCatching { app.startActivity(launch.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }.isSuccess
    }

    /**
     * Opens the watch app (the watch asks to confirm) and waits for its reading. [onPrompt] is called
     * when the watch shows that prompt, so the user can be told to accept it. The watch shows its reading
     * in [unit] ("hPa", "mmHg" or "inHg"), the app's pressure unit; the reading itself travels in Pa.
     */
    suspend fun read(
        context: Context,
        unit: String = "hPa",
        timeoutMs: Long = 45_000,
        heading: Boolean = false,
        onPrompt: () -> Unit = {},
    ): Result {
        if (Stealth.blocksWatch) return Result.Blocked
        if (!garminConnectInstalled(context)) return Result.NoGarminConnect
        val app = context.applicationContext
        val ciq = ConnectIQ.getInstance(app, ConnectIQ.IQConnectType.WIRELESS)
        if (withTimeoutOrNull(10_000) { initialize(ciq, app) } != true) return Result.NoGarminConnect
        val publicApp = IQApp(APP_ID)
        val betaApp = IQApp(BETA_APP_ID)
        val apps = listOf(APP_ID, BETA_APP_ID).flatMap { listOf(IQApp(it), IQApp(dashed(it))) }
        val devices = mutableListOf<IQDevice>()
        try {
            devices += runCatching { ciq.connectedDevices.orEmpty() }.getOrDefault(emptyList())
            if (devices.isEmpty()) return Result.NoWatch

            val answer = CompletableDeferred<Result.Pressure>()
            var notInstalled = 0
            var withoutHeading = 0
            val trace = linkedSetOf<String>()
            for (device in devices) {
                runCatching {
                    for (each in apps) ciq.registerForAppEvents(device, each) { d, _, message, status ->
                        if (status != ConnectIQ.IQMessageStatus.SUCCESS) {
                            trace += "received $status"
                            return@registerForAppEvents
                        }
                        if (pascals(message) == null) trace += "received $message"
                        val hdg = degrees(message)
                        // Asked for the heading, a reading without one (sent as the app starts) is not the answer.
                        if (!heading || hdg != null) {
                            pascals(message)?.let { answer.complete(Result.Pressure(it / 100.0, d.friendlyName.orEmpty(), hdg)) }
                        } else if (pascals(message) != null) {
                            // The new app sends once on start, then waits for START; the old one answers every request.
                            withoutHeading++
                        }
                    }
                    // The public app first; only when it is missing, the beta, so the watch asks once.
                    ciq.openApplication(device, publicApp) { _, _, status ->
                        trace += "open $status"
                        when (status) {
                            ConnectIQ.IQOpenApplicationStatus.PROMPT_SHOWN_ON_DEVICE -> onPrompt()
                            ConnectIQ.IQOpenApplicationStatus.APP_IS_NOT_INSTALLED -> runCatching {
                                ciq.openApplication(device, betaApp) { _, _, beta ->
                                    trace += "open beta $beta"
                                    when (beta) {
                                        ConnectIQ.IQOpenApplicationStatus.PROMPT_SHOWN_ON_DEVICE -> onPrompt()
                                        ConnectIQ.IQOpenApplicationStatus.APP_IS_NOT_INSTALLED -> notInstalled++
                                        else -> Unit
                                    }
                                }
                            }.onFailure { trace += it.javaClass.simpleName }
                            else -> Unit
                        }
                    }
                }.onFailure { trace += it.javaClass.simpleName }
            }
            // The app may still be starting when the first request arrives, and a request it misses is
            // lost, so ask again every few seconds until a reading comes.
            return withTimeoutOrNull(timeoutMs) {
                while (!answer.isCompleted) {
                    for (device in devices) {
                        runCatching {
                            for (each in apps) {
                                ciq.sendMessage(device, each, if (heading) mapOf("get" to 1, "unit" to unit, "heading" to 1) else mapOf("get" to 1, "unit" to unit)) { _, a, status ->
                                    trace += "request ${label(a?.applicationId)}$status"
                                }
                            }
                        }.onFailure { trace += it.javaClass.simpleName }
                    }
                    withTimeoutOrNull(3_000) { answer.await() }
                    if (heading && withoutHeading >= 3) return@withTimeoutOrNull null
                }
                answer.await()
            } ?: when {
                heading && withoutHeading >= 3 -> Result.NoHeading
                notInstalled == devices.size -> Result.AppNotInstalled
                else -> Result.NoAnswer(trace.joinToString())
            }
        } finally {
            for (device in devices) apps.forEach { runCatching { ciq.unregisterForApplicationEvents(device, it) } }
            runCatching { ciq.shutdown(app) }
        }
    }

    /** Which of the ids a send went to, for the diagnostic trace; the public hex id gets no label. */
    private fun label(id: String?): String = when (id) {
        dashed(APP_ID) -> "uuid "
        BETA_APP_ID -> "beta "
        dashed(BETA_APP_ID) -> "beta uuid "
        else -> ""
    }

    private suspend fun initialize(ciq: ConnectIQ, context: Context): Boolean =
        suspendCancellableCoroutine { cont ->
            ciq.initialize(context, false, object : ConnectIQ.ConnectIQListener {
                override fun onSdkReady() {
                    if (cont.isActive) cont.resume(true)
                }

                override fun onInitializeError(status: ConnectIQ.IQSdkErrorStatus?) {
                    if (cont.isActive) cont.resume(false)
                }

                override fun onSdkShutDown() = Unit
            })
        }

    /** The watch sends `{"pa": <float>}`; anything outside a plausible range is ignored. */
    private fun pascals(message: List<Any?>?): Double? =
        message.orEmpty().firstNotNullOfOrNull { (it as? Map<*, *>)?.get("pa") as? Number }
            ?.toDouble()
            ?.takeIf { it in 30_000.0..110_000.0 }

    /** The watch compass, `{"hdg": <0-359>}`, sent with the pressure when the heading was asked for. */
    private fun degrees(message: List<Any?>?): Double? =
        message.orEmpty().firstNotNullOfOrNull { (it as? Map<*, *>)?.get("hdg") as? Number }
            ?.toDouble()
            ?.takeIf { it >= 0 && it < 360 }
}
