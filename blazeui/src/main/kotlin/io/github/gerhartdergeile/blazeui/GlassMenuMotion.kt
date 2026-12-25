package io.github.gerhartdergeile.blazeui

internal data class GlassMorphShape(val cx: Double, val cy: Double, val width: Double, val height: Double,
    val radius: Double, val scale: Double)

internal data class GlassMorphLabel(val cx: Double, val cy: Double, val scale: Double)

internal data class GlassMenuFrame(
    val progress: Double,
    val menu: GlassMorphShape, val source: GlassMorphShape?,
    val blur: Double,
    val settled: Boolean,
    val depth: Double = progress,
    val lens: Double = 0.0, val lensHeight: Double = 0.0,
    val contentScale: Double = 1.0,
    val label: GlassMorphLabel? = null,
    val captureScale: Float = GlassProfile.SHEET_CAPTURE_SCALE,
    val softness: Double = 0.0,
    val listAlpha: Double = progress.coerceIn(0.0, 1.0), val labelAlpha: Double = (1 - progress).coerceIn(0.0, 1.0),
    val fromButton: Double = 0.0,
)

internal class GlassMenuFade {
    private val share = GlassSpringTrack(0.0)
    private val view = GlassSpringTrack(1.0)

    fun open(now: Double, fresh: Boolean) {
        share.animate(now, 1.0, 1.0, 0.2)
        if (fresh) view.snap(1.0) else view.animate(now, 1.0, 0.86, 0.344)
    }

    fun close(now: Double) {
        share.animate(now, 0.0, 1.0, 0.2)
        view.animate(now, 0.0, 0.86, 0.344)
    }

    fun list(now: Double, p: Double) = p.coerceIn(0.0, 1.0) * share.value(now).coerceIn(0.0, 1.0) * view.value(now).coerceIn(0.0, 1.0)
    fun label(now: Double, p: Double) = (1 - p).coerceIn(0.0, 1.0) * (1 - share.value(now)).coerceIn(0.0, 1.0)
    fun settled(now: Double) = share.settled(now, 0.004) && view.settled(now, 0.004)
}

internal class GlassMenuMotion {
    private val p = GlassSpringTrack(0.0)
    private val squeeze = GlassSpringTrack(0.0)
    private val corner = GlassSpringTrack(0.0)
    private val arc = GlassSpringTrack(0.0)
    private val sourceArc = GlassSpringTrack(0.0)
    private val blur = GlassSpringTrack(0.0)
    private val depth = GlassSpringTrack(0.0)
    private val bulge = GlassSpringTrack(0.0)
    private val bulgeStart = GlassSpringTrack(0.0)
    private val softness = GlassSpringTrack(0.0)
    private val fade = GlassMenuFade()
    private val fromButton = GlassSpringTrack(0.0)
    private val later = ArrayList<Pair<Double, (Double) -> Unit>>()
    private var closing = false
    private var start = 0.0

    fun open(now: Double) {
        catchUp(now); later.clear(); closing = false; start = now
        val fresh = p.settled(now)
        fade.open(now, fresh)
        if (fresh) fromButton.snap(0.0) else fromButton.animate(now, 0.0, 1.0, 0.2)
        p.animate(now, 1.0, 0.75, 0.35)
        depth.animate(now, 1.0, 0.75, 0.35)
        if (bulge.settled(now)) bulgeStart.snap(1.0)
        bulge.animate(now, 1.0, 0.75, 0.35); bulgeStart.animate(now, 0.0, 0.75, 0.35)
        later += now + 0.0829 to { t -> bulge.animate(t, 0.0, 1.0, 0.419); bulgeStart.animate(t, 0.0, 1.0, 0.419) }
        squeeze.animate(now, 1.0, 1.0, 0.21)
        softness.animate(now, SOFTNESS, 1.0, 0.07)
        later += now + 0.18 to { t -> softness.animate(t, 0.0, 1.0, 0.419) }
        corner.snap(CORNER_HOLD)
        later += now + 0.1 to { t -> corner.animate(t, 0.0, 0.72, 0.34) }
        arc.animate(now, 0.9635, 0.4457, 0.4291)
        later += now + 0.0811 to { t -> arc.animate(t, 0.0, 0.6908, 0.3448) }
        blur.animate(now, 4.0, 1.0, 0.21)
        later += now + 0.0845 to { t -> blur.animate(t, 0.0, 0.8212, 0.308) }
    }

    fun close(now: Double) {
        catchUp(now); later.clear(); closing = true; start = now
        fade.close(now)
        if (p.value(now) > 0.97) fromButton.snap(1.0) else fromButton.animate(now, 1.0, 1.0, 0.2)
        p.animate(now, 0.0, 0.796, 0.494)
        depth.animate(now, 0.0, 0.84, 0.356)
        bulgeStart.snap(0.0); bulge.animate(now, 1.0, 0.796, 0.494)
        later += now + 0.0696 to { t -> bulge.animate(t, 0.0, 0.995, 0.282) }
        softness.animate(now, SOFTNESS, 1.0, 0.07)
        later += now + 0.078 to { t -> softness.animate(t, 0.0, 1.0, 0.419) }
        arc.animate(now, 0.902, 0.845, 0.158)
        later += now + 0.0358 to { t -> arc.animate(t, 0.0, 0.867, 0.324) }
        sourceArc.animate(now, -0.468, 0.3655, 0.843)
        later += now + 0.125 to { t -> sourceArc.animate(t, 0.0, 0.763, 0.494) }
        blur.animate(now, 4.0, 0.931, 0.224)
        later += now + 0.0702 to { t -> blur.animate(t, 0.0, 0.815, 0.311) }
    }

    private fun catchUp(now: Double) {
        later.sortBy { it.first }
        while (later.isNotEmpty() && later[0].first <= now) later.removeAt(0).let { (t, f) -> f(t) }
    }

    fun frame(now: Double, button: DoubleArray, menu: DoubleArray, glassRadius: Double? = null): GlassMenuFrame {
        catchUp(now)
        val q = p.value(now)
        val dx = menu[0] - button[0]; val dy = menu[1] - button[1]
        val w = menu[2]; val h = menu[3]
        val short = minOf(button[2], button[3])
        val scale0 = short / 2.0 / w
        val scale = scale0 + (1 - scale0) * q
        val layerH = w + (h - w) * q
        val radius = if (closing) w / 2 + (MENU_CORNER - w / 2) * q else MENU_CORNER + corner.value(now)
        val shape = GlassMorphShape(button[0] + q * dx, button[1] + q * dy + arc.value(now) * dy, w * scale, layerH * scale,
            minOf(radius.coerceAtLeast(0.0), layerH / 2, w / 2) * scale, scale)
        val k = if (closing) q else squeeze.value(now)
        val sScale = (1 - 0.75 * q).coerceAtLeast(0.01)
        val sw = button[2] + (short - button[2]) * k
        val source = GlassMorphShape(button[0] + 0.255 * q * dx, button[1] + 0.255 * q * dy + sourceArc.value(now) * dy,
            sw * sScale, button[3] * sScale, (glassRadius ?: (short / 2 * q)).coerceIn(0.0, short / 2) * sScale, sScale)
        val done = later.isEmpty() && p.settled(now) && arc.settled(now) && corner.settled(now, 0.05) && blur.settled(now, 0.02) && sourceArc.settled(now) &&
            bulge.settled(now, 0.002) && depth.settled(now) && softness.settled(now, 0.1) && fade.settled(now)
        val reach = LENS * (if (closing) short else minOf(w, h))
        val lens = reach * bulge.value(now)
        val rawBlur = blur.value(now)
        val fit = (sw / button[2]).let { if (it >= LABEL_FIT) it else 1.0 }
        val label = GlassMorphLabel(source.cx - source.width / 2 + button[2] / 2 * sScale * fit,
            source.cy - source.height / 2 + button[3] / 2 * sScale * fit, sScale * fit)
        return GlassMenuFrame(q, shape, source, rawBlur.coerceAtLeast(0.0), done, depth.value(now),
            lens.coerceAtLeast(0.0), (lens + LENS_START * bulgeStart.value(now)).coerceAtLeast(0.0),
            1 + CONTENT_GROWTH * rawBlur, label,
            if (closing) 1f else GlassProfile.SHEET_CAPTURE_SCALE,
            softness.value(now).coerceAtLeast(0.0), fade.list(now, q), fade.label(now, q), fromButton.value(now).coerceIn(0.0, 1.0))
    }

    companion object {
        const val SOFTNESS = 20.0
        const val CONTENT_GROWTH = 0.1625
        const val LABEL_FIT = 0.7071
        const val LENS = 0.3
        const val LENS_START = 20.0
        const val MENU_CORNER = 32.0
        private const val CORNER_HOLD = 115.77
    }
}

internal class GlassContextMenuMotion {
    private val p = GlassSpringTrack(0.0)
    private val dim = GlassSpringTrack(0.0)
    private val lift = GlassSpringTrack(0.0)

    private val panX = GlassSpringTrack(0.0)
    private val panY = GlassSpringTrack(0.0)

    private var pressedAt: Double? = null
    private var closing = false
    private val fade = GlassMenuFade()

    val pressing: Boolean get() = pressedAt != null

    fun press(now: Double) { pressedAt = now }

    fun cancelPress(now: Double, side: Double) {
        pressedAt?.let { lift.snap(pressLift(now - it, side)) }; pressedAt = null; lift.animate(now, 0.0, 0.6, 0.4)
    }

    fun open(now: Double, side: Double) {
        pressedAt?.let { lift.snap(pressLift(now - it, side)) }
        pressedAt = null
        panX.snap(0.0); panY.snap(0.0)
        lift.animate(now, 1.0, 0.798, 0.287)
        closing = false
        fade.open(now, p.settled(now))
        p.animate(now, 1.0, 0.798, 0.287)
        later = { t -> dim.animate(t, 1.0, 0.801, 0.319) }; laterAt = now + 0.0131
    }

    fun close(now: Double) {
        closing = true
        fade.close(now)
        p.animate(now, 0.0, 0.798, 0.287); lift.animate(now, 0.0, 0.798, 0.287)
        later = { t -> dim.animate(t, 0.0, 0.860, 0.345) }; laterAt = now + 0.0120
        endPan(now)
    }

    fun pan(now: Double, tx: Double, ty: Double) {
        val (x, y) = GlassContextPan.translation(tx, ty)
        panX.animate(now, x, GlassContextPan.TRACKING_DAMPING, GlassContextPan.TRACKING_RESPONSE)
        panY.animate(now, y, GlassContextPan.TRACKING_DAMPING, GlassContextPan.TRACKING_RESPONSE)
    }

    fun endPan(now: Double) {
        panX.animate(now, 0.0, GlassContextPan.RELEASE_DAMPING, GlassContextPan.RELEASE_RESPONSE)
        panY.animate(now, 0.0, GlassContextPan.RELEASE_DAMPING, GlassContextPan.RELEASE_RESPONSE)
    }

    fun panX(now: Double): Double = panX.value(now)
    fun panY(now: Double): Double = panY.value(now)

    private var later: ((Double) -> Unit)? = null
    private var laterAt = 0.0

    fun dim(now: Double): Double {
        if (now >= laterAt) later?.let { later = null; it(laterAt) }
        return dim.value(now).coerceIn(0.0, 1.0)
    }
    fun platter(now: Double): Double = p.value(now).coerceIn(0.0, 1.0)
    fun lift(now: Double, side: Double): Double = pressedAt?.let { pressLift(now - it, side) } ?: lift.value(now)
    fun scale(now: Double, side: Double): Double = 1 + (GlassContextPress.openScale(side) - 1) * lift(now, side)
    fun shadow(now: Double, side: Double): Double =
        (pressedAt?.let { GlassContextPress.progress(now - it) } ?: lift(now, side)).coerceIn(0.0, 1.0)
    fun settled(now: Double): Boolean = dim(now).let { pressedAt == null && later == null && p.settled(now) && dim.settled(now) && lift.settled(now) &&
        panX.settled(now, 0.01) && panY.settled(now, 0.01) }

    private fun pressLift(t: Double, side: Double): Double =
        (GlassContextPress.scale(side, GlassContextPress.progress(t)) - 1) / (GlassContextPress.openScale(side) - 1)

    fun frame(now: Double, content: DoubleArray, menu: DoubleArray): GlassMenuFrame {
        val q = p.value(now)
        val scale = 0.4 + 0.6 * q
        val w = START_WIDTH + (menu[2] - START_WIDTH) * q
        val h = START_HEIGHT + (menu[3] - START_HEIGHT) * q
        val r = 22.0 + (GlassMenuMotion.MENU_CORNER - 22.0) * q
        val shape = GlassMorphShape(content[0] + q * (menu[0] - content[0]), content[1] + q * (menu[1] - content[1]),
            w * scale, h * scale, r * scale, scale)
        return GlassMenuFrame(q, shape, null, 0.0, settled(now),
            listAlpha = if (closing) fade.list(now, q) else q.coerceIn(0.0, 1.0),
            captureScale = if (closing) 1f else GlassProfile.SHEET_CAPTURE_SCALE)
    }

    companion object {
        private const val START_WIDTH = 146.0
        private const val START_HEIGHT = 44.0
    }
}
