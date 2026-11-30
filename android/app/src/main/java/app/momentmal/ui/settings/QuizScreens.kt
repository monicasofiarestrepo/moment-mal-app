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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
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
                        Icon(Icons.Rounded.Remove, "weniger", tint = MM.Muted)
                    }
                    Text(
                        format(value), style = MaterialTheme.typography.headlineSmall, color = MM.Sage,
                        modifier = Modifier.weight(1f), textAlign = TextAlign.Center,
                    )
                    IconButton(onClick = { value = TimeSettings.clamp(name, value + step) }) {
                        Icon(Icons.Rounded.Add, "mehr", tint = MM.Muted)
                    }
                }
                Text("Gilt sofort. Nur für heute oder ab jetzt immer?", style = MaterialTheme.typography.bodySmall, color = MM.Muted)
            }
        },
        confirmButton = {
            Row {
                DialogButton("Nur heute", MM.Sage) { save(true) }
                DialogButton("Immer", MM.Sage) { save(false) }
            }
        },
        dismissButton = { DialogButton("Abbrechen", MM.Muted, onDismiss) },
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

    when (editing) {
        TimeSettings.BASE_QUESTIONS -> TimeSettingDialog(
            "Fragen pro Quiz", "Innerhalb deiner Limits. Darüber: doppelt so viele, plus noch einmal so viele je 2 Stunden.",
            TimeSettings.BASE_QUESTIONS, s.baseQuestions, 1, { "$it Fragen" }, onDismiss = { editing = null },
        )
        TimeSettings.MIN_PER_QUESTION -> TimeSettingDialog(
            "Minuten pro Frage", "Jede beantwortete Frage gibt dir so viel freie Zeit.",
            TimeSettings.MIN_PER_QUESTION, s.minutesPerQuestion, 1, { "$it Min." }, onDismiss = { editing = null },
        )
    }

    ScreenScaffold("Quiz", onBack) {
        Column(
            Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            ValueRow(
                "Fragen pro Quiz",
                "Über dem Limit: ${2 * s.baseQuestions}, dann +${s.baseQuestions} je 2 Stunden.",
                "${s.baseQuestions}", today = TimeSettings.BASE_QUESTIONS in s.todayOnly,
            ) { editing = TimeSettings.BASE_QUESTIONS }

            SwitchRow(
                "Minuten pro Frage",
                if (s.perQuestion) "Jede Antwort gibt ${s.minutesPerQuestion} Min. frei – ${s.baseQuestions} Fragen = ${s.baseQuestions * s.minutesPerQuestion} Min. " +
                    "Mit „5 weitere Karten“ verdienst du mehr (max. ${TimeSettings.MAX_EARNED_MIN} Min.)."
                else "Aus: nach dem Quiz gilt die feste freie Zeit je App (Apps & Websites).",
                s.perQuestion,
            ) { on -> scope.launch { prefs.setPerQuestion(on) } }
            if (s.perQuestion) ValueRow(
                "Zeit pro Frage", "Tippen zum Ändern",
                "${s.minutesPerQuestion} Min.", today = TimeSettings.MIN_PER_QUESTION in s.todayOnly,
            ) { editing = TimeSettings.MIN_PER_QUESTION }

            SwitchRow(
                "Alle Apps freigeben",
                if (s.unlockAll) "Ein Quiz gibt alle blockierten Apps und Websites gleichzeitig frei."
                else "Aus: ein Quiz gibt nur die App frei, die du geöffnet hast.",
                s.unlockAll,
            ) { on -> scope.launch { prefs.setUnlockAll(on) } }
            Spacer(Modifier.height(24.dp))
        }
    }
}

@Composable
fun ValueRow(title: String, sub: String, value: String, today: Boolean = false, onClick: () -> Unit) {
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
            Text(title, style = MaterialTheme.typography.titleMedium, color = MM.Text)
            Text(sub, style = MaterialTheme.typography.bodySmall, color = MM.Muted)
            if (today) Text("Nur heute geändert", style = MaterialTheme.typography.bodySmall, color = MM.Yellow)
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
    ScreenScaffold("Darstellung", onBack) {
        Column(
            Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) {
            Label("MODUS")
            Choices(
                listOf(ThemeMode.SYSTEM to "System", ThemeMode.DARK to "Dunkel", ThemeMode.LIGHT to "Hell"),
                UiSettings.mode,
            ) { UiSettings.setMode(ctx, it) }

            Label("FARBE")
            Row(horizontalArrangement = Arrangement.spacedBy(14.dp), modifier = Modifier.padding(vertical = 4.dp)) {
                Accent.entries.forEach { a ->
                    val c = if (UiSettings.isDark) a.dark else a.light
                    val selected = UiSettings.accent == a
                    Box(
                        Modifier
                            .size(44.dp)
                            .clip(CircleShape)
                            .background(c)
                            .border(if (selected) 3.dp else 0.dp, MM.Text, CircleShape)
                            .clickable { UiSettings.setAccent(ctx, a) },
                        contentAlignment = Alignment.Center,
                    ) {
                        if (selected) Icon(Icons.Rounded.Check, accentName(a), tint = MM.Bg, modifier = Modifier.size(20.dp))
                    }
                }
            }
            Text(accentName(UiSettings.accent), style = MaterialTheme.typography.bodySmall, color = MM.Muted)

            if (Build.VERSION.SDK_INT >= 33) {
                Label("SPRACHE")
                var lang by remember { mutableStateOf(AppLanguage.current(ctx)) }
                Choices(
                    listOf(null to "System", "de" to "Deutsch", "es" to "Español", "en" to "English"),
                    lang,
                ) { lang = it; AppLanguage.set(ctx, it) }
                Text(
                    "„System“ folgt der Sprache des Handys. Die Karten selbst bleiben, wie sie sind.",
                    style = MaterialTheme.typography.bodySmall, color = MM.Muted,
                )
            }
            Spacer(Modifier.height(24.dp))
        }
    }
}

private fun accentName(a: Accent) = when (a) {
    Accent.SALBEI -> "Salbei"
    Accent.OZEAN -> "Ozean"
    Accent.LAVENDEL -> "Lavendel"
    Accent.KORALLE -> "Koralle"
    Accent.SAND -> "Sand"
}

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
