package com.edde746.plezy.presentation.home

import com.edde746.plezy.model.BackendKind
import com.edde746.plezy.model.MediaItem
import com.edde746.plezy.model.MediaKind
import com.edde746.plezy.settings.ProfileSetting
import kotlinx.serialization.Serializable
import kotlinx.serialization.builtins.nullable
import kotlin.time.Duration.Companion.days
import kotlin.time.Instant

/**
 * Plebz: what the viewer said about the home screen's recommendations ("Mehr davon", "Weniger davon"; Plebz 2.x's
 * `RecommendationFeedbackStore`), each profile its own on this device ([setting]).
 *
 * [more]: titles asked for more of, newest first, at most [MAX_LIKES], kept for good: each becomes a seed and what is
 * like it counts double ([PlebzRecommendations.recommend]'s `liked`). [less]: titles asked for less of, newest first,
 * at most [MAX_DISLIKES], each kept out for [DISLIKE_LIFETIME] with the titles like it ([Disliked.related]) held back to
 * a quarter. Saying one about a title takes back the other. Titles go by their copy key
 * ([PlebzRecommendations.copyKeyOf]), the same on every server.
 */
@Serializable
data class PlebzRecommendationFeedback(
    val more: List<Liked> = emptyList(),
    val less: List<Disliked> = emptyList(),
) {
    /** A title asked for more of: enough of it to ask its server what is like it. */
    @Serializable
    data class Liked(
        val key: String,
        val id: String,
        val serverId: String? = null,
        val backend: String,
        val kind: String,
        val title: String,
        val year: Int? = null,
        val at: Long,
    ) {
        fun toMediaItem(): MediaItem? {
            val backend = BackendKind.entries.firstOrNull { it.id == backend } ?: return null
            val kind = MediaKind.entries.firstOrNull { it.id == kind } ?: return null
            return MediaItem(id = id, backend = backend, kind = kind, title = title, year = year, serverId = serverId)
        }
    }

    /** A title asked for less of, when, and the copy keys of what its server called like it. */
    @Serializable
    data class Disliked(val key: String, val at: Long, val related: List<String> = emptyList())

    val isEmpty: Boolean get() = more.isEmpty() && less.isEmpty()

    /** [item] asked for more of at [now]: first among the likes, and no longer disliked. */
    fun liking(item: MediaItem, now: Instant): PlebzRecommendationFeedback {
        val key = PlebzRecommendations.copyKeyOf(item)
        val liked = Liked(
            key = key,
            id = item.id,
            serverId = item.serverId,
            backend = item.backend.id,
            kind = item.kind.id,
            title = item.title.orEmpty(),
            year = item.year,
            at = now.toEpochMilliseconds(),
        )
        return copy(
            more = (listOf(liked) + more.filter { it.key != key }).take(MAX_LIKES),
            less = less.filter { it.key != key },
        )
    }

    /** [item] asked for less of at [now], with the copy keys of the titles its server named like it ([related]). */
    fun disliking(item: MediaItem, related: List<String>, now: Instant): PlebzRecommendationFeedback {
        val key = PlebzRecommendations.copyKeyOf(item)
        val disliked = Disliked(key, now.toEpochMilliseconds(), related.filter { it != key }.distinct())
        return copy(
            more = more.filter { it.key != key },
            less = (listOf(disliked) + current(now).less.filter { it.key != key }).take(MAX_DISLIKES),
        )
    }

    /** Without the dislikes older than [DISLIKE_LIFETIME] at [now]. */
    fun current(now: Instant): PlebzRecommendationFeedback {
        val since = now.toEpochMilliseconds() - DISLIKE_LIFETIME.inWholeMilliseconds
        return if (less.all { it.at >= since }) this else copy(less = less.filter { it.at >= since })
    }

    /** The liked titles as items to ask about. */
    fun likedItems(): List<MediaItem> = more.mapNotNull { it.toMediaItem() }

    /** The copy keys kept out of the row at [now]. */
    fun dislikedKeys(now: Instant): Set<String> = current(now).less.mapTo(HashSet()) { it.key }

    /** The copy keys held back at [now]: what is like a disliked title, unless liked itself. */
    fun heldBackKeys(now: Instant): Set<String> {
        val liked = more.mapTo(HashSet()) { it.key }
        return current(now).less.flatMapTo(HashSet()) { it.related }.filterTo(HashSet()) { it !in liked }
    }

    companion object {
        const val MAX_LIKES = 50
        const val MAX_DISLIKES = 200
        val DISLIKE_LIFETIME = 182.days

        /** Each profile's own, on this device (2.x's key). */
        val setting = ProfileSetting<PlebzRecommendationFeedback?>(
            "recommendation_feedback",
            null,
            serializer().nullable,
            normalize = { it?.takeUnless(PlebzRecommendationFeedback::isEmpty) },
        )
    }
}

/** Plebz: what a recommendation's menu does with "Mehr davon" and "Weniger davon" ([PlebzHomeRows]). */
interface PlebzRecommendationFeedbackActions {
    suspend fun more(item: MediaItem)

    suspend fun less(item: MediaItem)
}
