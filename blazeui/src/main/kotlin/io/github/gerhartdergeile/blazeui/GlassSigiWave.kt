package io.github.gerhartdergeile.blazeui

import android.graphics.RuntimeShader
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.BlendMode
import androidx.compose.ui.graphics.ShaderBrush
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.util.lerp
import kotlin.math.exp

internal class SigiVoiceBands {
    var low = 0f; private set
    var mid = 0f; private set
    var high = 0f; private set

    fun hear(level: Float, seconds: Double) {
        val l = if (level.isNaN()) 0f else level.coerceIn(0f, 1f)
        low = follow(low, l, seconds, 0.008, 0.07)
        mid = follow(mid, l * 0.3f, seconds, 0.01, 0.1)
        high = follow(high, l * 0.15f, seconds, 0.01, 0.1)
    }

    private fun follow(from: Float, to: Float, dt: Double, attack: Double, release: Double) =
        to + (from - to) * exp(-dt / (if (to > from) attack else release)).toFloat()
}

internal class SigiLight {
    private val wave by lazy { RuntimeShader(SIGI_WAVE_AGSL) }
    private val dots by lazy { RuntimeShader(SIGI_DOTS_AGSL) }

    fun drawWave(scope: DrawScope, shape: Rect, box: Rect, camera: Rect, seconds: Double, voice: SigiVoiceBands, f: SigiIslandFrame) = with(scope) {
        val s = wave
        s.setFloatUniform("density", density)
        s.setFloatUniform("box", box.left, box.top, box.width, box.height)
        s.setFloatUniform("shape", shape.center.x, shape.center.y, shape.width / 2f, shape.height / 2f)
        s.setFloatUniform("softness", f.softness)
        s.setFloatUniform("bend", -56f + 55f * f.think.coerceIn(0f, 1f))
        s.setFloatUniform("phase", ((2.5 * seconds) % 62.832).toFloat())
        s.setFloatUniform("voice", voice.low, voice.mid, voice.high)
        s.setFloatUniform("cover", camera.center.x, camera.center.y, camera.width / 2f, camera.height / 2f)
        s.setFloatUniform("covers", (1f - f.think).coerceIn(0f, 1f))
        s.setFloatUniform("resolved", f.resolved)
        s.setFloatUniform("alpha", f.light)
        drawRect(ShaderBrush(s), shape.topLeft, shape.size, blendMode = BlendMode.Plus)
    }

    fun drawDots(scope: DrawScope, center: Offset, seconds: Double, f: SigiIslandFrame) = with(scope) {
        val s = dots
        val r = 48f * density
        s.setFloatUniform("center", center.x, center.y)
        s.setFloatUniform("unit", 32f * (1f - f.flare / 3f) * density)
        s.setFloatUniform("time", (seconds % 62.83).toFloat())
        s.setFloatUniform("appear", f.ring.coerceAtLeast(0f))
        s.setFloatUniform("alpha", f.light * f.resolved)
        drawRect(ShaderBrush(s), Offset(center.x - r, center.y - r), androidx.compose.ui.geometry.Size(2 * r, 2 * r))
    }

    companion object {
        fun reflection(box: Rect, seconds: Double, voice: SigiVoiceBands, f: SigiIslandFrame, density: Float): GlassReflection? {
            val opacity = f.light * (1f - f.think.coerceIn(0f, 1f)) * f.resolved
            if (opacity <= 0.001f) return null
            val at = voice.low * (MIRROR.size - 1); val i = at.toInt().coerceIn(0, MIRROR.size - 2)
            fun of(n: Int) = lerp(MIRROR[i][n], MIRROR[i + 1][n], at - i)
            return GlassReflection(box.translate(0f, 53f * density), opacity = opacity * of(0), narrow = of(1), height = of(2), steep = of(3),
                sway = of(4), phase = ((2.5 * seconds) % 62.832).toFloat() + of(5))
        }

        private val MIRROR = arrayOf(
            floatArrayOf(0.551f, 1.834f, 0.5f, 1.84f, 0.117f, -0.12f),
            floatArrayOf(0.761f, 1.802f, 0.607f, 2.26f, 0.158f, 0.26f),
            floatArrayOf(0.945f, 1.74f, 0.851f, 3.34f, 0.076f, 0.9f),
            floatArrayOf(1.07f, 1.69f, 0.82f, 3.05f, 0f, 0.9f),
            floatArrayOf(1.10f, 1.651f, 0.836f, 3.01f, 0f, 0.9f))
    }
}

internal const val SIGI_WAVE_AGSL = """
${GLASS_SOFT_SHAPE_AGSL}uniform float density;
uniform float4 box;
uniform float4 shape;
uniform float softness;
uniform float4 cover;
uniform float covers;
uniform float bend;
uniform float phase;
uniform float3 voice;
uniform float resolved;
uniform float alpha;
float unresolvedGlow(float d) { return mix(1.0/(1.0+0.0004*d*d),1.0,resolved); }
half4 main(float2 at) {
    float2 q=at-shape.xy;
    float r=min(shape.z,shape.w);
    float2 c=q-clamp(q,-(shape.zw-float2(r)),shape.zw-float2(r));
    float l=length(c);
    float2 n=l>0.0 ? c/l : float2(0.0);
    float inside=r-l;
    if (softness>1.0 && inside<24.0*density) {
        float3 s=softShape(at,shape,float4(0.0),float2(r),softness*density);
        inside=-s.x; n=s.yz;
    }
    float x=clamp((inside+density)/(16.6667*density),0.0,1.0);
    float2 p=at+n*bend*density*(1.0-sqrt(x*(2.0-x)));
    float aspect=box.z/box.w;
    float2 u=(p-box.xy)/box.zw*2.0-1.0;
    float xn=u.x;
    u.x*=aspect;
    float low=voice.x; float mid=voice.y; float high=voice.z;
    float amp=min(0.42*low+0.125,0.3)*resolved;
    float strong=min(0.135*low+0.08,0.2);
    float chroma=min(1.0+0.3*(low+mid+high),1.25);
    float apart=min(1.5*low+6.0*mid+4.0*high,4.0)*resolved;
    float e=cos(min(abs(xn*0.9),1.0)*1.5707963);
    e*=e*amp;
    float point=max(length(u)-mix(0.14,0.1,resolved),0.0);
    float angle=u.x*1.25+phase;
    float y0=e*sin(angle);
    float3 light=float3(0.0);
    float bright=mix(0.1,strong,resolved);
    float thick=mix(0.1,0.08,resolved);
    float gain=mix(4.0+10.0*mid,1.0,resolved);
    float3 weights=mix(float3(1.0),float3(0.14,0.075,0.302),resolved);
    float3 steps=float3(-0.6,0.0,1.0);
    for (int i=0;i<3;i++) {
        float3 y=e*sin(float3(angle+apart*steps[i])+float3(-0.325,-0.1625,0.0)*chroma);
        float3 d=mix(float3(point),abs(float3(u.y)-y),resolved);
        float3 beside=max(float3(0.0),max(float3(u.y)-max(float3(y0),y),min(float3(y0),y)-float3(u.y)));
        float3 fill=min(0.02*mid*bright/(beside+0.001),float3(0.5))*resolved;
        light+=weights[i]*gain*(float3(unresolvedGlow(d.x),unresolvedGlow(d.y),unresolvedGlow(d.z))*bright/(d+thick)+0.025*resolved/(d+0.35)+fill);
    }
    light/=weights.x+weights.y+weights.z;
    float d0=mix(point,abs(u.y-y0),resolved);
    light+=0.5*mix(0.1,0.08,resolved)*(unresolvedGlow(d0)+(1.0-resolved)*(4.0+14.0*low))/(d0+mix(0.1,0.1601,resolved))+0.0125*resolved/(d0+0.35);
    light=pow(light,float3(1.5))*exp(-4.0*xn*xn);
    float luma=dot(light,float3(0.2126,0.7152,0.0722));
    light=clamp(max(mix(float3(luma),light,2.0),0.0)*resolved,0.0,1.0);
    float cr=min(cover.z,cover.w);
    float2 k=abs(at-cover.xy)-cover.zw+float2(cr);
    float away=(length(max(k,float2(0.0)))-cr)/(6.6667*density);
    light*=(1.0-covers/(1.0+exp(clamp(0.07056*away*away*away+1.5976*away,-40.0,40.0))))*alpha*clamp(inside+0.5,0.0,1.0);
    return half4(half3(light),half(max(light.r,max(light.g,light.b))));
}
"""

internal const val SIGI_DOTS_AGSL = """
uniform float2 center;
uniform float unit;
uniform float time;
uniform float appear;
uniform float alpha;
float joint(float a, float b, float k) { float h=max(k-abs(a-b),0.0)/k; return min(a,b)-h*h*k*0.25; }
half4 main(float2 at) {
    float2 q=(at-center)/unit;
    float all=1.0e3;
    float glow=0.0;
    for (int i=0;i<6;i++) {
        float n=float(i);
        float a=n*1.0471976+time*0.75;
        float2 dir=float2(cos(a),sin(a));
        float swell=mix(0.1,0.8,0.5-0.5*cos(6.2831853*fract((time-0.15*n)/1.1)));
        float2 mid=dir*0.45*appear;
        float2 side=float2(-dir.y,dir.x)*0.065*appear*swell;
        float r=max(0.1*appear*swell,1.0e-4);
        float d1=length(q-mid-side)-r;
        float d2=length(q-mid+side)-r;
        all=joint(all,joint(d1,d2,0.2*max(appear,0.01)),0.2+0.05*appear);
        float2 g=max(float2(d1,d2),0.0)/r;
        float2 end=min(g/6.0,1.0); end*=end; end*=end;
        float2 fall=(float2(1.0)-end)/(float2(1.0)+g);
        glow+=dot(fall,fall);
    }
    float px=2.0/unit;
    float cover=1.0-smoothstep(-px,px,all);
    float o=(1.0-exp(-(cover*4.0+glow*0.8)))*alpha;
    return half4(half(o));
}
"""
