$input a_position, a_texcoord0
$output v_texcoord0, v_dir

#include <bgfx_shader.sh>

uniform mat4 CubemapRotation;

void main() {
    v_texcoord0 = a_texcoord0;
    vec3 rp = mul(CubemapRotation, vec4(a_position, 1.0)).xyz;
#if (1)
    v_dir = mul(u_model[0], vec4(rp, 1.0)).xyz;
#else
    v_dir = mul(CubemapRotation, vec4(a_position, 0.0)).xyz;
#endif
    vec4 cp = mul(u_modelViewProj, vec4(rp, 1.0));
#if (1)
    cp.z = cp.w * 0.99999;
#endif
    gl_Position = cp;
}
