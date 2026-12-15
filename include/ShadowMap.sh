#ifndef SHADOWMAP_SH
#define SHADOWMAP_SH

#define SM_AKTIF 1
#define SM_MALAM 0
#define SM_PUTAR 0.7853982
#define SM_GELAP vec3(0.0, 0.0, 0.12)
#define SM_KUAT 0.65
#define SM_TAP 4
#define SM_RAD0 16.0
#define SM_RAD1 32.0
#define SM_BIAS 0.08
#define SM_MIRING 1.0
#define SM_NGESER 1.5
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

#endif
