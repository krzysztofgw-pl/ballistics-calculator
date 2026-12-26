package pl.ballistics.web

import pl.ballistics.core.*
import pl.ballistics.core.SharedData
import kotlinx.browser.document
import kotlinx.browser.localStorage
import kotlinx.browser.window
import org.w3c.fetch.RequestInit
import org.w3c.fetch.Response
import kotlin.js.Date
import kotlin.js.Promise
import kotlin.js.json

/**
 * Sign-in and sync with the Android app's Firebase project, without the Firebase SDK: Google sign-in by a plain
 * redirect (it works from the iPhone home screen, where pop-ups don't), Firebase Auth and Firestore over their REST
 * APIs. The data is the same Firestore document as on Android (users/{uid}: `data` = the synced part's JSON,
 * `modifiedAt`), so changes go both ways. The newer copy wins; the first copy after signing in on this device is
 * merged instead (rifles and loads from both sides kept), as on Android. Firestore has no live updates over REST, so
 * the cloud is read when the app opens or comes back to the screen, and every minute while it is on screen.
 */
object Cloud {
    /** The Firebase project's web app key (Firebase console → Project settings → Your apps → Web). Not a secret. */
    private const val API_KEY = "AIzaSyAbm4Tq3BJ_N3vmyrncQ4Djy9Y87GCDvqU"
    private const val PROJECT_ID = "ballistics-kgw"
    /** The OAuth "Web client (auto created by Google Service)" of the Firebase project, as Android uses. */
    private const val CLIENT_ID = "491153467072-v49fj00rg8do4kbh3udbhqqmknueeso8.apps.googleusercontent.com"

    private const val SESSION_KEY = "ballistics.session"
    private const val NONCE_KEY = "ballistics.signInNonce"
    private const val MERGED_KEY = "ballistics.mergedUid"
    private const val POLL_MS = 60_000
    private val REFUSED = listOf("INVALID_REFRESH_TOKEN", "TOKEN_EXPIRED", "USER_DISABLED", "USER_NOT_FOUND")

    sealed interface State {
        data object Unavailable : State
        data object SignedOut : State
        data class SignedIn(val email: String?, val error: String? = null) : State
    }

    private class Session(val uid: String, val email: String?, val refreshToken: String)

    var state: State = if (API_KEY.isEmpty()) State.Unavailable else State.SignedOut
        private set(value) {
            field = value
            onStateChange?.invoke()
        }

    /** Runs on every change of [state]: the open settings screen shows it (one at a time, so none pile up). */
    var onStateChange: (() -> Unit)? = null

    private var session: Session? = null
    private var idToken: String? = null
    private var idTokenExpires = 0.0
    private var pushTimer: Int? = null
    private var pulling = false
    /** The cloud holds a copy this version can't read: nothing is uploaded over it. */
    private var unreadable = false
    private var pushPending = false

    private val redirectUri: String get() = window.location.origin + window.location.pathname

    fun start() {
        if (API_KEY.isEmpty()) return
        session = loadSession()
        session?.let { state = State.SignedIn(it.email) }
        Store.onSharedChange = { schedulePush() }
        finishSignIn()
        pull()
        document.addEventListener("visibilitychange", { if (document.asDynamic().visibilityState == "visible") pull() })
        window.addEventListener("online", { if (pushPending) push() else pull() })
        window.setInterval({ if (document.asDynamic().visibilityState == "visible") pull() }, POLL_MS)
    }

    /** Leaves for Google's sign-in page; it comes back here with an ID token in the address (see [finishSignIn]). */
    fun signIn() {
        if (API_KEY.isEmpty()) return
        val nonce = randomToken()
        localStorage.setItem(NONCE_KEY, nonce)
        val params = listOf(
            "client_id" to CLIENT_ID,
            "redirect_uri" to redirectUri,
            "response_type" to "id_token",
            "scope" to "openid email",
            "nonce" to nonce,
            "state" to nonce,
            "prompt" to "select_account",
        ).joinToString("&") { (k, v) -> "$k=${encode(v)}" }
        window.location.href = "https://accounts.google.com/o/oauth2/v2/auth?$params"
    }

    fun signOut() {
        session = null
        idToken = null
        localStorage.removeItem(SESSION_KEY)
        localStorage.removeItem(MERGED_KEY)
        unreadable = false
        state = State.SignedOut
    }

    /** Back from Google: the ID token in the address's fragment becomes a Firebase sign-in. */
    private fun finishSignIn() {
        val hash = window.location.hash.removePrefix("#")
        if ("id_token=" !in hash && "error=" !in hash) return
        val params = hash.split("&").mapNotNull { p -> p.split("=", limit = 2).takeIf { it.size == 2 }?.let { decode(it[0]) to decode(it[1]) } }.toMap()
        // The address is cleaned at once, so the token is not kept in the history.
        window.history.replaceState(null, "", redirectUri)
        val expected = localStorage.getItem(NONCE_KEY)
        localStorage.removeItem(NONCE_KEY)
        val token = params["id_token"]
        if (token == null || expected == null || params["state"] != expected) {
            if (params["error"] != "access_denied") toast(S.syncSignInFailed)
            return
        }
        val body = json(
            "postBody" to "id_token=${encode(token)}&providerId=google.com",
            "requestUri" to redirectUri,
            "returnSecureToken" to true,
            "returnIdpCredential" to true,
        )
        post("https://identitytoolkit.googleapis.com/v1/accounts:signInWithIdp?key=$API_KEY", JSON.stringify(body), "application/json")
            .then { r -> r.json() }
            .then { j ->
                val o = j.asDynamic()
                val uid = o.localId as? String
                val refresh = o.refreshToken as? String
                if (uid == null || refresh == null) {
                    toast(S.syncSignInFailed)
                    return@then
                }
                idToken = o.idToken as String
                idTokenExpires = Date.now() + (o.expiresIn as String).toDouble() * 1000 - 60_000
                val s = Session(uid, o.email as? String, refresh)
                saveSession(s)
                session = s
                state = State.SignedIn(s.email)
                pull()
            }
            .catch { toast(S.syncSignInFailed) }
    }

    /** A Firebase ID token for the session, refreshed when it is about to run out. */
    private fun token(): Promise<String?> {
        val s = session ?: return Promise.resolve(null)
        idToken?.takeIf { Date.now() < idTokenExpires }?.let { return Promise.resolve(it) }
        return post(
            "https://securetoken.googleapis.com/v1/token?key=$API_KEY",
            "grant_type=refresh_token&refresh_token=${encode(s.refreshToken)}",
            "application/x-www-form-urlencoded",
        ).then { r -> r.json().then { j -> r to j } }.then { (r, j) ->
            val o = j.asDynamic()
            if (!r.ok) {
                // Only a refused refresh token (account deleted or disabled, access withdrawn) signs out here; any
                // other error (a bad key, a server fault) leaves the session for the next try.
                val message = o.error?.message as? String ?: ""
                if (REFUSED.any { message.startsWith(it) }) signOut()
                return@then null
            }
            idToken = o.id_token as String
            idTokenExpires = Date.now() + (o.expires_in as String).toDouble() * 1000 - 60_000
            (o.refresh_token as? String)?.takeIf { it != s.refreshToken }?.let { saveSession(Session(s.uid, s.email, it)) }
            idToken
        }
    }

    private val docUrl: String
        get() = "https://firestore.googleapis.com/v1/projects/$PROJECT_ID/databases/(default)/documents/users/${session?.uid}"

    /** Reads the cloud copy and takes, merges or answers it (see the class comment). */
    private fun pull() {
        val s = session ?: return
        if (pulling) return
        pulling = true
        token().then { t ->
            if (t == null) return@then Promise.resolve(Unit)
            window.fetch(docUrl, RequestInit(headers = json("Authorization" to "Bearer $t"))).then { r -> onDocument(s, r) }
        }.catch { /* Offline: the next pull tries again. */ }.then { pulling = false }
    }

    private fun onDocument(s: Session, r: Response): Promise<Unit> {
        if (r.status.toInt() == 404) {
            // No cloud copy yet: this device's goes up.
            markMerged(s)
            push()
            return Promise.resolve(Unit)
        }
        if (!r.ok) {
            state = State.SignedIn(s.email, S.syncFailed)
            return Promise.resolve(Unit)
        }
        return r.json().then { j ->
            val text = j.asDynamic().fields?.data?.stringValue as? String
            val raw = text?.let { Store.parseObject(it) }
            val remote = text?.let { Store.decode(it) }
            unreadable = text != null && (remote == null || raw == null)
            if (unreadable) {
                state = State.SignedIn(s.email, S.syncUnreadable)
                return@then
            }
            state = State.SignedIn(s.email)
            if (remote == null || raw == null) {
                markMerged(s)
                push()
                return@then
            }
            val local = Store.data
            if (localStorage.getItem(MERGED_KEY) != s.uid) {
                // The first copy after signing in here: both sides' rifles and loads are kept.
                val merged = local.mergedOrNull(remote, Date.now().toLong())
                val oldBase = Store.base
                markMerged(s)
                if (merged == null) {
                    Store.applyRemote(remote, raw)
                } else {
                    val base = SharedData.firstMergeBase(raw, oldBase, merged.weapons.map { it.id }.toSet(), merged.ammo.map { it.id }.toSet())
                    Store.applyRemote(merged, base, modifiedAt = Date.now().toLong())
                    push()
                }
                App.refresh()
                return@then
            }
            when {
                remote.modifiedAt > local.modifiedAt -> {
                    Store.applyRemote(remote, raw)
                    App.refresh()
                }
                remote.modifiedAt < local.modifiedAt -> push()
            }
        }
    }

    private fun markMerged(s: Session) = localStorage.setItem(MERGED_KEY, s.uid)

    /** Edits go up a moment after the last change, so typing a figure sends one upload, not one per key. */
    private fun schedulePush() {
        if (session == null) return
        pushTimer?.let { window.clearTimeout(it) }
        pushTimer = window.setTimeout({ push() }, 1500)
    }

    private fun push() {
        val s = session ?: return
        if (unreadable || localStorage.getItem(MERGED_KEY) != s.uid) return
        pushPending = true
        val data = Store.data
        val text = Store.encodeShared(data)
        val body = JSON.stringify(
            json(
                "fields" to json(
                    "data" to json("stringValue" to text),
                    "modifiedAt" to json("integerValue" to data.modifiedAt.toString()),
                ),
            ),
        )
        token().then { t ->
            if (t == null) return@then Promise.resolve(Unit)
            window.fetch(
                "$docUrl?updateMask.fieldPaths=data&updateMask.fieldPaths=modifiedAt",
                RequestInit(method = "PATCH", headers = json("Authorization" to "Bearer $t", "Content-Type" to "application/json"), body = body),
            ).then { r ->
                if (r.ok) {
                    pushPending = false
                    Store.uploaded(text)
                    if ((state as? State.SignedIn)?.error != null) state = State.SignedIn(s.email)
                } else {
                    state = State.SignedIn(s.email, S.syncFailed)
                }
            }
        }.catch { /* Offline: it goes up when the browser is online again. */ }
    }

    private fun post(url: String, body: String, type: String): Promise<Response> =
        window.fetch(url, RequestInit(method = "POST", headers = json("Content-Type" to type), body = body))

    private fun loadSession(): Session? = localStorage.getItem(SESSION_KEY)?.let { text ->
        runCatching {
            val o = JSON.parse<dynamic>(text)
            Session(o.uid as String, o.email as? String, o.refreshToken as String)
        }.getOrNull()
    }

    private fun saveSession(s: Session) =
        localStorage.setItem(SESSION_KEY, JSON.stringify(json("uid" to s.uid, "email" to s.email, "refreshToken" to s.refreshToken)))

    private fun randomToken(): String {
        val bytes = js("new Uint8Array(16)")
        window.asDynamic().crypto.getRandomValues(bytes)
        return (0 until 16).joinToString("") { (bytes[it] as Int).toString(16).padStart(2, '0') }
    }

    private fun encode(v: String): String = js("encodeURIComponent")(v) as String
    private fun decode(v: String): String = js("decodeURIComponent")(v.replace('+', ' ')) as String
}
