package io.github.gerhartdergeile.blazeui

internal const val GLASS_SOFT_SHAPE_AGSL = """
const int SOFT_ROWS = 12;
float softPhi(float x) {
    float a = min(abs(x) * 0.70710678, 4.0);
    float y = 1.0 + (0.278393 + (0.230389 + 0.078108 * a * a) * a) * a;
    y *= y;
    float e = 1.0 - 1.0 / (y * y);
    return 0.5 + 0.5 * sign(x) * e;
}
float softHalfWidth(float4 s, float radius, float y) {
    float dy = abs(y - s.y);
    if (dy >= s.w) return -1.0;
    float r = min(radius, min(s.z, s.w));
    float k = max(dy - (s.w - r), 0.0);
    return s.z - r + sqrt(max(r * r - k * k, 0.0));
}
float3 softShape(float2 p, float4 a, float4 b, float2 radii, float sigma) {
    float top = a.y - a.w; float bottom = a.y + a.w;
    if (b.z > 0.5) { top = min(top, b.y - b.w); bottom = max(bottom, b.y + b.w); }
    float lo = clamp(p.y - 3.0 * sigma, top, bottom); float hi = clamp(p.y + 3.0 * sigma, top, bottom);
    float h = (hi - lo) / float(SOFT_ROWS);
    float c = 0.0; float2 g = float2(0.0);
    for (int i = 0; i < SOFT_ROWS; ++i) {
        float y = lo + (float(i) + 0.5) * h;
        float left = 1.0e6; float right = -1.0e6;
        float w = softHalfWidth(a, radii.x, y);
        if (w > 0.0) { left = a.x - w; right = a.x + w; }
        if (b.z > 0.5) {
            float w2 = softHalfWidth(b, radii.y, y);
            if (w2 > 0.0) { left = min(left, b.x - w2); right = max(right, b.x + w2); }
        }
        if (right > left) {
            float v = (y - p.y) / sigma;
            float row = 0.39894228 * exp(-0.5 * v * v) * h / sigma;
            float l = (p.x - left) / sigma; float r = (p.x - right) / sigma;
            float span = softPhi(l) - softPhi(r);
            c += row * span;
            g += row * float2(0.39894228 * (exp(-0.5 * min(l * l, 60.0)) - exp(-0.5 * min(r * r, 60.0))), span * v);
        }
    }
    c = clamp(c, 0.0001, 0.9999);
    float gl = length(g);
    return float3(-sigma * (pow(c, 0.135) - pow(1.0 - c, 0.135)) / 0.1975, gl > 1.0e-6 ? -g / gl : float2(0.0, 1.0));
}
"""

internal val GLASS_SOFT_FIELD_AGSL = """
uniform float4 a;
uniform float4 b;
uniform float2 radii;
uniform float sigma;
uniform float rasterStep;
${GLASS_SOFT_SHAPE_AGSL.replace("SOFT_ROWS = 12", "SOFT_ROWS = 36")}half4 main(float2 q) {
    float3 s = softShape(q * rasterStep, a, b, radii, sigma);
    float v = floor(clamp(s.x / (8.0 * sigma) + 0.5, 0.0, 1.0) * 2047.0 + 0.5);
    float nx = abs(s.y) < 1.0e-4 ? 1.0e-4 : s.y;
    float an = floor((atan(s.z, nx) / 6.28318531 + 0.5) * 4095.0 + 0.5);
    float vh = floor(v / 8.0); float ah = floor(an / 256.0);
    float vl = v - vh * 8.0; float al = an - ah * 256.0;
    if (mod(vh, 2.0) > 0.5) vl = 7.0 - vl;
    if (mod(ah, 2.0) > 0.5) al = 255.0 - al;
    return half4(half(vh / 255.0), half((ah * 16.0 + 4.0 + vl) / 255.0), half(al / 255.0), 1.0);
}
"""

internal const val GLASS_SOFT_FIELD_READ_AGSL = """
float3 softTexel(float2 i) {
    float3 t = floor(float3(content.eval(softFieldInfo.xy + i + 0.5).rgb) * 255.0 + 0.5);
    float ah = floor(t.y / 16.0); float vl = clamp(t.y - ah * 16.0 - 4.0, 0.0, 7.0); float al = t.z;
    if (mod(t.x, 2.0) > 0.5) vl = 7.0 - vl;
    if (mod(ah, 2.0) > 0.5) al = 255.0 - al;
    float v = t.x * 8.0 + vl; float an = ah * 256.0 + al;
    float ang = (an / 4095.0 - 0.5) * 6.28318531;
    return float3((v / 2047.0 - 0.5) * 8.0 * softFieldInfo.w, cos(ang), sin(ang));
}
float3 softField(float2 p) {
    float2 u = clamp((p - softFieldOrigin) / softFieldInfo.z - 0.5, float2(0.0), softFieldSize - 1.001);
    float2 i = floor(u); float2 f = u - i;
    float3 m = mix(mix(softTexel(i), softTexel(i + float2(1.0, 0.0)), f.x),
        mix(softTexel(i + float2(0.0, 1.0)), softTexel(i + float2(1.0, 1.0)), f.x), f.y);
    float l = length(m.yz);
    return float3(m.x, l > 1.0e-6 ? m.yz / l : float2(0.0, 1.0));
}
"""
