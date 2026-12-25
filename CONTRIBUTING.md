# Contributing to BlazeUI

Thanks for your interest in BlazeUI. Bug reports, ideas, and pull requests are all welcome.

## Design goals

1. **Consistent, fluid interaction.** Visuals, springs, and gestures should feel cohesive across components and across light/dark mode and portrait/landscape orientations.
2. **Concise, SwiftUI-inspired API.** Public names, parameters, and defaults aim to stay minimal and predictable — avoid adding required parameters where sensible defaults work.

## Reporting a bug

Please use the bug report form and include:

- the BlazeUI version or commit,
- the device and Android version,
- a minimal code sample that reproduces the issue,
- what you expected and what actually happened (a screenshot or screen recording helps a lot for glass and motion issues).

## Suggesting a component or API

Open a feature request describing the API you would like to write and the use case you are building for.

## Pull requests

BlazeUI's library code is developed in a separate workspace and synced into this repository:

- Pull requests are reviewed here as usual. Once accepted, library changes are integrated upstream and arrive with the next sync, with credit in the [changelog](CHANGELOG.md).
- README, docs, and build files are maintained here directly and are merged normally.

For larger changes, please open an issue first so we can align on the API before you invest time.

Good pull requests:

- keep the public API concise and consistent with existing `Blaze…` components,
- build cleanly with `./gradlew :blazeui:assembleRelease`,
- touch one focused thing at a time.

## Building

Requirements: JDK 17 or newer and the Android SDK (`compileSdk` 36). Then:

```sh
./gradlew :blazeui:assembleRelease          # build the library AAR
./gradlew :blazeui:lintDebug                # run Android lint
./gradlew :blazeui:publishToMavenLocal      # use it from another project via mavenLocal()
```

## Code layout

All public API lives in one package, `io.github.gerhartdergeile.blazeui`, so apps only need a single import. Internal parts are `internal` and stay out of app code completion. Public components are named `Blaze…`; source files start with `Glass…`.

The files in [`blazeui/src/main/kotlin/io/github/gerhartdergeile/blazeui`](blazeui/src/main/kotlin/io/github/gerhartdergeile/blazeui), by area:

| Area | Files |
|---|---|
| Entry point | `BlazeUI.kt` (backdrop host), `StatusBarLuma.kt` |
| Glass | `GlassEffect.kt` (`glassEffect`), `GlassEffectContainer.kt` (morphing), `ConcentricRectangle.kt`, `GlassInteractive.kt`, `GlassPressResponse.kt`, `GlassGlow.kt`, `GlassTint.kt`, `GlassFill.kt`, `GlassBackgroundExtension.kt` |
| Glass rendering | `GlassRenderer.kt`, `GlassMaterial.kt` (AGSL shader), `GlassShaderParts.kt`, `GlassSoftShape.kt`, `GlassPathField.kt`, `GlassProfile.kt`, `GlassOptics.kt`, `GlassInspector.kt` |
| Tabs and navigation | `GlassTabView.kt`, `GlassPageTabView.kt`, `GlassTabBar.kt`, `GlassNavigationStack.kt`, `GlassNavigationBar.kt`, `GlassNavigationItem.kt`, `NavigationPopStatistics.kt`, `GlassSidebar.kt`, `GlassSidebarSwipe.kt`, `GlassSplitInspector.kt`, `GlassToolbar.kt`, `GlassSearchField.kt`, `GlassTransition.kt`, `GlassSpringTransition.kt` |
| Sheets, menus, dialogs | `GlassSheet.kt`, `GlassSheetMetrics.kt`, `GlassSheetFlex.kt`, `SheetDragVelocity.kt`, `SheetReleasePhysics.kt`, `IosSheetSpring.kt`, `GlassFullScreenCover.kt`, `GlassPresentation.kt`, `GlassMenu.kt`, `GlassMenuLens.kt`, `GlassMenuMotion.kt`, `GlassMenuTouch.kt`, `GlassActions.kt`, `GlassDialogs.kt`, `GlassShare.kt` |
| Lists and forms | `GlassList.kt`, `GlassSwipeActions.kt`, `GlassFormControls.kt`, `GlassContentUnavailableView.kt` |
| Controls | `GlassButtonApi.kt`, `GlassButton.kt`, `GlassControlsApi.kt`, `GlassLens.kt`, `GlassTintModifier.kt`, `GlassWheelPicker.kt`, `GlassDatePicker.kt`, `GlassColorPicker.kt`, `GlassTextField.kt`, `GlassTextInput.kt`, `GlassKeyboardDismiss.kt` |
| Scrolling and layout | `IosScrollBounce.kt`, `GlassScrollView.kt`, `GlassScrollViewReader.kt`, `GlassScrollAnchor.kt`, `GlassScrollTransition.kt`, `GlassLazyStack.kt`, `GlassLazyGrid.kt`, `GlassSafeArea.kt`, `GlassScrollEdge.kt`, `GlassScrollEdgeEffect.kt`, `GlassScrollIndicator.kt`, `GlassScrollObserver.kt`, `GlassScrollProbe.kt`, `ScrollContentTouch.kt`, `ScrollDetents.kt` |
| Text, symbols, color | `GlassText.kt`, `GlassDynamicType.kt`, `GlassFormatted.kt`, `GlassSymbol.kt`, `GlassSymbolDrawings.kt`, `GlassSymbolMetrics.kt`, `GlassSymbolEffect.kt`, `GlassColors.kt`, `LinearGradient.kt`, `GlassRedacted.kt` |
| Animation and feedback | `GlassAnimation.kt`, `GlassSpringTrack.kt`, `GlassContentTransition.kt`, `GlassTimelineView.kt`, `GlassSensoryFeedback.kt` |
| Media and data | `GlassChart.kt`, `GlassPhotosPicker.kt`, `GlassVideo.kt`, `GlassAppStorage.kt` |
| Panels and overlays | `GlassControlCenter*.kt`, `GlassControlSymbols.kt`, `GlassSigiIsland.kt`, `GlassSigiIslandMotion.kt`, `GlassSigiWave.kt`, `GlassSigiChat.kt` |

## Language and conduct

Code, comments, commit messages, and discussions are in English. Be kind and assume good intent.
