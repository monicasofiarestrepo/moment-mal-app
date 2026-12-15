package app.momentmal.ui.theme

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import app.momentmal.R

/** Pick the colour of one topic: the theme's own colours first, then more hues; "Automático" resets it. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun TopicColorDialog(deckId: String, name: String, onDismiss: () -> Unit) {
    val ctx = LocalContext.current
    val current = TopicColors.choice(deckId)
    val shown = TopicColors.color(deckId)
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MM.Surface,
        title = { Text(stringResource(R.string.topic_color_title, name), style = MaterialTheme.typography.titleLarge, color = MM.Text) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(14.dp)) {
                FlowRow(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalArrangement = Arrangement.spacedBy(12.dp)) {
                    TopicColors.swatches().forEachIndexed { i, sw ->
                        val c = TopicColors.resolve(sw) ?: return@forEachIndexed
                        val sel = if (current == null) false else current == sw
                        val desc = stringResource(R.string.topic_color_n, i + 1)
                        Box(
                            Modifier
                                .size(44.dp)
                                .clip(CircleShape)
                                .background(c)
                                .border(if (sel) 3.dp else 0.dp, MM.Text, CircleShape)
                                .clickable(role = Role.Button) { TopicColors.set(ctx, deckId, sw); onDismiss() }
                                .semantics { contentDescription = desc; selected = sel },
                            contentAlignment = Alignment.Center,
                        ) { if (sel) Icon(Icons.Rounded.Check, null, tint = MM.Bg) }
                    }
                }
                Row2(auto = current == null, color = shown) { TopicColors.set(ctx, deckId, null); onDismiss() }
            }
        },
        confirmButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.topic_color_done), color = MM.Sage) } },
    )
}

@Composable
private fun Row2(auto: Boolean, color: androidx.compose.ui.graphics.Color, onClick: () -> Unit) {
    androidx.compose.foundation.layout.Row(
        Modifier.clip(CircleShape).clickable(role = Role.Button, onClick = onClick).padding(vertical = 6.dp, horizontal = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Box(
            Modifier.size(22.dp).clip(CircleShape).background(MM.gradient)
                .border(if (auto) 2.dp else 0.dp, MM.Text, CircleShape),
        )
        Text(
            stringResource(R.string.topic_color_auto), style = MaterialTheme.typography.bodyMedium,
            color = if (auto) MM.Text else MM.Muted,
        )
    }
}
