package app.momentmal.session

import app.momentmal.content.BiCard
import app.momentmal.content.CardDef
import app.momentmal.content.DeckRef
import app.momentmal.content.Catalog
import app.momentmal.content.Flashcard
import app.momentmal.content.Lang
import app.momentmal.content.Mcq
import app.momentmal.content.Presenter
import app.momentmal.data.CardStateEntity
import app.momentmal.data.ReviewLogEntity
import app.momentmal.srs.Fsrs
import app.momentmal.srs.Mastery
import app.momentmal.srs.Rating
import app.momentmal.srs.SrsState
import app.momentmal.study.CorrectCounts
import app.momentmal.study.RetirePolicy
import app.momentmal.study.TopicWeightRules
import kotlin.random.Random

sealed interface SessionMode {
    /** Opened from the launcher. [deckId] null = "Gemischt" (weighted). Unlimited. */
    data class Direct(val deckId: String?) : SessionMode

    /** Triggered by a blocked app. Weighted topics, [required] counted answers. */
    data class Challenge(val required: Int) : SessionMode
}

data class SessionConfig(
    val newCardsPerDay: Int = 40,
    /** Share of items served as multiple choice when GEFESTIGT+ cards exist. */
    val mcqShare: Double = 0.3,
    /** Max times an "Again" card comes back within one session. */
    val maxRepeats: Int = 2,
    /** Direct mode: an "Again" card returns after this many other items. */
    val repeatGap: Int = 4,
    /** Share of new cards taken from the easiest remaining difficulty level. */
    val easiestFirstShare: Double = 0.75,
)

enum class ItemKind { FLIP, MCQ }

data class SessionItem(
    val card: CardDef,
    val kind: ItemKind,
    val lang: Lang,
    val flash: Flashcard,
    val mcq: Mcq?,
    /** Re-shown after "Again"; does not count towards the required number. */
    val isRepeat: Boolean,
    val isNew: Boolean,
    /** Delay per button, for the labels above the traffic light. */
    val intervals: Map<Rating, Long>,
)

/** The question that was on screen when the screen went off / the app was left. */
data class OpenQuestion(val cardId: String, val mcq: Boolean, val lang: Lang)

data class AnswerResult(val state: CardStateEntity, val log: ReviewLogEntity, val mastery: Mastery)

class SessionEngine(
    private val catalog: Catalog,
    private val presenter: Presenter,
    private val fsrs: Fsrs,
    initialStates: Map<String, CardStateEntity>,
    val mode: SessionMode,
    newIntroducedToday: Int,
    private val config: SessionConfig = SessionConfig(),
    private val rnd: Random = Random.Default,
    private val clock: () -> Long = System::currentTimeMillis,
    /** Shown first, so a question left open comes back until it's answered or skipped. */
    private var resume: OpenQuestion? = null,
    /**
     * Topic frequency per deck id (user overrides from [app.momentmal.study.TopicWeights]);
     * missing = manifest weight. Weight 0 = the topic is left out of weighted (mixed / challenge) picks.
     */
    private val deckWeights: Map<String, Double> = emptyMap(),
    /** Cards the user muted ("don't show again"). */
    muted: Set<String> = emptySet(),
    /** Stop asking a card as quiz / flashcard after N correct answers. */
    private val retire: RetirePolicy = RetirePolicy(),
    /** Correct answers so far per card id (from the review log). */
    correct: Map<String, CorrectCounts> = emptyMap(),
) {
    private val mutedIds = muted.toMutableSet()
    private val correctCounts = correct.toMutableMap()
    /** Challenge only: everything left was muted/retired, so those rules are lifted to keep the challenge meaningful. */
    private var relaxed = false
    private val mcqPossible = HashMap<String, Boolean>()

    private val states = initialStates.toMutableMap()
    private val usedNotes = mutableSetOf<String>()
    private val repeatCounts = mutableMapOf<String, Int>()
    private val repeatQueue = ArrayDeque<Pair<CardDef, Int>>() // card, served-index after which it may return
    private var newToday = newIntroducedToday
    private var served = 0

    /** Answers that counted towards the requirement (repeats excluded). */
    var counted = 0
        private set

    private var extra = 0

    val required: Int? get() = (mode as? SessionMode.Challenge)?.required?.plus(extra)

    /** "5 weitere Karten": keep going after the challenge was completed. */
    fun extend(by: Int) { if (mode is SessionMode.Challenge) extra += by }
    val isComplete: Boolean get() = required?.let { counted >= it } ?: false

    fun stateOf(cardId: String): CardStateEntity? = states[cardId]

    fun correctOf(cardId: String): CorrectCounts = correctCounts[cardId] ?: CorrectCounts()

    /** Muted from the card menu: not shown again in this session (persisting is the caller's job). */
    fun mute(cardId: String) {
        mutedIds += cardId
        repeatQueue.removeAll { it.first.id == cardId }
    }

    /** Ways [card] may still be asked: none if muted, minus the retired ones. */
    fun allowedKinds(card: CardDef): Set<ItemKind> = when {
        relaxed -> setOf(ItemKind.MCQ, ItemKind.FLIP)
        card.id in mutedIds -> emptySet()
        else -> retire.allowed(correctCounts[card.id])
    }

    private fun servable(card: CardDef): Boolean {
        val a = allowedKinds(card)
        if (ItemKind.FLIP in a) return true
        if (ItemKind.MCQ !in a) return false
        // separate Random so this check doesn't change which cards get picked
        return mcqPossible.getOrPut(card.id) { presenter.mcq(card, Lang.ES, Random(0)) != null }
    }

    fun next(): SessionItem? {
        val req = required
        val item = when {
            // Challenge: exactly the required number of answers, then the way is free.
            req != null && counted >= req -> null
            resume != null -> resumed() ?: next0(req)
            else -> next0(req)
        }
        if (item != null) served++
        return item
    }

    private fun resumed(): SessionItem? {
        val r = resume ?: return null
        resume = null
        val card = catalog.byId[r.cardId] ?: return null
        val m = mode
        if (m is SessionMode.Direct && m.deckId != null && card.deckId != m.deckId) return null
        // a topic switched off since then doesn't come back in mixed sessions / challenges
        if ((m !is SessionMode.Direct || m.deckId == null) && deckWeights[card.deckId] == 0.0) return null
        return make(card, mcq = r.mcq, repeat = false, forcedLang = r.lang)
            ?: make(card, mcq = false, repeat = false, forcedLang = r.lang)
    }

    private fun next0(req: Int?): SessionItem? {
        return when {
            req != null -> pickFresh() ?: if (!relaxed) { relaxed = true; pickFresh() } else null
            else -> {
                while (true) {
                    val ready = repeatQueue.firstOrNull { it.second <= served }
                    if (ready != null) {
                        repeatQueue.remove(ready)
                        make(ready.first, mcq = false, repeat = true)?.let { return it }
                        continue
                    }
                    pickFresh()?.let { return it }
                    val rest = repeatQueue.removeFirstOrNull() ?: return null
                    make(rest.first, mcq = false, repeat = true)?.let { return it }
                }
                @Suppress("UNREACHABLE_CODE") null
            }
        }
    }

    /** What [answer] changes for a card, so "Anterior" can put it back. */
    data class Before(val state: CardStateEntity?, val correct: CorrectCounts?, val repeats: Int?, val queued: Int)

    fun before(cardId: String) = Before(states[cardId], correctCounts[cardId], repeatCounts[cardId], repeatQueue.count { it.first.id == cardId })

    /** Takes back the answer to [item] ("Anterior"): state, counters and the "again" repeat as before. */
    fun undo(item: SessionItem, b: Before) {
        val id = item.card.id
        if (b.state == null) states.remove(id) else states[id] = b.state
        if (b.correct == null) correctCounts.remove(id) else correctCounts[id] = b.correct
        if (b.repeats == null) repeatCounts.remove(id) else repeatCounts[id] = b.repeats
        while (repeatQueue.count { it.first.id == id } > b.queued) repeatQueue.removeAt(repeatQueue.indexOfLast { it.first.id == id })
        if (!item.isRepeat && counted > 0) counted--
    }

    fun answer(item: SessionItem, rating: Rating, durationMs: Long, sessionId: Long): AnswerResult {
        val now = clock()
        val prev = states[item.card.id]
        val srs = fsrs.review(prev?.toSrs() ?: SrsState(), rating, now)
        val lang = if (item.card is BiCard) item.lang.name else prev?.lastLang
        val entity = CardStateEntity.from(item.card.id, item.card.deckId, srs, lang, prev?.firstSeen ?: now)
        states[item.card.id] = entity
        if (!item.isRepeat) counted++
        if (rating.v >= Rating.GOOD.v) correctCounts[item.card.id] = correctOf(item.card.id).plus(item.kind)
        // "Again" cards come back later in *direct* study; in a challenge FSRS re-schedules
        // them (due in 1 min) so they show up in the next session instead of prolonging this one.
        if (rating == Rating.AGAIN && mode is SessionMode.Direct) {
            val n = repeatCounts.getOrDefault(item.card.id, 0)
            if (n < config.maxRepeats) {
                repeatCounts[item.card.id] = n + 1
                repeatQueue.addLast(item.card to served + config.repeatGap)
            }
        }
        val mastery = Mastery.of(srs)
        val log = ReviewLogEntity(
            cardId = item.card.id, deckId = item.card.deckId, sessionId = sessionId, rating = rating.v,
            mode = item.kind.name, timestamp = now, durationMs = durationMs,
            stabilityAfter = srs.stability, masteryAfter = mastery.name,
        )
        return AnswerResult(entity, log, mastery)
    }

    // ------------------------------------------------------------------

    private fun weightOf(d: DeckRef) = deckWeights[d.id] ?: d.weight

    private fun deckOrder(): List<String> {
        val m = mode
        if (m is SessionMode.Direct && m.deckId != null) return listOf(m.deckId)
        val withCards = catalog.decks.filter { !catalog.byDeck[it.id].isNullOrEmpty() }
        if (withCards.isEmpty()) return emptyList()
        val enabled = withCards.filter { weightOf(it) > 0 }
        // Safety net: if every topic with cards is switched off, fall back to the manifest weights.
        val decks = enabled.ifEmpty { withCards }
        val weights = if (enabled.isEmpty()) decks.map { it.weight } else decks.map { weightOf(it) }
        val i = TopicWeightRules.pick(weights, rnd.nextDouble())
        val first = if (i >= 0) decks[i] else decks.last()
        val order = listOf(first.id) + decks.filter { it.id != first.id }.shuffled(rnd).map { it.id }
        // A challenge must never end early because the chosen topics ran out of cards:
        // switched-off topics are only used as a last resort there.
        return if (m is SessionMode.Challenge) order + (withCards - decks.toSet()).map { it.id } else order
    }

    private fun pickFresh(): SessionItem? {
        for (deck in deckOrder()) pickFromDeck(deck)?.let { return it }
        return null
    }

    private fun pickFromDeck(deckId: String): SessionItem? {
        val now = clock()
        val cands = catalog.byDeck[deckId].orEmpty().filter { it.noteId !in usedNotes && servable(it) }
        if (cands.isEmpty()) return null
        fun st(c: CardDef) = states[c.id]

        // 1) multiple choice on well-learned cards
        val mastered = cands.filter { Mastery.of(st(it)?.toSrs()) >= Mastery.GEFESTIGT && ItemKind.MCQ in allowedKinds(it) }
        if (mastered.isNotEmpty() && rnd.nextDouble() < config.mcqShare) {
            val c = mastered.filter { st(it)!!.due <= now }.minByOrNull { st(it)!!.due } ?: mastered.random(rnd)
            make(c, mcq = true, repeat = false)?.let { return it }
        }
        // 2) due reviews, most overdue first
        cands.filter { st(it)?.let { s -> s.reps > 0 && s.due <= now } == true }
            .minByOrNull { st(it)!!.due }
            ?.let { return make(it, mcq = false, repeat = false) }
        // 3) new cards (daily cap)
        val fresh = cands.filter { (st(it)?.reps ?: 0) == 0 }
        if (newToday < config.newCardsPerDay && fresh.isNotEmpty()) {
            return make(pickNew(fresh), mcq = false, repeat = false)
        }
        // 4) daily cap reached: still prefer something new over repeating known cards
        if (fresh.isNotEmpty()) return make(pickNew(fresh), mcq = false, repeat = false)
        // 5) everything seen: weakest cards, but not ones from the last hour
        val known = cands.filter { (st(it)?.reps ?: 0) > 0 }
        val rested = known.filter { now - (st(it)!!.lastReview ?: 0) > REST_MS }
        val pool = (rested.ifEmpty { known }).sortedBy { st(it)!!.stability }.take(10)
        val pick = if (pool.isNotEmpty()) pool.random(rnd) else cands.random(rnd)
        return make(pick, mcq = false, repeat = false)
    }

    /**
     * New cards ramp up in difficulty: usually (75 %) one of the easiest unseen ones,
     * sometimes any unseen card so harder material also appears early.
     */
    private fun pickNew(fresh: List<CardDef>): CardDef {
        val easiest = fresh.minOf { it.stufe ?: 2 }
        return if (rnd.nextDouble() < config.easiestFirstShare) fresh.filter { (it.stufe ?: 2) == easiest }.random(rnd)
        else fresh.random(rnd)
    }

    private fun make(card: CardDef, mcq: Boolean, repeat: Boolean, forcedLang: Lang? = null): SessionItem? {
        val state = states[card.id]
        val lang = forcedLang ?: if (state?.lastLang == Lang.EN.name) Lang.ES else Lang.EN
        val allowed = allowedKinds(card)
        // a card retired as flashcard can still come as a quiz
        val asMcq = mcq || ItemKind.FLIP !in allowed
        if (asMcq && ItemKind.MCQ !in allowed) return null
        val q = if (asMcq) presenter.mcq(card, lang, rnd) else null
        if (asMcq && q == null) return null
        val isNew = (state?.reps ?: 0) == 0
        if (!repeat) {
            usedNotes += card.noteId
            if (isNew) newToday++
        }
        return SessionItem(
            card = card,
            kind = if (q != null) ItemKind.MCQ else ItemKind.FLIP,
            lang = lang,
            flash = presenter.flashcard(card, lang),
            mcq = q,
            isRepeat = repeat,
            isNew = isNew,
            intervals = fsrs.preview(state?.toSrs() ?: SrsState(), clock()),
        )
    }

    private companion object {
        /** Known cards seen within this time aren't used as filler. */
        const val REST_MS = 60 * 60_000L
    }
}
