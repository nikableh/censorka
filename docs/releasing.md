# Releasing

A tag named `v<versionName>` starts [the release workflow](../.github/workflows/release.yml). It builds the Play bundle and the F-Droid APK from that commit, checks them, attests them and publishes a GitHub release with both files and the R8 mapping. The release is titled with the tag, and its text is the changelog of that version code. Uploading the bundle to Play is done by hand.

1. Raise `versionCode` and `versionName` in `androidApp/build.gradle.kts`. They stay literals, so F-Droid's update checker can read them
2. Add `fastlane/metadata/android/en-US/changelogs/<versionCode>.txt`, in English and at most 500 characters
3. Freeze the formats this release writes, unless `shared/src/commonTest/fixtures/released` has them already. Copy `draft-encoded.json` from the folder above it to `released/draft-<version>.json` and `settings-encoded.json` to `released/settings-<version>.json`, with the `formatVersion` in each. Never change a file that is there. The release check fails without them
4. Install the last released APK on an emulator, make a draft in it and change some settings. Install the new build over it and check that the draft opens and the settings are still there
5. Commit, tag and push the tag

## One-time setup

One key signs both stores' builds, see [architecture.md, Play and F-Droid](architecture.md#play-and-f-droid). It cannot be replaced later without breaking updates, so keep a backup outside the repository. `keytool` asks for a password:

```sh
keytool -genkeypair -v -storetype PKCS12 -keystore release.p12 -alias censorka -keyalg RSA -keysize 4096 -validity 18250
keytool -list -v -keystore release.p12 -alias censorka
```

The workflow reads these from the repository's Actions settings:

| Name | Type | Contents |
|---|---|---|
| `CENSORKA_KEYSTORE_BASE64` | Secret | `release.p12`, base64 encoded |
| `CENSORKA_KEYSTORE_PASSWORD` | Secret | The password |
| `CENSORKA_CERT_SHA256` | Variable | The certificate's SHA-256 fingerprint from the second command |

In Play App Signing, choose "Change key" and upload this key before any release reaches open testing or production.

## A signed build on this computer

Set `CENSORKA_KEYSTORE_FILE`, `CENSORKA_KEYSTORE_PASSWORD` and `CENSORKA_KEY_ALIAS`, and `ANDROID_HOME` for the check, then run:

```sh
./gradlew :androidApp:bundleRelease :androidApp:assembleRelease --no-configuration-cache
python scripts/check_release.py v1.0.0 <fingerprint> androidApp/build/outputs/apk/release/androidApp-release.apk androidApp/build/outputs/bundle/release/androidApp-release.aab
```

Without those variables the release build is unsigned. `--no-configuration-cache` keeps the password out of Gradle's cache on disk.

## Baseline Profile

Run this with one phone or emulator on API 33 or later connected. It deletes Censorka's data on that device and replaces the files in `androidApp/src/main/generated/baselineProfiles`:

```sh
./gradlew :androidApp:generateBaselineProfile
```

On Windows run it from a folder whose full path has at most 50 characters, not from a worktree under `.claude`. The recorded files get names too long for `adb` in a deeper one, and Gradle then reports success and leaves the old profile in place. Check that git shows both files changed

Startup timings come from a physical phone:

```sh
./gradlew :baselineprofile:connectedBenchmarkReleaseAndroidTest
```

An emulator refuses to run them without `-Pandroid.testInstrumentationRunnerArguments.androidx.benchmark.suppressErrors=EMULATOR`, and its numbers only show that the benchmark works.
