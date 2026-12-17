package pl.ballistics.app.ui

import androidx.annotation.StringRes
import androidx.compose.foundation.Canvas
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import pl.ballistics.app.R
import kotlin.math.abs
import kotlin.math.hypot
import kotlin.math.ln

/**
 * The ISSF rifle targets (ISSF General Technical Rules 6.3.4: 300 m, 50 m and 10 m rifle targets), in mm.
 * The rings are [stepMm] apart in radius, from the 10 ring of [tenMm] across out to the 1 ring.
 *
 * @param blackMm the aiming black's diameter.
 * @param innerTenMm the inner ten (X) used to break ties; null on the air rifle target, whose 10 is a dot.
 * @param blackFromRing the outermost ring printed on the black.
 */
enum class IssfTarget(
    @StringRes val label: Int,
    val distanceM: Double,
    val tenMm: Double,
    val stepMm: Double,
    val blackMm: Double,
    val innerTenMm: Double?,
    val blackFromRing: Int,
) {
    AIR_10M(R.string.issf_target_10m, 10.0, 0.5, 2.5, 30.5, null, 4),
    RIFLE_50M(R.string.issf_target_50m, 50.0, 10.4, 8.0, 112.4, 5.0, 4),
    RIFLE_300M(R.string.issf_target_300m, 300.0, 100.0, 50.0, 600.0, 50.0, 5),
    ;

    /** The outer diameter of ring [n] (1…10). */
    fun ringMm(n: Int): Double = tenMm + 2 * stepMm * (10 - n)

    /**
     * The ring a shot [offMm] from the centre scores with a bullet [bulletMm] across: a hole touching a ring's
     * outer line scores that ring (gauged by the hole's edge); 0 off the scoring rings.
     */
    fun score(offMm: Double, bulletMm: Double): Int =
        (10 downTo 1).firstOrNull { offMm - bulletMm / 2 <= ringMm(it) / 2 + 1e-9 } ?: 0

    /** An inner ten (X): the whole hole's edge touches the inner ten ring. */
    fun innerTen(offMm: Double, bulletMm: Double): Boolean =
        innerTenMm != null && offMm - bulletMm / 2 <= innerTenMm / 2 + 1e-9

    companion object {
        /** The target shot at about [distanceM]: 10, 50 or 300 m, whichever is nearest in ratio. */
        fun nearest(distanceM: Double): IssfTarget =
            entries.minBy { abs(ln(maxOf(distanceM, 1.0) / it.distanceM)) }
    }
}

/** Where the shot lands on the face, in mm from the centre: right and up positive. */
class FaceShot(val rightMm: Double, val upMm: Double) {
    val offMm: Double get() = hypot(rightMm, upMm)
}

/**
 * What the shooter sees through a diopter: the rear aperture's bright field, the front sight's dark tunnel, its ring
 * insert and, inside it, the aiming black of [target] on white paper; the scoring rings do not show at match distances.
 * [shot] is where the shot lands with the black centred in the ring and the diopter set as it is; the black is drawn
 * that far off centre in the same direction, which is where to hold it so the shot goes home. Centred, the clicks
 * are right. The lightest and strongest forecast wind ([gustsMm], sideways in mm, with labels) are orange outlines of
 * the black where it would be held for them.
 *
 * With [inPeep] the hold is shown the other way, as Krzysiek asked: the ring stays on the black and the front sight
 * (tunnel, ring and black together) sits off centre in the rear aperture by the same amount.
 */
@Composable
internal fun SightPictureView(
    target: IssfTarget,
    shot: FaceShot?,
    gustsMm: List<Pair<Double, String>>,
    flag: WindFlag?,
    glow: Float,
    glowColor: Color,
    inPeep: Boolean,
    modifier: Modifier,
) {
    val text = rememberTextMeasurer()
    val colors = scopeColors()
    Canvas(modifier) {
        val radius = size.minDimension / 2
        val view = Offset(size.width / 2, size.height / 2)
        // Sizes in mm on the target: the ring insert shows an even band of white round the black (the usual pick),
        // the tunnel round it is about as wide again.
        val blackR = target.blackMm / 2
        val apertureR = blackR * 1.25
        val tunnelR = apertureR * 1.9
        // The rear aperture shows a wide field round the front sight (Krzysiek): the tunnel is a small part of it.
        val peepR = tunnelR * 2.6
        val px = (radius * 0.90f) / peepR.toFloat()
        // The front sight's centre: in the middle, or held off centre in the rear aperture.
        val c = if (inPeep && shot != null) view + Offset((shot.rightMm * px).toFloat(), -(shot.upMm * px).toFloat()) else view
        fun at(rightMm: Double, upMm: Double) = Offset(c.x + (rightMm * px).toFloat(), c.y - (upMm * px).toFloat())
        fun inView(rightMm: Double, upMm: Double) = Offset(view.x + (rightMm * px).toFloat(), view.y - (upMm * px).toFloat())

        // The rear sight's square body, with the turrets standing on it (Krzysiek); the aperture is round inside it.
        val corner = CornerRadius(12.dp.toPx())
        val body = Path().apply { addRoundRect(androidx.compose.ui.geometry.RoundRect(Rect(Offset.Zero, size), corner)) }
        drawPath(body, colors.rim)
        val lens = Path().apply { addOval(Rect(view, radius * 0.97f)) }
        clipPath(lens) {
            // The rear aperture: a light field in its dark disc, always in the middle of the view.
            drawRect(colors.tunnel)
            drawCircle(
                androidx.compose.ui.graphics.Brush.radialGradient(listOf(colors.lensCenter, colors.lensEdge), center = view, radius = (peepR * px).toFloat()),
                (peepR * px).toFloat(), view,
            )
            if (inPeep) {
                // Where the front sight would sit for the lightest and strongest wind.
                shot?.let { s -> for ((x, _) in gustsMm) drawCircle(colors.gust, (tunnelR * px).toFloat(), inView(x, s.upMm), style = Stroke(2.dp.toPx())) }
            }
            drawCircle(colors.tunnel, (tunnelR * px).toFloat(), c)
            val aperture = (apertureR * px).toFloat()
            val window = Path().apply { addOval(Rect(c, aperture)) }
            clipPath(window) {
                drawRect(colors.paper)
                if (inPeep) drawCircle(colors.black, (blackR * px).toFloat(), c) else shot?.let { s ->
                    drawCircle(colors.black, (blackR * px).toFloat(), at(s.rightMm, s.upMm))
                    if (!inPeep) for ((x, _) in gustsMm) {
                        drawCircle(colors.gust, (blackR * px).toFloat(), at(x, s.upMm), style = Stroke(2.dp.toPx()))
                    }
                } ?: drawCircle(colors.black, (blackR * px).toFloat(), c)
            }
            // The ring insert's edge, a little lighter than the tunnel so it reads as a part of its own.
            drawCircle(colors.pole, aperture + 1.5.dp.toPx(), c, style = Stroke(3.dp.toPx()))
            // Wind labels under the window, under their outlines.
            val sorted = gustsMm.sortedBy { it.first }
            sorted.forEachIndexed { i, (x, label) ->
                val layout = text.measure(label, TextStyle(fontSize = 10.sp, color = colors.gust))
                val p = inView(x, 0.0)
                val y = if (inPeep) view.y + (peepR * px).toFloat() * 0.80f else c.y + aperture + 6.dp.toPx()
                val lx = when {
                    sorted.size < 2 -> p.x - layout.size.width / 2f
                    i == 0 -> minOf(p.x, view.x) - 2.dp.toPx() - layout.size.width
                    else -> maxOf(p.x, view.x) + 2.dp.toPx()
                }
                drawText(layout, topLeft = Offset(lx, y))
            }
        }
        flag?.let { clipPath(lens) { windFlag(it, view + Offset(-radius * 0.70f, -radius * 0.56f), text, colors) } }
        if (flag != null && glow > 0f) {
            drawRoundRect(
                glowColor.copy(alpha = glow),
                topLeft = Offset(view.x - radius * 0.84f, view.y - radius * 0.64f),
                size = Size(radius * 0.40f, radius * 0.50f),
                cornerRadius = CornerRadius(10.dp.toPx()),
                style = Stroke(2.5.dp.toPx()),
            )
        }
        drawCircle(colors.pole, radius * 0.97f, view, style = Stroke(1.5.dp.toPx()))
    }
}

/** Clicks it takes to move the impact one ring on [target] at its own distance, for a click of [clickRad]. */
fun clicksPerRing(target: IssfTarget, clickRad: Double): Double = target.stepMm / (clickRad * target.distanceM * 1000)

/** The ISSF faces to pick from, and what one click moves on the shown one and how many clicks make a ring. */
@Composable
internal fun DiopterFaceRow(face: IssfTarget, clickRad: Double, onPick: (IssfTarget) -> Unit) {
    androidx.compose.foundation.layout.Column(verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(4.dp)) {
        androidx.compose.foundation.layout.Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
            androidx.compose.material3.Text(
                androidx.compose.ui.res.stringResource(R.string.label_issf_target),
                Modifier.weight(1f),
            )
            ConnectedOptions(IssfTarget.entries, face, { androidx.compose.ui.res.stringResource(it.label) }) { onPick(it) }
        }
        val mm = clickRad * face.distanceM * 1000
        androidx.compose.material3.Text(
            androidx.compose.ui.res.stringResource(
                R.string.diopter_click_ring, one(mm, 2), face.distanceM.toInt(), one(clicksPerRing(face, clickRad), 1),
            ),
            style = androidx.compose.material3.MaterialTheme.typography.bodyMedium,
        )
    }
}

/** The shot's score and how far it is off the centre, in rings, each way. */
@Composable
internal fun DiopterShotText(face: IssfTarget, shot: FaceShot, bulletMm: Double) {
    val score = face.score(shot.offMm, bulletMm)
    val up = shot.upMm / face.stepMm
    val right = shot.rightMm / face.stepMm
    val parts = listOfNotNull(
        if (abs(up) >= 0.05) androidx.compose.ui.res.stringResource(if (up > 0) R.string.rings_high else R.string.rings_low, one(abs(up), 1)) else null,
        if (abs(right) >= 0.05) androidx.compose.ui.res.stringResource(if (right > 0) R.string.rings_right else R.string.rings_left, one(abs(right), 1)) else null,
    )
    val scoreText = if (score == 10 && face.innerTen(shot.offMm, bulletMm)) "10 X" else "$score"
    androidx.compose.material3.Text(
        androidx.compose.ui.res.stringResource(
            R.string.diopter_shot, scoreText,
            parts.ifEmpty { listOf(androidx.compose.ui.res.stringResource(R.string.rings_centre)) }.joinToString(", "),
        ),
        style = androidx.compose.material3.MaterialTheme.typography.bodyMedium,
    )
}

private fun one(v: Double, decimals: Int) = "%.${decimals}f".format(v)
