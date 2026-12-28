# Censorka theme

Our own constants for colour, type, shape, spacing, sizes, elevation and motion. Every new mockup frame and the Android app use these values and nothing else. The values come from the current mockups (`gen.mjs` and its `out/` frames, with the start screen in layout H), not from the M3 spec. Colour is the exception: every role comes from the app icon's periwinkle, as Colour below explains. Motion comes from the app's code and Android's own animations. M3 Expressive gives the vocabulary and the Compose slots; where we differ, the table says so in one line.

The tokens file is the source of truth. It is `docs/theme-tokens.json`, and this spec is `docs/theme.md`. Both are originals, not copies. The session that changes the app edits them, the JSON first and then the matching table here. The scripts that once filled the tables no longer exist, so the two are kept in step by hand, and the JSON wins if they disagree. The app reads only the JSON.

## Rules

1. Use a token for every colour, text style, corner, gap, padding, control size, icon size, stroke and shadow. A raw number in a frame is a bug unless it is sample photo art or product data (see Excluded).
2. Spacing comes from one scale: 0, 2, 4, 6, 8, 10, 12, 14, 16, 20, 24, 28, 32. Status bar and bottom insets are layout tokens.
3. Corners come from the shape tokens or are full (half the shorter side). An inner shape takes the outer radius minus the padding.
4. Text comes from the type styles. Numbers, angles, sizes and file names use the mono styles.
5. Controls draw at 44 dp or larger. The sizes the user chose stay: 44 dp chips and buttons, 48 dp round icon buttons and tools. The ruler's grip and rotate handle are the exception. They draw at 32 dp to stay clear of the ticks, and a finger still reaches them 24 dp from their middle.
6. Every tappable element has a hit area of at least 48 by 48 dp (`size.touchTarget`). This is separate from the visual size: a 44 dp chip or button still draws at 44, and its hit area reaches 2 dp past each edge. Hit areas never overlap, so 44 dp controls sit at least 4 dp apart. See Touch target below.
7. When a new value seems needed, fold it into the nearest token first. If it really is new, the session that needs it adds it to `docs/theme-tokens.json` with a use line and updates the table here. A size drawn in one place only goes under One-off sizes instead.
8. Fold up, not down, when two tokens are equally near. Pages scroll, so nothing gets squeezed to fit a frame.

## Colour

Roles that switch with the theme. `compose` is the `MaterialTheme.colorScheme` slot; `ext` is our `CensorkaColors` extension object.

Every role comes from the app icon's periwinkle `#8F8CF7`, HCT hue 287 and chroma 55.5. Each role keeps the HCT tone and chroma it had in the earlier lime theme, with the new hue, so every contrast pair stays as it was. Primary roles take the icon's chroma. Light primary sits at tone 50 rather than 37.5, the user's pick on 2026-12-18 because tone 37.5 read blue. White on it is 4.5 to 1. Dark primary, inversePrimary and `overlay.accent` sit at tone 80, the M3 dark primary tone. Tertiary is hue 347, the primary hue plus 60 as in M3's tonal spot scheme. Error roles, scrims, white and black are not derived. `#8F8CF7` itself is 2.9 to 1 against white, too low for a fill under white labels, so it is not a role.

<!-- colour:start -->
| Role | Light | Dark | Compose | Was in gen.mjs | Use | Why it differs from M3 |
|---|---|---|---|---|---|---|
| background | #FCF8FF | #131318 | background, surface | S.bg | Page background on Export, Settings, About, start screen |  |
| canvas | #DFDCE5 | #0C0C10 | ext.canvas | S.well | Editor well around the photo, and what the magnifiers show past its edge | Own role: the editor needs a darker field than any surface so the photo edge reads |
| surfaceContainerLow | #F6F2FB | #1B1B20 | surfaceContainerLow | S.low | Bottom sheets |  |
| surfaceContainer | #F0EDF5 | #201F25 | surfaceContainer | S.cont | Round editor buttons, settings rows, cards, icon button fill |  |
| surfaceContainerHigh | #EAE7EF | #2A292F | surfaceContainerHigh | S.high | Toolbar, rows inside sheets, dialogs, panels, strips |  |
| surfaceContainerHighest | #DFDCE4 | #35343B | surfaceContainerHighest | S.highest | Unselected segments, stepper keys, menus, buttons beside the swatches and the strength slider |  |
| floatingSurface | rgba(252,248,255,0.96) | rgba(32,31,37,0.94) | ext.floatingSurface | S.chip | Chips and the zoom chip that float over the photo | Own role: near opaque so labels stay legible over any photo |
| onSurface | #1B1B20 | #E5E1E8 | onSurface | S.on | Main text and icons |  |
| onSurfaceVariant | #47454F | #C8C5D0 | onSurfaceVariant | S.onVar | Supporting text, labels, trailing icons |  |
| onSurfaceMuted | #616068 | #A09DA7 | ext.onSurfaceMuted | S.dim | Hidden layers, undone history steps, what Keep metadata keeps in the What is removed list | Own role: still readable, unlike disabled |
| onSurfaceDisabled | #ACA9B3 | #717078 | ext.onSurfaceDisabled | S.disabled | Disabled icons and labels (redo with nothing to redo, Delete with no layers) | Solid colour instead of onSurface at 38% so it does not tint over the photo |
| outline | #77767F | #928F99 | outline | S.outline | Sheet handle, outlined buttons, swatch and thumbnail edges, layer menu divider, minor ticks of the straighten ruler |  |
| outlineVariant | #C8C5D0 | #47464E | outlineVariant | S.outVar | Chip and icon button borders, toolbar dividers and the shade at the ends of a scrolled toolbar or options row, ruler menu dividers, light theme hairline |  |
| primary | #6E6BD3 | #C3C0FF | primary | S.pri | Export, selected tool, filled buttons, selected segment, slider, text buttons, section headers, crop angle, straighten marker |  |
| onPrimary | #FFFFFF | #241C88 | onPrimary | S.onPri | Content on primary |  |
| secondaryContainer | #DEDBFF | #45445D | secondaryContainer | S.secC | Selected chips, selected rows, tonal buttons, square actions, slider inactive track, launcher shortcut icon background |  |
| onSecondaryContainer | #181737 | #E2DFFD | onSecondaryContainer | S.onSecC | Content on secondaryContainer, launcher shortcut icon glyph |  |
| tertiaryFixed | #FFD8EA | #EBB9D2 | tertiaryFixed (light), tertiaryFixedDim (dark) | S.ter | Material's tertiary role. No screen draws it | Light fill with dark content in both themes, so it maps to the fixed roles, not tertiary |
| onTertiaryFixed | #2A1421 | #2A1421 | onTertiaryFixed | hard-coded #00201E | Content on tertiaryFixed |  |
| tertiaryContainer | #FFDFED | #603B50 | tertiaryContainer | S.terC | Info banner in the style sheet |  |
| onTertiaryContainer | #2A1421 | #FFD8EA | onTertiaryContainer | S.onTerC | Content on tertiaryContainer |  |
| error | #BA1A1A | #FFB4AB | error | S.err | Delete actions, warning icons, the red behind a draft swiped far enough |  |
| errorContainer | #FFDAD6 | #93000A | errorContainer | S.errC | Warning banner on Export, the red behind a swiped draft |  |
| onErrorContainer | #410002 | #FFDAD6 | onErrorContainer | S.onErrC | Content on errorContainer, and the fill of the banner action |  |
| inverseSurface | #302F35 | #E5E1E8 | inverseSurface | INV.bg, tooltip | Snackbar, tooltip |  |
| inverseOnSurface | #F3EFF8 | #302F35 | inverseOnSurface | INV.on, tooltip | Text on inverseSurface |  |
| inversePrimary | #C3C0FF | #4E4BB2 | inversePrimary | INV.pri | Snackbar action |  |
| scrim | rgba(0,0,0,0.32) | rgba(0,0,0,0.5) | ext.scrim, whose alpha sets the dialog window's dim. colorScheme.scrim is #000000 | SCRIM | Behind dialogs | Dark uses 50% so the dialog separates from a busy photo |
<!-- colour:end -->

### Fixed colours on the photo

The same in both themes, because the photo under them does not change with the theme. Compose: `CensorkaColors.overlay`.

<!-- overlay:start -->
| Token | Value | Was | Use |
|---|---|---|---|
| accent | #C3C0FF | LIME | Corner knobs on polygons and match angle ends, layer handles, polygon close ring, snap guides and their diamonds, match angle line, snap and match angle readouts |
| onAccent | #241C88 | hard-coded | Text on the snap and match angle readouts, and the snap readout's magnet |
| ink | #131318 | hard-coded | Keyline around white strokes and accent knobs, magnifier ring, edge of the dashed line from the finger to a stroke the ruler holds off, rotate icon on the ruler, check mark on light swatches |
| inkFaint | rgba(19,19,24,0.16) | rgba(0,0,0,0.16) | Pixel grid in the eyedropper magnifier |
| inkSoft | rgba(19,19,24,0.3) | touchAt | The stand-in for blur and pixelate in the brush size preview until its effect is made, and in layer thumbnails |
| mask | rgba(19,19,24,0.62) | ruler body, crop mask rgba(0,0,0,0.62) | Ruler body, area outside the crop and under a turning crop image |
| pill | rgba(19,19,24,0.86) | 0.86 readout, 0.82 compare | Original pill while comparing in the editor, eyedropper readout |
| paper | #FFFFFF | hard-coded | Dashes round an area being drawn and from the finger to a stroke the ruler holds off, selected layer outline, crop frame and handles, ruler grip icon and rotate handle, magnifier ring, brush outline, readout text, check on dark swatches |
| paperStrong | rgba(255,255,255,0.9) | 0.9 edges and major ticks, 0.8 minor ticks | Ruler edges and ticks |
| paperSoft | rgba(255,255,255,0.45) | crop thirds | Rule of thirds lines |
| paperFaint | rgba(255,255,255,0.16) | ruler grip | Move ruler button fill |
| backdrop | #000000 | DraftExportViewer | Behind the image in the export preview |
| shade | rgba(0,0,0,0.6) | DraftExportViewer | Top of the export preview's shade, fading to clear below its file name |
<!-- overlay:end -->

### State layers

A layer of the content colour over the container: hover 8%, focus 10%, pressed 10%, dragged 16%. Disabled containers use the content colour at 12%. This replaces the two hand-picked colours behind the open More button (C8). The canvas draws that button with the pre-blended result, `state.blend.moreOpen`: #CAC7EB light, #55546D dark.

### Excluded

These are in the frames but are not theme tokens:

- Sample photo and thumbnail art: the scene, the paper, the mosaic, the style tile previews, the recent image drawings, the hue gradient. 49 values, listed in `docs/theme-tokens.json` under `excluded.sampleArt`.
- Redaction palette, which is product data the user picks from: black `#000000`, white `#FFFFFF`, grey `#6E6B62`, a colour picked from the image, a custom colour.
- App icon colours. The icon's periwinkle `#8F8CF7` is the source of the roles above, but the icon keeps its own values as drawn.
- A layer at 40% preview opacity is user data, not a colour.

## Type

Roboto Flex for text on its variable weight axis, Roboto Mono for numbers. Mono is loaded at weight 500 only. Size and line height in sp, tracking in px.

<!-- type:start -->
| Style | Size / line height | Weight | Tracking | Compose | Use | Why it differs from M3 |
|---|---|---|---|---|---|---|
| headlineMedium | 28 / 36 | 600 | 0 | headlineMedium | App name on About |  |
| headlineMediumEmphasized | 28 / 36 | 700 | 0 | headlineMediumEmphasized | Large page titles on Export and Settings, the start screen empty state title |  |
| headlineSmallEmphasized | 24 / 32 | 650 | 0 | headlineSmallEmphasized | Sheet and dialog titles |  |
| titleLarge | 22 / 28 | 600 | 0 | titleLarge | Top app bar title when collapsed, crop bar title, About bar title | 600 instead of 400 to match the heavier headings |
| titleLargeEmphasized | 22 / 28 | 650 | 0 | titleLargeEmphasized | App name in the start screen header | 650 instead of the M3 emphasized 500, matching our heavier titles |
| titleMedium | 16 / 24 | 650 | 0 | titleMedium | Card titles including start cards, labels on 56 dp buttons (Save copy, Paste image, Open image) | 650 instead of 500 |
| titleSmall | 15 / 20 | 600 | 0 | titleSmall | Row titles inside sheets and panels: layer names, style card names, switch rows, history steps | 15/20 at 600 instead of 14/20 at 500 so the title holds its own over a 13 sp second line |
| bodyLarge | 16 / 24 | 400 | 0 | bodyLarge | Settings and About list titles, radio labels, menu items, field input, start screen supporting text | Tracking 0 instead of 0.5, matching every frame |
| bodyMedium | 14 / 20 | 400 | 0 | bodyMedium | Supporting text in lists and dialogs, snackbar text, banners, start card text | Tracking 0 instead of 0.25 |
| bodyCompact | 13 / 18 | 400 | 0 | ext.bodyCompact | Second line in 56 dp sheet rows and history steps, Export file details, panel captions, the size under Crop's title | Own style between bodyMedium and bodySmall for dense sheet rows |
| bodySmall | 12 / 16 | 400 | 0 | bodySmall | Field label and support text, layer pill and strip second line, tooltip, Undone tag, copyright | Tracking 0 instead of 0.4 |
| labelLarge | 14 / 20 | 600 | 0.1 | labelLarge | Chips, segmented buttons, section headers, slider and value labels | 600 instead of 500, our chips are 44 dp and need the weight |
| labelLargeEmphasized | 14 / 20 | 650 | 0.1 | labelLargeEmphasized | Every button label up to 48 dp, text buttons, snackbar action, layer pill and strip title, Original pill |  |
| labelSmall | 12 / 16 | 650 | 0 | labelSmall | Layer count badge, Now tag in history, names under the icons in crop's bottom row | 12 sp at 650 instead of 11 sp at 500 |
| monoSmall | 13 / 20, mono | 500 | 0 | ext.monoSmall | Zoom chip with the zoom and the view angle, eyedropper hex readout, the values on the transform menu's tabs |  |
| monoMedium | 14 / 20, mono | 500 | 0 | ext.monoMedium | Values next to labels (60%, 5%, 90), commit hash |  |
| monoLarge | 16 / 24, mono | 500 | 0 | ext.monoLarge | File name on Export, crop angle, hex input, match angle readout |  |
| monoDisplay | 18 / 24, mono | 500 | 0 | ext.monoDisplay | Snap readout on the zoom chip line while turning the ruler | Own style: the only readout read mid gesture, over the photo |
<!-- type:end -->

## Shape

Corner radius in dp. Full means half the shorter side: 22 on a 44 dp button, 24 on a 48 dp button, 32 on the 64 dp toolbar. Full is not a number token, so a radius of 22 or 24 in a frame is fine when it is half the height.

<!-- shape:start -->
| Token | Radius | Compose | Use | Why it differs from M3 |
|---|---|---|---|---|
| none | 0 | RectangleShape |  |  |
| glyph | 2 | ext.glyph | Small marks: What is removed bullets, crop side handle ends, slider inner corners | Own token for tiny marks |
| extraSmall | 4 | extraSmall | Text field, tooltip, inner corners of settings groups, image thumbnails |  |
| small | 8 | small | Snackbar, inner corners of segmented groups |  |
| medium | 12 | medium | Menu items, list thumbnails, colour pair, selected menu option |  |
| chip | 14 | ext.chip | Chips, stepper and move keys, layer pill | Own token: 14 on a 44 dp chip instead of M3 8 on 32 dp |
| large | 16 | large | Rows inside sheets, preview tiles, history steps, snap readout, colour field, selected toolbar tool and pressed ruler button, lead tile in start cards |  |
| largeIncreased | 20 | largeIncreased | Menus, banners, square export actions, ends of settings groups |  |
| panel | 24 | ext.panel | Style cards, transform menu, Export cards | Own token: large 16 plus 8 padding, so inner tiles stay concentric |
| extraLarge | 28 | extraLarge | Dialogs, start screen cards, About icon, a wide window's brush bar |  |
| extraLargeIncreased | 32 | extraLargeIncreased | Top corners of bottom sheets |  |
| full | half the shorter side | CircleShape or RoundedCornerShape(50) | Buttons, icon buttons, toolbar, strips, badges, pills, switch, radio |  |
<!-- shape:end -->

## Spacing

<!-- spacing:start -->
| Step | Use |
|---|---|
| 0 |  |
| 2 | Gap between segments, between grouped list items and between toolbar items |
| 4 | Gap between rows in a sheet and between crop ratio chips, gap before the form dots, gap between the buttons at the end of an options row |
| 6 | Editor top bar gap, options row gap for the layer row, slider gap, gap inside segments |
| 8 | Default gap between chips and buttons, toolbar padding, menu padding, icon gap in buttons of every size |
| 10 | Gap in the zoom chip, start padding of the Original pill, sides of the match angle readout, gap above the eyedropper readout, inside Export cards |
| 12 | Gap between a leading icon and text in banners and strips, between style cards, side padding of crop ratio chips |
| 14 | Chip and card side padding, Export page column gap, menu icon gap, leading padding of buttons with an icon |
| 16 | Screen edge in the editor, lists, Export and the start screen, list row side padding, gap in list rows, start card padding |
| 20 | Sheet side padding, snackbar sides, padding of text-only buttons, gap between sheet sections |
| 24 | Dialog padding, gap before dialog actions, settings section gap |
| 28 | Bottom inset on pages, sheets and the start screen |
| 32 | Side padding of centred empty states, empty state art to title |
<!-- spacing:end -->

## Sizes, icons and strokes

<!-- size:start -->
| Size token | dp | Use |
|---|---|---|
| pill | 32 | Original pill while comparing, eyedropper and match angle readouts, switch track |
| control | 44 | Visual height of chips, buttons, text buttons, row icon buttons, stepper keys and snackbar actions. Hit area is touchTarget |
| controlLarge | 48 | Round editor buttons, top bar, toolbar items, segmented groups, menu items, colour swatches, footer buttons in the layers sheet |
| row | 56 | One line rows, rows in sheets, text field, square export actions, 56 dp buttons including Paste image and Open image, radio rows |
| bar | 64 | A wide window's toolbar and strips, start screen header |
| rowTwoLine | 72 | Two line About rows, ruler band |
| touchTarget | 48 | Minimum hit area of anything tappable. A 44 dp control keeps its 44 dp look and gets a 48 dp hit area |

| Icon token | dp | Use |
|---|---|---|
| xsmall | 18 | Chevron on the ruler menu's Step row, Add and Subtract segments, orientation mark in crop ratio chips, Original pill |
| small | 20 | Icons in chips and 44 dp buttons, trailing chevrons and links, ruler menu items, magnet on the snap readout, checks on swatches and style cards |
| medium | 22 | Icons in 44 dp row buttons, list rows, strips, stepper keys, the ruler button in the options row, rotate handle on the ruler, check in the ruler menu's steps |
| large | 24 | Round editor buttons, toolbar tools, list leading icons, banners, layer menu items, grip on the ruler |

Icon stroke 2, check marks 2.5. Icons are drawn on a 24 grid with round ends and round corners. Every icon is drawn in this style, never taken from Material Symbols or another icon set.

| Stroke token | dp | Use |
|---|---|---|
| hairline | 1 | Chip and icon button borders, outlined buttons, light theme edge, swatch and thumbnail edges |
| regular | 2 | Radio ring, switch border, focused field, selected card and row ring |
| thick | 3 | Ring around the selected colour swatch |
| overlayKeyline | 1.5 | Ink keyline around white marks on the photo, crop frame |
<!-- size:end -->

## Touch target

Every tappable element has a hit area of at least 48 by 48 dp. Visual sizes do not change: a 44 dp chip or button draws at 44 and its hit area extends 2 dp past each edge. Two hit areas never overlap, so 44 dp controls sit at least 4 dp apart.

An icon button with no container (the eye, lock and more buttons in rows, dismiss buttons in strips and snackbars) uses a 48 dp slot. The icon stays the same size, so nothing visible changes.

In Compose, Material 3 components apply Modifier.minimumInteractiveComponentSize() themselves when they have an onClick, and LocalMinimumInteractiveComponentSize defaults to 48.dp. For our own 44 dp controls, put minimumInteractiveComponentSize() before the size modifier, or wrap the 44 dp visual in a 48 dp clickable Box. The modifier reserves 48 dp in layout, so a row of 44 dp chips at an 8 dp visible gap uses Arrangement.spacedBy(4.dp).

```kotlin
// Our 44 dp chip: draws at 44, takes touches across 48.
Box(
    Modifier
        .minimumInteractiveComponentSize()
        .height(44.dp)
        .clip(RoundedCornerShape(14.dp))
        .clickable(onClick = onClick),
)
```

## Elevation

Shadows as CSS for the canvas, with a Compose elevation to start from. Level 1 is for the light theme only. In dark the round buttons already stand off the photo by colour. The light theme adds a 1 dp `outlineVariant` hairline (`edge`) to menus, panels, strips and unselected segments that float over the photo.

<!-- elevation:start -->
| Token | Light | Dark | Compose | Use |
|---|---|---|---|---|
| level1 | 0 1px 3px rgba(0,0,0,0.3) | none | 1 dp | Round editor buttons, the zoom chip, option chips and the view hint in light theme |
| level2 | 0 4px 12px rgba(0,0,0,0.3) | 0 4px 12px rgba(0,0,0,0.3) | 3 dp | Snap readout while turning the ruler |
| level3 | 0 6px 16px rgba(0,0,0,0.4) | 0 6px 16px rgba(0,0,0,0.4) | 6 dp | A wide window's toolbar and brush bar. The snackbar gets the same 6 dp from Material's default |
| level4 | 0 8px 24px rgba(0,0,0,0.25) | 0 8px 24px rgba(0,0,0,0.5) | 8 dp | Menus, dialogs, and in a wide window the transform menu and strips |
| dockedPanel | 0 -3px 12px rgba(0,0,0,0.13) | 0 -3px 12px rgba(0,0,0,0.13) | cast upward | The editor's docked panel on a phone |
| sheet | 0 -8px 24px rgba(0,0,0,0.45) | 0 -8px 24px rgba(0,0,0,0.45) | 8 dp, cast upward | Bottom sheets |
| edge | inset 0 0 0 1px `color.outlineVariant` | none |  | Light theme hairline on menus, panels, strips and unselected segments over the photo |
| overlay | 0 0 0 3px #FFFFFF, 0 0 0 5px #12140E, 0 10px 24px rgba(0,0,0,0.5) | 0 0 0 3px #FFFFFF, 0 0 0 5px #12140E, 0 10px 24px rgba(0,0,0,0.5) |  | Magnifier ring and drop shadow, both themes |
<!-- elevation:end -->

## Layout

| Token | Value | Use |
|---|---|---|
| canvas | 390 by 844 | Frame size |
| screenMargin | 16 | Editor chrome, settings and About lists, Export, start screen |
| pageMargin | 20 | Bottom sheets and snackbar sides only. On the start screen and Export the snackbar takes screenMargin and sits 12 above the buttons |
| sidePanelWidth | 390 | Side panel in a wide editor window, at the right. Holds the layers, style, brush and history sheets and the crop controls. Same width as the phone frames, so their content keeps its drawn width |
| pageMaxWidth | 640 | Widest a Start, Settings, About or Export page gets, screenMargin included. The page sits centred in a wider window |
| statusBarInset | 44 | Top of every screen |
| bottomInset | 28 | Bottom padding on pages, sheets and the start screen. Pages and the start screen end `layout.screenMargin` above a navigation bar with buttons, and clear of a gesture bar's inset, where that is more |
| editor.topBarY | 44 | Top bar, 48 high |
| editor.zoomChipY | 100 | Zoom chip with the zoom and the view angle, 44 high |
| editor.optionsY | 720 | Options row of the docked panel, 44 high, 358 wide. The panel starts 8 above it |
| editor.toolbarY | 772 | Tool row of the docked panel, 48 high, ends on the navigation bar (`editor.bottomInset`, 24 for a gesture bar). With none, or one lower than 8, 8 stays below it |
| topAppBar | 108 | 44 status bar plus a 64 bar, padding 44 16 0 4. The app does not read this value. Pages draw a `size.bar` bar under the real status bar inset, and the start screen works from `size.statusBarInset` and `size.bar` |
| snackbar | 20 from the sides, 100 from the bottom | Clears the toolbar. On the start screen it is 16 from the sides and 12 above the buttons, or at the bottom of a short window, where the buttons scroll. A refused button's reason goes 12 above it |
| editor.toast | 12 above the docked panel or a wide window's floating options, 16 from the sides at least | Names an undo or redo. Same pill as the start screen's, takes no room and lets touches through |
| start.header | 44, 64 high, padding 0 4 0 16 | App name and the About and Settings buttons |
| start.content | 116 from the top, 16 between the card and the empty state | Ends 16 above the buttons |
| start.actions | 16 from the sides, 28 from the bottom (`bottomInset`), or 16 above a navigation bar with buttons or clear of a gesture bar's inset where that is more, 8 apart | Open image above Paste image, both 56 high. A refused Paste's reason toast sits 12 above the stack and takes no room |

## Components

Each component in terms of tokens. The canvas board `ThemeComponents.dc.html` draws the main ones.

<!-- components:start -->
| Component | Tokens |
|---|---|
| chip | height: `size.control`; paddingX: `spacing.14`; gap: `spacing.8`; shape: `shape.chip`; border: `stroke.hairline` `color.outlineVariant`; container: `color.floatingSurface`; label: `typography.labelLarge` `color.onSurface`; icon: `icon.small`; selected: container `color.secondaryContainer`, content `color.onSecondaryContainer`, border `color.primary` in light and `color.secondaryContainer` in dark; elevation: `elevation.level1`; hitArea: `size.touchTarget` |
| iconButtonRound | size: `size.controlLarge`; shape: `shape.full`; container: `color.surfaceContainer`; icon: `icon.large`; elevation: `elevation.level1`; use: Editor top bar, crop bar, page back buttons have no container |
| iconButtonRow | size: `size.control`; shape: `shape.full`; container: `color.surfaceContainer`; border: `stroke.hairline` `color.outlineVariant`; icon: `icon.medium`; pressed: container `color.secondaryContainer`, border as chip; hitArea: `size.touchTarget` |
| button | height: `size.control`; shape: `shape.full`; paddingX: `spacing.20`; paddingWithIcon: `spacing.14` start, `spacing.20` end; iconGap: `spacing.8`; icon: `icon.small`; label: `typography.labelLargeEmphasized`; variants: filled `color.primary`, tonal `color.secondaryContainer`, outlined `stroke.hairline` `color.outline`, danger outlined `color.error`; hitArea: `size.touchTarget` |
| textButton | height: `size.control`; shape: `shape.full`; paddingX: `spacing.12`; label: `typography.labelLargeEmphasized` `color.primary`; hitArea: `size.touchTarget` |
| buttonLarge | height: `size.row`; shape: `shape.full`; paddingWithIcon: `spacing.20` start, `spacing.24` end; iconGap: `spacing.8`; icon: `icon.large`; label: `typography.titleMedium` |
| squareAction | size: `size.row`; shape: `shape.largeIncreased`; container: `color.secondaryContainer`; icon: `icon.large`; use: Share and copy next to Save copy, Take photo next to Open image; hitArea: `size.touchTarget` |
| topBarButton | height: `size.controlLarge`; width: 80; shape: `shape.full`; label: `typography.labelLargeEmphasized`; use: Export, Apply, Reset in 48 dp bars |
| segmented | height: `size.controlLarge`; heightInOptionsRow: `size.control`; gap: `spacing.2`; paddingX: `spacing.14`; iconGap: `spacing.6`; unselectedWidth: 58 in the options row, an icon with the form dots, also for a shape without them. Its icon is centred; outerShape: `shape.full`; innerShape: `shape.small`; selectedShape: `shape.full`; container: `color.surfaceContainerHighest`; selected: `color.primary` with `color.onPrimary`; label: `typography.labelLarge`; hitArea: `size.touchTarget` |
| editorPanel | shape: `shape.largeIncreased` top corners; container: `color.surfaceContainerHigh`, also under the navigation bar; elevation: `elevation.dockedPanel`; gap: `spacing.8` above the options row, between it and the tool row, and at least that below; optionsRow: `size.control` controls on the screen margins with no shadow of their own, and a tool with no options leaves the tool row alone; toolRow: six `size.controlLarge` tools spread evenly between the screen margins, or margins down to `spacing.6` on a narrow phone, and narrower than that it scrolls with `components.scrollShade`; transform: grows the panel upwards, `spacing.12` from its edge, with `transformMenu` in it; size: the brush or eraser size in `typography.monoMedium`, then its slider, then the settings button; settingsButton: a chip with the sliders icon and no label, after the slider for the brush and the eraser and pinned after the shape chips for Select; endButtons: the settings, snap and ruler buttons stand `spacing.4` apart, so their `size.touchTarget` touch areas meet |
| brushBar | use: the brush's options row in a wide window, a phone has it in `editorPanel`; maxWidth: 480; width: the free space between the toolbar and the side panel, `layout.screenMargin` from both, up to maxWidth; bottom: `layout.screenMargin` above the navigation bar, or from the bottom edge with none, and the image ends `spacing.8` above the bar; padding: `spacing.8` `layout.screenMargin`, around `size.control` controls with no shadow of their own; shape: `shape.extraLarge`; container: `color.surfaceContainerHigh`; elevation: `elevation.level3`; size: as in `editorPanel`, with the ruler menu's button at the end while the ruler is on |
| toolbar | use: the side toolbar of a wide window; height: `size.bar`; padding: `spacing.8`; gap: `spacing.2`; shape: `shape.full`; container: `color.surfaceContainerHigh`; elevation: `elevation.level3`; item: `size.controlLarge`; selectedItem: `size.controlLarge` square, `shape.large`, `color.primary`; forms: the picked Brush has the two form dots `spacing.4` from its right edge, the icon stays centred; divider: 1 by 24, `color.outlineVariant`, spaced by the toolbar gap alone; scroll: a bar longer than its room scrolls, with `components.scrollShade` |
| scrollShade | use: each end that hides something, in the toolbar, a phone's tool row and the options row; size: 24; color: `color.outlineVariant`, fading in to the end, in the options row on the controls alone and not on what is behind them |
| magnifierButton | base: `components.chip` with its label and its selected look while on; shape: `shape.full`, with the zoom chip's edge; place: on the zoom chip's line at the right, for the brush and the eraser |
| editorTopBar | y: `layout.editor.topBarY`; height: `size.controlLarge`; gap: `spacing.6`; actionGroup: three 48 dp buttons in one `shape.full` `color.surfaceContainer` pill |
| zoomChip | height: `size.control`; paddingX: `spacing.14`; gap: `spacing.10`; shape: `shape.full`; label: `typography.monoSmall` `color.onSurfaceVariant`; container: `color.floatingSurface`; note: Crop shows the zoom alone, at the start of the straighten angle's line |
| cropButton | base: `components.zoomChip` container, elevation and height, as wide as it is high; icon: `icon.medium` `color.onSurface`; place: `spacing.8` right of the zoom chip |
| badge | minSize: 20; paddingX: `spacing.6`; shape: `shape.full`; container: `color.primary`; label: `typography.labelSmall` `color.onPrimary` |
| tooltip | height: 24; paddingX: `spacing.8`; shape: `shape.extraSmall`; container: `color.inverseSurface`; label: `typography.bodySmall` `color.inverseOnSurface`; note: Material's PlainTooltip, whose own minimum height is the 24 |
| sheet | shape: `shape.extraLargeIncreased` top corners; padding: 0 `spacing.20` `spacing.28`; container: `color.surfaceContainerLow`; elevation: `elevation.sheet`; handle: 32 by 4, `shape.full`, `color.outline`, margin `spacing.12` 0; title: `typography.headlineSmallEmphasized`; sectionGap: `spacing.20`; scrim: none, so the image behind stays true to colour |
| sheetRow | height: `size.row`; shape: `shape.large`; container: `color.surfaceContainerHigh`; gap: `spacing.4` between rows; title: `typography.titleSmall`; supporting: `typography.bodyCompact` `color.onSurfaceVariant`; thumbnail: 40, `shape.medium`; selected: `color.secondaryContainer`; history uses a `stroke.regular` `color.primary` ring |
| listItem | height: `size.row` one line, `size.rowTwoLine` two lines; paddingX: `spacing.16`; gap: `spacing.16`; groupGap: `spacing.2`; shape: `shape.largeIncreased` at group ends, `shape.extraSmall` inside; container: `color.surfaceContainer`; title: `typography.bodyLarge`; supporting: `typography.bodyMedium` `color.onSurfaceVariant`; sectionHeader: `typography.labelLarge` `color.primary`, margin 0 `spacing.16` `spacing.6`; sectionGap: `spacing.24` |
| menu | width: 200; widthWithSlider: 260; padding: `spacing.8`; shape: `shape.largeIncreased`; container: `color.surfaceContainerHighest`; elevation: `elevation.level4` plus `elevation.edge`; item: `size.controlLarge`, `shape.medium`, padding 0 `spacing.12`, icon gap `spacing.14`, `typography.bodyLarge`; room: `oneOffSizes.menuShadowRoom` of clear room on each side inside its popup; note: EditorMenu in editor/EditorMenu.kt draws every menu at these tokens, with the hairline in light theme only, below its anchor or above it as Material places a dropdown menu. width is the least a menu takes, and it grows with its longest item. The layer menu is widthWithSlider, fixed |
| dialog | width: 328; pinningHeight: 288; scrolling: the card stays between the system bars and above the keyboard, and scrolls where it does not fit. In a dialog with number fields the fields scroll and the buttons stay in view, from `components.dialog.pinningHeight` up. Lower than that the whole card scrolls; padding: `spacing.24` `spacing.24` `spacing.20`; shape: `shape.extraLarge`; container: `color.surfaceContainerHigh`; elevation: `elevation.level4`; title: `typography.headlineSmallEmphasized`; body: `typography.bodyMedium` `color.onSurfaceVariant`; actionsGap: `spacing.24` after text, `spacing.12` after a radio list because each radio row carries its own 16; actions: text buttons, gap `spacing.8`, end aligned. A third one, as Original size in Resize, stands at the start, on a line of its own above them where the three do not fit |
| snackbar | shape: `shape.small`; padding: 6 4 6 16; container: `color.inverseSurface`; text: `typography.bodyMedium` `color.inverseOnSurface`; action: `typography.labelLargeEmphasized` `color.inversePrimary`; elevation: 6 dp, Material's default, the Compose value of `elevation.level3` |
| banner | shape: `shape.largeIncreased`; padding: 14 8 14 16; gap: `spacing.12`; variants: info `color.tertiaryContainer`, warning `color.errorContainer`; text: `typography.bodyMedium` |
| panel | use: the transform menu in a wide window, a phone has it in `editorPanel`; shape: `shape.panel`; padding: 12 14; container: `color.surfaceContainerHigh`; elevation: `elevation.level4` plus `elevation.edge` |
| transformMenu | title: `typography.titleSmall`, with Reset as a text button at the end, in a `size.control` line, `spacing.8` above the tabs; tabs: `size.controlLarge` high, `spacing.2` apart, `shape.small` inside and fully round at the row's two ends, label `typography.labelLarge`, value `typography.monoSmall`, picked `color.primary`, others `color.surfaceContainerHighest`, Size 1.35 times as wide as the others, W and H in its place as wide as the others, or each as wide as its text plus an equal part of the rest where that cuts a value short; controls: `spacing.12` below the tabs, `spacing.4` apart, the lock, the chain on the size tabs, a key, the dial, a key; lock: a `size.control` square in ext.chip with a `stroke.hairline` edge, `color.secondaryContainer` while on; chain: the same square, with a whole chain while on and a broken one while off; key: `size.controlLarge` by `size.control` in ext.chip, `color.surfaceContainerHighest`; dial: `size.control` high, with the ticks and the marker of `straightenRuler`, the ticks run under a marker that stays in the middle and fade over 18% of the width at each end, a dp is 1 pixel or 0.3 degrees; lockedBadge: `badge` with a lock of `oneOffSizes.lockBadgeIcon` on the transform button while any control is locked |
| strip | use: match angle and the eyedropper in a wide window, a phone has them in `editorPanel`; height: `size.bar` with text and a button; shape: `shape.full`; padding: 0 `spacing.8` 0 `spacing.20`; container: `color.surfaceContainerHigh`; elevation: `elevation.level4` plus `elevation.edge` |
| card | shape: `shape.extraLarge`; padding: `spacing.14`; gap: `spacing.10`; container: `color.surfaceContainer`; title: `typography.titleMedium` |
| textSheet | pane: 420 high under the title and the chips, and it alone scrolls; chips: ext.chip 40 high, `spacing.8` apart, `spacing.12` above and below; dot: 6, `shape.full`, `color.primary`, on the chip of a group that is on; sectionGap: `spacing.20`; fontName: `typography.titleLarge` in the font's own letters; fontRow: `size.rowTwoLine`, `color.surfaceContainer`, `spacing.2` apart |
| styleCard | height: 100; padding: `spacing.8`; shape: `shape.panel`; tile: 52 high, `shape.large`; selected: `color.secondaryContainer` with a `stroke.regular` `color.primary` ring |
| field | height: `size.row`; shape: `shape.extraSmall`; border: `stroke.regular` `color.primary` when focused; paddingX: `spacing.16`; label: `typography.bodySmall` `color.primary`, box at 12 from the edge; input: `typography.bodyLarge` |
| slider | height: `size.control`; track: 16; handle: 4 by 44; gap: `spacing.6`; outerShape: `shape.full`; innerShape: `shape.glyph`; active: `color.primary`; inactive: `color.secondaryContainer` |
| switch | track: 52 by 32; thumb: 24 on, 16 off; border: `stroke.regular`; on: `color.primary` with `color.onPrimary` thumb; off: `color.surfaceContainerHighest` with `color.outline` |
| radio | touch: `size.touchTarget`; ring: 20; dot: 10; border: `stroke.regular`; rowMinHeight: `size.row` |
| swatch | touch: `size.controlLarge`; dot: 40; selectedDot: 36; selectedRing: `stroke.thick` `color.primary`; edge: `stroke.hairline` `color.outline` |
| startHeader | height: `size.bar`; padding: 0 4 0 16; title: `typography.titleLargeEmphasized`; actions: About and Settings, `size.controlLarge` round buttons, `color.onSurfaceVariant` |
| dockedBar | use: the buttons at the bottom of Export and of the start screen's drafts, and Export's header takes the same fill; container: `color.background`, `color.surfaceContainerHigh` while content is under it, with animateColorAsState's default spring; width: the whole window, also under the navigation bar, with the buttons kept to `layout.pageMaxWidth`; padding: `spacing.12` above the buttons |
| startActions | button: `components.buttonLarge`; width: full, `layout.screenMargin` from each side; paste: tonal, `color.secondaryContainer`, greyed in the disabled colours while the clipboard holds no image; open: filled, `color.primary`; takePhoto: `components.squareAction` beside open, hidden with no camera app; gap: `spacing.8` |
| draftRow | use: a draft on the start screen, a `components.listItem` with a picture; padding: `spacing.12` `spacing.16`; lead: `components.imageThumbnail` at sizeInDraftRow, or the tile of `components.startCard` in the middle of the same slot for a damaged draft; text: when the draft was saved as the title, the layer count under it; label: `components.listItem` sectionHeader, `spacing.16` below a start card; swipe: `components.swipeBin` |
| swipeBin | use: the room a swiped draftRow leaves, up to 6 from the row; shape: `shape.largeIncreased`, or half its width when that is less; pale: `color.errorContainer`, in the dark theme at 0.4 over `color.background`, with the outlined bin in `color.onErrorContainer`; loose: `color.error` with the filled bin in `color.background`, in the dark theme `color.errorContainer` with `color.onErrorContainer`; icon: `icon.large`, 1.25 of it while loose; corners: the row takes `shape.medium` while it is held and `shape.largeIncreased` once it is loose, and the rows beside it keep theirs |
| startCard | shape: `shape.extraLarge`; padding: `spacing.16`; gap: `spacing.12`; leadGap: `spacing.16`; textGap: `spacing.2`; container: `color.surfaceContainer`; title: `typography.titleMedium`; body: `typography.bodyMedium` `color.onSurfaceVariant`; lead: 52 dp tile at `shape.large` on `color.surfaceContainerHigh`; actions: outlined and filled 44 dp buttons, end aligned, `spacing.8` apart; note: Roomier than the Export card (14 and 10) because it sits alone on the start screen; leadSize: 52 |
| emptyState | art: the app icon, as on About, in a 200 dp box, 140 when a start card is shown; title: `typography.headlineMediumEmphasized`; titleGap: `spacing.32`, `spacing.24` with a card; body: `typography.bodyLarge` `color.onSurfaceVariant`, `spacing.8` below the title; hint: `typography.bodyMedium` with an `icon.small` share icon, `spacing.12` gap, `spacing.20` below the body; padding: 0 `spacing.16` |
| aboutIcon | size: 96; shape: `shape.extraLarge`; border: `stroke.hairline` `color.outlineVariant` |
| colourPicker | squareHeight: 160; squareShape: `shape.large`; knob: 24; knobRing: `stroke.thick` `overlay.paper` with a `stroke.hairline` `overlay.ink` keyline; hueTrack: `components.slider.track`; pairWidth: 72; pairHeight: `size.controlLarge`; pairShape: `shape.medium` |
| readoutPill | height: `size.pill`; shape: `shape.full`; container: `overlay.pill`; comparePadding: `spacing.10` start, `spacing.14` end; eyedropperPadding: `spacing.6` start, `spacing.12` end; gap: `spacing.8`; swatch: 20 |
| magnifier | diameter: 160; offset: 144; offsetWithReadout: 160; readoutGap: `spacing.10`; zoom: 2.5; eyedropperZoom: 8; shadowY: 10; shadowBlur: 24; shadowColor: rgba(0,0,0,0.5); elevation: `elevation.overlay`; background: `color.canvas`; note: Offsets run from the finger to the magnifier centre. One source pixel is 8 dp in the eyedropper. zoom is the most the brush magnifier enlarges. For a brush too wide to keep its outline `oneOffSizes.magnifierBrushMargin` inside the edge at 2.5, it enlarges less, and at 1 or less it hides (brushMagnifierZoom and brushMagnifierShows in editor/Magnifier.kt). The Corners step of crop shows the held corner in the same magnifier, always at zoom |
| ruler | height: `size.rowTwoLine`; control: 32; minorTick: 8; majorTick: 14; minorSpacing: 10; majorSpacing: 50; tickWidth: `stroke.hairline` minor, `stroke.regular` major; container: `overlay.mask`; ticks: `overlay.paperStrong`, mirrored on both long sides, each pointing inward from its edge; edges: `stroke.overlayKeyline` `overlay.paperStrong` along both long sides; grip: `components.ruler.control` circle of `overlay.paperFaint` halfway along the band, centred on its middle line, so 6 dp stay clear of the long ticks on each side, with an `icon.large` `overlay.paper` grip icon; rotateHandle: `components.ruler.control` circle of `overlay.paper` level with the grip, with an `icon.medium` `overlay.ink` rotate icon, `oneOffSizes.rulerHandleAlong` from the grip |
| straightenRuler | width: 300; height: 36; minorTick: 12; majorTick: 20; minorSpacing: `components.ruler.minorSpacing`; majorSpacing: `components.ruler.majorSpacing`; tickWidth: `stroke.hairline` `color.outline` minor, `stroke.regular` `color.onSurface` major; marker: as wide as the slider handle, full height, `shape.full`, `color.primary`; note: StraightenDial in editor/CropContent.kt, not Material's slider. Ticks and marker span the full width from -45 degrees at the left to 45 at the right, so a major tick marks every 15 degrees and the middle one 0. Ticks are centred on the height. Only a drag turns it, by the distance the finger moves in steps of a tenth of a degree, and a tap changes nothing. It sticks at 0 as `motion.zeroDetent` says |
| cropCell | height: 60; minWidth: 66; paddingX: `spacing.6`; gap: `spacing.4`; shape: `shape.large`; icon: `icon.large`; label: `typography.labelSmall`; content: `color.onSurfaceVariant`; selected: container `color.secondaryContainer`, content `color.onSecondaryContainer`; use: Turn left, Turn right, Mirror, Flip and Corners in crop's bottom row, an icon over a short name, `spacing.4` apart. Corners is selected while the image is the flat page. The row scrolls where the five do not fit |
| cropHandle | cornerLength: 22; sideLength: 28; thickness: 4; color: `overlay.paper`; position: just outside the frame. A side's handle is in the middle of the part between the corners' 24 dp reach that is on screen. The Corners step has a side's handle alone, in the middle of each side with room for one; sideShape: `shape.glyph` |
| editHandle | corner: 18; layer: 16; keyline: `stroke.regular` `overlay.ink`; fill: `overlay.accent`; use: corner on polygon corners and match angle ends, layer on a selected layer. The Corners step of crop has corner on the page's four, but for the one under the finger |
| editOutline | dash: 6; gap: 5; layerGap: 3; pending: `spacing.2` dash with the same gap; use: Dashes on an area being drawn and the match angle line. layerGap is how far a selected layer's outline sits outside it |
| imageThumbnail | use: a draft's row and Export's file card; size: 96; sizeInDraftRow: 72; fit: the whole image, never cropped, in the middle of a square slot that stays empty around it; shape: `shape.extraSmall`, on the image itself; edge: `stroke.hairline` `color.outline`; placeholder: a `color.surfaceContainerHigh` tile the size of the slot with an `icon.large` `color.onSurfaceVariant` image icon, until the image is decoded |
| bullet | size: 6; shape: `shape.glyph`; color: `color.primary`; gap: `spacing.8`; kept: `color.onSurfaceMuted`, on its text too, which is crossed out; use: What is removed list on Export |
<!-- components:end -->

### One-off sizes

Sizes drawn in one place only. They stay as named constants in the app and need no token. If a second place needs one, it becomes a token. Values are in dp.

| Size | Value | Frame |
|---|---|---|
| polygonCloseRing | 28 across, a 2.5 accent line on a 5 ink line | 8 |
| snapDiamond | 10 across | 18 |
| strokeConnectorDash | 3 dash, 3 gap | 7 |
| snapReadout | 88 wide and `size.control` high, on the zoom chip line, centred in the width after the zoom chip and at least `spacing.8` from it | 6 |
| rulerHandleAlong | 76 along the ruler from the grip in its middle to the centre of the rotate handle | 5 |
| matchReadoutOffset | 36 from the middle of the line | 38 |
| layerPillMaxWidth | 160, not drawn in a frame. An app limit for long names | 10 |
| magnifierBrushMargin | 40 between the brush outline and the magnifier's edge, so the outline takes at most half the magnifier. A brush too wide for that at `components.magnifier.zoom` makes the brush magnifier enlarge less, and hide once it would not enlarge | 16 |
| lockBadgeIcon | 14, the lock in the badge on the transform button | 19 |
| menuShadowRoom | 24 of clear room on each side of a menu inside its popup, as far as the `elevation.level4` shadow reaches, so the shadow fades with the menu. Not drawn in a frame | none |

## Motion

Every duration and curve the app sets. Durations in ms, distances in dp. A cubic curve is its two control points x1 y1 x2 y2, as in CSS `cubic-bezier()`. Files are under `androidApp/src/main/kotlin/moe/nikableh/censorka` unless they say shared. The values in `theme/` are tokens the app reads. The others stay where they are used and the table names the file.

### Curves

| Token | Curve | Android name | File | Use |
|---|---|---|---|---|
| emphasized | two cubic segments: 0.05 0, 0.133333 0.06 to 0.166666 0.4, then 0.208333 0.82, 0.25 1 to 1 1 | fast_out_extra_slow_in | theme/ScreenMotion.kt | Screens moving on open and close, and both screens after a back gesture is released |
| standard | 0.2 0 0 1 |  | theme/FormSlide.kt (StandardEasing) | Crop quarter turns, the form slide on the Rectangle and Ellipse buttons and the 4:3 and 16:9 crop chips, a new count in the snackbar |
| flip | 0.4 0 0.6 1 |  | editor/CropMotion.kt (FlipEasing) | Crop flips. It is symmetric about the middle, where the image passes through zero width |
| backGesture | 0.1 0.1 0 1 | BackGestureInterpolator | theme/ScreenMotion.kt | Turns the back gesture's progress into how far both screens shrink and the leaving one moves |
| linear | 0 0 1 1 |  |  | Screen fades, a thumbnail fading in, a layer's frame fading, the back gesture's release clock and seek timeline, and the crop motion's clock, which each turn or flip then eases |

### Screens

`theme/ScreenMotion.kt`, drawn by `shell/ScreenTransitions.kt`. The numbers are Android's own motion between activities.

| Token | Value | Use |
|---|---|---|
| moveMillis | 450 | Both screens move on `emphasized` when a screen opens or the back button closes it, as Android's activity_open and activity_close animations do |
| shift | 96 | How far both screens move, and where the screen under a back gesture starts |
| openFadeDelayMillis, openFadeMillis | 50, 83 | The opening screen fades in, on `linear`, after the delay. The screen under it stays opaque |
| closeFadeDelayMillis, closeFadeMillis | 35, 83 | The closing screen fades out, on `linear`, after the delay |
| backScale | 0.9 | Both screens shrink to this during a back gesture, on `backGesture` |
| backMargin | 8 | The least gap a back gesture leaves between the leaving screen and the display's edge |
| backReleaseMillis | 450 | After release the leaving screen grows back, moves `shift` on and fades out, and the screen under fills the display, on `emphasized` |
| backReleaseFadeShare | 0.2 | The leaving screen fades out in this share of the release, 90 ms |
| backScrimAlpha | 0.2 light, 0.8 dark | Black over the screen under a back gesture, fading out with the release. Both screens take the display's corner radius, or `shape.extraLarge` when the display reports none |
| backSeekMillis | 1000 | The timeline Navigation 3 seeks with the back progress. It draws nothing |

### Splash

The icon's own 450 ms fade and scale is brand art in `res/drawable/splash_icon.xml`, not a token. The system runs the exit.

### Editor

| Token | Value | File | Use |
|---|---|---|---|
| cropTurn | 240, `standard` for a quarter turn, `flip` for a flip | editor/CropMotion.kt (TURN_MILLIS), run by editor/CropCanvas.kt | The image and the crop frame move to their new place after Turn left, Turn right or a flip. Nothing moves while the system's animator duration scale is 0 |
| cropCorners | 420, `1 - (1 - t)^3` (ViewerMotion.glide) | editor/CropMotion.kt (CORNERS_MILLIS), run by editor/CropCanvas.kt | The photo and the outline move between the Corners step and crop, and the page goes flat or back into the photo on the way. Reset in either glides too. Nothing moves while the system's animator duration scale is 0 |
| formSlide | 200, `standard` | theme/FormSlide.kt (FORM_SLIDE_MILLIS) | On the Rectangle and Ellipse buttons and the 4:3 and 16:9 crop chips the lit dot slides to the new form, the icon and name slide half their height and cross fade, and the button's width follows. A new count of deleted drafts comes into the snackbar the same way, always from above, and the words that change with it cross fade |
| dialCoast | from 200 dp a second, Android's scroll fling (`rememberSplineBasedDecay`) | editor/TransformPanel.kt (COAST_FROM_DP) | The transform menu's dials coast on when let go of at this speed or faster. Nothing coasts while the system's animator duration scale is 0 |
| frameFade | 150, `linear`, and 700 after a key's last step | editor/SelectionOverlay.kt (FRAME_FADE_MILLIS, KEY_HOLD_MILLIS) | A layer's frame and handles fade out once a drag, two fingers, a dial or a key changes the layer, and back in when it ends. The rotate knob and its stem stay while a finger holds the knob, and snap guides always do. It cuts while the system's animator duration scale is 0 |
| zeroDetent | catch 3 degrees, release 5 degrees | shared domain/geometry/AngleDetent.kt (ZERO_DETENT_CATCH_DEGREES, ZERO_DETENT_RELEASE_DEGREES) | Two finger view rotation and the straighten ruler stick at 0. A turn towards 0 lands on it from 3 degrees away, and leaves it once it has gone 5 degrees past |

### Swipe to delete

`theme/SwipeMotion.kt`, drawn by `start/SwipeToDelete.kt`. Nothing springs while the system's animator duration scale is 0. The springs are `MaterialTheme.motionScheme`, Material's expressive one. In Material 3 1.5.0 `fastSpatial` has damping 0.6 and stiffness 800, `defaultSpatial` 0.8 and 380, `fastEffects` 1 and 3800.

| Token | Value | Use |
|---|---|---|
| breakAt | 160, and back under 0.8 of it to keep the draft | How far the finger goes before the row comes loose and a lifted finger deletes |
| back | `fastSpatial` | The row goes back to its place |
| corners | `fastSpatial` | The corners of the swiped row round to `shape.medium` as the swipe starts and to `shape.largeIncreased` as it comes loose, which they keep until it is home again |
| hold | 0.75 of the finger's way | How far a held row goes. Once loose it goes all of the finger's way, on from where it is, so nothing jumps |
| drag | 0.12 and 0.04 of the finger's way | How far a held row drags the nearest rows and the ones after them along, as Android's notifications do. They spring back on `fastSpatial` as the row comes loose, and stay there until it is home again |
| pop | `fastSpatial` to 1.25, from 9 sizes a second | The bin grows with a jump as it fills |
| leave | `defaultSpatial`, from 500 dp a second at least | The row leaves the way it was swiped, fading from 0.5 of its width on. The draft goes as soon as the row is out |
| closeUp | `defaultSpatial` | The rows below close the gap, or make room after Undo |
| colours | `fastEffects` | The red and the bin change colour |

### Images

| Token | Value | File | Use |
|---|---|---|---|
| thumbnailFade | 200, `linear` | ui/ImageThumbnail.kt (THUMBNAIL_FADE_MILLIS) | An image that arrives after its thumbnail slot fades in as the tile fades out. One that is there from the start shows at once |

### Material defaults

Menus open and close with Material's DropdownMenuPopup motion, bottom sheets with ModalBottomSheet's, and snackbars, tooltips and the slider with their own. The page bar's colour change on scroll uses animateColorAsState's default spring (`ui/PageTopBar.kt`), and so does the docked bar's.

## Compose mapping

```kotlin
val CensorkaShapes = Shapes(
    extraSmall = RoundedCornerShape(4.dp),
    small = RoundedCornerShape(8.dp),
    medium = RoundedCornerShape(12.dp),
    large = RoundedCornerShape(16.dp),
    largeIncreased = RoundedCornerShape(20.dp),
    extraLarge = RoundedCornerShape(28.dp),
    extraLargeIncreased = RoundedCornerShape(32.dp),
)

// Roles M3 has no slot for. Provided through a CompositionLocal next to MaterialExpressiveTheme.
@Immutable
data class CensorkaColors(
    val canvas: Color,
    val floatingSurface: Color,
    val onSurfaceMuted: Color,
    val onSurfaceDisabled: Color,
    val scrim: Color,
    val overlay: OverlayColors, // same instance in light and dark
    val isDark: Boolean, // dark drops the level 1 shadow and the edge hairline
)

@Immutable
data class CensorkaExtras(
    val glyph: Shape,   // 2 dp
    val chip: Shape,    // 14 dp
    val panel: Shape,   // 24 dp
    val bodyCompact: TextStyle,
    val monoSmall: TextStyle,
    val monoMedium: TextStyle,
    val monoLarge: TextStyle,
    val monoDisplay: TextStyle,
)
```

The colour scheme fills every slot in the colour table. Light `tertiaryFixed` and dark `tertiaryFixedDim` both feed `tertiaryFixed` in our table. It keeps a light fill with dark content in both themes.

## Migration

Each row folds a stray value into a token or gives a hard-coded value its token name. Helpers are the functions and blocks in `gen.mjs`, frames are the files in `out/` (each in a light and a dark version). Rows marked grows can push content; check the frame after the change. `gen.mjs` now draws every frame with these values; the frames column lists the frames each row changed.

<!-- migration:start -->
64 rows: 49 fold a stray value into a token (695 counted uses across the light and dark frames), 15 only give an existing value its token name. Uses count style declarations in the rendered frames; rows without a count need a helper edit that the counter cannot see.

| ID | From | To | Change | Helpers in the generator | Frames (light and dark) | Uses |
|---|---|---|---|---|---|---|
| C1 | #00201E text on the Fill button | `color.onTertiaryFixed` | name only | 9 Selection, editing zoomed: inline Fill button | SelectEdit | 3 |
| C2 | #1F3700 text on lime chips | `overlay.onAccent` | name only | ruler() angle chip, RulerSnap readout, MatchAngle readout | MatchAngle, RulerAngle, RulerPlace, RulerSnap, RulerSnapMenu, RulerStroke, SnapLayers | 7 |
| C3 | #12140E on the photo | `overlay.ink` | name only | outline, knob, touchAt, protractor, selection, magnifier, fresh, snap guide, swatch check on light swatches, sv knob | Compare, CustomColour, Eyedropper, Magnifier, MatchAngle, RulerSnap, SelectDraw, SelectEdit | 56 |
| C4 | #FFFFFF on the photo | `overlay.paper` | name only | outline, touchAt, ruler grip and rotate, crop frame and handles, selection, magnifier, readout, swatch check on dark swatches | Compare, Crop, CustomColour, Eyedropper, Magnifier, MatchAngle, RulerSnap, SelectDraw, SelectEdit | 48 |
| C5 | LIME #BDEA5F | `overlay.accent` | name only | knob, protractor, selection, ruler angle chip, RulerSnap, SnapLayers guide, fresh, magnifier crosshair, MatchAngle | MatchAngle, RulerSnap, SelectDraw, SelectEdit | 22 |
| C6 | Tooltip #2F312A on #F1F2E6 (light), #E3E3D8 on #2F312A (dark) | `color.inverseSurface`, `color.inverseOnSurface` | name only | topBar redoTip | Editor |  |
| C7 | INV object in the snackbar | `color.inverseSurface`, `color.inverseOnSurface`, `color.inversePrimary` | name only | snack() | AboutCopied, ExportFallback, ExportSaveFailed, ExportSaved |  |
| C8 | #BFD39A (light), #55633F (dark) behind the open More button | `color.onSecondaryContainer` at `state.pressed` over `color.secondaryContainer`, about #CAC7EB and #55546D | value | Layers block, row() more button with menu open | LayerMenu | 2 |
| C9 | #690005 on the Show button (dark) | `color.errorContainer` (#93000A) | value | exportPage warning banner | Export | 1 |
| C10 | rgba(0,0,0,0.62) outside the crop | `overlay.mask` | value | 12 Crop and straighten, crop frame box-shadow | Crop | 2 |
| C11 | rgba(18,20,14,0.82) Original pill | `overlay.pill` | value | 17 Hold to compare | Compare | 2 |
| C12 | rgba(189,234,95,0.22) selection fill, rgba(189,234,95,0.3) protractor wedge | none, `overlay.accentFill` was removed on 2026-12-18 with the live selection | value | selection(), protractor() | RulerSnap, SelectEdit | 4 |
| C13 | rgba(255,255,255,0.8) minor ruler ticks | `overlay.paperStrong` | value | ruler() | RulerAngle, RulerPlace, RulerSnap, RulerSnapMenu, RulerStroke, SnapLayers |  |
| C14 | rgba(0,0,0,0.16) magnifier pixel grid | `overlay.inkFaint` | value | 34 Eyedropper magnifier | Eyedropper |  |
| C15 | Other rgba overlays on the photo (0.3, 0.62, 0.86 ink; 0.16, 0.45, 0.9 white) | `overlay.inkSoft`, `overlay.mask`, `overlay.pill`, `overlay.paperFaint`, `overlay.paperSoft`, `overlay.paperStrong` | name only | touchAt, ruler(), Eyedropper readout, Crop thirds | see helpers |  |
| C16 | Scrim rgba(0,0,0,0.32) light, 0.5 dark, written twice | `color.scrim` | name only | SCRIM, Settings theme dialog inline scrim | CloseConfirm, CustomColour, ExportOverwrite, ExportSaveTo, LayerRename, RulerAngle, SettingsFormat, SettingsSave, SettingsSnap, SettingsTheme, TemplateSave |  |
| C18 | `color.surfaceContainer` behind the snap step menu | `color.surfaceContainerHighest`, like every other menu | value | 45 RulerSnapMenu menu | RulerSnapMenu | 2 |
| T1 | 22/28 at 400, About bar title | `typography.titleLarge` (22/28 at 600) | value | 44 About bar | About, AboutCopied | 4 |
| T2 | 20/28 at 650, Crop title | `typography.titleLarge` | value, grows. Check fit | 12 Crop and straighten bar | Crop | 2 |
| T3 | 22/28 at 600, Save to sheet title | `typography.headlineSmallEmphasized` | value, grows. Check fit | 24 Export, save to sheet | ExportSaveTo |  |
| T5 | 15/24 at 650, Metadata removed heading | `typography.bodyLarge`, as the other list rows | value, grows. Check fit | exportPage | Export, ExportFallback, ExportOverwrite, ExportSaveFailed, ExportSaveTo, ExportSaved | 12 |
| T6 | 15 at 650 (Export, Apply) and 15 at 600 (Reset) in 48 dp bars | `typography.labelLargeEmphasized` | value, shrinks | topBar Export button, 12 Crop bar | Brush, CloseConfirm, Compare, Crop, CustomColour, Editor, Eyedropper, History, LayerAdjust, LayerMenu, LayerRename, LayerSelect, Layers, Magnifier, MatchAngle, RulerAngle, RulerPlace, RulerSnap, RulerSnapMenu, RulerStroke, SelectDraw, SelectEdit, SnapLayers, StrokeStyle, StyleColour, Styles, TemplateApplied, TemplateMenu, TemplateOffer, TemplateSave, Templates | 64 |
| T7 | 15 at 400, layer menu items | `typography.bodyLarge` | value, grows. Check fit | Layers block, item() | LayerMenu | 8 |
| T8 | 14/18 at 650, layer pill and strip titles | `typography.labelLargeEmphasized` | value, grows. Check fit | layerRow, stripText | LayerAdjust, LayerSelect, TemplateApplied, TemplateOffer | 8 |
| T9 | 12/20 at 700, layer count badge | `typography.labelSmall`, badge box stays 20 | value | topBar badge | Brush, CloseConfirm, Compare, CustomColour, Editor, Eyedropper, History, LayerAdjust, LayerMenu, LayerRename, LayerSelect, Layers, RulerStroke, SelectDraw, SelectEdit, SnapLayers, StrokeStyle, StyleColour, Styles, TemplateApplied, TemplateSave | 42 |
| T10 | 13/20 at 600, Snap caption | `typography.labelLarge` | value, grows. Check fit: Ruler chips row measured at 352 of 358 px after the change | snapCap | CloseConfirm, Compare, Editor, Magnifier, MatchAngle, RulerAngle, RulerPlace, RulerSnap, RulerSnapMenu, RulerStroke, SnapLayers, TemplateApplied, TemplateOffer | 26 |
| T11 | 13/20 at 400, Metadata removed list | `typography.bodyMedium` | value, grows. Check fit: Two column list still fits. Adds 0 px on its own; see P10 for the banner frame | exportPage removed list | Export, ExportFallback, ExportOverwrite, ExportSaveFailed, ExportSaveTo, ExportSaved | 12 |
| T12 | Chip, segment and button labels with tracking 0 | `typography.labelLarge` and `typography.labelLargeEmphasized`, tracking 0.1 | value | chip(), group(), seg, LABEL (slider and value labels), every button helper | Brush, CloseConfirm, Compare, Crop, CustomColour, Editor, Export, ExportFallback, ExportOverwrite, ExportSaveFailed, ExportSaveTo, ExportSaved, Eyedropper, LayerAdjust, LayerMenu, LayerRename, Layers, Magnifier, MatchAngle, RulerAngle, RulerPlace, RulerSnap, RulerSnapMenu, RulerStroke, SelectDraw, SelectEdit, SettingsFormat, SettingsSave, SettingsSnap, SettingsTheme, SnapLayers, StartCrash, StartRestore, StartRestoreFailed, StrokeStyle, StyleColour, Styles, TemplateApplied, TemplateMenu, TemplateOffer, TemplateSave, Templates |  |
| T17 | Mono 15 (ruler angle chip, crop angle, match readout, hex input) | `typography.monoLarge` | value, grows. Check fit | ruler() ctl, Crop angle, MatchAngle readout, CustomColour pair | Crop, CustomColour, MatchAngle, RulerAngle, RulerPlace, RulerSnapMenu, RulerStroke, SnapLayers | 18 |
| T18 | Mono 16/22, file name | `typography.monoLarge` | value, grows. Check fit | exportPage file card | Export, ExportFallback, ExportOverwrite, ExportSaveFailed, ExportSaveTo, ExportSaved | 12 |
| T19 | Mono 18, snap readout while rotating | `typography.monoDisplay` | name only | 6 RulerSnap readout | RulerSnap | 2 |
| T20 | Mono values that inherit 14/20 at 600 from LABEL, adjust step 14, commit 14/20 | `typography.monoMedium` | name only | Styles, Brush, exportPage, LayerAdjust panel, LayerMenu, valRow, About commit | see helpers |  |
| T21 | 22/28 at 650, start screen app name | `typography.titleLargeEmphasized` | name only | Start screen header | Main, StartCrash, StartNoClip, StartRestore, StartRestoreFailed | 10 |
| T22 | 28/36 at 650, start empty state title | `typography.headlineMediumEmphasized` (700) | value, grows. Check fit: The title may wrap to two lines; the empty state is centred and has room | Start screen start() | Main, StartCrash, StartNoClip, StartRestore, StartRestoreFailed | 10 |
| T23 | 16/24 at 600, Paste image and Open image labels | `typography.titleMedium` (650) | value, grows. Check fit | Start screen big() | Main, StartCrash, StartNoClip, StartRestore, StartRestoreFailed | 18 |
| T24 | 24/32 at 600, dialog titles | `typography.headlineSmallEmphasized`, one heading weight with sheet titles | value | ExportOverwrite, Settings dialogs, saveDialog, dialog() | CloseConfirm, CustomColour, ExportOverwrite, LayerRename, RulerAngle, SettingsFormat, SettingsSave, SettingsSnap, SettingsTheme, TemplateSave | 20 |
| T25 | 16/24 over 14/20 in history steps | `typography.titleSmall` over `typography.bodyCompact`, the sheet row style | value, shrinks. Check fit: Rows keep 56 high; the list ends at 784 of the 816 the sheet allows | History step() | History | 28 |
| S1 | 18 on the selected toolbar tool and the pressed ruler toggle | `shape.large` (16) | value, shrinks | toolbar() | CloseConfirm, Compare, Editor, LayerAdjust, LayerSelect, Magnifier, MatchAngle, RulerAngle, RulerPlace, RulerSnap, RulerSnapMenu, RulerStroke, SelectDraw, SelectEdit, SnapLayers, TemplateApplied, TemplateOffer | 48 |
| S2 | 10 on layer thumbnails | `shape.medium` (12) | value, grows. Check fit | Layers block thumb() | LayerMenu, LayerRename, Layers, TemplateSave | 48 |
| S3 | 6 on template thumbnails | `shape.small` (8) | value, grows. Check fit | tplThumb | TemplateMenu, Templates | 16 |
| S4 | 3 on slider inner corners | `shape.glyph` (2) | value, shrinks | slider() | Brush, Export, ExportFallback, ExportOverwrite, ExportSaveFailed, ExportSaveTo, ExportSaved, LayerAdjust, LayerMenu, StrokeStyle, Styles | 44 |
| S6 | 16 on the snap step menu | `shape.largeIncreased` (20), like the other menus | value, grows. Check fit | 45 RulerSnapMenu menu | RulerSnapMenu |  |
| S7 | 4 on unselected snap menu options | `shape.medium` (12); no visible change, the option has no fill | value | 45 RulerSnapMenu opt() | RulerSnapMenu |  |
| S8 | 7 and 5 on redaction glyphs | A quarter of the glyph size, gone with the style button on 2026-12-22 | name only | toolbar() style button, SelectEdit Fill | see helpers | 36 |
| S9 | 27 on the 54 dp template strip | `shape.full` on a 56 dp strip, see Z2 | value | Templates block strip() | TemplateApplied, TemplateOffer | 4 |
| P1 | 5: badge side padding, toolbar divider margin, template strip end padding | `spacing.6` | value, grows. Check fit | topBar badge, toolbar() div, Templates strip() | Brush, CloseConfirm, Compare, CustomColour, Editor, Eyedropper, History, LayerAdjust, LayerMenu, LayerRename, LayerSelect, Layers, Magnifier, MatchAngle, RulerAngle, RulerPlace, RulerSnap, RulerSnapMenu, RulerStroke, SelectDraw, SelectEdit, SnapLayers, StrokeStyle, StyleColour, Styles, TemplateApplied, TemplateOffer, TemplateSave | 114 |
| P2 | 9 below the Off option in the snap menu | `spacing.10`, divider centred in it | value, grows. Check fit | 45 RulerSnapMenu opt() | RulerSnapMenu | 2 |
| P3 | 15 start and 14 end padding in the text field, label box at 11 | `spacing.16` both sides, label box at 12 | value, grows. Check fit | field() | LayerRename, RulerAngle, TemplateSave | 6 |
| P4 | 18 side padding on text-only 44 dp buttons | `spacing.20` | value, grows. Check fit | btnOut on the start cards, tplRow Apply, priBtn | StartCrash, StartRestore, StartRestoreFailed, TemplateApplied, TemplateMenu, TemplateOffer, Templates | 14 |
| P5 | Buttons with a leading icon at 12/16, 12/18, 18/18 | `spacing.14` start, `spacing.20` end | value, grows. Check fit | layersSheet Save as template, SelectEdit Fill, footer Delete | LayerMenu, LayerRename, Layers, SelectEdit, TemplateSave | 26 |
| P8 | 12 between check slot and label in snap menu options | `spacing.14`, like the other menus | value, grows. Check fit | 45 RulerSnapMenu opt() | RulerSnapMenu |  |
| P9 | 20 above the actions of the overwrite dialog | `spacing.24` | value, grows. Check fit | 25 ExportOverwrite | ExportOverwrite |  |
| P10 | 10 top and bottom padding in the Export warning banner | `spacing.14`, like the info banner | value, grows. Check fit: Export with the banner: Save copy is in the page flow and ends at 824, so the bottom inset is 20 instead of 28. Nothing is cut and nothing passes 844. Keeping the full 28 needs the page to be 852 high, which means it scrolls like Settings | exportPage warn banner | Export | 2 |
| P11 | Icon gap 6 in the Apply button, 10 in Save copy | `spacing.8`, as in `components.button` and `components.buttonLarge` | value. Check fit: Save copy loses 2 px of gap, Apply gains 2 | 12 Crop Apply, exportPage Save copy | Crop, Export, ExportFallback, ExportOverwrite, ExportSaveFailed, ExportSaveTo, ExportSaved |  |
| P12 | Icon gap 8 in the start screen 56 dp buttons | `spacing.8`, as in `components.buttonLarge` | name only | Start screen big() | Main, StartCrash, StartNoClip, StartRestore, StartRestoreFailed |  |
| P13 | 20 side padding on the Export page | `layout.screenMargin` (16), like Settings | value, grows. Check fit: Content gets 8 dp wider | exportPage | Export, ExportFallback, ExportOverwrite, ExportSaveFailed, ExportSaveTo, ExportSaved | 12 |
| P14 | Start buttons 32 above the bottom edge | `size.bottomInset` (28) | value | Start screen start() | Main, StartCrash, StartNoClip, StartRestore, StartRestoreFailed | 20 |
| Z2 | 54 high template strip | `size.row` (56); bottom edge moves from 688 to 690, the options row starts at 696 | value, grows. Check fit | Templates block strip() | TemplateApplied, TemplateOffer | 4 |
| Z3 | 312 wide dialogs | 328 (`components.dialog.width`), left 31 | value, grows. Check fit | 14 Settings theme dialog, 25 ExportOverwrite | ExportOverwrite, SettingsTheme | 4 |
| Z4 | 44 dp icon slots with no container that touch each other: eye, lock, reorder and more in layer rows | `size.touchTarget` wide slots, the icon stays `icon.medium` | value, grows. Check fit: Four slots grow by 4 (eye, lock, reorder, more), so the space for the layer name and second line drops from 112 to 96 dp. The widest drawn text, 40% in editor, is 77. A name like Account number (about 115) would now be cut with an ellipsis where before it fitted | Layers block sq and the more button | LayerMenu, LayerRename, Layers, TemplateSave |  |
| Z5 | 44 dp wide move arrows 2 apart and grow and shrink keys that touch | `size.touchTarget` wide keys, 44 high | value, grows. Check fit: The key row no longer fits beside the stepper, so the panel gets two rows: Move with its four keys, then Grow or shrink with the stepper, each label on the left. The panel grows 30 px upward and nothing is squeezed | LayerAdjust panel arrows and stepper | LayerAdjust | 12 |
| E1 | 0 8px 24px rgba(0,0,0,0.3) on dialogs | `elevation.level4` (0.25 light, 0.5 dark) | value | dialog(), Settings dialogs, ExportOverwrite | CloseConfirm, CustomColour, ExportOverwrite, LayerRename, RulerAngle, SettingsFormat, SettingsSave, SettingsSnap, SettingsTheme, TemplateSave | 20 |
| E2 | 0 4px 12px rgba(0,0,0,0.4) on the snap readout | `elevation.level2` | value | 6 RulerSnap readout | RulerSnap | 2 |
| E3 | FLOAT, SHADOW, EDGE, EDGE2 constants | `elevation.level1`, `elevation.level4` plus `elevation.edge`, `stroke.hairline` `color.outline` for thumbnails | name only | gen.mjs top constants | see helpers |  |
<!-- migration:end -->

## Home decision

The user picked layout H, which gen.mjs now draws in Main, StartNoClip, StartRestore, StartCrash and StartRestoreFailed. The app has no recent images list. These values waited on the decision; anything that only existed in the rejected options is dropped.

<!-- pending:start -->
| Value that waited on the home decision | Resolved against layout H |
|---|---|
| 40 dp buttons | Not in H. Start card buttons are 44, `size.control` |
| Button padding 16/20 at 40 dp and 20/24 at 56 dp | H uses 18 on outlined 44 dp buttons (P4 folds it to 20), 14 and 20 with an icon, and 20 and 24 on 56 dp buttons, which is `components.buttonLarge` |
| Button labels 14/20 and 16/24 at 600 | 44 dp labels are 14 at 650 already. 56 dp labels fold to `typography.titleMedium` (T23) |
| Header title 22/28 at 650 | Kept as a new token, `typography.titleLargeEmphasized` (T21) |
| Empty state title 28/36 at 650 | `typography.headlineMediumEmphasized` at 700 (T22) |
| Captions 12/16 at 500, tracking 0.4 | Dropped, only in the rejected options |
| Titles 32/40 at 720 and 36/44 at 740 | Dropped. displayLarge and displaySmall are removed, nothing in H uses them |
| FAB shadow (M3 level 3) | Dropped, H has no FAB |
| FABs 56, 64 and 80, FAB corners 16 and 20 | Dropped, H has no FAB |
| FAB icon 28 | Dropped, H has no FAB |
| Recent tiles and list thumbnails | Dropped, the app has no recent images list |
| Start card padding 16, gap 12 | Kept as drawn, all on the scale: `components.startCard` |
| Outlined chip 32 high inside a 48 touch target | Dropped, only in the rejected options |
| Grid gap 8, column gap 12, row gap 16 | H uses 16 between card and empty state, 8 between the buttons, 12 and 2 inside the card, all on the scale |
<!-- pending:end -->

## Decisions

The 13 open questions are closed. Each line gives the decision, the migration row that applies it and the reason.

<!-- decisions:start -->
1. Bar button labels fold from 15 to 14, labelLargeEmphasized (T6). Every button label is 14, so the bars match the rest of the app.
2. Selected toolbar tool corner folds from 18 to 16 (S1). One corner scale; 2 dp is not visible at this size.
3. The snap readout keeps 18 as a new style, monoDisplay at 18/24, mono 500 (T19). It is read mid gesture over the photo and needs the extra size.
4. One heading weight: dialog titles move to headlineSmallEmphasized at 650, headlineSmall is removed (T24). Nothing else used 600 at 24 sp.
5. History rows move to the sheet row style, titleSmall over bodyCompact (T25). History sits in a sheet; the rows still fit.
6. Every menu uses surfaceContainerHighest, including the snap step menu (C18). One menu colour.
7. Full pages use 16, so Export moves from 20 to 16. Sheets and the snackbar keep 20 (P13). Their 28 corner needs the extra inset; a page has no corner.
8. Export scrolls like Settings; P10 and T11 stay (P10). Pages scroll, so nothing is squeezed. In the banner frame Save copy ends at 824, 20 above the bottom instead of 28; the full page is 852 high.
9. The dark Show button folds to #93000A (C9). It was one step off errorContainer.
10. Slider inner corners fold to 2 (S4). glyph already covers marks at this scale.
11. Icon gap is 8 in buttons of every size, as in M3. Save copy goes from 10 to 8; the start buttons were already 8, so P12 is name only (P11). One gap for every button.
12. Start screen buttons sit 28 above the bottom edge (bottomInset) (P14). Same inset as pages and sheets.
13. Each key of the transform menu is 48 wide, one on each side of the dial (Z5). Hit areas do not overlap.
<!-- decisions:end -->

2026-12-18: the tokens follow the app's code. chip.brushMark and the strokeTrailDots and protractor one-off sizes are gone with the UI that drew them. rulerHandleAlong, magnifierBrushMargin and menuShadowRoom are new one-off sizes. Uses now name what draws each value. The snackbar takes Material's 6 dp shadow, and the Motion section lists the app's durations and curves.

2026-12-21: on a phone the toolbar and the options row are one docked panel, `components.editorPanel`, with `elevation.dockedPanel` and new places in `layout.editor`. Its six buttons fit a 390 dp and a 360 dp phone. The floating toolbar, transform menu, strips and the brush's bar, `components.brushBar`, are for wide windows. There the toolbar holds six 48 dp items, the selected tool is a 48 square like the others, the dividers have no side margins and the gap between items is 2. A bar with no room scrolls, with a 24 dp shade at each end that hides something.

Margin rule: full pages (editor, settings, About, Export, start screen) use `screenMargin` 16. Sheets and the snackbar use `pageMargin` 20 because their 28 corner needs the extra inset.

## Files

- `docs/theme-tokens.json`: the tokens, both themes, the touch target rule, one-off sizes, motion, migration rows and the resolved home values
- `docs/theme.md`: this spec
- `ThemeColour.dc.html`, `ThemeType.dc.html`, `ThemeShape.dc.html`, `ThemeSpacing.dc.html`, `ThemeComponents.dc.html`: boards on the Theme page of the design canvas, not in the repo

`gen.mjs`, `gen-theme.mjs`, `inventory.mjs` and `shoot-theme.ps1`, named in some tables above, were design scripts in a temporary folder. They no longer exist. The canvas holds the frames they drew.
