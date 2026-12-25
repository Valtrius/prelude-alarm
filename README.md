# Prelude Alarm

<img src="branding/icon.svg" width="96" alt="Prelude Alarm icon">

Android alarm clock, timer and stopwatch whose alarms can fire Home Assistant automations at offsets before or after they ring, over MQTT.

<p>
  <picture>
    <source media="(prefers-color-scheme: dark)" srcset="docs/screenshots/alarms-dark.png">
    <img src="docs/screenshots/alarms-light.png" width="195" alt="Alarm list">
  </picture>
  <picture>
    <source media="(prefers-color-scheme: dark)" srcset="docs/screenshots/alarm-dark.png">
    <img src="docs/screenshots/alarm-light.png" width="195" alt="Timeline of an alarm, its early rings and its cues">
  </picture>
  <picture>
    <source media="(prefers-color-scheme: dark)" srcset="docs/screenshots/cue-dark.png">
    <img src="docs/screenshots/cue-light.png" width="195" alt="Cue editor">
  </picture>
  <picture>
    <source media="(prefers-color-scheme: dark)" srcset="docs/screenshots/ringing-options-dark.png">
    <img src="docs/screenshots/ringing-options-light.png" width="195" alt="Ringing options of an alarm">
  </picture>
</p>
<p>
  <picture>
    <source media="(prefers-color-scheme: dark)" srcset="docs/screenshots/ringing-dark.png">
    <img src="docs/screenshots/ringing-light.png" width="195" alt="Ringing alarm">
  </picture>
  <picture>
    <source media="(prefers-color-scheme: dark)" srcset="docs/screenshots/early-dismissal-dark.png">
    <img src="docs/screenshots/early-dismissal-light.png" width="195" alt="Alarm dismissed before it rings, with the cues left to send">
  </picture>
  <picture>
    <source media="(prefers-color-scheme: dark)" srcset="docs/screenshots/pause-dark.png">
    <img src="docs/screenshots/pause-light.png" width="195" alt="Repeating alarms paused until a date">
  </picture>
  <picture>
    <source media="(prefers-color-scheme: dark)" srcset="docs/screenshots/timers-dark.png">
    <img src="docs/screenshots/timers-light.png" width="195" alt="Timers">
  </picture>
</p>

## Install

Download the APK of the latest [release](../../releases) and open it on the phone (Android 13 or later). The app then offers new releases as they come out.

On first launch, allow what the alarm list asks for. Disabling battery optimization is what keeps cues on time while the phone sleeps.

## Set up

Each cue is published over MQTT and shows up by itself in Home Assistant, as an event of the phone. An automation triggered on it does the rest. The **?** button of the app's settings repeats these steps.

### 1. Broker, in Home Assistant

1. **Settings › Apps**: install and start **Mosquitto broker**.
2. **Settings › Devices & services**: add the **MQTT** integration it discovers.
3. **Settings › People › Users** (shown in advanced mode, enabled from your profile): create a user for the phone, such as `prelude`. Mosquitto accepts Home Assistant users.

### 2. Phone, in the app's settings

- **Address**: Home Assistant's address on your network, such as `homeassistant.local` or `192.168.1.10`.
- **Port**: `1883`.
- **Username** and **Password**: the user created above.
- **Device name**: how the phone is called in Home Assistant and in MQTT topics. Give each phone its own: two of the same model may start with the same name, and would replace each other in Home Assistant. Changing it later means choosing the cues again in your automations.

The connection is not encrypted. To send cues away from home, reach Home Assistant through a VPN such as Tailscale or WireGuard rather than opening port 1883 to the internet.

Then add a cue to an alarm, for instance `heating` 45 min before alarm time. **Send a test** publishes it at once, and tells why if it fails.

### 3. Automation, in Home Assistant

The phone is listed in **Settings › Devices & services › MQTT**, with an event for each of its cues. In a new automation:

1. Add the trigger **Event received** and choose the cue as its target.
2. Set **Event type** to `sent`. Tests have the type `test`: add it to try the actions for real.
3. Add the actions.

- Cues of the same name share one event, so one automation serves them all.
- A cue can rarely arrive twice: prefer actions that are harmless when repeated, like `turn_on` rather than `toggle`.
- A cue sent **If missed** lets Home Assistant take over when nobody stops the alarm, for instance by turning on every light.
- A pinned timer can send a cue when it ends: add it with the pencil of the timer.
- Cues are also sent away from home. For an action meant for home only, add a condition on the phone's presence.
- A cue that is no longer used disappears from Home Assistant, and comes back under the same name if you add it again.

### Tell the phone that you are up

An alarm with a **wake-up check**, in its ringing options, asks whether you are up some minutes after you dismiss it, and rings again without an answer. It also adds an **I'm up** button to the phone in Home Assistant. An automation that presses it spares you the question:

```yaml
alias: "Prelude: up"
triggers:
  - trigger: state
    entity_id: binary_sensor.bathroom_motion
    to: "on"
actions:
  - action: button.press
    target:
      entity_id: button.pixel_i_m_up
```

It needs no condition on the time: the button only counts from the alarm's own time, not its early rings, until the check ends. It never stops an alarm that rings or is still to ring.

### Without the event

To use the MQTT message itself, for instance to read the label of the alarm or timer, or when Home Assistant has no **Event received** trigger, trigger on the topic `prelude/<device>/<cue name>`. **Home Assistant automation**, in the cue editor, gives an automation to copy: in Home Assistant, create an automation, open **⋮ › Edit in YAML**, paste it and add its actions.

```yaml
alias: "Prelude: heating"
triggers:
  - trigger: mqtt
    topic: prelude/pixel/heating
conditions:
  - condition: template
    value_template: "{{ not trigger.payload_json.test }}"
actions:
  - action: climate.turn_on
    target:
      entity_id: climate.living_room
```

The condition ignores tests: they show up in the automation's traces without running its actions.

The payload is available as `trigger.payload_json`:

| Field | |
| --- | --- |
| `event_type` | `sent`, or `test` for a test |
| `id` | Unique per sending, the same on a duplicate delivery |
| `alarm` | Label of the alarm or timer |
| `cue` | Cue name |
| `scheduled_at` | Time the cue was due, such as `2026-12-21T06:15:00+01:00` |
| `test` | `true` for a test |

## Set alarms by voice

Prelude Alarm sets and cancels the alarms and starts the timers that an assistant, or another app such as Tasker, asks the phone for. The first time, choose it, then **Always**. An alarm you already have at that time and on those days is turned on with its cues, rather than doubled. Cancelling an alarm that repeats only skips its next occurrence.

Gemini [chooses the clock app itself](https://support.google.com/gemini/answer/15235441): Google's Clock whenever it is enabled, or the manufacturer's on some brands, such as Samsung and Xiaomi. In the first case, disable Clock in the phone's settings, after moving its alarms to Prelude Alarm.

## Contribute

Requires JDK 17 and the Android SDK.

```sh
./gradlew testDebugUnitTest lint   # tests and lint
./gradlew installDebug             # install on a connected device or emulator
./gradlew connectedDebugAndroidTest && scripts/test-reboot.sh   # ringing tests, on an emulator
```

Before a release, `scripts/screenshots.sh` refreshes the screenshots above from a running emulator. It erases the debug app's data on it.

Pushing a `1.2.3` tag builds a signed APK and publishes it as a GitHub release. A `1.2.3-rc1` tag publishes a pre-release, which the app offers on its beta channel. The workflow needs the secrets `ANDROID_RELEASE_KEYSTORE_B64`, `ANDROID_RELEASE_KEYSTORE_PASSWORD`, `ANDROID_RELEASE_KEY_ALIAS` and `ANDROID_RELEASE_KEY_PASSWORD`.

The domain vocabulary is described in [GLOSSARY.md](GLOSSARY.md).

## License

Copyright 2026 Valtrius, under the [Apache License 2.0](LICENSE).
