package io.github.gerhartdergeile.blazeui

import androidx.compose.runtime.Composable
import androidx.compose.runtime.ReadOnlyComposable
import androidx.compose.ui.graphics.Color

internal object SystemColors {
    val red = Color(255, 56, 60) to Color(255, 66, 69)
    val orange = Color(255, 141, 40) to Color(255, 146, 48)
    val yellow = Color(255, 204, 0) to Color(255, 214, 0)
    val green = Color(52, 199, 89) to Color(48, 209, 88)
    val mint = Color(0, 200, 179) to Color(0, 218, 195)
    val teal = Color(0, 195, 208) to Color(0, 210, 224)
    val cyan = Color(0, 192, 232) to Color(60, 211, 254)
    val blue = Color(0, 136, 255) to Color(0, 145, 255)
    val indigo = Color(97, 85, 245) to Color(109, 124, 255)
    val purple = Color(203, 48, 224) to Color(219, 52, 242)
    val pink = Color(255, 45, 85) to Color(255, 55, 95)
    val brown = Color(172, 127, 94) to Color(183, 138, 102)
    val gray = Color(142, 142, 147) to Color(142, 142, 147)
}

@Composable
@ReadOnlyComposable
private fun Pair<Color, Color>.resolved(): Color = if (isBlazeDark()) second else first

/** SwiftUI `Color.red`: systemRed, lighter in dark mode. */
val Color.Companion.red: Color @Composable @ReadOnlyComposable get() = SystemColors.red.resolved()
/** SwiftUI `Color.orange`: systemOrange. */
val Color.Companion.orange: Color @Composable @ReadOnlyComposable get() = SystemColors.orange.resolved()
/** SwiftUI `Color.yellow`: systemYellow. */
val Color.Companion.yellow: Color @Composable @ReadOnlyComposable get() = SystemColors.yellow.resolved()
/** SwiftUI `Color.green`: systemGreen. */
val Color.Companion.green: Color @Composable @ReadOnlyComposable get() = SystemColors.green.resolved()
/** SwiftUI `Color.mint`: systemMint. */
val Color.Companion.mint: Color @Composable @ReadOnlyComposable get() = SystemColors.mint.resolved()
/** SwiftUI `Color.teal`: systemTeal. */
val Color.Companion.teal: Color @Composable @ReadOnlyComposable get() = SystemColors.teal.resolved()
/** SwiftUI `Color.cyan`: systemCyan. */
val Color.Companion.cyan: Color @Composable @ReadOnlyComposable get() = SystemColors.cyan.resolved()
/** SwiftUI `Color.blue`: systemBlue (0/136/255 light, 0/145/255 dark), the iPhone's accent. */
val Color.Companion.blue: Color @Composable @ReadOnlyComposable get() = SystemColors.blue.resolved()
/** SwiftUI `Color.indigo`: systemIndigo. */
val Color.Companion.indigo: Color @Composable @ReadOnlyComposable get() = SystemColors.indigo.resolved()
/** SwiftUI `Color.purple`: systemPurple. */
val Color.Companion.purple: Color @Composable @ReadOnlyComposable get() = SystemColors.purple.resolved()
/** SwiftUI `Color.pink`: systemPink. */
val Color.Companion.pink: Color @Composable @ReadOnlyComposable get() = SystemColors.pink.resolved()
/** SwiftUI `Color.brown`: systemBrown. */
val Color.Companion.brown: Color @Composable @ReadOnlyComposable get() = SystemColors.brown.resolved()
/** SwiftUI `Color.gray`: systemGray, alike in light and dark. */
val Color.Companion.gray: Color @Composable @ReadOnlyComposable get() = SystemColors.gray.resolved()

/** SwiftUI `Color.primary`: the label colour, black in light and white in dark mode. */
val Color.Companion.primary: Color @Composable @ReadOnlyComposable get() = if (isBlazeDark()) Color.White else Color.Black
