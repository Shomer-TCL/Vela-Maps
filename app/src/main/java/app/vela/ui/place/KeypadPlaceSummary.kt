package app.vela.ui.place

import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.vela.R
import app.vela.core.model.Place
import app.vela.core.model.fullAddress
import app.vela.ui.*
import app.vela.ui.map.coversMap
import app.vela.ui.theme.isAppInDarkTheme

/**
 * A short, dedicated page on small keypad screens. No providers are called here; all actions
 * delegate to the same VM callbacks and preserve the full native details sheet on demand.
 */
@Composable
internal fun KeypadPlaceSummary(
    place: Place,
    loading: Boolean,
    marked: Boolean,
    onDirections: () -> Unit,
    onStart: (() -> Unit)?,
    onClose: () -> Unit,
    onDetails: () -> Unit,
    onToggleSave: () -> Unit,
    onStreetView: () -> Unit,
    onClearParking: () -> Unit,
    modifier: Modifier = Modifier,
) {
    val context = LocalContext.current
    val dark = isAppInDarkTheme()
    val ink = SheetPalette.ink(dark)
    var previewMap by remember(place.id) { mutableStateOf(false) }
    var actionsOpen by remember(place.id) { mutableStateOf(false) }
    val parking = place.id.startsWith("parking:")
    val configuration = LocalConfiguration.current
    val allScroll = configuration.fontScale >= 1.4f || configuration.screenHeightDp <= 235
    Surface(
        color = SheetPalette.bg(dark),
        contentColor = ink,
        modifier = modifier.coversMap().fillMaxWidth().then(if (previewMap) Modifier else Modifier.fillMaxSize()),
    ) {
        Column(Modifier.navigationBarsPadding().then(if (previewMap) Modifier else Modifier.statusBarsPadding())
            .then(if (allScroll && !previewMap) Modifier.verticalScroll(rememberScrollState()) else Modifier).padding(6.dp)) {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Text(place.name, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold,
                    maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                TextButton(onClick = onClose, modifier = Modifier.dpadHighlight(RoundedCornerShape(6.dp))) {
                    Text(stringResource(R.string.place_close))
                }
            }
            if (!previewMap) Column(Modifier.then(if (allScroll) Modifier else Modifier.weight(1f).verticalScroll(rememberScrollState())).padding(horizontal = 2.dp)) {
                place.fullAddress()?.takeIf { it.isNotBlank() }?.let {
                    Text(it, style = MaterialTheme.typography.bodyMedium, color = ink)
                }
                val meta = listOfNotNull(place.distanceMeters?.let { formatDistance(it) }, place.category,
                    place.rating?.let { "%.1f ★".format(java.util.Locale.US, it) })
                if (meta.isNotEmpty()) Text(meta.joinToString(" · "), style = MaterialTheme.typography.bodySmall,
                    color = SheetPalette.dim(dark), modifier = Modifier.padding(top = 3.dp))
                val status = when {
                    place.permanentlyClosed -> stringResource(R.string.place_permanently_closed)
                    place.temporarilyClosed -> stringResource(R.string.place_temporarily_closed)
                    else -> place.statusText
                }
                status?.let { Text(it, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.Medium,
                    modifier = Modifier.padding(top = 4.dp)) }
                if (loading) Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 5.dp)) {
                    CircularProgressIndicator(Modifier.size(16.dp), strokeWidth = 2.dp)
                    Text(stringResource(R.string.keypad_place_loading), modifier = Modifier.padding(start = 5.dp), style = MaterialTheme.typography.bodySmall)
                }
            }
            // The primary action stays visible while long addresses and large text scroll above.
            val directionsFocus = remember { FocusRequester() }
            var landed by remember { mutableStateOf(false) }
            LaunchedEffect(place.id) {
                repeat(15) {
                    if (landed) return@LaunchedEffect
                    runCatching { directionsFocus.requestFocus() }
                    kotlinx.coroutines.delay(40)
                }
            }
            Button(
                onClick = onDirections,
                modifier = Modifier.fillMaxWidth().focusRequester(directionsFocus)
                    .onFocusChanged { if (it.isFocused) landed = true }
                    .dpadHighlight(RoundedCornerShape(8.dp)),
                shape = RoundedCornerShape(8.dp),
            ) { Text(stringResource(R.string.place_directions)) }
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                OutlinedButton(onClick = { previewMap = !previewMap }, shape = RoundedCornerShape(8.dp),
                    modifier = Modifier.weight(1f).dpadHighlight(RoundedCornerShape(8.dp))) {
                    Text(stringResource(if (previewMap) R.string.keypad_details else R.string.keypad_show_map),
                        maxLines = 2, overflow = TextOverflow.Ellipsis)
                }
                Box(Modifier.weight(1f)) {
                    OutlinedButton(onClick = { actionsOpen = true }, shape = RoundedCornerShape(8.dp),
                        modifier = Modifier.fillMaxWidth().dpadHighlight(RoundedCornerShape(8.dp))) {
                        Text(stringResource(R.string.keypad_place_actions), maxLines = 2, overflow = TextOverflow.Ellipsis)
                    }
                    VelaMenu(expanded = actionsOpen, onDismissRequest = { actionsOpen = false }) {
                        item(stringResource(R.string.keypad_details)) { actionsOpen = false; onDetails() }
                        if (onStart != null && !parking) item(stringResource(R.string.place_start)) { actionsOpen = false; onStart() }
                        if (parking) item(stringResource(R.string.place_clear_parking)) { actionsOpen = false; onClearParking() }
                        place.phone?.let { phone -> item(stringResource(R.string.place_call)) {
                            actionsOpen = false
                            val dialable = "tel:" + phone.filter { it.isDigit() || it == '+' }
                            runCatching { context.startActivity(Intent(Intent.ACTION_DIAL, Uri.parse(dialable))) }
                        } }
                        if (!HideExternalLinks.on.value) {
                            place.website?.let { site -> item(stringResource(R.string.place_website)) {
                                actionsOpen = false; runCatching { context.startActivity(Intent(Intent.ACTION_VIEW, Uri.parse(site))) }
                            } }
                        }
                        item(stringResource(if (marked) R.string.place_saved else R.string.place_save)) {
                            actionsOpen = false; onToggleSave()
                        }
                        item(stringResource(R.string.place_share)) { actionsOpen = false; sharePlace(context, place) }
                        if (!GoogleFree.on.value) item(stringResource(R.string.place_street_view)) {
                            actionsOpen = false; onStreetView()
                        }
                    }
                }
            }
        }
    }
}
