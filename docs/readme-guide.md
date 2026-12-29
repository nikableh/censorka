# README guide

What the user likes in a README, taken from the user's own public repositories on 2026-12-22, and how to apply it to Censorka.

The closest model is [Sift](https://github.com/nikableh/sift#readme). It is the user's other Android app, and its README came from a request for something nice and tasteful, with screenshots, that is pleasant for people to read and helps them form an opinion about the app. When this guide is silent, do what Sift does.

## How strong each preference is

- **Asked.** The user requested it in words
- **Edited.** The user's commits changed a README towards it
- **Repeated.** It shows up across several repositories and stayed there. This is the weakest kind, since it may be habit

## What to do

| Preference | Strength | Where it shows |
|---|---|---|
| Real screenshots near the top | Asked, for three projects | [Sift](https://github.com/nikableh/sift#readme), [usage-pace](https://github.com/nikableh/usage-pace#readme), [Framed Screenshot](https://github.com/nikableh/chrome-screenshot-ext#readme). [Koshi](https://github.com/nikableh/koshi#readme) has them too |
| Screenshots that match the current app | Asked | Sift's were retaken twice in the two weeks after its README was written |
| A Releases link that opens the latest release | Asked | Sift, `/releases/latest` |
| Docs that read as written for a teammate, not as steps left over from a setup session | Asked | Sift's `docs/RELEASING.md` |
| Plain verbs. A release is created, not cut | Asked and edited | Sift's `docs/RELEASING.md`, Koshi |
| A first line that says what the thing does | Edited | The GTK4 template began as an app whose line went from "Use OpenVPN with pleasure" to "Use OpenVPN from GUI" |
| One block of commands to copy, in place of a numbered walkthrough | Edited | [perfect-helloworld](https://github.com/nikableh/perfect-helloworld#readme) replaced its setup steps with one block per task |
| A list when a sentence names several files or parts | Edited | [kconfq](https://github.com/nikableh/kconfq#readme) |
| Icon, name and one line, centred | Repeated | Sift, Koshi, [ShakyCamera3D](https://github.com/nikableh/shaky-camera-3d#readme) |
| Install before build, and a clear word on who needs to build at all | Repeated | Koshi, [Rulemak](https://github.com/nikableh/rulemak-win#readme) |
| A way to verify a download | Repeated | Sift, Koshi, Rulemak |
| Short numbered steps for how the thing is used | Repeated | Sift, Framed Screenshot, ShakyCamera3D |
| A table of permissions, each with its reason | Repeated | Sift, Framed Screenshot |
| A plain statement that nothing leaves the device, with the reason it can't | Repeated | Sift. usage-pace and Framed Screenshot make the statement |
| Limits stated openly | Repeated | usage-pace, Framed Screenshot, Rulemak, and "Non-goals" in perfect-helloworld |
| Credit to the work a project builds on | Repeated | Rulemak, Framed Screenshot, ShakyCamera3D |
| License as a short last section | Repeated | Sift, Koshi, kconfq, usage-pace, Rulemak |

## What to leave out

The user removed these from READMEs, or asked for them to go:

- An install route few people need. usage-pace lost its "From a clone, without installing" section
- A detail that ties the text to one setup. Framed Screenshot lost its hard-coded shortcut
- Asides about store politics. Koshi lost its remark about Flathub
- Chatty questions such as "Prefer a one-off install?". Koshi now says "For a one-off install"
- Warnings and known issues that no longer hold. kconfq dropped its work in progress notice at 1.0.0, and perfect-helloworld dropped a known issue in the commit that fixed it
- Template text. The profile README went from GitHub's placeholder to empty

These are absent from the user's recent READMEs, so do not add them: emoji in headings, a table of contents, a roadmap, star charts, and a long contributing section.

## Where the examples disagree

| Question | Examples | For Censorka |
|---|---|---|
| Badges | kconfq has five, Koshi has one, Sift has none | None. kconfq is a library, where version and docs badges help. An app's reader wants the screenshots |
| Period at the end of a paragraph | Sift leaves it out, usage-pace keeps it | Leave it out. Censorka's store text already does |
| Repository layout section | Rulemak and Framed Screenshot have one, Sift does not | None. Link [code-map.md](code-map.md) from the build section |
| Implementation detail | Rulemak explains its linker flags at length, Sift stays with the user | Stay with the user. Rulemak's readers came for the technical story. [architecture.md](architecture.md) holds ours |
| Comparison with other apps | ShakyCamera3D has one, the 2026 apps do not | None |
| Length | Sift has 62 non-blank lines, Koshi 90, Rulemak 193 | 60 to 80 non-blank lines |

## The Censorka README

Sections in order. Quoted lines are starting points taken from the store text in `fastlane/metadata/android/en-US`, so the README and the stores say the same thing.

1. **Header.** The icon at 96 px, the name, and one line: "Cover names, faces and numbers in images"
2. **Four light screenshots in a row**
3. **Two short paragraphs.** First what it does: "Censorka covers the parts of an image that other people should not see. You open a screenshot or a photo, draw over a name, a face or an account number, then save a copy or share it". Then why to trust it: the app works offline, and the export is one flat image that does not hold the covered pixels. The internet permission comes once, under Privacy
4. **How it works.** Four steps: open, cover, check, export. Open covers the picker, the camera app, paste and sharing from another app. Check covers the magnifier, compare and changing a layer afterwards
5. **Features.** Five or six bullets a person can picture. The ruler that follows a tilted line of text, the four styles, layers that stay editable, history, crop with flattening of a page shot at an angle, and tablet and Chromebook layouts
6. **Three dark screenshots**, the middle one with the ruler and the magnifier
7. **Choosing a style.** Blur and pixelate over text can sometimes be reversed. Use solid or smart fill for text. This gets its own short section, because a reader who misses it can leak what they meant to hide
8. **Privacy.** No internet permission, with the CI check that fails if one appears. Then the metadata an export removes, in the words of the Export screen
9. **Requirements.** Android 13 or newer. English, Russian, Ukrainian and Serbian, in Cyrillic and Latin
10. **Installation.** The latest release, then Obtainium in three steps, then the command that checks the download. See below
11. **Building.** JDK 21, the Android SDK packages, the clone and build commands, where the APK lands, and links to the code map and the architecture
12. **Feedback.** One line that links to the issues
13. **License.** One line that links to `LICENSE`

Header markup, from Sift:

```html
<p align="center">
  <img src="branding/svg/censorka-icon.svg" width="96" height="96" alt="">
</p>

<h1 align="center">Censorka</h1>

<p align="center">
  Cover names, faces and numbers in images
</p>
```

### Screenshots

Sift stores 540 px wide files in `docs/images/` and shows them at `width="170"`, which fits four in GitHub's column. Do the same.

| Row | Screen | What it has to show |
|---|---|---|
| Light | Editor | Solid strokes over a name and a number |
| Light | Style sheet | The four styles |
| Light | Layers sheet | Several layers, one of them hidden |
| Light | Export | "What is removed" opened |
| Dark | Start | Two drafts to continue |
| Dark | Editor | A stroke in progress along the ruler, with the magnifier |
| Dark | Crop | A tilted label turned straight, with the frame pulled in around it |

- Take them on an emulator from a current build. The Roborazzi images do not work here. They have an empty strip where the status bar goes, and their document is grey bars, so nobody can see what is being hidden
- They all show one invented parcel label, [images/parcel.html](images/parcel.html), rendered at 1500 by 2000 px as [images/parcel.jpg](images/parcel.jpg), with invented camera details. Use it again for a retake. Never use a real person's details
- The files have transparent rounded corners, 40 px at 540 px wide, and a 2 px edge, so they stand out on GitHub in both themes
- Cover its text with solid or smart fill. A blurred name in the first picture would contradict the advice further down
- Leave out tooltips, toasts and debug builds
- Write alt text that says what the screen shows, as in "Export, with the list of metadata the file will not have". Leave the icon's alt text empty, since the name follows it
- A change to one of these screens retakes its picture in the same piece of work

### Installation

The section links to `https://github.com/nikableh/censorka/releases/latest`. The link opens nothing until the repository is public and has a release, so publish both before sharing the README.

Obtainium reads the same releases. It offers only the APK of a release and skips prereleases unless the user turns them on. The steps name its buttons as the app does: Add app, App source URL, Add and Install.

Add Play and F-Droid links when each listing is live. No store badges before that.

### Claims to check first

- **Permissions.** The app's own manifest requests none, which would make a permissions table unnecessary. Libraries can add permissions when manifests merge, so read the merged release manifest before writing "no permissions"
- **"Cannot leave the device".** Keep the store text's "through it". The user can still share an export to another app
- **Metadata.** Copy the list from the Export screen instead of writing it again
- **Anything under "Not in scope" in architecture.md.** Do not hint at it, even as a plan

## Writing

- Start with what the reader can do. The mechanism comes after, if at all
- One idea per sentence, in the present tense, with the app or the reader as the subject
- Give the reason next to the rule. Sift says it asks for all photos because limited access would leave some out
- Use the names the app uses: layer, magnifier, ruler, smart fill, Save copy
- Swap an adjective for a fact. "No internet permission" says more than "privacy-focused"
- Sentence case headings, straight quotes, no em or en dashes, no exclamation marks
- One command per block when each is run on its own, so each can be copied

## Checklist

- [ ] The first screen on GitHub shows the icon, one line and the app itself
- [ ] A person who never builds apps can read down to Building without meeting a developer term
- [ ] The style warning is there and names solid and smart fill
- [ ] Every claim was checked against the code or the merged manifest
- [ ] Every screenshot matches the current app and shows invented data
- [ ] Every link opens for a signed-out reader, the latest release included
- [ ] It looks right on GitHub in the light and the dark theme, and on a phone
