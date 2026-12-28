# Censorka icon

The icon is a white page with a periwinkle outline, a folded top right corner, three periwinkle text lines and a black scribble over a fourth line, tilted 8 degrees, on white. The mark reads on light and dark pages alike, so it has one file for both

| Colour | Value |
|---|---|
| Background | `#FFFFFF` |
| Page | `#FFFFFF` |
| Outline, 3.5 units wide | `#8F8CF7` |
| Folded corner | `#E4E3FD` |
| Text lines | `#8F8CF7` |
| Scribble, 3.2 units wide | `#16171A` |

## Which file to use

| Use | File |
|---|---|
| README, docs, website | `svg/censorka-icon.svg` |
| Circular avatar | `svg/censorka-icon-circle.svg` |
| Anywhere that applies its own mask | `svg/censorka-icon-square.svg` |
| Play Store listing, 512 px | `store/play-store-icon-512.png` |
| Play Store feature graphic, rendered at 1024 x 500 px | `store/feature-graphic.html` |
| No background, on a light or dark page | `svg/censorka-mark.svg` |
| One colour (print, stamps, UI glyph) | `svg/censorka-mono-black.svg`, `svg/censorka-mono-white.svg` |
| Inline in HTML, takes the text colour | `svg/censorka-mono-currentcolor.svg` |
| Favicon and web app manifest | `web/` |
| Raster copies, 16 to 1024 px | `png/` |

README snippet:

```html
<img src="branding/svg/censorka-icon.svg" width="96" alt="Censorka">
```

## Android

Copy the contents of `android/res/` into `app/src/main/res/`, then set this in the manifest:

```xml
<application
    android:icon="@mipmap/ic_launcher"
    android:roundIcon="@mipmap/ic_launcher_round">
```

- `mipmap-anydpi-v26/` holds the adaptive icon with a themed (monochrome) layer for Android 13 and later
- `drawable/` holds the foreground and monochrome vector drawables on the 108 dp adaptive canvas
- `values/ic_launcher_background.xml` holds the background colour
- `mipmap-*dpi/` holds PNG fallbacks for Android 7.1 and older. Delete them if minSdk is 26 or higher

## Dev build

The dev and debug builds draw the same icon with a yellow `#FFC400` and black `#16171A` construction ribbon across the lower part, turned 16 degrees. The themed layer cuts the page away under the ribbon and keeps the stripes. Both drawables are in `androidApp/src/dev/res/drawable/` and repeat the page from the release ones, so a change to the mark goes into both
