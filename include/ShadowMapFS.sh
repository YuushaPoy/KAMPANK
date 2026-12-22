#ifndef SHADOWMAP_FS_SH
#define SHADOWMAP_FS_SH

#include <ShadowMap.sh>

SAMPLER2D_HIGHP_AUTOREG(s_ShadowMap, 0);
SAMPLER2D_HIGHP_AUTOREG(s_ShadowColor, 0);
SAMPLER2D_HIGHP_AUTOREG(s_ShadowAll, 0);

//satu texel peta: 1 = ada penutup, kedalaman penerima mengikuti kemiringan bidang
float smTap(vec2 tt, vec2 t0, vec2 gr, float tile, float s, float zr, float kz, float zb) {
    vec2 uv = (vec2(clamp(tt.x, 0.0, s - 1.0) + tile * s, clamp(tt.y, 0.0, s - 1.0)) + 0.5) / vec2(3.0 * s, s);
    return step(zb, (zr - texture2DLod(s_ShadowMap, uv, 0.0).x) * kz + dot(gr, tt - t0));
}

//warna tembus (kaca/air) di texel pusat, 1 = tidak ada
vec3 smTint(vec2 uv, float zr, float kz, float zb) {
#if SM_CAST_TRANS
    float gA = texture2DLod(s_ShadowAll, uv, 0.0).x;
    if ((zr - gA) * kz <= zb) {
        return vec3_splat(1.0);
    }
    float gO = texture2DLod(s_ShadowMap, uv, 0.0).x;
    float gl = clamp((gO - gA) * kz * 50.0, 0.0, 1.0);
    vec3 tint = vec3_splat(1.0);
    if (gl > 0.0) {
        vec3 c = texture2DLod(s_ShadowColor, uv, 0.0).xyz;
        tint = mix(vec3_splat(1.0), c / max(max(c.x, c.y), max(c.z, 0.001)), 0.85) * 0.7;
    }
    return mix(vec3_splat(1.0), tint, gl);
#else
    return vec3_splat(1.0);
#endif
}

//penutup tersaring: pcf tent 4x4, interior diloncati
float smOcc(vec2 p, vec2 gr, float tile, float s, float zr, float kz, float zb) {
    vec2 t = (p * 0.5 + 0.5) * s - 0.5;
#if SM_PCF
    vec2 f = fract(t);
    vec2 b = floor(t);
    float c4 = smTap(b, t, gr, tile, s, zr, kz, zb);
    float c0 = smTap(b + vec2(-1.0, -1.0), t, gr, tile, s, zr, kz, zb);
    float c1 = smTap(b + vec2(2.0, -1.0), t, gr, tile, s, zr, kz, zb);
    float c2 = smTap(b + vec2(-1.0, 2.0), t, gr, tile, s, zr, kz, zb);
    float c3 = smTap(b + vec2(2.0, 2.0), t, gr, tile, s, zr, kz, zb);
    float c5 = smTap(b + vec2(1.0, 1.0), t, gr, tile, s, zr, kz, zb);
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
        float row = 0.0;
        for (int i = 0; i < 4; i++) {
            float wxi = (i == 0) ? wx.x : ((i == 1) ? wx.y : ((i == 2) ? wx.z : wx.w));
            row += wxi * smTap(b + vec2(float(i) - 1.0, float(j) - 1.0), t, gr, tile, s, zr, kz, zb);
        }
        sum += wyj * row;
    }
    return sum;
#else
    return smTap(floor(t + 0.5), t, gr, tile, s, zr, kz, zb);
#endif
}

//ambil satu cascade: p00 = posisi peta, dn = geser normal, gw = kemiringan kedalaman bidang per satuan peta
vec3 smSample(float zr0, vec2 p00, vec3 dn, vec2 gw, float ci) {
    float sc = smSkala(ci);
    float s = ShadowRes.x;
    float rad = ShadowCull.x * 0.5 / sc;
    float tx = 2.0 * rad / s;
    float kz = 2.0 * (ShadowCull.y * 0.75);
    float zb = 0.012 + tx * SM_BIAS_PCF;
    float off = tx * SM_NGESER;
    float zr = zr0 + dn.z * 0.5 * off;
    vec2 p = (p00 + dn.xy * (1.5 * off)) * sc + smFase(ci);
    vec2 gr = gw * (2.0 / (1.5 * sc * s));
    float occ = smOcc(p, gr, ci, s, zr, kz, zb);
    vec3 res = vec3_splat(1.0 - occ);
#if SM_CAST_TRANS
    if (occ < 1.0) {
        vec2 c = clamp(floor((p * 0.5 + 0.5) * s), vec2_splat(0.0), vec2_splat(s - 1.0));
        res *= smTint((vec2(c.x + ci * s, c.y) + 0.5) / vec2(3.0 * s, s), zr, kz, zb);
    }
#endif
    return res;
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
    vec3 nr = smRot(n);
    vec3 lr = smRot(l);
    vec3 rt = smKanan(lr);
    vec3 dn = vec3(dot(nr, rt) / (ShadowCull.x * 0.75), nr.z / (ShadowCull.x * 0.75), -dot(nr, lr) / (ShadowCull.y * 0.75));
    float rho = length(rt);
    float nL = max(dot(nr, lr), 0.15);
    vec2 gw = vec2(dot(nr, rt) / rho, nr.z) * (ShadowCull.x * 0.75 / nL);
    gw.x /= rho;
    float ci = 2.0;
    if (m * 4.0 < 0.96) {
        ci = 0.0;
    } else if (m * 2.0 < 0.96) {
        ci = 1.0;
    }
    vec3 vis = smSample(sh.z, p0, dn, gw, ci);
    if (ci < 1.5) {
        float sc = smSkala(ci);
        float bl = smoothstep(0.78, 0.96, m * sc);
        if (bl > 0.0) {
            vis = mix(vis, smSample(sh.z, p0, dn, gw, ci + 1.0), bl);
        }
    }
    float edge = 1.0 - smoothstep(0.80, 0.98, m);
    return min(mix(vec3_splat(1.0), vis, sh.w * edge), vec3_splat(k));
}

//kekuatan bayangan 0..1 dari hasil smLit
float smGelap(vec3 lit) {
    return 1.0 - (lit.x + lit.y + lit.z) / 3.0;
}

//debug: 1 = warna cascade (merah dekat, hijau tengah, biru jauh, kuning di luar peta), 2 = bayangan saja, 3 = faktor sisi menghadap matahari, 4 = r: kekuatan, g: kedalaman, b: jarak dari pusat peta
vec3 smDebugCol(vec4 sh, vec3 n, vec3 l, float gelap) {
    highp vec2 p0 = (sh.xy * 2.0 - 1.0) * 1.5;
    highp float m = max(abs(p0.x), abs(p0.y));
    float k = clamp(dot(n, l) / 0.15, 0.0, 1.0);
    vec3 col = vec3(0.2, 0.2, 1.0);
    if (m * 4.0 < 0.96) {
        col = vec3(1.0, 0.2, 0.2);
    } else if (m * 2.0 < 0.96) {
        col = vec3(0.2, 1.0, 0.2);
    }
    vec3 o = vec3_splat(1.0 - gelap);
#if SM_DEBUG == 1
    if (sh.w <= 0.0 || sh.z <= 0.0 || sh.z >= 1.0 || m >= 0.98) {
        o = vec3(1.0, 1.0, 0.0);
    } else {
        o = col * (1.0 - gelap * 0.85);
    }
#elif SM_DEBUG == 3
    o = vec3_splat(k);
#elif SM_DEBUG == 4
    o = vec3(sh.w, sh.z, m);
#endif
    return o;
}

#endif
