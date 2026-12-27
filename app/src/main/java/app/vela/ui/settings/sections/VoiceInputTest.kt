package app.vela.ui.settings.sections

import android.Manifest
import android.app.Activity
import android.content.Intent
import android.speech.RecognizerIntent
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.FilledTonalButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.vela.R
import app.vela.ui.AppLocale
import app.vela.ui.VoiceCaptureDialog
import app.vela.ui.VoiceSearch
import app.vela.ui.dpadHighlight
import app.vela.ui.map.MapUiState
import app.vela.ui.map.MapViewModel
import app.vela.voice.BundledVoice
import app.vela.voice.VoiceResult
import java.util.concurrent.atomic.AtomicBoolean
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Tests the exact currently-selected input path without applying, saving or sending a map query.
 * No microphone request until the owner presses Test. System speech uses the installed provider's
 * own activity and privacy policy; local speech uses the same capture/transcript path as the map.
 */
@Composable
internal fun VoiceInputTest(vm: MapViewModel, state: MapUiState) {
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val native = BundledVoice.available
    val local = native && state.asrInstalledIds.isNotEmpty()
    val engine = VoiceSearch.engine.value
    val picked = VoiceSearch.provider.value
    var refresh by remember { mutableStateOf(0) }
    val providers by produceState<List<VoiceSearch.Provider>?>(null, picked, refresh) {
        value = withContext(Dispatchers.IO) { VoiceSearch.providers(context) }
    }
    val chosen by produceState<VoiceSearch.Provider?>(null, picked, refresh) {
        value = withContext(Dispatchers.IO) { VoiceSearch.chosenProvider(context) }
    }
    val readyMode = when {
        !VoiceSearch.enabled.value -> VoiceSearch.Mode.NONE
        !native -> if (providers?.isNotEmpty() == true) VoiceSearch.Mode.SYSTEM else VoiceSearch.Mode.NONE
        engine == VoiceSearch.Engine.LOCAL -> if (local) VoiceSearch.Mode.LOCAL else VoiceSearch.Mode.NONE
        engine == VoiceSearch.Engine.SYSTEM -> if (providers?.isNotEmpty() == true) VoiceSearch.Mode.SYSTEM else VoiceSearch.Mode.NONE
        local -> VoiceSearch.Mode.LOCAL
        providers?.isNotEmpty() == true -> VoiceSearch.Mode.SYSTEM
        else -> VoiceSearch.Mode.NONE
    }
    var micGranted by remember { mutableStateOf(vm.voiceMicGranted()) }
    var resultText by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var capturing by remember { mutableStateOf(false) }
    var listening by remember { mutableStateOf(false) }
    var level by remember { mutableStateOf(0f) }
    val stop = remember { AtomicBoolean(false) }
    val abort = remember { AtomicBoolean(false) }
    // The native reader also checks this atomic flag if leaving while it loads/listens.
    DisposableEffect(Unit) { onDispose { abort.set(true); stop.set(true) } }

    fun res(id: Int) = context.getString(id)
    fun startLocal() {
        if (capturing) return
        busy = true
        resultText = null
        stop.set(false)
        abort.set(false)
        level = 0f
        listening = false
        capturing = true
        scope.launch {
            try {
                val result = vm.voiceListen(
                    onLevel = { level = it },
                    onListening = { listening = true },
                    canceled = { stop.get() },
                )
                if (!abort.get()) resultText = when (result) {
                    is VoiceResult.Text -> context.getString(R.string.debug_voice_test_result, result.query)
                    VoiceResult.NoSpeech -> res(R.string.debug_voice_test_no_speech)
                    is VoiceResult.Failed -> res(when (result.reason) {
                        VoiceResult.Reason.MODEL -> R.string.voice_error_model
                        VoiceResult.Reason.PERMISSION -> R.string.voice_error_permission
                        VoiceResult.Reason.VAD -> R.string.voice_error_vad
                        VoiceResult.Reason.AUDIO_INIT -> R.string.voice_error_audio
                        VoiceResult.Reason.RECORDING -> R.string.voice_error_recording
                    })
                }
            } finally {
                capturing = false
                busy = false
                refresh++
            }
        }
    }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { granted ->
        busy = false
        micGranted = granted
        if (granted) startLocal() else resultText = res(R.string.voice_error_permission)
    }
    val provider = rememberLauncherForActivityResult(ActivityResultContracts.StartActivityForResult()) { reply ->
        busy = false
        refresh++
        if (reply.resultCode == Activity.RESULT_OK) {
            val heard = reply.data?.getStringArrayListExtra(RecognizerIntent.EXTRA_RESULTS)?.firstOrNull()?.trim()
            resultText = if (heard.isNullOrBlank()) res(R.string.debug_voice_test_no_speech)
                else context.getString(R.string.debug_voice_test_result, heard)
        }
    }
    val status = when {
        !VoiceSearch.enabled.value -> stringResource(R.string.debug_voice_status_off)
        readyMode == VoiceSearch.Mode.LOCAL -> stringResource(
            if (micGranted) R.string.debug_voice_status_local else R.string.debug_voice_status_permission)
        providers == null -> stringResource(R.string.debug_voice_status_checking)
        readyMode == VoiceSearch.Mode.SYSTEM -> stringResource(
            R.string.debug_voice_status_system,
            chosen?.label ?: stringResource(R.string.settings_voice_search_engine_default),
        )
        else -> stringResource(R.string.debug_voice_status_unavailable)
    }
    Column(Modifier.padding(horizontal = 10.dp, vertical = 6.dp)) {
        Text(status, style = MaterialTheme.typography.bodyMedium)
        Text(stringResource(R.string.debug_voice_test_hint), style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant)
        FilledTonalButton(
            modifier = Modifier.fillMaxWidth().dpadHighlight(),
            enabled = !busy && readyMode != VoiceSearch.Mode.NONE,
            onClick = {
                resultText = null
                when (readyMode) {
                    VoiceSearch.Mode.LOCAL -> if (vm.voiceMicGranted()) {
                        micGranted = true
                        startLocal()
                    } else {
                        busy = true
                        runCatching { permission.launch(Manifest.permission.RECORD_AUDIO) }.onFailure {
                            busy = false
                            resultText = res(R.string.voice_error_permission)
                        }
                    }
                    VoiceSearch.Mode.SYSTEM -> {
                        busy = true
                        runCatching {
                            val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
                                VoiceSearch.launchComponent(context)?.let { component = it }
                                putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
                                putExtra(RecognizerIntent.EXTRA_LANGUAGE, AppLocale.effective().toLanguageTag())
                                putExtra(RecognizerIntent.EXTRA_PROMPT, res(R.string.debug_voice_test))
                            }
                            provider.launch(intent)
                        }.onFailure {
                            busy = false
                            refresh++
                            resultText = res(R.string.debug_voice_test_provider_error)
                        }
                    }
                    VoiceSearch.Mode.NONE -> Unit
                }
            },
        ) { Text(stringResource(R.string.debug_voice_test)) }
        resultText?.let { Text(it, style = MaterialTheme.typography.bodyMedium) }
    }
    if (capturing) VoiceCaptureDialog(
        level = level,
        listening = listening,
        onDone = { stop.set(true) },
        onCancel = { abort.set(true); stop.set(true) },
    )
}
