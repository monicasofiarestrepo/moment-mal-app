package app.momentmal.ui.browse

import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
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
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.produceState
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.momentmal.R
import app.momentmal.container
import app.momentmal.content.BlockStyle
import app.momentmal.content.Lang
import app.momentmal.content.UserCard
import app.momentmal.content.UserDeck
import app.momentmal.data.UserCardEntity
import app.momentmal.ui.cards.CardEditorScreen
import app.momentmal.ui.study.PrimaryButton
import app.momentmal.srs.Mastery
import app.momentmal.ui.cards.cardFieldColors
import app.momentmal.ui.settings.ScreenScaffold
import app.momentmal.ui.start.masteryLabel
import app.momentmal.ui.theme.CardText
import app.momentmal.ui.theme.MM
import app.momentmal.ui.theme.TopicColorDialog
import app.momentmal.ui.theme.TopicColors
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** One entry of a topic: a note (a word, an expression, a reading…) shown as its first card. */
data class BrowseEntry(
    val id: String,
    val front: String,
    val back: String,
    /** Everything on the back (examples, notes…), shown when the entry is opened. */
    val details: List<String>,
    val tags: List<String>,
    val mastery: Mastery,
    /** Id of the user's own card (added to this topic in the app), null for content from GitHub. */
    val ownId: String? = null,
) {
    private val haystack = (listOf(front, back) + details + tags).joinToString("\n")
    fun matches(q: String) = haystack.contains(q, ignoreCase = true)
}

data class BrowseData(val name: String, val cards: Int, val due: Int, val entries: List<BrowseEntry>)

/**
 * Read-only view of a content topic (the decks that come from GitHub), like a topic in "My cards":
 * study button, search, filter by level, and every entry; tap one to see its whole answer.
 */
@Composable
fun DeckBrowseScreen(deckId: String, onBack: () -> Unit, onStudy: () -> Unit) {
    val ctx = LocalContext.current
    var version by remember { mutableIntStateOf(0) }
    val data by produceState<BrowseData?>(null, deckId, version) {
        value = withContext(Dispatchers.IO) { load(ctx, deckId) }
    }
    // "" = new card, an id = edit that own card
    var editing by rememberSaveable { mutableStateOf<String?>(null) }
    editing?.let { id ->
        val card by produceState<UserCardEntity?>(null, id) { value = if (id.isEmpty()) null else ctx.container.userCards.get(id) }
        if (id.isNotEmpty() && card == null) return
        CardEditorScreen(card, initialTopic = UserDeck.contentTopic(deckId)) { _ -> editing = null; version++ }
        return
    }
    var query by rememberSaveable { mutableStateOf("") }
    var level by rememberSaveable { mutableStateOf<Mastery?>(null) }
    var picking by remember { mutableStateOf(false) }
    val color = TopicColors.color(deckId)

    ScreenScaffold(stringResource(R.string.main_topics_title), onBack) {
        val d = data ?: return@ScreenScaffold
        if (picking) TopicColorDialog(deckId, d.name) { picking = false }
        val q = query.trim()
        val shown = d.entries.filter { (level == null || it.mastery == level) && (q.isEmpty() || it.matches(q)) }
        LazyColumn(
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        d.name, style = MaterialTheme.typography.headlineSmall, color = MM.Text,
                        modifier = Modifier.weight(1f).semantics { heading() },
                    )
                    val colorLabel = stringResource(R.string.topic_color)
                    IconButton(onClick = { picking = true }, modifier = Modifier.semantics { contentDescription = colorLabel }) {
                        Box(Modifier.size(22.dp).clip(CircleShape).background(color))
                    }
                }
            }
            item {
                Text(
                    stringResource(R.string.topics_cards_due, pluralStringResource(R.plurals.topics_n_cards, d.cards, d.cards), d.due),
                    style = MaterialTheme.typography.bodySmall, color = MM.Muted,
                )
            }
            if (d.cards > 0) item { StudyButton(color, onStudy) }
            item { PrimaryButton("+  " + stringResource(R.string.cards_add)) { editing = "" } }
            item {
                OutlinedTextField(
                    query, { query = it }, Modifier.fillMaxWidth(),
                    placeholder = { Text(stringResource(R.string.cards_search)) },
                    leadingIcon = { Icon(Icons.Rounded.Search, null, tint = MM.Muted) },
                    singleLine = true, textStyle = CardText.body, shape = RoundedCornerShape(16.dp), colors = cardFieldColors(),
                )
            }
            item { LevelChips(d.entries, level, color) { level = it } }
            item {
                Text(
                    if (shown.size == d.entries.size) pluralStringResource(R.plurals.browse_n_entries, shown.size, shown.size)
                    else stringResource(R.string.browse_n_of, shown.size, d.entries.size),
                    style = MaterialTheme.typography.labelLarge, color = MM.Muted, modifier = Modifier.padding(start = 4.dp),
                )
            }
            if (shown.isEmpty()) item {
                Text(stringResource(R.string.cards_no_match), style = MaterialTheme.typography.bodyMedium, color = MM.Muted, modifier = Modifier.padding(4.dp))
            }
            items(shown, key = { it.id }) { e -> EntryRow(e, color) { editing = e.ownId } }
            item { Spacer(Modifier.height(24.dp)) }
        }
    }
}

private suspend fun load(ctx: android.content.Context, deckId: String): BrowseData {
    val c = ctx.container
    val (catalog, presenter) = c.content()
    val states = c.db.cardStates().all().associateBy { it.cardId }
    val now = System.currentTimeMillis()
    val cards = catalog.byDeck[deckId].orEmpty()
    // own cards first: the ones the user just added are easy to find
    val entries = cards.sortedBy { if (it is UserCard) 0 else 1 }.groupBy { it.noteId }.map { (noteId, group) ->
        val first = group.first()
        val f = runCatching { presenter.flashcard(first, Lang.ES) }.getOrNull()
        val front = f?.front.orEmpty().filter { it.style != BlockStyle.LABEL }.joinToString("\n") { it.text }
        val back = f?.back.orEmpty()
        val main = back.firstOrNull { it.style == BlockStyle.BIG || it.style == BlockStyle.BODY } ?: back.firstOrNull()
        BrowseEntry(
            id = noteId,
            front = front.ifBlank { noteId },
            back = main?.text.orEmpty(),
            // the rest of the back, minus lines that only repeat the front or the answer
            details = back.filter { it !== main }.map { it.text.trim() }
                .filter { it.isNotBlank() && it != front.trim() && it != main?.text?.trim() && !front.lines().contains(it) },
            tags = first.tags,
            // the most advanced of the note's cards
            mastery = group.maxOf { Mastery.of(states[it.id]?.toSrs()) },
            ownId = (first as? UserCard)?.noteId,
        )
    }
    val due = cards.count { states[it.id]?.let { s -> s.reps > 0 && s.due <= now } == true }
    val name = catalog.decks.firstOrNull { it.id == deckId }?.name ?: deckId
    return BrowseData(name, cards.size, due, entries)
}

@Composable
private fun StudyButton(color: Color, onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .clip(RoundedCornerShape(18.dp))
            .background(color)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 18.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Rounded.PlayArrow, null, tint = MM.Bg, modifier = Modifier.size(24.dp))
        Spacer(Modifier.width(12.dp))
        Text(stringResource(R.string.topics_study), style = MaterialTheme.typography.titleMedium, color = MM.Bg)
    }
}

/** "All" + one chip per level that has entries, each with its count; the level's own colour as a dot. */
@Composable
private fun LevelChips(entries: List<BrowseEntry>, selected: Mastery?, color: Color, onSelect: (Mastery?) -> Unit) {
    val counts = entries.groupingBy { it.mastery }.eachCount()
    Row(Modifier.horizontalScroll(rememberScrollState()), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Chip(stringResource(R.string.browse_all), entries.size, null, selected == null, color) { onSelect(null) }
        for (m in Mastery.entries) {
            val n = counts[m] ?: continue
            Chip(masteryLabel(m), n, MM.mastery(m), selected == m, color) { onSelect(if (selected == m) null else m) }
        }
    }
}

@Composable
private fun Chip(label: String, n: Int, dot: Color?, on: Boolean, color: Color, onClick: () -> Unit) {
    Row(
        Modifier
            .clip(CircleShape)
            .background(if (on) color.copy(alpha = 0.18f) else MM.Surface)
            .border(1.dp, if (on) color else MM.Border, CircleShape)
            .clickable(role = Role.Tab, onClick = onClick)
            .semantics { selected = on }
            .padding(horizontal = 12.dp, vertical = 8.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        dot?.let { Box(Modifier.size(8.dp).clip(CircleShape).background(it)); Spacer(Modifier.width(6.dp)) }
        Text("$label  $n", style = MaterialTheme.typography.labelLarge, color = if (on) MM.Text else MM.Muted)
    }
}

/** One entry: front, answer and tags; tap to open the whole back (examples, notes). Level as dot + word. */
@Composable
private fun EntryRow(e: BrowseEntry, color: Color, onEdit: () -> Unit) {
    var open by rememberSaveable(e.id) { mutableStateOf(false) }
    val own = e.ownId != null
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(18.dp))
            .background(MM.Surface)
            .border(1.dp, if (open) color.copy(alpha = 0.6f) else MM.Border, RoundedCornerShape(18.dp))
            .clickable { if (own) onEdit() else open = !open }
            .animateContentSize()
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Row(verticalAlignment = Alignment.Top) {
            Text(
                e.front, style = MaterialTheme.typography.titleMedium, color = MM.Text, modifier = Modifier.weight(1f),
                maxLines = if (open) Int.MAX_VALUE else 2, overflow = TextOverflow.Ellipsis,
            )
            Spacer(Modifier.width(10.dp))
            if (own) Text(
                stringResource(R.string.browse_own), style = MaterialTheme.typography.labelSmall, color = color,
                modifier = Modifier.padding(top = 2.dp, end = 8.dp).clip(CircleShape).background(color.copy(alpha = 0.14f)).padding(horizontal = 8.dp, vertical = 3.dp),
            )
            Row(verticalAlignment = Alignment.CenterVertically, modifier = Modifier.padding(top = 4.dp)) {
                Box(Modifier.size(8.dp).clip(CircleShape).background(MM.mastery(e.mastery)))
                Spacer(Modifier.width(4.dp))
                Text(masteryLabel(e.mastery), style = MaterialTheme.typography.labelSmall, color = MM.Muted)
            }
        }
        if (e.back.isNotBlank()) Text(
            e.back, style = MaterialTheme.typography.bodyMedium, color = MM.Muted,
            maxLines = if (open) Int.MAX_VALUE else 2, overflow = TextOverflow.Ellipsis,
        )
        if (open) e.details.forEach { Text(it, style = MaterialTheme.typography.bodySmall, color = MM.Muted) }
        if (e.tags.isNotEmpty()) Text(
            e.tags.joinToString(" · ") { "#$it" }, style = MaterialTheme.typography.bodySmall, color = color,
            maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
    }
}
