package io.github.gerhartdergeile.blazeui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp

private const val CUV_PADDING_V = 16f
private const val CUV_PADDING_H = 32f
private const val CUV_SYMBOL_SIZE = 40f
private const val CUV_SYMBOL_TO_TITLE = 20f
private const val CUV_LABEL_TO_DESCRIPTION = 3f
private const val CUV_DESCRIPTION_TO_ACTIONS = 30f
private const val CUV_ACTION_SPACING = 20f

/**
 * An empty state, like SwiftUI's `ContentUnavailableView(_:systemImage:description)`: [symbol] large and grey, [title]
 * in bold below it and [description] in grey under that, centred in the space the view is given, inside the page's
 * bars.
 *
 * As in SwiftUI it is laid over a list that has nothing to show:
 *
 * For a search without results there is [BlazeContentUnavailableView.Search], SwiftUI's `.search(text)`.
 */
@Composable
fun BlazeContentUnavailableView(
    title: String,
    symbol: BlazeSymbol? = null,
    description: String? = null,
    modifier: Modifier = Modifier,
    actions: (@Composable () -> Unit)? = null,
) {
    val dark = isBlazeDark()
    val secondary = GlassListColors.secondaryLabel(dark)
    val bars = LocalGlassContentPadding.current
    val tabBar = (LocalTabBarBottomClearance.current - TAB_BAR_CONTENT_GAP).coerceAtLeast(0f)
    val inset = (if (bars == null) Modifier else Modifier.padding(bars)).padding(bottom = tabBar.dp)
    Box(modifier.fillMaxSize().then(inset), contentAlignment = Alignment.Center) {
        Column(
            Modifier.verticalScroll(rememberScrollState())
                .padding(horizontal = CUV_PADDING_H.dp, vertical = CUV_PADDING_V.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
        ) {
            if (symbol != null) {
                ContentUnavailableSymbol(symbol, secondary)
                Spacer(Modifier.height(CUV_SYMBOL_TO_TITLE.dp))
            }
            ContentUnavailableText(title, LocalBlazeContentColor.current, bold = true)
            if (description != null || actions != null) Spacer(Modifier.height(CUV_LABEL_TO_DESCRIPTION.dp))
            if (description != null) {
                ContentUnavailableText(description, secondary, bold = false)
                Spacer(Modifier.height(CUV_DESCRIPTION_TO_ACTIONS.dp))
            }
            if (actions != null) {
                Column(verticalArrangement = Arrangement.spacedBy(CUV_ACTION_SPACING.dp),
                    horizontalAlignment = Alignment.CenterHorizontally) { actions() }
            }
        }
    }
}

/** SwiftUI's ready-made empty states of `ContentUnavailableView`. */
object BlazeContentUnavailableView {
    /**
     * A search without results, like SwiftUI's `ContentUnavailableView.search(text)` (and `.search` with an empty
     * [text]): a magnifying glass, "No Results" (or "No Results for \"[text]\""), and a localized hint below it.
     */
    @Composable
    fun Search(text: String = "", modifier: Modifier = Modifier) {
        val title = if (text.isEmpty()) stringResource(R.string.blazeui_search_no_results)
        else stringResource(R.string.blazeui_search_no_results_for, text)
        BlazeContentUnavailableView(title, BlazeSymbol.MagnifyingGlass,
            stringResource(R.string.blazeui_search_no_results_hint), modifier)
    }
}

@Composable
private fun ContentUnavailableText(text: String, color: Color, bold: Boolean) {
    val style = BlazeTextStyle.Title3
    val boldText = blazeBoldText()
    var textStyle = style.textStyle(color, boldText)
        .copy(textAlign = TextAlign.Center, lineHeightStyle = LineHeightStyle(LineHeightStyle.Alignment.Top, LineHeightStyle.Trim.None))
    if (bold) {
        val weight = FontWeight((FontWeight.Bold.weight + if (boldText) BOLD_TEXT_STEP else 0).coerceAtMost(1000))
        textStyle = textStyle.copy(fontWeight = weight, fontFamily = interFamily(weight.weight, style.size))
    }
    BasicText(text, Modifier.dropLastLeading(style), textStyle)
}

@Composable
private fun ContentUnavailableSymbol(symbol: BlazeSymbol, color: Color) {
    val scale = CUV_SYMBOL_SIZE / 17f
    val metrics = symbol.systemName?.let { iosSymbolMetrics[it] }
    val width = metrics?.width?.times(scale) ?: (20f * scale)
    val height = metrics?.height?.times(scale) ?: (20f * scale)
    val bold = blazeBoldText()
    Canvas(Modifier.size(width.dp, height.dp)) { drawSymbolAtSize(symbol, scale, color, bold) }
}

private fun DrawScope.drawSymbolAtSize(symbol: BlazeSymbol, scale: Float, color: Color, bold: Boolean) {
    val ios = symbol.iosDrawingMetrics
    val c = Offset(size.width / 2f, size.height / 2f)
    when {
        ios != null -> drawInIosInk(symbol.drawing!!, ios, scale, color)
        symbol.image != null -> drawImageSymbol(symbol.image, c, 20f * scale * density, color)
        symbol.bar != null -> scale(scale / BAR_SYMBOL_SCALE, pivot = c) { drawBarSymbol(symbol.bar, c, color, bold) }
        symbol.tab != null -> scale(scale / TAB_SYMBOL_SCALE, pivot = c) { drawTabSymbol(symbol.tab, c, color) }
        symbol.label != null -> scale(scale, pivot = c) { drawLabelGlyphCentered(symbol.label, c, BlazeTextStyle.Body, bold, color) }
        else -> symbol.vector?.let { drawImageSymbol(it, c, 20f * scale * density, color) }
    }
}
