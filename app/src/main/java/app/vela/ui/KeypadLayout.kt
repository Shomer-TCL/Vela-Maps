package app.vela.ui

import android.content.Context
import androidx.compose.runtime.Composable
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalContext

/** Independent of tile colors and live input mode: a touch doesn't remount the whole screen. */
object KeypadLayout {
    enum class Mode { AUTO, KEYPAD, TOUCH }
    val mode = mutableStateOf(Mode.AUTO)
    private const val KEY = "keypad_layout_mode"

    fun init(context: Context) {
        val saved = context.getSharedPreferences("vela_settings", Context.MODE_PRIVATE).getString(KEY, null)
        mode.value = Mode.entries.firstOrNull { it.name == saved } ?: Mode.AUTO
    }

    fun set(context: Context, value: Mode) {
        mode.value = value
        context.getSharedPreferences("vela_settings", Context.MODE_PRIVATE).edit().putString(KEY, value.name).apply()
    }

    internal fun resolve(value: Mode, physicallyKeypad: Boolean, width: Int, height: Int): Boolean = when (value) {
        Mode.KEYPAD -> true
        Mode.TOUCH -> false
        Mode.AUTO -> physicallyKeypad || minOf(width, height) in 1..280
    }

    @Composable
    fun active(): Boolean {
        val c = LocalConfiguration.current
        val context = LocalContext.current
        val physicallyKeypad = remember(context) { isDpadFirstDevice(context) }
        return resolve(mode.value, physicallyKeypad, c.screenWidthDp, c.screenHeightDp)
    }
}
