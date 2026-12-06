package app.vela.ui

import android.content.Context
import androidx.compose.runtime.mutableStateOf

/**
 * Settings > Performance > "Load all reviews" (pref `place_full_load`, 2026-09-23, off).
 * Off: a place tap takes the first page of reviews and stops; "More reviews" fetches the next.
 * On: every tap follows the review feed's pages up to 50 reviews. More requests per tap is what
 * puts a network into Google's limited view, so it stays off by default.
 */
object FullPlaceLoad {
    val on = mutableStateOf(false)

    fun init(context: Context) {
        on.value = prefs(context).getBoolean(KEY, false)
    }

    fun set(context: Context, value: Boolean) {
        on.value = value
        prefs(context).edit().putBoolean(KEY, value).apply()
    }

    private fun prefs(c: Context) = c.getSharedPreferences("vela_settings", Context.MODE_PRIVATE)
    private const val KEY = "place_full_load"
}
