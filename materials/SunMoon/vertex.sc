$input a_color0, a_position, a_texcoord0
#ifdef INSTANCING
    $input i_data1, i_data2, i_data3
#endif

$output v_color0, v_texcoord0, v_worldPos, fclr, p

#include <bgfx_shader.sh>

uniform vec4 FogColor;

vec3 orbitPutar(vec3 v) {
    float oSin = sin((0.7853982));
    float oCos = cos((0.7853982));
    v.xz = vec2(oCos * v.x + oSin * v.z, -oSin * v.x + oCos * v.z);
    return v;
}

void main() {
    vec3 lp = a_position;
    lp.xz *= 1.9;
#if (1)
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
    fclr = FogColor;
    p = vec3(a_position.xz / max(max(abs(a_position.x), abs(a_position.z)), 0.0001), 0.0).xzy;
    gl_Position = mul(u_viewProj, vec4(worldPosition, 1.0));
}
