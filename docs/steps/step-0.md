# Step 0 — Project skeleton

Status: **done** (2026-12-16)

## Goal (from PLAN.md)

`./gradlew build` passes, CI is green on the first push, and both the Android and the desktop app open a "Hello OpenSound" screen.

## Changes to PLAN.md's Step 0 (owner waived approval; recorded here)

1. **Only the modules this step needs:** `core/protocol`, `app/android` and `app/desktop`. The other modules are created in the step that first puts code in them. `core/protocol` exists with no sources so the KMP + Android-library build setup is proven now.
2. **No `build-logic` convention plugins yet.** Three modules share nothing worth a plugin; `libs.versions.toml` pins versions and the root `subprojects {}` block applies ktlint and detekt. Add `build-logic` when a fourth module repeats the same setup (about Steps 4–5).
3. **Step 0.5 (capture) can run in parallel.** It only needs the owner's phone and headphones. Step 1 stays blocked on it.

## Decisions

| Item | Value | Why |
| --- | --- | --- |
| Package / applicationId | `io.github.tanvirnibir.opensound` | Owner-controlled namespace, no Sony name |
| `minSdk` | 26 | Adaptive icons, simpler Bluetooth/foreground-service code |
| `compileSdk` | 37.1 | Compose 1.13.0 AAR metadata requires ≥ 37.1 (`checkDebugAarMetadata` failure) |
| `targetSdk` | 37 | Latest stable API level |
| Desktop Compose deps | `material3` only (no `compose.desktop.currentOs`) | `currentOs` is deprecated in CMP 1.13.0; the plugin's message says the artifacts now ship binaries for every desktop OS |

## New dependencies

| Dependency | Why |
| --- | --- |
| `androidx.activity:activity-compose` | `setContent {}` for the Android Compose entry point |
| `org.jetbrains.compose.material3:material3` | Material 3 UI on Android and desktop (pulls in ui + foundation) |
| `org.jetbrains.kotlin:kotlin-test` (core/protocol `commonTest`) | Test framework for the codec tests from Step 1 |
| ktlint Gradle plugin, detekt | Lint/format gates required by PLAN.md |

## Verified facts

| Fact | Value | Source (checked 2026-12-16) |
| --- | --- | --- |
| Kotlin | 2.5.0 | repo1.maven.org `kotlin-gradle-plugin/maven-metadata.xml` `<release>` |
| Compose Multiplatform | 1.13.0 (material3 1.13.0) | repo1.maven.org `compose-gradle-plugin`, `compose/material3` metadata |
| AGP | 9.5.3 | dl.google.com `com/android/tools/build/gradle/maven-metadata.xml` (latest non-preview) |
| Gradle | 9.9.4 | services.gradle.org/versions/current |
| androidx.activity | 1.13.0 | dl.google.com `androidx/activity/activity-compose` metadata |
| ktlint Gradle plugin | 15.0.1 | plugins.gradle.org metadata |
| detekt | 1.23.8 (2.0 is alpha only) | plugins.gradle.org metadata |
| actions/checkout, setup-java, gradle/actions | v7, v6, v6 | GitHub latest releases |
| Compatibility of the above | works together | `./gradlew check` green locally |

## Known warnings (not from our code)

`./gradlew --warning-mode all` shows two Gradle deprecations (`Configuration.setVisible`, `ReportingExtension.file`). The stack traces point into `io.gitlab.arturbosch.detekt.DetektPlugin` 1.23.8, the latest stable detekt. They go away when detekt 2.0 is stable; nothing to fix on our side.

## Tests

No logic yet, so no unit tests. Real tests start in Step 1. `./gradlew check` runs ktlint, detekt and Android Lint (0 issues).

## Done when

- [x] `./gradlew build` green locally, Android Lint "No issues found".
- [x] Desktop app shows "Hello OpenSound" (macOS, verified by screenshot).
- [x] Android app shows "Hello OpenSound" (Pixel 10a emulator, API 37, verified by screenshot).
- [x] CI green on the `step-0` PR (`./gradlew build` on ubuntu-latest).

## You test

Nothing hardware-related in this step. Optional: `./gradlew :app:android:installDebug` on your phone.
