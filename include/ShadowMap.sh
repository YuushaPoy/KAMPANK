#ifndef SHADOWMAP_SH
#define SHADOWMAP_SH

#define SM_AKTIF 1
#define SM_MALAM 0
#define SM_PUTAR 0.7853982
#define SM_END_ARAH vec3(-0.7071068, 0.7071068, 0.0)
#define SM_GELAP vec3(0.0, 0.0, 0.12)
#define SM_KUAT 0.65
#define SM_PCF 1
#define SM_BIAS_PCF 0.15
#define SM_NGESER 0.5
#define SM_ALPHA 0
#define SM_JARAK 36.0
#define SM_CAST_ALPHA 1
#define SM_CAST_TRANS 0
#define SM_EXPOS 0.75
#define SM_EXPOS_ALPHA 0.95

uniform vec4 ShadowPass;
uniform vec4 ShadowTransparentPass;
uniform vec4 ShadowRes;
uniform vec4 ShadowCull;

//putar posisi ke ruang cahaya asli
vec3 smRot(vec3 v) {
    float c = cos(SM_PUTAR);
    float s = sin(SM_PUTAR);
    return vec3(c * v.x - s * v.z, v.y, s * v.x + c * v.z);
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

//skala cascade: 0 dekat, 1 tengah, 2 jauh
float smSkala(float cs) {
    float s = 1.0;
    if (cs < 0.5) {
        s = 4.0;
    } else if (cs < 1.5) {
        s = 2.0;
    }
    return s;
}

//geser sub-texel tiap cascade
vec2 smFase(float cs) {
    vec2 o = vec2(0.0, 0.0);
    if (cs > 1.5) {
        o = vec2(2.0 / 3.0, 1.0 / 3.0);
    } else if (cs > 0.5) {
        o = vec2(1.0 / 3.0, 2.0 / 3.0);
    }
    return o * (2.0 / ShadowRes.x);
}

#endif
