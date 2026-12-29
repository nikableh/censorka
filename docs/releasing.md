# Releasing

A tag named `v<versionName>` starts [the release workflow](../.github/workflows/release.yml). It builds the Play bundle and the F-Droid APK from that commit, checks them, attests them and publishes a GitHub release with both files and the R8 mapping. The release is titled with the tag, and its text is the changelog of that version code. The workflow does not touch Google Play. That part is done in Play Console, in the user's Chrome, once the GitHub release is out.

1. Raise `versionCode` and `versionName` in `androidApp/build.gradle.kts`. They stay literals, so F-Droid's update checker can read them
2. Add `fastlane/metadata/android/en-US/changelogs/<versionCode>.txt`, in English and at most 500 characters
3. Freeze the formats this release writes, unless `shared/src/commonTest/fixtures/released` has them already. Copy `draft-encoded.json` from the folder above it to `released/draft-<version>.json` and `settings-encoded.json` to `released/settings-<version>.json`, with the `formatVersion` in each. Never change a file that is there. The release check fails without them
4. Install the last released APK on an emulator, make a draft in it and change some settings. Install the new build over it and check that the draft opens and the settings are still there
5. Retake [the store pictures](#store-pictures) and look at every one that changed. Correct the store texts if the release makes them wrong
6. Commit, tag and push the tag
7. When the workflow has finished and the GitHub release has its files, [release it in Play Console](#google-play)

## Google Play

An agent can do this with Claude in Chrome, where the user is signed in to Play Console. The user signs in, accepts any terms and answers any new declaration.

1. Download the bundle from the GitHub release into `build/play` in the checkout, so that what Play gets is what GitHub published:

   ```sh
   gh release download v<version> --pattern "*.aab" --dir build/play
   ```

2. List what changed in the store texts and pictures since the last release on Play:

   ```sh
   git diff --stat v<last version> v<version> -- fastlane/metadata/android/en-US
   ```

3. Under Test and release, open the track. It is Closed testing - Alpha until Google grants production access. Create a release, upload the bundle and paste the changelog between the `en-US` tags of the release notes
4. Check that Play shows the new version code and name, and read every warning. Save the release, but do not send it yet
5. Under Store listings, replace the texts and pictures from step 2, the foldable ones included. Pictures keep the order of their numbers. Save
6. Under Publishing overview, check that the list holds this release and these listing changes and nothing else
7. Tell the user the version, the track, the changes and any warnings, and wait for a yes. Then send the changes for review. With managed publishing off, they go public as soon as Google approves them

Claude in Chrome uploads at most 10 MB at a time. The 1.1.0 bundle has 8.9 MB. The user has to choose a larger one in the file dialog.

## Store pictures

```sh
./gradlew :androidApp:assembleDev
python scripts/store_screenshots.py
```

The script starts its own emulator, draws the redactions on `docs/images/parcel.jpg` and takes the 17 pictures in `fastlane/metadata/android/en-US/images`, always in the light theme. A phone picture is the screen of a Pixel 9 in a drawn frame with a camera hole. The foldable and tablet ones are the screen alone. A picture that shows the same as before keeps its file. A full run takes about 15 minutes. Give names such as `phoneScreenshots/3_ruler` to take only those. It needs Python with Pillow (`pip install pillow`) and the emulator `Medium_Phone_API_37.0`, or another one named in `--avd` whose system has the Pixel 9 cutout overlays. It finds buttons by their English labels, so a renamed or moved button has to be changed in the script too.

It uses the dev build, which is the release build under another id, because the release build has no key on this computer.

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
