$input v_color0, v_texcoord0, v_worldPos

#include <bgfx_shader.sh>

SAMPLER2D_AUTOREG(s_NoiseTexture);
uniform vec4 SkyColor;
uniform vec4 ViewPositionAndTime;

// Black hole

//Awan Bicubic

float hash12(vec2 p) {
    vec3 p3 = fract(vec3(p.xyx) * 0.1031);
    p3 += dot(p3, p3.yzx + 33.33);
    return fract((p3.x + p3.y) * p3.z);
}

float hash13(vec3 p) {
    p = fract(p * 0.1031);
    p += dot(p, p.zyx + 31.32);
    return fract((p.x + p.y) * p.z);
}

float vnoise(vec2 p) {
    vec2 i = floor(p);
    vec2 f = fract(p);
    f = f * f * (3.0 - 2.0 * f);
    float a = hash12(i);
    float b = hash12(i + vec2(1.0, 0.0));
    float c = hash12(i + vec2(0.0, 1.0));
    float d = hash12(i + vec2(1.0, 1.0));
    return mix(mix(a, b, f.x), mix(c, d, f.x), f.y);
}

float p8(float x) {
    x *= x;
    x *= x;
    return x * x;
}

vec4 renderBlackhole(vec3 vdir, float t) {
    t *= (0.9);

    vec3 vd = vdir - (vec3(-0.6040, 0.7660, -0.2198));
    float nl = sin(15.0 * vd.x + t) * sin(15.0 * vd.y - t) * sin(15.0 * vd.z + t);
    float a = atan2(dot(vd, (vec3(0.7198, 0.6428, 0.2620))) + 1e-6, dot(vd, (vec3(-0.3420, 0.0, 0.9397))));

    float d = (3.0) * length(vd + 0.003 * nl);
    float d0 = (0.6 - d) / 0.6;
    float dm0 = 1.0 - max(d0, 0.0);

    float gl = 1.0 - clamp(-0.3 * d0, 0.0, 1.0);
    float gla = p8(1.0 - min(abs(d0), 1.0));
    float gl8 = p8(gl);

    float h8 = p8(dm0);
    float h16 = h8 * h8;
    float hole = 0.9 * (h16 * h16) + 0.1 * dm0 * dm0 * dm0;
    float bh = (gla + 0.8 * gl8 + 0.2 * gl8 * gl8) * hole;

    float q = max(1.4 - d, 0.0);
    q *= q;
    float df = sin(3.0 * a - 4.0 * d + 24.0 * q * q + t);
    df *= 0.9 + 0.1 * sin(8.0 * a + d + 4.0 * t - 4.0 * df);
    float df2 = df * df;
    bh *= 1.0 + (2.5) * df2 * df2 * hole * max(1.0 - bh, 0.0);

    vec3 col = bh * 4.0 * mix((vec3(0.45, 0.10, 1.00)), (vec3(2.40, 1.70, 3.00)), min(bh, 1.0));
    return vec4(col, hole);
}

float bsbeHash(float h) {
    return fract(sin(h) * 43758.5453);
}

float bsbeVoronoi(vec2 pos) {
    return texture2DLod(s_NoiseTexture, pos * (1.0 / (16.0)), 0.0).r;
}

float bsbeFbm(vec2 pos, float pDens, float fTime, int nOct) {
    float sum = 0.0;
    float sDens = 1.0;
    pos += fTime * 0.001 * (1.0);
    for (int i = 0; i < 4; i++) {
        if (i < nOct) {
            sum += bsbeVoronoi(pos) * sDens * pDens;
        } else {
            sum += 0.42 * sDens * pDens;
        }
        sDens *= 0.42;
        pos *= 2.3;
        pos += fTime * 0.05 * (1.0);
    }
    return clamp(1.0 - sum, 0.0, 1.0);
}

vec3 bsbeClouds(vec3 color, vec3 nPos, float fTime, vec3 cloudC, vec2 fragCoord) {
    vec2 cloudP = (nPos.xz / nPos.y) * (0.34);
    cloudP -= cloudP * bsbeHash(fragCoord.x + fragCoord.y * 57.0) * 0.05;

    float sDens = (1.15);
    float fade = smoothstep(0.0, (0.35), nPos.y);

    float lodY = nPos.y / (0.05);
    int nOct = int(step(1.0, lodY) + step(1.58, lodY) + step(2.5, lodY) + step(3.95, lodY));
    if (nOct > 0) {
        for (int i = 0; i < (7); i++) {
            float m = bsbeFbm(cloudP, sDens, fTime, nOct);
            m = smoothstep((0.10), (0.62), m);
            color = mix(color, cloudC, m * fade);
            sDens = max(sDens - 0.06, 0.6);
            cloudP -= cloudP * (0.05);
        }
    }
    return color;
}

vec3 bhWarp(vec3 d, float t) {
    vec3 vd = d - (vec3(-0.6040, 0.7660, -0.2198));
    float k = exp(-length(vd) * (2.5));
    float ang = (2.2) * k;
    float cs = cos(ang);
    float sn = sin(ang);
    vec2 c = vec2(dot(vd, (vec3(-0.3420, 0.0, 0.9397))), dot(vd, (vec3(0.7198, 0.6428, 0.2620))));
    c = vec2(cs * c.x + sn * c.y, -sn * c.x + cs * c.y);
    c *= 1.0 + (1.2) * k * (1.0 + 0.12 * sin(t * 0.7));
    return normalize((vec3(-0.6040, 0.7660, -0.2198)) + c.x * (vec3(-0.3420, 0.0, 0.9397)) + c.y * (vec3(0.7198, 0.6428, 0.2620)) + dot(vd, (vec3(-0.6040, 0.7660, -0.2198))) * (vec3(-0.6040, 0.7660, -0.2198)));
}

void main() {
    vec3 d = normalize(v_worldPos);
    d.y = -d.y;
    float time = ViewPositionAndTime.w;
    vec3 col = vec3(0.0, 0.0, 0.006);

    float g = 1.0 - abs(d.y);
    float g2 = g * g;
    float glow = g2 * g2;
    float up = smoothstep(-0.02, 0.08, d.y);
    vec2 az = normalize(d.xz + vec2(1e-5, 1e-5));
    float ray = 0.65 * vnoise(az * 7.0 + 2.0) + 0.35 * (0.5 + 0.5 * sin(dot(az, vec2(23.0, 17.0))));
    vec3 gc = mix(vec3(0.40, 0.08, 0.72), vec3(0.66, 0.40, 0.95), smoothstep(0.0, 0.6, d.y));
    float rays = g2 * g * (0.25 + 0.75 * ray) * up * (1.0 - smoothstep(0.55, 0.95, d.y));
    col += gc * (glow * 0.55 + rays * 0.8) * (0.85);
    col += vec3(0.10, 0.02, 0.18) * g2 * 0.30;

    vec3 p = d * (80.0);
    float rad = clamp(length(fwidth(p)) * 0.75, 0.04, 0.25);
    vec3 cell = floor(p);
    float r = hash13(cell);
    if (r >= (0.90)) {
        vec3 sp = fract(r * vec3(1271.0, 3117.0, 747.0)) * 0.6 + 0.2;
        float star = smoothstep(rad, 0.0, length(p - cell - sp));
        float bright = 0.45 + 0.55 * ((r - (0.90)) / (1.0 - (0.90)));
        bright *= 1.0 - (0.45) * (0.5 + 0.5 * sin(time * (2.2) + fract(r * 577.0) * 6.2832));
        vec3 starCol = mix(vec3(0.80, 0.85, 1.00), vec3(1.00, 0.82, 1.00), fract(r * 913.0));
        col += starCol * star * bright * 1.6 * (1.0 - glow * 0.8);
    }

    if (d.y > 0.05) {
        vec3 da = bhWarp(d, time);
        vec2 uv = da.xz / (max(da.y, 0.02) + 0.35);
        uv = vec2(0.825 * uv.x + 0.565 * uv.y, -0.565 * uv.x + 0.825 * uv.y);
        uv.x += time * (0.02);
        float bk = exp(-length(d - (vec3(-0.6040, 0.7660, -0.2198))) * (2.5));
        float w = vnoise(uv * 0.9 + vec2(3.1, 1.7));
        float rb = 1.0 - abs(sin(uv.x * 1.7 + w * 5.0));
        float ribbon = rb * rb * rb;
        float streak = vnoise(vec2(uv.x * 6.0, uv.y * 0.6));
        float elev = smoothstep(0.10, 0.40, d.y) * (1.0 - 0.6 * smoothstep(0.65, 1.0, d.y));
        vec3 ac = mix(vec3(0.30, 0.08, 0.85), vec3(0.78, 0.38, 1.00), streak);
        col += ac * ribbon * (0.5 + 0.5 * streak) * elev * ((1.3) * 0.8) * (1.0 + 0.8 * bk);
    }

    if (d.y < 0.0) {
        col += (vec3(0.13, 0.06, 0.26)) * smoothstep(0.0, 0.12, -d.y);
        col = bsbeClouds(col, vec3(d.x, -d.y, d.z), time, (vec3(0.45, 0.32, 0.72)), gl_FragCoord.xy);
    }

    if (dot(d, (vec3(-0.6040, 0.7660, -0.2198))) > 0.8) {
        vec4 bh = renderBlackhole(d, time);
        col *= bh.a;
        col += bh.rgb * (0.6);
    }

    col = vec3_splat(1.0) - exp2(-2.164 * col);
    col += vec3_splat((hash12(gl_FragCoord.xy) - 0.5) / 255.0);

    gl_FragColor = vec4(max(col, vec3_splat(0.0)), SkyColor.a);
}
