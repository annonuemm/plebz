package com.edde746.plezy.presentation.browse

import com.edde746.plezy.log.Log
import com.edde746.plezy.model.MediaItem
import com.edde746.plezy.model.MediaKind
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.update

/** Plebz: an episode's series on its server, asked for the words the episode itself lacks. */
data class PlebzSeriesRef(val serverId: String, val seriesId: String) {
    companion object {
        /** [item]'s series when it is an episode that names one; null for anything else. */
        fun forEpisode(item: MediaItem): PlebzSeriesRef? {
            if (item.kind != MediaKind.EPISODE) return null
            val serverId = item.serverId?.takeIf { it.isNotEmpty() } ?: return null
            val seriesId = item.grandparentId?.takeIf { it.isNotEmpty() } ?: return null
            return PlebzSeriesRef(serverId, seriesId)
        }
    }
}

/**
 * Plebz: the description of a series, shown where its episode has none or hides it as a spoiler (the user's call
 * 2026-12-26). [fetch] asks for it: null when there is none, a throw when nobody could be asked. An answer is kept as
 * long as the app runs, a failure is not.
 */
class PlebzSeriesSummaries(private val fetch: suspend (PlebzSeriesRef) -> String?) {
    /** An answer: a null [text] is a series without a description. */
    class Answer(val text: String?)

    private val answers = MutableStateFlow<Map<PlebzSeriesRef, Answer>>(emptyMap())

    /** What is known about [ref] without asking; null is "not asked yet". */
    fun known(ref: PlebzSeriesRef): Answer? = answers.value[ref]

    suspend fun resolve(ref: PlebzSeriesRef): Answer {
        known(ref)?.let { return it }
        val answer = try {
            Answer(fetch(ref)?.trim()?.takeIf { it.isNotEmpty() })
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            Log.d("series-summary", e) { "Asking for a series' description failed" }
            return Answer(null)
        }
        answers.update { (if (it.size >= LIMIT) it.entries.drop(LIMIT / 2).associate { (key, value) -> key to value } else it) + (ref to answer) }
        return answer
    }

    private companion object {
        const val LIMIT = 400
    }
}
