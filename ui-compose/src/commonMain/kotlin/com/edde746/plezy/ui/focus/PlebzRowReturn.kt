package com.edde746.plezy.ui.focus

import androidx.compose.runtime.Composable
import androidx.compose.runtime.saveable.listSaver
import androidx.compose.runtime.saveable.rememberSaveable

/**
 * Plebz: the card each row of a detail page was left on, by the row's section and the card's focus key. Coming back up or
 * down into a row goes to that card: a row left at its far end no longer holds its first card, so a hand-over to that one
 * found nothing and the cursor was gone from the screen (the user, 2027-01-01).
 */
internal class PlebzRowReturn(entries: List<String> = emptyList()) {
    private val cards = entries.chunked(2).associateTo(HashMap()) { (section, card) -> section to card }

    /** Focus leaves [section] from [card] (null: an element without a focus key, which changes nothing). */
    fun leave(section: String, card: String?) {
        if (card != null) cards[section] = card
    }

    /** The card [section] was left on, while the row still has it ([has]). */
    fun card(section: String, has: (String) -> Boolean): String? = cards[section]?.takeIf(has)

    internal fun entries(): List<String> = cards.flatMap { listOf(it.key, it.value) }
}

/** Kept with the page, so the rows know their cards after a title opened from one of them, too. */
@Composable
internal fun rememberPlebzRowReturn(): PlebzRowReturn =
    rememberSaveable(saver = listSaver({ it.entries() }, { PlebzRowReturn(it) })) { PlebzRowReturn() }
