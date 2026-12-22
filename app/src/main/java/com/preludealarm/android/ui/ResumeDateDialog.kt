package com.preludealarm.android.ui

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.DatePicker
import androidx.compose.material3.DatePickerDefaults
import androidx.compose.material3.DatePickerDialog
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.SelectableDates
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberDatePickerState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.preludealarm.android.R
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneOffset

/** Picks the last skipped day, and gives the resume date, which is the day after. [outcome] tells what a resume date leads to. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun ResumeDateDialog(
    title: String,
    confirm: String,
    current: LocalDate?,
    onDismiss: () -> Unit,
    onConfirm: (LocalDate) -> Unit,
    outcome: @Composable (LocalDate) -> Unit,
) {
    val today = LocalDate.now()
    val initial = current?.minusDays(1)?.takeIf { it >= today } ?: today
    val state = rememberDatePickerState(
        initialSelectedDateMillis = initial.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli(),
        selectableDates = object : SelectableDates {
            override fun isSelectableDate(utcTimeMillis: Long) = utcDate(utcTimeMillis) >= today
            override fun isSelectableYear(year: Int) = year >= today.year
        },
    )
    val resumeOn = state.selectedDateMillis?.let { utcDate(it).plusDays(1) }
    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = { TextButton(enabled = resumeOn != null, onClick = { resumeOn?.let(onConfirm) }) { Text(confirm) } },
        dismissButton = { TextButton(onClick = onDismiss) { Text(stringResource(R.string.cancel)) } },
    ) {
        val formatter = remember { DatePickerDefaults.dateFormatter() }
        DatePicker(
            state,
            dateFormatter = formatter,
            title = { Text(title, modifier = Modifier.padding(start = 24.dp, top = 16.dp)) },
            headline = {
                Column(Modifier.padding(start = 24.dp, end = 12.dp, bottom = 12.dp)) {
                    DatePickerDefaults.DatePickerHeadline(state.selectedDateMillis, state.displayMode, formatter)
                    if (resumeOn != null) outcome(resumeOn)
                }
            },
        )
    }
}

private fun utcDate(utcMillis: Long): LocalDate = Instant.ofEpochMilli(utcMillis).atZone(ZoneOffset.UTC).toLocalDate()
