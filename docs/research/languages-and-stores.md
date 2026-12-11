# Language switching and store-specific builds

Researched 2026-12-10 for a Compose-only app with target SDK 37. Sources are official Android, Google Play and F-Droid docs first, plus the F-Droid scanner source and Google Maven metadata.

How to read the dates:

- A developer.android.com date is the page's "Last updated" footer as read on 2026-12-10. Many pages share the footer 2026-12-03 or 2026-12-04, which may be a site rebuild rather than a content edit.
- support.google.com help pages show no date. They are marked "undated, read 2026-12-10".
- f-droid.org doc pages show no date. The date given is the last commit to that page's source in the fdroid-website repository, which can be a translation or formatting commit.
- Items marked "inference" are my conclusions from the cited page, not statements the source makes.

## Question 1: language switching

### Ranked recommendations

1. **Turn on `androidResources { generateLocaleConfig = true }` and add `res/resources.properties` with `unqualifiedResLocale=en`.** This is Google's recommended way to put the app in the system per-app language list on Android 13 and up, and it needs no XML. AGP builds the list from the `values-*` folders of the app and its libraries. Sources: [Per-app language preferences](https://developer.android.com/guide/topics/resources/app-languages) (2026-12-03), [Android 14 features](https://developer.android.com/about/versions/14/features) (2026-12-04).
2. **Set `localeFilters` to exactly the shipped languages: `en`, `ru`, `uk`, `sr`, `b+sr+Latn`.** Inference: AGP builds the list from library resources too, so without a filter the list may claim languages that only Material or AndroidX translate. The page does not say whether external AARs count or whether the generator respects `localeFilters`, so check that the generated config has exactly five entries. `localeFilters` replaces the deprecated `resourceConfigurations`. Source: [Multilingual support](https://developer.android.com/guide/topics/resources/multilingual-support) (2026-12-03).
3. **Ship an in-app "Language" row anyway, backed by the framework `LocaleManager`, not a custom setting.** The platform APIs sync with the system settings entry, persist the choice and back it up. Google lists an in-app picker as optional, but the system entry is two levels deep in Settings and most users will not find it. Source: [Per-app language preferences](https://developer.android.com/guide/topics/resources/app-languages) (2026-12-03).
4. **Decide the picker below API 33 by minSdk.** With minSdk 33 or higher, call `LocaleManager` directly and skip AppCompat. With a lower minSdk, either hide the row below API 33 so the app follows the system language there, or add AppCompat 1.8.0 and host Compose in `AppCompatActivity`. Google's Compose sample uses `AppCompatDelegate` and states that `setApplicationLocales` does nothing unless the activity extends `AppCompatActivity`. Sources: [Per-app language preferences](https://developer.android.com/guide/topics/resources/app-languages) (2026-12-03), [AppCompat releases](https://developer.android.com/jetpack/androidx/releases/appcompat) (1.8.0, 2026-08-12).
5. **In the Play build, set `bundle { language { enableSplit = false } }`.** With language splits on, Play installs language resources based on the system language. An app that changes language inside the app must turn splits off or download languages on demand, or it can crash on missing resources. Google's own help page tells users that an app language change may not apply without a network connection. For an offline app with five small string sets this setting is the only sane choice. Sources: [Configure the base module](https://developer.android.com/guide/app-bundle/configure-base) (2026-12-01), [Change app language on your Android phone](https://support.google.com/android/answer/12395118) (undated, read 2026-12-10).
6. **Ship Serbian as `values-sr` (Cyrillic) and `values-b+sr+Latn` (Latin), and check the generated locale config contains `sr` and `sr-Latn` among exactly five entries.** Android does not fall back across scripts, so a Latin-script user never sees the Cyrillic strings and vice versa. Source: [Multilingual support](https://developer.android.com/guide/topics/resources/multilingual-support) (2026-12-03).
7. **Skip `setOverrideLocaleConfig` and the Grammatical Inflection API for now.** The override exists for server-driven language lists and A/B tests, which an offline app does not have. Grammatical gender is only worth it if the UI addresses the user with gendered forms, and neutral phrasing avoids that. Sources: [Android 14 features](https://developer.android.com/about/versions/14/features) (2026-12-04), [Grammatical Inflection API](https://developer.android.com/about/versions/14/features/grammatical-inflection) (2026-10-23).
8. **Format numbers, dates and units with locale-aware formatters.** Android 14 added regional preferences (temperature, first day of week, numbering system) and Android 16 added a measurement system choice. Both reach the app through the locale, so formatters pick them up and a `Configuration` change follows. Sources: [Android 14 features](https://developer.android.com/about/versions/14/features) (2026-12-04), [Android 16 features](https://developer.android.com/about/versions/16/features) (2026-12-04).

### How the system settings entry works

Android 13 added a per-app language list in Settings, reachable from System > Languages > App languages and from Apps > (app) > Language. An app appears there only if its manifest has `android:localeConfig`. Leaving it out tells the system the user should not set the app language separately. Source: [Per-app language preferences](https://developer.android.com/guide/topics/resources/app-languages) (2026-12-03).

`generateLocaleConfig` (AGP 8.1 and later, compileSdk 33 or higher) writes the config at build time. You will not see a `locale_config.xml` or a manifest attribute in the source tree. A hand-written `locale_config.xml` makes the build fail while the option is on. The default locale comes from `unqualifiedResLocale` in `res/resources.properties`. Google's caution is that every locale found in the app and library resources gets published, which is why recommendation 2 matters. Source: [Per-app language preferences](https://developer.android.com/guide/topics/resources/app-languages) (2026-12-03).

`LocaleManager.setApplicationLocales` triggers a configuration change. A Compose app recomposes and `stringResource` resolves against the new locale with no extra code. Passing an empty `LocaleList` resets the app to the system language. The choice is persisted and included in Backup and Restore. Sources: [Per-app language preferences](https://developer.android.com/guide/topics/resources/app-languages) (2026-12-03), [LocaleManager reference](https://developer.android.com/reference/android/app/LocaleManager) (2026-12-04).

### In-app picker or system settings only

Google's implementation table has two rows. If the app has no picker, generate the locale config and optionally add one. If it has a picker, generate the config and move the picker onto the public APIs so both places show the same value. Neither row says to drop the system entry. Source: [Per-app language preferences](https://developer.android.com/guide/topics/resources/app-languages) (2026-12-03).

For a cheaper in-app row, `Settings.ACTION_APP_LOCALE_SETTINGS` with a `package:` data URI opens the system page for this app directly. Source: [Settings reference](https://developer.android.com/reference/android/provider/Settings) (2026-12-04). Inference: a row that opens this page needs no picker UI and no locale storage, but it hands the user to a system screen and it does not exist below API 33. An in-app list built on `LocaleManager` is the better experience on API 33 and up.

### AppCompat or LocaleManager in a Compose-only app

| Option | Works on | Needs | Notes |
| --- | --- | --- | --- |
| `LocaleManager.setApplicationLocales` | API 33+ | Nothing | Framework API, syncs with Settings, backed up |
| `AppCompatDelegate.setApplicationLocales` | API 23+ (AppCompat 1.8.0 raised its minSdk to 23) | AppCompat and `AppCompatActivity` as the Compose host | Below API 33 it stores the choice itself only if `autoStoreLocales` is on, which does a blocking disk read on the main thread |
| `LocaleManagerCompat` (androidx.core) | All | core | Read only: `getApplicationLocales` and `getSystemLocales`. No setter |

Sources: [Per-app language preferences](https://developer.android.com/guide/topics/resources/app-languages) (2026-12-03), [AppCompat releases](https://developer.android.com/jetpack/androidx/releases/appcompat) (2026-08-12), [LocaleManagerCompat reference](https://developer.android.com/reference/androidx/core/app/LocaleManagerCompat) (2026-12-08).

Google calls AppCompat "strongly recommended" for backward compatibility, but the framework path is documented and supported. For a Compose-only app the trade is one extra dependency and a different activity base class, in return for a picker on API 23 to 32.

### Changes in Android 14, 15, 16 and 17

- **Android 14 (API 34).** `setOverrideLocaleConfig` and `getOverrideLocaleConfig` let an app change its own language list at runtime. IMEs can read an app's language with `getApplicationLocales(packageName)`. The Grammatical Inflection API and regional preferences arrived in the same release. Source: [Android 14 features](https://developer.android.com/about/versions/14/features) (2026-12-04).
- **Android 15 (API 35).** `LocaleConfig.getDefaultLocale()` returns the locale of the unqualified `values/` strings. `GrammaticalInflectionManager.getSystemGrammaticalGender()` exists but is limited to privileged preloaded apps. A keyword search of the Android 15 features page found no per-app language changes. Sources: [LocaleConfig reference](https://developer.android.com/reference/android/app/LocaleConfig) (2026-12-04), [GrammaticalInflectionManager reference](https://developer.android.com/reference/android/app/GrammaticalInflectionManager) (2026-12-04), [Android 15 features](https://developer.android.com/about/versions/15/features) (2026-12-04).
- **Android 16 (API 36).** Users can pick a measurement system in regional preferences. It is part of the locale, so `ACTION_LOCALE_CHANGED` fires. Android 16 also added low-level vertical text. Source: [Android 16 features](https://developer.android.com/about/versions/16/features) (2026-12-04).
- **Android 17 (API 37).** A keyword search of the Android 17 features and both behavior change pages found no locale or per-app language items. The reference pages for `LocaleManager`, `LocaleConfig` and `GrammaticalInflectionManager` list no members added in API 36 or 37. Sources: [Android 17 features](https://developer.android.com/about/versions/17/features) (2026-12-09), [Android 17 behavior changes](https://developer.android.com/about/versions/17/behavior-changes-17) (2026-12-09).

Google's help page notes that some app language steps only work on Android 14 and up, without saying which. Source: [Change app language on your Android phone](https://support.google.com/android/answer/12395118) (undated, read 2026-12-10).

### What Google Play does with app languages

- **Language splits.** Covered in recommendation 5. Play picks language config APKs from the device language. Source: [Configure the base module](https://developer.android.com/guide/app-bundle/configure-base) (2026-12-01).
- **Store listing translations.** You can add listing translations yourself, buy human translations, or apply free machine translations. Visitors in an untranslated language can view an automatic translation of the listing. Play's Serbian listing language is `sr` only; there is no separate Latin-script listing. Source: [Translate and localize your app](https://support.google.com/googleplay/android-developer/answer/9844778) (undated, read 2026-12-10).
- **Gemini app string translation.** Play Console can translate `strings.xml` with Gemini and inject the result into each uploaded bundle. It overrides existing translations for the languages you select and needs Play App Signing. Do not turn it on. It would make the Play build differ from the F-Droid build and add unreviewed Russian, Ukrainian or Serbian text. Sources: [Translate and localize your app](https://support.google.com/googleplay/android-developer/answer/9844778) (undated, read 2026-12-10), [Use Play App Signing](https://support.google.com/googleplay/android-developer/answer/9842756) (undated, read 2026-12-10).

### What Google's own apps do

Not confirmed. I found no source that documents how Gmail, Photos or other Google apps expose app language today, whether through an in-app list, a row that opens the system page, or the system page alone. Check on a current Pixel before copying any of them.

### Serbian Cyrillic and Latin

- Put Cyrillic strings in `values-sr` and Latin strings in `values-b+sr+Latn`. `sr` implies Cyrillic. `sr-Latn`, and a region that implies Latin such as `sr-ME`, do not fall back to `values-sr`. They fall back to your default `values/`. Source: [Multilingual support](https://developer.android.com/guide/topics/resources/multilingual-support) (2026-12-03).
- Google's sample locale config lists `sr` as "Serbian (Cyrillic)" and `sr-Latn` as "Serbian (Latin)", so both are expected entries in the system list. Source: [Per-app language preferences](https://developer.android.com/guide/topics/resources/app-languages) (2026-12-03).
- In `localeFilters` use the resource qualifier forms `sr` and `b+sr+Latn`, as the multilingual page does for `b+zh+Hans`. Source: [Multilingual support](https://developer.android.com/guide/topics/resources/multilingual-support) (2026-12-03).
- For the in-app list, build each label with `Locale.forLanguageTag(tag).getDisplayName(Locale.forLanguageTag(tag))` so each language shows in its own name and script. Inference: this matches how the system list labels languages and avoids hand-maintained strings.
- Not confirmed: that `generateLocaleConfig` writes `b+sr+Latn` as `sr-Latn`, and the exact labels the system list shows for the two Serbian entries. Check the merged manifest and the generated config under `build/intermediates` after the first build (it should list exactly `en`, `ru`, `uk`, `sr`, `sr-Latn`), and look at Settings > Apps > (app) > Language on a device.

### Concrete recommendation for a Compose-only app

1. `generateLocaleConfig = true`, `unqualifiedResLocale=en`, `localeFilters += listOf("en", "ru", "uk", "sr", "b+sr+Latn")`.
2. A Settings row "Language" that opens a Compose list: "System default" first, then the five languages labelled in their own names. Selecting calls `LocaleManager.applicationLocales = LocaleList.forLanguageTags(tag)`; "System default" sets `LocaleList.getEmptyLocaleList()`. Read the current value from `LocaleManager` every time; do not store a copy in DataStore.
3. If minSdk is below 33, hide the row on API 23 to 32 and let the app follow the system language there. Add AppCompat only if a picker on those versions is a stated goal.
4. `bundle { language { enableSplit = false } }` for the Play bundle. It has no effect on the F-Droid APK, so it can live in the shared config.
5. No locale override, no gendered strings, locale-aware formatters everywhere.

## Question 2: store-specific builds

### Ranked recommendations

1. **Keep the F-Droid flavor free of every Google Play library and Play services reference.** The inclusion policy forbids Google Play Services, Firebase and Crashlytics outright and asks for a build flavor without them. This is a rejection reason, not an anti-feature label. Sources: [Inclusion Policy](https://f-droid.org/docs/Inclusion_Policy/) (last commit 2026-12-10), [Submitting to F-Droid quick start](https://f-droid.org/docs/Submitting_to_F-Droid_Quick_Start_Guide/) (last commit 2026-12-03).
2. **Before the first open testing or production rollout, change Play App Signing to your own key.** New Play apps are now enrolled by default in quantum-ready hybrid signing with Google-generated keys. You can only switch to your own key before a release reaches open testing or production. Without that, Play and F-Droid builds cannot update each other. Source: [Use Play App Signing](https://support.google.com/googleplay/android-developer/answer/9842756) (undated, read 2026-12-10).
3. **Publish developer-signed APKs on F-Droid through reproducible builds.** Add `Binaries:` and `AllowedAPKSigningKeys:` to the F-Droid metadata. F-Droid then publishes your APK only when its own build from the tag matches. Source: [Reproducible Builds](https://f-droid.org/docs/Reproducible_Builds/) (last commit 2026-12-08).
4. **Set `dependenciesInfo { includeInApk = false }` and keep `includeInBundle` on.** The F-Droid scanner counts the dependency metadata signing block (`0x504B4453`) in an APK as a problem. Play reads the block from the bundle for SDK alerts. Sources: [fdroidserver scanner.py](https://gitlab.com/fdroid/fdroidserver/-/blob/master/fdroidserver/scanner.py) (last commit 2026-12-07), [Add build dependencies](https://developer.android.com/build/dependencies) (2026-12-04).
5. **Put the only Play-specific extras in the Play flavor: In-App Review (optional) and the photo picker backport manifest entry.** Both work without INTERNET in the app's manifest because the Play Store or Play services does the work in its own process. Everything else Google offers either needs a network from the app (Integrity, Firebase) or brings nothing to a small offline app (Feature and Asset Delivery). Sources in the table below.
6. **Use the same dependency-free crash report in both flavors.** Catch the crash, store the trace, offer a share sheet on next launch. Android vitals covers Play installs on top of that with no SDK.
7. **Keep fastlane metadata at `fastlane/metadata/android/<locale>/` in the repo root, not per flavor.** F-Droid reads a per-flavor path, but its docs say some flavor cases are not properly supported yet. Source: [All about descriptions, graphics and screenshots](https://f-droid.org/docs/All_About_Descriptions_Graphics_and_Screenshots/) (last commit 2026-06-16).
8. **Register the package name and key for Android developer verification through Play Console.** Play registers apps that use Play App Signing automatically, and a package registration is tied to signing keys. Inference: with one key across both stores, the F-Droid copy is covered by the same registration. Sources: [Android developer verification](https://developer.android.com/developer-verification) (read 2026-12-10), [Developer verification FAQ](https://developer.android.com/developer-verification/guides/faq) (entries dated 2025-09-03 to 2026-11-30).

### Conflict with architecture.md

[architecture.md](../architecture.md) says "No product flavors" (Build and quality) and "No Play Services, Firebase, Play in-app review or in-app updates" (Play and F-Droid). The brief for this research says the app ships two flavors. Two points to settle:

- architecture.md calls Play Services and Firebase anti-features. The current inclusion policy is stricter. They are forbidden in the F-Droid build, and an app that fails to rebuild without them is rejected. Source: [Inclusion Policy](https://f-droid.org/docs/Inclusion_Policy/) (last commit 2026-12-10).
- The research below finds very little that a Play flavor would add for an app without INTERNET: In-App Review and one manifest entry. If In-App Review is not wanted, a single flavor-free build still works for both stores. The rest of this section assumes the two flavors from the brief.

### Play flavor: what an idiomatic Play app uses, and whether it works without INTERNET

"Works without INTERNET" means without `android.permission.INTERNET` in this app's merged manifest.

| Item | Works without INTERNET | Why | Use it here | Source |
| --- | --- | --- | --- | --- |
| Play In-App Review (`com.google.android.play:review` 2.0.2, October 2024) | Yes | The Play Core libraries are a runtime interface to the Play Store, and the Play Store runs its own processes to handle the request. Needs the Play Store installed. Quota-limited, so the dialog may not show | Optional | [In-app reviews](https://developer.android.com/guide/playcore/in-app-review) (2026-01-30) |
| Play In-App Updates (`app-update` 2.1.0, May 2023) | Yes, same mechanism | The Play Store checks for and installs the update | No. Play auto-updates cover a small app; the prompt adds UI for little gain | [In-app updates](https://developer.android.com/guide/playcore/in-app-updates) (2026-01-30) |
| Photo picker backport through Google Play services | Yes | Only matters if minSdk is below 30. Not a library. A disabled `ModuleDependencies` service entry in the manifest asks Play services to install the picker module on Android 4.4 to 10 and Android Go 11 and 12. `PickVisualMedia` (activity 1.7.0+) falls back to `ACTION_OPEN_DOCUMENT` when no picker exists | Only if minSdk is below 30, in `src/play/AndroidManifest.xml` | [Photo picker](https://developer.android.com/training/data-storage/shared/photo-picker) (2026-12-10) |
| Play Integrity (`integrity` 1.6.0, November 2025) | No in practice | The token only means something after your backend decrypts and checks it. The guide builds around server-side verdict handling | No | [Integrity overview](https://developer.android.com/google/play/integrity/overview) (2026-11-13) |
| Firebase Crashlytics and Analytics | No | They upload from the app's own process, so they need INTERNET and they would add it. Forbidden in the F-Droid build | No | [Inclusion Policy](https://f-droid.org/docs/Inclusion_Policy/) (last commit 2026-12-10); the manifest merge itself is not confirmed, see the last section |
| Android vitals | Yes, no SDK | Data comes from the Android system on certified devices for Play installs, from users who agreed to share. It also sees crashes before any SDK starts. Play uses the last 28 days for quality and visibility | Yes | [Android vitals](https://developer.android.com/topic/performance/vitals) (2026-10-19) |
| Play App Signing | Yes | Default for new apps. See the signing section | Yes, with your own key | [Use Play App Signing](https://support.google.com/googleplay/android-developer/answer/9842756) (undated, read 2026-12-10) |
| Play Feature Delivery and Asset Delivery | Yes; the Play Store downloads modules | Splits the app into on-demand modules or asset packs | No. The app is small and F-Droid builds a single APK | [Feature Delivery](https://developer.android.com/guide/playcore/feature-delivery) (2026-12-04), [Asset Delivery](https://developer.android.com/guide/playcore/asset-delivery) (2026-10-06) |
| Language splits and listing translation | Yes | See question 1. Turn language splits off; translate the listing yourself in `sr`, `ru`, `uk` and `en` | Yes | [Configure the base module](https://developer.android.com/guide/app-bundle/configure-base) (2026-12-01) |
| Gemini app string translation | Yes; Play edits the bundle | Injects machine translations into the bundle | No, see question 1 | [Translate and localize your app](https://support.google.com/googleplay/android-developer/answer/9844778) (undated, read 2026-12-10) |
| Play Age Signals API (beta) | Not checked | Optional API for age-appropriate experiences in regulated regions; returns responses for all users from 2026-12-11. Nothing in this app depends on age | No | [Age Signals overview](https://developer.android.com/google/play/age-signals/overview) (2026-11-18) |
| SDK Index and dependency metadata | Yes | Play reads the bundle's dependency block to warn about SDK issues | Yes, keep `includeInBundle` | [Add build dependencies](https://developer.android.com/build/dependencies) (2026-12-04) |
| Target API level | n/a | New apps and updates must target API 36 or higher since 2026-08-31. Target 37 already clears it | Yes | [Target API requirement](https://developer.android.com/google/play/requirements/target-sdk) (2026-12-04) |

Do the Play libraries merge INTERNET into the manifest? Not confirmed. The Maven POMs show that `review`, `app-update`, `integrity`, `feature-delivery` and `asset-delivery` each pull in `com.google.android.gms:play-services-basement`, `play-services-tasks` and `com.google.android.play:core-common`, and `asset-delivery` also pulls in WorkManager ([Google Maven](https://dl.google.com/android/maven2/com/google/android/play/review/2.0.2/review-2.0.2.pom), read 2026-12-10). I did not read the AAR manifests themselves. The old Play Core KTX 1.10.3 fixed a bug where it added unneeded permissions ([Play Core release notes](https://developer.android.com/reference/com/google/android/play/core/release-notes), seen in search results only, not opened), so the risk is real. Check it in the first Play build:

```
./gradlew :app:processPlayReleaseManifest
```

Then search `app/build/outputs/logs/manifest-merger-play-release-report.txt` for `INTERNET`. If any library adds it, either drop that library or remove the permission with `tools:node="remove"` and test the feature. Add a CI check that fails when the merged manifest of either flavor contains INTERNET.

The photo picker entry references `com.google.android.gms` by name only. Inference: keeping it out of the F-Droid manifest avoids a scanner or reviewer question for no loss, since F-Droid users on Android 4.4 to 10 still get `ACTION_OPEN_DOCUMENT`.

### Play App Signing and developer verification

- A new app is enrolled by default in quantum-ready hybrid signing: an RSA 4096 key plus an ML-DSA-65 key, checked with APK signature scheme v3.2 on Android 17 and up, plus a separate classical key for Android 16 and lower. That is three Google-held keys. To keep one key across both stores, choose "Change key" on the Play app signing page and provide your own key before any release reaches open testing or production. Custom keys must be RSA 2048 or larger. Google also adds `com.android.stamp.source` and `com.android.stamp.type` to the manifest of APKs it signs. Source: [Use Play App Signing](https://support.google.com/googleplay/android-developer/answer/9842756) (undated, read 2026-12-10).
- Not confirmed: whether Play still adds a post-quantum block when you supply your own key, and how an Android 17 device treats an update from F-Droid that carries only your classical signature. Test a cross-store update on an Android 17 device before the first public release.
- Developer verification. Since 2026-09-30, certified devices running Android 8 and up in Brazil, Indonesia, Singapore and Thailand check installs from Google Play and six OEM stores. Google plans a global rollout to all apps on certified devices in 2027 and says the check will expand to all third-party stores. F-Droid is not on the 2026 list. Play registers apps that use Play App Signing automatically, and package registration links a package name to signing keys. Sources: [Developer verification guides](https://developer.android.com/developer-verification/guides) (2026-11-30), [Developer verification FAQ](https://developer.android.com/developer-verification/guides/faq) (entries dated up to 2026-11-30).
- F-Droid opposes the program and advises developers not to sign up. Source: [F-Droid open letter](https://f-droid.org/en/2026/02/24/open-letter-opposing-developer-verification.html) (2026-02-24). Inference: a developer who already ships on Play is registered anyway, and the single-key setup means the F-Droid copy carries the registered key. An F-Droid-signed copy would carry F-Droid's key instead, which is one more reason to publish developer-signed APKs.

### F-Droid flavor

#### Inclusion policy in short

- The app and all dependencies must be FLOSS. Binary dependencies must come from source or from trusted Maven repositories (Maven Central, Google Maven and a few others), and must still be freely licensed.
- Proprietary tracking, ads and analytics, naming Google Play Services, Firebase and Crashlytics, are strictly forbidden. Upstream must offer a flavor without them.
- The build toolchain must be FLOSS. F-Droid builds from public source and does not sign up for API keys.
- No downloading executable code without explicit opt-in consent.
- Quality bar: maintained, functional, useful, some unique value, and normally three months of public development before inclusion.
- Apps that fail to rebuild, for example because they need Play Services, or that hide anti-features are rejected.

Source: [Inclusion Policy](https://f-droid.org/docs/Inclusion_Policy/) (last commit 2026-12-10).

#### Anti-features

The current list on the page: Ads, Disabled Algorithm, Known Vulnerability, Non-Free Addons, Non-Free Assets, Non-Free Dependencies, Non-Free Network Services, No Source Since, Tethered Network Services and Tracking. The F-Droid client hides Tracking apps by default. An offline app with a clean F-Droid flavor and freely licensed artwork should carry none. The page intro mentions NSFW as an example, but NSFW is not in the list itself. Watch Non-Free Assets for icons or fonts under NC or ND licenses. Source: [Anti-Features](https://f-droid.org/docs/Anti-Features/) (last commit 2026-04-20).

#### Reproducible builds and developer-signed APKs

F-Droid builds the APK from the tag, copies the signature from your published APK onto its unsigned build, and checks that the signature verifies. With `Binaries:` and `AllowedAPKSigningKeys:` in the metadata, F-Droid never signs the app itself and skips any version that does not match. Source: [Reproducible Builds](https://f-droid.org/docs/Reproducible_Builds/) (last commit 2026-12-08).

Known causes of mismatch from the same page, with the ones that apply here:

- **Baseline Profiles.** `baseline.prof` and `baseline.profm` are sometimes not deterministic. Workarounds are to rebuild, match the CPU core count, or disable the `ArtProfile` tasks. This answers the open question in architecture.md about the committed Baseline Profile: it may not match on F-Droid's server, so test it, and be ready to disable profile packaging in the F-Droid flavor only.
- **apksigner.** apksigner from build-tools 35.0.0-rc1 and later produces APKs that apksigcopier cannot verify; the page says to sign with build-tools 34. Not confirmed whether this is still open in December 2026.
- **VCS info.** AGP 8.3+ writes `META-INF/version-control-info.textproto` with the commit hash. Build the release APK from a clean checkout of the tag, as F-Droid does.
- **R8.** Some optimizations are not deterministic; the page names ServiceLoader handling of coroutines classes and suggests keep rules. Newer R8 fixed several core-count issues.
- **Resource shrinker.** Can make output differ between platforms. Use it only when it saves real size.
- **Line endings.** Windows and Linux builds can differ by newlines. Build the release on Linux CI, not on a Windows workstation.

#### Store metadata

F-Droid reads fastlane layout at `fastlane/metadata/android/<locale>/`, or Triple-T layout at `<module>/src/main/play/`. Limits: `title.txt` 50 characters, `short_description.txt` 80 characters and mandatory, `changelogs/<versionCode>.txt` 500 characters. `en-US` is F-Droid's default locale. The fastlane tools themselves are not needed. Sources: [All about descriptions, graphics and screenshots](https://f-droid.org/docs/All_About_Descriptions_Graphics_and_Screenshots/) (last commit 2026-06-16), [Submitting to F-Droid quick start](https://f-droid.org/docs/Submitting_to_F-Droid_Quick_Start_Guide/) (last commit 2026-12-03). Not confirmed: which folder name F-Droid expects for Serbian Latin (`sr-Latn` is the likely form).

#### `dependenciesInfo`

AGP writes dependency metadata into the APK signing block, compressed and encrypted with a Google Play key, for Play Console SDK alerts ([Add build dependencies](https://developer.android.com/build/dependencies), 2026-12-04). The fdroidserver scanner lists block `0x504B4453` "Dependency metadata" among extra signing blocks it reports as a problem in an APK ([scanner.py](https://gitlab.com/fdroid/fdroidserver/-/blob/master/fdroidserver/scanner.py), last commit 2026-12-07). Since Play gets a bundle and F-Droid gets an APK, one setting serves both and needs no flavor:

```kotlin
android {
    dependenciesInfo {
        includeInApk = false
        includeInBundle = true
    }
}
```

#### A crash report with no dependencies

What it looks like, as a design rather than a library:

1. In `Application.onCreate`, install a `Thread.setDefaultUncaughtExceptionHandler` that writes the stack trace, app version, flavor, Android version and device model to a file in `filesDir`, then calls the previous handler.
2. On API 30 and up, also read `ActivityManager.getHistoricalProcessExitReasons` on start. `ApplicationExitInfo` reports ANRs and native crashes the handler never sees, and `getTraceInputStream()` usually returns the ANR trace. Source: [ApplicationExitInfo reference](https://developer.android.com/reference/android/app/ApplicationExitInfo) (2026-12-04).
3. On next launch, show a dismissible card: the app closed unexpectedly, share a report? "Share" sends `ACTION_SEND` with `text/plain` and the report in `EXTRA_TEXT` through `Intent.createChooser`. A mail app, a messenger or a notes app then does the network part. From general knowledge, not a cited source: ANR traces can be large and a big `EXTRA_TEXT` can exceed the Binder transaction limit, so cap the text or attach the file through a `FileProvider` URI instead. Source: [Send simple data to other apps](https://developer.android.com/training/sharing/send) (2026-12-09).
4. Let the user read the text before sharing, and delete the file after sharing or dismissing.

This needs no INTERNET, no third party and no anti-feature, so it can be the same code in both flavors. ACRA is a FLOSS alternative if a library is preferred; not evaluated here.

#### One repository with Gradle flavors

Accepted, and the quick start guide asks for exactly this when an app has Firebase or GMS. The build metadata picks the flavor with `gradle:`. Flavor names are case sensitive, a project with flavors must name at least one, and `gradle: yes` builds them all separately. Sources: [Build Metadata Reference](https://f-droid.org/docs/Build_Metadata_Reference/) (last commit 2026-11-16), [Submitting to F-Droid quick start](https://f-droid.org/docs/Submitting_to_F-Droid_Quick_Start_Guide/) (last commit 2026-12-03).

A sketch of the fdroiddata entry, with placeholders:

```yaml
Builds:
  - versionName: 1.0.0
    versionCode: 1
    commit: v1.0.0
    subdir: app
    gradle:
      - fdroid

Binaries: https://example.org/releases/v%v/app-fdroid-release.apk  # %v untested; the docs example uses %c
AllowedAPKSigningKeys: <sha256 of the signing certificate>
AutoUpdateMode: Version
UpdateCheckMode: Tags
```

Reading of the scanner source (`get_gradle_compile_commands` in scanner.py and `calculate_gradle_flavor_combination` in common.py): when the scanner checks Gradle files, it only matches dependency declarations prefixed with the flavors named in `gradle:`, plus the unprefixed ones (`implementation`, `api`, `id` and so on). So `playImplementation(libs.play.review)` should not trip the scanner when F-Droid builds the `fdroid` flavor. Two consequences: never put a Play library in plain `implementation`, and never apply a Google plugin in the shared `plugins {}` block. Source: [scanner.py](https://gitlab.com/fdroid/fdroidserver/-/blob/master/fdroidserver/scanner.py) (last commit 2026-12-07).

### Concrete split

| Goes in | Play flavor | F-Droid flavor | Shared (`main`) |
| --- | --- | --- | --- |
| Dependencies | `playImplementation` of `com.google.android.play:review` if in-app review is wanted | None beyond shared | Everything else |
| Manifest | Photo picker `ModuleDependencies` entry in `src/play/AndroidManifest.xml` | Nothing extra | No INTERNET in any merged manifest; enforce in CI |
| Code | A `ReviewPrompter` implementation that calls the Play API | A no-op `ReviewPrompter` | The `ReviewPrompter` interface, crash report, language picker |
| Build config | Nothing extra | Disable `ArtProfile` tasks only if Baseline Profiles break reproducibility | `dependenciesInfo { includeInApk = false }`, `bundle { language { enableSplit = false } }`, `generateLocaleConfig`, `localeFilters` |
| Identity | Same `applicationId`, same version code scheme, same signing key | Same | Same |
| Store metadata | Play Console listing in `en`, `ru`, `uk`, `sr` | fastlane in the repo root, including Serbian Latin | One source of truth for the text |
| Not used | In-App Updates, Integrity, Firebase, Feature and Asset Delivery, Age Signals, Gemini translation | Every Google library and plugin | n/a |
| Release | AAB signed with the upload key; Play re-signs with your own app signing key | APK of the `fdroid` flavor signed with the app signing key, published at the `Binaries:` URL | Tag-triggered Linux CI build from a clean checkout |

## Could not verify

- Whether any Play library (`review`, `app-update`, `core-common`, `play-services-basement`, `play-services-tasks`) adds INTERNET in its AAR manifest. I read the POMs, not the AARs. Check the manifest merger report in the first build.
- Which permissions current Firebase Crashlytics and Analytics artifacts merge. Only old forum posts turned up; the "No" in the table rests on how they work, not on a read manifest.
- What Google's own apps do for app language today.
- Anything about system-suggested languages in the per-app list, and any per-app language behavior specific to large screens. I found no official source for either.
- How `generateLocaleConfig` writes `b+sr+Latn`, and the labels the system list shows for the two Serbian entries.
- Whether Play automatically downloads a missing language split when the user picks an app language in system settings. The help page hints at a network step but does not say so.
- Whether Play adds a post-quantum signature block when you supply your own app signing key, and how Android 17 handles cross-store updates in that case.
- Whether the apksigner build-tools 35+ problem on the F-Droid page is still open.
- F-Droid's current plan for developer verification beyond the February 2026 open letter, and the "open-source registry" guide that the verification page mentions.
- The fastlane folder name F-Droid expects for Serbian Latin.
- Which languages the Grammatical Inflection API supports for the gender qualifier. Not checked, because the recommendation is not to use it.
