package com.edde746.plezy.presentation.settings

import com.edde746.plezy.data.settings.DeviceSettingsRepository
import com.edde746.plezy.strings.T
import kotlinx.coroutines.CoroutineScope

/**
 * Plebz: which remote key does what in the player (Plebz 2.x's remote keys page), read-only. Each row takes focus with
 * an empty action, so a remote can scroll the page. It mirrors the player's key handling (`PlayerStore.onKeyDown`,
 * `remoteKey`, `PlayerKeys`, `Hotkeys`): a change there belongs here too. The colour keys are set on the page that
 * links here.
 */
internal class PlebzRemoteKeysPage(
    settings: DeviceSettingsRepository,
    parentScope: CoroutineScope,
) : RowPageStore(settings, parentScope, { T.plebzRemoteKeys.title }) {
    init {
        start(emptyList())
    }

    override fun header(): String = T.plebzRemoteKeys.intro

    override fun build(rows: Rows): List<SettingsGroup> {
        val k = T.plebzRemoteKeys
        fun row(id: String, key: String, does: String) = rows.link(id, key, does, null, LinkTrailing.NONE, subtitleLines = 3) {}
        return listOf(
            SettingsGroup(
                "playback",
                k.playbackGroup,
                listOf(
                    row("ok", k.keyOk, k.doOk),
                    row("play_pause", k.keyPlayPause, k.doPlayPause),
                    row("stop", k.keyStop, k.doStop),
                    row("seek", k.keySeek, k.doSeek),
                    row("track", k.keyTrack, k.doTrack),
                    row("left_right", k.keyLeftRight, k.doLeftRight),
                    row("up_down", k.keyUpDown, k.doUpDown),
                    row("back", k.keyBack, k.doBack),
                    row("info", k.keyInfo, k.doInfo),
                    row("subtitles", k.keySubtitles, k.doSubtitles),
                    row("audio", k.keyAudio, k.doAudio),
                ),
            ),
            SettingsGroup(
                "live",
                k.liveGroup,
                listOf(
                    row("live_up_down", k.keyLiveUpDown, k.doLiveUpDown),
                    row("live_left", k.keyLiveLeft, k.doLiveLeft),
                    row("live_right", k.keyLiveRight, k.doLiveRight),
                    row("channel", k.keyChannel, k.doChannel),
                    row("digits", k.keyDigits, k.doDigits),
                    row("last", k.keyLast, k.doLast),
                    row("guide", k.keyGuide, k.doGuide),
                ),
            ),
            SettingsGroup(
                "receiver",
                k.receiverGroup,
                listOf(
                    row("space", k.keySpace, k.doSpace),
                    row("escape", k.keyEscape, k.doEscape),
                    row("letter_i", k.keyLetterI, k.doLetterI),
                    row("letter_x", k.keyLetterX, k.doLetterX),
                    row("letter_s", k.keyLetterS, k.doLetterS),
                    row("letter_a", k.keyLetterA, k.doLetterA),
                ),
                footer = k.receiverIntro,
            ),
        )
    }
}
