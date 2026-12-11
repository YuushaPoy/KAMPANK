$input v_color0, v_texcoord0, v_worldPos, v_quad

#include <bgfx_shader.sh>

#define SUN_BLOOM_AKTIF 1
#define SUN_BLOOM_KUAT 1.1
#define SUN_BLOOM_TEBAL 5.0
#define SUN_BLOOM_WARNA vec3(1.0, 0.82, 0.55)
#define MOON_BLOOM_KUAT 0.35
#define MOON_BLOOM_WARNA vec3(0.7, 0.8, 1.0)

SAMPLER2D_AUTOREG(s_SunMoonTexture);
uniform vec4 SunMoonColor;

void main() {
    vec4 col = SunMoonColor * texture2D(s_SunMoonTexture, v_texcoord0);
#if SUN_BLOOM_AKTIF
    //bloom
    float r = length(v_quad);
    float g = exp(-r * r * SUN_BLOOM_TEBAL) * (1.0 - smoothstep(0.6, 1.0, r));
    float rasio = length(dFdx(v_texcoord0)) / max(length(dFdx(v_quad)), 0.000001);
    float sun = step(0.35, rasio);
    float k = mix(MOON_BLOOM_KUAT, SUN_BLOOM_KUAT, sun) * g * SunMoonColor.a;
    vec3 wb = mix(MOON_BLOOM_WARNA, SUN_BLOOM_WARNA, sun);
    col.rgb += wb * k;
    col.a = clamp(col.a + k, 0.0, 1.0);
#endif
    gl_FragColor = col;
}
