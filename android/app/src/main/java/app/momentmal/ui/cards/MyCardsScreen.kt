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
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.momentmal.R
import app.momentmal.cards.CardFiles
import app.momentmal.cards.ImportPreview
import app.momentmal.container
import app.momentmal.data.UserCardEntity
import app.momentmal.ui.settings.ScreenScaffold
import app.momentmal.ui.study.PrimaryButton
import app.momentmal.ui.theme.CardText
import app.momentmal.ui.theme.MM
import kotlinx.coroutines.launch

private const val NEW = "\u0000new"

/**
 * "My cards": list + search, editor, .zip export/import, Anki import and GitHub sync.
 * Self-contained (the editor is shown in place), so it needs a single navigation route.
 */
@Composable
fun MyCardsScreen(onBack: () -> Unit) {
    val ctx = LocalContext.current
    val c = ctx.container
    val repo = c.userCards
    val files = remember { CardFiles(ctx.applicationContext, repo) }
    val cards by remember { repo.observeActive() }.collectAsState(initial = null)
    val syncState by c.sync.state.collectAsState(initial = null)
    val scope = rememberCoroutineScope()

    var editing by rememberSaveable { mutableStateOf<String?>(null) }
    var query by rememberSaveable { mutableStateOf("") }
    var listStatus by remember { mutableStateOf<String?>(null) }
    var fileStatus by remember { mutableStateOf<String?>(null) }
    var ankiStatus by remember { mutableStateOf<String?>(null) }
    var ankiPreview by remember { mutableStateOf<ImportPreview?>(null) }
    var syncStatus by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }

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
    val target = editing
    if (target != null && all != null) {
        val card = if (target == NEW) null else all.firstOrNull { it.id == target }
        if (target == NEW || card != null) {
            CardEditorScreen(card) { msg -> editing = null; if (msg != null) listStatus = msg }
            return
        }
        LaunchedEffect(target) { editing = null } // card vanished (e.g. deleted by a sync)
    }

    ScreenScaffold(stringResource(R.string.cards_title), onBack) {
        val list = all ?: return@ScreenScaffold
        val q = query.trim()
        val shown = if (q.isEmpty()) list else list.filter { it.matches(q) }

        LazyColumn(
            contentPadding = PaddingValues(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp),
        ) {
            item {
                OutlinedTextField(
                    query, { query = it }, Modifier.fillMaxWidth(),
                    placeholder = { Text(stringResource(R.string.cards_search)) },
                    leadingIcon = { Icon(Icons.Rounded.Search, null, tint = MM.Muted) },
                    singleLine = true, textStyle = CardText.body, shape = RoundedCornerShape(16.dp), colors = cardFieldColors(),
                )
            }
            item {
                Text(
                    if (q.isEmpty()) stringResource(R.string.cards_count, list.size)
                    else stringResource(R.string.cards_count_filtered, shown.size, list.size),
                    style = MaterialTheme.typography.labelLarge, color = MM.Muted, modifier = Modifier.padding(start = 4.dp),
                )
            }
            listStatus?.let { s -> item { Text(s, style = MaterialTheme.typography.bodyMedium, color = MM.Sage, modifier = Modifier.padding(start = 4.dp)) } }
            item { PrimaryButton("+  " + stringResource(R.string.cards_add)) { listStatus = null; editing = NEW } }

            if (list.isEmpty()) item {
                Text(stringResource(R.string.cards_empty), style = MaterialTheme.typography.bodyMedium, color = MM.Muted, modifier = Modifier.padding(4.dp))
            } else if (shown.isEmpty()) item {
                Text(stringResource(R.string.cards_no_match), style = MaterialTheme.typography.bodyMedium, color = MM.Muted, modifier = Modifier.padding(4.dp))
            }
            items(shown, key = { it.id }) { card -> CardRow(card) { listStatus = null; editing = card.id } }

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
                        LinkText(stringResource(R.string.cards_anki_confirm, p.toImport.size), enabled = !busy) {
                            ankiPreview = null
                            act({ ankiStatus = it }) { files.importAnki(p) }
                        }
                        LinkText(stringResource(R.string.cards_cancel), color = MM.Muted) { ankiPreview = null }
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
