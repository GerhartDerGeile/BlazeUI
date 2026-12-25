package io.github.gerhartdergeile.blazeui

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.input.pointer.util.VelocityTracker

internal class SheetDragVelocity(downUptimeMs: Long) {
    private val tracker = VelocityTracker()
    private var position = Offset.Zero

    init { tracker.addPosition(downUptimeMs, position) }

    fun addDelta(uptimeMs: Long, deltaYPx: Float) {
        position += Offset(0f, deltaYPx)
        tracker.addPosition(uptimeMs, position)
    }

    fun releaseVelocityPxSec(upUptimeMs: Long, finalDeltaYPx: Float = 0f): Float {
        position += Offset(0f, finalDeltaYPx)
        tracker.addPosition(upUptimeMs, position)
        return tracker.calculateVelocity().y
    }
}
