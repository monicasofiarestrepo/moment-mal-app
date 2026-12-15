package app.momentmal.ui.study

import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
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
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.CustomAccessibilityAction
import androidx.compose.ui.semantics.customActions
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import app.momentmal.R
import app.momentmal.content.BiCard
import app.momentmal.content.CardDef
import app.momentmal.content.DeCard
import app.momentmal.content.LgCard
import app.momentmal.content.UserCard
import app.momentmal.session.ItemKind
import app.momentmal.srs.Mastery
import app.momentmal.ui.start.masteryLabel
import app.momentmal.ui.theme.MM
import java.text.DateFormat
import java.util.Date
import kotlin.math.roundToInt

/**
 * Long-press anywhere on the card opens a small menu in its top-right corner:
 * "Silenciar" (never show again) and "Info" (the card's properties).
 * Screen readers get the same two actions as custom accessibility actions.
 */
@Composable
fun CardWithMenu(onMute: () -> Unit, onInfo: () -> Unit, onTap: (() -> Unit)? = null, content: @Composable () -> Unit) {
    var open by remember { mutableStateOf(false) }
    val haptics = LocalHapticFeedback.current
    val muteLabel = stringResource(R.string.cardmenu_mute)
    val infoLabel = stringResource(R.string.cardmenu_info)
    Box(Modifier.fillMaxSize()) {
        Box(
            Modifier
                .fillMaxSize()
                .pointerInput(onTap) {
                    detectTapGestures(
                        onTap = onTap?.let { tap -> { _ -> tap() } },
                        onLongPress = {
                            haptics.performHapticFeedback(HapticFeedbackType.LongPress)
                            open = true
                        },
                    )
                }
                .semantics {
                    customActions = listOf(
                        CustomAccessibilityAction(muteLabel) { onMute(); true },
                        CustomAccessibilityAction(infoLabel) { onInfo(); true },
                    )
                },
        ) { content() }
        Box(Modifier.align(Alignment.TopEnd).padding(top = 24.dp, end = 12.dp)) {
            DropdownMenu(expanded = open, onDismissRequest = { open = false }) {
                DropdownMenuItem(
                    text = { Column { Text(muteLabel); Text(stringResource(R.string.cardmenu_mute_sub), style = MaterialTheme.typography.bodySmall, color = MM.Muted) } },
                    leadingIcon = { Icon(Icons.Rounded.VisibilityOff, null) },
                    onClick = { open = false; onMute() },
                )
                DropdownMenuItem(
                    text = { Text(infoLabel) },
                    leadingIcon = { Icon(Icons.Outlined.Info, null) },
                    onClick = { open = false; onInfo() },
                )
            }
        }
    }
}

@Composable
fun CardInfoDialog(info: CardInfo, onDismiss: () -> Unit) {
    val st = info.state
    val fmt = remember { DateFormat.getDateTimeInstance(DateFormat.MEDIUM, DateFormat.SHORT) }
    fun date(ms: Long?) = ms?.let { fmt.format(Date(it)) }
    val never = stringResource(R.string.cardinfo_never)
    val dash = "—"
    AlertDialog(
        onDismissRequest = onDismiss,
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cardinfo_close)) } },
        title = { Text(stringResource(R.string.cardinfo_title)) },
        text = {
            Column(Modifier.verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                InfoRow(stringResource(R.string.cardinfo_topic), info.deckName)
                InfoRow(stringResource(R.string.cardinfo_type), typeOf(info.card))
                InfoRow(
                    stringResource(R.string.cardinfo_shown_as),
                    stringResource(if (info.shownAs == ItemKind.MCQ) R.string.cardinfo_as_quiz else R.string.cardinfo_as_card),
                )
                if (info.card.tags.isNotEmpty()) InfoRow(stringResource(R.string.cardinfo_tags), info.card.tags.joinToString(", "))
                info.card.stufe?.let { InfoRow(stringResource(R.string.cardinfo_difficulty), stringResource(R.string.cardinfo_difficulty_value, it)) }
                InfoRow(stringResource(R.string.cardinfo_level), masteryLabel(Mastery.of(st?.toSrs())))
                InfoRow(stringResource(R.string.cardinfo_reviews), (st?.reps ?: 0).toString())
                InfoRow(stringResource(R.string.cardinfo_lapses), (st?.lapses ?: 0).toString())
                InfoRow(stringResource(R.string.cardinfo_correct_quiz), retireText(info.correct.quiz, info.retire.quizAfter))
                InfoRow(stringResource(R.string.cardinfo_correct_card), retireText(info.correct.card, info.retire.cardAfter))
                InfoRow(
                    stringResource(R.string.cardinfo_stability),
                    st?.takeIf { it.reps > 0 }?.let { stringResource(R.string.cardinfo_days, it.stability.roundToInt()) } ?: dash,
                )
                InfoRow(stringResource(R.string.cardinfo_next), st?.takeIf { it.reps > 0 }?.let { date(it.due) } ?: dash)
                InfoRow(stringResource(R.string.cardinfo_last), date(st?.lastReview) ?: never)
                InfoRow(stringResource(R.string.cardinfo_first), st?.let { date(it.firstSeen) } ?: never)
                InfoRow(stringResource(R.string.cardinfo_id), info.card.id)
            }
        },
    )
}

@Composable
private fun retireText(n: Int, after: Int) =
    if (after == 0) n.toString() else stringResource(R.string.cardinfo_of_retire, n, after)

@Composable
private fun typeOf(card: CardDef): String = when (card) {
    is DeCard -> "${card.note::class.simpleName.orEmpty()} · ${card.direction}"
    is BiCard -> card.note.type
    is LgCard -> "${card.note::class.simpleName.orEmpty()} · ${card.direction}"
    is UserCard -> stringResource(R.string.cardinfo_type_own)
    else -> dash()
}

private fun dash() = "—"

@Composable
private fun InfoRow(label: String, value: String) {
    Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(label, style = MaterialTheme.typography.bodyMedium, color = MM.Muted, modifier = Modifier.weight(1f))
        Text(value, style = MaterialTheme.typography.bodyMedium, color = MM.Text, textAlign = TextAlign.End, modifier = Modifier.weight(1.3f))
    }
}
