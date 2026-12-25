@file:OptIn(ExperimentalComposeUiApi::class)

package io.github.gerhartdergeile.blazeui

import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.ExperimentalComposeUiApi
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.SubcomposeLayout
import androidx.compose.ui.modifier.modifierLocalConsumer
import androidx.compose.ui.modifier.modifierLocalOf
import androidx.compose.ui.modifier.modifierLocalProvider
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.constrainHeight
import androidx.compose.ui.unit.constrainWidth
import androidx.compose.ui.unit.dp

/**
 * Preferred sizing behavior of buttons along their primary axis, as SwiftUI's `ButtonSizing`.
 *
 * - [Automatic]: context-dependent default; standard [BlazeButton] fits its label.
 * - [Flexible]: expands horizontally to fill available bounded width while centring its label.
 * - [Fitted]: sizes to fit its inner content, compressing if necessary.
 */
enum class BlazeButtonSizing { Automatic, Flexible, Fitted }

/** Current [BlazeButtonSizing] in the composition, as SwiftUI's `EnvironmentValues.buttonSizing`. */
val LocalBlazeButtonSizing = compositionLocalOf { BlazeButtonSizing.Automatic }

private val ModifierLocalButtonSizing = modifierLocalOf<BlazeButtonSizing?> { null }

/** Sets [LocalBlazeButtonSizing] for all buttons inside [content], as SwiftUI's container-level `.buttonSizing(_)`. */
@Composable
fun ProvideBlazeButtonSizing(sizing: BlazeButtonSizing, content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalBlazeButtonSizing provides sizing, content = content)
}

/**
 * Sets the preferred [BlazeButtonSizing] for this button or any buttons inside this subtree, as SwiftUI's
 * `View.buttonSizing(_)`.
 */
fun Modifier.buttonSizing(sizing: BlazeButtonSizing): Modifier =
    modifierLocalProvider(ModifierLocalButtonSizing) { sizing }

internal fun resolveButtonSizing(explicit: BlazeButtonSizing?, fromModifier: BlazeButtonSizing?, fromLocal: BlazeButtonSizing): BlazeButtonSizing =
    explicit ?: fromModifier ?: fromLocal

/**
 * How a [BlazeButton] is drawn, as SwiftUI's `ButtonStyle`s:
 *
 * - [Automatic]: the context default – glass ([Glass.regular], blue-tinted and white-labelled with
 *   `prominent = true`, as `.glassProminent`).
 * - [Glass] / [GlassProminent]: SwiftUI's `.glass` / `.glassProminent`.
 * - [Borderless]: `.borderless` – the label alone in the tint colour (the accent by default), no background.
 * - [Plain]: `.plain` – the label alone in its own colour, no background.
 * - [Bordered]: `.bordered` – a filled lozenge (system fill) with the label in the tint colour.
 * - [BorderedProminent]: `.borderedProminent` – a lozenge filled with the tint colour (the accent by default) and a
 *   white label.
 *
 * Set it on the button (`BlazeButton(style = …)`) or for a subtree with [Modifier.buttonStyle]. An explicit
 * `prominent`/`tint`/`glass` still applies within the glass styles.
 */
enum class BlazeButtonStyle { Automatic, Glass, GlassProminent, Borderless, Plain, Bordered, BorderedProminent }

/** Current [BlazeButtonStyle] in the composition, as SwiftUI's `EnvironmentValues.buttonStyle` (default [BlazeButtonStyle.Automatic]). */
val LocalBlazeButtonStyle = compositionLocalOf { BlazeButtonStyle.Automatic }

private val ModifierLocalButtonStyle = modifierLocalOf<BlazeButtonStyle?> { null }

/**
 * Sets the [BlazeButtonStyle] for this button or any buttons inside this subtree, as SwiftUI's `View.buttonStyle(_)`.
 */
fun Modifier.buttonStyle(style: BlazeButtonStyle): Modifier =
    modifierLocalProvider(ModifierLocalButtonStyle) { style }

/** Sets [LocalBlazeButtonStyle] for all buttons inside [content], as SwiftUI's `.buttonStyle(_)` on a container. */
@Composable
fun ProvideBlazeButtonStyle(style: BlazeButtonStyle, content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalBlazeButtonStyle provides style, content = content)
}

internal fun resolveButtonStyle(explicit: BlazeButtonStyle?, fromModifier: BlazeButtonStyle?, fromLocal: BlazeButtonStyle): BlazeButtonStyle =
    explicit ?: fromModifier ?: fromLocal

/**
 * How large a button's padding is, as SwiftUI's `ControlSize`: [Mini] < [Small] < [Regular] < [Large] < [ExtraLarge].
 *
 * Small and mini bordered buttons default to the subheadline text style. An explicit
 * text style on the label still takes precedence.
 */
enum class BlazeControlSize { Mini, Small, Regular, Large, ExtraLarge }

/** Current [BlazeControlSize] in the composition, as SwiftUI's `EnvironmentValues.controlSize` (default [BlazeControlSize.Regular]). */
val LocalBlazeControlSize = compositionLocalOf { BlazeControlSize.Regular }

private val ModifierLocalControlSize = modifierLocalOf<BlazeControlSize?> { null }

/**
 * Sets the [BlazeControlSize] for this button or any buttons inside this subtree, as SwiftUI's `View.controlSize(_)`.
 */
fun Modifier.controlSize(size: BlazeControlSize): Modifier =
    modifierLocalProvider(ModifierLocalControlSize) { size }

/** Sets [LocalBlazeControlSize] for all buttons inside [content], as SwiftUI's `.controlSize(_)` on a container. */
@Composable
fun ProvideBlazeControlSize(size: BlazeControlSize, content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalBlazeControlSize provides size, content = content)
}

internal fun resolveControlSize(explicit: BlazeControlSize?, fromModifier: BlazeControlSize?, fromLocal: BlazeControlSize): BlazeControlSize =
    explicit ?: fromModifier ?: fromLocal

/**
 * The border shape of a bordered button, as SwiftUI's `ButtonBorderShape`: [Automatic] is a capsule, [Capsule] a pill,
 * [RoundedRectangle] a rounded rectangle, [Circle] a round button (as wide as it is high).
 *
 * The other cases stay usable exactly as before (`BlazeButtonBorderShape.Circle` and so on); only the rounded rectangle
 * now takes parentheses, like SwiftUI's `.roundedRectangle(radius)`. An explicit `cornerRadius` on [BlazeButton] still
 * wins over the shape's radius.
 */
sealed class BlazeButtonBorderShape {
    /** SwiftUI `.automatic`: a capsule. */
    data object Automatic : BlazeButtonBorderShape()

    /** SwiftUI `.capsule`: a pill. */
    data object Capsule : BlazeButtonBorderShape()

    /** SwiftUI `.roundedRectangle` / `.roundedRectangle(radius)`: a rounded rectangle. */
    data class RoundedRectangle(val radius: Dp? = null) : BlazeButtonBorderShape()

    /** SwiftUI `.circle`: a round button, as wide as it is high. */
    data object Circle : BlazeButtonBorderShape()
}

/** Current [BlazeButtonBorderShape] in the composition, as SwiftUI's `EnvironmentValues.buttonBorderShape` (default [BlazeButtonBorderShape.Automatic]). */
val LocalBlazeButtonBorderShape = compositionLocalOf<BlazeButtonBorderShape> { BlazeButtonBorderShape.Automatic }

private val ModifierLocalButtonBorderShape = modifierLocalOf<BlazeButtonBorderShape?> { null }

/**
 * Sets the [BlazeButtonBorderShape] for this button or buttons inside this subtree, as SwiftUI's
 * `View.buttonBorderShape(_)`.
 */
fun Modifier.buttonBorderShape(shape: BlazeButtonBorderShape): Modifier =
    modifierLocalProvider(ModifierLocalButtonBorderShape) { shape }

/**
 * Sets [LocalBlazeButtonBorderShape] for all buttons inside [content], as SwiftUI's `.buttonBorderShape(_)` on a
 * container.
 */
@Composable
fun ProvideBlazeButtonBorderShape(shape: BlazeButtonBorderShape, content: @Composable () -> Unit) {
    CompositionLocalProvider(LocalBlazeButtonBorderShape provides shape, content = content)
}

internal fun resolveButtonBorderShape(explicit: BlazeButtonBorderShape?, fromModifier: BlazeButtonBorderShape?, fromLocal: BlazeButtonBorderShape): BlazeButtonBorderShape =
    explicit ?: fromModifier ?: fromLocal

internal object BorderedButtonMath {
    fun labelStyle(size: BlazeControlSize?): BlazeTextStyle = when (size) {
        BlazeControlSize.Small, BlazeControlSize.Mini -> BlazeTextStyle.Subheadline
        else -> BlazeTextStyle.Body
    }

    fun paddingH(size: BlazeControlSize): Float = when (size) {
        BlazeControlSize.Mini -> 10f
        BlazeControlSize.Small -> 10f
        BlazeControlSize.Regular -> 12f
        BlazeControlSize.Large -> 20f
        BlazeControlSize.ExtraLarge -> 27f
    }

    fun paddingV(size: BlazeControlSize): Float = when (size) {
        BlazeControlSize.Mini -> 5f
        BlazeControlSize.Small -> 5f
        BlazeControlSize.Regular -> 7f
        BlazeControlSize.Large -> 15f
        BlazeControlSize.ExtraLarge -> 23f
    }

    const val CIRCLE_PADDING = 8.5f

    fun cornerRadius(shape: BlazeButtonBorderShape, widthPt: Float, heightPt: Float): Float = when (shape) {
        is BlazeButtonBorderShape.RoundedRectangle ->
            (shape.radius?.value ?: ROUNDED_RADIUS).coerceIn(0f, minOf(widthPt, heightPt) / 2f)
        is BlazeButtonBorderShape.Circle -> minOf(widthPt, heightPt) / 2f
        else -> heightPt / 2f
    }

    const val ROUNDED_RADIUS = 6.7f

    fun disabledProminentFill(dark: Boolean) = if (dark) Color(0xFF39393D) else Color(0xFFE9E9EB)
    fun disabledProminentText(dark: Boolean) = if (dark) Color(0xFF5E5E61) else Color(0xFFBDBDBF)
}

internal fun borderedFill(style: BlazeButtonStyle, enabled: Boolean, effTint: Color, dark: Boolean): Color = when {
    !enabled && style == BlazeButtonStyle.BorderedProminent -> BorderedButtonMath.disabledProminentFill(dark)
    !enabled -> effTint.copy(alpha = if (dark) 0.12f else 0.09f)
    style == BlazeButtonStyle.BorderedProminent -> effTint
    else -> effTint.copy(alpha = if (dark) 0.25f else 0.18f)
}

internal fun nonGlassButtonLabelColor(
    ink: Color, contentColor: Color?, style: BlazeButtonStyle, enabled: Boolean, dark: Boolean,
): Color = when {
    !enabled && style == BlazeButtonStyle.BorderedProminent -> BorderedButtonMath.disabledProminentText(dark)
    !enabled -> ink.copy(alpha = disabledLabelAlpha(dark))
    else -> contentColor ?: ink.copy(alpha = 1f)
}

internal fun glassPaddingFactor(size: BlazeControlSize): Float = when (size) {
    BlazeControlSize.Mini -> 0.77f
    BlazeControlSize.Small -> 0.77f
    BlazeControlSize.Regular -> 1f
    BlazeControlSize.Large -> 1.54f
    BlazeControlSize.ExtraLarge -> 2.08f
}

internal fun resolveButtonWidth(labelWidth: Int, constraints: Constraints, sizing: BlazeButtonSizing): Int {
    val target = if (sizing == BlazeButtonSizing.Flexible && constraints.hasBoundedWidth) constraints.maxWidth else labelWidth
    return constraints.constrainWidth(target)
}

internal fun resolveButtonTint(glass: Glass, tint: Color?, prominent: Boolean, dark: Boolean): Color? =
    if (glass.isIdentity) null
    else tint ?: glass.tintColor ?: if (prominent) (if (dark) Color(0xff0091ff) else Color(0xff0088ff)) else null

internal fun buttonMaterial(widthDp: Float, heightDp: Float, dark: Boolean, glass: Glass): Pair<GlassProfile, GlassOptics> =
    if (glass.isClear) {
        val short = minOf(widthDp, heightDp)
        GlassProfile.clear(short) to GlassOptics.clear(short)
    } else {
        GlassProfile.regular(heightDp, button = true, dark = dark) to
            GlassOptics.regular(heightDp, button = true, dark = dark)
    }


internal val GLASS_BUTTON_PADDING_H = 10.83.dp
internal val GLASS_BUTTON_PADDING_V = 7.dp

/**
 * Glass button, as SwiftUI's `Button { … }.buttonStyle(.glass)`: put it inside a [BlazeUI] host and give it a
 * label. Backdrop and light/dark come from the host, the size from the label plus the iOS inset (or full bounded width
 * under [BlazeButtonSizing.Flexible]), the shape is a capsule. A size from [modifier] (e.g. `Modifier.size(184.dp,
 * 78.dp)`) is used instead, with the label centred.
 *
 * ```
 * BlazeUI {
 *     BlazeButton(onClick = { … }) { BlazeText("Action Sheet", style = BlazeTextStyle.Headline) }
 * }
 * ```
 *
 * [glass] selects the glass variant ([Glass.regular], [Glass.clear], or [Glass.identity] for a plain button without
 * glass, optionally tinted via [Glass.tint]); [tint] colours the glass as `.tint(color)` and takes precedence over
 * [glass]'s tint; [prominent] gives `.buttonStyle(.glassProminent)`: the iOS blue tint (unless [tint] or [glass]'s tint
 * is set) and a white label. [sizing] overrides [Modifier.buttonSizing] and [LocalBlazeButtonSizing]. [style] picks the
 * button style (`.borderless`, `.plain`, `.bordered`, `.borderedProminent`, `.glass`, `.glassProminent`, default
 * [BlazeButtonStyle.Automatic] = this glass behaviour), [controlSize] its padding size and [borderShape] the bordered
 * lozenge's shape; all three can also be set for a subtree with [Modifier.buttonStyle], [Modifier.controlSize] and
 * [Modifier.buttonBorderShape].
 *
 * SwiftUI's other way, a plain button on interactive glass (`Button { … }.buttonStyle(.plain)
 * .glassEffect(.regular.interactive, in: shape)`), is [glassEffect] with [Glass.interactive] on a clickable element.
 */
@Composable
fun BlazeButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    prominent: Boolean = false,
    tint: Color? = null,
    contentColor: Color? = null,
    cornerRadius: Dp? = null,
    interactionSource: MutableInteractionSource? = null,
    glass: Glass = Glass.regular,
    sizing: BlazeButtonSizing? = null,
    style: BlazeButtonStyle? = null,
    controlSize: BlazeControlSize? = null,
    borderShape: BlazeButtonBorderShape? = null,
    content: @Composable () -> Unit,
) {
    val dark = isBlazeDark()
    val source = interactionSource ?: remember { MutableInteractionSource() }
    val inspector = LocalGlassInspector.current
    val localSizing = LocalBlazeButtonSizing.current
    var modifierSizing by remember { mutableStateOf<BlazeButtonSizing?>(null) }
    var modifierStyle by remember { mutableStateOf<BlazeButtonStyle?>(null) }
    var modifierControlSize by remember { mutableStateOf<BlazeControlSize?>(null) }
    var modifierBorderShape by remember { mutableStateOf<BlazeButtonBorderShape?>(null) }
    val effStyle = resolveButtonStyle(style, modifierStyle, LocalBlazeButtonStyle.current)
    val effControlSize = resolveControlSize(controlSize, modifierControlSize, LocalBlazeControlSize.current)
    val effBorderShape = resolveButtonBorderShape(borderShape, modifierBorderShape, LocalBlazeButtonBorderShape.current)
    val glassStyle = effStyle == BlazeButtonStyle.Automatic || effStyle == BlazeButtonStyle.Glass || effStyle == BlazeButtonStyle.GlassProminent
    val effProminent = effStyle == BlazeButtonStyle.GlassProminent || (effStyle == BlazeButtonStyle.Automatic && prominent)
    val backdrop = if (glassStyle && !glass.isIdentity) requireGlassBackdrop(LocalGlassBackdrop.current) else null
    val glassTint = resolveButtonTint(glass, tint, effProminent, dark)
    val (accentModifier, accent) = rememberAccent()
    val effTint = tint ?: accent
    val ink = contentColor ?: when (effStyle) {
        BlazeButtonStyle.Borderless, BlazeButtonStyle.Bordered -> effTint
        BlazeButtonStyle.BorderedProminent -> Color.White
        BlazeButtonStyle.Glass, BlazeButtonStyle.GlassProminent -> if (effProminent && !glass.isIdentity) Color.White else null
        BlazeButtonStyle.Automatic -> if (effProminent && !glass.isIdentity) Color.White else null
        BlazeButtonStyle.Plain -> null
    }
    val borderedSize = effControlSize.takeIf { effStyle == BlazeButtonStyle.Bordered || effStyle == BlazeButtonStyle.BorderedProminent }
    val circleBordered = effBorderShape == BlazeButtonBorderShape.Circle &&
        (effStyle == BlazeButtonStyle.Bordered || effStyle == BlazeButtonStyle.BorderedProminent)
    val labelPaddingH = when {
        circleBordered -> BorderedButtonMath.CIRCLE_PADDING.dp
        effStyle == BlazeButtonStyle.Bordered || effStyle == BlazeButtonStyle.BorderedProminent ->
            BorderedButtonMath.paddingH(effControlSize).dp
        effStyle == BlazeButtonStyle.Borderless || effStyle == BlazeButtonStyle.Plain -> 0.dp
        else -> (GLASS_BUTTON_PADDING_H.value * glassPaddingFactor(effControlSize)).dp
    }
    val labelPaddingV = when {
        circleBordered -> BorderedButtonMath.CIRCLE_PADDING.dp
        effStyle == BlazeButtonStyle.Bordered || effStyle == BlazeButtonStyle.BorderedProminent ->
            BorderedButtonMath.paddingV(effControlSize).dp
        effStyle == BlazeButtonStyle.Borderless || effStyle == BlazeButtonStyle.Plain -> 0.dp
        else -> (GLASS_BUTTON_PADDING_V.value * glassPaddingFactor(effControlSize)).dp
    }
    SubcomposeLayout(
        modifier.then(accentModifier)
            .modifierLocalConsumer { modifierSizing = ModifierLocalButtonSizing.current }
            .modifierLocalConsumer { modifierStyle = ModifierLocalButtonStyle.current }
            .modifierLocalConsumer { modifierControlSize = ModifierLocalControlSize.current }
            .modifierLocalConsumer { modifierBorderShape = ModifierLocalButtonBorderShape.current }
            .clickable(interactionSource = source, indication = null, enabled = enabled, role = Role.Button,
                onClick = presentationAction(onClick))
    ) { constraints ->
        val label = subcompose("label") {
            CompositionLocalProvider(LocalGlassLineLimit provides 1, LocalBorderedButtonSize provides borderedSize) {
                Box(Modifier.padding(labelPaddingH, labelPaddingV)) { content() }
            }
        }.map { it.measure(constraints.copy(minWidth = 0, minHeight = 0)) }
        val effectiveSizing = resolveButtonSizing(sizing, modifierSizing, localSizing)
        var w = resolveButtonWidth(label.maxOfOrNull { it.width } ?: 0, constraints, effectiveSizing)
        var h = constraints.constrainHeight(label.maxOfOrNull { it.height } ?: 0)
        if (effBorderShape == BlazeButtonBorderShape.Circle &&
            (effStyle == BlazeButtonStyle.Bordered || effStyle == BlazeButtonStyle.BorderedProminent)) {
            val d = maxOf(w, h); w = d; h = d
        }
        val wDp = w.toDp(); val hDp = h.toDp()
        if (!glassStyle) {
            if (effStyle == BlazeButtonStyle.Bordered || effStyle == BlazeButtonStyle.BorderedProminent) {
                val bordered = subcompose("bordered") {
                    val fill = borderedFill(effStyle, enabled, effTint, dark)
                    val radiusDp = cornerRadius ?: BorderedButtonMath.cornerRadius(effBorderShape, wDp.value, hDp.value).dp
                    val shape = androidx.compose.foundation.shape.RoundedCornerShape(radiusDp)
                    val pressed by source.collectIsPressedAsState()
                    Box(
                        Modifier.size(wDp, hDp)
                            .graphicsLayer { alpha = if (pressed && enabled) 0.7f else 1f }
                            .clip(shape)
                            .drawBehind {
                                drawRoundRect(fill, cornerRadius = androidx.compose.ui.geometry.CornerRadius(radiusDp.toPx()))
                            },
                        contentAlignment = Alignment.Center,
                    ) {
                        val labelInk = nonGlassButtonLabelColor(
                            ink ?: Color.White, contentColor, effStyle, enabled, dark,
                        )
                        CompositionLocalProvider(
                            LocalBlazeContentColor provides labelInk,
                            LocalGlassLineLimit provides 1,
                            LocalBorderedButtonSize provides borderedSize,
                        ) { content() }
                    }
                }.map { it.measure(Constraints.fixed(w, h)) }
                layout(w, h) { bordered.forEach { it.place(0, 0) } }
            } else {
                val plain = subcompose("identity") {
                    val labelInk = nonGlassButtonLabelColor(
                        ink ?: if (dark) Color.White else Color.Black, contentColor, effStyle, enabled, dark,
                    )
                    Box(contentAlignment = Alignment.Center) {
                        CompositionLocalProvider(
                            LocalBlazeContentColor provides labelInk,
                            LocalGlassLineLimit provides 1,
                        ) { content() }
                    }
                }.map { it.measure(Constraints.fixed(w, h)) }
                layout(w, h) { plain.forEach { it.place(0, 0) } }
            }
        } else if (glass.isIdentity) {
            val plain = subcompose("identity") {
                val labelInk = ink ?: if (dark) Color.White else Color.Black
                Box(contentAlignment = Alignment.Center) {
                    CompositionLocalProvider(
                        LocalBlazeContentColor provides labelInk.copy(alpha = if (enabled) 1f else disabledLabelAlpha(dark)),
                        LocalGlassLineLimit provides 1,
                    ) { content() }
                }
            }.map { it.measure(Constraints.fixed(w, h)) }
            layout(w, h) { plain.forEach { it.place(0, 0) } }
        } else {
            val surface = subcompose("glass") {
                val ios = buttonMaterial(wDp.value, hDp.value, dark, glass)
                val (profile, optics) = remember(ios, inspector) { inspector.material(minOf(wDp, hDp).value, ios) }
                GlassButtonSurface(onClick, backdrop!!, wDp, hDp, enabled = enabled,
                    profile = profile, optics = optics, diagnostic = inspector?.diagnostic ?: 0, onFlex = inspector?.onFlex, onGlow = inspector?.onGlow,
                    cornerRadius = cornerRadius ?: (hDp / 2),
                    interactionSource = source, dark = dark, tint = glassTint, contentColor = ink, handlesClick = false) {
                    Box(contentAlignment = Alignment.Center) { content() }
                }
            }.map { it.measure(Constraints.fixed(w, h)) }
            layout(w, h) { surface.forEach { it.place(0, 0) } }
        }
    }
}

@Composable
internal fun BlazeButton(
    onClick: () -> Unit,
    backdrop: GlassBackdrop = requireGlassBackdrop(LocalGlassBackdrop.current),
    width: Dp,
    height: Dp,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    cornerRadius: Dp = height / 2,
    role: Role = Role.Button,
    interactionSource: MutableInteractionSource = remember { MutableInteractionSource() },
    dark: Boolean = isBlazeDark(),
    tint: Color? = null,
    contentColor: Color? = null,
    profile: GlassProfile = GlassProfile.regular(height.value, button = true, dark = dark),
    optics: GlassOptics = GlassOptics.regular(height.value, button = true, dark = dark),
    diagnostic: Int = 0,
    onFlex: ((GlassFlex) -> Unit)? = null,
    onGlow: ((GlassGlow) -> Unit)? = null,
    flexOverride: (() -> GlassFlex)? = null,
    externalTouch: GlassFinger? = null,
    content: @Composable () -> Unit,
) = GlassButtonSurface(onClick, backdrop, width, height, modifier, enabled, cornerRadius, role, interactionSource, dark,
    tint, contentColor, profile, optics, diagnostic, onFlex, onGlow, flexOverride, externalTouch, content = content)

/** Defaults of glass buttons, for buttons an app builds itself from [glassEffect] and `Modifier.clickable`. */
object BlazeButtonDefaults {
    /**
     * Label colour on glass, as SwiftUI dims a disabled button's label (`.disabled(true)`): the primary label colour of
     * the appearance (black in light mode, white in dark mode), dimmed to the disabled opacity of iOS when not
     * [enabled]. [BlazeButton] uses the same colour for its label.
     */
    @Composable
    fun contentColor(enabled: Boolean = true): Color {
        val ink = if (isBlazeDark()) Color.White else Color.Black
        return if (enabled) ink else ink.copy(alpha = disabledLabelAlpha(isBlazeDark()))
    }
}
