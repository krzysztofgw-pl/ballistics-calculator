package pl.ballistics.app.ui

import androidx.annotation.StringRes
import androidx.compose.foundation.Canvas
import androidx.compose.ui.draw.drawBehind
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.setValue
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
 * @param cardMm the side of the white target card (or the 300 m target frame).
 */
enum class IssfTarget(
    @StringRes val label: Int,
    val distanceM: Double,
    val tenMm: Double,
    val stepMm: Double,
    val blackMm: Double,
    val innerTenMm: Double?,
    val blackFromRing: Int,
    val cardMm: Double,
) {
    AIR_10M(R.string.issf_target_10m, 10.0, 0.5, 2.5, 30.5, null, 4, 80.0),
    RIFLE_50M(R.string.issf_target_50m, 50.0, 10.4, 8.0, 112.4, 5.0, 4, 250.0),
    RIFLE_300M(R.string.issf_target_300m, 300.0, 100.0, 50.0, 600.0, 50.0, 5, 1300.0),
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
 * What the shooter sees through a diopter, to true angular scale from [geometry] (Krzysiek): the rear aperture's
 * bright, soft-edged field, the front tunnel, its ring insert and, through it, the aiming black of [target] at
 * [distanceM]; the scoring rings do not show at match distances.
 * [shot] is where the shot lands with the black centred in the ring and the diopter set as it is (mm on the target).
 * The black is drawn that far off centre in the ring, which is where to hold it so the shot goes home; with [inPeep]
 * the ring stays on the black and the whole front sight sits that far off centre in the rear aperture instead.
 */
@Composable
internal fun SightPictureView(
    target: IssfTarget,
    geometry: pl.ballistics.app.data.DiopterGeometry,
    distanceM: Double,
    shot: FaceShot?,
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
        val g = geometry
        val lensR = radius * 0.97f
        // Angles to pixels: the rear aperture's field just fills the round window.
        // The rear aperture's field takes the middle of the body with a wide margin of it round, as on the rifle
        // (Krzysiek); its edge fades out, as an aperture right in front of the eye does.
        val px = (radius * 0.78f / g.fieldEdgeRad).toFloat()
        val mmRad = 1.0 / (maxOf(distanceM, 1.0) * 1000)
        val blackR = (target.blackMm / 2 * mmRad * px).toFloat()
        fun off(rightMm: Double, upMm: Double) = Offset((rightMm * mmRad * px).toFloat(), -(upMm * mmRad * px).toFloat())
        val c = if (inPeep && shot != null) view + off(shot.rightMm, shot.upMm) else view

        // The rear sight's square body, with the turrets standing on it (Krzysiek); the aperture is round inside it.
        // Its outer edge is sharp, to sit cleanly against the turrets (Krzysiek); only the round window is soft.
        val blur = 6.dp.toPx()
        drawRoundRect(colors.rim, Offset.Zero, size, CornerRadius(12.dp.toPx()))
        val lens = Path().apply { addOval(Rect(view, lensR)) }
        clipPath(lens) {
            drawRect(colors.tunnel)
            // The field: clear almost to its edge, with only a thin smoky rim (Krzysiek: less smoke there).
            val edge = (g.fieldEdgeRad * px).toFloat()
            drawCircle(
                androidx.compose.ui.graphics.Brush.radialGradient(
                    0f to colors.lensCenter, 0.85f to colors.lensCenter, 0.95f to colors.lensEdge, 1f to colors.tunnel,
                    center = view, radius = edge,
                ),
                edge, view,
            )
            val wall = (g.tunnelWallRad * px).toFloat()
            val bore = (g.tunnelBoreRad * px).toFloat()
            // The tunnel, and through its bore the target: paper, the black, then the ring insert over them.
            drawCircle(colors.tunnel, wall, c)
            // A black outline round the tunnel (Krzysiek).
            val line = 1.5.dp.toPx()
            drawCircle(colors.black, wall - line / 2, c, style = Stroke(line))
            val window = Path().apply { addOval(Rect(c, bore)) }
            clipPath(window) {
                // A clear tunnel (no tinted insert, Krzysiek): the field's light, the screen, the white card, the black on it.
                drawRect(colors.lensCenter)
                val blackAt = if (inPeep || shot == null) c else c + off(shot.rightMm, shot.upMm)
                val card = (target.cardMm * mmRad * px).toFloat()
                // The grey screen behind the card, about 1.6 times its side (as on Krzysiek's picture of a match range).
                val screen = card * SCREEN_TO_CARD
                drawRect(colors.screen, blackAt - Offset(screen / 2, screen / 2), Size(screen, screen))
                drawRect(colors.paper, blackAt - Offset(card / 2, card / 2), Size(card, card))
                drawCircle(colors.black, maxOf(blackR, 1.dp.toPx()), blackAt)
            }
            val inner = (g.ringInnerRad * px).toFloat()
            val outer = (g.ringOuterRad * px).toFloat()
            val width = maxOf(outer - inner, 1.dp.toPx())
            drawCircle(colors.pole, inner + width / 2, c, style = Stroke(width))
        }
        // The round window in the body is out of focus too: a soft blend from body into the dark.
        drawCircle(
            androidx.compose.ui.graphics.Brush.radialGradient(
                0f to Color.Transparent, (lensR - blur) / (lensR + blur) to Color.Transparent,
                lensR / (lensR + blur) to colors.rim, 1f to colors.rim.copy(alpha = 0f),
                center = view, radius = lensR + blur,
            ),
            lensR + blur, view,
        )
        // The flag at 9 o'clock, close beside the tunnel with a steady gap to it (Krzysiek), its figures included.
        val flagTop = flag?.let {
            val right = view.x - (g.tunnelWallRad * px).toFloat() - 12.dp.toPx()
            Offset(right - windFlagReach(it, text), view.y - 38.dp.toPx())
        } ?: view
        flag?.let { clipPath(lens) { windFlag(it, flagTop, text, colors) } }
        if (flag != null && glow > 0f) {
            drawRoundRect(
                glowColor.copy(alpha = glow),
                topLeft = flagTop - Offset(14.dp.toPx(), 8.dp.toPx()),
                size = Size(radius * 0.40f, radius * 0.50f),
                cornerRadius = CornerRadius(10.dp.toPx()),
                style = Stroke(2.5.dp.toPx()),
            )
        }
    }
}

private const val SCREEN_TO_CARD = 1.6f

/** Clicks it takes to move the impact one ring on [target] at its own distance, for a click of [clickRad]. */
fun clicksPerRing(target: IssfTarget, clickRad: Double): Double = target.stepMm / (clickRad * target.distanceM * 1000)

/** What one click moves on the shown ISSF face and how many clicks make a ring. */
@Composable
internal fun DiopterClickText(face: IssfTarget, clickRad: Double) {
    val mm = clickRad * face.distanceM * 1000
    androidx.compose.material3.Text(
        androidx.compose.ui.res.stringResource(
            R.string.diopter_click_ring, one(mm, 2), face.distanceM.toInt(), one(clicksPerRing(face, clickRad), 1),
        ),
        style = androidx.compose.material3.MaterialTheme.typography.bodyMedium,
    )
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

/**
 * The diopter's geometry in use, in a see-through bubble hanging from [anchor]'s button under the sight picture, so the
 * picture stays in view while the sliders move it (Krzysiek). The sizes tried there are not saved into the rifle.
 * The sliders stop briefly ("play", like a steering wheel's) at the rifle's own values and ranges instead of locking on them.
 */
@Composable
internal fun DiopterGeometryBubble(
    rifle: pl.ballistics.app.data.WeaponProfile,
    shown: pl.ballistics.app.data.DiopterGeometry,
    onTry: (pl.ballistics.app.data.DiopterGeometry) -> Unit,
    onPreview: (pl.ballistics.app.data.DiopterGeometry?) -> Unit,
    onClose: () -> Unit,
) {
    val density = androidx.compose.ui.platform.LocalDensity.current
    val gap = with(density) { 6.dp.roundToPx() }
    val margin = with(density) { 12.dp.roundToPx() }
    val position = androidx.compose.runtime.remember(gap, margin) {
        object : androidx.compose.ui.window.PopupPositionProvider {
            override fun calculatePosition(
                anchorBounds: androidx.compose.ui.unit.IntRect,
                windowSize: androidx.compose.ui.unit.IntSize,
                layoutDirection: androidx.compose.ui.unit.LayoutDirection,
                popupContentSize: androidx.compose.ui.unit.IntSize,
            ) = androidx.compose.ui.unit.IntOffset(margin, minOf(anchorBounds.bottom + gap, windowSize.height - popupContentSize.height))
        }
    }
    androidx.compose.ui.window.Popup(
        popupPositionProvider = position,
        onDismissRequest = onClose,
        properties = androidx.compose.ui.window.PopupProperties(focusable = true),
    ) {
        GeometryBubbleSurface { DiopterGeometryFields(rifle, shown, onTry, onPreview) }
    }
}

/** The bubble itself: see-through, rounded, with its tail up towards the button. */
@Composable
internal fun GeometryBubbleSurface(alpha: Float = 1f, content: @Composable () -> Unit) {
    val density = androidx.compose.ui.platform.LocalDensity.current
    val tail = with(density) { 10.dp.toPx() }
    // Under the button in the picture's bottom right corner (Krzysiek's pick).
    val tailFromRight = with(density) { 23.dp.toPx() }
    val color = androidx.compose.material3.MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = alpha)
    androidx.compose.foundation.layout.Box(
        Modifier
            .width(androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp.dp - 24.dp)
            .drawBehind {
                val tailX = size.width - tailFromRight
                drawPath(Path().apply { moveTo(tailX - tail, tail + 1); lineTo(tailX, 0f); lineTo(tailX + tail, tail + 1); close() }, color)
            }
            .padding(top = 10.dp)
            .background(color, androidx.compose.foundation.shape.RoundedCornerShape(24.dp))
            .padding(horizontal = 16.dp, vertical = 8.dp),
    ) { content() }
}

/**
 * The bubble's sliders, for trying sizes (picking rings) on [rifle]'s sight: they never change the rifle, whose sizes
 * are typed in its editor (Krzysiek); [shown] is what is tried now. While a finger moves one, the change goes to
 * [onPreview] only, unrounded, so the picture follows it smoothly; on lifting the finger it is rounded to the slider's
 * step and handed to [onTry].
 */
@Composable
internal fun DiopterGeometryFields(
    rifle: pl.ballistics.app.data.WeaponProfile,
    shown: pl.ballistics.app.data.DiopterGeometry,
    onTry: (pl.ballistics.app.data.DiopterGeometry) -> Unit,
    onPreview: (pl.ballistics.app.data.DiopterGeometry?) -> Unit = {},
) {
    var draft by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf<pl.ballistics.app.data.DiopterGeometry?>(null) }
    val g = draft ?: shown
    // After the finger lifts, the rounded value stays shown until the screen comes back with it.
    var committed by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(false) }
    androidx.compose.runtime.LaunchedEffect(shown) {
        if (committed) { committed = false; draft = null; onPreview(null) }
    }
    fun edit(done: Boolean, change: (pl.ballistics.app.data.DiopterGeometry) -> pl.ballistics.app.data.DiopterGeometry) {
        val next = change(g)
        draft = next; onPreview(next)
        if (done) { committed = true; onTry(next) }
    }
    // The rifle's own sizes: where a plain ring's slider starts from and the sliders stop for a moment.
    val stopsFrom = rifle.diopterGeometry
    fun n(v: String) = v.trim().replace(',', '.').toDoubleOrNull()?.takeIf { it > 0 }
    fun round(v: Double, decimals: Int) = Math.round(v * Math.pow(10.0, decimals.toDouble())) / Math.pow(10.0, decimals.toDouble())
    // The rifle's named distances; their names show only when there is more than one to tell apart (Krzysiek).
    val positions = rifle.sightPositions.mapNotNull { p -> n(p.peepToRingMm)?.let { it to p.name } }
    val names = if (positions.size > 1) positions else positions.map { it.first to "" }
    // Krzysiek's order, top down: rear aperture to ring, eye to rear aperture, rear aperture, ring.
    androidx.compose.foundation.layout.Column {
        // Any distance, not only the rifle's: 600–1200 mm covers air rifles (system at most 850 mm long) to
        // free rifles with long front sight extensions (no length limit), widened to the rifle's own values.
        val lo = minOf(600.0, (positions.minOfOrNull { it.first } ?: g.peepToRingMm) - 50)
        val hi = maxOf(1200.0, (positions.maxOfOrNull { it.first } ?: g.peepToRingMm) + 50)
        GeometrySlider(
            androidx.compose.ui.res.stringResource(R.string.short_peep_to_ring), g.peepToRingMm, lo.coerceAtLeast(100.0)..hi, lo.coerceAtLeast(100.0)..hi, false, 5.0, names,
        ) { v, done -> edit(done) { it.copy(peepToRingMm = if (done) round(v, 0) else v) } }
        GeometrySlider(
            androidx.compose.ui.res.stringResource(R.string.short_eye_to_peep), g.eyeToPeepMm, 15.0..100.0, 15.0..100.0, false, 1.0,
        ) { v, done -> edit(done) { it.copy(eyeToPeepMm = if (done) round(v, 0) else v) } }
        GeometrySlider(
            androidx.compose.ui.res.stringResource(R.string.label_peep), g.peepMm,
            (n(rifle.peepMinMm) ?: 0.5)..(n(rifle.peepMaxMm) ?: 3.0), 0.2..6.0, true, 0.05,
        ) { v, done -> edit(done) { it.copy(peepMm = if (done) round(v, 2) else v) } }
        // An iris turns within its ranges; a plain insert's sizes from the rifle editor are its stops (Krzysiek).
        // Locked, the ring keeps its thickness and the slider moves its size, to fit the clearance round the black.
        val innerRange = if (rifle.ringIris) (n(rifle.ringInnerMinMm) ?: 2.8)..(n(rifle.ringInnerMaxMm) ?: 4.8) else stopsFrom.ringInnerMm..stopsFrom.ringInnerMm
        val outerRange = if (rifle.ringIris) (n(rifle.ringOuterMinMm) ?: 4.8)..(n(rifle.ringOuterMaxMm) ?: 9.0) else stopsFrom.ringOuterMm..stopsFrom.ringOuterMm
        val m22 = g.tunnelThreadMm >= 22
        RingSlider(
            g.ringInnerMm, g.ringOuterMm, innerRange, outerRange, 1.0..15.0, rifle.ringIris,
            if (m22) INSERT_HOLES_M22 else INSERT_HOLES, if (m22) RING_OUTER_MAX_M22 else RING_OUTER_MAX_M18,
        ) { inner, outer, done ->
            edit(done) { it.copy(ringInnerMm = if (done) round(inner, 1) else inner, ringOuterMm = if (done) round(outer, 1) else outer) }
        }
    }
}

/**
 * Holes front sight rings are made in: AHG's single rings run 2.8 to 8.0 mm in 0.1 mm steps (Krzysiek, from
 * shootingequipment.de); the slider for a plain insert, locked, keeps to them and to the insert's width.
 */
private val INSERT_HOLES = 2.8..8.0

/** An M22 tunnel takes bigger rings: MEC's High End Circle runs to 10.0 mm there (7.6 to 10.0 mm M22 only). */
private val INSERT_HOLES_M22 = 2.8..10.0

/**
 * The widest a ring's outer edge may be in an M18 tunnel, locked or not: Centra's High End Circle at its biggest in
 * M18, a 7.5 mm hole at 1.4 mm (Krzysiek).
 */
private const val RING_OUTER_MAX_M18 = 10.3

/** The same for M22: MEC's High End Circle at its biggest, a 10.0 mm hole at 1.4 mm (Krzysiek). */
private const val RING_OUTER_MAX_M22 = 12.8

/**
 * How thick (one side, mm) a ring may be made, unlocked: from ready-made rings' 1.0 mm up to the thickest an iris
 * gives, (9.0 - 2.8) / 2 = 3.1 mm on AHG's Duo-Iris (Krzysiek).
 */
private val INSERT_WIDTH = 1.0..3.1

/**
 * How much a stop holds the finger, in steps of its slider: leaving a stop takes a little more than one step's
 * movement, not a jump onto it from afar (Krzysiek: from 3.3 you don't fall into 4.0; 3.9 and 4.1 just take a bit more).
 */
private const val PLAY = 0.75

/** [raw] held on the nearest of [stops] while within [play] of it (Krzysiek: some play, not a lock). */
private fun detent(raw: Double, stops: List<Double>, play: Double): Double =
    stops.minByOrNull { abs(it - raw) }?.takeIf { abs(it - raw) < play } ?: raw

/**
 * The ring's hole and outer edge on one slider with two thumbs (Krzysiek). Locked (the default), the ring keeps its
 * thickness: either thumb moves both, an [iris] inside its ranges ([innerRange], [outerRange]), a plain insert over
 * the holes rings are sold in for its tunnel ([holes]) up to its widest ring ([maxOuter], unlocked too), so the clearance round the black can be tried at the same ring width. Unlocked, each thumb moves on its
 * own over [fullRange] and stops for a moment at the rifle's values (a fixed insert's range is its one value).
 */
@Composable
private fun RingSlider(
    inner: Double,
    outer: Double,
    innerRange: ClosedFloatingPointRange<Double>,
    outerRange: ClosedFloatingPointRange<Double>,
    fullRange: ClosedFloatingPointRange<Double>,
    iris: Boolean,
    holes: ClosedFloatingPointRange<Double>,
    maxOuter: Double,
    onChange: (Double, Double, done: Boolean) -> Unit,
) {
    var locked by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(true) }
    val thick = (outer - inner).coerceAtLeast(0.0)
    // Locked, where the hole may go so that the ring of this thickness stays in its ranges.
    val holeRange = if (iris) {
        val from = maxOf(innerRange.start, outerRange.start - thick)
        from..maxOf(from, minOf(innerRange.endInclusive, outerRange.endInclusive - thick))
    } else {
        // A ring of this thickness must stay within the tunnel's widest ring ([maxOuter]).
        val from = minOf(holes.start, inner)
        from..maxOf(from, minOf(holes.endInclusive, maxOuter - thick))
    }
    val r = when {
        !locked -> fullRange.start..minOf(fullRange.endInclusive, maxOf(maxOuter, outer))
        iris -> minOf(innerRange.start, outerRange.start)..maxOf(innerRange.endInclusive, outerRange.endInclusive, innerRange.start + 0.1)
        else -> holeRange.start..holeRange.endInclusive + thick
    }
    val play = 0.1 * PLAY
    GeometryRow(
        androidx.compose.ui.res.stringResource(R.string.label_ring),
        androidx.compose.ui.res.stringResource(R.string.geometry_ring_mm, fmtMm(inner, 1), fmtMm(outer, 1)),
    ) {
        androidx.compose.material3.RangeSlider(
            value = inner.coerceIn(r).toFloat()..outer.coerceIn(r).toFloat(),
            onValueChange = { v ->
                if (locked) {
                    // The thumb that moved takes the other along at the same distance.
                    val hole = if (abs(v.start - inner) >= abs(v.endInclusive - outer)) v.start.toDouble() else v.endInclusive - thick
                    val a = hole.coerceIn(holeRange)
                    onChange(a, a + thick, false)
                } else {
                    val a = detent(v.start.toDouble(), listOf(innerRange.start, innerRange.endInclusive), play)
                    var b = detent(v.endInclusive.toDouble(), listOf(outerRange.start, outerRange.endInclusive), play)
                    // A ring is 1.0 to 3.1 mm thick ([INSERT_WIDTH]); an iris goes by its own ranges.
                    if (!iris) b = b.coerceIn(a + 2 * INSERT_WIDTH.start, a + 2 * INSERT_WIDTH.endInclusive)
                    // Nothing wider than the tunnel's widest ring, and a plain ring keeps its thinnest edge inside it.
                    b = b.coerceAtMost(maxOuter)
                    val hole = if (iris) a.coerceAtMost(b) else a.coerceAtMost(maxOuter - 2 * INSERT_WIDTH.start)
                    onChange(hole, maxOf(hole, b), false)
                }
            },
            onValueChangeFinished = {
                var a = Math.round(inner * 10) / 10.0
                var b = if (locked) a + Math.round(thick * 10) / 10.0 else Math.round(outer * 10) / 10.0
                // Rounding must not push a ring that fitted past the tunnel's widest one.
                if (outer <= maxOuter + 1e-6 && b > maxOuter + 1e-6) { if (locked) a -= b - maxOuter; b = maxOuter }
                onChange(a, maxOf(a, b), true)
            },
            valueRange = r.start.toFloat()..r.endInclusive.toFloat(),
            modifier = Modifier.weight(1f),
        )
        LockToggle(locked) { locked = it }
    }
}

/** Keeps a slider inside the rifle's range (closed, the default) or lets it run to the program's limits (open). */
@Composable
private fun LockToggle(locked: Boolean, onChange: (Boolean) -> Unit) {
    androidx.compose.material3.IconToggleButton(checked = locked, onCheckedChange = onChange) {
        androidx.compose.material3.Icon(
            androidx.compose.ui.res.painterResource(if (locked) R.drawable.ic_lock else R.drawable.ic_lock_open),
            androidx.compose.ui.res.stringResource(R.string.action_unlock_range),
        )
    }
}

private fun fmtMm(v: Double, decimals: Int) = String.format(java.util.Locale.US, "%.${decimals}f", v)

/**
 * A labelled slider in steps of [step] that stops for a moment ([PLAY]) at each of [snaps], whose name the label then
 * shows. With a lock ([lockable], locked by default) it moves smoothly inside the rifle's [range]; unlocked, it runs
 * over [fullRange] and stops for a moment at [range]'s ends too (Krzysiek).
 */
@Composable
private fun GeometrySlider(
    label: String,
    value: Double,
    range: ClosedFloatingPointRange<Double>,
    fullRange: ClosedFloatingPointRange<Double>,
    lockable: Boolean,
    step: Double,
    snaps: List<Pair<Double, String>> = emptyList(),
    onChange: (Double, done: Boolean) -> Unit,
) {
    var locked by androidx.compose.runtime.remember { androidx.compose.runtime.mutableStateOf(true) }
    val r = if (locked) range else fullRange
    val play = step * PLAY
    // The rifle's positions always stop the finger briefly; the range's ends do once unlocked, as the way past them.
    val stops = snaps.map { it.first } + if (lockable && !locked) listOf(range.start, range.endInclusive) else emptyList()
    val name = snaps.firstOrNull { abs(it.first - value) < step / 2 }?.second?.takeIf { it.isNotBlank() }
    val decimals = if (step >= 1) 0 else if (step >= 0.1) 1 else 2
    GeometryRow(
        label,
        if (name != null) androidx.compose.ui.res.stringResource(R.string.geometry_mm_position, fmtMm(value, decimals), name)
        else androidx.compose.ui.res.stringResource(R.string.geometry_mm, fmtMm(value, decimals)),
    ) {
        androidx.compose.material3.Slider(
            value = value.coerceIn(r).toFloat(),
            onValueChange = { f -> onChange(detent(f.toDouble(), stops, play), false) },
            onValueChangeFinished = { onChange((Math.round(value / step) * step).coerceIn(r), true) },
            valueRange = r.start.toFloat()..r.endInclusive.toFloat(),
            modifier = Modifier.weight(1f),
        )
        if (lockable) LockToggle(locked) { locked = it } else androidx.compose.foundation.layout.Spacer(Modifier.width(48.dp))
    }
}

/** One compact line of the panel: what and how much on the left, the slider (and its lock) beside it (Krzysiek's pick). */
@Composable
private fun GeometryRow(label: String, value: String, controls: @Composable androidx.compose.foundation.layout.RowScope.() -> Unit) {
    androidx.compose.foundation.layout.Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
        androidx.compose.foundation.layout.Column(Modifier.width(118.dp)) {
            androidx.compose.material3.Text(
                label, style = androidx.compose.material3.MaterialTheme.typography.labelMedium,
                color = androidx.compose.material3.MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1,
            )
            androidx.compose.material3.Text(value, style = androidx.compose.material3.MaterialTheme.typography.titleSmall, maxLines = 1)
        }
        controls()
    }
}

/**
 * The wind bracket through a diopter (Krzysiek): the front tunnel across the width, its ring and the aiming black of
 * [target] at [distanceM], with the black's outline where to hold it for the lightest and strongest wind ("black in ring").
 * [holds] carry, in [BracketHold.x], how far right of centre the black is held, in radians.
 */
@Composable
internal fun DiopterBracketView(
    target: IssfTarget,
    geometry: pl.ballistics.app.data.DiopterGeometry,
    distanceM: Double,
    holds: List<BracketHold>,
    spreadText: String?,
) {
    val text = rememberTextMeasurer()
    val colors = scopeColors()
    // Eyes beside the picture switch each preview off (Krzysiek); the last one left shows as the solid black.
    var showBlack by androidx.compose.runtime.saveable.rememberSaveable { androidx.compose.runtime.mutableStateOf(true) }
    var showLight by androidx.compose.runtime.saveable.rememberSaveable { androidx.compose.runtime.mutableStateOf(true) }
    var showStrong by androidx.compose.runtime.saveable.rememberSaveable { androidx.compose.runtime.mutableStateOf(true) }
    val shown = holds.filter { if (it.strong) showStrong else showLight }
    val count = (if (showBlack) 1 else 0) + shown.size
    androidx.compose.foundation.layout.Column(
        Modifier.fillMaxWidth(),
        horizontalAlignment = androidx.compose.ui.Alignment.CenterHorizontally,
    ) {
      androidx.compose.foundation.layout.Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
        // The whole front tunnel across the width (Krzysiek), labels above it.
        Canvas(Modifier.weight(1f).aspectRatio(0.92f)) {
            val half = size.width / 2
            val top = size.height - size.width
            val view = Offset(half, top + half)
            val blackRad = target.blackMm / 2 / (maxOf(distanceM, 1.0) * 1000)
            // The aim point always shows (Krzysiek): zoom out when a held black would fall past the tunnel.
            val reach = holds.maxOfOrNull { abs(it.x) + blackRad } ?: 0.0
            val px = minOf(half / geometry.tunnelWallRad, (half - 4.dp.toPx()) / maxOf(reach, 1e-9)).toFloat()
            val r = (geometry.tunnelWallRad * px).toFloat()
            fun at(xRad: Double) = Offset(view.x + (xRad * px).toFloat(), view.y)
            val mmRad = 1.0 / (maxOf(distanceM, 1.0) * 1000)

            // Zoomed out past the tunnel: the rear aperture's light round it.
            if (r < half - 1f) drawRoundRect(colors.lensCenter, Offset(0f, top), Size(size.width, size.width), CornerRadius(14.dp.toPx()))
            drawCircle(colors.tunnel, r, view)
            val line = 1.5.dp.toPx()
            drawCircle(colors.black, r - line / 2, view, style = Stroke(line))
            val bore = (geometry.tunnelBoreRad * px).toFloat()
            clipPath(Path().apply { addOval(Rect(view, bore)) }) {
                drawRect(colors.lensCenter)
                val screen = (target.cardMm * SCREEN_TO_CARD * mmRad * px).toFloat()
                val card = (target.cardMm * mmRad * px).toFloat()
                drawRect(colors.screen, view - Offset(screen / 2, screen / 2), Size(screen, screen))
                drawRect(colors.paper, view - Offset(card / 2, card / 2), Size(card, card))
                if (showBlack) drawCircle(colors.black, (blackRad * px).toFloat(), view)
                if (count == 1) shown.forEach { drawCircle(colors.black, (blackRad * px).toFloat(), at(it.x)) }
                val inner = (geometry.ringInnerRad * px).toFloat()
                val outer = (geometry.ringOuterRad * px).toFloat()
                drawCircle(colors.pole, (inner + outer) / 2, view, style = Stroke(maxOf(outer - inner, 1.dp.toPx())))
            }
            // Outlines over everything, even past the bore, so the aim point never hides.
            if (count > 1) shown.forEach { hold ->
                val c = if (hold.strong) colors.bracketStrong else colors.bracketLight
                drawCircle(c, (blackRad * px).toFloat(), at(hold.x), style = Stroke(2.5.dp.toPx()))
                drawCircle(c, 3.dp.toPx(), at(hold.x))
            }
            // Clicks above each outline: the left one ends at its centre, the right one starts there.
            val sorted = shown.sortedBy { it.x }
            sorted.forEachIndexed { i, hold ->
                val layout = text.measure(
                    hold.hold,
                    TextStyle(
                        fontSize = 15.sp,
                        fontWeight = androidx.compose.ui.text.font.FontWeight.Bold,
                        color = if (hold.strong) colors.bracketStrong else colors.bracketLight,
                    ),
                )
                val x = at(hold.x).x
                val w = layout.size.width.toFloat()
                val left = when {
                    sorted.size == 1 -> x - w / 2
                    i == 0 -> x - w - 2.dp.toPx()
                    else -> x + 2.dp.toPx()
                }.coerceIn(0f, maxOf(0f, size.width - w))
                drawText(layout, topLeft = Offset(left, top - layout.size.height - 2.dp.toPx()))
            }
        }
        androidx.compose.foundation.layout.Column(Modifier.padding(start = 4.dp)) {
            // At least one preview stays on.
            PreviewEye(showBlack, colors.ink, R.string.bracket_show_black) { if (!it || count > 1) showBlack = !showBlack }
            if (holds.any { !it.strong }) PreviewEye(showLight, colors.bracketLight, R.string.bracket_show_light) { if (!it || count > 1) showLight = !showLight }
            if (holds.any { it.strong }) PreviewEye(showStrong, colors.bracketStrong, R.string.bracket_show_strong) { if (!it || count > 1) showStrong = !showStrong }
        }
      }
        if (spreadText != null) SpreadPill(spreadText)
    }
}

/** An eye that shows or hides one preview; [onToggle] gets whether it is on now. */
@Composable
private fun PreviewEye(on: Boolean, color: Color, @StringRes label: Int, onToggle: (Boolean) -> Unit) {
    androidx.compose.material3.IconButton(onClick = { onToggle(on) }) {
        androidx.compose.material3.Icon(
            androidx.compose.ui.res.painterResource(if (on) R.drawable.ic_visibility else R.drawable.ic_visibility_off),
            contentDescription = androidx.compose.ui.res.stringResource(label),
            tint = if (on) color else color.copy(alpha = 0.45f),
        )
    }
}
