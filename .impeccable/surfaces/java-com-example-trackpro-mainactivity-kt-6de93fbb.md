---
version: 1
slug: "java-com-example-trackpro-mainactivity-kt-6de93fbb"
primary_target: "app/src/main/java/com/example/trackpro/MainActivity.kt"
related_targets: ["app/src/main/java/com/example/trackpro/theme/TrackProColors.kt","app/src/main/java/com/example/trackpro/extrasForUI/TrackProTheme.kt","app/src/main/java/com/example/trackpro/screens/SettingsScreen.kt","app/src/main/java/com/example/trackpro/screens/drive/DriveScreen.kt","app/src/main/java/com/example/trackpro/screens/telemetricScreens/TimeAttackScreen.kt","app/src/main/java/com/example/trackpro/screens/telemetricScreens/DragScreen.kt"]
---

Scope: the whole TrackPro app as five switchable automotive themes: Drive board, the track and
drag HUDs, History, Garage, Profile, Settings and the new Settings › Theme picker, on Android and
on the web twin. Visitor mode: Operate.

Driving surfaces are drag and track ONLY: in every theme they keep the at-speed legibility tax
(the key number largest, maximum contrast, no texture behind it). Everything else is read parked.

Mounting: both orientations first-class. Ambient: daylight, dusk and night; the sunlight switch
lifts contrast inside whichever theme is active rather than swapping theme.

## Direction contract

THESIS: One working app, five automotive worlds the driver picks like a livery. Each world lends
only palette, type, density and one signature move to a shared layout and standard controls; none
is a costume of a dashboard, and none changes where anything is.

OWN-WORLD: Versenyszínek: the chosen nation's racing colour paints the chrome, the key number sits
black on a white racing plate (Italy, Britain, France, Germany, Belgium, Netherlands, Japan,
Hungary). Időmérő lap: paper and ink, ruled rows, figures in a typewriter face, the best time ringed
in red pen. Fékpadlap: deep-green chrome, a mint grid only under plots, the peak value boxed with a
leader line. Szerelési kézikönyv: paper, heavy ink rules, numbered callout discs on specifications,
a cover-colour band. A megszokott: graphite rounded cards and one accent.

STORY: The driver opens Settings › Theme, sees all five worlds previewed in their own colours, picks
one and a variant, and the whole app, maps and charts included, repaints at once.

FIRST VIEWPORT: Settings › Theme: the active world's top bar; a two-column grid of five world tiles,
each a live miniature in its own palette with its name (no counts: the user asked for fewer small
texts), the selected one ringed;
the active world's variants as swatches below; the sunlight switch last. Drive: the world's chrome
band with the car; the last session's best lap as the world's key figure; Track and Drag as two
large buttons; counts beneath.

FORM: five worlds pinned together by the user from two rolls: Versenyszínek (round 1 roll, list
position 3, seed:7cab515de137bfaf), Időmérő lap (round 1 pick, position 1), Fékpadlap (round 2 roll,
position 4), Szerelési kézikönyv (round 2 pick, position 1), A megszokott (the standing exit),
combined at the user's words "Add all of them, and make them changeable".

FINISH: unreviewed and undocumented is unfinished; this build ends with the finish review, the
verdict, DESIGN.md, and every shipping raster carrying its provenance

## Signature interaction

Choosing a theme repaints every surface in one cross-fade (instant under reduced motion), and each
world's key figure (plate, red ring, peak box, callout row, plain card number) carries the one
number that screen exists for.

## Raises carried from the declined challengers

- Colour on actions only where it means "press here" (warm consumer surface).
- Comparisons share one fixed scale, never scaled per item (botanical folio).
- Greys snap to each world's fixed ramp; no one-off tints (exposure record).
- Nothing disappears: a discarded run keeps its VOID stamp (ticket wallet).
- One message at a time on a HUD, the next action largest (terminal wayfinding).

## Unresolved

- Feature-sized raises not in this build: the track outline as a progress bar, lap-to-lap swipe on
  lap detail, sector numbers that jump to the map, lap and sector bars sized by duration.
- The map base style follows the world's luminance (OpenFreeMap dark for dark grounds, positron for
  paper grounds); the drawn track, markers and traces take the world's own inks.
