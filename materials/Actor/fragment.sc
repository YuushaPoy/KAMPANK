$input v_clipPosition, v_color0, v_fog, v_light, v_texcoord0, v_worldPos, v_shadow, v_sun, v_normal

#include <bgfx_shader.sh>
#include <MinecraftRenderer.Materials/ActorUtil.dragonh>
#include <MinecraftRenderer.Materials/FogUtil.dragonh>
#include <MinecraftRenderer.Materials/DitherUtil.dragonh>
#include <ShadowMapFS.sh>

uniform vec4 ColorBased;
uniform vec4 ChangeColor;
uniform vec4 UseAlphaRewrite;
uniform vec4 TintedAlphaTestEnabled;
uniform vec4 MatColor;
uniform vec4 OverlayColor;
uniform vec4 TileLightColor;
uniform vec4 MultiplicativeTintColor;
uniform vec4 ActorFPEpsilon;
uniform vec4 HudOpacity;
uniform vec4 DitherParams;
uniform vec4 DitherParams2[3];
uniform vec4 DitheringEnabledToggle;
uniform vec4 FogControl;

SAMPLER2D_AUTOREG(s_MatTexture);
SAMPLER2D_AUTOREG(s_MatTexture1);

//underwater (samakan dengan RenderChunk: UDW_*)

//actor

//end

highp float endFogAmt(highp vec4 f) {
    highp float ungu = smoothstep(0.0, 0.012, min(f.r, f.b) - f.g);
    highp float gelap = 1.0 - smoothstep(0.05, 0.14, max(f.r, max(f.g, f.b)));
    highp float hasil = ungu * gelap;
#if (1)

    hasil *= smoothstep(0.25, 0.45, f.g / max(min(f.r, f.b), 0.001));
#endif
    return hasil;
}

highp float nbJarak(highp vec3 c, highp vec3 r) {
    highp vec3 d = c - r;
    return dot(d, d);
}

highp vec3 nbMix3(highp vec3 a, highp vec3 b, highp vec3 c, highp vec3 d, highp vec3 e, highp vec4 w, highp float wb) {
    return a * w.x + b * w.y + c * w.z + d * w.w + e * wb;
}

highp float nbMix1(highp float a, highp float b, highp float c, highp float d, highp float e, highp vec4 w, highp float wb) {
    return a * w.x + b * w.y + c * w.z + d * w.w + e * wb;
}

highp vec3 ACES(highp vec3 x) {
    highp float a = 3.0;
    highp float b = 0.001;
    highp float c = 3.1;
    highp float d = 0.48;
    highp float e = 0.1;
    return ((x * (a * x + b)) / (x * (c * x + d) + e));
}

highp vec3 Tm(highp vec3 x) {
    highp float a = 4.1;
    highp float b = 0.01;
    highp float c = 2.6;
    highp float d = 0.56;
    highp float e = 0.4;
    return (x * (a * x + b)) / (x * (c * x + d) + e);
}

highp vec3 actorSaturation(highp vec3 rgb, highp float adjustment) {
    highp vec3 W = vec3(0.2125, 0.7154, 0.0721);
    highp vec3 intensity = vec3_splat(dot(rgb, W));
    return mix(intensity, rgb, adjustment);
}

//grade

bool actorDeteksiUdw(highp vec4 fctl, highp vec4 fclr, bool akhir) {
    return (fctl.x < 0.01) && (fctl.y < (0.8)) && !akhir
        && (fclr.r < fclr.g * (0.5)) && (fclr.b > fclr.g) && (fclr.r < 0.35);
}

highp vec3 actorGrade(highp vec3 c, highp vec4 vFog, highp vec4 vClip, highp vec4 vLight, highp vec3 vWorld) {
    highp vec4 fctl = FogControl;
    if (fctl.z < 1.0) {
        return c;
    }
    highp vec4 fclr = vFog;
    highp vec3 ks = vClip.xyz;
    highp float endF = endFogAmt(fclr);
    bool akhir = endF > 0.01;
    bool udw = actorDeteksiUdw(fctl, fclr, akhir);
    highp float endK = (fctl.x < 0.01) ? (0.55) : 1.0;
    bool nether = (fclr.r > fclr.b && fclr.r < 0.5 && fclr.b < 0.2);

#if (1)
    highp float lumAo = dot(vLight.xyz, vec3_splat(0.3333));
    c *= mix(mix((0.55), (0.8), smoothstep(0.3, 0.7, lumAo)), (0.8), endF);
#endif

    highp vec3 cr = cross(dFdx(vWorld), dFdy(vWorld));
    highp vec3 N = cr / max(length(cr), 0.000001);
    highp float fogL = dot(fclr.rgb, vec3(0.2125, 0.7154, 0.0721));
    highp float wk = smoothstep(0.08, 0.4, fogL);
    highp float uvy = smoothstep(0.25, 0.55, dot(vLight.xyz, vec3_splat(0.3333)));
    highp float malamd = 1.0 - wk * uvy;
    highp vec2 rf = vec2(0.5 + 20.0 / fctl.z, 1.0);
    highp vec2 rt = clamp((fctl.xy - rf) / (vec2(0.23, 0.7) - rf), 0.0, 1.0);
    highp float rk = rt.x * rt.y;
    highp float hujand = rk * rk * (3.0 - 2.0 * rk);
    highp float dir = max(N.x, -N.z);
    c *= mix(vec3_splat(0.75), vec3_splat(0.65), dir * uvy * (1.0 - hujand) * (1.0 - malamd));

    if (!akhir) {
        c *= vec3_splat(1.7);
        c = actorSaturation(c, 1.2);
        if (!udw) {
            c *= ACES(c);
        }
        c = Tm(c);
    }

    if (akhir) {
        highp vec3 ec = c * (4.0) * endK;
        ec = actorSaturation(ec, (0.7));
        highp vec3 eo = max(ec - vec3_splat((0.7)), vec3_splat(0.0));
        highp float ek = 1.0 - (0.7);
        ec = min(ec, vec3_splat((0.7))) + ek * (vec3_splat(1.0) - exp(-eo / ek));
        highp float drl = max(-N.x, -N.z);
        ec *= mix(vec3_splat(0.85), vec3_splat(0.65), drl);
        c = mix(c, ec, endF);
    }

    if (udw) {
        c *= (vec3(0.3, 1.1, 0.85));
#if (0)
        c *= ACES(c);
#endif
    }

#if (1)
    {

        highp vec3 nbC = fclr.rgb;
        highp float nbD0 = nbJarak(nbC, (vec3(0.200, 0.031, 0.031)));
        highp float nbD1 = nbJarak(nbC, (vec3(0.200, 0.012, 0.012)));
        highp float nbD2 = nbJarak(nbC, (vec3(0.100, 0.016, 0.096)));
        highp float nbD3 = nbJarak(nbC, (vec3(0.106, 0.278, 0.271)));
        highp float nbD4 = nbJarak(nbC, (vec3(0.408, 0.373, 0.439)));
        highp float nbDmin = min(min(min(nbD0, nbD1), min(nbD2, nbD3)), nbD4);
        highp float nbW0 = 1.0 / (nbD0 + (0.0005));
        highp float nbW1 = 1.0 / (nbD1 + (0.0005));
        highp float nbW2 = 1.0 / (nbD2 + (0.0005));
        highp float nbW3 = 1.0 / (nbD3 + (0.0005));
        highp float nbW4 = 1.0 / (nbD4 + (0.0005));
        highp float nbSum = nbW0 + nbW1 + nbW2 + nbW3 + nbW4;
        highp float nbConf = 1.0 - smoothstep((0.06), (0.15), sqrt(nbDmin));
        highp float nbWarpedOK = 1.0 - smoothstep(0.25, 0.45, fclr.g / max(min(fclr.r, fclr.b), 0.001));
        nbW0 = nbW0 / nbSum * nbConf;
        nbW1 = nbW1 / nbSum * nbConf;
        nbW2 = nbW2 / nbSum * nbConf;
        nbW3 = nbW3 / nbSum * nbConf;
        nbW4 = nbW4 / nbSum * nbConf;
        highp float nbGerbang = step(fctl.x, 0.00999);
#if (0)
        highp float nbLimG = mix((0.4), (0.6), nbGerbang);
#else
        highp float nbLimG = (0.4);
#endif
        highp float nbLamaSoft = (1.0 - smoothstep(nbLimG * 0.85, nbLimG * 1.15, fclr.g / max(fclr.r, 0.0001)))
            * smoothstep(0.0, 0.02, fclr.r - fclr.b)
            * (1.0 - smoothstep(0.46, 0.5, fclr.r))
            * (1.0 - smoothstep(0.17, 0.2, fclr.b));
        highp float nbNW = max(nbLamaSoft, smoothstep(0.3, 0.9, (nbW3 + nbW4 * float((0)) + nbW2 * nbWarpedOK * float((1))) * nbGerbang));
        if (nbNW > 0.001) {
            highp vec4 nbG = vec4(nbW0 + (1.0 - nbConf), nbW1, nbW2, nbW3);
            highp float nbGB = nbW4;
            highp vec3 nTint = nbMix3((vec3(1.35, 0.55, 0.45)), (vec3(1.28, 0.58, 0.52)), (vec3(0.78, 1.00, 1.08)), (vec3(0.72, 0.96, 1.08)), (vec3(0.98, 0.95, 1.02)), nbG, nbGB);
            highp float nSat = nbMix1((0.35), (0.55), (0.72), (0.66), (0.50), nbG, nbGB);
            highp float nGelap = nbMix1((0.35), (0.35), (0.40), (0.22), (0.30), nbG, nbGB);
            highp float nTerang = nbMix1((1.08), (1.08), (0.84), (0.88), (0.88), nbG, nbGB);
            highp vec3 nFogWarna = nbMix3((vec3(0.65, 0.08, 0.05)), (vec3(0.75, 0.05, 0.06)), (vec3(0.06, 0.07, 0.13)), (vec3(0.05, 0.17, 0.21)), (vec3(0.20, 0.19, 0.23)), nbG, nbGB);
            highp float nFogD = nbMix1((1.0), (0.85), (0.70), (0.90), (1.00), nbG, nbGB);
            highp float nFarK = nbMix1((0.0), (0.0), (1.0), (1.0), (1.0), nbG, nbGB);
            highp vec3 nBefore = c;
            highp float nL = dot(c, vec3(0.299, 0.587, 0.114));
            highp vec3 nCol = mix(vec3_splat(nL) * nTint, c * nTint, nSat);
            highp float nLight = smoothstep((0.15), (0.75), dot(vLight.xyz, vec3_splat(0.3333)));
            nCol *= mix(nGelap, 1.0, nLight);
            nCol = Tm(nCol) * (1.05) * nTerang;
            highp float nLen = length(-ks);
            highp float nDist = nLen / max(fctl.z, 1.0);
            highp vec3 nFogCol = mix(nFogWarna, fclr.rgb, smoothstep((0.7), 1.0, nDist) * nFarK);
            highp float nFog = (1.0 - exp(-nLen * (0.045) * nFogD)) * (0.95);
            c = mix(nBefore, mix(nCol, nFogCol, clamp(nFog, 0.0, 1.0)), nbNW);
        }
#if (0)
        c = vec3(nbGerbang, nbNW, 0.0);
#endif
    }
#else
    if (nether) {
        c *= vec3(1.5, 0.9, 0.0);
        c += vec3_splat(0.2);
        c = Tm(c) * 0.9;
        c = mix(c, fclr.rgb * vec3(1.5, 1.0, 0.0), clamp(length(-ks) / fctl.z * 1.5, 0.1, 0.2));
    }
#endif
    return c;
}

//fog underwater, rumus sama dengan RenderChunk (udwFog + udwFogCol)
highp vec3 actorUdwFog(highp vec3 c, highp vec4 vFog, highp vec4 vClip, highp vec4 vLight, highp vec3 vWorld) {
    highp float fogL = dot(vFog.rgb, vec3(0.2125, 0.7154, 0.0721));
    highp float wk = smoothstep(0.08, 0.4, fogL);
    highp float uvy = smoothstep(0.25, 0.55, dot(vLight.xyz, vec3_splat(0.3333)));
    highp float udwDay = smoothstep(0.1, 0.7, wk * uvy);
    highp vec3 v = normalize(vWorld);
    highp float hg = 0.64 / (12.566 * pow(max(1.36 - 1.2 * v.y, 0.01), 1.5));
    highp vec3 fogCol = (vec3(0.02, 0.42, 0.38)) * (0.05 + udwDay * 0.2) * (2.0);
    fogCol *= 1.0 + (6.0) * hg * udwDay;
    highp float d = length(-vClip.xyz);
    return mix(c, fogCol, (1.0) * (1.0 - exp(-d * (0.09))));
}

//haze
highp vec3 actorHaze(highp vec3 c, highp vec4 vFog, highp vec4 vClip) {
    highp vec4 fctl = FogControl;
    if (fctl.z < 1.0) {
        return c;
    }
    highp vec3 ks = vClip.xyz;
    highp vec2 rf = vec2(0.5 + 20.0 / fctl.z, 1.0);
    highp vec2 rt = clamp((fctl.xy - rf) / (vec2(0.23, 0.7) - rf), 0.0, 1.0);
    highp float rk = rt.x * rt.y;
    highp float hujand = rk * rk * (3.0 - 2.0 * rk);
    highp vec3 h = mix(c, vFog.xyz * sqrt(vec3_splat(1.1)), (0.6) * clamp(length(-ks) / 100.0, 0.0, 1.0));
    return mix(mix(c, h, 1.0 - hujand), c, endFogAmt(vFog));
}

//light
highp vec4 actorLight(highp vec4 vLight, highp vec4 vFog) {
    highp vec4 l = vLight;
    if (FogControl.z >= 1.0) {
        highp float ll = dot(l.xyz, vec3(0.2125, 0.7154, 0.0721));
        l.xyz = mix(l.xyz, mix(vec3_splat(ll), l.xyz, (0.35)), endFogAmt(vFog));
    }
    return l;
}

void main() {
#if defined(DEPTH_ONLY) || defined(DEPTH_ONLY_OPAQUE) || defined(DEPTH_ONLY_ALPHA_TEST)
    gl_FragColor = vec4_splat(0.0);
    return;
#else

    vec4 albedo = getActorAlbedoNoColorChange(v_texcoord0, s_MatTexture, s_MatTexture1, MatColor);

    bool ditherDiscard = false;
    if (DitheringEnabledToggle.x != 0.0) {
        vec3 camPos = mul(u_invView, vec4(0.0, 0.0, 0.0, 1.0)).xyz;
        ditherDiscard = evaluateDitherDiscard(v_clipPosition, v_worldPos, camPos, u_view, DitherParams, DitherParams2[0]);
    }

#if defined(ALPHA_TEST)
    float alpha = mix(albedo.a, albedo.a * OverlayColor.a, TintedAlphaTestEnabled.x);
    if (ditherDiscard || shouldDiscard(albedo.rgb, alpha, ActorFPEpsilon.x)) {
        discard;
    }
#endif

#if defined(OPAQUE) || defined(ALPHA_TEST)
    if (ShadowPass.x > 0.5) {
        gl_FragColor = vec4(1.0, 1.0, 1.0, 0.0);
        return;
    }
#endif

#if defined(CHANGE_COLOR_MULTI)
    albedo = applyMultiColorChange(albedo, ChangeColor.rgb, MultiplicativeTintColor.rgb);
#elif defined(CHANGE_COLOR)
    albedo = applyColorChange(albedo, ChangeColor, albedo.a);
    albedo.a *= ChangeColor.a;
#endif

#if defined(ALPHA_TEST)
    albedo.a = max(UseAlphaRewrite.x, albedo.a);
#endif

    albedo = applyActorDiffuse(albedo, v_color0.rgb, actorLight(v_light, v_fog), ColorBased.x, OverlayColor);

#if defined(TRANSPARENT)
    albedo = applyHudOpacity(albedo, HudOpacity.x);
    if (ditherDiscard) {
        albedo.a = 0.0;
    }
#endif

    albedo.rgb = actorGrade(albedo.rgb, v_fog, v_clipPosition, v_light, v_worldPos);

#if SM_AKTIF && (defined(OPAQUE) || defined(ALPHA_TEST))
    if (v_shadow.w > 0.0) {
        vec3 smLt = smLit(v_shadow, normalize(v_normal), normalize(v_sun), gl_FragCoord.xy);
        albedo.rgb = mix(albedo.rgb, SM_GELAP, SM_KUAT * smGelap(smLt));
    }
#endif
    bool actorUdw = (FogControl.z >= 1.0) && actorDeteksiUdw(FogControl, v_fog, endFogAmt(v_fog) > 0.01);
    if (actorUdw) {
        albedo.rgb = actorUdwFog(albedo.rgb, v_fog, v_clipPosition, v_light, v_worldPos);
    } else {
        albedo.rgb = applyFog(albedo.rgb, v_fog.rgb, v_fog.a);
        albedo.rgb = actorHaze(albedo.rgb, v_fog, v_clipPosition);
    }
    gl_FragColor = albedo;
#endif
}
