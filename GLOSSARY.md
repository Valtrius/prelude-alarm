# Prelude Alarm

An Android clock whose alarms drive Home Assistant automations.

## Alarms

**Alarm**:
A time of day, with optional repeat days or a date, at which the phone rings and can be snoozed or dismissed.

**Silent alarm**:
An alarm that never rings and cannot be snoozed or dismissed; it exists only to carry cues.
_Avoid_: Schedule, routine

**Occurrence**:
One dated instance of an alarm, such as Monday's 07:30 of the "Work" alarm.
_Avoid_: Instance, ring

**Activation**:
What makes an alarm on, with what the user decided for its occurrences to come: those skipped, the one dismissed before it rang, and the one at a changed time. An alarm that is off has none; its settings do not depend on it.
_Avoid_: Enabled flag, status

**Skipped occurrence**:
An occurrence the user paused ahead of time; it neither rings nor sends cues.

**Changed time**:
The alarm time of the next occurrence only, instead of the usual one. Its cues and early rings follow.
_Avoid_: Exception, override

**Early ring**:
A ringing at an offset before the alarm time of an occurrence, with its own ringing options. Stopping it is not a dismissal: what follows still rings, no cue is sent and no wake-up check begins. Once the occurrence is dismissed, skipped or turned off, its early rings are too.
_Avoid_: Secondary alarm, pre-alarm

**Missed occurrence**:
An occurrence that ended without being dismissed, because it stopped ringing on its own or its time passed while the phone was off.

**Dismissal**:
The user ending an occurrence, when it rings or shortly before if they are already up.

**Wake-up check**:
What follows the dismissal of an alarm that has one: after a delay, the user is asked whether they are up, and the occurrence rings again if they do not answer. It is about the user, so there is only one at a time, whatever the number of alarms.
_Avoid_: Fallback, confirmation alarm

**Confirmation**:
The user being known to be up, which ends the wake-up check. It never dismisses or cancels an alarm.

## Timers

**Timer**:
A countdown of a chosen duration that rings when it ends. It is independent from alarms, gives way to one that rings at the same time, and carries no cues but the one it may send when it ends.
_Avoid_: Countdown

**Finished timer**:
A timer that stopped ringing on its own, without being stopped by the user.

**Recent timer**:
The duration, name, cue and sound of a timer started lately, offered to start it again. Two with the same ones are the same.

**Pinned timer**:
A timer to start again that stays until the user unpins it, and is where a cue or a sound is given to a timer. It remains the same one whatever is changed about it. The timers already started from it keep the duration, cue and sound they started with.
_Avoid_: Preset, favorite

## Ringing

**Ringing**:
The one occurrence or timer the phone sounds for at a given moment. It is a new one after a snooze or an added minute. An occurrence that starts while others ring takes over the sound, and they are snoozed or dismissed with it.
_Avoid_: Alert

## Stopwatch

**Lap**:
The time between two marks set while the stopwatch runs, the first one from its start.
_Avoid_: Split

## Cues

**Cue**:
A message the phone publishes to Home Assistant at an offset from an anchor of an occurrence, or when a timer ends. Its name designates a Home Assistant action and may be shared by several alarms and timers.
_Avoid_: Trigger (reserved for Home Assistant automation triggers), event, action, hook

**Anchor**:
The moment of an occurrence a cue's offset is measured from: its alarm time, its dismissal, or when it stops ringing on its own if it is missed.

**Alarm time**:
The scheduled time of an occurrence, whether or not it rings; snoozing does not move it.
_Avoid_: Ring, ring time

**Occurrence start**:
The earliest of an occurrence's alarm time and the times of its alarm-time cues.
_Avoid_: First cue

**Retry window**:
How long after its scheduled time a cue may still be published, whatever delayed it, before it is dropped.
