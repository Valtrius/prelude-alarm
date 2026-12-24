package com.preludealarm.android.model

import kotlinx.serialization.KSerializer
import kotlinx.serialization.Serializable
import kotlinx.serialization.SerializationException
import kotlinx.serialization.descriptors.PrimitiveKind
import kotlinx.serialization.descriptors.PrimitiveSerialDescriptor
import kotlinx.serialization.encoding.Decoder
import kotlinx.serialization.encoding.Encoder
import java.time.DayOfWeek
import java.time.LocalDate
import java.time.LocalTime
import java.time.format.DateTimeParseException

/** What the user chose for an alarm. Whether it is on, and what becomes of its occurrences, is up to its [Activation]. */
@Serializable
data class Alarm(
    val id: Long,
    val hour: Int,
    val minute: Int,
    val label: String = "",
    /** ISO day numbers, Monday = 1. Empty for an alarm that rings once. */
    val days: Set<Int> = emptySet(),
    /** The day an alarm that rings once is for. Once that day's alarm time is past, or without one, it rings at the next opportunity. */
    @Serializable(with = LocalDateSerializer::class)
    val date: LocalDate? = null,
    val silent: Boolean = false,
    /** Ringtone or local audio file; null plays the system default alarm sound. */
    val soundUri: String? = null,
    val soundTitle: String? = null,
    val vibrate: Boolean = true,
    val fadeInSeconds: Int = 0,
    val snoozeMinutes: Int = 10,
    /** Counted from the end of the fade-in. */
    val ringMinutes: Int = 10,
    /** How long after its dismissal the user is asked whether they are up; 0 for never. */
    val wakeUpCheckMinutes: Int = 0,
    val cues: List<Cue> = emptyList(),
    val earlyRings: List<EarlyRing> = emptyList(),
) {
    val time: LocalTime get() = LocalTime.of(hour, minute)
    val repeats: Boolean get() = days.isNotEmpty()

    val ringingOptions: RingingOptions get() = RingingOptions(soundUri, soundTitle, vibrate, fadeInSeconds, snoozeMinutes, ringMinutes)

    /** Those that ring, the first one to do so first. */
    val activeEarlyRings: List<EarlyRing> get() = if (silent) emptyList() else earlyRings.sortedByDescending { it.minutesBefore }

    fun with(options: RingingOptions): Alarm = copy(
        soundUri = options.soundUri,
        soundTitle = options.soundTitle,
        vibrate = options.vibrate,
        fadeInSeconds = options.fadeInSeconds,
        snoozeMinutes = options.snoozeMinutes,
        ringMinutes = options.ringMinutes,
    )

    fun ringsOn(day: DayOfWeek): Boolean = days.isEmpty() || day.value in days
}

/** How something rings, once or again after a snooze. */
@Serializable
data class RingingOptions(
    val soundUri: String? = null,
    val soundTitle: String? = null,
    val vibrate: Boolean = true,
    val fadeInSeconds: Int = 0,
    val snoozeMinutes: Int = 10,
    val ringMinutes: Int = 10,
) {
    /** How long it rings when nobody stops it, in milliseconds. */
    val ringLength: Long get() = fadeInSeconds * 1000L + ringMinutes * 60_000L

    val isValid: Boolean get() = snoozeMinutes > 0 && ringMinutes > 0 && fadeInSeconds >= 0
}

@Serializable
data class EarlyRing(
    val id: Long,
    val minutesBefore: Int,
    val options: RingingOptions = RingingOptions(),
) {
    companion object {
        /** No more than how long before its alarm time an occurrence can be dismissed, so that being up always ends the early rings. */
        const val MAX_MINUTES = 2 * 60
        const val DEFAULT_GAP = 10
    }
}

@Serializable
data class Cue(
    val id: Long,
    val name: String,
    val anchor: Anchor,
    val offsetMinutes: Int,
    val retryWindowMinutes: Int = DEFAULT_RETRY_WINDOW_MINUTES,
) {
    companion object {
        const val DEFAULT_RETRY_WINDOW_MINUTES = 15

        /**
         * Keeps every alarm-time cue of an occurrence after the previous occurrence's alarm time,
         * so planning the next occurrence when the current one's alarm time comes is always early enough.
         */
        const val MAX_OFFSET_MINUTES = 12 * 60

        private val NAME = Regex("[a-z0-9_-]+")

        fun isValidName(name: String): Boolean = NAME.matches(name)
    }
}

@Serializable
enum class Anchor { ALARM_TIME, DISMISSAL, MISSED }

enum class CueProblem { INVALID_NAME, DUPLICATE_NAME, NEGATIVE_OFFSET, NEEDS_RINGING, OFFSET_TOO_LARGE, INVALID_RETRY_WINDOW }

fun Alarm.cueProblems(cue: Cue): List<CueProblem> = buildList {
    if (!Cue.isValidName(cue.name)) add(CueProblem.INVALID_NAME)
    if (cues.any { it.id != cue.id && it.name == cue.name }) add(CueProblem.DUPLICATE_NAME)
    if (cue.anchor != Anchor.ALARM_TIME && cue.offsetMinutes < 0) add(CueProblem.NEGATIVE_OFFSET)
    if (cue.anchor != Anchor.ALARM_TIME && silent) add(CueProblem.NEEDS_RINGING)
    if (kotlin.math.abs(cue.offsetMinutes) > Cue.MAX_OFFSET_MINUTES) add(CueProblem.OFFSET_TOO_LARGE)
    if (cue.retryWindowMinutes < 1) add(CueProblem.INVALID_RETRY_WINDOW)
}

/** In the order they are sent, as far as it is known: only the ringing tells whether an alarm is dismissed or missed, and when. */
fun Alarm.cuesInOrder(): List<Cue> = cues.sortedWith(compareBy({ it.anchor }, { it.offsetMinutes }))

/** The time of day an alarm-time cue is sent at. */
fun Alarm.cueTime(cue: Cue): LocalTime = time.plusMinutes(cue.offsetMinutes.toLong())

fun Alarm.earlyRingTime(ring: EarlyRing): LocalTime = time.minusMinutes(ring.minutesBefore.toLong())

/** An early ring to add before the others, or as early as there is room for, that rings like the one it precedes. */
fun Alarm.newEarlyRing(): EarlyRing? {
    val first = earlyRings.maxByOrNull { it.minutesBefore }
    val taken = earlyRings.map { it.minutesBefore }
    val latest = minOf((first?.minutesBefore ?: 0) + EarlyRing.DEFAULT_GAP, EarlyRing.MAX_MINUTES)
    val minutes = (latest downTo 1).firstOrNull { it !in taken } ?: return null
    return EarlyRing((earlyRings.maxOfOrNull { it.id } ?: 0) + 1, minutes, first?.options ?: ringingOptions)
}

fun Alarm.isValid(): Boolean = cues.all { cueProblems(it).isEmpty() } && ringingOptions.isValid &&
    earlyRings.all { it.minutesBefore in 1..EarlyRing.MAX_MINUTES && it.options.isValid } &&
    earlyRings.distinctBy { it.minutesBefore }.size == earlyRings.size && earlyRings.distinctBy { it.id }.size == earlyRings.size

object LocalDateSerializer : KSerializer<LocalDate> {
    override val descriptor = PrimitiveSerialDescriptor("LocalDate", PrimitiveKind.STRING)
    override fun serialize(encoder: Encoder, value: LocalDate) = encoder.encodeString(value.toString())
    override fun deserialize(decoder: Decoder): LocalDate = try {
        LocalDate.parse(decoder.decodeString())
    } catch (e: DateTimeParseException) {
        throw SerializationException("Not a date", e)
    }
}

object LocalTimeSerializer : KSerializer<LocalTime> {
    override val descriptor = PrimitiveSerialDescriptor("LocalTime", PrimitiveKind.STRING)
    override fun serialize(encoder: Encoder, value: LocalTime) = encoder.encodeString(value.toString())
    override fun deserialize(decoder: Decoder): LocalTime = try {
        LocalTime.parse(decoder.decodeString())
    } catch (e: DateTimeParseException) {
        throw SerializationException("Not a time", e)
    }
}
