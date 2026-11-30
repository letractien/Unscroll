# Unscroll

Unscroll is an Android app that limits the time you spend in apps you choose. When a limit is reached it shows a break screen with one complete, ready-to-use English / Traditional Chinese sentence to read, listen to and save, so the interruption becomes a small learning moment.

* Package: `com.oryvii.unscroll` | minSdk 26 | targetSdk 36 | Kotlin, Jetpack Compose, Room, Java 17
* Everything stays on the device; there is no account and no network use (see [Privacy policy](docs/PRIVACY_POLICY.md)).

## Features

* **Limits per app:** daily quota, per-period quotas (sessions or hourly), blocked time windows, enabled days, optional redirect app, timed pauses.
* **Earn time:** time spent in a study app earns time for other apps, by rate or by milestone.
* **Auto-resume:** a paused limit turns itself back on after a chosen delay.
* **Language learning:** a production-first Traditional Chinese drill: think and say before choices appear, then change one detail to make a new sentence. All sentences live in data files, not in code.
* **Low power:** the monitor sleeps while the screen is off and reads only new usage events.

## Build and test

```bash
./gradlew :app:assembleDebug            # debug build (runs Compose much slower than release)
./gradlew :app:assembleBenchmark        # release-optimised, debug-signed: use it to judge smoothness and energy
./gradlew :app:testDebugUnitTest        # unit tests
./gradlew :app:lintDebug                # lint
./gradlew :app:assembleRelease          # minified release (no signing config yet)
```

Instrumented tests (`LimitPersistenceTest`, `MigrationTest`) need a device or emulator: `./gradlew :app:connectedDebugAndroidTest`.

After installing, grant Usage Access, Display over other apps and notifications when the dashboard asks. The app does not ask for a battery-optimisation exemption.

## Documentation

| Document | Contents |
| :--- | :--- |
| [Architecture](docs/ARCHITECTURE.md) | Lifecycle, database, limit logic, blocking, formulas, permissions |
| [Usage scanning](docs/USAGE_SCANNING.md) | How the monitor reads usage events while staying cheap on battery |
| [Earned time and auto-resume](docs/EARNED_TIME_AND_AUTO_RESUME.md) | Reward rules and automatic re-enabling of limits |
| [Learning content](docs/LEARNING_CONTENT.md) | Data file formats, content rules, review algorithm, how to add sentences or languages |
| [Traditional Chinese curriculum](docs/TRADITIONAL_CHINESE_CURRICULUM.md) | The 8 beginner lessons rebuilt from the two source PDFs and the reflex–application flow |
| [On-device test plan](docs/ON_DEVICE_TEST_PLAN.md) | Manual checks to run on a real phone, and the pre-upload checklist |
| [Privacy policy](docs/PRIVACY_POLICY.md) | What the app accesses and stores |
| [Play Console declarations](docs/PLAY_CONSOLE_DECLARATIONS.md) | Ready answers for the store forms |
| [`battery_drain_check.sh`](docs/battery_drain_check.sh) | Script that measures real battery drain over adb |
