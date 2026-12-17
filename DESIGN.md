---
name: TrackPro
description: One working lap timer, five automotive worlds the driver picks like a livery.
colors:
  ground: "#170B0C"
  container: "#251214"
  raised: "#361C1F"
  chrome-rosso: "#8C0F17"
  on-chrome: "#FFFFFF"
  on-chrome-muted: "#F3C9CC"
  action-red: "#D3121D"
  on-action: "#FFFFFF"
  action-muted: "#B58A8D"
  ink: "#F7F1F1"
  ink-muted: "#D2BDBF"
  ink-faint: "#AE9497"
  plate-white: "#F7F5EF"
  plate-ink: "#111111"
  rule: "#3D2326"
  grid-major: "#43262A"
  series-primary: "#FF5A52"
  series-compare: "#7CC4FF"
  gain-on-dark: "#3DDC84"
  loss-on-dark: "#FFB020"
  fault-on-dark: "#FF5C5C"
  gain-on-paper: "#1B7A3E"
  loss-on-paper: "#985A00"
  fault-on-paper: "#B3141E"
typography:
  display-numeric:
    fontFamily: "Archivo Expanded (Archivo variable, wdth 125)"
    fontSize: "38sp"
    fontWeight: 900
    lineHeight: "44sp"
    letterSpacing: "-0.8sp"
    fontFeature: "tnum, lnum"
    fontVariation: "'wdth' 125, 'wght' 900"
  stat-value:
    fontFamily: "Archivo (wdth 100)"
    fontSize: "20sp"
    fontWeight: 800
    lineHeight: "25sp"
    letterSpacing: "-0.3sp"
    fontFeature: "tnum, lnum"
  title-large:
    fontFamily: "Archivo (wdth 100)"
    fontSize: "21sp"
    fontWeight: 800
    lineHeight: "26sp"
    letterSpacing: "-0.2sp"
    fontFeature: "tnum, lnum"
  title-medium:
    fontFamily: "Archivo (wdth 100)"
    fontSize: "15sp"
    fontWeight: 700
    lineHeight: "22sp"
    letterSpacing: "0sp"
    fontFeature: "tnum, lnum"
  label:
    fontFamily: "Archivo (wdth 100)"
    fontSize: "12sp"
    fontWeight: 500
    lineHeight: "16sp"
    letterSpacing: "0.2sp"
    fontFeature: "tnum, lnum"
  body:
    fontFamily: "Archivo (wdth 100)"
    fontSize: "15sp"
    fontWeight: 400
    lineHeight: "22sp"
    letterSpacing: "0sp"
    fontFeature: "tnum, lnum"
rounded:
  badge: "4dp"
  chip: "6dp"
  control: "6dp"
  card: "8dp"
  sheet: "12dp"
  plate: "8dp"
  pill: "999dp"
spacing:
  xs: "4dp"
  sm: "8dp"
  md: "12dp"
  lg: "16dp"
  xl: "24dp"
  xxl: "32dp"
  gutter: "16dp"
components:
  button-primary:
    backgroundColor: "{colors.action-red}"
    textColor: "{colors.on-action}"
    typography: "{typography.title-medium}"
    rounded: "{rounded.control}"
    padding: "12dp 24dp"
    height: "52dp"
  toggle-chip:
    backgroundColor: "{colors.raised}"
    textColor: "{colors.ink}"
    typography: "{typography.title-medium}"
    rounded: "{rounded.chip}"
    padding: "8dp 16dp"
    height: "48dp"
  toggle-chip-selected:
    backgroundColor: "{colors.action-red}"
    textColor: "{colors.on-action}"
    typography: "{typography.title-medium}"
    rounded: "{rounded.chip}"
    padding: "8dp 16dp"
    height: "48dp"
  card:
    backgroundColor: "{colors.container}"
    textColor: "{colors.ink}"
    rounded: "{rounded.card}"
    padding: "16dp"
  mode-tile-primary:
    backgroundColor: "{colors.action-red}"
    textColor: "{colors.on-action}"
    typography: "{typography.title-large}"
    rounded: "{rounded.card}"
    padding: "16dp 24dp"
    height: "96dp"
  mode-tile-secondary:
    backgroundColor: "{colors.container}"
    textColor: "{colors.ink}"
    typography: "{typography.title-large}"
    rounded: "{rounded.card}"
    padding: "16dp 24dp"
    height: "96dp"
  key-figure-plate:
    backgroundColor: "{colors.plate-white}"
    textColor: "{colors.plate-ink}"
    typography: "{typography.display-numeric}"
    rounded: "{rounded.plate}"
    padding: "4dp 12dp"
  top-bar:
    backgroundColor: "{colors.chrome-rosso}"
    textColor: "{colors.on-chrome}"
    typography: "{typography.title-large}"
    height: "64dp"
  tab-bar:
    backgroundColor: "{colors.container}"
    textColor: "{colors.ink-muted}"
    typography: "{typography.label}"
    height: "64dp"
  status-pill-on-chrome:
    backgroundColor: "{colors.plate-white}"
    textColor: "{colors.plate-ink}"
    typography: "{typography.label}"
    rounded: "{rounded.pill}"
    padding: "6dp 12dp"
---

# Design System: TrackPro

## Overview

**Creative North Star: "The Livery Rack"**

TrackPro is one working lap timer that the driver repaints like a car. Settings › Theme holds five automotive worlds, each with its variants, 23 palettes in all, and every one of them fills the same 27 colour roles, the same six type roles at the same sizes, and the same layout. A world lends a screen only four things: its palette, its type, its density of rules and corners, and one signature move, the way the key figure is set. It never moves a control, renames a destination, or changes what a screen shows. A driver who learns the app in one world can drive it in any other blind.

The five worlds are drawn from real paperwork and paint around a car. **Versenyszínek** (Racing colours, `racing/*`) paints the chrome in a nation's international racing colour and sets the key number black on a white racing plate; variants Italy (the default), Britain, France, Germany, Belgium, Netherlands, Japan and Hungary. **Időmérő lap** (Timing sheet, `sheet/*`) is the club timekeeper's printout: paper and ink, ruled rows, typewriter figures, the best time ringed in red pen; variants Original, Yellow copy, Pink copy and Night print. **Fékpadlap** (Dyno sheet, `dyno/*`) is the dyno run printout: deep chrome over a white printout, the peak value boxed; variants Green grid, Blue grid, Thermal paper and Night cell. **Szerelési kézikönyv** (Workshop manual, `manual/*`) is the workshop manual: paper, heavy ink rules, ink-ringed callout discs and a coloured cover band; variants Orange cover, Blue cover and Workshop (dark). **A megszokott** (The usual, `usual/*`) is graphite raised cards and one accent, played straight; variants Orange, Blue, Purple and Teal.

None of them is a costume of a dashboard. The two driving surfaces (the track and drag HUDs) keep the at-speed legibility tax in every world: the key number largest, maximum contrast, no texture behind it. The sunlight switch pushes whichever world is active toward black or white rather than swapping to another world.

**Key Characteristics:**
- Five worlds, 23 variants, one role list: screens read roles, never a world.
- A world lends palette, type, density and one signature move; layout and controls never change.
- One filled action per screen; colour on a control means "press here".
- Timing colours are fixed across every world: green gain, amber loss, red only for a fault.
- Tabular lining figures everywhere, so running timers never jitter.
- Explanations open from an info button or a closable tip, never as caption lines under controls.

## Colors

Every palette is generated from one table, `shared/themes/palettes.py`, which contrast-checks each pair a screen relies on before it writes `ThemePalettes.kt` and `shared/themes/themes.json`; the frontmatter carries the default theme, Racing colours › Italy.

### Primary
- **Rosso Chrome** (#8C0F17, role `shell`): the world's chrome. The top bar and the Drive header band are painted in it, edge to edge, under the status bar too. Its inks are **On Chrome** (#FFFFFF, `onShell`) and **On Chrome Muted** (#F3C9CC, `onShellMuted`).
- **Action Red** (#D3121D, role `accent`): only what can be pressed. The one filled button, the primary mode tile, a selected chip, the selected tab's stripe. Its ink is **On Action** (#FFFFFF, `onAccent`); **Action Muted** (#B58A8D, `accentMuted`) is the quiet icon and structure tone.

### Secondary
- **Plate White** (#F7F5EF, role `plate`) with **Plate Ink** (#111111, `onPlate`) and the plate keyline (#111111, `plateEdge`): the racing number plate that carries the key figure. In other worlds the same roles become the peak box, the paper behind a ringed figure, or the card.
- **Signature** (role `signature`): the world's own mark. In Italy it is the plate white; elsewhere it is the timekeeper's red pen (#C8102E on Original paper), the dyno trace (#D7263D), the manual's cover colour (#E0501F), or a nation's second colour (Hungary's green #1C6435, Britain's gold #F2C14E).

### Tertiary
- **Series Primary** (#FF5A52, `seriesPrimary`): the lap or run under inspection in every chart and trace.
- **Series Compare** (#7CC4FF, `seriesCompare`): the lap or run it is compared with.
- Map overlays take `mapTrack`, `mapBoundary` and `mapMarkerOutline`; the base tiles follow the ground's luminance (OpenFreeMap dark under dark grounds, positron under paper).

### Neutral
- **Ground** (#170B0C, `bgDeep`): the page.
- **Container** (#251214, `bgCard`): a card or panel on the ground.
- **Raised** (#361C1F, `bgElevated`): selected, pressed, an input, an idle chip, an empty bar track.
- **Ink** (#F7F1F1, `textPrimary`), **Ink Muted** (#D2BDBF, `textMuted`), **Ink Faint** (#AE9497, `textFaint`): primary text, captions and metadata.
- **Rule** (#3D2326, `sectorLine`), with `gridMinor` (#2A1618) and **Grid Major** (#43262A, `gridMajor`): hairlines, dividers and chart grids.

### Shared state inks
- **Gain** (#3DDC84 on dark grounds, #1B7A3E on paper, `deltaGood`): up on your time, a healthy link, backed up.
- **Loss** (#FFB020 on dark grounds, #985A00 on paper, `deltaBad`): down on your time, pending.
- **Fault** (#FF5C5C on dark grounds, #B3141E on paper, `danger`): a genuine fault and destructive actions only.

A few variants tune these for their ground (Britain #5BE89B / #FF6B5E, Belgium's loss #FF8A3D against its yellow, the yellow and pink sheet copies a step darker); the meanings never move.

### Named Rules

**The Role, Not World Rule.** Screens read the 27 roles in `TrackProColorScheme` and never branch on a variant's hex. The only per-world code lives in the component layer (`paddockCard`, `KeyFigure`, `AppTopBar`, `DashTabBar`, `SectionSwitch`, `IconCircle`, `HintBox`, `ToggleChip`), and it branches on the world's treatment, not on a colour.

**The Timing Ink Rule.** Green is gain, amber is loss, red is a fault and nothing else. A slower lap is never red. On a plate or a peak box the state colour is moved toward the plate's ink until it reads at 4.5:1 (`readableOn`), so a delta keeps its meaning on white in the sun.

**The Checked Table Rule.** A palette ships only when `palettes.py check` passes: body text 7:1 on ground and card, muted and faint text 4.5:1, the key figure 7:1 on its plate, button and bar labels 4.5:1, state inks 4.5:1 on the card, traces and quiet icons 3:1, an action 3:1 against the ground.

## Typography

**Faces:** Archivo, one bundled variable file (width 62 to 125, weight 100 to 900), used at three widths: Archivo (wdth 100) for body and labels in every world but the usual, Archivo Condensed (wdth 75) for the manual's and the sheet's headings and captions, Archivo Expanded (wdth 125) for the racing plate's wide painted numerals. Courier Prime (regular and bold) is the timing sheet's typewriter for figures. The usual world keeps the platform sans. Every face is bundled (OFL licences in `app/src/main/assets/licenses/`) so a theme looks identical offline.

Every role in every world sets `fontFeatureSettings = "tnum, lnum"`. `TextStyle.atSize()` resizes a role and scales its leading and tracking with it, so a key figure at 19sp in the picker preview keeps the proportions it has at 40sp.

### Hierarchy

The six roles keep their purpose and nearly the same size in every world, so layouts hold through a theme change. The frontmatter carries the racing world; the others are:

- **Display numeric** (the one number a screen exists for): Racing Archivo Expanded 900, 38/44, -0.8. Sheet Courier Prime 700, 40/46, -1.2. Dyno Archivo 800, 40/46, -1.0. Manual Archivo Condensed 800, 44/48, -0.6. Usual platform sans 600, 40/46, -0.8.
- **Stat value** (best, last, split, speed, count): Racing Archivo 800, 20/25, -0.3. Sheet Courier Prime 700, 20/26, -0.4. Dyno Archivo 700, 20/26, -0.3. Manual Archivo Condensed 800, 21/26. Usual sans 600, 20/26, -0.2.
- **Title large** (card titles, a car's name, a screen heading): Racing Archivo 800, 21/26, -0.2. Sheet Archivo Condensed 700, 23/28. Dyno Archivo 800, 21/26, -0.2. Manual Archivo Condensed 800, 24/28. Usual sans 600, 20/26, -0.1.
- **Title medium** (row labels, button labels, emphasised body): 15/22 in every world; weight 700 racing and manual, 600 elsewhere.
- **Label** (captions, metadata, the name under a stat): 12/16 Archivo 500 +0.2 (racing, sheet); 13/16 Archivo Condensed 600 +0.3 (dyno, manual); 12/16 sans 400 +0.1 (usual).
- **Body** (running text): 15/22 weight 400 in every world (Archivo, or the platform sans in the usual).

### Named Rules

**The Printed Form Rule.** Racing, sheet, dyno and manual set section titles, stat captions, key-figure captions and primary button labels in capitals (`capsHeadings`): section titles as a bold label in Ink Muted tracked +1.2sp, key-figure captions semibold tracked +1.0sp. The usual world keeps sentence case. Capitals mark a section's own name or a value's caption; they are never a decorative line above a heading.

**The Still Timer Rule.** Figures are always tabular and lining. A running timer whose digits change width physically shifts as it counts.

## Layout

Layout is shared by every world and never moves with the theme. Spacing is an 8-point grid with 4 and 12 at the tight end (4, 8, 12, 16, 24, 32dp) and a 16dp screen gutter. Containers pad 16dp; stats pad 16dp horizontally and 12dp vertically.

Fixed heights: the top bar is 64dp (`AppTopBarHeight`); the tab bar is docked full width in the thumb zone at 64dp (stripe and underline treatments) or 76dp (the usual's pill bar), over a 68dp base; a section switch is 48dp inside a 64dp band. Every touch target is at least 48dp (back button, info button, chips, tab cells); filled buttons and compact action tiles are 52dp; the full mode tile is 96dp with room for an icon and a label.

The Drive board: the world's chrome band with the screen title, the rig status pill and the car strip; the best lap of the latest track session that timed at least one lap, as the world's key figure with a lap count badge and a lap strip beneath (a quiet empty card of the same height holds its place while it loads); the counts; Track and Drag pinned as two large mode tiles above the tab bar, Track as the screen's one filled action. The tab bar is hidden on the two HUDs, so nothing on a driving surface is one mis-tap from leaving it. Both orientations are first class.

## Elevation & Depth

Four of the five worlds are flat: they separate surfaces with fills, hairlines and ink rules, never with shadow. Only the usual world (`ContainerTreatment.RAISED`) lifts.

**Shadow Vocabulary** (the usual world only):
- **Card lift** (10dp elevation, ambient and spot black at 55% on dark grounds, 18% on paper): `paddockCard` and full mode tiles.
- **Control lift** (4dp, same colour): secondary compact tiles and buttons.
- **Primary lift** (8dp, same colour): the filled primary button, only while enabled and in the accent colour.
- **Trophy lift** (28dp, same colour): the accent trophy disc on the session summary. In the flat worlds the same disc is drawn as paint with no shadow.
- **Top highlight** (a 1dp border fading from white at 6% to transparent, dark grounds only): the lit top edge of a raised card.

**The Flat Paint Rule.** Racing, sheet, dyno and manual draw their primary button and cards as paint or ink, flat. A drop shadow outside the usual world is a defect.

**The Sunlight Rule.** The sunlight switch pushes the active world, not a different one: dark grounds drop to black, paper goes to white, the card moves 45% and raised 25% toward it, muted text 75% and faint text 60% toward the primary ink, rules 35% and the major grid 25% toward ink; hairlines thicken from 1dp to 1.5dp and the sheet's top rule from 2dp to 3dp. Accents, chrome and plates keep their colour so the world stays recognisable.

## Shapes

Each world has one corner language (`TrackProShapeSet`), read through `TrackProShapes` and never hard-coded at a call site:

| World | badge | chip | control | card | sheet | pill |
|---|---|---|---|---|---|---|
| Racing (pressed steel) | 4 | 6 | 6 | 8 | 12 | capsule |
| Sheet (cut paper) | 0 | 0 | 0 | 0 | 0 | square stamp |
| Dyno (printout) | 2 | 2 | 2 | 2 | 4 | 2dp stamp |
| Manual (ruled boxes) | 0 | 0 | 0 | 0 | 0 | square stamp |
| Usual (soft standard) | 8 | 12 | 16 | 24 | 28 | capsule |

The container treatment is the world's line language: **Bordered** (racing) is a filled panel with a 1dp `sectorLine` hairline; **Ruled** (sheet) has no box, a 2dp ink rule above and a hairline below; **Printout** (dyno) is a white panel edged 1dp in `gridMajor`; **Framed** (manual) is a box drawn 2dp in heavy ink (`sectorLine` is ink in the manual); **Raised** (usual) is a shadowed card. Icons sit in `IconCircle`: the plate's white roundel in racing (edged in ink when the card is pale too), a 1.5dp ink-ringed disc in sheet and manual, a square printout box in dyno, a soft 14% tinted disc in the usual.

## Components

### Buttons
**Character: one filled block of paint per screen.** `PrimaryButton` fills with the action colour at a 52dp minimum, `control` corners, 12dp by 24dp padding, its label in title medium, capitalised in printed-form worlds. Pressed it scales to 0.96 on a critically damped spring; disabled it drops to 40% opacity. A neutral or destructive variant passes its own fill and ink (Fault for destructive). Secondary actions use `secondarySurface`: the world's container in racing, manual and usual, a 2dp ink outline on the sheet, a 1.5dp action-colour outline on the dyno printout.

### Mode tiles
**Character: the two ways to start, the largest targets on Drive.** `DashAction` is 96dp tall with a 48dp icon disc, a title-large label and a forward arrow; `primary` fills with the action colour (Track), everything else draws as the secondary surface (Drag). Compact tiles are 52dp. Press scale 0.97.

### Chips
**Character: a stamped option.** `ToggleChip` is 48dp minimum with `chip` corners and 8dp by 16dp padding. Selected fills with the action colour and its ink. Idle is a `bgElevated` fill (racing, usual), a 1.5dp ink outline (sheet), a 2dp ink outline (manual), or a card fill edged 1dp in grid ink (dyno). The label is one shrink-to-fit line (`FitText`, minimum 11sp), so a segmented label never splits mid-word at large font scales. It carries radio-button semantics and a selection haptic.

### Cards
**Character: the world's container, drawn its way.** `PaddockCard` / `Modifier.paddockCard` pads 16dp on `bgCard`; clickable cards press to 0.98. `DashGroup` sets a `SectionTitle` in the page margin over one card.

### Navigation
**Character: docked, full width, in the thumb.** `AppTopBar` is 64dp: **Painted** in the chrome colour (racing, dyno, manual), **Ruled** on the ground with a 3dp ink rule beneath (sheet), or **Plain** on the ground (usual); the back button is a 40dp tile in a 48dp target, circular in racing and usual. Content in its trailing slot reads the chrome's inks through `ProvideShellColors` and `LocalOnChrome`. `DashTabBar` is **Docked stripe** (racing, dyno: a 3dp action-colour bar across the selected tab's top edge over a 1dp rule), **Docked underline** (sheet, manual: a 2dp ink rule above, the selected label underlined 3dp in the signature pen), or **Docked pill** (usual: a 56 by 30dp pill behind the selected icon on the card colour). `SectionSwitch` splits one tab into sections: the selected segment raised (racing, usual), boxed in grid ink (dyno), filled with ink like a stamped tab (manual), or underlined in pen (sheet).

### Status pill
**Character: a lamp that never dims a fault.** `StatusPill` shows an 8dp lamp and a semibold label: gain for healthy, fault for a fault, on a 14% tint of that tone. On painted chrome it becomes a plate-white pill with plate ink and a lamp moved to 3:1 against the plate, so it reads on any nation's paint.

### Hint box
**Character: the explanation you ask for.** `HintBox` holds one explanation in the world's manner (a raised note in racing and usual, a red-pen-edged note on the sheet, a printout slip on the dyno, a 2dp ink box in the manual) with a 28dp info disc and 14sp body text. It opens from an `InfoButton` (48dp target, 20dp outlined info icon, state described for TalkBack) beside a label (`LabelWithHint`, `SectionTitle(hint = …)`), sliding open beneath the row, or appears once as a `ScreenTip` at the top of a screen with a 48dp close button, its dismissal stored so a closed tip stays closed.

### Key figure (signature component)
**Character: the one number a screen exists for, set the world's way.** `KeyFigure` (and `Readout`, which delegates to it):
- **Plate** (racing): black numerals on the racing plate, 8dp corners, a 1.5dp `plateEdge` keyline inset 3dp from the edge; on paper grounds a 3dp ink frame so a white plate never vanishes on a white card.
- **Ring** (sheet): typewriter figures ringed in red pen, one 2dp stroke tilted -4 degrees that runs on past its start and opens slightly, the way a hand rings a time (`penRing`).
- **Peak box** (dyno): the value and its caption inside a 2dp `plateEdge` box with 2dp corners, like a printout's peak reading.
- **Callout** (manual): a specification row between two 2dp ink rules, caption left in title medium, value right. The caption sits on at most two deliberate lines (`calloutCaption`): split at " · " when present, otherwise, for captions over 14 characters, at the word boundary that best balances the two lines.
- **Plain** (usual): a large number under its caption.
The same move marks the best lap in the Drive lap strip (a PLATE marker there takes a 1.5dp ink edge on paper cards, where contrast(plate, bgCard) < 1.6, the same frame rule as the key-figure plate), and `CountBadge` follows it: a black disc with plate-white figures (racing), an ink ring (sheet, manual), a printout box (dyno), a soft raised disc (usual).

### Bars
`SegmentBar` is a 12dp bar on a `bgElevated` track, capsule or square by the world's `pill` shape. Bidirectional bars fill right for better and left for worse from a 3dp ink datum; the fill moves on the standard spring (snaps under reduced motion) because live GPS strobes an undamped bar.

### Charts
**Character: the world's paper under the trace.** The lap or run under inspection draws in `seriesPrimary` and its comparison in `seriesCompare`, over `bgCard`, with axis text in `textFaint`. The dyno world (`plotGrid`) plots on grid paper: the Compose `LineChart` in `CompareCharts.kt` draws five minor divisions per labelled y step in `gridMinor` and 20 vertical divisions with every fifth in `gridMajor`, and MPAndroidChart charts read `DataVizColors.plotGrid` to add vertical grid lines in `gridMajor`. Every other world keeps horizontal rules only (`sectorLine` in the Compose charts, `gridMajor` in MPAndroidChart).

**The Grid Paper Rule.** Only the dyno world draws a grid in both directions under a plot, and only under a plot: never behind a key figure, a card or a HUD number.

### Theme picker
`ThemeScreen`: the active world's top bar; a two-column grid of five world tiles, each a live miniature drawn in its own world (ringed 2dp in ink when selected, 1dp rule otherwise), with no counts; the active world's variants as circular swatches beneath; the sunlight switch last, its explanation behind an info button. Choosing a theme cross-fades the ground, card and chrome over 250ms (instantly under reduced motion) while every other role swaps on the same frame, and maps and charts redraw in the new world's inks.

## Do's and Don'ts

### Do:
- **Do** read colour through the roles (`TrackProTheme.colors.accent`, `.signature`, `.plate`) and shapes through `TrackProShapes`; a screen that compiles against roles works in all 23 variants.
- **Do** keep the six type roles at their sizes in every world; resize only with `atSize()` so leading and tracking scale with the figure.
- **Do** give each screen at most one filled action in the action colour; everything else is the world's secondary surface.
- **Do** colour timing states green for gain (#3DDC84 dark, #1B7A3E paper), amber for loss (#FFB020 dark, #985A00 paper) and red only for a fault (#FF5C5C dark, #B3141E paper).
- **Do** put an explanation behind an `InfoButton` (`LabelWithHint`, `SectionTitle(hint = …)`) or in a closable `ScreenTip`.
- **Do** add a variant by editing `shared/themes/palettes.py`, running `python shared/themes/palettes.py emit .` from the repo root (it refuses to write while any contrast check fails), and letting `ThemePaletteTest` confirm the Kotlin palettes, `themes.json` and the contrast floors agree; then port `themes.json` to TrackPro-WEB.
- **Do** keep 48dp touch targets and the 16dp gutter in every world.

### Don't:
- **Don't** let a world move a control, add or remove a destination, or change what a screen shows; a world lends only palette, type, density and its one signature move.
- **Don't** write helper sub-lines or caption paragraphs under controls; the explanation opens from an info button or a closable tip.
- **Don't** colour a slower lap or a pending state red; red is reserved for a genuine fault and destructive actions.
- **Don't** edit `ThemePalettes.kt` or `themes.json` by hand; both are generated from `palettes.py`.
- **Don't** draw a drop shadow or glow outside the usual world; racing, sheet, dyno and manual are flat paint and ink.
- **Don't** put a texture, grid or image behind the key number on the track and drag HUDs.
- **Don't** branch a screen on a variant or a hex value; branch only on the world's treatment inside the shared components.
- **Don't** set figures in proportional digits.
