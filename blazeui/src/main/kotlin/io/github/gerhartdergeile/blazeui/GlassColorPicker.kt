package io.github.gerhartdergeile.blazeui

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.unit.dp
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.graphics.drawscope.clipPath
import kotlin.math.roundToInt

/**
 * A tap opens the colour sheet: title with a close button, the Grid, Spectrum and Sliders tabs, the iOS grid of 12 × 10
 * colours, the opacity slider, the chosen colour and saved swatches. Choosing a colour calls [onSelectionChange] at
 * once, as on the iPhone; the sheet stays until closed.
 *
 * ```
 * item { BlazeColorPicker("Color", color, { color = it }) }
 * ```
 */
@Composable
fun BlazeColorPicker(title: String, selection: Color, onSelectionChange: (Color) -> Unit, modifier: Modifier = Modifier,
    supportsOpacity: Boolean = true) {
    var open by remember { mutableStateOf(false) }
    FormLabeledRow(title, modifier, rigidValue = true) {
        Canvas(Modifier.size(28.dp).semantics { contentDescription = title }
            .clickable(null, null, role = Role.Button) { open = true }) { drawColorWell(selection) }
    }
    BlazeSheet(open, onDismiss = { open = false }, detents = listOf(BlazeSheetDetent.height(628.5.dp))) {
        FixedLayoutText { ColorSheet(title, selection, onSelectionChange, supportsOpacity) { open = false } }
    }
}

private fun androidx.compose.ui.graphics.drawscope.DrawScope.drawColorWell(color: Color) {
    val pt = density
    val c = Offset(size.width / 2f, size.height / 2f)
    val ring = Brush.sweepGradient(0f to Color(232, 82, 76), 0.125f to Color(214, 80, 214), 0.25f to Color(111, 82, 231),
        0.5f to Color(74, 231, 136), 0.75f to Color(223, 227, 72), 1f to Color(232, 82, 76), center = c)
    drawCircle(ring, radius = 12.7f * pt, center = c, style = Stroke(3f * pt))
    drawCircle(Color.White, radius = 11.2f * pt, center = c)
    drawCircle(color, radius = 9f * pt, center = c)
}

internal val IosColorGrid: List<List<Long>> = listOf(
    listOf(0xFFFFFF, 0xEBEBEB, 0xD6D6D6, 0xC2C2C2, 0xADADAD, 0x999999, 0x858585, 0x707070, 0x5C5C5C, 0x474747, 0x333333, 0x000000),
    listOf(0x00374A, 0x011D57, 0x11053B, 0x2E063D, 0x3C071B, 0x5C0701, 0x5A1C00, 0x583300, 0x563D00, 0x666100, 0x4F5504, 0x263E0F),
    listOf(0x004D65, 0x012F7B, 0x1A0A52, 0x450D59, 0x551029, 0x831100, 0x7B2900, 0x7A4A00, 0x785800, 0x8D8602, 0x6F760A, 0x38571A),
    listOf(0x016E8F, 0x0042A9, 0x2C0977, 0x61187C, 0x791A3D, 0xB51A00, 0xAD3E00, 0xA96800, 0xA67B01, 0xC4BC00, 0x9BA50E, 0x4E7A27),
    listOf(0x008CB4, 0x0056D6, 0x371A94, 0x7A219E, 0x99244F, 0xE22400, 0xDA5100, 0xD38301, 0xD19D01, 0xF5EC00, 0xC3D117, 0x669D34),
    listOf(0x00A1D8, 0x0061FE, 0x4D22B2, 0x982ABC, 0xB92D5D, 0xFF4015, 0xFF6A00, 0xFFAB01, 0xFDC700, 0xFEFB41, 0xD9EC37, 0x76BB40),
    listOf(0x01C7FC, 0x3A87FE, 0x5E30EB, 0xBE38F3, 0xE63B7A, 0xFF6250, 0xFF8648, 0xFEB43F, 0xFECB3E, 0xFFF76B, 0xE4EF65, 0x96D35F),
    listOf(0x52D6FC, 0x74A7FF, 0x864FFE, 0xD357FE, 0xEE719E, 0xFF8C82, 0xFFA57D, 0xFFC777, 0xFFD977, 0xFFF994, 0xEAF28F, 0xB1DD8B),
    listOf(0x93E3FD, 0xA7C6FF, 0xB18CFE, 0xE292FE, 0xF4A4C0, 0xFFB5AF, 0xFFC5AB, 0xFFD9A8, 0xFEE4A8, 0xFFFBB9, 0xF2F7B7, 0xCDE8B5),
    listOf(0xCBF0FF, 0xD3E2FF, 0xD9C9FE, 0xEFCAFF, 0xF9D3E0, 0xFFDBD8, 0xFFE2D6, 0xFFECD4, 0xFFF2D5, 0xFEFCDD, 0xF7FADB, 0xDFEED4),
)

private fun rgb(v: Long) = Color(0xFF000000L or v)

private enum class ColorPickerTab { Grid, Spectrum, Sliders }

internal fun spectrumColorAt(xFraction: Float, yFraction: Float): Color {
    val hue = (yFraction.coerceIn(0f, 1f) * 360f).coerceAtMost(359.999f)
    val u = xFraction.coerceIn(0f, 1f)
    return if (u <= 0.5f) Color.hsv(hue, lookup(SPECTRUM_SATURATION, u / 0.5f), 1f)
    else Color.hsv(hue, 1f, lookup(SPECTRUM_VALUE, (u - 0.5f) / 0.5f))
}

internal val SPECTRUM_SATURATION = floatArrayOf(0f, 0.035f, 0.098f, 0.184f, 0.286f, 0.4f, 0.529f, 0.663f, 0.8f, 0.922f, 1f)

internal val SPECTRUM_VALUE = floatArrayOf(1f, 0.961f, 0.898f, 0.812f, 0.71f, 0.596f, 0.467f, 0.329f, 0.196f, 0.075f, 0f)

private fun lookup(table: FloatArray, t: Float): Float {
    val x = t.coerceIn(0f, 1f) * (table.size - 1)
    val i = x.toInt().coerceAtMost(table.size - 2)
    return table[i] + (table[i + 1] - table[i]) * (x - i)
}

internal fun spectrumPositionOf(color: Color): Offset {
    val hsv = FloatArray(3)
    android.graphics.Color.RGBToHSV((color.red * 255).roundToInt(), (color.green * 255).roundToInt(), (color.blue * 255).roundToInt(), hsv)
    fun inverse(table: FloatArray, v: Float): Float {
        var best = 0f; var err = Float.MAX_VALUE
        for (k in 0..100) { val t = k / 100f; val e = kotlin.math.abs(lookup(table, t) - v); if (e < err) { err = e; best = t } }
        return best
    }
    val x = if (hsv[2] >= 0.999f) 0.5f * inverse(SPECTRUM_SATURATION, hsv[1]) else 0.5f + 0.5f * inverse(SPECTRUM_VALUE, hsv[2])
    return Offset(x, hsv[0] / 360f)
}

internal fun gridColorAt(row: Int, col: Int): Color =
    rgb(IosColorGrid[row.coerceIn(0, IosColorGrid.lastIndex)][col.coerceIn(0, IosColorGrid[0].lastIndex)])

@Composable
private fun ColorSheet(title: String, selection: Color, onSelectionChange: (Color) -> Unit, supportsOpacity: Boolean,
    onClose: () -> Unit) {
    val dark = isBlazeDark()
    var tab by remember { mutableStateOf(ColorPickerTab.Grid) }
    val saved = remember {
        mutableStateListOf(Color.Black, Color(0, 100, 255), Color(52, 199, 89), Color(255, 204, 0), Color(255, 59, 48))
    }
    val ink = LocalBlazeContentColor.current
    val modeLabel = stringResource(R.string.blazeui_color_mode)
    val gridLabel = stringResource(R.string.blazeui_color_grid)
    val spectrumLabel = stringResource(R.string.blazeui_color_spectrum)
    val slidersLabel = stringResource(R.string.blazeui_color_sliders)
    Column(Modifier.fillMaxWidth().padding(horizontal = 23.dp)) {
        Box(Modifier.fillMaxWidth().padding(top = 15.3.dp).height(44.dp)) {
            BlazeText(title, Modifier.align(Alignment.Center).padding(horizontal = 52.dp), style = BlazeTextStyle.Headline, lineLimit = 1)
            Box(Modifier.align(Alignment.CenterEnd).size(44.dp).glassEffect(Glass.regular.interactive(), CircleShape)
                .clickable(null, null, onClick = onClose), contentAlignment = Alignment.Center) {
                Canvas(Modifier.size(16.dp)) {
                    val s = 2f * density
                    drawLine(ink, Offset(s, s), Offset(size.width - s, size.height - s), s, StrokeCap.Round)
                    drawLine(ink, Offset(size.width - s, s), Offset(s, size.height - s), s, StrokeCap.Round)
                }
            }
        }
        Spacer(Modifier.height(23.4.dp))
        BlazeSegmentedControl(modeLabel, tab, { tab = it }, ColorPickerTab.entries, Modifier.fillMaxWidth()) {
            when (it) {
                ColorPickerTab.Grid -> gridLabel
                ColorPickerTab.Spectrum -> spectrumLabel
                ColorPickerTab.Sliders -> slidersLabel
            }
        }
        Spacer(Modifier.height(14.dp))
        when (tab) {
            ColorPickerTab.Grid -> ColorGrid(selection, onSelectionChange)
            ColorPickerTab.Spectrum -> ColorSpectrum(selection, onSelectionChange)
            ColorPickerTab.Sliders -> ColorSliders(selection, onSelectionChange)
        }
        if (supportsOpacity) {
            Spacer(Modifier.height(16.dp))
            BlazeText(stringResource(R.string.blazeui_color_opacity), style = BlazeTextStyle.Footnote,
                foregroundStyle = BlazeHierarchicalShapeStyle.Secondary)
            Spacer(Modifier.height(6.dp))
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                OpacitySlider(selection, onSelectionChange, Modifier.weight(1f))
                Box(Modifier.width(73.dp).height(32.dp).background(if (dark) Color(28, 28, 30) else Color.White, RoundedCornerShape(16.dp)),
                    contentAlignment = Alignment.Center) {
                    BlazeText(selection.alpha.formattedPercent())
                }
            }
        }
        Spacer(Modifier.height(21.dp))
        Box(Modifier.fillMaxWidth().height(0.33.dp).background(GlassListColors.secondaryLabel(dark).copy(alpha = 0.3f)))
        Spacer(Modifier.height(23.dp))
        Row {
            Box(Modifier.size(73.dp).background(selection, RoundedCornerShape(12.dp)))
            Spacer(Modifier.width(36.dp))
            Column(verticalArrangement = Arrangement.spacedBy(16.dp)) {
                val firstRow = saved.take(5)
                val secondRow = saved.drop(5).take(4)
                Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    firstRow.forEach { c ->
                        Box(Modifier.size(30.dp).background(c, CircleShape).clickable(null, null) { onSelectionChange(c) })
                    }
                }
                Row(horizontalArrangement = Arrangement.spacedBy(16.dp)) {
                    secondRow.forEach { c ->
                        Box(Modifier.size(30.dp).background(c, CircleShape).clickable(null, null) { onSelectionChange(c) })
                    }
                    Box(Modifier.size(30.dp).background(FormFills.tertiary(dark), CircleShape).clickable(null, null) {
                        if (saved.size < 9 && selection !in saved) saved.add(selection)
                    }, contentAlignment = Alignment.Center) {
                        BlazeSymbolView(BlazeSymbol.Plus, style = BlazeTextStyle.Footnote)
                    }
                }
            }
        }
    }
}

@Composable
private fun ColorGrid(selection: Color, onSelectionChange: (Color) -> Unit) {
    val chosen = IosColorGrid.flatten().indexOfFirst { rgb(it) == selection.copy(alpha = 1f) }
    val current by androidx.compose.runtime.rememberUpdatedState(selection)
    val change by androidx.compose.runtime.rememberUpdatedState(onSelectionChange)
    Canvas(Modifier.fillMaxWidth().height(286.7.dp).clip(RoundedCornerShape(8.dp)).pointerInput(Unit) {
        detectTapGestures { p ->
            val c = (p.x / (size.width / 12f)).toInt().coerceIn(0, 11)
            val r = (p.y / (size.height / 10f)).toInt().coerceIn(0, 9)
            change(gridColorAt(r, c).copy(alpha = current.alpha))
        }
    }) {
        val cw = size.width / 12f; val ch = size.height / 10f
        IosColorGrid.forEachIndexed { r, row -> row.forEachIndexed { c, v ->
            drawRect(rgb(v), Offset(c * cw, r * ch), Size(cw + 0.5f, ch + 0.5f))
        } }
        if (chosen >= 0) {
            val r = chosen / 12; val c = chosen % 12
            drawRoundRect(Color.White, Offset(c * cw, r * ch), Size(cw, ch), CornerRadius(4f * density), style = Stroke(3f * density))
        }
    }
}

@Composable
private fun ColorSpectrum(selection: Color, onSelectionChange: (Color) -> Unit) {
    val current by androidx.compose.runtime.rememberUpdatedState(selection)
    val change by androidx.compose.runtime.rememberUpdatedState(onSelectionChange)
    Canvas(Modifier.fillMaxWidth().height(286.7.dp).clip(RoundedCornerShape(8.dp)).pointerInput(Unit) {
        fun set(p: Offset) = change(spectrumColorAt(p.x / size.width, p.y / size.height).copy(alpha = current.alpha))
        awaitEachGesture {
            val down = awaitFirstDown(); set(down.position); down.consume()
            while (true) {
                val c = awaitPointerEvent().changes.firstOrNull { it.id == down.id } ?: break
                if (!c.pressed) break
                set(c.position); c.consume()
            }
        }
    }) {
        val rows = (size.height / (2f * density)).toInt().coerceAtLeast(1)
        val rh = size.height / rows
        for (r in 0 until rows) {
            val y = (r + 0.5f) / rows
            val stops = Array(21) { k -> (k / 20f) to spectrumColorAt(k / 20f, y) }
            drawRect(Brush.horizontalGradient(*stops), Offset(0f, r * rh), Size(size.width, rh + 0.5f))
        }
        val at = spectrumPositionOf(selection)
        val c = Offset(at.x * size.width, at.y * size.height)
        drawCircle(Color.White, radius = 12f * density, center = c, style = Stroke(2.5f * density))
        drawCircle(selection.copy(alpha = 1f), radius = 10.5f * density, center = c)
    }
}

@Composable
private fun ColorSliders(selection: Color, onSelectionChange: (Color) -> Unit) {
    val dark = isBlazeDark()
    val labels = listOf(
        stringResource(R.string.blazeui_color_red),
        stringResource(R.string.blazeui_color_green),
        stringResource(R.string.blazeui_color_blue),
    )
    Column(Modifier.height(286.7.dp), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        labels.forEachIndexed { i, name ->
            val v = when (i) { 0 -> selection.red; 1 -> selection.green; else -> selection.blue }
            fun with(x: Float) = when (i) { 0 -> selection.copy(red = x); 1 -> selection.copy(green = x); else -> selection.copy(blue = x) }
            BlazeText(name, style = BlazeTextStyle.Footnote, foregroundStyle = BlazeHierarchicalShapeStyle.Secondary)
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(9.dp)) {
                TrackSlider(v, listOf(with(0f).copy(alpha = 1f), with(1f).copy(alpha = 1f)), selection.copy(alpha = 1f),
                    { onSelectionChange(with(it)) }, Modifier.weight(1f), checkerboard = false, name = name)
                ValueCapsule("${(v * 255).roundToInt()}", dark)
            }
            Spacer(Modifier.height(12.3.dp))
        }
        val hex = "%02X%02X%02X".format((selection.red * 255).roundToInt(), (selection.green * 255).roundToInt(), (selection.blue * 255).roundToInt())
        Spacer(Modifier.height(13.dp))
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.End) {
            androidx.compose.runtime.CompositionLocalProvider(LocalBlazeContentColor provides
                (if (dark) SystemColors.blue.second else SystemColors.blue.first)) {
                BlazeText(stringResource(R.string.blazeui_color_hex), Modifier.weight(1f, fill = false), lineLimit = 1)
            }
            Spacer(Modifier.width(14.dp))
            ValueCapsule(hex, dark, width = 96f)
        }
    }
}

@Composable
private fun ValueCapsule(text: String, dark: Boolean, width: Float = 73f) {
    Box(Modifier.width(width.dp).height(32.dp).background(if (dark) Color(28, 28, 30) else Color.White, RoundedCornerShape(16.dp)),
        contentAlignment = Alignment.Center) { BlazeText(text, lineLimit = 1) }
}

@Composable
private fun OpacitySlider(selection: Color, onSelectionChange: (Color) -> Unit, modifier: Modifier) {
    val opaque = selection.copy(alpha = 1f)
    TrackSlider(selection.alpha, listOf(opaque.copy(alpha = 0f), opaque), opaque, { onSelectionChange(selection.copy(alpha = it)) },
        modifier, checkerboard = true, name = stringResource(R.string.blazeui_color_opacity))
}

@Composable
private fun TrackSlider(value: Float, colors: List<Color>, knob: Color, onChange: (Float) -> Unit, modifier: Modifier,
    checkerboard: Boolean, name: String) {
    val change by androidx.compose.runtime.rememberUpdatedState(onChange)
    Canvas(modifier.height(32.3.dp).then(sliderSemantics(value, 0f..1f, null, name) { change(it) }).pointerInput(Unit) {
        fun set(x: Float) {
            val r = 16f * density
            change(((x - r) / (size.width - 2f * r)).coerceIn(0f, 1f))
        }
        awaitEachGesture {
            val down = awaitFirstDown()
            set(down.position.x); down.consume()
            while (true) {
                val e = awaitPointerEvent()
                val c = e.changes.firstOrNull { it.id == down.id } ?: break
                if (!c.pressed) break
                set(c.position.x); c.consume()
            }
        }
    }) {
        val pt = density
        val r = size.height / 2f
        val path = androidx.compose.ui.graphics.Path().apply {
            addRoundRect(androidx.compose.ui.geometry.RoundRect(0f, 0f, size.width, size.height, CornerRadius(r)))
        }
        clipPath(path) {
            if (checkerboard) {
                val cell = 8f * pt
                for (y in 0..(size.height / cell).toInt()) for (x in 0..(size.width / cell).toInt()) {
                    drawRect(if ((x + y) % 2 == 0) Color(204, 204, 204) else Color.White, Offset(x * cell, y * cell), Size(cell, cell))
                }
            }
            drawRect(Brush.horizontalGradient(colors))
        }
        val cx = 16f * pt + value * (size.width - 32f * pt)
        val c = Offset(cx, size.height / 2f)
        drawCircle(Color.White, radius = 16.3f * pt, center = c)
        drawCircle(knob, radius = 13.3f * pt, center = c)
    }
}
