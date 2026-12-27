package app.vela.ui.nav

import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.focus.onFocusEvent
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.input.InputMode
import androidx.compose.ui.platform.LocalInputModeManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.vela.R
import app.vela.ui.dpadClickable
import app.vela.ui.formatArrivalClock
import app.vela.ui.formatDistance
import app.vela.ui.formatDuration
import app.vela.ui.map.MapUiState
import app.vela.ui.rememberDpadFirstDevice
import kotlinx.coroutines.delay

/** A guidance status independent of the map's tile/UI theme. REPLAY is intentionally treated
 * as a synthetic usable fix; a physical GPS outage must never masquerade as a live fix. */
enum class NavFixStatus { LIVE, WAITING, STALE }

internal fun keypadFixStatus(hasFix: Boolean, stale: Boolean, simulated: Boolean): NavFixStatus =
    when {
        simulated -> NavFixStatus.LIVE
        !hasFix -> NavFixStatus.WAITING
        stale -> NavFixStatus.STALE
        else -> NavFixStatus.LIVE
    }

fun keypadNavFixStatus(state: MapUiState): NavFixStatus = keypadFixStatus(
    hasFix = state.myLocation != null,
    stale = state.myLocationStale || state.navStarved,
    simulated = state.replaying || state.demoDriving,
)

/** Navigation colors are deliberately independent of the UI theme. White letters on the
 * green/black card must never get covered by a pale focus fill. Two contrasting outline
 * strokes retain visibility over light, dark, green and dynamic-theme controls. */
fun Modifier.navOutlineFocus(shape: Shape): Modifier = composed {
    var focused by remember { mutableStateOf(false) }
    val keyDriven = rememberDpadFirstDevice() || LocalInputModeManager.current.inputMode == InputMode.Keyboard
    this.onFocusEvent { focused = it.hasFocus }
        .then(
            if (focused && keyDriven) Modifier.border(3.dp, Color.Black, shape).border(1.5.dp, Color.White, shape)
            else Modifier,
        )
}

/**
 * Keep the trip figures readable on a 240 px keypad screen. The old 60 dp controls and
 * surrounding spacers could leave only a few dozen dp for the figures before they shrank.
 * Actions have explicit labels, one focus stop each, and End is still the host's confirmed
 * end-trip callback. The exact same header is used when opening and closing Steps.
 */
@Composable
internal fun KeypadNavBar(
    remainingDistanceMeters: Double,
    remainingSeconds: Double,
    offRoute: Boolean,
    paused: Boolean,
    fixStatus: NavFixStatus,
    roadName: String?,
    handleUp: Boolean,
    onStop: () -> Unit,
    onSteps: () -> Unit,
    onPause: (() -> Unit)?,
) {
    val look = navBarLook()
    val leg = NavLegFigures.leg.value
    val shownSeconds = leg?.stop?.seconds ?: remainingSeconds
    val shownMeters = leg?.stop?.distanceM ?: remainingDistanceMeters
    val lastKnown = offRoute || fixStatus == NavFixStatus.STALE
    var pausedTick by remember { mutableIntStateOf(0) }
    LaunchedEffect(paused) { while (paused) { delay(30_000); pausedTick++ } }
    Column(Modifier.fillMaxWidth().padding(horizontal = 5.dp, vertical = 4.dp)) {
        val status = when {
            paused -> stringResource(R.string.nav_paused)
            fixStatus == NavFixStatus.WAITING -> stringResource(R.string.keypad_nav_waiting_gps)
            fixStatus == NavFixStatus.STALE || offRoute -> stringResource(R.string.keypad_nav_last_known)
            else -> null
        }
        if (fixStatus != NavFixStatus.WAITING && shownSeconds.isFinite() && shownMeters.isFinite() &&
            shownSeconds >= 0.0 && shownMeters >= 0.0) {
            // Relative duration stays labeled as last known during recalculation or GPS loss;
            // don't recompute an implied arrival time while the actual progress is unknown.
            Text(
                bidiIsolate(formatDuration(shownSeconds)) + " · " + bidiIsolate(formatDistance(shownMeters)),
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = look.ink,
                modifier = Modifier.align(Alignment.CenterHorizontally),
                maxLines = 2, overflow = TextOverflow.Ellipsis,
            )
            if (!lastKnown) Text(
                stringResource(R.string.place_arrive_approx, formatArrivalClock(shownSeconds).also { pausedTick }),
                color = look.dim,
                style = MaterialTheme.typography.labelMedium,
                modifier = Modifier.align(Alignment.CenterHorizontally),
            )
        }
        if (status != null) Text(
            status, color = look.ink, style = MaterialTheme.typography.labelMedium,
            modifier = Modifier.align(Alignment.CenterHorizontally).semantics { liveRegion = LiveRegionMode.Polite },
        )
        if (leg != null) {
            val stopName = leg.stop.label.takeIf { it.isNotBlank() } ?: stringResource(R.string.nav_bar_your_stop)
            Text(
                stringResource(R.string.nav_bar_to_stop, stopName),
                color = look.dim, style = MaterialTheme.typography.labelMedium,
                maxLines = 1, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.align(Alignment.CenterHorizontally),
            )
            if (!lastKnown && fixStatus == NavFixStatus.LIVE && leg.tripSeconds.isFinite() && leg.tripSeconds >= 0.0) Text(
                stringResource(R.string.nav_bar_trip, formatDuration(leg.tripSeconds), formatArrivalClock(leg.tripSeconds).also { pausedTick }),
                color = look.dim, style = MaterialTheme.typography.labelMedium,
                maxLines = 2, overflow = TextOverflow.Ellipsis,
                modifier = Modifier.align(Alignment.CenterHorizontally),
            )
        }
        if (!roadName.isNullOrBlank() && !lastKnown && fixStatus == NavFixStatus.LIVE) Text(
            roadName,
            color = look.dim,
            style = MaterialTheme.typography.labelMedium,
            maxLines = 1, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.align(Alignment.CenterHorizontally),
        )
        Row(
            Modifier.fillMaxWidth().padding(top = 3.dp),
            horizontalArrangement = Arrangement.spacedBy(3.dp),
        ) {
            NavTextAction(
                stringResource(R.string.nav_end),
                Modifier.weight(1f),
                onStop,
            )
            NavTextAction(
                stringResource(if (handleUp) R.string.nav_steps else R.string.steps_close_cd),
                Modifier.weight(1f),
                onSteps,
            )
            if (onPause != null) NavTextAction(
                stringResource(if (paused) R.string.nav_resume else R.string.nav_pause),
                Modifier.weight(1f), onPause,
            )
        }
    }
}

@Composable
private fun NavTextAction(text: String, modifier: Modifier, onClick: () -> Unit) {
    val shape = RoundedCornerShape(7.dp)
    Box(
        modifier.heightIn(min = 30.dp)
            .border(1.dp, navBarLook().dim, shape)
            .navOutlineFocus(shape)
            .dpadClickable(onClick = onClick)
            .padding(horizontal = 3.dp, vertical = 5.dp),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, style = MaterialTheme.typography.labelLarge, color = navBarLook().ink,
            maxLines = 2, overflow = TextOverflow.Ellipsis)
    }
}
