package io.github.gerhartdergeile.blazeui

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.spring
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.key
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.PathFillType
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.path
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFocusManager
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.clearAndSetSemantics
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.heading
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import java.text.Normalizer

internal class ControlGallerySection(val title: String?, val symbol: BlazeSymbol?, val items: List<ControlItem>)

internal object ControlGalleryLayout {
    const val CELL = 57f
    const val STEP = 92.3333f
    const val SIDE = 28f
    const val HEADER = 72f
    const val BELOW = 53.33f

    fun size(cells: Pair<Int, Int>) = Size(CELL + (cells.first - 1) * STEP, CELL + (cells.second - 1) * STEP)

    fun sections(pages: List<ControlPage>, gallery: List<ControlGallerySection>, shown: Set<String>, query: String): List<ControlGallerySection> {
        val named = pages.map { ControlGallerySection(it.title, it.symbol, it.items) } + gallery
        val all = named.flatMap { it.items }
        val words = plain(query).split(' ').filter { it.isNotEmpty() }
        if (words.isNotEmpty()) return named.mapNotNull { s ->
            val found = s.items.filter { item -> plain("${s.title.orEmpty()} ${item.title}").let { t -> words.all { it in t } } }
            if (found.isEmpty()) null else ControlGallerySection(s.title, s.symbol, found)
        }
        val untitled = named.filter { it.title == null }.flatMap { it.items }
        val top = all.filter { it.id !in shown || it in untitled }
        val first = if (top.isEmpty()) emptyList() else listOf(ControlGallerySection(null, null, top))
        return first + named.filter { it.title != null && it.items.isNotEmpty() }
    }

    private fun plain(s: String) = Normalizer.normalize(s.lowercase(), Normalizer.Form.NFD).filter { Character.getType(it) != Character.NON_SPACING_MARK.toInt() }
}

@Composable
internal fun ControlAddButton(center: Offset, shown: () -> Float, onClick: () -> Unit) {
    val title = stringResource(R.string.blazeui_control_add)
    Box(Modifier.offset(0.dp, (center.y - 22f).dp).fillMaxWidth().height(44.dp).graphicsLayer { alpha = shown() }, contentAlignment = Alignment.Center) {
        Row(Modifier.height(44.dp).clickable(remember { MutableInteractionSource() }, null, role = Role.Button, onClick = onClick)
            .padding(horizontal = 12.dp).clearAndSetSemantics { contentDescription = title; role = Role.Button }, verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.size(15.67.dp), contentAlignment = Alignment.Center) { ControlSymbol(PLUS_FILLED, 13.5f / 20f) }
            Spacer(Modifier.width(5.dp))
            ControlText(title, Color.White, FontWeight.SemiBold, Modifier, size = 15f)
        }
    }
}

private val PLUS_FILLED = BlazeSymbol(ImageVector.Builder("plus.filled", 20.dp, 20.dp, 20f, 20f).apply {
    path(fill = SolidColor(Color.Black), pathFillType = PathFillType.EvenOdd) {
        moveTo(20f, 10f); arcTo(10f, 10f, 0f, true, true, 0f, 10f); arcTo(10f, 10f, 0f, true, true, 20f, 10f); close()
        val a = 1f; val b = 5.2f
        moveTo(10f - a, 10f - b); lineTo(10f + a, 10f - b); lineTo(10f + a, 10f - a); lineTo(10f + b, 10f - a); lineTo(10f + b, 10f + a); lineTo(10f + a, 10f + a)
        lineTo(10f + a, 10f + b); lineTo(10f - a, 10f + b); lineTo(10f - a, 10f + a); lineTo(10f - b, 10f + a); lineTo(10f - b, 10f - a); lineTo(10f - a, 10f - a); close()
    }
}.build())

@Composable
internal fun ControlGallery(isPresented: Boolean, onDismiss: () -> Unit, pages: List<ControlPage>, gallery: List<ControlGallerySection>, shown: Set<String>, onAdd: (ControlItem) -> Unit) {
    var query by remember { mutableStateOf("") }
    LaunchedEffect(isPresented) { if (isPresented) query = "" }
    BlazeSheet(isPresented, Modifier.scrollIndicators(BlazeScrollIndicatorVisibility.Never), onDismiss = onDismiss, dragIndicator = true, presentationBackground = SHEET, header = {
        Box(Modifier.fillMaxWidth().height(0.dp).wrapContentHeight(Alignment.Top, unbounded = true).padding(start = ControlGalleryLayout.SIDE.dp, end = ControlGalleryLayout.SIDE.dp, top = 34.dp)) {
            GallerySearchField(query) { query = it }
        }
    }, contentPadding = PaddingValues(top = 108.dp)) {
        val sections = ControlGalleryLayout.sections(pages, gallery, shown, query)
        if (sections.isEmpty()) Box(Modifier.fillMaxWidth().height(200.dp), contentAlignment = Alignment.Center) {
            ControlText(stringResource(R.string.blazeui_control_none), LABEL, FontWeight.Normal, Modifier, size = 17f)
        }
        sections.forEachIndexed { i, section -> key(section.title ?: "") { GallerySection(section, last = i == sections.lastIndex, onAdd) } }
        Spacer(Modifier.height(34.dp))
    }
}

@Composable
private fun GallerySearchField(text: String, onChange: (String) -> Unit) {
    val prompt = stringResource(R.string.blazeui_control_search)
    var focused by remember { mutableStateOf(false) }
    val focus = remember { FocusRequester() }
    val keys = LocalFocusManager.current
    val typing = text.isNotEmpty() || focused
    val open by animateFloatAsState(if (typing) 1f else 0f, spring(1f, 438f), label = "search")
    BoxWithConstraints(Modifier.fillMaxWidth().height(44.dp)) {
        val whole = maxWidth.value
        fun way(from: Float, to: Float) = (from + (to - from) * open).dp
        Box(Modifier.width(way(whole, whole - 55f)).height(44.dp).glassEffect(Glass.regular, BlazeCapsuleShape)
            .clickable(remember { MutableInteractionSource() }, null) { focus.requestFocus() }) {
            var label by remember { mutableFloatStateOf(0f) }
            val k = LocalDensity.current.density
            val start = ((whole - 24f - 5.67f - label) / 2f).coerceAtLeast(10f)
            Box(Modifier.offset(way(start, 22f), 10.dp).size(24.dp), contentAlignment = Alignment.Center) { ControlSymbol(BlazeSymbol.MagnifyingGlass, 1.45f, LABEL) }
            Box(Modifier.offset(way(start + 29.67f, 54f)).width((whole - 55f - 54f - if (text.isEmpty()) 0f else 44f).dp).fillMaxHeight(), contentAlignment = Alignment.CenterStart) {
                if (text.isEmpty()) ControlText(prompt, LABEL, FontWeight.Normal, Modifier.clearAndSetSemantics {}, size = 20f, onLayout = { label = it.getLineRight(0) / k })
                BasicTextField(text, onChange, Modifier.fillMaxWidth().focusRequester(focus).onFocusChanged { focused = it.isFocused }.semantics { contentDescription = prompt },
                    textStyle = controlTextStyle(Color.White, FontWeight.Normal, 20f, TextAlign.Start, null, null, hyphens = false), singleLine = true, cursorBrush = SolidColor(Color.White),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Search), keyboardActions = KeyboardActions(onSearch = { keys.clearFocus() }))
            }
            val clear = stringResource(R.string.blazeui_control_search_clear)
            if (text.isNotEmpty()) Box(Modifier.align(Alignment.CenterEnd).offset((-14).dp).size(44.dp).clickable(remember { MutableInteractionSource() }, null) { onChange("") }
                .semantics { contentDescription = clear; role = Role.Button }, contentAlignment = Alignment.Center) { ControlSymbol(CLEAR, 1f) }
        }
        val close = stringResource(R.string.blazeui_control_search_close)
        if (open > 0.01f) Box(Modifier.align(Alignment.CenterEnd).graphicsLayer { alpha = open.coerceIn(0f, 1f); scaleX = 0.6f + 0.4f * open; scaleY = scaleX }) {
            Box(Modifier.size(44.dp).glassEffect(Glass.regular.interactive(), BlazeCapsuleShape).clickable(remember { MutableInteractionSource() }, null) { onChange(""); keys.clearFocus() }
                .semantics { contentDescription = close; role = Role.Button }, contentAlignment = Alignment.Center) { ControlSymbol(BlazeSymbol.XMark, 1.15f) }
        }
    }
}

private val CLEAR = BlazeSymbol(ImageVector.Builder("clear.filled", 20.dp, 20.dp, 20f, 20f).apply {
    path(fill = SolidColor(Color.Black), pathFillType = PathFillType.EvenOdd) {
        moveTo(20f, 10f); arcTo(10f, 10f, 0f, true, true, 0f, 10f); arcTo(10f, 10f, 0f, true, true, 20f, 10f); close()
        val a = 0.8f; val b = 5f
        fun p(x: Float, y: Float, first: Boolean = false) { val u = 10f + (x - y) * 0.7071f; val v = 10f + (x + y) * 0.7071f; if (first) moveTo(u, v) else lineTo(u, v) }
        p(-a, -b, true); p(a, -b); p(a, -a); p(b, -a); p(b, a); p(a, a); p(a, b); p(-a, b); p(-a, a); p(-b, a); p(-b, -a); p(-a, -a); close()
    }
}.build())

@Composable
private fun GallerySection(section: ControlGallerySection, last: Boolean, onAdd: (ControlItem) -> Unit) {
    Column(Modifier.fillMaxWidth()) {
        if (section.title != null) Row(Modifier.fillMaxWidth().height(ControlGalleryLayout.HEADER.dp).padding(start = 32.dp, end = ControlGalleryLayout.SIDE.dp), verticalAlignment = Alignment.CenterVertically) {
            section.symbol?.let { Box(Modifier.size(29.dp).background(FACE, RoundedCornerShape(7.54.dp)), contentAlignment = Alignment.Center) { ControlSymbol(it, 0.8f) }; Spacer(Modifier.width(8.dp)) }
            ControlText(section.title, Color.White, FontWeight.SemiBold, Modifier.semantics { heading() }, size = 15f)
        }
        val sizes = section.items.map { it.sizes.first() }
        val places = ControlGrid.place(sizes)
        val rows = places.maxOf { it.row + it.rows }
        BoxWithConstraints(Modifier.fillMaxWidth().height(((rows - 1) * ControlGalleryLayout.STEP + ControlGalleryLayout.CELL).dp)) {
            val left = (maxWidth.value - ControlGalleryLayout.CELL - 3 * ControlGalleryLayout.STEP) / 2f
            section.items.forEachIndexed { i, item ->
                val p = places[i]
                key(item.id) { GalleryControl(item, Offset(left + p.column * ControlGalleryLayout.STEP, p.row * ControlGalleryLayout.STEP), ControlGalleryLayout.size(sizes[i])) { onAdd(item) } }
            }
        }
        Box(Modifier.fillMaxWidth().height(ControlGalleryLayout.BELOW.dp)) {
            if (!last) Box(Modifier.align(Alignment.BottomCenter).offset(0.dp, (-4).dp).padding(horizontal = ControlGalleryLayout.SIDE.dp).fillMaxWidth().height(1.dp)
                .background(Color(0.4706f, 0.4706f, 0.502f, 0.36f), RoundedCornerShape(0.5.dp)))
        }
    }
}

private val SHEET = Color(38, 41, 37)
private val FACE = Color(84, 89, 82)
private val LABEL = Color(0.6f, 0.6f, 0.6f)

@Composable
private fun GalleryControl(item: ControlItem, at: Offset, size: Size, onAdd: () -> Unit) {
    Box(Modifier.offset(at.x.dp, at.y.dp).size(size.width.dp, size.height.dp).clickable(remember { MutableInteractionSource() }, null, role = Role.Button, onClick = onAdd)
        .semantics { contentDescription = item.title }.controlLift(size)) {
        GalleryFace(item, size)
    }
    val width = size.width + 16f
    Box(Modifier.offset((at.x - 8f).dp, (at.y + size.height + 4f).dp).width(width.dp).clearAndSetSemantics {}, contentAlignment = Alignment.TopCenter) {
        ControlText(item.title, LABEL, FontWeight.Normal, Modifier.fillMaxWidth(), size = 11f, lines = 2, line = 11f, align = TextAlign.Center, hyphens = true)
    }
}

@Composable
private fun GalleryFace(item: ControlItem, size: Size) {
    val small = ControlGalleryLayout.CELL / ControlGrid.CELL
    val shape = RoundedCornerShape(ControlGrid.radius(size.width, size.height).dp)
    Box(Modifier.fillMaxSize().background(FACE, shape).clip(shape).clearAndSetSemantics {}, contentAlignment = Alignment.Center) {
        when (item) {
            is ControlItem.Control -> item.symbol?.let { ControlSymbol(it, tileSymbolScale(it) * small) }
            is ControlItem.Menu -> ControlSymbol(item.symbol, tileSymbolScale(item.symbol) * small)
            is ControlItem.Slider -> {
                Canvas(Modifier.fillMaxSize()) { drawRect(Color.White, Offset(0f, this.size.height * (1f - item.value)), Size(this.size.width, this.size.height * item.value)) }
                Box(Modifier.align(Alignment.BottomCenter).requiredSize(ControlGalleryLayout.CELL.dp), contentAlignment = Alignment.Center) { SliderSymbol(item, 1.41f * small, onFill = true) }
            }
            is ControlItem.Group -> GroupPicture(item)
            is ControlItem.Media -> MediaFace(item, MediaForm.Square2x2, MediaForm.Square2x2, { 0f }, { size }, Modifier.fillMaxSize())
            is ControlItem.Module -> item.content(this)
        }
    }
}
