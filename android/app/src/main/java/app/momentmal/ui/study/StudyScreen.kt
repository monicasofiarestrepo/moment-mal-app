package app.momentmal.ui.study

import android.app.Application
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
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
import androidx.compose.foundation.layout.systemBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.VolumeUp
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import androidx.lifecycle.viewmodel.initializer
import androidx.lifecycle.viewmodel.viewModelFactory
import app.momentmal.content.Block
import app.momentmal.content.BlockStyle
import app.momentmal.session.ItemKind
import app.momentmal.session.SessionItem
import app.momentmal.session.SessionMode
import app.momentmal.R
import app.momentmal.srs.Fsrs
import androidx.compose.ui.res.stringResource
import app.momentmal.srs.Rating
import app.momentmal.ui.Speaker
import app.momentmal.ui.rememberSpeaker
import app.momentmal.ui.theme.CardText
import app.momentmal.ui.theme.MM

@Composable
fun studyViewModel(mode: SessionMode, origin: String, key: String): StudyViewModel {
    val app = LocalContext.current.applicationContext as Application
    return viewModel(key = key, factory = viewModelFactory { initializer { StudyViewModel(app, mode, origin) } })
}

/**
 * Shared by direct study (launcher) and the blocking challenge.
 * Slots let the challenge add the note button ([topBarStart]), the note field ([header]),
 * the discreet skip button ([footer]) and its own end screen ([finished]).
 */
@Composable
fun StudyScreen(
    vm: StudyViewModel,
    onClose: () -> Unit,
    closable: Boolean = true,
    /** Answers already given in an earlier, abandoned attempt: counter and bar start from there. */
    progressOffset: Int = 0,
    /** compact = true when the top bar is crowded (the 'Previous' button is showing): show icons only. */
    topBarStart: @Composable (compact: Boolean) -> Unit = {},
    header: @Composable () -> Unit = {},
    footer: @Composable () -> Unit = {},
    finished: @Composable (Modifier) -> Unit = { m ->
        Finished(stringResource(R.string.study_all_done), stringResource(R.string.study_nothing_due), m, stringResource(R.string.study_finish), onClose)
    },
) {
    val ui by vm.ui.collectAsStateWithLifecycle()
    val speaker = rememberSpeaker()
    val haptics = LocalHapticFeedback.current
    var info by remember { mutableStateOf<CardInfo?>(null) }
    var muted by remember { mutableStateOf(false) }
    info?.let { CardInfoDialog(it) { info = null } }
    val ctx = LocalContext.current
    val mutedText = stringResource(R.string.cardmenu_muted_toast)
    LaunchedEffect(muted) {
        if (muted) { android.widget.Toast.makeText(ctx, mutedText, android.widget.Toast.LENGTH_LONG).show(); muted = false }
    }

    Column(
        Modifier
            .fillMaxSize()
            .background(MM.Bg)
            .systemBarsPadding()
            .padding(horizontal = 16.dp),
    ) {
        // ---- top bar ----
        Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.fillMaxWidth().height(56.dp)) {
            if (closable) IconButton(onClick = onClose) {
                Icon(Icons.Rounded.Close, stringResource(R.string.study_end), tint = MM.Muted)
            }
            val showBack = !ui.loading && !ui.finished && ui.canGoBack && ui.chosen == null
            topBarStart(showBack)
            Spacer(Modifier.weight(1f))
            // back to the previous card (its answer is taken back)
            if (showBack) {
                Row(
                    Modifier
                        .clip(CircleShape)
                        .clickable { vm.back() }
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Icon(Icons.Rounded.SkipPrevious, null, tint = MM.Muted, modifier = Modifier.size(18.dp))
                    Text(stringResource(R.string.study_previous), style = MaterialTheme.typography.labelMedium, color = MM.Muted)
                }
            }
            // skip this one question: no rating, doesn't count, the card comes again later
            if (!ui.loading && !ui.finished && ui.item != null && ui.chosen == null) {
                Row(
                    Modifier
                        .clip(CircleShape)
                        .clickable { vm.skipQuestion() }
                        .padding(horizontal = 10.dp, vertical = 8.dp),
                    verticalAlignment = Alignment.CenterVertically,
                ) {
                    Text(stringResource(R.string.study_skip_question), style = MaterialTheme.typography.labelMedium, color = MM.Muted)
                    Icon(Icons.Rounded.SkipNext, null, tint = MM.Muted, modifier = Modifier.size(18.dp))
                }
                Spacer(Modifier.width(6.dp))
            }
            Text(
                ui.required?.let { "${minOf(progressOffset + ui.counted + 1, progressOffset + it)} / ${progressOffset + it}" } ?: stringResource(R.string.study_answered, ui.counted),
                style = MaterialTheme.typography.labelLarge, color = MM.Muted,
            )
            Spacer(Modifier.width(16.dp))
        }
        ui.required?.let { req ->
            // progress in the theme gradient
            val frac = ((progressOffset + ui.counted) / (progressOffset + req).toFloat()).coerceIn(0f, 1f)
            Box(Modifier.fillMaxWidth().height(4.dp).clip(CircleShape).background(MM.Border)) {
                Box(Modifier.fillMaxWidth(frac).fillMaxSize().clip(CircleShape).background(MM.gradient))
            }
        }
        header()

        when {
            ui.loading -> Box(Modifier.weight(1f))
            ui.finished -> finished(Modifier.weight(1f))
            else -> ui.item?.let { item ->
                AnimatedContent(
                    targetState = item,
                    // the next card comes up from the deck underneath
                    transitionSpec = { (fadeIn(tween(220)) + scaleIn(tween(260), initialScale = 0.94f)) togetherWith fadeOut(tween(120)) },
                    modifier = Modifier.weight(1f),
                    label = "card",
                ) { current ->
                    val flip = current.kind != ItemKind.MCQ
                    SwipeCard(
                        canReveal = flip && !ui.revealed,
                        canRate = flip,
                        goodLabel = stringResource(R.string.study_good),
                        hardLabel = stringResource(R.string.study_hard),
                        releaseLabel = stringResource(R.string.study_pull_release),
                        onReveal = { haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove); vm.reveal() },
                        onRate = { r -> vm.rate(r) },
                    ) {
                        CardWithMenu(
                            onMute = { vm.muteCurrent(); muted = true },
                            onInfo = { info = vm.infoForCurrent() },
                            onTap = if (flip && !ui.revealed) ({ vm.reveal() }) else null,
                        ) {
                            CardBody(current, ui.revealed, ui.chosen, speaker) { i ->
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove); vm.choose(i)
                            }
                        }
                    }
                }
                Controls(item, ui, vm)
                footer()
            }
        }
    }
}

@Composable
private fun CardBody(item: SessionItem, revealed: Boolean, chosen: Int?, speaker: Speaker, onChoose: (Int) -> Unit) {
    Column(
        Modifier
            .fillMaxSize()
            .padding(top = 16.dp, bottom = 12.dp)
            .clip(RoundedCornerShape(24.dp))
            .background(MM.Surface)
            // the card wears its topic's colour
            .border(2.dp, app.momentmal.ui.theme.TopicColors.color(item.card.deckId).copy(alpha = 0.75f), RoundedCornerShape(24.dp))
            .verticalScroll(rememberScrollState())
            .padding(24.dp),
        verticalArrangement = Arrangement.spacedBy(14.dp),
    ) {
        if (item.isNew || item.isRepeat || item.kind == ItemKind.MCQ) {
            Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                if (item.isNew) Chip(stringResource(R.string.study_chip_new), MM.Sage)
                if (item.isRepeat) Chip(stringResource(R.string.study_chip_again), MM.Red)
                if (item.kind == ItemKind.MCQ) Chip(stringResource(R.string.study_chip_quiz), MM.Blue)
            }
        }
        val q = item.mcq
        if (item.kind == ItemKind.MCQ && q != null) {
            q.prompt.forEach { BlockView(it, speaker) }
            Spacer(Modifier.height(4.dp))
            q.options.forEachIndexed { i, opt -> OptionRow(opt, i, q.correct, chosen, onChoose) }
            AnimatedVisibility(revealed, enter = fadeIn(tween(250))) {
                Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    Divider()
                    q.explanation.forEach { BlockView(it, speaker) }
                }
            }
        } else {
            item.flash.front.forEach { BlockView(it, speaker) }
            AnimatedVisibility(revealed, enter = fadeIn(tween(250))) {
                Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                    Divider()
                    item.flash.back.forEach { BlockView(it, speaker) }
                }
            }
        }
    }
}

@Composable
private fun Divider() = Box(Modifier.fillMaxWidth().height(1.dp).background(MM.Border))

@Composable
private fun Chip(text: String, color: Color) {
    Text(
        text, style = MaterialTheme.typography.labelSmall, color = color,
        modifier = Modifier.clip(CircleShape).background(color.copy(alpha = 0.12f)).padding(horizontal = 10.dp, vertical = 4.dp),
    )
}

@Composable
private fun BlockView(b: Block, speaker: Speaker) {
    val style = when (b.style) {
        BlockStyle.LABEL -> CardText.label
        BlockStyle.BIG -> CardText.big
        BlockStyle.BODY -> CardText.body
        BlockStyle.EXAMPLE_DE -> CardText.exampleDe
        BlockStyle.EXAMPLE_ES, BlockStyle.MUTED -> CardText.muted
        BlockStyle.HINT -> CardText.hint
    }
    val text = if (b.artikel != null && b.text.startsWith(b.artikel + " ")) {
        buildAnnotatedString {
            withStyle(SpanStyle(color = MM.artikel(b.artikel), fontWeight = FontWeight.SemiBold)) { append(b.artikel) }
            append(b.text.removePrefix(b.artikel))
        }
    } else buildAnnotatedString { append(if (b.style == BlockStyle.LABEL) b.text.uppercase() else b.text) }

    Row(verticalAlignment = Alignment.Top) {
        if (b.style == BlockStyle.HINT) {
            Box(Modifier.padding(top = 3.dp, end = 10.dp).width(2.dp).height(18.dp).background(MM.Sage.copy(alpha = 0.6f)))
        }
        Text(text, style = style, modifier = Modifier.weight(1f))
        if (b.speak) {
            IconButton(onClick = { speaker.speak(b.text, b.lang) }, modifier = Modifier.size(36.dp)) {
                Icon(Icons.AutoMirrored.Rounded.VolumeUp, stringResource(R.string.study_read_aloud), tint = MM.Muted, modifier = Modifier.size(20.dp))
            }
        }
    }
}

@Composable
private fun OptionRow(text: String, index: Int, correct: Int, chosen: Int?, onChoose: (Int) -> Unit) {
    val color = when {
        chosen == null -> MM.Border
        index == correct -> MM.Green
        index == chosen -> MM.Red
        else -> MM.Border
    }
    Box(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(if (chosen != null && (index == correct || index == chosen)) color.copy(alpha = 0.12f) else MM.SurfaceHigh)
            .border(1.dp, color, RoundedCornerShape(16.dp))
            .clickable(enabled = chosen == null) { onChoose(index) }
            .padding(horizontal = 18.dp, vertical = 14.dp),
    ) {
        Text(text, style = CardText.body.copy(fontSize = CardText.body.fontSize * 0.92f))
    }
}

@Composable
private fun Controls(item: SessionItem, ui: StudyUi, vm: StudyViewModel) {
    val haptics = LocalHapticFeedback.current
    Box(Modifier.fillMaxWidth().padding(bottom = 16.dp)) {
        when {
            item.kind == ItemKind.MCQ && ui.chosen == null -> {
                Text(stringResource(R.string.study_choose_answer), style = MaterialTheme.typography.bodyMedium, color = MM.Muted, modifier = Modifier.align(Alignment.Center).padding(vertical = 18.dp))
            }
            item.kind == ItemKind.MCQ -> PrimaryButton(stringResource(R.string.study_next)) { vm.next() }
            !ui.revealed -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
                PrimaryButton(stringResource(R.string.study_show_answer)) { vm.reveal() }
                GestureHint(stringResource(R.string.study_reveal_hint))
            }
            else -> Column(horizontalAlignment = Alignment.CenterHorizontally) {
                TrafficLight(item.intervals) { r ->
                    haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove); vm.rate(r)
                }
                GestureHint(stringResource(R.string.study_swipe_hint, stringResource(R.string.study_hard), stringResource(R.string.study_good)))
            }
        }
    }
}

/** One quiet line under the buttons that teaches the card gestures. */
@Composable
private fun GestureHint(text: String) {
    Text(text, style = MaterialTheme.typography.labelSmall, color = MM.Muted, modifier = Modifier.padding(top = 8.dp))
}

@Composable
fun PrimaryButton(text: String, onClick: () -> Unit) {
    Box(
        Modifier
            .fillMaxWidth()
            .height(56.dp)
            .clip(RoundedCornerShape(18.dp))
            .background(MM.gradient(0.16f))
            .border(1.dp, MM.gradient(0.5f), RoundedCornerShape(18.dp))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, style = MaterialTheme.typography.titleMedium.copy(brush = MM.gradient))
    }
}

@Composable
private fun TrafficLight(intervals: Map<Rating, Long>, onRate: (Rating) -> Unit) {
    val buttons = listOf(
        Triple(Rating.AGAIN, stringResource(R.string.study_again), MM.Red),
        Triple(Rating.HARD, stringResource(R.string.study_hard), MM.Yellow),
        Triple(Rating.GOOD, stringResource(R.string.study_good), MM.Green),
        Triple(Rating.EASY, stringResource(R.string.study_easy), MM.Blue),
    )
    Row(horizontalArrangement = Arrangement.spacedBy(8.dp), modifier = Modifier.fillMaxWidth()) {
        for ((r, label, color) in buttons) {
            Column(
                Modifier
                    .weight(1f)
                    .height(64.dp)
                    .clip(RoundedCornerShape(16.dp))
                    .background(color.copy(alpha = 0.13f))
                    .border(1.dp, color.copy(alpha = 0.45f), RoundedCornerShape(16.dp))
                    .clickable { onRate(r) },
                horizontalAlignment = Alignment.CenterHorizontally,
                verticalArrangement = Arrangement.Center,
            ) {
                Text(intervals[r]?.let { delayLabel(it) } ?: "", style = MaterialTheme.typography.labelMedium, color = MM.Muted)
                Text(label, style = MaterialTheme.typography.labelLarge, color = color)
            }
        }
    }
}

@Composable
fun Finished(
    title: String, text: String, modifier: Modifier, button: String, onDone: () -> Unit,
    extra: @Composable () -> Unit = {},
    secondary: @Composable () -> Unit = {},
) {
    Column(
        modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(vertical = 16.dp),
        verticalArrangement = Arrangement.Center, horizontalAlignment = Alignment.CenterHorizontally,
    ) {
        Text(title, style = MaterialTheme.typography.headlineSmall, color = MM.Text)
        Spacer(Modifier.height(8.dp))
        Text(text, style = MaterialTheme.typography.bodyLarge, color = MM.Muted)
        Spacer(Modifier.height(24.dp))
        extra()
        Spacer(Modifier.height(24.dp))
        PrimaryButton(button, onDone)
        Spacer(Modifier.height(10.dp))
        secondary()
    }
}

@Composable
fun SecondaryButton(text: String, onClick: () -> Unit) {
    Box(
        Modifier
            .fillMaxWidth()
            .padding(top = 8.dp)
            .height(52.dp)
            .clip(RoundedCornerShape(18.dp))
            .border(1.dp, MM.Border, RoundedCornerShape(18.dp))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center,
    ) {
        Text(text, style = MaterialTheme.typography.titleMedium, color = MM.Muted)
    }
}

/** Interval above a rating button ("10 min", "3 d", "2 mo" …), localized. */
@Composable
private fun delayLabel(ms: Long): String {
    val min = 60_000L
    return when {
        ms < 60 * min -> stringResource(R.string.study_delay_min, (ms / min).coerceAtLeast(1))
        ms < Fsrs.DAY -> stringResource(R.string.study_delay_h, ms / (60 * min))
        ms < 30 * Fsrs.DAY -> stringResource(R.string.study_delay_d, ms / Fsrs.DAY)
        ms < 365 * Fsrs.DAY -> stringResource(R.string.study_delay_mo, ms / (30 * Fsrs.DAY))
        else -> stringResource(R.string.study_delay_y, "%.1f".format(ms / (365.0 * Fsrs.DAY)))
    }
}
