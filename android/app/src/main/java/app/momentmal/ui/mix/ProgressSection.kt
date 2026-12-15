package app.momentmal.ui.mix

import android.app.Application
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.KeyboardArrowDown
import androidx.compose.material.icons.rounded.KeyboardArrowUp
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import app.momentmal.R
import app.momentmal.container
import app.momentmal.content.Lang
import app.momentmal.session.ItemKind
import app.momentmal.srs.Mastery
import app.momentmal.study.CardPrefs
import app.momentmal.study.RetirePolicy
import app.momentmal.study.RetireRules
import app.momentmal.ui.start.MasteryBar
import app.momentmal.ui.start.masteryLabel
import app.momentmal.ui.theme.MM
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class MutedCard(val id: String, val label: String, val deck: String)

data class ProgressUi(
    val loading: Boolean = true,
    val mastery: Map<Mastery, Int> = emptyMap(),
    /** Cards that can still come up (not muted). */
    val active: Int = 0,
    val retire: RetirePolicy = RetirePolicy(),
    val retiredFully: Int = 0,
    val retiredQuizOnly: Int = 0,
    val retiredCardOnly: Int = 0,
    val muted: List<MutedCard> = emptyList(),
)

class CardProgressViewModel(app: Application) : AndroidViewModel(app) {
    private val c = app.container
    private val prefs = CardPrefs(app)

    val ui = combine(
        flow { emit(c.content()) },
        c.db.cardStates().observeAll(),
        prefs.settings,
    ) { (catalog, presenter), states, settings ->
        val byId = states.associateBy { it.cardId }
        val correct = RetireRules.correctCounts(c.db.reviews().all())
        val active = catalog.cards.filter { it.id !in settings.muted }
        var full = 0; var quizOnly = 0; var cardOnly = 0
        for (card in active) {
            val allowed = settings.retire.allowed(correct[card.id])
            when {
                allowed.isEmpty() -> full++
                ItemKind.MCQ !in allowed -> quizOnly++
                ItemKind.FLIP !in allowed -> cardOnly++
            }
        }
        val deckNames = catalog.decks.associate { it.id to it.name }
        ProgressUi(
            loading = false,
            mastery = active.groupingBy { Mastery.of(byId[it.id]?.toSrs()) }.eachCount(),
            active = active.size,
            retire = settings.retire,
            retiredFully = full, retiredQuizOnly = quizOnly, retiredCardOnly = cardOnly,
            muted = settings.muted.mapNotNull { id ->
                val card = catalog.byId[id] ?: return@mapNotNull null
                val label = presenter.flashcard(card, Lang.ES).front.lastOrNull()?.text.orEmpty()
                MutedCard(id, label.ifBlank { id }, deckNames[card.deckId] ?: card.deckId)
            }.sortedBy { it.label.lowercase() },
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), ProgressUi())

    fun setRetire(quizAfter: Int, cardAfter: Int) = viewModelScope.launch { prefs.setRetire(quizAfter, cardAfter) }
    fun unmute(id: String) = viewModelScope.launch { prefs.setMuted(id, false) }
}

/** "Avance" in the mixed-study hub: mastery overview, retire thresholds, muted cards, own cards. */
@Composable
fun ProgressSection(onMyCards: () -> Unit, vm: CardProgressViewModel = viewModel()) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    if (ui.loading) return

    SectionLabel(stringResource(R.string.progress_header))
    OverviewCard(ui)

    RetireSettings(ui.retire, vm::setRetire)
    if (ui.retire.quizAfter > 0 || ui.retire.cardAfter > 0) Text(
        stringResource(R.string.progress_retired_counts, ui.retiredFully, ui.retiredQuizOnly, ui.retiredCardOnly),
        style = MaterialTheme.typography.bodySmall, color = MM.Muted,
    )

    MutedList(ui.muted, vm::unmute)
    NavCard(stringResource(R.string.progress_my_cards), stringResource(R.string.progress_my_cards_sub), onMyCards)
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun OverviewCard(ui: ProgressUi) {
    val learned = (ui.mastery[Mastery.GEFESTIGT] ?: 0) + (ui.mastery[Mastery.GEMEISTERT] ?: 0)
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(MM.Surface)
            .border(1.dp, MM.Border, RoundedCornerShape(20.dp))
            .padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        Text(stringResource(R.string.progress_learned, learned, ui.active), style = MaterialTheme.typography.titleMedium, color = MM.Text)
        MasteryBar(ui.mastery, ui.active)
        // legend with counts, so identity never relies on colour alone
        FlowRow(horizontalArrangement = Arrangement.spacedBy(14.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            for (m in Mastery.entries.reversed()) Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(10.dp).clip(CircleShape).background(MM.mastery(m)))
                Spacer(Modifier.width(6.dp))
                Text("${masteryLabel(m)} · ${ui.mastery[m] ?: 0}", style = MaterialTheme.typography.labelMedium, color = MM.Muted)
            }
        }
    }
}

/** "Retire a card after N correct answers", for quiz and flashcard. Shared with the onboarding. */
@Composable
internal fun RetireSettings(retire: RetirePolicy, onChange: (quizAfter: Int, cardAfter: Int) -> Unit) {
    SectionLabel(stringResource(R.string.progress_retire_header))
    Text(stringResource(R.string.progress_retire_hint), style = MaterialTheme.typography.bodySmall, color = MM.Muted)
    RetireStepper(
        title = stringResource(R.string.progress_retire_quiz),
        value = retire.quizAfter,
        onChange = { onChange(it, retire.cardAfter) },
    )
    RetireStepper(
        title = stringResource(R.string.progress_retire_card),
        value = retire.cardAfter,
        onChange = { onChange(retire.quizAfter, it) },
    )
}

@Composable
private fun RetireStepper(title: String, value: Int, onChange: (Int) -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(MM.Surface)
            .border(1.dp, MM.Border, RoundedCornerShape(16.dp))
            .padding(start = 16.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.bodyLarge, color = MM.Text)
            Text(
                if (value == 0) stringResource(R.string.progress_retire_never)
                else pluralStringResource(R.plurals.progress_retire_after, value, value),
                style = MaterialTheme.typography.bodySmall, color = if (value == 0) MM.Muted else MM.Sage,
            )
        }
        IconButton(onClick = { onChange(RetireRules.stepDown(value)) }, enabled = value > 0) {
            Icon(Icons.Rounded.Remove, stringResource(R.string.progress_less), tint = if (value > 0) MM.Text else MM.Border)
        }
        IconButton(onClick = { onChange(RetireRules.stepUp(value)) }, enabled = value < RetireRules.STEPS.last()) {
            Icon(Icons.Rounded.Add, stringResource(R.string.progress_more), tint = MM.Text)
        }
    }
}

@Composable
private fun MutedList(muted: List<MutedCard>, onUnmute: (String) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(MM.Surface)
            .border(1.dp, MM.Border, RoundedCornerShape(16.dp)),
    ) {
        Row(
            Modifier
                .fillMaxWidth()
                .clickable(enabled = muted.isNotEmpty(), role = Role.Button) { open = !open }
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.progress_muted_title, muted.size), style = MaterialTheme.typography.bodyLarge, color = MM.Text)
                Text(
                    stringResource(if (muted.isEmpty()) R.string.progress_muted_empty else R.string.progress_muted_sub),
                    style = MaterialTheme.typography.bodySmall, color = MM.Muted,
                )
            }
            if (muted.isNotEmpty()) Icon(if (open) Icons.Rounded.KeyboardArrowUp else Icons.Rounded.KeyboardArrowDown, null, tint = MM.Muted)
        }
        if (open) for (m in muted) Row(
            Modifier.fillMaxWidth().padding(start = 16.dp, end = 8.dp, bottom = 8.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Column(Modifier.weight(1f)) {
                Text(m.label, style = MaterialTheme.typography.bodyMedium, color = MM.Text, maxLines = 2)
                Text(m.deck, style = MaterialTheme.typography.bodySmall, color = MM.Muted)
            }
            TextButton(onClick = { onUnmute(m.id) }) { Text(stringResource(R.string.progress_unmute), color = MM.Sage) }
        }
    }
}

@Composable
private fun NavCard(title: String, sub: String, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(MM.Surface)
            .border(1.dp, MM.Border, RoundedCornerShape(20.dp))
            .clickable(role = Role.Button, onClick = onClick)
            .padding(18.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = MM.Text)
            Text(sub, style = MaterialTheme.typography.bodySmall, color = MM.Muted)
        }
        Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = MM.Muted)
    }
}
