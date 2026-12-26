package pl.ballistics.app.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.width
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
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
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.ClipOp
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.sp
import pl.ballistics.app.reticle.Mark
import pl.ballistics.app.reticle.Reticle
import pl.ballistics.app.reticle.Weight
import kotlin.math.sign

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
    scope: OpeningScope? = null,
) {
    Collapsible(stringResource(R.string.section_opening)) {
        val diameterM = result.setup.ammo.projectile.diameterM
        FieldRow { m ->
            NumberField(stringResource(R.string.label_opening_distance), conditions.openingDistanceM, "m", m, optional = true) { v ->
                update { it.copy(openingDistanceM = v) }
            }
            // Until one is typed, the margin is the one that keeps the bullet clear of the frame's airflow
            // (see OpeningClearance), shown in the field and following the load.
            NumberField(
                stringResource(R.string.label_opening_margin),
                conditions.openingMarginCm.ifBlank { cmText(OpeningClearance.recommendedMarginM(diameterM)) }, "cm", m,
            ) { v -> update { it.copy(openingMarginCm = v) } }
        }
        val distance = conditions.openingDistanceM.toNumber()?.takeIf { it > 0 }
        val target = analysis?.point
        val widthM = conditions.openingWidthCm.toNumber()?.takeIf { it > 0 }?.div(100)
        val heightM = conditions.openingHeightCm.toNumber()?.takeIf { it > 0 }?.div(100)
        val atOpening = analysis?.opening?.takeIf { distance != null && abs(it.rangeM - distance) < 1e-6 }
        val c = if (atOpening != null && target != null) OpeningClearance.of(
            atOpening, target, diameterM,
            conditions.openingMarginCm.toNumber()?.div(100) ?: OpeningClearance.recommendedMarginM(diameterM),
            widthM, heightM, inputs.groupRad,
        ) else null

        // Dimensioned like a technical drawing; a tap on a size types it in place.
        val colors = OpeningColors(
            frame = MaterialTheme.colorScheme.outline,
            wall = MaterialTheme.colorScheme.surfaceVariant,
            inside = MaterialTheme.colorScheme.surface,
            ink = MaterialTheme.colorScheme.onSurface,
            bullet = MaterialTheme.colorScheme.error,
            dim = MaterialTheme.colorScheme.scrim.copy(alpha = 0.38f),
            reticleInk = if (scope?.reticle?.illuminated == true) scopeColors().lit else MaterialTheme.colorScheme.onSurface,
        )
        val measurer = rememberTextMeasurer()
        DimensionedDrawing(
            conditions.openingWidthCm, conditions.openingHeightCm,
            stringResource(R.string.label_opening_width), stringResource(R.string.label_opening_height),
            onWidth = { v -> update { it.copy(openingWidthCm = v) } },
            onHeight = { v -> update { it.copy(openingHeightCm = v) } },
        ) { r ->
            drawOpening(r, c, colors)
            if (c?.zone != null && scope != null) drawScopeView(r, c, scope, colors, measurer)
        }

        if (distance == null || target == null) return@Collapsible
        if (distance >= target.rangeM) {
            Text(stringResource(R.string.opening_beyond_target), color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodyMedium)
            return@Collapsible
        }
        if (c == null) return@Collapsible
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

private class OpeningColors(
    val frame: Color, val wall: Color, val inside: Color, val ink: Color, val bullet: Color,
    val dim: Color, val reticleInk: Color,
)

/**
 * The scope as it stands on the Target tab: its reticle, the angle one reticle unit stands for at the current
 * magnification ([radPerUnit]), the lens radius in reticle units ([field]) and the hold for the target distance
 * ([holdX], [holdY], reticle units, up and right positive), which the drawing puts on the hold point.
 */
class OpeningScope(val reticle: Reticle, val radPerUnit: Double, val field: Double, val holdX: Double, val holdY: Double)

/**
 * The scope's field of view laid over the opening at true scale (Krzysiek's pick B): the reticle's hold mark for the
 * target sits on the hold point, the lens shows the reticle, and what the lens does not reach is dimmed.
 */
private fun DrawScope.drawScopeView(r: DrawnRect, c: OpeningClearance, s: OpeningScope, k: OpeningColors, measurer: TextMeasurer) {
    val z = c.zone ?: return
    // One reticle unit at the opening, in px: the angle times the opening's distance.
    val px = (s.radPerUnit * z.distanceM * r.pxPerM).toFloat()
    if (px <= 0f || !px.isFinite()) return
    val hold = Offset(r.x((z.leftM + z.rightM) / 2), r.y((z.topM + z.bottomM) / 2))
    val centre = hold - Offset((s.holdX * px).toFloat(), -(s.holdY * px).toFloat())
    val radius = (s.field * px).toFloat()
    val lens = Path().apply { addOval(Rect(centre, radius)) }
    clipPath(lens, ClipOp.Difference) { drawRect(k.dim) }
    fun at(x: Double, y: Double) = Offset(centre.x + (x * px).toFloat(), centre.y - (y * px).toFloat())
    // Arms of the crosshair run on to the edge of the lens, as in the scope.
    val edge = maxOf(s.field, s.reticle.extent) * 1.5
    fun reach(v: Double) = if (!s.reticle.illuminated && abs(v) >= s.reticle.extent * 0.8) sign(v) * maxOf(abs(v), edge) else v
    clipPath(lens) {
        s.reticle.marks.forEach { m ->
            when (m) {
                is Mark.Line -> {
                    val l = when {
                        m.x1 == 0.0 && m.x2 == 0.0 -> m.copy(y1 = reach(m.y1), y2 = reach(m.y2))
                        m.y1 == 0.0 && m.y2 == 0.0 -> m.copy(x1 = reach(m.x1), x2 = reach(m.x2))
                        else -> m
                    }
                    drawLine(
                        k.reticleInk, at(l.x1, l.y1), at(l.x2, l.y2),
                        strokeWidth = if (m.width != null) maxOf((m.width * px).toFloat(), 1.dp.toPx()) else when (m.weight) {
                            Weight.FINE -> 1.dp.toPx()
                            Weight.MEDIUM -> 1.6.dp.toPx()
                            Weight.HEAVY -> 3.5.dp.toPx()
                        },
                        cap = if (m.width != null) StrokeCap.Round else StrokeCap.Butt,
                    )
                }
                is Mark.Dot -> drawCircle(k.reticleInk, maxOf((m.r * px).toFloat(), 1.dp.toPx()), at(m.x, m.y))
                is Mark.Ring -> drawCircle(k.reticleInk, (m.r * px).toFloat(), at(m.x, m.y), style = Stroke(maxOf((m.width * px).toFloat(), 1.dp.toPx())))
                is Mark.Label -> {
                    val layout = measurer.measure(m.text, TextStyle(fontSize = 9.sp, color = k.reticleInk))
                    drawText(layout, topLeft = at(m.x, m.y) - Offset(layout.size.width / 2f, layout.size.height / 2f))
                }
            }
        }
    }
    drawCircle(k.ink, radius, centre, style = Stroke(2.dp.toPx()))
}

/**
 * The opening seen from the rifle: the wall round it, the frame, the green zone the aim line may cross it in, and the
 * bullet (to size) under a hold point at the zone's centre.
 */
private fun DrawScope.drawOpening(r: DrawnRect, c: OpeningClearance?, k: OpeningColors) {
    val band = 10.dp.toPx()
    drawRect(k.wall, Offset(r.left - band, r.top - band), Size(r.width + 2 * band, r.height + 2 * band))
    drawRect(k.inside, Offset(r.left, r.top), Size(r.width, r.height))
    drawRect(k.frame, Offset(r.left, r.top), Size(r.width, r.height), style = Stroke(2.dp.toPx()))
    val z = c?.zone ?: return
    val zl = r.x(z.leftM)
    val zt = r.y(z.topM)
    val zw = r.x(z.rightM) - zl
    val zh = r.y(z.bottomM) - zt
    drawRect(ZoneColor.copy(alpha = 0.22f), Offset(zl, zt), Size(zw, zh))
    drawRect(ZoneColor, Offset(zl, zt), Size(zw, zh), style = Stroke(1.5.dp.toPx()))
    // A hold point in the middle of the zone and the bullet where it passes with that hold.
    val cx = zl + zw / 2
    val cy = zt + zh / 2
    val arm = 8.dp.toPx()
    drawLine(k.ink, Offset(cx - arm, cy), Offset(cx + arm, cy), 1.5.dp.toPx())
    drawLine(k.ink, Offset(cx, cy - arm), Offset(cx, cy + arm), 1.5.dp.toPx())
    val bx = cx + (c.bulletRightM * r.pxPerM).toFloat()
    val by = cy - (c.bulletUpM * r.pxPerM).toFloat()
    drawLine(k.ink.copy(alpha = 0.5f), Offset(cx, cy), Offset(bx, by), 1.dp.toPx())
    drawCircle(k.bullet, max(2.5.dp.toPx(), (c.clearRadiusM * r.pxPerM).toFloat()), Offset(bx, by), style = Stroke(1.dp.toPx()))
    drawCircle(k.bullet, 2.5.dp.toPx(), Offset(bx, by))
}
