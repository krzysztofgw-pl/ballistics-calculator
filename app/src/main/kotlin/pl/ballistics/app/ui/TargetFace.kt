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
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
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
 * A diopter's view: the ISSF target face, the front sight's ring around the black as the shooter centres it, and
 * where the shot goes with the diopter set as it is: aimed at the centre, the hole lands at [shot]. The lightest
 * and strongest forecast wind ([gustsMm], sideways in mm, with labels) are orange marks on the shot's row.
 */
@Composable
internal fun TargetFaceView(
    target: IssfTarget,
    shot: FaceShot?,
    bulletMm: Double,
    gustsMm: List<Pair<Double, String>>,
    flag: WindFlag?,
    glow: Float,
    glowColor: Color,
    modifier: Modifier,
) {
    val text = rememberTextMeasurer()
    val colors = scopeColors()
    Canvas(modifier) {
        val radius = size.minDimension / 2
        val c = Offset(size.width / 2, size.height / 2)
        // The whole face, to the 1 ring, fills the view with a little paper round it.
        val px = (radius * 0.94f) / (target.ringMm(1) / 2).toFloat()
        fun at(rightMm: Double, upMm: Double) = Offset(c.x + (rightMm * px).toFloat(), c.y - (upMm * px).toFloat())

        val lens = Path().apply { addOval(Rect(c, radius)) }
        clipPath(lens) {
            drawRect(colors.paper)
            drawCircle(colors.black, (target.blackMm / 2 * px).toFloat(), c)
            val line = 1.dp.toPx()
            for (n in 1..10) {
                val r = (target.ringMm(n) / 2 * px).toFloat()
                val onBlack = target.ringMm(n) < target.blackMm + 1e-6
                if (n == 10 && target.innerTenMm == null) {
                    // The air rifle's 10 is a white dot.
                    drawCircle(colors.onBlack, maxOf(r, 1.5.dp.toPx()), c)
                } else {
                    drawCircle(if (onBlack) colors.onBlack else colors.ink, r, c, style = Stroke(line))
                }
            }
            target.innerTenMm?.let { drawCircle(colors.onBlack, (it / 2 * px).toFloat(), c, style = Stroke(line * 0.8f)) }
            // Ring numbers 1–8 on the four axes, between the lines, as printed on ISSF targets.
            val figure = TextStyle(fontSize = 9.sp)
            for (n in 1..8) {
                val mid = (target.ringMm(n) + target.ringMm(n + 1)) / 4
                val ink = if (target.ringMm(n + 1) < target.blackMm + 1e-6 && n >= target.blackFromRing) colors.onBlack else colors.ink
                val layout = text.measure("$n", figure.copy(color = ink))
                if ((target.stepMm * px) < layout.size.height) continue
                for ((dx, dy) in listOf(1.0 to 0.0, -1.0 to 0.0, 0.0 to 1.0, 0.0 to -1.0)) {
                    val p = at(dx * mid, dy * mid)
                    drawText(layout, topLeft = p - Offset(layout.size.width / 2f, layout.size.height / 2f))
                }
            }

            // The front sight: a ring aperture that shows an even band of paper round the black (the usual
            // sight picture); the tunnel outside it is shaded, so the face beyond still shows.
            val aperture = (target.blackMm / 2 * px * 1.22f).toFloat()
            val tunnel = Path().apply {
                fillType = PathFillType.EvenOdd
                addOval(Rect(c, radius * 2))
                addOval(Rect(c, aperture))
            }
            drawPath(tunnel, colors.tunnel.copy(alpha = 0.28f))
            drawCircle(colors.tunnel, aperture, c, style = Stroke(3.dp.toPx()))

            // The wind marks, then the hole on top.
            shot?.let { s ->
                val orange = colors.gust
                val bar = 10.dp.toPx()
                val sorted = gustsMm.sortedBy { it.first }
                sorted.forEachIndexed { i, (x, label) ->
                    val p = at(x, s.upMm)
                    drawLine(orange, p - Offset(0f, bar), p + Offset(0f, bar), 3.dp.toPx())
                    val layout = text.measure(label, TextStyle(fontSize = 10.sp, color = orange))
                    val lx = when {
                        sorted.size < 2 -> p.x - layout.size.width / 2f
                        i == 0 -> p.x - 2.dp.toPx() - layout.size.width
                        else -> p.x + 2.dp.toPx()
                    }
                    drawText(layout, topLeft = Offset(lx, p.y + bar + 2.dp.toPx()))
                }
                // Off the view the hole stops at its edge, so its direction still shows.
                val rim = radius - 8.dp.toPx()
                var p = at(s.rightMm, s.upMm)
                val d = p - c
                if (d.getDistance() > rim) p = c + d / d.getDistance() * rim
                val hole = maxOf((bulletMm / 2 * px).toFloat(), 4.dp.toPx())
                drawCircle(Color.White, hole + 1.5.dp.toPx(), p)
                drawCircle(colors.hold, hole, p)
                drawCircle(colors.hold, hole + 6.dp.toPx(), p, style = Stroke(1.5.dp.toPx()))
                // Its score on a plate right above it (below near the top edge), clear of the wind marks on its row.
                val score = target.score(s.offMm, bulletMm)
                val label = if (score == 10 && target.innerTen(s.offMm, bulletMm)) "10 X" else "$score"
                val layout = text.measure(label, TextStyle(fontSize = 12.sp, fontWeight = FontWeight.Bold, color = colors.hold))
                val pad = 3.dp.toPx()
                val w = layout.size.width + 2 * pad
                val h = layout.size.height + 2 * pad
                val gap = maxOf(hole + 8.dp.toPx(), 12.dp.toPx())
                val x = (p.x - w / 2).coerceIn(c.x - rim, c.x + rim - w)
                val y = if (p.y - gap - h > c.y - rim) p.y - gap - h else p.y + gap + 14.dp.toPx()
                drawRoundRect(colors.plate, Offset(x, y), Size(w, h), CornerRadius(4.dp.toPx()))
                drawText(layout, topLeft = Offset(x + pad, y + pad))
            }
        }
        flag?.let { clipPath(lens) { windFlag(it, c + Offset(-radius * 0.70f, -radius * 0.56f), text, colors) } }
        if (flag != null && glow > 0f) {
            drawRoundRect(
                glowColor.copy(alpha = glow),
                topLeft = Offset(c.x - radius * 0.84f, c.y - radius * 0.64f),
                size = Size(radius * 0.40f, radius * 0.50f),
                cornerRadius = CornerRadius(10.dp.toPx()),
                style = Stroke(2.5.dp.toPx()),
            )
        }
        drawCircle(colors.rim, radius, c, style = Stroke(4.dp.toPx()))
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
