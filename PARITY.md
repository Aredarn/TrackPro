# Android and web parity

TrackPro has two clients: this Android app and the web app in
[TrackPro-WEB](https://github.com/Aredarn/TrackPro-WEB). They should do the same things the same
way. This file is the list of what each one has, and the rules that keep them in step.

**Android is the source.** Wording, shared test cases and this file are edited here, then copied
to the web with `npm run sync:android` in TrackPro-WEB.

## The rules

1. **Port in the same piece of work.** A change to timing, track geometry, drag or comparison
   maths, the TrackBoard payloads or the sync rules goes into both apps before either is released.
   If one side can't have it, add it to "On purpose" below with the reason.
2. **Shared behaviour gets a shared case.** Put inputs and expected outputs in `shared/fixtures/`.
   `SharedFixturesTest` (Android) and `src/shared/fixtures.test.ts` (web) both run every file
   there. A case that passes on one side and fails on the other is a parity bug.
3. **Text lives in `strings.xml`.** The web builds its text from it. Never add a string only on
   the web, except for browser-only text in `src/i18n/web.ts`.
4. **Update this table** in the same commit as the feature: version or branch, on both sides.

## Features

`v1.5` means released in that Android version. "web" means it is on the web's deployed branch.
A branch name means it is not merged yet.

| Feature | Android | Web | Notes |
|---|---|---|---|
| Circuit and sprint timing, sectors | yes | yes | Same gate rules; tested by `timing`/`trackGeometry` tests on both |
| Live delta (session best, track best) | yes | yes | |
| Drag mode: splits, quarter and half mile | yes | yes | Shared case: `drag-run.json` |
| GPS: phone | yes | yes | Phone GPS is about 1 Hz: drag power per kg and gear changes need 10 Hz |
| GPS: Bluetooth / ESP32 receiver | yes | Web Serial only | Browsers have no Bluetooth serial |
| GPS simulator | yes | yes | |
| Garage: cars, specs | yes | yes | |
| Car with only make, model and year backed up to the account | v1.6 | yes | Needs TrackBoard to accept null power and weight (`feature/optional-vehicle-specs` there); until then the server refuses such a car, as before |
| Electric cars: battery capacity in kWh | v1.6 | no | Stored in the same `fuelCapacity` field, so nothing changes on TrackBoard |
| Car photo upload | yes | shows only | |
| Vehicle catalogue picker, built into the app (`res/raw/vehicle_catalog.json`) | v1.6 | no | |
| Track builder with road snapping | yes (gates across the road since v1.6) | yes | |
| Premade tracks | yes | yes | Same names and ids |
| 37 more premade circuits from OpenStreetMap, Euro-ring filled in | v1.6 | yes | One file: `sync:android` copies `tracks.json` to the web. Built by `shared/tracks/build_tracks.py`; shipped tracks keep their points and ids (`PremadeTracksTest`, `sync.test.ts`). A track seeded with no points gets them on the next start, on both |
| History, filters, session and lap detail | yes | yes | |
| Close sessions left open by a crash or closed tab (#26) | v1.6 | yes | Same cases in `InterruptedSessionsTest` and `interruptedSessions.test.ts`. The web skips sessions another tab is still recording (Web Locks) |
| History filters in a two-by-two grid, calendar-page date tiles, track builder layout | v1.6 | no | Layout only; the texts reach the web through `gen:strings` |
| Lap against lap overlay | yes | yes | |
| Drag and track comparison | v1.3 | yes | Shared case: `drag-run.json` (`pull`) |
| Weather at session start | yes | yes | |
| TrackBoard account, garage sync, restore | yes | yes | |
| Leaderboards per car | v1.5 | yes | |
| Lap top speed on TrackBoard | v1.5 | yes | Shared case: `lap-top-speed.json` |
| Drag leaderboard | v1.4 | yes | |
| Events | yes | yes | |
| Profile edit, export, account deletion | yes | no | |
| Full session backup | v1.6 | no | Needs `/me/backup` on TrackBoard (on its `master` since PR #29) |
| Settings backup | v1.6 | no | |
| Settings: units, language, sunlight, delta reference | yes | yes | |
| Settings: GPS rate | yes | no | |
| Themes: five automotive worlds (racing colours, timing sheet, dyno sheet, workshop manual, the usual), 23 variants, picker in Settings › Theme, sunlight on top of any | v1.6 | yes | Palettes come from `shared/themes/themes.json`, generated with the Kotlin table by `shared/themes/palettes.py`; `ThemePaletteTest` and the web's `themes.test.ts` check both copies and every contrast pair. Fonts (Archivo, Courier Prime, OFL) are bundled on both |
| Fewer helper sub-texts; explanations in hint boxes (info button, closable tips) | v1.6 | yes | Same strings on both (`*_hint` keys) |
| Car predictions: drag times, lap time per track, learned from the car's own sessions | v1.6 | no | Pure model in `ai/CarPerformanceModel.kt`; port to the web when it merges (see "On purpose") |
| Live driving coach: brake calls, line tips, coach map | v1.6 | no | Follows the car's best stored lap on the track; voice is off until chosen. Pure logic in `ai/coach/LiveCoach.kt` |
| Live map (prototype): heading-up street map with speed, g-force, trip, heading, altitude and GPS health, for any road; full-screen map under a racing-game HUD, in four skins and the app theme | `live-map` | no | Prototype, see "On purpose". Maths in `LiveTrip.kt`, tested by `LiveTripTest`; skins in `MapSkin.kt` |
| Track mapping logger: M10Q at 25 Hz through the ESP32; centreline, height, bends and width for Assetto Corsa maps | v1.6 | no | Android only, on purpose (see below). Needs the `TrackPro_ESP` firmware on `feature/map-mode`. Not yet run on a real UBX recording or a real ESP32 |

## On purpose

Differences that are meant to stay:

- **Bluetooth GPS:** the web reaches a receiver over Web Serial (desktop Chrome and Edge), not
  Bluetooth.
- **Stored laps on the web:** rows recorded before the web kept the finish-line fix in the lap it
  closes are repaired when read (`lapTrace`). Android rows never had that gap.
- **Simulator sessions** stay in the browser that recorded them and are never uploaded, on both.
- **Car predictions and the live driving coach** (v1.6) are Android-only until the model is ported. They run on the phone, change nothing that is stored or synced, and do not touch the TrackBoard payloads, so the two apps still agree on every shared figure.
- **Live map** is an Android-only prototype until it has been tried on the road: what it shows may still change, so there is nothing settled to port. It stores and syncs nothing and shares no maths with timing. If it stays, `LiveTrip` moves to the web with a case in `shared/fixtures/`. Its texts are in both `strings.xml` files as usual.
- **Track mapping logger** (v1.6) is Android-only. It reads the ESP32's raw UBX stream over Bluetooth SPP, which browsers cannot open, so a web version would need its own Web Serial reader. It keeps its own tables (`mapping_session` and `mapping_fix`, database versions 12 and 13) that sessions, the TrackBoard payloads and sync never read, and it shares no timing, track-geometry, drag or comparison maths with the web. Its processing is checked against synthetic roads of known shape and height (`TrackProcessingTest`, `TrackWidthTest`), not by `shared/fixtures/`. New text is in both `strings.xml` files as usual.

## Shared fixtures

| File | Covers |
|---|---|
| `lap-time.json` | Parsing and formatting `MM:SS.hh` lap times and deltas |
| `lap-top-speed.json` | A lap's top speed for TrackBoard |
| `drag-run.json` | One 10 Hz recording: drag splits in both unit systems, and the comparison's reading of the pull |

When you add one: write the file here, run it from `SharedFixturesTest`, run `npm run
sync:android` in TrackPro-WEB and add it to `src/shared/fixtures.test.ts` there.
