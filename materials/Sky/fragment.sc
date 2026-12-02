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
    if (nether) {
        float nT = smoothstep(0.0, SKY_NETHER_TINGGI, d.y);
        vec3 nSky = mix(SKY_NETHER_HORIZON, SKY_NETHER_ZENITH, nT);
        vec2 nb = d.xz / max(d.y + 0.35, 0.1);
        vec2 ni = floor(nb * 2.2 + vec2(waktu * 0.03, waktu * 0.02));
        vec2 nf = fract(nb * 2.2 + vec2(waktu * 0.03, waktu * 0.02));
        nf = nf * nf * (3.0 - 2.0 * nf);
        float nn = mix(mix(hash(ni), hash(ni + vec2(1.0, 0.0)), nf.x), mix(hash(ni + vec2(0.0, 1.0)), hash(ni + vec2(1.0, 1.0)), nf.x), nf.y);
        nSky *= 1.0 + (nn - 0.5) * SKY_NETHER_ASAP * 2.0 * nT;
        diffuse.rgb = nSky;
    }
#endif
#endif

    gl_FragColor = diffuse;
}