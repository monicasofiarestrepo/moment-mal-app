package app.momentmal.ui.cards

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.selection.selectable
import androidx.compose.foundation.selection.selectableGroup
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.FilterChip
import androidx.compose.material3.FilterChipDefaults
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.RadioButton
import androidx.compose.material3.RadioButtonDefaults
import androidx.compose.material3.Text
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
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.momentmal.R
import app.momentmal.cards.TopicRules
import app.momentmal.content.UserDeck
import app.momentmal.data.UserTopicEntity
import app.momentmal.srs.Mastery
import app.momentmal.ui.start.MasteryBar
import app.momentmal.ui.theme.CardText
import app.momentmal.ui.theme.MM

/** A topic with what the overview shows about it. */
data class TopicSummary(val topic: UserTopicEntity, val count: Int, val due: Int, val mastery: Map<Mastery, Int>) {
    val label: String get() = UserDeck.displayName(topic.name, topic.emoji)
}

/** Big tappable card of one topic in the "My cards" overview. */
@Composable
internal fun TopicCard(s: TopicSummary, onClick: () -> Unit) {
    val cd = stringResource(R.string.topics_cd_card, s.label, pluralStringResource(R.plurals.topics_n_cards, s.count, s.count))
    val color = app.momentmal.ui.theme.TopicColors.color(app.momentmal.content.UserDeck.deckId(s.topic.id))
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(20.dp))
            .background(androidx.compose.ui.graphics.Brush.horizontalGradient(listOf(color.copy(alpha = 0.10f), MM.Surface, MM.Surface)))
            .border(1.5.dp, color.copy(alpha = 0.55f), RoundedCornerShape(20.dp))
            .clickable(role = Role.Button, onClick = onClick)
            .semantics(mergeDescendants = true) { contentDescription = cd }
            .padding(18.dp),
        verticalArrangement = Arrangement.spacedBy(8.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                s.label, style = MaterialTheme.typography.titleMedium, color = MM.Text, modifier = Modifier.weight(1f),
                maxLines = 2, overflow = TextOverflow.Ellipsis,
            )
            if (s.due > 0) Text(
                pluralStringResource(R.plurals.main_due, s.due, s.due), style = MaterialTheme.typography.labelMedium, color = color,
                modifier = Modifier.clip(androidx.compose.foundation.shape.CircleShape).background(color.copy(alpha = 0.14f)).padding(horizontal = 10.dp, vertical = 5.dp),
            )
        }
        Text(stringResource(R.string.cards_count, s.count), style = MaterialTheme.typography.bodySmall, color = MM.Muted)
        MasteryBar(s.mastery, s.count)
    }
}

/** Create ([topic] = null) or rename/re-emoji a topic. */
@Composable
internal fun TopicNameDialog(topic: UserTopicEntity?, onDismiss: () -> Unit, onConfirm: (name: String, emoji: String?) -> Unit) {
    var name by remember(topic?.id) { mutableStateOf(topic?.name.orEmpty()) }
    var emoji by remember(topic?.id) { mutableStateOf(topic?.emoji.orEmpty()) }
    val ok = TopicRules.cleanName(name).isNotEmpty()
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MM.Surface,
        title = {
            Text(
                stringResource(if (topic == null) R.string.topics_new_title else R.string.topics_edit_title),
                style = MaterialTheme.typography.titleLarge, color = MM.Text,
            )
        },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
                OutlinedTextField(
                    name, { name = it.take(TopicRules.MAX_NAME) }, Modifier.fillMaxWidth(),
                    label = { Text(stringResource(R.string.topics_name)) },
                    placeholder = { Text(stringResource(R.string.topics_name_hint)) },
                    singleLine = true, textStyle = CardText.body, shape = RoundedCornerShape(16.dp), colors = cardFieldColors(),
                    keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
                )
                OutlinedTextField(
                    emoji, { emoji = it.take(16) }, Modifier.fillMaxWidth(),
                    label = { Text(stringResource(R.string.topics_emoji)) },
                    singleLine = true, textStyle = CardText.body, shape = RoundedCornerShape(16.dp), colors = cardFieldColors(),
                )
            }
        },
        confirmButton = {
            LinkText(stringResource(if (topic == null) R.string.topics_create else R.string.topics_save), enabled = ok) {
                onConfirm(name, emoji)
            }
        },
        dismissButton = { LinkText(stringResource(R.string.cards_cancel), color = MM.Muted, onClick = onDismiss) },
    )
}

/**
 * Asks what happens to the topic's cards: move them to another topic (default choice:
 * the default topic, else the first other one) or delete them too.
 */
@Composable
internal fun DeleteTopicDialog(
    topic: TopicSummary,
    others: List<UserTopicEntity>,
    onDismiss: () -> Unit,
    onConfirm: (moveTo: String?) -> Unit,
) {
    val preferred = others.firstOrNull { it.id == UserDeck.DEFAULT_TOPIC } ?: others.firstOrNull()
    var choice by remember(topic.topic.id) { mutableStateOf(preferred?.id) }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MM.Surface,
        title = { Text(stringResource(R.string.topics_delete_title, topic.label), style = MaterialTheme.typography.titleLarge, color = MM.Text) },
        text = {
            Column(Modifier.selectableGroup(), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                if (topic.count == 0) {
                    Text(stringResource(R.string.topics_delete_empty), style = MaterialTheme.typography.bodyMedium, color = MM.Muted)
                } else {
                    Text(stringResource(R.string.topics_delete_text, pluralStringResource(R.plurals.topics_n_cards, topic.count, topic.count)), style = MaterialTheme.typography.bodyMedium, color = MM.Muted)
                    Spacer(Modifier.width(4.dp))
                    for (o in others) ChoiceRow(
                        stringResource(R.string.topics_move_to, UserDeck.displayName(o.name, o.emoji)), choice == o.id,
                    ) { choice = o.id }
                    ChoiceRow(stringResource(R.string.topics_delete_cards), choice == null) { choice = null }
                }
            }
        },
        confirmButton = {
            LinkText(stringResource(R.string.topics_delete), color = MM.Red) { onConfirm(if (topic.count == 0) null else choice) }
        },
        dismissButton = { LinkText(stringResource(R.string.cards_cancel), color = MM.Muted, onClick = onDismiss) },
    )
}

@Composable
private fun ChoiceRow(text: String, selected: Boolean, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 48.dp)
            .clip(RoundedCornerShape(12.dp))
            .selectable(selected = selected, role = Role.RadioButton, onClick = onClick)
            .padding(end = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        RadioButton(selected = selected, onClick = null, colors = RadioButtonDefaults.colors(selectedColor = MM.Sage))
        Spacer(Modifier.width(8.dp))
        Text(text, style = MaterialTheme.typography.bodyMedium, color = MM.Text)
    }
}

/** One chip per topic plus "+ New topic" (when [onNew] is given). Chips have 48dp touch targets. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun TopicChips(
    options: List<Pair<String, String>>,
    selected: String?,
    onSelect: (String) -> Unit,
    onNew: (() -> Unit)? = null,
) {
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        for ((id, label) in options) FilterChip(
            selected = id == selected, onClick = { onSelect(id) },
            label = { Text(label, maxLines = 1, overflow = TextOverflow.Ellipsis) },
            colors = FilterChipDefaults.filterChipColors(
                selectedContainerColor = MM.Sage.copy(alpha = 0.18f), selectedLabelColor = MM.Sage, labelColor = MM.Text,
            ),
        )
        if (onNew != null) FilterChip(
            selected = false, onClick = onNew,
            label = { Text(stringResource(R.string.topics_new_inline)) },
            colors = FilterChipDefaults.filterChipColors(labelColor = MM.Sage),
        )
    }
}
