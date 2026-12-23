package com.edde746.plezy.presentation.trailerstage

/**
 * Plebz: one name per genre across languages and spellings. Libraries are tagged by their agent: one says "Krimi",
 * the next "Crime", a third "Kriminalfilm"; Plex's own and TMDB's lists differ again ("Action & Adventure",
 * "Action/Abenteuer"). The trailer stage offers each genre once under its German name and asks every library for all
 * of its spellings, so one pick reaches every library (the user's call 2026-12-20). A name the table doesn't know stays
 * as it is.
 */
object PlebzGenreNames {
    private val groups: List<Pair<String, List<String>>> = listOf(
        "Action" to listOf("action"),
        "Abenteuer" to listOf("abenteuer", "adventure"),
        "Action & Abenteuer" to listOf("action & adventure", "action & abenteuer", "action/adventure", "action/abenteuer", "action and adventure"),
        "Animation" to listOf("animation", "zeichentrick", "animationsfilm"),
        "Biografie" to listOf("biografie", "biographie", "biography", "biopic"),
        "Kinder" to listOf("kinder", "kids", "children", "kinderfilm"),
        "Komödie" to listOf("komödie", "comedy"),
        "Krimi" to listOf("krimi", "crime", "kriminalfilm"),
        "Dokumentarfilm" to listOf("dokumentarfilm", "dokumentation", "documentary"),
        "Drama" to listOf("drama"),
        "Familie" to listOf("familie", "family", "familienfilm"),
        "Fantasy" to listOf("fantasy"),
        "Historie" to listOf("historie", "history", "historisch", "geschichte", "historienfilm"),
        "Horror" to listOf("horror", "horrorfilm"),
        "Liebesfilm" to listOf("liebesfilm", "romance", "romantik", "romanze"),
        "Musik" to listOf("musik", "music"),
        "Musical" to listOf("musical"),
        "Mystery" to listOf("mystery"),
        "Science-Fiction" to listOf("science fiction", "science-fiction", "sci-fi", "scifi"),
        "Sci-Fi & Fantasy" to listOf("sci-fi & fantasy"),
        "Thriller" to listOf("thriller"),
        "Kriegsfilm" to listOf("kriegsfilm", "war", "krieg"),
        "Krieg & Politik" to listOf("krieg & politik", "war & politics"),
        "Western" to listOf("western"),
        "TV-Film" to listOf("tv-film", "tv film", "tv movie", "fernsehfilm"),
        "Reality-TV" to listOf("reality-tv", "reality", "reality tv"),
        "Talkshow" to listOf("talkshow", "talk show", "talk"),
        "Nachrichten" to listOf("nachrichten", "news"),
        "Seifenoper" to listOf("seifenoper", "soap"),
        "Sport" to listOf("sport", "sports"),
        "Reise" to listOf("reise", "travel"),
        "Kochen" to listOf("kochen", "food"),
        "Spielshow" to listOf("spielshow", "game show", "game-show"),
        "Kurzfilm" to listOf("kurzfilm", "short"),
    )

    private val byKey: Map<String, String> = buildMap {
        for ((label, spellings) in groups) for (spelling in spellings) put(spelling, label)
    }

    /** The one name of the genre [name] spells: its German name when the table knows it, else [name] trimmed. */
    fun label(name: String): String {
        val trimmed = name.trim()
        return byKey[trimmed.lowercase()] ?: trimmed
    }
}
