package io.github.gerhartdergeile.blazeui

import android.app.Activity
import android.content.ContextWrapper
import android.graphics.Bitmap
import android.graphics.Rect
import android.os.Handler
import android.os.Looper
import android.view.PixelCopy
import android.view.View
import android.view.WindowInsetsController
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import kotlinx.coroutines.delay
import kotlinx.coroutines.suspendCancellableCoroutine
import kotlin.coroutines.resume

internal object StatusBarLuma {
    const val TO_DARK_SYMBOLS = 180f / 255f
    const val TO_LIGHT_SYMBOLS = 96f / 255f

    const val INTERVAL_MS = 250L

    fun lightSymbols(current: Boolean, luma: Float): Boolean = when {
        current && luma > TO_DARK_SYMBOLS -> false
        !current && luma < TO_LIGHT_SYMBOLS -> true
        else -> current
    }

    fun luma(pixels: IntArray): Float {
        if (pixels.isEmpty()) return 0f
        var sum = 0.0
        for (p in pixels) {
            val r = (p shr 16) and 0xFF; val g = (p shr 8) and 0xFF; val b = p and 0xFF
            sum += 0.2126 * r + 0.7152 * g + 0.0722 * b
        }
        return (sum / pixels.size / 255.0).toFloat()
    }
}

@Composable
internal fun TrackStatusBarLuma(view: View, dark: Boolean) {
    val window = generateSequence(view.context) { (it as? ContextWrapper)?.baseContext }
        .filterIsInstance<Activity>().firstOrNull()?.window ?: return
    val bars = view.windowInsetsController ?: return
    val mask = WindowInsetsController.APPEARANCE_LIGHT_STATUS_BARS
    DisposableEffect(view) {
        val before = bars.systemBarsAppearance and mask
        onDispose { bars.setSystemBarsAppearance(before, mask) }
    }
    LaunchedEffect(view, dark) {
        var light = dark
        bars.setSystemBarsAppearance(if (light) 0 else mask, mask)
        val handler = Handler(Looper.getMainLooper())
        val sample = Bitmap.createBitmap(32, 4, Bitmap.Config.ARGB_8888)
        val pixels = IntArray(sample.width * sample.height)
        try {
        while (true) {
            delay(StatusBarLuma.INTERVAL_MS)
            val top = view.rootWindowInsets?.getInsets(android.view.WindowInsets.Type.statusBars())?.top ?: 0
            if (top <= 0 || view.width <= 0 || !view.isAttachedToWindow) continue
            val ok = suspendCancellableCoroutine { cont ->
                runCatching {
                    PixelCopy.request(window, Rect(0, 0, view.rootView.width, top), sample,
                        { result -> if (cont.isActive) cont.resume(result == PixelCopy.SUCCESS) }, handler)
                }.onFailure { if (cont.isActive) cont.resume(false) }
            }
            if (!ok) continue
            sample.getPixels(pixels, 0, sample.width, 0, 0, sample.width, sample.height)
            val next = StatusBarLuma.lightSymbols(light, StatusBarLuma.luma(pixels))
            if (next != light) {
                light = next
                bars.setSystemBarsAppearance(if (light) 0 else mask, mask)
            }
        }
        } finally {
            sample.recycle()
        }
    }
}
