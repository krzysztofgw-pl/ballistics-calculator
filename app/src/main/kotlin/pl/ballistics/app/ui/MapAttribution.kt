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

/** The attributions of the style's sources as shown now (HTML), without repeats. */
fun mapAttributions(map: MapLibreMap?): List<String> {
    val found = map?.style?.sources.orEmpty()
        .mapNotNull { runCatching { it.attribution }.getOrNull()?.trim()?.takeIf(String::isNotEmpty) }
        .distinct()
    return found.ifEmpty { MapStyles.FALLBACK_ATTRIBUTION }
}

@Composable
fun MapAttributionDialog(attributions: List<String>, onDismiss: () -> Unit) {
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text(stringResource(R.string.map_attribution)) },
        text = { MapAttributionList(attributions) },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.action_close)) } },
    )
}

/** The credits, links underlined in the text colour (no accent hue), then the map engine. */
@Composable
fun MapAttributionList(attributions: List<String>) {
    val links = TextLinkStyles(SpanStyle(color = MaterialTheme.colorScheme.onSurface, textDecoration = TextDecoration.Underline))
    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        attributions.forEach { html ->
            Text(AnnotatedString.fromHtml(html, linkStyles = links), style = MaterialTheme.typography.bodyMedium)
        }
        HorizontalDivider()
        Text(
            AnnotatedString.fromHtml(stringResource(R.string.map_attribution_engine), linkStyles = links),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
        )
    }
}
