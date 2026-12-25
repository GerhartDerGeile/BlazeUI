package io.github.gerhartdergeile.blazeui

import androidx.compose.runtime.Immutable
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.unit.Dp
import kotlin.math.*

/**
 * Rest height of a [BlazeSheet], as SwiftUI's `PresentationDetent`: [Medium], [Large], [height] and [fraction].
 * A sheet takes one or more of them, like `.presentationDetents([.height(120), .medium, .large])`.
 */
@Immutable
class BlazeSheetDetent private constructor(private val kind: Int, private val value: Float) {
    override fun equals(other: Any?): Boolean = other is BlazeSheetDetent && other.kind == kind && other.value == value
    override fun hashCode(): Int = 31 * kind + value.hashCode()
    override fun toString(): String = when (kind) {
        KIND_MEDIUM -> "MEDIUM"; KIND_LARGE -> "LARGE"; KIND_HEIGHT -> "HEIGHT($value)"; else -> "FRACTION($value)"
    }

    internal val isMedium: Boolean get() = kind == KIND_MEDIUM
    internal val isLarge: Boolean get() = kind == KIND_LARGE

    internal fun unscaledSheet(large: Float): Float =
        if (kind == KIND_HEIGHT) value + BOTTOM_SAFE_AREA
        else value * (large - BOTTOM_SAFE_AREA) + BOTTOM_SAFE_AREA

    companion object {
        private const val KIND_MEDIUM = 0
        private const val KIND_LARGE = 1
        private const val KIND_HEIGHT = 2
        private const val KIND_FRACTION = 3
        /** About half the window, floating glass (SwiftUI `.medium`). */
        val Medium: BlazeSheetDetent = BlazeSheetDetent(KIND_MEDIUM, 0f)
        /** Full height below the status bar, opaque (SwiftUI `.large`). */
        val Large: BlazeSheetDetent = BlazeSheetDetent(KIND_LARGE, 0f)
        /** Content [height] above the bottom safe area (SwiftUI `.height(_)`). */
        fun height(height: Dp): BlazeSheetDetent {
            require(height.value.isFinite() && height.value > 0f) { "height must be positive" }
            return BlazeSheetDetent(KIND_HEIGHT, height.value)
        }
        /** [fraction] of the large height, 0 < fraction <= 1 (SwiftUI `.fraction(_)`). */
        fun fraction(fraction: Float): BlazeSheetDetent {
            require(fraction.isFinite() && fraction > 0f && fraction <= 1f) { "fraction must be in (0, 1]" }
            return BlazeSheetDetent(KIND_FRACTION, fraction)
        }
    }
}

internal const val BOTTOM_SAFE_AREA = 34f

internal fun GlassSheetMetrics(detents: List<BlazeSheetDetent>, window: Float, width: Float = 390f): GlassSheetMetrics =
    GlassSheetMetrics(window, width, detents)

internal fun GlassSheetMetrics(compactHeightDp: Float, window: Float, width: Float = 390f): GlassSheetMetrics =
    GlassSheetMetrics(window, width, listOf(BlazeSheetDetent.height(Dp(compactHeightDp)), BlazeSheetDetent.Medium, BlazeSheetDetent.Large))

internal class GlassSheetMetrics internal constructor(
    private val window: Float, private val width: Float, detents: List<BlazeSheetDetent>,
    internal val fullScreen: Boolean = false,
    internal val preferredCornerRadiusDp: Float? = null,
) {
    private val floatsAlways: Boolean = detents.none { it.isLarge }

    val detents: List<BlazeSheetDetent> = detents.distinct().also { require(it.isNotEmpty()) { "a sheet needs a detent" } }
        .sortedBy { height(it) }
    val smallest: BlazeSheetDetent get() = detents.first()
    val largest: BlazeSheetDetent get() = detents.last()
    val springStiffness get()=IosSheetSpring.stiffness
    fun height(detent: BlazeSheetDetent, container: Float=window): Float {
        if (fullScreen) return container
        val large=(container-47f).coerceAtLeast(1f)
        return when {
            detent.isLarge -> large
            detent.isMedium -> (461.333333f*(container/844f)*floatingScale).coerceAtMost(large)
            else -> visibleFromSheet(detent.unscaledSheet(large).coerceAtMost(large),container).coerceAtMost(large)
        }
    }
    private fun mediumSheet(container: Float) = height(BlazeSheetDetent.Medium,container)/floatingScale
    private fun attachedSheet(container: Float) = height(BlazeSheetDetent.Large,container)-SHEET_ATTACH_GAP
    private val floatingScale get()=(1f-16f/width).coerceIn(.1f,1f)
    fun sheetHeight(value: Float, container: Float=window): Float {
        if (fullScreen) return value
        if (floatsAlways && value/floatingScale < attachedSheet(container)) return value/floatingScale
        val hm=mediumSheet(container); val h0=attachedSheet(container)
        if(value<=hm*floatingScale) return value/floatingScale
        if(value>=h0 || h0<=hm) return value
        val a=2f*(8f/(h0-hm))/width; val b=1f-a*h0
        return (-b+sqrt(b*b+4f*a*value))/(2f*a)
    }
    fun inset(value: Float, container: Float=window): Float {
        if (fullScreen) return 0f
        if (floatsAlways && sheetHeight(value, container) < attachedSheet(container)) return 8f
        val hm=mediumSheet(container); val h0=attachedSheet(container)
        return if(h0<=hm) 0f else 8f*((h0-sheetHeight(value,container))/(h0-hm)).coerceIn(0f,1f)
    }
    fun contentScale(value: Float, container: Float=window)=(1f-2f*inset(value,container)/width).coerceIn(.1f,1f)
    private fun preferredOnScreen(value: Float, container: Float): Float? =
        preferredCornerRadiusDp?.let { min(it.coerceAtLeast(0f) * contentScale(value, container), value / 2f) }

    fun radius(value: Float, container: Float=window): Float {
        if (fullScreen) return 0f
        return preferredOnScreen(value, container) ?: min(38f * contentScale(value, container), value / 2f)
    }
    fun bottomRadius(value: Float, container: Float=window): Float {
        if (fullScreen) return 0f
        if(value>=height(BlazeSheetDetent.Large,container)-.5f) return 0f
        preferredOnScreen(value, container)?.let { return it }
        val d=inset(value,container)
        return min((DISPLAY_CORNER_RADIUS-d*d/8f)*contentScale(value,container),value/2f)
    }
    fun dimming(value: Float, container: Float=window): Float =
        dimming(value, BlazeSheetBackgroundInteraction.EnabledUpThrough(BlazeSheetDetent.Medium), container)

    fun dimmingAlpha(dark: Boolean): Float = presentationDim(dark)

    fun dimming(value: Float, interaction: BlazeSheetBackgroundInteraction, container: Float=window,
        dark: Boolean = false): Float = when (interaction) {
        BlazeSheetBackgroundInteraction.Enabled -> 0f
        BlazeSheetBackgroundInteraction.Automatic, BlazeSheetBackgroundInteraction.Disabled -> dimmingAlpha(dark)
        is BlazeSheetBackgroundInteraction.EnabledUpThrough -> {
            val up = sheetDetent(interaction.detent, container)
            val hl = height(BlazeSheetDetent.Large, container)
            if (hl <= up) 0f else dimmingAlpha(dark) * ((sheetHeight(value, container) - up) / (hl - up)).coerceIn(0f, 1f)
        }
    }
    fun opaque(value: Float, container: Float=window)=fullScreen || inset(value,container)<4f
    fun visibleFromSheet(sheet: Float, container: Float=window): Float {
        if (fullScreen) return sheet
        if (floatsAlways && sheet < attachedSheet(container)) return sheet*floatingScale
        val hm=mediumSheet(container); val h0=attachedSheet(container)
        val d=if(h0<=hm) 0f else 8f*((h0-sheet)/(h0-hm)).coerceIn(0f,1f)
        return sheet*(1f-2f*d/width).coerceIn(.1f,1f)
    }
    fun sheetDetent(detent: BlazeSheetDetent, container: Float=window)=sheetHeight(height(detent,container),container)
    fun release(sheet: Float, velocity: Float, container: Float=window)=SheetReleasePhysics.decide(sheet,velocity,detents.map { sheetDetent(it,container) })
    fun highSpeed(velocity: Float)=abs(velocity)>=SheetReleasePhysics.highSpeedThresholdDpSec
    fun shouldDismissOnRelease(sheet: Float, velocity: Float, container: Float=window): Boolean {
        val low = sheetDetent(smallest, container)
        val effective = if (abs(velocity) < SheetReleasePhysics.minimumProjectionSpeedDpSec) 0f else velocity
        val projected = sheet + effective * SheetReleasePhysics.projectionFactorSeconds
        return projected < low * 0.5f || (velocity <= -SheetReleasePhysics.highSpeedThresholdDpSec && sheet < low)
    }

    fun resistedSheet(raw: Float, container: Float=window): Float = resistedSheet(raw, dismissible = false, container = container)

    fun resistedSheet(raw: Float, dismissible: Boolean, container: Float=window): Float {
        val low=sheetDetent(smallest,container); val high=sheetDetent(largest,container)
        val extent=height(BlazeSheetDetent.Large,container)/4f
        return when {
            raw<low -> if (dismissible) raw.coerceAtLeast(0f) else low+IosSheetSpring.rubberBand(raw-low,extent)
            raw>high -> high
            else -> raw
        }
    }
    fun shown(value: Float, container: Float=window, slide: Boolean=true)=if(slide) max(value,height(smallest,container)) else value
    fun drop(value: Float, container: Float=window, slide: Boolean=true)=shown(value,container,slide)-value
    fun visibleHeight(height: Float, presentation: Float): Float {
        val edge=(height+inset(height))*presentation.coerceIn(0f,1f)
        var result=height
        repeat(4) { result=(edge-inset(result)).coerceAtLeast(0f) }
        return result
    }
    fun rect(widthPx: Float, density: Float, value: Float, slide: Boolean=true): Rect {
        val i=inset(value)*density
        val top=window*density-i-value*density
        return Rect(i,top,widthPx-i,top+shown(value,window,slide)*density)
    }
}

internal const val SHEET_ATTACH_GAP = 10f

internal const val SHEET_OPAQUE_STIFFNESS = 333.3333f

internal const val SHEET_KEYBOARD_STIFFNESS = 555.027f

internal const val DISPLAY_CORNER_RADIUS = 47.33f

internal const val SHEET_PAN_HYSTERESIS = 10f
