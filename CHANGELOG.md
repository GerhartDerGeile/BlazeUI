# Changelog

All notable changes to BlazeUI are listed here. The format follows [Keep a Changelog](https://keepachangelog.com/en/1.1.0/), and versions follow [Semantic Versioning](https://semver.org/).

## [Unreleased]

Initial public preview, ahead of `0.1.0`.

### Added

- `BlazeUI { }` host that captures the backdrop behind glass surfaces for real-time refraction and blur.
- Glass: `Modifier.glassEffect` with `Glass.regular`, `.clear`, `.tint`, and `.interactive`, `GlassEffectContainer` for morphing, `BlazeConcentricRectangle`.
- Containers: `BlazeTabView`, `BlazeNavigationStack`, `BlazeNavigationSplitView`, `BlazeScrollView`, lazy stacks and grids.
- Bars: toolbar (`.toolbar`, `ToolbarItem`, `ToolbarSpacer`), search (`.searchable`), tab bar with bottom accessory, collapsing large titles.
- Presentation: `.sheet` with detents, `.fullScreenCover`, `BlazeMenu`, context menu, popover, alert, and confirmation dialog.
- Lists and forms: `BlazeList`, `BlazeForm`, `Section`, `ControlSection`, `ForEach`, `NavigationLink`, swipe actions, selection, pull to refresh.
- Controls: `BlazeButton`, `BlazeToggle`, `BlazeSlider`, `BlazeStepper`, `BlazeSegmentedControl`, `BlazePicker`, `BlazeDatePicker`, `BlazeColorPicker`, `BlazeTextField`, `BlazeTextEditor`.
- Panels and overlays: `BlazeControlCenter`, `BlazeSigiIsland`, `BlazeSigiChat`.
- Motion: spring overscroll physics, scroll edge effects, scroll indicators, swipe-back and zoom transitions, `withBlazeAnimation`.
- Media and data: `BlazeChart`, `BlazePhotosPicker`, `BlazeVideoPlayer`.
- Text and symbols: `BlazeText`, `BlazeLabel`, built-in vector `BlazeSymbol` set; the Inter variable font is bundled under SIL OFL 1.1 (`NOTICE`, `META-INF/LICENSE-Inter-OFL.txt`).
- Quickstart in the README for adding BlazeUI to Material 3 apps or building standalone BlazeUI apps.
- Apache License 2.0 `LICENSE` and `NOTICE` packaged into the library AAR `META-INF/`.
