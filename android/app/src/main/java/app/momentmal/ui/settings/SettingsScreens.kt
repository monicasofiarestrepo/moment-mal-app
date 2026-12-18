package app.momentmal.ui.settings

import android.Manifest
import android.annotation.SuppressLint
import android.content.Context
import android.content.Intent
import android.content.pm.PackageManager
import android.net.Uri
import android.os.Build
import android.os.PowerManager
import android.provider.Settings
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.runtime.produceState
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.clearAndSetSemantics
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
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.automirrored.rounded.KeyboardArrowRight
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Switch
import androidx.compose.material3.SwitchDefaults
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
import androidx.compose.ui.unit.dp
import androidx.core.content.ContextCompat
import androidx.core.graphics.drawable.toBitmap
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import app.momentmal.blocker.BlockerPrefs
import app.momentmal.blocker.BlockerService
import app.momentmal.blocker.LimitRules
import app.momentmal.blocker.StagedChange
import app.momentmal.blocker.FreeTime
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Remove
import app.momentmal.blocker.Strict
import app.momentmal.blocker.StrictRules
import app.momentmal.container
import app.momentmal.ui.theme.MM
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

// ------------------------------------------------------------------ shared

@Composable
fun ScreenScaffold(title: String, onBack: () -> Unit, content: @Composable () -> Unit) {
    Column(Modifier.fillMaxSize().background(MM.Bg).systemBarsPadding()) {
        Row(Modifier.fillMaxWidth().height(56.dp).padding(horizontal = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, stringResource(R.string.settings_back), tint = MM.Muted) }
            Text(title, style = MaterialTheme.typography.titleLarge, color = MM.Text)
        }
        content()
    }
}

/** Re-evaluates [block] every time the screen resumes (after returning from system settings). */
@Composable
fun <T> onResumeValue(block: () -> T): T {
    var tick by remember { mutableIntStateOf(0) }
    LifecycleEventEffect(Lifecycle.Event.ON_RESUME) { tick++ }
    return remember(tick) { block() }
}

fun protectionReady(ctx: Context) = BlockerService.isEnabled(ctx)

// ------------------------------------------------------------------ settings + setup

@Composable
fun SettingsScreen(
    onBack: () -> Unit, onApps: () -> Unit, onLimits: () -> Unit, onPause: () -> Unit, onContent: () -> Unit, onBackup: () -> Unit,
    onQuiz: () -> Unit, onAppearance: () -> Unit,
    /** Opens the first-run onboarding again (values prefilled with the current settings). */
    onSetupAgain: () -> Unit = {},
) {
    val ctx = LocalContext.current
    val snap by ctx.container.blockerPrefs.snapshot.collectAsState(initial = null)
    val admin = onResumeValue { Strict.isAdminActive(ctx) }
    val scope = rememberCoroutineScope()

    ScreenScaffold(stringResource(R.string.settings_title), onBack) {
        Column(
            Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Section(stringResource(R.string.settings_section_setup))
            SetupSteps(showAdmin = snap?.strict == true)
            NavRow(stringResource(R.string.onb_settings_row_title), stringResource(R.string.onb_settings_row_sub), onSetupAgain)

            Section(stringResource(R.string.settings_section_strict))
            var turnOff by remember { mutableStateOf(false) }
            if (turnOff) app.momentmal.blocker.TurnOffDialogs(
                app.momentmal.blocker.TurnOffKind.STRICT_OFF,
                onOffToday = { turnOff = false; scope.launch { ctx.container.blockerPrefs.offToday() } },
                onProceed = { turnOff = false; scope.launch { Strict.strictOffNow(ctx) } },
                onCancel = { turnOff = false },
            )
            snap?.let { StrictCard(it, onToggle = { on ->
                if (on) scope.launch { ctx.container.blockerPrefs.setStrict(true); if (!admin) { Strict.allowSettingsBriefly(ctx); ctx.startActivity(Strict.requestAdminIntent(ctx)) } }
                else turnOff = true
            }) }

            Section(stringResource(R.string.settings_section_block))
            NavRow(
                stringResource(R.string.settings_apps_title),
                stringResource(R.string.settings_apps_sub, "${snap?.blocked?.count { isInstalled(ctx, it) } ?: "–"}", "${snap?.domains?.size ?: "–"}", FreeTime.MIN, FreeTime.MAX),
                onApps,
            )
            NavRow(
                stringResource(R.string.settings_limits_title),
                snap?.let { stringResource(R.string.settings_min_per_app, it.appLimitMin) + " · " + stringResource(R.string.settings_total_value, LimitRules.formatDuration(it.totalLimitMs)) } ?: "",
                onLimits,
            )
            NavRow(
                stringResource(R.string.settings_quiz_title),
                snap?.let {
                    listOfNotNull(
                        stringResource(R.string.settings_questions, it.baseQuestions),
                        if (it.perQuestion) stringResource(R.string.settings_min_per_question_value, it.minutesPerQuestion) else null,
                        if (it.unlockAll) stringResource(R.string.settings_unlock_all_short) else stringResource(R.string.settings_unlock_one_short),
                    ).joinToString(" · ")
                } ?: "",
                onQuiz,
            )
            NavRow(
                stringResource(R.string.settings_pause_title),
                snap?.let {
                    when {
                        it.onVacation -> stringResource(R.string.vacation_sub_active, formatDay(it.vacationEnd!!))
                        it.pausedToday -> stringResource(R.string.settings_pause_sub_today)
                        it.vacationPlanned -> stringResource(R.string.vacation_sub_planned, formatDay(it.vacationStart!!))
                        else -> stringResource(R.string.settings_pause_sub_left, it.pausesLeft, BlockerPrefs.PAUSES_PER_MONTH)
                    }
                } ?: "",
                onPause,
            )
            Text(
                stringResource(R.string.settings_skips_left, "${snap?.skipsLeft ?: "–"}", snap?.skipsPerDay ?: BlockerPrefs.SKIPS_PER_DAY),
                style = MaterialTheme.typography.bodySmall, color = MM.Muted, modifier = Modifier.padding(start = 4.dp),
            )

            snap?.pending?.takeIf { !it.isEmpty }?.let { p ->
                val tomorrow = stringResource(R.string.settings_tomorrow)
                Text(
                    stringResource(R.string.settings_pending_from, p.day?.let { d -> java.time.LocalDate.parse(d).let { if (it == java.time.LocalDate.now().plusDays(1)) tomorrow else it.toString() } }.orEmpty(), pendingSummary(ctx, p)),
                    style = MaterialTheme.typography.bodySmall, color = MM.Yellow, modifier = Modifier.padding(start = 4.dp),
                )
            }

            Section(stringResource(R.string.settings_section_appearance))
            NavRow(stringResource(R.string.settings_appearance_row_title), stringResource(R.string.settings_appearance_row_sub), onAppearance)

            Section(stringResource(R.string.settings_section_data))
            NavRow(stringResource(R.string.settings_content_title), stringResource(R.string.settings_content_sub), onContent)
            NavRow(stringResource(R.string.settings_backup_title), stringResource(R.string.settings_backup_sub), onBackup)
            Spacer(Modifier.height(24.dp))
        }
    }
}

/**
 * Everything Moment mal needs from Android, each with its live status (re-checked on resume)
 * and a button to the right system page. Used by Settings and by the onboarding.
 */
@SuppressLint("BatteryLife")
@Composable
fun SetupSteps(showAdmin: Boolean) {
    val ctx = LocalContext.current
    val a11y = onResumeValue { BlockerService.isEnabled(ctx) }
    val notif = onResumeValue {
        Build.VERSION.SDK_INT < 33 ||
            ContextCompat.checkSelfPermission(ctx, Manifest.permission.POST_NOTIFICATIONS) == PackageManager.PERMISSION_GRANTED
    }
    var notifAsked by remember { mutableStateOf(false) }
    val battery = onResumeValue { ctx.getSystemService(PowerManager::class.java).isIgnoringBatteryOptimizations(ctx.packageName) }
    val notifLauncher = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { notifAsked = true }
    val admin = onResumeValue { Strict.isAdminActive(ctx) }
    val scope = rememberCoroutineScope()
    StepGroup(stringResource(R.string.settings_steps_required))
    Step(
        n = 1, done = a11y, title = stringResource(R.string.settings_step1_title),
        text = stringResource(R.string.settings_step1_text),
        action = stringResource(R.string.settings_step1_action),
    ) {
        scope.launch {
            Strict.allowSettingsBriefly(ctx)
            ctx.startActivity(Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:${ctx.packageName}")))
        }
    }
    Step(
        n = 2, done = a11y, title = stringResource(R.string.settings_step2_title),
        text = stringResource(R.string.settings_step2_text),
        action = stringResource(R.string.settings_step2_action),
    ) { scope.launch { Strict.allowSettingsBriefly(ctx); ctx.startActivity(Intent(Settings.ACTION_ACCESSIBILITY_SETTINGS)) } }
    StepGroup(stringResource(R.string.settings_steps_optional))
    Step(
        n = 3, done = notif, optional = true, title = stringResource(R.string.settings_step3_title),
        text = stringResource(R.string.settings_step3_text),
        action = if (notifAsked && !notif) stringResource(R.string.settings_step3_action_settings) else stringResource(R.string.settings_allow),
    ) {
        if (Build.VERSION.SDK_INT >= 33 && !notifAsked) notifLauncher.launch(Manifest.permission.POST_NOTIFICATIONS)
        else scope.launch {
            Strict.allowSettingsBriefly(ctx)
            ctx.startActivity(Intent(Settings.ACTION_APP_NOTIFICATION_SETTINGS).putExtra(Settings.EXTRA_APP_PACKAGE, ctx.packageName))
        }
    }
    Step(
        n = 4, done = battery, optional = true, title = stringResource(R.string.settings_step4_title),
        text = stringResource(R.string.settings_step4_text),
        action = stringResource(R.string.settings_allow),
    ) {
        ctx.startActivity(Intent(Settings.ACTION_REQUEST_IGNORE_BATTERY_OPTIMIZATIONS, Uri.parse("package:${ctx.packageName}")))
    }
    if (showAdmin) Step(
        n = 5, done = admin, optional = true, title = stringResource(R.string.settings_step5_title),
        text = stringResource(R.string.settings_step5_text, StrictRules.CONFIRM_QUESTIONS),
        action = stringResource(R.string.settings_step5_action),
    ) { scope.launch { Strict.allowSettingsBriefly(ctx); ctx.startActivity(Strict.requestAdminIntent(ctx)) } }
}

@Composable
private fun StrictCard(s: app.momentmal.blocker.BlockerSnapshot, onToggle: (Boolean) -> Unit) {
    val offPending = s.pending.strictOff
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(MM.Surface)
            .border(1.dp, MM.Border, RoundedCornerShape(20.dp)).padding(18.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(stringResource(R.string.settings_strict_title), style = MaterialTheme.typography.titleMedium, color = MM.Text)
            Text(
                when {
                    !s.strict -> stringResource(R.string.settings_strict_off)
                    offPending -> stringResource(R.string.settings_strict_off_pending)
                    else -> stringResource(R.string.settings_strict_on, StrictRules.CONFIRM_QUESTIONS)
                },
                style = MaterialTheme.typography.bodySmall, color = MM.Muted,
            )
        }
        Spacer(Modifier.width(12.dp))
        Switch(
            checked = s.strict && !offPending,
            onCheckedChange = onToggle,
            colors = SwitchDefaults.colors(
                checkedThumbColor = MM.Bg, checkedTrackColor = MM.Sage,
                uncheckedThumbColor = MM.Muted, uncheckedTrackColor = MM.SurfaceHigh, uncheckedBorderColor = MM.Border,
            ),
        )
    }
}

private fun pendingSummary(ctx: Context, p: app.momentmal.blocker.PendingChanges): String = buildList {
    p.unblock.forEach { add(ctx.getString(R.string.settings_pending_free, labelFor(ctx, it))) }
    p.undomain.forEach { add(ctx.getString(R.string.settings_pending_free, it)) }
    p.appLimitMin?.let { add(ctx.getString(R.string.settings_min_per_app, it)) }
    p.totalLimitMin?.let { add(ctx.getString(R.string.settings_total_value, LimitRules.formatDuration(it * 60_000L))) }
    if (p.strictOff) add(ctx.getString(R.string.settings_pending_strict_off))
}.joinToString(" · ")

/** "15 Min." chip: free time after the quiz for this app/site. */
@Composable
fun FreeTimeChip(minutes: Int, onClick: () -> Unit) {
    Text(
        stringResource(R.string.settings_min, minutes),
        style = MaterialTheme.typography.labelMedium, color = MM.Sage,
        modifier = Modifier
            .padding(end = 8.dp)
            .clip(CircleShape)
            .background(MM.Sage.copy(alpha = 0.12f))
            .clickable(onClick = onClick)
            .padding(horizontal = 10.dp, vertical = 6.dp),
    )
}

/** Free time after the quiz for one app/site: "nur heute" or "immer", no questions. */
@Composable
fun FreeTimeDialog(key: String, label: String, current: Int, onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    TimeSettingDialog(
        title = label, subtitle = stringResource(R.string.settings_free_time_subtitle, FreeTime.MIN, FreeTime.MAX),
        name = app.momentmal.blocker.TimeSettings.freeTime(key), current = current, step = FreeTime.STEP,
        format = { ctx.getString(R.string.settings_min, it) }, onDismiss = onDismiss,
    )
}

private fun isInstalled(ctx: Context, pkg: String) =
    runCatching { ctx.packageManager.getApplicationInfo(pkg, 0); true }.getOrDefault(false)

@Composable
private fun Section(text: String) {
    Text(text, style = MaterialTheme.typography.labelSmall, color = MM.Muted, modifier = Modifier.padding(top = 12.dp, start = 4.dp))
}

@Composable
internal fun StepGroup(text: String) {
    Text(text, style = MaterialTheme.typography.labelSmall, color = MM.Muted, modifier = Modifier.padding(top = 8.dp, start = 4.dp))
}

@Composable
internal fun Step(n: Int, done: Boolean, title: String, text: String, action: String, optional: Boolean = false, onAction: () -> Unit) {
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(MM.Surface)
            .border(1.dp, if (done) MM.Sage.copy(alpha = 0.35f) else MM.Border, RoundedCornerShape(20.dp))
            .padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier.size(26.dp).clip(CircleShape).background(if (done) MM.Sage.copy(alpha = 0.2f) else MM.SurfaceHigh),
                contentAlignment = Alignment.Center,
            ) {
                if (done) Icon(Icons.Rounded.Check, null, tint = MM.Sage, modifier = Modifier.size(16.dp))
                else Text("$n", style = MaterialTheme.typography.labelLarge, color = MM.Muted)
            }
            Spacer(Modifier.width(12.dp))
            Text(title, style = MaterialTheme.typography.titleMedium, color = if (done) MM.Muted else MM.Text, modifier = Modifier.weight(1f, fill = false))
            if (optional && !done) Text(
                stringResource(R.string.settings_optional), style = MaterialTheme.typography.labelSmall, color = MM.Muted,
                modifier = Modifier.padding(start = 8.dp).clip(CircleShape).background(MM.SurfaceHigh).padding(horizontal = 8.dp, vertical = 3.dp),
            )
        }
        if (!done) {
            Text(text, style = MaterialTheme.typography.bodyMedium, color = MM.Muted)
            Text(
                action, style = MaterialTheme.typography.labelLarge, color = MM.Sage,
                modifier = Modifier.clip(RoundedCornerShape(10.dp)).clickable(onClick = onAction).padding(vertical = 8.dp, horizontal = 4.dp),
            )
        }
    }
}

@Composable
private fun NavRow(title: String, sub: String, onClick: () -> Unit) {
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
        Column(Modifier.weight(1f)) {
            Text(title, style = MaterialTheme.typography.titleMedium, color = MM.Text)
            Text(sub, style = MaterialTheme.typography.bodySmall, color = MM.Muted)
        }
        Icon(Icons.AutoMirrored.Rounded.KeyboardArrowRight, null, tint = MM.Muted)
    }
}

// ------------------------------------------------------------------ blocked apps

internal data class AppEntry(val pkg: String, val label: String)

/**
 * Icons are decoded per row, off the main thread, and kept for the screen's lifetime:
 * turning every launcher icon into a bitmap up front was what kept the list blank for seconds.
 */
internal class IconCache(private val pm: android.content.pm.PackageManager) {
    private val map = java.util.concurrent.ConcurrentHashMap<String, ImageBitmap>()
    fun cached(pkg: String) = map[pkg]
    suspend fun load(pkg: String): ImageBitmap? = map[pkg] ?: withContext(Dispatchers.IO) {
        runCatching { pm.getApplicationIcon(pkg).toBitmap(96, 96).asImageBitmap() }.getOrNull()?.also { map[pkg] = it }
    }
}

@Composable
fun AppsScreen(onBack: () -> Unit) {
    val ctx = LocalContext.current
    val prefs = ctx.container.blockerPrefs
    val snap by prefs.snapshot.collectAsState(initial = null)
    var apps by remember { mutableStateOf<List<AppEntry>?>(null) }
    val icons = remember { IconCache(ctx.packageManager) }
    val scope = rememberCoroutineScope()
    var editing by remember { mutableStateOf<Pair<String, String>?>(null) } // key, label
    editing?.let { (key, label) ->
        snap?.let { FreeTimeDialog(key, label, it.freeMinutesFor(key), onDismiss = { editing = null }) }
    }

    LaunchedEffect(Unit) { apps = loadLaunchableApps(ctx) }

    ScreenScaffold(stringResource(R.string.settings_apps_title), onBack) {
        val blocked = snap?.blocked.orEmpty()
        // blocked first, then alphabetical; order frozen at load so rows don't jump while toggling
        val sorted = remember(apps, snap != null) {
            if (snap == null) null else apps?.sortedWith(compareBy({ it.pkg !in blocked }, { it.label.lowercase() }))
        }
        LazyColumn(Modifier.fillMaxSize(), contentPadding = androidx.compose.foundation.layout.PaddingValues(horizontal = 20.dp, vertical = 8.dp)) {
            item {
                Text(
                    stringResource(R.string.settings_apps_intro),
                    style = MaterialTheme.typography.bodyMedium, color = MM.Muted, modifier = Modifier.padding(bottom = 12.dp),
                )
                WebsitesSection(onEditFreeTime = { key, label -> editing = key to label })
            }
            if (sorted == null) {
                item { AppsLoadingNote() }
                items(SKELETON_ROWS) { AppRowSkeleton() }
                return@LazyColumn
            }
            items(sorted, key = { it.pkg }) { app ->
                val pendingFree = app.pkg in snap?.pending?.unblock.orEmpty()
                val on = app.pkg in blocked && !pendingFree
                val toggle: (Boolean) -> Unit = { want ->
                    scope.launch {
                        if (!want && snap?.strict == true) Strict.requestRelax(ctx, StagedChange.Unblock(app.pkg))
                        else prefs.setBlocked(app.pkg, want)
                    }
                }
                AppToggleRow(app, icons, on, toggle, note = if (pendingFree) stringResource(R.string.settings_free_from_tomorrow) else null) {
                    if (on) snap?.let { FreeTimeChip(it.freeMinutesFor(app.pkg)) { editing = app.pkg to app.label } }
                }
            }
        }
    }
}

/** Launchable apps except Moment mal itself (unsorted); runs on the IO dispatcher (slow with many apps). */
internal suspend fun loadLaunchableApps(ctx: Context): List<AppEntry> = withContext(Dispatchers.IO) {
    val pm = ctx.packageManager
    pm.queryIntentActivities(Intent(Intent.ACTION_MAIN).addCategory(Intent.CATEGORY_LAUNCHER), 0)
        .map { it.activityInfo.applicationInfo }
        .distinctBy { it.packageName }
        .filter { it.packageName != ctx.packageName }
        .map { AppEntry(it.packageName, pm.getApplicationLabel(it).toString()) }
}

/** One app with its icon (loaded lazily via [icons]), an optional [note] and [trailing] content before the switch. */
@Composable
internal fun AppToggleRow(
    app: AppEntry, icons: IconCache, on: Boolean, onToggle: (Boolean) -> Unit,
    note: String? = null, trailing: @Composable () -> Unit = {},
) {
    Row(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .clickable { onToggle(!on) }
            .padding(vertical = 10.dp, horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        val icon by produceState(icons.cached(app.pkg), app.pkg) { value = icons.load(app.pkg) }
        Box(Modifier.size(36.dp).clip(RoundedCornerShape(9.dp)).background(if (icon == null) MM.SurfaceHigh else Color.Transparent)) {
            icon?.let { Image(it, null, Modifier.fillMaxSize()) }
        }
        Spacer(Modifier.width(14.dp))
        Column(Modifier.weight(1f)) {
            Text(app.label, style = MaterialTheme.typography.bodyLarge, color = MM.Text)
            if (note != null) Text(note, style = MaterialTheme.typography.bodySmall, color = MM.Yellow)
        }
        trailing()
        Switch(
            checked = on,
            onCheckedChange = onToggle,
            colors = SwitchDefaults.colors(
                checkedThumbColor = MM.Bg, checkedTrackColor = MM.Sage,
                uncheckedThumbColor = MM.Muted, uncheckedTrackColor = MM.SurfaceHigh, uncheckedBorderColor = MM.Border,
            ),
        )
    }
}

internal const val SKELETON_ROWS = 8

/** Says why the list takes a moment, so the empty space doesn't look broken. */
@Composable
internal fun AppsLoadingNote() {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(bottom = 8.dp)
            .clip(RoundedCornerShape(14.dp))
            .background(MM.Surface)
            .border(1.dp, MM.Border, RoundedCornerShape(14.dp))
            .padding(14.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        CircularProgressIndicator(Modifier.size(18.dp), color = MM.Sage, strokeWidth = 2.dp)
        Spacer(Modifier.width(12.dp))
        Column(Modifier.weight(1f)) {
            Text(stringResource(R.string.settings_apps_loading_title), style = MaterialTheme.typography.bodyMedium, color = MM.Text)
            Text(stringResource(R.string.settings_apps_loading_why), style = MaterialTheme.typography.bodySmall, color = MM.Muted)
        }
    }
}

/** Placeholder with the same shape as an app row (icon, name, switch), gently pulsing. */
@Composable
internal fun AppRowSkeleton() {
    val pulse by rememberInfiniteTransition(label = "skeleton").animateFloat(
        initialValue = 0.35f, targetValue = 0.8f,
        animationSpec = infiniteRepeatable(tween(900), RepeatMode.Reverse), label = "skeletonAlpha",
    )
    val shade = MM.SurfaceHigh.copy(alpha = pulse)
    Row(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 10.dp, horizontal = 4.dp)
            .clearAndSetSemantics { },
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(Modifier.size(36.dp).clip(RoundedCornerShape(9.dp)).background(shade))
        Spacer(Modifier.width(14.dp))
        Box(Modifier.weight(1f)) { Box(Modifier.fillMaxWidth(0.55f).height(14.dp).clip(CircleShape).background(shade)) }
        Box(Modifier.size(width = 52.dp, height = 32.dp).clip(CircleShape).background(shade))
    }
}
