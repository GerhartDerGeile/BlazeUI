package io.github.gerhartdergeile.blazeui

import android.provider.Settings
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.ScrollState
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.ime
import androidx.compose.foundation.layout.navigationBarsIgnoringVisibility
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.SideEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.snapshots.Snapshot
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ColorFilter
import androidx.compose.ui.graphics.Paint
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.ContentDrawScope
import androidx.compose.ui.graphics.drawscope.clipPath
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.Layout
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.LiveRegionMode
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.liveRegion
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.lerp
import androidx.compose.ui.unit.sp
import java.util.UUID
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.max
import kotlin.math.min
import kotlin.math.pow
import kotlin.math.roundToInt
import kotlinx.coroutines.flow.first

/**
 * One turn of a conversation with an assistant: a question of the user's, which stands in a bubble, or an answer, which is
 * plain text on the page. An answer that grows while it arrives keeps its [id]: `messages[i] = messages[i].copy(text = longer)`.
 */
data class BlazeSigiMessage(val text: String, val isUser: Boolean, val id: Any = UUID.randomUUID())

/**
 * A new question rises out of the field to the top of the page, and what is added to an answer fades in line by line.
 * While [isThinking] six turning dots stand where the answer will come.
 *
 * [onSend] gets the text of the field when the arrow is tapped; the app empties [text] and adds the message. [onAdd] shows a
 * plus before the field, [onMicrophone] a microphone behind it. In a [BlazeNavigationStack] the page keeps clear of the
 * bar. The same conversation inside the island: [BlazeSigiIsland] with its `messages`.
 *
 * ```
 * BlazeSigiChat(messages, text = question, onTextChange = { question = it }, onSend = { ask(it) }, isThinking = waiting)
 * ```
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun BlazeSigiChat(messages: List<BlazeSigiMessage>, text: String, onTextChange: (String) -> Unit, onSend: (String) -> Unit,
    modifier: Modifier = Modifier, isThinking: Boolean = false, prompt: String = stringResource(R.string.blazeui_chat_prompt),
    onAdd: (() -> Unit)? = null, onMicrophone: (() -> Unit)? = null) {
    val scroll = rememberScrollState()
    val chat = remember(scroll) { SigiChatState(scroll) }
    val density = LocalDensity.current
    val observer = LocalGlassScrollObserver.current
    DisposableEffect(observer, scroll) {
        val detach = observer?.attach(ScrollStateSource(scroll, topEdge = GlassTopEdge.StatusBar))
        onDispose { detach?.invoke() }
    }
    BlazeScrollView(Modifier.navigationBarTitleDisplayMode(BlazeNavigationBarTitleDisplayMode.Inline).then(modifier), scroll, bottomBar = {
        val above = (WindowInsets.ime.getBottom(density) - WindowInsets.navigationBarsIgnoringVisibility.getBottom(density)).coerceAtLeast(0)
        val up = with(density) { (above / 200.dp.toPx()).coerceIn(0f, 1f) }
        val side = lerp(28.dp, 18.dp, up)
        SigiInputBar(text, onTextChange, onSend, prompt, onAdd, onMicrophone, 48.dp,
            Modifier.padding(start = side, end = side, bottom = lerp(0.dp, 11.dp, up)).onGloballyPositioned { chat.bar = it.boundsInRoot() })
    }) {
        SigiTranscript(chat, messages, isThinking, 30.dp)
    }
}

@Stable
internal class SigiChatState(val scroll: ScrollState) {
    var bar by mutableStateOf(Rect.Zero)
    var start by mutableFloatStateOf(0f)
    var anchor by mutableIntStateOf(0)
    val rise = Animatable(0f)
    var waits by mutableStateOf(false)
    val room get() = if (bar == Rect.Zero) 0 else (bar.top - start).roundToInt().coerceAtLeast(0)
}

@Composable
internal fun SigiTranscript(chat: SigiChatState, messages: List<BlazeSigiMessage>, isThinking: Boolean, side: Dp) {
    val asked = messages.indexOfLast { it.isUser }
    val newest = messages.getOrNull(asked)?.id
    val old = remember { messages.mapTo(HashSet()) { it.id } }
    val seen = remember { arrayOf(newest) }
    val from = remember { floatArrayOf(0f) }
    if (seen[0] != newest) { seen[0] = newest; if (newest != null && newest !in old) { chat.waits = true; from[0] = Snapshot.withoutReadObservation { chat.bar.top } } }
    LaunchedEffect(newest) {
        if (newest == null) return@LaunchedEffect
        repeat(2) { withFrameNanos { } }
        chat.scroll.scrollTo(chat.anchor)
        if (newest in old) return@LaunchedEffect
        chat.rise.snapTo(max(from[0] - chat.start, 0f))
        chat.waits = false
        chat.rise.animateTo(0f, spring(0.8f, (2 * PI / 0.48).pow(2).toFloat(), 0.5f))
    }
    Layout({
        messages.forEach { m -> key(m.id) { if (m.isUser) SigiQuestion(m.text, side) else SigiAnswer(m.text, side, fades = m.id !in old) } }
        if (isThinking) SigiThinkingDots(side)
    }, Modifier.fillMaxWidth().onGloballyPositioned { if (!chat.scroll.isScrollInProgress) chat.start = it.positionInRoot().y + chat.scroll.value }) { items, constraints ->
        val placed = items.map { it.measure(constraints.copy(minWidth = 0, minHeight = 0)) }
        val ys = IntArray(placed.size)
        var y = 0
        placed.forEachIndexed { i, p ->
            if (i > 0) y += when (messages[i - 1].isUser to (messages.getOrNull(i)?.isUser == true)) {
                true to false -> 48.dp; false to true -> 59.5.dp; else -> 16.dp
            }.roundToPx()
            ys[i] = y; y += p.height
        }
        chat.anchor = ys.getOrElse(asked) { 0 }
        layout(constraints.maxWidth, if (asked < 0) y else max(y, chat.anchor + chat.room)) {
            placed.forEachIndexed { i, p ->
                if (i > asked) p.place(0, ys[i])
                else p.placeWithLayer(0, ys[i]) { alpha = if (chat.waits) 0f else 1f; if (i == asked) translationY = chat.rise.value }
            }
        }
    }
}

private fun questionFill(dark: Boolean) = if (dark) Color(38, 38, 41) else Color(233, 233, 235)

@Composable
private fun SigiQuestion(text: String, side: Dp) {
    val fill = questionFill(isBlazeDark())
    val style = BlazeTextStyle.Body.textStyle(LocalBlazeContentColor.current, blazeBoldText()).copy(lineHeight = 20.33.sp)
    Layout({
        BasicText(text, Modifier.drawBehind { drawPath(sigiBubblePath(size, density), fill) }.padding(14.dp, 10.33.dp, 14.dp, 10.33.dp + SIGI_BUBBLE_TAIL), style = style)
    }) { items, constraints ->
        val p = items[0].measure(constraints.copy(minWidth = 0, maxWidth = (constraints.maxWidth * 0.72f).roundToInt()))
        layout(constraints.maxWidth, p.height) { p.place(constraints.maxWidth - side.roundToPx() - p.width, 0) }
    }
}

private val SIGI_BUBBLE_TAIL = 7.dp

internal fun sigiBubblePath(size: Size, density: Float): Path {
    val body = Size(size.width, size.height - SIGI_BUBBLE_TAIL.value * density)
    val r = min(20.5f * density, body.height / 2f)
    val path = continuousRectPath(body, r, r)
    fun x(pt: Float) = body.width + pt * density
    fun y(pt: Float) = body.height + pt * density
    val tail = Path().apply {
        moveTo(x(-23.5f), y(0f))
        cubicTo(x(-20.5f), y(0f), x(-19.8f), y(1.6f), x(-16.6f), y(3.8f))
        cubicTo(x(-14.5f), y(5.2f), x(-12.5f), y(6.2f), x(-10.1f), y(6.85f))
        cubicTo(x(-8.6f), y(7.25f), x(-7.7f), y(6.2f), x(-8.6f), y(5.2f))
        cubicTo(x(-9.9f), y(3.6f), x(-10.7f), y(2.1f), x(-10.7f), y(0.3f))
        cubicTo(x(-10.7f), y(-2.2f), x(-8.9f), y(-3.6f), x(-7f), y(-4.9f))
        lineTo(x(-12f), y(-12f)); lineTo(x(-23.5f), y(-6f)); close()
    }
    return Path.combine(PathOperation.Union, path, tail)
}

@Composable
private fun SigiAnswer(text: String, side: Dp, fades: Boolean) {
    val fade = remember { SigiTextFade(if (fades) 0 else text.length) }
    val still = rememberAnimationsOff()
    SideEffect { fade.shows(text.length, still) }
    LaunchedEffect(fade) { fade.run() }
    BasicText(text, Modifier.fillMaxWidth().padding(horizontal = side).graphicsLayer { translationY = fade.rise * 17f * density }
        .drawWithContent { fade.draw(this) }.semantics { liveRegion = LiveRegionMode.Polite },
        style = sigiAnswerStyle(), onTextLayout = { fade.layout = it })
}

@Composable
internal fun sigiAnswerStyle() = BlazeTextStyle.Body.textStyle(LocalBlazeContentColor.current, blazeBoldText())
    .copy(fontSize = 19.sp, lineHeight = 24.sp, fontFamily = interFamily(BlazeTextStyle.Body.shownWeight(blazeBoldText()).weight, 19f))

internal class SigiTextFade(private var shown: Int) {
    private class Part(val from: Int, val to: Int, val start: Double)
    private val parts = ArrayDeque<Part>()
    private var now by mutableDoubleStateOf(0.0)
    private var moving by mutableStateOf(false)
    private var born = if (shown == 0) Double.NaN else Double.NEGATIVE_INFINITY
    var layout: TextLayoutResult? = null

    val rise: Float get() {
        val t = if (born.isNaN()) 0.0 else now - born
        return if (t > 1) 0f else ((1 + 14 * t) * exp(-14 * t)).toFloat()
    }

    fun shows(length: Int, still: Boolean) {
        if (length < shown) { shown = length; parts.clear() }
        if (length == shown) return
        if (still) { shown = length; parts.clear(); born = Double.NEGATIVE_INFINITY; return }
        val t = System.nanoTime() / 1e9
        if (born.isNaN()) born = t
        now = t
        parts += Part(shown, length, t)
        shown = length; moving = true
    }

    suspend fun run() {
        while (true) {
            snapshotFlow { moving }.first { it }
            while (parts.isNotEmpty() || now - born < 1) {
                withFrameNanos { }
                now = System.nanoTime() / 1e9
                while (parts.isNotEmpty() && layout?.let { parts.first().let { p -> now - p.start > lines(it, p) / LINES + FADE } } == true) parts.removeFirst()
            }
            moving = false
        }
    }

    private fun lines(l: TextLayoutResult, p: Part): Int {
        val end = l.layoutInput.text.length
        return l.getLineForOffset(p.to.coerceAtMost(end)) - l.getLineForOffset(p.from.coerceAtMost(end)) + 1
    }

    fun draw(scope: ContentDrawScope) = with(scope) {
        val t = now
        val l = layout
        if (parts.isEmpty() || l == null) { if (!born.isNaN()) drawContent(); return@with }
        val end = l.layoutInput.text.length
        val settled = parts.first().from.coerceAtMost(end)
        if (settled > 0) clipPath(l.getPathForRange(0, settled)) { this@with.drawContent() }
        for (p in parts) {
            val from = p.from.coerceAtMost(end); val to = p.to.coerceAtMost(end)
            if (from == to) continue
            val first = l.getLineForOffset(from)
            for (line in first..l.getLineForOffset(to)) {
                val a = max(from, l.getLineStart(line)); val b = min(to, l.getLineEnd(line))
                if (a >= b) continue
                fun alpha(x: Float) = (((t - p.start) - (line - first + x) / LINES) / FADE).toFloat().coerceIn(0f, 1f)
                if (alpha(0f) <= 0f) break
                val area = l.getPathForRange(a, b)
                if (alpha(1f) >= 1f) { clipPath(area) { this@with.drawContent() }; continue }
                val box = Rect(0f, l.getLineTop(line), size.width, l.getLineBottom(line))
                drawIntoCanvas { it.saveLayer(box, Paint()) }
                clipPath(area) { this@with.drawContent() }
                drawRect(Brush.horizontalGradient(listOf(Color.Black.copy(alpha = alpha(0f)), Color.Black.copy(alpha = alpha(1f))), 0f, size.width),
                    box.topLeft, box.size, blendMode = BlendMode.DstIn)
                drawIntoCanvas { it.restore() }
            }
        }
    }

    private companion object { const val LINES = 30.0; const val FADE = 0.2 }
}

@Composable
private fun SigiThinkingDots(side: Dp) {
    val light = remember { SigiLight() }
    val still = rememberAnimationsOff()
    var seconds by remember { mutableDoubleStateOf(0.0) }
    var appear by remember { mutableFloatStateOf(if (still) 1f else 0f) }
    LaunchedEffect(still) {
        if (still) { appear = 1f; return@LaunchedEffect }
        val start = withFrameNanos { it }
        while (true) { seconds = (withFrameNanos { it } - start) / 1e9; appear = ((seconds - 0.3) / 0.25).toFloat().coerceIn(0f, 1f) }
    }
    val tint = remember(LocalBlazeContentColor.current) { Paint() }.also { it.colorFilter = ColorFilter.tint(LocalBlazeContentColor.current, BlendMode.SrcIn) }
    val now = stringResource(R.string.blazeui_island_thinking)
    Box(Modifier.padding(start = side).size(32.dp).semantics { contentDescription = now; liveRegion = LiveRegionMode.Polite }.drawBehind {
        val f = SigiIslandFrame.OPEN.copy(light = appear, ring = appear)
        drawIntoCanvas { it.saveLayer(Rect(-size.width, -size.height, 2 * size.width, 2 * size.height), tint) }
        scale(0.5f) { light.drawDots(this, center, seconds, f) }
        drawIntoCanvas { it.restore() }
    })
}

@Composable
internal fun rememberAnimationsOff(): Boolean {
    val resolver = LocalContext.current.contentResolver
    return remember(resolver) { Settings.Global.getFloat(resolver, Settings.Global.ANIMATOR_DURATION_SCALE, 1f) == 0f }
}

@Composable
internal fun SigiInputBar(text: String, onTextChange: (String) -> Unit, onSend: (String) -> Unit, prompt: String, onAdd: (() -> Unit)?,
    onMicrophone: (() -> Unit)?, height: Dp, modifier: Modifier = Modifier, focus: BlazeFocusState<Boolean> = rememberBlazeFocusState(), promptColor: Color? = null) {
    val ink = LocalBlazeContentColor.current
    val written = text.isNotBlank()
    val sends by animateFloatAsState(if (written) 1f else 0f, spring(1f, SIGI_BAR_STIFFNESS), label = "send")
    Row(modifier.fillMaxWidth(), verticalAlignment = Alignment.Bottom) {
        if (onAdd != null) {
            SigiBarButton(stringResource(R.string.blazeui_chat_add), SigiPlus, height, Modifier, onAdd)
            Box(Modifier.width(12.dp))
        }
        Box(Modifier.weight(1f).heightIn(min = height).glassEffect(Glass.regular.interactive(), RoundedCornerShape(height / 2))) {
            GlassTextFieldImpl(prompt, text, onTextChange, Modifier.fillMaxWidth().focused(focus, true)
                .heightIn(max = 176.dp).padding(start = 18.dp, end = lerp(18.dp, 54.dp, sends), top = (height - 22.dp) / 2, bottom = (height - 22.dp) / 2),
                axis = androidx.compose.foundation.gestures.Orientation.Vertical, secure = false, caret = ink, promptColor = promptColor)
            if (sends > 0f) {
                val label = stringResource(R.string.blazeui_chat_send)
                Box(Modifier.align(Alignment.BottomEnd).padding(end = 8.33.dp, bottom = (height - 30.33.dp) / 2).size(38.dp, 30.33.dp)
                    .graphicsLayer { alpha = sends; val s = 0.6f + 0.4f * sends; scaleX = s; scaleY = s }
                    .background(ink, BlazeCapsuleShape)
                    .clickable(remember { MutableInteractionSource() }, null, enabled = written, role = Role.Button) { onSend(text) }
                    .semantics { contentDescription = label }, contentAlignment = Alignment.Center) {
                    CompositionLocalProvider(LocalBlazeContentColor provides if (isBlazeDark()) Color.Black else Color.White) {
                        Box(Modifier.clearAndSetSemantics { }) { SigiArrow() }
                    }
                }
            }
        }
        if (onMicrophone != null && sends < 1f) Box(Modifier.width((height + 12.dp) * (1f - sends)).graphicsLayer { alpha = 1f - sends }, contentAlignment = Alignment.CenterEnd) {
            SigiBarButton(stringResource(R.string.blazeui_island_microphone), SigiMic, height, Modifier, onMicrophone)
        }
    }
}

internal const val SIGI_BAR_STIFFNESS = 438.649f

private val SigiArrow: @Composable () -> Unit = {
    val ink = LocalBlazeContentColor.current
    Box(Modifier.size(24.dp).drawBehind {
        fun at(x: Float, y: Float) = center + Offset(x * density, y * density)
        val path = Path().apply {
            moveTo(at(-5.25f, -1.2f)); lineTo(at(0f, -6.4f)); lineTo(at(5.25f, -1.2f)); moveTo(at(0f, -6.4f)); lineTo(at(0f, 6.9f))
        }
        drawPath(path, ink, style = Stroke(2.2f * density, cap = StrokeCap.Round, join = StrokeJoin.Round))
    })
}
private fun Path.moveTo(o: Offset) = moveTo(o.x, o.y)
private fun Path.lineTo(o: Offset) = lineTo(o.x, o.y)

private val SigiMic: @Composable () -> Unit = { BlazeSymbolView(BlazeSymbol.MicFill, style = BlazeTextStyle.Title3) }

private val SigiPlus: @Composable () -> Unit = {
    val ink = LocalBlazeContentColor.current
    Box(Modifier.size(24.dp).drawBehind {
        val arm = (16.33f - 2.18f) / 2f * density
        drawLine(ink, center - Offset(arm, 0f), center + Offset(arm, 0f), 2.18f * density, StrokeCap.Round)
        drawLine(ink, center - Offset(0f, arm), center + Offset(0f, arm), 2.18f * density, StrokeCap.Round)
    })
}

@Composable
internal fun SigiBarButton(label: String, symbol: @Composable () -> Unit, height: Dp, modifier: Modifier, onClick: () -> Unit) =
    Box(modifier.requiredSize(height).glassEffect(Glass.regular.interactive(), CircleShape)
        .clickable(remember { MutableInteractionSource() }, null, role = Role.Button, onClick = onClick).semantics { contentDescription = label },
        contentAlignment = Alignment.Center) { Box(Modifier.clearAndSetSemantics { }) { symbol() } }
