package com.edde746.plezy.input

/**
 * Plebz: what a remote's colour key does in the player, the viewer's to set (Plebz 2.x's `RemoteButtonFunction`).
 * [id] is stored and matches 2.x's names, so a 2.x backup carries over: never change one.
 */
enum class RemoteButtonFunction(val id: String) {
    NONE("none"),
    SUBTITLES("subtitles"),
    AUDIO_TRACK("audioTrack"),
    SKIP_MARKER("skipMarker"),
    CONTROLS("controls"),
    DESCRIPTION("description"),
    PLAYER_SETTINGS("playerSettings"),
    TRACKS("tracks"),
    CHAPTERS("chapters"),
    CHANNEL_LIST("channelList"),
    LAST_CHANNEL("lastChannel"),
}

/** Plebz: the four colour keys, in the order remotes print them, with what each does until the viewer sets it (2.x's). */
enum class RemoteColourKey(val key: InputKey, val default: RemoteButtonFunction) {
    RED(InputKey.PROG_RED, RemoteButtonFunction.SUBTITLES),
    GREEN(InputKey.PROG_GREEN, RemoteButtonFunction.AUDIO_TRACK),
    YELLOW(InputKey.PROG_YELLOW, RemoteButtonFunction.SKIP_MARKER),
    BLUE(InputKey.PROG_BLUE, RemoteButtonFunction.CONTROLS),
    ;

    companion object {
        fun of(key: InputKey): RemoteColourKey? = entries.firstOrNull { it.key == key }
    }
}

/** Plebz: the index in [numbers] of the channel numbered [typed], leading zeros ignored on either side; -1 for none. */
fun channelIndexForNumber(numbers: List<String?>, typed: String): Int {
    val wanted = typed.toIntOrNull() ?: return -1
    return numbers.indexOfFirst { it?.trim()?.toIntOrNull() == wanted }
}
