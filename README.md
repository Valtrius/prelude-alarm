# Prelude Alarm

<img src="branding/icon.svg" width="96" alt="Prelude Alarm icon">

Android alarm clock, timer and stopwatch whose alarms can fire Home Assistant automations at offsets before or after they ring, over MQTT.

<p>
  <picture>
    <source media="(prefers-color-scheme: dark)" srcset="docs/screenshots/alarms-dark.png">
    <img src="docs/screenshots/alarms-light.png" width="200" alt="Alarm list">
  </picture>
  <picture>
    <source media="(prefers-color-scheme: dark)" srcset="docs/screenshots/alarm-dark.png">
    <img src="docs/screenshots/alarm-light.png" width="200" alt="Cues of an alarm">
  </picture>
  <picture>
    <source media="(prefers-color-scheme: dark)" srcset="docs/screenshots/cue-dark.png">
    <img src="docs/screenshots/cue-light.png" width="200" alt="Cue editor">
  </picture>
  <picture>
    <source media="(prefers-color-scheme: dark)" srcset="docs/screenshots/ringing-dark.png">
    <img src="docs/screenshots/ringing-light.png" width="200" alt="Ringing alarm">
  </picture>
  <picture>
    <source media="(prefers-color-scheme: dark)" srcset="docs/screenshots/timers-dark.png">
    <img src="docs/screenshots/timers-light.png" width="200" alt="Timers">
  </picture>
</p>
<p>
  <picture>
    <source media="(prefers-color-scheme: dark)" srcset="docs/screenshots/ringing-landscape-dark.png">
    <img src="docs/screenshots/ringing-landscape-light.png" width="436" alt="Ringing alarm in landscape">
  </picture>
</p>

## Install

Download the APK of the latest [release](../../releases) and open it on the phone (Android 13 or later). The app then offers new releases as they come out.

On first launch, allow what the alarm list asks for. Disabling battery optimization is what keeps cues on time while the phone sleeps.

## Set up

Each cue is published over MQTT to the topic `prelude/<device>/<cue name>`, and a Home Assistant automation triggered on that topic does the rest. The **?** button of the app's settings repeats these steps.

### 1. Broker, in Home Assistant

1. **Settings › Apps**: install and start **Mosquitto broker**.
2. **Settings › Devices & services**: add the **MQTT** integration it discovers.
3. **Settings › People › Users** (shown in advanced mode, enabled from your profile): create a user for the phone, such as `prelude`. Mosquitto accepts Home Assistant users.

### 2. Phone, in the app's settings

- **Address**: Home Assistant's address on your network, such as `homeassistant.local` or `192.168.1.10`.
- **Port**: `1883`.
- **Username** and **Password**: the user created above.
- **Device name**: the `<device>` part of topics, set from the phone's name.

The connection is not encrypted. To send cues away from home, reach Home Assistant through a VPN such as Tailscale or WireGuard rather than opening port 1883 to the internet.

Then add a cue to an alarm, for instance `heating` 45 min before alarm time. The send button next to the cue publishes it at once as a test, and tells why if it fails.

### 3. Automation, in Home Assistant

In the cue editor, **Home Assistant automation** gives an automation to copy. In Home Assistant, create an automation, open **⋮ › Edit in YAML**, paste it and add its actions:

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

- The condition ignores tests: they show up in the automation's traces without running its actions. Remove the condition to try the actions for real.
- Alarms with a cue of the same name publish on the same topic, so one automation serves them all.
- A cue can rarely arrive twice: prefer actions that are harmless when repeated, like `turn_on` rather than `toggle`.
- Cues are also sent away from home. For an action meant for home only, add a condition on the phone's presence.

The payload is available as `trigger.payload_json`:

| Field | |
| --- | --- |
| `id` | Unique per sending, the same on a duplicate delivery |
| `alarm` | Alarm label |
| `cue` | Cue name |
| `scheduled_at` | Time the cue was due, such as `2026-12-21T06:15:00+01:00` |
| `test` | `true` for a test |

## Contribute

Requires JDK 17 and the Android SDK.

```sh
./gradlew testDebugUnitTest lint   # tests and lint
./gradlew installDebug             # install on a connected device or emulator
```

Before a release, `scripts/screenshots.sh` refreshes the screenshots above from a running emulator. It erases the debug app's data on it.

Pushing a `1.2.3` tag builds a signed APK and publishes it as a GitHub release. A `1.2.3-rc1` tag publishes a pre-release, which the app offers on its beta channel. The workflow needs the secrets `ANDROID_RELEASE_KEYSTORE_B64`, `ANDROID_RELEASE_KEYSTORE_PASSWORD`, `ANDROID_RELEASE_KEY_ALIAS` and `ANDROID_RELEASE_KEY_PASSWORD`.

The domain vocabulary is described in [GLOSSARY.md](GLOSSARY.md).
