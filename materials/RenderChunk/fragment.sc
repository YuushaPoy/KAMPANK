$input v_clipPosition, v_worldPosition, v_color0, v_ditheringAndMaskTinting, v_fog, v_lightmapUV, v_texcoord0, v_worldPos, p, v_shadow, v_sun

#include <bgfx_shader.sh>
#include <MinecraftRenderer.Materials/DitherUtil.dragonh>
#include <ShadowMapFS.sh>

uniform vec4 FogColor;
uniform vec4 FogAndDistanceControl;

//fog bawah air

//normalmap metalic

//specular matahari dari tekstur SunMoon Minecraft (register 4)
//nether (gaya crimson: merah, fog tebal, cahaya hangat)

//coloring: warna dominan dan saturasi (0 = semua senada, 1 = warna asli texture)

//light: kegelapan area tanpa cahaya blok (1 = tidak digelapkan) dan warna cahaya dari sumber

//fog: warna dan pengali ketebalan (HARUS sama dengan NBG_FOG_* di Sky supaya cakrawala menyatu)

//fog hujan

float hashLangit(vec2 q) {
    return fract(sin(dot(q, vec2(127.1, 311.7))) * 43758.5453);
}

float udwFog(float d) {
    return (1.0) * (1.0 - exp(-d * (0.09)));
}

float lightFalloff(float x) {
    x = saturate((x - (0.2)) / (1.0 - (0.2)));
    return pow(x, (1.6));
}
uniform vec4 DitherParams;
uniform vec4 DitherParams2[3];
uniform vec4 ViewPositionAndTime;
uniform vec4 GameTimeOfDay;

#define SSR_DASAR 0.45
#define SSR_KUAT 1.4
#define SSR_OMBAK 0.3
#define WATER_SPEC_KASAR 0.2
#define AIR_TEMBUS 1
#define AIR_REFRAKSI 0.25
#define AIR_SERAP vec3(0.30, 0.09, 0.04)
#define AIR_KERUH 0.10
#define AIR_BUIH 0.0
#define AIR_CAUSTIC_GELAP 0.5
#define AIR_CAUSTIC_TERANG 0.3
#define AIR_CAUSTIC_DINDING 0.75
#define KACA_REFRAKSI 1
#define KACA_TEKSTUR 0.12
#define KACA_SUDUT 0.015
#define KACA_MAKS 0.02
#define PORTAL_NETHER 1
#define PORTAL_KUAT 0.018
#define PORTAL_TEMBUS 1.5
#define AIR_CAUSTIC_NEAR 14.0
#define AIR_CAUSTIC_FAR 36.0
#define AIR_CAUSTIC_DALAM_A 1.5
#define AIR_CAUSTIC_DALAM_B 6.0
#define SPEC_PBR_RELIEF 0
#define SPEC_DISTORSI 1.5
#if SPEC_PBR_RELIEF
#define SPEC_NORMAL Nm
#else
#define SPEC_NORMAL N
#endif

SAMPLER2D_AUTOREG(s_MatTexture);
SAMPLER2D_AUTOREG(s_LightMapTexture);
#if defined(TRANSPARENT) && !defined(SEASONS)
SAMPLER2D_AUTOREG(s_ScreenBuffer);
SAMPLER2D_HIGHP_AUTOREG(s_SceneDepthBuffer, 0);
#endif
#if defined(SEASONS)
SAMPLER2D_AUTOREG(s_SeasonsTexture);
#endif

#if defined(TRANSPARENT) && !defined(SEASONS)
vec3 ssrPantul(vec3 base, vec3 wp, vec3 nd, float kuat)
{
    float d = sqrt(dot(wp, wp));
    if (d < 0.0001 || d > 96.0) {
        return base;
    }
    float jarak = 1.0 - smoothstep(64.0, 96.0, d);
    vec3 rd = wp / d;
    vec3 dx = dFdx(wp);
    vec3 dy = dFdy(wp);
    vec3 cr = (dx.yzx * dy.zxy) - (dx.zxy * dy.yzx);
    float cl = sqrt(dot(cr, cr));
    vec3 fn = vec3(0.0, 1.0, 0.0);
    if (cl >= 1e-08) {
        vec3 nr = cr / cl;
        vec3 ab = abs(nr);
        if (ab.y >= ab.x && ab.y >= ab.z) {
            fn = vec3(0.0, (nr.y < 0.0) ? -1.0 : 1.0, 0.0);
        } else if (ab.x >= ab.z) {
            fn = vec3((nr.x < 0.0) ? -1.0 : 1.0, 0.0, 0.0);
        } else {
            fn = vec3(0.0, 0.0, (nr.z < 0.0) ? -1.0 : 1.0);
        }
    }
    float f1 = 1.0 - abs(dot(rd, fn));
    float f5 = (f1 * f1) * ((f1 * f1) * f1);
    if (f5 <= 0.02) {
        return base;
    }
    float miring = smoothstep(0.02, 0.25, f5);
    vec3 nn = fn;
    if (dot(nd, nd) > 0.5) {
        nn = nd;
    }
    vec4 c = mul(u_viewProj, vec4(wp + (rd - (2.0 * (dot(nn, rd) * nn))) * 24.0, 1.0));
    if (c.w <= 0.0) {
        return base;
    }
    vec2 uv = (c.xy / c.w) * 0.5 + 0.5;
#if (BGFX_SHADER_LANGUAGE_GLSL ? 0 : 1)
    uv.y = 1.0 - uv.y;
#endif
    vec2 m = max(-uv, uv - 1.0);
    float e = clamp(max(max(m.x, m.y), 0.0) / 0.3, 0.0, 1.0);
    float a = 1.0 - (e * (e * (3.0 - (2.0 * e))));
    vec2 suv = clamp(1.0 - abs(1.0 - abs(uv)), 0.002, 0.998);
    vec3 col = texture2DLod(s_ScreenBuffer, suv, 0.0).xyz;
    float langit = smoothstep(0.9995, 1.0, texture2DLod(s_SceneDepthBuffer, suv, 0.0).r);
    return mix(base, col, clamp(max(f5, SSR_DASAR) * SSR_KUAT * kuat, 0.0, 1.0) * a * (1.0 - langit) * miring * jarak);
}

//kedalaman air
highp float airDz(highp vec4 c)
{
    highp float z = c.z / c.w;
#if (BGFX_SHADER_LANGUAGE_GLSL ? 1 : 0)
    z = z * 0.5 + 0.5;
#endif
    return z;
}

highp vec2 airUv(highp vec4 c)
{
    highp vec2 u = (c.xy / c.w) * 0.5 + 0.5;
#if (BGFX_SHADER_LANGUAGE_GLSL ? 0 : 1)
    u.y = 1.0 - u.y;
#endif
    return u;
}

float causticRay(vec3 pp, vec3 nn);

vec2 airCaustic(vec3 wp, vec3 pl, vec3 dwx, vec3 dwy)
{
    float lenW = sqrt(dot(wp, wp));
    float jarak = 1.0 - smoothstep(AIR_CAUSTIC_NEAR, AIR_CAUSTIC_FAR, lenW);
    if (jarak < 0.001) {
        return vec2_splat(0.0);
    }
    highp vec4 c1 = mul(u_viewProj, vec4(wp, 1.0));
    highp vec4 cx = mul(u_viewProj, vec4(wp + dwx, 1.0));
    highp vec4 cy = mul(u_viewProj, vec4(wp + dwy, 1.0));
    highp vec4 c2 = mul(u_viewProj, vec4(wp * 2.0, 1.0));
    highp float w1 = max(c1.w, 0.0001);
    highp float d1 = airDz(c1);
    highp float b = (d1 - airDz(c2)) * 2.0 * w1;
    highp float a = d1 - b / w1;
    highp vec2 uv0 = clamp(airUv(c1), 0.002, 0.998);
    highp vec2 uvX = clamp(airUv(cx), 0.002, 0.998);
    highp vec2 uvY = clamp(airUv(cy), 0.002, 0.998);
    highp float d0 = texture2DLod(s_SceneDepthBuffer, uv0, 0.0).r;
    if (d0 > 0.9995) {
        return vec2_splat(0.0);
    }
    highp float dX = texture2DLod(s_SceneDepthBuffer, uvX, 0.0).r;
    highp float dY = texture2DLod(s_SceneDepthBuffer, uvY, 0.0).r;
    highp float w0 = b / min(d0 - a, -0.0000001);
    highp float wX = b / min(dX - a, -0.0000001);
    highp float wY = b / min(dY - a, -0.0000001);
    highp vec3 s0 = wp * (w0 / w1);
    highp vec3 sX = (wp + dwx) * (wX / max(cx.w, 0.0001));
    highp vec3 sY = (wp + dwy) * (wY / max(cy.w, 0.0001));
    highp vec3 nn = cross(sX - s0, sY - s0);
    float nl = sqrt(dot(nn, nn));
    vec3 n = (nl > 0.000001) ? nn / nl : vec3(0.0, 1.0, 0.0);
    if (n.y < 0.0) {
        n = -n;
    }
    float dv = max(w0 - w1, 0.0) / w1 * abs(wp.y);
    float dalam = 1.0 - smoothstep(AIR_CAUSTIC_DALAM_A, AIR_CAUSTIC_DALAM_B, dv);
    float k = dalam * jarak * mix(AIR_CAUSTIC_DINDING, 1.0, smoothstep(0.3, 0.8, n.y));
    if (k < 0.001 || dv < 0.02) {
        return vec2_splat(0.0);
    }
    return vec2(causticRay(pl + (s0 - wp), n), k);
}

vec3 kacaSelisih(vec3 wp, vec2 off)
{
    highp vec4 c1 = mul(u_viewProj, vec4(wp, 1.0));
    highp vec4 c2 = mul(u_viewProj, vec4(wp * 2.0, 1.0));
    highp float w1 = max(c1.w, 0.0001);
    highp float d1 = airDz(c1);
    highp float b = (d1 - airDz(c2)) * 2.0 * w1;
    highp float a = d1 - b / w1;
    highp vec2 uv0 = clamp(airUv(c1), 0.002, 0.998);
    highp vec2 uvO = clamp(uv0 + off, 0.002, 0.998);
    highp float dO = texture2DLod(s_SceneDepthBuffer, uvO, 0.0).r;
    highp float wO = b / min(dO - a, -0.0000001);
    if (wO < w1 || dO > 0.9995) {
        return vec3_splat(0.0);
    }
    return texture2DLod(s_ScreenBuffer, uvO, 0.0).rgb - texture2DLod(s_ScreenBuffer, uv0, 0.0).rgb;
}

vec4 airTembus(vec3 wp, vec2 gradOmbak, float refr)
{
    highp vec4 c1 = mul(u_viewProj, vec4(wp, 1.0));
    highp vec4 c2 = mul(u_viewProj, vec4(wp * 2.0, 1.0));
    highp float w1 = max(c1.w, 0.0001);
    highp float d1 = airDz(c1);
    highp float d2 = airDz(c2);
    highp float b = (d1 - d2) * 2.0 * w1;
    highp float a = d1 - b / w1;
    highp vec2 uv0 = clamp(airUv(c1), 0.002, 0.998);
    float lenW = sqrt(dot(wp, wp));
    highp vec2 uvF = clamp(uv0 + gradOmbak * (refr / (1.0 + lenW * 0.05)), 0.002, 0.998);
    highp float dF = texture2DLod(s_SceneDepthBuffer, uvF, 0.0).r;
    highp float den = min(dF - a, -0.0000001);
    highp float wF = b / den;
    if (wF < w1) {
        uvF = uv0;
        dF = texture2DLod(s_SceneDepthBuffer, uvF, 0.0).r;
        den = min(dF - a, -0.0000001);
        wF = b / den;
    }
    float t = clamp((wF - w1) * lenW / w1, 0.0, 64.0);
    if (dF > 0.9995) {
        t = 64.0;
    }
    return vec4(texture2DLod(s_ScreenBuffer, uvF, 0.0).rgb, t);
}
#endif

//metalic

//fajar senja

//glow

//glow di nether

//sun glow terrain

//bayangan awan

//refleksi awan di air

vec3 ACESFilm(vec3 x) {
    float a = 3.0;
    float b = 0.001;
    float c = 3.1;
    float d = 0.48;
    float e = 0.1;
    return ((x * (a * x + b)) / (x * (c * x + d) + e));
}

vec3 Tm(vec3 x) {
#if defined(ALPHA_TEST)
    float a = 3.0;
#else
    float a = 4.1;
#endif
    float b = 0.01;
    float c = 2.6;
    float d = 0.56;
    float e = 0.4;
    vec3 hasil = (x * (a * x + b)) / (x * (c * x + d) + e);
    return hasil;
}

//saturation
vec3 saturation(vec3 rgb, float adjustment) {
    vec3 W = vec3(0.2125, 0.7154, 0.0721);
    vec3 intensity = vec3_splat(dot(rgb, W));
    return mix(intensity, rgb, adjustment);
}

float endFogAmt(vec4 f) {
    float ungu = smoothstep(0.0, 0.012, min(f.r, f.b) - f.g);
    float gelap = 1.0 - smoothstep(0.05, 0.14, max(f.r, max(f.g, f.b)));
    float hasil = ungu * gelap;
#if (1)

    hasil *= smoothstep(0.25, 0.45, f.g / max(min(f.r, f.b), 0.001));
#endif
    return hasil;
}
bool endFog(vec4 f) {
    return endFogAmt(f) > 0.01;
}

#if (!defined(SEASONS) || defined(ALPHA_TEST))
//hash, fresnel, genangan
float hash12(vec2 q) {
    vec3 p3 = fract(vec3(q.xyx) * 0.13);
    p3 += dot(p3, p3.yzx + 3.333);
    return fract((p3.x + p3.y) * p3.z);
}

//dither Bayer 8x8
float bayer2(vec2 a) {
    a = floor(a);
    return fract(a.x * 0.5 + a.y * a.y * 0.75);
}

float bayer4(vec2 a) {
    return bayer2(0.5 * a) * 0.25 + bayer2(a);
}

float bayer8(vec2 a) {
    return bayer4(0.5 * a) * 0.25 + bayer2(a);
}

vec3 fresnel(vec3 f0, float NdotV) {
    return f0 + (1.0 - f0) * pow(saturate(1.0 - NdotV), 5.0);
}

float genangan(vec2 q) {
    vec2 g = q / 4.0;
    vec2 id = floor(g);
    vec2 f = fract(g) - 0.5;
    vec2 c = (vec2(hash12(id + 7.3), hash12(id + 13.1)) - 0.5) * 0.2;
    vec2 hs = 0.15 + 0.17 * vec2(hash12(id + 3.7), hash12(id + 9.9));
    vec2 d = abs(f - c) - (hs - 0.1);
    float sd = length(max(d, 0.0)) + min(max(d.x, d.y), 0.0) - 0.1;
    return step(0.7, hash12(id)) * (1.0 - smoothstep(-0.04, 0.04, sd));
}

//air
vec3 satuR(vec3 v, float val) {
    vec3 sat = vec3_splat(dot(v, vec3_splat(1.0 / 3.0)));
    return mix(sat, v, val);
}

float noiseTile(vec2 x, float per) {
    vec2 i = floor(x);
    vec2 f = fract(x);
    vec2 i0 = i - per * floor(i / per);
    vec2 i1 = i + vec2(1.0, 1.0);
    i1 = i1 - per * floor(i1 / per);
    float a = hash12(i0);
    float b = hash12(vec2(i1.x, i0.y));
    float c = hash12(vec2(i0.x, i1.y));
    float d = hash12(i1);
    vec2 u = f * f * (3.0 - 2.0 * f);
    return mix(a, b, u.x) + (c - a) * u.y * (1.0 - u.x) + (d - b) * u.x * u.y;
}

//ombak air

float ombakAir(vec2 pxz, float tm) {
    float g = tm * (1.0);
    float w1 = sin(dot(pxz, vec2(2.0, 1.0)) * (0.39269908) + g * 1.3);
    float w2 = sin(dot(pxz, vec2(-1.0, 3.0)) * (0.39269908) - g * 1.7);
    float w3 = sin(dot(pxz, vec2(4.0, -3.0)) * (0.39269908) + g * 2.3);
    float h = w1 * 0.5 + w2 * 0.3 + w3 * 0.2;
    return 0.5 + 0.5 * h;
}

//glow
float oreGlowCode(float a) {
    int c = int(a * 255.0 + 0.5);
    return (c == 252) ? 1.0 : ((c == 253) ? 0.4 : 0.0);
}

//bloom
vec3 glowBloom(vec3 g) {
    g *= (1.6);
    float l = dot(g, vec3(0.299, 0.587, 0.114));
    float w = smoothstep((0.4), 1.0, l) * (0.6);
    return mix(g, vec3_splat(l * 1.15), w);
}

vec3 sunGlowDir() {
    float a = 6.283185 * (floor(fract(GameTimeOfDay.x) * 720.0 + 0.001) / 720.0);
    vec3 l = vec3(-sin(a), cos(a), 0.0);
    float c = cos((0.7853982));
    float sn = sin((0.7853982));
    return vec3(c * l.x + sn * l.z, l.y, -sn * l.x + c * l.z);
}

float glowFactor(float lenK, float skyL, float wkS, float malamS) {
    float fade = 1.0 - smoothstep(0.6, 1.0, lenK / FogAndDistanceControl.z);
    float naungan = 1.0 - smoothstep((0.55), (0.90), skyL);
    float malamTerbuka = (1.0 - smoothstep(0.1, 0.4, wkS)) * (1.0);
    naungan = max(naungan, malamTerbuka);
    float terang = mix((0.35), 1.0, malamS) * naungan;
    float pulse = 1.0 + (0.08) * sin(ViewPositionAndTime.w * 1.5);
    return terang * fade * pulse;
}

float glowNether(float gf, float lenK, float fogEnd) {
    float fade = 1.0 - smoothstep((0.85), 1.0, lenK / max(fogEnd, 1.0));
    return max(gf, (0.9) * fade) * (1.5);
}

float nbJarak(vec3 c, vec3 r) {
    vec3 d = c - r;
    return dot(d, d);
}

vec3 nbMix3(vec3 a, vec3 b, vec3 c, vec3 d, vec3 e, vec4 w, float wb) {
    return a * w.x + b * w.y + c * w.z + d * w.w + e * wb;
}
float nbMix1(float a, float b, float c, float d, float e, vec4 w, float wb) {
    return a * w.x + b * w.y + c * w.z + d * w.w + e * wb;
}

float hashAwan(vec2 q) {
    return fract(sin(dot(q, vec2(127.1, 311.7))) * 43758.5453);
}

//bayangan awan
float awanBayang(vec2 awBase, vec2 fc) {
    float awDh = bayer8(fc);
    return step(0.88, hashAwan(floor(awBase * 1.33 + awDh * (0.02) + ViewPositionAndTime.w * (0.04))));
}

#if defined(ALPHA_TEST) || defined(OPAQUE) || defined(TRANSPARENT)
//refleksi awan di logam
float awanBerlapis(vec2 awBase, float awOff) {
    float awSc = 1.2572858875738833;
    float awMm = 0.6127097573297671;
    float awShd = 0.0;
    for (int awI = 0; awI < 12; awI++) {
        if (step(0.88, hashAwan(floor(awBase * awSc + awOff))) > 0.5) {
            awShd = awMm;
            break;
        }
        awSc *= 1.009;
        awMm *= 1.0416666666666667;
    }
    return awShd;
}

float awanLapis(vec2 awBase, float spd, vec2 fc) {
    float awDh = bayer8(fc);
    return awanBerlapis(awBase, awDh * 0.02 + ViewPositionAndTime.w * spd);
}

float awanRefMetal(vec3 awR, float spd, vec2 fc) {
    vec3 awN = normalize(awR);
    vec2 awBase = vec2((1.0) * awN.x, (1.0) * awN.z) / max(awN.y, 0.02) * (1.0);
    return awanLapis(awBase, spd, fc) * smoothstep(0.0, 0.12, awN.y);
}

float awanRef(vec3 awR, float spd, vec2 fc) {
    vec2 awBase = vec2((1.0) * awR.x, (1.0) * awR.z) / max(awR.y, 0.02);
    return awanLapis(awBase, spd, fc) * smoothstep(0.0, 0.12, awR.y);
}

//caustic (noise tile: lattice lipat seperti aslinya, konstanta dipilih supaya periodik tiap 16 blok = ukuran chunk)
vec3 vmatCaustic(vec3 v) {
    return vec3(-v.y + 2.0 * v.z, 3.0 * v.x - 2.0 * v.y + v.z, v.x + 2.0 * v.y + 2.0 * v.z);
}

float causticRay(vec3 pp, vec3 nn) {
    float tm = ViewPositionAndTime.w;
    vec3 an = abs(nn);
    vec2 uv = pp.xz;
    if (an.y < max(an.x, an.z)) {
        uv = (an.x > an.z) ? vec2(pp.z, pp.y) : vec2(pp.x, pp.y);
    }
    uv -= tm * 0.06;
    vec3 q = vec3(uv, tm * 0.3);
    q = vmatCaustic(q) * 0.5;
    float l5 = length(vec3_splat(0.5) - fract(q));
    q = vmatCaustic(q) * 0.375;
    float l4 = length(vec3_splat(0.5) - fract(q));
    q = vmatCaustic(q) * 0.3333333;
    float l3 = length(vec3_splat(0.5) - fract(q));
    float c = smoothstep(0.2, 1.0, pow(min(min(l5, l4), l3), 3.0) * 4.0);
    c *= mix(0.6, 1.0, saturate(dot(nn, -(vec3(0.324617, -0.927478, 0.185496)))));
    return c;
}

float godRayFog(vec3 pp, vec3 ww, vec2 fc) {
    float tm = ViewPositionAndTime.w;
    float jit = bayer8(fc) * (0.5);
    float acc = 0.0;
    for (int i = 0; i < 6; i++) {
        float t = (float(i) + jit) / 6.0;
        vec3 sp = pp - ww * (1.0 - t);
        vec2 q = vec2(sp.x + sp.y * (0.5) + tm * (0.10), sp.z + tm * (0.10) * 0.4);
        float n = noiseTile(q, (8.0));
        if (n > (0.25)) {
            float kedip = 1.0 - (0.30) + (0.30) * (0.5 + 0.5 * sin(tm * 1.4 + n * 12.0));
            acc += smoothstep((0.25), (0.9), n) * kedip;
        }
    }
    return acc / 6.0;
}
#endif
#endif

vec3 cotangent_frame(vec3 N, vec3 normalmap) {
    float a = abs(N.y) + N.z;
    return vec3(normalmap.x * a + normalmap.z * N.x,
                normalmap.z * N.y,
                -normalmap.x * N.x + normalmap.y * N.y + normalmap.z * N.z);
}

//tbn
vec3 tbn_frame(vec3 T, vec3 B, vec3 N, vec3 normalmap) {
    return T * normalmap.x + B * normalmap.y + N * normalmap.z;
}

vec3 tangentSumbu(vec3 nn) {
    vec3 t = vec3(1.0, 0.0, 0.0);
    if (nn.x > 0.0) {
        t = vec3(0.0, 0.0, -1.0);
    } else if (-nn.x > 0.0) {
        t = vec3(0.0, 0.0, 1.0);
    } else if (nn.z < 0.0) {
        t = vec3(-1.0, 0.0, 0.0);
    }
    return t;
}

//ggx
vec3 ggxSunSpec(vec3 N, vec3 V, vec3 L, float roughness, vec3 F0) {
    vec3 result = vec3_splat(0.0);
    float NdotL = max(dot(N, L), 0.0);
    float NdotV = max(dot(N, V), 0.001);
    if (NdotL > 0.0) {
        vec3 H = normalize(V + L);
        float NdotH = max(dot(N, H), 0.0);
        float VdotH = max(dot(V, H), 0.0);
        float alpha = max(roughness * roughness, 0.002);
        float alpha2 = alpha * alpha;
        float denom = NdotH * NdotH * (alpha2 - 1.0) + 1.0;
        float D = alpha2 / max(3.14159265 * denom * denom, 0.000001);
        float Gv = (2.0 * NdotV) / (NdotV + sqrt(alpha2 + (1.0 - alpha2) * NdotV * NdotV));
        float Gl = (2.0 * NdotL) / (NdotL + sqrt(alpha2 + (1.0 - alpha2) * NdotL * NdotL));
        vec3 F = F0 + (vec3_splat(1.0) - F0) * pow(1.0 - VdotH, 5.0);
        float spec = D * Gv * Gl * NdotL / max(4.0 * NdotV * NdotL, 0.0001);
        result = F * spec;
    }
    return result;
}

vec3 normalmapDecode(vec4 tex, float kuat) {
    if (tex.r <= 0.0 && tex.g <= 0.0 && tex.b <= 0.0) {
        tex.rgb = vec3(0.5, 0.5, 1.0);
    }
    vec3 nm = tex.rgb * 2.0 - 1.0;
    nm.xy *= kuat * (vec2(1.0, 1.0));
    nm.z = max(nm.z, 0.2);
    return normalize(nm);
}

vec3 normalmapN(vec3 N, vec3 T, vec3 B, vec3 normalmap) {
#if (0) > 0
    return normalize(tbn_frame(T, B, N, normalmap));
#else
    return normalize(cotangent_frame(N, normalmap));
#endif
}

//sheet
vec2 sheetLocal(vec3 pp, vec3 nn, vec2 uv) {
    vec3 an = abs(nn);
    vec2 w = (an.y > 0.5) ? pp.xz : ((an.x > 0.5) ? vec2(pp.z, pp.y) : vec2(pp.x, pp.y));
    vec2 dwx = dFdx(w);
    vec2 dwy = dFdy(w);
    float cuA = dFdx(uv.x) * dwx.x + dFdy(uv.x) * dwy.x;
    float cuB = dFdx(uv.x) * dwx.y + dFdy(uv.x) * dwy.y;
    float cvA = dFdx(uv.y) * dwx.x + dFdy(uv.y) * dwy.x;
    float cvB = dFdx(uv.y) * dwx.y + dFdy(uv.y) * dwy.y;
    bool lurus = (abs(cuA) + abs(cvB)) >= (abs(cuB) + abs(cvA));
    float su = lurus ? cuA : cuB;
    float sv = lurus ? cvB : cvA;
    float wu = lurus ? w.x : w.y;
    float wv = lurus ? w.y : w.x;
    return vec2(su >= 0.0 ? fract(wu) : fract(-wu), sv >= 0.0 ? fract(wv) : fract(-wv));
}

void main() {
#if defined(DEPTH_ONLY) || defined(DEPTH_ONLY_OPAQUE) || defined(DEPTH_ONLY_ALPHA_TEST)
    #if defined(ALPHA_TEST)
    vec4 diffuse = texture2D(s_MatTexture, v_texcoord0);
    if (diffuse.a < 0.5) {
        discard;
    }
    #endif
    gl_FragColor = vec4_splat(0.0);
    return;
#else

    //peta bayangan
#if SM_AKTIF
#if defined(TRANSPARENT)
    if (ShadowTransparentPass.x > 0.5) {
        vec4 smC = texture2D(s_MatTexture, v_texcoord0) * v_color0;
        if (smC.a < 0.1) {
            discard;
        }
        gl_FragColor = smC;
        return;
    }
#elif defined(OPAQUE) || defined(ALPHA_TEST)
    if (ShadowPass.x > 0.5) {
    #if defined(ALPHA_TEST)
        if (texture2D(s_MatTexture, v_texcoord0).a < 0.5) {
            discard;
        }
    #endif
        gl_FragColor = vec4(1.0, 1.0, 1.0, 0.0);
        return;
    }
#endif
#endif

    //sheet
    vec2 uvS = v_texcoord0;
    bool sheetOn = false;
    vec2 sheetLoc = vec2(0.0, 0.0);
    vec4 sheetData = vec4(0.0, 0.0, 0.0, 0.0);
    vec3 sheetEmi = vec3(0.0, 0.0, 0.0);
    vec4 sheetNrm = vec4(0.5, 0.5, 1.0, 1.0);
#if (1) && (!defined(SEASONS) || defined(ALPHA_TEST)) && (defined(OPAQUE) || defined(ALPHA_TEST))
    vec3 sheetNg = normalize(cross(dFdx(p.xyz), dFdy(p.xyz)));
    sheetLoc = min(sheetLocal(p.xyz, sheetNg, v_texcoord0), vec2(0.999, 0.999));
    vec4 sheetRaw = texture2DLod(s_MatTexture, v_texcoord0, 0.0);
    if (int(sheetRaw.w * 255.0 + 0.5) == (249)) {
        sheetOn = true;
        vec2 sheetAtlas = vec2(textureSize(s_MatTexture, 0));
        if ((vec2(0.0, 0.0)).x > 0.5) {
            sheetAtlas = (vec2(0.0, 0.0));
        }
        vec2 sheetExt = vec2((32.0), (32.0)) / sheetAtlas;
        vec2 sheetOrg = v_texcoord0 - sheetLoc * sheetExt;
        uvS = sheetOrg + sheetLoc * 0.5 * sheetExt;
        sheetData = texture2DLod(s_MatTexture, sheetOrg + (vec2(0.0, 0.5) + sheetLoc * 0.5) * sheetExt, 0.0);
        sheetEmi = texture2DLod(s_MatTexture, sheetOrg + (vec2(0.5, 0.5) + sheetLoc * 0.5) * sheetExt, 0.0).rgb;
        sheetNrm = texture2DLod(s_MatTexture, sheetOrg + ((vec2(0.5, 0.0)) + sheetLoc * 0.5) * sheetExt, 0.0);
    }
#endif

    vec4 diffuse = texture2D(s_MatTexture, uvS);
    bool portalNeth = (diffuse.b > 0.3) && (diffuse.r > diffuse.g * 1.25) && (diffuse.b > diffuse.g * 1.6) && (diffuse.b >= diffuse.r);

#if defined(ALPHA_TEST)
    bool ditherDiscard = false;
    #if defined(DITHERING)
    if (v_ditheringAndMaskTinting.x > 0.5) {
        ditherDiscard = evaluateDitherDiscard(v_clipPosition, v_worldPosition.xyz, ViewPositionAndTime.xyz, u_view, DitherParams, DitherParams2[2]);
    }
    #endif
    if (ditherDiscard || diffuse.a < 0.5) {
        discard;
    }
#endif

#if defined(SEASONS)
    diffuse.rgb *= mix(vec3_splat(1.0), texture2D(s_SeasonsTexture, v_color0.xy).rgb * 2.0, v_color0.b);
    diffuse.rgb *= v_color0.a;
    diffuse.a = 1.0;
#else
    if (v_ditheringAndMaskTinting.y > 0.5) {
        diffuse.rgb = mix(diffuse.rgb, diffuse.rgb * v_color0.rgb, diffuse.a) * v_color0.a;
        diffuse.a = 1.0;
    } else {
#if defined(OPAQUE)

        vec3 _aoMul = v_color0.rgb;
        if (abs(v_color0.g - v_color0.r) < 0.002) {
            float ao = mix(0.55, 0.8, smoothstep(0.3, 0.7, v_color0.g));
            float terbuka = smoothstep(0.55, 0.9, v_lightmapUV.y);
            terbuka = max(terbuka, step(FogAndDistanceControl.x, 0.00999) * (1.0 - endFogAmt(v_fog)));
            ao = mix(0.8, ao, terbuka);
            _aoMul = vec3_splat(ao);
        }
        diffuse.rgb *= _aoMul;
#else
        diffuse.rgb *= v_color0.rgb;
#endif
        #if !defined(TRANSPARENT)
            diffuse.a = 1.0;
        #else
            diffuse.a *= v_color0.a;
        #endif
    }
#endif

#if defined(TRANSPARENT) && defined(DITHERING)
    if (v_ditheringAndMaskTinting.x > 0.5) {
        if (evaluateDitherDiscard(v_clipPosition, v_worldPosition.xyz, ViewPositionAndTime.xyz, u_view, DitherParams, DitherParams2[2])) {
            diffuse.a = 0.0;
        }
    }
#endif

#if defined(ALPHA_TEST) || (defined(OPAQUE) && !defined(SEASONS))
    float _endF = endFogAmt(v_fog);
    vec2 _lmUV = v_lightmapUV;
    _lmUV.x = lightFalloff(_lmUV.x);
    _lmUV.x *= mix(1.0, (0.55), _endF);
    vec3 _lm = texture2D(s_LightMapTexture, _lmUV).rgb;
    if (_endF > 0.001) {
        float _lmL = dot(_lm, vec3(0.2125, 0.7154, 0.0721));
        vec3 _lmE = mix(vec3_splat(_lmL), _lm, (0.35));
        _lmE = mix(_lmE, _lmL * (vec3(1.1, 0.9, 1.55)), saturate(v_lightmapUV.x) * (0.85));
        _lm = mix(_lm, _lmE, _endF);
    }
    diffuse.rgb *= _lm;
#else
    vec2 _lmUV2 = v_lightmapUV;
    _lmUV2.x = lightFalloff(_lmUV2.x);
    diffuse.rgb *= texture2D(s_LightMapTexture, _lmUV2).rgb;
#endif
    diffuse.rgb = mix(diffuse.rgb, FogColor.rgb, v_fog.a);

#if (!defined(SEASONS) || defined(ALPHA_TEST))
    vec4 _finalColor = diffuse;

#if defined(SEASONS)
    vec4 color = vec4(0.0, 1.0, 0.0, 1.0);
    vec4 kolor = color;
#else
    vec4 color = v_color0;
    vec4 kolor = v_color0;
#endif
    vec3 Ng = normalize(cross(dFdx(p.xyz), dFdy(p.xyz)));
    vec3 N = Ng;
    vec3 nmT = vec3(1.0, 0.0, 0.0);
    vec3 nmB = vec3(0.0, 0.0, 1.0);
#if (0) == 1
    nmT = tangentSumbu(Ng);
    nmB = normalize(cross(nmT, Ng));
#elif (0) == 2
    {
        vec3 dp1 = dFdx(p.xyz);
        vec3 dp2 = dFdy(p.xyz);
        vec2 duv1 = dFdx(v_texcoord0);
        vec2 duv2 = dFdy(v_texcoord0);
        vec3 dp2perp = cross(dp2, Ng);
        vec3 dp1perp = cross(Ng, dp1);
        nmT = dp2perp * duv1.x + dp1perp * duv2.x;
        nmB = dp2perp * duv1.y + dp1perp * duv2.y;
        float invmax = inversesqrt(max(max(dot(nmT, nmT), dot(nmB, nmB)), 0.000000001));
        nmT *= invmax;
        nmB *= invmax;
    }
#endif
    vec2 uv1 = v_lightmapUV;
    vec4 fclr = v_fog;
    vec4 fctl = FogAndDistanceControl;
    float Apa = 0.6;
    vec3 ks = v_clipPosition.xyz;
    vec3 wp = v_worldPos;
    float lenKs = length(-ks);
    float lenWp = length(wp);
    vec3 V = normalize(-wp);
    float NdotV = clamp(dot(N, V), 0.001, 1.0);
#if (1) && (!defined(SEASONS) || defined(ALPHA_TEST)) && (defined(OPAQUE) || defined(ALPHA_TEST))
    vec4 oreTex = sheetRaw;
#else
    vec4 oreTex = texture2DLod(s_MatTexture, uvS, 0.0);
#endif
    if (sheetOn) {
        float sheetGlow = step(0.004, max(sheetEmi.r, max(sheetEmi.g, sheetEmi.b)));
        oreTex = vec4(sheetEmi, mix(249.0, 252.0, sheetGlow) / 255.0);
    }

    float goa = smoothstep(0.5, 0.0, uv1.y);
    float wk = texture2D(s_LightMapTexture, vec2(0.0, 1.0)).r;
    wk = clamp((wk - 0.5) * 2.0, 0.0, 1.0);
    float siangd = wk * uv1.y;
    float malamd = 1.0 - wk * uv1.y;
    float sored = 0.5 - abs(0.5 - wk) * uv1.y;
    vec2 rf = vec2(0.5 + 20.0 / FogAndDistanceControl.z, 1.0);
    vec2 rt = clamp((FogAndDistanceControl.xy - rf) / (vec2(0.23, 0.7) - rf), 0.0, 1.0);
    float rk = rt.x * rt.y;
    float hujand = rk * rk * (3.0 - 2.0 * rk);
    bool nether = (fclr.r > fclr.b && fclr.r < 0.5 && fclr.b < 0.2 && fclr.g < fclr.r * (0.4));

    vec3 nbC = fclr.rgb;
    float nbD0 = nbJarak(nbC, (vec3(0.200, 0.031, 0.031)));
    float nbD1 = nbJarak(nbC, (vec3(0.200, 0.012, 0.012)));
    float nbD2 = nbJarak(nbC, (vec3(0.100, 0.016, 0.096)));
    float nbD3 = nbJarak(nbC, (vec3(0.106, 0.278, 0.271)));
    float nbD4 = nbJarak(nbC, (vec3(0.408, 0.373, 0.439)));
    float nbDmin = min(min(min(nbD0, nbD1), min(nbD2, nbD3)), nbD4);
    float nbWastes = 0.0;
    float nbCrimson = 0.0;
    float nbWarped = 0.0;
    float nbSoul = 0.0;
    float nbBasalt = 0.0;
    float nbConf = 0.0;
    float nbWarpedOK = 1.0 - smoothstep(0.25, 0.45, fclr.g / max(min(fclr.r, fclr.b), 0.001));
    if (nbDmin < 0.0225) {
        nbWastes = 1.0 / (nbD0 + (0.0005));
        nbCrimson = 1.0 / (nbD1 + (0.0005));
        nbWarped = 1.0 / (nbD2 + (0.0005));
        nbSoul = 1.0 / (nbD3 + (0.0005));
        nbBasalt = 1.0 / (nbD4 + (0.0005));
        float nbSum = nbWastes + nbCrimson + nbWarped + nbSoul + nbBasalt;
        nbConf = 1.0 - smoothstep((0.06), (0.15), sqrt(nbDmin));
        nbWastes = nbWastes / nbSum * nbConf;
        nbCrimson = nbCrimson / nbSum * nbConf;
        nbWarped = nbWarped / nbSum * nbConf;
        nbSoul = nbSoul / nbSum * nbConf;
        nbBasalt = nbBasalt / nbSum * nbConf;
    }

    vec4 nbG = vec4(nbWastes + (1.0 - nbConf), nbCrimson, nbWarped, nbSoul);
    float nbGB = nbBasalt;
    float nbGerbang = ((1) == 0) ? 1.0 : step(fctl.x, 0.00999);

    float nbLimG = (0.4);
#if (1)
    nbLimG = mix((0.4), (0.6), step(fctl.x, 0.00999));
#endif
    float nbLamaSoft = (1.0 - smoothstep(nbLimG * 0.85, nbLimG * 1.15, fclr.g / max(fclr.r, 0.0001)))
        * smoothstep(0.0, 0.02, fclr.r - fclr.b)
        * (1.0 - smoothstep(0.46, 0.5, fclr.r))
        * (1.0 - smoothstep(0.17, 0.2, fclr.b));
    float nbNW = nbLamaSoft;
#if (1)
    nbNW = max(nbNW, smoothstep(0.3, 0.9, (nbSoul + nbBasalt + nbWarped * nbWarpedOK * float((1))) * nbGerbang));
#endif
    nether = nbNW > 0.5;
    float endF = endFogAmt(fclr);
    bool akhir = endF > 0.01;
#if defined(TRANSPARENT)
    bool udw = (fctl.x == 0.0) && !akhir;
#else
    bool udw = (fctl.x < 0.01) && !akhir;
#endif
    float isnether = nbNW;
    float isudw = step(fctl.x, 0.00999) * (akhir ? 0.0 : 1.0);
    float isakhir = endF;

    float uwTop = smoothstep(0.9275, 0.9365, uv1.y);
    float uwBawah = 1.0 - smoothstep(0.7, 1.2, wp.y);
    float uwIn = mix(1.0, uwBawah, uwTop);

    float udwDay = smoothstep(0.1, 0.7, wk);
    vec3 udwFogCol = vec3_splat(0.0);
    if (udw) {
        vec3 udwV = normalize(wp);
        float udwHg = 0.64 / (12.566 * pow(max(1.36 - 1.2 * udwV.y, 0.01), 1.5));
        udwFogCol = (vec3(0.02, 0.42, 0.38)) * (0.05 + udwDay * 0.2) * (2.0);
        udwFogCol *= 1.0 + (6.0) * udwHg * udwDay;
    }

    float duskK = sqrt(max(min(1.0 - FogColor.b * 1.2, 1.0), 0.0)) * uv1.y;
    float fogA = mix(1.0, FogColor.a, (1.0));
    vec3 camRz = vec3(mul(u_view, vec4(1.0, 0.0, 0.0, 0.0)).z, mul(u_view, vec4(0.0, 1.0, 0.0, 0.0)).z, mul(u_view, vec4(0.0, 0.0, 1.0, 0.0)).z);
    vec3 camFwd = normalize(camRz) * ((dot(camRz, wp) < 0.0) ? -1.0 : 1.0);
    float sunLihat = clamp((camFwd.x - camFwd.z) * (4.0), -1.0, 1.0);
    bool sunManual = abs((0.0)) > 0.5;
    float sideR = sunManual ? step(0.0, (0.0)) : saturate(sunLihat);
    float sideS = sunManual ? 1.0 - sideR : saturate(-sunLihat);
    float sunrise = duskK * fogA * sideR;
    sunrise *= uv1.y;
    float sunset = duskK * fogA * sideS;
    sunset *= uv1.y;
    float duskWarm = smoothstep((0.08), (0.25), FogColor.r - FogColor.b);
    float duskWk = smoothstep((0.10), (0.30), wk) * (1.0 - smoothstep((0.95), 1.0, wk));
    float twiGate = (1.0 - hujand) * (1.0 - isnether) * (1.0 - isakhir) * (1.0 - isudw) * smoothstep(0.15, 0.4, max(fclr.r, max(fclr.g, fclr.b))) * duskWarm * duskWk;
    sunrise *= twiGate;
    sunset *= twiGate;
    float duskAmt = saturate(sunrise + sunset);
    float duskW = saturate(duskAmt * (2.0));
    float sunSide = (sunrise - sunset) / max(sunrise + sunset, 0.0001);
    float sunFace = saturate(max(max(sunSide * N.x, -sunSide * N.z), N.y)) * duskW;
    float sunDark = saturate(max(max(-sunSide * N.x, sunSide * N.z), -N.y)) * duskW;
    float sunDbg = step(0.5, (0.0)) * (1.0 - step(1.5, (0.0)));

    float winDusk = sqrt(max(min(1.0 - FogColor.b * 1.2, 1.0), 0.0)) * fogA * twiGate;
    float winFace = saturate(max(max(sunSide * N.x, -sunSide * N.z), N.y * 0.8));
    float winSky = smoothstep((0.12), (0.4), uv1.y) * (1.0 - smoothstep((0.7), (0.95), uv1.y));
    float winAmt = 0.0;
    if (winDusk > 0.0) {
        float winPola = mix(1.0, 0.5 + 0.5 * sin((p.x + p.z) * (1.5707963)), (0.6));
        winAmt = winDusk * winFace * winSky * winPola * (0.45);
    }
#if (1)
    vec3 specS = normalize(sunGlowDir());
    
#if (0)
    vec3 specCol = mix(vec3_splat(1.0), vec3(1.0, 0.65, 0.35), duskW) * (0.3);
#else
    vec3 specCol = mix(vec3(1.0, 0.95, 0.8), vec3(1.0, 0.6, 0.25), duskW) * (0.3);
#endif
    float specGate = smoothstep(-0.05, 0.05, specS.y);
#endif
    float soreHujan = (1.0 - smoothstep(0.0, 0.35, hujand)) * smoothstep(0.05, 0.2, max(fclr.r, max(fclr.g, fclr.b)) - min(fclr.r, min(fclr.g, fclr.b)));
    float soreWin = smoothstep((0.35), (0.9), 4.0 * wk * (1.0 - wk)) * soreHujan;
    vec4 fogS = mix(v_fog, vec4((vec3(1.0, 0.82, 0.3)), v_fog.a), duskW * (0.75) * soreWin);

#if defined(OPAQUE)
    float dudan = smoothstep(0.55, 0.1, fctl.r) * uv1.y;

#if !SM_AKTIF
    //dirlight
    float dir = max(N.x, -N.z);
    _finalColor.xyz *= mix(vec3_splat(0.75), vec3_splat(0.65), dir * (1.0 - pow(v_lightmapUV.x * 0.9, 4.7)) * (1.0 - goa) * (1.0 - hujand) * (1.0 - malamd) * (1.0 - duskW));
#else
    _finalColor.xyz *= SM_EXPOS;
#endif

    float dusG = (1.0 - pow(v_lightmapUV.x * 0.9, 4.7)) * (1.0 - goa) * (1.0 - hujand);
    _finalColor.xyz *= mix(vec3_splat(1.0), (vec3(1.3, 1.1, 0.8)), sunFace * dusG);
    _finalColor.xyz *= mix(vec3_splat(1.0), (vec3(0.7, 0.72, 0.85)), sunDark * dusG);
    _finalColor.xyz *= mix(vec3_splat(1.0), (vec3(1.15, 1.0, 0.7)), duskW * (0.6) * soreWin);

    _finalColor.xyz += _finalColor.xyz * (vec3(1.0, 0.62, 0.28)) * winAmt;
    _finalColor.xyz = mix(_finalColor.xyz, vec3(1.0, 0.0, 0.0), sunFace * sunDbg);
    _finalColor.xyz = mix(_finalColor.xyz, vec3(0.0, 0.0, 1.0), sunDark * sunDbg);

    if (!akhir) {
        _finalColor.rgb *= vec3_splat(1.7);
        _finalColor.rgb = saturation(_finalColor.rgb, 1.2);
        if (!(udw)) {
            _finalColor.xyz *= ACESFilm(_finalColor.xyz);
        }
        _finalColor.xyz = Tm(_finalColor.xyz);
        if (color.a == 0.0) {
            _finalColor.rgb *= 1.1;
        }
    }

    float shadowRaw = smoothstep(1.0, 0.95, uv1.y);
    float shadow = shadowRaw;
#if SM_AKTIF
    vec3 smN = Ng;
    if (dot(smN, wp) > 0.0) {
        smN = -smN;
    }
    float smSky = saturate(uv1.y * 1.2);
    shadow = 0.0;
    if (smSky > 0.0 && v_shadow.w > 0.0 && dot(wp, wp) < SM_JARAK * SM_JARAK) {
        shadow = smGelap(smLit(v_shadow, smN, normalize(v_sun), gl_FragCoord.xy)) * smSky * (1.0 - saturate((sqrt(dot(wp, wp)) - SM_JARAK * 0.6) / (SM_JARAK * 0.4)));
    }
#endif
    float nolight = (1.0 - uv1.x);
    shadow *= nolight;
    shadow *= (1.0-hujand)*(1.0-hujand)*(1.0-hujand)*(1.0-hujand)*(1.0-hujand);
#if !SM_MALAM
    shadow *= (1.0-malamd)*(1.0-malamd)*(1.0-malamd)*(1.0-malamd)*(1.0-malamd);
#endif
    shadow = mix(0.0, 0.65, shadow);
    _finalColor.rgb = mix(_finalColor.rgb, vec3(0.0, 0.0, 0.12), shadow);

    float awKena = 0.0;
#if (1)
    if (N.y > -0.5) {
        float bAktif = smoothstep(0.05, 0.3, wk) * (1.0 - hujand) * (1.0 - isudw) * (1.0 - isnether) * (1.0 - isakhir) * (1.0 - shadowRaw);
        if (bAktif > 0.001) {
            float bDy = (40.0) / sqrt(dot(wp.xz, wp.xz) + (40.0) * (40.0));
            float bMask = awanBayang(wp.xz / (40.0), gl_FragCoord.xy) * smoothstep(0.0, 0.12, bDy);
            awKena = bMask * bAktif;
            float awGelap = (0.38) * bMask * bAktif;
            _finalColor.rgb = mix(_finalColor.rgb, vec3(0.0, 0.0, 0.12), saturate((awGelap - shadow) / max(1.0 - shadow, 0.001)));
        }
    }
#endif

#if (1)
    if (sheetOn && (0.0) > 0.0) {
        vec3 reliefN = normalmapN(N, nmT, nmB, normalmapDecode(sheetNrm, (5.0)));
        vec3 reliefL = normalize((vec3(0.4, 0.8, 0.45)));
        float reliefD = dot(reliefN, reliefL) - dot(N, reliefL);
        float reliefLit = mix(0.4, 1.0, max(siangd, uv1.x));
        _finalColor.rgb *= clamp(1.0 + reliefD * (0.0) * reliefLit, 0.3, 1.8);
    }
#endif

    float metalAmt = sheetOn ? saturate(sheetData.g * (2.5)) : 1.0;
    bool metalic = (int(oreTex.w * 255.0 + 0.5) == 250) || (sheetOn && sheetData.g > (0.02));
    if (v_ditheringAndMaskTinting.y > 0.5) {
        metalic = false;
    }
    float metalAktif = smoothstep(0.05, 0.3, wk) * (1.0 - hujand) * (1.0 - isudw) * (1.0 - isnether) * (1.0 - isakhir) * (1.0 - (1.0) * shadow / 0.65) * mix(1.0, 1.0 - shadowRaw, float((1)));
    if (metalic && metalAktif > 0.001) {
        vec3 sebelumMetal = _finalColor.rgb;

        vec3 Nm = N;
        if (sheetOn) {
            Nm = normalmapN(N, nmT, nmB, normalmapDecode(sheetNrm, (0.25)));
        }
        vec3 NmR = N;
        if (sheetOn) {
            NmR = normalmapN(N, nmT, nmB, normalmapDecode(sheetNrm, (1.5)));
        }
        vec3 NmG = N;
        if (sheetOn) {
            NmG = normalmapN(N, nmT, nmB, normalmapDecode(sheetNrm, SPEC_DISTORSI));
        }
        float NdotVm = clamp(dot(Nm, V), 0.001, 1.0);
        vec3 fr = fresnel(vec3_splat(0.3), NdotVm) * metalAmt;
        vec3 Rn = reflect(-V, N);
        vec3 Rm = reflect(-V, Nm);
        vec3 RmR = reflect(-V, NmR);
        vec3 NmC = N;
        if (sheetOn) {
            NmC = normalmapN(N, nmT, nmB, normalmapDecode(sheetNrm, (1.5) * (0.3)));
        }

        if (N.y > 0.5) {
            _finalColor.rgb = mix(_finalColor.rgb, mix(_finalColor.rgb, mix(vec3(0.1, 0.5, 1.0) * 1.2, vec3_splat(1.1), saturate(lenKs / 70.0 + (Rn.y - RmR.y) * (0.25))), fr), siangd * (1.0 - hujand));
            _finalColor.rgb = mix(_finalColor.rgb, mix(_finalColor.rgb, mix(vec3(0.1, 0.5, 1.0) * 1.2, vec3(1.0, 0.8, 0.1), saturate(lenKs / 70.0 + (Rn.y - RmR.y) * (0.25))), fr), sored * (1.0 - hujand));

            if (!udw) {
                vec3 awRv = reflect(wp, NmC);
                if (awRv.y > 0.0) {
                    float awMask = awanRefMetal(awRv, 0.04, gl_FragCoord.xy) * (1.0);
                    vec3 awHasil = mix(_finalColor.rgb, vec3_splat(1.0), awMask);
                    _finalColor.rgb = mix(_finalColor.rgb, awHasil, fr);
                }
            }
        }

        if (max(abs(N.x), abs(N.z)) > 0.5) {
            float awEl = RmR.y;
            float awAtas = smoothstep(-(0.15), (0.15), awEl);
            vec3 sisiAtas = mix(vec3(0.1, 0.5, 1.0) * 1.2, vec3_splat(1.1), clamp(length(RmR.xz) / max(abs(RmR.y), 0.1 / max(lenWp, 0.001)) * 0.1, 0.05, 0.7));
            vec3 sisiBawah = vec3(212.0, 232.0, 255.0) / 255.0;
            _finalColor.rgb = mix(_finalColor.rgb, mix(sisiBawah, sisiAtas, awAtas), fr);

            vec3 soreAtas = vec3(0.1, 0.5, 1.0) * 1.2;
            vec3 soreBawah = vec3(1.0, 0.8, 0.1);
            _finalColor.rgb = mix(_finalColor.rgb, mix(soreBawah, soreAtas, awAtas), fr * sored * (1.0 - hujand));
        }

        if (wp.y > -0.05 && !udw && max(abs(N.x), abs(N.z)) > 0.5) {
            vec3 awR = reflect(-V, NmC);
            if (awR.y > 0.0) {
                float awMask = awanRef(awR, (0.04), gl_FragCoord.xy);
                vec3 awHasil = mix(_finalColor.rgb, vec3_splat(1.0), awMask);
                _finalColor.rgb = mix(_finalColor.rgb, awHasil, fr);
            }
        }

        vec3 NmD = N;
        if (sheetOn) {
            NmD = normalmapN(N, nmT, nmB, normalmapDecode(sheetNrm, (5.0)));
        }
        vec3 reliefLd = normalize((vec3(0.4, 0.8, 0.45)));
        float reliefLambat = dot(NmD, reliefLd) - dot(N, reliefLd);
        float reliefGelap = saturate((Rn.y - RmR.y) * 3.0 + max(-reliefLambat, 0.0) * (2.0));
        _finalColor.rgb *= 1.0 - (0.5) * reliefGelap * fr.x;

#if (1)
        _finalColor.rgb += specCol * ggxSunSpec(NmG, V, specS, 0.18, vec3_splat(0.3) * metalAmt) * specGate * pow(1.0 - saturate(shadow / 0.65), 2.0) * (1.0 - awKena);
#endif
        _finalColor.rgb = mix(sebelumMetal, _finalColor.rgb, metalAktif);
    }

#if (0) == 1
    if (metalic) {
        _finalColor.rgb = vec3(1.0, 0.0, 1.0);
    }
#elif (0) == 2
    if (metalic) {
        _finalColor.rgb = vec3_splat(metalAktif);
    }
#elif (0) == 3
    {
        float dbgA = oreTex.w * 255.0;
        _finalColor.rgb = (dbgA > 254.5) ? vec3(0.0, 1.0, 0.0) : ((abs(dbgA - 250.0) < 0.5) ? vec3(1.0, 0.0, 1.0) : vec3(1.0, 0.0, 0.0));
    }
#elif (0) == 4
    if (metalic && metalAktif > 0.001 && N.y > 0.5) {
        vec3 dbgRd = normalize(wp);
        vec3 dbgRf = reflect(dbgRd, N);
        vec4 dbgC = mul(u_viewProj, vec4(wp + dbgRf * (18.0), 1.0));
        if (dbgC.w <= 0.0) {
            _finalColor.rgb = vec3(1.0, 0.0, 0.0);
        } else {
            vec2 dbgUV = dbgC.xy / dbgC.w * 0.5 + 0.5;
#if (BGFX_SHADER_LANGUAGE_GLSL ? 0 : 1)
            dbgUV.y = 1.0 - dbgUV.y;
#endif
            if (dbgUV.x < 0.0 || dbgUV.x > 1.0 || dbgUV.y < 0.0 || dbgUV.y > 1.0) {
                _finalColor.rgb = vec3(1.0, 1.0, 0.0);
            } else {
                vec2 dbgF = clamp(1.0 - abs(1.0 - abs(dbgUV)), 0.002, 0.998);
                _finalColor.rgb = texture2DLod(s_ScreenBuffer, dbgF, 0.0).rgb;
            }
        }
    }
#endif

    if (!(udw && nether && akhir)) {
        _finalColor.rgb += vec3(-0.2, -0.1, -0.05) * dudan * (1.0 - malamd);

        if (hujand > 0.0) {
            float langitTerbuka = smoothstep(0.88, 0.94, uv1.y);
            float gn = genangan(p.xz) * langitTerbuka * hujand * step(0.5, N.y);
            vec3 gnBasah = mix(_finalColor.rgb, vec3_splat(dot(_finalColor.rgb, vec3_splat(0.333))), 0.4) * 0.7;
            vec3 gnKilap = mix(gnBasah, FogColor.rgb * 1.2 + 0.1, fresnel(vec3_splat(0.15), NdotV));
            _finalColor.rgb = mix(_finalColor.rgb, gnKilap, gn);
        }
    }

    if (!(akhir) && uv1.x > 0.688) {
        float jitB = bayer8(gl_FragCoord.xy);
        float Lb = uv1.x + (jitB - 0.5) * 0.0625;
        float core = smoothstep(0.72, 0.94, Lb);
        core *= core;
        float night = 1.0 - siangd * 0.8;
        float flick = 0.9 + 0.1 * sin(ViewPositionAndTime.w * 3.0 + p.x * 0.7 + p.z * 0.7);
        float glow = core * night * flick * (1.0 - saturate(lenWp / 80.0));
        _finalColor.rgb += vec3(1.0, 0.55, 0.2) * glow * 0.6 * (1.0 - saturate(_finalColor.rgb));
    }

    float endK = (fctl.x < 0.01) ? (0.55) : 1.0;

    if (udw && !(nether && akhir)) {
        _finalColor.rgb *= (vec3(0.3, 1.1, 0.85));
        _finalColor.rgb += _finalColor.rgb * (vec3(0.0, 0.7, 1.0) * 1.15) * pow(v_lightmapUV.x * 0.5, 4.7);
        _finalColor.xyz *= ACESFilm(_finalColor.xyz);

        float skyMax = 0.9375;
        float topBand = smoothstep(skyMax - 0.01, skyMax - 0.001, uv1.y);
        float belowEye = 1.0 - smoothstep(0.7, 1.2, wp.y);
        float inWater = mix(1.0, belowEye, topBand);
        float lit = smoothstep(skyMax - 0.24, skyMax - 0.02, uv1.y);
        float cmask = inWater * lit * (1.0 - saturate(lenKs / 20.0));
        if (cmask > 0.001) {
            _finalColor.rgb += vec3(0.6, 0.9, 1.0) * causticRay(p, N) * 0.35 * cmask;
        }
    }

    if (nbNW > 0.001) {
        vec3 nBefore = _finalColor.rgb;
#if (1)
#if (1)
        vec3 nTint = nbMix3((vec3(1.35, 0.55, 0.45)), (vec3(1.28, 0.58, 0.52)), (vec3(0.78, 1.00, 1.08)), (vec3(0.72, 0.96, 1.08)), (vec3(0.98, 0.95, 1.02)), nbG, nbGB);
        float nSat = nbMix1((0.35), (0.55), (0.72), (0.66), (0.50), nbG, nbGB);
        float nGelap = nbMix1((0.35), (0.35), (0.40), (0.22), (0.30), nbG, nbGB);
        vec3 nCahaya = nbMix3((vec3(1.00, 0.45, 0.15)), (vec3(1.00, 0.30, 0.12)), (vec3(0.18, 0.60, 0.55)), (vec3(0.12, 0.50, 0.72)), (vec3(1.00, 0.55, 0.25)), nbG, nbGB);
        vec3 nFogWarna = nbMix3((vec3(0.65, 0.08, 0.05)), (vec3(0.75, 0.05, 0.06)), (vec3(0.06, 0.07, 0.13)), (vec3(0.05, 0.17, 0.21)), (vec3(0.20, 0.19, 0.23)), nbG, nbGB);
        float nTerang = nbMix1((1.08), (1.08), (0.84), (0.88), (0.88), nbG, nbGB);
        float nFogD = nbMix1((1.0), (0.85), (0.70), (0.90), (1.00), nbG, nbGB);
#else
        vec3 nTint = (vec3(1.35, 0.55, 0.45));
        float nSat = (0.35);
        float nGelap = (0.35);
        vec3 nCahaya = (vec3(1.0, 0.45, 0.15));
        vec3 nFogWarna = (vec3(0.65, 0.08, 0.05));
        float nTerang = 1.0;
        float nFogD = 1.0;
#endif

        float nL = dot(_finalColor.rgb, vec3(0.299, 0.587, 0.114));
        vec3 nCol = mix(vec3_splat(nL) * nTint, _finalColor.rgb * nTint, nSat);
        nCol = mix(nCol, _finalColor.rgb, smoothstep(0.8, 1.0, uv1.x) * (0.6));

        float nLight = smoothstep((0.15), (0.75), uv1.x);
        nCol *= mix(nGelap, 1.0, nLight);
        float nPulse = 0.93 + 0.07 * sin(ViewPositionAndTime.w * 2.5 + wp.x * 0.6 + wp.z * 0.6);
        nCol += nCahaya * pow(uv1.x, (7.0)) * (0.9) * nPulse * (1.0 - saturate(nCol));
        nCol = Tm(nCol) * (1.05) * nTerang;

        float nDist = lenKs / max(fctl.z, 1.0);
        vec3 nFogDekat = clamp(fclr.rgb * (vec3(2.6, 1.8, 1.8)), 0.0, 1.0);
#if (1)
        float nFarK = nbMix1((0.0), (0.0), (1.0), (1.0), (1.0), nbG, nbGB);
        vec3 nFogCol = mix(nFogWarna, fclr.rgb, smoothstep((0.7), 1.0, nDist) * nFarK);
#elif (1)
        vec3 nFogCol = nFogWarna;
#else
        vec3 nFogCol = mix(nFogDekat, fclr.rgb, smoothstep((0.7), 1.0, nDist));
#endif
        float nFog = (1.0 - exp(-lenKs * (0.045) * nFogD)) * (0.95);
        _finalColor.rgb = mix(nCol, nFogCol, saturate(nFog));
#else
        _finalColor.rgb *= vec3(1.5, 0.9, 0.0) * (1.0 - sored);
        _finalColor.rgb += vec3_splat(0.2);
        _finalColor.rgb = Tm(_finalColor.rgb) * 0.9;
        vec3 fogn = mix(_finalColor.rgb, fclr.rgb * vec3(1.5, 1.0, 0.0), clamp(lenKs / fctl.z * 1.5, 0.1, 0.2));
        _finalColor.rgb = fogn;
#endif
        _finalColor.rgb = mix(nBefore, _finalColor.rgb, nbNW);
    }

    {
        float oreGlow = oreGlowCode(oreTex.w);
        if (v_ditheringAndMaskTinting.y > 0.5) {
            oreGlow = 0.0;
        }
        if (oreGlow > 0.0) {
            float gf = glowFactor(lenKs, uv1.y, wk, malamd);
            gf = mix(gf, glowNether(gf, lenKs, FogAndDistanceControl.z), nbNW);
            _finalColor.rgb = mix(_finalColor.rgb, oreTex.rgb * (0.25), saturate(oreGlow * gf * (1.0)));
            _finalColor.rgb += glowBloom(oreTex.rgb * oreGlow * (0.85) * gf);
        }
    }

    if (akhir) {
        vec3 ec = _finalColor.rgb * (4.0) * endK;
        ec = saturation(ec, (0.7));
        vec3 eo = max(ec - vec3_splat((0.7)), vec3_splat(0.0));
        float ek = 1.0 - (0.7);
        ec = min(ec, vec3_splat((0.7))) + ek * (vec3_splat(1.0) - exp(-eo / ek));

        float drl = max(max(-N.x, -N.z), -N.y);
        ec *= mix(vec3_splat(0.95), vec3_splat(0.5), drl * (1.0 - v_lightmapUV.x));
        _finalColor.rgb = mix(_finalColor.rgb, ec, endF);
    }

#elif defined(ALPHA_TEST)
    float dirAlpha = (max(min(N.r - N.b, 1.0), 0.0) + max(min(N.b - N.r, 1.0), 0.0));

    if (kolor.g > kolor.r) {
        _finalColor.rgb *= max(1.1, 1.0 - dirAlpha);
    }
    if (!akhir) {
        _finalColor.rgb *= vec3_splat(1.7);
        _finalColor.rgb = saturation(_finalColor.rgb, 1.2);
        _finalColor.xyz *= ACESFilm(_finalColor.xyz);
        _finalColor.xyz = Tm(_finalColor.xyz);
    }


#if !SM_AKTIF
    //dirlight
    if (!(kolor.g > kolor.r)) {
        float dir = max(N.x, -N.z);
        _finalColor.xyz *= mix(vec3_splat(0.95), vec3_splat(0.558), dir * (1.0 - v_lightmapUV.x) * (1.0 - dirAlpha) * (1.0 - duskW));
    }
#else
    if (!(kolor.g > kolor.r)) {
        _finalColor.xyz *= SM_EXPOS_ALPHA;
    }
#endif

    float dusG = (1.0 - pow(v_lightmapUV.x * 0.9, 4.7)) * (1.0 - goa) * (1.0 - hujand);
    _finalColor.xyz *= mix(vec3_splat(1.0), (vec3(1.3, 1.1, 0.8)), sunFace * dusG);
    _finalColor.xyz *= mix(vec3_splat(1.0), (vec3(0.7, 0.72, 0.85)), sunDark * dusG);
    _finalColor.xyz *= mix(vec3_splat(1.0), (vec3(1.15, 1.0, 0.7)), duskW * (0.6) * soreWin);

    _finalColor.xyz += _finalColor.xyz * (vec3(1.0, 0.62, 0.28)) * winAmt;
    _finalColor.xyz = mix(_finalColor.xyz, vec3(1.0, 0.0, 0.0), sunFace * sunDbg);
    _finalColor.xyz = mix(_finalColor.xyz, vec3(0.0, 0.0, 1.0), sunDark * sunDbg);
#if !SM_AKTIF
    if (kolor.g > kolor.r) {
        _finalColor.rgb = mix(_finalColor.rgb, _finalColor.rgb * 0.55, dirAlpha * (1.0 - v_lightmapUV.x));
    }
#endif

    float shadowRaw = smoothstep(1.0, 0.95, uv1.y);
    float shadow = shadowRaw;
#if SM_AKTIF
    vec3 smN = Ng;
    if (dot(smN, wp) > 0.0) {
        smN = -smN;
    }
    float smSky = saturate(uv1.y * 1.2);
    shadow = 0.0;
    #if SM_ALPHA
    if (smSky > 0.0 && v_shadow.w > 0.0 && dot(wp, wp) < SM_JARAK * SM_JARAK) {
        shadow = smGelap(smLit(v_shadow, smN, normalize(v_sun), gl_FragCoord.xy)) * smSky * (1.0 - saturate((sqrt(dot(wp, wp)) - SM_JARAK * 0.6) / (SM_JARAK * 0.4)));
    }
    #endif
#endif
    shadow *= (1.0 - uv1.x);
    shadow *= (1.0 - hujand) * (1.0 - hujand) * (1.0 - hujand) * (1.0 - hujand) * (1.0 - hujand);
#if SM_AKTIF && !SM_MALAM
    shadow *= (1.0 - malamd) * (1.0 - malamd) * (1.0 - malamd) * (1.0 - malamd) * (1.0 - malamd);
#endif
    shadow = mix(0.0, SM_KUAT, shadow);
    float endK = (fctl.x < 0.01) ? (0.55) : 1.0;

    float awKena = 0.0;
#if (1)
    if (N.y > -0.5) {
        float bAktif = smoothstep(0.05, 0.3, wk) * (1.0 - hujand) * (1.0 - isudw) * (1.0 - isnether) * (1.0 - isakhir) * (1.0 - shadowRaw);
        if (bAktif > 0.001) {
            float bDy = (40.0) / sqrt(dot(wp.xz, wp.xz) + (40.0) * (40.0));
            float bMask = awanBayang(wp.xz / (40.0), gl_FragCoord.xy) * smoothstep(0.0, 0.12, bDy);
            awKena = bMask * bAktif;
            _finalColor.rgb = mix(_finalColor.rgb, vec3(0.0, 0.0, 0.12), (0.38) * bMask * bAktif);
        }
    }
#endif

    float metalAmt = sheetOn ? saturate(sheetData.g * (2.5)) : 1.0;
    bool metalic = (int(oreTex.w * 255.0 + 0.5) == 250) || (sheetOn && sheetData.g > (0.02));
    if (v_ditheringAndMaskTinting.y > 0.5) {
        metalic = false;
    }
    float metalAktif = smoothstep(0.05, 0.3, wk) * (1.0 - hujand) * (1.0 - isudw) * (1.0 - isnether) * (1.0 - isakhir) * (1.0 - (1.0) * shadow / 0.65) * mix(1.0, 1.0 - shadowRaw, float((1)));
    if (metalic && metalAktif > 0.001) {
        vec3 sebelumMetal = _finalColor.rgb;

        vec3 Nm = N;
        if (sheetOn) {
            Nm = normalmapN(N, nmT, nmB, normalmapDecode(sheetNrm, (0.25)));
        }
        vec3 NmG = N;
        if (sheetOn) {
            NmG = normalmapN(N, nmT, nmB, normalmapDecode(sheetNrm, SPEC_DISTORSI));
        }
        float NdotVm = clamp(dot(Nm, V), 0.001, 1.0);
        vec3 fr = fresnel(vec3_splat(0.3), NdotVm) * metalAmt;
        vec3 Rn = reflect(-V, N);
        vec3 Rm = reflect(-V, Nm);

        if (N.y > 0.5) {
            _finalColor.rgb = mix(_finalColor.rgb, mix(vec3(0.1, 0.5, 1.0) * 1.2, vec3_splat(1.1), saturate(lenKs / 90.0 + (Rn.y - Rm.y) * (0.25))), fr);

            if (!udw) {
                vec3 awRv = reflect(wp, Nm);
                if (awRv.y > 0.0) {
                    float awMask = awanRefMetal(awRv, 0.04, gl_FragCoord.xy) * (1.0);
                    vec3 awHasil = mix(_finalColor.rgb, vec3_splat(1.0), awMask);
                    _finalColor.rgb = mix(_finalColor.rgb, awHasil, fr);
                }
            }
        }

        if (max(abs(N.x), abs(N.z)) > 0.5) {
            float awEl = Rm.y;
            float awAtas = smoothstep(-(0.15), (0.15), awEl);
            vec3 sisiAtas = mix(vec3(0.1, 0.5, 1.0) * 1.2, vec3_splat(1.1), clamp(length(Rm.xz) / max(abs(Rm.y), 0.1 / max(lenWp, 0.001)) * 0.1, 0.05, 0.7));
            vec3 sisiBawah = vec3(212.0, 232.0, 255.0) / 255.0;
            _finalColor.rgb = mix(_finalColor.rgb, mix(sisiBawah, sisiAtas, awAtas), fr);

            vec3 soreAtas = vec3(0.1, 0.5, 1.0) * 1.2;
            vec3 soreBawah = vec3(1.0, 0.8, 0.1);
            _finalColor.rgb = mix(_finalColor.rgb, mix(soreBawah, soreAtas, awAtas), fr * sored * (1.0 - hujand));
        }

        if (wp.y > -0.05 && !udw && max(abs(N.x), abs(N.z)) > 0.5) {
            vec3 awR = reflect(-V, Nm);
            if (awR.y > 0.0) {
                float awMask = awanRef(awR, (0.04), gl_FragCoord.xy);
                vec3 awHasil = mix(_finalColor.rgb, vec3_splat(1.0), awMask);
                _finalColor.rgb = mix(_finalColor.rgb, awHasil, fr);
            }
        }

#if (1)
        _finalColor.rgb += specCol * ggxSunSpec(NmG, V, specS, 0.18, vec3_splat(0.3) * metalAmt) * specGate * pow(1.0 - saturate(shadow / 0.65), 2.0) * (1.0 - awKena);
#endif
        _finalColor.rgb = mix(sebelumMetal, _finalColor.rgb, metalAktif);
    }

    if (akhir) {
        vec3 ec = _finalColor.rgb * (4.0) * endK;
        ec = saturation(ec, (0.7));
        vec3 eo = max(ec - vec3_splat((0.7)), vec3_splat(0.0));
        float ek = 1.0 - (0.7);
        ec = min(ec, vec3_splat((0.7))) + ek * (vec3_splat(1.0) - exp(-eo / ek));

        float drl = max(-N.x, -N.z);
        ec *= mix(vec3_splat(0.85), vec3_splat(0.65), drl * (1.0 - pow(v_lightmapUV.x * 0.9, 4.7)));
        _finalColor.rgb = mix(_finalColor.rgb, ec, endF);
    }

    if (udw) {
        _finalColor.rgb *= (vec3(0.3, 1.1, 0.85));
        _finalColor.rgb += _finalColor.rgb * (vec3(0.0, 0.7, 1.0) * 1.15) * pow(v_lightmapUV.x * 0.9, 4.7);

        float skyMax = 0.9375;
        float topBand = smoothstep(skyMax - 0.01, skyMax - 0.001, uv1.y);
        float belowEye = 1.0 - smoothstep(0.7, 1.2, wp.y);
        float inWater = mix(1.0, belowEye, topBand);
        float lit = smoothstep(skyMax - 0.24, skyMax - 0.02, uv1.y);
        float cmask = inWater * lit * (1.0 - saturate(lenKs / 20.0));
        if (cmask > 0.001) {
            _finalColor.rgb += vec3(0.6, 0.9, 1.0) * causticRay(p, N) * 0.35 * cmask;
        }
    }

    {
        float oreGlow = oreGlowCode(oreTex.w);
        if (oreGlow > 0.0) {
            float gf = glowFactor(lenKs, uv1.y, wk, malamd);
            gf = mix(gf, glowNether(gf, lenKs, FogAndDistanceControl.z), nbNW);
            _finalColor.rgb = mix(_finalColor.rgb, oreTex.rgb * (0.25), saturate(oreGlow * gf * (1.0)));
            _finalColor.rgb += glowBloom(oreTex.rgb * oreGlow * (0.85) * gf);
        }
    }

#elif defined(TRANSPARENT)
    bool banyu = (kolor.b > kolor.g || kolor.b > kolor.r);

    if (!(banyu)) {
        if (!akhir) {
            _finalColor.rgb *= vec3_splat(1.7);
            _finalColor.rgb = saturation(_finalColor.rgb, 1.2);
            if (!(udw)) {
                _finalColor.xyz *= ACESFilm(_finalColor.xyz);
            }
            _finalColor.xyz = Tm(_finalColor.xyz);
        }

        float shadowRaw = smoothstep(1.0, 0.95, uv1.y);
        float shadow = shadowRaw;
        shadow *= (1.0 - uv1.x);
        shadow *= (1.0 - hujand) * (1.0 - hujand) * (1.0 - hujand) * (1.0 - hujand) * (1.0 - hujand);
        shadow = mix(0.0, 0.65, shadow);

    #if (1)
        if (N.y > -0.5) {
            float bAktif = smoothstep(0.05, 0.3, wk) * (1.0 - hujand) * (1.0 - isudw) * (1.0 - isnether) * (1.0 - isakhir) * (1.0 - shadowRaw);
            if (bAktif > 0.001) {
                float bDy = (40.0) / sqrt(dot(wp.xz, wp.xz) + (40.0) * (40.0));
                float bMask = awanBayang(wp.xz / (40.0), gl_FragCoord.xy) * smoothstep(0.0, 0.12, bDy);
                _finalColor.rgb = mix(_finalColor.rgb, vec3(0.0, 0.0, 0.12), (0.38) * bMask * bAktif);
            }
        }
    #endif

        float refTutup = mix(1.0 - shadow / 0.65, 1.0 - shadowRaw, float((1)));
        float refAktif = smoothstep(0.05, 0.3, wk) * (1.0 - hujand) * (1.0 - isudw) * (1.0 - isnether) * (1.0 - isakhir) * refTutup;
        vec3 sebelumRef = _finalColor.rgb;
        if (refAktif > 0.0) {
            vec3 fr = fresnel(vec3_splat(0.3), NdotV);

            if (N.y > 0.5) {
                _finalColor.rgb = mix(_finalColor.rgb, mix(_finalColor.rgb, mix(vec3(0.1, 0.5, 1.0) * 1.2, vec3_splat(1.1), saturate(lenWp / 70.0)), fr), siangd * (1.0 - hujand));
                _finalColor.rgb = mix(_finalColor.rgb, mix(_finalColor.rgb, mix(vec3(0.1, 0.5, 1.0) * 1.2, vec3(1.0, 0.8, 0.1), saturate(lenWp / 70.0)), fr), sored * (1.0 - hujand));

                if (!udw) {
                    float awShd = awanRefMetal(vec3(wp.x, -wp.y, wp.z), (0.04), gl_FragCoord.xy);
                    float awSiang = smoothstep(0.2, 0.8, wk);
                    float awMask = awShd * (0.3) * refTutup * (1.0 - hujand) * awSiang;
                    vec3 awHasil = mix(_finalColor.rgb, vec3_splat(1.0), awMask);
                    _finalColor.rgb = mix(_finalColor.rgb, awHasil, fresnel(vec3_splat(0.4), NdotV));
                }
            }

            if (max(abs(N.x), abs(N.z)) > 0.5) {
                float awEl = wp.y / max(lenWp, 0.001);
                float awAtas = smoothstep(-(0.15), (0.15), awEl);
                vec3 sisiAtas = mix(vec3(0.1, 0.5, 1.0) * 1.2, vec3_splat(1.1), clamp(length(wp.xz) / max(abs(wp.y), 0.1) * 0.1, 0.05, 0.7));
                vec3 sisiBawah = vec3(212.0, 232.0, 255.0) / 255.0;
                _finalColor.rgb = mix(_finalColor.rgb, mix(sisiBawah, sisiAtas, awAtas), fr);

                vec3 soreAtas = vec3(0.1, 0.5, 1.0) * 1.2;
                vec3 soreBawah = vec3(1.0, 0.8, 0.1);
                _finalColor.rgb = mix(_finalColor.rgb, mix(soreBawah, soreAtas, awAtas), fr * sored * (1.0 - hujand));

                if (wp.y > -0.05 && !udw) {
                    float awMask = awanRef(reflect(-V, N), (0.04), gl_FragCoord.xy);
                    _finalColor.rgb = mix(_finalColor.rgb, mix(_finalColor.rgb, vec3_splat(1.0), awMask), fr);
                }
            }
    #if (1)
            _finalColor.rgb += specCol * ggxSunSpec(N, V, specS, 0.12, vec3_splat(0.3)) * specGate;
    #endif
        _finalColor.rgb = mix(sebelumRef, _finalColor.rgb, refAktif);
        }

        if (!udw) {
            _finalColor.rgb = ssrPantul(_finalColor.rgb, wp, vec3_splat(0.0), 1.0);
        }
    }

    if (banyu) {
        vec3 f0 = vec3_splat(0.05);
        float tm = ViewPositionAndTime.w;

        float wave = ombakAir(p.xz, tm) * 0.85;

        _finalColor = vec4(0.3, 0.5, 1.0, 1.0) * 0.7 * siangd * (1.0 - hujand);
        _finalColor += vec4(0.3, 0.5, 0.7, 1.2) * 0.5 * malamd * (1.0 - hujand);
        _finalColor.rgb += vec3_splat(0.5) * 0.3 * hujand;
        _finalColor.rgb += vec3(0.1, 0.5, 1.0) * sored * (1.0 - hujand);
        _finalColor.rgb = satuR(_finalColor.rgb, 1.2) * siangd * (1.0 - goa);
        _finalColor.rgb += vec3(0.3, 0.5, 0.7) * goa;

        float gradAir = mix(0.1, 1.0, smoothstep((20.0), (100.0), lenWp));
        vec3 airMalam = mix(vec3_splat(0.1), vec3(0.1, 0.5, 1.0), gradAir);
        _finalColor.rgb += airMalam * malamd * (1.0 - hujand) * (1.0 - goa) * 0.6;

        _finalColor.a = lenWp / 15.0;
        _finalColor.a *= 1.5;

        _finalColor.rgb += wave * 0.1 * vec3(0.3, 0.5, 1.0) * 0.7 * malamd;
        _finalColor.rgb += wave * 0.1 * vec3_splat(1.0) * 0.3 * hujand;

        float rdY = normalize(wp).y;
        float rGrad = clamp(sqrt(max(1.0 - rdY * rdY, 0.0)) * 1.6, 0.1, 1.0);
        vec3 airHujan = mix(vec3_splat(0.45), vec3_splat(0.2), rGrad);
        _finalColor.rgb = mix(_finalColor.rgb, airHujan + wave * 0.03, hujand * smoothstep(0.1, 0.4, wk) * (1.0 - isudw));

        _finalColor.rgb += (wave - 0.42) * 0.5 * (0.25) * vec3(0.45, 0.7, 1.0) * siangd * (1.0 - hujand);

        _finalColor.rgb = mix(_finalColor.rgb, (vec3(0.38, 0.40, 0.43)), goa * (1.0));
        vec3 airBadan = _finalColor.rgb;

        float shadowAir = smoothstep(1.0, 0.95, uv1.y);
        shadowAir *= (1.0 - uv1.x);
        shadowAir *= (1.0 - hujand) * (1.0 - hujand) * (1.0 - hujand) * (1.0 - hujand) * (1.0 - hujand);
        shadowAir = mix(0.0, 0.65, shadowAir);
        float skyOpenAir = mix(1.0, 1.0 - smoothstep(1.0, 0.95, uv1.y), float((1)));
        float airFrK = mix(1.0, 1.0 - smoothstep(1.0, 0.95, uv1.y), float((1)));

        float rpX = 0.0;
        float rpZ = 0.0;
        float rpSpec = specGate * (1.0 - hujand) * (1.0 - shadowAir / 0.65) * airFrK;
        if (N.y > 0.5 && !udw && rpSpec > 0.0) {
            rpX = ombakAir(p.xz + vec2(0.06, 0.0), tm) * 0.85 - wave;
            rpZ = ombakAir(p.xz + vec2(0.0, 0.06), tm) * 0.85 - wave;
        }

        if (N.y > 0.5 && !udw) {
            vec3 awWn = normalize(vec3(wp.x, -wp.y, wp.z));
            float awDy = awWn.y;
            vec2 awBase = vec2((1.0) * awWn.x, (1.0) * awWn.z) / max(awWn.y, 0.02) * (1.0) + wave * 0.05;
            float awSiang = smoothstep(0.2, 0.8, wk);
            float awShd = 0.0;
            if (awSiang > 0.0 && awDy > 0.0 && hujand < 1.0) {
                awShd = awanLapis(awBase, (0.04), gl_FragCoord.xy);
            }
            float awMask = awShd * smoothstep(0.0, 0.12, awDy) * (0.3) * (1.0 - shadowAir / 0.65) * skyOpenAir * (1.0 - hujand) * awSiang;
            vec3 awHasil = mix(_finalColor.rgb, vec3_splat(1.0), awMask);
            _finalColor.rgb = mix(_finalColor.rgb, awHasil, fresnel(vec3_splat(0.4), NdotV));
        }

        _finalColor.rgb = mix(_finalColor.rgb, _finalColor.rgb * vec3(0.7, 0.82, 1.0), shadowAir * (0.6 + wave * 0.4));

        _finalColor.rgb += fresnel(f0, NdotV) * 0.7 * (1.0 - malamd) * skyOpenAir * airFrK;


#if (1)
        if (N.y > 0.5 && !udw && rpSpec > 0.0) {
            float wRx = rpX;
            float wRz = rpZ;
            vec3 Nw = normalize(vec3(-wRx, 0.06 / max((0.15), 0.001), -wRz));
            vec3 spC = ggxSunSpec(Nw, V, specS, WATER_SPEC_KASAR, f0);
            float spF = max(fresnel(vec3_splat(0.2), NdotV).x, (0.75));
            float spK = spF * specGate * (1.0 - hujand) * (1.0 - shadowAir / 0.65) * airFrK;

            vec3 sVec = specCol * spC * spK;
            float sMax = max(sVec.r, max(sVec.g, sVec.b));
            float aNew = max(_finalColor.a, saturate(sMax * (2.0)));
            _finalColor.rgb += sVec / max(aNew, 0.001);
            _finalColor.a = aNew;
        }
#endif

        vec2 sg = p.xz * 5.0 + wave * 0.15;
        vec2 sid = floor(sg);
        vec2 sfr = fract(sg) - 0.5;
        float sr = hash12(sid + 17.0);
        vec2 sof = (vec2(hash12(sid + 3.1), hash12(sid + 8.7)) - 0.5) * 0.5;
        float sdot = smoothstep(0.12, 0.0, length(sfr - sof)) * step(0.93, sr);
        float skedip = 0.5 + 0.5 * sin(tm * 2.5 + sr * 60.0);
        float starAir = sdot * skedip * malamd * (1.0 - hujand) * (1.0 - goa) * step(0.5, N.y);
        starAir *= 1.0 - smoothstep(30.0, 80.0, lenWp);
        _finalColor.rgb += vec3(0.8, 0.9, 1.0) * starAir * 1.2;
        _finalColor.a = max(_finalColor.a, starAir * 0.9);

        float uw = float(fctl.x == 0.0 && fctl.y < 0.8 && (FogColor.z > FogColor.x || FogColor.y > FogColor.x));
        if (uw > 0.5 && N.y < -0.5) {
            _finalColor.rgb = mix(_finalColor.rgb, vec3(0.1, 0.45, 0.9), 0.85);
            _finalColor.rgb += fresnel(f0, NdotV) * 0.5 * (1.0 - malamd) * airFrK;

            _finalColor.a = lenWp / 15.0 + wave * 0.05;
            _finalColor.a *= 1.5;

            vec3 snellAir = _finalColor.rgb;
            float snellDay = smoothstep(0.05, 0.4, wk);
            vec3 snellV = normalize(wp);
            float snellCos = snellV.y + wave * (0.02);
            float snellWin = smoothstep((0.661) - (0.03), (0.661) + (0.03), snellCos);
            float snellRim = smoothstep((0.03) * 3.0, 0.0, abs(snellCos - (0.661)));

            float sinW = sqrt(max(1.0 - saturate(snellCos) * saturate(snellCos), 0.0));
            float sinA = min(sinW * (1.333), 1.0);
            float cosA = sqrt(max(1.0 - sinA * sinA, 0.0));
            float sinAD = clamp(sinA + wave * (0.02), 0.0, 1.0);
            vec2 hdir = normalize(snellV.xz + vec2(0.0001, 0.0001));
            vec3 dA = vec3(hdir.x * sinA, cosA, hdir.y * sinA);
            float sGrad = clamp(pow(sinAD, (3.0)) * 1.6, 0.1, 1.0);
            vec3 cPagiS = mix(vec3(0.1, 0.5, 1.0) * 0.7, mix(vec3(0.1, 0.5, 1.0) * 0.7, vec3_splat(1.0), (0.3)), sGrad);
            vec3 cSoreS = mix(vec3(0.1, 0.5, 1.0) * 0.2, vec3(1.0, 0.8, 0.1), sGrad);
            vec3 cMalamS = mix(vec3_splat(0.1), vec3(0.1, 0.5, 1.0) * (0.45), sGrad);
            float sDay = smoothstep(0.15, 0.7, wk);
            vec3 langitS = mix(cMalamS, cPagiS, sDay);
            langitS = mix(langitS, cSoreS, saturate(sored * 2.0) * 0.7);

            vec2 cBase = dA.xz / max(dA.y, 0.02) + vec2_splat(wave * (0.02));
            float cShd = 0.0;
            if (sDay > 0.0 && dA.y > 0.0) {
                cShd = awanBerlapis(cBase, tm * 0.04);
            }
            float cMask = cShd * smoothstep(0.0, 0.12, dA.y) * sDay;
            langitS = mix(langitS, vec3_splat(1.0), cMask) * (1.0);
            langitS = mix(langitS, snellAir * (0.3 + 0.7 * snellDay), smoothstep((0.55), 1.0, sinAD) * mix((0.9), (0.6), sDay));

            vec2 stP = dA.xz * (80.0);
            vec2 stI = floor(stP);
            float stH = hashLangit(stI + vec2(7.3, 7.3));
            vec2 stO = (vec2(hashLangit(stI + vec2(3.1, 3.1)), hashLangit(stI + vec2(8.7, 8.7))) - 0.5) * 0.5;
            float stD = smoothstep(0.12, 0.0, length(fract(stP) - 0.5 - stO));
            float stKedip = 0.5 + 0.5 * sin(tm * 2.5 + stH * 60.0);
            float stM = step(1.0 - (0.07), stH) * stD * stKedip * (1.0 - snellDay) * smoothstep(0.05, 0.25, dA.y);
            langitS += vec3_splat(stM * (1.0));

            vec3 snellTir = snellAir * (0.5) * (0.3 + 0.7 * snellDay);
            _finalColor.rgb = mix(snellTir, langitS, snellWin) + vec3(0.2, 0.45, 0.6) * snellRim * 0.4 * snellDay;
            _finalColor.a = mix(0.95, 1.0, snellWin);
        }

        if (!udw) {
            vec3 ssrNd = vec3_splat(0.0);
            float ssrWx = 0.0;
            float ssrWz = 0.0;
            vec2 ssrPw = (N.y > 0.5) ? p.xz : vec2(p.x + p.z, p.y);
            float ssrW0 = ombakAir(ssrPw, tm) * 0.85;
            ssrWx = ombakAir(ssrPw + vec2(0.06, 0.0), tm) * 0.85 - ssrW0;
            ssrWz = ombakAir(ssrPw + vec2(0.0, 0.06), tm) * 0.85 - ssrW0;
            if (N.y > 0.5) {
                ssrNd = normalize(vec3(-ssrWx * SSR_OMBAK, 0.4, -ssrWz * SSR_OMBAK));
            }
#if AIR_TEMBUS
            vec4 airTb = airTembus(wp, vec2(ssrWx, ssrWz), AIR_REFRAKSI);
            float airT = airTb.a;
            float airFak = 1.0;
            float airCsK = siangd * (1.0 - hujand) * (1.0 - goa);
            vec3 airDX = dFdx(wp) * 2.0;
            vec3 airDY = dFdy(wp) * 2.0;
            if (N.y > 0.5 && airCsK > 0.01) {
                vec2 airCv = airCaustic(wp, p, airDX, airDY);
                float airCf = airCv.y * airCsK;
                airFak = 1.0 - airCf * AIR_CAUSTIC_GELAP * (1.0 - airCv.x) + airCf * AIR_CAUSTIC_TERANG * airCv.x;
            }
            vec3 airBawah = airTb.rgb * airFak * exp(-airT * AIR_SERAP);
            float airKeruh = 1.0 - exp(-airT * AIR_KERUH);
            vec3 airPantulan = (_finalColor.rgb - airBadan) * saturate(_finalColor.a);
            vec3 airHasil = mix(airBawah, airBadan, airKeruh) + airPantulan;
            float airBuih = (N.y > 0.5) ? (1.0 - smoothstep(0.0, 0.6 + 0.4 * saturate(wave), airT)) * AIR_BUIH * mix(0.35, 1.0, siangd) * (1.0 - hujand * 0.5) : 0.0;
            _finalColor.rgb = mix(airHasil, vec3(0.92, 0.97, 1.0), saturate(airBuih));
            _finalColor.a = 1.0;
#endif
            _finalColor.rgb = ssrPantul(_finalColor.rgb, wp, ssrNd, 1.0);
        }
    }

    {
        float oreGlow = oreGlowCode(oreTex.w);
        if (v_ditheringAndMaskTinting.y > 0.5) {
            oreGlow = 0.0;
        }
        if (oreGlow > 0.0) {
            float gf = glowFactor(lenKs, uv1.y, wk, malamd);
            gf = mix(gf, glowNether(gf, lenKs, FogAndDistanceControl.z), nbNW);
            _finalColor.rgb = mix(_finalColor.rgb, oreTex.rgb * (0.25), saturate(oreGlow * gf * (1.0)));
            _finalColor.rgb += glowBloom(oreTex.rgb * oreGlow * (0.85) * gf);
        }
    }
#endif

#if defined(OPAQUE)
    if (!(akhir)) {
        vec4 fgst = mix(_finalColor, mix(_finalColor, fogS * sqrt(vec4(1.1, 1.1, 1.1, 1.0)), Apa * saturate(lenKs / 100.0)), (1.0 - hujand));
        _finalColor = fgst;
        _finalColor = mix(_finalColor, mix(_finalColor, fogS * sqrt(vec4(0.8, 0.8, 0.8, 1.0)), Apa * saturate(lenKs / 20.0)), dudan);
        _finalColor = mix(_finalColor, mix(_finalColor, fogS * sqrt(vec4(0.8, 0.8, 0.8, 1.0)), Apa * saturate(lenKs / (20.0))), hujand);
        if (udw) {
            _finalColor = mix(_finalColor, vec4(udwFogCol, 1.0), udwFog(lenKs));
        }
    }
#elif defined(ALPHA_TEST)
    _finalColor = mix(_finalColor, mix(_finalColor, fogS * sqrt(vec4(1.1, 1.1, 1.1, 1.0)), Apa * saturate(length(-ks) / 100.0)), (1.0 - hujand));
    _finalColor = mix(_finalColor, mix(_finalColor, fogS * sqrt(vec4(0.8, 0.8, 0.8, 1.0)), Apa * saturate(length(-ks) / (20.0))), hujand);
    if (udw) {
        _finalColor = mix(_finalColor, vec4(udwFogCol, 1.0), udwFog(lenKs));
    }
#elif defined(TRANSPARENT)
    _finalColor = mix(_finalColor, mix(_finalColor, fogS * sqrt(vec4(1.1, 1.1, 1.1, 1.0)), Apa * saturate(length(-wp) / 100.0)), (1.0 - hujand));
    _finalColor = mix(_finalColor, mix(_finalColor, fogS * sqrt(vec4(0.8, 0.8, 0.8, 1.0)), Apa * saturate(length(-wp) / (20.0))), hujand);
#if KACA_REFRAKSI && !defined(SEASONS)
    {
        float kcLum = dot(_finalColor.rgb, vec3(0.299, 0.587, 0.114));
        vec2 kcGrad = vec2(dFdx(kcLum), dFdy(kcLum));
        vec2 kcNv = mul(u_view, vec4(N, 0.0)).xy;
        if (!banyu && !udw && _finalColor.a < 0.98) {
            vec2 kcOff = kcGrad * KACA_TEKSTUR + kcNv * ((1.0 - saturate(NdotV)) * KACA_SUDUT);
#if PORTAL_NETHER
            if (portalNeth) {
                float kcT = ViewPositionAndTime.w;
                vec2 kcSw = vec2(sin(p.y * 5.0 + p.x * 3.0 + p.z * 3.0 + kcT * 1.4), cos(p.y * 4.0 - p.x * 2.0 + p.z * 2.0 - kcT * 1.1));
                kcOff += kcSw * PORTAL_KUAT;
            }
#endif
            float kcLen = sqrt(dot(kcOff, kcOff));
            kcOff *= min(1.0, KACA_MAKS / max(kcLen, 0.000001)) / (1.0 + lenWp * 0.05);
            vec3 kcD = kacaSelisih(wp, kcOff);
            float kcW = (1.0 - _finalColor.a) / max(_finalColor.a, 0.25);
#if PORTAL_NETHER
            if (portalNeth) {
                kcW = max(kcW, PORTAL_TEMBUS);
            }
#endif
            _finalColor.rgb += kcD * kcW;
        }
    }
#endif
    if (udw) {
        _finalColor.rgb = ssrPantul(_finalColor.rgb, wp, vec3_splat(0.0), 1.0);
        _finalColor.rgb = mix(_finalColor.rgb, udwFogCol, udwFog(lenWp));
    }
#endif

#if defined(OPAQUE) || defined(ALPHA_TEST)

    if (udw && wk > 0.05) {
        float grJarak = smoothstep(1.0, (8.0), lenWp) * (1.0 - smoothstep((24.0), (48.0), lenWp));
        float grGate = grJarak * uv1.y * uwIn;
        if (grGate > 0.001) {
            float grDens = godRayFog(p, wp, gl_FragCoord.xy);
            float grBawah = smoothstep(-0.7, -0.2, N.y);
            float grA = grDens * grGate * wk * grBawah * (0.35);
            _finalColor.rgb = mix(_finalColor.rgb, vec3(0.5, 1.05, 1.2), saturate(grA));
        }
    }
#endif

    if ((0.0) > 1.5) {
        float dbgT = ViewPositionAndTime.w / 1200.0;
        _finalColor.rgb = ((0.0) > 4.5) ? vec3(fract(dbgT), mod(floor(dbgT), 8.0) / 7.0, fract(ViewPositionAndTime.w / 60.0)) : (((0.0) > 3.5) ? vec3(duskW, duskWarm, duskWk) : (((0.0) > 2.5) ? vec3_splat(FogColor.a) : FogColor.rgb));
    }

#if (0)
    {
        vec3 nbWarna = nbWastes * vec3(1.0, 0.5, 0.1) + nbCrimson * vec3(1.0, 0.0, 0.0) + nbWarped * vec3(0.5, 0.0, 1.0) + nbSoul * vec3(0.0, 1.0, 1.0) + nbBasalt * vec3(0.8, 0.8, 0.8);
        vec3 nbDbg = nbWarna;
        if ((0) == 2) nbDbg = vec3_splat(nbConf);
        if ((0) == 3) nbDbg = vec3(fctl.x, fctl.y, 0.0);
        if ((0) == 4) nbDbg = fclr.rgb;
        if ((0) == 5) nbDbg = vec3(nbLamaSoft, nbNW, nbConf);
        _finalColor.rgb = nbDbg;
    }
#endif

#if defined(OPAQUE)
    _finalColor.a = 1.0;
#endif
#if defined(OPAQUE) || defined(ALPHA_TEST)
    if (any(isnan(_finalColor.rgb)) || any(isinf(_finalColor.rgb))) {
        _finalColor.rgb = vec3_splat(0.0);
    }
#endif

    diffuse = _finalColor;
#endif

    gl_FragColor = diffuse;
#endif
}
