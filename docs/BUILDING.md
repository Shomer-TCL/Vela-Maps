# Building and running Vela

To install the app, use the Obtainium or F-Droid badge on the [README](../README.md) or an
APK from [Releases](https://github.com/PimpinPumpkin/Vela/releases). This page is for building
from source.

## Build and run

Standard Android toolchain (JDK 17; the Gradle wrapper fetches Gradle 9.8.0 and AGP 9.4.1).

Six prebuilt runtime files are not in git. The fork's setup script fetches them from the
upstream infrastructure releases and checks each file against its pinned digest.

~~~bash
bash scripts/fetch-e2e-runtimes.sh
~~~

```bash
# debug build (compile check / local install)
./gradlew :app:assembleDebug

# the build that goes on a phone (R8 and resource shrinking).
# A debug build drops frames on the map and reads as a performance bug.
./gradlew :app:assembleRelease

# unit tests for the pure logic in :core (parsers, nav engine, routing, the name rules)
./gradlew :core:test
```

Release signing comes from environment variables (`VELA_KEYSTORE_PATH`,
`VELA_KEYSTORE_PASSWORD`, `VELA_KEY_ALIAS`). Without them a local build is signed with the
debug keystore, so `adb install` still works. Do not hand out a local build with a
`-PappVersionCode` above the release line: the next real release then looks like a downgrade.
`-PappId=app.vela.dev` builds a copy that installs beside the real app.

## What this fork's CI does

The only workflow is [Vela Maps emulator E2E](../.github/workflows/android-e2e.yml). Run
it from Actions when needed. A push to main also runs it when that workflow file changes,
not on ordinary commits. The job assembles a debug APK, installs it on a fresh Android 9
x86_64 emulator, completes No Google onboarding, and checks the Privacy UI and persisted
choice after restarting the app process. The emulator has no active default network.
This test doesn't validate online providers, routing data, or physical hardware.

Signing and publication are manual. No nightly or stable promotion, F-Droid or Pages
publish, map catalog or feed bake, or translation merge runs on this fork. Historical
workflow definitions remain in Git history; the [upstream release chapter](book/12-releases.md)
describes policies that are not active here. Existing published assets are unchanged.

## Architecture

Two Gradle modules. `:core` has no interface code: the models, the requests to Google and
their parsers, the open routers and the on-phone router, the navigation engine, and the remote
settings. `:app` is the Compose interface over MapLibre. `core/data/MapDataSource` is the seam
between them. The module tree is in [`SPEC.md`](../SPEC.md) section 2.

Toolchain: JDK 17, Gradle 9.8, AGP 9.4, Kotlin 2.4. The app compiles against SDK 37, targets
35 and runs on Android 8 (SDK 26) and up.
