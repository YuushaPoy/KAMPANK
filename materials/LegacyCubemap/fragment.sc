$input v_texcoord0, v_dir

#include <bgfx_shader.sh>
#include <MinecraftRenderer.Materials/ColorUtil.dragonh>

uniform vec4 ColorGrading_OptimizeGammaCorrection;
uniform vec4 FogColor;
uniform vec4 ViewPositionAndTime;

SAMPLER2D_AUTOREG(s_MatTexture);

//LANGKAH 1 (tes dasar): matahari palsu di arah tetap + mode debug untuk cek uniform
#define FAKE_SUN_AKTIF 1
#define FAKE_SUN_ARAH vec3(0.7071, 0.35, -0.7071)   // sunrise = (+x, -z). Ubah untuk tes posisi
#define FAKE_SUN_WARNA vec3(1.0, 0.95, 0.7)
#define FAKE_SUN_INTI 0.14       // setengah diagonal belah ketupat (satuan tan sudut)
#define FAKE_SUN_GLOW 0.5        // terang glow
#define FAKE_SUN_GLOW_LEBAR 14.0 // makin besar makin sempit

//debug: 0 = mati, 1 = tampilkan FogColor di seluruh langit (hitam = uniform tidak sampai ke material ini), 2 = tampilkan jam (merah = fract(w/1200))
#define FAKE_DEBUG 0

void main() {
    vec4 diffuse = texture2D(s_MatTexture, v_texcoord0);
#if defined(TRANSPARENT_DEGAMMA)
    diffuse.rgb = degammaColor(diffuse.rgb, ColorGrading_OptimizeGammaCorrection.x != 0.0);
#endif

#if FAKE_SUN_AKTIF
    vec3 d = normalize(v_dir);
    vec3 S = normalize(FAKE_SUN_ARAH);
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
        diffuse.rgb += FAKE_SUN_WARNA * (core + glow);
    }
#endif

#if FAKE_DEBUG == 1
    diffuse.rgb = FogColor.rgb;
#endif
#if FAKE_DEBUG == 2
    diffuse.rgb = vec3(fract(ViewPositionAndTime.w / 1200.0), 0.0, 0.0);
#endif

    gl_FragColor = diffuse;
}
