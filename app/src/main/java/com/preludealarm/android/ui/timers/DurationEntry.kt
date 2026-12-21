package com.preludealarm.android.ui.timers

/** Keypad duration entry: digits fill from the right, so typing 1, 3, 0 gives 1 min 30 s. */
data class DurationEntry(val digits: String = "") {
    private val padded get() = digits.padStart(MAX_DIGITS, '0')
    val hours: String get() = padded.substring(0, 2)
    val minutes: String get() = padded.substring(2, 4)
    val seconds: String get() = padded.substring(4, 6)

    /** Minutes and seconds may exceed 59: 90 s is a valid way to type 1 min 30 s. */
    val millis: Long get() = (hours.toLong() * 3600 + minutes.toLong() * 60 + seconds.toLong()) * 1000

    /** Leading zeros and digits past the sixth are ignored. */
    fun type(typed: String): DurationEntry =
        typed.fold(this) { entry, digit ->
            if (entry.digits.length == MAX_DIGITS || (entry.digits.isEmpty() && digit == '0')) entry else DurationEntry(entry.digits + digit)
        }

    fun backspace() = DurationEntry(digits.dropLast(1))

    /** Applies a text field edit, where [text] is what the field holds after the keyboard changed [digits]. */
    fun edit(text: String) = DurationEntry().type(text.filter(Char::isDigit))

    private companion object {
        const val MAX_DIGITS = 6
    }
}
