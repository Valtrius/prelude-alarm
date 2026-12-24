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

/** Picks a day from [earliest] on. [outcome] tells what the picked day leads to. */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun DateDialog(
    title: String,
    confirm: String,
    initial: LocalDate,
    earliest: LocalDate,
    onDismiss: () -> Unit,
    onConfirm: (LocalDate) -> Unit,
    outcome: @Composable (LocalDate) -> Unit,
) {
    val state = rememberDatePickerState(
        initialSelectedDateMillis = initial.atStartOfDay(ZoneOffset.UTC).toInstant().toEpochMilli(),
        selectableDates = object : SelectableDates {
            override fun isSelectableDate(utcTimeMillis: Long) = utcDate(utcTimeMillis) >= earliest
            override fun isSelectableYear(year: Int) = year >= earliest.year
        },
    )
    val picked = state.selectedDateMillis?.let(::utcDate)
    DatePickerDialog(
        onDismissRequest = onDismiss,
        confirmButton = { TextButton(enabled = picked != null, onClick = { picked?.let(onConfirm) }) { Text(confirm) } },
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
                    if (picked != null) outcome(picked)
                }
            },
        )
    }
}

private fun utcDate(utcMillis: Long): LocalDate = Instant.ofEpochMilli(utcMillis).atZone(ZoneOffset.UTC).toLocalDate()
