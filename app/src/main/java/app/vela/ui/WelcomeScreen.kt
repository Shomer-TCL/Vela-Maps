package app.vela.ui

import app.vela.ui.icons.Sym
import app.vela.ui.icons.SymOutlined

import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.RadioButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.foundation.background
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.focusable
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.focus.onFocusEvent
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.onClick
import app.vela.dpad.okKeys
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.vela.R
import app.vela.ui.rememberDpadFirstDevice
import app.vela.ui.dpadHighlight

/** First run: what Vela is, then the one choice that decides what leaves the phone. Nothing
 *  behind this screen is composed until both are done, so no request is made before the answer. */
@Composable
fun WelcomeScreen(vm: app.vela.ui.map.MapViewModel, onGetStarted: () -> Unit) {
    var step by rememberSaveable { mutableIntStateOf(0) }
    val context = LocalContext.current
    // The plate camera choices sit on the Google page and are kept here, so the detour through
    // "Choose what Google is used for" does not lose them.
    var avoidCameras by rememberSaveable { mutableStateOf(FlockRouteAlert.on.value) }
    var warnCameras by rememberSaveable { mutableStateOf(FlockNavAlert.any) }
    // Saved drives, on for a new install, with the old ones clearing themselves.
    var saveTrips by rememberSaveable { mutableStateOf(true) }
    var clearTrips by rememberSaveable { mutableStateOf(true) }
    fun finish(useGoogle: Boolean) {
        GoogleFree.set(context, !useGoogle)
        FlockRouteAlert.set(context, avoidCameras)
        FlockNavAlert.setCard(context, warnCameras)
        FlockNavAlert.setVoice(context, warnCameras)
        vm.setTripRecording(saveTrips)
        vm.setTripAutoClear(clearTrips)
        onGetStarted()
    }
    when (step) {
        0 -> WelcomeIntro(onNext = { step = 1 })
        1 -> {
            androidx.activity.compose.BackHandler { step = 0 }
            GoogleChoice(
                avoidCameras = avoidCameras,
                warnCameras = warnCameras,
                onAvoidCameras = { avoidCameras = it },
                onWarnCameras = { warnCameras = it },
                saveTrips = saveTrips,
                clearTrips = clearTrips,
                onSaveTrips = { saveTrips = it },
                onClearTrips = { clearTrips = it },
                onContinue = ::finish,
                onCustomize = { step = 2 },
            )
        }
        else -> {
            androidx.activity.compose.BackHandler { step = 1 }
            GoogleUsesPage(vm, onBack = { step = 1 }, onDone = { finish(useGoogle = true) })
        }
    }
}

/** The per-feature switches from Settings > Privacy, reachable before the map exists: the same
 *  section, in the same frame as a Settings page, with Continue under it. */
@Composable
private fun GoogleUsesPage(vm: app.vela.ui.map.MapViewModel, onBack: () -> Unit, onDone: () -> Unit) {
    app.vela.ui.settings.SettingsScaffold(stringResource(R.string.settings_google_uses), onBack) { topRow ->
        app.vela.ui.settings.sections.GoogleUsesSection(vm, topRow, title = false)
        Spacer(Modifier.height(20.dp))
        Box(Modifier.padding(horizontal = 16.dp)) {
            WelcomeButton(stringResource(R.string.welcome_continue), autoFocus = false, onGetStarted = onDone)
        }
        Spacer(Modifier.height(24.dp))
    }
}

/** What Vela is and why, then a single Get-started button. */
@Composable
private fun WelcomeIntro(onNext: () -> Unit) {
    // Scrollable so the Get-started button is always reachable — on a small D-pad screen
    // (e.g. 480×640 keypad phone) the fixed layout pushed the button off the bottom with no
    // way to scroll to it, so a D-pad user couldn't SEE it (it was focusable-when-clipped,
    // but invisible — docs/dpad.md). heightIn(min = screen height) keeps the weight spacers
    // centring the content on tall screens; on short ones the column grows and scrolls.
    val scroll = rememberScrollState()
    val minH = LocalConfiguration.current.screenHeightDp.dp
    val compact = KeypadLayout.active()
    // D-pad-first (docs/dpad.md): reveal the Get-started button (below the fold on a tiny screen)
    // so it can hold focus + be seen on open. scrollTo(maxValue) is a no-op on a normal phone
    // where it already fits (maxValue 0). No-op under touch.
    val dpadFirst = rememberDpadFirstDevice()
    LaunchedEffect(dpadFirst, compact) {
        if (dpadFirst && !compact) repeat(20) {
            if (scroll.maxValue > 0) { scroll.scrollTo(scroll.maxValue); return@LaunchedEffect }
            kotlinx.coroutines.delay(50)
        }
    }
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
        Column(
            Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.systemBars)
                .verticalScroll(scroll)
                .heightIn(min = if (compact) 0.dp else minH)
                .padding(horizontal = if (compact) 10.dp else 28.dp, vertical = if (compact) 8.dp else 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Spacer(Modifier.height(if (compact) 4.dp else 24.dp))
            VelaMark(if (compact) 44.dp else 84.dp)
            Spacer(Modifier.height(if (compact) 4.dp else 16.dp))
            Text(stringResource(R.string.app_name), style = if (compact) MaterialTheme.typography.titleLarge else MaterialTheme.typography.headlineLarge, fontWeight = FontWeight.Bold)
            Spacer(Modifier.height(6.dp))
            Text(
                stringResource(R.string.welcome_tagline),
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
            )
            if (compact) {
                Spacer(Modifier.height(4.dp))
                Text(stringResource(R.string.debug_welcome_optional_downloads), style = MaterialTheme.typography.bodySmall)
            }
            Spacer(Modifier.height(if (compact) 4.dp else 40.dp))
            WelcomeFeature(
                SymOutlined.VisibilityOff,
                stringResource(R.string.welcome_feature_no_tracking_title),
                stringResource(R.string.welcome_feature_private_body),
            )
            WelcomeFeature(
                SymOutlined.Place,
                stringResource(R.string.welcome_feature_places_title),
                stringResource(R.string.welcome_feature_places_body),
            )
            WelcomeFeature(
                SymOutlined.Favorite,
                stringResource(R.string.welcome_feature_open_source_title),
                stringResource(R.string.welcome_feature_open_source_body),
            )
            Spacer(Modifier.height(if (compact) 8.dp else 40.dp))
            WelcomeButton(stringResource(R.string.welcome_get_started), onGetStarted = onNext)
            Spacer(Modifier.height(8.dp))
        }
    }
}

/**
 * Use Google or not, asked once before the map exists. Each option is two short lines: what you
 * get, then what Google sees. Google is preselected. The same switch is Settings > Privacy >
 * "Use Vela without Google", and the full list of what is sent is in PRIVACY.md.
 */
@Composable
private fun GoogleChoice(
    avoidCameras: Boolean,
    warnCameras: Boolean,
    onAvoidCameras: (Boolean) -> Unit,
    onWarnCameras: (Boolean) -> Unit,
    saveTrips: Boolean,
    clearTrips: Boolean,
    onSaveTrips: (Boolean) -> Unit,
    onClearTrips: (Boolean) -> Unit,
    onContinue: (useGoogle: Boolean) -> Unit,
    onCustomize: () -> Unit,
) {
    var useGoogle by rememberSaveable { mutableStateOf(true) }
    val scroll = rememberScrollState()
    val minH = LocalConfiguration.current.screenHeightDp.dp
    val compact = KeypadLayout.active()
    val context = LocalContext.current
    Surface(Modifier.fillMaxSize(), color = MaterialTheme.colorScheme.surface) {
        Column(
            Modifier
                .fillMaxSize()
                .windowInsetsPadding(WindowInsets.systemBars)
                .verticalScroll(scroll)
                .heightIn(min = if (compact) 0.dp else minH)
                .padding(horizontal = if (compact) 10.dp else 28.dp, vertical = if (compact) 8.dp else 20.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            Spacer(Modifier.height(if (compact) 2.dp else 24.dp))
            VelaMark(if (compact) 32.dp else 56.dp)
            Spacer(Modifier.height(if (compact) 4.dp else 20.dp))
            Text(
                stringResource(R.string.welcome_google_title),
                style = MaterialTheme.typography.headlineSmall,
                fontWeight = FontWeight.Bold,
            )
            Spacer(Modifier.height(6.dp))
            Text(
                stringResource(R.string.welcome_google_intro),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = androidx.compose.ui.text.style.TextAlign.Center,
            )
            Spacer(Modifier.height(if (compact) 8.dp else 28.dp))
            ChoiceCard(
                selected = useGoogle,
                title = stringResource(R.string.welcome_google_on_title),
                gives = stringResource(R.string.welcome_google_on_gives),
                sends = stringResource(R.string.welcome_google_on_sends),
                onClick = { useGoogle = true },
            )
            Spacer(Modifier.height(12.dp))
            ChoiceCard(
                selected = !useGoogle,
                title = stringResource(R.string.welcome_google_off_title),
                gives = stringResource(R.string.welcome_google_off_gives),
                sends = stringResource(R.string.welcome_google_off_sends),
                onClick = { useGoogle = false },
            )
            Spacer(Modifier.height(20.dp)) // wider than between the two answers above: this is another question
            CameraChoices(avoidCameras, warnCameras, onAvoidCameras, onWarnCameras)
            Spacer(Modifier.height(12.dp))
            TripChoices(saveTrips, clearTrips, onSaveTrips, onClearTrips)
            Spacer(Modifier.height(if (compact) 8.dp else 24.dp))
            // Keep privacy choices intact. Interface mode is separate and can be changed later.
            Text(stringResource(R.string.keypad_layout_title), style = MaterialTheme.typography.titleMedium)
            app.vela.ui.settings.SettingsGroup {
                listOf(
                    KeypadLayout.Mode.AUTO to R.string.keypad_layout_auto,
                    KeypadLayout.Mode.KEYPAD to R.string.keypad_layout_keypad,
                    KeypadLayout.Mode.TOUCH to R.string.keypad_layout_touch,
                ).forEach { (mode, label) ->
                    app.vela.ui.settings.SelectableRow(stringResource(label), KeypadLayout.mode.value == mode,
                        onClick = { KeypadLayout.set(context, mode) })
                }
            }
            Text(stringResource(R.string.keypad_layout_summary), style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant)
            Spacer(Modifier.height(8.dp))
            WelcomeButton(stringResource(R.string.welcome_continue)) { onContinue(useGoogle) }
            // Only with Google on: with it off there is nothing left to choose.
            if (useGoogle) {
                Spacer(Modifier.height(4.dp))
                androidx.compose.material3.TextButton(
                    onClick = onCustomize,
                    modifier = Modifier.dpadHighlight(RoundedCornerShape(24.dp)),
                ) { Text(stringResource(R.string.welcome_google_customize)) }
            }
            Spacer(Modifier.height(8.dp))
        }
    }
}

/**
 * The other first-run question, on the same page: license plate cameras. The map draws them
 * either way (Settings > Navigation > "Surveillance cameras"). The two switches are "Avoid
 * surveillance cameras" and, together, "Plate camera heads-up" and "Say when a plate camera is
 * ahead". Both start off.
 */
@Composable
private fun CameraChoices(avoid: Boolean, warn: Boolean, onAvoid: (Boolean) -> Unit, onWarn: (Boolean) -> Unit) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(start = 18.dp, end = 10.dp, top = 14.dp, bottom = 6.dp)) {
            // The badge itself, so a new user knows the purple square when it appears on the map.
            Row(verticalAlignment = Alignment.CenterVertically) {
                PlateCameraBadge()
                Spacer(Modifier.width(10.dp))
                Text(stringResource(R.string.welcome_cameras_title), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            }
            Spacer(Modifier.height(2.dp))
            Text(
                stringResource(R.string.welcome_cameras_intro),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(end = 8.dp),
            )
            CameraSwitch(stringResource(R.string.welcome_cameras_avoid), avoid, onAvoid)
            CameraSwitch(stringResource(R.string.welcome_cameras_warn), warn, onWarn)
        }
    }
}

/**
 * The third first-run question: saved drives. Kept on the phone (Settings > Diagnostics, "Save my
 * trips"), so a drive can be replayed or attached to a bug report; nothing is sent. Both switches
 * start on, and the second deletes drives past `TripRetention.KEEP_DAYS`. Without saving there is
 * nothing to clear, so the second follows the first.
 */
@Composable
private fun TripChoices(save: Boolean, clear: Boolean, onSave: (Boolean) -> Unit, onClear: (Boolean) -> Unit) {
    Surface(
        shape = RoundedCornerShape(20.dp),
        color = MaterialTheme.colorScheme.surface,
        border = BorderStroke(1.dp, MaterialTheme.colorScheme.outlineVariant),
        modifier = Modifier.fillMaxWidth(),
    ) {
        Column(Modifier.padding(start = 18.dp, end = 10.dp, top = 14.dp, bottom = 6.dp)) {
            Text(stringResource(R.string.welcome_trips_title), style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Spacer(Modifier.height(2.dp))
            Text(
                stringResource(R.string.welcome_trips_intro),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(end = 8.dp),
            )
            CameraSwitch(stringResource(R.string.welcome_trips_save), save, onSave)
            if (save) CameraSwitch(stringResource(R.string.welcome_trips_clear), clear, onClear)
        }
    }
}

/** One switch line of [CameraChoices] and [TripChoices]: the whole line is the one focus stop. */
@Composable
private fun CameraSwitch(label: String, checked: Boolean, onChange: (Boolean) -> Unit) {
    val shape = RoundedCornerShape(12.dp)
    Row(
        Modifier
            .fillMaxWidth()
            .dpadHighlight(shape)
            .clip(shape)
            .toggleable(value = checked, role = Role.Switch, onValueChange = onChange)
            .padding(vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, style = MaterialTheme.typography.bodyLarge, modifier = Modifier.weight(1f).padding(end = 8.dp))
        androidx.compose.material3.Switch(checked = checked, onCheckedChange = null)
    }
}

/** One option: a radio mark, its name, what you get, and what Google sees. The whole card is the
 *  one focus stop, and the radio inside is display only. */
@Composable
private fun ChoiceCard(selected: Boolean, title: String, gives: String, sends: String, onClick: () -> Unit) {
    val compact = KeypadLayout.active()
    val shape = RoundedCornerShape(if (compact) 10.dp else 20.dp)
    Surface(
        shape = shape,
        color = if (selected) MaterialTheme.colorScheme.surfaceContainerHigh else MaterialTheme.colorScheme.surface,
        border = BorderStroke(
            if (selected) 2.dp else 1.dp,
            if (selected) MaterialTheme.colorScheme.primary else MaterialTheme.colorScheme.outlineVariant,
        ),
        modifier = Modifier
            .fillMaxWidth()
            .dpadHighlight(shape)
            .clip(shape)
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick),
    ) {
        Row(
            Modifier.padding(start = if (compact) 0.dp else 8.dp, end = if (compact) 8.dp else 18.dp, top = if (compact) 6.dp else 14.dp, bottom = if (compact) 6.dp else 14.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            RadioButton(selected = selected, onClick = null, modifier = Modifier.padding(horizontal = 10.dp))
            Column {
                Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
                Spacer(Modifier.height(2.dp))
                // One paragraph, so the two sentences wrap together. The second is dimmer.
                val dim = MaterialTheme.colorScheme.onSurfaceVariant
                Text(
                    androidx.compose.ui.text.buildAnnotatedString {
                        append(gives)
                        append(" ")
                        pushStyle(androidx.compose.ui.text.SpanStyle(color = dim))
                        append(sends)
                        pop()
                    },
                    style = MaterialTheme.typography.bodyMedium,
                )
            }
        }
    }
}

/** The Vela mark as the launcher draws it: the two-tone sail on the brand gradient. The launcher
 *  foreground keeps its art inside the adaptive icon's safe zone, so it is drawn 1.5 times the
 *  box and clipped. */
@Composable
private fun VelaMark(size: androidx.compose.ui.unit.Dp) {
    Box(
        Modifier
            .size(size)
            .clip(RoundedCornerShape(percent = 27))
            .background(
                androidx.compose.ui.graphics.Brush.linearGradient(
                    listOf(androidx.compose.ui.graphics.Color(0xFF0D3D43), androidx.compose.ui.graphics.Color(0xFF149387)),
                ),
            ),
        contentAlignment = Alignment.Center,
    ) {
        androidx.compose.foundation.Image(
            painter = androidx.compose.ui.res.painterResource(R.drawable.ic_launcher_foreground),
            contentDescription = null,
            modifier = Modifier.requiredSize(size * 1.5f),
        )
    }
}

/** The filled primary button of a first-run page, which takes focus on a D-pad device. A Material
 *  `Button` would not take requestFocus here (its nested focusable is not reachable, the same as
 *  dialog buttons), so this is a directly `.focusable()` box with OK via `.onKeyEvent` and touch
 *  via `pointerInput`, styled like the filled Button it replaces. */
@Composable
private fun WelcomeButton(label: String, autoFocus: Boolean = true, onGetStarted: () -> Unit) {
    val fr = remember { FocusRequester() }
    val dpadFirst = rememberDpadFirstDevice() || KeypadLayout.active()
    val landed = remember { mutableStateOf(false) }
    val activate = rememberUpdatedState(onGetStarted)
    LaunchedEffect(dpadFirst, autoFocus) {
        if (dpadFirst && autoFocus) repeat(40) {
            if (landed.value) return@LaunchedEffect
            runCatching { fr.requestFocus() }
            kotlinx.coroutines.delay(50)
        }
    }
    Box(
        Modifier
            .fillMaxWidth()
            .height(52.dp)
            .focusRequester(fr)
            .onFocusEvent { if (it.isFocused) landed.value = true }
            .dpadHighlight(RoundedCornerShape(24.dp))
            .clip(RoundedCornerShape(24.dp))
            .background(MaterialTheme.colorScheme.primary)
            .semantics { role = Role.Button; onClick { activate.value(); true } }
            .okKeys(onClick = { activate.value() })
            .focusable()
            .pointerInput(Unit) { detectTapGestures { activate.value() } },
        contentAlignment = Alignment.Center,
    ) {
        Text(
            label,
            style = MaterialTheme.typography.titleMedium,
            color = MaterialTheme.colorScheme.onPrimary,
        )
    }
}

@Composable
private fun WelcomeFeature(icon: ImageVector, title: String, body: String) {
    val compact = KeypadLayout.active()
    Row(
        Modifier.fillMaxWidth().padding(vertical = if (compact) 3.dp else 12.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Start,
    ) {
        Icon(icon, contentDescription = null, modifier = Modifier.size(if (compact) 20.dp else 30.dp), tint = MaterialTheme.colorScheme.primary)
        Spacer(Modifier.width(if (compact) 8.dp else 18.dp))
        Column {
            Text(title, style = MaterialTheme.typography.titleMedium, fontWeight = FontWeight.SemiBold)
            Text(body, style = MaterialTheme.typography.bodyMedium, color = MaterialTheme.colorScheme.onSurfaceVariant)
        }
    }
}

/** The one-time, low-pressure donation prompt (see [Onboarding] for the etiquette). */
@Composable
fun DonatePrompt(onDonate: () -> Unit, onDismiss: () -> Unit) {
    VelaDialog(
        onDismissRequest = onDismiss,
        title = stringResource(R.string.welcome_donate_title),
        confirmText = stringResource(R.string.welcome_donate_confirm),
        onConfirm = onDonate,
        dismissText = stringResource(R.string.welcome_donate_dismiss),
        onDismiss = onDismiss,
        icon = { Icon(Sym.Favorite, contentDescription = null, tint = MaterialTheme.colorScheme.primary) },
        text = { Text(stringResource(R.string.welcome_donate_body)) },
    )
}
