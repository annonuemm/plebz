package com.edde746.plezy.presentation.home

import com.edde746.plezy.model.MediaHub

/**
 * Plebz: a row Plex puts together itself for an occasion ("Santa's Nice List" at Christmas) out of the library's titles,
 * one per film library. The server names it `<kind>.curated.<library>.<number>`; its title changes with the season and
 * tells nothing. Owners' own collections are `custom.collection…`, everything else names what it lists.
 */
internal val MediaHub.isPlexCurated: Boolean get() = identifier?.split('.')?.getOrNull(1)?.lowercase() == "curated"
