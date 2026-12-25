# BlazeUI

**Build fluid Android apps with Jetpack Compose, written with SwiftUI-inspired ergonomics.**

BlazeUI is an independent Jetpack Compose library for Android featuring refractive glass surfaces, spring-based motion, rubber-band scrolling, swipe-back navigation, tab bars, sheets, menus, lists, forms, and controls.

Its public API is designed to feel familiar if you know SwiftUI: `BlazeTabView`, `BlazeNavigationStack`, `.toolbar`, `.sheet`, `.searchable`, and `Modifier.glassEffect` work together with minimal boilerplate, while remaining interoperable with existing Material 3 and Compose screens.

> **Early preview.** BlazeUI is under active development toward `0.1.0`. The API is largely in place, though names and behavior may still change before `0.1.0`. Maven Central publishing is planned for `0.1.0`; for now, see [Quickstart](#quickstart) to install via `mavenLocal()`.

## Preview on Android

<p align="center">
  <img src="docs/media/showcase-demo.gif" alt="BlazeUI close-up collage: interactive glass button, refractive slider lens, morphing glass container, and segmented control lens" width="640" /><br />
  <sub>Close-ups: interactive glass button, refractive slider lens, glass morphing, and segmented control lens</sub>
</p>

<table>
  <tr>
    <td align="center"><img src="docs/media/showcase-light.png" alt="BlazeUI light mode with refractive glass tab bar and toolbar" width="230" /><br /><sub>Light mode &amp; glass tab bar</sub></td>
    <td align="center"><img src="docs/media/showcase-control-center.png" alt="BlazeUI Control Center with glass tiles, sliders, and media player" width="230" /><br /><sub>Control Center</sub></td>
    <td align="center"><img src="docs/media/showcase-sigi.png" alt="BlazeUI Sigi Island in voice listening mode" width="230" /><br /><sub>Sigi Island (voice mode)</sub></td>
  </tr>
</table>

## Example

SwiftUI:

```swift
TabView {
    Tab("Notes", systemImage: "list.bullet") {
        NavigationStack {
            NoteList()
                .navigationTitle("Notes")
                .toolbar {
                    ToolbarItem(placement: .topBarTrailing) {
                        Button("New", systemImage: "plus") { isAdding = true }
                    }
                }
        }
    }
    Tab("Settings", systemImage: "gearshape") { SettingsView() }
}
.sheet(isPresented: $isAdding) { NewNoteForm() }
```

BlazeUI:

```kotlin
BlazeUI {                     // once around your app
    BlazeTabView(Modifier.sheet(isAdding, { isAdding = false }) { NewNoteForm() }) {
        Tab("Notes", BlazeSymbol.ListBullet) {
            BlazeNavigationStack {
                NoteList(Modifier
                    .navigationTitle("Notes")
                    .toolbar {
                        ToolbarItem(BlazeToolbarItemPlacement.TopBarTrailing) {
                            Button("New", BlazeSymbol.Plus) { isAdding = true }
                        }
                    })
            }
        }
        Tab("Settings", BlazeSymbol.Gearshape) { SettingsView() }
    }
}
```

`BlazeUI { }` wraps your app once. It captures the backdrop behind glass surfaces so every glass element inside can refract and blur what lies beneath it.

Large titles that collapse on scroll, interactive swipe-back, landscape layout, and dark mode work automatically without extra plumbing.

## What's inside

| Area | Components |
|---|---|
| Glass | `Modifier.glassEffect(Glass.regular / .clear / .tint(…) / .interactive())`, `GlassEffectContainer` (morphing), `BlazeConcentricRectangle` |
| Containers | `BlazeTabView`, `BlazeNavigationStack`, `BlazeNavigationSplitView`, `BlazeScrollView`, `BlazeLazyVStack`, `BlazeLazyVGrid` |
| Bars | Toolbar (`.toolbar`, `ToolbarItem`, `ToolbarSpacer`), search (`.searchable`), tab bar with bottom accessory |
| Presentation | `.sheet` with detents, `.fullScreenCover`, `.alert`, `.confirmationDialog`, `.popover`, `.contextMenu`, `BlazeMenu` |
| Lists & forms | `BlazeList`, `BlazeForm`, `Section`, `ControlSection`, `ForEach`, `NavigationLink`, swipe actions, selection, pull to refresh |
| Controls | `BlazeButton`, `BlazeToggle`, `BlazeSlider`, `BlazeStepper`, `BlazePicker`, `BlazeDatePicker`, `BlazeColorPicker`, `BlazeSegmentedControl`, `BlazeTextField`, `BlazeTextEditor` |
| Panels & overlays | `BlazeControlCenter`, `BlazeSigiIsland`, `BlazeSigiChat` |
| Motion | Spring-based overscroll (`blazeVerticalScroll`), scroll edge effects, scroll indicators, zoom transitions, `withBlazeAnimation` |
| Text & symbols | `BlazeText`, `BlazeLabel`, built-in vector `BlazeSymbol` set, or any Compose `ImageVector` |

## Requirements

- Android 13 (API 33) or newer: your app's `minSdk` must be at least 33 (needed for AGSL `RuntimeShader`)
- `compileSdk` 36 or newer
- JDK 17 or newer, Kotlin 2.4+ (matching the library build)
- Jetpack Compose. If your app uses a Compose BOM, yours decides the versions; without one, BlazeUI brings its own.

## Quickstart

This adds one glass button to an app that already uses Material 3. Everything else in the app stays as it is.

**1. Publish locally.** Until `0.1.0` lands on Maven Central, publish BlazeUI to your local Maven repository (requires JDK 17+ and the Android SDK via `ANDROID_HOME` or `sdk.dir` in `local.properties`):

```sh
git clone https://github.com/GerhartDerGeile/BlazeUI.git
cd BlazeUI
./gradlew :blazeui:publishToMavenLocal
```

**2. Add the dependency.** In your app's `settings.gradle.kts`:

```kotlin
dependencyResolutionManagement {
    repositories {
        google()
        mavenCentral()
        mavenLocal()          // new
    }
}
```

In `app/build.gradle.kts`:

```kotlin
dependencies {
    implementation("io.github.gerhartdergeile:blazeui:0.1.0-SNAPSHOT")
}
```

**3. Wrap your app in `BlazeUI { }`.** Put it around your theme so the theme still applies to all Material components:

```kotlin
import io.github.gerhartdergeile.blazeui.BlazeUI

setContent {
    BlazeUI {                 // new
        MaterialTheme {
            ReadingListScreen()
        }
    }
}
```

**4. Use a glass element.** Here a BlazeUI button replaces the floating action button of a Material `Scaffold`:

```kotlin
import io.github.gerhartdergeile.blazeui.*

Scaffold(
    topBar = { TopAppBar(title = { Text("Reading List") }) },
    floatingActionButton = {
        BlazeButton(onClick = { addBook() }) {
            BlazeLabel("Add book", symbol = BlazeSymbol.Plus)
        }
    },
) { padding -> /* your Material content, unchanged */ }
```

Run the app and scroll: the list shows through the glass, blurred and refracted. Any composable of your own can also use glass with `Modifier.glassEffect()`.

### Good to know

- **Names don't clash.** You can import `androidx.compose.material3.*` and `io.github.gerhartdergeile.blazeui.*` in the same file. `Button` and `Text` stay Material's; BlazeUI's components start with `Blaze`.
- **Glass needs the host.** Glass outside `BlazeUI { }` stops with an error message that says so.
- **Dark mode follows the system.** If your app has its own theme setting, pass it on: `BlazeUI(dark = isDark) { … }`.
- **Spring overscroll inside the host.** Lists inside `BlazeUI { }`, including a plain `LazyColumn`, spring back at the ends instead of stretching.

### A whole app with BlazeUI

You don't need Material 3 at all. This is a complete app; the only dependencies are BlazeUI and `androidx.activity:activity-compose`:

```kotlin
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import io.github.gerhartdergeile.blazeui.*

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        setContent { BlazeUI { NotesApp() } }
    }
}

@Composable
fun NotesApp() {
    val notes = remember { mutableStateListOf("Groceries", "Travel plans", "Ideas") }
    var isAdding by remember { mutableStateOf(false) }

    BlazeTabView(Modifier.sheet(isAdding, { isAdding = false }) {
        NewNoteForm { title -> notes.add(0, title); isAdding = false }
    }) {
        Tab("Notes", BlazeSymbol.ListBullet) {
            BlazeNavigationStack {
                BlazeList(Modifier
                    .navigationTitle("Notes")
                    .toolbar {
                        ToolbarItem(BlazeToolbarItemPlacement.TopBarTrailing) {
                            Button("New", BlazeSymbol.Plus) { isAdding = true }
                        }
                    }) {
                    Section { ForEach(notes) { note -> item { BlazeText(note) } } }
                }
            }
        }
        Tab("Settings", BlazeSymbol.Gearshape) { SettingsView() }
    }
}

@Composable
fun NewNoteForm(onAdd: (String) -> Unit) {
    var title by remember { mutableStateOf("") }
    BlazeForm {
        Section("New note") { item { BlazeTextField("Title", title, { title = it }) } }
        Section { Button("Add") { onAdd(title) } }
    }
}

@Composable
fun SettingsView() {
    var sync by remember { mutableStateOf(true) }
    BlazeNavigationStack {
        BlazeForm(Modifier.navigationTitle("Settings")) {
            Section { item { BlazeToggle("Sync", sync, { sync = it }) } }
        }
    }
}
```

## Design principles

1. **Fluid glass and motion.** Refractive surfaces, spring physics, and responsive gestures work out of the box without manual shader setup.
2. **Declarative, concise API.** Sensible defaults for dark mode, landscape, safe areas, and navigation keep app code short.
3. **Works in any Compose app.** Adopt a single glass component inside a Material 3 screen, or build whole screens with containers like `BlazeTabView` and `BlazeNavigationStack`.

## Contributing

Issues and pull requests are welcome. See [CONTRIBUTING.md](CONTRIBUTING.md) for how BlazeUI is built, how the code is laid out, and what a good bug report contains. Changes are listed in the [changelog](CHANGELOG.md).

## License

BlazeUI is licensed under the [Apache License 2.0](LICENSE) (see also [NOTICE](NOTICE)).

The bundled Inter variable font (`blazeui/src/main/res/font/inter_variable.ttf`) is **not** licensed under Apache 2.0; it is distributed unmodified under the SIL Open Font License 1.1 (`META-INF/LICENSE-Inter-OFL.txt`).

BlazeUI is an independent open-source project and is not affiliated with, endorsed by, or sponsored by Apple Inc. Apple, iOS, iPhone, iPad, macOS, SwiftUI, UIKit, Liquid Glass, Control Center, and SF Symbols are trademarks of Apple Inc. BlazeUI does not include Apple's fonts, SF Symbols, or proprietary assets.
