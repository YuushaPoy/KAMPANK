$input v_texcoord0, v_dir

#include <bgfx_shader.sh>
#include <MinecraftRenderer.Materials/ColorUtil.dragonh>

uniform vec4 ColorGrading_OptimizeGammaCorrection;
uniform vec4 FogColor;
uniform vec4 ViewPositionAndTime;

SAMPLER2D_AUTOREG(s_MatTexture);

void main() {
    vec4 diffuse = texture2D(s_MatTexture, v_texcoord0);
#if defined(TRANSPARENT_DEGAMMA)
    diffuse.rgb = degammaColor(diffuse.rgb, ColorGrading_OptimizeGammaCorrection.x != 0.0);
#endif
#if (1)
    diffuse = vec4(0.0, 0.0, 0.0, 0.0);
#if defined(FORCE_FORWARD_PBR_OPAQUE)
    discard;
#endif
#endif

#if (1)
    vec3 d = normalize(v_dir);
    vec3 S = normalize((vec3(0.7071, 0.35, -0.7071)));
    float dd = dot(d, S);
    if (dd > 0.05) {
        vec3 ax = cross(S, vec3(0.0, 1.0, 0.0));
        float axL = length(ax);
        ax = (axL > 0.0001) ? ax / axL : vec3(1.0, 0.0, 0.0);
        vec3 vv = cross(S, ax);
        vec2 q = vec2(dot(d, ax), dot(d, vv)) / dd;
        float diam = abs(q.x) + abs(q.y);
        float core = 1.0 - smoothstep((0.14) - 0.01, (0.14), diam);
        float glow = exp(-dot(q, q) * (14.0)) * (0.5);
        float sunA = core + glow;
        diffuse.rgb += (vec3(1.0, 0.95, 0.7)) * sunA;
        diffuse.a = max(diffuse.a, saturate(sunA));
    }
#endif

#if (0) == 1
    diffuse = vec4(FogColor.rgb, 1.0);
#endif
#if (0) == 2
    diffuse = vec4(fract(ViewPositionAndTime.w / 1200.0), 0.0, 0.0, 1.0);
#endif

    gl_FragColor = diffuse;
}
