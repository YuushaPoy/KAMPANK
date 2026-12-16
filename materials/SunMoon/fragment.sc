$input v_color0, v_texcoord0, v_worldPos, fclr, p

#include <bgfx_shader.sh>

SAMPLER2D_AUTOREG(s_SunMoonTexture);
uniform vec4 SunMoonColor;

#define SUN_P_SKALA 0.5
uniform vec4 FogAndDistanceControl;

//lingkaran: 1 di tengah, memudar di tepi radius
highp float bulat(highp vec2 q, highp float blur, highp float radius) {
    return 1.0 - smoothstep(radius - blur, radius, length(q));
}

void main() {
    float tebal = texture2D(s_SunMoonTexture, v_texcoord0).a;

    float hujan = smoothstep(0.66, 0.3, FogAndDistanceControl.x) * step(0.01, FogAndDistanceControl.x);
    float siang = pow(clamp(1.0 - fclr.r * 1.2, 0.0, 1.0), 0.4);
    float malam = pow(clamp(1.0 - fclr.r * 1.5, 0.0, 1.0), 1.2);
    float sore = clamp(fclr.r - fclr.g, 0.0, 0.5) * 2.0;

    //inti
    highp vec2 q = p.xz * SUN_P_SKALA;
    highp float inti = bulat(q * 1.5, 0.02, 0.05);
    //glow
    highp float glow = bulat(q, 1.0, 0.4);

    vec3 col = vec3_splat(inti);
    col += glow * 0.21 * (1.0 - malam);

    //bloom
    float blomA = clamp(1.0 - length(q - vec2(0.32, 0.0)) * 0.9, 0.0, 1.9);
    float blomB = clamp(1.0 - length(q + vec2(0.32, 0.0)) * 0.9, 0.0, 1.9);
    col += max(blomA, blomB) * 0.8 * glow * siang * (1.0 - malam) * (1.0 - sore);

    gl_FragColor = vec4(col, tebal * mix(1.0, 0.0, hujan));
}
