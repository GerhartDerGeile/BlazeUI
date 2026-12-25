package io.github.gerhartdergeile.blazeui

import androidx.compose.ui.layout.layout
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.unit.constrainHeight
import kotlin.math.roundToInt

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.drawWithContent
import androidx.compose.ui.semantics.hideFromAccessibility
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.ExperimentalTextApi
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontVariation
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.modifier.modifierLocalConsumer
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue

/**
 * The iOS text styles at the default text size ("Large"): point size, line height and weight.
 *
 * The iOS font SF Pro is licensed only for iOS platforms, so the text uses Inter, a close match to SF Pro, with its
 * weight axis set to the iOS weight and its optical-size axis to the point size (SF also switches text/display cuts by
 * size).
 */
enum class BlazeTextStyle(val size: Float, val lineHeight: Float, val weight: FontWeight, internal val fontHeight: Float) {
    LargeTitle(34f, 41f, FontWeight.Normal, 40.574f),
    Title(28f, 34f, FontWeight.Normal, 33.414f),
    Title2(22f, 28f, FontWeight.Normal, 26.254f),
    Title3(20f, 25f, FontWeight.Normal, 23.867f),
    Headline(17f, 22f, FontWeight.SemiBold, 20.287f),
    Body(17f, 22f, FontWeight.Normal, 20.287f),
    Callout(16f, 21f, FontWeight.Normal, 19.094f),
    Subheadline(15f, 20f, FontWeight.Normal, 17.900f),
    Footnote(13f, 18f, FontWeight.Normal, 15.514f),
    Caption(12f, 16f, FontWeight.Normal, 14.320f),
    Caption2(11f, 13f, FontWeight.Normal, 13.127f);

    /** Weight on screen: with Bold Text, iOS draws two weight steps heavier. */
    fun shownWeight(boldText: Boolean): FontWeight =
        if (boldText) FontWeight((weight.weight + BOLD_TEXT_STEP).coerceAtMost(1000)) else weight

    /**
     * The weight is written into Inter's weight axis, so Android's own bold-text offset (which Compose adds to the
     * requested weight) does not change it; with [boldText] the text shows the iOS step instead.
     */
    fun textStyle(color: Color, boldText: Boolean = false): TextStyle = TextStyle(
        color = color, fontSize = size.sp, lineHeight = lineHeight.sp,
        fontFamily = interFamily(shownWeight(boldText).weight, size), fontWeight = shownWeight(boldText),
        platformStyle = PlatformTextStyle(includeFontPadding = false),
        lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.None),
    )
}

private val interFamilies = HashMap<Pair<Int, Float>, FontFamily>()

@OptIn(ExperimentalTextApi::class)
internal fun interFamily(weight: Int, size: Float): FontFamily = interFamilies.getOrPut(weight to size) {
    FontFamily(Font(R.font.inter_variable, FontWeight(weight), variationSettings = FontVariation.Settings(
        FontVariation.weight(weight), FontVariation.Setting("opsz", size.coerceIn(14f, 32f)))))
}

internal const val BOLD_TEXT_STEP = 200

/** Bold Text (iOS: Settings > Accessibility > Bold Text; */
val LocalBlazeBoldText = compositionLocalOf<Boolean?> { null }

@Composable
private fun systemWeightAdjustment(): Int =
    LocalConfiguration.current.fontWeightAdjustment.let { if (it == android.content.res.Configuration.FONT_WEIGHT_ADJUSTMENT_UNDEFINED) 0 else it }

/** Whether glass text shows the iOS Bold Text weights. */
@Composable
fun blazeBoldText(): Boolean = LocalBlazeBoldText.current ?: (systemWeightAdjustment() > 0)

/**
 * Colour for text and symbols on glass, set by [BlazeUI] and [BlazeButton]: SwiftUI's primary label colour, black in
 * light and white in dark appearance.
 */
val LocalBlazeContentColor = compositionLocalOf { Color.Black }

internal val LocalBorderedButtonSize = compositionLocalOf<BlazeControlSize?> { null }

internal val LocalGlassLineLimit = compositionLocalOf<Int?> { null }

/**
 * SwiftUI's hierarchical styles for text, as in `.foregroundStyle(.secondary)`: [Primary] is the label colour around
 * the text ([LocalBlazeContentColor]), [Secondary] and [Tertiary] are the iOS `secondaryLabel` and `tertiaryLabel`.
 */
enum class BlazeHierarchicalShapeStyle { Primary, Secondary, Tertiary }

/**
 * Text on glass in an iOS text style, in [LocalBlazeContentColor], like SwiftUI's `Text`: it wraps onto as many lines
 * as it needs; [lineLimit] as `.lineLimit(n)` caps the lines, and text that does not fit ends in "…". Inside glass
 * buttons the text stays on one line, as there. [foregroundStyle] is SwiftUI's `.foregroundStyle(.secondary)` and the
 * like.
 */
@Composable
fun BlazeText(text: String, modifier: Modifier = Modifier, style: BlazeTextStyle = BorderedButtonMath.labelStyle(LocalBorderedButtonSize.current), lineLimit: Int? = null,
    foregroundStyle: BlazeHierarchicalShapeStyle = BlazeHierarchicalShapeStyle.Primary) {
    val limit = lineLimit ?: LocalGlassLineLimit.current
    require(limit == null || limit >= 1) { "lineLimit must be at least 1" }
    val rowText = LocalListRowTextStart.current
    val placed = if (rowText == null) modifier else modifier.onGloballyPositioned { rowText.report(it) }
    val color = when (foregroundStyle) {
        BlazeHierarchicalShapeStyle.Primary -> LocalBlazeContentColor.current
        BlazeHierarchicalShapeStyle.Secondary -> GlassListColors.secondaryLabel(isBlazeDark())
        BlazeHierarchicalShapeStyle.Tertiary -> GlassListColors.tertiaryLabel(isBlazeDark())
    }
    var typeSize by remember { mutableStateOf<BlazeDynamicTypeSize?>(null) }
    val consumer = Modifier.modifierLocalConsumer { typeSize = ModifierLocalDynamicTypeSize.current }
    val base = style.textStyle(color, blazeBoldText())
    val fixed = typeSize?.let { style.pointSize(it) }
    val fontScale = LocalDensity.current.fontScale
    val ratio = fixed?.let { it / style.size }
    val sized = if (fixed == null) base else base.copy(fontSize = (fixed / fontScale).sp, lineHeight = (style.lineHeight * ratio!! / fontScale).sp)
    val textStyle = sized
        .copy(lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Top, LineHeightStyle.Trim.None),
            fontFeatureSettings = if (modifier.any { it === MonospacedDigitElement }) "tnum" else null)
    val redactionRead = remember { RedactionRead() }
    val redactionMode = currentRedactionMode(redactionRead)
    val pulseAlpha = redactionPulseAlpha(redactionMode == RedactionMode.InvalidatedPulse)
    val density = LocalDensity.current
    val fontSizePx = with(density) { textStyle.fontSize.toPx() }
    val darkNow = isBlazeDark()
    var textLayout by remember { mutableStateOf<androidx.compose.ui.text.TextLayoutResult?>(null) }
    val shownStyle = when (redactionMode) {
        RedactionMode.PlaceholderBars, RedactionMode.PrivacyBars ->
            textStyle.copy(color = textStyle.color.copy(alpha = 0f))
        RedactionMode.InvalidatedPulse ->
            textStyle.copy(color = textStyle.color.copy(alpha = textStyle.color.alpha * pulseAlpha))
        RedactionMode.None -> textStyle
    }
    val numericTransition = modifier.contentTransitionNumericText()
    val rollEligible = numericTransition != null && redactionMode == RedactionMode.None &&
        '\n' !in text && (limit == null || limit == 1) &&
        textLayout.let { it == null || it.lineCount == 1 && !it.isLineEllipsized(0) }
    val roll = numericRoll(text, numericTransition, rollEligible)
    val cover = remember(redactionRead, redactionMode, darkNow, fontSizePx, text) {
        Modifier.drawWithContent {
            val drawMode = redactionRead.modeAtDraw()
            if (drawMode != RedactionMode.PlaceholderBars && drawMode != RedactionMode.PrivacyBars) {
                drawContent()
                return@drawWithContent
            }
            val layout = textLayout ?: return@drawWithContent
            val fill = redactionBarColor(darkNow)
            val barHeight = fontSizePx * REDACTION_BAR_HEIGHT_RATIO
            val radius = fontSizePx * REDACTION_BAR_RADIUS_RATIO
            for (line in 0 until layout.lineCount) {
                val left = layout.getLineLeft(line)
                val width = layout.getLineRight(line) - left
                if (width <= 0f) continue
                val barWidth = if (drawMode == RedactionMode.PrivacyBars) {
                    val para = layout.multiParagraph
                    var chars = para.getLineEnd(line) - para.getLineStart(line)
                    val end = para.getLineEnd(line)
                    if (end > 0 && end <= text.length && text[end - 1] == '\n') chars--
                    privacyBarWidthPx(chars.coerceAtLeast(0), fontSizePx).coerceAtMost(width)
                } else width
                val x = left + (width - barWidth) / 2f
                val top = layout.getLineBaseline(line) - barHeight
                drawRoundRect(fill, topLeft = androidx.compose.ui.geometry.Offset(x, top),
                    size = androidx.compose.ui.geometry.Size(barWidth, barHeight),
                    cornerRadius = androidx.compose.ui.geometry.CornerRadius(radius, radius))
            }
        }
    }
    val hideFromSemantics = redactionMode == RedactionMode.PlaceholderBars
    val semanticsGate = if (hideFromSemantics) Modifier.semantics { hideFromAccessibility() } else Modifier
    if (roll != null) {
        val scaleFactor = ratio ?: LocalDensity.current.fontScale
        NumericRollText(
            oldText = roll.first,
            newText = text,
            style = shownStyle,
            progress = roll.second,
            up = roll.third,
            travelPx = with(density) { textStyle.fontSize.toPx() } * NUMERIC_OFFSET_FRACTION,
            heightPx = style.fontHeight * scaleFactor * density.density,
            modifier = placed.then(consumer).then(redactionRead.consumer).then(cover),
        )
    } else {
        BasicText(text, placed.then(consumer).then(redactionRead.consumer).then(cover).then(semanticsGate).then(Modifier.dropLastLeading(style, ratio)),
            shownStyle, maxLines = limit ?: Int.MAX_VALUE, overflow = TextOverflow.Ellipsis, onTextLayout = { textLayout = it })
    }
}

private object MonospacedDigitElement : Modifier.Element

/**
 * SwiftUI `.monospacedDigit` on a [BlazeText]: all digits take the same width, so a number that counts up does not move
 * the text after it, nor the view beside it.
 */
fun Modifier.monospacedDigit(): Modifier = this then MonospacedDigitElement

internal fun Modifier.dropLastLeading(style: BlazeTextStyle, fixedRatio: Float? = null): Modifier = layout { measurable, constraints ->
    val leading = ((style.lineHeight - style.fontHeight) * (fixedRatio ?: fontScale) * density).roundToInt()
    val p = measurable.measure(constraints.copy(minHeight = 0, maxHeight = if (constraints.hasBoundedHeight)
        (constraints.maxHeight + leading).coerceAtLeast(0) else constraints.maxHeight))
    val h = (p.height - leading).coerceAtLeast(0)
    layout(p.width, constraints.constrainHeight(h)) { p.place(0, 0) }
}

internal enum class GlassLabelGlyph(val box: Pair<Float, Float>) {
    SPARKLES(16.33f to 19.67f), PLAY_FILL(13f to 14.7f), CHECKMARK_CIRCLE_FILL(16.75f to 16.75f)
}

internal fun labelGlyphBend(style: BlazeTextStyle, bold: Boolean): Float = 0.20f + 0.0002f * (style.shownWeight(bold).weight - 400)

/**
 * A symbol sized for [style], like SwiftUI's `Image(systemName)` next to text of that style.
 *
 * Built-in symbols scale with the text size; any custom [BlazeSymbol.image] fills a square proportional to the text size.
 */
@Composable
fun BlazeSymbolView(symbol: BlazeSymbol, modifier: Modifier = Modifier, style: BlazeTextStyle = BlazeTextStyle.Body) {
    val scale = style.size / 17f
    val baseColor = LocalBlazeContentColor.current
    val bold = blazeBoldText()
    val redactionRead = remember { RedactionRead() }
    val redactionMode = currentRedactionMode(redactionRead)
    val pulseAlpha = redactionPulseAlpha(redactionMode == RedactionMode.InvalidatedPulse)
    val color = if (redactionMode == RedactionMode.InvalidatedPulse) baseColor.copy(alpha = baseColor.alpha * pulseAlpha) else baseColor
    val darkNow = isBlazeDark()
    val symbolDensity = LocalDensity.current
    val covered: Boolean = redactionMode == RedactionMode.PlaceholderBars || redactionMode == RedactionMode.PrivacyBars
    fun coveredAtDraw(): Boolean =
        covered || redactionRead.modeAtDraw().let { it == RedactionMode.PlaceholderBars || it == RedactionMode.PrivacyBars }
    val hideSymbolSemantics = redactionMode == RedactionMode.PlaceholderBars
    fun Modifier.symbolCanvas(): Modifier =
        (if (hideSymbolSemantics) Modifier.semantics { hideFromAccessibility() } else Modifier)
            .then(this).then(redactionRead.consumer)
    fun DrawScope.drawCovered() {
        val sidePx = with(symbolDensity) { style.size.dp.toPx() }
        val side = sidePx.coerceAtMost(minOf(size.width, size.height))
        drawRect(redactionBarColor(darkNow),
            topLeft = androidx.compose.ui.geometry.Offset((size.width - side) / 2f, (size.height - side) / 2f),
            size = androidx.compose.ui.geometry.Size(side, side))
    }
    val glyph = symbol.label
    val ios = symbol.iosDrawingMetrics
    if (glyph != null) {
        val bend = labelGlyphBend(style, bold)
        val box = glyph.box
        Canvas(modifier.symbolCanvas().size((box.first * scale).dp, (box.second * scale).dp)) {
            if (coveredAtDraw()) drawCovered() else drawLabelGlyph(glyph, size, scale, bend, color)
        }
    } else if (ios != null) {
        val drawing = symbol.drawing!!
        Canvas(modifier.symbolCanvas().size((ios.width * scale).dp, (ios.height * scale).dp)) {
            if (coveredAtDraw()) drawCovered() else drawInIosInk(drawing, ios, scale, color)
        }
    } else if (symbol.vector == null && (symbol.bar != null || symbol.tab != null)) {
        val box = symbol.systemName?.let { iosSymbolMetrics[it] }
        val w = (box?.width ?: 20f) * scale; val h = (box?.height ?: 20f) * scale
        val shrink = scale / if (symbol.bar != null) BAR_SYMBOL_SCALE else TAB_SYMBOL_SCALE
        Canvas(modifier.symbolCanvas().size(w.dp, h.dp)) {
            if (coveredAtDraw()) drawCovered() else scale(shrink, pivot = center) {
                if (symbol.bar != null) drawBarSymbol(symbol.bar, center, color, bold) else drawTabSymbol(symbol.tab!!, center, color)
            }
        }
    } else {
        val side = 20f * scale
        Canvas(modifier.symbolCanvas().size(side.dp)) {
            if (coveredAtDraw()) drawCovered() else drawImageSymbol(symbol.vector!!, center, size.minDimension, color)
        }
    }
}

internal fun DrawScope.drawLabelGlyph(glyph: GlassLabelGlyph, size: androidx.compose.ui.geometry.Size, scale: Float, bend: Float, color: Color) {
    when (glyph) {
        GlassLabelGlyph.PLAY_FILL -> {
            val w = size.width; val h = size.height
            val path = Path().apply { moveTo(0f, 0f); lineTo(w, h / 2f); lineTo(0f, h); close() }
            drawPath(path, color)
            drawPath(path, color, style = androidx.compose.ui.graphics.drawscope.Stroke(1.2f * density * scale,
                join = androidx.compose.ui.graphics.StrokeJoin.Round))
        }
        GlassLabelGlyph.SPARKLES -> {
            val w = size.width; val h = size.height; val k = density * scale
            fun star(fx: Float, fy: Float, widthPt: Float) {
                val cx = fx * w; val cy = fy * h; val r = widthPt * k / 2f
                val c = bend * r
                val path = Path().apply {
                    moveTo(cx, cy - r)
                    quadraticTo(cx + c, cy - c, cx + r, cy)
                    quadraticTo(cx + c, cy + c, cx, cy + r)
                    quadraticTo(cx - c, cy + c, cx - r, cy)
                    quadraticTo(cx - c, cy - c, cx, cy - r)
                    close()
                }
                drawPath(path, color)
            }
            star(0.459f, 0.110f, 4.33f)
            star(0.204f, 0.356f, 6.67f)
            star(0.582f, 0.653f, 13.67f)
        }
        GlassLabelGlyph.CHECKMARK_CIRCLE_FILL -> {
            val w = size.width; val h = size.height; val r = minOf(w, h) / 2f
            val circle = Path().apply {
                addOval(androidx.compose.ui.geometry.Rect(w / 2f - r, h / 2f - r, w / 2f + r, h / 2f + r))
            }
            val sw = r * 0.19f
            fun seg(x0: Float, y0: Float, x1: Float, y1: Float): Path {
                val dx = x1 - x0; val dy = y1 - y0; val len = kotlin.math.hypot(dx, dy).coerceAtLeast(1e-4f)
                val nx = -dy / len * sw; val ny = dx / len * sw
                return Path().apply {
                    moveTo(x0 + nx, y0 + ny); lineTo(x1 + nx, y1 + ny); lineTo(x1 - nx, y1 - ny); lineTo(x0 - nx, y0 - ny); close()
                }
            }
            val p0x = w * 0.28f; val p0y = h * 0.52f
            val p1x = w * 0.43f; val p1y = h * 0.67f
            val p2x = w * 0.73f; val p2y = h * 0.34f
            val cap0 = Path().apply { addOval(androidx.compose.ui.geometry.Rect(p0x - sw, p0y - sw, p0x + sw, p0y + sw)) }
            val cap1 = Path().apply { addOval(androidx.compose.ui.geometry.Rect(p1x - sw, p1y - sw, p1x + sw, p1y + sw)) }
            val cap2 = Path().apply { addOval(androidx.compose.ui.geometry.Rect(p2x - sw, p2y - sw, p2x + sw, p2y + sw)) }
            val check = Path().apply {
                op(seg(p0x, p0y, p1x, p1y), seg(p1x, p1y, p2x, p2y), androidx.compose.ui.graphics.PathOperation.Union)
                op(this, cap0, androidx.compose.ui.graphics.PathOperation.Union)
                op(this, cap1, androidx.compose.ui.graphics.PathOperation.Union)
                op(this, cap2, androidx.compose.ui.graphics.PathOperation.Union)
            }
            val out = Path().apply { op(circle, check, androidx.compose.ui.graphics.PathOperation.Difference) }
            drawPath(out, color)
        }
    }
}

/**
 * SwiftUI `Label`: optional symbol, then the text, centred on one line.
 */
@Composable
fun BlazeLabel(text: String, modifier: Modifier = Modifier, symbol: BlazeSymbol? = null,
    style: BlazeTextStyle = BorderedButtonMath.labelStyle(LocalBorderedButtonSize.current)) {
    val ios = symbol?.iosDrawingMetrics
    val density = androidx.compose.ui.platform.LocalDensity.current
    Row(modifier, verticalAlignment = Alignment.CenterVertically) {
        if (symbol != null) {
            val below = ios?.let { with(density) { (it.baseline * style.size / 17f).dp.roundToPx() } }
            val icon = if (below != null) Modifier.alignBy { it.measuredHeight - below } else Modifier
            if (LocalBorderedButtonSize.current == BlazeControlSize.Regular) {
                androidx.compose.foundation.layout.Box(icon.width(24.dp), contentAlignment = Alignment.Center) {
                    BlazeSymbolView(symbol, style = style)
                }
                Spacer(Modifier.width(16.dp))
            } else {
                BlazeSymbolView(symbol, icon, style = style)
                Spacer(Modifier.width((9.7f * style.size / 17f).dp))
            }
        }
        BlazeText(text, if (ios != null) Modifier.alignByBaseline() else Modifier, style = style)
    }
}
