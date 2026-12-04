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

//langit nether (menggantikan warna langit biasa saat di nether; samakan SKY_NETHER_HORIZON dengan NETHER_FOG_WARNA di RenderChunk)
#define SKY_NETHER_AKTIF 1
#define NETHER_G_MAX 0.4   // fog nether: hijau/merah di bawah ini (nether ~0.15, senja overworld ~0.5+), supaya senja tidak dianggap nether
#define SKY_NETHER_HORIZON vec3(0.65, 0.08, 0.05)   // warna di cakrawala (harus sama dengan NETHER_FOG_WARNA)
#define SKY_NETHER_ZENITH vec3(0.28, 0.03, 0.03)    // warna di puncak langit
#define SKY_NETHER_TINGGI 0.8                       // seberapa cepat warna beralih ke puncak (makin besar = gradasi makin lambat)
#define SKY_NETHER_ASAP 0.12                        // asap/kabut tipis bergerak (0 = mati)

//langit per biome nether (samakan dengan RenderChunk: NB_* , NB_WARPED_AKTIF, dan NBG_FOG_*)
#define NETHER_BIOME_GAYA 1
#define NB_WARPED_AKTIF 1
#define SKY_NB_SOUL 1        // langit Soul Sand Valley (teal, aman dari overworld)
#define SKY_NB_BASALT 0      // langit Basalt Deltas: di pass Sky warnanya sama dengan hujan overworld, jadi mati dulu
#define SKY_NB_DEBUG 0       // 1 = layar langit jadi: R = fog start, G = fog end, B = keyakinan biome (untuk cek nilai di nether dan hujan)
#define NB_WAJIB_FOG_AWAL_NOL 1  // samakan dengan RenderChunk
#define NB_WASTES  vec3(0.200, 0.031, 0.031)
#define NB_CRIMSON vec3(0.200, 0.012, 0.012)
#define NB_WARPED  vec3(0.100, 0.016, 0.096)
#define NB_SOUL    vec3(0.106, 0.278, 0.271)
#define NB_BASALT  vec3(0.408, 0.373, 0.439)
#define NB_SIGMA 0.012
#define NB_EPS 0.0005
#define NB_CONF_A 0.06
#define NB_CONF_B 0.15
//cakrawala = warna fog biome (harus sama dengan NBG_FOG_* di RenderChunk), puncak langit = lebih gelap
#define NBG_FOG_W vec3(0.65, 0.08, 0.05)
#define NBG_FOG_C vec3(0.75, 0.05, 0.06)
#define NBG_FOG_V vec3(0.06, 0.07, 0.13)
#define NBG_FOG_S vec3(0.05, 0.17, 0.21)
#define NBG_FOG_B vec3(0.20, 0.19, 0.23)
#define NBG_ZENITH_W vec3(0.28, 0.03, 0.03)
#define NBG_ZENITH_C vec3(0.30, 0.02, 0.04)
#define NBG_ZENITH_V vec3(0.03, 0.03, 0.07)
#define NBG_ZENITH_S vec3(0.02, 0.08, 0.11)
#define NBG_ZENITH_B vec3(0.09, 0.08, 0.11)

#define AWAN_BAYER 1
#define AWAN_DITHER 0.02

float nbJarak(vec3 c, vec3 r) {
    vec3 d = c - r;
    return dot(d, d);
}

vec3 nbMix3(vec3 a, vec3 b, vec3 c, vec3 d, vec3 e, vec4 w, float wb) {
    return a * w.x + b * w.y + c * w.z + d * w.w + e * wb;
}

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
    bool nether = (fclr.r > fclr.b && fclr.r < 0.5 && fclr.b < 0.2 && fclr.g < fclr.r * NETHER_G_MAX);

    //biome nether dari warna fog (sama dengan RenderChunk)
    float nbD0 = nbJarak(fclr.rgb, NB_WASTES);
    float nbD1 = nbJarak(fclr.rgb, NB_CRIMSON);
    float nbD2 = nbJarak(fclr.rgb, NB_WARPED);
    float nbD3 = nbJarak(fclr.rgb, NB_SOUL);
    float nbD4 = nbJarak(fclr.rgb, NB_BASALT);
    float nbDmin = min(min(min(nbD0, nbD1), min(nbD2, nbD3)), nbD4);
    float nbWastes = 1.0 / (nbD0 + NB_EPS);
    float nbCrimson = 1.0 / (nbD1 + NB_EPS);
    float nbWarped = 1.0 / (nbD2 + NB_EPS);
    float nbSoul = 1.0 / (nbD3 + NB_EPS);
    float nbBasalt = 1.0 / (nbD4 + NB_EPS);
    float nbSum = nbWastes + nbCrimson + nbWarped + nbSoul + nbBasalt;
    float nbConf = 1.0 - smoothstep(NB_CONF_A, NB_CONF_B, sqrt(nbDmin));
    float nbWarpedOK = 1.0 - smoothstep(0.25, 0.45, fclr.g / max(min(fclr.r, fclr.b), 0.001));
    nbWastes = nbWastes / nbSum * nbConf;
    nbCrimson = nbCrimson / nbSum * nbConf;
    nbWarped = nbWarped / nbSum * nbConf;
    nbSoul = nbSoul / nbSum * nbConf;
    nbBasalt = nbBasalt / nbSum * nbConf;
    vec4 nbG = vec4(nbWastes + (1.0 - nbConf), nbCrimson, nbWarped, nbSoul);
    float nbGB = nbBasalt;
    float nbGerbang = (NB_WAJIB_FOG_AWAL_NOL == 0) ? 1.0 : step(FogAndDistanceControl.x, 0.00999);
    float nbLamaSoft = (1.0 - smoothstep(NETHER_G_MAX * 0.85, NETHER_G_MAX * 1.15, fclr.g / max(fclr.r, 0.0001)))
        * smoothstep(0.0, 0.02, fclr.r - fclr.b)
        * (1.0 - smoothstep(0.46, 0.5, fclr.r))
        * (1.0 - smoothstep(0.17, 0.2, fclr.b));
    float nbNW = nbLamaSoft;
#if NETHER_BIOME_GAYA
    float nbExt = nbSoul * float(SKY_NB_SOUL) + nbBasalt * float(SKY_NB_BASALT) + nbWarped * nbWarpedOK * float(NB_WARPED_AKTIF);
    nbNW = max(nbNW, smoothstep(0.3, 0.9, nbExt * nbGerbang));
#endif
    nether = nbNW > 0.5;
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

#if SKY_NETHER_AKTIF
    if (nbNW > 0.001) {
        float nT = smoothstep(0.0, SKY_NETHER_TINGGI, d.y);
#if NETHER_BIOME_GAYA
        vec3 nHor = nbMix3(NBG_FOG_W, NBG_FOG_C, NBG_FOG_V, NBG_FOG_S, NBG_FOG_B, nbG, nbGB);
        vec3 nZen = nbMix3(NBG_ZENITH_W, NBG_ZENITH_C, NBG_ZENITH_V, NBG_ZENITH_S, NBG_ZENITH_B, nbG, nbGB);
#else
        vec3 nHor = SKY_NETHER_HORIZON;
        vec3 nZen = SKY_NETHER_ZENITH;
#endif
        vec3 nSky = mix(nHor, nZen, nT);
        vec2 nb = d.xz / max(d.y + 0.35, 0.1);
        vec2 ni = floor(nb * 2.2 + vec2(waktu * 0.03, waktu * 0.02));
        vec2 nf = fract(nb * 2.2 + vec2(waktu * 0.03, waktu * 0.02));
        nf = nf * nf * (3.0 - 2.0 * nf);
        float nn = mix(mix(hash(ni), hash(ni + vec2(1.0, 0.0)), nf.x), mix(hash(ni + vec2(0.0, 1.0)), hash(ni + vec2(1.0, 1.0)), nf.x), nf.y);
        nSky *= 1.0 + (nn - 0.5) * SKY_NETHER_ASAP * 2.0 * nT;
        diffuse.rgb = mix(diffuse.rgb, nSky, nbNW);
    }
#endif
#if SKY_NB_DEBUG
    diffuse.rgb = vec3(FogAndDistanceControl.x, FogAndDistanceControl.y, nbConf);
#endif
#endif

    gl_FragColor = diffuse;
}