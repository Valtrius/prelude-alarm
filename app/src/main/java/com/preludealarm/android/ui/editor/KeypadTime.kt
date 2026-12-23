package com.preludealarm.android.ui.editor

import androidx.compose.runtime.saveable.Saver
import androidx.compose.runtime.saveable.listSaver

/**
 * Keypad time entry: digits fill from the right, so typing 7, 3, 0 gives 07:30.
 * Past four digits the oldest one is dropped, so a wrong digit is fixed by typing on.
 */
data class KeypadTime(val digits: String = "", private val replaceOnType: Boolean = false) {
    private val padded get() = digits.padStart(4, '0')
    val hour: Int get() = padded.take(2).toInt()
    val minute: Int get() = padded.takeLast(2).toInt()

    fun type(digit: Char): KeypadTime =
        if (replaceOnType) KeypadTime(digit.toString()) else KeypadTime((digits + digit).takeLast(4))

    fun backspace(): KeypadTime = KeypadTime(digits.dropLast(1))

    /** Applies a text field edit, where [text] is what the field holds after the keyboard changed [digits]. */
    fun edit(text: String): KeypadTime {
        val typed = text.filter(Char::isDigit)
        return when {
            typed.startsWith(digits) -> typed.drop(digits.length).fold(this) { entry, digit -> entry.type(digit) }
            digits.startsWith(typed) -> (typed.length until digits.length).fold(this) { entry, _ -> entry.backspace() }
            else -> KeypadTime(typed.takeLast(4))
        }
    }

    fun isValid(is24Hour: Boolean): Boolean =
        digits.isNotEmpty() && minute <= 59 && if (is24Hour) hour <= 23 else hour in 1..12

    companion object {
        /** Shows an existing time; the first digit typed starts a new entry. */
        fun showing(hour: Int, minute: Int): KeypadTime = KeypadTime("%02d%02d".format(hour, minute), replaceOnType = true)

        val SAVER: Saver<KeypadTime, Any> = listSaver(
            save = { listOf(it.digits, it.replaceOnType) },
            restore = { (digits, replaceOnType) -> KeypadTime(digits as String, replaceOnType as Boolean) },
        )
    }
}
