#ifndef SHADOWMAP_SH
#define SHADOWMAP_SH

#define SM_AKTIF 1
#define SM_MALAM 0
#define SM_PUTAR 0.7853982
#define SM_GELAP vec3(0.0, 0.0, 0.12)
#define SM_KUAT 0.65

uniform vec4 ShadowPass;
uniform vec4 ShadowTransparentPass;
uniform vec4 ShadowRes;
uniform vec4 ShadowCull;

#endif
