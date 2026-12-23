package com.edde746.plezy.catalog.plex

import com.edde746.plezy.catalog.CatalogItem
import com.edde746.plezy.model.MediaPersonDetails

/*
 * Plebz: the Plex person page's data, read from Plex Discover (`/library/people/{id}` and its `/credits`), as Plebz
 * 2.x's person page reads it.
 */

/**
 * A person as Plex Discover knows them.
 *
 * @param departments the kinds of work Discover credits them with (`Actor`, `Producer`, …), in its order.
 * @param knownFor what they are best known for (`Acting`), as Discover words it.
 */
data class PlexCatalogPerson(
    val id: String,
    val name: String?,
    val thumbUrl: String?,
    val details: MediaPersonDetails,
    val departments: List<String>,
    val knownFor: String?,
)

/**
 * One title of a person's filmography: [item] as Explore opens it, [role] the character or job, [group] the credit
 * group Discover filed it under (`Actor`, `Producer`, `appeared`).
 */
data class CatalogPersonCredit(val item: CatalogItem, val role: String?, val group: String) {
    /** A guest appearance (talk shows, documentaries), shown after the work proper. */
    val isAppearance: Boolean get() = group.equals("appeared", ignoreCase = true)
}
