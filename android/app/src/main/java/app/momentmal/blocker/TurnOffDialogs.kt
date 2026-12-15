package app.momentmal.blocker

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.momentmal.R
import app.momentmal.ui.study.PrimaryButton
import app.momentmal.ui.theme.MM

enum class TurnOffKind { UNINSTALL, STRICT_OFF }

/**
 * Instead of a long quiz, two short dialogs when the user wants to uninstall Moment mal (or switch
 * strict mode off): first the gentle alternative — off just for today, back tomorrow — then, if they
 * still want to go on, what they'd lose. "Desactivar por hoy" stays the big button in both.
 */
@Composable
fun TurnOffDialogs(kind: TurnOffKind, onOffToday: () -> Unit, onProceed: () -> Unit, onCancel: () -> Unit) {
    var step by rememberSaveable { mutableIntStateOf(0) }
    val (title, text) = when {
        step == 0 && kind == TurnOffKind.UNINSTALL -> R.string.turnoff_uninstall_title to R.string.turnoff_uninstall_text
        step == 0 -> R.string.turnoff_strict_title to R.string.turnoff_strict_text
        kind == TurnOffKind.UNINSTALL -> R.string.turnoff_sure_title to R.string.turnoff_sure_uninstall
        else -> R.string.turnoff_sure_title to R.string.turnoff_sure_strict
    }
    AlertDialog(
        onDismissRequest = onCancel,
        containerColor = MM.Surface,
        title = { Text(stringResource(title), style = MaterialTheme.typography.titleLarge, color = MM.Text) },
        text = {
            Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                Text(stringResource(text), style = MaterialTheme.typography.bodyMedium, color = MM.Muted)
                PrimaryButton(stringResource(R.string.turnoff_today), onOffToday)
                Column(Modifier.fillMaxWidth()) {
                    TextButton(onClick = { if (step == 0) step = 1 else onProceed() }, modifier = Modifier.fillMaxWidth()) {
                        Text(
                            stringResource(
                                when {
                                    step == 0 -> R.string.turnoff_go_on
                                    kind == TurnOffKind.UNINSTALL -> R.string.turnoff_yes_uninstall
                                    else -> R.string.turnoff_yes_strict
                                },
                            ),
                            color = MM.Muted,
                        )
                    }
                    TextButton(onClick = onCancel, modifier = Modifier.fillMaxWidth()) {
                        Text(stringResource(R.string.turnoff_cancel), color = MM.Muted)
                    }
                }
            }
        },
        confirmButton = {},
    )
}
