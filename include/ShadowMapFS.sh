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

float smTap(vec2 uv, float z, vec2 lo, vec2 hi) {
    return step(texture2DLod(s_ShadowMap, clamp(uv, lo, hi), 0.0).x + 0.00001, z);
}

//pcf tent 4x4 di dalam tile cascade, interior diloncati
float smOcc(vec2 uv, float z, vec2 lo, vec2 hi) {
#if SM_TAP < 2
    return smTap(uv, z, lo, hi);
#else
    vec2 sz = vec2(3.0 * ShadowRes.x, ShadowRes.x);
    vec2 p = uv * sz - 0.5;
    vec2 f = fract(p);
    vec2 b = (floor(p) + 0.5) / sz;
    vec2 d = 1.0 / sz;
    float c0 = smTap(b + vec2(-d.x, -d.y), z, lo, hi);
    float c1 = smTap(b + vec2(2.0 * d.x, -d.y), z, lo, hi);
    float c2 = smTap(b + vec2(-d.x, 2.0 * d.y), z, lo, hi);
    float c3 = smTap(b + vec2(2.0 * d.x, 2.0 * d.y), z, lo, hi);
    float c4 = smTap(b, z, lo, hi);
    float c5 = smTap(b + d, z, lo, hi);
    if (c0 == c1 && c1 == c2 && c2 == c3 && c3 == c4 && c4 == c5) {
        return c0;
    }
    vec4 wx = max(vec4_splat(0.0), 1.5 - abs(vec4(-1.0, 0.0, 1.0, 2.0) - f.x));
    vec4 wy = max(vec4_splat(0.0), 1.5 - abs(vec4(-1.0, 0.0, 1.0, 2.0) - f.y));
    wx /= (wx.x + wx.y + wx.z + wx.w);
    wy /= (wy.x + wy.y + wy.z + wy.w);
    float sum = 0.0;
    for (int j = 0; j < 4; j++) {
        float wyj = (j == 0) ? wy.x : ((j == 1) ? wy.y : ((j == 2) ? wy.z : wy.w));
        float oy = float(j) - 1.0;
        float row = 0.0;
        for (int i = 0; i < 4; i++) {
            float wxi = (i == 0) ? wx.x : ((i == 1) ? wx.y : ((i == 2) ? wx.z : wx.w));
            row += wxi * smTap(b + vec2(float(i) - 1.0, oy) * d, z, lo, hi);
        }
        sum += wyj * row;
    }
    return sum;
#endif
}

//terang satu cascade: p = posisi di tile (-1..1), tile 0..2, dl = arah geser normal di ruang cahaya
float smCascade(vec2 p, float tile, float z, float rad, vec3 dl, float slope) {
    float tx = 2.0 * rad / ShadowRes.x;
    float off = tx * SM_NGESER;
    p += dl.xy * (off / rad);
    float zc = z + dl.z * off / (2.0 * ShadowCull.y) - (SM_BIAS + tx * slope * SM_MIRING) / (2.0 * ShadowCull.y);
    float hu = 0.5 / (3.0 * ShadowRes.x);
    float hv = 0.5 / ShadowRes.x;
    vec2 uv = vec2((p.x * 0.5 + 0.5 + tile) * (1.0 / 3.0), p.y * 0.5 + 0.5);
    vec2 lo = vec2(tile * (1.0 / 3.0) + hu, hv);
    vec2 hi = vec2((tile + 1.0) * (1.0 / 3.0) - hu, 1.0 - hv);
    return 1.0 - smOcc(uv, zc, lo, hi);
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
    highp vec2 p2 = sh.xy * 2.0 - 1.0;
    if (abs(p2.x) >= 1.0 || abs(p2.y) >= 1.0) {
        return vec3_splat(k);
    }
    float cr = cos(SM_PUTAR);
    float sr = sin(SM_PUTAR);
    vec3 nr = vec3(cr * n.x - sr * n.z, n.y, sr * n.x + cr * n.z);
    vec3 lr = vec3(cr * l.x - sr * l.z, l.y, sr * l.x + cr * l.z);
    vec3 dl = vec3(nr.z, dot(nr, vec3(lr.y, -lr.x, 0.0)), -dot(nr, lr));
    highp vec2 p1 = p2 * (ShadowCull.x / SM_RAD1);
    highp vec2 p0 = p2 * (ShadowCull.x / SM_RAD0);
    highp float slope = clamp(sqrt(max(1.0 - ndl * ndl, 0.0)) / max(ndl, 0.1), 0.0, 5.0);
    highp float d0 = max(abs(p0.x), abs(p0.y));
    highp float d1 = max(abs(p1.x), abs(p1.y));
    highp float lit;
    highp vec2 uvT;
    highp float radT;
    if (d0 < 1.0) {
        lit = smCascade(p0, 0.0, sh.z, SM_RAD0, dl, slope);
        if (d0 > 0.85) {
            lit = mix(lit, smCascade(p1, 1.0, sh.z, SM_RAD1, dl, slope), smoothstep(0.85, 1.0, d0));
        }
        uvT = vec2((p0.x * 0.5 + 0.5) * (1.0 / 3.0), p0.y * 0.5 + 0.5);
        radT = SM_RAD0;
    } else if (d1 < 1.0) {
        lit = smCascade(p1, 1.0, sh.z, SM_RAD1, dl, slope);
        if (d1 > 0.85) {
            lit = mix(lit, smCascade(p2, 2.0, sh.z, ShadowCull.x, dl, slope), smoothstep(0.85, 1.0, d1));
        }
        uvT = vec2((p1.x * 0.5 + 0.5 + 1.0) * (1.0 / 3.0), p1.y * 0.5 + 0.5);
        radT = SM_RAD1;
    } else {
        lit = smCascade(p2, 2.0, sh.z, ShadowCull.x, dl, slope);
        uvT = vec2((p2.x * 0.5 + 0.5 + 2.0) * (1.0 / 3.0), p2.y * 0.5 + 0.5);
        radT = ShadowCull.x;
    }
    vec3 res = vec3_splat(lit);
#if SM_CAST_TRANS
    if (lit > 0.0) {
        res *= smTint(uvT, sh.z - (SM_BIAS + 2.0 * radT / ShadowRes.x * slope * SM_MIRING) / (2.0 * ShadowCull.y));
    }
#endif
    vec2 a = abs(p2);
    float e = clamp((max(a.x, a.y) - 0.85) / 0.15, 0.0, 1.0);
    e = e * e * (3.0 - 2.0 * e);
    return min(mix(vec3_splat(1.0), res, (1.0 - e) * sh.w), vec3_splat(k));
}

//kekuatan bayangan 0..1 dari hasil smLit
float smGelap(vec3 lit) {
    return 1.0 - (lit.x + lit.y + lit.z) / 3.0;
}

#endif
