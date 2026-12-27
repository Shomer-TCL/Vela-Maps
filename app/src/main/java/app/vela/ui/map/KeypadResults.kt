package app.vela.ui.map

import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.vela.R
import app.vela.core.model.Place
import app.vela.ui.SheetPalette
import app.vela.ui.VelaMenu
import app.vela.ui.item
import app.vela.ui.dpadLongClick
import app.vela.ui.dpadHighlight
import app.vela.ui.formatDistance
import app.vela.ui.icons.Sym

/** Hoisted in MapScreen: a result detail may unmount its list, but not the selected identity. */
internal class KeypadResultMemory(var placeId: String? = null)

@OptIn(androidx.compose.foundation.ExperimentalFoundationApi::class)
@Composable
internal fun KeypadResultRow(
    place: Place,
    dark: Boolean,
    selected: Boolean?,
    restore: Boolean,
    memory: KeypadResultMemory,
    onFocusAcquired: () -> Unit,
    onDirections: (() -> Unit)?,
    onCall: (() -> Unit)?,
    onShare: (() -> Unit)?,
    onPick: () -> Unit,
    onLongPress: (() -> Unit)?,
) {
    var actions by remember(place.id) { mutableStateOf(false) }
    val openRow = { memory.placeId = place.id; onPick() }
    val hold: (() -> Unit)? = onLongPress ?: if (onDirections != null || onCall != null || onShare != null) ({ actions = true }) else null
    val requester = remember { FocusRequester() }
    var landed by remember { mutableStateOf(false) }
    // Restore only the target captured when this list was opened. Changing focus while navigating
    // does not change [restore], so it cannot restart a request or pull focus away.
    LaunchedEffect(restore) {
        if (restore) repeat(12) {
            if (landed) return@LaunchedEffect
            runCatching { requester.requestFocus() }
            kotlinx.coroutines.delay(40)
        }
    }
    val ink = SheetPalette.ink(dark)
    val dim = SheetPalette.dim(dark)
    Row(
        Modifier.fillMaxWidth()
            .then(if (selected == true) Modifier.background(MaterialTheme.colorScheme.primaryContainer) else Modifier)
            .focusRequester(requester)
            .onFocusChanged {
                if (it.isFocused) {
                    landed = true
                    memory.placeId = place.id
                    onFocusAcquired()
                }
            }
            .dpadHighlight(RoundedCornerShape(5.dp))
            .then(if (hold != null) Modifier.dpadLongClick(onClick = openRow, onLongClick = hold) else Modifier)
            .combinedClickable(onClick = openRow, onLongClick = hold)
            .heightIn(min = 46.dp)
            .padding(horizontal = 7.dp, vertical = 5.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (selected != null) {
            Icon(if (selected) Sym.CheckCircle else Sym.Check, contentDescription = null, modifier = Modifier.size(17.dp).padding(end = 3.dp), tint = ink)
        }
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(1.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(place.name, Modifier.weight(1f), color = ink, style = MaterialTheme.typography.bodyMedium,
                    fontWeight = FontWeight.SemiBold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                place.distanceMeters?.let {
                    Text(formatDistance(it), color = ink, modifier = Modifier.padding(start = 4.dp),
                        style = MaterialTheme.typography.labelSmall, maxLines = 1)
                }
            }
            val secondary = place.address?.takeIf { it.isNotBlank() } ?: place.category
            secondary?.let { Text(it, color = dim, style = MaterialTheme.typography.bodySmall,
                maxLines = 1, overflow = TextOverflow.Ellipsis) }
            val status = when {
                place.permanentlyClosed -> stringResource(R.string.place_permanently_closed)
                place.temporarilyClosed -> stringResource(R.string.place_temporarily_closed)
                else -> place.statusText
            }
            val info = listOfNotNull(status, place.rating?.let { "%.1f ★".format(java.util.Locale.US, it) }, place.priceText)
            if (info.isNotEmpty()) Text(info.joinToString(" · "), color = dim, style = MaterialTheme.typography.labelSmall,
                maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
        if (hold != null && onLongPress == null) {
            VelaMenu(expanded = actions, onDismissRequest = { actions = false }) {
                item(stringResource(R.string.keypad_details)) { actions = false; openRow() }
                onDirections?.let { fn -> item(stringResource(R.string.place_directions)) { actions = false; fn() } }
                onCall?.let { fn -> item(stringResource(R.string.place_call)) { actions = false; fn() } }
                onShare?.let { fn -> item(stringResource(R.string.place_share)) { actions = false; fn() } }
            }
        }
    }
    HorizontalDivider(color = dim.copy(alpha = 0.24f))
}

@Composable
internal fun KeypadResultFilterBar(
    offline: Boolean, searching: Boolean, dark: Boolean, layers: MapLayers?, localList: Boolean,
    businessFilters: Boolean, openOnly: Boolean, sortMode: Int, minRating: Double,
    priceMax: Int, accessibleOnly: Boolean, onOpenOnly: (Boolean) -> Unit, onSort: (Int) -> Unit,
    onRating: (Double) -> Unit, onPrice: (Int) -> Unit, onAccessible: (Boolean) -> Unit,
) {
    var open by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth().padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Text(stringResource(when {
            searching -> R.string.keypad_search_loading_status
            localList -> R.string.mapscreen_section_saved
            offline -> R.string.keypad_search_offline_status
            else -> R.string.keypad_search_online_status
        }), style = MaterialTheme.typography.labelSmall, color = SheetPalette.dim(dark),
            maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f).padding(start = 2.dp))
        Box {
            TextButton(onClick = { open = true }, modifier = Modifier.dpadHighlight(RoundedCornerShape(6.dp))) {
                Text(stringResource(R.string.keypad_result_filters), style = MaterialTheme.typography.labelSmall)
            }
            VelaMenu(expanded = open, onDismissRequest = { open = false }) {
                layers?.let {
                    it.names.forEach { name ->
                        item((if (name in it.hidden) "☐ " else "☑ ") + name) { it.onToggle(name); open = false }
                    }
                }
                if (businessFilters) {
                    item((if (openOnly) "☑ " else "☐ ") + stringResource(R.string.mapscreen_filter_open_now)) {
                        onOpenOnly(!openOnly); open = false
                    }
                    item((if (accessibleOnly) "☑ " else "☐ ") + stringResource(R.string.mapscreen_filter_accessible)) {
                        onAccessible(!accessibleOnly); open = false
                    }
                    listOf(R.string.mapscreen_sort_relevance, R.string.mapscreen_sort_rating_item, R.string.mapscreen_sort_distance_item)
                        .forEachIndexed { i, label ->
                            item((if (sortMode == i) "☑ " else "☐ ") + stringResource(label)) { onSort(i); open = false }
                        }
                    item(stringResource(R.string.mapscreen_filter_any_rating)) { onRating(0.0); open = false }
                    listOf(3.5, 4.0, 4.5).forEach { rating ->
                        item((if (minRating == rating) "☑ " else "") + "$rating+ ★") { onRating(rating); open = false }
                    }
                    item(stringResource(R.string.mapscreen_filter_any_price)) { onPrice(0); open = false }
                    (1..4).forEach { level ->
                        item((if (priceMax == level) "☑ " else "") + "≤ " + "$".repeat(level)) { onPrice(level); open = false }
                    }
                }
            }
        }
    }
    HorizontalDivider()
}
