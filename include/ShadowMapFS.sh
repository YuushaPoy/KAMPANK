#ifndef SHADOWMAP_FS_SH
#define SHADOWMAP_FS_SH

#include <ShadowMap.sh>

SAMPLER2D_AUTOREG(s_ShadowMap);
SAMPLER2D_AUTOREG(s_ShadowColor);
SAMPLER2D_AUTOREG(s_ShadowAll);

vec3 smTap(vec2 uv, float z) {
    if (texture2DLod(s_ShadowAll, uv, 0.0).x >= z) {
        return vec3_splat(1.0);
    }
    if (texture2DLod(s_ShadowMap, uv, 0.0).x < z) {
        return vec3_splat(0.0);
    }
    vec3 c = texture2DLod(s_ShadowColor, uv, 0.0).xyz;
    return mix(vec3_splat(1.0), c / max(max(c.x, c.y), max(c.z, 0.001)), 0.85) * 0.7;
}

//terang bayangan: 1 = kena cahaya, 0 = gelap penuh
vec3 smLit(vec4 sh, vec3 n, vec3 l, vec2 fc) {
    if (sh.w <= 0.0) {
        return vec3_splat(1.0);
    }
    highp float ndl = dot(n, l);
    highp float k = clamp(ndl / 0.15, 0.0, 1.0);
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
    highp float z = sh.z - (0.12 + (((tx / ShadowRes.x) * clamp(sc, 1.0, 6.0)) * clamp(sqrt(max(1.0 - ndl * ndl, 0.0)) / max(ndl, 0.1), 0.0, 6.0)) * 0.6) / (2.0 * ShadowCull.y);
    highp float ang = 6.283185 * fract(52.98292 * fract(dot(fc, vec2(0.06711056, 0.00583715))));
    highp vec2 r0 = vec2(cos(ang), sin(ang));
    highp float rad = clamp((0.12 * ShadowRes.x) / (tx * sc), 1.2, 6.0) / ShadowRes.x;
    vec3 s0 = smTap(uv + r0 * (0.3535534 * rad), z);
    highp vec2 r1 = vec2(r0.x * 0.08742573 + r0.y * 0.9961711, r0.x * -0.9961711 + r0.y * 0.08742573);
    vec3 s = s0 + smTap(uv + r1 * (0.7905694 * rad), z);
    vec3 lit;
    float avg = (s.x + s.y + s.z) / 3.0;
#if SM_TAP < 4
    lit = s / 2.0;
#else
    if (avg > 0.001 && avg < 1.999) {
        highp vec2 r2 = vec2(r0.x * -0.7373689 - r0.y * 0.6754903, r0.x * 0.6754903 + r0.y * -0.7373689);
        s += smTap(uv + r2 * (0.6123725 * rad), z);
        highp vec2 r3 = vec2(r2.x * 0.08742573 + r2.y * 0.9961711, r2.x * -0.9961711 + r2.y * 0.08742573);
        s += smTap(uv + r3 * (0.9354144 * rad), z);
        lit = s / 4.0;
    } else {
        lit = s / 2.0;
    }
#endif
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
