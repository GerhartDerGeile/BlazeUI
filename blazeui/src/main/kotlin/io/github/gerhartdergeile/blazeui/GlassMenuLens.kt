package io.github.gerhartdergeile.blazeui

import android.graphics.RuntimeShader
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.asComposeRenderEffect

internal class GlassMenuLens {
    private val shader = RuntimeShader(AGSL)

    fun effect(menu: Rect, menuRadius: Float, source: Rect?, sourceRadius: Float, amountPt: Float, heightPt: Float,
        softnessPt: Float, density: Float): androidx.compose.ui.graphics.RenderEffect {
        shader.setFloatUniform("a", menu.center.x, menu.center.y, menu.width / 2f, menu.height / 2f)
        shader.setFloatUniform("b", source?.center?.x ?: 0f, source?.center?.y ?: 0f, (source?.width ?: 0f) / 2f, (source?.height ?: 0f) / 2f)
        shader.setFloatUniform("radii", menuRadius, sourceRadius)
        shader.setFloatUniform("amount", amountPt)
        shader.setFloatUniform("height", heightPt)
        shader.setFloatUniform("soft", softnessPt * density)
        shader.setFloatUniform("density", density)
        return android.graphics.RenderEffect.createRuntimeShaderEffect(shader, "content").asComposeRenderEffect()
    }

    private companion object {
        const val AGSL = """
uniform shader content;
uniform float4 a;
uniform float4 b;
uniform float2 radii;
uniform float amount;
uniform float height;
uniform float density;
uniform float soft;
float sat(float x) { return clamp(x, 0.0, 1.0); }
${GLASS_SOFT_SHAPE_AGSL}float lensCurve(float t) { t = sat(t); return sqrt(sat((2.0 - t) * t)); }
float3 shape(float2 p, float4 s, float radius) {
    float r = min(radius, min(s.z, s.w));
    float2 q = p - s.xy;
    float2 e = abs(q) - s.zw + r;
    float2 m = max(e, 0.0);
    float lm = length(m);
    float2 n = lm > 0.0 ? sign(q) * m / lm : (e.x > e.y ? float2(sign(q.x), 0.0) : float2(0.0, sign(q.y)));
    float2 o = float2(q.x, q.y * s.z / max(s.w, 0.01));
    float lo = length(o);
    float2 v = lo > 0.0 ? mix(n, o / lo, 0.5) : n;
    float lv = length(v);
    return float3(lm + min(max(e.x, e.y), 0.0) - r, lv > 0.0 ? v / lv : n);
}
half4 main(float2 p) {
    float2 away = abs(p - a.xy) - a.zw;
    if (b.z > 0.5) {
        float2 low = min(a.xy - a.zw, b.xy - b.zw); float2 high = max(a.xy + a.zw, b.xy + b.zw);
        away = max(low - p, p - high);
    }
    if (max(away.x, away.y) > 2.0) return half4(0.0);
    float3 d = shape(p, a, radii.x);
    if (b.z > 0.5) { float3 d2 = shape(p, b, radii.y); if (d2.x < d.x) d = d2; }
    if (soft > density) {
        float3 s = softShape(p, a, b, radii, soft);
        float2 o = float2(p.x - a.x, (p.y - a.y) * a.z / max(a.w, 0.01));
        float lo = length(o);
        float2 n = lo > 0.0 ? mix(s.yz, o / lo, 0.5) : s.yz;
        float t = sat((soft / density - 1.0) / 3.0) * sat((1.5 * soft + s.x) / (1.5 * soft) + 1.0);
        n = mix(d.yz, n, t);
        d = float3(mix(d.x, s.x, t), n / max(length(n), 0.0001));
    }
    float cov = sat(0.5 - d.x);
    if (cov <= 0.0) return half4(0.0);
    float depth = max(-d.x, 0.0) / density;
    float move = height < 0.01 ? 0.0 : -amount * (1.0 - lensCurve(depth / height)) * sat(0.25 + 0.165 * depth);
    return content.eval(p + d.yz * move * density) * half(cov);
}
"""
    }
}
