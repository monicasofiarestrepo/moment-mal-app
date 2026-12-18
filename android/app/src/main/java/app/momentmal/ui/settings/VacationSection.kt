package app.momentmal.ui.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DatePickerDefaults
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.DateRangePicker
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDateRangePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp
import app.momentmal.R
import app.momentmal.blocker.BlockerSnapshot
import app.momentmal.blocker.VacationRules
import app.momentmal.container
import app.momentmal.ui.theme.MM
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter
import java.time.format.FormatStyle

/** "12 Jan 2027" in the app's language. */
fun formatDay(iso: String): String =
    LocalDate.parse(iso).format(DateTimeFormatter.ofLocalizedDate(FormatStyle.MEDIUM))

/**
 * The vacation: pick a date range in which no learning sessions show up. Only one at a time;
 * once it's over (or ended early) the next one can be planned.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VacationSection(s: BlockerSnapshot) {
    val ctx = LocalContext.current
    val prefs = ctx.container.blockerPrefs
    val scope = rememberCoroutineScope()
    var picking by remember { mutableStateOf(false) }

    Column(verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(stringResource(R.string.vacation_header), style = MaterialTheme.typography.labelSmall, color = MM.Muted, modifier = Modifier.padding(top = 12.dp))
        val start = s.vacationStart
        val end = s.vacationEnd
        if (s.vacationPlanned && start != null && end != null) {
            Text(
                if (s.onVacation) stringResource(R.string.vacation_active, formatDay(end))
                else stringResource(R.string.vacation_planned, formatDay(start), formatDay(end)),
                style = MaterialTheme.typography.bodyLarge, color = MM.Text,
            )
            Text(stringResource(R.string.vacation_one_at_a_time), style = MaterialTheme.typography.bodyMedium, color = MM.Muted)
            ActionText(stringResource(if (s.onVacation) R.string.vacation_end_now else R.string.vacation_call_off)) {
                scope.launch { prefs.endVacation() }
            }
        } else {
            Text(stringResource(R.string.vacation_intro), style = MaterialTheme.typography.bodyMedium, color = MM.Muted)
            if (s.strict) Text(stringResource(R.string.vacation_strict_note), style = MaterialTheme.typography.bodySmall, color = MM.Muted)
            ActionText(stringResource(R.string.vacation_pick)) { picking = true }
        }
    }

    if (picking) {
        val earliest = VacationRules.earliestStart(LocalDate.now(), s.strict)
        val earliestMs = earliest.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli()
        val state = rememberDateRangePickerState(
            selectableDates = object : SelectableDates {
                override fun isSelectableDate(utcTimeMillis: Long) = utcTimeMillis >= earliestMs
                override fun isSelectableYear(year: Int) = year >= earliest.year
            },
        )
        fun day(ms: Long?) = ms?.let { Instant.ofEpochMilli(it).atZone(ZoneOffset.UTC).toLocalDate() }
        val from = day(state.selectedStartDateMillis)
        val to = day(state.selectedEndDateMillis)
        DatePickerDialog(
            onDismissRequest = { picking = false },
            confirmButton = {
                TextButton(
                    enabled = from != null && to != null,
                    onClick = {
                        if (from != null && to != null) scope.launch { prefs.setVacation(from, to); picking = false }
                    },
                ) { Text(stringResource(R.string.vacation_save), color = if (from != null && to != null) MM.Sage else MM.Muted) }
            },
            dismissButton = { TextButton(onClick = { picking = false }) { Text(stringResource(R.string.vacation_cancel), color = MM.Muted) } },
            colors = DatePickerDefaults.colors(containerColor = MM.Surface),
        ) {
            DateRangePicker(
                state = state,
                modifier = Modifier.fillMaxWidth().height(520.dp),
                title = { Text(stringResource(R.string.vacation_picker_title), modifier = Modifier.padding(start = 24.dp, top = 16.dp), color = MM.Muted) },
                colors = DatePickerDefaults.colors(
                    containerColor = MM.Surface,
                    selectedDayContainerColor = MM.Sage, selectedDayContentColor = MM.Bg,
                    dayInSelectionRangeContainerColor = MM.Sage.copy(alpha = 0.2f), dayInSelectionRangeContentColor = MM.Text,
                    todayDateBorderColor = MM.Sage, todayContentColor = MM.Sage,
                    titleContentColor = MM.Muted, headlineContentColor = MM.Text, weekdayContentColor = MM.Muted,
                    dayContentColor = MM.Text, disabledDayContentColor = MM.Muted.copy(alpha = 0.4f),
                    navigationContentColor = MM.Text, subheadContentColor = MM.Muted,
                ),
            )
        }
    }
}

@Composable
private fun ActionText(text: String, onClick: () -> Unit) {
    Text(
        text, style = MaterialTheme.typography.labelLarge, color = MM.Sage,
        modifier = Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(MM.Sage.copy(alpha = 0.10f))
            .border(1.dp, MM.Sage.copy(alpha = 0.3f), RoundedCornerShape(16.dp))
            .clickable(role = Role.Button, onClick = onClick)
            .padding(16.dp),
    )
}
