package pl.ballistics.app.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import pl.ballistics.app.CalcResult
import pl.ballistics.app.R
import pl.ballistics.app.TargetAnalysis
import pl.ballistics.app.TargetInputs
import pl.ballistics.app.data.Conditions
import pl.ballistics.app.toNumber
import pl.ballistics.core.OpeningClearance
import kotlin.math.abs
import kotlin.math.max
import kotlin.math.roundToInt

private fun Double.f(decimals: Int) = "%.${decimals}f".format(this)
private fun cmText(m: Double) = (m * 100).let { if (abs(it) < 10) it.f(1) else it.roundToInt().toString() }

/** Green for the stretch the aim line may cross the opening in. */
private val ZoneColor = Color(0xFF2E9D5B)

/**
 * Shooting through an opening: how far the frame's edges must stay from the hold point so the bullet, which close in
 * runs a sight height below the line of sight, gets through, and how far the rifle can swing inside it.
 */
@Composable
fun OpeningCard(
    result: CalcResult.Ok,
    conditions: Conditions,
    update: ((Conditions) -> Conditions) -> Unit,
    analysis: TargetAnalysis?,
    inputs: TargetInputs,
) {
    Collapsible(stringResource(R.string.section_opening)) {
        FieldRow { m ->
            NumberField(stringResource(R.string.label_opening_distance), conditions.openingDistanceM, "m", m, optional = true) { v ->
                update { it.copy(openingDistanceM = v) }
            }
            NumberField(stringResource(R.string.label_opening_margin), conditions.openingMarginCm, "cm", m) { v ->
                update { it.copy(openingMarginCm = v) }
            }
        }
        FieldRow { m ->
            NumberField(stringResource(R.string.label_opening_width), conditions.openingWidthCm, "cm", m, optional = true) { v ->
                update { it.copy(openingWidthCm = v) }
            }
            NumberField(stringResource(R.string.label_opening_height), conditions.openingHeightCm, "cm", m, optional = true) { v ->
                update { it.copy(openingHeightCm = v) }
            }
        }
        val distance = conditions.openingDistanceM.toNumber()?.takeIf { it > 0 } ?: return@Collapsible
        val target = analysis?.point ?: return@Collapsible
        if (distance >= target.rangeM) {
            Text(stringResource(R.string.opening_beyond_target), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
            return@Collapsible
        }
        val atOpening = analysis.opening?.takeIf { abs(it.rangeM - distance) < 1e-6 } ?: return@Collapsible
        val widthM = conditions.openingWidthCm.toNumber()?.takeIf { it > 0 }?.div(100)
        val heightM = conditions.openingHeightCm.toNumber()?.takeIf { it > 0 }?.div(100)
        val c = OpeningClearance.of(
            atOpening, target, result.setup.ammo.projectile.diameterM,
            (conditions.openingMarginCm.toNumber() ?: 1.0) / 100, widthM, heightM, inputs.groupRad,
        ) ?: return@Collapsible
        val unit = result.turretUnit
        // Edges are judged by eye against the reticle: one decimal is plenty.
        val digits = minOf(unit.decimals, 1)

        // Where the bullet goes past the frame, from the aim line, like the cm columns of the DOPE table.
        val up = c.bulletUpM
        val right = c.bulletRightM
        Text(
            buildString {
                append(stringResource(R.string.opening_bullet))
                append(" ")
                append(if (up < 0) "↓" else "↑")
                append(cmText(abs(up)))
                if (abs(right) >= 0.005) append("  ").append(if (right < 0) "←" else "→").append(cmText(abs(right)))
                append(" cm")
            },
            style = MaterialTheme.typography.titleMedium,
        )

        // The least gap from the hold point to each edge, in cm at the opening and as seen in the scope.
        Text(stringResource(R.string.opening_gaps), style = MaterialTheme.typography.bodySmall)
        // Without wind the two sides need the same and share a row.
        val sidesEqual = abs(c.leftM - c.rightM) < 0.0005
        listOfNotNull(
            R.string.opening_edge_bottom to (c.belowM to c.belowRad),
            R.string.opening_edge_top to (c.aboveM to c.aboveRad),
            if (sidesEqual) R.string.opening_edge_sides to (c.leftM to c.leftRad) else null,
            if (!sidesEqual) R.string.opening_edge_left to (c.leftM to c.leftRad) else null,
            if (!sidesEqual) R.string.opening_edge_right to (c.rightM to c.rightRad) else null,
        ).forEach { (label, gap) ->
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text(stringResource(label), Modifier.width(72.dp), style = MaterialTheme.typography.bodyLarge)
                if (gap.first <= 0) {
                    Text(stringResource(R.string.opening_edge_view), style = MaterialTheme.typography.bodyLarge)
                } else {
                    Text("≥ ${cmText(gap.first)} cm", Modifier.width(88.dp), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.Bold)
                    Text("${(gap.second / unit.radians).f(digits)} ${unit.label}", style = MaterialTheme.typography.titleMedium)
                }
            }
        }

        if (widthM != null && heightM != null) {
            OpeningPicture(widthM, heightM, c)
            val zone = c.zone
            if (zone == null) {
                Text(
                    stringResource(R.string.opening_too_small, cmText(c.leftM + c.rightM), cmText(c.belowM + c.aboveM)),
                    color = MaterialTheme.colorScheme.error,
                    style = MaterialTheme.typography.titleSmall,
                )
            } else {
                Text(
                    stringResource(
                        R.string.opening_swing,
                        Math.toDegrees(zone.horizontalRad).f(1),
                        Math.toDegrees(zone.verticalRad).f(1),
                    ),
                    style = MaterialTheme.typography.titleMedium,
                )
                // The same swing at the target: how much ground the rifle covers from this opening.
                Text(
                    stringResource(
                        R.string.opening_covers,
                        target.rangeM.roundToInt(),
                        coverText(zone.widthM / zone.distanceM * target.rangeM),
                        coverText(zone.heightM / zone.distanceM * target.rangeM),
                    ),
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        }
    }
}

private fun coverText(m: Double) = if (m < 10) m.f(1) else m.roundToInt().toString()

/**
 * The opening to scale, seen from the rifle: the frame, the green zone the aim line may cross it in, and the bullet
 * (to size) under a hold point at the zone's centre.
 */
@Composable
private fun OpeningPicture(widthM: Double, heightM: Double, c: OpeningClearance) {
    val frame = MaterialTheme.colorScheme.outline
    val wall = MaterialTheme.colorScheme.surfaceVariant
    val inside = MaterialTheme.colorScheme.surface
    val ink = MaterialTheme.colorScheme.onSurface
    val bullet = MaterialTheme.colorScheme.error
    val measurer = rememberTextMeasurer()
    val label = TextStyle(fontSize = 12.sp, color = ink)
    // Wide openings get a wide picture, tall ones stop at square so the card stays short.
    val ratio = (widthM / heightM).toFloat().coerceIn(1f, 3f)
    Canvas(Modifier.fillMaxWidth().aspectRatio(ratio)) {
        // The sizes are written on the wall, left of and under the frame.
        val wText = measurer.measure("${cmText(widthM)} cm", label)
        val hText = measurer.measure("${cmText(heightM)} cm", label)
        val pad = 10.dp.toPx()
        val side = hText.size.width + 2 * pad
        val under = wText.size.height + 2 * pad
        val scale = minOf((size.width - 2 * side) / widthM, (size.height - pad - under) / heightM).toFloat()
        val w = (widthM * scale).toFloat()
        val h = (heightM * scale).toFloat()
        val left = (size.width - w) / 2
        val top = pad + (size.height - pad - under - h) / 2
        drawRect(wall)
        drawRect(inside, Offset(left, top), Size(w, h))
        drawRect(frame, Offset(left, top), Size(w, h), style = Stroke(2.dp.toPx()))
        // Metres from the opening's centre (up and right +) to the canvas.
        fun x(m: Double) = left + w / 2 + (m * scale).toFloat()
        fun y(m: Double) = top + h / 2 - (m * scale).toFloat()
        drawText(wText, topLeft = Offset(left + (w - wText.size.width) / 2, top + h + pad))
        drawText(hText, topLeft = Offset(left - pad - hText.size.width, top + (h - hText.size.height) / 2))
        val z = c.zone ?: return@Canvas
        val zl = x(z.leftM)
        val zt = y(z.topM)
        val zw = x(z.rightM) - zl
        val zh = y(z.bottomM) - zt
        drawRect(ZoneColor.copy(alpha = 0.22f), Offset(zl, zt), Size(zw, zh))
        drawRect(ZoneColor, Offset(zl, zt), Size(zw, zh), style = Stroke(1.5.dp.toPx()))
        // A hold point in the middle of the zone and the bullet where it passes with that hold.
        val cx = (zl + zw / 2)
        val cy = (zt + zh / 2)
        val arm = 8.dp.toPx()
        drawLine(ink, Offset(cx - arm, cy), Offset(cx + arm, cy), 1.5.dp.toPx())
        drawLine(ink, Offset(cx, cy - arm), Offset(cx, cy + arm), 1.5.dp.toPx())
        val bx = cx + (c.bulletRightM * scale).toFloat()
        val by = cy - (c.bulletUpM * scale).toFloat()
        drawLine(ink.copy(alpha = 0.5f), Offset(cx, cy), Offset(bx, by), 1.dp.toPx())
        drawCircle(bullet, max(2.5.dp.toPx(), (c.clearRadiusM * scale).toFloat()), Offset(bx, by), style = Stroke(1.dp.toPx()))
        drawCircle(bullet, 2.5.dp.toPx(), Offset(bx, by))
    }
}
