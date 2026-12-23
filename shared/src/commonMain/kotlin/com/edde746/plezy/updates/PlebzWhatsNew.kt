package com.edde746.plezy.updates

/**
 * Plebz: "Was ist neu", Plebz 2.x's `plebz_whats_new.dart`. The notes ship inside the app (`plebz/whats_new.md` in the
 * bundled files), one section per version: "## 2.0.0 (Build 983)" and the lines under it, newest first. A heading
 * without a build number ("## 2.1.0 (Entwurf)") and anything above the first heading are left out: a section shows only
 * once it names the build that ships it.
 */
data class PlebzWhatsNewEntry(val version: String, val build: Int, val lines: List<String>)

/** The bundled file's folder and name ([com.edde746.plezy.app.AppPlatform.bundledTexts]). */
const val PLEBZ_WHATS_NEW_FOLDER = "plebz"
const val PLEBZ_WHATS_NEW_FILE = "whats_new.md"

/** The sections of [source], newest first. */
fun parsePlebzWhatsNew(source: String): List<PlebzWhatsNewEntry> {
    val entries = mutableListOf<PlebzWhatsNewEntry>()
    var version: String? = null
    var build: Int? = null
    var lines = mutableListOf<String>()
    fun close() {
        val v = version
        val b = build
        if (v != null && b != null) entries += PlebzWhatsNewEntry(v, b, lines.trimBlank())
    }
    for (raw in source.replace("\r\n", "\n").split('\n')) {
        val line = raw.trimEnd()
        if (line.startsWith("## ")) {
            close()
            val heading = line.removePrefix("## ").trim()
            build = PlebzReleases.buildNumberOf(heading)
            version = heading.split(Regex("\\s")).first()
            lines = mutableListOf()
        } else if (version != null) {
            lines += line
        }
    }
    close()
    return entries.sortedByDescending { it.build }
}

private fun List<String>.trimBlank(): List<String> = dropWhile { it.isBlank() }.dropLastWhile { it.isBlank() }

/**
 * What changed since [lastSeen] up to and including [current]: every section in between, so an update that skipped a
 * release still tells of it. With nothing seen before, only the newest section at or below [current].
 */
fun plebzWhatsNewSince(entries: List<PlebzWhatsNewEntry>, lastSeen: Int, current: Int): List<PlebzWhatsNewEntry> {
    val upToCurrent = entries.filter { it.build <= current }
    if (lastSeen <= 0) return upToCurrent.take(1)
    return upToCurrent.filter { it.build > lastSeen }
}

/** One line of notes as the dialog draws it: [kind], its [parts] (bold or not), and whether a gap comes before it. */
data class PlebzNoteLine(val kind: Kind, val parts: List<Part>, val gapBefore: Boolean, val indented: Boolean = false) {
    enum class Kind { HEADING, BULLET, TEXT }

    data class Part(val text: String, val bold: Boolean)
}

/**
 * One section's notes, or a release body written the same way, as lines: "- " bullets, "### " sub-headings (bold),
 * "**words**" bold, runs of blank lines one gap (2.x's `plebzNotesSpan`).
 */
fun plebzNoteLines(notes: String): List<PlebzNoteLine> {
    val out = mutableListOf<PlebzNoteLine>()
    var gap = false
    for (raw in notes.replace("\r\n", "\n").split('\n')) {
        val line = raw.trimEnd()
        if (line.isBlank()) {
            gap = out.isNotEmpty()
            continue
        }
        val trimmed = line.trimStart()
        out += when {
            trimmed.startsWith("#") ->
                PlebzNoteLine(PlebzNoteLine.Kind.HEADING, listOf(PlebzNoteLine.Part(trimmed.replace(Regex("^#+\\s*"), ""), bold = true)), gap)
            trimmed.startsWith("- ") || trimmed.startsWith("* ") ->
                PlebzNoteLine(PlebzNoteLine.Kind.BULLET, inline(trimmed.substring(2).trim()), gap, indented = line.length - trimmed.length >= 2)
            else -> PlebzNoteLine(PlebzNoteLine.Kind.TEXT, inline(trimmed), gap)
        }
        gap = false
    }
    return out
}

private val BOLD = Regex("""\*\*(.+?)\*\*""")

private fun inline(text: String): List<PlebzNoteLine.Part> {
    val parts = mutableListOf<PlebzNoteLine.Part>()
    var at = 0
    for (match in BOLD.findAll(text)) {
        if (match.range.first > at) parts += PlebzNoteLine.Part(text.substring(at, match.range.first), bold = false)
        parts += PlebzNoteLine.Part(match.groupValues[1], bold = true)
        at = match.range.last + 1
    }
    if (at < text.length) parts += PlebzNoteLine.Part(text.substring(at), bold = false)
    return parts
}
