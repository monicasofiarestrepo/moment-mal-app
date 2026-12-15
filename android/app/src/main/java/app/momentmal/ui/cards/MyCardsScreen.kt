package app.momentmal.ui.cards

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.momentmal.R
import app.momentmal.cards.CardFiles
import app.momentmal.cards.ImportPreview
import app.momentmal.container
import app.momentmal.data.UserCardEntity
import app.momentmal.data.UserTopicEntity
import app.momentmal.cards.TopicRules
import app.momentmal.content.UserDeck
import app.momentmal.srs.Mastery
import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material3.IconButton
import androidx.compose.ui.Alignment
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.semantics
import app.momentmal.ui.study.SecondaryButton
import app.momentmal.ui.settings.ScreenScaffold
import app.momentmal.ui.study.PrimaryButton
import app.momentmal.ui.theme.CardText
import app.momentmal.ui.theme.MM
import kotlinx.coroutines.launch

private const val NEW = "\u0000new"

/**
 * "My cards": an overview of the user's topics (each its own deck) → a topic's cards with
 * search → the editor. Also .zip export/import, Anki import and GitHub sync.
 * Self-contained (topic view and editor are shown in place), so it needs a single navigation route.
 * [onStudy] starts a session for a deck id (a topic's deck).
 */
@Composable
fun MyCardsScreen(onBack: () -> Unit, onStudy: (deckId: String) -> Unit = {}) {
    val ctx = LocalContext.current
    val c = ctx.container
    val repo = c.userCards
    val files = remember { CardFiles(ctx.applicationContext, repo) }
    val cards by remember { repo.observeActive() }.collectAsState(initial = null)
    val topicsOrNull by remember { repo.observeTopics() }.collectAsState(initial = null)
    val states by remember { c.db.cardStates().observeAll() }.collectAsState(initial = emptyList())
    val syncState by c.sync.state.collectAsState(initial = null)
    val scope = rememberCoroutineScope()

    var openTopic by rememberSaveable { mutableStateOf<String?>(null) }
    var editing by rememberSaveable { mutableStateOf<String?>(null) }
    var query by rememberSaveable { mutableStateOf("") }
    var listStatus by remember { mutableStateOf<String?>(null) }
    var fileStatus by remember { mutableStateOf<String?>(null) }
    var ankiStatus by remember { mutableStateOf<String?>(null) }
    var ankiPreview by remember { mutableStateOf<ImportPreview?>(null) }
    var ankiTarget by remember { mutableStateOf<String?>(null) }
    var syncStatus by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var topicDialog by remember { mutableStateOf<TopicDialog?>(null) }

    fun act(setStatus: (String?) -> Unit, block: suspend () -> String) {
        if (busy) return
        scope.launch {
            busy = true
            setStatus(ctx.getString(R.string.cards_busy))
            setStatus(runCatching { block() }.getOrElse { e -> ctx.getString(R.string.cards_file_invalid, e.message ?: e.javaClass.simpleName) })
            busy = false
        }
    }

    val exporter = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("application/zip")) { uri: Uri? ->
        uri?.let { act({ fileStatus = it }) { files.exportTo(uri) } }
    }
    val zipImporter = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        uri?.let { act({ fileStatus = it }) { files.importZip(uri) } }
    }
    val ankiPicker = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri: Uri? ->
        if (uri != null && !busy) scope.launch {
            busy = true
            ankiPreview = null
            ankiStatus = ctx.getString(R.string.cards_busy)
            runCatching { files.readAnki(uri) }
                .onSuccess { r ->
                    when (r) {
                        is CardFiles.AnkiResult.Preview -> { ankiPreview = r.preview; ankiStatus = null }
                        is CardFiles.AnkiResult.Message -> ankiStatus = r.text
                    }
                }
                .onFailure { e -> ankiStatus = ctx.getString(R.string.cards_file_invalid, e.message ?: e.javaClass.simpleName) }
            busy = false
        }
    }

    val all = cards
    val topicList = topicsOrNull.orEmpty()
    val defaultName = stringResource(R.string.cards_deck_name)
    val summaries = remember(all, topicsOrNull, states, defaultName) {
        if (all == null || topicsOrNull == null) null else summarize(all, topicList, states, defaultName)
    }

    val target = editing
    if (target != null && all != null) {
        val card = if (target == NEW) null else all.firstOrNull { it.id == target }
        if (target == NEW || card != null) {
            val initial = openTopic ?: (topicList.firstOrNull { it.id == UserDeck.DEFAULT_TOPIC } ?: topicList.firstOrNull())?.id
            CardEditorScreen(card, topicList, initialTopic = initial) { msg -> editing = null; if (msg != null) listStatus = msg }
            return
        }
        LaunchedEffect(target) { editing = null } // card vanished (e.g. deleted by a sync)
    }

    when (val d = topicDialog) {
        null -> {}
        is TopicDialog.Create -> TopicNameDialog(null, onDismiss = { topicDialog = null }) { name, emoji ->
            topicDialog = null
            scope.launch {
                val t = repo.createTopic(name, emoji)
                listStatus = ctx.getString(R.string.topics_saved)
                openTopic = t.id
            }
        }
        is TopicDialog.Rename -> TopicNameDialog(d.topic, onDismiss = { topicDialog = null }) { name, emoji ->
            topicDialog = null
            scope.launch { repo.renameTopic(d.topic.id, name, emoji); listStatus = ctx.getString(R.string.topics_saved) }
        }
        is TopicDialog.Delete -> DeleteTopicDialog(d.summary, topicList.filter { it.id != d.summary.topic.id }, onDismiss = { topicDialog = null }) { moveTo ->
            topicDialog = null
            scope.launch {
                repo.deleteTopic(d.summary.topic.id, moveTo)
                openTopic = null
                listStatus = ctx.getString(R.string.topics_deleted)
            }
        }
    }

    val open = openTopic?.let { id -> summaries?.firstOrNull { it.topic.id == id } }
    if (openTopic != null && summaries != null && open == null) LaunchedEffect(openTopic) { openTopic = null } // topic deleted (e.g. by a sync)
    if (open != null) {
        BackHandler { openTopic = null; query = "" }
        TopicCardsScreen(
            open, all.orEmpty().filter { TopicRules.effectiveTopic(it, summaries!!.map { s -> s.topic.id }.toSet()) == open.topic.id },
            query, { query = it }, listStatus,
            onBack = { openTopic = null; query = "" },
            onAdd = { listStatus = null; editing = NEW },
            onEdit = { id -> listStatus = null; editing = id },
            onStudy = { onStudy(UserDeck.deckId(open.topic.id)) },
            onRename = { topicDialog = TopicDialog.Rename(open.topic) },
            onDelete = { topicDialog = TopicDialog.Delete(open) },
        )
        return
    }

    ScreenScaffold(stringResource(R.string.cards_title), onBack) {
        val list = all ?: return@ScreenScaffold
        val topics = summaries ?: return@ScreenScaffold

        LazyColumn(
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            if (list.isEmpty() && topics.isEmpty()) item { EmptyState() }
            listStatus?.let { s -> item { Text(s, style = MaterialTheme.typography.bodyMedium, color = MM.Sage, modifier = Modifier.padding(start = 4.dp)) } }
            item { PrimaryButton("+  " + stringResource(R.string.cards_add)) { listStatus = null; editing = NEW } }
            item { SecondaryButton("+  " + stringResource(R.string.topics_new)) { listStatus = null; topicDialog = TopicDialog.Create } }

            if (topics.isNotEmpty()) {
                item { SectionLabel(stringResource(R.string.topics_header)) }
                item {
                    Text(
                        stringResource(R.string.topics_start_summary, pluralStringResource(R.plurals.topics_n_topics, topics.size, topics.size), pluralStringResource(R.plurals.topics_n_cards, list.size, list.size)),
                        style = MaterialTheme.typography.labelLarge, color = MM.Muted, modifier = Modifier.padding(start = 4.dp),
                    )
                }
                items(topics, key = { it.topic.id }) { t -> TopicCard(t) { listStatus = null; query = ""; openTopic = t.topic.id } }
            }

            // ---- export / import
            item { SectionLabel(stringResource(R.string.cards_section_files)) }
            item {
                Panel {
                    LinkText(stringResource(R.string.cards_export), enabled = !busy && list.isNotEmpty()) { exporter.launch(files.exportName()) }
                    LinkText(stringResource(R.string.cards_import_zip), enabled = !busy) {
                        zipImporter.launch(arrayOf("application/zip", "application/x-zip-compressed", "application/octet-stream"))
                    }
                    fileStatus?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = MM.Sage) }
                }
            }
            item {
                Panel {
                    Text(stringResource(R.string.cards_import_anki), style = MaterialTheme.typography.titleMedium, color = MM.Text)
                    Text(stringResource(R.string.cards_import_anki_sub), style = MaterialTheme.typography.bodySmall, color = MM.Muted)
                    val p = ankiPreview
                    if (p == null) {
                        // .apkg has no registered MIME type on most phones, so allow any file
                        LinkText(stringResource(R.string.main_choose_file), enabled = !busy) { ankiPicker.launch(arrayOf("*/*")) }
                    } else {
                        Text(
                            p.deckName?.let { stringResource(R.string.cards_anki_preview, p.toImport.size, it) }
                                ?: stringResource(R.string.cards_anki_preview_nodeck, p.toImport.size),
                            style = MaterialTheme.typography.bodyMedium, color = MM.Text,
                        )
                        if (p.duplicates > 0) Text(
                            stringResource(R.string.cards_anki_duplicates, p.duplicates),
                            style = MaterialTheme.typography.bodySmall, color = MM.Muted,
                        )
                        // target topic: a topic named like the Anki deck (existing or new), or any other topic
                        val match = p.deckName?.let { TopicRules.findByName(topicList, it) }
                        val newKey = p.deckName?.takeIf { match == null }?.let { NEW_TOPIC_KEY }
                        val target = ankiTarget ?: match?.id ?: newKey ?: topicList.firstOrNull()?.id ?: UserDeck.DEFAULT_TOPIC
                        Text(stringResource(R.string.topics_anki_target), style = MaterialTheme.typography.labelLarge, color = MM.Muted)
                        val opts = listOfNotNull(newKey?.let { it to stringResource(R.string.topics_anki_new, p.deckName!!) }) +
                            topicList.map { it.id to UserDeck.displayName(it.name, it.emoji) }.ifEmpty {
                                listOf(UserDeck.DEFAULT_TOPIC to stringResource(R.string.cards_deck_name))
                            }
                        TopicChips(opts, target, onSelect = { ankiTarget = it })
                        LinkText(stringResource(R.string.cards_anki_confirm, p.toImport.size), enabled = !busy) {
                            ankiPreview = null
                            ankiTarget = null
                            val t = if (target == NEW_TOPIC_KEY) CardFiles.Target.New(p.deckName.orEmpty()) else CardFiles.Target.Existing(target)
                            act({ ankiStatus = it }) { files.importAnki(p, t) }
                        }
                        LinkText(stringResource(R.string.cards_cancel), color = MM.Muted) { ankiPreview = null; ankiTarget = null }
                    }
                    ankiStatus?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = MM.Sage) }
                }
            }

            // ---- GitHub
            item { SectionLabel(stringResource(R.string.cards_section_github)) }
            item {
                val hasToken = syncState?.hasToken == true
                Panel {
                    Text(stringResource(R.string.cards_sync), style = MaterialTheme.typography.titleMedium, color = MM.Text)
                    Text(stringResource(R.string.cards_sync_sub), style = MaterialTheme.typography.bodySmall, color = MM.Muted)
                    if (hasToken) {
                        syncState?.let { Text("${it.repo} · ${it.branch}", style = MaterialTheme.typography.bodySmall, color = MM.Muted) }
                        PrimaryButton(stringResource(if (busy) R.string.cards_busy else R.string.cards_sync)) {
                            act({ syncStatus = it }) { c.sync.syncUserCards() }
                        }
                    } else {
                        Text(stringResource(R.string.cards_sync_disabled), style = MaterialTheme.typography.bodyMedium, color = MM.Yellow)
                    }
                    syncStatus?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = MM.Sage) }
                }
            }
            item { Spacer(Modifier.height(24.dp)) }
        }
    }
}

private const val NEW_TOPIC_KEY = "\u0000newtopic"

private sealed interface TopicDialog {
    data object Create : TopicDialog
    data class Rename(val topic: UserTopicEntity) : TopicDialog
    data class Delete(val summary: TopicSummary) : TopicDialog
}

/** Active topics with counts and mastery. Cards in unknown topics count as the default topic (shown even if it has no row). */
private fun summarize(
    cards: List<UserCardEntity>, topics: List<UserTopicEntity>, states: List<app.momentmal.data.CardStateEntity>, defaultName: String,
): List<TopicSummary> {
    val active = topics.map { it.id }.toSet()
    val byTopic = cards.groupBy { TopicRules.effectiveTopic(it, active) }
    val shown = if (UserDeck.DEFAULT_TOPIC !in active && byTopic.containsKey(UserDeck.DEFAULT_TOPIC)) {
        listOf(UserTopicEntity(UserDeck.DEFAULT_TOPIC, defaultName, null, 0, 0)) + topics
    } else topics
    val byId = states.associateBy { it.cardId }
    val now = System.currentTimeMillis()
    return shown.map { t ->
        val st = byTopic[t.id].orEmpty().map { byId[UserDeck.cardId(it.id)] }
        TopicSummary(
            t, st.size,
            due = st.count { it != null && it.reps > 0 && it.due <= now },
            mastery = st.groupingBy { Mastery.of(it?.toSrs()) }.eachCount(),
        )
    }
}

@Composable
private fun EmptyState() {
    Panel {
        Text(stringResource(R.string.topics_empty_title), style = MaterialTheme.typography.titleMedium, color = MM.Text)
        Text(stringResource(R.string.topics_empty_text), style = MaterialTheme.typography.bodyMedium, color = MM.Muted)
    }
}

/** One topic: study button, search, its cards. */
@Composable
private fun TopicCardsScreen(
    s: TopicSummary,
    cards: List<UserCardEntity>,
    query: String,
    onQuery: (String) -> Unit,
    status: String?,
    onBack: () -> Unit,
    onAdd: () -> Unit,
    onEdit: (String) -> Unit,
    onStudy: () -> Unit,
    onRename: () -> Unit,
    onDelete: () -> Unit,
) {
    ScreenScaffold(stringResource(R.string.cards_title), onBack) {
        val q = query.trim()
        val shown = if (q.isEmpty()) cards else cards.filter { it.matches(q) }
        LazyColumn(
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Text(
                        s.label, style = MaterialTheme.typography.headlineSmall, color = MM.Text,
                        modifier = Modifier.weight(1f).semantics { heading() },
                    )
                    var picking by remember { mutableStateOf(false) }
                    val deck = app.momentmal.content.UserDeck.deckId(s.topic.id)
                    if (picking) app.momentmal.ui.theme.TopicColorDialog(deck, s.label) { picking = false }
                    val colorLabel = stringResource(R.string.topic_color)
                    IconButton(onClick = { picking = true }, modifier = Modifier.semantics { contentDescription = colorLabel }) {
                        androidx.compose.foundation.layout.Box(Modifier.size(22.dp).clip(androidx.compose.foundation.shape.CircleShape).background(app.momentmal.ui.theme.TopicColors.color(deck)))
                    }
                    IconButton(onClick = onRename) { Icon(Icons.Rounded.Edit, stringResource(R.string.topics_edit), tint = MM.Muted) }
                    IconButton(onClick = onDelete) { Icon(Icons.Rounded.Delete, stringResource(R.string.topics_delete), tint = MM.Muted) }
                }
            }
            item {
                Text(stringResource(R.string.topics_cards_due, pluralStringResource(R.plurals.topics_n_cards, s.count, s.count), s.due), style = MaterialTheme.typography.bodySmall, color = MM.Muted)
            }
            if (s.count > 0) item { StudyTopicButton(onStudy) }
            status?.let { item { Text(it, style = MaterialTheme.typography.bodyMedium, color = MM.Sage, modifier = Modifier.padding(start = 4.dp)) } }
            item { PrimaryButton("+  " + stringResource(R.string.cards_add), onAdd) }
            if (cards.isEmpty()) item {
                Text(stringResource(R.string.topics_empty_topic), style = MaterialTheme.typography.bodyMedium, color = MM.Muted, modifier = Modifier.padding(4.dp))
            } else {
                item {
                    OutlinedTextField(
                        query, onQuery, Modifier.fillMaxWidth(),
                        placeholder = { Text(stringResource(R.string.cards_search)) },
                        leadingIcon = { Icon(Icons.Rounded.Search, null, tint = MM.Muted) },
                        singleLine = true, textStyle = CardText.body, shape = RoundedCornerShape(16.dp), colors = cardFieldColors(),
                    )
                }
                item {
                    Text(
                        if (q.isEmpty()) stringResource(R.string.cards_count, cards.size)
                        else stringResource(R.string.cards_count_filtered, shown.size, cards.size),
                        style = MaterialTheme.typography.labelLarge, color = MM.Muted, modifier = Modifier.padding(start = 4.dp),
                    )
                }
                if (shown.isEmpty()) item {
                    Text(stringResource(R.string.cards_no_match), style = MaterialTheme.typography.bodyMedium, color = MM.Muted, modifier = Modifier.padding(4.dp))
                }
            }
            items(shown, key = { it.id }) { card -> CardRow(card) { onEdit(card.id) } }
            item { Spacer(Modifier.height(24.dp)) }
        }
    }
}

@Composable
private fun StudyTopicButton(onClick: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .heightIn(min = 56.dp)
            .clip(RoundedCornerShape(18.dp))
            .background(MM.Sage)
            .clickable(role = Role.Button, onClick = onClick)
            .padding(horizontal = 18.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Icon(Icons.Rounded.PlayArrow, null, tint = MM.Bg, modifier = Modifier.size(24.dp))
        Spacer(Modifier.width(12.dp))
        Text(stringResource(R.string.topics_study), style = MaterialTheme.typography.titleMedium, color = MM.Bg)
    }
}

private fun UserCardEntity.matches(q: String) =
    front.contains(q, true) || back.contains(q, true) || notes?.contains(q, true) == true || tags.contains(q, true)

@Composable
private fun CardRow(card: UserCardEntity, onClick: () -> Unit) {
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(18.dp)).background(MM.Surface)
            .border(1.dp, MM.Border, RoundedCornerShape(18.dp)).clickable(onClick = onClick)
            .padding(horizontal = 16.dp, vertical = 12.dp),
        verticalArrangement = Arrangement.spacedBy(4.dp),
    ) {
        Text(card.front, style = MaterialTheme.typography.titleMedium, color = MM.Text, maxLines = 2, overflow = TextOverflow.Ellipsis)
        Text(card.back, style = MaterialTheme.typography.bodyMedium, color = MM.Muted, maxLines = 2, overflow = TextOverflow.Ellipsis)
        if (card.tags.isNotEmpty()) Text(
            card.tagList.joinToString(" · ") { "#$it" }, style = MaterialTheme.typography.bodySmall, color = MM.Sage,
            maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
    }
}
