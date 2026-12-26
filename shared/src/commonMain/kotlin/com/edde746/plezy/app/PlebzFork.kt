package com.edde746.plezy.app

/**
 * Plebz's switches over what this app talks to (Plebz). Plebz sends nothing to Plezy's developer's servers and
 * does not offer Plezy's releases as updates, so these stay off; PlebzForkGuardTest fails when one turns on, and
 * when an upstream merge brings in another address of Plezy's server.
 *
 * Getters rather than constants, so the code they guard is not dead code to the compiler.
 */
object PlebzFork {
    /** The Plezy release this app is merged up to (branch `upstream`, tag `upstream/<version>`); shown nowhere. */
    const val UPSTREAM_VERSION: String = "3.0.0 Beta 12"

    /** The app's name in this fork. */
    const val APP_NAME: String = "Plebz"

    /**
     * What the app calls itself to every server (Plex's product, Jellyfin's and Emby's client, the User-Agent), so an
     * admin sees Plebz and not Plezy (the user's call, 2026-12-26; "Plezy" until 2.1.0). The device ids stay, sign-ins hang
     * on them. Keys that data is kept under stay Plezy's too (`JellyfinAccountPreferences.DISPLAY_PREFERENCES_CLIENT`).
     */
    const val CLIENT_NAME: String = APP_NAME

    /** The scheme of the app's own links (Plezy's `plezy://`), as in the manifest's `linkScheme`. */
    const val LINK_SCHEME: String = "plebz"

    /** Uploading logs to Plezy's log relay (Settings › Logs, the startup failure screen). */
    val logUploadAvailable: Boolean get() = false

    /** Checking Plezy's GitHub releases for a newer version. Plebz brings its own updates. */
    val upstreamUpdatesAvailable: Boolean get() = false

    /**
     * The theme picker offers Plebz's Clean Material 3 Expressive themes (Graphite and OLED Black with 5 signal
     * accents) instead of Plezy's built-ins, presets and Custom.
     */
    val cleanThemesOnly: Boolean get() = true

    /**
     * Receiving casts from other devices on the network (Plezy 3.0's receiver, listening on every interface): Plebz 2.x
     * never had one, so it starts off everywhere until switched on under Settings (the stored choice wins).
     */
    val castReceiverByDefault: Boolean get() = false

    /** Watch Together (rooms on Plezy's relay): Plebz 2.x has none, so Home offers no way in. */
    val watchTogether: Boolean get() = false

    /** Plezy's alternative home-screen icons; Plebz has its one mark, so Appearance offers no icon choice. */
    val appIconChoice: Boolean get() = false

    /** Appearance offers Plebz's Layout (Automatic, TV, tablet, phone, desktop) in place of General's Force TV mode. */
    val layoutChoice: Boolean get() = true

    /**
     * The TV layout takes Plebz 2.x's arrangement in place of Plezy's: Home opens on the spotlight (the focused title's
     * name, facts and summary over its picture) with the row in use under it.
     */
    val tvArrangement: Boolean get() = true

    /**
     * A destination picked in the navigation shows its main page, never the detail page left open there earlier (the
     * user's wish, 2026-12-18): Home is Home again however long ago a film was opened from it. Plezy shows every
     * destination's stack as it was left. Back from another destination's root to the first one does the same.
     */
    val pickShowsRoot: Boolean get() = true

    /**
     * The system's captions switch (Android's accessibility settings) turns "off" and "forced only" into full subtitles.
     * Off, as in Plebz 1.x: the choice follows the account's and the title's settings alone, the same on every device.
     */
    val systemCaptionsChooseSubtitles: Boolean get() = false

    /**
     * Settings as Plebz 2.x orders them: topics in three groups, each a page of its own, the topics' column beside the
     * page on a TV ([com.edde746.plezy.presentation.settings.PlebzTopic]). Plezy's own tests of its settings screens
     * switch it off for their run, keeping Plezy's hub.
     */
    var settingsTopics: Boolean = true
}
