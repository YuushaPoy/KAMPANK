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
#define UDW_FOG_MAX   1.0
#define UDW_DENSITAS  0.09
#define UDW_WARNA     vec3(0.02, 0.42, 0.38)
#define UDW_COLOR     vec3(0.3, 1.1, 0.85)
#define UDW_SCATTER   6.0
#define UDW_TERANG    2.0
#define UDW_RG_MAX 0.5   // deteksi underwater lewat warna fog: merah/hijau di bawah ini (air ~0.15-0.33; menu/langit/dunia biasa ~0.75+)
#define UDW_Y_MAX 0.8    // FogControl.y harus di bawah ini (dipakai juga RenderChunk di deteksi air). isi 9.0 untuk mematikan
#define ACTOR_UDW_ACES 0   // 1 = tonemap ACES ekstra underwater (terrain tidak pakai)

//actor
#define ACTOR_APA 0.6
#define ACTOR_AO 1
#define ACTOR_AO_MIN 0.55
#define ACTOR_AO_MAX 0.8

//end
#define END_BRIGHT   4.0
#define END_SAT      0.7
#define END_LM_TINT  0.35
#define END_SHOULDER 0.7
#define END_DIM      0.55
#define ACTOR_NB_BASALT 0    // 1 = mob ikut gaya Basalt Deltas. Fog Basalt sama dengan abu-abu hujan, jadi hidupkan hanya kalau gerbang fog start terbukti bekerja di Actor
#define ACTOR_NB_DEBUG 0     // 1 = warna mob jadi: R = gerbang fog start (1 = nether/End/dalam air), G = kekuatan gaya nether. Di overworld R harus 0

//gaya nether per biome (nilai disalin dari RenderChunk supaya mob menyatu dengan terrain; ubah di RenderChunk lalu samakan di sini)
#define NETHER_G_MAX 0.4                 // deteksi nether lewat warna fog: hijau/merah harus di bawah ini (nether ~0.15, senja overworld ~0.5+)
#define NETHER_GELAP_MULAI 0.15          // uv cahaya blok di bawah ini = paling gelap
#define NETHER_GELAP_AKHIR 0.75          // di atas ini = tidak digelapkan
#define NETHER_TERANG 1.05               // terang keseluruhan
#define NETHER_FOG_DENSITAS 0.045        // makin besar fog makin tebal
#define NETHER_FOG_MAX 0.95              // fog maksimum
#define NETHER_FOG_LATAR_A 0.7           // jarak relatif (0..1 render distance) tempat fog mulai menyatu ke warna latar
#define NB_WASTES  vec3(0.200, 0.031, 0.031)   // Nether Wastes   #330808
#define NB_CRIMSON vec3(0.200, 0.012, 0.012)   // Crimson Forest  #330303
#define NB_WARPED  vec3(0.100, 0.016, 0.096)   // Warped Forest   (diukur dari screenshot, latar asli game)
#define NB_SOUL    vec3(0.106, 0.278, 0.271)   // Soul Sand Valley #1B4745
#define NB_BASALT  vec3(0.408, 0.373, 0.439)   // Basalt Deltas   #685F70
#define NB_EPS 0.0005        // pembobotan biome = 1 / (jarak warna^2 + NB_EPS). Makin kecil = makin tegas di tengah biome, makin besar = transisi makin lebar
#define NB_CONF_A 0.06       // jarak warna fog ke biome terdekat: di bawah ini = yakin nether
#define NB_CONF_B 0.15       // di atas ini = bukan nether (tidak mirip biome mana pun)
#define NETHER_BIOME_GAYA 1
#define NB_WARPED_AKTIF 1    // 1 = Warped Forest ikut dianggap nether (dibedakan dari End lewat rasio hijau terhadap merah/biru). Kalau End jadi aneh, set 0
#define NETHER_LONGGAR 0      // di Actor mati dulu (gerbang fog start belum terbukti di pass ini). Nyalakan 1 setelah tes ACTOR_NB_DEBUG
#define NETHER_LONGGAR_G 0.6  // batas hijau/merah untuk mode longgar (NETHER_G_MAX = 0.4 untuk mode ketat)
#define NBG_TINT_W vec3(1.35, 0.55, 0.45)
#define NBG_TINT_C vec3(1.28, 0.58, 0.52)
#define NBG_TINT_V vec3(0.78, 1.00, 1.08)
#define NBG_TINT_S vec3(0.72, 0.96, 1.08)
#define NBG_TINT_B vec3(0.98, 0.95, 1.02)
#define NBG_SAT_W 0.35
#define NBG_SAT_C 0.55
#define NBG_SAT_V 0.72
#define NBG_SAT_S 0.66
#define NBG_SAT_B 0.50
#define NBG_GELAP_W 0.35
#define NBG_GELAP_C 0.35
#define NBG_GELAP_V 0.40
#define NBG_GELAP_S 0.22
#define NBG_GELAP_B 0.30
#define NBG_CAHAYA_W vec3(1.00, 0.45, 0.15)
#define NBG_CAHAYA_C vec3(1.00, 0.30, 0.12)
#define NBG_CAHAYA_V vec3(0.18, 0.60, 0.55)
#define NBG_CAHAYA_S vec3(0.12, 0.50, 0.72)
#define NBG_CAHAYA_B vec3(1.00, 0.55, 0.25)
#define NBG_TERANG_W 1.08
#define NBG_TERANG_C 1.08
#define NBG_TERANG_V 0.84
#define NBG_TERANG_S 0.88
#define NBG_TERANG_B 0.88
#define NBG_FOG_W vec3(0.65, 0.08, 0.05)
#define NBG_FOG_C vec3(0.75, 0.05, 0.06)
#define NBG_FOG_V vec3(0.06, 0.07, 0.13)
#define NBG_FOG_S vec3(0.05, 0.17, 0.21)
#define NBG_FOG_B vec3(0.20, 0.19, 0.23)
#define NBG_FOGD_W 1.0
#define NBG_FARBLEND_W 0.0
#define NBG_FARBLEND_C 0.0
#define NBG_FARBLEND_V 1.0
#define NBG_FARBLEND_S 1.0
#define NBG_FARBLEND_B 1.0
#define NBG_FOGD_C 0.85
#define NBG_FOGD_V 0.70
#define NBG_FOGD_S 0.90
#define NBG_FOGD_B 1.00

highp float endFogAmt(highp vec4 f) {
    highp float ungu = smoothstep(0.0, 0.012, min(f.r, f.b) - f.g);
    highp float gelap = 1.0 - smoothstep(0.05, 0.14, max(f.r, max(f.g, f.b)));
    highp float hasil = ungu * gelap;
#if NB_WARPED_AKTIF
    //Warped Forest: ungu gelap seperti End, tapi hijaunya jauh lebih kecil daripada merah/biru. Jangan dianggap End.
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
//deteksi underwater: FogControl.x saja bocor ke menu/inventory/pause, jadi diperketat dengan warna fog (air = hijau-biru, merah kecil)
bool actorDeteksiUdw(highp vec4 fctl, highp vec4 fclr, bool akhir) {
    return (fctl.x < 0.01) && (fctl.y < UDW_Y_MAX) && !akhir
        && (fclr.r < fclr.g * UDW_RG_MAX) && (fclr.b > fclr.g) && (fclr.r < 0.35);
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
    highp float endK = (fctl.x < 0.01) ? END_DIM : 1.0;
    bool nether = (fclr.r > fclr.b && fclr.r < 0.5 && fclr.b < 0.2);

    //AO
#if ACTOR_AO
    highp float lumAo = dot(vLight.xyz, vec3_splat(0.3333));
    c *= mix(mix(ACTOR_AO_MIN, ACTOR_AO_MAX, smoothstep(0.3, 0.7, lumAo)), ACTOR_AO_MAX, endF);
#endif

    //dirlight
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

    //coloring, saturation and tonemapping
    if (!akhir) {
        c *= vec3_splat(1.7);
        c = actorSaturation(c, 1.2);
        if (!udw) {
            c *= ACES(c);
        }
        c = Tm(c);
    }

    //end
    if (akhir) {
        highp vec3 ec = c * END_BRIGHT * endK;
        ec = actorSaturation(ec, END_SAT);
        highp vec3 eo = max(ec - vec3_splat(END_SHOULDER), vec3_splat(0.0));
        highp float ek = 1.0 - END_SHOULDER;
        ec = min(ec, vec3_splat(END_SHOULDER)) + ek * (vec3_splat(1.0) - exp(-eo / ek));
        highp float drl = max(-N.x, -N.z);
        ec *= mix(vec3_splat(0.85), vec3_splat(0.65), drl);
        c = mix(c, ec, endF);
    }

    //underwater (kabut dihitung di actorUdwFog supaya sama dengan terrain)
    if (udw) {
        c *= UDW_COLOR;
#if ACTOR_UDW_ACES
        c *= ACES(c);
#endif
    }

    //nether
#if NETHER_BIOME_GAYA
    {
        //deteksi biome dari warna fog (sama dengan RenderChunk)
        highp vec3 nbC = fclr.rgb;
        highp float nbD0 = nbJarak(nbC, NB_WASTES);
        highp float nbD1 = nbJarak(nbC, NB_CRIMSON);
        highp float nbD2 = nbJarak(nbC, NB_WARPED);
        highp float nbD3 = nbJarak(nbC, NB_SOUL);
        highp float nbD4 = nbJarak(nbC, NB_BASALT);
        highp float nbDmin = min(min(min(nbD0, nbD1), min(nbD2, nbD3)), nbD4);
        highp float nbW0 = 1.0 / (nbD0 + NB_EPS);
        highp float nbW1 = 1.0 / (nbD1 + NB_EPS);
        highp float nbW2 = 1.0 / (nbD2 + NB_EPS);
        highp float nbW3 = 1.0 / (nbD3 + NB_EPS);
        highp float nbW4 = 1.0 / (nbD4 + NB_EPS);
        highp float nbSum = nbW0 + nbW1 + nbW2 + nbW3 + nbW4;
        highp float nbConf = 1.0 - smoothstep(NB_CONF_A, NB_CONF_B, sqrt(nbDmin));
        highp float nbWarpedOK = 1.0 - smoothstep(0.25, 0.45, fclr.g / max(min(fclr.r, fclr.b), 0.001));
        nbW0 = nbW0 / nbSum * nbConf;
        nbW1 = nbW1 / nbSum * nbConf;
        nbW2 = nbW2 / nbSum * nbConf;
        nbW3 = nbW3 / nbSum * nbConf;
        nbW4 = nbW4 / nbSum * nbConf;
        highp float nbGerbang = step(fctl.x, 0.00999);
#if NETHER_LONGGAR
        highp float nbLimG = mix(NETHER_G_MAX, NETHER_LONGGAR_G, nbGerbang);
#else
        highp float nbLimG = NETHER_G_MAX;
#endif
        highp float nbLamaSoft = (1.0 - smoothstep(nbLimG * 0.85, nbLimG * 1.15, fclr.g / max(fclr.r, 0.0001)))
            * smoothstep(0.0, 0.02, fclr.r - fclr.b)
            * (1.0 - smoothstep(0.46, 0.5, fclr.r))
            * (1.0 - smoothstep(0.17, 0.2, fclr.b));
        highp float nbNW = max(nbLamaSoft, smoothstep(0.3, 0.9, (nbW3 + nbW4 * float(ACTOR_NB_BASALT) + nbW2 * nbWarpedOK * float(NB_WARPED_AKTIF)) * nbGerbang));
        if (nbNW > 0.001) {
            highp vec4 nbG = vec4(nbW0 + (1.0 - nbConf), nbW1, nbW2, nbW3);
            highp float nbGB = nbW4;
            highp vec3 nTint = nbMix3(NBG_TINT_W, NBG_TINT_C, NBG_TINT_V, NBG_TINT_S, NBG_TINT_B, nbG, nbGB);
            highp float nSat = nbMix1(NBG_SAT_W, NBG_SAT_C, NBG_SAT_V, NBG_SAT_S, NBG_SAT_B, nbG, nbGB);
            highp float nGelap = nbMix1(NBG_GELAP_W, NBG_GELAP_C, NBG_GELAP_V, NBG_GELAP_S, NBG_GELAP_B, nbG, nbGB);
            highp float nTerang = nbMix1(NBG_TERANG_W, NBG_TERANG_C, NBG_TERANG_V, NBG_TERANG_S, NBG_TERANG_B, nbG, nbGB);
            highp vec3 nFogWarna = nbMix3(NBG_FOG_W, NBG_FOG_C, NBG_FOG_V, NBG_FOG_S, NBG_FOG_B, nbG, nbGB);
            highp float nFogD = nbMix1(NBG_FOGD_W, NBG_FOGD_C, NBG_FOGD_V, NBG_FOGD_S, NBG_FOGD_B, nbG, nbGB);
            highp float nFarK = nbMix1(NBG_FARBLEND_W, NBG_FARBLEND_C, NBG_FARBLEND_V, NBG_FARBLEND_S, NBG_FARBLEND_B, nbG, nbGB);
            highp vec3 nBefore = c;
            highp float nL = dot(c, vec3(0.299, 0.587, 0.114));
            highp vec3 nCol = mix(vec3_splat(nL) * nTint, c * nTint, nSat);
            highp float nLight = smoothstep(NETHER_GELAP_MULAI, NETHER_GELAP_AKHIR, dot(vLight.xyz, vec3_splat(0.3333)));
            nCol *= mix(nGelap, 1.0, nLight);
            nCol = Tm(nCol) * NETHER_TERANG * nTerang;
            highp float nLen = length(-ks);
            highp float nDist = nLen / max(fctl.z, 1.0);
            highp vec3 nFogCol = mix(nFogWarna, fclr.rgb, smoothstep(NETHER_FOG_LATAR_A, 1.0, nDist) * nFarK);
            highp float nFog = (1.0 - exp(-nLen * NETHER_FOG_DENSITAS * nFogD)) * NETHER_FOG_MAX;
            c = mix(nBefore, mix(nCol, nFogCol, clamp(nFog, 0.0, 1.0)), nbNW);
        }
#if ACTOR_NB_DEBUG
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
    highp vec3 fogCol = UDW_WARNA * (0.05 + udwDay * 0.2) * UDW_TERANG;
    fogCol *= 1.0 + UDW_SCATTER * hg * udwDay;
    highp float d = length(-vClip.xyz);
    return mix(c, fogCol, UDW_FOG_MAX * (1.0 - exp(-d * UDW_DENSITAS)));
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
    highp vec3 h = mix(c, vFog.xyz * sqrt(vec3_splat(1.1)), ACTOR_APA * clamp(length(-ks) / 100.0, 0.0, 1.0));
    return mix(mix(c, h, 1.0 - hujand), c, endFogAmt(vFog));
}

//light
highp vec4 actorLight(highp vec4 vLight, highp vec4 vFog) {
    highp vec4 l = vLight;
    if (FogControl.z >= 1.0) {
        highp float ll = dot(l.xyz, vec3(0.2125, 0.7154, 0.0721));
        l.xyz = mix(l.xyz, mix(vec3_splat(ll), l.xyz, END_LM_TINT), endFogAmt(vFog));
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
