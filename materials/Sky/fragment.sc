$input v_color0, v_texcoord0, v_worldPos, fclr, p, waktu

#include <bgfx_shader.sh>

uniform vec4 FogAndDistanceControl;

float hash(vec2 q) {
    return fract(sin(dot(q, vec2(127.1, 311.7))) * 43758.5453);
}

//Bayer dithering
float bayer2(vec2 a) {
    a = floor(a);
    return fract(a.x / 2.0 + a.y * a.y * 0.75);
}
float bayer4(vec2 a) {
    return bayer2(0.5 * a) * 0.25 + bayer2(a);
}
float bayer8(vec2 a) {
    return bayer4(0.5 * a) * 0.25 + bayer2(a);
}

#define UDW_WARNA vec3(0.02, 0.42, 0.38)
#define UDW_SCATTER 6.0
#define UDW_TERANG 2.0
#define UDW_RG_MAX 0.5   // fog underwater: merah/hijau di bawah ini (air ~0.15-0.33, langit malam/siang di luar air ~0.76-0.81)

//MATAHARI + BULAN PALSU (digambar di sini supaya di belakang awan)
//jalur harian persis rumus SunMoon/vertex.sc (orbit 45 derajat, naik ke atas kepala). Fungsi yang sama dipakai RenderChunk (sunMoonDir) supaya pantulan sinkron
#define FAKE_SUN_AKTIF 1
#define FAKE_SUN_TETAP 0         // 1 = matahari diam di FAKE_SUN_ARAH (untuk tes posisi), 0 = ikut jalur harian
#define FAKE_SUN_ARAH vec3(0.7071, 0.35, -0.7071)
#define FAKE_WAKTU_GESER 0.0     // HARUS sama dengan SPEC_SUN_WAKTU_GESER di RenderChunk. 0..1 = satu hari penuh
#define FAKE_ORBIT 0.7853982     // sama dengan ORBIT_PUTAR di SunMoon
#define FAKE_NAIK_MULAI 0.2      // sama dengan SUN_NAIK_MULAI
#define FAKE_NAIK_SELESAI 0.55   // sama dengan SUN_NAIK_SELESAI
#define FAKE_PUNCAK 1.0          // sama dengan SUN_PUNCAK
#define FAKE_GATE_FOG 0          // 1 = sembunyikan saat hujan/malam menurut warna fog. 0 = murni mengikuti posisi
#define FAKE_SUN_WARNA vec3(1.0, 0.95, 0.7)
#define FAKE_SUN_INTI 0.14       // setengah diagonal belah ketupat (satuan tan sudut)
#define FAKE_SUN_GLOW 0.5
#define FAKE_SUN_GLOW_LEBAR 14.0
#define FAKE_BULAN_AKTIF 1
#define FAKE_BULAN_WARNA vec3(0.80, 0.88, 1.0)
#define FAKE_BULAN_INTI 0.09     // setengah sisi kotak bulan (satuan tan sudut)
#define FAKE_BULAN_GLOW 0.15

vec3 sunMoonDir(float tm) {
    float ph = 6.2831853 * fract(tm / 1200.0 + FAKE_WAKTU_GESER);
    vec3 cd = vec3(cos(ph), sin(ph), 0.0);
    float oSin = sin(FAKE_ORBIT);
    float oCos = cos(FAKE_ORBIT);
    cd.xz = vec2(oCos * cd.x + oSin * cd.z, -oSin * cd.x + oCos * cd.z);
    float eNaik = smoothstep(FAKE_NAIK_MULAI, FAKE_NAIK_SELESAI, cd.y);
    float e2 = mix(cd.y, FAKE_PUNCAK, eNaik);
    vec2 hz = cd.xz;
    float hzLen = length(hz);
    hz = (hzLen > 0.0001) ? hz / hzLen : vec2(1.0, 0.0);
    float c2 = sqrt(max(1.0 - e2 * e2, 0.0));
    return vec3(hz.x * c2, e2, hz.y * c2);
}

#define AWAN_BAYER 1
#define AWAN_DITHER 0.02

void main() {
    vec4 diffuse = v_color0;

#if !defined(INSTANCING)
    //deteksi waktu dan cuaca
    float day = pow(max(min(1.0 - fclr.r * 1.2, 1.0), 0.0), 0.4);
    float night = pow(max(min(1.0 - fclr.r * 1.5, 1.0), 0.0), 1.2);
    highp float dusk = clamp(fclr.r - fclr.g, 0.0, 0.5) * 2.0;

    vec2 rf = vec2(0.5 + 20.0 / FogAndDistanceControl.z, 1.0);
    vec2 rt = clamp((FogAndDistanceControl.xy - rf) / (vec2(0.23, 0.7) - rf), 0.0, 1.0);
    float rk = rt.x * rt.y;
    float rain = rk * rk * (3.0 - 2.0 * rk);
    rain *= step(0.01, FogAndDistanceControl.x);

    float grad = clamp(length(p.xz) * 1.6, 0.1, 1.0);

    //deteksi
    float fogSat = max(fclr.r, max(fclr.g, fclr.b)) - min(fclr.r, min(fclr.g, fclr.b));
    float fogLum = dot(fclr.rgb, vec3_splat(0.333));
    float skySat = max(v_color0.r, max(v_color0.g, v_color0.b)) - min(v_color0.r, min(v_color0.g, v_color0.b));
    float skyGray = 1.0 - smoothstep(0.05, 0.2, skySat);
    float rainGray = (1.0 - smoothstep(0.05, 0.2, fogSat)) * smoothstep(0.15, 0.4, fogLum) * skyGray;
    float nS = smoothstep(0.3, 0.6, night);
    float rS = smoothstep(0.1, 0.4, max(rain, rainGray)) * (1.0 - nS);
    float duS = smoothstep(0.2, 0.6, dusk) * (1.0 - rS) * (1.0 - nS);
    float pS = smoothstep(0.3, 0.6, day) * (1.0 - rS) * (1.0 - duS) * (1.0 - nS);

    //warna langit
    vec4 cPagi = mix(vec4(0.1, 0.5, 1.0, 1.0) * 0.7, vec4_splat(1.0), grad);
    vec4 cSore = mix(vec4(0.1, 0.5, 1.0, 1.0) * 0.2, vec4(1.0, 0.8, 0.1, 1.0), grad);
    vec4 cHujan = mix(vec4(0.3, 0.3, 0.3, 1.0) * 1.5, vec4(0.2, 0.2, 0.2, 1.0), grad);
    vec4 cMalam = mix(vec4(0.1, 0.1, 0.1, 1.0), vec4(0.1, 0.5, 1.0, 1.0), grad);
    diffuse = (cPagi * (pS + 0.0001) + cSore * duS + cHujan * rS + cMalam * nS) / (pS + 0.0001 + duS + rS + nS);

    //AWAN
    vec3 d = normalize(v_worldPos);

#if FAKE_SUN_AKTIF
    {
#if FAKE_GATE_FOG
        float sunVis = (1.0 - rS) * (1.0 - nS);
#else
        float sunVis = 1.0;
#endif
#if FAKE_SUN_TETAP
        vec3 S = normalize(FAKE_SUN_ARAH);
#else
        vec3 S = sunMoonDir(waktu);
#endif
        float dd = dot(d, S);
        if (dd > 0.05) {
            vec3 ax = cross(S, vec3(0.0, 1.0, 0.0));
            float axL = length(ax);
            ax = (axL > 0.0001) ? ax / axL : vec3(1.0, 0.0, 0.0);
            vec3 vv = cross(S, ax);
            vec2 q = vec2(dot(d, ax), dot(d, vv)) / dd;
            float diam = abs(q.x) + abs(q.y);
            float core = 1.0 - smoothstep(FAKE_SUN_INTI - 0.01, FAKE_SUN_INTI, diam);
            float glow = exp(-dot(q, q) * FAKE_SUN_GLOW_LEBAR) * FAKE_SUN_GLOW;
            diffuse.rgb += FAKE_SUN_WARNA * (core + glow) * sunVis;
        }
#if FAKE_BULAN_AKTIF
        vec3 M = sunMoonDir(waktu + 600.0);
        float md = dot(d, M);
        if (md > 0.05) {
            vec3 max_ = cross(M, vec3(0.0, 1.0, 0.0));
            float maxL = length(max_);
            max_ = (maxL > 0.0001) ? max_ / maxL : vec3(1.0, 0.0, 0.0);
            vec3 mvv = cross(M, max_);
            vec2 mq = vec2(dot(d, max_), dot(d, mvv)) / md;
            float msq = max(abs(mq.x), abs(mq.y));
            float mcore = 1.0 - smoothstep(FAKE_BULAN_INTI - 0.01, FAKE_BULAN_INTI, msq);
            float mglow = exp(-dot(mq, mq) * 30.0) * FAKE_BULAN_GLOW;
            diffuse.rgb += FAKE_BULAN_WARNA * (mcore + mglow) * sunVis;
        }
#endif
    }
#endif
    vec2 base = d.xz / max(d.y, 0.02);
#if AWAN_BAYER
    float dh = bayer8(gl_FragCoord.xy);
#else
    float dh = hash(base * 999.0);
#endif

    float shd = 0.0;
    float mm = 1.0;
    float sc = 1.4;
    for (int i = 0; i < 12; i++) {
        sc /= 1.009;
        mm *= 0.96;
        float awan = step(0.88, hash(floor(base * sc + vec2_splat(dh * AWAN_DITHER + waktu * 0.04))));
        shd = mix(shd, mm, awan);
    }
    float awanMask = shd * smoothstep(0.0, 0.12, d.y) * (1.0 - rS) * (1.0 - nS);
    diffuse.rgb = mix(diffuse.rgb, vec3_splat(1.0), awanMask);

    //underwater
    bool nether = (fclr.r > fclr.b && fclr.r < 0.5 && fclr.b < 0.2);
    bool udw = (FogAndDistanceControl.x < 0.01) && (fclr.r < fclr.g * UDW_RG_MAX) && (fclr.b > fclr.g) && (fclr.r < 0.35);
    if (!(nether)) {
        if (udw) {
            float udwDay = smoothstep(0.03, 0.25, dot(fclr.rgb, vec3_splat(0.333)));
            float udwHg = 0.64 / (12.566 * pow(max(1.36 - 1.2 * d.y, 0.01), 1.5));
            vec3 udwFogCol = UDW_WARNA * (0.05 + udwDay * 0.2) * UDW_TERANG;
            udwFogCol *= 1.0 + UDW_SCATTER * udwHg * udwDay;
            diffuse.rgb = udwFogCol;
        }
    }
#endif

    gl_FragColor = diffuse;
}
