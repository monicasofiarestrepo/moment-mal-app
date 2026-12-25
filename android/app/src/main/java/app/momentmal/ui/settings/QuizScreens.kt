package app.momentmal.ui.settings

import android.app.LocaleManager
import android.content.Context
import android.os.Build
import android.os.LocaleList
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.res.stringResource
import app.momentmal.R
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.text.appendInlineContent
import app.momentmal.blocker.BlockerSnapshot
import app.momentmal.blocker.LimitRules
import app.momentmal.blocker.TimeSettings
import app.momentmal.container
import app.momentmal.ui.theme.Accent
import app.momentmal.ui.theme.MM
import app.momentmal.ui.theme.ThemeMode
import app.momentmal.ui.theme.UiSettings
import kotlinx.coroutines.launch

// ------------------------------------------------------------------ "nur heute" / "dauerhaft"

/**
 * Editor for one time setting. No challenge: the user picks whether the new value holds
 * only today (until midnight) or from now on.
 */
@Composable
fun TimeSettingDialog(
    title: String,
    subtitle: String,
    name: String,
    current: Int,
    step: Int,
    format: (Int) -> String,
    onDismiss: () -> Unit,
) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    var value by remember(name) { mutableStateOf(current) }
    val save: (Boolean) -> Unit = { todayOnly ->
        scope.launch {
            ctx.container.blockerPrefs.setTimeSetting(name, value, todayOnly)
            onDismiss()
        }
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MM.Surface,
        title = { Text(title, style = MaterialTheme.typography.titleLarge, color = MM.Text) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Text(subtitle, style = MaterialTheme.typography.bodyMedium, color = MM.Muted)
                Row(verticalAlignment = Alignment.CenterVertically) {
                    IconButton(onClick = { value = TimeSettings.clamp(name, value - step) }) {
                        Icon(Icons.Rounded.Remove, stringResource(R.string.settings_less), tint = MM.Muted)
                    }
                    Text(
                        format(value), style = MaterialTheme.typography.headlineSmall, color = MM.Sage,
                        modifier = Modifier.weight(1f), textAlign = TextAlign.Center,
                    )
                    IconButton(onClick = { value = TimeSettings.clamp(name, value + step) }) {
                        Icon(Icons.Rounded.Add, stringResource(R.string.settings_more), tint = MM.Muted)
                    }
                }
                Text(stringResource(R.string.settings_dialog_hint), style = MaterialTheme.typography.bodySmall, color = MM.Muted)
            }
        },
        confirmButton = {
            Row {
                DialogButton(stringResource(R.string.settings_today_only), MM.Sage) { save(true) }
                DialogButton(stringResource(R.string.settings_always), MM.Sage) { save(false) }
            }
        },
        dismissButton = { DialogButton(stringResource(R.string.settings_cancel), MM.Muted, onDismiss) },
    )
}

@Composable
private fun DialogButton(text: String, color: androidx.compose.ui.graphics.Color, onClick: () -> Unit) {
    Text(
        text, style = MaterialTheme.typography.labelLarge, color = color,
        modifier = Modifier.clip(RoundedCornerShape(10.dp)).clickable(onClick = onClick).padding(10.dp),
    )
}

// ------------------------------------------------------------------ quiz settings

@Composable
fun QuizScreen(onBack: () -> Unit) {
    val ctx = LocalContext.current
    val prefs = ctx.container.blockerPrefs
    val snap by prefs.snapshot.collectAsState(initial = null)
    val scope = rememberCoroutineScope()
    var editing by remember { mutableStateOf<String?>(null) }
    val s = snap ?: return

    TimeSettingEditor(editing, s, onDismiss = { editing = null })

    ScreenScaffold(stringResource(R.string.settings_quiz_title), onBack) {
        Column(
            Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            ValueRow(
                stringResource(R.string.settings_questions_per_quiz),
                stringResource(R.string.settings_questions_per_unlock_sub),
                "${s.baseQuestions}", info = limitInfo(TimeSettings.BASE_QUESTIONS, s), today = TimeSettings.BASE_QUESTIONS in s.todayOnly,
            ) { editing = TimeSettings.BASE_QUESTIONS }
            ValueRow(
                stringResource(R.string.settings_over_questions), stringResource(R.string.settings_over_questions_sub),
                "${s.overQuestions}", info = limitInfo(TimeSettings.OVER_QUESTIONS, s), today = TimeSettings.OVER_QUESTIONS in s.todayOnly,
            ) { editing = TimeSettings.OVER_QUESTIONS }
            ValueRow(
                stringResource(R.string.settings_extra_questions), extraQuestionsSub(s),
                "${s.extraQuestions}", info = limitInfo(TimeSettings.EXTRA_QUESTIONS, s), today = TimeSettings.EXTRA_QUESTIONS in s.todayOnly,
            ) { editing = TimeSettings.EXTRA_QUESTIONS }
            ValueRow(
                stringResource(R.string.settings_skips), stringResource(R.string.settings_skips_sub),
                "${s.skipsPerDay}", info = limitInfo(TimeSettings.SKIPS, s), today = TimeSettings.SKIPS in s.todayOnly,
            ) { editing = TimeSettings.SKIPS }

            SwitchRow(
                stringResource(R.string.settings_min_per_question),
                if (s.perQuestion) stringResource(R.string.settings_min_per_question_on, s.minutesPerQuestion, s.baseQuestions, s.baseQuestions * s.minutesPerQuestion, TimeSettings.MAX_EARNED_MIN)
                else stringResource(R.string.settings_min_per_question_off),
                s.perQuestion,
            ) { on -> scope.launch { prefs.setPerQuestion(on) } }
            if (s.perQuestion) ValueRow(
                stringResource(R.string.settings_time_per_question), stringResource(R.string.settings_time_per_answer_sub),
                stringResource(R.string.settings_min, s.minutesPerQuestion), today = TimeSettings.MIN_PER_QUESTION in s.todayOnly,
            ) { editing = TimeSettings.MIN_PER_QUESTION }

            SwitchRow(
                stringResource(R.string.settings_unlock_all),
                if (s.unlockAll) stringResource(R.string.settings_unlock_all_on)
                else stringResource(R.string.settings_unlock_all_off),
                s.unlockAll,
            ) { on -> scope.launch { prefs.setUnlockAll(on) } }
            Spacer(Modifier.height(24.dp))
        }
    }
}

/**
 * The "nur heute / dauerhaft" dialog for the time setting [name] (a [TimeSettings] name; null = closed),
 * with its title, explanation and step. Shared by Settings, the mixed-study hub and the onboarding.
 */
@Composable
fun TimeSettingEditor(name: String?, s: BlockerSnapshot, onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    when (name) {
        TimeSettings.BASE_QUESTIONS -> TimeSettingDialog(
            stringResource(R.string.settings_questions_per_quiz), stringResource(R.string.settings_questions_per_quiz_dialog),
            TimeSettings.BASE_QUESTIONS, s.baseQuestions, 1, { ctx.getString(R.string.settings_questions, it) }, onDismiss = onDismiss,
        )
        TimeSettings.OVER_QUESTIONS -> TimeSettingDialog(
            stringResource(R.string.settings_over_questions), stringResource(R.string.settings_over_questions_dialog),
            TimeSettings.OVER_QUESTIONS, s.overQuestions, 1, { ctx.getString(R.string.settings_questions, it) }, onDismiss = onDismiss,
        )
        TimeSettings.EXTRA_QUESTIONS -> TimeSettingDialog(
            stringResource(R.string.settings_extra_questions), stringResource(R.string.settings_extra_questions_dialog),
            TimeSettings.EXTRA_QUESTIONS, s.extraQuestions, 1, { ctx.getString(R.string.settings_questions, it) }, onDismiss = onDismiss,
        )
        TimeSettings.SKIPS -> TimeSettingDialog(
            stringResource(R.string.settings_skips), stringResource(R.string.settings_skips_dialog),
            TimeSettings.SKIPS, s.skipsPerDay, 1, { "$it" }, onDismiss = onDismiss,
        )
        TimeSettings.MIN_PER_QUESTION -> TimeSettingDialog(
            stringResource(R.string.settings_min_per_question), stringResource(R.string.settings_min_per_question_dialog),
            TimeSettings.MIN_PER_QUESTION, s.minutesPerQuestion, 1, { ctx.getString(R.string.settings_min, it) }, onDismiss = onDismiss,
        )
        TimeSettings.APP_LIMIT -> TimeSettingDialog(
            stringResource(R.string.settings_per_app), stringResource(R.string.settings_per_app_sub),
            TimeSettings.APP_LIMIT, s.appLimitMin, 5, ::formatMinutes, onDismiss = onDismiss,
        )
        TimeSettings.TOTAL_LIMIT -> TimeSettingDialog(
            stringResource(R.string.settings_total), stringResource(R.string.settings_total_sub),
            TimeSettings.TOTAL_LIMIT, s.totalLimitMin, 5, ::formatMinutes, onDismiss = onDismiss,
        )
    }
}

@Composable
fun ValueRow(title: String, sub: String, value: String, info: String? = null, today: Boolean = false, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(MM.Surface)
            .border(1.dp, MM.Border, RoundedCornerShape(20.dp))
            .clickable(onClick = onClick)
            .padding(18.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            // the ⓘ is part of the title text, so it follows the last word even when the title wraps
            Text(
                androidx.compose.ui.text.buildAnnotatedString {
                    append(title)
                    if (info != null) { append("\u00A0"); appendInlineContent("info", "ⓘ") }
                },
                style = MaterialTheme.typography.titleMedium, color = MM.Text,
                inlineContent = if (info == null) emptyMap() else mapOf(
                    "info" to androidx.compose.foundation.text.InlineTextContent(
                        androidx.compose.ui.text.Placeholder(22.sp, 22.sp, androidx.compose.ui.text.PlaceholderVerticalAlign.TextCenter),
                    ) { InfoButton(title, info, Modifier.fillMaxSize().padding(2.dp)) },
                ),
            )
            Text(sub, style = MaterialTheme.typography.bodySmall, color = MM.Muted)
            if (today) Text(stringResource(R.string.settings_today_only_changed), style = MaterialTheme.typography.bodySmall, color = MM.Yellow)
        }
        Spacer(Modifier.width(12.dp))
        Text(value, style = MaterialTheme.typography.titleMedium, color = MM.Sage)
    }
}

@Composable
fun SwitchRow(title: String, sub: String, checked: Boolean, onToggle: (Boolean) -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(MM.Surface)
            .border(1.dp, MM.Border, RoundedCornerShape(20.dp))
            .clickable { onToggle(!checked) }
            .padding(18.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = MM.Text)
            Text(sub, style = MaterialTheme.typography.bodySmall, color = MM.Muted)
        }
        Spacer(Modifier.width(12.dp))
        Switch(checked = checked, onCheckedChange = onToggle, colors = switchColors())
    }
}

@Composable
fun switchColors() = SwitchDefaults.colors(
    checkedThumbColor = MM.Bg, checkedTrackColor = MM.Sage,
    uncheckedThumbColor = MM.Muted, uncheckedTrackColor = MM.SurfaceHigh, uncheckedBorderColor = MM.Border,
)

// ------------------------------------------------------------------ appearance + language

@Composable
fun AppearanceScreen(onBack: () -> Unit) {
    val ctx = LocalContext.current
    ScreenScaffold(stringResource(R.string.settings_appearance_title), onBack) {
        Column(
            Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Label(stringResource(R.string.settings_mode_header))
            Choices(
                listOf(ThemeMode.SYSTEM to stringResource(R.string.settings_mode_system), ThemeMode.DARK to stringResource(R.string.settings_mode_dark), ThemeMode.LIGHT to stringResource(R.string.settings_mode_light)),
                UiSettings.mode,
            ) { UiSettings.setMode(ctx, it) }

            Label(stringResource(R.string.settings_colour_header))
            // each theme as a little pill: its colours stacked from lead to least, framed in the lead colour
            Row(horizontalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.padding(vertical = 4.dp)) {
                Accent.entries.forEach { a ->
                    val family = a.family(UiSettings.isDark)
                    val lead = family.first()
                    val selected = UiSettings.accent == a
                    val name = accentName(a)
                    Column(
                        Modifier
                            .clip(RoundedCornerShape(30.dp))
                            .background(if (selected) lead.copy(alpha = 0.16f) else MM.Surface)
                            .border(if (selected) 2.5.dp else 1.5.dp, lead.copy(alpha = if (selected) 1f else 0.55f), RoundedCornerShape(30.dp))
                            .clickable(onClickLabel = name) { UiSettings.setAccent(ctx, a) }
                            .semantics { contentDescription = name; this.selected = selected }
                            .padding(horizontal = 9.dp, vertical = 10.dp),
                        verticalArrangement = Arrangement.spacedBy(6.dp),
                        horizontalAlignment = Alignment.CenterHorizontally,
                    ) {
                        family.forEachIndexed { i, c ->
                            // the lead colour is a bit bigger
                            Box(Modifier.size(if (i == 0) 24.dp else 18.dp).clip(CircleShape).background(c))
                        }
                        Box(Modifier.size(16.dp), contentAlignment = Alignment.Center) {
                            if (selected) Icon(Icons.Rounded.Check, null, tint = lead, modifier = Modifier.size(16.dp))
                        }
                    }
                }
            }
            Text(accentName(UiSettings.accent), style = MaterialTheme.typography.bodySmall, color = MM.Muted)

            if (Build.VERSION.SDK_INT >= 33) {
                Label(stringResource(R.string.settings_language_header))
                var lang by remember { mutableStateOf(AppLanguage.current(ctx)) }
                Choices(
                    listOf(null to stringResource(R.string.settings_mode_system), "de" to "Deutsch", "es" to "Español", "en" to "English", "fr" to "Français", "pt" to "Português"),
                    lang,
                ) { lang = it; AppLanguage.set(ctx, it) }
                Text(
                    stringResource(R.string.settings_language_hint),
                    style = MaterialTheme.typography.bodySmall, color = MM.Muted,
                )
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
private fun accentName(a: Accent) = stringResource(
    when (a) {
        Accent.SALBEI -> R.string.settings_accent_sage
        Accent.OZEAN -> R.string.settings_accent_ocean
        Accent.LAVENDEL -> R.string.settings_accent_lavender
        Accent.KORALLE -> R.string.settings_accent_coral
        Accent.SAND -> R.string.settings_accent_sand
    },
)

@Composable
private fun Label(text: String) {
    Text(text, style = MaterialTheme.typography.labelSmall, color = MM.Muted, modifier = Modifier.padding(top = 12.dp, start = 4.dp))
}

@Composable
private fun <T> Choices(options: List<Pair<T, String>>, selected: T, onSelect: (T) -> Unit) {
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(MM.Surface)
            .border(1.dp, MM.Border, RoundedCornerShape(20.dp)),
    ) {
        options.forEach { (v, label) ->
            Row(
                Modifier.fillMaxWidth().clickable { onSelect(v) }.padding(horizontal = 18.dp, vertical = 14.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(label, style = MaterialTheme.typography.bodyLarge, color = MM.Text, modifier = Modifier.weight(1f))
                if (v == selected) Icon(Icons.Rounded.Check, null, tint = MM.Sage, modifier = Modifier.size(20.dp))
            }
        }
    }
}

/** Per-app language (Android 13+): null = follow the phone. Android recreates the screens itself. */
object AppLanguage {
    fun current(ctx: Context): String? {
        if (Build.VERSION.SDK_INT < 33) return null
        val l = ctx.getSystemService(LocaleManager::class.java).applicationLocales
        return if (l.isEmpty) null else l[0].language
    }

    fun set(ctx: Context, tag: String?) {
        if (Build.VERSION.SDK_INT < 33) return
        ctx.getSystemService(LocaleManager::class.java).applicationLocales =
            if (tag == null) LocaleList.getEmptyLocaleList() else LocaleList.forLanguageTags(tag)
    }
}

/** Human-readable minutes, used by the limit dialogs. */
fun formatMinutes(min: Int) = LimitRules.formatDuration(min * 60_000L)
