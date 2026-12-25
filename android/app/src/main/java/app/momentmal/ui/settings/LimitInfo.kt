package app.momentmal.ui.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.outlined.Info
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import app.momentmal.R
import app.momentmal.blocker.BlockerSnapshot
import app.momentmal.blocker.TimeSettings
import app.momentmal.ui.theme.MM

/** Short subtitle for "extra questions": the step, or that it's off. */
@Composable
fun extraQuestionsSub(s: BlockerSnapshot): String =
    if (s.extraQuestions == 0) stringResource(R.string.settings_extra_questions_sub_none)
    else stringResource(R.string.settings_extra_questions_sub, s.extraQuestions, formatMinutes(s.appLimitMin))

/** The longer explanation behind the ⓘ of a limit/quiz setting, with examples from the user's own values. */
@Composable
fun limitInfo(name: String, s: BlockerSnapshot): String? = when (name) {
    TimeSettings.BASE_QUESTIONS -> stringResource(R.string.info_base)
    TimeSettings.APP_LIMIT -> stringResource(R.string.info_per_app, formatMinutes(s.appLimitMin), s.baseQuestions, s.overQuestions)
    TimeSettings.TOTAL_LIMIT -> stringResource(R.string.info_total, formatMinutes(s.totalLimitMin), formatMinutes(s.appLimitMin))
    TimeSettings.OVER_QUESTIONS -> stringResource(R.string.info_over, s.overQuestions, s.baseQuestions, formatMinutes(s.appLimitMin), formatMinutes(s.totalLimitMin))
    TimeSettings.EXTRA_QUESTIONS -> stringResource(
        R.string.info_extra, s.extraQuestions,
        formatMinutes(s.appLimitMin), s.overQuestions,
        formatMinutes(2 * s.appLimitMin), s.overQuestions + s.extraQuestions,
        formatMinutes(3 * s.appLimitMin), s.overQuestions + 2 * s.extraQuestions,
        formatMinutes(s.totalLimitMin),
    )
    TimeSettings.SKIPS -> stringResource(R.string.info_skips, s.skipsPerDay)
    else -> null
}

/** Small ⓘ next to a title; opens [text] in a dialog. */
@Composable
fun InfoButton(title: String, text: String, modifier: Modifier = Modifier.padding(4.dp).size(18.dp)) {
    var open by remember { mutableStateOf(false) }
    Icon(
        Icons.Outlined.Info, stringResource(R.string.info_more), tint = MM.Muted,
        modifier = Modifier.clip(CircleShape).clickable { open = true }.then(modifier),
    )
    if (open) AlertDialog(
        onDismissRequest = { open = false },
        containerColor = MM.Surface,
        title = { Text(title, style = MaterialTheme.typography.titleLarge, color = MM.Text) },
        text = { Text(text, style = MaterialTheme.typography.bodyMedium, color = MM.Muted) },
        confirmButton = { TextButton(onClick = { open = false }) { Text(stringResource(R.string.info_ok), color = MM.Sage) } },
    )
}
