package app.vela.ui

import app.vela.ui.icons.Sym

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.focusable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.focus.onFocusEvent
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.onClick
import app.vela.dpad.okKeys
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.layout.heightIn
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.scale
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import app.vela.R

/**
 * The listening sheet for on-device voice search (tier-1): a mic that pulses with your voice while
 * Vela's own model records + transcribes on the phone. Back or tapping outside cancels; **Done**
 * stops early and searches whatever was heard (the VAD also auto-stops after a beat of silence).
 *
 * D-pad-first (docs/dpad.md): a raw [Dialog] with a directly-`.focusable()` Done button that
 * auto-focuses (the VelaDialog pattern), so OK activates it with no wasted "enter the dialog" press.
 */
@Composable
fun VoiceCaptureDialog(
    level: Float,
    listening: Boolean,
    onDone: () -> Unit,
    onCancel: () -> Unit,
) {
    val compact = KeypadLayout.active()
    Dialog(onDismissRequest = onCancel) {
        Surface(
            shape = RoundedCornerShape(28.dp),
            color = MaterialTheme.colorScheme.surfaceContainerHigh,
            tonalElevation = 6.dp,
        ) {
            Column(
                Modifier.heightIn(max = (LocalConfiguration.current.screenHeightDp * 0.9f).dp)
                    .verticalScroll(rememberScrollState())
                    .padding(if (compact) 10.dp else 28.dp),
                horizontalAlignment = Alignment.CenterHorizontally,
            ) {
                // A ring that swells with loudness (0..1), so you can see it's hearing you. Short
                // tween instead of the default spring: the level updates every ~32 ms and a spring
                // smoothed the pulse into near-stillness; 2x travel so speech visibly moves it.
                val ring by animateFloatAsState(
                    1f + level.coerceIn(0f, 1f) * 2.0f,
                    animationSpec = tween(70),
                    label = "voiceLevel",
                )
                val pulse by animateFloatAsState(
                    1f + level.coerceIn(0f, 1f) * 0.28f,
                    animationSpec = tween(70),
                    label = "voicePulse",
                )
                Box(contentAlignment = Alignment.Center) {
                    Box(
                        Modifier
                            .size(if (compact) 46.dp else 84.dp)
                            .scale(if (listening) ring else 1f)
                            .background(MaterialTheme.colorScheme.primary.copy(alpha = 0.20f), CircleShape),
                    )
                    Box(
                        Modifier.size(if (compact) 36.dp else 60.dp).scale(if (listening) pulse else 1f).background(MaterialTheme.colorScheme.primary, CircleShape),
                        contentAlignment = Alignment.Center,
                    ) {
                        Icon(
                            Sym.Mic,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onPrimary,
                        )
                    }
                }
                Spacer(Modifier.height(if (compact) 6.dp else 20.dp))
                Text(
                    stringResource(if (listening) R.string.voice_capture_listening else R.string.voice_capture_starting),
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    textAlign = TextAlign.Center,
                )
                // What the mic understands (discussion #365): the command shapes are a closed
                // list and nobody should have to guess them, so the dialog shows them while it
                // listens. Anything else still runs as a plain search.
                Spacer(Modifier.height(if (compact) 4.dp else 14.dp))
                Text(
                    stringResource(R.string.voice_capture_examples_title),
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    textAlign = TextAlign.Center,
                )
                Spacer(Modifier.height(4.dp))
                listOf(
                    R.string.voice_capture_example_home,
                    R.string.voice_capture_example_go,
                    R.string.voice_capture_example_route,
                    R.string.voice_capture_example_nearest,
                    R.string.voice_capture_example_eta,
                ).forEach { res ->
                    Text(
                        stringResource(res),
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        textAlign = TextAlign.Center,
                    )
                }
                Spacer(Modifier.height(if (compact) 6.dp else 20.dp))
                DoneButton(onDone)
            }
        }
    }
}

/** A filled pill "Done" that auto-focuses in the raw Dialog (the VelaDialog DialogButton pattern). */
@Composable
private fun DoneButton(onClick: () -> Unit) {
    val fr = remember { FocusRequester() }
    val dpadFirst = rememberDpadFirstDevice() || KeypadLayout.active()
    val landed = remember { mutableStateOf(false) }
    val activate = rememberUpdatedState(onClick)
    LaunchedEffect(dpadFirst) {
        if (dpadFirst) repeat(40) {
            if (landed.value) return@LaunchedEffect
            runCatching { fr.requestFocus() }
            kotlinx.coroutines.delay(50)
        }
    }
    Text(
        stringResource(R.string.voice_capture_done),
        color = MaterialTheme.colorScheme.onPrimary,
        style = MaterialTheme.typography.labelLarge,
        modifier = Modifier
            .focusRequester(fr)
            .onFocusEvent { if (it.isFocused) landed.value = true }
            .dpadHighlight(CircleShape)
            .background(MaterialTheme.colorScheme.primary, CircleShape)
            .semantics { role = Role.Button; this.onClick { activate.value(); true } }
            .okKeys(onClick = { activate.value() })
            .focusable()
            .pointerInput(Unit) { detectTapGestures { activate.value() } }
            .padding(horizontal = 28.dp, vertical = 10.dp),
    )
}
