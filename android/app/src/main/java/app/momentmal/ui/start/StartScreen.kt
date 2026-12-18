package app.momentmal.ui.start

import app.momentmal.R
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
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
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.foundation.layout.IntrinsicSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.ui.semantics.Role
import androidx.compose.material.icons.rounded.BarChart
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.foundation.layout.heightIn
import app.momentmal.content.UserDeck
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.ui.platform.LocalContext
import app.momentmal.ui.settings.onResumeValue
import app.momentmal.ui.settings.protectionReady
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import app.momentmal.container
import app.momentmal.srs.Mastery
import app.momentmal.ui.theme.MM
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.stateIn
import java.time.LocalDate
import java.time.LocalTime
import java.time.ZoneId

data class DeckSummary(
    val id: String, val name: String, val due: Int, val unseen: Int, val mastery: Map<Mastery, Int>, val total: Int,
    /** A topic of the user's own cards. */
    val own: Boolean = false,
)
data class StartUi(val loading: Boolean = true, val decks: List<DeckSummary> = emptyList(), val answeredToday: Int = 0)

fun startOfToday(): Long = LocalDate.now().atStartOfDay(ZoneId.systemDefault()).toInstant().toEpochMilli()

class StartViewModel(app: Application) : AndroidViewModel(app) {
    private val c = app.container

    val ui = combine(
        c.catalogUpdates,
        c.db.cardStates().observeAll(),
        c.db.reviews().observeCountSince(startOfToday()),
    ) { catalog, states, today ->
        val now = System.currentTimeMillis()
        val byId = states.associateBy { it.cardId }
        StartUi(
            loading = false,
            answeredToday = today,
            decks = catalog.decks.map { d ->
                val cards = catalog.byDeck[d.id].orEmpty()
                val st = cards.map { byId[it.id] }
                DeckSummary(
                    id = d.id, name = d.name,
                    due = st.count { it != null && it.reps > 0 && it.due <= now },
                    unseen = st.count { it == null || it.reps == 0 },
                    mastery = st.groupingBy { Mastery.of(it?.toSrs()) }.eachCount(),
                    total = cards.size,
                    own = d.format == UserDeck.FORMAT,
                )
            },
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), StartUi())
}

@Composable
fun StartScreen(
    onStudy: (deckId: String?) -> Unit,
    onSettings: () -> Unit,
    onStats: () -> Unit,
    /** Opens the mixed-study hub (start button, current deal, topic frequency). Default until wired: start right away. */
    onMixed: () -> Unit = { onStudy(null) },
    /** Opens "My cards" (topics overview, editor, imports). */
    onMyCards: () -> Unit = {},
    /** Opens a topic to look through all its cards (with a study button). */
    onBrowse: (deckId: String) -> Unit = { onStudy(it) },
    vm: StartViewModel = viewModel(),
) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    val hour = LocalTime.now().hour
    val greeting = when {
        hour < 11 -> stringResource(R.string.main_greeting_morning)
        hour < 18 -> stringResource(R.string.main_greeting_day)
        else -> stringResource(R.string.main_greeting_evening)
    }

    Column(
        Modifier
            .fillMaxSize()
            .background(MM.Bg)
            .drawBehind {
                // two soft glows in the theme's colours behind the greeting: warm, not loud
                drawCircle(Brush.radialGradient(listOf(MM.Sage.copy(alpha = 0.22f), Color.Transparent), center = Offset(size.width * 0.15f, 120.dp.toPx()), radius = 260.dp.toPx()), radius = 260.dp.toPx(), center = Offset(size.width * 0.15f, 120.dp.toPx()))
                drawCircle(Brush.radialGradient(listOf(MM.Accent2.copy(alpha = 0.16f), Color.Transparent), center = Offset(size.width * 0.95f, 40.dp.toPx()), radius = 220.dp.toPx()), radius = 220.dp.toPx(), center = Offset(size.width * 0.95f, 40.dp.toPx()))
            }
            .systemBarsPadding()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 20.dp, vertical = 24.dp),
        verticalArrangement = Arrangement.spacedBy(16.dp),
    ) {
        val ctx = LocalContext.current
        val protectedNow = onResumeValue { protectionReady(ctx) }
        val studyOnly by app.momentmal.onboarding.Onboarding.studyOnly(ctx).collectAsState(initial = false)
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("FLASHPAUSE", style = MaterialTheme.typography.labelSmall.copy(brush = MM.gradient, fontWeight = FontWeight.Bold), modifier = Modifier.weight(1f))
            IconButton(onClick = onStats) { Icon(Icons.Rounded.BarChart, stringResource(R.string.main_stats), tint = MM.Muted) }
            IconButton(onClick = onSettings) { Icon(Icons.Rounded.Tune, stringResource(R.string.main_settings), tint = MM.Muted) }
        }
        Text(greeting, style = MaterialTheme.typography.headlineMedium, color = MM.Text)
        Text(
            if (ui.answeredToday == 0) stringResource(R.string.main_what_today) else stringResource(R.string.main_answered_today, ui.answeredToday),
            style = MaterialTheme.typography.bodyLarge, color = MM.Muted,
        )

        val vacation by ctx.container.blockerPrefs.snapshot.collectAsState(initial = null)
        vacation?.takeIf { it.onVacation }?.let { v ->
            Text(
                stringResource(R.string.main_vacation, app.momentmal.ui.settings.formatDay(v.vacationEnd!!)),
                style = MaterialTheme.typography.bodyMedium, color = MM.Text,
                modifier = Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(MM.Sage.copy(alpha = 0.10f))
                    .border(1.dp, MM.Sage.copy(alpha = 0.3f), RoundedCornerShape(16.dp))
                    .padding(16.dp),
            )
        }
        if (!protectedNow && studyOnly) {
            // flashcards only: a friendly door to blocking, not a warning
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(MM.Surface)
                    .border(1.dp, MM.Border, RoundedCornerShape(16.dp))
                    .clickable(onClick = onSettings)
                    .padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(stringResource(R.string.main_study_only), style = MaterialTheme.typography.bodyMedium, color = MM.Muted, modifier = Modifier.weight(1f))
                Text(stringResource(R.string.main_study_only_action), style = MaterialTheme.typography.labelLarge, color = MM.Sage)
            }
        } else if (!protectedNow) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .clip(RoundedCornerShape(16.dp))
                    .background(MM.Yellow.copy(alpha = 0.10f))
                    .border(1.dp, MM.Yellow.copy(alpha = 0.3f), RoundedCornerShape(16.dp))
                    .clickable(onClick = onSettings)
                    .padding(16.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(stringResource(R.string.main_protection_off), style = MaterialTheme.typography.bodyMedium, color = MM.Yellow, modifier = Modifier.weight(1f))
                Text(stringResource(R.string.main_set_up), style = MaterialTheme.typography.labelLarge, color = MM.Yellow)
            }
        }

        Spacer(Modifier.height(4.dp))

        // Mixed study: start right away, or open the hub (topic frequency, progress, deal)
        Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
            Text(stringResource(R.string.main_mixed), style = MaterialTheme.typography.titleLarge, color = MM.Text)
            Row(Modifier.fillMaxWidth().height(IntrinsicSize.Min), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                Column(
                    Modifier
                        .weight(1.3f)
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(20.dp))
                        .background(MM.gradient)
                        .drawBehind {
                            drawCircle(Color.White.copy(alpha = 0.12f), radius = size.minDimension * 0.55f, center = Offset(size.width * 1.02f, size.height * 0.05f))
                            drawCircle(Color.White.copy(alpha = 0.08f), radius = size.minDimension * 0.35f, center = Offset(size.width * 0.9f, size.height * 1.05f))
                        }
                        .clickable(role = Role.Button) { onStudy(null) }
                        .padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(Icons.Rounded.PlayArrow, null, tint = MM.Bg, modifier = Modifier.size(26.dp))
                    Text(stringResource(R.string.main_mixed_start), style = MaterialTheme.typography.titleMedium, color = MM.Bg)
                    Text(stringResource(R.string.main_mixed_start_sub), style = MaterialTheme.typography.bodySmall, color = MM.Bg.copy(alpha = 0.8f))
                }
                Column(
                    Modifier
                        .weight(1f)
                        .fillMaxHeight()
                        .clip(RoundedCornerShape(20.dp))
                        .background(MM.Accent4.copy(alpha = 0.12f))
                        .border(1.dp, MM.Accent4.copy(alpha = 0.35f), RoundedCornerShape(20.dp))
                        .clickable(role = Role.Button, onClick = onMixed)
                        .padding(18.dp),
                    verticalArrangement = Arrangement.spacedBy(6.dp),
                ) {
                    Icon(Icons.Rounded.Tune, null, tint = MM.Accent4, modifier = Modifier.size(26.dp))
                    Text(stringResource(R.string.main_mixed_settings), style = MaterialTheme.typography.titleMedium, color = MM.Accent4)
                    Text(stringResource(R.string.main_mixed_settings_sub), style = MaterialTheme.typography.bodySmall, color = MM.Muted)
                }
            }
        }

        if (!ui.loading) OwnCardsEntry(ui.decks.filter { it.own }, onMyCards)

        Text(stringResource(R.string.main_topics), style = MaterialTheme.typography.labelSmall, color = MM.Muted, modifier = Modifier.padding(top = 8.dp))
        ui.decks.forEach { d -> DeckCard(d, app.momentmal.ui.theme.TopicColors.color(d.id)) { onBrowse(d.id) } }

        if (ui.decks.isNotEmpty()) Legend()
    }
}

/**
 * "Create your own cards": a pitch with a call to action while the user has no cards yet,
 * afterwards a compact row with their topic/card count. Their topics are listed among the decks.
 */
@Composable
private fun OwnCardsEntry(own: List<DeckSummary>, onClick: () -> Unit) {
    val c = MM.Accent3
    if (own.isEmpty()) {
        Column(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(20.dp))
                .background(c.copy(alpha = 0.10f))
                .border(1.dp, c.copy(alpha = 0.35f), RoundedCornerShape(20.dp))
                .clickable(role = Role.Button, onClick = onClick)
                .padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.Edit, null, tint = c, modifier = Modifier.size(24.dp))
                Spacer(Modifier.width(10.dp))
                Text(stringResource(R.string.topics_pitch_title), style = MaterialTheme.typography.titleMedium, color = MM.Text)
            }
            Text(stringResource(R.string.topics_pitch_text), style = MaterialTheme.typography.bodyMedium, color = MM.Muted)
            Text(stringResource(R.string.topics_pitch_cta) + "  →", style = MaterialTheme.typography.labelLarge, color = c)
        }
    } else {
        Row(
            Modifier
                .fillMaxWidth()
                .heightIn(min = 56.dp)
                .clip(RoundedCornerShape(18.dp))
                .background(c.copy(alpha = 0.10f))
                .border(1.dp, c.copy(alpha = 0.35f), RoundedCornerShape(18.dp))
                .clickable(role = Role.Button, onClick = onClick)
                .padding(horizontal = 18.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Icon(Icons.Rounded.Edit, null, tint = c, modifier = Modifier.size(22.dp))
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(stringResource(R.string.cards_title), style = MaterialTheme.typography.titleMedium, color = MM.Text)
                Text(
                    stringResource(R.string.topics_start_summary, pluralStringResource(R.plurals.topics_n_topics, own.size, own.size), pluralStringResource(R.plurals.topics_n_cards, own.sumOf { it.total }, own.sumOf { it.total })),
                    style = MaterialTheme.typography.bodySmall, color = MM.Muted,
                )
            }
            Text(stringResource(R.string.topics_manage), style = MaterialTheme.typography.labelLarge, color = c)
        }
    }
}

/**
 * A topic in its own colour (from the theme family by default; tap the badge to choose another):
 * coloured border, a badge with its initial and a tinted due chip.
 */
@Composable
private fun DeckCard(d: DeckSummary, color: Color, onClick: () -> Unit) {
    var picking by remember { mutableStateOf(false) }
    if (picking) app.momentmal.ui.theme.TopicColorDialog(d.id, d.name) { picking = false }
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(Brush.horizontalGradient(listOf(color.copy(alpha = 0.10f), MM.Surface, MM.Surface)))
            .border(1.5.dp, color.copy(alpha = 0.55f), RoundedCornerShape(20.dp))
            .clickable(onClick = onClick)
            .padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(40.dp).clip(RoundedCornerShape(12.dp)).background(color.copy(alpha = 0.18f))
                    .clickable(role = Role.Button, onClickLabel = stringResource(R.string.topic_color)) { picking = true },
                contentAlignment = Alignment.Center,
            ) {
                Text(d.name.trim().firstOrNull()?.uppercase() ?: "·", style = MaterialTheme.typography.titleMedium, color = color)
            }
            Spacer(Modifier.width(14.dp))
            Column(Modifier.weight(1f)) {
                Text(d.name, style = MaterialTheme.typography.titleMedium, color = MM.Text)
                Text(stringResource(R.string.main_deck_counts, d.total, d.unseen), style = MaterialTheme.typography.bodySmall, color = MM.Muted)
            }
        }
        // due chip next to the bar, so long topic names keep the full width
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f)) { MasteryBar(d.mastery, d.total) }
            if (d.due > 0) Text(
                pluralStringResource(R.plurals.main_due, d.due, d.due), style = MaterialTheme.typography.labelMedium, color = color,
                modifier = Modifier.padding(start = 12.dp).clip(CircleShape).background(color.copy(alpha = 0.14f)).padding(horizontal = 10.dp, vertical = 5.dp),
            )
        }
    }
}

/** Mastery mix of a deck: one distinct colour per level, with a 2dp gap between segments. */
@Composable
fun MasteryBar(counts: Map<Mastery, Int>, total: Int) {
    Row(Modifier.fillMaxWidth().height(6.dp), horizontalArrangement = Arrangement.spacedBy(2.dp)) {
        for (m in Mastery.entries.reversed()) {
            val n = counts[m] ?: 0
            if (n > 0) Box(Modifier.weight(n.toFloat()).fillMaxSize().clip(CircleShape).background(MM.mastery(m)))
        }
        if (total == 0) Box(Modifier.weight(1f).fillMaxSize().clip(CircleShape).background(MM.mastery(Mastery.NEU)))
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun Legend() {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(6.dp), modifier = Modifier.padding(top = 4.dp)) {
        for (m in Mastery.entries.reversed()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.size(8.dp).clip(CircleShape).background(MM.mastery(m)))
                Spacer(Modifier.width(4.dp))
                Text(masteryLabel(m), style = MaterialTheme.typography.labelMedium, color = MM.Muted)
            }
        }
    }
}

/** Display name of a mastery level in the app's language. */
@Composable
fun masteryLabel(m: Mastery): String = stringResource(
    when (m) {
        Mastery.NEU -> R.string.main_mastery_neu
        Mastery.LERNEN -> R.string.main_mastery_lernen
        Mastery.JUNG -> R.string.main_mastery_jung
        Mastery.GEFESTIGT -> R.string.main_mastery_gefestigt
        Mastery.GEMEISTERT -> R.string.main_mastery_gemeistert
    },
)
