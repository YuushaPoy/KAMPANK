#ifndef SUNDIR_SH
#define SUNDIR_SH

#define SUN_PUTAR 0.7853982

uniform vec4 GameTimeOfDay;
uniform vec4 FogColor;

//arah matahari/bulan di dunia (ikut orbit matahari yang diputar)
vec3 sunArah() {
    float a = 6.283185 * fract(GameTimeOfDay.x);
    float c = cos(a);
    vec3 s = vec3(-sin(a), c, 0.0);
    vec3 l = (c > 0.0) ? s : -s;
    float cr = cos(SUN_PUTAR);
    float sr = sin(SUN_PUTAR);
    return vec3(cr * l.x + sr * l.z, l.y, -sr * l.x + cr * l.z);
}

#endif
