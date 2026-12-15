package app.momentmal.cards

import java.io.File
import java.io.IOException
import java.io.InputStream
import java.util.zip.ZipInputStream

/** A card about to be imported (no id yet). */
data class CardDraft(
    val front: String,
    val back: String,
    val notes: String? = null,
    val tags: List<String> = emptyList(),
    /** Anki deck the note came from, if known. */
    val deck: String? = null,
)

data class ParsedDeck(val drafts: List<CardDraft>, val deckName: String?)

/** What an import would do, shown before the user confirms. */
data class ImportPreview(val toImport: List<CardDraft>, val duplicates: Int, val deckName: String?)

object Dedup {
    private fun key(front: String, back: String) = front.trim() + "\u0000" + back.trim()

    /** Drops drafts whose front+back already exist (in [existing] or earlier in the list). */
    fun preview(parsed: ParsedDeck, existing: List<Pair<String, String>>): ImportPreview {
        val seen = existing.mapTo(HashSet()) { key(it.first, it.second) }
        val keep = parsed.drafts.filter { seen.add(key(it.front, it.back)) }
        return ImportPreview(keep, parsed.drafts.size - keep.size, parsed.deckName)
    }
}

/** HTML → plain text for Anki fields. Keeps line breaks, drops [sound:…] tags and media. */
object Html {
    private val SOUND = Regex("""\[sound:[^\]]*]""")
    private val SCRIPT_STYLE = Regex("""(?is)<(script|style)\b[^>]*>.*?</\1\s*>""")
    private val COMMENT = Regex("""(?s)<!--.*?-->""")
    private val BR = Regex("""(?i)<br\s*/?>""")
    private val BLOCK_END = Regex("""(?i)</(div|p|li|tr|h[1-6]|ul|ol|table|blockquote)\s*>""")
    private val LI = Regex("""(?i)<li\b[^>]*>""")
    private val TAG = Regex("""</?[a-zA-Z][^>]*>""")
    private val ENTITY = Regex("""&(#[0-9]{1,7}|#[xX][0-9a-fA-F]{1,6}|[a-zA-Z][a-zA-Z0-9]{1,31});""")
    private val NAMED = mapOf(
        "nbsp" to " ", "amp" to "&", "lt" to "<", "gt" to ">", "quot" to "\"", "apos" to "'",
        "ndash" to "–", "mdash" to "—", "hellip" to "…", "laquo" to "«", "raquo" to "»",
        "lsquo" to "‘", "rsquo" to "’", "ldquo" to "“", "rdquo" to "”", "bull" to "•", "middot" to "·",
        "euro" to "€", "copy" to "©", "reg" to "®", "deg" to "°", "times" to "×", "shy" to "",
        "auml" to "ä", "ouml" to "ö", "uuml" to "ü", "Auml" to "Ä", "Ouml" to "Ö", "Uuml" to "Ü", "szlig" to "ß",
        "aacute" to "á", "eacute" to "é", "iacute" to "í", "oacute" to "ó", "uacute" to "ú", "ntilde" to "ñ",
        "Aacute" to "Á", "Eacute" to "É", "Iacute" to "Í", "Oacute" to "Ó", "Uacute" to "Ú", "Ntilde" to "Ñ",
        "iquest" to "¿", "iexcl" to "¡",
    )

    fun strip(html: String): String {
        var t = html.replace("\r\n", "\n").replace('\r', '\n')
        t = SOUND.replace(t, "")
        t = SCRIPT_STYLE.replace(t, "")
        t = COMMENT.replace(t, "")
        t = BR.replace(t, "\n")
        t = BLOCK_END.replace(t, "\n")
        t = LI.replace(t, "• ")
        t = TAG.replace(t, "")
        t = decodeEntities(t)
        return tidy(t)
    }

    /** Only removes [sound:…] and normalizes whitespace (for fields marked as plain text). */
    fun plain(text: String): String = tidy(SOUND.replace(text.replace("\r\n", "\n").replace('\r', '\n'), ""))

    fun decodeEntities(s: String): String = ENTITY.replace(s) { m ->
        val e = m.groupValues[1]
        when {
            e.startsWith("#x") || e.startsWith("#X") -> e.substring(2).toIntOrNull(16)?.let(::codePoint)
            e.startsWith("#") -> e.substring(1).toIntOrNull()?.let(::codePoint)
            else -> NAMED[e]
        } ?: m.value
    }

    private fun codePoint(cp: Int): String? =
        if (cp in 1..0x10FFFF && cp !in 0xD800..0xDFFF) String(Character.toChars(cp)) else null

    private fun tidy(s: String): String = s.replace(' ', ' ')
        .lines().joinToString("\n") { it.replace(Regex("[ \t]+"), " ").trim() }
        .replace(Regex("\n{3,}"), "\n\n")
        .trim()
}

/**
 * Anki "Notes in plain text" export (.txt / .tsv / .csv). Honours the header lines
 * `#separator:`, `#html:`, `#tags column:`, `#deck:`, `#deck column:`, `#notetype column:`,
 * `#guid column:`; other lines starting with # are skipped. Fields may be quoted ("a ""b""").
 * First content field = front, second = back.
 */
object AnkiText {
    fun parse(text: String, fileName: String? = null): ParsedDeck {
        val src = text.removePrefix("﻿").replace("\r\n", "\n").replace('\r', '\n')
        var sep: Char? = null
        var html: Boolean? = null
        var deck: String? = null
        var tagsCol: Int? = null
        val special = mutableSetOf<Int>() // 0-based columns that aren't note fields
        var deckCol: Int? = null

        // header lines
        for (line in src.lineSequence()) {
            if (!line.startsWith("#")) { if (line.isNotBlank()) break else continue }
            val key = line.substring(1).substringBefore(':').trim().lowercase()
            val value = line.substringAfter(':', "").trim()
            when (key) {
                "separator" -> sep = separator(value)
                "html" -> html = value.equals("true", true)
                "deck" -> deck = value.ifEmpty { null }
                "tags column" -> value.toIntOrNull()?.let { tagsCol = it - 1; special += it - 1 }
                "deck column" -> value.toIntOrNull()?.let { deckCol = it - 1; special += it - 1 }
                "notetype column", "guid column" -> value.toIntOrNull()?.let { special += it - 1 }
            }
        }
        val firstData = src.lineSequence().firstOrNull { it.isNotBlank() && !it.startsWith("#") }.orEmpty()
        val separator = sep ?: guessSeparator(firstData, fileName)
        // Without a header we can't know; Anki exports HTML by default, so strip it.
        val isHtml = html ?: true
        fun clean(s: String) = if (isHtml) Html.strip(s) else Html.plain(s)

        val drafts = mutableListOf<CardDraft>()
        val deckCounts = mutableMapOf<String, Int>()
        for (row in records(src, separator)) {
            val fields = row.withIndex().filter { it.index !in special }.map { it.value }
            if (fields.size < 2) continue
            val front = clean(fields[0])
            val back = clean(fields[1])
            if (front.isEmpty() || back.isEmpty()) continue
            val tags = tagsCol?.let { row.getOrNull(it) }?.split(' ', ',')?.map { it.trim() }?.filter { it.isNotEmpty() }.orEmpty()
            val d = deckCol?.let { row.getOrNull(it) }?.trim()?.ifEmpty { null } ?: deck
            d?.let { deckCounts.merge(it, 1, Int::plus) }
            drafts += CardDraft(front, back, tags = tags, deck = d)
        }
        val name = deckCounts.maxByOrNull { it.value }?.key ?: deck ?: fileName?.substringBeforeLast('.')?.ifBlank { null }
        return ParsedDeck(drafts.map { if (it.deck == null) it.copy(deck = name) else it }, name)
    }

    fun separator(v: String): Char? = when (v.lowercase()) {
        "tab", "\\t" -> '\t'
        "comma", "," -> ','
        "semicolon", ";" -> ';'
        "space", " " -> ' '
        "pipe", "|" -> '|'
        "colon", ":" -> ':'
        else -> v.singleOrNull()
    }

    private fun guessSeparator(line: String, fileName: String?): Char = when {
        '\t' in line -> '\t'
        fileName?.lowercase()?.endsWith(".csv") == true -> ','
        ';' in line && ',' !in line -> ';'
        else -> ','
    }

    /** Splits [src] into records; quoted fields may contain separators, quotes ("") and newlines. Skips # lines. */
    fun records(src: String, sep: Char): List<List<String>> {
        val out = mutableListOf<List<String>>()
        var i = 0
        val n = src.length
        while (i < n) {
            // at the start of a record
            if (src[i] == '\n') { i++; continue }
            if (src[i] == '#') { i = src.indexOf('\n', i).let { if (it < 0) n else it + 1 }; continue }
            val row = mutableListOf<String>()
            val f = StringBuilder()
            var quoted = false
            var atFieldStart = true
            while (i < n) {
                val c = src[i]
                if (quoted) {
                    if (c == '"') {
                        if (i + 1 < n && src[i + 1] == '"') { f.append('"'); i += 2; continue }
                        quoted = false; i++; continue
                    }
                    f.append(c); i++; continue
                }
                if (c == '"' && atFieldStart) { quoted = true; atFieldStart = false; i++; continue }
                if (c == sep) { row += f.toString(); f.clear(); atFieldStart = true; i++; continue }
                if (c == '\n') { i++; break }
                f.append(c); atFieldStart = false; i++
            }
            row += f.toString()
            if (row.any { it.isNotBlank() }) out += row
        }
        return out
    }
}

/** Anki .apkg / .colpkg (a zip with an SQLite collection). */
object AnkiPackage {
    sealed interface Choice {
        data class Use(val entry: String) : Choice
        /** Only the new zstd format (collection.anki21b): ask for a "Support older Anki versions" export. */
        data object NeedsLegacy : Choice
        data object NotAnki : Choice
    }

    /**
     * Newer Anki writes `collection.anki21b` plus a dummy `collection.anki2` ("please update Anki"),
     * so `anki21b` without `anki21` means the real data isn't readable here.
     */
    fun chooseCollection(entries: Collection<String>): Choice = when {
        "collection.anki21" in entries -> Choice.Use("collection.anki21")
        "collection.anki21b" in entries -> Choice.NeedsLegacy
        "collection.anki2" in entries -> Choice.Use("collection.anki2")
        else -> Choice.NotAnki
    }

    class NeedsLegacyExport : IOException("collection.anki21b (zstd) is not supported")
    class NotAnkiFile : IOException("not an Anki package")

    /** One row of the notes table: fields separated by \u001f, first = front, second = back. */
    fun noteToDraft(flds: String, tags: String?, deck: String?): CardDraft? {
        val parts = flds.split('\u001f')
        if (parts.size < 2) return null
        val front = Html.strip(parts[0])
        val back = Html.strip(parts[1])
        if (front.isEmpty() || back.isEmpty()) return null
        val t = tags.orEmpty().split(' ').map { it.trim() }.filter { it.isNotEmpty() }
        return CardDraft(front, back, tags = t, deck = deck)
    }

    /** Copies the collection out of the zip into [workDir]; returns the SQLite file. */
    fun extractCollection(input: InputStream, workDir: File): File {
        workDir.mkdirs()
        val names = mutableSetOf<String>()
        val wanted = setOf("collection.anki21", "collection.anki2")
        ZipInputStream(input).use { zip ->
            while (true) {
                val e = zip.nextEntry ?: break
                names += e.name
                if (e.name in wanted) File(workDir, e.name).outputStream().use { zip.copyTo(it) }
            }
        }
        return when (val c = chooseCollection(names)) {
            is Choice.Use -> File(workDir, c.entry)
            Choice.NeedsLegacy -> throw NeedsLegacyExport()
            Choice.NotAnki -> throw NotAnkiFile()
        }
    }

    /** Reads notes from the SQLite collection (Android only). */
    fun readCollection(db: File, fallbackName: String?): ParsedDeck {
        val sql = android.database.sqlite.SQLiteDatabase.openDatabase(
            db.path, null,
            android.database.sqlite.SQLiteDatabase.OPEN_READONLY or android.database.sqlite.SQLiteDatabase.NO_LOCALIZED_COLLATORS,
        )
        sql.use { s ->
            val deckNames = deckNames(s)
            val drafts = mutableListOf<CardDraft>()
            val counts = mutableMapOf<String, Int>()
            s.rawQuery(
                "SELECT n.flds, n.tags, (SELECT c.did FROM cards c WHERE c.nid = n.id LIMIT 1) FROM notes n ORDER BY n.id",
                null,
            ).use { cur ->
                while (cur.moveToNext()) {
                    val deck = if (cur.isNull(2)) null else deckNames[cur.getLong(2)]
                    noteToDraft(cur.getString(0).orEmpty(), cur.getString(1), deck)?.let {
                        drafts += it
                        deck?.let { d -> counts.merge(d, 1, Int::plus) }
                    }
                }
            }
            val name = counts.maxByOrNull { it.value }?.key ?: fallbackName
            return ParsedDeck(drafts.map { if (it.deck == null) it.copy(deck = name) else it }, name)
        }
    }

    private fun deckNames(s: android.database.sqlite.SQLiteDatabase): Map<Long, String> {
        val out = mutableMapOf<Long, String>()
        // schema 11: JSON in col.decks
        runCatching {
            s.rawQuery("SELECT decks FROM col LIMIT 1", null).use { cur ->
                if (cur.moveToFirst()) out += parseDecksJson(cur.getString(0).orEmpty())
            }
        }
        // newer schema: a decks table (names use \u001f between levels)
        if (out.isEmpty()) runCatching {
            s.rawQuery("SELECT id, name FROM decks", null).use { cur ->
                while (cur.moveToNext()) out[cur.getLong(0)] = cur.getString(1).orEmpty().replace("\u001f", "::")
            }
        }
        return out
    }

    /** `{"1": {"name": "Default", ...}, "1712345": {"name": "Spanish::Verbs", ...}}` */
    fun parseDecksJson(json: String): Map<Long, String> = runCatching {
        val obj = kotlinx.serialization.json.Json.parseToJsonElement(json) as kotlinx.serialization.json.JsonObject
        obj.mapNotNull { (k, v) ->
            val name = ((v as? kotlinx.serialization.json.JsonObject)?.get("name") as? kotlinx.serialization.json.JsonPrimitive)?.content
            val id = k.toLongOrNull()
            if (id != null && !name.isNullOrBlank()) id to name else null
        }.toMap()
    }.getOrDefault(emptyMap())
}
