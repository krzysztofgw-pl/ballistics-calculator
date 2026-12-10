package pl.ballistics.app.ui

import android.os.StatFs
import android.widget.Toast
import android.text.format.Formatter
import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.layout.heightIn
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.animation.expandVertically
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.shrinkVertically
import androidx.compose.animation.slideInHorizontally
import androidx.compose.animation.slideOutHorizontally
import androidx.compose.material.icons.filled.Check
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.HorizontalDivider
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.MoreVert
import androidx.compose.material.icons.filled.Refresh
import androidx.compose.material.icons.filled.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.ExtendedFloatingActionButton
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Scaffold
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TopAppBar
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import pl.ballistics.app.R
import pl.ballistics.app.data.OfflineMaps
import pl.ballistics.app.data.OfflineMaps.Layer
import pl.ballistics.app.data.Stealth
import java.text.DateFormat
import java.util.Calendar
import java.util.Date
import kotlin.math.cos

/**
 * Offline maps: the regions on this phone (thumbnail, layers, size, downloaded and used dates,
 * update badge, progress) and Add region (country chips, search, per-layer sizes, needed vs free).
 * [propose] opens Add region on that region, e.g. the one under the map's centre.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun OfflineMapsScreen(propose: String? = null, onClose: () -> Unit) {
    val context = LocalContext.current
    val state by OfflineMaps.state.collectAsState()
    var adding by remember { mutableStateOf(propose != null) }
    var indexError by remember { mutableStateOf<String?>(null) }
    var loading by remember { mutableStateOf(false) }
    val scope = rememberCoroutineScope()

    /** Fetches the region list again and says how many downloaded regions have a newer pack. */
    fun checkUpdates() {
        if (loading) return
        if (Stealth.blocksNetwork) {
            Toast.makeText(context, context.getString(R.string.offline_stealth), Toast.LENGTH_SHORT).show()
            return
        }
        scope.launch {
            loading = true
            val error = runCatching { OfflineMaps.fetchIndex() }.exceptionOrNull()
            loading = false
            val text = if (error != null) {
                context.getString(R.string.offline_index_failed, error.message ?: error.javaClass.simpleName)
            } else {
                val s = OfflineMaps.state.value
                val n = s.packs.map { it.regionId }.distinct().count { s.hasUpdate(it) }
                if (n == 0) context.getString(R.string.offline_all_current)
                else context.resources.getQuantityString(R.plurals.offline_updates_found, n, n)
            }
            Toast.makeText(context, text, Toast.LENGTH_SHORT).show()
        }
    }

    @Composable
    fun CheckButton() {
        IconButton(onClick = ::checkUpdates, enabled = !loading) {
            if (loading) CircularProgressIndicator(Modifier.size(20.dp), strokeWidth = 2.dp)
            else Icon(Icons.Filled.Refresh, contentDescription = stringResource(R.string.offline_check_updates))
        }
    }

    // The region list: fetched on opening (it is small), kept for offline use.
    LaunchedEffect(Unit) {
        OfflineMaps.refresh()
        if (Stealth.blocksNetwork) return@LaunchedEffect
        loading = true
        indexError = runCatching { OfflineMaps.fetchIndex() }.exceptionOrNull()?.let { it.message ?: it.javaClass.simpleName }
        loading = false
    }
    // Progress of running downloads.
    val anyRunning = state.packs.any { it.progress != null && !it.failed }
    LaunchedEffect(anyRunning) {
        while (anyRunning) {
            delay(1000)
            OfflineMaps.refresh()
        }
    }

    if (adding) {
        BackHandler { if (propose != null) onClose() else adding = false }
        // Back leaves the way it came; a started download always lands on the list, where its progress shows.
        AddRegion(
            state, propose, loading, indexError, actions = { CheckButton() },
            onBack = { if (propose != null) onClose() else adding = false },
            onStarted = { adding = false },
        )
        return
    }

    Scaffold(
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.offline_maps)) },
                navigationIcon = {
                    IconButton(onClick = onClose) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.action_back)) }
                },
                actions = { CheckButton() },
            )
        },
        floatingActionButton = {
            if (!Stealth.blocksNetwork) {
                ExtendedFloatingActionButton(
                    onClick = { adding = true },
                    icon = { Icon(Icons.Filled.Add, contentDescription = null) },
                    text = { Text(stringResource(R.string.offline_region)) },
                    containerColor = MaterialTheme.colorScheme.secondaryContainer,
                )
            }
        },
    ) { padding ->
        val regionIds = state.packs.map { it.regionId }.distinct()
        // One tile at a time shows its actions.
        var openId by remember { mutableStateOf<String?>(null) }
        BackHandler(openId != null) { openId = null }
        // The storage bar stays on top; the regions scroll under it.
        Column(Modifier.padding(padding).fillMaxSize()) {
        Box(Modifier.padding(start = 12.dp, end = 12.dp, top = 12.dp)) { StorageCard(state) }
        LazyColumn(
            Modifier.weight(1f),
            contentPadding = PaddingValues(12.dp, 10.dp, 12.dp, 88.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (Stealth.blocksNetwork) item { Hint(stringResource(R.string.offline_stealth)) }
            if (regionIds.isEmpty()) item { Hint(stringResource(R.string.offline_empty)) }
            items(regionIds, key = { it }) { id -> InstalledRegion(state, id, open = openId == id, onOpen = { openId = if (it) id else null }) }
        }
        }
    }
}

@Composable
private fun Hint(text: String) {
    Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(4.dp))
}

/**
 * The phone's whole storage as one bar: other data in grey, then the maps as a highlighted mark
 * at the end of the used part with their size above it, then the free part, empty, with its size
 * centred above it.
 */
@Composable
private fun StorageCard(state: OfflineMaps.State) {
    val context = LocalContext.current
    val used = state.packs.filter { it.progress == null }.sumOf { it.bytes }
    val stat = remember(state) { runCatching { StatFs(OfflineMaps.dir().path) }.getOrNull() }
    val free = stat?.availableBytes ?: 0L
    val total = (stat?.totalBytes ?: 0L).coerceAtLeast(used + free).coerceAtLeast(1L)
    val usedText = Formatter.formatShortFileSize(context, used)
    val freeText = Formatter.formatShortFileSize(context, free)
    Card(
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        modifier = Modifier.semantics(mergeDescendants = true) {
            contentDescription = context.getString(R.string.offline_storage_description, usedText, freeText)
        },
    ) {
        BoxWithConstraints(Modifier.padding(horizontal = 12.dp, vertical = 10.dp).fillMaxWidth()) {
            // Usually a sliver of the phone: never thinner than a visible mark.
            val mapsShare = maxOf(used.toFloat() / total, (6.dp / maxWidth).coerceAtMost(0.4f))
            val freeShare = (free.toFloat() / total).coerceAtMost(1f - mapsShare)
            val otherShare = (1f - mapsShare - freeShare).coerceAtLeast(0f)
            Column {
                // Each size centred over its part of the bar; when they would touch, the maps size
                // moves left and the free size right, both kept inside the card.
                val gap = with(LocalDensity.current) { 12.dp.roundToPx() }
                Layout(
                    content = {
                        Text(usedText, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.primary, maxLines = 1, softWrap = false)
                        Text(freeText, style = MaterialTheme.typography.labelLarge, color = MaterialTheme.colorScheme.onSurfaceVariant, maxLines = 1, softWrap = false)
                    },
                    modifier = Modifier.fillMaxWidth(),
                ) { measurables, constraints ->
                    val loose = constraints.copy(minWidth = 0)
                    val maps = measurables[0].measure(loose)
                    val freeLabel = measurables[1].measure(loose)
                    val width = constraints.maxWidth
                    var mapsX = (width * (otherShare + mapsShare / 2f) - maps.width / 2f).toInt()
                    var freeX = (width * (1f - freeShare / 2f) - freeLabel.width / 2f).toInt()
                    freeX = freeX.coerceIn(0, (width - freeLabel.width).coerceAtLeast(0))
                    val overlap = mapsX + maps.width + gap - freeX
                    if (overlap > 0) {
                        val room = width - freeLabel.width - freeX
                        val right = minOf(room, overlap / 2)
                        freeX += right
                        mapsX -= overlap - right
                    }
                    mapsX = mapsX.coerceIn(0, (width - maps.width).coerceAtLeast(0))
                    layout(width, maxOf(maps.height, freeLabel.height)) {
                        maps.place(mapsX, 0)
                        if (freeShare > 0f) freeLabel.place(freeX, 0)
                    }
                }
                Row(Modifier.padding(top = 4.dp).fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp)).background(MaterialTheme.colorScheme.surfaceContainerHighest)) {
                    if (otherShare > 0f) Box(Modifier.weight(otherShare).fillMaxSize().background(MaterialTheme.colorScheme.outline))
                    Box(Modifier.weight(mapsShare).fillMaxSize().background(MaterialTheme.colorScheme.primary))
                    if (freeShare > 0f) Spacer(Modifier.weight(freeShare))
                }
            }
        }
    }
}

/**
 * A region on the phone. ⋮ slides an action strip in from the right over the small text:
 * Modify (the tile opens downward with the layers to keep, add or remove), Update and Delete.
 * Delete asks again: Cancel takes its place and the red confirm takes Update's, so a double
 * tap on Delete cancels instead of deleting.
 */
@Composable
private fun InstalledRegion(state: OfflineMaps.State, id: String, open: Boolean, onOpen: (Boolean) -> Unit) {
    val context = LocalContext.current
    val region = state.index?.regions?.firstOrNull { it.id == id }
    val packs = state.packs(id)
    val running = packs.filter { it.progress != null }
    val done = packs.filter { it.progress == null }
    var modifying by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    LaunchedEffect(open) { if (!open) { modifying = false; confirmDelete = false } }
    val name = region?.name ?: id
    val canDownload = region != null && !Stealth.blocksNetwork
    val detailsAlpha by animateFloatAsState(if (open) 0f else 1f, label = "details")
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            RegionThumbnail(state, id, Modifier.size(64.dp))
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(name, style = MaterialTheme.typography.titleSmall)
                // Room for the strip on two-line tiles too.
                Box(Modifier.fillMaxWidth().animateContentSize().heightIn(min = if (open) 56.dp else 0.dp).clipToBounds()) {
                    Column(Modifier.alpha(detailsAlpha)) {
                        Text(
                            Layer.entries.filter { l -> packs.any { it.layer == l } }.joinToString(" · ") { context.getString(it.shortLabel()) },
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                        )
                        if (running.isNotEmpty()) {
                            val failed = running.any { it.failed }
                            val total = running.sumOf { it.bytes }
                            val got = running.sumOf { (it.bytes * (it.progress ?: 0f)).toLong() }
                            val pct = if (total > 0) (got * 100 / total).toInt() else 0
                            Text(
                                if (failed) stringResource(R.string.offline_failed)
                                else stringResource(R.string.offline_downloading, pct, Formatter.formatShortFileSize(context, got), Formatter.formatShortFileSize(context, total)),
                                style = MaterialTheme.typography.bodySmall,
                                color = if (failed) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                            if (!failed) LinearProgressIndicator(progress = { pct / 100f }, modifier = Modifier.fillMaxWidth().padding(top = 6.dp))
                        } else if (done.isNotEmpty()) {
                            val used = OfflineMaps.usedMs(id)
                            Text(
                                stringResource(R.string.offline_downloaded, day(context, done.maxOf { it.downloadedMs })) +
                                    if (used > 0) " · " + stringResource(R.string.offline_used, day(context, used)) else "",
                                style = MaterialTheme.typography.bodySmall,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                            )
                        }
                        if (running.isEmpty() && state.hasUpdate(id)) {
                            StatusBadge("↻ " + stringResource(R.string.offline_update), Color(0xFFFFCC80), Color(0xFF3A2F12))
                        }
                    }
                    androidx.compose.animation.AnimatedVisibility(
                        visible = open,
                        modifier = Modifier.matchParentSize(),
                        enter = slideInHorizontally(tween(220)) { it } + fadeIn(tween(220)),
                        exit = slideOutHorizontally(tween(180)) { it } + fadeOut(tween(180)),
                    ) {
                        Row(
                            Modifier.fillMaxSize().padding(top = 4.dp),
                            horizontalArrangement = Arrangement.spacedBy(6.dp),
                            verticalAlignment = Alignment.CenterVertically,
                        ) {
                            // Confirming a delete slides Modify out to the left; the red Delete takes
                            // Update's place and Cancel takes Delete's, so a double tap on Delete cancels.
                            Box(Modifier.weight(1f)) {
                                androidx.compose.animation.AnimatedVisibility(
                                    visible = !confirmDelete,
                                    enter = slideInHorizontally(tween(200)) { -it } + fadeIn(tween(200)),
                                    exit = slideOutHorizontally(tween(200)) { -it } + fadeOut(tween(200)),
                                ) {
                                    StripButton(
                                        Icons.Filled.Edit, stringResource(R.string.offline_modify), Modifier.fillMaxWidth(),
                                        colors = if (modifying) ButtonDefaults.filledTonalButtonColors(
                                            containerColor = MaterialTheme.colorScheme.primary, contentColor = MaterialTheme.colorScheme.onPrimary,
                                        ) else ButtonDefaults.filledTonalButtonColors(),
                                    ) { modifying = !modifying }
                                }
                            }
                            if (confirmDelete) {
                                StripButton(
                                    Icons.Filled.Delete, stringResource(R.string.action_delete), Modifier.weight(1f),
                                    colors = ButtonDefaults.filledTonalButtonColors(containerColor = Color(0xFFD32F2F), contentColor = Color.White),
                                ) { onOpen(false); OfflineMaps.delete(id) }
                                StripButton(Icons.Filled.Close, stringResource(R.string.action_cancel), Modifier.weight(1f)) { confirmDelete = false }
                            } else {
                                StripButton(
                                    Icons.Filled.Refresh, stringResource(R.string.offline_update), Modifier.weight(1f),
                                    enabled = canDownload && state.hasUpdate(id),
                                ) {
                                    region?.let { r -> update(context, r, done.map { it.layer }.toSet()) }
                                    onOpen(false)
                                }
                                StripButton(Icons.Filled.Delete, stringResource(R.string.action_delete), Modifier.weight(1f)) {
                                    modifying = false; confirmDelete = true
                                }
                            }
                        }
                    }
                }
            }
            Column(horizontalAlignment = Alignment.End) {
                if (running.isEmpty()) {
                    Text(
                        Formatter.formatShortFileSize(context, done.sumOf { it.bytes }),
                        style = MaterialTheme.typography.bodyMedium,
                        fontWeight = FontWeight.SemiBold,
                        modifier = Modifier.alpha(detailsAlpha),
                    )
                }
                when {
                    running.any { !it.failed } ->
                        IconButton(onClick = { OfflineMaps.cancel(id) }) { Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.offline_cancel)) }
                    open -> IconButton(onClick = { onOpen(false) }) { Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.action_close)) }
                    else -> IconButton(onClick = { onOpen(true) }) { Icon(Icons.Filled.MoreVert, contentDescription = stringResource(R.string.offline_more)) }
                }
            }
        }
        AnimatedVisibility(visible = open && modifying && region != null, enter = expandVertically(), exit = shrinkVertically()) {
            if (region != null) ModifyLayers(state, region, onDone = { onOpen(false) })
        }
    }
}

/** A button of the action strip: icon over a short label, so three fit beside the thumbnail. */
@Composable
private fun StripButton(
    icon: ImageVector,
    label: String,
    modifier: Modifier,
    enabled: Boolean = true,
    colors: androidx.compose.material3.ButtonColors = ButtonDefaults.filledTonalButtonColors(),
    onClick: () -> Unit,
) {
    FilledTonalButton(
        onClick = onClick,
        enabled = enabled,
        colors = colors,
        shape = RoundedCornerShape(12.dp),
        contentPadding = PaddingValues(horizontal = 4.dp, vertical = 6.dp),
        modifier = modifier.height(52.dp),
    ) {
        Column(horizontalAlignment = Alignment.CenterHorizontally) {
            Icon(icon, contentDescription = null, modifier = Modifier.size(20.dp))
            Text(label, style = MaterialTheme.typography.labelMedium, maxLines = 1)
        }
    }
}

/**
 * Modify: every layer the region offers, ticked when on the phone. Ticking adds (downloads),
 * unticking removes; Apply does both. Unticking everything is Delete, which has its own button.
 */
@Composable
private fun ModifyLayers(state: OfflineMaps.State, region: OfflineMaps.Region, onDone: () -> Unit) {
    val context = LocalContext.current
    val available = Layer.entries.filter { region.pack(it) != null }
    val have = available.filter { state.installed(region.id, it) }.toSet()
    var chosen by remember(region.id, have) { mutableStateOf(have) }
    val add = chosen - have
    val remove = have - chosen
    val need = add.sumOf { region.pack(it)!!.size }
    val free = remember { runCatching { StatFs(OfflineMaps.dir().path).availableBytes }.getOrDefault(0L) }
    Column(Modifier.padding(start = 12.dp, end = 12.dp, bottom = 12.dp)) {
        HorizontalDivider(Modifier.padding(bottom = 4.dp))
        available.forEach { layer ->
            Row(
                Modifier.fillMaxWidth().clickable { chosen = if (layer in chosen) chosen - layer else chosen + layer },
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Checkbox(checked = layer in chosen, onCheckedChange = { chosen = if (it) chosen + layer else chosen - layer })
                Column(Modifier.weight(1f)) {
                    Text(stringResource(layer.longLabel()), style = MaterialTheme.typography.bodyMedium)
                    when {
                        layer in remove -> Text(stringResource(R.string.offline_layer_remove), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.error)
                        layer in add -> Text(stringResource(R.string.offline_layer_add), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.primary)
                        state.hasUpdate(region.id, layer) -> Text(stringResource(R.string.offline_layer_update), style = MaterialTheme.typography.bodySmall, color = Color(0xFFFFB74D))
                        layer in have -> Text(stringResource(R.string.offline_layer_on_phone), style = MaterialTheme.typography.bodySmall, color = Color(0xFF4CAF50))
                    }
                }
                Text(Formatter.formatShortFileSize(context, region.pack(layer)!!.size), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            }
        }
        // Only the net change counts (removals happen first); free space is on the bar at the top.
        val freed = remove.sumOf { l -> state.packs(region.id).filter { it.layer == l && it.progress == null }.sumOf { it.bytes } }
        val net = need - freed
        if (add.isNotEmpty() || remove.isNotEmpty()) {
            Text(
                if (net > 0) stringResource(R.string.offline_modify_needs, Formatter.formatShortFileSize(context, net))
                else stringResource(R.string.offline_modify_frees, Formatter.formatShortFileSize(context, -net)),
                style = MaterialTheme.typography.bodySmall,
                fontWeight = FontWeight.SemiBold,
                color = if (net > free) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.End,
                modifier = Modifier.fillMaxWidth().padding(top = 6.dp),
            )
        }
        FilledTonalButton(
            enabled = (add.isNotEmpty() || remove.isNotEmpty()) && chosen.isNotEmpty() && net <= free && (add.isEmpty() || !Stealth.blocksNetwork),
            onClick = {
                OfflineMaps.delete(region.id, remove)
                if (add.isNotEmpty()) update(context, region, add)
                onDone()
            },
            modifier = Modifier.fillMaxWidth().padding(top = 8.dp),
        ) {
            Icon(Icons.Filled.Check, contentDescription = null, modifier = Modifier.size(ButtonDefaults.IconSize))
            Spacer(Modifier.width(ButtonDefaults.IconSpacing))
            Text(stringResource(R.string.offline_apply))
        }
    }
}

private fun update(context: android.content.Context, region: OfflineMaps.Region, layers: Set<Layer>) {
    runCatching {
        OfflineMaps.download(region, layers) { context.getString(R.string.offline_download_title, region.name, context.getString(it.shortLabel())) }
    }
}

private fun Layer.shortLabel() = when (this) {
    Layer.MAP -> R.string.offline_layer_map
    Layer.PHOTO -> R.string.offline_layer_photo
    Layer.TERRAIN -> R.string.offline_layer_terrain
}

private fun Layer.longLabel() = when (this) {
    Layer.MAP -> R.string.offline_layer_map_long
    Layer.PHOTO -> R.string.offline_layer_photo_long
    Layer.TERRAIN -> R.string.offline_layer_terrain_long
}

/** "today", or the date. */
private fun day(context: android.content.Context, ms: Long): String {
    val now = Calendar.getInstance()
    val then = Calendar.getInstance().apply { timeInMillis = ms }
    return if (now.get(Calendar.YEAR) == then.get(Calendar.YEAR) && now.get(Calendar.DAY_OF_YEAR) == then.get(Calendar.DAY_OF_YEAR)) {
        context.getString(R.string.offline_today)
    } else {
        DateFormat.getDateInstance(DateFormat.MEDIUM).format(Date(ms))
    }
}

/** Where the region lies in its country: the country's regions in grey, this one in the accent colour. */
@Composable
private fun RegionThumbnail(state: OfflineMaps.State, id: String, modifier: Modifier) {
    val regions = state.index?.regions ?: emptyList()
    val region = regions.firstOrNull { it.id == id }
    val country = regions.filter { it.country == region?.country }
    val back = MaterialTheme.colorScheme.surfaceContainerHighest
    val others = MaterialTheme.colorScheme.outlineVariant
    val accent = MaterialTheme.colorScheme.primary
    Canvas(modifier.clip(RoundedCornerShape(10.dp)).background(back)) {
        if (region == null || country.isEmpty()) return@Canvas
        val w = country.minOf { it.bbox[0] }
        val s = country.minOf { it.bbox[1] }
        val e = country.maxOf { it.bbox[2] }
        val n = country.maxOf { it.bbox[3] }
        val k = cos(Math.toRadians((s + n) / 2))
        val scale = minOf(size.width * 0.86f / ((e - w) * k).toFloat(), size.height * 0.86f / (n - s).toFloat())
        val ox = (size.width - ((e - w) * k).toFloat() * scale) / 2
        val oy = (size.height - (n - s).toFloat() * scale) / 2
        fun path(r: OfflineMaps.Region) = Path().apply {
            r.outline.forEach { ring ->
                ring.forEachIndexed { i, p ->
                    val x = ox + ((p[0] - w) * k).toFloat() * scale
                    val y = oy + (n - p[1]).toFloat() * scale
                    if (i == 0) moveTo(x, y) else lineTo(x, y)
                }
                close()
            }
        }
        country.forEach { if (it.id != id) drawPath(path(it), others) }
        drawPath(path(region), accent)
    }
}

/** Country chip: its code on the whole flag; the chosen one in full colour with an outline, the others greyed. */
@Composable
private fun FlagChip(code: String, selected: Boolean, onClick: () -> Unit) {
    val stripes = when (code) {
        "pl" -> listOf(Color.White, Color(0xFFDC143C))
        "ua" -> listOf(Color(0xFF0057B7), Color(0xFFFFD700))
        "ru" -> listOf(Color.White, Color(0xFF0039A6), Color(0xFFD52B1E))
        else -> listOf(Color.Gray, Color.DarkGray)
    }
    val shape = RoundedCornerShape(8.dp)
    Box(
        Modifier
            .alpha(if (selected) 1f else 0.38f)
            .clip(shape)
            .then(if (selected) Modifier.border(BorderStroke(2.dp, MaterialTheme.colorScheme.primary), shape) else Modifier)
            .clickable(onClick = onClick)
            .size(width = 64.dp, height = 40.dp),
        contentAlignment = Alignment.Center,
    ) {
        Column(Modifier.fillMaxSize()) { stripes.forEach { Box(Modifier.weight(1f).fillMaxWidth().background(it)) } }
        Text(
            code.uppercase(),
            style = TextStyle(
                color = Color.White,
                fontSize = 17.sp,
                fontWeight = FontWeight.Bold,
                shadow = Shadow(Color.Black, Offset(0f, 1f), blurRadius = 4f),
            ),
        )
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun AddRegion(
    state: OfflineMaps.State,
    propose: String?,
    loading: Boolean,
    error: String?,
    actions: @Composable () -> Unit,
    onBack: () -> Unit,
    onStarted: () -> Unit,
) {
    val context = LocalContext.current
    val regions = state.index?.regions ?: emptyList()
    val countries = regions.map { it.country }.distinct().sorted()
    var country by remember(countries) {
        mutableStateOf(regions.firstOrNull { it.id == propose }?.country ?: countries.firstOrNull() ?: "pl")
    }
    var query by remember { mutableStateOf("") }
    var open by remember { mutableStateOf(propose) }
    Scaffold(
        contentWindowInsets = WindowInsets.safeDrawing,
        topBar = {
            TopAppBar(
                title = { Text(stringResource(R.string.offline_add_title)) },
                navigationIcon = {
                    IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Filled.ArrowBack, contentDescription = stringResource(R.string.action_back)) }
                },
                actions = { actions() },
            )
        },
    ) { padding ->
        LazyColumn(
            Modifier.padding(padding).fillMaxSize(),
            contentPadding = PaddingValues(12.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item {
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    countries.forEach { c -> FlagChip(c, c == country) { country = c; open = null } }
                }
            }
            item {
                OutlinedTextField(
                    value = query,
                    onValueChange = { query = it },
                    leadingIcon = { Icon(Icons.Filled.Search, contentDescription = null) },
                    placeholder = { Text(stringResource(R.string.offline_search)) },
                    singleLine = true,
                    shape = RoundedCornerShape(28.dp),
                    modifier = Modifier.fillMaxWidth(),
                )
            }
            if (loading && regions.isEmpty()) item { Box(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) { CircularProgressIndicator() } }
            if (error != null && regions.isEmpty()) item { Hint(stringResource(R.string.offline_index_failed, error)) }
            val shown = regions
                .filter { r -> if (query.isBlank()) r.country == country else r.name.contains(query.trim(), ignoreCase = true) }
                .sortedBy { it.name }
            items(shown, key = { it.id }) { r ->
                AddRegionCard(state, r, expanded = open == r.id, onClick = { open = if (open == r.id) null else r.id }, onDownload = { layers ->
                    OfflineMaps.download(r, layers) { context.getString(R.string.offline_download_title, r.name, context.getString(it.shortLabel())) }
                    onStarted()
                })
            }
        }
    }
}

@Composable
private fun AddRegionCard(state: OfflineMaps.State, region: OfflineMaps.Region, expanded: Boolean, onClick: () -> Unit, onDownload: (Set<Layer>) -> Unit) {
    val context = LocalContext.current
    val available = Layer.entries.filter { region.pack(it) != null }
    // On the phone and current: nothing to fetch. Ticked by default: what is missing or outdated.
    fun current(l: Layer) = state.installed(region.id, l) && !state.hasUpdate(region.id, l)
    val installedAny = available.any { state.installed(region.id, it) }
    val update = state.hasUpdate(region.id)
    val downloading = state.downloading(region.id)
    var chosen by remember(region.id, state.packs.size) { mutableStateOf(available.filterNot { current(it) }.toSet()) }
    val total = available.sumOf { region.pack(it)!!.size }
    Card(
        onClick = onClick,
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer),
        border = if (expanded) BorderStroke(2.dp, MaterialTheme.colorScheme.primary) else null,
    ) {
        Column(Modifier.padding(12.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                RegionThumbnail(state, region.id, Modifier.size(64.dp))
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(region.name, style = MaterialTheme.typography.titleSmall)
                    Text(
                        stringResource(R.string.offline_area, String.format(java.util.Locale.getDefault(), "%,d", region.areaKm2)),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Column(horizontalAlignment = Alignment.End) {
                    if (!expanded) Text("≈ " + Formatter.formatShortFileSize(context, total), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                    // What the phone already has: downloaded, an update, or a download running.
                    when {
                        downloading -> DownloadBadge(downloadPercent(state, region.id))
                        update -> StatusBadge("↻ " + stringResource(R.string.offline_update), Color(0xFFFFCC80), Color(0xFF3A2F12))
                        installedAny -> StatusBadge("✓ " + stringResource(R.string.offline_status_on_phone), Color(0xFF81C784), Color(0xFF1B3A1F))
                    }
                }
            }
            if (expanded) {
                Spacer(Modifier.height(6.dp))
                available.forEach { layer ->
                    Row(
                        Modifier.fillMaxWidth().clickable { chosen = if (layer in chosen) chosen - layer else chosen + layer },
                        verticalAlignment = Alignment.CenterVertically,
                    ) {
                        Checkbox(checked = layer in chosen, onCheckedChange = { chosen = if (it) chosen + layer else chosen - layer })
                        Column(Modifier.weight(1f)) {
                            Text(stringResource(layer.longLabel()), style = MaterialTheme.typography.bodyMedium)
                            when {
                                state.hasUpdate(region.id, layer) -> Text(stringResource(R.string.offline_layer_update), style = MaterialTheme.typography.bodySmall, color = Color(0xFFFFB74D))
                                state.installed(region.id, layer) -> Text(stringResource(R.string.offline_layer_on_phone), style = MaterialTheme.typography.bodySmall, color = Color(0xFF4CAF50))
                            }
                        }
                        Text(Formatter.formatShortFileSize(context, region.pack(layer)!!.size), style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    }
                }
                val need = chosen.sumOf { region.pack(it)!!.size }
                val free = remember { runCatching { StatFs(OfflineMaps.dir().path).availableBytes }.getOrDefault(0L) }
                Row(Modifier.padding(top = 6.dp)) {
                    Text(stringResource(R.string.offline_needs), style = MaterialTheme.typography.bodySmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
                    Spacer(Modifier.weight(1f))
                    Text(
                        Formatter.formatShortFileSize(context, need) + " · " + Formatter.formatShortFileSize(context, free),
                        style = MaterialTheme.typography.bodySmall,
                        fontWeight = FontWeight.SemiBold,
                        color = if (need > free) MaterialTheme.colorScheme.error else MaterialTheme.colorScheme.onSurface,
                    )
                }
                FilledTonalButton(
                    enabled = chosen.isNotEmpty() && need <= free && !Stealth.blocksNetwork && !downloading,
                    onClick = { onDownload(chosen) },
                    modifier = Modifier.fillMaxWidth().padding(top = 10.dp),
                ) {
                    Icon(androidx.compose.ui.graphics.vector.ImageVector.vectorResource(R.drawable.ic_offline), contentDescription = null, modifier = Modifier.size(ButtonDefaults.IconSize))
                    Spacer(Modifier.width(ButtonDefaults.IconSpacing))
                    Text(stringResource(if (chosen.isNotEmpty() && chosen.all { state.installed(region.id, it) }) R.string.offline_update else R.string.offline_download))
                }
            }
        }
    }
}

/** Share of the region's running downloads already on the phone, 0..100. */
private fun downloadPercent(state: OfflineMaps.State, regionId: String): Int {
    val running = state.packs(regionId).filter { it.progress != null }
    val total = running.sumOf { it.bytes }
    val got = running.sumOf { (it.bytes * (it.progress ?: 0f)).toLong() }
    return if (total > 0) (got * 100 / total).toInt() else 0
}

/** A running download: a small progress bar with the percentage. */
@Composable
private fun DownloadBadge(percent: Int) {
    Row(
        Modifier.padding(top = 4.dp).clip(RoundedCornerShape(6.dp)).background(MaterialTheme.colorScheme.primaryContainer.copy(alpha = 0.4f))
            .padding(horizontal = 7.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        LinearProgressIndicator(progress = { percent / 100f }, modifier = Modifier.width(56.dp))
        Spacer(Modifier.width(6.dp))
        Text("$percent %", style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.primary, maxLines = 1)
    }
}

@Composable
private fun StatusBadge(text: String, color: Color, background: Color) {
    Text(
        text,
        style = MaterialTheme.typography.labelSmall,
        color = color,
        maxLines = 1,
        modifier = Modifier.padding(top = 4.dp).clip(RoundedCornerShape(6.dp)).background(background).padding(horizontal = 7.dp, vertical = 2.dp),
    )
}
