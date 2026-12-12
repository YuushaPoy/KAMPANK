$input v_clipPosition, v_worldPosition, v_color0, v_ditheringAndMaskTinting, v_fog, v_lightmapUV, v_texcoord0, v_worldPos, p

#include <bgfx_shader.sh>
#include <MinecraftRenderer.Materials/DitherUtil.dragonh>

uniform vec4 FogColor;
uniform vec4 FogAndDistanceControl;

//fog bawah air
#define UDW_FOG_MAX   1.0
#define METAL_GAIN 2.5  // pengali kekuatan metal blok sheet (1.0 = asli). naikkan kalau terlalu lemah
#define METAL_SHADOW_KUAT 1.0  // 1.0 = metal mati total di bayangan (asli), 0.0 = bayangan tidak mematikan metal
#define METAL_DEBUG 4  // DIAGNOSTIC: SSR projection and sampled screen-buffer color
#define SHEET_AKTIF 1   // 0 = matikan seluruh blok sheet (tes bisect)
#define SHEET_PENANDA 249
#define SHEET_PX 32.0
#define SHEET_ATLAS vec2(0.0, 0.0)
//normalmap metalic
#define NORMALMAP_KUAT 0.25
//relief normalmap: shading terang-gelap supaya permukaan terlihat timbul/cekung (tidak mengubah arah refleksi)
#define NORMALMAP_RELIEF_KUAT 5.0   // seberapa miring normal untuk shading (naikkan = tonjolan makin tajam)
#define NORMALMAP_RELIEF_SHADE 0.0  // kontras terang-gelap dari cahaya palsu (0.0 = mati). relief sekarang dari pantulan langit/awan, lihat NORMALMAP_REFL_KUAT
#define NORMALMAP_REFL_KUAT 1.5     // seberapa miring normal untuk pantulan langit (timbul/cekung terlihat dari pantulannya). 0 = rata
#define NORMALMAP_AWAN_FAKTOR 0.3   // distorsi pantulan AWAN = REFL_KUAT x angka ini (kecil = awan lebih utuh, tidak pecah-pecah)
#define NORMALMAP_REFL_GELAP 0.5    // pantulan langit di bagian cekung dibuat lebih gelap sebanyak ini (0 = mati)
#define NORMALMAP_REFL_GELAP_CAHAYA 2.0  // seberapa besar sisi yang menjauh dari arah cahaya (NORMALMAP_RELIEF_ARAH) dianggap cekung/gelap. Penting di lantai datar (0 = hanya dari pantulan langit)
#define NORMALMAP_RELIEF_ARAH vec3(0.4, 0.8, 0.45)  // arah cahaya palsu; ubah kalau timbul/cekungnya terbalik
//specular matahari persegi (pantulan matahari ala Minecraft di metal, kaca, es, air)
//nether (gaya crimson: merah, fog tebal, cahaya hangat)
#define NETHER_G_MAX 0.4                 // deteksi nether lewat warna fog: hijau/merah harus di bawah ini (nether ~0.15, senja overworld ~0.5+)
#define NETHER_GAYA_BARU 1               // 0 = pakai gaya nether lama
#define NETHER_TINT vec3(1.35, 0.55, 0.45)   // warna dominan
#define NETHER_SATURASI 0.35             // 0 = semua jadi satu warna, 1 = warna asli texture
#define NETHER_GELAP 0.35                // kegelapan area tanpa cahaya blok (1 = tidak digelapkan)
#define NETHER_GELAP_MULAI 0.15          // uv cahaya blok di bawah ini = paling gelap
#define NETHER_GELAP_AKHIR 0.75          // di atas ini = tidak digelapkan
#define NETHER_CAHAYA_WARNA vec3(1.0, 0.45, 0.15)
#define NETHER_CAHAYA_POW 7.0            // makin besar, cahaya makin terpusat dekat sumber
#define NETHER_CAHAYA_KUAT 0.9           // terang cahaya hangat dari sumber
#define NETHER_TERANG 1.05               // terang keseluruhan
#define NETHER_FOG_PENGALI vec3(2.6, 1.8, 1.8)  // fog dekat = warna fog game x ini (supaya lebih terang dan merah)
#define NETHER_FOG_DENSITAS 0.045        // makin besar fog makin tebal
#define NETHER_FOG_MAX 0.95              // fog maksimum
#define NETHER_FOG_LATAR_A 0.7           // jarak relatif (0..1 render distance) tempat fog mulai menyatu ke warna latar
#define NETHER_FOG_PAKAI_KONSTAN 1       // 1 = fog pakai NETHER_FOG_WARNA (cocok dengan langit nether di Sky), 0 = menyatu ke warna fog game
#define NETHER_FOG_WARNA vec3(0.65, 0.08, 0.05)  // harus sama dengan SKY_NETHER_HORIZON di Sky
//deteksi biome nether lewat warna fog (fog game berpindah mulus antar biome, jadi dihitung bobot 0..1 per biome)
#define NB_WASTES  vec3(0.200, 0.031, 0.031)   // Nether Wastes   #330808
#define NB_CRIMSON vec3(0.200, 0.012, 0.012)   // Crimson Forest  #330303
#define NB_WARPED  vec3(0.100, 0.016, 0.096)   // Warped Forest   (diukur dari screenshot, latar asli game)
#define NB_SOUL    vec3(0.106, 0.278, 0.271)   // Soul Sand Valley #1B4745
#define NB_BASALT  vec3(0.408, 0.373, 0.439)   // Basalt Deltas   #685F70
#define NB_SIGMA 0.012
#define NB_EPS 0.0005        // pembobotan biome = 1 / (jarak warna^2 + NB_EPS). Makin kecil = makin tegas di tengah biome, makin besar = transisi makin lebar
#define NB_CONF_A 0.06       // jarak warna fog ke biome terdekat: di bawah ini = yakin nether
#define NB_CONF_B 0.15       // di atas ini = bukan nether (tidak mirip biome mana pun)
#define NB_KONTROL_AKTIF 0   // 1 = tambah syarat fog control: fctl.y harus di antara NB_FOG_END_MIN dan NB_FOG_END_MAX
#define NB_FOG_END_MIN 0.0
#define NB_FOG_END_MAX 1.0
#define NETHER_BIOME_DEBUG 0 // 0=mati, 1=warna biome terdeteksi (oranye=wastes, merah=crimson, ungu=warped, cyan=soul, abu=basalt), 2=keyakinan (putih=yakin), 3=fog control (R=start, G=end), 4=warna fog persis seperti dibaca shader, 5=status (R=deteksi lama nether, G=deteksi baru, B=keyakinan)

//gaya per biome nether (campuran berbobot dari deteksi biome). 0 = pakai satu gaya nether untuk semua biome
#define NETHER_BIOME_GAYA 1
#define NB_WARPED_AKTIF 1    // 1 = Warped Forest ikut dianggap nether (dibedakan dari End lewat rasio hijau terhadap merah/biru). Kalau End jadi aneh, set 0
#define REF_TERTUTUP_HILANG 1 // 1 = refleksi langit dan awan di pass ALPHA_TEST dan TRANSPARENT hilang penuh kalau tertutup (di bawah bayangan, atap, di dalam ruangan). 0 = perilaku lama
#define AIR_FRESNEL_GOA_HILANG 1 // 1 = fresnel air (tambahan terang langit, kilau matahari, dan fresnel dari bawah air) hilang di dalam goa / tertutup. 0 = selalu ada
#define NB_SUMBER_ASLI 0.6   // 0..1: sumber cahaya (lava, glowstone, shroomlight) mempertahankan warna aslinya, tidak diwarnai tint biome (0 = ikut diwarnai)
#define NETHER_LONGGAR 1      // 1 = fog kemerahan yang sedikit di luar batas NETHER_G_MAX tetap dianggap nether, asal fog start = 0 (nether/End/dalam air, bukan overworld)
#define NETHER_LONGGAR_G 0.6  // batas hijau/merah untuk mode longgar (NETHER_G_MAX = 0.4 untuk mode ketat)
#define NB_WAJIB_FOG_AWAL_NOL 1  // 1 = soul/basalt/warped hanya dianggap nether kalau fog start = 0 (ciri nether/End/dalam air; hujan di overworld tidak). Kalau gaya biome tidak muncul di nether, coba 0
//urutan: W = Nether Wastes, C = Crimson Forest, V = Warped Forest, S = Soul Sand Valley, B = Basalt Deltas
//coloring: warna dominan dan saturasi (0 = semua senada, 1 = warna asli texture)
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
//light: kegelapan area tanpa cahaya blok (1 = tidak digelapkan) dan warna cahaya dari sumber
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
//terang akhir per biome (1.0 = sama dengan NETHER_TERANG). Turunkan kalau biome terasa over bright, naikkan kalau terlalu gelap
#define NBG_TERANG_W 1.08
#define NBG_TERANG_C 1.08
#define NBG_TERANG_V 0.84
#define NBG_TERANG_S 0.88
#define NBG_TERANG_B 0.88
//fog: warna dan pengali ketebalan (HARUS sama dengan NBG_FOG_* di Sky supaya cakrawala menyatu)
#define NBG_FOG_W vec3(0.65, 0.08, 0.05)
#define NBG_FOG_C vec3(0.75, 0.05, 0.06)
#define NBG_FOG_V vec3(0.06, 0.07, 0.13)
#define NBG_FOG_S vec3(0.05, 0.17, 0.21)
#define NBG_FOG_B vec3(0.20, 0.19, 0.23)
#define NBG_FOGD_W 1.0
//seberapa jauh fog menyatu ke warna latar asli game di kejauhan (0 = tetap warna konstan biome seperti sebelumnya, 1 = penuh)
#define NBG_FARBLEND_W 0.0
#define NBG_FARBLEND_C 0.0
#define NBG_FARBLEND_V 1.0
#define NBG_FARBLEND_S 1.0
#define NBG_FARBLEND_B 1.0
#define NBG_FOGD_C 0.85
#define NBG_FOGD_V 0.70
#define NBG_FOGD_S 0.90
#define NBG_FOGD_B 1.00
#define SPEC_SUN_AKTIF 1            // 0 = matikan
#define SPEC_SUN_KUAT 0.3            // terang/opasitas pantulan matahari (makin kecil makin transparan)
#define SPEC_SUN_TEX 0              // 1 = bentuk dari texture sun.png (tertanam di kode), 0 = bentuk polos (belah ketupat)
#define SPEC_SUN_BELAH_KETUPAT 1    // 1 = belah ketupat (persegi diputar 45 derajat, seperti matahari di langit), 0 = persegi lurus
#define SPEC_SUN_BULAT 1.5          // kebulatan sudut belah ketupat: 1.0 = runcing, 1.5 = agak melengkung, 2.0 = lingkaran
#define SPEC_SUN_UKURAN 0.06        // setengah lebar SELURUH texture matahari (inti = 1/4-nya). 0.3 = ukuran matahari vanilla
#define SPEC_FR_MIN 0.75            // batas bawah fresnel untuk specular, supaya ukuran/terang tidak mengecil saat melihat dari atas (0 = ikut fresnel asli)
#define SPEC_AIR_ALFA 2.0           // seberapa cepat specular di air membuat air jadi tidak transparan di area kilatnya (supaya kilat tidak melebar saat air makin buram dari jauh)
#define SPEC_SUN_GLOW 1.0           // terang glow redup di sekeliling inti (0 = tanpa glow)
#define SPEC_SUN_LEMBUT 0.45         // kelembutan tepi (0 = tajam)
#define SPEC_SUN_DUNIA 1            // 1 = ukuran specular tetap di dunia seperti refleksi awan (tidak melebar saat terbang naik), 0 = ukuran sudut tetap (melebar saat menjauh)
#define SPEC_SUN_JARAK_REF 10.0     // jarak (blok) di mana ukuran = SPEC_SUN_UKURAN. makin dekat makin besar di layar, makin jauh makin kecil
#define AIR_GOA_ABU 1.0              // seberapa abu-abu air di dalam gua (0 = warna biru asli, 1 = penuh abu-abu)
#define AIR_GOA_WARNA vec3(0.38, 0.40, 0.43)  // warna abu-abu air di dalam gua
#define SPEC_SUN_SISI_A 0.05        // duskW di bawah ini: matahari dikunci tepat di atas kepala (posisi tetap seperti refleksi awan)
#define SPEC_SUN_SISI_B 0.3         // duskW di atas ini: matahari sepenuhnya di sisi timur/barat
#define SPEC_SUN_TINGGI 0.85        // ketinggian matahari siang (komponen y, 0..1)
#define SPEC_SUN_RENDAH 0.12        // ketinggian matahari saat fajar/senja
#define SPEC_SUN_MANUAL vec3(0.0, 0.0, 0.0)  // isi arah matahari sendiri (mis. vec3(0.5,0.7,-0.5)); (0,0,0) = otomatis
#define SPEC_AIR_RIPPLE 0.15        // seberapa bergelombang pantulan di air
#define NORMALMAP_FLIP vec2(1.0, 1.0)
#define NORMALMAP_SLICE vec2(0.5, 0.0)
#define NORMALMAP_TBN 0
#define NORMALMAP_SKY_KUAT 0.25
#define METAL_MIN 0.02
#define SNELL_SUDUT 0.661
#define SNELL_LEMBUT 0.03
#define SNELL_DISTORSI 0.02
#define SNELL_INDEKS 1.333
#define SNELL_LANGIT 1.0
#define SNELL_PUTIH 0.3
#define SNELL_PUSAT 3.0
#define SNELL_TEPI 0.6
#define SNELL_TEPI_MALAM 0.9
#define SNELL_MALAM_BIRU 0.45
#define SNELL_TEPI_MULAI 0.55
#define SNELL_BINTANG_SKALA 80.0
#define SNELL_BINTANG_DENSITAS 0.07
#define SNELL_BINTANG_TERANG 1.0
#define SNELL_GELAP 0.5
#define UDW_DENSITAS 0.09
#define UDW_WARNA vec3(0.02, 0.42, 0.38)
#define UDW_COLOR vec3(0.3, 1.1, 0.85)
#define UDW_SCATTER 6.0
#define UDW_TERANG 2.0
//fog hujan
#define FOG_HUJAN_JARAK 20.0
float hashLangit(vec2 q) {
    return fract(sin(dot(q, vec2(127.1, 311.7))) * 43758.5453);
}

float udwFog(float d) {
    return UDW_FOG_MAX * (1.0 - exp(-d * UDW_DENSITAS));
}

//falloff cahaya block
#define BLOCKLIGHT_CUT 0.2
#define BLOCKLIGHT_POW 1.6
float lightFalloff(float x) {
    x = saturate((x - BLOCKLIGHT_CUT) / (1.0 - BLOCKLIGHT_CUT));
    return pow(x, BLOCKLIGHT_POW);
}
uniform vec4 DitherParams;
uniform vec4 DitherParams2[3];
uniform vec4 ViewPositionAndTime;
uniform vec4 GameTimeOfDay;

//ssr murah: titik pantul diproyeksikan ke layar lalu ScreenBuffer dibaca di situ (tanpa depth)
#define SSR_AKTIF 1
#define SSR_METAL_AKTIF 1
#define SSR_METAL_KUAT 0.75       // kekuatan SSR pada lantai metalik
#define SSR_METAL_JARAK 18.0      // jarak proyeksi pantulan dalam unit world
#define SSR_METAL_MIN 0.45        // pantulan minimum agar refleksi terlihat saat melihat lantai dari atas

#define SSR_KUAT 1.0         // kekuatan pantulan
#define SSR_MIN 0.45         // pantulan minimal saat melihat tegak lurus
#define SSR_FRESNEL_POW 3.0  // makin kecil pantulan makin terlihat di sudut tegak lurus
#define SSR_JARAK 24.0       // jarak titik pantul dari permukaan air (blok)
#define SSR_UDW_AKTIF 1      // 1 = permukaan air dilihat dari bawah juga memantulkan, hanya di luar snell window
#define SSR_UDW_KUAT 0.85    // kekuatan pantulan di bawah air
#define SSR_UDW_JARAK 24.0   // jarak titik pantul dari permukaan air (blok)
#define SSR_UDW_CELAH 3.0    // jarak aman dari tepi snell window (kelipatan SNELL_LEMBUT)
#define SSR_HUJAN_MATI 0.01  // SSR mati total kalau hujand di atas ini
#define SSR_TEPI 0.3         // jarak pudar di tepi layar (0..1)
#define SSR_RIPPLE 0.3       // kekuatan riak di arah pantulan
#define SSR_ALFA 1.0         // seberapa buram air ditambah di area pantulan
#define SSR_TERTUTUP 1       // 1 = pantulan melemah kalau air tertutup atap/bayangan
#define SSR_LANGIT_BUANG 1   // 1 = titik layar yang ada di atas garis horizon (langit dan awan) tidak dipantulkan oleh SSR
#define SSR_LANGIT_LEMBUT 0.08 // lebar pudar di sekitar garis horizon
#define SSR_LANGIT_GESER 0.04  // titik yang kurang dari ini di bawah horizon juga dibuang (awan dekat horizon)
#define SSR_WARNA_BUANG 1    // 1 = piksel yang warnanya mirip langit/kabut atau awan putih tidak dipantulkan
#define SSR_WARNA_FOG 0.14   // jarak warna ke fog color yang dianggap langit
#define SSR_AWAN_PUTIH 0.82  // piksel dengan semua channel di atas ini dan hampir tanpa warna dianggap awan
#if BGFX_SHADER_LANGUAGE_GLSL
    #define SSR_FLIP_Y 0
#else
    #define SSR_FLIP_Y 1
#endif

SAMPLER2D_AUTOREG(s_MatTexture);
SAMPLER2D_AUTOREG(s_LightMapTexture);
#if (defined(TRANSPARENT) || defined(OPAQUE)) && !defined(SEASONS)
    #if SSR_AKTIF
SAMPLER2D_AUTOREG(s_ScreenBuffer);
    #endif
#endif
#if defined(SEASONS)
SAMPLER2D_AUTOREG(s_SeasonsTexture);
#endif

#if !defined(SEASONS) || defined(ALPHA_TEST)
    #define KODE_EXTRA 1
#endif




//warna terrain dimensi End
#define END_BRIGHT     4.0
#define END_SAT        0.7
#define END_LM_TINT    0.35
#define END_SHOULDER   0.7
#define END_BLOCKLIGHT 0.55
#define END_LIGHT_COL  vec3(1.1, 0.9, 1.55)
#define END_LIGHT_AMT  0.85
#define END_DIM        0.55

//metalic
#define SISI_HALUS 0.15

//fajar senja
#define SUN_TERANG vec3(1.3, 1.1, 0.8)
#define SUN_GELAP vec3(0.7, 0.72, 0.85)
#define SUN_GAIN 2.0
#define WIN_KUAT 0.45
#define WIN_WARNA vec3(1.0, 0.62, 0.28)
#define WIN_POLA 0.6
#define WIN_POLA_K 1.5707963
#define WIN_SKY_A 0.12
#define WIN_SKY_B 0.4
#define WIN_ATAS_A 0.7
#define WIN_ATAS_B 0.95
#define SORE_FOG_WARNA vec3(1.0, 0.82, 0.3)
#define SORE_FOG_KUAT 0.75
#define SORE_WARNA vec3(1.15, 1.0, 0.7)
#define SORE_KUAT 0.6
#define SORE_BATAS_A 0.35
#define SORE_BATAS_B 0.9
#define SUN_ARAH 0.0
#define SUN_LIHAT 4.0
#define SUN_FOGA 1.0
#define SUN_DEBUG 0.0   // 2=FogColor, 3=FogColor.a, 4=duskW/warm/wk, 5=tes waktu (R=jam, G=nomor hari%8, B=siklus 60 detik)
#define DUSK_WARM_A 0.08   // fog harus lebih merah dari biru (r - b) minimal ini, baru dianggap fajar/senja
#define DUSK_WARM_B 0.25   // di atas ini fajar/senja dianggap penuh
#define DUSK_WK_A 0.10     // batas bawah terang langit (wk) agar dusk aktif
#define DUSK_WK_B 0.30
#define DUSK_WK_ATAS 0.95  // di atas ini (siang penuh) dusk mati

//gradasi biru air saat malam
#define AIR_GRAD_MULAI 20.0
#define AIR_GRAD_PENUH 100.0

//glow
#define GLOW_INTENSITY 0.85
#define GLOW_SIANG 0.35
#define GLOW_DENYUT 0.08
#define GLOW_LANGIT_MIN 0.55
#define GLOW_LANGIT_MAX 0.90
#define GLOW_MALAM_TERBUKA 1.0
#define GLOW_DASAR 0.25
#define GLOW_TETAP 1.0
#define GLOW_BLOOM_KUAT 1.6
#define GLOW_BLOOM_MULAI 0.4
#define GLOW_BLOOM_PUTIH 0.6
//glow di nether
#define NETHER_GLOW_KUAT 1.5      // pengali terang glow di nether (1.0 = sama seperti overworld)
#define NETHER_GLOW_MIN 0.9       // glow di nether minimal segini, tidak diredam oleh naungan/siang
#define NETHER_GLOW_FADE_A 0.85   // jarak relatif (0..1 render distance) tempat glow mulai memudar di nether

//sun glow terrain
#define SUNGLOW_AKTIF 1
#define SUNGLOW_KUAT 0.55
#define SUNGLOW_DEKAT 0.45
#define SUNGLOW_SIANG vec3(1.0, 0.95, 0.85)
#define SUNGLOW_SORE vec3(1.0, 0.55, 0.20)
#define SUNGLOW_PUTAR 0.7853982
#define SUNGLOW_TES 0

//bayangan awan
#define BAYANG_AWAN 1
#define AWAN_SPEED 0.04
#define BAYANG_AWAN_TINGGI 40.0
#define BAYANG_AWAN_KUAT 0.38
#define BAYANG_AWAN_DITHER 0.02

//refleksi awan di air
#define AWAN_SX 1.0
#define AWAN_SZ 1.0
#define AWAN_METAL_KUAT 1.0
#define AWAN_SPEED_DINDING 0.04
#define AWAN_AIR_KUAT 0.3
#define AWAN_AIR_TINGGI 10.0
#define AWAN_REF_SKALA 1.0 // skala awan di pantulan lantai dan air (arah pantul, tidak tergantung ketinggian kamera)

//god rays bawah air
#define GODRAY_POWER 0.35
#define GODRAY_BATAS_A 0.25
#define GODRAY_BATAS_B 0.9
#define GODRAY_JITTER 0.5
#define GODRAY_DEKAT 8.0
#define GODRAY_JAUH_MIN 24.0
#define GODRAY_JAUH_MAX 48.0
#define GODRAY_GESER 0.10
#define GODRAY_PERIODE 8.0
#define GODRAY_MIRING 0.5
#define GODRAY_KEDIP 0.30

//ACESFilm tonemap
vec3 ACESFilm(vec3 x) {
    float a = 3.0;
    float b = 0.001;
    float c = 3.1;
    float d = 0.48;
    float e = 0.1;
    return ((x * (a * x + b)) / (x * (c * x + d) + e));
}

//Tm tonemap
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
#if NB_WARPED_AKTIF
    //Warped Forest: ungu gelap seperti End, tapi hijaunya jauh lebih kecil daripada merah/biru. Jangan dianggap End.
    hasil *= smoothstep(0.25, 0.45, f.g / max(min(f.r, f.b), 0.001));
#endif
    return hasil;
}
bool endFog(vec4 f) {
    return endFogAmt(f) > 0.01;
}

#if defined(KODE_EXTRA)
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
#define OMBAK_K 0.39269908
#define OMBAK_GESER 1.0
#define OMBAK_KUAT_SIANG 0.25
float ombakAir(vec2 pxz, float tm) {
    float g = tm * OMBAK_GESER;
    float w1 = sin(dot(pxz, vec2(2.0, 1.0)) * OMBAK_K + g * 1.3);
    float w2 = sin(dot(pxz, vec2(-1.0, 3.0)) * OMBAK_K - g * 1.7);
    float w3 = sin(dot(pxz, vec2(4.0, -3.0)) * OMBAK_K + g * 2.3);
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
    g *= GLOW_BLOOM_KUAT;
    float l = dot(g, vec3(0.299, 0.587, 0.114));
    float w = smoothstep(GLOW_BLOOM_MULAI, 1.0, l) * GLOW_BLOOM_PUTIH;
    return mix(g, vec3_splat(l * 1.15), w);
}

//arah matahari
vec3 sunGlowDir() {
    float a = 6.283185 * (floor(fract(GameTimeOfDay.x) * 720.0 + 0.001) / 720.0);
    vec3 l = vec3(-sin(a), cos(a), 0.0);
    float c = cos(SUNGLOW_PUTAR);
    float sn = sin(SUNGLOW_PUTAR);
    return vec3(c * l.x + sn * l.z, l.y, -sn * l.x + c * l.z);
}

//glow
vec3 sunGlowTerrain(vec3 rd, float jarak) {
    vec3 sd = sunGlowDir();
    float hl = length(rd.xz);
    float sunHz = length(sd.xz);
    vec2 sdn = sunHz > 0.0001 ? sd.xz / sunHz : vec2(1.0, 0.0);
    float az = hl > 0.0001 ? dot(rd.xz / hl, sdn) : 0.0;
    float sunAmt = max(dot(rd, sd), 0.0);
    float sAmt = max(sunAmt, 0.0001);
    float s2 = sAmt * sAmt;
    float s4 = s2 * s2;
    float s16 = s4 * s4;
    float s64 = s16 * s16 * s16 * s16;
    float sunsetF = clamp(1.0 - abs(sd.y) * 3.0, 0.0, 1.0);
    float azPos = max(az * 0.5 + 0.5, 0.0001);
    float band = exp(-abs(rd.y) * 6.0) * pow(azPos, 1.5) * sunsetF;
    float w = band * 0.40 + s4 * 0.18 + s16 * 0.32 + s64 * 0.45;
    w *= smoothstep(-0.20, 0.05, sd.y);
    float jr = mix(SUNGLOW_DEKAT, 1.0, smoothstep(0.0, 1.0, jarak));
    return mix(SUNGLOW_SIANG, SUNGLOW_SORE, sunsetF) * w * jr;
}

float glowFactor(float lenK, float skyL, float wkS, float malamS) {
    float fade = 1.0 - smoothstep(0.6, 1.0, lenK / FogAndDistanceControl.z);
    float naungan = 1.0 - smoothstep(GLOW_LANGIT_MIN, GLOW_LANGIT_MAX, skyL);
    float malamTerbuka = (1.0 - smoothstep(0.1, 0.4, wkS)) * GLOW_MALAM_TERBUKA;
    naungan = max(naungan, malamTerbuka);
    float terang = mix(GLOW_SIANG, 1.0, malamS) * naungan;
    float pulse = 1.0 + GLOW_DENYUT * sin(ViewPositionAndTime.w * 1.5);
    return terang * fade * pulse;
}

float glowNether(float gf, float lenK, float fogEnd) {
    float fade = 1.0 - smoothstep(NETHER_GLOW_FADE_A, 1.0, lenK / max(fogEnd, 1.0));
    return max(gf, NETHER_GLOW_MIN * fade) * NETHER_GLOW_KUAT;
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
    return step(0.88, hashAwan(floor(awBase * 1.33 + awDh * BAYANG_AWAN_DITHER + ViewPositionAndTime.w * AWAN_SPEED)));
}

#if defined(ALPHA_TEST) || defined(OPAQUE) || defined(TRANSPARENT)
//refleksi awan di logam
float awanLapis(vec2 awBase, float spd, vec2 fc) {
    float awDh = bayer8(fc);
    float awShd = 0.0;
    float awMm = 1.0;
    float awSc = 1.4;
    for (int awI = 0; awI < 12; awI++) {
        awSc /= 1.009;
        awMm *= 0.96;
        float awAwan = step(0.88, hashAwan(floor(awBase * awSc + awDh * 0.02 + ViewPositionAndTime.w * spd)));
        awShd = mix(awShd, awMm, awAwan);
    }
    return awShd;
}

float awanRefMetal(vec3 awR, float spd, vec2 fc) {
    vec3 awN = normalize(awR);
    vec2 awBase = vec2(AWAN_SX * awN.x, AWAN_SZ * awN.z) / max(awN.y, 0.02) * AWAN_REF_SKALA;
    return awanLapis(awBase, spd, fc) * smoothstep(0.0, 0.12, awN.y);
}

float awanRef(vec3 awR, float spd, vec2 fc) {
    vec2 awBase = vec2(AWAN_SX * awR.x, AWAN_SZ * awR.z) / max(awR.y, 0.02);
    return awanLapis(awBase, spd, fc) * smoothstep(0.0, 0.12, awR.y);
}

//caustic
vec3 vmatCaustic(vec3 v) {
    return vec3(-v.y + 2.0 * v.z, 3.0 * v.x - 2.0 * v.y + v.z, v.x + 2.0 * v.y + 2.0 * v.z);
}

float vorolit(vec2 uv) {
    float tm = ViewPositionAndTime.w;
    uv -= tm * 0.02;
    uv *= 3.0;
    vec3 q = vec3(uv * (sin(tm * 0.2) + 1.5) * 0.5, tm * 0.3);
    q = vmatCaustic(q) * 0.5;
    float l5 = length(vec3_splat(0.5) - fract(q));
    q = vmatCaustic(q) * 0.4;
    float l4 = length(vec3_splat(0.5) - fract(q));
    q = vmatCaustic(q) * 0.3;
    float l3 = length(vec3_splat(0.5) - fract(q));
    return pow(min(min(l5, l4), l3), 3.0) * 4.0;
}

#define RAY_D  vec3(0.324617, -0.927478, 0.185496)
#define RAY_T1 vec3(-0.943858, -0.330350, 0.0)
#define RAY_T2 vec3(0.061279, -0.175082, -0.982645)

float causticRay(vec3 pp, vec3 nn) {
    vec2 q = vec2(dot(pp, RAY_T1), dot(pp, RAY_T2));
    float c = smoothstep(0.2, 1.0, vorolit(q * 0.35));
    c *= mix(0.6, 1.0, saturate(dot(nn, -RAY_D)));
    return c;
}

float godRayFog(vec3 pp, vec3 ww, vec2 fc) {
    float tm = ViewPositionAndTime.w;
    float jit = bayer8(fc) * GODRAY_JITTER;
    float acc = 0.0;
    for (int i = 0; i < 6; i++) {
        float t = (float(i) + jit) / 6.0;
        vec3 sp = pp - ww * (1.0 - t);
        vec2 q = vec2(sp.x + sp.y * GODRAY_MIRING + tm * GODRAY_GESER, sp.z + tm * GODRAY_GESER * 0.4);
        float n = noiseTile(q, GODRAY_PERIODE);
        float kedip = 1.0 - GODRAY_KEDIP + GODRAY_KEDIP * (0.5 + 0.5 * sin(tm * 1.4 + n * 12.0));
        acc += smoothstep(GODRAY_BATAS_A, GODRAY_BATAS_B, n) * kedip;
    }
    return acc / 6.0;
}
#endif // ALPHA_TEST || OPAQUE || TRANSPARENT
#endif // KODE_EXTRA

//cotangent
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

//tangent sumbu (gaya Nori)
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

//normalmap
float sunSpecMask(vec3 R, vec3 S, vec3 ax, float dist) {
    float d = dot(R, S);
    if (d <= 0.02) {
        return 0.0;
    }
    vec3 v = normalize(cross(S, ax));
    float a = dot(R, ax) / d;
    float b = dot(R, v) / d;
#if SPEC_SUN_DUNIA
    float sk = max(dist / SPEC_SUN_JARAK_REF, 0.3);
    a *= sk;
    b *= sk;
#endif
    float e = SPEC_SUN_UKURAN * 0.45;
    float w = e * SPEC_SUN_LEMBUT + 0.001;
#if SPEC_SUN_BELAH_KETUPAT
    float rp = pow(pow(abs(a), SPEC_SUN_BULAT) + pow(abs(b), SPEC_SUN_BULAT), 1.0 / SPEC_SUN_BULAT);
    return 1.0 - smoothstep(e - w, e + w, rp * 0.7071);
#else
    return (1.0 - smoothstep(e - w, e + w, abs(a))) * (1.0 - smoothstep(e - w, e + w, abs(b)));
#endif
}

float sunGlowProf(int i) {
    vec4 q = (i < 4) ? vec4(0.0079, 0.0180, 0.0364, 0.0598) : ((i < 8) ? vec4(0.0880, 0.1246, 0.1610, 0.1993) : ((i < 12) ? vec4(0.2362, 0.2745, 0.3127, 0.3482) : vec4(0.3905, 0.4280, 0.4424, 0.4520)));
    int k = i - (i / 4) * 4;
    return (k == 0) ? q.x : ((k == 1) ? q.y : ((k == 2) ? q.z : q.w));
}

vec3 sunSpecTex(vec3 R, vec3 S, vec3 ax, float dist) {
    float d = dot(R, S);
    if (d <= 0.02) {
        return vec3_splat(0.0);
    }
    vec3 v = normalize(cross(S, ax));
    vec2 ab = vec2(dot(R, ax), dot(R, v)) / d;
#if SPEC_SUN_DUNIA
    ab *= max(dist / SPEC_SUN_JARAK_REF, 0.3);
#endif
    vec2 uv = ab / SPEC_SUN_UKURAN * 0.5 + 0.5;
    if (uv.x < 0.0 || uv.x >= 1.0 || uv.y < 0.0 || uv.y >= 1.0) {
        return vec3_splat(0.0);
    }
    ivec2 ip = ivec2(floor(uv * 32.0));
    vec2 c = abs(vec2(ip) + 0.5 - 16.0);
    float m = max(c.x, c.y);
    if (m < 1.6) {
        return vec3(1.0, 1.0, 0.851);
    }
    if (m < 2.6) {
        return vec3(1.0, 1.0, 0.667);
    }
    if (m < 3.6) {
        return vec3(1.0, 0.835, 0.290);
    }
    float g = sunGlowProf(min(ip.x, 31 - ip.x)) * sunGlowProf(min(ip.y, 31 - ip.y)) * SPEC_SUN_GLOW;
    return vec3(g, g, g * 0.25);
}

#if SPEC_SUN_TEX
#define SPEC_FN(R, S, A) sunSpecTex(R, S, A, lenWp)
#else
#define SPEC_FN(R, S, A) vec3_splat(sunSpecMask(R, S, A, lenWp))
#endif

vec3 specFresnel(vec3 fr, float amt) {
    return max(fr, vec3_splat(SPEC_FR_MIN * amt));
}

vec3 normalmapDecode(vec4 tex, float kuat) {
    if (tex.r <= 0.0 && tex.g <= 0.0 && tex.b <= 0.0) {
        tex.rgb = vec3(0.5, 0.5, 1.0);
    }
    vec3 nm = tex.rgb * 2.0 - 1.0;
    nm.xy *= kuat * NORMALMAP_FLIP;
    nm.z = max(nm.z, 0.2);
    return normalize(nm);
}

vec3 normalmapN(vec3 N, vec3 T, vec3 B, vec3 normalmap) {
#if NORMALMAP_TBN > 0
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

    //sheet
    vec2 uvS = v_texcoord0;
    bool sheetOn = false;
    vec2 sheetLoc = vec2(0.0, 0.0);
    vec4 sheetData = vec4(0.0, 0.0, 0.0, 0.0);
    vec3 sheetEmi = vec3(0.0, 0.0, 0.0);
    vec4 sheetNrm = vec4(0.5, 0.5, 1.0, 1.0);
#if SHEET_AKTIF && defined(KODE_EXTRA) && (defined(OPAQUE) || defined(ALPHA_TEST))
    vec3 sheetNg = normalize(cross(dFdx(p.xyz), dFdy(p.xyz)));
    sheetLoc = min(sheetLocal(p.xyz, sheetNg, v_texcoord0), vec2(0.999, 0.999));
    vec4 sheetRaw = texture2DLod(s_MatTexture, v_texcoord0, 0.0);
    if (int(sheetRaw.w * 255.0 + 0.5) == SHEET_PENANDA) {
        sheetOn = true;
        vec2 sheetAtlas = vec2(textureSize(s_MatTexture, 0));
        if (SHEET_ATLAS.x > 0.5) {
            sheetAtlas = SHEET_ATLAS;
        }
        vec2 sheetExt = vec2(SHEET_PX, SHEET_PX) / sheetAtlas;
        vec2 sheetOrg = v_texcoord0 - sheetLoc * sheetExt;
        uvS = sheetOrg + sheetLoc * 0.5 * sheetExt;
        sheetData = texture2DLod(s_MatTexture, sheetOrg + (vec2(0.0, 0.5) + sheetLoc * 0.5) * sheetExt, 0.0);
        sheetEmi = texture2DLod(s_MatTexture, sheetOrg + (vec2(0.5, 0.5) + sheetLoc * 0.5) * sheetExt, 0.0).rgb;
        sheetNrm = texture2DLod(s_MatTexture, sheetOrg + (NORMALMAP_SLICE + sheetLoc * 0.5) * sheetExt, 0.0);
    }
#endif

    vec4 diffuse = texture2D(s_MatTexture, uvS);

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
        //AO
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
    _lmUV.x *= mix(1.0, END_BLOCKLIGHT, _endF);
    vec3 _lm = texture2D(s_LightMapTexture, _lmUV).rgb;
    if (_endF > 0.001) {
        float _lmL = dot(_lm, vec3(0.2125, 0.7154, 0.0721));
        vec3 _lmE = mix(vec3_splat(_lmL), _lm, END_LM_TINT);
        _lmE = mix(_lmE, _lmL * END_LIGHT_COL, saturate(v_lightmapUV.x) * END_LIGHT_AMT);
        _lm = mix(_lm, _lmE, _endF);
    }
    diffuse.rgb *= _lm;
#else
    vec2 _lmUV2 = v_lightmapUV;
    _lmUV2.x = lightFalloff(_lmUV2.x);
    diffuse.rgb *= texture2D(s_LightMapTexture, _lmUV2).rgb;
#endif
    diffuse.rgb = mix(diffuse.rgb, FogColor.rgb, v_fog.a);

#if defined(KODE_EXTRA)
    vec4 _finalColor = diffuse;

    //var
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
#if NORMALMAP_TBN == 1
    nmT = tangentSumbu(Ng);
    nmB = normalize(cross(nmT, Ng));
#elif NORMALMAP_TBN == 2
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
    vec4 oreTex = texture2DLod(s_MatTexture, uvS, 0.0);
    if (sheetOn) {
        float sheetGlow = step(0.004, max(sheetEmi.r, max(sheetEmi.g, sheetEmi.b)));
        oreTex = vec4(sheetEmi, mix(249.0, 252.0, sheetGlow) / 255.0);
    }

    //detect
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
    bool nether = (fclr.r > fclr.b && fclr.r < 0.5 && fclr.b < 0.2 && fclr.g < fclr.r * NETHER_G_MAX);

    //biome nether: bobot tiap biome (jumlah = keyakinan nether, 0 kalau bukan nether)
    vec3 nbC = fclr.rgb;
    float nbD0 = nbJarak(nbC, NB_WASTES);
    float nbD1 = nbJarak(nbC, NB_CRIMSON);
    float nbD2 = nbJarak(nbC, NB_WARPED);
    float nbD3 = nbJarak(nbC, NB_SOUL);
    float nbD4 = nbJarak(nbC, NB_BASALT);
    float nbDmin = min(min(min(nbD0, nbD1), min(nbD2, nbD3)), nbD4);
    float nbWastes = 1.0 / (nbD0 + NB_EPS);
    float nbCrimson = 1.0 / (nbD1 + NB_EPS);
    float nbWarped = 1.0 / (nbD2 + NB_EPS);
    float nbSoul = 1.0 / (nbD3 + NB_EPS);
    float nbBasalt = 1.0 / (nbD4 + NB_EPS);
    float nbSum = nbWastes + nbCrimson + nbWarped + nbSoul + nbBasalt;
    float nbConf = 1.0 - smoothstep(NB_CONF_A, NB_CONF_B, sqrt(nbDmin));
    float nbWarpedOK = 1.0 - smoothstep(0.25, 0.45, fclr.g / max(min(fclr.r, fclr.b), 0.001));   // 1 = hijau sangat kecil (ciri Warped, bukan End)
#if NB_KONTROL_AKTIF
    nbConf *= step(NB_FOG_END_MIN, fctl.y) * step(fctl.y, NB_FOG_END_MAX);
#endif
    nbWastes = nbWastes / nbSum * nbConf;
    nbCrimson = nbCrimson / nbSum * nbConf;
    nbWarped = nbWarped / nbSum * nbConf;
    nbSoul = nbSoul / nbSum * nbConf;
    nbBasalt = nbBasalt / nbSum * nbConf;
    //bobot gaya (jumlah selalu 1; fog tidak dikenal jatuh ke gaya Wastes)
    vec4 nbG = vec4(nbWastes + (1.0 - nbConf), nbCrimson, nbWarped, nbSoul);
    float nbGB = nbBasalt;
    float nbGerbang = (NB_WAJIB_FOG_AWAL_NOL == 0) ? 1.0 : step(fctl.x, 0.00999);
    //keyakinan nether dari deteksi lama, versi halus (tidak ada lompatan di batas ambang)
    float nbLimG = NETHER_G_MAX;
#if NETHER_LONGGAR
    nbLimG = mix(NETHER_G_MAX, NETHER_LONGGAR_G, step(fctl.x, 0.00999));
#endif
    float nbLamaSoft = (1.0 - smoothstep(nbLimG * 0.85, nbLimG * 1.15, fclr.g / max(fclr.r, 0.0001)))
        * smoothstep(0.0, 0.02, fclr.r - fclr.b)
        * (1.0 - smoothstep(0.46, 0.5, fclr.r))
        * (1.0 - smoothstep(0.17, 0.2, fclr.b));
    float nbNW = nbLamaSoft;   // 0..1: seberapa kuat gaya nether diterapkan (halus, naik turun mengikuti warna fog)
#if NETHER_BIOME_GAYA
    nbNW = max(nbNW, smoothstep(0.3, 0.9, (nbSoul + nbBasalt + nbWarped * nbWarpedOK * float(NB_WARPED_AKTIF)) * nbGerbang));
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

    //dalam air
    float uwTop = smoothstep(0.9275, 0.9365, uv1.y);
    float uwBawah = 1.0 - smoothstep(0.7, 1.2, wp.y);
    float uwIn = mix(1.0, uwBawah, uwTop);

    //fog underwater
    float udwDay = smoothstep(0.1, 0.7, wk);
    vec3 udwFogCol = vec3_splat(0.0);
    if (udw) {
        vec3 udwV = normalize(wp);
        float udwHg = 0.64 / (12.566 * pow(max(1.36 - 1.2 * udwV.y, 0.01), 1.5));
        udwFogCol = UDW_WARNA * (0.05 + udwDay * 0.2) * UDW_TERANG;
        udwFogCol *= 1.0 + UDW_SCATTER * udwHg * udwDay;
    }

    //deteksi fajar dan senja
    float duskK = pow(max(min(1.0 - FogColor.b * 1.2, 1.0), 0.0), 0.5) * uv1.y;
    float fogA = mix(1.0, FogColor.a, SUN_FOGA);
    vec3 camRz = vec3(mul(u_view, vec4(1.0, 0.0, 0.0, 0.0)).z, mul(u_view, vec4(0.0, 1.0, 0.0, 0.0)).z, mul(u_view, vec4(0.0, 0.0, 1.0, 0.0)).z);
    vec3 camFwd = normalize(camRz) * ((dot(camRz, wp) < 0.0) ? -1.0 : 1.0);
    float sunLihat = clamp((camFwd.x - camFwd.z) * SUN_LIHAT, -1.0, 1.0);
    bool sunManual = abs(SUN_ARAH) > 0.5;
    float sideR = sunManual ? step(0.0, SUN_ARAH) : saturate(sunLihat);
    float sideS = sunManual ? 1.0 - sideR : saturate(-sunLihat);
    float sunrise = duskK * fogA * sideR;
    sunrise *= uv1.y;
    float sunset = duskK * fogA * sideS;
    sunset *= uv1.y;
    float duskWarm = smoothstep(DUSK_WARM_A, DUSK_WARM_B, FogColor.r - FogColor.b);
    float duskWk = smoothstep(DUSK_WK_A, DUSK_WK_B, wk) * (1.0 - smoothstep(DUSK_WK_ATAS, 1.0, wk));
    float twiGate = (1.0 - hujand) * (1.0 - isnether) * (1.0 - isakhir) * (1.0 - isudw) * smoothstep(0.15, 0.4, max(fclr.r, max(fclr.g, fclr.b))) * duskWarm * duskWk;
    sunrise *= twiGate;
    sunset *= twiGate;
    float duskAmt = saturate(sunrise + sunset);
    float duskW = saturate(duskAmt * SUN_GAIN);
    float sunSide = (sunrise - sunset) / max(sunrise + sunset, 0.0001);
    float sunFace = saturate(max(max(sunSide * N.x, -sunSide * N.z), N.y)) * duskW;
    float sunDark = saturate(max(max(-sunSide * N.x, sunSide * N.z), -N.y)) * duskW;
    float sunDbg = step(0.5, SUN_DEBUG) * (1.0 - step(1.5, SUN_DEBUG));
    //cahaya jendela
    float winDusk = pow(max(min(1.0 - FogColor.b * 1.2, 1.0), 0.0), 0.5) * fogA * twiGate;
    float winFace = saturate(max(max(sunSide * N.x, -sunSide * N.z), N.y * 0.8));
    float winSky = smoothstep(WIN_SKY_A, WIN_SKY_B, uv1.y) * (1.0 - smoothstep(WIN_ATAS_A, WIN_ATAS_B, uv1.y));
    float winPola = mix(1.0, 0.5 + 0.5 * sin((p.x + p.z) * WIN_POLA_K), WIN_POLA);
    float winAmt = winDusk * winFace * winSky * winPola * WIN_KUAT;
#if SPEC_SUN_AKTIF
    float specY = mix(SPEC_SUN_TINGGI, SPEC_SUN_RENDAH, duskW);
    float specH = sqrt(max(1.0 - specY * specY, 0.0));
    //sunSide bergantung arah kamera (sunLihat) dan bisa loncat saat duskW kecil -> arah matahari ikut bergeser. Dikunci: hanya dipakai saat fajar/senja benar-benar aktif
    float specSide = sunSide * smoothstep(SPEC_SUN_SISI_A, SPEC_SUN_SISI_B, duskW);
    vec3 specS = normalize(vec3(0.7071 * specSide * specH, specY, -0.7071 * specSide * specH));
    if (dot(SPEC_SUN_MANUAL, SPEC_SUN_MANUAL) > 0.01) {
        specS = normalize(SPEC_SUN_MANUAL);
    }
    vec3 specAx = normalize(vec3(0.7071, 0.0, 0.7071));
#if SPEC_SUN_TEX
    vec3 specCol = mix(vec3_splat(1.0), vec3(1.0, 0.65, 0.35), duskW) * SPEC_SUN_KUAT;
#else
    vec3 specCol = mix(vec3(1.0, 0.95, 0.8), vec3(1.0, 0.6, 0.25), duskW) * SPEC_SUN_KUAT;
#endif
    float specGate = smoothstep(0.15, 0.6, wk);
#endif
    float soreHujan = (1.0 - smoothstep(0.0, 0.35, hujand)) * smoothstep(0.05, 0.2, max(fclr.r, max(fclr.g, fclr.b)) - min(fclr.r, min(fclr.g, fclr.b)));
    float soreWin = smoothstep(SORE_BATAS_A, SORE_BATAS_B, 4.0 * wk * (1.0 - wk)) * soreHujan;
    vec4 fogS = mix(v_fog, vec4(SORE_FOG_WARNA, v_fog.a), duskW * SORE_FOG_KUAT * soreWin);


#if defined(OPAQUE)
    float dudan = smoothstep(0.55, 0.1, fctl.r) * uv1.y;

    //dirlight
    float dir = max(N.x, -N.z);
    _finalColor.xyz *= mix(vec3_splat(0.75), vec3_splat(0.65), dir * (1.0 - pow(v_lightmapUV.x * 0.9, 4.7)) * (1.0 - goa) * (1.0 - hujand) * (1.0 - malamd) * (1.0 - duskW));

    //dirlight fajar senja
    float dusG = (1.0 - pow(v_lightmapUV.x * 0.9, 4.7)) * (1.0 - goa) * (1.0 - hujand);
    _finalColor.xyz *= mix(vec3_splat(1.0), SUN_TERANG, sunFace * dusG);
    _finalColor.xyz *= mix(vec3_splat(1.0), SUN_GELAP, sunDark * dusG);
    _finalColor.xyz *= mix(vec3_splat(1.0), SORE_WARNA, duskW * SORE_KUAT * soreWin);
#if SUNGLOW_AKTIF
    //sunglow
    {
        float sgGate = uv1.y * (1.0 - hujand) * (1.0 - isnether) * (1.0 - isakhir) * (1.0 - isudw);
        vec3 sgC = sunGlowTerrain(normalize(wp), saturate(lenKs / FogAndDistanceControl.z)) * SUNGLOW_KUAT * sgGate;
#if SUNGLOW_TES
        _finalColor.rgb = vec3_splat(0.0) + sgC;
#else
        _finalColor.rgb += sgC;
#endif
    }
#endif
    _finalColor.xyz += _finalColor.xyz * WIN_WARNA * winAmt;
    _finalColor.xyz = mix(_finalColor.xyz, vec3(1.0, 0.0, 0.0), sunFace * sunDbg);
    _finalColor.xyz = mix(_finalColor.xyz, vec3(0.0, 0.0, 1.0), sunDark * sunDbg);


    //coloring, saturation and tonemapping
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

    //shadow
    float shadowRaw = smoothstep(1.0, 0.95, uv1.y);
    float shadow = shadowRaw;
    float nolight = (1.0 - uv1.x);
    shadow *= nolight;
    shadow *= (1.0-hujand)*(1.0-hujand)*(1.0-hujand)*(1.0-hujand)*(1.0-hujand)*(1.0-malamd)*(1.0-malamd)*(1.0-malamd)*(1.0-malamd)*(1.0-malamd);
    shadow = mix(0.0, 0.65, shadow);
    _finalColor.rgb = mix(_finalColor.rgb, vec3(0.0, 0.0, 0.12), shadow);

    //bayangan awan
#if BAYANG_AWAN
    if (N.y > -0.5) {
        float bAktif = smoothstep(0.05, 0.3, wk) * (1.0 - hujand) * (1.0 - isudw) * (1.0 - isnether) * (1.0 - isakhir) * (1.0 - shadowRaw);
        if (bAktif > 0.001) {
            float bDy = BAYANG_AWAN_TINGGI / sqrt(dot(wp.xz, wp.xz) + BAYANG_AWAN_TINGGI * BAYANG_AWAN_TINGGI);
            float bMask = awanBayang(wp.xz / BAYANG_AWAN_TINGGI, gl_FragCoord.xy) * smoothstep(0.0, 0.12, bDy);
            _finalColor.rgb = mix(_finalColor.rgb, vec3(0.0, 0.0, 0.12), BAYANG_AWAN_KUAT * bMask * bAktif);
        }
    }
#endif

    //relief normalmap
#if SHEET_AKTIF
    if (sheetOn && NORMALMAP_RELIEF_SHADE > 0.0) {
        vec3 reliefN = normalmapN(N, nmT, nmB, normalmapDecode(sheetNrm, NORMALMAP_RELIEF_KUAT));
        vec3 reliefL = normalize(NORMALMAP_RELIEF_ARAH);
        float reliefD = dot(reliefN, reliefL) - dot(N, reliefL);
        float reliefLit = mix(0.4, 1.0, max(siangd, uv1.x));
        _finalColor.rgb *= clamp(1.0 + reliefD * NORMALMAP_RELIEF_SHADE * reliefLit, 0.3, 1.8);
    }
#endif

    //metalic
    float metalAmt = sheetOn ? saturate(sheetData.g * METAL_GAIN) : 1.0;
    bool metalic = (int(oreTex.w * 255.0 + 0.5) == 250) || (sheetOn && sheetData.g > METAL_MIN);
    if (v_ditheringAndMaskTinting.y > 0.5) {
        metalic = false;
    }
    float metalAktif = smoothstep(0.05, 0.3, wk) * (1.0 - hujand) * (1.0 - isudw) * (1.0 - isnether) * (1.0 - isakhir) * (1.0 - METAL_SHADOW_KUAT * shadow / 0.65) * mix(1.0, 1.0 - shadowRaw, float(REF_TERTUTUP_HILANG));
    if (metalic && metalAktif > 0.001) {
        vec3 sebelumMetal = _finalColor.rgb;

        //normalmap
        vec3 Nm = N;
        if (sheetOn) {
            Nm = normalmapN(N, nmT, nmB, normalmapDecode(sheetNrm, NORMALMAP_KUAT));
        }
        vec3 NmR = N;
        if (sheetOn) {
            NmR = normalmapN(N, nmT, nmB, normalmapDecode(sheetNrm, NORMALMAP_REFL_KUAT));
        }
        float NdotVm = clamp(dot(Nm, V), 0.001, 1.0);
        vec3 fr = fresnel(vec3_splat(0.3), NdotVm) * metalAmt;
        vec3 Rn = reflect(-V, N);
        vec3 Rm = reflect(-V, Nm);
        vec3 RmR = reflect(-V, NmR);
        vec3 NmC = N;
        if (sheetOn) {
            NmC = normalmapN(N, nmT, nmB, normalmapDecode(sheetNrm, NORMALMAP_REFL_KUAT * NORMALMAP_AWAN_FAKTOR));
        }

        //lantai
        if (N.y > 0.5) {
#if SSR_AKTIF && SSR_METAL_AKTIF
            //SSR untuk lantai metalik saja: proyeksikan arah pantulan ke ScreenBuffer.
            {
                vec3 ssrRd = normalize(wp);
                vec3 ssrRf = reflect(ssrRd, NmR);
                vec4 ssrC = mul(u_viewProj, vec4(wp + ssrRf * SSR_METAL_JARAK, 1.0));
                if (ssrC.w > 0.0) {
                    vec2 ssrUV = ssrC.xy / ssrC.w * 0.5 + 0.5;
#if SSR_FLIP_Y
                    ssrUV.y = 1.0 - ssrUV.y;
#endif
                    vec2 ssrM = max(-ssrUV, ssrUV - 1.0);
                    float ssrEdge = saturate(max(max(ssrM.x, ssrM.y), 0.0) / SSR_TEPI);
                    ssrEdge = 1.0 - ssrEdge * ssrEdge * (3.0 - 2.0 * ssrEdge);
                    vec2 ssrF = clamp(1.0 - abs(1.0 - abs(ssrUV)), 0.002, 0.998);
                    vec3 ssrCol = texture2DLod(s_ScreenBuffer, ssrF, 0.0).rgb;
                    float ssrLangit = 1.0;
#if SSR_LANGIT_BUANG
                    vec2 ssrN = ssrF;
#if SSR_FLIP_Y
                    ssrN.y = 1.0 - ssrN.y;
#endif
                    vec4 ssrFar = mul(u_invViewProj, vec4(ssrN * 2.0 - 1.0, 1.0, 1.0));
                    vec3 ssrDir = ssrFar.xyz / ssrFar.w;
                    float ssrDy = ssrDir.y / max(length(ssrDir), 0.0001);
                    ssrLangit = 1.0 - smoothstep(-SSR_LANGIT_GESER, SSR_LANGIT_LEMBUT - SSR_LANGIT_GESER, ssrDy);
#endif
#if SSR_WARNA_BUANG
                    float ssrSkyD = length(ssrCol - fclr.rgb);
                    float ssrMn = min(ssrCol.r, min(ssrCol.g, ssrCol.b));
                    float ssrMx = max(ssrCol.r, max(ssrCol.g, ssrCol.b));
                    float ssrAwan = smoothstep(SSR_AWAN_PUTIH - 0.08, SSR_AWAN_PUTIH, ssrMn)
                                 * (1.0 - smoothstep(0.06, 0.14, ssrMx - ssrMn));
                    ssrLangit *= smoothstep(SSR_WARNA_FOG * 0.5, SSR_WARNA_FOG, ssrSkyD) * (1.0 - ssrAwan);
#endif
                    float ssrFr = mix(SSR_METAL_MIN, 1.0, pow(1.0 - NdotVm, SSR_FRESNEL_POW));
                    float ssrK = ssrFr * ssrEdge * ssrLangit * SSR_METAL_KUAT * metalAmt;
                    _finalColor.rgb = mix(_finalColor.rgb, ssrCol, saturate(ssrK));
                }
            }
#endif
            _finalColor.rgb = mix(_finalColor.rgb, mix(_finalColor.rgb, mix(vec3(0.1, 0.5, 1.0) * 1.2, vec3_splat(1.1), saturate(lenKs / 70.0 + (Rn.y - RmR.y) * NORMALMAP_SKY_KUAT)), fr), siangd * (1.0 - hujand));
            _finalColor.rgb = mix(_finalColor.rgb, mix(_finalColor.rgb, mix(vec3(0.1, 0.5, 1.0) * 1.2, vec3(1.0, 0.8, 0.1), saturate(lenKs / 70.0 + (Rn.y - RmR.y) * NORMALMAP_SKY_KUAT)), fr), sored * (1.0 - hujand));

            //awan ref
            if (!udw) {
                vec3 awRv = reflect(wp, NmC);
                if (awRv.y > 0.0) {
                    float awMask = awanRefMetal(awRv, 0.04, gl_FragCoord.xy) * AWAN_METAL_KUAT;
                    vec3 awHasil = mix(_finalColor.rgb, vec3_splat(1.0), awMask);
                    _finalColor.rgb = mix(_finalColor.rgb, awHasil, fr);
                }
            }
        }

        //sisi
        if (max(abs(N.x), abs(N.z)) > 0.5) {
            float awEl = RmR.y;
            float awAtas = smoothstep(-SISI_HALUS, SISI_HALUS, awEl);
            vec3 sisiAtas = mix(vec3(0.1, 0.5, 1.0) * 1.2, vec3_splat(1.1), clamp(length(RmR.xz) / max(abs(RmR.y), 0.1 / max(lenWp, 0.001)) * 0.1, 0.05, 0.7));
            vec3 sisiBawah = vec3(212.0, 232.0, 255.0) / 255.0;
            _finalColor.rgb = mix(_finalColor.rgb, mix(sisiBawah, sisiAtas, awAtas), fr);

            vec3 soreAtas = vec3(0.1, 0.5, 1.0) * 1.2;
            vec3 soreBawah = vec3(1.0, 0.8, 0.1);
            _finalColor.rgb = mix(_finalColor.rgb, mix(soreBawah, soreAtas, awAtas), fr * sored * (1.0 - hujand));
        }

        //awan ref
        if (wp.y > -0.05 && !udw && max(abs(N.x), abs(N.z)) > 0.5) {
            vec3 awR = reflect(-V, NmC);
            if (awR.y > 0.0) {
                float awMask = awanRef(awR, AWAN_SPEED_DINDING, gl_FragCoord.xy);
                vec3 awHasil = mix(_finalColor.rgb, vec3_splat(1.0), awMask);
                _finalColor.rgb = mix(_finalColor.rgb, awHasil, fr);
            }
        }

        //bagian cekung (miring ke bawah) memantulkan langit lebih gelap supaya relief terasa dalam
        vec3 NmD = N;
        if (sheetOn) {
            NmD = normalmapN(N, nmT, nmB, normalmapDecode(sheetNrm, NORMALMAP_RELIEF_KUAT));
        }
        vec3 reliefLd = normalize(NORMALMAP_RELIEF_ARAH);
        float reliefLambat = dot(NmD, reliefLd) - dot(N, reliefLd);
        float reliefGelap = saturate((Rn.y - RmR.y) * 3.0 + max(-reliefLambat, 0.0) * NORMALMAP_REFL_GELAP_CAHAYA);
        _finalColor.rgb *= 1.0 - NORMALMAP_REFL_GELAP * reliefGelap * fr.x;

#if SPEC_SUN_AKTIF
        _finalColor.rgb += specCol * SPEC_FN(Rm, specS, specAx) * specFresnel(fr, metalAmt) * specGate;
#endif
        _finalColor.rgb = mix(sebelumMetal, _finalColor.rgb, metalAktif);
    }

#if METAL_DEBUG == 1
    if (metalic) {
        _finalColor.rgb = vec3(1.0, 0.0, 1.0);
    }
#elif METAL_DEBUG == 2
    if (metalic) {
        _finalColor.rgb = vec3_splat(metalAktif);
    }
#elif METAL_DEBUG == 3
    {
        float dbgA = oreTex.w * 255.0;
        _finalColor.rgb = (dbgA > 254.5) ? vec3(0.0, 1.0, 0.0) : ((abs(dbgA - 250.0) < 0.5) ? vec3(1.0, 0.0, 1.0) : vec3(1.0, 0.0, 0.0));
    }
#elif METAL_DEBUG == 4
    if (metalic && metalAktif > 0.001 && N.y > 0.5) {
        vec3 dbgRd = normalize(wp);
        vec3 dbgRf = reflect(dbgRd, NmR);
        vec4 dbgC = mul(u_viewProj, vec4(wp + dbgRf * SSR_METAL_JARAK, 1.0));
        if (dbgC.w <= 0.0) {
            _finalColor.rgb = vec3(1.0, 0.0, 0.0); // projection rejected
        } else {
            vec2 dbgUV = dbgC.xy / dbgC.w * 0.5 + 0.5;
#if SSR_FLIP_Y
            dbgUV.y = 1.0 - dbgUV.y;
#endif
            if (dbgUV.x < 0.0 || dbgUV.x > 1.0 || dbgUV.y < 0.0 || dbgUV.y > 1.0) {
                _finalColor.rgb = vec3(1.0, 1.0, 0.0); // projected outside screen
            } else {
                vec2 dbgF = clamp(1.0 - abs(1.0 - abs(dbgUV)), 0.002, 0.998);
                _finalColor.rgb = texture2DLod(s_ScreenBuffer, dbgF, 0.0).rgb; // sampled screen buffer
            }
        }
    }
#endif

    //hujan
    if (!(udw && nether && akhir)) {
        _finalColor.rgb += vec3(-0.2, -0.1, -0.05) * dudan * (1.0 - malamd);

        //genangan
        if (hujand > 0.0) {
            float langitTerbuka = smoothstep(0.88, 0.94, uv1.y);
            float gn = genangan(p.xz) * langitTerbuka * hujand * step(0.5, N.y);
            vec3 gnBasah = mix(_finalColor.rgb, vec3_splat(dot(_finalColor.rgb, vec3_splat(0.333))), 0.4) * 0.7;
            vec3 gnKilap = mix(gnBasah, FogColor.rgb * 1.2 + 0.1, fresnel(vec3_splat(0.15), NdotV));
            _finalColor.rgb = mix(_finalColor.rgb, gnKilap, gn);
        }
    }

    //light
    if (!(akhir)) {
        float jitB = bayer8(gl_FragCoord.xy);
        float Lb = uv1.x + (jitB - 0.5) * 0.0625;
        float core = smoothstep(0.72, 0.94, Lb);
        core *= core;
        float night = 1.0 - siangd * 0.8;
        float flick = 0.9 + 0.1 * sin(ViewPositionAndTime.w * 3.0 + p.x * 0.7 + p.z * 0.7);
        float glow = core * night * flick * (1.0 - saturate(lenWp / 80.0));
        _finalColor.rgb += vec3(1.0, 0.55, 0.2) * glow * 0.6 * (1.0 - saturate(_finalColor.rgb));
    }

    float endK = (fctl.x < 0.01) ? END_DIM : 1.0;

    //underwater
    if (udw && !(nether && akhir)) {
        _finalColor.rgb *= UDW_COLOR;
        _finalColor.rgb += _finalColor.rgb * (vec3(0.0, 0.7, 1.0) * 1.15) * pow(v_lightmapUV.x * 0.5, 4.7);
        _finalColor.xyz *= ACESFilm(_finalColor.xyz);

        //caustic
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

    //nether
    if (nbNW > 0.001) {
        vec3 nBefore = _finalColor.rgb;
#if NETHER_GAYA_BARU
#if NETHER_BIOME_GAYA
        vec3 nTint = nbMix3(NBG_TINT_W, NBG_TINT_C, NBG_TINT_V, NBG_TINT_S, NBG_TINT_B, nbG, nbGB);
        float nSat = nbMix1(NBG_SAT_W, NBG_SAT_C, NBG_SAT_V, NBG_SAT_S, NBG_SAT_B, nbG, nbGB);
        float nGelap = nbMix1(NBG_GELAP_W, NBG_GELAP_C, NBG_GELAP_V, NBG_GELAP_S, NBG_GELAP_B, nbG, nbGB);
        vec3 nCahaya = nbMix3(NBG_CAHAYA_W, NBG_CAHAYA_C, NBG_CAHAYA_V, NBG_CAHAYA_S, NBG_CAHAYA_B, nbG, nbGB);
        vec3 nFogWarna = nbMix3(NBG_FOG_W, NBG_FOG_C, NBG_FOG_V, NBG_FOG_S, NBG_FOG_B, nbG, nbGB);
        float nTerang = nbMix1(NBG_TERANG_W, NBG_TERANG_C, NBG_TERANG_V, NBG_TERANG_S, NBG_TERANG_B, nbG, nbGB);
        float nFogD = nbMix1(NBG_FOGD_W, NBG_FOGD_C, NBG_FOGD_V, NBG_FOGD_S, NBG_FOGD_B, nbG, nbGB);
#else
        vec3 nTint = NETHER_TINT;
        float nSat = NETHER_SATURASI;
        float nGelap = NETHER_GELAP;
        vec3 nCahaya = NETHER_CAHAYA_WARNA;
        vec3 nFogWarna = NETHER_FOG_WARNA;
        float nTerang = 1.0;
        float nFogD = 1.0;
#endif
        //1) coloring: dominan merah-kecoklatan, saturasi diturunkan supaya semua blok senada
        float nL = dot(_finalColor.rgb, vec3(0.299, 0.587, 0.114));
        vec3 nCol = mix(vec3_splat(nL) * nTint, _finalColor.rgb * nTint, nSat);
        nCol = mix(nCol, _finalColor.rgb, smoothstep(0.8, 1.0, uv1.x) * NB_SUMBER_ASLI);

        //2) pencahayaan: area tanpa cahaya blok digelapkan, area terang (lava, glowstone, shroomlight) menonjol dan hangat
        float nLight = smoothstep(NETHER_GELAP_MULAI, NETHER_GELAP_AKHIR, uv1.x);
        nCol *= mix(nGelap, 1.0, nLight);
        float nPulse = 0.93 + 0.07 * sin(ViewPositionAndTime.w * 2.5 + wp.x * 0.6 + wp.z * 0.6);
        nCol += nCahaya * pow(uv1.x, NETHER_CAHAYA_POW) * NETHER_CAHAYA_KUAT * nPulse * (1.0 - saturate(nCol));
        nCol = Tm(nCol) * NETHER_TERANG * nTerang;

        //3) fog: merah tebal, makin jauh makin menyatu ke warna latar (warna fog game)
        float nDist = lenKs / max(fctl.z, 1.0);
        vec3 nFogDekat = clamp(fclr.rgb * NETHER_FOG_PENGALI, 0.0, 1.0);
#if NETHER_BIOME_GAYA
        float nFarK = nbMix1(NBG_FARBLEND_W, NBG_FARBLEND_C, NBG_FARBLEND_V, NBG_FARBLEND_S, NBG_FARBLEND_B, nbG, nbGB);
        vec3 nFogCol = mix(nFogWarna, fclr.rgb, smoothstep(NETHER_FOG_LATAR_A, 1.0, nDist) * nFarK);
#elif NETHER_FOG_PAKAI_KONSTAN
        vec3 nFogCol = nFogWarna;
#else
        vec3 nFogCol = mix(nFogDekat, fclr.rgb, smoothstep(NETHER_FOG_LATAR_A, 1.0, nDist));
#endif
        float nFog = (1.0 - exp(-lenKs * NETHER_FOG_DENSITAS * nFogD)) * NETHER_FOG_MAX;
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

    //glow
    {
        float oreGlow = oreGlowCode(oreTex.w);
        if (v_ditheringAndMaskTinting.y > 0.5) {
            oreGlow = 0.0;
        }
        if (oreGlow > 0.0) {
            float gf = glowFactor(lenKs, uv1.y, wk, malamd);
            gf = mix(gf, glowNether(gf, lenKs, FogAndDistanceControl.z), nbNW);
            _finalColor.rgb = mix(_finalColor.rgb, oreTex.rgb * GLOW_DASAR, saturate(oreGlow * gf * GLOW_TETAP));
            _finalColor.rgb += glowBloom(oreTex.rgb * oreGlow * GLOW_INTENSITY * gf);
        }
    }

    //end
    if (akhir) {
        vec3 ec = _finalColor.rgb * END_BRIGHT * endK;
        ec = saturation(ec, END_SAT);
        vec3 eo = max(ec - vec3_splat(END_SHOULDER), vec3_splat(0.0));
        float ek = 1.0 - END_SHOULDER;
        ec = min(ec, vec3_splat(END_SHOULDER)) + ek * (vec3_splat(1.0) - exp(-eo / ek));

        float drl = max(max(-N.x, -N.z), -N.y);
        ec *= mix(vec3_splat(0.95), vec3_splat(0.5), drl * (1.0 - v_lightmapUV.x));
        _finalColor.rgb = mix(_finalColor.rgb, ec, endF);
    }

#elif defined(ALPHA_TEST)
    float dirAlpha = (max(min(N.r - N.b, 1.0), 0.0) + max(min(N.b - N.r, 1.0), 0.0));

    //coloring, saturation and tonemap
    if (kolor.g > kolor.r) {
        _finalColor.rgb *= max(1.1, 1.0 - dirAlpha);
    }
    if (!akhir) {
        _finalColor.rgb *= vec3_splat(1.7);
        _finalColor.rgb = saturation(_finalColor.rgb, 1.2);
        _finalColor.xyz *= ACESFilm(_finalColor.xyz);
        _finalColor.xyz = Tm(_finalColor.xyz);
    }


    //dirlight
    if (!(kolor.g > kolor.r)) {
        float dir = max(N.x, -N.z);
        _finalColor.xyz *= mix(vec3_splat(0.95), vec3_splat(0.558), dir * (1.0 - v_lightmapUV.x) * (1.0 - dirAlpha) * (1.0 - duskW));
    }

    //dirlight fajar senja
    float dusG = (1.0 - pow(v_lightmapUV.x * 0.9, 4.7)) * (1.0 - goa) * (1.0 - hujand);
    _finalColor.xyz *= mix(vec3_splat(1.0), SUN_TERANG, sunFace * dusG);
    _finalColor.xyz *= mix(vec3_splat(1.0), SUN_GELAP, sunDark * dusG);
    _finalColor.xyz *= mix(vec3_splat(1.0), SORE_WARNA, duskW * SORE_KUAT * soreWin);
#if SUNGLOW_AKTIF
    //sunglow
    {
        float sgGate = uv1.y * (1.0 - hujand) * (1.0 - isnether) * (1.0 - isakhir) * (1.0 - isudw);
        vec3 sgC = sunGlowTerrain(normalize(wp), saturate(lenKs / FogAndDistanceControl.z)) * SUNGLOW_KUAT * sgGate;
#if SUNGLOW_TES
        _finalColor.rgb = vec3_splat(0.0) + sgC;
#else
        _finalColor.rgb += sgC;
#endif
    }
#endif
    _finalColor.xyz += _finalColor.xyz * WIN_WARNA * winAmt;
    _finalColor.xyz = mix(_finalColor.xyz, vec3(1.0, 0.0, 0.0), sunFace * sunDbg);
    _finalColor.xyz = mix(_finalColor.xyz, vec3(0.0, 0.0, 1.0), sunDark * sunDbg);
    if (kolor.g > kolor.r) {
        _finalColor.rgb = mix(_finalColor.rgb, _finalColor.rgb * 0.55, dirAlpha * (1.0 - v_lightmapUV.x));
    }

    //shadow
    float shadowRaw = smoothstep(1.0, 0.95, uv1.y);
    float shadow = shadowRaw;
    shadow *= (1.0 - uv1.x);
    shadow *= (1.0 - hujand) * (1.0 - hujand) * (1.0 - hujand) * (1.0 - hujand) * (1.0 - hujand);
    shadow = mix(0.0, 0.65, shadow);
    float endK = (fctl.x < 0.01) ? END_DIM : 1.0;

    //bayangan awan
#if BAYANG_AWAN
    if (N.y > -0.5) {
        float bAktif = smoothstep(0.05, 0.3, wk) * (1.0 - hujand) * (1.0 - isudw) * (1.0 - isnether) * (1.0 - isakhir) * (1.0 - shadowRaw);
        if (bAktif > 0.001) {
            float bDy = BAYANG_AWAN_TINGGI / sqrt(dot(wp.xz, wp.xz) + BAYANG_AWAN_TINGGI * BAYANG_AWAN_TINGGI);
            float bMask = awanBayang(wp.xz / BAYANG_AWAN_TINGGI, gl_FragCoord.xy) * smoothstep(0.0, 0.12, bDy);
            _finalColor.rgb = mix(_finalColor.rgb, vec3(0.0, 0.0, 0.12), BAYANG_AWAN_KUAT * bMask * bAktif);
        }
    }
#endif

    //metalic
    float metalAmt = sheetOn ? saturate(sheetData.g * METAL_GAIN) : 1.0;
    bool metalic = (int(oreTex.w * 255.0 + 0.5) == 250) || (sheetOn && sheetData.g > METAL_MIN);
    if (v_ditheringAndMaskTinting.y > 0.5) {
        metalic = false;
    }
    float metalAktif = smoothstep(0.05, 0.3, wk) * (1.0 - hujand) * (1.0 - isudw) * (1.0 - isnether) * (1.0 - isakhir) * (1.0 - METAL_SHADOW_KUAT * shadow / 0.65) * mix(1.0, 1.0 - shadowRaw, float(REF_TERTUTUP_HILANG));
    if (metalic && metalAktif > 0.001) {
        vec3 sebelumMetal = _finalColor.rgb;

        //normalmap
        vec3 Nm = N;
        if (sheetOn) {
            Nm = normalmapN(N, nmT, nmB, normalmapDecode(sheetNrm, NORMALMAP_KUAT));
        }
        float NdotVm = clamp(dot(Nm, V), 0.001, 1.0);
        vec3 fr = fresnel(vec3_splat(0.3), NdotVm) * metalAmt;
        vec3 Rn = reflect(-V, N);
        vec3 Rm = reflect(-V, Nm);

        //lantai
        if (N.y > 0.5) {
            _finalColor.rgb = mix(_finalColor.rgb, mix(vec3(0.1, 0.5, 1.0) * 1.2, vec3_splat(1.1), saturate(lenKs / 90.0 + (Rn.y - Rm.y) * NORMALMAP_SKY_KUAT)), fr);

            //awan ref
            if (!udw) {
                vec3 awRv = reflect(wp, Nm);
                if (awRv.y > 0.0) {
                    float awMask = awanRefMetal(awRv, 0.04, gl_FragCoord.xy) * AWAN_METAL_KUAT;
                    vec3 awHasil = mix(_finalColor.rgb, vec3_splat(1.0), awMask);
                    _finalColor.rgb = mix(_finalColor.rgb, awHasil, fr);
                }
            }
        }

        //sisi
        if (max(abs(N.x), abs(N.z)) > 0.5) {
            float awEl = Rm.y;
            float awAtas = smoothstep(-SISI_HALUS, SISI_HALUS, awEl);
            vec3 sisiAtas = mix(vec3(0.1, 0.5, 1.0) * 1.2, vec3_splat(1.1), clamp(length(Rm.xz) / max(abs(Rm.y), 0.1 / max(lenWp, 0.001)) * 0.1, 0.05, 0.7));
            vec3 sisiBawah = vec3(212.0, 232.0, 255.0) / 255.0;
            _finalColor.rgb = mix(_finalColor.rgb, mix(sisiBawah, sisiAtas, awAtas), fr);

            vec3 soreAtas = vec3(0.1, 0.5, 1.0) * 1.2;
            vec3 soreBawah = vec3(1.0, 0.8, 0.1);
            _finalColor.rgb = mix(_finalColor.rgb, mix(soreBawah, soreAtas, awAtas), fr * sored * (1.0 - hujand));
        }

        //awan ref
        if (wp.y > -0.05 && !udw && max(abs(N.x), abs(N.z)) > 0.5) {
            vec3 awR = reflect(-V, Nm);
            if (awR.y > 0.0) {
                float awMask = awanRef(awR, AWAN_SPEED_DINDING, gl_FragCoord.xy);
                vec3 awHasil = mix(_finalColor.rgb, vec3_splat(1.0), awMask);
                _finalColor.rgb = mix(_finalColor.rgb, awHasil, fr);
            }
        }

#if SPEC_SUN_AKTIF
        _finalColor.rgb += specCol * SPEC_FN(Rm, specS, specAx) * specFresnel(fr, metalAmt) * specGate;
#endif
        _finalColor.rgb = mix(sebelumMetal, _finalColor.rgb, metalAktif);
    }

    //end
    if (akhir) {
        vec3 ec = _finalColor.rgb * END_BRIGHT * endK;
        ec = saturation(ec, END_SAT);
        vec3 eo = max(ec - vec3_splat(END_SHOULDER), vec3_splat(0.0));
        float ek = 1.0 - END_SHOULDER;
        ec = min(ec, vec3_splat(END_SHOULDER)) + ek * (vec3_splat(1.0) - exp(-eo / ek));

        float drl = max(-N.x, -N.z);
        ec *= mix(vec3_splat(0.85), vec3_splat(0.65), drl * (1.0 - pow(v_lightmapUV.x * 0.9, 4.7)));
        _finalColor.rgb = mix(_finalColor.rgb, ec, endF);
    }

    //underwater
    if (udw) {
        _finalColor.rgb *= UDW_COLOR;
        _finalColor.rgb += _finalColor.rgb * (vec3(0.0, 0.7, 1.0) * 1.15) * pow(v_lightmapUV.x * 0.9, 4.7);

        //caustic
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

    //glow
    {
        float oreGlow = oreGlowCode(oreTex.w);
        if (oreGlow > 0.0) {
            float gf = glowFactor(lenKs, uv1.y, wk, malamd);
            gf = mix(gf, glowNether(gf, lenKs, FogAndDistanceControl.z), nbNW);
            _finalColor.rgb = mix(_finalColor.rgb, oreTex.rgb * GLOW_DASAR, saturate(oreGlow * gf * GLOW_TETAP));
            _finalColor.rgb += glowBloom(oreTex.rgb * oreGlow * GLOW_INTENSITY * gf);
        }
    }

#elif defined(TRANSPARENT)
    bool banyu = (kolor.b > kolor.g || kolor.b > kolor.r);

    //coloring, saturation and tonemap
    if (!(banyu)) {
        if (!akhir) {
            _finalColor.rgb *= vec3_splat(1.7);
            _finalColor.rgb = saturation(_finalColor.rgb, 1.2);
            if (!(udw)) {
                _finalColor.xyz *= ACESFilm(_finalColor.xyz);
            }
            _finalColor.xyz = Tm(_finalColor.xyz);
        }

        //shadow
        float shadowRaw = smoothstep(1.0, 0.95, uv1.y);
        float shadow = shadowRaw;
        shadow *= (1.0 - uv1.x);
        shadow *= (1.0 - hujand) * (1.0 - hujand) * (1.0 - hujand) * (1.0 - hujand) * (1.0 - hujand);
        shadow = mix(0.0, 0.65, shadow);

        //bayangan awan
    #if BAYANG_AWAN
        if (N.y > -0.5) {
            float bAktif = smoothstep(0.05, 0.3, wk) * (1.0 - hujand) * (1.0 - isudw) * (1.0 - isnether) * (1.0 - isakhir) * (1.0 - shadowRaw);
            if (bAktif > 0.001) {
                float bDy = BAYANG_AWAN_TINGGI / sqrt(dot(wp.xz, wp.xz) + BAYANG_AWAN_TINGGI * BAYANG_AWAN_TINGGI);
                float bMask = awanBayang(wp.xz / BAYANG_AWAN_TINGGI, gl_FragCoord.xy) * smoothstep(0.0, 0.12, bDy);
                _finalColor.rgb = mix(_finalColor.rgb, vec3(0.0, 0.0, 0.12), BAYANG_AWAN_KUAT * bMask * bAktif);
            }
        }
    #endif

        //refleksi
        float refTutup = mix(1.0 - shadow / 0.65, 1.0 - shadowRaw, float(REF_TERTUTUP_HILANG));
        float refAktif = smoothstep(0.05, 0.3, wk) * (1.0 - hujand) * (1.0 - isudw) * (1.0 - isnether) * (1.0 - isakhir) * refTutup;
        vec3 sebelumRef = _finalColor.rgb;
        vec3 fr = fresnel(vec3_splat(0.3), NdotV);

        //lantai
        if (N.y > 0.5) {
            _finalColor.rgb = mix(_finalColor.rgb, mix(_finalColor.rgb, mix(vec3(0.1, 0.5, 1.0) * 1.2, vec3_splat(1.1), saturate(lenWp / 70.0)), fr), siangd * (1.0 - hujand));
            _finalColor.rgb = mix(_finalColor.rgb, mix(_finalColor.rgb, mix(vec3(0.1, 0.5, 1.0) * 1.2, vec3(1.0, 0.8, 0.1), saturate(lenWp / 70.0)), fr), sored * (1.0 - hujand));

            //awan ref
            if (!udw) {
                float awShd = awanRefMetal(vec3(wp.x, -wp.y, wp.z), AWAN_SPEED, gl_FragCoord.xy);
                float awSiang = smoothstep(0.2, 0.8, wk);
                float awMask = awShd * AWAN_AIR_KUAT * refTutup * (1.0 - hujand) * awSiang;
                vec3 awHasil = mix(_finalColor.rgb, vec3_splat(1.0), awMask);
                _finalColor.rgb = mix(_finalColor.rgb, awHasil, fresnel(vec3_splat(0.4), NdotV));
            }
        }

        //sisi
        if (max(abs(N.x), abs(N.z)) > 0.5) {
            float awEl = wp.y / max(lenWp, 0.001);
            float awAtas = smoothstep(-SISI_HALUS, SISI_HALUS, awEl);
            vec3 sisiAtas = mix(vec3(0.1, 0.5, 1.0) * 1.2, vec3_splat(1.1), clamp(length(wp.xz) / max(abs(wp.y), 0.1) * 0.1, 0.05, 0.7));
            vec3 sisiBawah = vec3(212.0, 232.0, 255.0) / 255.0;
            _finalColor.rgb = mix(_finalColor.rgb, mix(sisiBawah, sisiAtas, awAtas), fr);

            vec3 soreAtas = vec3(0.1, 0.5, 1.0) * 1.2;
            vec3 soreBawah = vec3(1.0, 0.8, 0.1);
            _finalColor.rgb = mix(_finalColor.rgb, mix(soreBawah, soreAtas, awAtas), fr * sored * (1.0 - hujand));

            //awan ref
            if (wp.y > -0.05 && !udw) {
                float awMask = awanRef(reflect(-V, N), AWAN_SPEED_DINDING, gl_FragCoord.xy);
                _finalColor.rgb = mix(_finalColor.rgb, mix(_finalColor.rgb, vec3_splat(1.0), awMask), fr);
            }
        }
#if SPEC_SUN_AKTIF
        _finalColor.rgb += specCol * SPEC_FN(reflect(-V, N), specS, specAx) * specFresnel(fr, 1.0) * specGate;
#endif
        _finalColor.rgb = mix(sebelumRef, _finalColor.rgb, refAktif);
    }

    //air
    if (banyu) {
        vec3 f0 = vec3_splat(0.05);
        float tm = ViewPositionAndTime.w;

        //gambar ombak
        float wave = ombakAir(p.xz, tm) * 0.85;

        //warna air
        _finalColor = vec4(0.3, 0.5, 1.0, 1.0) * 0.7 * siangd * (1.0 - hujand);
        _finalColor += vec4(0.3, 0.5, 0.7, 1.2) * 0.5 * malamd * (1.0 - hujand);
        _finalColor.rgb += vec3_splat(0.5) * 0.3 * hujand;
        _finalColor.rgb += vec3(0.1, 0.5, 1.0) * sored * (1.0 - hujand);
        _finalColor.rgb = satuR(_finalColor.rgb, 1.2) * siangd * (1.0 - goa);
        _finalColor.rgb += vec3(0.3, 0.5, 0.7) * goa;

        //gradasi malam
        float gradAir = mix(0.1, 1.0, smoothstep(AIR_GRAD_MULAI, AIR_GRAD_PENUH, lenWp));
        vec3 airMalam = mix(vec3_splat(0.1), vec3(0.1, 0.5, 1.0), gradAir);
        _finalColor.rgb += airMalam * malamd * (1.0 - hujand) * (1.0 - goa) * 0.6;

        //transparansi air
        _finalColor.a = lenWp / 15.0;
        _finalColor.a *= 1.5;

        //wave air
        _finalColor.rgb += wave * 0.1 * vec3(0.3, 0.5, 1.0) * 0.7 * malamd;
        _finalColor.rgb += wave * 0.1 * vec3_splat(1.0) * 0.3 * hujand;

        //warna air hujan
        float rdY = normalize(wp).y;
        float rGrad = clamp(sqrt(max(1.0 - rdY * rdY, 0.0)) * 1.6, 0.1, 1.0);
        vec3 airHujan = mix(vec3_splat(0.45), vec3_splat(0.2), rGrad);
        _finalColor.rgb = mix(_finalColor.rgb, airHujan + wave * 0.03, hujand * smoothstep(0.1, 0.4, wk) * (1.0 - isudw));
        //riak siang hari
        _finalColor.rgb += (wave - 0.42) * 0.5 * OMBAK_KUAT_SIANG * vec3(0.45, 0.7, 1.0) * siangd * (1.0 - hujand);

        //air di dalam gua jadi abu-abu
        _finalColor.rgb = mix(_finalColor.rgb, AIR_GOA_WARNA, goa * AIR_GOA_ABU);

        //shadow block di air
        float shadowAir = smoothstep(1.0, 0.95, uv1.y);
        shadowAir *= (1.0 - uv1.x);
        shadowAir *= (1.0 - hujand) * (1.0 - hujand) * (1.0 - hujand) * (1.0 - hujand) * (1.0 - hujand);
        shadowAir = mix(0.0, 0.65, shadowAir);
        float skyOpenAir = mix(1.0, 1.0 - smoothstep(1.0, 0.95, uv1.y), float(REF_TERTUTUP_HILANG));
        float airFrK = mix(1.0, 1.0 - smoothstep(1.0, 0.95, uv1.y), float(AIR_FRESNEL_GOA_HILANG));

        //refleksi awan di air
        if (N.y > 0.5 && !udw) {
            vec3 awWn = normalize(vec3(wp.x, -wp.y, wp.z));
            float awDy = awWn.y;
            vec2 awBase = vec2(AWAN_SX * awWn.x, AWAN_SZ * awWn.z) / max(awWn.y, 0.02) * AWAN_REF_SKALA + wave * 0.05;
            float awDh = bayer8(gl_FragCoord.xy);
            float awShd = 0.0;
            float awMm = 1.0;
            float awSc = 1.4;
            for (int awI = 0; awI < 12; awI++) {
                awSc /= 1.009;
                awMm *= 0.96;
                float awAwan = step(0.88, hashAwan(floor(awBase * awSc + awDh * 0.02 + tm * AWAN_SPEED)));
                awShd = mix(awShd, awMm, awAwan);
            }
            float awSiang = smoothstep(0.2, 0.8, wk);
            float awMask = awShd * smoothstep(0.0, 0.12, awDy) * AWAN_AIR_KUAT * (1.0 - shadowAir / 0.65) * skyOpenAir * (1.0 - hujand) * awSiang;
            vec3 awHasil = mix(_finalColor.rgb, vec3_splat(1.0), awMask);
            _finalColor.rgb = mix(_finalColor.rgb, awHasil, fresnel(vec3_splat(0.4), NdotV));
        }

        _finalColor.rgb = mix(_finalColor.rgb, _finalColor.rgb * vec3(0.7, 0.82, 1.0), shadowAir * (0.6 + wave * 0.4));

        //fresnel air
        _finalColor.rgb += fresnel(f0, NdotV) * 0.7 * (1.0 - malamd) * skyOpenAir * airFrK;

        //ssr
#if SSR_AKTIF
        {
            vec3 ssrRd = normalize(wp);
            if (N.y > 0.5 && !udw && ssrRd.y < 0.0 && hujand < SSR_HUJAN_MATI) {
                float ssrWx = ombakAir(p.xz + vec2(0.06, 0.0), tm) * 0.85 - wave;
                float ssrWz = ombakAir(p.xz + vec2(0.0, 0.06), tm) * 0.85 - wave;
                vec3 ssrNw = normalize(vec3(-ssrWx * SSR_RIPPLE, 1.0, -ssrWz * SSR_RIPPLE));
                vec3 ssrRf = reflect(ssrRd, ssrNw);
                vec4 ssrC = mul(u_viewProj, vec4(wp + ssrRf * SSR_JARAK, 1.0));
                if (ssrC.w > 0.0) {
                    vec2 ssrUV = ssrC.xy / ssrC.w * 0.5 + 0.5;
    #if SSR_FLIP_Y
                    ssrUV.y = 1.0 - ssrUV.y;
    #endif
                    vec2 ssrM = max(-ssrUV, ssrUV - 1.0);
                    float ssrEdge = saturate(max(max(ssrM.x, ssrM.y), 0.0) / SSR_TEPI);
                    ssrEdge = 1.0 - ssrEdge * ssrEdge * (3.0 - 2.0 * ssrEdge);
                    vec2 ssrF = clamp(1.0 - abs(1.0 - abs(ssrUV)), 0.002, 0.998);
                    vec3 ssrCol = texture2DLod(s_ScreenBuffer, ssrF, 0.0).rgb;
                    float ssrLangit = 1.0;
    #if SSR_LANGIT_BUANG
                    vec2 ssrN = ssrF;
        #if SSR_FLIP_Y
                    ssrN.y = 1.0 - ssrN.y;
        #endif
                    vec4 ssrFar = mul(u_invViewProj, vec4(ssrN * 2.0 - 1.0, 1.0, 1.0));
                    vec3 ssrDir = ssrFar.xyz / ssrFar.w;
                    float ssrDy = ssrDir.y / max(length(ssrDir), 0.0001);
                    ssrLangit = 1.0 - smoothstep(-SSR_LANGIT_GESER, SSR_LANGIT_LEMBUT - SSR_LANGIT_GESER, ssrDy);
    #endif
    #if SSR_WARNA_BUANG
                    float ssrSkyD = length(ssrCol - fclr.rgb);
                    float ssrMn = min(ssrCol.r, min(ssrCol.g, ssrCol.b));
                    float ssrMx = max(ssrCol.r, max(ssrCol.g, ssrCol.b));
                    float ssrAwan = smoothstep(SSR_AWAN_PUTIH - 0.08, SSR_AWAN_PUTIH, ssrMn) * (1.0 - smoothstep(0.06, 0.14, ssrMx - ssrMn));
                    ssrLangit *= smoothstep(SSR_WARNA_FOG * 0.5, SSR_WARNA_FOG, ssrSkyD) * (1.0 - ssrAwan);
    #endif
                    float ssrFr = max(pow(1.0 - NdotV, SSR_FRESNEL_POW), SSR_MIN);
                    float ssrTutup = mix(1.0, saturate(uv1.y * 1.5), float(SSR_TERTUTUP));
                    float ssrK = ssrFr * ssrEdge * ssrTutup * ssrLangit * SSR_KUAT * (1.0 - hujand);
                    _finalColor.rgb = mix(_finalColor.rgb, ssrCol, ssrK);
                    _finalColor.a = max(_finalColor.a, ssrK * SSR_ALFA);
                }
            }
        }
#endif


#if SPEC_SUN_AKTIF
        if (N.y > 0.5 && !udw) {
            float wRx = ombakAir(p.xz + vec2(0.06, 0.0), tm) * 0.85 - wave;
            float wRz = ombakAir(p.xz + vec2(0.0, 0.06), tm) * 0.85 - wave;
            vec3 Nw = normalize(vec3(-wRx, 0.06 / max(SPEC_AIR_RIPPLE, 0.001), -wRz));
            vec3 spC = SPEC_FN(reflect(-V, Nw), specS, specAx);
            float spF = max(fresnel(vec3_splat(0.2), NdotV).x, SPEC_FR_MIN);
            float spK = spF * specGate * (1.0 - hujand) * (1.0 - shadowAir / 0.65) * airFrK;
            //kontribusi specular dibuat tetap setelah blending, tidak ikut membesar saat air makin buram (jarak/ketinggian)
            vec3 sVec = specCol * spC * spK;
            float sMax = max(sVec.r, max(sVec.g, sVec.b));
            float aNew = max(_finalColor.a, saturate(sMax * SPEC_AIR_ALFA));
            _finalColor.rgb += sVec / max(aNew, 0.001);
            _finalColor.a = aNew;
        }
#endif

        //bintang di air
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

        //underwater
        float uw = float(fctl.x == 0.0 && fctl.y < 0.8 && (FogColor.z > FogColor.x || FogColor.y > FogColor.x));
        if (uw > 0.5 && N.y < -0.5) {
            _finalColor.rgb = mix(_finalColor.rgb, vec3(0.1, 0.45, 0.9), 0.85);
            _finalColor.rgb += fresnel(f0, NdotV) * 0.5 * (1.0 - malamd) * airFrK;

            //transparansi air
            _finalColor.a = lenWp / 15.0 + wave * 0.05;
            _finalColor.a *= 1.5;

            //snell window
            vec3 snellAir = _finalColor.rgb;
            float snellDay = smoothstep(0.05, 0.4, wk);
            vec3 snellV = normalize(wp);
            float snellCos = snellV.y + wave * SNELL_DISTORSI;
            float snellWin = smoothstep(SNELL_SUDUT - SNELL_LEMBUT, SNELL_SUDUT + SNELL_LEMBUT, snellCos);
            float snellRim = smoothstep(SNELL_LEMBUT * 3.0, 0.0, abs(snellCos - SNELL_SUDUT));

            //langit jendela
            float sinW = sqrt(max(1.0 - saturate(snellCos) * saturate(snellCos), 0.0));
            float sinA = min(sinW * SNELL_INDEKS, 1.0);
            float cosA = sqrt(max(1.0 - sinA * sinA, 0.0));
            float sinAD = clamp(sinA + wave * SNELL_DISTORSI, 0.0, 1.0);
            vec2 hdir = normalize(snellV.xz + vec2(0.0001, 0.0001));
            vec3 dA = vec3(hdir.x * sinA, cosA, hdir.y * sinA);
            float sGrad = clamp(pow(sinAD, SNELL_PUSAT) * 1.6, 0.1, 1.0);
            vec3 cPagiS = mix(vec3(0.1, 0.5, 1.0) * 0.7, mix(vec3(0.1, 0.5, 1.0) * 0.7, vec3_splat(1.0), SNELL_PUTIH), sGrad);
            vec3 cSoreS = mix(vec3(0.1, 0.5, 1.0) * 0.2, vec3(1.0, 0.8, 0.1), sGrad);
            vec3 cMalamS = mix(vec3_splat(0.1), vec3(0.1, 0.5, 1.0) * SNELL_MALAM_BIRU, sGrad);
            float sDay = smoothstep(0.15, 0.7, wk);
            vec3 langitS = mix(cMalamS, cPagiS, sDay);
            langitS = mix(langitS, cSoreS, saturate(sored * 2.0) * 0.7);

            //awan jendela
            vec2 cBase = dA.xz / max(dA.y, 0.02) + vec2_splat(wave * SNELL_DISTORSI);
            float cShd = 0.0;
            float cMm = 1.0;
            float cSc = 1.4;
            for (int i = 0; i < 12; i++) {
                cSc /= 1.009;
                cMm *= 0.96;
                float cAw = step(0.88, hashLangit(floor(cBase * cSc + vec2_splat(tm * 0.04))));
                cShd = mix(cShd, cMm, cAw);
            }
            float cMask = cShd * smoothstep(0.0, 0.12, dA.y) * sDay;
            langitS = mix(langitS, vec3_splat(1.0), cMask) * SNELL_LANGIT;
            langitS = mix(langitS, snellAir * (0.3 + 0.7 * snellDay), smoothstep(SNELL_TEPI_MULAI, 1.0, sinAD) * mix(SNELL_TEPI_MALAM, SNELL_TEPI, sDay));

            //bintang jendela
            vec2 stP = dA.xz * SNELL_BINTANG_SKALA;
            vec2 stI = floor(stP);
            float stH = hashLangit(stI + vec2(7.3, 7.3));
            vec2 stO = (vec2(hashLangit(stI + vec2(3.1, 3.1)), hashLangit(stI + vec2(8.7, 8.7))) - 0.5) * 0.5;
            float stD = smoothstep(0.12, 0.0, length(fract(stP) - 0.5 - stO));
            float stKedip = 0.5 + 0.5 * sin(tm * 2.5 + stH * 60.0);
            float stM = step(1.0 - SNELL_BINTANG_DENSITAS, stH) * stD * stKedip * (1.0 - snellDay) * smoothstep(0.05, 0.25, dA.y);
            langitS += vec3_splat(stM * SNELL_BINTANG_TERANG);

            vec3 snellTir = snellAir * SNELL_GELAP * (0.3 + 0.7 * snellDay);

    #if SSR_AKTIF && SSR_UDW_AKTIF
            //ssr bawah air
            if (hujand < SSR_HUJAN_MATI) {
                float ssrUm = 1.0 - smoothstep(SNELL_SUDUT - SNELL_LEMBUT * SSR_UDW_CELAH, SNELL_SUDUT - SNELL_LEMBUT, snellCos);
                if (ssrUm > 0.001) {
                    float ssrUx = ombakAir(p.xz + vec2(0.06, 0.0), tm) * 0.85 - wave;
                    float ssrUz = ombakAir(p.xz + vec2(0.0, 0.06), tm) * 0.85 - wave;
                    vec3 ssrUN = normalize(vec3(-ssrUx * SSR_RIPPLE, -1.0, -ssrUz * SSR_RIPPLE));
                    vec3 ssrUR = reflect(snellV, ssrUN);
                    vec4 ssrUC = mul(u_viewProj, vec4(wp + ssrUR * SSR_UDW_JARAK, 1.0));
                    if (ssrUC.w > 0.0) {
                        vec2 ssrUV = ssrUC.xy / ssrUC.w * 0.5 + 0.5;
        #if SSR_FLIP_Y
                        ssrUV.y = 1.0 - ssrUV.y;
        #endif
                        vec2 ssrUM = max(-ssrUV, ssrUV - 1.0);
                        float ssrUE = saturate(max(max(ssrUM.x, ssrUM.y), 0.0) / SSR_TEPI);
                        ssrUE = 1.0 - ssrUE * ssrUE * (3.0 - 2.0 * ssrUE);
                        vec2 ssrUF = clamp(1.0 - abs(1.0 - abs(ssrUV)), 0.002, 0.998);
                        vec3 ssrUCol = texture2DLod(s_ScreenBuffer, ssrUF, 0.0).rgb;
                        snellTir = mix(snellTir, ssrUCol, SSR_UDW_KUAT * ssrUE * ssrUm);
                    }
                }
            }
    #endif
            _finalColor.rgb = mix(snellTir, langitS, snellWin) + vec3(0.2, 0.45, 0.6) * snellRim * 0.4 * snellDay;
            _finalColor.a = mix(0.95, 1.0, snellWin);
        }
    }

    //glow
    {
        float oreGlow = oreGlowCode(oreTex.w);
        if (v_ditheringAndMaskTinting.y > 0.5) {
            oreGlow = 0.0;
        }
        if (oreGlow > 0.0) {
            float gf = glowFactor(lenKs, uv1.y, wk, malamd);
            gf = mix(gf, glowNether(gf, lenKs, FogAndDistanceControl.z), nbNW);
            _finalColor.rgb = mix(_finalColor.rgb, oreTex.rgb * GLOW_DASAR, saturate(oreGlow * gf * GLOW_TETAP));
            _finalColor.rgb += glowBloom(oreTex.rgb * oreGlow * GLOW_INTENSITY * gf);
        }
    }
#endif

    //fog
#if defined(OPAQUE)
    if (!(akhir)) {
        vec4 fgst = mix(_finalColor, mix(_finalColor, fogS * sqrt(vec4(1.1, 1.1, 1.1, 1.0)), Apa * saturate(lenKs / 100.0)), (1.0 - hujand));
        _finalColor = fgst;
        _finalColor = mix(_finalColor, mix(_finalColor, fogS * sqrt(vec4(0.8, 0.8, 0.8, 1.0)), Apa * saturate(lenKs / 20.0)), dudan);
        _finalColor = mix(_finalColor, mix(_finalColor, fogS * sqrt(vec4(0.8, 0.8, 0.8, 1.0)), Apa * saturate(lenKs / FOG_HUJAN_JARAK)), hujand);
        if (udw) {
            _finalColor = mix(_finalColor, vec4(udwFogCol, 1.0), udwFog(lenKs));
        }
    }
#elif defined(ALPHA_TEST)
    _finalColor = mix(_finalColor, mix(_finalColor, fogS * sqrt(vec4(1.1, 1.1, 1.1, 1.0)), Apa * saturate(length(-ks) / 100.0)), (1.0 - hujand));
    _finalColor = mix(_finalColor, mix(_finalColor, fogS * sqrt(vec4(0.8, 0.8, 0.8, 1.0)), Apa * saturate(length(-ks) / FOG_HUJAN_JARAK)), hujand);
    if (udw) {
        _finalColor = mix(_finalColor, vec4(udwFogCol, 1.0), udwFog(lenKs));
    }
#elif defined(TRANSPARENT)
    _finalColor = mix(_finalColor, mix(_finalColor, fogS * sqrt(vec4(1.1, 1.1, 1.1, 1.0)), Apa * saturate(length(-wp) / 100.0)), (1.0 - hujand));
    _finalColor = mix(_finalColor, mix(_finalColor, fogS * sqrt(vec4(0.8, 0.8, 0.8, 1.0)), Apa * saturate(length(-wp) / FOG_HUJAN_JARAK)), hujand);
    if (udw) {
        _finalColor.rgb = mix(_finalColor.rgb, udwFogCol, udwFog(lenWp));
    }
#endif

#if defined(OPAQUE) || defined(ALPHA_TEST)
    //god rays
    if (udw && wk > 0.05) {
        float grJarak = smoothstep(1.0, GODRAY_DEKAT, lenWp) * (1.0 - smoothstep(GODRAY_JAUH_MIN, GODRAY_JAUH_MAX, lenWp));
        float grGate = grJarak * uv1.y * uwIn;
        if (grGate > 0.001) {
            float grDens = godRayFog(p, wp, gl_FragCoord.xy);
            float grBawah = smoothstep(-0.7, -0.2, N.y);
            float grA = grDens * grGate * wk * grBawah * GODRAY_POWER;
            _finalColor.rgb = mix(_finalColor.rgb, vec3(0.5, 1.05, 1.2), saturate(grA));
        }
    }
#endif

    //debug fog
    if (SUN_DEBUG > 1.5) {
        float dbgT = ViewPositionAndTime.w / 1200.0;
        _finalColor.rgb = (SUN_DEBUG > 4.5) ? vec3(fract(dbgT), mod(floor(dbgT), 8.0) / 7.0, fract(ViewPositionAndTime.w / 60.0)) : ((SUN_DEBUG > 3.5) ? vec3(duskW, duskWarm, duskWk) : ((SUN_DEBUG > 2.5) ? vec3_splat(FogColor.a) : FogColor.rgb));
    }

#if NETHER_BIOME_DEBUG
    {
        vec3 nbWarna = nbWastes * vec3(1.0, 0.5, 0.1) + nbCrimson * vec3(1.0, 0.0, 0.0) + nbWarped * vec3(0.5, 0.0, 1.0) + nbSoul * vec3(0.0, 1.0, 1.0) + nbBasalt * vec3(0.8, 0.8, 0.8);
        vec3 nbDbg = nbWarna;
        if (NETHER_BIOME_DEBUG == 2) nbDbg = vec3_splat(nbConf);
        if (NETHER_BIOME_DEBUG == 3) nbDbg = vec3(fctl.x, fctl.y, 0.0);
        if (NETHER_BIOME_DEBUG == 4) nbDbg = fclr.rgb;
        if (NETHER_BIOME_DEBUG == 5) nbDbg = vec3(nbLamaSoft, nbNW, nbConf);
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
