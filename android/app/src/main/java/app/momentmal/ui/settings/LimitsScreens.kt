package app.momentmal.ui.settings

import androidx.compose.foundation.Image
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
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import app.momentmal.R
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.core.graphics.drawable.toBitmap
import app.momentmal.blocker.BlockerPrefs
import app.momentmal.blocker.LimitRules
import app.momentmal.blocker.WebRules
import app.momentmal.blocker.TimeSettings
import app.momentmal.blocker.StagedChange
import app.momentmal.blocker.Strict
import app.momentmal.blocker.StrictRules
import app.momentmal.container
import app.momentmal.ui.study.PrimaryButton
import app.momentmal.ui.theme.CardText
import app.momentmal.ui.theme.MM
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import java.time.LocalDate

// ------------------------------------------------------------------ limits + today's usage

@Composable
fun LimitsScreen(onBack: () -> Unit) {
    val ctx = LocalContext.current
    val prefs = ctx.container.blockerPrefs
    val snap by prefs.snapshot.collectAsState(initial = null)
    val usage by remember { ctx.container.db.usage().observeDay(LocalDate.now().toString()) }.collectAsState(initial = emptyList())
    var editing by remember { mutableStateOf<String?>(null) }
    val s = snap ?: return

    ScreenScaffold(stringResource(R.string.settings_limits_title), onBack) {
        Column(
            Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Text(
stringResource(R.string.settings_limits_intro, s.overQuestions, s.baseQuestions, s.extraQuestions),
                style = MaterialTheme.typography.bodyMedium, color = MM.Muted,
            )
            TimeSettingEditor(editing, s, onDismiss = { editing = null })
            ValueRow(stringResource(R.string.settings_per_app), stringResource(R.string.settings_per_app_sub), formatMinutes(s.appLimitMin), info = limitInfo(TimeSettings.APP_LIMIT, s), today = TimeSettings.APP_LIMIT in s.todayOnly) {
                editing = TimeSettings.APP_LIMIT
            }
            ValueRow(stringResource(R.string.settings_total), stringResource(R.string.settings_total_sub), formatMinutes(s.totalLimitMin), info = limitInfo(TimeSettings.TOTAL_LIMIT, s), today = TimeSettings.TOTAL_LIMIT in s.todayOnly) {
                editing = TimeSettings.TOTAL_LIMIT
            }
            if (s.pending.appLimitMin != null || s.pending.totalLimitMin != null) Text(
stringResource(R.string.settings_limits_pending, s.pending.appLimitMin ?: s.appLimitMin, LimitRules.formatDuration((s.pending.totalLimitMin ?: s.totalLimitMin) * 60_000L)),
                style = MaterialTheme.typography.bodySmall, color = MM.Yellow,
            )

            val total = usage.sumOf { it.ms }
            Text(stringResource(R.string.settings_today_header), style = MaterialTheme.typography.labelSmall, color = MM.Muted, modifier = Modifier.padding(top = 12.dp))
            UsageBar(stringResource(R.string.settings_total), total, s.totalLimitMs)
            usage.sortedByDescending { it.ms }.forEach { u ->
                UsageBar(labelFor(ctx, u.usageKey), u.ms, s.appLimitMs)
            }
            if (usage.isEmpty()) Text(stringResource(R.string.settings_usage_none), style = MaterialTheme.typography.bodyMedium, color = MM.Muted)
            Spacer(Modifier.height(24.dp))
        }
    }
}

fun labelFor(ctx: android.content.Context, key: String): String =
    if (key.startsWith(WebRules.WEB_PREFIX)) key.removePrefix(WebRules.WEB_PREFIX)
    else runCatching { ctx.packageManager.getApplicationLabel(ctx.packageManager.getApplicationInfo(key, 0)).toString() }.getOrDefault(key)

@Composable
private fun UsageBar(label: String, ms: Long, limitMs: Long) {
    val frac = if (limitMs > 0) (ms.toFloat() / limitMs).coerceIn(0f, 1f) else 0f
    val over = ms > limitMs
    Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
        Row {
            Text(label, style = MaterialTheme.typography.bodyMedium, color = MM.Text, modifier = Modifier.weight(1f))
            Text(
                "${LimitRules.formatDuration(ms)} / ${LimitRules.formatDuration(limitMs)}",
                style = MaterialTheme.typography.bodySmall, color = if (over) MM.Yellow else MM.Muted,
            )
        }
        Box(Modifier.fillMaxWidth().height(6.dp).clip(CircleShape).background(MM.Border)) {
            Box(Modifier.fillMaxWidth(frac).height(6.dp).clip(CircleShape).background(if (over) MM.Yellow else MM.Sage))
        }
    }
}

// ------------------------------------------------------------------ pause day


@Composable
fun PauseScreen(onBack: () -> Unit) {
    val ctx = LocalContext.current
    val prefs = ctx.container.blockerPrefs
    val snap by prefs.snapshot.collectAsState(initial = null)
    val scope = rememberCoroutineScope()
    val phrase = stringResource(R.string.settings_pause_phrase)
    var typed by remember { mutableStateOf("") }
    var countdown by remember { mutableIntStateOf(-1) }
    val s = snap ?: return

    LaunchedEffect(countdown) {
        if (countdown > 0) { delay(1000); countdown-- }
        if (countdown == 0) { prefs.usePauseDay(); countdown = -1 }
    }

    ScreenScaffold(stringResource(R.string.settings_pause_title), onBack) {
        Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 8.dp), verticalArrangement = Arrangement.spacedBy(16.dp)) {
            when {
                s.pausedToday -> {
                    Text(stringResource(R.string.settings_pause_active_title), style = MaterialTheme.typography.headlineSmall, color = MM.Text)
                    Text(stringResource(R.string.settings_pause_active_text), style = MaterialTheme.typography.bodyLarge, color = MM.Muted)
                }
                s.pausesLeft == 0 -> {
                    Text(stringResource(R.string.settings_pause_none_title), style = MaterialTheme.typography.headlineSmall, color = MM.Text)
                    Text(stringResource(R.string.settings_pause_none_text, BlockerPrefs.PAUSES_PER_MONTH), style = MaterialTheme.typography.bodyLarge, color = MM.Muted)
                }
                else -> {
                    Text(
                        stringResource(R.string.settings_pause_intro, s.pausesLeft, BlockerPrefs.PAUSES_PER_MONTH),
                        style = MaterialTheme.typography.bodyLarge, color = MM.Muted,
                    )
                    Text(stringResource(R.string.settings_pause_type), style = MaterialTheme.typography.bodyMedium, color = MM.Muted)
                    Text(stringResource(R.string.settings_pause_quote, phrase), style = CardText.body)
                    OutlinedTextField(
                        value = typed, onValueChange = { typed = it; countdown = -1 },
                        modifier = Modifier.fillMaxWidth(), textStyle = CardText.body, shape = RoundedCornerShape(16.dp),
                        colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = MM.Sage.copy(alpha = 0.5f), unfocusedBorderColor = MM.Border, cursorColor = MM.Sage),
                    )
                    // keyboards type ' where the text has ’ (and vice versa); spacing and case don't matter either
                    fun norm(t: String) = t.trim().replace('’', '\'').replace(Regex("\\s+"), " ").lowercase()
                    val matches = norm(typed) == norm(phrase)
                    when {
                        countdown > 0 -> Text(stringResource(R.string.settings_pause_countdown, countdown), style = MaterialTheme.typography.bodyMedium, color = MM.Yellow)
                        matches -> PrimaryButton(stringResource(R.string.settings_pause_take)) { countdown = 30 }
                    }
                }
            }
            VacationSection(s)
            Spacer(Modifier.height(24.dp))
        }
    }
}

// ------------------------------------------------------------------ websites (used inside AppsScreen)

/**
 * [relaxFree]: removing a site never costs a challenge (the first-run onboarding, before anything is set up).
 * [appsHeader]: ends with the "Apps" label of the list that follows in AppsScreen.
 */
@Composable
fun WebsitesSection(
    onEditFreeTime: (key: String, label: String) -> Unit = { _, _ -> },
    relaxFree: Boolean = false,
    appsHeader: Boolean = true,
) {
    val ctx = LocalContext.current
    val prefs = ctx.container.blockerPrefs
    val snap by prefs.snapshot.collectAsState(initial = null)
    val scope = rememberCoroutineScope()
    var input by remember { mutableStateOf("") }
    val domains = snap?.domains?.sorted().orEmpty()

    Column(verticalArrangement = Arrangement.spacedBy(4.dp)) {
        Text(stringResource(R.string.settings_websites_header), style = MaterialTheme.typography.labelSmall, color = MM.Muted, modifier = Modifier.padding(top = 4.dp, bottom = 4.dp))
        Text(stringResource(R.string.settings_websites_hint), style = MaterialTheme.typography.bodySmall, color = MM.Muted)
        for (d in domains) {
            Row(Modifier.fillMaxWidth().padding(vertical = 2.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(Icons.Rounded.Language, null, tint = MM.Muted, modifier = Modifier.size(22.dp))
                Spacer(Modifier.width(14.dp))
                Text(d, style = MaterialTheme.typography.bodyLarge, color = MM.Text, modifier = Modifier.weight(1f))
                val pendingFree = d in snap?.pending?.undomain.orEmpty()
                if (!pendingFree) snap?.let { s -> FreeTimeChip(s.freeMinutesFor(WebRules.WEB_PREFIX + d)) { onEditFreeTime(WebRules.WEB_PREFIX + d, d) } }
                if (pendingFree) Text(stringResource(R.string.settings_free_from_tomorrow), style = MaterialTheme.typography.bodySmall, color = MM.Yellow, modifier = Modifier.padding(end = 4.dp))
                else IconButton(onClick = {
                    scope.launch {
                        if (snap?.strict == true && !relaxFree) Strict.requestRelax(ctx, StagedChange.Undomain(d)) else prefs.setDomain(d, false)
                    }
                }) {
                    Icon(Icons.Rounded.Close, stringResource(R.string.settings_remove), tint = MM.Muted, modifier = Modifier.size(18.dp))
                }
            }
        }
        val add = {
            WebRules.normalizeDomain(input)?.let { d -> scope.launch { prefs.setDomain(d, true) }; input = "" }
        }
        OutlinedTextField(
            value = input, onValueChange = { input = it },
            modifier = Modifier.fillMaxWidth(), singleLine = true,
            placeholder = { Text(stringResource(R.string.settings_websites_placeholder), color = MM.Muted) },
            textStyle = CardText.body, shape = RoundedCornerShape(16.dp),
            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Uri, imeAction = ImeAction.Done),
            keyboardActions = KeyboardActions(onDone = { add() }),
            trailingIcon = { IconButton(onClick = { add() }) { Icon(Icons.Rounded.Add, stringResource(R.string.settings_add), tint = MM.Sage) } },
            colors = OutlinedTextFieldDefaults.colors(focusedBorderColor = MM.Sage.copy(alpha = 0.5f), unfocusedBorderColor = MM.Border, cursorColor = MM.Sage),
        )
        if (appsHeader) Text(stringResource(R.string.settings_apps_header), style = MaterialTheme.typography.labelSmall, color = MM.Muted, modifier = Modifier.padding(top = 20.dp, bottom = 4.dp))
    }
}
