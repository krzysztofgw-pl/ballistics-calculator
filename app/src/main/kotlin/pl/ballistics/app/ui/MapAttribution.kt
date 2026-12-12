package pl.ballistics.app.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.HorizontalDivider
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextLinkStyles
import androidx.compose.ui.text.fromHtml
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.unit.dp
import org.maplibre.android.maps.MapLibreMap
import pl.ballistics.app.R
import pl.ballistics.app.data.MapStyles

/**
 * The map's (i): our own button and dialog in place of MapLibre's, whose teal tint vanished on the
 * photo layer and whose dialog listed only the linked parts of the attributions (so the plain-text
 * imagery credits never showed).
 */
@Composable
fun MapAttributionButton(onClick: () -> Unit, modifier: Modifier = Modifier) {
    Surface(
        onClick = onClick,
        modifier = modifier.size(32.dp),
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surfaceContainerHigh.copy(alpha = 0.85f),
        contentColor = MaterialTheme.colorScheme.onSurface,
    ) {
        Icon(
            Icons.Outlined.Info,
            contentDescription = stringResource(R.string.map_attribution),
            modifier = Modifier.padding(6.dp),
        )
    }
}

/** One credit (HTML) and whether it belongs to a downloaded pack rather than the online tiles. */
data class MapCredit(val html: String, val offline: Boolean)

/** The attributions of the style's sources as shown now, without repeats; online ones first. */
fun mapAttributions(map: MapLibreMap?): List<MapCredit> {
    val found = map?.style?.sources.orEmpty()
        .mapNotNull { source ->
            val html = runCatching { source.attribution }.getOrNull()?.trim()?.takeIf(String::isNotEmpty) ?: return@mapNotNull null
            // Downloaded packs are the sources MapStyles names "photo-<region>" and "map-<region>".
            MapCredit(html, source.id.startsWith("photo-") || source.id.startsWith("map-"))
        }
        .distinct()
        .sortedBy { it.offline }
    return found.ifEmpty { MapStyles.FALLBACK_ATTRIBUTION.map { MapCredit(it, offline = false) } }
}

@Composable
fun MapAttributionDialog(attributions: List<MapCredit>, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.map_attribution)) },
        text = { MapAttributionList(attributions) },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_close)) } },
    )
}

/** The credits, links underlined in the text colour (no accent hue), then the map engine. */
@Composable
fun MapAttributionList(attributions: List<MapCredit>) {
    val links = TextLinkStyles(SpanStyle(color = MaterialTheme.colorScheme.onSurface, textDecoration = TextDecoration.Underline))
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        // A small "online" / "offline" over each credit when both kinds are on the map.
        val tagged = attributions.any { it.offline }
        attributions.forEach { credit ->
            Column {
                if (tagged) {
                    Text(
                        stringResource(if (credit.offline) R.string.map_credit_offline else R.string.map_credit_online),
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                    )
                }
                Text(AnnotatedString.fromHtml(credit.html, linkStyles = links), style = MaterialTheme.typography.bodyMedium)
            }
        }
        HorizontalDivider()
        Text(
            AnnotatedString.fromHtml(stringResource(R.string.map_attribution_engine), linkStyles = links),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
