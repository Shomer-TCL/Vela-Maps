package app.vela.ui

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf

/** An app-wide visual preference, independent of theme, live input and device dimensions. */
object KeypadLayout {
    enum class Mode { COMPACT, CLASSIC }
    val mode = mutableStateOf(Mode.COMPACT)
    private const val KEY = "keypad_layout_mode"

    // Older trial values are harmless if ever restored. A missing or invalid value is Compact,
    // including an upgrade from the regular app's previous release, which had no layout setting.
    internal fun decode(saved: String?): Mode = when (saved) {
        "CLASSIC", "TOUCH" -> Mode.CLASSIC
        else -> Mode.COMPACT
    }

    fun init(context: Context) {
        mode.value = decode(context.getSharedPreferences("vela_settings", Context.MODE_PRIVATE).getString(KEY, null))
    }

    fun set(context: Context, value: Mode) {
        mode.value = value
        context.getSharedPreferences("vela_settings", Context.MODE_PRIVATE).edit().putString(KEY, value.name).apply()
    }

    @Composable
    fun active(): Boolean = mode.value == Mode.COMPACT
}
