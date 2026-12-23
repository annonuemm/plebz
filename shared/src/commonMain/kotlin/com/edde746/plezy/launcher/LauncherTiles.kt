package com.edde746.plezy.launcher

import com.edde746.plezy.backend.MediaBackend
import com.edde746.plezy.catalog.CatalogItem
import com.edde746.plezy.catalog.catalogItem
import com.edde746.plezy.format.formatDurationTextual
import com.edde746.plezy.links.DeepLink
import com.edde746.plezy.links.LinkPlace
import com.edde746.plezy.links.PlayTarget
import com.edde746.plezy.livetv.LiveNowChannel
import com.edde746.plezy.livetv.LiveNowGame
import com.edde746.plezy.livetv.reminders.ProgramReminder
import com.edde746.plezy.model.EpisodePosterMode
import com.edde746.plezy.model.ExternalIds
import com.edde746.plezy.model.MediaItem
import com.edde746.plezy.model.MediaKind
import com.edde746.plezy.model.ServerId
import com.edde746.plezy.model.buildGlobalKey
import com.edde746.plezy.model.formatContentRating
import com.edde746.plezy.model.formatEpisodeCode
import com.edde746.plezy.presentation.home.liveNowCardId
import com.edde746.plezy.presentation.home.liveNowGameCardId
import com.edde746.plezy.presentation.sport.SportText
import com.edde746.plezy.sport.SportLeague
import com.edde746.plezy.sport.SportMatch
import com.edde746.plezy.sport.SportTeam
import com.edde746.plezy.sport.clubColourFor
import com.edde746.plezy.sport.sportLeagueName

/** Plebz: how a server's title becomes a tile: what the settings say of spoilers. */
internal class LauncherTiles(private val clientFor: (ServerId) -> MediaBackend?, private val hideSpoilers: Boolean) {
    /**
     * [item] as a tile, null when nothing would open. [resume]: of Continue Watching, wide, with how far it is watched
     * and everything the stage writes over its picture; [playDirectly]: OK plays it on, as the start page's setting says.
     */
    fun of(item: MediaItem, resume: Boolean = false, playDirectly: Boolean = false): LauncherTile? {
        item.catalogItem?.let { return ofCatalog(item, it) }
        val serverId = ServerId.tryParse(item.serverId) ?: return null
        val client = clientFor(serverId) ?: return null
        val target = PlayTarget.Item(serverId, item.id)
        val play = DeepLink.Play(target).toUrl()
        val details = DeepLink.Details(target).toUrl()
        val episode = item.kind == MediaKind.EPISODE && item.grandparentTitle != null
        val season = item.kind == MediaKind.SEASON && (item.grandparentTitle ?: item.parentTitle) != null
        val spoiler = hideSpoilers && item.shouldHideSpoiler
        fun address(path: String?, width: Int, height: Int): String? =
            path?.takeIf { it.isNotEmpty() }?.let { runCatching { client.thumbnailUrl(it, width, height) }.getOrNull() }?.takeIf { it.isNotEmpty() }
        val duration = item.durationMs?.takeIf { it > 0 }
        val offset = item.viewOffsetMs?.takeIf { it > 0 && duration != null }
        // An episode's own still gives the plot away: its series' art stands behind it.
        val art = item.spoilerSafeArt ?: item.heroBackdropPaths.firstOrNull()
        return LauncherTile(
            id = buildGlobalKey(serverId, item.id),
            kind = item.kind.id,
            title = when {
                episode -> item.grandparentTitle.orEmpty()
                season -> (item.grandparentTitle ?: item.parentTitle).orEmpty()
                else -> item.title.orEmpty()
            },
            subtitle = when {
                episode -> listOfNotNull(episodeCode(item), item.title?.takeIf { !spoiler }).joinToString(" · ")
                season -> item.title
                else -> item.year?.toString()
            },
            image = if (resume) {
                address(if (spoiler) item.spoilerSafeArt else item.posterThumb(EpisodePosterMode.EPISODE_THUMBNAIL, mixedHubContext = true) ?: art, WIDE_W, WIDE_H)
            } else {
                address(item.posterThumb(EpisodePosterMode.SERIES_POSTER), POSTER_W, POSTER_H)
            },
            shape = if (resume) LauncherShape.LANDSCAPE else LauncherShape.POSTER,
            backdrop = address(art, STAGE_W, STAGE_H),
            logo = address(item.clearLogoPath, LOGO_W, LOGO_H),
            summary = item.summary?.takeIf { !spoiler }?.let(::shortSummary),
            facts = listOfNotNull(
                if (episode) episodeCode(item) else null,
                item.year?.takeIf { !episode }?.toString(),
                duration?.takeIf { item.kind == MediaKind.MOVIE || episode }?.let { formatDurationTextual(it) },
                item.genres?.firstOrNull(),
            ),
            badge = formatContentRating(item.contentRating).ifEmpty { null },
            season = item.parentIndex?.takeIf { episode },
            episode = item.index?.takeIf { episode },
            progress = if (resume && duration != null && offset != null) (offset.toDouble() / duration).coerceIn(0.0, 1.0) else null,
            durationMs = duration,
            offsetMs = offset,
            addedAt = item.addedAt?.let { it * 1000 },
            watchedAt = item.lastViewedAt?.takeIf { resume }?.let { it * 1000 },
            adult = isAdultRating(item.contentRating),
            open = if (playDirectly && (episode || item.kind == MediaKind.MOVIE)) play else details,
            play = play,
            details = details,
        )
    }

    /** A watchlist's title: its page where a server has it or the catalogue ids find one, else the watchlist. */
    private fun ofCatalog(item: MediaItem, catalog: CatalogItem): LauncherTile {
        val ids = ExternalIds(imdb = catalog.ids.imdb, tmdb = catalog.ids.tmdb, tvdb = catalog.ids.tvdb)
        val named = (catalog.kind == MediaKind.MOVIE || catalog.kind == MediaKind.SHOW) && (ids.hasCatalogIds || catalog.ids.plex != null)
        val target = if (named) PlayTarget.Catalog(catalog.kind, ids, catalog.ids.plex) else null
        val details = target?.let { DeepLink.Details(it).toUrl() }
        return LauncherTile(
            id = "catalog:${catalog.source.name.lowercase()}:${item.id}",
            kind = catalog.kind.id,
            title = catalog.title,
            subtitle = catalog.year?.toString(),
            image = catalog.posterUrl,
            shape = LauncherShape.POSTER,
            backdrop = catalog.backdropUrl,
            logo = catalog.logoUrl,
            summary = catalog.overview?.let(::shortSummary),
            facts = listOfNotNull(
                catalog.year?.toString(),
                catalog.runtimeMinutes?.takeIf { it > 0 }?.let { formatDurationTextual(it * 60_000L) },
                catalog.genres?.firstOrNull(),
            ),
            badge = catalog.certification?.let(::formatContentRating)?.ifEmpty { null },
            adult = catalog.isAdult == true || isAdultRating(catalog.certification),
            open = details ?: DeepLink.Place(LinkPlace.WATCHLIST).toUrl(),
            play = target?.let { DeepLink.Play(it).toUrl() },
            details = details,
        )
    }

    companion object {
        private const val WIDE_W = 640
        private const val WIDE_H = 360
        private const val POSTER_W = 400
        private const val POSTER_H = 600
        private const val STAGE_W = 1920
        private const val STAGE_H = 1080
        private const val LOGO_W = 800
        private const val LOGO_H = 310

        /** A game of "Jetzt live"; [favouriteClub] 0 for none. [now] in epoch seconds. */
        fun ofGame(game: LiveNowGame, favouriteClub: Int, now: Long): LauncherTile =
            ofMatch(game.match, game.league, favouriteClub, now).copy(id = liveNowGameCardId(game), open = launcherCardLink(CARD_GAME, liveNowGameCardId(game)))

        /** A game of a league's matchday: OK opens the Sport page. */
        fun ofMatch(match: SportMatch, league: SportLeague, favouriteClub: Int, now: Long): LauncherTile {
            val live = match.isLive(now)
            return LauncherTile(
                id = "match:${match.id}",
                kind = "game",
                title = "${match.home.shortName} – ${match.away.shortName}",
                subtitle = if (live) SportText.phase(match, now) else null,
                shape = LauncherShape.LOGO,
                startsAt = match.kickoff * 1000,
                live = live,
                home = team(match.home),
                away = team(match.away),
                score = (if (live) match.scoreAt(now) else if (match.isFinished) match.result else null)?.toString(),
                league = sportLeagueName(league),
                favourite = favouriteClub != 0 && (match.home.id == favouriteClub || match.away.id == favouriteClub),
                open = DeepLink.Place(LinkPlace.SPORT).toUrl(),
            )
        }

        private fun team(team: SportTeam) = LauncherTeam(team.name, team.shortName, team.iconUrl, clubColourFor(team))

        /** A favourite channel with what is on it; [logo] turns the channel's picture into an address. */
        fun ofChannel(entry: LiveNowChannel, art: (path: String?) -> String?): LauncherTile {
            val channel = entry.channel
            val program = entry.program
            return LauncherTile(
                id = liveNowCardId(channel),
                kind = "channel",
                title = program?.title ?: channel.displayName,
                subtitle = channel.displayName,
                image = art(channel.thumb),
                shape = LauncherShape.LOGO,
                backdrop = program?.let { art(it.art ?: it.thumb) },
                summary = program?.summary?.let(::shortSummary),
                startsAt = program?.beginsAt?.let { it * 1000 },
                endsAt = program?.endsAt?.let { it * 1000 },
                live = true,
                open = launcherCardLink(CARD_CHANNEL, liveNowCardId(channel)),
            )
        }

        /** A programme the viewer asked to be reminded of. */
        fun ofReminder(reminder: ProgramReminder) = LauncherTile(
            id = CARD_REMINDER + ":" + launcherArtKey(reminder.key).take(20),
            kind = "reminder",
            title = reminder.title.ifEmpty { reminder.channelTitle },
            subtitle = reminder.channelTitle,
            startsAt = reminder.beginsAt * 1000,
            endsAt = reminder.endsAt?.let { it * 1000 },
            open = launcherCardLink(CARD_REMINDER, reminder.key),
        )

        private fun episodeCode(item: MediaItem): String? = if (item.parentIndex != null) formatEpisodeCode(item.parentIndex, item.index) else null

        /** The first sentences of [text], at most [SUMMARY] characters: enough for the stage, little to keep. */
        internal fun shortSummary(text: String): String? {
            val line = text.replace(WHITESPACE, " ").trim()
            if (line.length <= SUMMARY) return line.ifEmpty { null }
            val cut = line.take(SUMMARY)
            val sentence = maxOf(cut.lastIndexOf(". "), cut.lastIndexOf("! "), cut.lastIndexOf("? "))
            if (sentence > SUMMARY / 4) return cut.take(sentence + 1)
            return cut.substringBeforeLast(' ') + "…"
        }

        private val WHITESPACE = Regex("\\s+")
        private const val SUMMARY = 240

        /** A rating for adults only (FSK 18, NC-17, TV-MA, …), whatever country's: kept off a screensaver. */
        internal fun isAdultRating(rating: String?): Boolean {
            val plain = formatContentRating(rating).uppercase().replace("FSK", "").trim(' ', '-', '+', ':')
            return plain in ADULT
        }

        private val ADULT = setOf("18", "18A", "R18", "R 18", "NC-17", "TV-MA", "X", "XXX", "AO")
    }
}
