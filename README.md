# OpenSound

Control Sony headphones from any device, with no account, no tracking and automations Sony's app doesn't have.

OpenSound is an open-source Kotlin Multiplatform companion app for Sony headphones (Android and desktop), built first for the WH-ULT900N. It isn't affiliated with Sony.

**Status:** early development, Step 0 of [PLAN.md](PLAN.md). Nothing talks to headphones yet.

## Build

Requires JDK 21 and the Android SDK (`sdk.dir` in `local.properties`).

```sh
./gradlew check                          # build, tests, ktlint, detekt, Android Lint
./gradlew :app:desktop:run               # desktop app
./gradlew :app:android:installDebug      # Android app on a connected device/emulator
```

## Modules

| Module | Purpose |
| --- | --- |
| `core/protocol` | Sony MDR packet framing, commands, parsers. Pure Kotlin, no I/O. |
| `app/android` | Android app |
| `app/desktop` | Compose Desktop app |

More modules arrive with the steps that need them (see [PLAN.md](PLAN.md)).

## License

[MIT](LICENSE)
