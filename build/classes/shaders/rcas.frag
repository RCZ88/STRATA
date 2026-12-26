#version 450 core
// STRATA Phase 7: linear-HDR pre-gamma sharpening (replaces the old display-
// referred FSR1 RCAS placement). Runs BETWEEN TAA/upscale and the tone mapper
// in linear HDR space: a 5-tap cross unsharp mask whose per-channel
// correction is hard-clamped to +-0.125 so bright specular edges never ring
// (the classic luma-clamp trick, applied per channel for hue safety).
// sharpness 0.12 at 100% render scale (just enough to counter TAA softening),
// 0.30 when upscaling.
in vec2 vUV;
uniform sampler2D uTex;      // linear HDR (post-TAA, post-upscale)
uniform float uSharpness;    // 0 = off
layout(location = 0) out vec4 fragColor;

void main() {
    ivec2 ip = ivec2(vUV * vec2(textureSize(uTex, 0)));
    ivec2 sz = textureSize(uTex, 0);
    vec3 e = texelFetch(uTex, clamp(ip, ivec2(0), sz - 1), 0).rgb;
    if (uSharpness <= 0.0) { fragColor = vec4(e, 1.0); return; }
    vec3 b = texelFetch(uTex, clamp(ip + ivec2(0, -1), ivec2(0), sz - 1), 0).rgb;
    vec3 d = texelFetch(uTex, clamp(ip + ivec2(-1, 0), ivec2(0), sz - 1), 0).rgb;
    vec3 f = texelFetch(uTex, clamp(ip + ivec2(1, 0), ivec2(0), sz - 1), 0).rgb;
    vec3 h = texelFetch(uTex, clamp(ip + ivec2(0, 1), ivec2(0), sz - 1), 0).rgb;

    vec3 blur = (b + d + f + h) * 0.25;
    vec3 corr = (e - blur) * uSharpness;
    // luma-style clamp, per channel: no HDR ringing, no hue shift
    corr = clamp(corr, vec3(-0.125), vec3(0.125));
    fragColor = vec4(e + corr, 1.0);
}
