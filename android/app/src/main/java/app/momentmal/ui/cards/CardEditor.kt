package app.momentmal.ui.cards

import androidx.activity.compose.BackHandler
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.imePadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.KeyboardCapitalization
import androidx.compose.ui.unit.dp
import app.momentmal.R
import app.momentmal.container
import app.momentmal.data.UserCardEntity
import app.momentmal.ui.settings.ScreenScaffold
import app.momentmal.ui.study.PrimaryButton
import app.momentmal.ui.study.SecondaryButton
import app.momentmal.ui.theme.CardText
import app.momentmal.ui.theme.MM
import kotlinx.coroutines.launch

/**
 * Create ([card] = null) or edit a card. [onDone] gets a short status line
 * (saved / deleted) or null when the user just went back.
 */
@Composable
fun CardEditorScreen(card: UserCardEntity?, onDone: (String?) -> Unit) {
    val ctx = LocalContext.current
    val repo = ctx.container.userCards
    val scope = rememberCoroutineScope()
    var front by remember(card?.id) { mutableStateOf(card?.front.orEmpty()) }
    var back by remember(card?.id) { mutableStateOf(card?.back.orEmpty()) }
    var notes by remember(card?.id) { mutableStateOf(card?.notes.orEmpty()) }
    var tags by remember(card?.id) { mutableStateOf(card?.tagList?.joinToString(", ").orEmpty()) }
    var error by remember { mutableStateOf<String?>(null) }
    var confirmDelete by remember { mutableStateOf(false) }
    var busy by remember { mutableStateOf(false) }

    BackHandler { onDone(null) }

    ScreenScaffold(stringResource(if (card == null) R.string.cards_new_title else R.string.cards_edit_title), { onDone(null) }) {
        Column(
            Modifier.verticalScroll(rememberScrollState()).imePadding().padding(horizontal = 20.dp, vertical = 8.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Field(front, { front = it; error = null }, stringResource(R.string.cards_front), minHeight = 96)
            Field(back, { back = it; error = null }, stringResource(R.string.cards_back), minHeight = 96)
            Field(notes, { notes = it }, stringResource(R.string.cards_notes), minHeight = 72)
            Field(tags, { tags = it }, stringResource(R.string.cards_tags), singleLine = true)
            card?.source?.let {
                Text(stringResource(R.string.cards_source, it), style = MaterialTheme.typography.bodySmall, color = MM.Muted)
            }
            error?.let { Text(it, style = MaterialTheme.typography.bodyMedium, color = MM.Yellow) }
            PrimaryButton(stringResource(if (busy) R.string.cards_busy else R.string.cards_save)) {
                if (busy) return@PrimaryButton
                if (front.isBlank() || back.isBlank()) {
                    error = ctx.getString(R.string.cards_need_front_back)
                    return@PrimaryButton
                }
                scope.launch {
                    busy = true
                    repo.save(card?.id, front, back, notes, tags)
                    busy = false
                    onDone(ctx.getString(R.string.cards_saved))
                }
            }
            if (card != null) SecondaryButton(stringResource(R.string.cards_delete)) { confirmDelete = true }
            Spacer(Modifier.height(24.dp))
        }
    }

    if (confirmDelete && card != null) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            containerColor = MM.Surface,
            title = { Text(stringResource(R.string.cards_delete_title), style = MaterialTheme.typography.titleLarge, color = MM.Text) },
            text = { Text(stringResource(R.string.cards_delete_text), style = MaterialTheme.typography.bodyMedium, color = MM.Muted) },
            confirmButton = {
                LinkText(stringResource(R.string.cards_delete), color = MM.Red) {
                    confirmDelete = false
                    scope.launch {
                        repo.delete(card.id)
                        onDone(ctx.getString(R.string.cards_deleted))
                    }
                }
            },
            dismissButton = { Row { LinkText(stringResource(R.string.cards_cancel), color = MM.Muted) { confirmDelete = false } } },
        )
    }
}

@Composable
private fun Field(value: String, onChange: (String) -> Unit, label: String, minHeight: Int = 0, singleLine: Boolean = false) {
    OutlinedTextField(
        value, onChange, Modifier.fillMaxWidth().heightIn(min = minHeight.dp),
        label = { Text(label) }, singleLine = singleLine, textStyle = CardText.body,
        shape = RoundedCornerShape(16.dp), colors = cardFieldColors(),
        keyboardOptions = KeyboardOptions(capitalization = KeyboardCapitalization.Sentences),
    )
}
