$input a_position, a_texcoord0
$output v_texcoord0, v_dir

#include <bgfx_shader.sh>

uniform mat4 CubemapRotation;

//1 = arah piksel dihitung dari posisi dunia relatif kamera (seperti material Sky, tahan terhadap kamera yang tidak tepat di tengah cube, bentuk matahari tidak melar). 0 = cara lama dari posisi vertex cube
#define FAKE_ARAH_DUNIA 1

//1 = cube digambar di kedalaman paling jauh supaya awan, bangunan, dan air menutupinya (matahari di belakang awan). Hanya bekerja kalau awan menulis depth. 0 = cara lama
#define FAKE_DEPTH_JAUH 1

void main() {
    v_texcoord0 = a_texcoord0;
    vec3 rp = mul(CubemapRotation, vec4(a_position, 1.0)).xyz;
#if FAKE_ARAH_DUNIA
    v_dir = mul(u_model[0], vec4(rp, 1.0)).xyz;
#else
    v_dir = mul(CubemapRotation, vec4(a_position, 0.0)).xyz;
#endif
    vec4 cp = mul(u_modelViewProj, vec4(rp, 1.0));
#if FAKE_DEPTH_JAUH
    cp.z = cp.w * 0.99999;
#endif
    gl_Position = cp;
}
