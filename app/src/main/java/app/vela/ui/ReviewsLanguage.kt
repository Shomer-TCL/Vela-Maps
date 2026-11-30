package app.vela.ui

/** The `hl=` language the review feed is asked in. */
object ReviewsLanguage {
    /** Languages the review wording was checked in. Outside this set the feed stays English.
     *  NB "iw" as well as "he": java.util.Locale.getLanguage() returns the OBSOLETE ISO code for
     *  Hebrew on Android (the app's own resource dir is values-iw). */
    val SUPPORTED_HL = setOf("en", "fr", "de", "es", "it", "pt", "nl", "ru", "pl", "sv", "uk", "hu", "ro", "zh", "ja", "he", "iw")

    /** The app's language when covered (issue #278: the language decides WHICH reviews Google
     *  serves), English otherwise. Chinese keeps its script (zh-TW for Traditional regions). */
    fun hl(): String {
        val loc = AppLocale.effective()
        val lang = loc.language.lowercase()
        if (lang !in SUPPORTED_HL) return "en"
        // Google's own parameter for Hebrew is the legacy code.
        if (lang == "he") return "iw"
        if (lang == "zh") {
            val hant = loc.script.equals("Hant", ignoreCase = true) || loc.country.uppercase() in setOf("TW", "HK", "MO")
            return if (hant) "zh-TW" else "zh-CN"
        }
        return lang
    }
}
