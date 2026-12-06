#version 450 core
in vec2 vUV;
uniform vec3 uCamPos;
uniform mat4 uInvVP;
uniform vec3 uSunDir;
uniform vec3 uSunColor;
uniform vec3 uSkyAmbient;
uniform vec3 uFogColor;
uniform float uTime;
uniform float uNight;
uniform int uUnder;

out vec4 fragColor;

float hash13(vec3 p) {
    p = fract(p * 0.1031);
    p += dot(p, p.zyx + 31.32);
    return fract((p.x + p.y) * p.z);
}
float vnoise2(vec2 p) {
    vec2 i = floor(p), f = fract(p);
    f = f * f * (3.0 - 2.0 * f);
    float a = hash13(vec3(i, 7.0)), b = hash13(vec3(i + vec2(1, 0), 7.0));
    float c = hash13(vec3(i + vec2(0, 1), 7.0)), d = hash13(vec3(i + vec2(1, 1), 7.0));
    return mix(mix(a, b, f.x), mix(c, d, f.x), f.y);
}
float fbm2(vec2 p) {
    float v = 0.0, a = 0.5;
    for (int i = 0; i < 4; i++) { v += vnoise2(p) * a; p *= 2.17; a *= 0.5; }
    return v;
}

void main() {
    vec2 uv = vUV * 2.0 - 1.0;
    vec4 far = uInvVP * vec4(uv, 1.0, 1.0);
    vec3 dir = normalize(far.xyz / far.w - uCamPos);

    float up = clamp(dir.y, -1.0, 1.0);
    // Round 4 calibration: the sky VISUAL color is the ambient-range sky
    // tone DIMMED (the ambient value is LIGHT for surfaces, not paint for the
    // sky dome). Sky reads as a moody blue-grey gradient, never a white-out
    // sheet - "light is the only thing allowed to be bright".
    vec3 col = mix(uFogColor, uSkyAmbient * 0.40, pow(clamp(up * 0.5 + 0.5, 0.0, 1.0), 0.65));
    // deep horizon band
    col = mix(col, uFogColor * 0.82, smoothstep(0.05, -0.35, up));

    // sun disc + glow (HDR emitters - the bright things in frame)
    // v5.8: disc edge widened slightly - the old 0.9993..0.9998 smoothstep was
    // sub-pixel at 1080p and shimmered hard under TAA jitter ("sky glitching").
    float s = dot(dir, uSunDir);
    col += uSunColor * smoothstep(0.9988, 0.9996, s) * 18.0;
    col += uSunColor * pow(max(s, 0.0), 140.0) * 1.1;
    col += uSunColor * pow(max(s, 0.0), 8.0) * 0.12;

    // moon
    float m = dot(dir, -uSunDir);
    col += vec3(0.75, 0.82, 1.0) * smoothstep(0.9994, 0.9999, m) * 6.0 * uNight;
    col += vec3(0.5, 0.6, 0.9) * pow(max(m, 0.0), 120.0) * 0.35 * uNight;

    // stars
    if (uNight > 0.01 && up > 0.0) {
        vec3 sd = dir * 190.0;
        vec3 cell = floor(sd);
        float st = hash13(cell);
        if (st > 0.9975) {
            // v5.8: twinkle slowed + softened - a 3 Hz 0.45-amplitude flicker
            // aliases into visible shimmer under the TAA resolve.
            float tw = 0.75 + 0.25 * sin(uTime * 0.7 + st * 40.0);
            col += vec3(0.9, 0.93, 1.0) * uNight * tw * smoothstep(0.0, 0.25, up);
        }
    }

    // procedural clouds on a plane (sun-lit tops may read brighter, capped -
    // clouds are secondary reflectors, not light sources)
    if (dir.y > 0.02 && uUnder == 0) {
        float t = (176.0 - uCamPos.y) / dir.y;
        if (t > 0.0 && t < 2400.0) {
            vec2 cp = (uCamPos.xz + dir.xz * t) * 0.004 + vec2(uTime * 0.008, uTime * 0.003);
            float cov = fbm2(cp * 2.0);
            float cloud = smoothstep(0.58, 0.78, cov) * smoothstep(2400.0, 700.0, t);
            float lit = smoothstep(0.58, 0.95, cov);
            vec3 cc = mix(vec3(0.24, 0.26, 0.31), vec3(0.52, 0.51, 0.50), lit);
            cc *= (0.35 + 0.65 * clamp(uSunColor * 1.4 + uSkyAmbient, 0.0, 1.0).g + 0.3);
            cc = mix(cc * (1.0 + uSunColor * 0.35), cc, 0.6);
            col = mix(col, cc, cloud * 0.85);
        }
    }

    if (uUnder == 1) col = mix(col, vec3(0.03, 0.12, 0.17), 0.75);
    if (uUnder == 2) col = vec3(0.5, 0.12, 0.02);

    fragColor = vec4(col, 1.0);
}
