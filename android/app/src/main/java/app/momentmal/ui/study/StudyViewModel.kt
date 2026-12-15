package app.momentmal.ui.study

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import app.momentmal.container
import app.momentmal.data.SessionEntity
import app.momentmal.content.Lang
import app.momentmal.session.ItemKind
import app.momentmal.session.OpenQuestion
import app.momentmal.session.SessionEngine
import app.momentmal.session.SessionItem
import app.momentmal.session.SessionMode
import app.momentmal.srs.Mastery
import app.momentmal.srs.Rating
import app.momentmal.study.CardPrefs
import app.momentmal.study.CorrectCounts
import app.momentmal.study.RetireRules
import app.momentmal.study.RetirePolicy
import app.momentmal.study.TopicWeights
import app.momentmal.data.CardStateEntity
import app.momentmal.content.CardDef
import app.momentmal.ui.start.startOfToday
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

data class StudyUi(
    val loading: Boolean = true,
    val item: SessionItem? = null,
    val revealed: Boolean = false,
    /** MCQ: index the user picked. */
    val chosen: Int? = null,
    val counted: Int = 0,
    val required: Int? = null,
    /** Mastery reached by the last answered card (shown briefly as feedback). */
    val lastMastery: Mastery? = null,
    val finished: Boolean = false,
    /** "Anterior" is possible: there is an answered or skipped card to go back to. */
    val canGoBack: Boolean = false,
)

/** How many answers "Anterior" can take back. */
private const val MAX_BACK = 20

class StudyViewModel(app: Application, private val mode: SessionMode, private val origin: String) : AndroidViewModel(app) {
    private val c = app.container
    private val cardPrefs = CardPrefs(app)
    private var retire = RetirePolicy()
    private var deckNames = emptyMap<String, String>()
    private val _ui = MutableStateFlow(StudyUi())
    val ui = _ui.asStateFlow()

    private lateinit var engine: SessionEngine
    private var sessionId = 0L
    private var shownAt = 0L

    init {
        viewModelScope.launch {
            val (catalog, presenter) = c.content()
            val states = c.db.cardStates().all().associateBy { it.cardId }
            val newToday = c.db.cardStates().newSince(startOfToday())
            val weights = TopicWeights(app).effective(catalog.decks.associate { it.id to it.weight })
            val cardSettings = cardPrefs.current()
            retire = cardSettings.retire
            deckNames = catalog.decks.associate { it.id to it.name }
            val correct = RetireRules.correctCounts(c.db.reviews().all())
            engine = SessionEngine(
                catalog, presenter, c.fsrs, states, mode, newToday,
                resume = OpenQuestionStore.load(app), deckWeights = weights,
                muted = cardSettings.muted, retire = cardSettings.retire, correct = correct,
            )
            sessionId = c.db.sessions().insert(
                SessionEntity(
                    origin = origin, deckId = (mode as? SessionMode.Direct)?.deckId,
                    required = engine.required, startedAt = System.currentTimeMillis(),
                ),
            )
            _ui.value = StudyUi(loading = false, required = engine.required)
            advance()
        }
    }

    fun reveal() = _ui.update { it.copy(revealed = true) }

    /** "Silenciar": never show this card again (undo from the mixed-study hub). Doesn't count as an answer. */
    fun muteCurrent() {
        val s = _ui.value
        val item = s.item ?: return
        engine.mute(item.card.id)
        viewModelScope.launch { cardPrefs.setMuted(item.card.id, true) }
        OpenQuestionStore.clear(getApplication())
        advance()
    }

    /** Properties of the card on screen, for the "Info" sheet. */
    fun infoForCurrent(): CardInfo? {
        val item = _ui.value.item ?: return null
        return CardInfo(
            card = item.card, deckName = deckNames[item.card.deckId] ?: item.card.deckId,
            state = engine.stateOf(item.card.id), correct = engine.correctOf(item.card.id),
            retire = retire, shownAs = item.kind,
        )
    }

    /** Flashcards can be rated with or without looking at the answer (swipe right away). */
    fun rate(r: Rating) {
        val item = _ui.value.item ?: return
        if (item.kind != ItemKind.FLIP) return
        record(item, r)
        advance()
    }

    // ---------------------------------------------------------------- "Anterior"

    /** A card that was answered ([before] = what to restore) or skipped ([before] = null). */
    private class Step(val item: SessionItem, val before: SessionEngine.Before?) {
        val logId = kotlinx.coroutines.CompletableDeferred<Long?>()
    }
    private val history = ArrayDeque<Step>()
    /** Cards that were on screen when the user went back: they come next again. */
    private val forward = ArrayDeque<SessionItem>()

    /** Back to the previous card; its answer is taken back (state, review and progress), so it can be answered again. */
    fun back() {
        val s = _ui.value
        if (s.finished || s.chosen != null) return
        val step = history.removeLastOrNull() ?: return
        s.item?.let { forward.addFirst(it) }
        step.before?.let { b ->
            engine.undo(step.item, b)
            viewModelScope.launch {
                step.logId.await()?.let { c.db.reviews().delete(it) }
                b.state?.let { c.db.cardStates().upsert(it) } ?: c.db.cardStates().delete(step.item.card.id)
            }
        }
        shownAt = System.currentTimeMillis()
        _ui.update {
            it.copy(
                item = step.item, revealed = step.item.kind == ItemKind.FLIP && step.before != null, chosen = null,
                counted = engine.counted, finished = false, canGoBack = history.isNotEmpty(),
            )
        }
        OpenQuestionStore.save(getApplication(), step.item)
    }

    fun choose(index: Int) {
        val s = _ui.value
        val item = s.item ?: return
        val q = item.mcq ?: return
        if (s.chosen != null) return
        record(item, if (index == q.correct) Rating.GOOD else Rating.AGAIN)
        _ui.update { it.copy(chosen = index, revealed = true) }
    }

    /** Challenge finished: review [by] more cards, then the end screen shows again. */
    fun extend(by: Int = 5) {
        engine.extend(by)
        _ui.update { it.copy(required = engine.required, finished = false) }
        advance()
    }

    /** After an MCQ answer was shown. */
    fun next() = advance()

    /** "Frage überspringen": no rating, doesn't count; the card comes again another time. */
    fun skipQuestion() {
        val s = _ui.value
        if (s.item == null || s.chosen != null || s.finished) return
        OpenQuestionStore.clear(getApplication())
        history.addLast(Step(s.item, null).also { it.logId.complete(null) })
        advance()
    }

    private fun record(item: SessionItem, r: Rating) {
        OpenQuestionStore.clear(getApplication())
        val step = Step(item, engine.before(item.card.id))
        history.addLast(step)
        while (history.size > MAX_BACK) history.removeFirst()
        val res = engine.answer(item, r, System.currentTimeMillis() - shownAt, sessionId)
        _ui.update { it.copy(counted = engine.counted, lastMastery = res.mastery) }
        viewModelScope.launch {
            c.db.cardStates().upsert(res.state)
            step.logId.complete(c.db.reviews().insert(res.log))
        }
    }

    private fun advance() {
        val item = forward.removeFirstOrNull() ?: engine.next()
        shownAt = System.currentTimeMillis()
        _ui.update { it.copy(item = item, revealed = false, chosen = null, finished = item == null, canGoBack = history.isNotEmpty()) }
        if (item != null) OpenQuestionStore.save(getApplication(), item) else OpenQuestionStore.clear(getApplication())
        if (item == null) finishSession()
    }

    private fun finishSession() {
        viewModelScope.launch { closeSession() }
    }

    private suspend fun closeSession() = withContext(NonCancellable) {
        if (sessionId == 0L) return@withContext
        val s = c.db.sessions().get(sessionId) ?: return@withContext
        if (s.endedAt != null) return@withContext
        c.db.sessions().update(
            s.copy(
                answered = engine.counted,
                completed = engine.required?.let { engine.counted >= it } ?: false,
                endedAt = System.currentTimeMillis(),
            ),
        )
    }

    /** Challenge skipped via the daily skip button. */
    suspend fun markSkipped() = withContext(NonCancellable) {
        val s = c.db.sessions().get(sessionId) ?: return@withContext
        c.db.sessions().update(s.copy(skipped = true, answered = engine.counted, endedAt = System.currentTimeMillis()))
    }

    override fun onCleared() {
        // Direct sessions end when the screen closes.
        if (sessionId != 0L) kotlinx.coroutines.MainScope().launch { closeSession() }
        super.onCleared()
    }
}

/** What the long-press "Info" shows about a card. */
data class CardInfo(
    val card: CardDef,
    val deckName: String,
    val state: CardStateEntity?,
    val correct: CorrectCounts,
    val retire: RetirePolicy,
    val shownAs: ItemKind,
)

/**
 * The question on screen, kept across screen-off / leaving the app / process death:
 * the next session (challenge or direct study) starts with it until it's answered or skipped.
 */
object OpenQuestionStore {
    private fun prefs(ctx: android.content.Context) = ctx.getSharedPreferences("open_question", android.content.Context.MODE_PRIVATE)

    fun save(ctx: android.content.Context, item: SessionItem) = prefs(ctx).edit()
        .putString("card", item.card.id).putBoolean("mcq", item.kind == ItemKind.MCQ).putString("lang", item.lang.name)
        .apply()

    fun clear(ctx: android.content.Context) = prefs(ctx).edit().clear().apply()

    fun load(ctx: android.content.Context): OpenQuestion? {
        val p = prefs(ctx)
        val card = p.getString("card", null) ?: return null
        val lang = runCatching { Lang.valueOf(p.getString("lang", null)!!) }.getOrNull() ?: return null
        return OpenQuestion(card, p.getBoolean("mcq", false), lang)
    }
}
