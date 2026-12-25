package app.momentmal.ui.onboarding

import androidx.compose.animation.togetherWith
import app.momentmal.ui.settings.extraQuestionsSub
import app.momentmal.ui.settings.limitInfo
import android.content.Intent
import app.momentmal.ui.settings.AppLanguage
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.DropdownMenu
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Language
import android.os.Build
import android.provider.Settings
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Remove
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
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
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import app.momentmal.R
import app.momentmal.blocker.AppDomains
import app.momentmal.blocker.BlockerSnapshot
import app.momentmal.blocker.FreeTime
import app.momentmal.blocker.StagedChange
import app.momentmal.blocker.Strict
import app.momentmal.blocker.StrictRules
import app.momentmal.blocker.TimeSettings
import app.momentmal.blocker.WebRules
import app.momentmal.container
import app.momentmal.onboarding.Onboarding
import app.momentmal.study.CardPrefs
import app.momentmal.study.RetirePolicy
import app.momentmal.ui.mix.Deal
import app.momentmal.ui.mix.DealCard
import app.momentmal.ui.mix.MixedHubViewModel
import app.momentmal.ui.mix.RetireSettings
import app.momentmal.ui.mix.SectionLabel
import app.momentmal.ui.mix.TopicList
import app.momentmal.ui.settings.AppEntry
import app.momentmal.ui.settings.AppRowSkeleton
import app.momentmal.ui.settings.AppToggleRow
import app.momentmal.ui.settings.AppsLoadingNote
import app.momentmal.ui.settings.FreeTimeChip
import app.momentmal.ui.settings.FreeTimeDialog
import app.momentmal.ui.settings.IconCache
import app.momentmal.ui.settings.SKELETON_ROWS
import app.momentmal.ui.settings.SetupSteps
import app.momentmal.ui.settings.Step
import app.momentmal.ui.settings.SwitchRow
import app.momentmal.ui.settings.TimeSettingEditor
import app.momentmal.ui.settings.ValueRow
import app.momentmal.ui.settings.WebsitesSection
import app.momentmal.ui.settings.formatMinutes
import app.momentmal.ui.settings.labelFor
import app.momentmal.ui.settings.loadLaunchableApps
import app.momentmal.ui.settings.onResumeValue
import app.momentmal.ui.settings.protectionReady
import app.momentmal.ui.theme.MM
import kotlinx.coroutines.launch

private val BLOCKING_STEPS by lazy { setOf(OnbStep.APPS, OnbStep.FREE_TIME, OnbStep.SESSION) }

private enum class OnbStep(val title: Int) {
    WELCOME(R.string.onb_welcome_title),
    PERMISSIONS(R.string.onb_perm_title),
    APPS(R.string.onb_apps_title),
    FREE_TIME(R.string.onb_free_title),
    SESSION(R.string.onb_session_title),
    LEARNING(R.string.onb_learn_title),
    DONE(R.string.onb_done_title),
}

/**
 * First-run walkthrough: welcome, permissions, apps & websites, free time, session rules, learning, summary.
 * Every change is written right away to the same settings the rest of the app uses, so each step can be
 * skipped (the defaults stay) and repeating it from Settings starts from the current values.
 *
 * [firstRun]: nothing is protected yet, so unblocking costs no questions even in strict mode.
 * Opened again from Settings, relaxing changes follow strict mode exactly like the settings screens.
 */
@Composable
fun OnboardingScreen(firstRun: Boolean, onFinish: () -> Unit, onClose: () -> Unit) {
    val ctx = LocalContext.current
    val scope = rememberCoroutineScope()
    val snap by ctx.container.blockerPrefs.snapshot.collectAsState(initial = null)
    var index by rememberSaveable { mutableIntStateOf(0) }
    val studyOnly by app.momentmal.onboarding.Onboarding.studyOnly(ctx).collectAsState(initial = false)
    // flashcards only: the blocking steps (apps, free time, quiz rules) are left out
    val steps = if (studyOnly) OnbStep.entries.filter { it !in BLOCKING_STEPS } else OnbStep.entries
    if (index > steps.lastIndex) index = steps.lastIndex
    val step = steps[index]
    val last = steps.lastIndex
    // "Also block the websites of these apps": on by default the first time, otherwise as the settings are now.
    var alsoWeb by rememberSaveable { mutableStateOf<Boolean?>(if (firstRun) true else null) }
    // first run: the websites of the preselected apps get blocked once, when the apps step first shows
    var webSynced by rememberSaveable { mutableStateOf(!firstRun) }

    val finish: () -> Unit = {
        scope.launch {
            Onboarding.setDone(ctx, true)
            onFinish()
        }
    }
    BackHandler(enabled = index > 0 || !firstRun) { if (index > 0) index-- else onClose() }

    Column(Modifier.fillMaxSize().background(MM.Bg).systemBarsPadding()) {
        Header(index, steps.size, stringResource(step.title), firstRun, onClose = onClose, onSkip = if (index < last) ({ index = last }) else null)
        // steps glide in from the side they come from, unhurried
        androidx.compose.animation.AnimatedContent(
            targetState = index,
            transitionSpec = {
                val fwd = targetState > initialState
                val inSpec = androidx.compose.animation.core.tween<androidx.compose.ui.unit.IntOffset>(560, easing = androidx.compose.animation.core.FastOutSlowInEasing)
                (androidx.compose.animation.slideInHorizontally(inSpec) { if (fwd) it / 4 else -it / 4 } +
                    androidx.compose.animation.fadeIn(androidx.compose.animation.core.tween(560, 120))) togetherWith
                    (androidx.compose.animation.slideOutHorizontally(androidx.compose.animation.core.tween(420)) { if (fwd) -it / 4 else it / 4 } +
                        androidx.compose.animation.fadeOut(androidx.compose.animation.core.tween(300)))
            },
            modifier = Modifier.weight(1f).fillMaxWidth(),
            label = "step",
        ) { shown ->
            val step = steps[shown]
            val s = snap
            Box(Modifier.fillMaxSize()) { when {
                step == OnbStep.WELCOME -> Welcome()
                s == null -> {}
                step == OnbStep.PERMISSIONS -> Permissions(s, studyOnly) { on -> scope.launch { app.momentmal.onboarding.Onboarding.setStudyOnly(ctx, on) } }
                step == OnbStep.APPS -> {
                    val web = alsoWeb ?: AppDomains.allBlocked(s.blocked, s.domains)
                    Apps(s, relaxFree = firstRun || !s.strict, alsoWeb = web, syncWeb = !webSynced, onWebSynced = { webSynced = true }) { alsoWeb = it }
                }
                step == OnbStep.FREE_TIME -> FreeTimeStep(s)
                step == OnbStep.SESSION -> Session(s, relaxFree = firstRun || !s.strict)
                step == OnbStep.LEARNING -> Learning()
                step == OnbStep.DONE -> Done(s, studyOnly, onFixProtection = { index = steps.indexOf(OnbStep.PERMISSIONS) })
            } }
        }
        Row(
            Modifier.fillMaxWidth().padding(horizontal = 20.dp, vertical = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            if (index > 0) NavButton(stringResource(R.string.onb_back), primary = false, modifier = Modifier.weight(1f)) { index-- }
            NavButton(
                when {
                    index < last -> stringResource(R.string.onb_next)
                    firstRun -> stringResource(R.string.onb_start)
                    else -> stringResource(R.string.onb_finish)
                },
                primary = true, modifier = Modifier.weight(if (index > 0) 1.6f else 1f),
            ) { if (index < last) index++ else finish() }
        }
    }
}

// ------------------------------------------------------------------ frame

@Composable
private fun Header(index: Int, count: Int, title: String, firstRun: Boolean, onClose: () -> Unit, onSkip: (() -> Unit)?) {
    val progress = stringResource(R.string.onb_progress, index + 1, count)
    Column(Modifier.fillMaxWidth().padding(start = if (firstRun) 20.dp else 4.dp, end = 8.dp, top = 4.dp)) {
        Row(Modifier.fillMaxWidth().heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
            if (!firstRun) IconButton(onClick = onClose) { Icon(Icons.Rounded.Close, stringResource(R.string.onb_close), tint = MM.Muted) }
            Text(
                progress, style = MaterialTheme.typography.labelLarge, color = MM.Muted,
                modifier = Modifier.weight(1f).semantics { contentDescription = "$progress: $title" },
            )
            if (onSkip != null) Text(
                stringResource(R.string.onb_skip), style = MaterialTheme.typography.labelLarge, color = MM.Muted,
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .clip(RoundedCornerShape(12.dp))
                    .clickable(role = Role.Button, onClick = onSkip)
                    .padding(horizontal = 12.dp, vertical = 14.dp),
            )
            // first page only: pick the app language before reading the rest (per-app languages need Android 13+)
            if (index == 0 && Build.VERSION.SDK_INT >= 33) LanguageMenu()
        }
        // one segment per step, all slices of one gradient; purely visual (the label above says the same)
        androidx.compose.foundation.layout.BoxWithConstraints(
            Modifier.fillMaxWidth().padding(end = 12.dp, start = if (firstRun) 0.dp else 16.dp).height(4.dp).clearAndSetSemantics { },
        ) {
            val total = constraints.maxWidth.toFloat()
            val gap = with(androidx.compose.ui.platform.LocalDensity.current) { 4.dp.toPx() }
            Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                for (i in 0 until count) Box(
                    Modifier.weight(1f).fillMaxSize().clip(CircleShape)
                        .background(if (i <= index) MM.spanGradient(i, count, total, gap) else androidx.compose.ui.graphics.SolidColor(MM.Border)),
                )
            }
        }
    }
}

/** Small globe button with the app's languages; changing it recreates the screen in the new language. */
@Composable
private fun LanguageMenu() {
    val ctx = LocalContext.current
    var open by remember { mutableStateOf(false) }
    val current = remember { AppLanguage.current(ctx) }
    Box {
        IconButton(onClick = { open = true }) {
            Icon(Icons.Rounded.Language, stringResource(R.string.onb_language), tint = MM.Muted)
        }
        DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
            val options = listOf(null to stringResource(R.string.onb_language_system), "es" to "Español", "en" to "English", "de" to "Deutsch", "fr" to "Français", "pt" to "Português")
            for ((tag, name) in options) DropdownMenuItem(
                text = { Text(name) },
                trailingIcon = if (tag == current) ({ Icon(Icons.Rounded.Check, null, tint = MM.Sage) }) else null,
                onClick = {
                    open = false
                    if (tag != current) AppLanguage.set(ctx, tag)
                },
            )
        }
    }
}

@Composable
private fun NavButton(text: String, primary: Boolean, modifier: Modifier, onClick: () -> Unit) {
    Box(
        modifier
            .height(56.dp)
            .clip(RoundedCornerShape(18.dp))
            .background(if (primary) MM.Sage else MM.Bg)
            .border(1.dp, if (primary) MM.Sage else MM.Border, RoundedCornerShape(18.dp))
            .clickable(role = Role.Button, onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, style = MaterialTheme.typography.titleMedium, color = if (primary) MM.Bg else MM.Text, textAlign = TextAlign.Center)
    }
}

/** Scrollable step body with its title and intro. */
@Composable
private fun StepPage(title: String, intro: String, content: @Composable () -> Unit) {
    Column(
        Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        StepTitle(title, intro)
        content()
        Spacer(Modifier.height(8.dp))
    }
}

@Composable
private fun StepTitle(title: String, intro: String) {
    Text(title, style = MaterialTheme.typography.headlineSmall, color = MM.Text, modifier = Modifier.semantics { heading() })
    Text(intro, style = MaterialTheme.typography.bodyLarge, color = MM.Muted)
}

@Composable
private fun Note(text: String, warn: Boolean = false) {
    Text(
        text, style = MaterialTheme.typography.bodyMedium, color = if (warn) MM.Yellow else MM.Muted,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(if (warn) MM.Yellow.copy(alpha = 0.10f) else MM.Surface)
            .border(1.dp, if (warn) MM.Yellow.copy(alpha = 0.3f) else MM.Border, RoundedCornerShape(16.dp))
            .padding(16.dp),
    )
}

// ------------------------------------------------------------------ 1 welcome

@Composable
private fun Welcome() {
    Column(
        Modifier.fillMaxSize().padding(horizontal = 20.dp, vertical = 16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp),
    ) {
        StepTitle(stringResource(R.string.onb_welcome_title), stringResource(R.string.onb_welcome_text))
        WelcomeHero(Modifier.weight(1f).fillMaxWidth().padding(top = 4.dp))
    }
}

// ------------------------------------------------------------------ 2 permissions

@Composable
private fun Permissions(s: BlockerSnapshot, studyOnly: Boolean, onMode: (Boolean) -> Unit) {
    val ctx = LocalContext.current
    val ready = onResumeValue { protectionReady(ctx) }
    val usage = onResumeValue { ctx.container.stats.hasUsageAccess() }
    StepPage(stringResource(R.string.onb_perm_title), stringResource(R.string.onb_perm_intro)) {
        ModeCard(
            selected = !studyOnly, title = stringResource(R.string.onb_mode_block_title),
            text = stringResource(R.string.onb_mode_block_text), badge = stringResource(R.string.onb_mode_recommended),
        ) { onMode(false) }
        ModeCard(selected = studyOnly, title = stringResource(R.string.onb_mode_study_title), text = stringResource(R.string.onb_mode_study_text)) { onMode(true) }

        if (studyOnly) {
            Note(stringResource(R.string.onb_mode_study_note))
            if (ready) Note(stringResource(R.string.onb_mode_study_still_on), warn = true)
        } else {
            if (ready) Note(stringResource(R.string.onb_perm_ready))
            else Note(stringResource(R.string.onb_perm_needed), warn = true)
            // the same steps (and live status) as Settings → "Set up protection"
            SetupSteps(showAdmin = s.strict)
            Step(
                n = if (s.strict) 6 else 5, done = usage, title = stringResource(R.string.onb_perm_usage_title),
                text = stringResource(R.string.onb_perm_usage_text), action = stringResource(R.string.onb_perm_usage_action), optional = true,
            ) { ctx.startActivity(Intent(Settings.ACTION_USAGE_ACCESS_SETTINGS)) }
        }
        Text(stringResource(R.string.onb_perm_later), style = MaterialTheme.typography.bodySmall, color = MM.Muted)
    }
}

/** One of the two ways to use the app; a radio card. */
@Composable
private fun ModeCard(selected: Boolean, title: String, text: String, badge: String? = null, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(if (selected) MM.Sage.copy(alpha = 0.10f) else MM.Surface)
            .border(if (selected) 2.dp else 1.dp, if (selected) MM.Sage else MM.Border, RoundedCornerShape(20.dp))
            .clickable(role = Role.RadioButton, onClick = onClick)
            .semantics(mergeDescendants = true) { this.selected = selected }
            .padding(18.dp),
        verticalAlignment = Alignment.Top,
    ) {
        Box(
            Modifier.padding(top = 2.dp).size(22.dp).clip(CircleShape).border(2.dp, if (selected) MM.Sage else MM.Muted, CircleShape),
            contentAlignment = Alignment.Center,
        ) { if (selected) Box(Modifier.size(12.dp).clip(CircleShape).background(MM.Sage)) }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(title, style = MaterialTheme.typography.titleMedium, color = MM.Text, modifier = Modifier.weight(1f, fill = false))
                if (badge != null) Text(
                    badge, style = MaterialTheme.typography.labelSmall, color = MM.Sage,
                    modifier = Modifier.padding(start = 8.dp).clip(CircleShape).background(MM.Sage.copy(alpha = 0.15f)).padding(horizontal = 8.dp, vertical = 3.dp),
                )
            }
            Text(text, style = MaterialTheme.typography.bodyMedium, color = MM.Muted)
        }
    }
}

// ------------------------------------------------------------------ 3 apps & websites

@Composable
private fun Apps(
    s: BlockerSnapshot, relaxFree: Boolean, alsoWeb: Boolean, syncWeb: Boolean, onWebSynced: () -> Unit, onAlsoWeb: (Boolean) -> Unit,
) {
    val ctx = LocalContext.current
    val prefs = ctx.container.blockerPrefs
    val scope = rememberCoroutineScope()
    var apps by remember { mutableStateOf<List<AppEntry>?>(null) }
    val icons = remember { IconCache(ctx.packageManager) }
    var editing by remember { mutableStateOf<Pair<String, String>?>(null) } // key, label
    editing?.let { (key, label) -> FreeTimeDialog(key, label, s.freeMinutesFor(key), onDismiss = { editing = null }) }

    LaunchedEffect(Unit) { apps = loadLaunchableApps(ctx) }
    // first run: the default apps' websites are blocked along with them (adding only)
    LaunchedEffect(Unit) {
        if (!syncWeb) return@LaunchedEffect
        if (alsoWeb) AppDomains.forSwitch(true, s.blocked).add.filter { it !in s.domains }.forEach { prefs.setDomain(it, true) }
        onWebSynced()
    }

    fun apply(change: AppDomains.Change) = scope.launch {
        change.add.forEach { prefs.setDomain(it, true) }
        if (relaxFree) change.remove.forEach { prefs.setDomain(it, false) }
    }

    val blocked = s.blocked
    // blocked first, then alphabetical; order frozen at load so rows don't jump while toggling
    val sorted = remember(apps) { apps?.sortedWith(compareBy({ it.pkg !in blocked }, { it.label.lowercase() })) }

    LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(horizontal = 20.dp, vertical = 16.dp)) {
        item {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp), modifier = Modifier.padding(bottom = 12.dp)) {
                StepTitle(stringResource(R.string.onb_apps_title), stringResource(R.string.onb_apps_intro))
                SwitchRow(
                    stringResource(R.string.onb_apps_web_title),
                    stringResource(if (alsoWeb) R.string.onb_apps_web_on else R.string.onb_apps_web_off),
                    alsoWeb,
                ) { on ->
                    onAlsoWeb(on)
                    apply(AppDomains.forSwitch(on, blocked))
                }
                if (!relaxFree) Text(stringResource(R.string.onb_apps_strict_note, StrictRules.CONFIRM_QUESTIONS), style = MaterialTheme.typography.bodySmall, color = MM.Muted)
            }
            WebsitesSection(onEditFreeTime = { key, label -> editing = key to label }, relaxFree = relaxFree)
        }
        appRows(sorted, s, icons) { app, want ->
            scope.launch {
                if (!want && !relaxFree) { Strict.requestRelax(ctx, StagedChange.Unblock(app.pkg)); return@launch }
                prefs.setBlocked(app.pkg, want)
                if (alsoWeb) apply(AppDomains.forToggle(app.pkg, want, if (want) blocked + app.pkg else blocked - app.pkg))
            }
        }
    }
}

private fun LazyListScope.appRows(sorted: List<AppEntry>?, s: BlockerSnapshot, icons: IconCache, onToggle: (AppEntry, Boolean) -> Unit) {
    if (sorted == null) {
        item { AppsLoadingNote() }
        items(SKELETON_ROWS) { AppRowSkeleton() }
        return
    }
    items(sorted, key = { it.pkg }) { app ->
        val pendingFree = app.pkg in s.pending.unblock
        AppToggleRow(
            app, icons, on = app.pkg in s.blocked && !pendingFree, onToggle = { onToggle(app, it) },
            note = if (pendingFree) stringResource(R.string.settings_free_from_tomorrow) else null,
        )
    }
}

// ------------------------------------------------------------------ 4 free time

@Composable
private fun FreeTimeStep(s: BlockerSnapshot) {
    val ctx = LocalContext.current
    val prefs = ctx.container.blockerPrefs
    val scope = rememberCoroutineScope()
    var editing by remember { mutableStateOf<Pair<String, String>?>(null) }
    editing?.let { (key, label) -> FreeTimeDialog(key, label, s.freeMinutesFor(key), onDismiss = { editing = null }) }

    // installed blocked apps (the defaults list a few that may not be installed) + websites
    val keys = remember(s.blocked, s.domains) {
        s.blocked.filter { runCatching { ctx.packageManager.getApplicationInfo(it, 0) }.isSuccess }
            .map { it to labelFor(ctx, it) }.sortedBy { it.second.lowercase() } +
            s.domains.sorted().map { WebRules.WEB_PREFIX + it to it }
    }
    val common = keys.groupingBy { s.freeMinutesFor(it.first) }.eachCount().maxByOrNull { it.value }?.key ?: FreeTime.SHORT
    var all by rememberSaveable { mutableIntStateOf(common) }
    var applied by remember { mutableStateOf(false) }

    StepPage(stringResource(R.string.onb_free_title), stringResource(R.string.onb_free_intro)) {
        if (s.perQuestion) Note(stringResource(R.string.onb_free_per_question, s.minutesPerQuestion))
        SectionLabel(stringResource(R.string.onb_free_all_header))
        Column(
            Modifier
                .fillMaxWidth()
                .clip(RoundedCornerShape(20.dp))
                .background(MM.Surface)
                .border(1.dp, MM.Border, RoundedCornerShape(20.dp))
                .padding(start = 18.dp, end = 6.dp, top = 10.dp, bottom = 10.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    stringResource(R.string.onb_free_all_value, formatMinutes(all)), style = MaterialTheme.typography.titleMedium, color = MM.Sage,
                    modifier = Modifier.weight(1f),
                )
                IconButton(onClick = { all = (all - FreeTime.STEP).coerceAtLeast(FreeTime.MIN); applied = false }, enabled = all > FreeTime.MIN) {
                    Icon(Icons.Rounded.Remove, stringResource(R.string.settings_less), tint = if (all > FreeTime.MIN) MM.Text else MM.Border)
                }
                IconButton(onClick = { all = (all + FreeTime.STEP).coerceAtMost(FreeTime.MAX); applied = false }, enabled = all < FreeTime.MAX) {
                    Icon(Icons.Rounded.Add, stringResource(R.string.settings_more), tint = if (all < FreeTime.MAX) MM.Text else MM.Border)
                }
            }
            Text(
                stringResource(if (applied) R.string.onb_free_all_applied else R.string.onb_free_all_apply),
                style = MaterialTheme.typography.labelLarge, color = MM.Sage,
                modifier = Modifier
                    .heightIn(min = 48.dp)
                    .clip(RoundedCornerShape(10.dp))
                    .clickable(role = Role.Button, enabled = keys.isNotEmpty()) {
                        scope.launch { keys.forEach { (k, _) -> prefs.setFreeMinutes(k, all) }; applied = true }
                    }
                    .padding(vertical = 14.dp, horizontal = 4.dp),
            )
        }
        SectionLabel(stringResource(R.string.onb_free_each_header))
        Text(stringResource(R.string.onb_free_each_hint), style = MaterialTheme.typography.bodySmall, color = MM.Muted)
        if (keys.isEmpty()) Text(stringResource(R.string.onb_free_none), style = MaterialTheme.typography.bodyMedium, color = MM.Muted)
        for ((key, label) in keys) Row(
            Modifier.fillMaxWidth().heightIn(min = 48.dp).padding(start = 4.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(label, style = MaterialTheme.typography.bodyLarge, color = MM.Text, modifier = Modifier.weight(1f))
            if (TimeSettings.freeTime(key) in s.todayOnly) Text(
                stringResource(R.string.settings_today_only_changed), style = MaterialTheme.typography.bodySmall, color = MM.Yellow,
                modifier = Modifier.padding(end = 8.dp),
            )
            FreeTimeChip(s.freeMinutesFor(key)) { editing = key to label }
        }
    }
}

// ------------------------------------------------------------------ 5 session

@Composable
private fun Session(s: BlockerSnapshot, relaxFree: Boolean) {
    val ctx = LocalContext.current
    val prefs = ctx.container.blockerPrefs
    val scope = rememberCoroutineScope()
    var editing by remember { mutableStateOf<String?>(null) }
    TimeSettingEditor(editing, s, onDismiss = { editing = null })

    StepPage(stringResource(R.string.onb_session_title), stringResource(R.string.onb_session_intro)) {
        SectionLabel(stringResource(R.string.onb_session_unlock_header))
        Text(stringResource(R.string.onb_session_unlock_hint), style = MaterialTheme.typography.bodySmall, color = MM.Muted)
        ValueRow(
            stringResource(R.string.settings_questions_per_quiz), stringResource(R.string.settings_questions_per_unlock_sub),
            "${s.baseQuestions}", info = limitInfo(TimeSettings.BASE_QUESTIONS, s), today = TimeSettings.BASE_QUESTIONS in s.todayOnly,
        ) { editing = TimeSettings.BASE_QUESTIONS }
        SwitchRow(
            stringResource(R.string.settings_min_per_question),
            if (s.perQuestion) stringResource(
                R.string.settings_min_per_question_on, s.minutesPerQuestion, s.baseQuestions,
                s.baseQuestions * s.minutesPerQuestion, TimeSettings.MAX_EARNED_MIN,
            ) else stringResource(R.string.settings_min_per_question_off),
            s.perQuestion,
        ) { on -> scope.launch { prefs.setPerQuestion(on) } }
        if (s.perQuestion) ValueRow(
            stringResource(R.string.settings_time_per_question), stringResource(R.string.settings_time_per_answer_sub),
            stringResource(R.string.settings_min, s.minutesPerQuestion), today = TimeSettings.MIN_PER_QUESTION in s.todayOnly,
        ) { editing = TimeSettings.MIN_PER_QUESTION }
        SwitchRow(
            stringResource(R.string.settings_unlock_all),
            stringResource(if (s.unlockAll) R.string.settings_unlock_all_on else R.string.settings_unlock_all_off),
            s.unlockAll,
        ) { on -> scope.launch { prefs.setUnlockAll(on) } }

        SectionLabel(stringResource(R.string.onb_session_limits_header))
        Text(stringResource(R.string.onb_session_limits_hint), style = MaterialTheme.typography.bodySmall, color = MM.Muted)
        ValueRow(
            stringResource(R.string.settings_per_app), stringResource(R.string.settings_per_app_sub),
            formatMinutes(s.appLimitMin), info = limitInfo(TimeSettings.APP_LIMIT, s), today = TimeSettings.APP_LIMIT in s.todayOnly,
        ) { editing = TimeSettings.APP_LIMIT }
        ValueRow(
            stringResource(R.string.settings_total), stringResource(R.string.settings_total_sub),
            formatMinutes(s.totalLimitMin), info = limitInfo(TimeSettings.TOTAL_LIMIT, s), today = TimeSettings.TOTAL_LIMIT in s.todayOnly,
        ) { editing = TimeSettings.TOTAL_LIMIT }

        SectionLabel(stringResource(R.string.onb_session_over_header))
        Text(stringResource(R.string.onb_session_over_hint), style = MaterialTheme.typography.bodySmall, color = MM.Muted)
        ValueRow(
            stringResource(R.string.settings_over_questions), stringResource(R.string.settings_over_questions_sub),
            "${s.overQuestions}", info = limitInfo(TimeSettings.OVER_QUESTIONS, s), today = TimeSettings.OVER_QUESTIONS in s.todayOnly,
        ) { editing = TimeSettings.OVER_QUESTIONS }
        ValueRow(
            stringResource(R.string.settings_extra_questions),
            extraQuestionsSub(s),
            "${s.extraQuestions}", info = limitInfo(TimeSettings.EXTRA_QUESTIONS, s), today = TimeSettings.EXTRA_QUESTIONS in s.todayOnly,
        ) { editing = TimeSettings.EXTRA_QUESTIONS }

        SectionLabel(stringResource(R.string.onb_session_strict_header))
        var turnOff by remember { mutableStateOf(false) }
        if (turnOff) app.momentmal.blocker.TurnOffDialogs(
            app.momentmal.blocker.TurnOffKind.STRICT_OFF,
            onOffToday = { turnOff = false; scope.launch { prefs.offToday() } },
            onProceed = { turnOff = false; scope.launch { Strict.strictOffNow(ctx) } },
            onCancel = { turnOff = false },
        )
        val offPending = s.pending.strictOff
        SwitchRow(
            stringResource(R.string.settings_strict_title),
            when {
                !s.strict -> stringResource(R.string.settings_strict_off)
                offPending -> stringResource(R.string.settings_strict_off_pending)
                else -> stringResource(R.string.settings_strict_on, StrictRules.CONFIRM_QUESTIONS)
            },
            s.strict && !offPending,
        ) { on ->
            when {
                on -> scope.launch { prefs.setStrict(true) }
                // first run: nothing to protect yet, switching off is free
                relaxFree -> scope.launch { prefs.setStrict(false) }
                else -> turnOff = true
            }
        }
        Text(stringResource(R.string.mix_deal_hint), style = MaterialTheme.typography.bodySmall, color = MM.Muted)
    }
}

// ------------------------------------------------------------------ 6 learning

@Composable
private fun Learning() {
    val ctx = LocalContext.current
    val cardPrefs = remember { CardPrefs(ctx.applicationContext) }
    val cards by cardPrefs.settings.collectAsState(initial = null)
    val scope = rememberCoroutineScope()

    StepPage(stringResource(R.string.onb_learn_title), stringResource(R.string.onb_learn_intro)) {
        // no topic frequency here: a new user has no topics yet (it's set later in Mixed study)
        cards?.let { c ->
            RetireSettings(c.retire) { quiz, card -> scope.launch { cardPrefs.setRetire(quiz, card) } }
            if (c.retire == RetirePolicy.DEFAULT) Text(stringResource(R.string.onb_learn_retire_default), style = MaterialTheme.typography.bodySmall, color = MM.Muted)
        }
    }
}

// ------------------------------------------------------------------ 7 done

@Composable
private fun Done(s: BlockerSnapshot, studyOnly: Boolean, onFixProtection: () -> Unit) {
    val ctx = LocalContext.current
    val ready = onResumeValue { protectionReady(ctx) }
    val apps = remember(s.blocked) { s.blocked.count { runCatching { ctx.packageManager.getApplicationInfo(it, 0) }.isSuccess } }
    if (studyOnly) {
        StepPage(stringResource(R.string.onb_done_title), stringResource(R.string.onb_done_study_intro)) {
            Note(stringResource(R.string.onb_mode_study_note))
            Text(stringResource(R.string.onb_done_later), style = MaterialTheme.typography.bodySmall, color = MM.Muted)
        }
        return
    }
    StepPage(stringResource(R.string.onb_done_title), stringResource(R.string.onb_done_intro)) {
        SectionLabel(stringResource(R.string.mix_deal_header))
        DealCard(Deal.of(s))
        Note(stringResource(R.string.onb_done_blocking, pluralStringResource(R.plurals.mix_apps, apps, apps), pluralStringResource(R.plurals.mix_sites, s.domains.size, s.domains.size)))
        if (!ready) Row(
            Modifier
                .fillMaxWidth()
                .heightIn(min = 48.dp)
                .clip(RoundedCornerShape(16.dp))
                .background(MM.Yellow.copy(alpha = 0.10f))
                .border(1.dp, MM.Yellow.copy(alpha = 0.3f), RoundedCornerShape(16.dp))
                .clickable(role = Role.Button, onClick = onFixProtection)
                .padding(16.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(stringResource(R.string.main_protection_off), style = MaterialTheme.typography.bodyMedium, color = MM.Yellow, modifier = Modifier.weight(1f))
            Spacer(Modifier.width(12.dp))
            Text(stringResource(R.string.main_set_up), style = MaterialTheme.typography.labelLarge, color = MM.Yellow)
        }
        Text(stringResource(R.string.onb_done_later), style = MaterialTheme.typography.bodySmall, color = MM.Muted)
    }
}
