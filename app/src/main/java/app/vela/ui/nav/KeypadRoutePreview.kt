package app.vela.ui.nav

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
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
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.vela.R
import app.vela.core.model.Route
import app.vela.core.model.TravelMode
import app.vela.ui.VelaMenu
import app.vela.ui.dpadClickable
import app.vela.ui.dpadHighlight
import app.vela.ui.dpadModeAutoFocus
import app.vela.ui.formatArrivalClock
import app.vela.ui.formatDistance
import app.vela.ui.formatDuration
import app.vela.ui.icons.Sym
import app.vela.ui.item
import app.vela.ui.map.MapUiState
import app.vela.ui.map.MapViewModel
import app.vela.ui.map.coversMap
import app.vela.ui.place.routeTollText
import kotlin.math.roundToInt

/**
 * One keypad-first route preview instead of an endpoint card plus a tall options sheet.
 * The complete planner remains available via More options, including transit, stop editing,
 * schedule, route saving/sharing and avoidance. The touch planner is not changed.
 */
@Composable
fun KeypadRoutePreview(
    state: MapUiState,
    vm: MapViewModel,
    onStartNav: () -> Unit,
    onFullPlanner: () -> Unit,
    modifier: Modifier = Modifier,
    onCollapsedChange: (Boolean) -> Unit = {},
    minimizeTick: Int = 0,
) {
    var collapsed by remember { mutableStateOf(false) }
    var modeMenu by remember { mutableStateOf(false) }
    var alternatives by remember { mutableStateOf(false) }
    val route = state.activeRoute?.takeIf { !state.routePlanning && keypadRouteMetricsValid(it) }
    val canStart = route != null && state.travelMode != TravelMode.TRANSIT
    // Focus an available primary action on entry, but do not steal focus when a request
    // completes while the person is editing the From/To fields.
    val firstStart = remember { canStart }
    val mode = state.travelMode
    val origin = if (state.directionsReversed)
        state.selected?.name ?: stringResource(R.string.mapscreen_place)
    else state.directionsOrigin?.name ?: stringResource(R.string.mapscreen_your_location)
    val destination = if (state.directionsReversed)
        state.directionsOrigin?.name ?: stringResource(R.string.mapscreen_your_location)
    else state.selected?.name ?: stringResource(R.string.mapscreen_destination)
    val activeIndex = route?.let { r -> state.routes.indexOfFirst { it === r } } ?: -1
    val shape = RoundedCornerShape(10.dp)
    LaunchedEffect(collapsed) { onCollapsedChange(collapsed) }
    // A pan on the preview map requests the collapsed panel; a prior tick (from an earlier
    // preview) must not collapse a brand new trip.
    val initialTick = remember { minimizeTick }
    LaunchedEffect(minimizeTick) { if (minimizeTick != initialTick) collapsed = true }
    Card(
        modifier = modifier.coversMap().fillMaxWidth(),
        shape = RoundedCornerShape(topStart = 14.dp, topEnd = 14.dp),
        colors = CardDefaults.cardColors(containerColor = MaterialTheme.colorScheme.surface),
        elevation = CardDefaults.cardElevation(defaultElevation = 4.dp),
    ) {
        Column(Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 4.dp)) {
            if (!collapsed) {
                // Scroll the optional body, not the primary Start/Map controls. A larger font
                // scale can therefore never push Start behind the bottom edge.
                Column(
                    Modifier.fillMaxWidth()
                        .heightIn(max = (LocalConfiguration.current.screenHeightDp * 0.58f).dp)
                        .verticalScroll(rememberScrollState()),
                ) {
                    PreviewRow(
                        label = stringResource(R.string.keypad_route_from),
                        value = origin,
                        modifier = if (!firstStart) Modifier.dpadModeAutoFocus() else Modifier,
                        onClick = if (state.directionsReversed) vm::beginPickDestination else vm::beginPickOrigin,
                    )
                    PreviewRow(
                        label = stringResource(R.string.keypad_route_to),
                        value = destination,
                        onClick = if (state.directionsReversed) vm::beginPickOrigin else vm::beginPickDestination,
                    )
                    val stops = state.directionsWaypoints.size
                    if (stops > 0) {
                        PreviewRow(
                            label = stringResource(R.string.stops_edit),
                            value = pluralStringResource(R.plurals.keypad_route_stops, stops, stops),
                            onClick = vm::openStopsEditor,
                        )
                    }
                    Box {
                        PreviewRow(
                            label = stringResource(R.string.keypad_route_mode),
                            value = modeLabel(mode),
                            onClick = { modeMenu = true },
                        )
                        VelaMenu(expanded = modeMenu, onDismissRequest = { modeMenu = false }) {
                            listOf(TravelMode.DRIVE, TravelMode.TRANSIT, TravelMode.WALK, TravelMode.BICYCLE).forEach { option ->
                                val name = listOfNotNull(modeLabel(option), state.modeEtas[option]).joinToString(" · ")
                                item(if (option == mode) stringResource(R.string.keypad_route_selected, name) else name) {
                                    modeMenu = false
                                    vm.setTravelMode(option)
                                }
                            }
                        }
                    }
                    if (route != null) {
                        val duration = route.durationInTrafficSeconds ?: route.durationSeconds
                        val summary = stringResource(R.string.keypad_route_figures, formatDuration(duration), formatDistance(route.distanceMeters))
                        // One row opens all alternatives; each choice clearly says how much
                        // longer it takes, and known toll/offline flags stay visible.
                        Box {
                            PreviewRow(
                                label = if (state.routes.size > 1) stringResource(R.string.exp_chooser_alts_title) else stringResource(R.string.keypad_route_route),
                                value = summary,
                                detail = listOfNotNull(
                                    route.savedName ?: route.summary?.takeIf { it.isNotBlank() },
                                    routeDifferenceLabel(route, state.routes),
                                    if (route.offline) stringResource(R.string.place_route_offline) else null,
                                    if (route.avoidNotHonored) stringResource(R.string.keypad_route_avoid_warning) else null,
                                    if (route.tolls != null || mode == TravelMode.DRIVE) routeTollText(route) ?: tollLabel(route) else null,
                                ).joinToString(" · ").ifBlank { null },
                                onClick = if (state.routes.size > 1) ({ alternatives = true }) else null,
                            )
                            VelaMenu(expanded = alternatives && !state.routePlanning, onDismissRequest = { alternatives = false }) {
                                state.routes.forEachIndexed { index, candidate ->
                                    if (!keypadRouteMetricsValid(candidate)) return@forEachIndexed
                                    val dt = candidate.durationInTrafficSeconds ?: candidate.durationSeconds
                                    val description = listOfNotNull(
                                        stringResource(R.string.keypad_route_figures, formatDuration(dt), formatDistance(candidate.distanceMeters)),
                                        routeDifferenceLabel(candidate, state.routes),
                                        candidate.savedName ?: candidate.summary?.takeIf { it.isNotBlank() },
                                        if (candidate.offline) stringResource(R.string.keypad_route_offline_short) else null,
                                        tollLabel(candidate),
                                        if (candidate.avoidNotHonored) stringResource(R.string.keypad_route_avoid_warning) else null,
                                    ).joinToString(" · ")
                                    item(if (index == activeIndex) stringResource(R.string.keypad_route_selected, description) else description) {
                                        alternatives = false
                                        vm.selectRouteCandidate(candidate)
                                    }
                                }
                            }
                        }
                        if (state.directionsTimeMode == 0) {
                            Text(
                                stringResource(R.string.place_arrive_approx, formatArrivalClock(duration)),
                                style = MaterialTheme.typography.labelMedium,
                                color = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.padding(horizontal = 7.dp, vertical = 1.dp),
                            )
                        }
                    } else {
                        Text(
                            when {
                                state.routePlanning -> stringResource(R.string.place_finding_route)
                                state.directionsOrigin == null && state.myLocation == null -> stringResource(R.string.keypad_route_waiting_for_location)
                                else -> state.status ?: stringResource(R.string.keypad_route_unavailable)
                            },
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(horizontal = 7.dp, vertical = 6.dp),
                        )
                    }
                }
            } else {
                // The map view never shows an old ETA as if it was the newly requested route.
                val summary = when {
                    state.routePlanning -> stringResource(R.string.place_finding_route)
                    route != null -> stringResource(R.string.keypad_route_figures,
                        formatDuration(route.durationInTrafficSeconds ?: route.durationSeconds),
                        formatDistance(route.distanceMeters))
                    else -> stringResource(R.string.keypad_route_unavailable)
                }
                Text(
                    summary,
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.padding(start = 7.dp, end = 7.dp, bottom = 2.dp),
                )
            }
            // Start has its own row, not a small target beside the other controls.
            if (canStart && !collapsed) {
                Box(
                    Modifier.fillMaxWidth()
                        .then(if (firstStart) Modifier.dpadModeAutoFocus() else Modifier)
                        .border(1.dp, MaterialTheme.colorScheme.outline, shape)
                        .dpadHighlight(shape)
                        .dpadClickable(onClick = onStartNav)
                        .padding(vertical = 7.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    Text(stringResource(R.string.place_start), fontWeight = FontWeight.Bold, style = MaterialTheme.typography.titleMedium)
                }
            }
            Row(Modifier.fillMaxWidth().padding(top = 3.dp), horizontalArrangement = Arrangement.spacedBy(3.dp)) {
                // Map/Preview toggles sheet height. More leads to the richer planner, and
                // Steps is always reachable with a single click once a route is ready.
                SmallAction(
                    if (collapsed) stringResource(R.string.keypad_route_preview) else stringResource(R.string.keypad_route_map),
                    Modifier.weight(1f), onClick = { collapsed = !collapsed },
                )
                if (canStart) SmallAction(
                    if (collapsed) stringResource(R.string.place_start) else stringResource(R.string.place_steps),
                    Modifier.weight(1f), onClick = if (collapsed) onStartNav else vm::openSteps,
                )
                SmallAction(stringResource(R.string.keypad_route_more), Modifier.weight(1f), onClick = onFullPlanner)
            }
        }
    }
}

@Composable
private fun PreviewRow(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    detail: String? = null,
    onClick: (() -> Unit)? = null,
) {
    val shape = RoundedCornerShape(8.dp)
    Row(
        modifier.fillMaxWidth()
            .then(if (onClick != null) Modifier.dpadHighlight(shape).dpadClickable(onClick = onClick) else Modifier)
            .padding(horizontal = 6.dp, vertical = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(label, style = MaterialTheme.typography.labelMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
            Text(value, style = MaterialTheme.typography.bodyMedium, fontWeight = FontWeight.SemiBold, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (!detail.isNullOrBlank()) Text(detail, style = MaterialTheme.typography.labelSmall, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
        if (onClick != null) Icon(Sym.ChevronRight, contentDescription = null, modifier = Modifier.size(18.dp))
    }
}

@Composable
private fun SmallAction(label: String, modifier: Modifier, onClick: () -> Unit) {
    val shape = RoundedCornerShape(8.dp)
    Box(
        modifier.heightIn(min = 30.dp)
            .border(1.dp, MaterialTheme.colorScheme.outlineVariant, shape)
            .dpadHighlight(shape).dpadClickable(onClick = onClick)
            .padding(horizontal = 3.dp, vertical = 5.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(label, style = MaterialTheme.typography.labelLarge, maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
private fun modeLabel(mode: TravelMode): String = stringResource(
    when (mode) {
        TravelMode.DRIVE -> R.string.place_mode_drive
        TravelMode.TRANSIT -> R.string.place_mode_transit
        TravelMode.WALK -> R.string.place_mode_walk
        TravelMode.BICYCLE -> R.string.place_mode_bike
    },
)

@Composable
private fun tollLabel(route: Route): String? = when (route.tolls) {
    app.vela.core.model.TollNote.NO_TOLLS -> stringResource(R.string.route_no_tolls)
    app.vela.core.model.TollNote.MAY_HAVE_TOLLS -> stringResource(R.string.route_may_have_tolls)
    null -> null
}

@Composable
private fun routeDifferenceLabel(route: Route, routes: List<Route>): String? {
    val difference = keypadRouteDifference(route, routes) ?: return null
    return when {
        routes.size < 2 -> null
        difference == 0.0 -> stringResource(R.string.place_fastest)
        difference < 60.0 -> stringResource(R.string.exp_chooser_alts_same)
        else -> stringResource(R.string.place_delta_min, (difference / 60.0).roundToInt())
    }
}

/** Avoid formatting invalid route metrics into a misleading ETA or crashing roundToInt. */
internal fun keypadRouteMetricsValid(route: Route): Boolean {
    val duration = route.durationInTrafficSeconds ?: route.durationSeconds
    return duration.isFinite() && duration >= 0.0 && route.distanceMeters.isFinite() && route.distanceMeters >= 0.0
}

/** Never call an alternative fastest merely because it was moved to the top by a preference. */
internal fun keypadRouteDifference(route: Route, routes: List<Route>): Double? {
    fun valid(r: Route): Double? = (r.durationInTrafficSeconds ?: r.durationSeconds)
        .takeIf { it.isFinite() && it >= 0.0 }
    val time = valid(route) ?: return null
    val best = routes.mapNotNull(::valid).minOrNull() ?: return null
    return (time - best).coerceAtLeast(0.0)
}
