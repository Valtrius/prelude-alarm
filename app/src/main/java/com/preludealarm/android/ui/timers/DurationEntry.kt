package com.preludealarm.android.ui.timers

import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.listSaver

/** Keypad duration entry: digits fill from the right, so typing 1, 3, 0 gives 1 min 30 s. */
data class DurationEntry(val digits: String = "", private val replaceOnType: Boolean = false) {
    private val padded get() = digits.padStart(MAX_DIGITS, '0')
    val hours: String get() = padded.substring(0, 2)
    val minutes: String get() = padded.substring(2, 4)
    val seconds: String get() = padded.substring(4, 6)

    /** Minutes and seconds may exceed 59: 90 s is a valid way to type 1 min 30 s. */
    val millis: Long get() = (hours.toLong() * 3600 + minutes.toLong() * 60 + seconds.toLong()) * 1000

    /** Leading zeros and digits past the sixth are ignored. */
    fun type(typed: String): DurationEntry =
        typed.fold(this) { entry, digit ->
            val digits = if (entry.replaceOnType) "" else entry.digits
            when {
                digits.length == MAX_DIGITS -> entry
                digits.isEmpty() && digit == '0' -> DurationEntry()
                else -> DurationEntry(digits + digit)
            }
        }

    fun backspace() = DurationEntry(digits.dropLast(1))

    /** Applies a text field edit, where [text] is what the field holds after the keyboard changed [digits]. */
    fun edit(text: String): DurationEntry {
        val typed = text.filter(Char::isDigit)
        return if (replaceOnType && typed.startsWith(digits)) type(typed.drop(digits.length)) else DurationEntry().type(typed)
    }

    companion object {
        private const val MAX_DIGITS = 6

        /** Shows an existing duration; the first digit typed starts a new entry. */
        fun showing(millis: Long): DurationEntry {
            val seconds = millis / 1000
            // Hours that do not fit are left to the minutes, as when typing.
            val hours = (seconds / 3600).coerceAtMost(99)
            val minutes = ((seconds - hours * 3600) / 60).coerceAtMost(99)
            val rest = (seconds - hours * 3600 - minutes * 60).coerceAtMost(99)
            return DurationEntry((hours * 10_000 + minutes * 100 + rest).toString(), replaceOnType = true)
        }

        val SAVER: Saver<DurationEntry, Any> = listSaver(
            save = { listOf(it.digits, it.replaceOnType) },
            restore = { (digits, replaceOnType) -> DurationEntry(digits as String, replaceOnType as Boolean) },
        )
    }
}
