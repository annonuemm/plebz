package com.edde746.plezy.presentation.settings

import com.edde746.plezy.data.settings.DeviceSettingsRepository
import com.edde746.plezy.settings.AppSettings
import com.edde746.plezy.strings.T
import com.edde746.plezy.tmdb.TmdbFillInService
import com.edde746.plezy.tmdb.TmdbKey
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.launch

/**
 * Plebz: Settings → Services → TMDB (Plebz 2.x's `TmdbSettingsScreen`): the switch, the user's own key (typed in a
 * dialog: on a TV that means the on-screen keyboard), Check key, and Discard TMDB data. The switch works without a key
 * so the two can be set in either order; until both are in place nothing is asked.
 */
internal class PlebzTmdbPage(
    settings: DeviceSettingsRepository,
    private val parts: PlebzTmdbParts,
    parentScope: CoroutineScope,
) : RowPageStore(settings, parentScope, { T.plebzTmdb.title }) {
    private val service get() = parts.service
    private val key get() = parts.key

    private var verifying = false

    init {
        start(listOf(AppSettings.tmdbFillIn))
        follow(key.value) {}
    }

    override fun header(): String = T.plebzTmdb.description

    override fun build(rows: Rows): List<SettingsGroup> {
        val stored = key.value.value
        parts.switched(value(AppSettings.tmdbFillIn))
        return listOf(
            SettingsGroup(
                "tmdb",
                null,
                listOf(
                    rows.toggle(ENABLED, AppSettings.tmdbFillIn, T.plebzTmdb.enabled, T.plebzTmdb.enabledDescription, SettingIcon.IMAGE),
                    rows.text(
                        API_KEY,
                        T.plebzTmdb.apiKey,
                        T.plebzTmdb.apiKeyHelp,
                        value = if (stored == null) T.plebzTmdb.apiKeyMissing else T.plebzTmdb.apiKeySet,
                        fieldLabel = T.plebzTmdb.apiKey,
                        hint = T.plebzTmdb.apiKeyHint,
                        resetLabel = null,
                        icon = SettingIcon.LOCK,
                        fieldValue = stored.orEmpty(),
                    ) { typed ->
                        scope.launch { key.set(typed) }
                        null
                    },
                    rows.link(
                        VERIFY,
                        T.plebzTmdb.verify,
                        if (stored == null) T.plebzTmdb.apiKeyMissing else null,
                        SettingIcon.CHECK_CIRCLE,
                        trailing = LinkTrailing.NONE,
                        busy = verifying,
                    ) { if (stored != null) verify() },
                    rows.link(CLEAR, T.plebzTmdb.clearCache, T.plebzTmdb.clearCacheDescription, SettingIcon.DELETE_SWEEP, trailing = LinkTrailing.NONE) {
                        scope.launch {
                            service.clearCache()
                            message(T.plebzTmdb.cacheCleared)
                        }
                    },
                ),
            ),
        )
    }

    private fun verify() {
        verifying = true
        publish()
        scope.launch {
            val valid = try {
                service.verifyCredential()
            } finally {
                verifying = false
                publish()
            }
            if (valid) message(T.plebzTmdb.verifyValid) else message(T.plebzTmdb.verifyInvalid, error = true)
        }
    }

    companion object {
        const val ENABLED = "tmdb_enabled"
        const val API_KEY = "tmdb_api_key"
        const val VERIFY = "tmdb_verify"
        const val CLEAR = "tmdb_clear"
    }
}

/**
 * Plebz: what Services → TMDB works on: the fill-in, the key, and [switched], told the switch's value as the page reads
 * it (the session reads the switch once at the start instead of observing it).
 */
class PlebzTmdbParts(val service: TmdbFillInService, val key: TmdbKey, val switched: (Boolean) -> Unit)
