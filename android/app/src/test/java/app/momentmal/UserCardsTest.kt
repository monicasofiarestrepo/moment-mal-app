package app.momentmal

import app.momentmal.cards.AnkiPackage
import app.momentmal.cards.AnkiText
import app.momentmal.cards.CardMerge
import app.momentmal.cards.CardsFile
import app.momentmal.cards.CardsZip
import app.momentmal.cards.Dedup
import app.momentmal.cards.Html
import app.momentmal.cards.ParsedDeck
import app.momentmal.cards.CardDraft
import app.momentmal.content.Catalog
import app.momentmal.content.Presenter
import app.momentmal.content.UserCard
import app.momentmal.content.UserDeck
import app.momentmal.data.UserCardEntity
import app.momentmal.session.SessionEngine
import app.momentmal.session.SessionMode
import app.momentmal.srs.Fsrs
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import kotlin.random.Random

class UserCardsTest {

    private fun card(id: String, front: String = "Q $id", back: String = "A $id", updated: Long = 1, deleted: Boolean = false, tags: String = "") =
        UserCardEntity(id = id, front = front, back = back, tags = tags, createdAt = 1, updatedAt = updated, deleted = deleted)

    // ------------------------------------------------------------ HTML

    @Test fun stripsHtmlKeepsLineBreaks() {
        val s = Html.strip("<div>Hola&nbsp;<b>mundo</b></div><div>línea 2<br>línea 3</div>[sound:hola.mp3]<img src=\"x.png\">")
        assertEquals("Hola mundo\nlínea 2\nlínea 3", s)
    }

    @Test fun decodesEntities() {
        assertEquals("a < b & c > d \"x\" 'y' é € ✓", Html.strip("a &lt; b &amp; c &gt; d &quot;x&quot; &#39;y&#39; &eacute; &#x20AC; &#10003;"))
        assertEquals("&unknown; stays", Html.strip("&unknown; stays"))
    }

    @Test fun dropsScriptsStylesAndComments() {
        assertEquals("Text", Html.strip("<style>.a{color:red}</style><!-- c --><script>alert(1)</script>Text"))
    }

    @Test fun plainKeepsAngleBrackets() {
        assertEquals("1 < 2 > 0", Html.plain("1 < 2 > 0 [sound:a.mp3]"))
    }

    // ------------------------------------------------------------ Anki text

    @Test fun parsesTabSeparatedWithHeaders() {
        val txt = """
            #separator:tab
            #html:true
            #tags column:3
            #deck:Vocabulario
            casa	<b>house</b>	noun basics
            # a comment line
            perro	dog<br>(animal)
            sololine
        """.trimIndent()
        val d = AnkiText.parse(txt, "vocab.txt")
        assertEquals(2, d.drafts.size)
        assertEquals(CardDraft("casa", "house", tags = listOf("noun", "basics"), deck = "Vocabulario"), d.drafts[0])
        assertEquals("dog\n(animal)", d.drafts[1].back)
        assertEquals("Vocabulario", d.deckName)
    }

    @Test fun parsesQuotedCsvWithNewlinesAndEscapedQuotes() {
        val csv = "#separator:comma\n#html:false\n\"Front, with comma\",\"Back \"\"quoted\"\"\nsecond line\"\nplain,<keep>\n"
        val d = AnkiText.parse(csv, "x.csv")
        assertEquals(2, d.drafts.size)
        assertEquals("Front, with comma", d.drafts[0].front)
        assertEquals("Back \"quoted\"\nsecond line", d.drafts[0].back)
        assertEquals("<keep>", d.drafts[1].back) // html:false keeps text as-is
        assertEquals("x", d.deckName) // falls back to the file name
    }

    @Test fun guessesSeparatorAndSkipsSpecialColumns() {
        val txt = "#separator:Semicolon\n#guid column:1\n#notetype column:2\n#deck column:3\nabc;Basic;Deck A;Front;Back\n"
        val d = AnkiText.parse(txt)
        assertEquals(listOf(CardDraft("Front", "Back", deck = "Deck A")), d.drafts)
        assertEquals("Deck A", d.deckName)
        // no header: tab detected
        assertEquals("b", AnkiText.parse("a\tb\n").drafts.single().back)
    }

    @Test fun handlesCrLfAndBom() {
        val d = AnkiText.parse("﻿#separator:tab\r\nuno\tone\r\ndos\ttwo\r\n")
        assertEquals(listOf("uno" to "one", "dos" to "two"), d.drafts.map { it.front to it.back })
    }

    // ------------------------------------------------------------ Anki package

    @Test fun choosesCollection() {
        assertEquals(AnkiPackage.Choice.Use("collection.anki21"), AnkiPackage.chooseCollection(listOf("collection.anki2", "collection.anki21", "media")))
        assertEquals(AnkiPackage.Choice.NeedsLegacy, AnkiPackage.chooseCollection(listOf("collection.anki2", "collection.anki21b", "media")))
        assertEquals(AnkiPackage.Choice.Use("collection.anki2"), AnkiPackage.chooseCollection(listOf("collection.anki2", "media")))
        assertEquals(AnkiPackage.Choice.NotAnki, AnkiPackage.chooseCollection(listOf("cards.json")))
    }

    @Test fun extractCollectionReportsNewFormat() {
        val zip = ByteArrayOutputStream().also { out ->
            ZipOutputStream(out).use { z ->
                z.putNextEntry(ZipEntry("collection.anki2")); z.write(byteArrayOf(1)); z.closeEntry()
                z.putNextEntry(ZipEntry("collection.anki21b")); z.write(byteArrayOf(2)); z.closeEntry()
            }
        }.toByteArray()
        val dir = kotlin.io.path.createTempDirectory("anki").toFile()
        try {
            AnkiPackage.extractCollection(ByteArrayInputStream(zip), dir)
            org.junit.Assert.fail()
        } catch (_: AnkiPackage.NeedsLegacyExport) {
        }
    }

    @Test fun noteFieldsBecomeFrontAndBack() {
        val d = AnkiPackage.noteToDraft("<b>Frage</b>\u001fAntwort[sound:x.mp3]\u001fextra", " tag1 tag2 ", "Deck")!!
        assertEquals(CardDraft("Frage", "Antwort", tags = listOf("tag1", "tag2"), deck = "Deck"), d)
        assertNull(AnkiPackage.noteToDraft("only one field", "", null))
        assertEquals(mapOf(1L to "Default", 17L to "Lang::Verbs"), AnkiPackage.parseDecksJson("""{"1":{"name":"Default"},"17":{"name":"Lang::Verbs","x":1}}"""))
    }

    @Test fun dedupSkipsExactDuplicates() {
        val parsed = ParsedDeck(listOf(CardDraft("a", "1"), CardDraft("b", "2"), CardDraft("a", "1"), CardDraft("c", "3")), "D")
        val p = Dedup.preview(parsed, existing = listOf("b" to "2", "a" to "other"))
        assertEquals(listOf("a", "c"), p.toImport.map { it.front })
        assertEquals(2, p.duplicates)
    }

    // ------------------------------------------------------------ zip + json

    @Test fun zipRoundTrip() {
        val cards = listOf(
            card("my-aaa", front = "¿Qué?\nline", tags = "x,y").copy(notes = "hint", source = "anki:Demo"),
            card("my-bbb"),
            card("my-ccc", deleted = true),
        )
        val bytes = ByteArrayOutputStream().also { CardsZip.write(it, cards, exportedAt = 42) }.toByteArray()
        val names = ZipInputStream(ByteArrayInputStream(bytes)).use { z -> generateSequence { z.nextEntry?.name }.toList() }
        assertEquals(listOf("cards.json", "README.txt"), names)
        val back = CardsZip.read(ByteArrayInputStream(bytes))
        assertEquals(cards.filter { !it.deleted }, back) // tombstones aren't exported
    }

    @Test fun jsonFormatIsStableAndValidated() {
        val text = CardsFile.encode(listOf(card("my-aaa", tags = "t1,t2")), exportedAt = 5)
        assertTrue(text.contains("\"format\": \"momentmal-cards\""))
        assertTrue(text.contains("\"tags\": ["))
        val mixed = """{"format":"momentmal-cards","version":1,"exportedAt":1,"cards":[
            {"id":"my-ok","front":"f","back":"b","createdAt":1,"updatedAt":2},
            {"id":"de-nom-001","front":"f","back":"b","createdAt":1,"updatedAt":2},
            {"id":"my-empty","front":" ","back":"b","createdAt":1,"updatedAt":2},
            {"id":"my-gone","front":"","back":"","createdAt":1,"updatedAt":3,"deleted":true,"future":"ignored"}]}"""
        assertEquals(listOf("my-ok", "my-gone"), CardsFile.decode(mixed).map { it.id })
        try { CardsFile.decode("""{"format":"other","exportedAt":1,"cards":[]}"""); org.junit.Assert.fail() } catch (_: IllegalArgumentException) {}
    }

    // ------------------------------------------------------------ merge

    @Test fun mergeNewerWinsAndTombstonesPropagate() {
        val local = listOf(card("my-a", back = "old", updated = 10), card("my-b", updated = 20), card("my-c", updated = 5))
        val incoming = listOf(
            card("my-a", back = "new", updated = 11), // newer → wins
            card("my-b", back = "stale", updated = 19), // older → loses
            card("my-c", updated = 6, deleted = true), // deletion
            card("my-d", updated = 1), // new
            card("de-nom-001", updated = 99), // not a user id → ignored
        )
        val r = CardMerge.merge(local, incoming)
        val byId = r.merged.associateBy { it.id }
        assertEquals("new", byId["my-a"]!!.back)
        assertEquals("A my-b", byId["my-b"]!!.back)
        assertTrue(byId["my-c"]!!.deleted)
        assertNotNull(byId["my-d"])
        assertFalse("de-nom-001" in byId)
        assertEquals(setOf("my-a", "my-c", "my-d"), r.changedLocal.map { it.id }.toSet())
        assertEquals(1, r.added); assertEquals(1, r.updated); assertEquals(1, r.deleted)
        assertTrue(r.incomingOutdated) // my-b is newer locally
    }

    @Test fun mergeIsIdempotent() {
        val cards = listOf(card("my-a", updated = 3), card("my-b", updated = 4, deleted = true))
        val r = CardMerge.merge(cards, cards)
        assertTrue(r.changedLocal.isEmpty())
        assertFalse(r.incomingOutdated)
        val tie = CardMerge.merge(listOf(card("my-a", back = "local", updated = 3)), listOf(card("my-a", back = "remote", updated = 3)))
        assertEquals("local", tie.merged.single().back) // ties keep local
        assertTrue(tie.incomingOutdated)
    }

    // ------------------------------------------------------------ catalog + presenter + session

    private val base = Catalog.load { File(File("../../content"), it).readText() }

    private fun userCatalog(n: Int) = UserDeck.extend(
        base, (1..n).map { UserCard("my-n$it", "Front $it", "Back $it", tags = if (it % 2 == 0) listOf("even") else emptyList()) }, "My cards",
    )

    @Test fun deckOnlyAppearsWithCards() {
        assertSame(base, UserDeck.extend(base, emptyList(), "My cards"))
        val cat = userCatalog(2)
        val ref = cat.decks.last()
        assertEquals(UserDeck.ID, ref.id)
        assertEquals(UserDeck.DEFAULT_WEIGHT, ref.weight, 0.0)
        assertEquals(listOf("my-n1#qa", "my-n2#qa"), cat.byDeck[UserDeck.ID]!!.map { it.id })
        assertEquals(base.manifest.version, cat.manifest.version)
    }

    @Test fun presenterFlipsAndBuildsMcqFromOtherBacks() {
        val few = userCatalog(3)
        val p3 = Presenter(few)
        val c = few.byId["my-n1#qa"]!!
        val f = p3.flashcard(c, app.momentmal.content.Lang.ES)
        assertEquals("Front 1", f.front.last().text)
        assertEquals("Back 1", f.back.first().text)
        assertNull("too few cards for MCQ", p3.mcq(c, app.momentmal.content.Lang.ES, Random(1)))

        val many = userCatalog(6)
        val q = Presenter(many).mcq(many.byId["my-n2#qa"]!!, app.momentmal.content.Lang.EN, Random(2))!!
        assertEquals(4, q.options.size)
        assertEquals("Back 2", q.options[q.correct])
        assertTrue(q.options.all { it.startsWith("Back ") })
    }

    @Test fun userCardsTakePartInSessions() {
        val cat = userCatalog(5)
        val engine = SessionEngine(cat, Presenter(cat), Fsrs(), emptyMap(), SessionMode.Direct(UserDeck.ID), 0, rnd = Random(3))
        val item = engine.next()!!
        assertEquals(UserDeck.ID, item.card.deckId)
        // weighted mix: the user deck shows up in challenges too
        var mine = 0
        repeat(300) { seed ->
            val e = SessionEngine(cat, Presenter(cat), Fsrs(), emptyMap(), SessionMode.Challenge(1), 0, rnd = Random(seed))
            if (e.next()!!.card.deckId == UserDeck.ID) mine++
        }
        assertTrue("user deck picked sometimes: $mine/300", mine in 5..90)
    }

    @Test fun newIdsAreUserIds() {
        val ids = (1..50).map { UserDeck.newNoteId() }.toSet()
        assertEquals(50, ids.size)
        assertTrue(ids.all { CardMerge.validId(it) && it.startsWith("my-") })
    }
}
