package app.momentmal

import app.momentmal.cards.CardsFile
import app.momentmal.cards.CardsZip
import app.momentmal.cards.TopicMerge
import app.momentmal.cards.TopicRules
import app.momentmal.content.Catalog
import app.momentmal.content.Presenter
import app.momentmal.content.UserCard
import app.momentmal.content.UserDeck
import app.momentmal.content.UserTopicInfo
import app.momentmal.data.TopicsMigration
import app.momentmal.data.UserCardEntity
import app.momentmal.data.UserTopicEntity
import app.momentmal.session.SessionEngine
import app.momentmal.session.SessionMode
import app.momentmal.srs.Fsrs
import app.momentmal.study.TopicLevel
import app.momentmal.study.TopicWeightRules
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.sql.Connection
import java.sql.DriverManager
import kotlin.random.Random

class UserTopicsTest {

    private fun card(id: String, topic: String = UserCardEntity.DEFAULT_TOPIC, updated: Long = 1, deleted: Boolean = false) =
        UserCardEntity(id = id, front = "Q $id", back = "A $id", createdAt = 1, updatedAt = updated, deleted = deleted, topicId = topic)

    private fun topic(id: String, name: String = "Topic $id", updated: Long = 1, deleted: Boolean = false) =
        UserTopicEntity(id, name, null, createdAt = updated, updatedAt = updated, deleted = deleted)

    // ------------------------------------------------------------ deck ids

    @Test fun deckIdsAreStableAndDefaultKeepsMine() {
        assertEquals(UserCardEntity.DEFAULT_TOPIC, UserDeck.DEFAULT_TOPIC)
        assertEquals("mine", UserDeck.deckId(UserDeck.DEFAULT_TOPIC))
        assertEquals("mine-tabc", UserDeck.deckId("tabc"))
        assertEquals(UserDeck.DEFAULT_TOPIC, UserDeck.topicOf("mine"))
        assertEquals("tabc", UserDeck.topicOf("mine-tabc"))
        assertNull(UserDeck.topicOf("deutsch"))
        val t = UserDeck.newTopicId()
        assertTrue(UserDeck.validTopicId(t))
        assertEquals(t, UserDeck.topicOf(UserDeck.deckId(t)))
        assertFalse(UserDeck.validTopicId("a b"))
        // card ids don't depend on the topic, so moving a card keeps its progress
        assertEquals(UserCard("my-x", "f", "b", topicId = "t1").id, UserCard("my-x", "f", "b").id)
    }

    // ------------------------------------------------------------ catalog

    private val base = Catalog.load { File(File("../../content"), it).readText() }

    @Test fun eachTopicIsItsOwnDeck() {
        val topics = listOf(UserTopicInfo("default", "Mis tarjetas"), UserTopicInfo("tchem", "Química", "🧪"), UserTopicInfo("tempty", "Vacío"))
        val cards = (1..4).map { UserCard("my-c$it", "F$it", "B$it", topicId = "tchem") } +
            UserCard("my-d1", "F", "B") + UserCard("my-orphan", "F", "B", topicId = "tgone")
        val cat = UserDeck.extend(base, topics, cards, "My cards")
        val own = cat.decks.filter { it.format == UserDeck.FORMAT }
        assertEquals(listOf("mine", "mine-tchem"), own.map { it.id }) // empty topic → no deck
        assertEquals("🧪 Química", own[1].name)
        assertEquals("Mis tarjetas", own[0].name)
        assertTrue(own.all { it.weight == UserDeck.DEFAULT_WEIGHT })
        assertEquals(setOf("my-d1#qa", "my-orphan#qa"), cat.byDeck["mine"]!!.map { it.id }.toSet()) // orphans → default
        assertEquals(4, cat.byDeck["mine-tchem"]!!.size)

        // startable on its own
        val e = SessionEngine(cat, Presenter(cat), Fsrs(), emptyMap(), SessionMode.Direct("mine-tchem"), 0, rnd = Random(1))
        assertEquals("mine-tchem", e.next()!!.card.deckId)

        // own frequency weight per topic
        val baseW = cat.decks.associate { it.id to it.weight }
        val eff = TopicWeightRules.effective(baseW, mapOf("mine-tchem" to TopicLevel.LOTS, "mine" to TopicLevel.OFF))
        assertEquals(UserDeck.DEFAULT_WEIGHT * 4, eff["mine-tchem"]!!, 1e-9)
        assertEquals(0.0, eff["mine"]!!, 0.0)
    }

    @Test fun cardsAddedToAContentTopicJoinThatDeck() {
        val t = UserDeck.contentTopic("deutsch")
        assertEquals("deutsch", UserDeck.contentDeckOf(t))
        assertNull(UserDeck.contentDeckOf("tabc"))
        assertTrue(UserDeck.validTopicId(t)) // survives export/import
        val before = base.byDeck["deutsch"]!!.size
        val cards = listOf(UserCard("my-w1", "das Wort", "la palabra", topicId = t), UserCard("my-gone", "F", "B", topicId = UserDeck.contentTopic("nope")))
        val cat = UserDeck.extend(base, emptyList(), cards, "My cards")
        assertEquals(before + 1, cat.byDeck["deutsch"]!!.size)
        assertTrue(cat.byDeck["deutsch"]!!.any { it.id == "my-w1#qa" })
        assertEquals(listOf("my-gone#qa"), cat.byDeck["mine"]!!.map { it.id }) // unknown content deck → default topic
        assertEquals(1, cat.decks.count { it.id == "deutsch" }) // no extra deck
        // only content-topic cards: no own deck at all
        val only = UserDeck.extend(base, emptyList(), cards.take(1), "My cards")
        assertTrue(only.decks.none { it.format == UserDeck.FORMAT })
        // the card can be studied in the topic and shows its text
        assertEquals("das Wort", Presenter(only).flashcard(only.byId["my-w1#qa"]!!, app.momentmal.content.Lang.ES).front.last().text)
        assertEquals(t, TopicRules.effectiveTopic(card("my-w1", t), emptySet()))
    }

    @Test fun defaultTopicNameFallsBackWhenNotListed() {
        val cat = UserDeck.extend(base, emptyList(), listOf(UserCard("my-a", "F", "B", topicId = "tx")), "My cards")
        assertEquals("My cards", cat.decks.last().name)
        assertEquals("mine", cat.decks.last().id)
    }

    @Test fun smallTopicBorrowsDistractorsFromOtherTopics() {
        val topics = listOf(UserTopicInfo("default", "A"), UserTopicInfo("tsmall", "B"))
        val cards = (1..5).map { UserCard("my-a$it", "F$it", "Back $it") } + UserCard("my-s", "Fs", "Small back", topicId = "tsmall")
        val cat = UserDeck.extend(base, topics, cards, "My cards")
        val q = Presenter(cat).mcq(cat.byId["my-s#qa"]!!, app.momentmal.content.Lang.ES, Random(4))!!
        assertEquals("Small back", q.options[q.correct])
        assertEquals(4, q.options.size)
    }

    // ------------------------------------------------------------ file format

    @Test fun filesWithoutTopicsGoToDefault() {
        val v1 = """{"format":"momentmal-cards","version":1,"exportedAt":1,"cards":[
            {"id":"my-old","front":"F","back":"B","createdAt":1,"updatedAt":1}]}"""
        val d = CardsFile.decodeAll(v1)
        assertEquals(UserCardEntity.DEFAULT_TOPIC, d.cards.single().topicId)
        assertTrue(d.topics.isEmpty())
        val bad = """{"format":"momentmal-cards","exportedAt":1,"cards":[
            {"id":"my-x","front":"F","back":"B","createdAt":1,"updatedAt":1,"topic":"no spaces allowed"}]}"""
        assertEquals(UserCardEntity.DEFAULT_TOPIC, CardsFile.decodeAll(bad).cards.single().topicId)
    }

    @Test fun topicsRoundTripThroughZip() {
        val topics = listOf(topic("default", "Mis tarjetas"), topic("tchem", "Química").copy(emoji = "🧪"), topic("tdel", deleted = true))
        val cards = listOf(card("my-a"), card("my-b", "tchem"), card("my-gone", "tchem", deleted = true))
        val bytes = ByteArrayOutputStream().also { CardsZip.write(it, cards, 9, topics) }.toByteArray()
        val back = CardsZip.readAll(ByteArrayInputStream(bytes))
        assertEquals(listOf("default", "tchem"), back.topics.map { it.id }) // tombstones aren't exported
        assertEquals("🧪", back.topics[1].emoji)
        assertEquals(mapOf("my-a" to "default", "my-b" to "tchem"), back.cards.associate { it.id to it.topicId })
        // the sync file keeps tombstones
        val sync = CardsFile.decodeAll(CardsFile.encode(cards, 1, topics))
        assertEquals(3, sync.topics.size)
        assertEquals(2, Json.parseToJsonElement(CardsFile.encode(cards, 1, topics)).jsonObject["version"]!!.jsonPrimitive.content.toInt())
    }

    @Test fun topicMergeIsLastWriterWins() {
        val r = TopicMerge.merge(
            listOf(topic("t1", "Old", updated = 1), topic("t2", "Local", updated = 5)),
            listOf(topic("t1", "Renamed", updated = 3), topic("t2", "Remote", updated = 4), topic("t3", updated = 1), topic("bad id!")),
        )
        val byId = r.merged.associateBy { it.id }
        assertEquals("Renamed", byId["t1"]!!.name)
        assertEquals("Local", byId["t2"]!!.name)
        assertTrue("t3" in byId)
        assertFalse("bad id!" in byId)
        assertEquals(setOf("t1", "t3"), r.changedLocal.map { it.id }.toSet())
        assertTrue(r.incomingOutdated)
    }

    @Test fun topicRules() {
        assertEquals("Historia del arte", TopicRules.cleanName("  Historia   del arte "))
        assertNull(TopicRules.cleanEmoji("  "))
        assertEquals("🧪", TopicRules.cleanEmoji(" 🧪 "))
        val list = listOf(topic("t1", "Química"), topic("t2", "Arte", deleted = true))
        assertEquals("t1", TopicRules.findByName(list, " química ")!!.id)
        assertNull(TopicRules.findByName(list, "Arte"))
        assertEquals("t1", TopicRules.effectiveTopic(card("my-a", "t1"), setOf("t1")))
        assertEquals(UserDeck.DEFAULT_TOPIC, TopicRules.effectiveTopic(card("my-a", "t2"), setOf("t1")))
    }

    // ------------------------------------------------------------ migration 3 → 4 (real SQLite)

    private fun schema(v: Int): JsonObject =
        Json.parseToJsonElement(File("schemas/app.momentmal.data.AppDatabase/$v.json").readText()).jsonObject["database"]!!.jsonObject

    private fun createFromSchema(conn: Connection, v: Int) {
        for (e in schema(v)["entities"]!!.jsonArray) {
            val o = e.jsonObject
            val table = o["tableName"]!!.jsonPrimitive.content
            conn.createStatement().execute(o["createSql"]!!.jsonPrimitive.content.replace("\${TABLE_NAME}", table))
            (o["indices"] as? JsonArray)?.forEach {
                conn.createStatement().execute(it.jsonObject["createSql"]!!.jsonPrimitive.content.replace("\${TABLE_NAME}", table))
            }
        }
    }

    private fun migrate(conn: Connection, name: String) {
        TopicsMigration.SQL.forEach { conn.createStatement().execute(it) }
        conn.prepareStatement(TopicsMigration.DEFAULT_TOPIC_SQL).use { it.setString(1, name); it.executeUpdate() }
    }

    /** column name → (type, notNull, pk, default) */
    private fun columns(conn: Connection, table: String): Map<String, List<Any?>> {
        val out = mutableMapOf<String, List<Any?>>()
        conn.createStatement().executeQuery("PRAGMA table_info(`$table`)").use { rs ->
            while (rs.next()) out[rs.getString("name")] = listOf(rs.getString("type"), rs.getInt("notnull") == 1, rs.getInt("pk") > 0, rs.getString("dflt_value"))
        }
        return out
    }

    private fun indices(conn: Connection, table: String): Set<String> {
        val out = mutableSetOf<String>()
        conn.createStatement().executeQuery("PRAGMA index_list(`$table`)").use { rs -> while (rs.next()) out += rs.getString("name") }
        return out.filter { it.startsWith("index_") }.toSet()
    }

    @Test fun migration3to4KeepsCardsAndMatchesSchema() {
        DriverManager.getConnection("jdbc:sqlite::memory:").use { old ->
            createFromSchema(old, 3)
            old.createStatement().execute(
                "INSERT INTO user_card (id, front, back, notes, tags, source, createdAt, updatedAt, deleted) VALUES " +
                    "('my-aaaa', 'F1', 'B1', NULL, 't', NULL, 100, 100, 0), ('my-bbbb', 'F2', 'B2', 'n', '', 'anki:X', 50, 70, 1)",
            )
            old.createStatement().execute(
                "INSERT INTO card_state (cardId, deckId, phase, stability, difficulty, due, lastReview, reps, lapses, step, consecutiveGreens, lastLang, firstSeen, archived) " +
                    "VALUES ('my-aaaa#qa', 'mine', 2, 3.0, 5.0, 0, 0, 4, 0, 0, 2, NULL, 1, 0)",
            )
            migrate(old, "Mis tarjetas")

            // cards keep their ids and contents, and sit in the default topic
            val rows = mutableMapOf<String, String>()
            old.createStatement().executeQuery("SELECT id, topicId, front FROM user_card").use { rs ->
                while (rs.next()) rows[rs.getString(1)] = rs.getString(2) + "|" + rs.getString(3)
            }
            assertEquals(mapOf("my-aaaa" to "default|F1", "my-bbbb" to "default|F2"), rows)
            old.createStatement().executeQuery("SELECT id, name, createdAt, deleted FROM user_topic").use { rs ->
                assertTrue(rs.next())
                assertEquals("default", rs.getString(1)); assertEquals("Mis tarjetas", rs.getString(2))
                assertEquals(50L, rs.getLong(3)); assertEquals(0, rs.getInt(4))
                assertFalse(rs.next())
            }
            // progress untouched; its deck id "mine" is still the default topic's deck id
            old.createStatement().executeQuery("SELECT cardId, deckId, reps FROM card_state").use { rs ->
                assertTrue(rs.next())
                assertEquals("my-aaaa#qa", rs.getString(1))
                assertEquals(UserDeck.deckId(UserDeck.DEFAULT_TOPIC), rs.getString(2))
                assertEquals(4, rs.getInt(3))
            }

            // same tables, columns and indices as Room's exported v4 schema
            DriverManager.getConnection("jdbc:sqlite::memory:").use { fresh ->
                createFromSchema(fresh, 4)
                for (e in schema(4)["entities"]!!.jsonArray) {
                    val table = e.jsonObject["tableName"]!!.jsonPrimitive.content
                    assertEquals("columns of $table", columns(fresh, table), columns(old, table))
                    assertEquals("indices of $table", indices(fresh, table), indices(old, table))
                }
            }
        }
    }

    @Test fun migrationWithoutCardsCreatesNoTopic() {
        DriverManager.getConnection("jdbc:sqlite::memory:").use { c ->
            createFromSchema(c, 3)
            migrate(c, "My cards")
            c.createStatement().executeQuery("SELECT COUNT(*) FROM user_topic").use { rs -> rs.next(); assertEquals(0, rs.getInt(1)) }
        }
    }
}
