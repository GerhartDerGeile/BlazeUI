package io.github.gerhartdergeile.blazeui

import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.modifier.modifierLocalOf
import androidx.compose.ui.modifier.modifierLocalProvider

internal val ModifierLocalTint = modifierLocalOf<Color?> { null }

/**
 * The accent colour of the controls inside, as SwiftUI's `.tint(_)`; null keeps the default (systemBlue). Like in
 * SwiftUI it reaches every control below it, so it can sit on a whole screen:
 *
 * ```
 * Column(Modifier.tint(Color.primary)) { BlazeSlider(volume, { volume = it }) }
 * ```
 *
 * Read by [BlazeSlider] for the filled part of the track.
 */
fun Modifier.tint(color: Color?): Modifier = modifierLocalProvider(ModifierLocalTint) { color }
