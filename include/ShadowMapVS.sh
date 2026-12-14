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

//posisi di ruang cahaya: xy = bidang peta (dibagi radius), z = kedalaman (-1..1)
vec3 smSpace(vec3 rel, vec3 cam, vec3 l, float radius) {
    vec3 a = vec3(l.y, -l.x, 0.0);
    float texel = (2.0 * ShadowCull.x) / ShadowRes.x;
    vec3 pr = smRot(rel);
    vec3 cr = smRot(cam);
    vec2 xy = (vec2(pr.z, dot(pr, a)) + fract(vec2(cr.z, dot(cr, a)) / texel) * texel) / radius;
    return vec3(xy, -dot(pr, l) / ShadowCull.y);
}

//pass pembuat peta bayangan: posisi clip dari sudut cahaya, cascade 0 dekat, 1 tengah, 2 jauh
vec4 smClip(vec3 rel, float cascade) {
    float radius = (cascade < 0.5) ? SM_RAD0 : ((cascade < 1.5) ? SM_RAD1 : ShadowCull.x);
    vec3 s = smSpace(rel, CameraPosition.xyz, smSunDir0(), radius);
#if BGFX_SHADER_LANGUAGE_GLSL
    return vec4(s.xy, s.z, 1.0);
#else
    return vec4(s.xy, s.z * 0.5 + 0.5, 1.0);
#endif
}

//koordinat penerima: xyz = uv dan kedalaman di peta, w = kekuatan (cahaya rendah = bayangan hilang)
vec4 smCoord(vec3 rel) {
    vec3 l = smSunDir0();
    vec3 s = smSpace(rel + (CameraPosition.xyz - LastCameraPosition.xyz), LastCameraPosition.xyz, l, ShadowCull.x);
    float f = clamp((l.y - 0.1) / 0.25, 0.0, 1.0);
    f = f * f * (3.0 - 2.0 * f);
#if !SM_MALAM
    f *= step(0.0, cos(6.283185 * (floor(fract(GameTimeOfDay.x) * 720.0 + 0.001) / 720.0)));
#endif
    return vec4(s * 0.5 + 0.5, f);
}

#endif
