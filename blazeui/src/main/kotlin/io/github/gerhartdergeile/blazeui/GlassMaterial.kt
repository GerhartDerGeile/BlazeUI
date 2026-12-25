package io.github.gerhartdergeile.blazeui

import android.graphics.RuntimeShader
import kotlin.math.*

internal object GlassMaterial {
    const val blurRadiusLowDp = 2.07f / 0.57735026f
    const val blurRadiusHighDp = 2.30f / 0.57735026f
    const val blurRadiusFillDp = 12.90f / 0.57735026f

    fun createShader(diagnostic: Int = 0, optics: GlassOptics = GlassOptics(),
        profile: GlassProfile = GlassProfile.mapsSheet, tint: GlassTint? = null): RuntimeShader =
        createShader(GlassShaderParts.of(diagnostic, optics, profile, tint), diagnostic, optics, profile, tint)

    internal fun createShader(parts: GlassShaderParts, diagnostic: Int, optics: GlassOptics, profile: GlassProfile,
        tint: GlassTint?): RuntimeShader = RuntimeShader(source(parts)).apply {
        setIntUniform("diagnostic",diagnostic)
        applyMaterial(this, optics, profile, tint)
    }

    internal fun source(parts: GlassShaderParts): String = parts.constants() + AGSL

    internal fun setRimLight(shader: android.graphics.RuntimeShader, profile: GlassProfile, scale: Float) {
        val rim = GlassProfile.Companion.KeyFillHighlight
        shader.setFloatUniform("rimDiffuse", rim.DIFFUSE_HEIGHT, cos(0.65f * profile.rimKeySpread), rim.DIFFUSE_AMOUNT,
            profile.rimLight * scale)
    }

    fun applyMaterial(shader: RuntimeShader, optics: GlassOptics, profile: GlassProfile, tint: GlassTint?) = shader.apply {
        profile.faceMatrix.rows.forEachIndexed { i, row -> setFloatUniform("face_cm$i", row) }
        setFloatUniform("blurDist",profile.blurDistances.toFloatArray())
        setFloatUniform("blurAlpha",profile.blurOpacities.toFloatArray())
        setFloatUniform("blurInfo",profile.blurRadius,profile.blurRadiusAt(-1.0e4f),profile.atlasLevels[0],profile.atlasLevels[1])
        setFloatUniform("faceOpacity",profile.faceOpacity)
        setFloatUniform("sharpMix",profile.sharpMix)
        val hi2 = profile.atlasLevels[1] * profile.atlasLevels[1]
        setFloatUniform("wideMix", if (profile.wideLevel > profile.atlasLevels[1]) 1f / (profile.wideLevel * profile.wideLevel - hi2) else 0f, hi2)
        setIntUniform("lowSharp",if(profile.lowLevelSharp) 1 else 0)
        setFloatUniform("lowSpreadTexels",profile.interiorSpreadTexels)
        setFloatUniform("refractionMix",profile.refractionThreshold0,profile.refractionThreshold1,profile.refractionOpacity)
        setFloatUniform("fillInfo",profile.fillLightenOpacity,0.5f*profile.fillBlurRadius,profile.fillDarkenOpacity,profile.fillNormalOpacity)
        setFloatUniform("faceInfo",profile.faceMaxLuma,profile.clampLimit,if(profile.postFilter) 1f else 0f)
        val highlightRadians = Math.toRadians(optics.highlightAngle.toDouble()).toFloat()
        val dispersionRadians = Math.toRadians(optics.dispersionAngle.toDouble()).toFloat()
        setFloatUniform("highlightDir", sin(highlightRadians), cos(highlightRadians))
        setFloatUniform("ringShadow", profile.ringShadowOpacity, profile.ringShadowRadius, profile.ringShadowStroke, profile.ringShadowMask)
        setFloatUniform("dropShadow", profile.shadowOpacity, profile.shadowRadius, profile.shadowFaceOpacity)
        setFloatUniform("shadowOffsets", profile.ringShadowOffsetY, profile.shadowOffsetY)
        setFloatUniform("shadowColor", profile.shadowColor[0], profile.shadowColor[1], profile.shadowColor[2])
        val rim = GlassProfile.Companion.KeyFillHighlight
        setFloatUniform("rimDir", sin(rim.KEY_ANGLE.toDouble()).toFloat(), -cos(rim.KEY_ANGLE.toDouble()).toFloat())
        setFloatUniform("rimKey", rim.HEIGHT, cos(profile.rimKeySpread), rim.AMOUNT, rim.CURVATURE)
        setRimLight(this, profile, 1f)
        setFloatUniform("rimKeyPart", profile.rimKeyPart)
        val rm = profile.rimMatrix
        for (row in 0..2) setFloatUniform("rim_cm$row", rm[row * 4], rm[row * 4 + 1], rm[row * 4 + 2], rm[row * 4 + 3])
        setFloatUniform("refraction",optics.innerAmount,optics.innerHeight,optics.outerAmount,optics.outerHeight)
        setFloatUniform("displacementMat",optics.m00,optics.m01,optics.m10,optics.m11)
        setFloatUniform("highlightShape",optics.highlightHeight,optics.highlightSpread,optics.highlightAmount,optics.highlightOffset)
        setFloatUniform("highlightBias",optics.highlightBias)
        setFloatUniform("aberration",optics.dispersionAmount,optics.dispersionHeight,optics.dispersionOffset)
        setFloatUniform("aberrationDir",cos(dispersionRadians),sin(dispersionRadians))
        setFloatUniform("opticsSupportDp",maxOf(optics.supportDp,profile.interiorSupportDp,profile.effectSupportDp))
        val m = tint?.matrix ?: FloatArray(12)
        for (row in 0..2) setFloatUniform("tint_cm$row", m[row * 4], m[row * 4 + 1], m[row * 4 + 2], m[row * 4 + 3])
        setFloatUniform("tintInfo", tint?.maskOutsetDp ?: 0f, if (tint != null) 1f else 0f)
        setFloatUniform("bleed", profile.bleedAmount, 1f / profile.bleedHeight, profile.bleedOpacity, profile.bleedSpreadDp)
        val darken = if (profile.bleedDarkenBlend) floatArrayOf(1f, 0f) else floatArrayOf(-1f, 1f)
        setFloatUniform("bleedInfo", profile.bleedDistance0, profile.bleedDistance1, darken[0], darken[1])
        profile.bleedMatrix.rows.forEachIndexed { i, row -> setFloatUniform("bleed_cm$i", row) }
        setFloatUniform("ovalization", profile.gradientOvalization)
    }

    const val AGSL = """
uniform shader content;
uniform int diagnostic;
uniform float2 viewport;
uniform float2 blurTileSize;
uniform float2 fillTileSize;
uniform float density;
uniform float2 centerPx;
uniform float2 halfSizePx;
uniform float2 cornerRadiiPx;
uniform float4 union2;
uniform float2 union2Radii;
uniform float unionSmooth;
uniform float2 unionScale;
uniform float unionTint;
uniform float unionSoft;
uniform float4 unionMore[62];
uniform float4 unionMoreRadii[62];
uniform float unionMoreCount;
uniform float4 softFieldInfo;
uniform float2 softFieldSize;
uniform float2 softFieldOrigin;
uniform float pathField;
uniform float2 shapeScale;
uniform float4 face_cm0;
uniform float4 face_cm1;
uniform float4 face_cm2;
uniform float2 highlightDir;
uniform float4 refraction;
uniform float4 displacementMat;
uniform float4 highlightShape;
uniform float highlightBias;
uniform float3 aberration;
uniform float2 aberrationDir;
uniform float opticsSupportDp;
uniform float4 blurDist;
uniform float4 blurAlpha;
uniform float4 blurInfo;
uniform int lowSharp;
uniform float lowSpreadTexels;
uniform float3 refractionMix;
uniform float4 fillInfo;
uniform float3 faceInfo;
uniform float4 ringShadow;
uniform float3 dropShadow;
uniform float3 shadowColor;
uniform float2 shadowOffsets;
uniform float2 rimDir;
uniform float4 rimKey;
uniform float rimKeyPart;
uniform float4 shadeBox;
uniform float2 shadeInfo;
uniform float4 lightBox;
uniform float4 lightShape;
uniform float2 lightWave;
uniform float4 rimDiffuse;
uniform float4 rim_cm0;
uniform float4 rim_cm1;
uniform float4 rim_cm2;
uniform float4 tint_cm0;
uniform float4 tint_cm1;
uniform float4 tint_cm2;
uniform float2 tintInfo;
uniform float4 bleed;
uniform float4 bleedInfo;
uniform float4 bleed_cm0;
uniform float4 bleed_cm1;
uniform float4 bleed_cm2;
uniform float ovalization;
uniform float faceOpacity;
uniform float sharpMix;
uniform float2 wideMix;
uniform float4 arrow;
uniform float4 arrowShape;
float sat(float x) { return clamp(x, 0.0, 1.0); }
${GLASS_SOFT_FIELD_READ_AGSL}
float3 sdfShape(float2 p, float2 shapeCenterPx, float2 shapeHalfPx, float2 shapeRadiiPx, float2 stretch) {
    float2 restHalf = shapeHalfPx / stretch;
    float2 local = (p - shapeCenterPx) / stretch;
    float r = max(local.y < 0.0 ? shapeRadiiPx.x : shapeRadiiPx.y, 0.0001);
    float avgRx = r;
    float avgRy = max(0.5 * (shapeRadiiPx.x + shapeRadiiPx.y), 0.0001);
    float mixX = sat((1.5286649465560913 - restHalf.x / avgRx) * 1.891557216644287);
    float mixY = sat((1.5286649465560913 - restHalf.y / avgRy) * 1.891557216644287);
    float R = r * 1.5286649465560913;
    float rEff = mix(R, r, max(mixX, mixY));
    float2 a = abs(local);
    float2 q14 = a - restHalf + rEff;
    float2 u = max((a - restHalf + R) / R, float2(0.0));
    float len = length(u);
    float umax = max(u.x, u.y);
    float t = umax > 0.0 ? sat(min(u.x, u.y) / umax) : 0.0;
    float poly = (((-0.9260540009 * t + 3.1560099125) * t - 3.6412200928) * t + 1.2680300474) * t + 0.2685309947;
    float sc = len + 1.0 - 1.0 / (1.0 - t * t * sat(len) * poly);
    float circ = length(max(u * 1.5286649465560913 - 0.5286650062, float2(0.0))) * 0.6541655660 + 0.3458344340;
    float mx = mix(sc, circ, mixX);
    float my = mix(sc, circ, mixY);
    float sDir = u.y > u.x ? 1.0 : -1.0;
    float wDir = sat(0.5 - sDir + sDir * t);
    float dist = min(max(q14.x, q14.y), 0.0) + R * (mix(mx, my, wDir) - 1.0);
    float2 gq = max(q14, float2(0.0));
    float2 n = (gq.x + gq.y) > 0.0 ? normalize(gq) : (q14.x > q14.y ? float2(1.0, 0.0) : float2(0.0, 1.0));
    n *= sign(local);
    if (P_OVAL && ovalization>0.0) {
        float2 oval=float2(local.x,local.y*restHalf.x/restHalf.y);
        float ol=length(oval);
        if (ol>0.0) {
            float2 m=mix(n,oval/ol,ovalization);
            float ml=length(m);
            if (ml>0.0) n=m/ml;
        }
    }
    float2 ns = n / stretch;
    float nl = max(length(ns), 0.0001);
    return float3(dist / nl / density, ns / nl);
}
float3 unionBlend(float3 a, float3 b) {
    float k = unionSmooth * sat((1.0 - dot(a.yz, b.yz)) * 0.5);
    if (k <= 1e-4) return a.x <= b.x ? a : b;
    float h = sat(0.5 + 0.5 * (a.x - b.x) / k);
    return float3(mix(a.x, b.x, h) - k * h * (1.0 - h), mix(a.yz, b.yz, h));
}
bool sdfHead(float2 p, out float3 res, out float3 a, out float3 b) {
    if (P_FIELD && pathField > 0.5) { float3 f = softField(p); res = float3(f.x / density, f.yz); a = res; b = res; return false; }
    a = sdfShape(p, centerPx, halfSizePx, cornerRadiiPx, shapeScale);
    if (P_ARROW && arrowShape.x > 0.0) {
        float r = arrowShape.x; float f = arrowShape.y;
        float2 q = (p - arrow.xy) / density;
        q.y *= arrowShape.z;
        float2 side = float2(arrow.w, arrow.z);
        float2 aq = float2(abs(q.x), q.y);
        float yc = (centerPx.y + arrowShape.z * halfSizePx.y - arrow.y) * arrowShape.z / density + f;
        float2 c = float2((f + r - side.y * yc) / side.x, yc);
        float2 sgn = float2(q.x < 0.0 ? -1.0 : 1.0, arrowShape.z);
        if (aq.x < c.x) {
            float3 w;
            float2 v = aq - c;
            if (dot(v, float2(side.y, -side.x)) > 0.0) {
                float l = max(length(v), 0.0001);
                w = float3(f - l, -v / l);
            } else if (aq.x * arrow.z < aq.y * arrow.w) {
                float l = max(length(q), 0.0001);
                w = float3(l - r, aq / l);
            } else w = float3(dot(aq, side) - r, side);
            w.yz *= sgn;
            float ext = 30.0 * density;
            float3 rest = sdfShape(p, centerPx + float2(0.0, arrowShape.z * ext), halfSizePx + float2(0.0, ext), cornerRadiiPx, shapeScale);
            a = w.x > rest.x ? w : rest;
        } else {
            float flank = dot(aq, side) - r;
            if (q.y > yc - f && flank < a.x) a = float3(flank, side * sgn);
        }
    }
    if (!P_UNION || unionSmooth < 0.0) { res = a; b = a; return false; }
    b = sdfShape(p, union2.xy, union2.zw, union2Radii, unionScale);
    if (P_SOFT && unionSoft > 1.0) {
        float3 m = a.x <= b.x ? a : b;
        float3 s = softField(p);
        float2 n = s.yz;
        if (P_OVAL && ovalization > 0.0) {
            float2 o = float2(p.x - centerPx.x, (p.y - centerPx.y) * halfSizePx.x / halfSizePx.y);
            float ol = length(o);
            if (ol > 0.0) n = mix(n, o / ol, ovalization);
        }
        float t = sat((unionSoft - 1.0) / 3.0) * sat((1.5 * unionSoft + s.x / density) / (1.5 * unionSoft) + 1.0);
        if (P_SHADE) t *= sat(2.0 - s.x / density / (1.5 * unionSoft)) * sat(p.y / density + 1.0);
        n = mix(m.yz, n, t);
        res = float3(mix(m.x, s.x / density, t), n / max(length(n), 0.0001));
        return false;
    }
    res = unionBlend(a, b);
    return true;
}
float3 sdf(float2 p) {
    float3 r; float3 a; float3 b;
    if (!sdfHead(p, r, a, b)) return r;
    if (P_MORE) for (int i = 0; i < 62; i++) {
        if (float(i) >= unionMoreCount) break;
        float2 q = abs(p - unionMore[i].xy) - unionMore[i].zw;
        if (length(max(q, float2(0.0))) / density >= r.x + unionSmooth) continue;
        r = unionBlend(r, sdfShape(p, unionMore[i].xy, unionMore[i].zw, unionMoreRadii[i].xy, float2(1.0)));
    }
    return r;
}
float3 sdfTinted(float2 p, out float tintD) {
    tintD = 1e4;
    float3 r; float3 a; float3 b;
    bool more = sdfHead(p, r, a, b);
    if (!P_UNION || unionSmooth < 0.0 || (P_FIELD && pathField > 0.5)) return r;
    bool tints = P_TINT && unionTint > 0.5;
    float3 ts = float3(1e4, 0.0, 0.0);
    if (tints && mod(unionTint, 2.0) > 0.5) ts = a;
    if (tints && unionTint > 1.5) ts = ts.x >= 1e4 ? b : unionBlend(ts, b);
    if (more && P_MORE) for (int i = 0; i < 62; i++) {
        if (float(i) >= unionMoreCount) break;
        bool tinted = tints && unionMoreRadii[i].z > 0.5;
        float2 q = abs(p - unionMore[i].xy) - unionMore[i].zw;
        float lim = tinted ? max(r.x, min(ts.x, 10.0)) : r.x;
        if (length(max(q, float2(0.0))) / density >= lim + unionSmooth) continue;
        float3 m = sdfShape(p, unionMore[i].xy, unionMore[i].zw, unionMoreRadii[i].xy, float2(1.0));
        r = unionBlend(r, m);
        if (tinted) ts = ts.x >= 1e4 ? m : unionBlend(ts, m);
    }
    tintD = ts.x;
    return r;
}
float lens(float t) { t=sat(t); return sqrt(sat((2.0-t)*t)); }
float blurSeg(float d, float a, float b) { return a==b ? (d>=a ? 1.0 : 0.0) : sat((d-a)/(b-a)); }
float blurAt(float d) {
    float o=blurAlpha.x+(blurAlpha.y-blurAlpha.x)*blurSeg(d,blurDist.x,blurDist.y)
        +(blurAlpha.z-blurAlpha.y)*blurSeg(d,blurDist.y,blurDist.z)
        +(blurAlpha.w-blurAlpha.z)*blurSeg(d,blurDist.z,blurDist.w);
    return blurInfo.x*o;
}
float3 sampleFill(float2 p) {
    p=clamp(p*0.25,float2(0.5),fillTileSize-0.5);
    return float3(content.eval(p+float2(viewport.x+blurTileSize.x,0)).rgb);
}
float3 sampleBlur(float2 p, float radius) {
    float2 h=clamp(p*0.5,float2(0.5),blurTileSize-0.5);
    float lo=blurInfo.z, hi=blurInfo.w;
    float w=sat((radius*radius-lo*lo)/(hi*hi-lo*lo));
    float3 low;
    if (P_LOWSHARP && lowSharp==1) low=float3(content.eval(clamp(p,float2(0.5),viewport-0.5)).rgb);
    else if (!P_LOWSPREAD || lowSpreadTexels<=0.0) low=float3(content.eval(h+float2(viewport.x,0)).rgb);
    else {
        float a=lowSpreadTexels;
        float2 lo2=float2(0.5), hi2=blurTileSize-0.5, o=float2(viewport.x,0);
        low=0.25*(float3(content.eval(clamp(p*0.5+float2(a,a),lo2,hi2)+o).rgb)+float3(content.eval(clamp(p*0.5+float2(-a,a),lo2,hi2)+o).rgb)
                 +float3(content.eval(clamp(p*0.5+float2(a,-a),lo2,hi2)+o).rgb)+float3(content.eval(clamp(p*0.5-float2(a,a),lo2,hi2)+o).rgb));
    }
    if (P_LEVELS) low=mix(low,float3(content.eval(h+float2(viewport.x,blurTileSize.y)).rgb),w);
    if (P_SHARPMIX && sharpMix>0.0) low=mix(low,float3(content.eval(clamp(p,float2(0.5),viewport-0.5)).rgb),sharpMix);
    if (P_WIDEMIX && wideMix.x>0.0 && radius*radius>wideMix.y) low=mix(low,sampleFill(p),sat((radius*radius-wideMix.y)*wideMix.x));
    return low;
}
float2 transformDisplacement(float2 n) {
    return float2(dot(displacementMat.xy,n),dot(displacementMat.zw,n));
}
float2 aberrationVector(float d, float2 n) {
    float amount=aberration.x*(1.0-lens((-d-aberration.z)/aberration.y));
    float2 rotated=float2(aberrationDir.x*n.x-aberrationDir.y*n.y,
                         aberrationDir.y*n.x+aberrationDir.x*n.y);
    return transformDisplacement(rotated).yx*(amount*density);
}
float3 spectralBlur(float2 p, float radius) {
    float2 stepPx=float2(0.25*max(log2(max(radius*density,1.0)),0.0));
    return 0.25*(sampleBlur(p+stepPx,radius)+sampleBlur(p-stepPx,radius)
        +sampleBlur(p+float2(stepPx.x,-stepPx.y),radius)
        +sampleBlur(p+float2(-stepPx.x,stepPx.y),radius));
}
float3 sampleDispersed(float2 p, float radius, float2 spreadPx) {
    if (!P_DISPERSION || aberration.x==0.0) return sampleBlur(p,radius);
    if (dot(spreadPx,spreadPx)==0.0) return spectralBlur(p,radius);
    float3 sum=float3(0.0);
    for (int i=0; i<3; ++i) {
        float t=1.0-float(i)/3.0;
        float3 c=spectralBlur(p+t*spreadPx,radius);
        sum+=c*float3(t*0.5,(1.0-t)/3.0,0.0);
    }
    for (int i=0; i<4; ++i) {
        float t=float(i)/3.0;
        float3 c=spectralBlur(p-t*spreadPx,radius);
        sum+=c*float3(0.0,(1.0-t)/3.0,t*0.5);
    }
    return sum;
}
float highlightMask(float d, float2 n, float fw, float cov) {
    if (!P_HIGHLIGHT || highlightShape.x<=0.0) return 0.0;
    float shifted=d+highlightShape.w;
    bool stroke=highlightShape.w<0.0 && abs(highlightShape.x+highlightShape.w)<0.001;
    if (shifted>=0.5*fw) return 0.0;
    if (stroke ? cov>=1.0 : highlightShape.x+0.5*fw<=-shifted) return 0.0;
    float rim;
    if (stroke) rim=(1.0-cov)*sat(-shifted/fw+0.5);
    else {
        float th=1.0-sat(-shifted/highlightShape.x);
        rim=mix(th>0.0 ? 1.0 : 0.0,th,0.75)*sat((shifted+highlightShape.x)/fw+0.5)*sat(-shifted/fw+0.5);
    }
    float proj=dot(highlightDir,n);
    float2 a=clamp((float2(proj,-proj)-highlightShape.y)/(1.0-highlightShape.y),0.0,1.0)*rim;
    float2 h=a/max(float2(1.0)+highlightShape.z*(1.0-a),float2(0.000001));
    return h.x+h.y;
}
float gaussian_tail(float x) {
    float ax = abs(x) * 0.70710678;
    float t = 1.0 / (1.0 + 0.3275911 * ax);
    float p = ((((1.061405429 * t - 1.453152027) * t + 1.421413741) * t - 0.284496736) * t + 0.254829592) * t;
    float tail = 0.5 * p * exp(-ax * ax);
    return x >= 0.0 ? tail : 1.0 - tail;
}
float kfLobe(float D, float h, float shade, float proj, float s, float a, float fw) {
    float m=sat(D/fw+0.5)*shade*sat((h-D)/fw+0.5)*sat((proj-s)/max(1.0-s,0.000001));
    return m/max(1.0+a*(1.0-m),0.000001);
}
float kfPair(float D, float proj, float fw) {
    float t=sat(D/rimKey.x);
    float sharp=kfLobe(D,rimKey.x,mix(t<1.0 ? 1.0 : 0.0,1.0-t,rimKey.w),proj,rimKey.y,rimKey.z,fw);
    float diffuse=kfLobe(D,rimDiffuse.x,1.0-sat(D/rimDiffuse.x),proj,rimDiffuse.y,rimDiffuse.z,fw);
    return sharp+diffuse;
}
float keyFillLight(float d, float2 n, float fw) {
    float nl=max(length(n),0.000001);
    float D=-d/nl;
    if (!P_KEYFILL || rimDiffuse.w<=0.0 || D< -5.0) return 0.0;
    float2 u=n/nl;
    fw=max((abs(u.x)+abs(u.y))/density,0.0001);
    float proj=dot(rimDir,u);
    return rimDiffuse.w*(rimKeyPart*kfPair(D,proj,fw)+kfPair(D,-proj,fw));
}
float tintFade(float d) {
    if (d<=0.0) return 1.0;
    if (d>=10.0) return 0.0;
    float x=d*0.1; float t=x;
    for (int i=0;i<5;i++) {
        float m=1.0-t;
        float f=3.0*m*m*t*0.60938+3.0*m*t*t*0.47124+t*t*t-x;
        float g=3.0*m*m*0.60938+6.0*m*t*(0.47124-0.60938)+3.0*t*t*(1.0-0.47124);
        t=sat(t-f/max(g,0.0001));
    }
    float m=1.0-t;
    return 1.0-(3.0*m*m*t*0.00663+3.0*m*t*t*0.99115+t*t*t);
}
float3 applyTint(float3 rgb, float d, float fw, float tintD) {
    if (!P_TINT || tintInfo.y<0.5) return rgb;
    float a=sat(0.5-(d-tintInfo.x)/fw);
    if (P_UNION && unionTint>0.5 && unionSmooth>=0.0) a*=tintFade(tintD);
    float4 v=float4(rgb,1);
    float3 m=float3(dot(v,tint_cm0),dot(v,tint_cm1),dot(v,tint_cm2));
    return rgb+a*(m-rgb);
}
float3 hueClamp(float3 rgb, float limit) {
    float m=max(max(rgb.r,rgb.g),rgb.b);
    return m>limit ? rgb*(limit/m) : rgb;
}
float3 face(float3 rgb) {
    float Y=dot(rgb,float3(0.2126,0.7152,0.0722));
    float k=sat(1.0-Y*(1.0-faceInfo.x));
    rgb=mix(float3(k*Y),k*rgb,1.0+0.3*(1.0-k));
    float4 v=float4(rgb,1);
    return float3(dot(v,face_cm0),dot(v,face_cm1),dot(v,face_cm2));
}
float3 postFilter(float3 rgb) {
    if(!P_POST || faceInfo.z<0.5) return rgb;
    return hueClamp(rgb*float3(1.0085266,1.0199335,1.0020735)-0.0030000003,1.2);
}
float3 edgeBleed(float3 rgb, float2 p, float d, float2 displacement) {
    if (!P_BLEED || bleed.z<=0.0) return rgb;
    float disp=bleed.x*(1.0-lens(-d*bleed.y));
    float2 q=p+disp*displacement;
    float a=bleed.w*density;
    float3 c=0.25*(sampleFill(q+float2(a,a))+sampleFill(q+float2(-a,a))+sampleFill(q+float2(a,-a))+sampleFill(q-float2(a,a)));
    float4 v=float4(c,1);
    float3 b=float3(dot(v,bleed_cm0),dot(v,bleed_cm1),dot(v,bleed_cm2));
    float w=sat((d-bleedInfo.x)/(bleedInfo.y-bleedInfo.x));
    float Y=sat(dot(rgb,float3(0.2125,0.7154,0.0721)));
    float f=bleedInfo.z*Y+bleedInfo.w;
    f=f*f*w;
    return mix(rgb,b,f*f*bleed.z);
}
float2 fillStep() { return float2(0.25*log2(max(fillInfo.y*density,1.0))); }
float3 fillMix(float3 inner, float3 fillRgb) {
    return mix(fillInfo.z*min(inner,fillRgb)+fillInfo.x*max(inner,fillRgb)+(1.0-fillInfo.x-fillInfo.z)*inner,fillRgb,fillInfo.w);
}
float3 applyShade(float3 rgb, float2 p) {
    if (!P_SHADE) return rgb;
    float r=min(shadeBox.z,shadeBox.w);
    float2 q=abs(p-shadeBox.xy)-shadeBox.zw+float2(r);
    float round=smoothstep(-shadeInfo.x,shadeInfo.x,shadeBox.z>shadeBox.w ? q.x : q.y);
    float x=(length(max(q,float2(0.0)))+min(max(q.x,q.y),0.0)-r)/shadeInfo.x+round*shadeInfo.x/(2.0*r);
    float a=max(1.0/(1.0+exp(clamp(0.07056*x*x*x+1.5976*x,-40.0,40.0))),shadeInfo.y);
    float noise=fract(52.9829189*fract(dot(p,float2(0.06711056,0.00583715))))-0.5;
    return clamp(rgb*(1.0-a)+(a<1.0 ? noise/255.0 : 0.0),0.0,1.0);
}
float3 applyReflection(float3 rgb, float2 p) {
    if (!P_REFLECT) return rgb;
    float2 u=(p-lightBox.xy)/lightBox.zw;
    float e=cos(min(abs(u.x*0.9),1.0)*1.5707963);
    float y=(u.y-lightWave.x*e*e*sin(u.x*1.25*lightBox.z/lightBox.w+lightWave.y))/lightShape.z;
    float a=lightShape.x*exp(-lightShape.y*lightShape.y*u.x*u.x)*pow(1.0+y*y,-lightShape.w);
    float3 lit=float3(dot(rgb,float3(1.138,-0.375,-0.038)),dot(rgb,float3(-0.112,0.875,-0.038)),dot(rgb,float3(-0.112,-0.375,1.212)))+0.45;
    return mix(rgb,clamp(lit,0.0,1.0),clamp(a,0.0,0.96));
}
half4 main(float2 p) {
    if (p.x>=viewport.x || p.y>=viewport.y) return half4(0);
    if (P_DIAG && diagnostic==1) return content.eval(p);
    if (P_DIAG && diagnostic==2) return half4(content.eval(clamp(p*0.5,float2(0.5),blurTileSize-0.5)+float2(viewport.x,0)).rgb,1);
    if (P_DIAG && diagnostic==3) return half4(content.eval(clamp(p*0.5,float2(0.5),blurTileSize-0.5)+float2(viewport.x,blurTileSize.y)).rgb,1);
    if (P_DIAG && diagnostic==4) return half4(sampleFill(p),1);
    if (P_DIAG && diagnostic==5) return half4(face(float3(content.eval(p).rgb)),1);
    float guardPx=max(cornerRadiiPx.x,cornerRadiiPx.y)*max(shapeScale.x,shapeScale.y)*1.5286649465560913+opticsSupportDp*density;
    float2 deepMargin=halfSizePx-float2(guardPx)-abs(p-centerPx);
    if (!P_REFLECT && (!P_DIAG || diagnostic==0) && deepMargin.x>0.0 && deepMargin.y>0.0 && (!P_UNION || unionSmooth<0.0) && (!P_FIELD || pathField<0.5)) {
        float3 inner=sampleDispersed(p,blurInfo.y,float2(0.0));
        float2 stepPx=fillStep();
        if (P_LEVELS) inner=fillMix(inner,0.5*(sampleFill(p+stepPx)+sampleFill(p-stepPx)));
        float3 rgb=hueClamp(edgeBleed(mix(inner,face(inner),faceOpacity),p,-1.0e4,float2(0.0)),faceInfo.y);
        return half4(clamp(applyShade(applyTint(postFilter(rgb),-1.0e4,1.0,-1.0e4),p),0.0,1.0),1.0);
    }
    float tintD;
    float3 s=sdfTinted(p,tintD);
    float d=s.x;
    float2 n=s.yz;
    float fw=max((abs(n.x)+abs(n.y))/density,0.0001);
    float cov=sat(0.5-d/fw);
    float2 displacement=transformDisplacement(n)*density;
    float di=refraction.x*(1.0-lens(-d/refraction.y));
    float blur=blurAt(d+di);
    float2 innerPoint=p+di*displacement;
    float2 spread=aberrationVector(d,n);
    if (P_DIAG && diagnostic==6) return half4(sampleDispersed(innerPoint,blur,spread),1);
    if (P_DIAG && diagnostic==7) return half4(sampleBlur(innerPoint,blur),1);
    if (P_DIAG && diagnostic==8) return half4(float3(highlightMask(d,n,fw,cov)),1);
    float3 backdrop=float3(content.eval(p).rgb);
    float3 rgb=backdrop;
    if (P_DROP && dropShadow.x>0.0 && cov<1.0) {
        float ds=sdf(p-float2(0.0,shadowOffsets.y*density)).x;
        float k=dropShadow.x*gaussian_tail(ds*1.41421356/max(dropShadow.y,0.000001))*(1.0-cov);
        rgb=rgb*(1.0-k*dropShadow.z)+shadowColor*k;
    }
    if (cov>0.0) {
        float3 inner=sampleDispersed(innerPoint,blur,spread);
        float2 stepPx=fillStep();
        if (P_LEVELS) inner=fillMix(inner,0.5*(sampleFill(p+stepPx)+sampleFill(p-stepPx)));
        float outerShare=P_REFMIX ? refractionMix.z*sat((d-refractionMix.x)/(refractionMix.y-refractionMix.x)) : 0.0;
        if (outerShare>0.0) {
            float dout=refraction.z*(1.0-lens(-d/refraction.w));
            inner=mix(inner,sampleBlur(p+dout*displacement,blurAt(d+dout)),outerShare);
        }
        inner=edgeBleed(mix(inner,face(inner),faceOpacity),p,d,displacement);
        rgb=mix(rgb,inner,cov);
    }
    if (P_RING && ringShadow.x>0.0 && (cov>0.0 || ringShadow.w<1.0)) {
        float rx=sdf(p-float2(0.0,shadowOffsets.x*density)).x;
        float r=max(ringShadow.y,0.000001);
        float ring=sat(gaussian_tail(rx/r)-gaussian_tail((rx+ringShadow.z)/r))*ringShadow.x*mix(1.0,cov,ringShadow.w);
        rgb*=1.0-ring;
    }
    float hl=highlightMask(d,n,fw,cov);
    rgb*=float3(1.0)+(highlightBias*hl)*(float3(3.0)-2.0*rgb);
    rgb=applyTint(rgb,d,fw,tintD);
    if (P_SHADE) rgb=mix(rgb,applyShade(rgb,p),cov);
    rgb=applyReflection(rgb,p);
    float kf=keyFillLight(d,n,fw);
    if (kf>0.0) {
        float4 v=float4(rgb,1);
        float3 lit=clamp(float3(dot(v,rim_cm0),dot(v,rim_cm1),dot(v,rim_cm2)),0.0,1.0);
        rgb+=kf*(lit-rgb);
    }
    rgb=hueClamp(rgb,faceInfo.y);
    float3 post=postFilter(rgb);
    rgb=mix(rgb,post,cov);
    float3 outRgb=clamp(rgb,0.0,1.0);
    float3 up=(outRgb-backdrop)/max(float3(1.0)-backdrop,float3(0.0001));
    float3 down=(backdrop-outRgb)/max(backdrop,float3(0.0001));
    float3 need=max(up,down);
    float alpha=clamp(max(cov,max(need.r,max(need.g,need.b))),0.0,1.0);
    return half4(outRgb-(1.0-alpha)*backdrop,alpha);
}
"""
}

internal data class LumaChromaMatrix(val cm0: FloatArray, val cm1: FloatArray, val cm2: FloatArray) {
    val rows get() = listOf(cm0, cm1, cm2)
}

internal fun computeLumaChromaMatrix(black: Float, white: Float, saturation: Float,
    fillR: Float, fillG: Float, fillB: Float, fillA: Float): LumaChromaMatrix {
    val dl=white-black
    val ds=saturation
    val weights=floatArrayOf(0.2126f,0.7152f,0.0722f)
    val fill=floatArrayOf(fillR,fillG,fillB)
    val rows=Array(3) { row -> FloatArray(4) { col ->
        if (col==3) black*(1f-fillA)+fill[row]*fillA
        else ((dl-ds)*weights[col]+if(row==col) ds else 0f)*(1f-fillA)
    } }
    return LumaChromaMatrix(rows[0],rows[1],rows[2])
}
private fun computeLumaChromaMatrix(black: Float, white: Float, saturation: Float,
    vararg fill: Float) = computeLumaChromaMatrix(black,white,saturation,fill[0],fill[1],fill[2],fill[3])

internal fun circularLens(t: Float): Float = t.coerceIn(0f,1f).let { sqrt(((2f-it)*it).coerceIn(0f,1f)) }

internal fun supercircleSdf(x: Float, y: Float, halfWidth: Float, halfHeight: Float, radius: Float): Float =
    supercircleSdf(x, y, halfWidth, halfHeight, topRadius = radius, bottomRadius = radius)

internal fun supercircleSdf(x: Float, y: Float, halfWidth: Float, halfHeight: Float,
    topRadius: Float, bottomRadius: Float = topRadius): Float {
    require(halfWidth > 0f && halfHeight > 0f && topRadius >= 0f && bottomRadius >= 0f)
    val r = max(if (y < 0f) topRadius else bottomRadius, 0.0001f)
    val avgRx = r
    val avgRy = max(0.5f * (topRadius + bottomRadius), 0.0001f)
    val mixX = ((1.5286649465560913f - halfWidth / avgRx) * 1.891557216644287f).coerceIn(0f, 1f)
    val mixY = ((1.5286649465560913f - halfHeight / avgRy) * 1.891557216644287f).coerceIn(0f, 1f)
    val R = r * 1.5286649465560913f
    fun mix(a: Float, b: Float, t: Float) = a + (b - a) * t
    val rEff = mix(R, r, max(mixX, mixY))
    val ax = abs(x); val ay = abs(y)
    val qx = ax - halfWidth + rEff; val qy = ay - halfHeight + rEff
    val ux = max((ax - halfWidth + R) / R, 0f)
    val uy = max((ay - halfHeight + R) / R, 0f)
    val len = sqrt(ux * ux + uy * uy)
    val umax = max(ux, uy)
    val t = if (umax > 0f) (min(ux, uy) / umax).coerceIn(0f, 1f) else 0f
    val poly = (((-0.9260540009f * t + 3.1560099125f) * t - 3.6412200928f) * t + 1.2680300474f) * t + 0.2685309947f
    val sc = len + 1f - 1f / (1f - t * t * len.coerceIn(0f, 1f) * poly)
    val cx = max(ux * 1.5286649465560913f - 0.5286650062f, 0f)
    val cy = max(uy * 1.5286649465560913f - 0.5286650062f, 0f)
    val circ = sqrt(cx * cx + cy * cy) * 0.6541655660f + 0.3458344340f
    val mx = mix(sc, circ, mixX); val my = mix(sc, circ, mixY)
    val sDir = if (uy > ux) 1f else -1f
    val wDir = (0.5f - sDir + sDir * t).coerceIn(0f, 1f)
    return min(max(qx, qy), 0f) + R * (mix(mx, my, wDir) - 1f)
}

internal fun glassGaussianTail(x: Float): Float {
    val ax = abs(x) * 0.70710678f
    val t = 1f / (1f + 0.3275911f * ax)
    val p = ((((1.061405429f * t - 1.453152027f) * t + 1.421413741f) * t - 0.284496736f) * t + 0.254829592f) * t
    val tail = 0.5f * p * exp(-ax * ax)
    return if (x >= 0f) tail else 1f - tail
}
