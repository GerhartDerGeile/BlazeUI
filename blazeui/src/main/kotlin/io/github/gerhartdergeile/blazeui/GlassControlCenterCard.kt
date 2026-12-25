package io.github.gerhartdergeile.blazeui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clipToBounds
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.painter.Painter
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import kotlin.math.roundToInt

/**
 * What a control opens into on a long press: a card with the control's symbol and title, [choice]s and a
 * [footerButton], and beside the card a [message] and round [toggle]s.
 */
class BlazeControlCardScope internal constructor() {
    internal var text: String? = null
    internal val choices = mutableListOf<Choice>()
    internal var footer: String? = null
    internal var onFooter: (() -> Unit)? = null
    internal val toggles = mutableListOf<ControlItem.Control>()
    internal var loadingText: String? = null
    internal var openChange: ((Boolean) -> Unit)? = null

    internal class Choice(val title: String, val isOn: Boolean, val icon: Painter?, val subtitle: String?, val busy: Boolean, val onChange: (Boolean) -> Unit)

    /** A text above the card (left of it in landscape), such as what will happen. */
    fun message(text: String) { this.text = text }

    /**
     * A row with a checkmark while [isOn], its [icon] (29 pt, rounded like an app's) before the [title]. The app decides in
     * [onChange] whether another choice goes off. More rows than fit are scrolled. Optional [subtitle] sits below the title
     * and [busy] shows a small spinner in place of the checkmark while an action is pending.
     */
    fun choice(title: String, isOn: Boolean, onChange: (Boolean) -> Unit, icon: Painter? = null, subtitle: String? = null, busy: Boolean = false) {
        choices += Choice(title, isOn, icon, subtitle, busy, onChange)
    }

    /** Shown in the list area while [choices] is still empty and loading, such as scanning for networks. */
    fun loading(text: String) { loadingText = text }

    /** Notifies when the card opens (`true`) or closes (`false`), e.g. to start and stop scanning only while visible. */
    fun onOpenChange(action: (Boolean) -> Unit) { openChange = action }

    /** The button at the card's lower edge. Without an [action] it does what a tap on the control does, its countdown included. */
    fun footerButton(title: String, action: (() -> Unit)? = null) { footer = title; onFooter = action }

    /** A round switch below the card (right of it in landscape), such as the microphone: filled with [tint] while on. */
    fun toggle(title: String, symbol: BlazeSymbol, isOn: Boolean, onChange: (Boolean) -> Unit, tint: Color = Color(0xFF0091FF)) {
        toggles += ControlItem.Control(title, symbol, isOn, null, tint, true, BlazeControlCenterSize.Small) { onChange(!isOn) }
    }

    internal fun looksLike(o: BlazeControlCardScope): Boolean = text == o.text && footer == o.footer && loadingText == o.loadingText &&
        choices.size == o.choices.size && toggles.size == o.toggles.size &&
        choices.zip(o.choices).all { (a, b) -> a.title == b.title && a.isOn == b.isOn && a.icon == b.icon && a.subtitle == b.subtitle && a.busy == b.busy } &&
        toggles.zip(o.toggles).all { (a, b) -> a.looksLike(b) }
}

internal object ControlCardLayout {
    const val WIDTH = 270f
    const val CORNER = 40f
    const val SYMBOL_Y = 10f + 24f
    const val HEADER = 58f + 18f + 21f
    const val TITLE_Y = 69.2f
    const val ROW = 52f
    const val TEXT_Y = 25.5f
    const val ICON_INSET = 64f
    const val INSET = 20f
    const val ICON = 29f
    const val ICON_CORNER = 6.5f
    const val VISIBLE_ROWS = 2.5f
    const val LINE = 1f / 3f

    fun footer(shown: Boolean) = if (shown) ROW + LINE else 0f
    fun list(count: Int, beside: Boolean, footer: Boolean, room: Float): Float {
        val rows = (if (beside && count > 2) minOf(VISIBLE_ROWS, count.toFloat()) else count.toFloat()) * ROW
        return minOf(rows, room - HEADER - footer(footer)).coerceAtLeast(0f)
    }
    fun height(count: Int, beside: Boolean, footer: Boolean, room: Float) = HEADER + list(count, beside, footer, room) + footer(footer)
}

internal class ControlPress(val flex: GlassFlexState, val glow: GlassGlowState, val profile: GlassPressProfile, val size: Size)

private val LINE_MATRIX = floatArrayOf(1.82f, 0f, 0f, 0f, 0f, 1.82f, 0f, 0f, 0f, 0f, 1.82f, 0f)
private val LIST_MATRIX = floatArrayOf(1f, 0f, 0f, -0.05f, 0f, 1f, 0f, -0.05f, 0f, 0f, 1f, -0.05f)

@Composable
internal fun ExpandedCard(control: ControlItem.Control, card: BlazeControlCardScope, press: ControlPress?, from: Rect, to: Rect, listHeight: Float, inset: Float, screen: Size, floor: Float,
    wide: Boolean, progress: () -> Float, spring: ControlSpring) {
    val density = LocalDensity.current.density
    fun mix(a: Float, b: Float) = a + (b - a) * progress()
    fun frame() = Rect(mix(from.left, to.left), mix(from.top, to.top), mix(from.right, to.right), mix(from.bottom, to.bottom))
    val glass = rememberControlTileGlass()
    glass.radius = { w, h -> mix(ControlGrid.radius(from.width, from.height), ControlCardLayout.CORNER).coerceAtMost(minOf(w, h) / 2f) }
    glass.reserve = Size(to.width * density * 1.3f, to.height * density * 1.3f)
    val countdowns = LocalControlCountdowns.current
    if (countdowns != null && control.countdown > 0) SideEffect { countdowns.update(control) }

    val profile = press?.profile ?: remember(from.size) { GlassPressProfile.forSize(from.width.toDouble(), from.height.toDouble()) }
    val flex = if (press != null) rememberGlassFlex(profile, GlassFlex.IDENTITY, tracking = false, press.flex) else null
    val glow = if (press != null) rememberGlassGlow(profile, press.glow) { null } else null
    val glowEffect = remember { GlassGlowEffect() }
    val moved = Modifier.graphicsLayer {
        val x = flex?.value ?: GlassFlex.IDENTITY; val g = glow?.value ?: GlassGlow.NONE; val k = this.density
        scaleX = x.scaleX.toFloat(); scaleY = x.scaleY.toFloat()
        translationX = x.driftX.toFloat() * k; translationY = x.driftY.toFloat() * k
        val f = frame(); val m = (CONTROL_MARGIN * k).roundToInt().toFloat()
        renderEffect = if (!g.visible) null else glowEffect.effect(g, profile, minOf(from.width, from.height).toDouble(), Rect(Offset(m, m), f.size * k),
            glass.radius(f.width, f.height) * k, m + (f.width - from.width) / 2f * k to m + (f.height - from.height) / 2f * k, k to k, littleGain = GlassGlowSpec.LITTLE_GAIN_DARK)
    }
    fun open() = progress().let { !spring.closing }
    val rows = card.choices.size
    val hasLoading = rows == 0 && card.loadingText != null
    val listRows = if (hasLoading) 1 else rows
    val icons = card.choices.any { it.icon != null }
    val textX = if (icons) ControlCardLayout.ICON_INSET else ControlCardLayout.INSET
    val footerTop = ControlCardLayout.HEADER + listHeight
    val scroll = rememberScrollState()

    CompositionLocalProvider(LocalControlTile provides glass) {
        Box(Modifier.framed(density) { frame() }.then(glass.placed).pointerInput(Unit) { awaitEachGesture { awaitFirstDown(requireUnconsumed = false).consume() } }
            .roomForRim().then(moved).withoutRoomForRim().then(glass.drawn)) {
            Box(Modifier.fillMaxSize().graphicsLayer {
                clip = true
                shape = RoundedCornerShape(glass.radius(size.width / this.density, size.height / this.density) * this.density)
            }) {
                Box(Modifier.framed(density) { Rect(Offset.Zero, to.size) }.graphicsLayer { alpha = if (open()) 1f else 0f }) {
                    if (listRows > 0) Box(Modifier.offset(0.dp, ControlCardLayout.HEADER.dp).fillMaxWidth().height(listHeight.dp).controlFill(LIST_MATRIX) { rect(0f, 0f, size.width, size.height) })
                    ControlText(control.title, Color.White, FontWeight.SemiBold, Modifier.offset(10.dp, (ControlCardLayout.TITLE_Y - 11f).dp).size((to.width - 20f).dp, 22.dp).semantics { heading() },
                        17f, align = TextAlign.Center)
                    Box(Modifier.offset(0.dp, ControlCardLayout.HEADER.dp).size(to.width.dp, listHeight.dp).clipToBounds()) {
                        if (hasLoading) {
                            Box(Modifier.fillMaxWidth().height(ControlCardLayout.ROW.dp), contentAlignment = Alignment.Center) {
                                androidx.compose.foundation.layout.Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp)) {
                                    GlassSpinner(Color.White, 1f)
                                    ControlText(card.loadingText!!, GlassListColors.secondaryLabel(true), FontWeight.Normal, Modifier, 15f)
                                }
                            }
                        } else {
                            Column(Modifier.verticalScroll(scroll, enabled = rows * ControlCardLayout.ROW > listHeight + 0.5f)) {
                                card.choices.forEachIndexed { i, choice -> key(i to choice.title) { ChoiceRow(choice, textX, last = i == rows - 1) } }
                            }
                        }
                    }
                    Line(0f, ControlCardLayout.HEADER, to.width)
                    card.footer?.let { title ->
                        if (listRows > 0) Line(0f, footerTop, to.width)
                        PressedRow({ card.onFooter?.invoke() ?: run { if (countdowns?.tap(control, System.nanoTime() / 1e9) != true) control.action() } },
                            Modifier.offset(0.dp, (footerTop + ControlCardLayout.LINE).dp)) {
                            ControlText(title, Color.White, FontWeight.Normal, Modifier.offset(10.dp, (ControlCardLayout.TEXT_Y - 11f).dp).size((to.width - 20f).dp, 22.dp), 17f, align = TextAlign.Center)
                        }
                    }
                }
                control.symbol?.let { symbol ->
                    val side = 48f
                    val on by rememberControlFade(control.isOn == true)
                    Box(Modifier.framed(density) {
                        val c = if (open()) Offset(to.width / 2f, ControlCardLayout.SYMBOL_Y) else Offset(from.width / 2f, from.height / 2f)
                        Rect(c - Offset(side / 2f, side / 2f), Size(side, side))
                    }, contentAlignment = Alignment.Center) {
                        ControlSymbol(symbol, tileSymbolScale(symbol), SymbolState(symbol, control.isOn == true, countdownLevel(control))) { mixed(Color.White, control.tint, on) }
                    }
                }
            }
        }
    }

    val fades = Modifier.graphicsLayer { alpha = progress().coerceIn(0f, 1f) }
    card.text?.let { text ->
        val width = if (wide) 242f else 258f
        val center = if (wide) Offset(to.left - 127.35f, to.center.y) else Offset(to.center.x, (inset + to.top) / 2f)
        val height = if (wide) screen.height else to.top - inset
        ControlText(text, Color.White, FontWeight.Normal, Modifier.framed(density) { Rect(center - Offset(width / 2f, height / 2f), Size(width, height)) }.then(fades),
            16f, lines = Int.MAX_VALUE, line = 19.1f, align = TextAlign.Center)
    }
    card.toggles.forEachIndexed { i, toggle ->
        val n = card.toggles.size
        val column = if (wide) screen.width - to.right else ControlGrid.WIDTH / n
        val at = if (wide) Offset((to.right + screen.width) / 2f, to.center.y - 24.33f + (i - (n - 1) / 2f) * 118f)
            else Offset(to.center.x + (i - (n - 1) / 2f) * column, minOf(to.bottom + (floor - to.bottom - LABELED_BUTTON) / 2f, floor - LABELED_BUTTON))
        key(toggle.title) { LabeledRoundButton(toggle, 56f, ink = 15f, column, FontWeight.SemiBold, { at }, filled = true) { progress() } }
    }
}

private fun rect(left: Float, top: Float, right: Float, bottom: Float) = Path().apply { addRect(Rect(left, top, right, bottom)) }

@Composable
private fun Line(left: Float, y: Float, right: Float) =
    Box(Modifier.offset(left.dp, y.dp).size((right - left).dp, 1.dp).controlFill(LINE_MATRIX) { rect(0f, 0f, size.width, maxOf(1f, ControlCardLayout.LINE * density)) })

@Composable
private fun PressedRow(onClick: () -> Unit, modifier: Modifier, role: Role = Role.Button, content: @Composable () -> Unit) {
    val touches = remember { MutableInteractionSource() }
    val pressed by touches.collectIsPressedAsState()
    Box(modifier.fillMaxWidth().height(ControlCardLayout.ROW.dp).background(if (pressed) Color.White.copy(alpha = 0.12f) else Color.Transparent)
        .clickable(touches, null, role = role, onClick = onClick)) { content() }
}

@Composable
private fun ChoiceRow(choice: BlazeControlCardScope.Choice, textX: Float, last: Boolean) {
    PressedRow({ choice.onChange(!choice.isOn) }, Modifier.semantics { selected = choice.isOn }, Role.RadioButton) {
        choice.icon?.let { icon ->
            val corner = ControlCardLayout.ICON_CORNER
            Canvas(Modifier.offset(((ControlCardLayout.ICON_INSET - ControlCardLayout.ICON) / 2f).dp, ((ControlCardLayout.ROW - ControlCardLayout.ICON) / 2f).dp).size(ControlCardLayout.ICON.dp)) {
                clipPath(Path().apply { addRoundRect(RoundRect(Rect(Offset.Zero, size), CornerRadius(corner * density))) }) { with(icon) { draw(size) } }
            }
        }
        val textWidth = (ControlCardLayout.WIDTH - textX - 58.3f).dp
        if (choice.subtitle == null) {
            ControlText(choice.title, Color.White, FontWeight.Normal, Modifier.offset(textX.dp, (ControlCardLayout.TEXT_Y - 11f).dp).size(textWidth, 22.dp), 17f)
        } else {
            ControlText(choice.title, Color.White, FontWeight.Normal, Modifier.offset(textX.dp, 8.dp).size(textWidth, 20.dp), 15f)
            ControlText(choice.subtitle, GlassListColors.secondaryLabel(true), FontWeight.Normal, Modifier.offset(textX.dp, 28.dp).size(textWidth, 16.dp), 12f)
        }
        if (choice.busy) Box(Modifier.offset((ControlCardLayout.WIDTH - 40f).dp, 16.dp).size(20.dp), contentAlignment = Alignment.Center) { GlassSpinner(Color.White, 1f) }
        else if (choice.isOn) Canvas(Modifier.fillMaxSize()) { drawCheck(ControlCardLayout.WIDTH) }
        if (!last) Line(textX, ControlCardLayout.ROW - ControlCardLayout.LINE, ControlCardLayout.WIDTH)
    }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawCheck(width: Float) = drawPath(Path().apply {
    moveTo((width - 35.6f) * density, 27f * density); lineTo((width - 31.3f) * density, 32.2f * density); lineTo((width - 23.2f) * density, 20.2f * density)
}, Color.White, style = androidx.compose.ui.graphics.drawscope.Stroke(2.5f * density, cap = androidx.compose.ui.graphics.StrokeCap.Round, join = androidx.compose.ui.graphics.StrokeJoin.Round))
