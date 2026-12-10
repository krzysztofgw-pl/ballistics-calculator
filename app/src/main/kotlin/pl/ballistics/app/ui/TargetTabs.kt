package pl.ballistics.app.ui

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Add
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.Delete
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material3.Icon
import androidx.compose.material3.LocalContentColor
import androidx.compose.material3.LocalTextStyle
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ScrollableTabRow
import androidx.compose.material3.Surface
import androidx.compose.material3.Tab
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.IntRect
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Popup
import androidx.compose.ui.window.PopupPositionProvider
import androidx.compose.ui.window.PopupProperties
import pl.ballistics.app.R
import pl.ballistics.app.data.SavedTarget

/**
 * The range card as sub-tabs: free entry, each saved target, and one to save the current values
 * as a new target.
 *
 * Tapping the open target shows a small strip next to it, on the side away from the main tabs
 * ([actionsAbove] when the sub-tabs sit at the bottom): Rename turns the chip itself into a text
 * field, and Delete asks again in place, the red Delete taking Rename's spot and Cancel taking
 * Delete's, so a double tap on Delete cancels instead of deleting.
 */
@Composable
fun TargetTabs(
    targets: List<SavedTarget>,
    activeId: String?,
    onSelect: (String?) -> Unit,
    onAdd: (String) -> Unit,
    onRename: (String, String) -> Unit,
    onDelete: (String) -> Unit,
    actionsAbove: Boolean = true,
    onRenaming: (Boolean) -> Unit = {},
) {
    var actionsFor by remember { mutableStateOf<String?>(null) }
    var confirmDelete by remember { mutableStateOf(false) }
    var renaming by remember { mutableStateOf<String?>(null) }
    val selected = targets.indexOfFirst { it.id == activeId }.let { if (it < 0) 0 else it + 1 }
    val newName = stringResource(R.string.target_default_name, targets.size + 1)

    // Another target, or one deleted elsewhere (sync), closes the strip and the field.
    LaunchedEffect(activeId) {
        if (actionsFor != activeId) actionsFor = null
        if (renaming != activeId) renaming = null
    }
    LaunchedEffect(actionsFor) { if (actionsFor == null) confirmDelete = false }
    LaunchedEffect(renaming) { onRenaming(renaming != null) }

    ScrollableTabRow(selectedTabIndex = selected, edgePadding = 8.dp) {
        Tab(selected = selected == 0, onClick = { onSelect(null) }, text = { Text(stringResource(R.string.target_free)) })
        targets.forEach { t ->
            val open = t.id == activeId
            Tab(
                selected = open,
                onClick = {
                    when {
                        !open -> onSelect(t.id)
                        renaming == t.id -> Unit
                        else -> actionsFor = if (actionsFor == t.id) null else t.id
                    }
                },
                text = {
                    Text(t.name.ifBlank { newName })
                    // The field lies exactly over the chip's name in a layer of its own: a text field
                    // inside the scrolling tab row keeps the row measuring frame after frame.
                    if (renaming == t.id) {
                        RenameField(
                            initial = t.name.ifBlank { newName },
                            onDone = { name ->
                                if (name.isNotBlank() && name != t.name) onRename(t.id, name)
                                renaming = null
                            },
                        )
                    }
                    if (actionsFor == t.id && renaming == null) {
                        TargetActions(
                            above = actionsAbove,
                            confirmDelete = confirmDelete,
                            onRename = { actionsFor = null; renaming = t.id },
                            onAskDelete = { confirmDelete = true },
                            onDelete = { actionsFor = null; onDelete(t.id) },
                            onCancel = { confirmDelete = false },
                            onDismiss = { actionsFor = null },
                        )
                    }
                },
            )
        }
        Tab(
            selected = false,
            onClick = { onAdd(newName) },
            icon = { Icon(Icons.Filled.Add, stringResource(R.string.action_add_target)) },
        )
    }
}

/**
 * The chip's name as a text field over the chip, all selected so typing replaces it.
 * Done, Back or a tap anywhere else saves; an emptied name keeps the old one.
 */
@Composable
private fun RenameField(initial: String, onDone: (String) -> Unit) {
    var value by remember { mutableStateOf(TextFieldValue(initial, TextRange(0, initial.length))) }
    val focus = remember { FocusRequester() }
    var finished by remember { mutableStateOf(false) }
    val finish: () -> Unit = { if (!finished) { finished = true; onDone(value.text.trim()) } }
    LaunchedEffect(Unit) { focus.requestFocus() }
    Popup(
        popupPositionProvider = OverChipPosition,
        onDismissRequest = finish,
        properties = PopupProperties(focusable = true, dismissOnClickOutside = true, dismissOnBackPress = true),
    ) {
        RenameBox(value, { value = it }, finish, Modifier.focusRequester(focus))
    }
}

/** The name's text field, outlined in the chip's colour. */
@Composable
internal fun RenameBox(value: TextFieldValue, onValueChange: (TextFieldValue) -> Unit, onDone: () -> Unit, modifier: Modifier = Modifier) {
    val color = LocalContentColor.current
    Surface(color = MaterialTheme.colorScheme.surface, contentColor = color, shape = RoundedCornerShape(8.dp)) {
        BasicTextField(
            value = value,
            onValueChange = onValueChange,
            singleLine = true,
            textStyle = LocalTextStyle.current.copy(color = color),
            cursorBrush = SolidColor(color),
            keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences, imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { onDone() }),
            modifier = modifier
                .testTag("targetRename")
                .width(IntrinsicSize.Max)
                .widthIn(min = 64.dp, max = 220.dp)
                .border(1.dp, color, RoundedCornerShape(8.dp))
                .padding(horizontal = 8.dp, vertical = 6.dp),
        )
    }
}

/** Centred on the chip's name. */
private object OverChipPosition : PopupPositionProvider {
    override fun calculatePosition(anchorBounds: IntRect, windowSize: IntSize, layoutDirection: LayoutDirection, popupContentSize: IntSize): IntOffset {
        val x = (anchorBounds.center.x - popupContentSize.width / 2).coerceIn(0, (windowSize.width - popupContentSize.width).coerceAtLeast(0))
        val y = anchorBounds.center.y - popupContentSize.height / 2
        return IntOffset(x, y.coerceIn(0, (windowSize.height - popupContentSize.height).coerceAtLeast(0)))
    }
}

/** Rename and Delete beside the open chip; Delete turns into a red confirm with Cancel. */
@Composable
private fun TargetActions(
    above: Boolean,
    confirmDelete: Boolean,
    onRename: () -> Unit,
    onAskDelete: () -> Unit,
    onDelete: () -> Unit,
    onCancel: () -> Unit,
    onDismiss: () -> Unit,
) {
    val gap = with(LocalDensity.current) { 6.dp.roundToPx() }
    Popup(
        popupPositionProvider = ChipPopupPosition(above, gap),
        onDismissRequest = onDismiss,
        // Not focusable: a tap on another chip or on the target still lands there and closes the strip.
        properties = PopupProperties(focusable = false, dismissOnClickOutside = true),
    ) {
        ActionStrip(confirmDelete, onRename, onAskDelete, onDelete, onCancel)
    }
}

/** The strip itself: Rename and Delete, or the red Delete and Cancel while it asks again. */
@Composable
internal fun ActionStrip(confirmDelete: Boolean, onRename: () -> Unit, onAskDelete: () -> Unit, onDelete: () -> Unit, onCancel: () -> Unit) {
    Surface(
        shape = RoundedCornerShape(16.dp),
        color = MaterialTheme.colorScheme.secondaryContainer,
        shadowElevation = 4.dp,
        tonalElevation = 2.dp,
    ) {
        Row(Modifier.padding(4.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
            if (confirmDelete) {
                ActionButton(Icons.Filled.Delete, stringResource(R.string.action_delete), danger = true, onClick = onDelete)
                ActionButton(Icons.Filled.Close, stringResource(R.string.action_cancel), onClick = onCancel)
            } else {
                ActionButton(Icons.Filled.Edit, stringResource(R.string.action_rename), onClick = onRename)
                ActionButton(Icons.Filled.Delete, stringResource(R.string.action_delete), onClick = onAskDelete)
            }
        }
    }
}

/** Icon over a short label. */
@Composable
private fun ActionButton(icon: ImageVector, label: String, danger: Boolean = false, onClick: () -> Unit) {
    val container = if (danger) MaterialTheme.colorScheme.error else Color.Transparent
    val content = if (danger) MaterialTheme.colorScheme.onError else MaterialTheme.colorScheme.onSecondaryContainer
    Surface(onClick = onClick, shape = RoundedCornerShape(12.dp), color = container, contentColor = content) {
        Column(
            Modifier.widthIn(min = 64.dp).padding(horizontal = 10.dp, vertical = 6.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Icon(icon, contentDescription = null)
            Text(label, style = MaterialTheme.typography.labelMedium)
        }
    }
}

/** Centred on the chip, just above or below it, kept on screen. */
private class ChipPopupPosition(private val above: Boolean, private val gap: Int) : PopupPositionProvider {
    override fun calculatePosition(anchorBounds: IntRect, windowSize: IntSize, layoutDirection: LayoutDirection, popupContentSize: IntSize): IntOffset {
        // The anchor is the chip's label; step out past the tab's own height.
        val x = (anchorBounds.center.x - popupContentSize.width / 2).coerceIn(0, (windowSize.width - popupContentSize.width).coerceAtLeast(0))
        val y = if (above) anchorBounds.top - popupContentSize.height - gap * 3 else anchorBounds.bottom + gap * 3
        return IntOffset(x, y.coerceIn(0, (windowSize.height - popupContentSize.height).coerceAtLeast(0)))
    }
}
