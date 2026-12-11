$input a_color0, a_position, a_texcoord0
#ifdef INSTANCING
    $input i_data1, i_data2, i_data3
#endif

$output v_color0, v_texcoord0, v_worldPos, v_quad

#include <bgfx_shader.sh>

#define MATAHARI_PUTAR 1
#define ORBIT_PUTAR 0.7853982

vec3 orbitPutar(vec3 v) {
    float oSin = sin(ORBIT_PUTAR);
    float oCos = cos(ORBIT_PUTAR);
    v.xz = vec2(oCos * v.x + oSin * v.z, -oSin * v.x + oCos * v.z);
    return v;
}

void main() {
    vec3 lp = a_position;
    v_quad = a_position.xz / max(max(abs(a_position.x), abs(a_position.z)), 0.0001);
#if MATAHARI_PUTAR
    float c = 0.70710678;
    lp.xz = vec2((lp.x - lp.z) * c, (lp.x + lp.z) * c);
#endif

    vec3 worldPosition;
#ifdef INSTANCING
    mat4 model = mtxFromCols(i_data1, i_data2, i_data3, vec4(0.0, 0.0, 0.0, 1.0));
    worldPosition = instMul(model, vec4(lp, 1.0)).xyz;
#else
    worldPosition = mul(u_model[0], vec4(lp, 1.0)).xyz;
#endif

    worldPosition = orbitPutar(worldPosition);

    v_color0 = a_color0;
    v_texcoord0 = a_texcoord0;
    v_worldPos = worldPosition;
    gl_Position = mul(u_viewProj, vec4(worldPosition, 1.0));
}
