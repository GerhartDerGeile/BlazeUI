package io.github.gerhartdergeile.blazeui

import androidx.compose.runtime.Immutable
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.graphics.vector.VectorGroup
import androidx.compose.ui.graphics.vector.VectorNode
import androidx.compose.ui.graphics.vector.VectorPath
import androidx.compose.ui.graphics.vector.toPath

/**
 * A symbol for tabs, bar buttons and labels, as SwiftUI's `Image(systemName)` or `Image(_)`.
 *
 * The iOS SF Symbols may not be used on Android. Any other symbol comes as an [ImageVector], for example from Material
 * Icons: `BlazeSymbol(Icons.Rounded.Home)`. It is drawn in the colour of the place it sits in (as SwiftUI renders
 * symbols as templates).
 */
@Immutable
class BlazeSymbol private constructor(
    /** Built-in symbol identifier; null for a symbol from an [image]. */
    val systemName: String?,
    /** The drawing of a symbol from outside BlazeUI; null for a built-in symbol. */
    val image: ImageVector?,
    internal val tab: GlassTabSymbol? = null,
    internal val bar: GlassBarSymbol? = null,
    internal val label: GlassLabelGlyph? = null,
    internal val drawing: ImageVector? = null,
    internal val tabBox: Float? = null,
    /** Share of the symbol's parts that are lit, 0 to 1, see [withVariableValue]; null = all. */
    val variableValue: Float? = null,
) {
    /**
     * SwiftUI `Image(systemName:variableValue)`: this symbol with only a [value] (0 to 1) of its parts lit, the others
     * dimmed, such as the strength of a network. Symbols without such parts ([Wifi] and [Cellularbars] have them) stay
     * whole.
     */
    fun withVariableValue(value: Float): BlazeSymbol = when (systemName) {
        "wifi" -> BlazeSymbol(systemName, null, drawing = GlassSymbolDrawings.wifi(value), variableValue = value.coerceIn(0f, 1f))
        "cellularbars" -> BlazeSymbol(systemName, null, drawing = GlassSymbolDrawings.cellularbars(value), variableValue = value.coerceIn(0f, 1f))
        else -> this
    }

    internal val filled: BlazeSymbol get() = fillVariants[this] ?: this

    internal val vector: ImageVector? get() = image ?: drawing

    override fun equals(other: Any?): Boolean =
        other is BlazeSymbol && other.systemName == systemName && other.image == image && other.variableValue == variableValue
    override fun hashCode(): Int = 31 * (systemName?.hashCode() ?: 0) + (image?.hashCode() ?: 0)
    override fun toString(): String = "BlazeSymbol(${systemName ?: image?.name})"

    companion object {
        operator fun invoke(image: ImageVector): BlazeSymbol = BlazeSymbol(null, image)

        /** `list.bullet` */
        val ListBullet: BlazeSymbol = BlazeSymbol("list.bullet", null, tab = GlassTabSymbol.LIST_BULLET)
        /** `square.fill` */
        val SquareFill: BlazeSymbol = BlazeSymbol("square.fill", null, tab = GlassTabSymbol.SQUARE_FILL)
        /** `circle.grid.3x3.fill` */
        val CircleGrid3x3Fill: BlazeSymbol = BlazeSymbol("circle.grid.3x3.fill", null, tab = GlassTabSymbol.CIRCLE_GRID_3X3_FILL)
        /** `list.number` */
        val ListNumber: BlazeSymbol = BlazeSymbol("list.number", null, tab = GlassTabSymbol.LIST_NUMBER)
        /** `slider.horizontal.3` */
        val SliderHorizontal3: BlazeSymbol = BlazeSymbol("slider.horizontal.3", null, tab = GlassTabSymbol.SLIDER_HORIZONTAL_3)
        /** `info.circle.fill` */
        val InfoCircleFill: BlazeSymbol = BlazeSymbol("info.circle.fill", null, tab = GlassTabSymbol.INFO_CIRCLE_FILL)
        /** `magnifyingglass` */
        val MagnifyingGlass: BlazeSymbol = BlazeSymbol("magnifyingglass", null,
            tab = GlassTabSymbol.MAGNIFYINGGLASS, bar = GlassBarSymbol.MAGNIFYINGGLASS)
        /** `chevron.backward` */
        val ChevronBackward: BlazeSymbol = BlazeSymbol("chevron.backward", null, bar = GlassBarSymbol.CHEVRON_BACKWARD)
        /** `square.and.arrow.up` */
        val SquareAndArrowUp: BlazeSymbol = BlazeSymbol("square.and.arrow.up", null, bar = GlassBarSymbol.SQUARE_AND_ARROW_UP)
        /** `star` */
        val Star: BlazeSymbol = BlazeSymbol("star", null, bar = GlassBarSymbol.STAR)
        /** `xmark` */
        val XMark: BlazeSymbol = BlazeSymbol("xmark", null, bar = GlassBarSymbol.XMARK)
        /** `sidebar.left` */
        val SidebarLeft: BlazeSymbol = BlazeSymbol("sidebar.left", null, bar = GlassBarSymbol.SIDEBAR_LEFT)
        /** `sparkles` */
        val Sparkles: BlazeSymbol = BlazeSymbol("sparkles", null, label = GlassLabelGlyph.SPARKLES)
        /** `play.fill` */
        val PlayFill: BlazeSymbol = BlazeSymbol("play.fill", null, label = GlassLabelGlyph.PLAY_FILL)
        /** `checkmark.circle.fill` */
        val CheckmarkCircleFill: BlazeSymbol = BlazeSymbol("checkmark.circle.fill", null, label = GlassLabelGlyph.CHECKMARK_CIRCLE_FILL)

        private fun drawn(image: ImageVector, tabBox: Float? = null): BlazeSymbol =
            BlazeSymbol(image.name, null, drawing = image, tabBox = tabBox)

        /** `plus` */
        val Plus: BlazeSymbol = drawn(GlassSymbolDrawings.Plus)
        /** `minus` */
        val Minus: BlazeSymbol = drawn(GlassSymbolDrawings.Minus)
        /** `checkmark` */
        val Checkmark: BlazeSymbol = drawn(GlassSymbolDrawings.Checkmark)
        /** `chevron.left` */
        val ChevronLeft: BlazeSymbol = drawn(GlassSymbolDrawings.ChevronLeft)
        /** `chevron.right` */
        val ChevronRight: BlazeSymbol = drawn(GlassSymbolDrawings.ChevronRight)
        /** `chevron.up` */
        val ChevronUp: BlazeSymbol = drawn(GlassSymbolDrawings.ChevronUp)
        /** `chevron.down` */
        val ChevronDown: BlazeSymbol = drawn(GlassSymbolDrawings.ChevronDown)
        /** `info.circle` */
        val InfoCircle: BlazeSymbol = drawn(GlassSymbolDrawings.InfoCircle)
        /** `plus.circle` */
        val PlusCircle: BlazeSymbol = drawn(GlassSymbolDrawings.PlusCircle)
        /** `xmark.circle` */
        val XMarkCircle: BlazeSymbol = drawn(GlassSymbolDrawings.XMarkCircle)
        /** `ellipsis` */
        val Ellipsis: BlazeSymbol = drawn(GlassSymbolDrawings.Ellipsis)
        /** `ellipsis.circle` */
        val EllipsisCircle: BlazeSymbol = drawn(GlassSymbolDrawings.EllipsisCircle)
        /** `trash` */
        val Trash: BlazeSymbol = drawn(GlassSymbolDrawings.Trash)
        /** `trash.fill` */
        val TrashFill: BlazeSymbol = drawn(GlassSymbolDrawings.TrashFill)
        /** `square.and.pencil` */
        val SquareAndPencil: BlazeSymbol = drawn(GlassSymbolDrawings.SquareAndPencil)
        /** `pencil` */
        val Pencil: BlazeSymbol = drawn(GlassSymbolDrawings.Pencil)
        /** `arrow.left` */
        val ArrowLeft: BlazeSymbol = drawn(GlassSymbolDrawings.ArrowLeft)
        /** `arrow.right` */
        val ArrowRight: BlazeSymbol = drawn(GlassSymbolDrawings.ArrowRight)
        /** `arrow.up` */
        val ArrowUp: BlazeSymbol = drawn(GlassSymbolDrawings.ArrowUp)
        /** `arrow.up.arrow.down` */
        val ArrowUpArrowDown: BlazeSymbol = drawn(GlassSymbolDrawings.ArrowUpArrowDown)
        /** `gearshape` */
        val Gearshape: BlazeSymbol = drawn(GlassSymbolDrawings.Gearshape)
        /** `heart` */
        val Heart: BlazeSymbol = drawn(GlassSymbolDrawings.Heart)
        /** `heart.fill` */
        val HeartFill: BlazeSymbol = drawn(GlassSymbolDrawings.HeartFill)
        /** `star.fill` */
        val StarFill: BlazeSymbol = drawn(GlassSymbolDrawings.StarFill, tabBox = 24f * 1.49f)
        /** `bookmark.fill` */
        val BookmarkFill: BlazeSymbol = drawn(GlassSymbolDrawings.BookmarkFill)
        /** `folder.fill` */
        val FolderFill: BlazeSymbol = drawn(GlassSymbolDrawings.FolderFill)
        /** `person.fill` */
        val PersonFill: BlazeSymbol = drawn(GlassSymbolDrawings.PersonFill)
        /** `person` */
        val Person: BlazeSymbol = drawn(GlassSymbolDrawings.Person)
        /** `person.circle` */
        val PersonCircle: BlazeSymbol = drawn(GlassSymbolDrawings.PersonCircle)
        /** `folder` */
        val Folder: BlazeSymbol = drawn(GlassSymbolDrawings.Folder)
        /** `bell` */
        val Bell: BlazeSymbol = drawn(GlassSymbolDrawings.Bell)
        /** `house` */
        val House: BlazeSymbol = drawn(GlassSymbolDrawings.House)
        /** `calendar` */
        val Calendar: BlazeSymbol = drawn(GlassSymbolDrawings.Calendar)
        /** `clock` */
        val Clock: BlazeSymbol = drawn(GlassSymbolDrawings.Clock)
        /** `bookmark` */
        val Bookmark: BlazeSymbol = drawn(GlassSymbolDrawings.Bookmark)
        /** `paperplane` */
        val PaperPlane: BlazeSymbol = drawn(GlassSymbolDrawings.PaperPlane)
        /** `envelope` */
        val Envelope: BlazeSymbol = drawn(GlassSymbolDrawings.Envelope)
        /** `speaker.fill` */
        val SpeakerFill: BlazeSymbol = drawn(GlassSymbolDrawings.SpeakerFill)
        /** `speaker.wave.2.fill` */
        val SpeakerWave2Fill: BlazeSymbol = drawn(GlassSymbolDrawings.SpeakerWave2Fill)
        /** `speaker.wave.3.fill` */
        val SpeakerWave3Fill: BlazeSymbol = drawn(GlassSymbolDrawings.SpeakerWave3Fill)
        /** `backward.fill` */
        val BackwardFill: BlazeSymbol = drawn(GlassSymbolDrawings.BackwardFill)
        /** `forward.fill` */
        val ForwardFill: BlazeSymbol = drawn(GlassSymbolDrawings.ForwardFill)
        /** `pause.fill` */
        val PauseFill: BlazeSymbol = drawn(GlassSymbolDrawings.PauseFill)
        /** `airplane` */
        val Airplane: BlazeSymbol = drawn(GlassSymbolDrawings.Airplane)
        /** `wifi` */
        val Wifi: BlazeSymbol = drawn(GlassSymbolDrawings.Wifi)
        /** `cellularbars` */
        val Cellularbars: BlazeSymbol = drawn(GlassSymbolDrawings.Cellularbars)
        /** `sun.max.fill` */
        val SunMaxFill: BlazeSymbol = drawn(GlassSymbolDrawings.SunMaxFill)
        /** `moon.fill` */
        val MoonFill: BlazeSymbol = drawn(GlassSymbolDrawings.MoonFill)
        /** `music.note` */
        val MusicNote: BlazeSymbol = drawn(GlassSymbolDrawings.MusicNote)
        /** `antenna.radiowaves.left.and.right` */
        val AntennaRadiowavesLeftAndRight: BlazeSymbol = drawn(GlassSymbolDrawings.AntennaRadiowavesLeftAndRight)
        /** `alarm` */
        val Alarm: BlazeSymbol = drawn(GlassSymbolDrawings.Alarm)
        /** `mic` */
        val Mic: BlazeSymbol = drawn(GlassSymbolDrawings.Mic)
        /** `mic.fill` */
        val MicFill: BlazeSymbol = drawn(GlassSymbolDrawings.MicFill)
        /** `stopwatch` */
        val Stopwatch: BlazeSymbol = drawn(GlassSymbolDrawings.Stopwatch)
        /** `personalhotspot` */
        val Personalhotspot: BlazeSymbol = drawn(GlassSymbolDrawings.Personalhotspot)
        /** `personalhotspot.slash` */
        val PersonalhotspotSlash: BlazeSymbol = drawn(GlassSymbolDrawings.PersonalhotspotSlash)
        /** `circle.righthalf.filled.inverse`, the Control Center's dark mode. */
        val CircleRighthalfFilledInverse: BlazeSymbol = drawn(GlassSymbolDrawings.CircleRighthalfFilledInverse)
        /** `flashlight.off.fill` */
        val FlashlightOffFill: BlazeSymbol = drawn(GlassSymbolDrawings.FlashlightOffFill)
        /** `flashlight.on.fill`; on a control the switch moves up and down with its state either way. */
        val FlashlightOnFill: BlazeSymbol = drawn(GlassSymbolDrawings.FlashlightOnFill)
        /** `timer` */
        val Timer: BlazeSymbol = drawn(GlassSymbolDrawings.Timer)
        /** `camera.fill` */
        val CameraFill: BlazeSymbol = drawn(GlassSymbolDrawings.CameraFill)
        /** `record.circle` */
        val RecordCircle: BlazeSymbol = drawn(GlassSymbolDrawings.RecordCircle)
        /** `wifi.slash` */
        val WifiSlash: BlazeSymbol = drawn(GlassSymbolDrawings.WifiSlash)
        /** `lock.rotation` */
        val LockRotation: BlazeSymbol = drawn(GlassSymbolDrawings.LockRotation)
        /** `lock.open.rotation` */
        val LockOpenRotation: BlazeSymbol = drawn(GlassSymbolDrawings.LockOpenRotation)
        /** `battery.25percent` */
        val Battery25Percent: BlazeSymbol = drawn(GlassSymbolDrawings.Battery25Percent)
        /** `qrcode.viewfinder` */
        val QrcodeViewfinder: BlazeSymbol = drawn(GlassSymbolDrawings.QrcodeViewfinder)
        /** `network` */
        val Network: BlazeSymbol = drawn(GlassSymbolDrawings.Network)
        /** `audio.output` */
        val AudioOutput: BlazeSymbol = drawn(GlassSymbolDrawings.AudioOutput)
        /** `power` */
        val Power: BlazeSymbol = drawn(GlassSymbolDrawings.Power)

        private val fillVariants: Map<BlazeSymbol, BlazeSymbol> by lazy {
            mapOf(Star to StarFill, Heart to HeartFill, InfoCircle to InfoCircleFill, Bookmark to BookmarkFill,
                Folder to FolderFill, Person to PersonFill, Trash to TrashFill, Mic to MicFill)
        }

        internal fun of(bar: GlassBarSymbol): BlazeSymbol = when (bar) {
            GlassBarSymbol.CHEVRON_BACKWARD -> ChevronBackward
            GlassBarSymbol.SQUARE_AND_ARROW_UP -> SquareAndArrowUp
            GlassBarSymbol.STAR -> Star
            GlassBarSymbol.XMARK -> XMark
            GlassBarSymbol.MAGNIFYINGGLASS -> MagnifyingGlass
            GlassBarSymbol.SIDEBAR_LEFT -> SidebarLeft
        }
    }
}

internal const val IMAGE_SYMBOL_BOX = 24f

internal fun DrawScope.drawSymbolInTab(tabSymbol: BlazeSymbol, c: Offset, color: Color) {
    val symbol = tabSymbol.filled
    when {
        symbol.tab != null -> drawTabSymbol(symbol.tab, c, color)
        symbol.vector != null -> drawImageSymbol(symbol.vector!!, c, (symbol.tabBox ?: IMAGE_SYMBOL_BOX) * density, color)
        symbol.bar != null -> drawBarSymbol(symbol.bar, c, color, bold = true)
        symbol.label != null -> scale(TAB_SYMBOL_SCALE, pivot = c) {
            drawLabelGlyphCentered(symbol.label, c, BlazeTextStyle.Body, bold = true, color)
        }
    }
}

internal const val TAB_SYMBOL_SCALE = 1.38f

internal const val BAR_SYMBOL_SCALE = 1.31f

internal fun DrawScope.drawSymbolInBar(symbol: BlazeSymbol, c: Offset, color: Color, bold: Boolean) {
    when {
        symbol.bar != null -> drawBarSymbol(symbol.bar, c, color, bold)
        symbol.iosDrawingMetrics != null -> {
            val m = symbol.iosDrawingMetrics!!
            translate(c.x - m.width * BAR_SYMBOL_SCALE * density / 2f, c.y - m.height * BAR_SYMBOL_SCALE * density / 2f) {
                drawInIosInk(symbol.drawing!!, m, BAR_SYMBOL_SCALE, color)
            }
        }
        symbol.vector != null -> drawImageSymbol(symbol.vector!!, c, IMAGE_SYMBOL_BOX * density, color)
        symbol.tab != null -> drawTabSymbol(symbol.tab, c, color)
        symbol.label != null -> drawLabelGlyphCentered(symbol.label, c, BlazeTextStyle.Body, bold, color)
    }
}

internal fun DrawScope.drawImageSymbol(image: ImageVector, c: Offset, box: Float, color: Color) {
    val scale = box / maxOf(image.viewportWidth, image.viewportHeight)
    val w = image.viewportWidth * scale
    val h = image.viewportHeight * scale
    translate(c.x - w / 2f, c.y - h / 2f) {
        withTransform({ scale(scale, scale, pivot = Offset.Zero) }) { drawVectorNode(image.root, color) }
    }
}

internal fun DrawScope.drawVectorNode(node: VectorNode, color: Color) {
    when (node) {
        is VectorGroup -> withTransform({
            translate(node.translationX + node.pivotX, node.translationY + node.pivotY)
            rotate(node.rotation, pivot = Offset.Zero)
            scale(node.scaleX, node.scaleY, pivot = Offset.Zero)
            translate(-node.pivotX, -node.pivotY)
        }) { for (child in node) drawVectorNode(child, color) }
        is VectorPath -> {
            val path = node.pathData.toPath().apply { fillType = node.pathFillType }
            if (node.fill != null) drawPath(path, color, alpha = node.fillAlpha)
            if (node.stroke != null && node.strokeLineWidth > 0f) drawPath(path, color, alpha = node.strokeAlpha,
                style = Stroke(node.strokeLineWidth, node.strokeLineMiter, node.strokeLineCap, node.strokeLineJoin))
        }
    }
}

internal fun DrawScope.drawLabelGlyphCentered(glyph: GlassLabelGlyph, c: Offset, style: BlazeTextStyle, bold: Boolean, color: Color) {
    val scale = style.size / 17f
    val box = glyph.box
    val size = Size(box.first * scale * density, box.second * scale * density)
    translate(c.x - size.width / 2f, c.y - size.height / 2f) { drawLabelGlyph(glyph, size, scale, labelGlyphBend(style, bold), color) }
}
