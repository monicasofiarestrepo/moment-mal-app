package app.momentmal.content

/** A card the user wrote on the phone. One card per note: id = "<noteId>#qa". */
data class UserCard(
    override val noteId: String,
    val front: String,
    val back: String,
    val notes: String? = null,
    override val tags: List<String> = emptyList(),
    /** Topic id; the deck is [UserDeck.deckId] of it. */
    val topicId: String = UserDeck.DEFAULT_TOPIC,
) : CardDef {
    override val id: String get() = UserDeck.cardId(noteId)
    override val deckId: String get() = UserDeck.contentDeckOf(topicId) ?: UserDeck.deckId(topicId)
    override val stufe: Int? get() = null
}

/** What the catalog needs to know about a user topic. */
data class UserTopicInfo(val id: String, val name: String, val emoji: String? = null)

/**
 * The user's own cards: one deck per topic.
 *
 * Deck ids: the default topic (where all cards written before topics existed live) keeps the
 * historic deck id "mine", so its topic weight and progress carry over; every other topic is
 * "mine-<topicId>". Both are stable for the lifetime of the topic (renaming doesn't change them).
 */
object UserDeck {
    /** Deck id of the default topic (historic id of the single "My cards" deck). */
    const val ID = "mine"
    const val DEFAULT_TOPIC = "default"
    const val DIRECTION = "qa"
    const val FORMAT = "user"
    /** Share of the mixed study / challenge that goes to each of the user's topics. */
    const val DEFAULT_WEIGHT = 0.1
    /** Prefix of user note ids; content ids look like "de-nom-001", so they can never collide. */
    const val ID_PREFIX = "my-"
    private const val TOPIC_DECK_PREFIX = "$ID-"
    private val TOPIC_ID = Regex("^[A-Za-z0-9_-]{1,64}$")

    fun cardId(noteId: String) = "$noteId#$DIRECTION"

    /**
     * Own cards can also live in a content topic (e.g. the user's extra words in "Deutsch"): their
     * topic id is "content-<deckId>" and they join that deck instead of getting one of their own.
     */
    private const val CONTENT_TOPIC_PREFIX = "content-"
    fun contentTopic(deckId: String) = CONTENT_TOPIC_PREFIX + deckId
    fun contentDeckOf(topicId: String): String? = topicId.takeIf { it.startsWith(CONTENT_TOPIC_PREFIX) }?.removePrefix(CONTENT_TOPIC_PREFIX)

    fun newNoteId(): String = ID_PREFIX + java.util.UUID.randomUUID().toString().replace("-", "").take(16)

    fun newTopicId(): String = "t" + java.util.UUID.randomUUID().toString().replace("-", "").take(12)

    fun validTopicId(id: String) = TOPIC_ID.matches(id)

    fun deckId(topicId: String) = if (topicId == DEFAULT_TOPIC) ID else TOPIC_DECK_PREFIX + topicId

    /** Topic id of a user deck id, or null if [deckId] isn't one. */
    fun topicOf(deckId: String): String? = when {
        deckId == ID -> DEFAULT_TOPIC
        deckId.startsWith(TOPIC_DECK_PREFIX) -> deckId.removePrefix(TOPIC_DECK_PREFIX)
        else -> null
    }

    fun isUserDeck(deckId: String) = topicOf(deckId) != null

    fun displayName(name: String, emoji: String?) = emoji?.trim()?.takeIf { it.isNotEmpty() }?.let { "$it $name" } ?: name

    /** Single-deck form (all cards in the default topic). */
    fun extend(base: Catalog, cards: List<UserCard>, deckName: String, weight: Double = DEFAULT_WEIGHT): Catalog =
        extend(base, emptyList(), cards, deckName, weight)

    /**
     * Adds one deck per topic that has cards, in [topics] order (orphans — cards whose topic
     * isn't in [topics] — go to the default topic, named [defaultName] unless listed).
     * Returns [base] unchanged when there are no cards.
     */
    fun extend(
        base: Catalog,
        topics: List<UserTopicInfo>,
        cards: List<UserCard>,
        defaultName: String,
        weight: Double = DEFAULT_WEIGHT,
    ): Catalog {
        if (cards.isEmpty()) return base
        val known = base.byId.keys
        val byTopic = topics.associateBy { it.id }
        val contentDecks = base.decks.map { it.id }.toSet()
        val all = cards.filter { it.id !in known }.distinctBy { it.id }
            .map { if (it.topicId in byTopic || contentDeckOf(it.topicId) in contentDecks) it else it.copy(topicId = DEFAULT_TOPIC) }
        if (all.isEmpty()) return base
        // cards added to a content topic join that deck; the rest get one deck per user topic
        val inContent = all.filter { contentDeckOf(it.topicId) != null }
        val own = all - inContent.toSet()
        if (own.isEmpty()) return Catalog(base.manifest, base.cards + inContent)
        val used = own.map { it.topicId }.toSet()
        val ordered = (topics.map { it.id } + DEFAULT_TOPIC).distinct().filter { it in used }
        val refs = ordered.map { t ->
            val info = byTopic[t]
            DeckRef(
                id = deckId(t),
                name = displayName(info?.name?.ifBlank { null } ?: defaultName, info?.emoji),
                file = "", weight = weight, format = FORMAT,
            )
        }
        val ids = refs.map { it.id }.toSet()
        val manifest = base.manifest.copy(decks = base.manifest.decks.filter { it.id !in ids } + refs)
        return Catalog(manifest, base.cards + inContent + own)
    }
}
