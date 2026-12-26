<p align="center">
  <img src="branding/svg/censorka-icon.svg" width="96" height="96" alt="">
</p>

<h1 align="center">Censorka</h1>

<p align="center">
  Cover names, faces and numbers in images
</p>

<p align="center">
  <img src="docs/images/editor.png" width="170" alt="The editor with a parcel label. Black strokes cover the name, address and phone number, and a black shape covers the barcode">
  <img src="docs/images/styles.png" width="170" alt="The brush sheet with colours, round or flat ends, solid, blur, pixelate and smart fill">
  <img src="docs/images/layers.png" width="170" alt="The layers sheet with Barcode, Phone, Address and Name. Phone is hidden">
  <img src="docs/images/export.png" width="170" alt="The export screen with the list of metadata the file will not have">
</p>

Censorka is an Android app that covers the parts of an image other people should not see. Open a screenshot or a photo, draw over a name, a face or an account number, then save a copy or share it

It works offline, and the file it saves is one flat image without the covered pixels

## How it works

1. Open an image from the gallery, take a photo, paste one, or share it to Censorka from another app
2. Cover what should stay private with the brush, or select an area
3. Check the small details in the magnifier. Everything you draw stays on layers you can move, hide or delete, and an area can get another style
4. Export a copy to the Censorka album, share it, or copy it to the clipboard

## Features

- A ruler for tilted text. Lay it along the line, and strokes that touch it come out straight
- Rectangles, ellipses, lassos and polygons for areas the brush is too slow for
- Text you type on the image, in built-in fonts or your own, with an outline, a shadow or a background
- Other images as layers on top
- A history that can take you back to any step
- Crop, turn, flip and straighten, or pull the four corners of a page shot at an angle to make it flat
- Autosaved drafts, one for each image, so you can close the app and continue any of them later
- A side panel, keyboard shortcuts and mouse zoom on tablets and Chromebooks

<p align="center">
  <img src="docs/images/start-dark.png" width="170" alt="The start screen in the dark theme, with two drafts to continue">
  <img src="docs/images/ruler-dark.png" width="170" alt="The editor in the dark theme. A stroke follows the ruler along a tilted tracking number, and the magnifier enlarges the brush">
  <img src="docs/images/crop-dark.png" width="170" alt="The crop screen in the dark theme. The parcel label is turned 7 degrees to stand straight, and the crop frame sits around it">
</p>

## Choosing a style

**For text, use solid or smart fill.** Blur and pixelate over text can sometimes be reversed

| Style | What it does |
|---|---|
| Solid | Paints over the area in one colour |
| Smart fill | Paints over the area in its own typical colour, so the cover blends in |
| Blur | Softens the area, as much as you set |
| Pixelate | Turns the area into blocks, as large as you set |

## Privacy

Censorka has no internet permission, so your images cannot leave the device through it. A CI check fails if that permission appears. There are no ads, accounts or tracking

Every export is a new file without the metadata of the original, unless you turn on Keep metadata for that image:

- Location
- Device and camera, with maker notes
- Dates and times
- Embedded thumbnail
- XMP, IPTC and content credentials
- Depth data
- Original file name

The embedded thumbnail, content credentials and depth data are removed even then

An HDR photo stays HDR when you export it as JPEG on Android 14 or newer. Censorka clears its gain map, the layer that holds the extra brightness, under everything you cover. PNG and WebP drop it

## Requirements

Android 13 or newer. The app is available in English, Russian, Ukrainian and Serbian (Cyrillic and Latin)

## Installation

Download the APK from the [latest release](https://github.com/nikableh/censorka/releases/latest) and open it on your device. Android may ask you to allow installs from your browser or file manager first

### Obtainium

[Obtainium](https://github.com/ImranR98/Obtainium) installs apps from their release pages and tells you when a new version is out

1. Install Obtainium from [its releases](https://github.com/ImranR98/Obtainium/releases/latest)
2. Open Add app and paste `https://github.com/nikableh/censorka` into App source URL
3. Tap Add, then Install

### Checking the download

GitHub Actions builds the APK and signs a record of which commit it came from. With the [GitHub CLI](https://cli.github.com) you can check your file against it:

```sh
gh attestation verify censorka-v<version>.apk -R nikableh/censorka
```

## Building

You need JDK 21 and the Android SDK with platform `android-37.2` and build-tools 36.0.0

```sh
git clone https://github.com/nikableh/censorka.git
cd censorka
./gradlew :androidApp:assembleDebug
```

The APK is in `androidApp/build/outputs/apk/debug`. On Windows, use `.\gradlew.bat` in place of `./gradlew`

The [code map](docs/code-map.md) shows where things are, and [architecture.md](docs/architecture.md) explains why they are that way

## Feedback

Report bugs and share ideas in the [issues](https://github.com/nikableh/censorka/issues)

## License

[MIT](LICENSE)
