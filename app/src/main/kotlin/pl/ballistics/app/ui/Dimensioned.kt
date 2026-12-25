package pl.ballistics.app.ui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import pl.ballistics.app.toNumber

/** Room left of and under a dimensioned drawing for its dimension lines. */
private val DimSide = 36.dp
private val DimUnder = 24.dp

/**
 * Where a [DimensionedDrawing]'s rectangle landed on the canvas, and how many pixels a metre is (0 without a size).
 * [x] and [y] take metres from its centre, up and right positive.
 */
class DrawnRect(val left: Float, val top: Float, val width: Float, val height: Float, val pxPerM: Float, val sized: Boolean) {
    fun x(m: Double) = left + width / 2 + (m * pxPerM).toFloat()
    fun y(m: Double) = top + height / 2 - (m * pxPerM).toFloat()
}

/**
 * A rectangle (an opening, a target) to scale, dimensioned like a technical drawing: extension lines from its corners,
 * dimension lines with end bars left of it (height) and under it (width), and both sizes in one row under the drawing,
 * the height right against its line's extension. A tap on a size types it in place. Without a size a dashed outline
 * waits for one. [figure] draws the rectangle and what is in it.
 */
@Composable
fun DimensionedDrawing(
    widthCm: String,
    heightCm: String,
    widthLabel: String,
    heightLabel: String,
    onWidth: (String) -> Unit,
    onHeight: (String) -> Unit,
    /** A circle: [widthCm] is its diameter, the height and its dimension line are left out. */
    round: Boolean = false,
    figure: DrawScope.(DrawnRect) -> Unit,
) {
    val widthM = widthCm.toNumber()?.takeIf { it > 0 }?.div(100)
    val heightM = if (round) widthM else heightCm.toNumber()?.takeIf { it > 0 }?.div(100)
    val sized = widthM != null && heightM != null
    val frame = MaterialTheme.colorScheme.outline
    val dim = MaterialTheme.colorScheme.primary
    // Wide rectangles get a wide picture, tall ones stop near square so the card stays short.
    val ratio = if (sized) (widthM!! / heightM!!).toFloat().coerceIn(0.8f, 2.5f) else 4f / 3
    // No gap between the drawing and the sizes, so the height's dimension line runs on unbroken.
    Column {
        BoxWithConstraints(Modifier.fillMaxWidth()) {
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
                if (sized) {
                    clipRect(areaL, 0f, size.width, areaH) { figure(DrawnRect(left, top, w, h, scale, true)) }
                } else {
                    val dashed = Stroke(2.dp.toPx(), pathEffect = PathEffect.dashPathEffect(floatArrayOf(8.dp.toPx(), 6.dp.toPx())))
                    if (round) drawOval(frame, Offset(left + (w - h) / 2, top), Size(h, h), style = dashed)
                    else drawRect(frame, Offset(left, top), Size(w, h), style = dashed)
                }

                // Extension lines from the corners, the dimension line between them, a bar at each end.
                val line = 1.dp.toPx()
                val bar = 5.dp.toPx()
                val gap = 3.dp.toPx()
                val dx = areaL / 2
                if (!round) {
                    drawLine(dim, Offset(left - gap, top), Offset(dx - bar, top), line)
                    drawLine(dim, Offset(left - gap, top + h), Offset(dx - bar, top + h), line)
                    drawLine(dim, Offset(dx, top), Offset(dx, top + h), line)
                    drawLine(dim, Offset(dx - bar, top), Offset(dx + bar, top), 2 * line)
                    drawLine(dim, Offset(dx - bar, top + h), Offset(dx + bar, top + h), 2 * line)
                }
                // A circle's diameter is measured across its widest part: extension lines from its sides.
                val (wl, wr) = if (round && !sized) (left + (w - h) / 2) to (left + (w + h) / 2) else left to (left + w)
                val dy = top + h + band + (size.height - top - h - band) / 2
                val from = if (round) top + h / 2 else top + h + gap
                drawLine(dim, Offset(wl, from), Offset(wl, dy + bar), line)
                drawLine(dim, Offset(wr, from), Offset(wr, dy + bar), line)
                drawLine(dim, Offset(wl, dy), Offset(wr, dy), line)
                drawLine(dim, Offset(wl, dy - bar), Offset(wl, dy + bar), 2 * line)
                drawLine(dim, Offset(wr, dy - bar), Offset(wr, dy + bar), 2 * line)
                // The height line runs on down to its size, which sits under the drawing beside the width.
                if (!round) drawLine(dim, Offset(dx, top + h), Offset(dx, size.height), line)
            }
        }
        Box(
            Modifier.fillMaxWidth().drawBehind {
                if (round) return@drawBehind
                val x = DimSide.toPx() / 2
                drawLine(dim, Offset(x, 0f), Offset(x, size.height), 1.dp.toPx())
            },
        ) {
            if (!round) Box(Modifier.align(Alignment.CenterStart).padding(start = DimSide / 2 + 3.dp)) {
                SizeTag(heightCm, heightLabel, onHeight)
            }
            Box(Modifier.fillMaxWidth().padding(start = DimSide), contentAlignment = Alignment.Center) {
                SizeTag(widthCm, widthLabel, onWidth, prefix = if (round) "Ø " else "")
            }
        }
    }
}

/**
 * One size on a drawing: "25 cm" in a tonal tag, or [label] while blank; a tap makes it a small field that starts
 * empty (typing replaces the value) and keeps the old value until a number is typed.
 */
@Composable
private fun SizeTag(value: String, label: String, onChange: (String) -> Unit, prefix: String = "") {
    var editing by remember { mutableStateOf(false) }
    var typed by remember { mutableStateOf("") }
    val shape = RoundedCornerShape(8.dp)
    val text = MaterialTheme.typography.titleSmall.copy(color = MaterialTheme.colorScheme.onSurface)
    if (!editing) {
        Text(
            if (value.isBlank()) label else "$prefix$value cm",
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
