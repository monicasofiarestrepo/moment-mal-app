package app.momentmal.study

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.intPreferencesKey
import androidx.datastore.preferences.core.stringSetPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import app.momentmal.data.ReviewLogEntity
import app.momentmal.session.ItemKind
import app.momentmal.srs.Rating
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map

private val Context.cardPrefsStore by preferencesDataStore("card_prefs")

/** Correct answers of one card, split by how it was asked. */
data class CorrectCounts(val quiz: Int = 0, val card: Int = 0) {
    fun plus(kind: ItemKind) = if (kind == ItemKind.MCQ) copy(quiz = quiz + 1) else copy(card = card + 1)
}

/**
 * "Retire after N correct answers": [quizAfter] for multiple choice, [cardAfter] for flashcards.
 * 0 = never retire.
 */
data class RetirePolicy(val quizAfter: Int = 0, val cardAfter: Int = 0) {
    companion object {
        /** What a new user starts with until they change it: suggested values, not "never". */
        val DEFAULT = RetirePolicy(quizAfter = 5, cardAfter = 10)
    }

    /** The ways [c] may still be asked. Empty = the card is retired completely. */
    fun allowed(c: CorrectCounts?): Set<ItemKind> = buildSet {
        val n = c ?: CorrectCounts()
        if (quizAfter == 0 || n.quiz < quizAfter) add(ItemKind.MCQ)
        if (cardAfter == 0 || n.card < cardAfter) add(ItemKind.FLIP)
    }
}

data class CardSettings(val muted: Set<String> = emptySet(), val retire: RetirePolicy = RetirePolicy())

object RetireRules {
    /** Steps offered in the UI (0 = never). */
    val STEPS = listOf(0, 1, 2, 3, 5, 8, 10, 15, 20)

    fun stepUp(v: Int) = STEPS.firstOrNull { it > v } ?: v
    fun stepDown(v: Int) = STEPS.lastOrNull { it < v } ?: v

    /** Correct (Good/Easy) answers per card id, from the review log. */
    fun correctCounts(logs: List<ReviewLogEntity>): Map<String, CorrectCounts> {
        val out = HashMap<String, CorrectCounts>()
        for (l in logs) {
            if (l.rating < Rating.GOOD.v) continue
            val kind = if (l.mode == ItemKind.MCQ.name) ItemKind.MCQ else ItemKind.FLIP
            out[l.cardId] = (out[l.cardId] ?: CorrectCounts()).plus(kind)
        }
        return out
    }
}

/** Muted cards ("don't show again") and the retire thresholds. */
class CardPrefs(private val context: Context) {
    private val store get() = context.cardPrefsStore

    val settings: Flow<CardSettings> = store.data.map {
        CardSettings(
            muted = it[MUTED] ?: emptySet(),
            retire = RetirePolicy(quizAfter = it[QUIZ_AFTER] ?: RetirePolicy.DEFAULT.quizAfter, cardAfter = it[CARD_AFTER] ?: RetirePolicy.DEFAULT.cardAfter),
        )
    }

    suspend fun current() = settings.first()

    suspend fun setMuted(cardId: String, muted: Boolean) = store.edit {
        val now = it[MUTED] ?: emptySet()
        it[MUTED] = if (muted) now + cardId else now - cardId
    }

    suspend fun setRetire(quizAfter: Int, cardAfter: Int) = store.edit {
        it[QUIZ_AFTER] = quizAfter.coerceAtLeast(0)
        it[CARD_AFTER] = cardAfter.coerceAtLeast(0)
    }

    private companion object {
        val MUTED = stringSetPreferencesKey("muted")
        val QUIZ_AFTER = intPreferencesKey("retire_quiz_after")
        val CARD_AFTER = intPreferencesKey("retire_card_after")
    }
}
