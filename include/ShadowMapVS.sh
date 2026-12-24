#ifndef SHADOWMAP_VS_SH
#define SHADOWMAP_VS_SH

#include <ShadowMap.sh>

uniform vec4 CameraPosition;
uniform vec4 LastCameraPosition;
uniform vec4 GameTimeOfDay;
uniform vec4 FogColor;

//1 kalau di The End
float smAkhir() {
    vec4 f = FogColor;
    float ungu = smoothstep(0.0, 0.012, min(f.r, f.b) - f.g);
    float gelap = 1.0 - smoothstep(0.05, 0.14, max(f.r, max(f.g, f.b)));
    float h = ungu * gelap * smoothstep(0.25, 0.45, f.g / max(min(f.r, f.b), 0.001));
    return step(0.01, h);
}

//arah cahaya sebelum diputar
vec3 smSunDir0() {
    float a = 6.283185 * fract(GameTimeOfDay.x);
    float c = cos(a);
    vec3 s = vec3(-sin(a), c, 0.0);
    return (c > 0.0) ? s : -s;
}

//arah cahaya di dunia (ikut orbit matahari yang diputar)
vec3 smSunDir() {
    vec3 l = smSunDir0();
    float c = cos(SM_PUTAR);
    float s = sin(SM_PUTAR);
    return vec3(c * l.x + s * l.z, l.y, -s * l.x + c * l.z);
}

//pusat peta dikunci per 4 block
vec3 smPusat(vec3 cam) {
    return floor(cam / 4.0 + 0.5) * 4.0;
}

//posisi di ruang cahaya: xy = bidang peta, z = kedalaman (-1..1)
vec3 smProj(vec3 rel, vec3 cam, vec3 pusat, vec3 l) {
    vec3 r = smKanan(l);
    vec3 q = smRot(rel + (cam - pusat));
    float rad = ShadowCull.x * 0.75;
    return vec3(dot(q, r) / rad, q.z / rad, -dot(q, l) / (ShadowCull.y * 0.75));
}

//pass pembuat peta bayangan: posisi clip dari sudut cahaya, cascade 0 dekat, 1 tengah, 2 jauh
vec4 smClip(vec3 rel, float cascade) {
    if (smAkhir() > 0.5) {
        return vec4(2.0, 2.0, 2.0, 1.0);
    }
    vec3 s = smProj(rel, CameraPosition.xyz, smPusat(CameraPosition.xyz), smSunDir0());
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
    vec3 s = smProj(rel, CameraPosition.xyz, smPusat(LastCameraPosition.xyz), l);
    float f = clamp((l.y - 0.1) / 0.25, 0.0, 1.0);
    f = f * f * (3.0 - 2.0 * f);
#if !SM_MALAM
    f *= step(0.0, cos(6.283185 * fract(GameTimeOfDay.x)));
#endif
    return vec4(s * 0.5 + 0.5, f * (1.0 - smAkhir()));
}

#endif
