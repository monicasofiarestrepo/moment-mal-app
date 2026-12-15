package app.momentmal.content

/** A card the user wrote on the phone. One card per note: id = "<noteId>#qa". */
data class UserCard(
    override val noteId: String,
    val front: String,
    val back: String,
    val notes: String? = null,
    override val tags: List<String> = emptyList(),
    override val deckId: String = UserDeck.ID,
) : CardDef {
    override val id: String get() = UserDeck.cardId(noteId)
    override val stufe: Int? get() = null
}

object UserDeck {
    const val ID = "mine"
    const val DIRECTION = "qa"
    const val FORMAT = "user"
    /** Share of the mixed study / challenge that goes to the user's own cards. */
    const val DEFAULT_WEIGHT = 0.1
    /** Prefix of user note ids; content ids look like "de-nom-001", so they can never collide. */
    const val ID_PREFIX = "my-"

    fun cardId(noteId: String) = "$noteId#$DIRECTION"

    fun newNoteId(): String = ID_PREFIX + java.util.UUID.randomUUID().toString().replace("-", "").take(16)

    /** Adds the user's deck to [base]; returns [base] unchanged when there are no cards. */
    fun extend(base: Catalog, cards: List<UserCard>, deckName: String, weight: Double = DEFAULT_WEIGHT): Catalog {
        if (cards.isEmpty()) return base
        val known = base.byId.keys
        val own = cards.filter { it.id !in known }.distinctBy { it.id }
        if (own.isEmpty()) return base
        val ref = DeckRef(id = ID, name = deckName, file = "", weight = weight, format = FORMAT)
        val manifest = base.manifest.copy(decks = base.manifest.decks.filter { it.id != ID } + ref)
        return Catalog(manifest, base.cards + own)
    }
}
