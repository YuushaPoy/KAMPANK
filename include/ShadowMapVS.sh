#ifndef SHADOWMAP_VS_SH
#define SHADOWMAP_VS_SH

#include <ShadowMap.sh>

uniform vec4 CameraPosition;
uniform vec4 LastCameraPosition;
uniform vec4 GameTimeOfDay;

//arah cahaya sebelum diputar
vec3 smSunDir0() {
    float a = 6.283185 * (floor(fract(GameTimeOfDay.x) * 720.0 + 0.001) / 720.0);
    float c = cos(a);
    vec3 s = vec3(-sin(a), c, 0.0);
    return (c > 0.0) ? s : -s;
}

//putar posisi ke ruang cahaya asli
vec3 smRot(vec3 v) {
    float c = cos(SM_PUTAR);
    float s = sin(SM_PUTAR);
    return vec3(c * v.x - s * v.z, v.y, s * v.x + c * v.z);
}

//arah cahaya di dunia (ikut orbit matahari yang diputar)
vec3 smSunDir() {
    vec3 l = smSunDir0();
    float c = cos(SM_PUTAR);
    float s = sin(SM_PUTAR);
    return vec3(c * l.x + s * l.z, l.y, -s * l.x + c * l.z);
}

//sumbu kanan bidang peta, tegak lurus arah cahaya
vec3 smKanan(vec3 l) {
    vec3 r = vec3(1.0, 0.0, 0.0);
    if (abs(l.y) >= 0.6 * abs(l.x)) {
        r = vec3(1.0, -l.x / l.y, 0.0);
    } else {
        r = vec3(-l.y / l.x, 1.0, 0.0);
    }
    if (r.y * l.x - r.x * l.y < 0.0) {
        r = -r;
    }
    return r;
}

//posisi di ruang cahaya: xy = bidang peta, z = kedalaman (-1..1), pusat peta dikunci per 4 blok
vec3 smProj(vec3 rel, vec3 cam, vec3 camPusat, vec3 l) {
    vec3 cc = floor(smRot(camPusat) / 4.0 + 0.5) * 4.0;
    vec3 q = smRot(rel) + (smRot(cam) - cc);
    vec3 r = smKanan(l);
    float rad = ShadowCull.x * 0.75;
    return vec3(dot(q, r) / rad, q.z / rad, -dot(q, l) / (ShadowCull.y * 0.75));
}

//pass pembuat peta bayangan: posisi clip dari sudut cahaya, cascade 0 dekat, 1 tengah, 2 jauh
vec4 smClip(vec3 rel, float cascade) {
    vec3 s = smProj(rel, CameraPosition.xyz, CameraPosition.xyz, smSunDir0());
    vec2 xy = s.xy * (1.5 * smSkala(cascade)) + smFase(cascade);
#if BGFX_SHADER_LANGUAGE_GLSL
    return vec4(xy, s.z, 1.0);
#else
    return vec4(xy, s.z * 0.5 + 0.5, 1.0);
#endif
}

//koordinat penerima: xyz = uv dan kedalaman di peta, w = kekuatan (cahaya rendah = bayangan hilang)
vec4 smCoord(vec3 rel) {
    vec3 l = smSunDir0();
    vec3 s = smProj(rel, CameraPosition.xyz, LastCameraPosition.xyz, l);
    float f = clamp((l.y - 0.1) / 0.25, 0.0, 1.0);
    f = f * f * (3.0 - 2.0 * f);
#if !SM_MALAM
    f *= step(0.0, cos(6.283185 * (floor(fract(GameTimeOfDay.x) * 720.0 + 0.001) / 720.0)));
#endif
    return vec4(s * 0.5 + 0.5, f);
}

#endif
