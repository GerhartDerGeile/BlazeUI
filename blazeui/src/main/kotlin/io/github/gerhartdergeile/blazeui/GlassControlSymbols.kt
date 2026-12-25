package io.github.gerhartdergeile.blazeui

import androidx.compose.animation.core.CubicBezierEasing
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableDoubleStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.RoundRect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathOperation
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.drawscope.withTransform
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.unit.dp
import kotlin.math.sqrt
import kotlinx.coroutines.flow.first

internal class SymbolMotion {
    class Spring(mass: Double, stiffness: Double, damping: Double) {
        val response = 2 * Math.PI / sqrt(stiffness / mass)
        val ratio = (damping / (2 * sqrt(stiffness * mass))).coerceAtMost(1.0)
        companion object {
            fun of(ratio: Double, response: Double) = (2 * Math.PI / response).let { w -> Spring(1.0, w * w, 2 * ratio * w) }
        }
    }
    private class Step(val at: Double, val to: Double, val spring: Spring?)
    private class Part(start: Double) { val track = GlassSpringTrack(start); val steps = ArrayDeque<Step>() }
    private class Loop(val start: Double, val period: Double, val curve: (Double) -> Double)
    private val parts = HashMap<String, Part>()
    private val loops = HashMap<String, Loop>()

    private fun part(name: String) = parts.getOrPut(name) { Part(0.0) }
    fun set(name: String, value: Double) { loops.remove(name); part(name).run { steps.clear(); track.snap(value) } }
    fun go(name: String, now: Double, to: Double, spring: Spring?, delay: Double = 0.0) { loops.remove(name); part(name).steps.clear(); then(name, now, to, spring, delay) }
    fun then(name: String, now: Double, to: Double, spring: Spring?, delay: Double) { part(name).steps += Step(now + delay, to, spring) }
    fun loop(name: String, start: Double, period: Double, curve: (Double) -> Double) { loops[name] = Loop(start, period, curve) }

    fun value(name: String, now: Double): Float {
        loops[name]?.let { l -> return l.curve(if (now <= l.start) 0.0 else ((now - l.start) % l.period) / l.period).toFloat() }
        val p = part(name)
        while (p.steps.isNotEmpty() && p.steps.first().at <= now) {
            val s = p.steps.removeFirst()
            if (s.spring == null) p.track.snap(s.to) else p.track.animate(s.at, s.to, s.spring.ratio, s.spring.response)
        }
        return p.track.value(now).toFloat()
    }
    fun settled(now: Double) = loops.isEmpty() && parts.values.all { it.steps.isEmpty() && it.track.settled(now, 1e-3) }
}

internal data class SymbolState(val symbol: BlazeSymbol?, val isOn: Boolean, val level: Int = 0)

internal interface MovingSymbol {
    val rest: BlazeSymbol
    fun place(m: SymbolMotion, s: SymbolState)
    fun move(m: SymbolMotion, from: SymbolState, to: SymbolState, now: Double)
    fun DrawScope.draw(value: (String) -> Float, color: Color)
}

private const val LIGHT = 0.5f
private fun rect(l: Float, t: Float, r: Float, b: Float) = Rect(l, t, r, b)
private val GRID = Offset(12f, 12f)

internal object LockSymbol : MovingSymbol {
    override val rest = BlazeSymbol.LockRotation
    private fun closed(s: SymbolState) = s.symbol == BlazeSymbol.LockRotation
    private const val HOOK = 5.0 * 0.279 * 24 / 48 / 1.9 * 2
    private val hook = SymbolMotion.Spring(2.0, 300.0, 20.0)
    private val bounce = SymbolMotion.Spring(2.0, 900.0, 14.0)
    private val firm = SymbolMotion.Spring(2.0, 300.0, 400.0)
    private val turn = SymbolMotion.Spring(2.0, 100.0, 400.0)

    override fun place(m: SymbolMotion, s: SymbolState) {
        m.set("open", if (closed(s)) 0.0 else 1.0); m.set("leg", if (closed(s)) 1.0 else 0.0)
        for (k in listOf("arrow", "swing1", "swing2", "tilt1", "tilt2")) m.set(k, 0.0)
    }
    override fun move(m: SymbolMotion, from: SymbolState, to: SymbolState, now: Double) {
        if (closed(from) == closed(to)) return
        if (closed(to)) {
            m.set("arrow", 0.0)
            m.go("open", now, 0.0, hook); m.go("leg", now, 1.0, SymbolMotion.Spring(2.0, 300.0, 26.0))
            m.set("swing1", 10.0); m.set("swing2", -10.0); m.go("swing1", now, 0.0, firm); m.go("swing2", now, 0.0, bounce, 0.3)
            m.set("tilt1", 8.0); m.set("tilt2", -8.0); m.go("tilt1", now, 0.0, firm); m.go("tilt2", now, 0.0, firm, 0.19)
        } else {
            for (k in listOf("swing1", "swing2", "tilt1", "tilt2")) m.set(k, 0.0)
            m.go("open", now, 1.0, hook); m.go("leg", now, 0.0, firm)
            m.set("arrow", -360.0); m.go("arrow", now, 0.0, turn)
            m.set("tilt1", 5.0); m.set("tilt2", -5.0); m.go("tilt2", now, 0.0, firm); m.go("tilt1", now, 0.0, firm, 0.19)
        }
    }
    override fun DrawScope.draw(value: (String) -> Float, color: Color) {
        rotate(value("arrow") + value("swing1") + value("swing2"), GRID) {
            drawArc(color, 50f, 280f, false, Offset(2.8f, 2.8f), Size(18.4f, 18.4f), LIGHT, Stroke(1.9f, cap = StrokeCap.Round))
            drawPath(Path().apply { moveTo(17.6f, 9.9f); lineTo(24f, 9.9f); lineTo(20.8f, 14.3f); close() }, color, LIGHT)
        }
        val open = value("open")
        rotate(value("tilt1") + value("tilt2"), Offset(12f, 13f)) {
            val up = (open * HOOK).toFloat(); val leg = value("leg").coerceIn(0f, 1f)
            translate(0f, up * 0.2f) {
                drawRoundRect(color, Offset(8.3f, 11.6f), Size(7.4f, 4.8f), CornerRadius(0.7f))
                drawPath(Path().apply {
                    moveTo(9.7f, 11.8f); lineTo(9.7f, 9.3f - up); arcTo(rect(9.7f, 7f - up, 14.3f, 11.6f - up), 180f, 180f, false)
                    lineTo(14.3f, 10.3f - up + leg * (1.5f + up))
                }, color, style = Stroke(1.5f, cap = StrokeCap.Butt))
            }
        }
    }
}

internal object BatterySymbol : MovingSymbol {
    override val rest = BlazeSymbol.Battery25Percent
    private const val LOW = 3.6; private const val FULL = LOW * 24.53 / 6.5
    override fun place(m: SymbolMotion, s: SymbolState) = m.set("fill", LOW)
    override fun move(m: SymbolMotion, from: SymbolState, to: SymbolState, now: Double) {
        if (from.isOn == to.isOn) return
        if (to.isOn) {
            m.go("fill", now, FULL, SymbolMotion.Spring(5.0, 300.0, 400.0)); m.then("fill", now, LOW, SymbolMotion.Spring(5.0, 300.0, 77.46), 0.905)
        } else m.go("fill", now, LOW, SymbolMotion.Spring(2.0, 300.0, 50.0))
    }
    override fun DrawScope.draw(value: (String) -> Float, color: Color) {
        drawRoundRect(color, Offset(1.6f, 7.2f), Size(19.2f, 9.6f), CornerRadius(2.2f), Stroke(1.6f), LIGHT)
        drawPath(Path().apply { moveTo(22.5f, 10f); quadraticTo(24.6f, 12f, 22.5f, 14f); close() }, color, LIGHT)
        drawRoundRect(color, Offset(3.4f, 9f), Size(value("fill").coerceAtLeast(0f), 6f), CornerRadius(0.7f))
    }
}

internal class AppearanceSymbol(override val rest: BlazeSymbol) : MovingSymbol {
    override fun place(m: SymbolMotion, s: SymbolState) = m.set("turn", if (s.isOn) 180.0 else 0.0)
    override fun move(m: SymbolMotion, from: SymbolState, to: SymbolState, now: Double) {
        if (from.isOn == to.isOn) return
        m.go("turn", now, if (to.isOn) 180.0 else 0.0, if (to.isOn) SymbolMotion.Spring(1.0, 72.97, 17.08) else SymbolMotion.Spring(1.0, 72.6, 17.04))
    }
    override fun DrawScope.draw(value: (String) -> Float, color: Color) = rotate(value("turn"), GRID) {
        val r = 10f; val half = Path().apply { addRect(rect(12f, 0f, 24f, 24f)) }
        fun disc(radius: Float) = Path().apply { addOval(Rect(GRID, radius)) }
        drawCircle(color, r * 24f / 26f, GRID, style = Stroke(r * 2f / 13f))
        val right = Path.combine(PathOperation.Intersect, disc(r), half); val dot = disc(r * 10f / 26f)
        drawPath(Path.combine(PathOperation.Difference, right, dot), color)
        drawPath(Path.combine(PathOperation.Difference, dot, half), color)
    }
}

internal object MoonSymbol : MovingSymbol {
    override val rest = BlazeSymbol.MoonFill
    override fun place(m: SymbolMotion, s: SymbolState) = m.set("phase", 1.0)
    override fun move(m: SymbolMotion, from: SymbolState, to: SymbolState, now: Double) {
        if (to.isOn && !from.isOn) {
            m.go("phase", now, 0.0, null, 0.28); m.then("phase", now, 1.0, SymbolMotion.Spring(1.0, 240.0, 31.0), 0.5)
        } else m.set("phase", 1.0)
    }
    override fun DrawScope.draw(value: (String) -> Float, color: Color) {
        val phase = value("phase").coerceIn(0f, 1f); if (phase <= 0.001f) return
        val disc = Path().apply { addOval(Rect(GRID, 9f)) }
        val bite = Path().apply { addOval(Rect(Offset(11.4f + 5f * phase, 11.4f - 3.8f * phase), 9.9f - 2.7f * phase)) }
        drawPath(Path.combine(PathOperation.Difference, disc, bite), color)
    }
}

internal object SunSymbol : MovingSymbol {
    override val rest = BlazeSymbol.SunMaxFill
    const val MIN = 0; const val MID = 1; const val FULL = 2; const val MAX = 3
    private val spring = SymbolMotion.Spring(2.0, 300.0, 36.0)
    private fun targets(level: Int) = when (level) {
        MIN -> Triple(8.0, 23.0, 0.8); MID -> Triple(12.0, 25.0, 0.95); else -> Triple(18.0, 25.0, 1.0)
    }
    override fun place(m: SymbolMotion, s: SymbolState) { val (a, b, c) = targets(s.level); m.set("ray", a); m.set("way", b); m.set("sun", c); m.set("whole", 1.0) }
    override fun move(m: SymbolMotion, from: SymbolState, to: SymbolState, now: Double) {
        if (from.level == to.level) return
        val (a, b, c) = targets(to.level); m.go("ray", now, a, spring); m.go("way", now, b, spring); m.go("sun", now, c, spring)
        pulse(m, to.level == MAX, now)
    }
    override fun DrawScope.draw(value: (String) -> Float, color: Color) {
        val u = 10.4f / 43f
        scale(value("whole"), GRID) {
            drawCircle(color, 19f * u * value("sun"), GRID)
            for (i in 0 until 8) rotate(i * 45f, GRID) {
                val w = 8f * u; drawRoundRect(color, Offset(12f - w / 2, 12f + value("way") * u), Size(w, value("ray") * u), CornerRadius(w / 2), alpha = LIGHT)
            }
        }
    }
}

private fun pulse(m: SymbolMotion, max: Boolean, now: Double) {
    if (max) { m.go("whole", now, 1.08, SymbolMotion.Spring(1.0, 500.0, 45.0)); m.then("whole", now, 1.0, SymbolMotion.Spring(2.0, 200.0, 20.0), 0.1) }
    else m.go("whole", now, 1.0, SymbolMotion.Spring(1.0, 500.0, 45.0))
}

internal object SpeakerSymbol : MovingSymbol {
    override val rest = BlazeSymbol.SpeakerWave3Fill
    const val MUTE = 0; const val LOW = 1; const val HALF = 2; const val FULL = 3; const val MAX = 4
    private val spring = SymbolMotion.Spring(2.0, 300.0, 36.0)
    private fun wave(i: Int, level: Int) = if (level > i) 1.0 else 0.0
    private fun shift(level: Int) = when (level) { MUTE -> 8.5; LOW -> 6.0; HALF -> 3.0; else -> 0.0 }
    override fun place(m: SymbolMotion, s: SymbolState) {
        for (i in 0..2) m.set("wave$i", wave(i, s.level)); m.set("shift", shift(s.level)); m.set("strike", if (s.level == MUTE) 1.0 else 0.0); m.set("whole", 1.0)
    }
    override fun move(m: SymbolMotion, from: SymbolState, to: SymbolState, now: Double) {
        if (from.level == to.level) return
        for (i in 0..2) m.go("wave$i", now, wave(i, to.level), spring)
        m.go("shift", now, shift(to.level), spring)
        m.go("strike", now, if (to.level == MUTE) 1.0 else 0.0, if (to.level == MUTE) SymbolMotion.Spring(2.0, 400.0, 39.0) else SymbolMotion.Spring(2.0, 300.0, 50.0))
        pulse(m, to.level == MAX, now)
    }
    override fun DrawScope.draw(value: (String) -> Float, color: Color) {
        val mouth = Offset(10.8f, 12f)
        scale(value("whole"), GRID) { translate(value("shift") * 24f / 68f, 0f) {
            val strike = value("strike").coerceIn(0f, 1f)
            val hole = Path().apply { if (strike > 0.01f) addRect(rect(-1.6f, 0f, 1.6f, 22f * strike)) }.apply {
                transform(androidx.compose.ui.graphics.Matrix().apply { translate(0.6f, 3.6f); rotateZ(-45f) }) }
            val body = Path().apply { moveTo(1f, 8.65f); lineTo(5.4f, 8.65f); lineTo(9.9f, 4.75f); quadraticTo(10.8f, 4.45f, 10.8f, 5.3f); lineTo(10.8f, 18.7f)
                quadraticTo(10.8f, 19.55f, 9.9f, 19.25f); lineTo(5.4f, 15.35f); lineTo(2f, 15.35f); quadraticTo(1f, 15.35f, 1f, 14.35f); lineTo(1f, 9.65f); quadraticTo(1f, 8.65f, 2f, 8.65f); close() }
            drawPath(if (strike > 0.01f) Path.combine(PathOperation.Difference, body, hole) else body, color)
            for ((i, r) in listOf(4.9f, 7.8f, 11f).withIndex()) {
                val w = value("wave$i").coerceIn(0f, 1.2f); if (w <= 0.01f) continue
                scale(0.6f + 0.4f * w, mouth) { drawArc(color, -45f, 90f, false, mouth - Offset(r, r), Size(2 * r, 2 * r), w.coerceAtMost(1f), Stroke(1.4f, cap = StrokeCap.Round)) }
            }
            if (strike > 0.01f) rotate(-45f, Offset(0.6f, 3.6f)) { drawRoundRect(color, Offset(-0.1f, 3.6f), Size(1.4f, 22f * strike), CornerRadius(0.7f), alpha = 0.5f) }
        } }
    }
}

internal class StrengthSymbol(private val wifi: Boolean) : MovingSymbol {
    override val rest = if (wifi) BlazeSymbol.Wifi else BlazeSymbol.Cellularbars
    private val parts = if (wifi) 3 else 4
    private val spring = SymbolMotion.Spring(2.0, 300.0, 36.0)
    private fun target(i: Int, s: SymbolState) = if (i < GlassSymbolDrawings.lit(s.symbol?.variableValue ?: 1f, parts)) 1.0 else GlassSymbolDrawings.UNLIT.toDouble()
    override fun place(m: SymbolMotion, s: SymbolState) { for (i in 0 until parts) m.set("part$i", target(i, s)) }
    override fun move(m: SymbolMotion, from: SymbolState, to: SymbolState, now: Double) { for (i in 0 until parts) m.go("part$i", now, target(i, to), spring) }
    override fun DrawScope.draw(value: (String) -> Float, color: Color) {
        fun lit(i: Int) = value("part$i").coerceIn(0f, 1f)
        if (wifi) {
            val c = Offset(12f, 18.8f)
            for ((i, r) in listOf(7.1f, 11.6f).withIndex()) drawArc(color, -133f, 86f, false, c - Offset(r, r), Size(2 * r, 2 * r), lit(i + 1), Stroke(2.6f, cap = StrokeCap.Round))
            drawPath(Path().apply { moveTo(12f, 19.2f); arcTo(Rect(c, 3.8f), -135f, 90f, false); close() }, color, lit(0))
        } else for (i in 0 until 4) {
            val x = 3.4f + i * 5.8f; drawLine(color, Offset(x, 17.3f - i * 3.2f), Offset(x, 18.2f), 3.8f, StrokeCap.Round, alpha = lit(i))
        }
    }
}

internal object PlayPauseSymbol : MovingSymbol {
    override val rest = BlazeSymbol.PauseFill
    private val coming = SymbolMotion.Spring(2.0, 300.0, 30.0)
    private val going = SymbolMotion.Spring(1.0, 845.7, 58.16)
    override fun place(m: SymbolMotion, s: SymbolState) { m.set("play", if (s.isOn) 0.0 else 1.0); m.set("pause", if (s.isOn) 1.0 else 0.0) }
    override fun move(m: SymbolMotion, from: SymbolState, to: SymbolState, now: Double) {
        if (from.isOn == to.isOn) return
        m.go("play", now, if (to.isOn) 0.0 else 1.0, if (to.isOn) going else coming); m.go("pause", now, if (to.isOn) 1.0 else 0.0, if (to.isOn) coming else going)
    }
    override fun DrawScope.draw(value: (String) -> Float, color: Color) {
        val play = value("play"); val pause = value("pause")
        if (play > 0.01f) scale(play, GRID) { drawPath(roundedTriangle(6.2f, 18.9f, 12f, 7.9f, 1.1f), color, play.coerceAtMost(1f)) }
        if (pause > 0.01f) scale(pause, GRID) { for (x in listOf(6.6f, 13.2f)) drawRoundRect(color, Offset(x, 5f), Size(4.2f, 14f), CornerRadius(1.1f), alpha = pause.coerceAtMost(1f)) }
    }
}

private fun roundedTriangle(left: Float, right: Float, cy: Float, half: Float, r: Float) = Path().apply {
    moveTo(left, cy - half + 1.6f * r); quadraticTo(left, cy - half, left + 1.5f * r, cy - half + 0.75f * r)
    lineTo(right - r, cy - 0.5f * r); quadraticTo(right, cy, right - r, cy + 0.5f * r)
    lineTo(left + 1.5f * r, cy + half - 0.75f * r); quadraticTo(left, cy + half, left, cy + half - 1.6f * r); close()
}

internal class SkipSymbol(private val forward: Boolean) : MovingSymbol {
    override val rest = if (forward) BlazeSymbol.ForwardFill else BlazeSymbol.BackwardFill
    private val coming = SymbolMotion.Spring(2.0, 300.0, 30.0)
    private val going = SymbolMotion.Spring(1.0, 845.7, 58.16)
    override fun place(m: SymbolMotion, s: SymbolState) { m.set("step", 1.0); m.set("grow", 1.0); m.set("shrink", 0.0) }
    override fun move(m: SymbolMotion, from: SymbolState, to: SymbolState, now: Double) {
        if (from.level == to.level) return
        m.set("step", 0.0); m.set("grow", 0.0); m.set("shrink", 1.0)
        m.go("step", now, 1.0, coming); m.go("grow", now, 1.0, coming); m.go("shrink", now, 0.0, going)
    }
    override fun DrawScope.draw(value: (String) -> Float, color: Color) {
        val step = value("step"); val grow = value("grow"); val shrink = value("shrink"); val w = 11.33f
        fun DrawScope.triangle(x: Float, size: Float) {
            if (size > 0.01f) scale(size, Offset(x, 12f)) { drawPath(roundedTriangle(x - w / 2, x + w / 2, 12f, 6.33f, 0.9f), color, size.coerceAtMost(1f)) }
        }
        scale(if (forward) 1f else -1f, 1f, GRID) {
            triangle(12f - w / 2 + w * step - w, grow.coerceAtLeast(0f))
            triangle(12f - w / 2 + w * step, 1f)
            triangle(12f + w / 2 + w * step, shrink.coerceAtLeast(0f))
        }
    }
}

internal object FlashlightSymbol : MovingSymbol {
    override val rest = BlazeSymbol.FlashlightOffFill
    private fun on(s: SymbolState) = s.isOn || s.symbol == BlazeSymbol.FlashlightOnFill
    override fun place(m: SymbolMotion, s: SymbolState) = m.set("switch", if (on(s)) 1.0 else 0.0)
    override fun move(m: SymbolMotion, from: SymbolState, to: SymbolState, now: Double) = place(m, to)
    override fun DrawScope.draw(value: (String) -> Float, color: Color) {
        drawVectorNode(GlassSymbolDrawings.FlashlightBody.root, color)
        val y = GlassSymbolDrawings.FLASHLIGHT_OFF + (GlassSymbolDrawings.FLASHLIGHT_ON - GlassSymbolDrawings.FLASHLIGHT_OFF) * value("switch")
        drawCircle(color, GlassSymbolDrawings.FLASHLIGHT_KNOB, Offset(12f, y))
    }
}

internal object RecordSymbol : MovingSymbol {
    override val rest = BlazeSymbol.RecordCircle
    const val EMPTY = -1
    private val size = SymbolMotion.Spring.of(0.62, 0.36)
    private val fade = SymbolMotion.Spring.of(1.0, 0.24)
    private const val SMALL = 0.45
    private const val RECORDING = 1.05
    private val contents = listOf("dot", "1", "2", "3")
    private fun content(s: SymbolState) = when { s.level == 0 -> "dot"; s.level > 0 -> "${s.level.coerceAtMost(3)}"; else -> null }

    override fun place(m: SymbolMotion, s: SymbolState) {
        for (c in contents) { val shown = c == content(s); m.set("a$c", if (shown) 1.0 else 0.0); m.set("s$c", if (shown) 1.0 else SMALL) }
        m.set("big", if (s.isOn) RECORDING else 1.0); pulse(m, s, 0.0)
    }
    override fun move(m: SymbolMotion, from: SymbolState, to: SymbolState, now: Double) {
        val old = content(from); val new = content(to)
        if (old != new) {
            old?.let { m.go("a$it", now, 0.0, fade); m.go("s$it", now, SMALL, size) }
            new?.let { m.go("a$it", now, 1.0, fade); m.go("s$it", now, 1.0, size) }
        }
        if (from.isOn != to.isOn) m.go("big", now, if (to.isOn) RECORDING else 1.0, size)
        if (from.isOn != to.isOn || old != new) pulse(m, to, now)
    }
    private fun pulse(m: SymbolMotion, s: SymbolState, now: Double) =
        if (s.isOn && s.level == 0) m.loop("pulse", now + 0.25, 1.0, ::recordingPulse) else m.set("pulse", 1.0)

    override fun DrawScope.draw(value: (String) -> Float, color: Color) {
        drawCircle(color, GlassSymbolDrawings.RECORD_RING, GRID, LIGHT, Stroke(GlassSymbolDrawings.RECORD_STROKE))
        val p = value("pulse")
        val dot = value("adot").coerceIn(0f, 1f) * (0.503f + 0.497f * p)
        if (dot > 0.01f) drawCircle(color, GlassSymbolDrawings.RECORD_DOT * value("sdot") * value("big") * (0.905f + 0.095f * p), GRID, dot)
        for (d in 1..3) {
            val a = value("a$d").coerceIn(0f, 1f)
            if (a > 0.01f) scale(value("s$d"), GRID) { drawPath(digits[d - 1], color, a, Stroke(DIGIT_STROKE, cap = StrokeCap.Butt, join = StrokeJoin.Round)) }
        }
    }

    private const val DIGIT_STROKE = 1.12f
    private val digits by lazy { listOf(
        Path().apply { moveTo(9.9f, 10.35f); lineTo(12.36f, 8.2f); lineTo(12.36f, 16.36f) },
        Path().apply { arcTo(Rect(Offset(11.95f, 10.42f), 2.3f), 200f, 195f, true); lineTo(9.73f, 15.92f); lineTo(14.8f, 15.92f) },
        Path().apply {
            arcTo(Rect(9.5f, 7.93f, 14.3f, 11.77f), 205f, 245f, true)
            arcTo(Rect(9.2f, 11.77f, 14.7f, 16.07f), 270f, 250f, false)
        },
    ) }
}

private val PULSE_FALL = CubicBezierEasing(0.857f, 0.005f, 0.577f, 1.07f)
private val PULSE_RISE = CubicBezierEasing(0.272f, 0.527f, 0.293f, 1.062f)

internal fun recordingPulse(phase: Double): Double =
    if (phase < 0.75) 1.0 - PULSE_FALL.transform((phase / 0.75).toFloat()) else PULSE_RISE.transform(((phase - 0.75) / 0.25).toFloat()).toDouble()

internal class ControlCountdown(val start: Double, val seconds: Int) {
    fun level(now: Double): Int {
        val t = now - start
        if (t < FIRST) return 0
        val k = kotlin.math.floor(t).toInt()
        return if (k < seconds && t - k < SHOWN) seconds - k else RecordSymbol.EMPTY
    }
    fun remaining(now: Double): Int = (seconds - kotlin.math.floor(now - start).toInt()).coerceIn(1, seconds)
    fun done(now: Double) = now - start >= seconds

    companion object {
        const val FIRST = 0.13
        const val SHOWN = 0.75
    }
}

@Stable
internal class ControlCountdowns {
    private class Running(val countdown: ControlCountdown, var action: () -> Unit)
    private val running = androidx.compose.runtime.mutableStateMapOf<String, Running>()
    var now by mutableDoubleStateOf(0.0)
        private set

    fun tap(control: ControlItem.Control, now: Double): Boolean {
        if (control.countdown <= 0 || control.isOn != false) return false
        if (running.remove(control.title) == null) { running[control.title] = Running(ControlCountdown(now, control.countdown), control.action); this.now = now }
        return true
    }
    fun update(control: ControlItem.Control) {
        val r = running[control.title] ?: return
        if (control.isOn == true) running.remove(control.title) else r.action = control.action
    }
    operator fun get(title: String): ControlCountdown? = running[title]?.countdown
    fun tick(now: Double) {
        this.now = now
        running.filterValues { it.countdown.done(now) }.forEach { (title, r) -> running.remove(title); r.action() }
    }
    suspend fun run() {
        while (true) {
            snapshotFlow { running.isNotEmpty() }.first { it }
            while (running.isNotEmpty()) withFrameNanos { tick(it / 1e9) }
        }
    }
}

internal val LocalControlCountdowns = staticCompositionLocalOf<ControlCountdowns?> { null }

@Composable
internal fun countdownLevel(control: ControlItem.Control): Int {
    val countdowns = LocalControlCountdowns.current ?: return 0
    val level by remember(countdowns, control.title) { derivedStateOf { countdowns[control.title]?.level(countdowns.now) ?: 0 } }
    return level
}

internal fun movingSymbol(symbol: BlazeSymbol): MovingSymbol? = when (symbol) {
    BlazeSymbol.LockRotation, BlazeSymbol.LockOpenRotation -> LockSymbol
    BlazeSymbol.Battery25Percent -> BatterySymbol
    BlazeSymbol.MoonFill -> MoonSymbol
    BlazeSymbol.SunMaxFill -> SunSymbol
    BlazeSymbol.SpeakerFill, BlazeSymbol.SpeakerWave2Fill, BlazeSymbol.SpeakerWave3Fill -> SpeakerSymbol
    BlazeSymbol.CircleRighthalfFilledInverse -> AppearanceSymbol(symbol)
    BlazeSymbol.FlashlightOffFill, BlazeSymbol.FlashlightOnFill -> FlashlightSymbol
    BlazeSymbol.RecordCircle -> RecordSymbol
    else -> when (symbol.systemName) { "wifi" -> StrengthSymbol(wifi = true); "cellularbars" -> StrengthSymbol(wifi = false); else -> null }
}

@Stable
internal class SymbolClock(private val kind: MovingSymbol, start: SymbolState) {
    private val motion = SymbolMotion().also { kind.place(it, start) }
    private var shown = start
    private var now by mutableDoubleStateOf(0.0)
    suspend fun show(next: SymbolState) {
        if (next == shown) { if (motion.settled(now)) return } else {
            val t = withFrameNanos { it } / 1e9; kind.move(motion, shown, next, t); shown = next; now = t
        }
        do now = withFrameNanos { it } / 1e9 while (!motion.settled(now))
    }
    fun DrawScope.draw(color: Color) { val t = now; with(kind) { draw({ motion.value(it, t) }, color) } }
}

@Composable
internal fun MovingControlSymbol(kind: MovingSymbol, state: SymbolState, scale: Float, color: () -> Color, modifier: Modifier = Modifier) {
    val clock = remember(kind.rest) { SymbolClock(kind, state) }
    LaunchedEffect(clock, state) { clock.show(state) }
    val ink by rememberUpdatedState(color)
    val ios = kind.rest.iosDrawingMetrics ?: return
    val drawing = kind.rest.drawing ?: return
    Canvas(modifier.requiredSize((ios.width * scale).dp, (ios.height * scale).dp)) {
        val box = drawing.inkBounds(); val k = density * scale
        val s = minOf((ios.inkRight - ios.inkLeft) * k / box.width, (ios.inkBottom - ios.inkTop) * k / box.height)
        val c = Offset((ios.inkLeft + ios.inkRight) / 2f * k, (ios.inkTop + ios.inkBottom) / 2f * k)
        withTransform({ translate(c.x - box.center.x * s, c.y - box.center.y * s); scale(s, s, Offset.Zero) }) { with(clock) { draw(ink()) } }
    }
}

internal fun mixed(off: Color, on: Color, part: Float): Color = lerp(off, on, part.coerceIn(0f, 1f))
