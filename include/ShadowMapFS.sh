#ifndef SHADOWMAP_FS_SH
#define SHADOWMAP_FS_SH

#include <ShadowMap.sh>

SAMPLER2D_HIGHP_AUTOREG(s_ShadowMap, 0);
SAMPLER2D_HIGHP_AUTOREG(s_ShadowColor, 0);
SAMPLER2D_HIGHP_AUTOREG(s_ShadowAll, 0);

//satu texel peta: 1 = terang, 0 = tertutup, selain itu warna tembus (kaca/air)
vec3 smTexel(vec2 uv, float zr, float kz, float zb) {
#if SM_CAST_TRANS
    float gA = texture2DLod(s_ShadowAll, uv, 0.0).x;
    if ((zr - gA) * kz <= zb) {
        return vec3_splat(1.0);
    }
#endif
    float gO = texture2DLod(s_ShadowMap, uv, 0.0).x;
    float oO = step(zb, (zr - gO) * kz);
#if SM_CAST_TRANS
    float gl = clamp((gO - gA) * kz * 50.0, 0.0, 1.0);
    vec3 tint = vec3_splat(1.0);
    if (gl > 0.0) {
        vec3 c = texture2DLod(s_ShadowColor, uv, 0.0).xyz;
        tint = mix(vec3_splat(1.0), c / max(max(c.x, c.y), max(c.z, 0.001)), 0.85) * 0.7;
    }
    return (1.0 - oO) * mix(vec3_splat(1.0), tint, gl);
#else
    return vec3_splat(1.0 - oO);
#endif
}

//ambil satu cascade: p0 = posisi peta, ci = cascade, g = kemiringan permukaan
vec3 smSample(float zr, vec2 p0, float ci, float g) {
    float sc = smSkala(ci);
    float s = ShadowRes.x;
    float rad = ShadowCull.x * 0.5 / sc;
    float tx = 2.0 * rad / s;
    float kz = 2.0 * (ShadowCull.y * 0.75);
    float zb = 0.012 + tx * g * 0.5;
    vec2 p = p0 * sc + smFase(ci);
    vec2 c = clamp(floor((p * 0.5 + 0.5) * s), vec2_splat(0.0), vec2_splat(s - 1.0));
    vec2 uv = (vec2(c.x + ci * s, c.y) + 0.5) / vec2(3.0 * s, s);
    return smTexel(uv, zr, kz, zb);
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
    if (sh.z <= 0.0 || sh.z >= 1.0) {
        return vec3_splat(k);
    }
    highp vec2 p0 = (sh.xy * 2.0 - 1.0) * 1.5;
    highp float m = max(abs(p0.x), abs(p0.y));
    if (m >= 0.98) {
        return vec3_splat(k);
    }
    highp float g = clamp(sqrt(max(1.0 - ndl * ndl, 0.0)) / max(ndl, 0.1), 0.0, 2.5);
    float ci = 2.0;
    if (m * 4.0 < 0.96) {
        ci = 0.0;
    } else if (m * 2.0 < 0.96) {
        ci = 1.0;
    }
    vec3 vis = smSample(sh.z, p0, ci, g);
    if (ci < 1.5) {
        float sc = smSkala(ci);
        float bl = smoothstep(0.78, 0.96, m * sc);
        if (bl > 0.0) {
            vis = mix(vis, smSample(sh.z, p0, ci + 1.0, g), bl);
        }
    }
    float edge = 1.0 - smoothstep(0.80, 0.98, m);
    return min(mix(vec3_splat(1.0), vis, sh.w * edge), vec3_splat(k));
}

//kekuatan bayangan 0..1 dari hasil smLit
float smGelap(vec3 lit) {
    return 1.0 - (lit.x + lit.y + lit.z) / 3.0;
}

#endif
