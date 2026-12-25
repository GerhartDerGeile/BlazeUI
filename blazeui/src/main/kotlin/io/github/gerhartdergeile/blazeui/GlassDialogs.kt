package io.github.gerhartdergeile.blazeui

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.calculateEndPadding
import androidx.compose.foundation.layout.calculateStartPadding
import androidx.compose.foundation.layout.asPaddingValues
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.imeAnimationTarget
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredWidth
import androidx.compose.foundation.layout.systemBars
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateMapOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.LayoutCoordinates
import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalLayoutDirection
import androidx.compose.ui.platform.LocalSoftwareKeyboardController
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.text
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** Role of an action in [BlazeMenu], [BlazeContextMenu], [BlazeAlert] or [BlazeActionSheet], as SwiftUI's `ButtonRole`. */
enum class BlazeActionRole {
    Default, Cancel, Destructive,
    /** SwiftUI's `ButtonRole.confirm` (iOS 26): in a toolbar the button becomes prominent. */
    Confirm,
}

/** One button of a [BlazeMenu], [BlazeContextMenu], [BlazeAlert] or [BlazeActionSheet]. */
data class BlazeAlertAction(
    val title: String,
    val modifier: Modifier = Modifier,
    val role: BlazeActionRole = BlazeActionRole.Default,
    val symbol: BlazeSymbol? = null,
    val onClick: () -> Unit,
) {
    constructor(title: String, modifier: Modifier = Modifier, role: BlazeActionRole = BlazeActionRole.Default, onClick: () -> Unit) :
        this(title, modifier, role, null, onClick)

    internal var picker: Boolean? = null
    internal var subtitle: String? = null
    internal var divided = false
    internal var enabled = true
    internal var loading = false
}

internal class DialogChoice(presented: Boolean) {
    var available by mutableStateOf(presented)
        private set

    fun choose(action: BlazeAlertAction, dismiss: () -> Unit): Boolean {
        if (!available) return false
        available = false
        action.onClick()
        dismiss()
        return true
    }
}

/**
 * One text field of a [BlazeAlert], as SwiftUI's `TextField`/`SecureField` inside the alert's actions builder: iOS
 * transfers it to the `UIAlertController`. [title] is the placeholder, [secure] masks like `SecureField`.
 */
data class BlazeAlertTextField(
    val title: String,
    val text: String,
    val onTextChange: (String) -> Unit,
    val secure: Boolean = false,
    val modifier: Modifier = Modifier,
)

/**
 * Alert as SwiftUI's `.alert`: a glass card over a dimmed screen. Lower level of [alert]: place it over the content,
 * filling the screen. A tapped action also calls [onDismiss].
 *
 * Touch. The button under the finger is marked at once; the finger may slide onto another one, in from the text or out;
 * letting go runs the marked button, next to it nothing happens. Reaching a button by sliding plays a selection tick. A
 * touch beside the card does nothing.
 *
 * When [textFields] are present (from `TextField`/`SecureField` in the actions builder), the first field takes focus
 * automatically and the card re-centres above the keyboard.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun BlazeAlert(presented: Boolean, onDismiss: () -> Unit, title: String, message: String,
    actions: List<BlazeAlertAction>, modifier: Modifier = Modifier, backdrop: GlassBackdrop = requireGlassBackdrop(LocalGlassBackdrop.current), dark: Boolean = isBlazeDark(),
    safeArea: PaddingValues = WindowInsets.systemBars.asPaddingValues(),
    textFields: List<BlazeAlertTextField> = emptyList()) {
    val fade = remember { GlassFade(522.35, 45.71, 522.35, 45.71) }
    val clock = rememberPresentationClock(presented, fade::open, fade::close, fade::settled)
    RegisterTintDimming(clock.shown) { fade.value(clock.now).toFloat().coerceIn(0f, 1f) }
    BlockHostedBackground(clock.shown)
    if (!clock.shown) return
    var own by remember { mutableStateOf<LayoutCoordinates?>(null) }
    var card by remember { mutableStateOf<LayoutCoordinates?>(null) }
    val d = LocalDensity.current.density
    val bold = blazeBoldText()
    val view = LocalView.current
    val scrub = remember { GlassScrub() }
    var marked by remember { mutableIntStateOf(-1) }
    var finger by remember { mutableStateOf<GlassFinger?>(null) }
    val buttons = remember { mutableStateMapOf<Int, LayoutCoordinates>() }
    val fields = remember { mutableStateMapOf<Int, LayoutCoordinates>() }
    val open by rememberUpdatedState(presented)
    val choice = remember(presented) { DialogChoice(presented) }
    val run by rememberUpdatedState { i: Int -> actions.getOrNull(i)?.let { choice.choose(it, onDismiss) } ?: false }
    fun buttonAt(p: Offset): Int {
        val c = card?.takeIf { it.isAttached } ?: return -1
        return buttons.entries.firstOrNull { (i, b) -> i in actions.indices && b.isAttached &&
            Rect(c.localPositionOf(b, Offset.Zero), Size(b.size.width.toFloat(), b.size.height.toFloat())).contains(p) }?.key ?: -1
    }
    fun inField(p: Offset): Boolean {
        val c = card?.takeIf { it.isAttached } ?: return false
        return fields.entries.any { (i, b) -> i in textFields.indices && b.isAttached &&
            Rect(c.localPositionOf(b, Offset.Zero), Size(b.size.width.toFloat(), b.size.height.toFloat())).contains(p) }
    }
    val fieldFocus = rememberBlazeFocusState<Boolean>(true)
    val keyboardController = LocalSoftwareKeyboardController.current
    LaunchedEffect(textFields.size) {
        if (textFields.isEmpty()) return@LaunchedEffect
        androidx.compose.runtime.withFrameNanos { }
        keyboardController?.show()
    }
    val touch = Modifier.pointerInput(actions.size, textFields.size) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            if (inField(down.position)) return@awaitEachGesture
            down.consume()
            fun mark(p: Offset, began: Boolean) {
                if (scrub.move(if (open) buttonAt(p) else -1, began)) view.performHapticFeedback(SELECTION_TICK)
                marked = scrub.marked
            }
            try {
                mark(down.position, true)
                val at = down.position / density
                if (open) finger = GlassFinger(at, at)
                while (true) {
                    val c = awaitPointerEvent().changes.firstOrNull { it.id == down.id }
                    if (c == null || (!c.pressed && c.isConsumed)) { scrub.end(); break }
                    c.consume()
                    if (c.pressed) finger = finger?.copy(now = c.position / density)
                    if (c.pressed) mark(c.position, false) else { val i = scrub.end(); if (i >= 0 && open) run(i); break }
                }
            } finally { scrub.end(); marked = -1; finger = null }
        }
    }
    fun scale() = if (fade.closing) 1f else (1.2 - 0.2 * fade.value(clock.now)).toFloat()
    fun alpha() = fade.value(clock.now).toFloat().coerceIn(0f, 1f)
    val imeTargetDp = if (textFields.isEmpty()) 0f else WindowInsets.imeAnimationTarget.getBottom(LocalDensity.current) / d
    val imeBottomDp by animateFloatAsState(imeTargetDp, spring(dampingRatio = 1f, stiffness = 522.35f), label = "alertIme")
    Box(Modifier.excludedFromBackdrop(backdrop).then(modifier).fillMaxSize()
        .hideCoveredContent(!choice.available).onGloballyPositioned { own = it }
        .drawBehind { drawRect(Color.Black.copy(alpha = alpha() * presentationDim(dark))) }
        .presentationTouch(Unit) { _, _, _ -> }) {
        val cardSize = card?.size
        val short = if (cardSize == null) ALERT_HEIGHT else minOf(cardSize.width, cardSize.height) / d
        val surface = rememberSurface(short, dark, 0.5f, GlassProfile.SHEET_CAPTURE_SCALE)
        val renderer = rememberGlassRenderer(surface.first, surface.second, 0, null)
        val cw = (cardSize?.width?.div(d) ?: ALERT_WIDTH).toDouble(); val ch = (cardSize?.height?.div(d) ?: ALERT_HEIGHT).toDouble()
        val press = remember(cw, ch) { GlassPressProfile.forSize(cw, ch) }
        val flexState = rememberGlassFlex(press, finger?.let { press.flexTargetForFinger(cw, ch, true, it.down.x.toDouble(), it.down.y.toDouble(),
            it.now.x.toDouble(), it.now.y.toDouble()) } ?: GlassFlex.IDENTITY, tracking = finger != null)
        val glow = rememberGlassGlow(press) { finger?.let { press.glowInput(cw, ch, it) } }
        val glowEffect = remember { GlassGlowEffect() }
        fun cardRect(): Rect? {
            val c = card?.takeIf { it.isAttached } ?: return null
            val o = own?.takeIf { it.isAttached } ?: return null
            val x = flexState.value
            val centre = o.localPositionOf(c, Offset.Zero) + Offset(c.size.width / 2f + x.driftX.toFloat() * d, c.size.height / 2f + x.driftY.toFloat() * d)
            val half = Size(c.size.width * scale() * x.scaleX.toFloat() / 2, c.size.height * scale() * x.scaleY.toFloat() / 2)
            return Rect(centre.x - half.width, centre.y - half.height, centre.x + half.width, centre.y + half.height)
        }
        Box(Modifier.fillMaxSize().graphicsLayer {
            this.alpha = alpha()
            val g = glow.value
            val r = if (g.visible) cardRect() else null
            val x = flexState.value; val s = scale()
            renderEffect = if (r == null) null else glowEffect.effect(g, press, minOf(cw, ch), r, ALERT_RADIUS * d * s, r.left to r.top,
                (d * s * x.scaleX.toFloat()) to (d * s * x.scaleY.toFloat()), x.scaleX.toFloat() to x.scaleY.toFloat(), littleGain = GlassGlowSpec.littleGain(dark))
        }.drawBehind {
            val r = cardRect() ?: return@drawBehind
            val s = scale(); val x = flexState.value
            renderer.setMaterial(surface.first.scaled(s, tiles = false), surface.second.scaled(s))
            drawPresentedGlass(backdrop, own, renderer, r, ALERT_RADIUS * d * s, dim = alpha() * presentationDim(dark),
                scaleX = x.scaleX.toFloat(), scaleY = x.scaleY.toFloat())
        }.padding(PaddingValues(
            start = safeArea.calculateStartPadding(LocalLayoutDirection.current),
            top = safeArea.calculateTopPadding(),
            end = safeArea.calculateEndPadding(LocalLayoutDirection.current),
            bottom = safeArea.calculateBottomPadding() + imeBottomDp.dp)), contentAlignment = Alignment.Center) {
            Column(Modifier.width(ALERT_WIDTH.dp).onGloballyPositioned { card = it }.then(touch)
                .graphicsLayer {
                    val s = scale(); val x = flexState.value
                    scaleX = s * x.scaleX.toFloat(); scaleY = s * x.scaleY.toFloat()
                    translationX = x.driftX.toFloat() * density; translationY = x.driftY.toFloat() * density
                }.padding(horizontal = ALERT_CARD_HORIZONTAL_PADDING.dp)) {
                Spacer(Modifier.height(22.dp))
                val titleOnly = message.isEmpty()
                VibrantText(title, (if (titleOnly) BlazeTextStyle.Body else BlazeTextStyle.Headline).textStyle(Color.Black, bold)
                    .copy(lineHeight = 20.33.sp), if (dark) 0.95f else 1f, dark,
                    (if (titleOnly) Modifier.align(Alignment.CenterHorizontally) else Modifier)
                        .padding(horizontal = 14.dp).semantics { text = AnnotatedString(title) })
                if (!titleOnly) {
                    Spacer(Modifier.height(7.67.dp))
                    VibrantText(message, BlazeTextStyle.Subheadline.textStyle(Color.Black, bold).copy(lineHeight = 18.sp), if (dark) 0.3f else 0.4f, dark,
                        Modifier.padding(horizontal = 14.dp).semantics { text = AnnotatedString(message) })
                }
                if (textFields.isEmpty()) {
                    Spacer(Modifier.height(20.33.dp))
                } else {
                    Spacer(Modifier.height(alertFieldTopGap(titleOnly).dp))
                    Column(Modifier.fillMaxWidth()) {
                        Spacer(Modifier.height(2.dp))
                        textFields.forEachIndexed { i, field ->
                            AlertTextField(field, dark, if (i == 0) fieldFocus else null,
                                Modifier.onGloballyPositioned { fields[i] = it })
                        }
                        Spacer(Modifier.height(2.dp))
                    }
                    Spacer(Modifier.height(16.dp))
                }
                if (actions.size <= 2) Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    actions.forEachIndexed { i, a -> AlertButton(a, marked == i, dark, bold, { run(i) }, Modifier.weight(1f).onGloballyPositioned { buttons[i] = it }) }
                } else Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    actions.forEachIndexed { i, a -> AlertButton(a, marked == i, dark, bold, { run(i) }, Modifier.fillMaxWidth().onGloballyPositioned { buttons[i] = it }) }
                }
                Spacer(Modifier.height(16.dp))
            }
        }
    }
}

private const val ALERT_WIDTH = 320f
private const val ALERT_HEIGHT = 152.33f
private const val ALERT_RADIUS = 34f
private const val ALERT_BUTTON_HEIGHT = 48f
private const val ALERT_BUTTON_RADIUS = 24f
private const val ALERT_CARD_HORIZONTAL_PADDING = 16f
private const val ALERT_FIELD_CARD_INSET = 15f
private const val ALERT_FIELD_WIDTH = 290f
private const val ALERT_FIELD_HEIGHT = 48f
private const val ALERT_FIELD_RADIUS = 24f
private const val ALERT_FIELD_TEXT_WIDTH = 260f

internal fun alertFieldWidthForColumn(columnWidth: Float): Float =
    if (columnWidth <= 0f) 0f
    else minOf(ALERT_FIELD_WIDTH, columnWidth + 2f * (ALERT_CARD_HORIZONTAL_PADDING - ALERT_FIELD_CARD_INSET))

internal fun alertFieldBlockHeight(fieldCount: Int): Float =
    if (fieldCount <= 0) 0f else 2f + ALERT_FIELD_HEIGHT * fieldCount + 2f

internal fun alertFieldTopGap(titleOnly: Boolean): Float = if (titleOnly) 16f else 16.33f

@Composable
private fun AlertTextField(field: BlazeAlertTextField, dark: Boolean, focus: BlazeFocusState<Boolean>?,
    modifier: Modifier) {
    BoxWithConstraints(Modifier.fillMaxWidth(), contentAlignment = Alignment.Center) {
        val width = alertFieldWidthForColumn(maxWidth.value).dp
        Box(modifier.requiredWidth(width).height(ALERT_FIELD_HEIGHT.dp)
            .drawBehind { drawVibrantRoundRect(Rect(Offset.Zero, size), ALERT_FIELD_RADIUS.dp.toPx(), fillAmount(dark), dark) },
            contentAlignment = Alignment.CenterStart) {
            CompositionLocalProvider(LocalBlazeContentColor provides if (dark) Color.White else Color.Black) {
                val fieldModifier = Modifier.padding(horizontal = 15.dp).width(ALERT_FIELD_TEXT_WIDTH.dp)
                    .then(field.modifier)
                    .then(if (focus != null) Modifier.focused(focus, true) else Modifier)
                if (field.secure) BlazeSecureField(field.title, field.text, field.onTextChange, fieldModifier)
                else BlazeTextField(field.title, field.text, field.onTextChange, fieldModifier)
            }
        }
    }
}

internal val SELECTION_TICK: Int get() = if (android.os.Build.VERSION.SDK_INT >= 34) android.view.HapticFeedbackConstants.SEGMENT_FREQUENT_TICK
    else android.view.HapticFeedbackConstants.CLOCK_TICK

@Composable
private fun AlertButton(action: BlazeAlertAction, pressed: Boolean, dark: Boolean, bold: Boolean, onRun: () -> Boolean, modifier: Modifier) {
    val fill by animateFloatAsState(if (pressed) 0.4f else 1f, tween(100, easing = CubicBezierEasing(0.42f, 0f, 0.58f, 1f)), label = "alertFill")
    Box(modifier.height(ALERT_BUTTON_HEIGHT.dp)
        .then(action.modifier)
        .semantics { role = Role.Button; onClick { onRun() } }
        .drawBehind { drawVibrantRoundRect(Rect(Offset.Zero, size), ALERT_BUTTON_RADIUS.dp.toPx(), fillAmount(dark) * fill, dark) },
        contentAlignment = Alignment.Center) {
        val textMod = Modifier.semantics { text = AnnotatedString(action.title) }
        if (action.role == BlazeActionRole.Destructive) {
            if (dark) VibrantMatrixText(action.title, mediumBody(bold), DESTRUCTIVE_MUL_DARK, DESTRUCTIVE_ADD_DARK, modifier = textMod)
            else VibrantMatrixText(action.title, mediumBody(bold), DESTRUCTIVE_MUL_LIGHT, DESTRUCTIVE_ADD_LIGHT, DESTRUCTIVE_SUB_LIGHT, textMod)
        } else {
            VibrantText(action.title, mediumBody(bold), if (dark) 0.95f else 1f, dark, textMod)
        }
    }
}

private val DESTRUCTIVE_MUL_LIGHT = Color(0.4128f, 0.29455f, 0.29693f)
private val DESTRUCTIVE_ADD_LIGHT = Color(0.5872f, 0f, 0f)
private val DESTRUCTIVE_SUB_LIGHT = Color(0f, 0.07498f, 0.06167f)
private val DESTRUCTIVE_MUL_DARK = Color(0.62647f, 0.62645f, 0.62652f)
private val DESTRUCTIVE_ADD_DARK = Color(1f, 0.2588f, 0.2706f)

private fun mediumBody(bold: Boolean): TextStyle {
    val weight = if (bold) 700 else 500
    return BlazeTextStyle.Body.textStyle(Color.Black, bold).copy(fontFamily = interFamily(weight, 17f), fontWeight = FontWeight(weight))
}

private fun popoverPlacement(own: LayoutCoordinates?, anchor: BlazeAnchor, body: androidx.compose.ui.unit.IntSize,
    d: Float): Triple<Rect, Offset, Boolean>? {
    val a = anchor.boundsIn(own) ?: return null
    val o = own ?: return null
    if (body.width == 0) return null
    val arrow = GlassArrow.HEIGHT * d
    val margin = 16f * d
    val above = a.top - arrow - body.height >= margin
    val x = (a.center.x - body.width / 2f).coerceIn(margin, maxOf(margin, o.size.width - body.width - margin))
    val y = if (above) a.top - arrow - body.height else a.bottom + arrow
    return Triple(Rect(Offset(x, y), Size(body.width.toFloat(), body.height.toFloat())), Offset(a.center.x, if (above) a.top else a.bottom), above)
}

/**
 * Popover as SwiftUI's `.popover`: glass with a pointer at its [anchor]. Lower level of [popover]: place it over the
 * content, filling the screen; a touch outside dismisses it.
 */
@Composable
fun BlazePopover(presented: Boolean, onDismiss: () -> Unit, anchor: BlazeAnchor,
    modifier: Modifier = Modifier, backdrop: GlassBackdrop = requireGlassBackdrop(LocalGlassBackdrop.current), dark: Boolean = isBlazeDark(), content: @Composable () -> Unit) {
    val fade = remember { GlassFade(331.901, 29.149, 283.973, 28.648) }
    val clock = rememberPresentationClock(presented, fade::open, fade::close, fade::settled)
    RegisterTintDimming(clock.shown) { fade.value(clock.now).toFloat().coerceIn(0f, 1f) }
    BlockHostedBackground(clock.shown)
    if (!clock.shown) return
    val open by rememberUpdatedState(presented)
    val actions = remember { PresentationActions { open } }
    var own by remember { mutableStateOf<LayoutCoordinates?>(null) }
    var body by remember { mutableStateOf(androidx.compose.ui.unit.IntSize.Zero) }
    val d = LocalDensity.current.density
    val arrow = GlassArrow.HEIGHT * d
    fun place() = popoverPlacement(own, anchor, body, d)
    fun scale() = (0.01 + 0.99 * fade.value(clock.now)).toFloat()
    val dismiss by rememberUpdatedState(onDismiss)
    val touch = if (!presented) Modifier else Modifier.outsideTap(Unit, { place()?.first?.contains(it) == true }) { dismiss() }
    Box(Modifier.excludedFromBackdrop(backdrop).then(modifier).fillMaxSize()
        .hideCoveredContent(!presented).onGloballyPositioned { own = it }.then(touch)) {
        val short = if (body.width == 0) 81.083f else minOf(body.width.toFloat(), body.height + arrow) / d
        val surface = rememberSurface(short, dark, 0f, 0.5f)
        val renderer = rememberGlassRenderer(surface.first, surface.second, 0, null)
        Box(Modifier.fillMaxSize().graphicsLayer { alpha = fade.value(clock.now).toFloat().coerceIn(0f, 1f) }.drawBehind {
            val (r, tip, above) = place() ?: return@drawBehind
            val s = scale()
            fun at(p: Offset) = tip + (p - tip) * s
            renderer.setMaterial(surface.first.scaled(s), surface.second.scaled(s), tiles = true)
            drawPresentedGlass(backdrop, own, renderer, Rect(at(r.topLeft), at(r.bottomRight)), minOf(POPOVER_RADIUS, r.height / 2 / d * POPOVER_CORNER_SHARE) * d * s,
                arrow = GlassArrow(tip, above, s), windowed = true)
        }) {
            Box(Modifier.layout { measurable, _ ->
                val p = measurable.measure(androidx.compose.ui.unit.Constraints())
                body = androidx.compose.ui.unit.IntSize(p.width, p.height)
                layout(p.width, p.height) {
                    p.placeWithLayer(0, 0) {
                        val (r, tip, _) = place() ?: run { alpha = 0f; return@placeWithLayer }
                        val s = scale()
                        transformOrigin = TransformOrigin(0f, 0f)
                        scaleX = s; scaleY = s
                        translationX = tip.x + (r.left - tip.x) * s; translationY = tip.y + (r.top - tip.y) * s
                    }
                }
            }) {
                CompositionLocalProvider(LocalBlazeContentColor provides if (dark) Color.White else Color.Black,
                    LocalPresentationActions provides actions) { content() }
            }
        }
    }
}

/**
 * Actions with [BlazeActionRole.Cancel] are omitted inside the popover; tapping outside dismisses it. Touch scrubbing
 * across buttons follows [BlazeAlert]. Lower level of [confirmationDialog]: place it over the content, filling the
 * screen.
 */
@Composable
fun BlazeActionSheet(presented: Boolean, onDismiss: () -> Unit, anchor: BlazeAnchor,
    actions: List<BlazeAlertAction>, modifier: Modifier = Modifier, backdrop: GlassBackdrop = requireGlassBackdrop(LocalGlassBackdrop.current), title: String? = null, message: String? = null,
    dark: Boolean = isBlazeDark()) {
    val fade = remember { GlassFade(331.901, 29.149, 283.973, 28.648) }
    val clock = rememberPresentationClock(presented, fade::open, fade::close, fade::settled)
    RegisterTintDimming(clock.shown) { fade.value(clock.now).toFloat().coerceIn(0f, 1f) }
    BlockHostedBackground(clock.shown)
    if (!clock.shown) return
    val visibleActions = remember(actions) { actions.filter { it.role != BlazeActionRole.Cancel } }
    var own by remember { mutableStateOf<LayoutCoordinates?>(null) }
    var body by remember { mutableStateOf(androidx.compose.ui.unit.IntSize.Zero) }
    val d = LocalDensity.current.density
    val bold = blazeBoldText()
    val view = LocalView.current
    val arrow = GlassArrow.HEIGHT * d
    val scrub = remember { GlassScrub() }
    var marked by remember { mutableIntStateOf(-1) }
    val buttons = remember { mutableStateMapOf<Int, LayoutCoordinates>() }
    val open by rememberUpdatedState(presented)
    val dismiss by rememberUpdatedState(onDismiss)
    val choice = remember(presented) { DialogChoice(presented) }
    val run by rememberUpdatedState { i: Int -> visibleActions.getOrNull(i)?.let { choice.choose(it, dismiss) } ?: false }
    fun place() = popoverPlacement(own, anchor, body, d)
    fun scale() = (0.01 + 0.99 * fade.value(clock.now)).toFloat()
    fun buttonAt(p: Offset): Int {
        val o = own?.takeIf { it.isAttached } ?: return -1
        return buttons.entries.firstOrNull { (i, b) -> i in visibleActions.indices && b.isAttached &&
            Rect(o.localPositionOf(b, Offset.Zero), Size(b.size.width.toFloat(), b.size.height.toFloat())).contains(p) }?.key ?: -1
    }
    val touch = if (!presented) Modifier else Modifier.pointerInput(visibleActions.size) {
        awaitEachGesture {
            val down = awaitFirstDown(requireUnconsumed = false)
            down.consume()
            val inside = place()?.first?.contains(down.position) == true
            var tap = !inside
            fun mark(p: Offset, began: Boolean) {
                if (scrub.move(if (open) buttonAt(p) else -1, began)) view.performHapticFeedback(SELECTION_TICK)
                marked = scrub.marked
            }
            try {
                if (inside) mark(down.position, true)
                while (true) {
                    val c = awaitPointerEvent().changes.firstOrNull { it.id == down.id }
                    if (c == null || (!c.pressed && c.isConsumed)) { scrub.end(); break }
                    c.consume()
                    if (tap && (c.position - down.position).getDistance() > GlassTap.MOVEMENT * density) tap = false
                    if (c.pressed) {
                        if (inside) mark(c.position, false)
                    } else {
                        if (inside) { val i = scrub.end(); if (i >= 0 && open) run(i) }
                        else if (tap && open && c.uptimeMillis - down.uptimeMillis <= GlassTap.DURATION_MS) dismiss()
                        break
                    }
                }
            } finally { scrub.end(); marked = -1 }
        }
    }
    Box(Modifier.excludedFromBackdrop(backdrop).then(modifier).fillMaxSize()
        .hideCoveredContent(!choice.available).onGloballyPositioned { own = it }.then(touch)) {
        val short = if (body.width == 0) ACTION_SHEET_WIDTH else minOf(body.width.toFloat(), body.height + arrow) / d
        val surface = rememberSurface(short, dark, 0f, GlassProfile.SHEET_CAPTURE_SCALE)
        val renderer = rememberGlassRenderer(surface.first, surface.second, 0, null)
        Box(Modifier.fillMaxSize().graphicsLayer { alpha = fade.value(clock.now).toFloat().coerceIn(0f, 1f) }.drawBehind {
            val (r, tip, above) = place() ?: return@drawBehind
            val s = scale()
            fun at(p: Offset) = tip + (p - tip) * s
            renderer.setMaterial(surface.first.scaled(s), surface.second.scaled(s), tiles = true)
            drawPresentedGlass(backdrop, own, renderer, Rect(at(r.topLeft), at(r.bottomRight)),
                minOf(POPOVER_RADIUS, r.height / 2 / d * POPOVER_CORNER_SHARE) * d * s,
                arrow = GlassArrow(tip, above, s), windowed = true)
        }) {
            Box(Modifier.layout { measurable, _ ->
                val p = measurable.measure(androidx.compose.ui.unit.Constraints())
                body = androidx.compose.ui.unit.IntSize(p.width, p.height)
                layout(p.width, p.height) {
                    p.placeWithLayer(0, 0) {
                        val (r, tip, _) = place() ?: run { alpha = 0f; return@placeWithLayer }
                        val s = scale()
                        transformOrigin = TransformOrigin(0f, 0f)
                        scaleX = s; scaleY = s
                        translationX = tip.x + (r.left - tip.x) * s; translationY = tip.y + (r.top - tip.y) * s
                    }
                }
            }) {
                Column(Modifier.width(ACTION_SHEET_WIDTH.dp).padding(horizontal = 16.dp)) {
                    val hasHeader = !title.isNullOrEmpty() || !message.isNullOrEmpty()
                    if (hasHeader) {
                        Spacer(Modifier.height(22.dp))
                        if (!title.isNullOrEmpty()) {
                            VibrantText(title, BlazeTextStyle.Headline.textStyle(Color.Black, bold).copy(lineHeight = 20.33.sp),
                                if (dark) 0.95f else 1f, dark, Modifier.padding(horizontal = 14.dp).semantics { text = AnnotatedString(title) })
                        }
                        if (!title.isNullOrEmpty() && !message.isNullOrEmpty()) Spacer(Modifier.height(7.67.dp))
                        if (!message.isNullOrEmpty()) {
                            VibrantText(message, BlazeTextStyle.Subheadline.textStyle(Color.Black, bold).copy(lineHeight = 19.sp),
                                if (dark) 0.3f else 0.4f, dark, Modifier.padding(horizontal = 14.dp).semantics { text = AnnotatedString(message) })
                        }
                        Spacer(Modifier.height(20.33.dp))
                    } else {
                        Spacer(Modifier.height(16.dp))
                    }
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        visibleActions.forEachIndexed { i, a ->
                            AlertButton(a, marked == i, dark, bold, { run(i) },
                                Modifier.fillMaxWidth().onGloballyPositioned { buttons[i] = it })
                        }
                    }
                    Spacer(Modifier.height(16.dp))
                }
            }
        }
    }
}

private const val ACTION_SHEET_WIDTH = 240f
private const val POPOVER_RADIUS = 34f
private const val POPOVER_CORNER_SHARE = 0.76f

@Composable
private fun rememberSurface(shortSideDp: Float, dark: Boolean, ovalization: Float, captureScale: Float): Pair<GlassProfile, GlassOptics> =
    remember(shortSideDp, dark, ovalization, captureScale) { GlassProfile.surface(shortSideDp, dark, ovalization, captureScale) to GlassOptics.surface(shortSideDp, dark) }
