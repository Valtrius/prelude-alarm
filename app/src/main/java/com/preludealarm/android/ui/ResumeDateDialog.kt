package com.preludealarm.android.ui

import androidx.compose.runtime.Composable
import java.time.LocalDate

/** Picks the last skipped day, and gives the resume date, which is the day after. [outcome] tells what a resume date leads to. */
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
    DateDialog(
        title = title,
        confirm = confirm,
        initial = current?.minusDays(1)?.takeIf { it >= today } ?: today,
        earliest = today,
        onDismiss = onDismiss,
        onConfirm = { onConfirm(it.plusDays(1)) },
    ) { outcome(it.plusDays(1)) }
}
