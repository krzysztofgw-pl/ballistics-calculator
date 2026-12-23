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

        // Dimensioned like a technical drawing: dimension lines left of and under the opening, both sizes under it;
        // a tap on a size types it in place.
        // No gap between the drawing and the sizes, so the height's dimension line runs on unbroken.
        Column {
            OpeningPicture(widthM, heightM, c, Modifier.fillMaxWidth())
            val dimColor = MaterialTheme.colorScheme.primary
            Box(
                // The height's dimension line runs on down beside its size, which sits right against it.
                Modifier.fillMaxWidth().drawBehind {
                    val x = DimSide.toPx() / 2
                    drawLine(dimColor, Offset(x, 0f), Offset(x, size.height), 1.dp.toPx())
                },
            ) {
                Box(Modifier.align(Alignment.CenterStart).padding(start = DimSide / 2 + 3.dp)) {
                    SizeTag(conditions.openingHeightCm, stringResource(R.string.label_opening_height)) { v -> update { it.copy(openingHeightCm = v) } }
                }
                Box(Modifier.fillMaxWidth().padding(start = DimSide), contentAlignment = Alignment.Center) {
                    SizeTag(conditions.openingWidthCm, stringResource(R.string.label_opening_width)) { v -> update { it.copy(openingWidthCm = v) } }
                }
            }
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

/** Room left of and under the opening for its dimension lines. */
private val DimSide = 36.dp
private val DimUnder = 24.dp

/**
 * One size of the opening on the drawing: "25 cm" in a tonal tag, or [label] while blank; a tap makes it a small field
 * that starts empty (typing replaces the value) and keeps the old value until a number is typed.
 */
@Composable
private fun SizeTag(value: String, label: String, onChange: (String) -> Unit) {
    var editing by remember { mutableStateOf(false) }
    var typed by remember { mutableStateOf("") }
    val shape = RoundedCornerShape(8.dp)
    val text = MaterialTheme.typography.titleSmall.copy(color = MaterialTheme.colorScheme.onSurface)
    if (!editing) {
        Text(
            if (value.isBlank()) label else "$value cm",
            Modifier
                .clip(shape)
                .background(MaterialTheme.colorScheme.secondaryContainer)
                .clickable(onClickLabel = label) { typed = ""; editing = true }
                .padding(horizontal = 8.dp, vertical = 4.dp),
            style = text,
            color = MaterialTheme.colorScheme.onSecondaryContainer,
        )
        return
    }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    var focused by remember { mutableStateOf(false) }
    BasicTextField(
        value = typed,
        onValueChange = { v ->
            typed = v
            if (v.toNumber() != null || v.isBlank()) onChange(v.ifBlank { value })
        },
        textStyle = text,
        singleLine = true,
        cursorBrush = SolidColor(MaterialTheme.colorScheme.primary),
        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Decimal, imeAction = ImeAction.Done),
        keyboardActions = KeyboardActions(onDone = { editing = false }),
        modifier = Modifier
            .width(52.dp)
            .focusRequester(focus)
            .onFocusChanged { f -> if (f.isFocused) focused = true else if (focused) editing = false }
            .border(2.dp, MaterialTheme.colorScheme.primary, shape)
            .background(MaterialTheme.colorScheme.surface, shape)
            .padding(horizontal = 8.dp, vertical = 4.dp),
        decorationBox = { inner ->
            Box {
                if (typed.isEmpty()) Text(value, style = text, color = MaterialTheme.colorScheme.onSurfaceVariant)
                inner()
            }
        },
    )
}

/**
 * The opening to scale, seen from the rifle: the frame, the green zone the aim line may cross it in, and the bullet
 * (to size) under a hold point at the zone's centre, with dimension lines for its height and width. Without a size, a
 * dashed outline waits for one.
 */
@Composable
private fun OpeningPicture(widthM: Double?, heightM: Double?, c: OpeningClearance?, modifier: Modifier) {
    val frame = MaterialTheme.colorScheme.outline
    val wall = MaterialTheme.colorScheme.surfaceVariant
    val inside = MaterialTheme.colorScheme.surface
    val ink = MaterialTheme.colorScheme.onSurface
    val bullet = MaterialTheme.colorScheme.error
    val dim = MaterialTheme.colorScheme.primary
    val sized = widthM != null && heightM != null
    // Wide openings get a wide picture, tall ones stop near square so the card stays short.
    val ratio = if (sized) (widthM!! / heightM!!).toFloat().coerceIn(0.8f, 2.5f) else 4f / 3
    BoxWithConstraints(modifier) {
        val pictureH = (maxWidth - DimSide) / ratio
        Canvas(Modifier.fillMaxWidth().height(pictureH + DimUnder)) {
            val band = 10.dp.toPx()
            val areaL = DimSide.toPx()
            val areaW = size.width - areaL
            val areaH = size.height - DimUnder.toPx()
            val scale = if (sized) minOf((areaW - 2 * band) / widthM!!, (areaH - 2 * band) / heightM!!).toFloat() else 0f
            val w = if (sized) (widthM!! * scale).toFloat() else areaW - 2 * band
            val h = if (sized) (heightM!! * scale).toFloat() else areaH - 2 * band
            val left = areaL + (areaW - w) / 2
            val top = (areaH - h) / 2
            drawRect(wall, Offset(left - band, top - band), Size(w + 2 * band, h + 2 * band))
            if (sized) {
                drawRect(inside, Offset(left, top), Size(w, h))
                drawRect(frame, Offset(left, top), Size(w, h), style = Stroke(2.dp.toPx()))
            } else {
                drawRect(
                    frame, Offset(left, top), Size(w, h),
                    style = Stroke(2.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(8.dp.toPx(), 6.dp.toPx()))),
                )
            }

            // Dimension lines: extension lines from the frame's corners, the line between them, a bar at each end.
            val line = 1.dp.toPx()
            val bar = 5.dp.toPx()
            val gap = 3.dp.toPx()
            val dx = areaL / 2
            drawLine(dim, Offset(left - gap, top), Offset(dx - bar, top), line)
            drawLine(dim, Offset(left - gap, top + h), Offset(dx - bar, top + h), line)
            drawLine(dim, Offset(dx, top), Offset(dx, top + h), line)
            drawLine(dim, Offset(dx - bar, top), Offset(dx + bar, top), 2 * line)
            drawLine(dim, Offset(dx - bar, top + h), Offset(dx + bar, top + h), 2 * line)
            val dy = top + h + band + (size.height - top - h - band) / 2
            drawLine(dim, Offset(left, top + h + gap), Offset(left, dy + bar), line)
            drawLine(dim, Offset(left + w, top + h + gap), Offset(left + w, dy + bar), line)
            drawLine(dim, Offset(left, dy), Offset(left + w, dy), line)
            drawLine(dim, Offset(left, dy - bar), Offset(left, dy + bar), 2 * line)
            drawLine(dim, Offset(left + w, dy - bar), Offset(left + w, dy + bar), 2 * line)
            // The height line runs on down to its size, which sits under the drawing beside the width.
            drawLine(dim, Offset(dx, top + h), Offset(dx, size.height), line)

            if (!sized) return@Canvas
            // Metres from the opening's centre (up and right +) to the canvas.
            fun x(m: Double) = left + w / 2 + (m * scale).toFloat()
            fun y(m: Double) = top + h / 2 - (m * scale).toFloat()
            val z = c?.zone ?: return@Canvas
            val zl = x(z.leftM)
            val zt = y(z.topM)
            val zw = x(z.rightM) - zl
            val zh = y(z.bottomM) - zt
            drawRect(ZoneColor.copy(alpha = 0.22f), Offset(zl, zt), Size(zw, zh))
            drawRect(ZoneColor, Offset(zl, zt), Size(zw, zh), style = Stroke(1.5.dp.toPx()))
            // A hold point in the middle of the zone and the bullet where it passes with that hold.
            val cx = zl + zw / 2
            val cy = zt + zh / 2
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
}
