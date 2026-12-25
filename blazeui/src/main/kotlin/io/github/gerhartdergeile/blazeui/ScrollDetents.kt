package io.github.gerhartdergeile.blazeui

import androidx.compose.runtime.Stable
import androidx.compose.runtime.compositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

@Stable
internal class ScrollDetents(initialOpen: Boolean) {
    var revealable: () -> Float = { 0f }
    var collapsible: () -> Float = { 0f }
    var open by mutableStateOf(initialOpen)
}

internal val LocalScrollDetents = compositionLocalOf<ScrollDetents?> { null }

internal fun scrollDetentOffsets(revealable: Double, collapsible: Double, canScroll: Boolean): DoubleArray {
    val list = ArrayList<Double>(3)
    if (revealable > 0.0) list += -revealable
    list += 0.0
    if (collapsible > 0.0 && canScroll) list += collapsible
    return list.toDoubleArray()
}

internal fun retargetToDetent(target: Double, detents: DoubleArray): Double {
    if (detents.size < 2) return target
    if (target <= detents.first() || target >= detents.last()) return target
    for (i in 0 until detents.size - 1) {
        val a = detents[i]
        val b = detents[i + 1]
        if (target in a..b) return if ((a + b) * 0.5 >= target) a else b
    }
    return target
}

internal fun revealableShown(pullPt: Double, revealable: Double, dimensionPt: Double): Double =
    if (pullPt <= revealable || revealable <= 0.0) {
        if (revealable > 0.0 && pullPt >= 0.0) pullPt else IosScrollBounce.rubberBand(pullPt, dimensionPt)
    } else {
        revealable + IosScrollBounce.rubberBand(pullPt - revealable, dimensionPt)
    }

internal fun revealablePull(shownPt: Double, revealable: Double, dimensionPt: Double): Double =
    if (revealable > 0.0 && shownPt >= 0.0) {
        if (shownPt <= revealable) shownPt else revealable + IosScrollBounce.pullFor(shownPt - revealable, dimensionPt)
    } else {
        IosScrollBounce.pullFor(shownPt, dimensionPt)
    }
