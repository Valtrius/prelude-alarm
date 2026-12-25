package com.preludealarm.android.model

import com.preludealarm.android.delivery.SendFailure
import kotlinx.serialization.Serializable
import java.time.LocalDate

/** Everything the app schedules, persisted as one document so every change is atomic. */
@Serializable
data class SchedulerState(
    val alarms: List<Alarm> = emptyList(),
    val activations: List<Activation> = emptyList(),
    /** The next occurrence of each alarm that is on, planned but whose alarm time has not come yet. */
    val occurrences: List<Occurrence> = emptyList(),
    val rings: List<Ring> = emptyList(),
    val jobs: List<CueJob> = emptyList(),
    /** Only one at a time, since it is about the user rather than the alarm. */
    val wakeUpCheck: WakeUpCheck? = null,
    val lastId: Long = 0,
    /** The resume date given to every repeating alarm at once. */
    @Serializable(with = LocalDateSerializer::class)
    val resumeOn: LocalDate? = null,
) {
    fun alarm(id: Long): Alarm? = alarms.firstOrNull { it.id == id }
    fun activation(alarmId: Long): Activation? = activations.firstOrNull { it.alarmId == alarmId }
    fun occurrence(alarmId: Long): Occurrence? = occurrences.firstOrNull { it.alarmId == alarmId }
    fun ring(alarmId: Long): Ring? = rings.firstOrNull { it.alarmId == alarmId }

    /** The one the phone sounds for: the last to have started, over those that still ring with it. */
    val ringing: Ring? get() = rings.lastOrNull { it.state == RingState.RINGING }

    /** When the pause of every alarm ends; null once it is over, or once each alarm was resumed on its own. */
    fun pausedUntil(today: LocalDate): LocalDate? =
        resumeOn?.takeIf { it > today && activations.any { activation -> activation.resumeOn == it } }

    /** When the phone next rings for an alarm, whether at its time or after a snooze. */
    val nextRingAt: Long?
        get() = (alarms.mapNotNull { ringsAt(it.id) } + rings.filter { it.state == RingState.SNOOZED }.map { it.at }).minOrNull()

    /** When the next occurrence of an alarm first rings; null if none is planned or if the alarm is silent. */
    fun ringsAt(alarmId: Long): Long? =
        if (alarm(alarmId)?.silent == false) earlyRingsLeft(alarmId).firstOrNull()?.second ?: occurrence(alarmId)?.alarmTime else null

    /** The early rings still to come of an alarm's next occurrence, with their times, in order. */
    fun earlyRingsLeft(alarmId: Long): List<Pair<EarlyRing, Long>> {
        val occurrence = occurrence(alarmId) ?: return emptyList()
        return alarm(alarmId)?.activeEarlyRings.orEmpty()
            .map { it to occurrence.timeOf(it) }
            .filter { (_, at) -> at > occurrence.earlyRingsAfter }
    }

    fun ringingOptions(ring: Ring): RingingOptions? {
        val alarm = alarm(ring.alarmId) ?: return null
        return if (ring.earlyRingId == null) alarm.ringingOptions else alarm.earlyRings.firstOrNull { it.id == ring.earlyRingId }?.options
    }
}

@Serializable
data class Occurrence(
    val alarmId: Long,
    @Serializable(with = LocalDateSerializer::class)
    val date: LocalDate,
    val alarmTime: Long,
    /** False when the occurrence was scheduled after its occurrence start: it rings but sends no cue. */
    val cuesEnabled: Boolean,
    /** When it was planned. An earlier current time means that the clock was set back since. */
    val plannedAt: Long = 0,
    /** Early rings up to this moment are over. */
    val earlyRingsAfter: Long = plannedAt,
) {
    fun timeOf(ring: EarlyRing): Long = alarmTime - ring.minutesBefore * 60_000L
}

/** An occurrence that is ringing or snoozed. */
@Serializable
data class Ring(
    val alarmId: Long,
    val alarmTime: Long,
    /** Also false for an early ring. */
    val cuesEnabled: Boolean,
    val state: RingState,
    /** When it started ringing, or when the snooze ends. */
    val at: Long,
    /** When it first rang since its last dismissal, before any snooze. */
    val since: Long = at,
    /** The early ring it is, if it is one. */
    val earlyRingId: Long? = null,
    /** It rings again after a dismissal, whose cues were already sent. */
    val dismissedBefore: Boolean = false,
) {
    val isEarly: Boolean get() = earlyRingId != null
}

@Serializable
enum class RingState { RINGING, SNOOZED }

/** A dismissed occurrence that rings again unless the user confirms that they are up. */
@Serializable
data class WakeUpCheck(
    val alarmId: Long,
    val alarmTime: Long,
    val askAt: Long,
    val ringsAt: Long,
    val asked: Boolean = false,
    /** When the alarm began to ring: the user was not up before. */
    val since: Long = alarmTime,
    /** Why Home Assistant cannot be heard. */
    val failure: SendFailure? = null,
    val cuesEnabled: Boolean = true,
)

/** A cue of a planned, dismissed or missed occurrence, or of a timer that ended, waiting for its time or for the broker. */
@Serializable
data class CueJob(
    /** Also the published message id, kept across retries so automations can drop duplicates. */
    val id: String,
    /** [NO_ALARM] for a timer, whose end and label stand for those of an alarm. */
    val alarmId: Long,
    val occurrenceAlarmTime: Long,
    val alarmLabel: String,
    val cueName: String,
    val fireAt: Long,
    val deadline: Long,
    val attempts: Int = 0,
    val nextAttemptAt: Long = fireAt,
    /** Why the last attempt failed. */
    val failure: SendFailure? = null,
) {
    companion object {
        const val NO_ALARM = 0L
    }
}
