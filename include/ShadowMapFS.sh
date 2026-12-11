#ifndef SHADOWMAP_FS_SH
#define SHADOWMAP_FS_SH

#include <ShadowMap.sh>

SAMPLER2D_AUTOREG(s_ShadowMap);
SAMPLER2D_AUTOREG(s_ShadowColor);
SAMPLER2D_AUTOREG(s_ShadowAll);

vec3 smTint(vec2 uv, float z) {
    if (texture2DLod(s_ShadowAll, uv, 0.0).x >= z) {
        return vec3_splat(1.0);
    }
    vec3 c = texture2DLod(s_ShadowColor, uv, 0.0).xyz;
    return mix(vec3_splat(1.0), c / max(max(c.x, c.y), max(c.z, 0.001)), 0.85) * 0.7;
}

//pcf bilinear: tepi halus tanpa noise
float smBilinear(vec2 uv, float z) {
    vec2 p = uv * ShadowRes.x - 0.5;
    vec2 f = fract(p);
    vec2 b = (floor(p) + 0.5) / ShadowRes.x;
    float d = SM_BLUR / ShadowRes.x;
    float a00 = step(texture2DLod(s_ShadowMap, b, 0.0).x, z - 0.00001);
    float a11 = step(texture2DLod(s_ShadowMap, b + vec2(d, d), 0.0).x, z - 0.00001);
    if (a00 == a11) {
        return a00;
    }
    float a10 = step(texture2DLod(s_ShadowMap, b + vec2(d, 0.0), 0.0).x, z - 0.00001);
    float a01 = step(texture2DLod(s_ShadowMap, b + vec2(0.0, d), 0.0).x, z - 0.00001);
    return mix(mix(a00, a10, f.x), mix(a01, a11, f.x), f.y);
}

//terang bayangan: 1 = kena cahaya, 0 = gelap penuh
vec3 smLit(vec4 sh, vec3 n, vec3 l, vec2 fc) {
    if (sh.w <= 0.0) {
        return vec3_splat(1.0);
    }
    highp float ndl = dot(n, l);
    highp float k = clamp(ndl / 0.25, 0.0, 1.0);
    k = mix(1.0, k * k * (3.0 - 2.0 * k), sh.w);
    if (k <= 0.0) {
        return vec3_splat(0.0);
    }
    highp vec2 t = sh.xy * 2.0 - 1.0;
    if (abs(t.x) >= 1.0 || abs(t.y) >= 1.0) {
        return vec3_splat(k);
    }
    highp float len = length(t) + 0.1;
    highp vec2 uv = (t * (1.1 / len)) * 0.5 + 0.5;
    highp float sc = (len * len) / 0.11;
    highp float tx = 2.0 * ShadowCull.x;
    highp float z = sh.z - (0.25 + (((tx / ShadowRes.x) * clamp(sc, 1.0, 6.0)) * clamp(sqrt(max(1.0 - ndl * ndl, 0.0)) / max(ndl, 0.1), 0.0, 6.0)) * 0.6) / (2.0 * ShadowCull.y);
    highp float occ;
#if SM_TAP == 0
    occ = step(texture2DLod(s_ShadowMap, uv, 0.0).x, z - 0.00001);
#elif SM_TAP < 2
    occ = smBilinear(uv, z);
#else
    highp vec2 o = vec2(0.7, 0.4) / ShadowRes.x;
    occ = (smBilinear(uv + o, z) + smBilinear(uv - o, z)) * 0.5;
#endif
    vec3 lit = vec3_splat(1.0 - occ);
    if (occ < 1.0) {
        lit *= smTint(uv, z);
    }
    vec2 a = abs(t);
    float e = clamp((max(a.x, a.y) - 0.85) / 0.15, 0.0, 1.0);
    e = e * e * (3.0 - 2.0 * e);
    return min(mix(vec3_splat(1.0), lit, (1.0 - e) * sh.w), vec3_splat(k));
}

//kekuatan bayangan 0..1 dari hasil smLit
float smGelap(vec3 lit) {
    return 1.0 - (lit.x + lit.y + lit.z) / 3.0;
}

#endif
