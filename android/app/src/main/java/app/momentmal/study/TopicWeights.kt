package app.momentmal.study

import android.content.Context
import androidx.datastore.preferences.core.edit
import androidx.datastore.preferences.core.stringPreferencesKey
import androidx.datastore.preferences.preferencesDataStore
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.flow.map
import kotlin.math.floor

private val Context.topicWeightStore by preferencesDataStore("topic_weights")

/** How often a topic shows up in mixed sessions and challenges, relative to its manifest weight. */
enum class TopicLevel(val factor: Double) {
    OFF(0.0), LESS(0.5), NORMAL(1.0), MORE(2.0), LOTS(4.0);

    fun lower() = entries.getOrElse(ordinal - 1) { this }
    fun higher() = entries.getOrElse(ordinal + 1) { this }
}

/** Pure rules, unit-tested in TopicWeightsTest. */
object TopicWeightRules {
    /** Effective weight per deck id: manifest weight × level factor (missing level = NORMAL). */
    fun effective(base: Map<String, Double>, levels: Map<String, TopicLevel>): Map<String, Double> =
        base.mapValues { (id, w) -> w.coerceAtLeast(0.0) * (levels[id] ?: TopicLevel.NORMAL).factor }

    /** Weights normalised to shares that sum to 1 (all zero if nothing is on). */
    fun shares(weights: Map<String, Double>): Map<String, Double> {
        val total = weights.values.sumOf { it.coerceAtLeast(0.0) }
        return weights.mapValues { if (total > 0) it.value.coerceAtLeast(0.0) / total else 0.0 }
    }

    /** Whole percentages that add up to exactly 100 (largest remainder); all 0 if nothing is on. */
    fun percentages(weights: Map<String, Double>): Map<String, Int> {
        val shares = shares(weights)
        if (shares.values.all { it == 0.0 }) return shares.mapValues { 0 }
        val raw = shares.mapValues { it.value * 100 }
        val floors = raw.mapValues { floor(it.value).toInt() }.toMutableMap()
        var left = 100 - floors.values.sum()
        for (id in raw.keys.sortedByDescending { raw.getValue(it) - floors.getValue(it) }) {
            if (left <= 0) break
            if (raw.getValue(id) > 0) { floors[id] = floors.getValue(id) + 1; left-- }
        }
        return floors
    }

    /** Changing [deckId] to [level] must leave at least one topic with a positive weight. */
    fun canSet(base: Map<String, Double>, levels: Map<String, TopicLevel>, deckId: String, level: TopicLevel): Boolean =
        effective(base, levels + (deckId to level)).values.any { it > 0 }

    /**
     * Index picked by a weighted roll; [u] is uniform in [0, 1). Zero weights are never picked
     * (unless every weight is zero, then -1).
     */
    fun pick(weights: List<Double>, u: Double): Int {
        val total = weights.sumOf { it.coerceAtLeast(0.0) }
        if (total <= 0) return -1
        var roll = u * total
        weights.forEachIndexed { i, w -> if (w > 0) { roll -= w; if (roll < 0) return i } }
        return weights.indexOfLast { it > 0 }
    }
}

/** User overrides of the topic frequency (one level per deck id). Missing = NORMAL. */
class TopicWeights(private val context: Context) {
    private val store get() = context.topicWeightStore

    val levels: Flow<Map<String, TopicLevel>> = store.data.map { p ->
        p.asMap().entries
            .filter { it.key.name.startsWith(PREFIX) }
            .mapNotNull { e -> runCatching { TopicLevel.valueOf(e.value as String) }.getOrNull()?.let { e.key.name.removePrefix(PREFIX) to it } }
            .toMap()
    }

    suspend fun current(): Map<String, TopicLevel> = levels.first()

    /** Effective weights for the deck engine: manifest weight × level. */
    suspend fun effective(base: Map<String, Double>) = TopicWeightRules.effective(base, current())

    /** Returns false (and changes nothing) if this would switch off the last topic. */
    suspend fun set(deckId: String, level: TopicLevel, base: Map<String, Double>): Boolean {
        var ok = false
        store.edit { p ->
            val cur = p.asMap().entries
                .filter { it.key.name.startsWith(PREFIX) }
                .mapNotNull { e -> runCatching { TopicLevel.valueOf(e.value as String) }.getOrNull()?.let { e.key.name.removePrefix(PREFIX) to it } }
                .toMap()
            if (!TopicWeightRules.canSet(base, cur, deckId, level)) return@edit
            if (level == TopicLevel.NORMAL) p.remove(key(deckId)) else p[key(deckId)] = level.name
            ok = true
        }
        return ok
    }

    private fun key(deckId: String) = stringPreferencesKey(PREFIX + deckId)

    private companion object {
        const val PREFIX = "level_"
    }
}
