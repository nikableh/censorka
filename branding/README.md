# Censorka icon

The icon is an outlined page with a folded top right corner, three text lines and a black bar over a fourth line, tilted 8 degrees, on white. The bar runs past both edges of the page. On a dark page the bar is lime `#BDEA5F`

| Colour | Value |
|---|---|
| Background | `#FFFFFF` |
| Page | `#FFFFFF` |
| Outline, 3 units wide | `#1A1C16` |
| Folded corner | `#DDDED1` |
| Text lines | `#75786C` |
| Bar | `#000000` |

## Which file to use

| Use | File |
|---|---|
| README, docs, website | `svg/censorka-icon.svg` |
| Circular avatar | `svg/censorka-icon-circle.svg` |
| Anywhere that applies its own mask | `svg/censorka-icon-square.svg` |
| Play Store listing, 512 px | `store/play-store-icon-512.png` |
| No background, on a light page | `svg/censorka-mark-on-light.svg` |
| No background, on a dark page | `svg/censorka-mark-on-dark.svg` |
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
