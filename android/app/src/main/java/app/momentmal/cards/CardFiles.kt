package app.momentmal.cards

import android.content.Context
import android.net.Uri
import android.provider.OpenableColumns
import app.momentmal.R
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.time.LocalDate

/** Storage Access Framework side of export / import. All methods return a localized status line or throw. */
class CardFiles(private val context: Context, private val repo: UserCardRepository) {

    fun exportName() = CardsZip.fileName(LocalDate.now().toString())

    suspend fun exportTo(uri: Uri): String = withContext(Dispatchers.IO) {
        val cards = repo.active()
        val topics = repo.topics()
        val out = context.contentResolver.openOutputStream(uri, "wt") ?: throw IOException("cannot write")
        out.use { CardsZip.write(it, cards, System.currentTimeMillis(), topics) }
        context.getString(R.string.cards_export_done, cards.size)
    }

    suspend fun importZip(uri: Uri): String = withContext(Dispatchers.IO) {
        val incoming = open(uri).use { CardsZip.readAll(it) }
        val r = repo.merge(incoming)
        context.getString(R.string.cards_import_zip_done, r.added, r.updated, r.deleted)
    }

    /** Result of reading an Anki file: either a preview to confirm, or a message to show. */
    sealed interface AnkiResult {
        data class Preview(val preview: ImportPreview) : AnkiResult
        data class Message(val text: String) : AnkiResult
    }

    suspend fun readAnki(uri: Uri): AnkiResult = withContext(Dispatchers.IO) {
        val name = displayName(uri)
        val isZip = open(uri).use { s -> ByteArray(4).let { b -> s.read(b) == 4 && b[0] == 'P'.code.toByte() && b[1] == 'K'.code.toByte() } }
        val parsed = try {
            if (isZip) readPackage(uri, name?.substringBeforeLast('.'))
            else AnkiText.parse(open(uri).use { it.readBytes().toString(Charsets.UTF_8) }, name)
        } catch (_: AnkiPackage.NeedsLegacyExport) {
            return@withContext AnkiResult.Message(context.getString(R.string.cards_anki_legacy))
        } catch (_: AnkiPackage.NotAnkiFile) {
            return@withContext AnkiResult.Message(context.getString(R.string.cards_anki_not_anki))
        }
        val preview = repo.preview(parsed)
        if (preview.toImport.isEmpty()) AnkiResult.Message(
            context.getString(R.string.cards_anki_nothing) +
                if (preview.duplicates > 0) " " + context.getString(R.string.cards_anki_duplicates, preview.duplicates) else "",
        ) else AnkiResult.Preview(preview)
    }

    /** Where Anki cards go: an existing topic, or a new one with this name (reused if the name exists). */
    sealed interface Target {
        data class Existing(val topicId: String) : Target
        data class New(val name: String) : Target
    }

    suspend fun importAnki(preview: ImportPreview, target: Target? = null): String {
        val topicId = when (target) {
            is Target.Existing -> target.topicId
            is Target.New -> target.name.takeIf { it.isNotBlank() }?.let { repo.createTopic(it).id }
            null -> null
        }
        val n = repo.importDrafts(preview.toImport, "anki", topicId)
        return context.getString(R.string.cards_anki_done, n)
    }

    private fun readPackage(uri: Uri, fallbackName: String?): ParsedDeck {
        val dir = File(context.cacheDir, "anki-import-${System.nanoTime()}")
        try {
            val db = open(uri).use { AnkiPackage.extractCollection(it, dir) }
            return AnkiPackage.readCollection(db, fallbackName)
        } finally {
            dir.deleteRecursively()
        }
    }

    private fun open(uri: Uri) = context.contentResolver.openInputStream(uri) ?: throw IOException("cannot open file")

    private fun displayName(uri: Uri): String? = runCatching {
        context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)?.use { c ->
            if (c.moveToFirst()) c.getString(0) else null
        }
    }.getOrNull()
}
