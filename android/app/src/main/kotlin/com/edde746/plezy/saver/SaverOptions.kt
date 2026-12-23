package com.edde746.plezy.saver

import android.content.Context
import com.edde746.plezy.settings.SaverShows

/**
 * Plebz: the screensaver's settings as the app last wrote them, kept beside its database: Android may start the
 * screensaver alone, without the app.
 */
internal data class SaverOptions(val shows: SaverShows = SaverShows.ALL, val night: Boolean = true, val language: String? = null) {
    fun write(context: Context) = prefs(context).edit().putString(SHOWS, shows.name).putBoolean(NIGHT, night).putString(LANGUAGE, language).apply()

    companion object {
        private const val SHOWS = "shows"
        private const val NIGHT = "night"
        private const val LANGUAGE = "language"

        private fun prefs(context: Context) = context.applicationContext.getSharedPreferences("plebz_saver", Context.MODE_PRIVATE)

        fun read(context: Context): SaverOptions = prefs(context).let { prefs ->
            SaverOptions(
                SaverShows.entries.firstOrNull { it.name == prefs.getString(SHOWS, null) } ?: SaverShows.ALL,
                prefs.getBoolean(NIGHT, true),
                prefs.getString(LANGUAGE, null),
            )
        }
    }
}
