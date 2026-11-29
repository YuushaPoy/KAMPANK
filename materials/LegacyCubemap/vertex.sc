$input a_position, a_texcoord0
$output v_texcoord0, v_dir

#include <bgfx_shader.sh>

uniform mat4 CubemapRotation;

void main() {
    v_texcoord0 = a_texcoord0;
    //arah piksel di langit (dipakai untuk menggambar matahari/bulan palsu)
    v_dir = mul(CubemapRotation, vec4(a_position, 0.0)).xyz;
    gl_Position = mul(u_modelViewProj, mul(CubemapRotation, vec4(a_position, 1.0)));
}
