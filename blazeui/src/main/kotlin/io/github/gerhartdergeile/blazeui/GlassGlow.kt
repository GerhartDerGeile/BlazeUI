package io.github.gerhartdergeile.blazeui

import android.graphics.Bitmap
import android.graphics.BitmapShader
import android.graphics.RenderEffect
import android.graphics.RuntimeShader
import android.graphics.Shader
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.runtime.snapshotFlow
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asComposeRenderEffect
import kotlinx.coroutines.flow.first
import kotlin.math.PI
import kotlin.math.exp
import kotlin.math.hypot
import kotlin.math.sqrt

internal object GlassGlowSpec {
    val bigMatrix = floatArrayOf(
        1.1575f, -0.1431f, -0.0144f, 0f, 0.05f,
        -0.0425f, 1.057f, -0.0145f, 0f, 0.05f,
        -0.0426f, -0.143f, 1.1856f, 0f, 0.05f,
        0f, 0f, 0f, 1f, 0f)
    val littleMatrix = floatArrayOf(
        2.3228798f, -0.5961786f, -0.0600012f, 0f, 0f,
        -0.1771702f, 1.9040381f, -0.06016787f, 0f, 0f,
        -0.17733687f, -0.5958452f, 2.439882f, 0f, 0f,
        0f, 0f, 0f, 1f, 0f)
    const val LITTLE_GAIN_LIGHT = 1.0f / 0.6f
    const val LITTLE_GAIN_DARK = 4.0f
    const val LITTLE_GAIN_PICTURE = 2f * LITTLE_GAIN_LIGHT
    private val tintLuma = floatArrayOf(0f, 0.0722f, 0.2126f, 0.25f, 0.4218f, 0.4536f, 0.4789f, 0.5f, 0.7152f, 0.75f, 0.7707f, 1f)
    private val tintGain = floatArrayOf(3.3333f, 3.1562f, 2.74f, 2.6347f, 2.2077f, 2.1389f, 2.0865f, 2.0441f, 1.6779f, 1.6285f, 1.6001f, 1.3333f)

    fun littleGain(dark: Boolean, tint: Color? = null): Float {
        if (tint == null) return if (dark) LITTLE_GAIN_DARK else LITTLE_GAIN_LIGHT
        val y = (0.2126f * tint.red + 0.7152f * tint.green + 0.0722f * tint.blue).coerceIn(0f, 1f)
        val i = (tintLuma.indexOfLast { it <= y }).coerceIn(0, tintLuma.size - 2)
        val t = (y - tintLuma[i]) / (tintLuma[i + 1] - tintLuma[i])
        return tintGain[i] + (tintGain[i + 1] - tintGain[i]) * t
    }

    const val LITTLE_SIZE = 96.0
    const val LITTLE_SHADOW_RADIUS = 48.0
    const val LITTLE_SIZE_PER_SHORT_SIDE = 1.5
    const val LITTLE_SIZE_MAX = 160.0
    const val DISSIPATED_OPACITY = 0.5
    const val DISSIPATED_SCALE = 2.0
    const val RELEASED_SCALE = 4.0
    const val OUT_RESPONSE = 0.5
    const val IN_RESPONSE = 0.1
    const val FOLLOW_RESPONSE = 0.15
}

internal data class GlassGlow(
    val visibility: Double = 0.0,
    val littleFactor: Double = 0.0,
    val littleScale: Double = 1.0,
    val centerX: Double = 0.0,
    val centerY: Double = 0.0,
    val fadingFactor: Double = 0.0,
    val fadingScale: Double = 1.0,
    val fadingX: Double = 0.0,
    val fadingY: Double = 0.0,
) {
    val visible: Boolean get() = visibility > 1e-4 || littleFactor > 1e-4 || fadingFactor > 1e-4
    companion object { val NONE = GlassGlow() }
}

private class CriticalSpring(var value: Double) {
    var target = value; var velocity = 0.0; var response = GlassGlowSpec.OUT_RESPONSE
    val atRest get() = kotlin.math.abs(value - target) < 1e-5 && kotlin.math.abs(velocity) < 1e-4
    fun step(dt: Double) {
        val w = 2 * PI / response
        val x0 = value - target
        val b = velocity + w * x0
        val e = exp(-w * dt)
        value = target + (x0 + b * dt) * e
        velocity = (b - w * (x0 + b * dt)) * e
        if (atRest) { value = target; velocity = 0.0 }
    }
}

internal class GlassGlowController {
    private val visibility = CriticalSpring(0.0)
    private val little = CriticalSpring(0.0)
    private val scale = CriticalSpring(1.0)
    private val x = CriticalSpring(0.0).apply { response = GlassGlowSpec.FOLLOW_RESPONSE }
    private val y = CriticalSpring(0.0).apply { response = GlassGlowSpec.FOLLOW_RESPONSE }
    private val fading = CriticalSpring(0.0)
    private val fadingScale = CriticalSpring(1.0)
    private var fadingX = 0.0
    private var fadingY = 0.0
    private var down = false
    private var dissipated = false

    var value: GlassGlow = GlassGlow.NONE; private set

    val settled: Boolean
        get() = visibility.atRest && little.atRest && scale.atRest && x.atRest && y.atRest &&
            fading.atRest && fadingScale.atRest

    private fun CriticalSpring.copyFrom(o: CriticalSpring) {
        value = o.value; target = o.target; velocity = o.velocity; response = o.response
    }

    private fun publish(): GlassGlow {
        value = GlassGlow(visibility.value, little.value, scale.value, x.value, y.value,
            fading.value, fadingScale.value, fadingX, fadingY)
        return value
    }

    fun touchDown(px: Double, py: Double): GlassGlow {
        down = true
        dissipated = false
        if (little.value > 1e-4) {
            fading.copyFrom(little); fadingScale.copyFrom(scale); fadingX = x.value; fadingY = y.value
        }
        x.value = px; x.target = px; x.velocity = 0.0
        y.value = py; y.target = py; y.velocity = 0.0
        little.value = 0.0; little.velocity = 0.0; little.target = 1.0; little.response = GlassGlowSpec.IN_RESPONSE
        scale.value = 1.0; scale.target = 1.0; scale.velocity = 0.0
        visibility.target = 1.0; visibility.response = GlassGlowSpec.IN_RESPONSE
        return publish()
    }

    fun move(px: Double, py: Double, dissipate: Boolean) {
        if (!down) return
        x.target = px; y.target = py
        if (!dissipated && dissipate) {
            dissipated = true
            little.target = GlassGlowSpec.DISSIPATED_OPACITY; little.response = GlassGlowSpec.OUT_RESPONSE
            scale.target = GlassGlowSpec.DISSIPATED_SCALE
        }
    }

    fun touchUp() {
        if (!down) return
        down = false
        visibility.target = 0.0; visibility.response = GlassGlowSpec.OUT_RESPONSE
        little.target = 0.0; little.response = GlassGlowSpec.OUT_RESPONSE
        scale.target = GlassGlowSpec.RELEASED_SCALE
    }

    fun snapToNone(): GlassGlow {
        down = false; dissipated = false
        fun CriticalSpring.snap(v: Double) { value = v; target = v; velocity = 0.0 }
        visibility.snap(0.0); little.snap(0.0); scale.snap(1.0)
        fading.snap(0.0); fadingScale.snap(1.0)
        x.snap(x.target); y.snap(y.target)
        value = GlassGlow.NONE
        return value
    }

    fun step(dt: Double): GlassGlow {
        if (dt > 0.0) {
            visibility.step(dt); little.step(dt); scale.step(dt); x.step(dt); y.step(dt)
            fading.step(dt); fadingScale.step(dt)
        }
        return publish()
    }
}

@Stable
internal class GlassGlowState internal constructor() {
    internal val controller = GlassGlowController()
    internal var down = false
    internal var since = 0.0
    var value by mutableStateOf(GlassGlow.NONE); internal set
}

@Composable
internal fun rememberGlassGlow(profile: GlassPressProfile, state: GlassGlowState = remember { GlassGlowState() },
    enabled: Boolean = true, input: () -> Pair<Pair<Double, Double>, Double>?): GlassGlowState {
    val distance = rememberUpdatedState(profile.littleGlowDissipationDistance)
    val read = rememberUpdatedState(input)
    if (!enabled) return state
    LaunchedEffect(state, enabled) {
        val controller = state.controller
        var last = -1L
        fun applyInput() {
            val current = read.value()
            if (current != null) {
                val (point, travel) = current
                if (!state.down) {
                    state.down = true
                    controller.touchDown(point.first, point.second)
                }
                controller.move(point.first, point.second, travel >= distance.value)
            } else if (state.down) {
                state.down = false
                state.since = 0.0
                controller.touchUp()
            }
        }
        while (true) {
            applyInput()
            if (controller.settled) {
                state.value = controller.value
                last = -1L
                val seen = read.value()
                snapshotFlow { read.value() }.first { it != seen }
                continue
            }
            withFrameNanos { now ->
                val dt = if (last < 0) 0.0 else ((now - last) / 1e9).coerceAtMost(0.05)
                last = now
                applyInput()
                val step = if (state.down) dt else GlassPresentationHold.step(state.since, dt)
                state.since += step
                state.value = controller.step(step)
            }
        }
    }
    return state
}

internal class GlassGlowEffect {
    private val shader by lazy(LazyThreadSafetyMode.NONE) {
        RuntimeShader(SHADER).apply {
            setInputShader("profile", BitmapShader(profileBitmap, Shader.TileMode.CLAMP, Shader.TileMode.CLAMP)
                .apply { filterMode = BitmapShader.FILTER_MODE_LINEAR })
            setFloatUniform("bigMatrix", GlassGlowSpec.bigMatrix)
            setFloatUniform("littleMatrix", GlassGlowSpec.littleMatrix)
        }
    }

    fun effect(glow: GlassGlow, profile: GlassPressProfile, shortSide: Double, glass: Rect, radiusPx: Float,
               originPx: Pair<Float, Float>, scalePx: Pair<Float, Float>,
               glassScale: Pair<Float, Float> = 1f to 1f,
               bottomRadiusPx: Float = radiusPx,
               littleGain: Float = GlassGlowSpec.LITTLE_GAIN_LIGHT,
               strength: Float = 1f,
               softnessPx: Float = 0.5f): androidx.compose.ui.graphics.RenderEffect {
        shader.setFloatUniform("littleGain", littleGain / GlassGlowSpec.LITTLE_GAIN_LIGHT)
        shader.setFloatUniform("strength", strength)
        shader.setFloatUniform("softness", softnessPx)
        shader.setFloatUniform("glass", glass.left, glass.top, glass.right, glass.bottom)
        shader.setFloatUniform("radius", radiusPx)
        shader.setFloatUniform("bottomRadius", bottomRadiusPx)
        shader.setFloatUniform("glassScale", glassScale.first, glassScale.second)
        shader.setFloatUniform("surfaceOrigin", originPx.first, originPx.second)
        shader.setFloatUniform("surfaceScale", scalePx.first, scalePx.second)
        shader.setFloatUniform("bigOpacity", (profile.bigGlowOpacity * glow.visibility).toFloat())
        shader.setFloatUniform("littleOpacity", (profile.littleGlowOpacity * glow.littleFactor).toFloat())
        shader.setFloatUniform("littleCenter", glow.centerX.toFloat(), glow.centerY.toFloat())
        val sizeFactor = minOf(shortSide * GlassGlowSpec.LITTLE_SIZE_PER_SHORT_SIDE, GlassGlowSpec.LITTLE_SIZE_MAX) /
            GlassGlowSpec.LITTLE_SIZE
        shader.setFloatUniform("littleReach", (PROFILE_REACH * sizeFactor * glow.littleScale).toFloat())
        shader.setFloatUniform("fadingOpacity", (profile.littleGlowOpacity * glow.fadingFactor).toFloat())
        shader.setFloatUniform("fadingCenter", glow.fadingX.toFloat(), glow.fadingY.toFloat())
        shader.setFloatUniform("fadingReach", (PROFILE_REACH * sizeFactor * glow.fadingScale).toFloat())
        return RenderEffect.createRuntimeShaderEffect(shader, "content").asComposeRenderEffect()
    }

    companion object {
        private const val PROFILE_SAMPLES = 256
        private val PROFILE_REACH = GlassGlowSpec.LITTLE_SIZE / 2 + 3 * sigma()
        private fun sigma() = GlassGlowSpec.LITTLE_SHADOW_RADIUS

        private val profileBitmap: Bitmap by lazy {
            val r = GlassGlowSpec.LITTLE_SIZE / 2
            val s = sigma()
            val bitmap = Bitmap.createBitmap(PROFILE_SAMPLES, 1, Bitmap.Config.ARGB_8888)
            val step = 2.0
            val n = (r / step).toInt()
            for (i in 0 until PROFILE_SAMPLES) {
                val d = PROFILE_REACH * i / (PROFILE_SAMPLES - 1)
                var sum = 0.0
                for (ix in -n..n) for (iy in -n..n) {
                    val x = ix * step; val y = iy * step
                    if (x * x + y * y > r * r) continue
                    val dx = x - d
                    sum += exp(-(dx * dx + y * y) / (2 * s * s))
                }
                val a = (sum * step * step / (2 * PI * s * s)).coerceIn(0.0, 1.0)
                val v = (a * 255 + 0.5).toInt()
                bitmap.setPixel(i, 0, (v shl 24) or (v shl 16) or (v shl 8) or v)
            }
            bitmap
        }

        private const val SHADER = """
uniform shader content;
uniform shader profile;
uniform float4 glass;
uniform float radius;
uniform float bottomRadius;
uniform float2 glassScale;
uniform float2 surfaceOrigin;
uniform float2 surfaceScale;
uniform float bigOpacity;
uniform float littleOpacity;
uniform float2 littleCenter;
uniform float littleReach;
uniform float littleGain;
uniform float strength;
uniform float softness;
uniform float fadingOpacity;
uniform float2 fadingCenter;
uniform float fadingReach;
uniform float bigMatrix[20];
uniform float littleMatrix[20];

float3 applyBig(float3 c) {
    return float3(bigMatrix[0] * c.r + bigMatrix[1] * c.g + bigMatrix[2] * c.b + bigMatrix[4],
                  bigMatrix[5] * c.r + bigMatrix[6] * c.g + bigMatrix[7] * c.b + bigMatrix[9],
                  bigMatrix[10] * c.r + bigMatrix[11] * c.g + bigMatrix[12] * c.b + bigMatrix[14]);
}
float3 applyLittle(float3 c) {
    return littleGain * float3(littleMatrix[0] * c.r + littleMatrix[1] * c.g + littleMatrix[2] * c.b + littleMatrix[4],
                  littleMatrix[5] * c.r + littleMatrix[6] * c.g + littleMatrix[7] * c.b + littleMatrix[9],
                  littleMatrix[10] * c.r + littleMatrix[11] * c.g + littleMatrix[12] * c.b + littleMatrix[14]);
}
half4 main(float2 p) {
    half4 c = content.eval(p);
    if (c.a <= 0.0) return c;
    float2 center = (glass.xy + glass.zw) * 0.5;
    float2 halfSize = (glass.zw - glass.xy) * 0.5;
    float r = p.y < center.y ? radius : bottomRadius;
    float2 q = abs(p - center) / glassScale - (halfSize / glassScale - r);
    float sd = (length(max(q, 0.0)) + min(max(q.x, q.y), 0.0) - r) * min(glassScale.x, glassScale.y);
    float inside = clamp(0.5 - sd / (2.0 * softness), 0.0, 1.0);
    if (inside <= 0.0) return c;
    float3 rgb = clamp(float3(c.rgb) / c.a, 0.0, 1.0);
    float3 plain = rgb;
    rgb = mix(rgb, applyBig(rgb), bigOpacity * inside);
    float2 surface = (p - surfaceOrigin) / surfaceScale;
    float uf = length(surface - fadingCenter) / max(fadingReach, 0.0001);
    float fadingShadow = uf >= 1.0 ? 0.0 : profile.eval(float2(uf * 255.0 + 0.5, 0.5)).a;
    rgb = mix(rgb, applyLittle(rgb), fadingOpacity * fadingShadow * inside);
    float u = length(surface - littleCenter) / littleReach;
    float shadow = u >= 1.0 ? 0.0 : profile.eval(float2(u * 255.0 + 0.5, 0.5)).a;
    rgb = mix(rgb, applyLittle(rgb), littleOpacity * shadow * inside);
    float shown = max(max(bigOpacity, littleOpacity * shadow), fadingOpacity * fadingShadow) * inside;
    float n = fract(sin(dot(floor(p), float2(12.9898, 78.233))) * 43758.5453) - 0.5;
    rgb = clamp(rgb + (shown > 0.0 ? n / 255.0 : 0.0), 0.0, 1.0);
    rgb = mix(plain, rgb, strength);
    return half4(half3(rgb) * c.a, c.a);
}
"""
    }
}
