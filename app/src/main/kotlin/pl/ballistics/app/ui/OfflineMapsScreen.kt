package pl.ballistics.app.ui

import android.os.StatFs
import android.widget.Toast
import android.text.format.Formatter
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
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
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.Shadow
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.res.vectorResource
import androidx.compose.ui.text.TextStyle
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
        LazyColumn(
            Modifier.padding(padding).fillMaxSize(),
            contentPadding = PaddingValues(12.dp, 12.dp, 12.dp, 88.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item { StorageCard(state) }
            if (Stealth.blocksNetwork) item { Hint(stringResource(R.string.offline_stealth)) }
            if (regionIds.isEmpty()) item { Hint(stringResource(R.string.offline_empty)) }
            items(regionIds, key = { it }) { id -> InstalledRegion(state, id) }
        }
    }
}

@Composable
private fun Hint(text: String) {
    Text(text, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant, modifier = Modifier.padding(4.dp))
}

/** Space used by the maps against what is free. */
@Composable
private fun StorageCard(state: OfflineMaps.State) {
    val context = LocalContext.current
    val used = state.packs.filter { it.progress == null }.sumOf { it.bytes }
    val stat = remember(state) { runCatching { StatFs(OfflineMaps.dir().path) }.getOrNull() }
    val free = stat?.availableBytes ?: 0L
    val total = stat?.totalBytes ?: 0L
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)) {
        Column(Modifier.padding(12.dp).fillMaxWidth()) {
            Row {
                Text(stringResource(R.string.offline_on_phone), style = MaterialTheme.typography.bodyMedium)
                Spacer(Modifier.weight(1f))
                Text(Formatter.formatShortFileSize(context, used), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
            }
            if (total > 0) {
                val usedByOthers = (total - free - used).coerceAtLeast(0)
                Row(Modifier.padding(vertical = 8.dp).fillMaxWidth().height(8.dp).clip(RoundedCornerShape(4.dp)).background(MaterialTheme.colorScheme.surfaceContainerHighest)) {
                    if (used > 0) Box(Modifier.weight(maxOf(used.toFloat() / total, 0.005f)).fillMaxSize().background(MaterialTheme.colorScheme.primary))
                    if (usedByOthers > 0) Box(Modifier.weight(usedByOthers.toFloat() / total).fillMaxSize().background(MaterialTheme.colorScheme.outline))
                    if (free > 0) Spacer(Modifier.weight(free.toFloat() / total))
                }
            }
            Text(
                stringResource(R.string.offline_free, Formatter.formatShortFileSize(context, free)),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
        }
    }
}

@Composable
private fun InstalledRegion(state: OfflineMaps.State, id: String) {
    val context = LocalContext.current
    val region = state.index?.regions?.firstOrNull { it.id == id }
    val packs = state.packs(id)
    val running = packs.filter { it.progress != null }
    val done = packs.filter { it.progress == null }
    var menu by remember { mutableStateOf(false) }
    var confirmDelete by remember { mutableStateOf(false) }
    val name = region?.name ?: id
    Card(colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surfaceContainer)) {
        Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            RegionThumbnail(state, id, Modifier.size(64.dp))
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(name, style = MaterialTheme.typography.titleSmall)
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
                    Text(
                        "↻ " + stringResource(R.string.offline_update),
                        style = MaterialTheme.typography.labelSmall,
                        color = Color(0xFFFFCC80),
                        modifier = Modifier.padding(top = 4.dp).clip(RoundedCornerShape(6.dp)).background(Color(0xFF3A2F12))
                            .clickable { region?.let { r -> update(context, r, done.map { it.layer }.toSet()) } }
                            .padding(horizontal = 7.dp, vertical = 1.dp),
                    )
                }
            }
            Column(horizontalAlignment = Alignment.End) {
                if (running.isEmpty()) {
                    Text(Formatter.formatShortFileSize(context, done.sumOf { it.bytes }), style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold)
                }
                Box {
                    if (running.any { !it.failed }) {
                        IconButton(onClick = { OfflineMaps.cancel(id) }) { Icon(Icons.Filled.Close, contentDescription = stringResource(R.string.offline_cancel)) }
                    } else {
                        IconButton(onClick = { menu = true }) { Icon(Icons.Filled.MoreVert, contentDescription = stringResource(R.string.offline_more)) }
                    }
                    DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                        if (region != null && !Stealth.blocksNetwork) {
                            DropdownMenuItem(
                                text = { Text(stringResource(R.string.offline_update)) },
                                onClick = { menu = false; update(context, region, done.map { it.layer }.toSet().ifEmpty { running.map { it.layer }.toSet() }) },
                            )
                        }
                        DropdownMenuItem(text = { Text(stringResource(R.string.action_delete)) }, onClick = { menu = false; confirmDelete = true })
                    }
                }
            }
        }
    }
    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text(stringResource(R.string.offline_delete_prompt, name)) },
            confirmButton = { FilledTonalButton(onClick = { confirmDelete = false; OfflineMaps.delete(id) }) { Text(stringResource(R.string.action_delete)) } },
            dismissButton = { FilledTonalButton(onClick = { confirmDelete = false }) { Text(stringResource(R.string.action_cancel)) } },
        )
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
