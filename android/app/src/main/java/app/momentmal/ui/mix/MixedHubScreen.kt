package app.momentmal.ui.mix

import android.app.Application
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewModelScope
import androidx.lifecycle.viewmodel.compose.viewModel
import app.momentmal.R
import app.momentmal.blocker.BlockerSnapshot
import app.momentmal.blocker.TimeSettings
import app.momentmal.container
import app.momentmal.study.TopicLevel
import app.momentmal.study.TopicWeightRules
import app.momentmal.study.TopicWeights
import app.momentmal.ui.settings.ScreenScaffold
import app.momentmal.ui.settings.SwitchRow
import app.momentmal.ui.settings.TimeSettingDialog
import app.momentmal.ui.settings.ValueRow
import app.momentmal.ui.settings.formatMinutes
import app.momentmal.ui.theme.MM
import kotlinx.coroutines.flow.SharingStarted
import kotlinx.coroutines.flow.combine
import kotlinx.coroutines.flow.flow
import kotlinx.coroutines.flow.stateIn
import kotlinx.coroutines.launch

data class HubTopic(val id: String, val name: String, val baseWeight: Double, val hasCards: Boolean)

data class HubUi(
    val loading: Boolean = true,
    val topics: List<HubTopic> = emptyList(),
    val levels: Map<String, TopicLevel> = emptyMap(),
    val snap: BlockerSnapshot? = null,
) {
    /** Manifest weights of the topics that can actually be served (have cards). */
    val base: Map<String, Double> get() = topics.filter { it.hasCards }.associate { it.id to it.baseWeight }
    val percentages: Map<String, Int> get() = TopicWeightRules.percentages(TopicWeightRules.effective(base, levels))
    fun level(id: String) = levels[id] ?: TopicLevel.NORMAL
}

class MixedHubViewModel(app: Application) : AndroidViewModel(app) {
    private val c = app.container
    val weights = TopicWeights(app)

    val ui = combine(
        flow { emit(c.content().first) },
        weights.levels,
        c.blockerPrefs.snapshot,
    ) { catalog, levels, snap ->
        HubUi(
            loading = false,
            topics = catalog.decks.map { HubTopic(it.id, it.name, it.weight, !catalog.byDeck[it.id].isNullOrEmpty()) },
            levels = levels,
            snap = snap,
        )
    }.stateIn(viewModelScope, SharingStarted.WhileSubscribed(5000), HubUi())

    fun setLevel(id: String, level: TopicLevel, base: Map<String, Double>) {
        viewModelScope.launch { weights.set(id, level, base) }
    }
}

/**
 * Hub behind the "Mixed study" card: start button, the current deal (questions per screen time,
 * editable with the regular settings dialogs), topic frequency and a shortcut to blocked apps.
 */
@Composable
fun MixedHubScreen(
    onBack: () -> Unit,
    onStartMixed: () -> Unit,
    onApps: () -> Unit,
    onMyCards: () -> Unit = {},
    vm: MixedHubViewModel = viewModel(),
) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var editing by remember { mutableStateOf<String?>(null) }
    val s = ui.snap

    if (s != null) when (editing) {
        // Same dialogs (and the same "only today / always" choice) as in Settings.
        TimeSettings.BASE_QUESTIONS -> TimeSettingDialog(
            stringResource(R.string.settings_questions_per_quiz), stringResource(R.string.settings_questions_per_quiz_dialog),
            TimeSettings.BASE_QUESTIONS, s.baseQuestions, 1, { ctx.getString(R.string.settings_questions, it) }, onDismiss = { editing = null },
        )
        TimeSettings.OVER_QUESTIONS -> TimeSettingDialog(
            stringResource(R.string.settings_over_questions), stringResource(R.string.settings_over_questions_dialog),
            TimeSettings.OVER_QUESTIONS, s.overQuestions, 1, { ctx.getString(R.string.settings_questions, it) }, onDismiss = { editing = null },
        )
        TimeSettings.EXTRA_QUESTIONS -> TimeSettingDialog(
            stringResource(R.string.settings_extra_questions), stringResource(R.string.settings_extra_questions_dialog, formatMinutes(s.appLimitMin), formatMinutes(2 * s.appLimitMin), formatMinutes(3 * s.appLimitMin)),
            TimeSettings.EXTRA_QUESTIONS, s.extraQuestions, 1, { ctx.getString(R.string.settings_questions, it) }, onDismiss = { editing = null },
        )
        TimeSettings.MIN_PER_QUESTION -> TimeSettingDialog(
            stringResource(R.string.settings_min_per_question), stringResource(R.string.settings_min_per_question_dialog),
            TimeSettings.MIN_PER_QUESTION, s.minutesPerQuestion, 1, { ctx.getString(R.string.settings_min, it) }, onDismiss = { editing = null },
        )
        TimeSettings.APP_LIMIT -> TimeSettingDialog(
            stringResource(R.string.settings_per_app), stringResource(R.string.settings_per_app_sub),
            TimeSettings.APP_LIMIT, s.appLimitMin, 5, ::formatMinutes, onDismiss = { editing = null },
        )
        TimeSettings.TOTAL_LIMIT -> TimeSettingDialog(
            stringResource(R.string.settings_total), stringResource(R.string.settings_total_sub),
            TimeSettings.TOTAL_LIMIT, s.totalLimitMin, 5, ::formatMinutes, onDismiss = { editing = null },
        )
    }

    ScreenScaffold(stringResource(R.string.mix_title), onBack) {
        Column(
            Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            StartButton(onStartMixed)

            if (s != null) {
                SectionLabel(stringResource(R.string.mix_deal_header))
                DealCard(Deal.of(s))
                ValueRow(
                    stringResource(R.string.settings_questions_per_quiz), stringResource(R.string.settings_questions_per_unlock_sub),
                    "${s.baseQuestions}", today = TimeSettings.BASE_QUESTIONS in s.todayOnly,
                ) { editing = TimeSettings.BASE_QUESTIONS }
                ValueRow(
                    stringResource(R.string.settings_over_questions), stringResource(R.string.settings_over_questions_sub),
                    "${s.overQuestions}", today = TimeSettings.OVER_QUESTIONS in s.todayOnly,
                ) { editing = TimeSettings.OVER_QUESTIONS }
                ValueRow(
                    stringResource(R.string.settings_extra_questions), stringResource(R.string.settings_extra_questions_sub, formatMinutes(s.appLimitMin), formatMinutes(s.totalLimitMin)),
                    "${s.extraQuestions}", today = TimeSettings.EXTRA_QUESTIONS in s.todayOnly,
                ) { editing = TimeSettings.EXTRA_QUESTIONS }
                ValueRow(
                    stringResource(R.string.settings_per_app), stringResource(R.string.settings_per_app_sub),
                    formatMinutes(s.appLimitMin), today = TimeSettings.APP_LIMIT in s.todayOnly,
                ) { editing = TimeSettings.APP_LIMIT }
                ValueRow(
                    stringResource(R.string.settings_total), stringResource(R.string.settings_total_sub),
                    formatMinutes(s.totalLimitMin), today = TimeSettings.TOTAL_LIMIT in s.todayOnly,
                ) { editing = TimeSettings.TOTAL_LIMIT }
                if (s.pending.appLimitMin != null || s.pending.totalLimitMin != null) Text(
                    stringResource(
                        R.string.settings_limits_pending,
                        s.pending.appLimitMin ?: s.appLimitMin, formatMinutes(s.pending.totalLimitMin ?: s.totalLimitMin),
                    ),
                    style = MaterialTheme.typography.bodySmall, color = MM.Yellow,
                )
                SwitchRow(
                    stringResource(R.string.settings_min_per_question),
                    if (s.perQuestion) stringResource(
                        R.string.settings_min_per_question_on, s.minutesPerQuestion, s.baseQuestions,
                        s.baseQuestions * s.minutesPerQuestion, TimeSettings.MAX_EARNED_MIN,
                    ) else stringResource(R.string.settings_min_per_question_off),
                    s.perQuestion,
                ) { on -> scope.launch { ctx.container.blockerPrefs.setPerQuestion(on) } }
                if (s.perQuestion) ValueRow(
                    stringResource(R.string.settings_time_per_question), stringResource(R.string.settings_time_per_answer_sub),
                    stringResource(R.string.settings_min, s.minutesPerQuestion), today = TimeSettings.MIN_PER_QUESTION in s.todayOnly,
                ) { editing = TimeSettings.MIN_PER_QUESTION }
                Text(stringResource(R.string.mix_deal_hint), style = MaterialTheme.typography.bodySmall, color = MM.Muted)
            }

            if (!ui.loading) {
                SectionLabel(stringResource(R.string.mix_topics_header))
                Text(stringResource(R.string.mix_topics_hint), style = MaterialTheme.typography.bodySmall, color = MM.Muted)
                TopicList(ui) { id, level -> vm.setLevel(id, level, ui.base) }
            }

            ProgressSection(onMyCards)

            if (s != null) {
                Spacer(Modifier.height(4.dp))
                AppsShortcut(s, onApps)
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
internal fun SectionLabel(text: String) {
    Text(
        text, style = MaterialTheme.typography.labelSmall, color = MM.Muted,
        modifier = Modifier.padding(top = 12.dp, start = 4.dp).semantics { heading() },
    )
}

@Composable
private fun StartButton(onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 72.dp)
            .clip(RoundedCornerShape(20.dp))
            .background(MM.Sage)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 20.dp, vertical = 16.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Rounded.PlayArrow, null, tint = MM.Bg, modifier = Modifier.size(28.dp))
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(stringResource(R.string.mix_start), style = MaterialTheme.typography.titleLarge, color = MM.Bg)
            Text(stringResource(R.string.mix_start_sub), style = MaterialTheme.typography.bodySmall, color = MM.Bg.copy(alpha = 0.8f))
        }
    }
}

@Composable
private fun DealCard(d: Deal) {
    val ctx = LocalContext.current
    val words = DealWords(
        questions = { n -> ctx.resources.getQuantityString(R.plurals.mix_questions, n, n) },
        // non-breaking spaces so "1 h 45 min" never wraps mid-duration
        duration = { m -> (if (m >= 60 && m % 60 == 0) "${m / 60} h" else formatMinutes(m)).replace(' ', '\u00A0') },
        unlock = stringResource(R.string.mix_unlock),
        earnPerQuestion = stringResource(R.string.mix_earn),
        freeFixed = stringResource(R.string.mix_free_fixed),
        freeRange = stringResource(R.string.mix_free_range),
        over = stringResource(R.string.mix_over),
        overStep = stringResource(R.string.mix_over_step),
    )
    val text = dealText(d, words)
    val cd = stringResource(R.string.mix_deal_cd, text.headline, text.lines.joinToString(" "))
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(MM.Sage.copy(alpha = 0.10f))
            .border(1.dp, MM.Sage.copy(alpha = 0.3f), RoundedCornerShape(20.dp))
            .padding(18.dp)
            .clearAndSetSemantics { contentDescription = cd },
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Text(text.headline, style = MaterialTheme.typography.titleMedium, color = MM.Text)
        text.lines.forEach { Text(it, style = MaterialTheme.typography.bodyMedium, color = MM.Muted) }
    }
}

@Composable
private fun TopicList(ui: HubUi, onSet: (String, TopicLevel) -> Unit) {
    val pct = ui.percentages
    val base = ui.base
    val onlyOneLeft = ui.topics.count { it.hasCards && ui.level(it.id) != TopicLevel.OFF } <= 1
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(MM.Surface)
            .border(1.dp, MM.Border, RoundedCornerShape(20.dp))
            .padding(vertical = 6.dp),
    ) {
        for (t in ui.topics) {
            val level = ui.level(t.id)
            val canLower = level != TopicLevel.OFF && (!t.hasCards || TopicWeightRules.canSet(base, ui.levels, t.id, level.lower()))
            val canRaise = level != TopicLevel.LOTS
            TopicRow(
                name = t.name, level = level, percent = if (t.hasCards) pct[t.id] ?: 0 else null,
                canLower = canLower, canRaise = canRaise,
                onLower = { onSet(t.id, level.lower()) }, onRaise = { onSet(t.id, level.higher()) },
            )
        }
    }
    if (onlyOneLeft) Text(stringResource(R.string.mix_last_topic), style = MaterialTheme.typography.bodySmall, color = MM.Yellow)
}

@Composable
private fun levelLabel(l: TopicLevel) = stringResource(
    when (l) {
        TopicLevel.OFF -> R.string.mix_level_off
        TopicLevel.LESS -> R.string.mix_level_less
        TopicLevel.NORMAL -> R.string.mix_level_normal
        TopicLevel.MORE -> R.string.mix_level_more
        TopicLevel.LOTS -> R.string.mix_level_lots
    },
)

@Composable
private fun TopicRow(
    name: String, level: TopicLevel, percent: Int?, canLower: Boolean, canRaise: Boolean,
    onLower: () -> Unit, onRaise: () -> Unit,
) {
    val label = levelLabel(level)
    val off = level == TopicLevel.OFF
    val summary = if (percent != null) stringResource(R.string.mix_share_cd, name, label, percent) else "$name: ${stringResource(R.string.mix_no_cards)}"
    Column(Modifier.fillMaxWidth().padding(start = 18.dp, end = 6.dp, top = 8.dp, bottom = 8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f).semantics(mergeDescendants = true) { contentDescription = summary }) {
                Text(name, style = MaterialTheme.typography.titleMedium, color = if (off) MM.Muted else MM.Text)
                Text(
                    if (percent != null) "$label · ${stringResource(R.string.mix_share, percent)}" else "$label · ${stringResource(R.string.mix_no_cards)}",
                    style = MaterialTheme.typography.bodySmall, color = if (off) MM.Muted else MM.Sage,
                )
            }
            IconButton(onClick = onLower, enabled = canLower) {
                Icon(Icons.Rounded.Remove, stringResource(R.string.mix_less_of, name), tint = if (canLower) MM.Muted else MM.Border)
            }
            LevelDots(level)
            IconButton(onClick = onRaise, enabled = canRaise) {
                Icon(Icons.Rounded.Add, stringResource(R.string.mix_more_of, name), tint = if (canRaise) MM.Sage else MM.Border)
            }
        }
        if (percent != null) ShareBar(percent, off)
    }
}

/** Five dots: how far up the off … a lot scale the topic is. */
@Composable
private fun LevelDots(level: TopicLevel) {
    Row(horizontalArrangement = Arrangement.spacedBy(3.dp), modifier = Modifier.clearAndSetSemantics { }) {
        for (l in TopicLevel.entries.drop(1)) {
            Box(Modifier.size(6.dp).clip(CircleShape).background(if (l.ordinal <= level.ordinal) MM.Sage else MM.Border))
        }
    }
}

@Composable
private fun ShareBar(percent: Int, off: Boolean) {
    Box(Modifier.fillMaxWidth().padding(top = 6.dp, end = 12.dp).height(4.dp).clip(CircleShape).background(MM.Border)) {
        if (!off && percent > 0) Box(
            Modifier.fillMaxWidth(percent / 100f).height(4.dp).clip(CircleShape).background(MM.Sage),
        )
    }
}

@Composable
private fun AppsShortcut(s: BlockerSnapshot, onClick: () -> Unit) {
    val ctx = LocalContext.current
    // only apps that are actually installed (the defaults list a few that may not be)
    val apps = remember(s.blocked) {
        s.blocked.count { pkg -> runCatching { ctx.packageManager.getApplicationInfo(pkg, 0) }.isSuccess }
    }
    val sub = stringResource(
        R.string.mix_apps_sub,
        pluralStringResource(R.plurals.mix_apps, apps, apps),
        pluralStringResource(R.plurals.mix_sites, s.domains.size, s.domains.size),
        formatMinutes(s.totalLimitMin),
    )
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
            Text(stringResource(R.string.mix_apps_title), style = MaterialTheme.typography.titleMedium, color = MM.Text)
            Text(sub, style = MaterialTheme.typography.bodySmall, color = MM.Muted, textAlign = TextAlign.Start)
        }
        Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = MM.Muted)
    }
}
