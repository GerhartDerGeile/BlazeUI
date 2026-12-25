package io.github.gerhartdergeile.blazeui

import android.graphics.BlurMaskFilter
import android.graphics.RenderEffect
import android.graphics.RuntimeShader
import android.graphics.Shader
import android.provider.Settings
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.absoluteOffset
import androidx.compose.foundation.layout.displayCutout
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.imeAnimationTarget
import androidx.compose.foundation.layout.navigationBarsIgnoringVisibility
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsIgnoringVisibility
import androidx.compose.foundation.layout.union
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.BlurEffect
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.LinearGradientShader
import androidx.compose.ui.graphics.Outline
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.Shape
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.TileMode
import androidx.compose.ui.graphics.TransformOrigin
import androidx.compose.ui.graphics.asComposeRenderEffect
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.layer.CompositingStrategy
import androidx.compose.ui.graphics.layer.GraphicsLayer
import androidx.compose.ui.graphics.layer.drawLayer
import androidx.compose.ui.graphics.rememberGraphicsLayer
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.PointerInputScope
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.input.pointer.util.VelocityTracker
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.util.lerp
import kotlin.math.abs
import kotlin.math.ceil
import kotlin.math.cos
import kotlin.math.floor
import kotlin.math.roundToInt
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.filterNotNull
import kotlinx.coroutines.flow.first
import kotlinx.coroutines.launch

/**
 * Shown while [isPresented]; a push upwards, a tap beside it or the system's back asks to close it
 * ([onDismissRequest]).
 *
 * With [onPresentRequest] the island rests at the top edge and a finger pulls it open; without it, it only appears while
 * [isPresented]. What to do with the text is up to the app: [onSubmit] gets it when the keyboard's search key is pressed.
 * With [onMicrophone] a microphone stands at the end of the field. Without [content] there is no second surface.
 *
 * [phase] turns the field into a bubble that listens, with a wave of light, or thinks, with turning dots. [voiceLevel] is
 * how loud the voice is, 0 to 1; it is read in every frame while the island listens. The island records nothing itself.
 *
 * In the phase [BlazeSigiPhase.Answer] it shows the last answer of [messages]. A finger pulls it down, or a tap opens it, to
 * a window with the whole conversation, whose field again uses [text] and [onSubmit]; [onAdd] puts a plus before it. With
 * [onExpand] a button makes the window as large as the screen and hands over: show a page with [BlazeSigiChat] there.
 *
 * ```
 * BlazeSigiIsland(isPresented = open, onDismissRequest = { open = false }, onPresentRequest = { open = true },
 *     text = question, onTextChange = { question = it }, onSubmit = { ask(it) }) {
 *     BlazeText(answer)
 * }
 * ```
 *
 * SwiftUI has no view for it: the island belongs to iOS. It needs a [BlazeUI] host like every presentation and covers
 * it.
 */
@Composable
fun BlazeSigiIsland(isPresented: Boolean, onDismissRequest: () -> Unit, text: String, onTextChange: (String) -> Unit,
    onPresentRequest: (() -> Unit)? = null, prompt: String = stringResource(R.string.blazeui_island_prompt),
    onSubmit: ((String) -> Unit)? = null, onMicrophone: (() -> Unit)? = null, phase: BlazeSigiPhase = BlazeSigiPhase.Search,
    voiceLevel: () -> Float = { 0f }, messages: List<BlazeSigiMessage> = emptyList(), onAdd: (() -> Unit)? = null, onExpand: (() -> Unit)? = null,
    content: (@Composable () -> Unit)? = null) {
    val state = remember { SigiIslandState() }
    SideEffect { state.voiceLevel = voiceLevel; state.wanted = phase }
    val present by rememberUpdatedState(onPresentRequest)
    val dismiss by rememberUpdatedState(onDismissRequest)
    val presented by rememberUpdatedState(isPresented)
    LaunchedEffect(state) { state.runFrames() }
    LaunchedEffect(isPresented, phase) { state.goTo(isPresented) }
    val resolver = LocalContext.current.contentResolver
    LaunchedEffect(state) { state.runLight { Settings.Global.getFloat(resolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f } }
    LaunchedEffect(state) {
        while (true) {
            val open = snapshotFlow { state.decided }.filterNotNull().first()
            state.decided = null
            if (open != presented) { if (open) present?.invoke() else dismiss() }
            repeat(2) { withFrameNanos { } }
            if (state.decided == null) state.goTo(presented)
        }
    }
    val host = LocalGlassPresentationHost.current
    val pulls = onPresentRequest != null
    DisposableEffect(host, pulls, state) {
        if (pulls) host?.islandPull = state
        onDispose { if (host?.islandPull === state) host.islandPull = null }
    }
    if (!pulls && !state.shown) return
    HostedPresentation {
        BlockHostedBackground(blocked = state.shown)
        RegisterPresenting(state.shown)
        SigiIslandScreen(state, interactive = isPresented && state.shown, phase, text, onTextChange, prompt, onSubmit, onMicrophone,
            onPresentRequest, onDismissRequest, messages, onAdd, onExpand, content)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun SigiIslandScreen(state: SigiIslandState, interactive: Boolean, phase: BlazeSigiPhase, text: String, onTextChange: (String) -> Unit, prompt: String,
    onSubmit: ((String) -> Unit)?, onMicrophone: (() -> Unit)?, onPresentRequest: (() -> Unit)?, onDismissRequest: () -> Unit,
    messages: List<BlazeSigiMessage>, onAdd: (() -> Unit)?, onExpand: (() -> Unit)?, content: (@Composable () -> Unit)?) {
    val density = LocalDensity.current
    val shown = state.shown
    val live by rememberUpdatedState(interactive)
    GlassBackHandler(shown) { if (live) onDismissRequest() }
    if (shown) HidesStatusBar()
    val pillTop = islandTop()
    val own = rememberGlassBackdrop()
    val scope = rememberCoroutineScope()
    BoxWithConstraints(Modifier.fillMaxSize().graphicsLayer { alpha = state.fade }.then(if (!shown) Modifier else Modifier
        .pointerInput(state) { detectTapGestures { if (live) onDismissRequest() } }
        .pointerInput(state) { sigiIslandPan(state) { live } }
        .pointerInput(state) { sigiIslandPan(state, PointerEventPass.Initial) {
            val rest = state.layout?.island(state.frame)
            live && state.window && rest != null && it.y > (rest.bottom - 19f) * this.density } })) {
        val layout = remember(maxWidth, maxHeight, pillTop) { SigiIslandLayout(maxWidth.value, pillTop, maxHeight.value) }
        SideEffect { state.layout = layout }
        if (!shown) {
            val open = stringResource(R.string.blazeui_island_open)
            val pill = layout.island(SigiIslandFrame.CLOSED)
            Box(Modifier.absoluteOffset(pill.left.dp, pill.top.dp).size(pill.width.dp, pill.height.dp)
                .semantics { contentDescription = open; role = Role.Button; if (onPresentRequest != null) onClick { onPresentRequest(); true } }
                .drawBehind { drawPath(continuousRectPath(size, size.height / 2f, size.height / 2f), Color.Black) })
            return@BoxWithConstraints
        }
        var card by remember { mutableStateOf(IntSize.Zero) }
        val bottom = with(density) { maxOf(WindowInsets.ime.getBottom(this), WindowInsets.navigationBarsIgnoringVisibility.getBottom(this)).toDp() }
        val most = maxHeight - bottom - (layout.cardTop(SigiIslandFrame.OPEN) + SigiIslandLayout.MARGIN).dp
        val room = content != null && most - state.written.dp >= (2 * SigiIslandLayout.CARD_RADIUS).dp
        val lines = 1 + ((maxHeight - bottom).value - SigiIslandLayout.SEARCH_HEIGHT - 2 * SigiIslandLayout.MARGIN)
            .div(SigiIslandLayout.LINE).toInt().coerceAtLeast(0)
        SigiIslandGlass(state, layout, own) { if (room) card else IntSize.Zero }
        CompositionLocalProvider(LocalBlazeDark provides true, LocalBlazeContentColor provides Color.White) {
            val blurs = remember(density) { SigiBlurs(density.density) }
            if (room) {
                Box(Modifier.width(layout.searchWidth.dp).heightIn(max = (most - state.written.dp).coerceAtLeast(0.dp)).onSizeChanged { card = it }
                    .graphicsLayer {
                        val f = state.frame; val w = layout.cardWidth(f); val s = w / layout.searchWidth
                        transformOrigin = TransformOrigin(0f, 0f)
                        scaleX = s; scaleY = s
                        translationX = (layout.width - w) / 2f * this.density; translationY = layout.cardTop(f) * this.density
                        alpha = f.card
                        renderEffect = blurs[10f * (1f - f.glass)]
                        shape = GlassContinuousShape(SigiIslandLayout.CARD_RADIUS, SigiIslandLayout.CARD_RADIUS); clip = true
                    }
                    .pointerInput(Unit) { detectTapGestures { } }) {
                    Box(Modifier.fillMaxWidth().padding(16.dp)) { content() }
                }
            }
            Box(Modifier.size(layout.searchWidth.dp, (SigiIslandLayout.SEARCH_HEIGHT + state.written).dp).graphicsLayer {
                val f = state.frame; val r = layout.island(f)
                transformOrigin = TransformOrigin(0f, 0f)
                scaleX = r.width / layout.searchWidth; scaleY = (r.height - f.typed) / SigiIslandLayout.SEARCH_HEIGHT
                translationX = r.left * this.density; translationY = r.top * this.density
                alpha = f.glass * (1f - f.talk.coerceIn(0f, 1f)) * (1f - f.answer)
                renderEffect = blurs[13.33f * f.textBlur]
            }) { SigiIslandField(state, interactive && phase == BlazeSigiPhase.Search, text, onTextChange, prompt, onSubmit, onMicrophone, lines) }
            if (phase == BlazeSigiPhase.Answer || state.window) SigiIslandAnswer(state, layout, messages)
            if (state.window && !state.emptied) {
                val keyboard = with(density) { WindowInsets.imeAnimationTarget.getBottom(this).toDp() }
                val tall = minOf(maxHeight * SigiIslandLayout.WINDOW_SHARE, maxHeight - keyboard - (2 * SigiIslandLayout.WINDOW_MARGIN).dp).coerceAtLeast(160.dp)
                LaunchedEffect(tall) { state.fitWindow(tall.value) }
                SigiIslandWindow(state, layout, tall, own, messages, phase == BlazeSigiPhase.Thinking, interactive, text, onTextChange,
                    if (prompt == stringResource(R.string.blazeui_island_prompt)) stringResource(R.string.blazeui_chat_prompt) else prompt, onSubmit, onAdd, onMicrophone,
                    onExpand?.let { expand -> { scope.launch { state.expand(expand); if (live) onDismissRequest() } } })
            }
            if (phase.talks && !state.window) {
                val now = stringResource(if (phase == BlazeSigiPhase.Listening) R.string.blazeui_island_listening else R.string.blazeui_island_thinking)
                val place = layout.island(SigiIslandFrame(1f, 0f, 1f, 0f, 0f, 1f, 1f, if (phase == BlazeSigiPhase.Listening) 0f else 1f))
                Box(Modifier.absoluteOffset(place.left.dp, place.top.dp).size(place.width.dp, place.height.dp)
                    .semantics { contentDescription = now; liveRegion = LiveRegionMode.Polite }.pointerInput(Unit) { detectTapGestures { } })
            }
        }
    }
}

@Composable
private fun islandTop(): Float {
    val view = LocalView.current
    val density = LocalDensity.current
    WindowInsets.displayCutout.getTop(density)
    val hole = view.rootWindowInsets?.displayCutout?.boundingRectTop
    val middle = view.rootView.width / 2f
    if (hole == null || hole.isEmpty || abs(hole.exactCenterX() - middle) > SigiIslandLayout.PILL_WIDTH / 2f * density.density) return 14f
    return (hole.exactCenterY() / density.density - SigiIslandLayout.PILL_HEIGHT / 2f).coerceAtLeast(4f)
}

@Composable
private fun HidesStatusBar() {
    if (!LocalGlassManageSystemBars.current || isCompactHeight()) return
    val view = LocalView.current
    if (view.isInEditMode) return
    DisposableEffect(view) {
        val bars = view.windowInsetsController
        bars?.hide(android.view.WindowInsets.Type.statusBars())
        onDispose { bars?.show(android.view.WindowInsets.Type.statusBars()) }
    }
}

private class SigiBlurs(private val density: Float) {
    private val kept = HashMap<Int, androidx.compose.ui.graphics.RenderEffect>()
    operator fun get(sigma: Float): androidx.compose.ui.graphics.RenderEffect? {
        val step = (sigma * 4).roundToInt()
        val r = (step / 4f * density - 0.5f) / 0.57735026f
        return if (step <= 0 || r <= 0f) null else kept.getOrPut(step) { RenderEffect.createBlurEffect(r, r, Shader.TileMode.DECAL).asComposeRenderEffect() }
    }
}

@Composable
private fun SigiIslandGlass(state: SigiIslandState, layout: SigiIslandLayout, own: GlassBackdrop, card: () -> IntSize) {
    val backdrop = requireGlassBackdrop(LocalGlassBackdrop.current)
    val drawn = rememberGraphicsLayer()
    val foot = rememberGraphicsLayer()
    val materials = remember { SigiIslandMaterials() }
    val island = rememberGlassRenderer(materials.profile, materials.optics, 0, null)
    val light = remember { SigiLight() }
    val below = rememberGlassRenderer(SIGI_CARD_PROFILE, SIGI_CARD_OPTICS, 0, null)
    val glassLayer = remember { Paint() }
    fun DrawScope.paint(above: ((Rect, Rect, Float) -> Unit)? = null) {
        val f = state.frame
        val d = density
        val natural = card()
        if (f.card > 0f && natural.height > 0) {
            val w = layout.cardWidth(f); val s = w / layout.searchWidth
            val rect = Rect(Offset((layout.width - w) / 2f * d, layout.cardTop(f) * d), Size(w * d, natural.height * s))
            val radius = SigiIslandLayout.CARD_RADIUS * s * d
            glassLayer.alpha = f.card
            drawIntoCanvas { canvas ->
                val reach = 100f * d
                if (f.card < 1f) canvas.saveLayer(rect.inflate(reach), glassLayer)
                below.draw(this, backdrop.layer, rect, minOf(radius, rect.minDimension / 2f), reserve = Size(layout.searchWidth * d, natural.height.toFloat()))
                translate(rect.left, rect.top) {
                    clipPath(continuousRectPath(rect.size, minOf(radius, rect.height / 2f), minOf(radius, rect.height / 2f))) {
                        drawRect(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.4f), Color.Black.copy(alpha = 0.1f)), 0f, rect.height), size = rect.size)
                    }
                }
                if (f.card < 1f) canvas.restore()
            }
        }
        val seconds = if (f.talk > 0f) state.clock else 0.0
        fun Rect.px() = Rect(left * d, top * d, right * d, bottom * d)
        val shape = layout.breathing(f, seconds).px()
        val radius = layout.radius(f) * d
        materials.set(f)
        island.setMaterial(materials.profile, materials.optics)
        val box = layout.light(f).px()
        val b = layout.black(f)
        val room = if (f.full <= 0f) layout.height * WINDOW_ROOM else layout.height
        val softness = layout.blackSoftness(f) * d; val dark = Rect(b.left * d, b.top * d, b.right * d, b.bottom * d)
        val whole = size
        fun DrawScope.glass() = island.draw(this, backdrop.layer, shape, if (f.grown > 0f || f.typed > 0f) radius else shape.height / 2f,
            reserve = if (f.grown > 0f) Size(layout.width * d, room * d) else Size(layout.searchWidth * d, (SIGI_TALLEST + state.written) * d),
            viewport = whole, rimLight = f.glass,
            shade = GlassShade(dark, softness, cover = 1f - f.glass),
            union = if (f.softness <= 1f) null else GlassShapeUnion(shape, shape.height / 2f, smoothnessDp = 0f, softnessDp = f.softness),
            reflection = if (f.dots || f.light <= 0f) null else SigiLight.reflection(box, seconds, state.voice, f, d))
        val solid = if (above != null) sigiSolidBlack(shape, dark, softness, radius, d) else null
        if (solid == null) { glass(); above?.invoke(Rect.Zero, shape, radius) } else {
            foot.compositingStrategy = CompositingStrategy.Offscreen
            foot.record(Density(d, fontScale), layoutDirection, IntSize(whole.width.toInt(), (SIGI_FOOT * d).toInt())) { translate(0f, -solid.bottom) { glass() } }
            clipRect(0f, 0f, whole.width, solid.top) { glass() }
            clipRect(0f, solid.top, solid.left, solid.bottom) { glass() }
            clipRect(solid.right, solid.top, whole.width, solid.bottom) { glass() }
            drawRect(Color.Black, solid.topLeft, solid.size)
            translate(0f, solid.bottom) { drawLayer(foot) }
            above?.invoke(solid, shape, radius)
        }
        if (f.light > 0f && f.resolved > 0f) translate(shape.left, shape.top) {
            clipPath(continuousRectPath(shape.size, shape.height / 2f, shape.height / 2f)) {
                translate(-shape.left, -shape.top) {
                    if (f.dots) light.drawDots(this, box.center, seconds, f)
                    else light.drawWave(this, shape, box, layout.cover(f).px(), seconds, state.voice, f)
                }
            }
        }
    }
    Box(Modifier.fillMaxSize().drawBehind {
        if (backdrop.size == IntSize.Zero) return@drawBehind
        if (state.frame.window <= 0f) { paint(); return@drawBehind }
        val whole = IntSize(size.width.toInt(), size.height.toInt()); val explicit = Density(density, fontScale)
        own.coordinates = backdrop.coordinates; own.size = backdrop.size
        val split = state.frame.light <= 0f && state.frame.card <= 0f
        if (split) paint { solid, shape, radius ->
            own.layer.record(explicit, layoutDirection, whole) {
                drawLayer(backdrop.layer)
                if (solid.isEmpty) return@record
                clipRect(0f, 0f, size.width, solid.bottom) { translate(shape.left, shape.top) { drawPath(continuousRectPath(shape.size, radius, radius), Color.Black) } }
                translate(0f, solid.bottom) { drawLayer(foot) }
            }
        } else {
            drawn.compositingStrategy = CompositingStrategy.Offscreen
            drawn.record(explicit, layoutDirection, whole) { paint() }
            drawLayer(drawn)
            own.layer.record(explicit, layoutDirection, whole) { drawLayer(backdrop.layer); drawLayer(drawn) }
        }
    })
}

internal fun sigiSolidBlack(shape: Rect, dark: Rect, softness: Float, radius: Float, density: Float): Rect? {
    val edge = 24f * density
    val solid = Rect(ceil(maxOf(shape.left + edge, dark.left + 3f * softness)), ceil(maxOf(shape.top + maxOf(edge, radius), dark.top + 3f * softness)),
        floor(minOf(shape.right - edge, dark.right - 3f * softness)), floor(minOf(shape.bottom - maxOf(edge, radius), dark.bottom - 3f * softness)))
    return solid.takeIf { it.width > edge && it.height > edge && it.bottom + (SIGI_FOOT - 95f) * density > shape.bottom }
}

private const val SIGI_FOOT = 300f

private const val WINDOW_ROOM = SigiIslandLayout.WINDOW_SHARE + 0.04f

private class SigiIslandMaterials {
    private var at = Triple(64, 0, 0)
    var profile = sigiIslandProfile(1f); private set
    var optics = SIGI_ISLAND_OPTICS; private set

    fun set(f: SigiIslandFrame) {
        fun step(x: Float) = (x.coerceIn(0f, 1f) * 64).roundToInt()
        val window = (f.grown / 60f).coerceIn(0f, 1f)
        val next = Triple(step(f.glass * (1f - 0.375f * window)), step(maxOf(f.talk, window)), step(if (window > 0f) 1f else f.think))
        if (next == at) return
        at = next
        profile = sigiIslandProfile(next.first / 64f, next.second / 64f, next.third / 64f)
        optics = sigiIslandOptics(next.second / 64f, next.third / 64f)
    }
}

private const val SIGI_TALLEST = 166f

internal fun sigiIslandProfile(ring: Float, talk: Float = 0f, think: Float = 0f): GlassProfile = GlassProfile.clear(SigiIslandLayout.SEARCH_HEIGHT).copy(
    refractionOpacity = 1f,
    blurDistances = listOf(-60f, 1f, 1f, 1f), blurOpacities = listOf(0f, 0f, 0f, 0f),
    lowLevelSharp = true, interiorSpreadTexels = 0f,
    faceBlack = of(0.1f, 0f, 0.1f, talk, think), faceWhite = 1f, faceSaturation = of(1f, 1f, 1.2f, talk, think), faceFill = listOf(0f, 0f, 0f, 0f), faceMaxLuma = 1f,
    ringShadowOpacity = of(0.25f, 0.4f, 0.4f, talk, think) * ring, ringShadowRadius = of(16f, 16f, 21.3333f, talk, think),
    ringShadowStroke = of(9.3333f, 9.3333f, 5.3333f, talk, think), ringShadowMask = -1f, ringShadowOffsetY = of(23.3333f, 23.3333f, 16f, talk, think),
    rimKeyPart = 0f, rimKeySpread = (Math.PI / 2).toFloat(),
    rimMatrix = listOf(1.263f, 0.045f, 0.005f, 0.25f, 0.013f, 1.295f, 0.005f, 0.25f, 0.013f, 0.045f, 1.255f, 0.25f),
    gradientOvalization = 0.5f,
)

internal val SIGI_ISLAND_OPTICS = GlassOptics(innerAmount = -80f, innerHeight = 16.6667f, outerAmount = 0f, outerHeight = 0.25f,
    highlightAngle = 90f, highlightHeight = 1f, highlightSpread = cos(1.0471976f), highlightAmount = 1f / 0.5f - 2f, highlightOffset = 0f, highlightBias = -0.6f)

internal fun sigiIslandOptics(talk: Float, think: Float) = if (talk == 0f) SIGI_ISLAND_OPTICS else SIGI_ISLAND_OPTICS.copy(
    innerAmount = of(-80f, -80f, -25.5f, talk, think), innerHeight = of(16.6667f, 16.6667f, 13.6667f, talk, think),
    highlightHeight = of(1f, 1.5f, 1f, talk, think), highlightSpread = cos(of(1.0471976f, 0.8726646f, 1.0471976f, talk, think)),
    highlightBias = of(-0.6f, -0.35f, -0.6f, talk, think))

private fun of(search: Float, listening: Float, thinking: Float, talk: Float, think: Float) = lerp(search, lerp(listening, thinking, think), talk)

internal val SIGI_CARD_PROFILE = run {
    fun sigma(radius: Float) = 1.72f * radius
    val edge = 0.6f; val middle = 2.5f
    GlassProfile.clear(158f).copy(
        refractionOpacity = 1f,
        blurRadius = 5f, blurDistances = listOf(-60f, -1f, 0f, 0f), blurOpacities = listOf(0.5f, 0f, 0f, 0.5f),
        fillBlurRadius = 16f, fillLightenOpacity = 0f, fillDarkenOpacity = 0f, fillNormalOpacity = 0.5f,
        atlasSigmasDp = listOf(sigma(edge), sigma(middle), sigma(16f)).map { it / 0.57735026f }, atlasLevels = listOf(edge, middle), interiorSpreadTexels = 0f,
        faceBlack = 0.1f, faceWhite = 1f, faceSaturation = 1f, faceFill = listOf(1f, 1f, 1f, 0f), faceMaxLuma = 0.75f,
        ringShadowOpacity = 0.2f, ringShadowRadius = 5f, ringShadowStroke = 4f, ringShadowMask = 0.5f, ringShadowOffsetY = 12f,
        shadowOpacity = 0.25f, shadowRadius = 24f, shadowFaceOpacity = 1f, shadowOffsetY = 24f,
        rimKeySpread = (Math.PI / 2).toFloat(),
        rimMatrix = listOf(1.487f, -0.045f, -0.004f, 0.125f, -0.013f, 1.455f, -0.005f, 0.125f, -0.013f, -0.045f, 1.495f, 0.125f),
        gradientOvalization = 0.5f,
    )
}

internal val SIGI_CARD_OPTICS = SIGI_ISLAND_OPTICS.copy(outerAmount = 40f, outerHeight = 40f, highlightBias = -0.5f)

@Composable
private fun SigiIslandField(state: SigiIslandState, interactive: Boolean, text: String, onTextChange: (String) -> Unit, prompt: String,
    onSubmit: ((String) -> Unit)?, onMicrophone: (() -> Unit)?, lines: Int) {
    val style = TextStyle(color = Color.White, fontSize = 21.sp, fontWeight = FontWeight.Normal, lineHeight = SigiIslandLayout.LINE.sp,
        lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None))
    val line = with(LocalDensity.current) { SigiIslandLayout.LINE.sp.toDp() }
    val faint = Color.White.copy(alpha = 0.4f)
    var value by remember { mutableStateOf(TextFieldValue(text, TextRange(text.length))) }
    if (value.text != text) value = value.copy(text = text, selection = TextRange(safeExternalTextCaret(text, value.selection.end)))
    var layout by remember { mutableStateOf<TextLayoutResult?>(null) }
    var focused by remember { mutableStateOf(false) }
    val caret = remember { mutableFloatStateOf(1f) }
    val live by rememberUpdatedState(interactive)
    val focus = remember { FocusRequester() }
    val focusManager = LocalFocusManager.current
    LaunchedEffect(interactive, state.open) {
        if (interactive && state.open) { withFrameNanos { }; runCatching { focus.requestFocus() } }
        else if (!state.open) focusManager.clearFocus()
    }
    LaunchedEffect(focused, value) {
        caret.floatValue = 1f
        if (focused) while (true) for ((alpha, ms) in GlassTextFieldMetrics.BLINK_STEPS) { caret.floatValue = alpha; delay(ms.toLong()) }
    }
    val glow = remember { SigiCaretGlow() }
    val scroll = rememberScrollState()
    Box(Modifier.fillMaxSize()) {
        val top = (SigiIslandLayout.SEARCH_HEIGHT.dp - line) / 2
        LaunchedEffect(value.selection, layout, scroll.viewportSize, scroll.maxValue) {
            val l = layout ?: return@LaunchedEffect
            val at = l.getCursorRect(value.selection.end.coerceIn(0, l.layoutInput.text.length))
            if (at.top < scroll.value) scroll.scrollTo(at.top.toInt())
            else if (at.bottom > scroll.value + scroll.viewportSize) scroll.scrollTo(ceil(at.bottom).toInt() - scroll.viewportSize)
        }
        Box(Modifier.fillMaxWidth().align(Alignment.TopStart).padding(start = 38.dp, top = top,
            end = 38.dp + if (onMicrophone != null && value.text.isEmpty()) 34.dp else 0.dp)
            .drawWithContent {
                val l = layout
                val at = if (focused && l != null && value.selection.collapsed) l.getCursorRect(value.selection.end.coerceIn(0, l.layoutInput.text.length)) else null
                val y = if (at == null) 0f else at.center.y - scroll.value
                if (at != null && y in 0f..size.height) {
                    glow.draw(this, Offset(at.left, y), caret.floatValue, over = false)
                    drawContent()
                    glow.draw(this, Offset(at.left, y), caret.floatValue, over = true)
                } else drawContent()
            }
            .heightIn(max = line * lines).verticalScroll(scroll)) {
        BasicTextField(value, { typed ->
            if (!live || !state.open) return@BasicTextField
            val enter = onSubmit != null && typed.text.count { it == '\n' } > value.text.count { it == '\n' }
            if (enter) { val question = typed.text.replace("\n", ""); if (question.isNotEmpty()) onSubmit?.invoke(question); return@BasicTextField }
            value = typed; if (typed.text != text) onTextChange(typed.text)
        },
            Modifier.fillMaxWidth().focusRequester(focus).onFocusChanged { focused = it.isFocused },
            enabled = interactive, textStyle = style,
            keyboardOptions = KeyboardOptions(imeAction = if (onSubmit != null) ImeAction.Search else ImeAction.Default),
            keyboardActions = KeyboardActions(onSearch = { if (interactive && value.text.isNotEmpty()) onSubmit?.invoke(value.text) }),
            cursorBrush = SolidColor(Color.Transparent), onTextLayout = {
                layout = it
                state.type((minOf(it.lineCount, lines) - 1).coerceAtLeast(0) * line.value)
            }) { inner ->
            Box {
                if (value.text.isEmpty()) BasicText(prompt, style = style.copy(color = faint), maxLines = 1,
                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
                inner()
            }
        }
        }
        if (onMicrophone != null && value.text.isEmpty()) {
            val label = stringResource(R.string.blazeui_island_microphone)
            Box(Modifier.align(Alignment.CenterEnd).padding(end = 28.dp).size(44.dp).clickable(enabled = interactive, role = Role.Button) { onMicrophone() }
                .semantics { contentDescription = label }, contentAlignment = Alignment.Center) {
                CompositionLocalProvider(LocalBlazeContentColor provides faint) {
                    Box(Modifier.clearAndSetSemantics { }.graphicsLayer { scaleX = 1.2f; scaleY = 1.2f }) { BlazeSymbolView(BlazeSymbol.Mic, style = BlazeTextStyle.Title3) }
                }
            }
        }
    }
}

private class SigiCaretGlow {
    private val paint = Paint()
    private val halo = Paint()
    private var density = 0f

    fun draw(scope: DrawScope, at: Offset, alpha: Float, over: Boolean) = with(scope) {
        val d = density
        if (over) {
            drawRoundRect(Color.White, Offset(at.x, at.y - 13.5f * d), Size(2f * d, 27f * d), androidx.compose.ui.geometry.CornerRadius(d), alpha = alpha)
            return@with
        }
        val top = -17.7f * d
        if (this@SigiCaretGlow.density != d) {
            this@SigiCaretGlow.density = d
            paint.shader = LinearGradientShader(Offset(0f, top), Offset(0f, -top), listOf(Color(1f, 0.5f, 0.2f), Color(1f, 0.786f, 0.3f), Color(0f, 0.9f, 0.9f), Color(0f, 0.286f, 1f)), listOf(0f, 0.33f, 0.66f, 1f))
            paint.blendMode = BlendMode.Plus
            paint.asFrameworkPaint().maskFilter = blur(5f * d)
            halo.color = Color.White; halo.blendMode = BlendMode.Plus
            halo.asFrameworkPaint().maskFilter = blur(2.2f * d)
        }
        paint.alpha = alpha * 0.38f; halo.alpha = alpha * 0.9f
        drawIntoCanvas { c -> translate(at.x + d, at.y) { c.drawRect(Rect(-4f * d, top, 4f * d, -top), paint); c.drawRect(Rect(-d, -13.5f * d, d, 13.5f * d), halo) } }
    }

    private fun blur(sigma: Float) = BlurMaskFilter((sigma - 0.5f) / 0.57735026f, BlurMaskFilter.Blur.NORMAL)
}

@Composable
private fun SigiIslandAnswer(state: SigiIslandState, layout: SigiIslandLayout, messages: List<BlazeSigiMessage>) {
    val answer = messages.lastOrNull { !it.isUser }?.text ?: return
    val open = stringResource(R.string.blazeui_chat_open)
    var lines by remember { mutableIntStateOf(0) }
    Box(Modifier.size(layout.searchWidth.dp, SigiIslandLayout.SEARCH_HEIGHT.dp).graphicsLayer {
        val f = state.frame; val r = layout.island(f)
        translationX = (layout.width - layout.searchWidth) / 2f * this.density
        translationY = (r.top + layout.wide(f) * (84f - (SigiIslandLayout.SEARCH_HEIGHT - lines / this.density) / 2f)) * this.density
        alpha = if (f.full > 0f) 0f else f.glass * f.answer * (1f - f.window)
    }.then(if (state.window) Modifier.clearAndSetSemantics { } else Modifier.clickable(remember { MutableInteractionSource() }, null, onClickLabel = open) { state.openWindow() })
        .padding(horizontal = (layout.searchWidth.dp - layout.windowWidth.dp) / 2 + 38.dp), contentAlignment = Alignment.CenterStart) {
        BasicText(answer, Modifier.onSizeChanged { lines = it.height }, style = sigiAnswerStyle(), maxLines = 3, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis)
    }
}

@Composable
private fun SigiIslandWindow(state: SigiIslandState, layout: SigiIslandLayout, tall: Dp, behind: GlassBackdrop, messages: List<BlazeSigiMessage>, isThinking: Boolean,
    interactive: Boolean, text: String, onTextChange: (String) -> Unit, prompt: String, onSubmit: ((String) -> Unit)?, onAdd: (() -> Unit)?, onMicrophone: (() -> Unit)?, onExpand: (() -> Unit)?) {
    val scroll = rememberScrollState()
    val chat = remember(scroll) { SigiChatState(scroll) }
    val focus = rememberBlazeFocusState<Boolean>()
    var step by remember { mutableIntStateOf(0) }
    LaunchedEffect(interactive && !state.leaves) {
        if (interactive && !state.leaves) { if (step == 0) { delay(400); step = 1; delay(300); step = 2 }; focus.value = true } else focus.value = null
    }
    val button by animateFloatAsState(if (step > 0) 1f else 0f, spring(1f, SIGI_BAR_STIFFNESS), label = "button")
    val bar by animateFloatAsState(if (step > 1) 1f else 0f, spring(1f, SIGI_BAR_STIFFNESS), label = "bar")
    val conversation = stringResource(R.string.blazeui_chat_name)
    val top by animateFloatAsState(if (scroll.value > 0) 1f else 0f, spring(1f, GlassScrollEdgeSpec.STIFFNESS), label = "edge")
    val edges = remember { SigiWindowEdges() }
    val page = rememberGlassBackdrop()
    val head = rememberGlassBackdrop()
    val (text0, all, soft, wide, mix) = List(5) { rememberGraphicsLayer() }
    val headAt = remember { arrayOfNulls<Rect>(1) }
    val first = remember { messages.lastOrNull { !it.isUser }?.id }
    val said = messages.dropWhile { it.id != first }.ifEmpty { messages }
    val below = Modifier.graphicsLayer { translationY = layout.island(state.frame).height * density - tall.toPx() }
    Box(Modifier.size(layout.windowWidth.dp, tall).graphicsLayer {
        val r = layout.island(state.frame)
        translationX = (layout.width - layout.windowWidth) / 2f * density; translationY = r.top * density
        alpha = state.frame.window
        val gone = 16f * density * (1f - state.frame.window)
        renderEffect = if (state.leaves && gone > 0.5f) BlurEffect(gone, gone, TileMode.Decal) else null
        shape = SigiWindowShape(r.height * density, layout.radius(state.frame) * density); clip = true
    }.pointerInput(Unit) { detectTapGestures { } }.semantics { contentDescription = conversation }) {
        Box(Modifier.fillMaxSize().drawWithContent {
            val island = layout.island(state.frame)
            val x = (layout.width - layout.windowWidth) / 2f * density; val y = island.top * density
            val whole = IntSize((layout.width * density).roundToInt(), ((island.bottom + 48f) * density).roundToInt())
            val d = Density(density, fontScale)
            drawContent()
            all.record(d, layoutDirection, whole) { drawLayer(behind.layer); translate(x, y) { drawLayer(text0) } }
            edges.record(this, all, soft, wide, mix, whole, top)
            page.coordinates = behind.coordinates; page.size = behind.size
            page.layer.record(d, layoutDirection, behind.size) { drawLayer(all); edges.draw(this, mix, whole, false) }
            head.coordinates = behind.coordinates; head.size = behind.size
            val now = Rect(Offset(x, y), Size(behind.size.width.toFloat(), behind.size.height.toFloat()))
            if (top > 0f || headAt[0] != now) {
                headAt[0] = if (top > 0f) null else now
                head.layer.record(d, layoutDirection, behind.size) { drawRect(Color.Black); translate(x, y) { drawLayer(text0) }; if (top > 0f) edges.draw(this, mix, whole, true) }
            }
            translate(-x, -y) { if (top > 0f) edges.draw(this, mix, whole, true); edges.draw(this, mix, whole, false) }
        }.graphicsLayer { }.drawWithContent { recordContent(text0); drawLayer(text0) }
            .blazeVerticalScroll(scroll).padding(top = 84.dp, bottom = 71.dp)) {
            SigiTranscript(chat, said, isThinking, 38.dp)
        }
        CompositionLocalProvider(LocalGlassBackdrop provides page) {
        SigiInputBar(text, onTextChange, { onSubmit?.invoke(it) }, prompt, onAdd, onMicrophone, 44.dp,
            Modifier.align(Alignment.BottomCenter).then(below).padding(start = 24.dp, end = 24.dp, bottom = 19.dp).graphicsLayer { alpha = bar }.onGloballyPositioned { chat.bar = it.boundsInRoot() }, focus,
            Color.White.copy(alpha = 0.72f))
        }
        if (onExpand != null) CompositionLocalProvider(LocalGlassBackdrop provides head) { SigiBarButton(stringResource(R.string.blazeui_chat_expand), SigiExpand, 44.dp, Modifier.align(Alignment.TopEnd).padding(top = 24.dp, end = 24.dp).graphicsLayer { alpha = button }, onExpand) }
        Box(Modifier.align(Alignment.BottomCenter).then(below).padding(bottom = 9.5.dp).size(49.7.dp, 5.dp).drawBehind { drawRoundRect(Color.White, cornerRadius = androidx.compose.ui.geometry.CornerRadius(size.height / 2f)) })
    }
}

private data class SigiWindowShape(val height: Float, val radius: Float) : Shape {
    override fun createOutline(size: Size, layoutDirection: LayoutDirection, density: Density) =
        Outline.Generic(continuousRectPath(Size(size.width, height), minOf(radius, height / 2f), minOf(radius, height / 2f)))
}

private class SigiWindowEdges {
    private val shader = RuntimeShader("""
uniform shader content; uniform float2 half_; uniform float2 eighth; uniform float top;
half4 main(float2 p) {
    if (p.x>=half_.x || p.y>=half_.y) return half4(0);
    half4 a=content.eval(p), b=content.eval(clamp(p*0.25,float2(0.5),eighth-0.5)+float2(half_.x,0));
    float3 f=float3(b.rgb)/max(float(b.a),0.0001), s=mix(float3(a.rgb)/max(float(a.a),0.0001),f,0.6);
    float y=p.y/half_.y*2.0; float e=y<1.0 ? y : 2.0-y; if (y<1.0 && top<=0.0) return half4(0); float t=clamp((e-0.25)/0.7,0.0,1.0);
    float k=(1.0-t*t*(3.0-2.0*t))*(y<1.0 ? top : 1.0);
    return half4(half3((0.6*min(s,f)+0.4*max(s,f))*k),half(k));
}""")
    private var key: List<Float>? = null

    fun record(scope: DrawScope, all: GraphicsLayer, soft: GraphicsLayer, wide: GraphicsLayer, mix: GraphicsLayer, whole: IntSize, top: Float) = with(scope) {
        val band = band(); val d = Density(density, fontScale)
        val half = IntSize((whole.width + 1) / 2, band); val eighth = IntSize((whole.width + 7) / 8, (band + 3) / 4)
        val shown = (top * 16).roundToInt() / 16f
        val next = listOf(half.width.toFloat(), band.toFloat(), shown)
        if (next != key) {
            key = next
            fun blur(sigma: Float) = ((sigma * density - 0.5f) / 0.57735026f).let { RenderEffect.createBlurEffect(it, it, Shader.TileMode.DECAL).asComposeRenderEffect() }
            soft.renderEffect = blur(GlassScrollEdgeSpec.SOFT_SIGMA_TOP / 2f); wide.renderEffect = blur(26f / 8f)
            shader.setFloatUniform("half_", half.width.toFloat(), half.height.toFloat()); shader.setFloatUniform("eighth", eighth.width.toFloat(), eighth.height.toFloat())
            shader.setFloatUniform("top", shown)
            mix.renderEffect = RenderEffect.createRuntimeShaderEffect(shader, "content").asComposeRenderEffect()
        }
        for ((layer, size, k) in listOf(Triple(soft, half, 0.5f), Triple(wide, eighth, 0.125f))) layer.record(d, layoutDirection, size) {
            val h = size.height / 2f
            if (shown > 0f) clipRect(0f, 0f, size.width.toFloat(), h) { scale(k, k, Offset.Zero) { drawLayer(all) } }
            clipRect(0f, h, size.width.toFloat(), size.height.toFloat()) { translate(0f, size.height - whole.height * k) { scale(k, k, Offset.Zero) { drawLayer(all) } } }
        }
        mix.record(d, layoutDirection, IntSize(half.width + eighth.width, half.height)) {
            drawLayer(soft)
            clipRect(half.width.toFloat(), 0f, size.width, eighth.height.toFloat()) { translate(half.width.toFloat(), 0f) { drawLayer(wide) } }
        }
    }

    fun draw(scope: DrawScope, mix: GraphicsLayer, whole: IntSize, upper: Boolean) = with(scope) {
        val band = band().toFloat()
        if (upper) clipRect(0f, 0f, whole.width.toFloat(), band) { scale(2f, 2f, Offset.Zero) { drawLayer(mix) } }
        else clipRect(0f, whole.height - band, whole.width.toFloat(), whole.height.toFloat()) { translate(0f, whole.height - 2f * band) { scale(2f, 2f, Offset.Zero) { drawLayer(mix) } } }
    }

    private fun DrawScope.band() = (GlassScrollEdgeSpec.SOFT_BAND_MIN_DP * density / 2f).roundToInt() * 2
}

private val SigiExpand: @Composable () -> Unit = {
    val ink = LocalBlazeContentColor.current
    Box(Modifier.size(44.dp).drawBehind {
        val path = androidx.compose.ui.graphics.Path()
        for (s in listOf(1f, -1f)) {
            fun x(v: Float) = center.x + s * v * density
            fun y(v: Float) = center.y - s * v * density
            path.moveTo(x(2f), y(8.4f)); path.lineTo(x(8.4f), y(8.4f)); path.lineTo(x(8.4f), y(2f)); path.moveTo(x(8.4f), y(8.4f)); path.lineTo(x(1.5f), y(1.5f))
        }
        drawPath(path, ink, style = Stroke(2.1f * density, cap = StrokeCap.Round, join = StrokeJoin.Round))
    })
}

@Stable
internal class SigiIslandState {
    private val motion = SigiIslandMotion()
    var frame by mutableStateOf(SigiIslandFrame.CLOSED)
        private set
    var shown by mutableStateOf(false)
        private set
    var open by mutableStateOf(false)
        private set
    var window by mutableStateOf(false)
        private set
    var fade by mutableFloatStateOf(1f)
        private set
    var leaves by mutableStateOf(false)
        private set
    var emptied by mutableStateOf(false)
        private set
    var decided by mutableStateOf<Boolean?>(null)
    private var running by mutableStateOf(false)
    var layout: SigiIslandLayout? = null
    var wanted = BlazeSigiPhase.Search
    var voiceLevel: () -> Float = { 0f }
    val voice = SigiVoiceBands()
    var clock by mutableDoubleStateOf(0.0)
        private set

    private fun run() { shown = true; running = true }
    fun goTo(open: Boolean) {
        if (motion.dragging || leaves) return
        val turns = open && motion.phase != wanted
        if (turns) motion.show(wanted)
        if (open != motion.open) { motion.goTo(open); this.open = open } else if (!turns) return
        window = motion.window
        run()
    }
    fun openWindow() { motion.openWindow(); window = motion.window; run() }
    var written by mutableFloatStateOf(0f)
        private set
    fun type(extra: Float) { if (extra != written) { written = extra; motion.type(extra.toDouble()); if (shown) run() } }
    fun fitWindow(height: Float) { motion.fitWindow(height.toDouble()); if (shown) run() }

    suspend fun expand(then: () -> Unit) {
        if (leaves) return
        leaves = true
        try {
            motion.fill(); run()
            snapshotFlow { frame.full > 0.99f || !shown }.first { it }
            emptied = true; withFrameNanos { }
            then()
            repeat(2) { withFrameNanos { } }
            androidx.compose.animation.core.animate(1f, 0f, animationSpec = androidx.compose.animation.core.tween(200)) { v, _ -> fade = v }
            snapClosed()
        } finally { leaves = false; emptied = false; fade = 1f }
    }
    fun grab() { if (!motion.open) motion.show(wanted); motion.grab(); run() }
    fun drag(travel: Double) = motion.drag(travel)
    fun release(travel: Double, velocity: Double) { open = motion.release(travel, velocity); decided = open; window = motion.window; run() }
    fun snapClosed() { frame = motion.snapClosed(); open = false; shown = false; running = false; window = false }

    suspend fun runLight(still: () -> Boolean) {
        while (true) {
            snapshotFlow { shown && frame.talk > 0f }.first { it }
            if (still()) { snapshotFlow { shown && frame.talk > 0f }.first { !it }; continue }
            var last = withFrameNanos { it }
            val start = last; val from = clock
            while (shown && frame.talk > 0f) {
                val now = withFrameNanos { it }
                voice.hear(if (frame.dots) 0f else voiceLevel(), (now - last) / 1e9)
                last = now
                clock = from + (GlassPresentationHold.seconds?.let { minOf((now - start) / 1e9, it) } ?: ((now - start) / 1e9))
            }
        }
    }

    suspend fun runFrames() {
        while (true) {
            snapshotFlow { running }.first { it }
            val start = withFrameNanos { it } / 1e9
            frame = motion.step(start)
            do {
                val t = withFrameNanos { it } / 1e9
                frame = motion.step(GlassPresentationHold.seconds?.let { minOf(t, start + it) } ?: t)
            } while (running && !motion.settled)
            if (!running) continue
            frame = motion.rest()
            open = motion.open; window = motion.window
            if (!motion.open) shown = false
            running = false
        }
    }
}

internal suspend fun PointerInputScope.sigiIslandPan(state: SigiIslandState, pass: PointerEventPass = PointerEventPass.Main,
    onlyDown: Boolean = false, starts: (Offset) -> Boolean) = awaitEachGesture {
    val down = awaitFirstDown(requireUnconsumed = false, pass = pass)
    if (!starts(down.position)) return@awaitEachGesture
    val tracker = VelocityTracker().apply { addPosition(down.uptimeMillis, down.position) }
    var held = false
    var last = down.position
    var movedAt = down.uptimeMillis
    fun travel(to: Offset) = ((to.y - down.position.y) / density).toDouble()
    try {
        while (true) {
            val c = awaitPointerEvent(pass).changes.firstOrNull { it.id == down.id } ?: break
            c.historical.forEach { tracker.addPosition(it.uptimeMillis, it.position) }
            tracker.addPosition(c.uptimeMillis, c.position)
            if (!held) {
                if (!c.pressed || c.isConsumed) break
                val d = c.position - down.position
                if (d.getDistance() < CONTROL_PAN_SLOP * density) continue
                if (abs(d.y) <= abs(d.x) || (onlyDown && d.y < 0) || !starts(down.position)) break
                held = true
                state.grab()
            }
            c.consume()
            if (!c.pressed) {
                held = false
                val v = if (c.uptimeMillis - movedAt > 50) 0f else tracker.calculateVelocity().y
                state.release(travel(c.position), (v / density).toDouble())
                break
            }
            if (c.position != last) { last = c.position; movedAt = c.uptimeMillis }
            state.drag(travel(c.position))
        }
    } finally {
        if (held) state.release(travel(last), 0.0)
    }
}

@OptIn(ExperimentalLayoutApi::class)
internal fun Modifier.pullsIslandOpen(state: SigiIslandState, canStart: () -> Boolean): Modifier = composed {
    val top = WindowInsets.statusBarsIgnoringVisibility.union(WindowInsets.displayCutout).getTop(LocalDensity.current)
    val canPull by rememberUpdatedState(canStart)
    pointerInput(state, top) {
        sigiIslandPan(state, PointerEventPass.Initial, onlyDown = true) {
            val pill = state.layout?.island(SigiIslandFrame.CLOSED)
            pill != null && canPull() && abs(it.x / density - pill.center.x) <= pill.width / 2f + 15f && it.y < maxOf(top.toFloat(), pill.bottom * density) + 44f * density
        }
    }
}
