#version 450 core
in vec2 vUV;
// shared game-state UBO: u_time drives the underwater refraction wobble
layout(std140, binding = 0) uniform GameplayStateUBO {
    float u_time;
    float u_gloomDensity;
    vec3  u_sunDir;
    float u_worldGravity;
    vec4  u_shockwaveOriginTime;
    vec4  u_combatFeedback;   // x damage, y stun, z blind, w damageAngleRad (world)
    int   u_visorLensMode;
    int   u_activePointLights;
};
uniform sampler2D uScene;
uniform sampler2D uBloom;
uniform float uExposure;
uniform int   uToneMode;     // 0 = PBR Neutral (default, hue-preserving), 1 = ACES
uniform int   uUnder;
uniform float uBloomAmt;
uniform float uVignette;
// ---- STRATA Phase 2A sensory combat uniforms ----
uniform float uAberrPulse;   // 120 ms chromatic aberration burst after a hit
uniform int   uDarkOut;      // accessibility: blind = dark dimming (not white flash)
uniform float uPlayerYaw;     // converts the world damage angle into screen space
uniform float uStunBlur;     // radial blur + desaturation strength
uniform float uBlind;        // HDR exposure spike (eye-adaptation decayed on CPU)
out vec4 fragColor;

// ---- Khronos-style PBR Neutral tone mapper (hue-preserving highlight rolloff).
// Design: compress ONLY the luminance above the knee and rescale every channel
// by the same ratio (exact hue preservation, no channel clip, no ACES-style
// desaturation wash); extreme whites fold toward neutral so pure HDR emitters
// roll to white smoothly while daylight surfaces keep their albedo texture.
// Below the knee the mapping is the IDENTITY. Mirrored + locked by
// HeadlessTest (monotone, bounded, identity-below-knee, hue-locked).
vec3 pbrNeutral(vec3 v) {
    float l = max(dot(v, vec3(0.2126, 0.7152, 0.0722)), 1e-6);
    const float knee = 0.80;           // where soft compression starts
    const float comp  = 0.20;           // shoulder curvature (lower = harder)
    float lC = knee + (l - knee) / (1.0 + max(l - knee, 0.0) * comp);
    vec3 outc = v * (lC / l);           // same scale on every channel: hue kept
    // extreme highlights may still exceed 1.0 channel-wise: fold to white
    float m = max(outc.r, max(outc.g, outc.b));
    if (m > 1.0) outc = mix(outc, vec3(min(m, 1.35)), 0.5);
    return clamp(outc, 0.0, 1.0);
}

vec3 aces(vec3 x) {
    const float a = 2.51, b = 0.03, c = 2.43, d = 0.59, e = 0.14;
    return clamp((x * (a * x + b)) / (x * (c * x + d) + e), 0.0, 1.0);
}

float hash12(vec2 p) {
    vec3 p3 = fract(vec3(p.xyx) * 0.1031);
    p3 += dot(p3, p3.yzx + 33.33);
    return fract((p3.x + p3.y) * p3.z);
}

void main() {
    vec2 uv = vUV;
    vec2 fromCenter = uv - 0.5;

    // ---- (a) 120 ms chromatic aberration pulse on hit ----
    float aberr = uAberrPulse * 0.0045;
    vec2 off = normalize(fromCenter + 1e-6) * aberr * length(fromCenter);
    vec3 scene;
    if (aberr > 0.0001) {
        scene.r = texture(uScene, uv + off).r;
        scene.g = texture(uScene, uv).g;
        scene.b = texture(uScene, uv - off).b;
    } else {
        scene = texture(uScene, uv).rgb;
    }

    // ---- (b) stun / poise break: radial motion blur (5 taps) ----
    if (uStunBlur > 0.01) {
        float strength = uStunBlur * 0.028;
        vec3 acc = vec3(0.0);
        float total = 0.0;
        for (int i = 1; i <= 5; i++) {
            float t = float(i) / 5.0;
            vec2 su = uv - fromCenter * strength * t;
            float w = 1.0 - t * 0.6;
            acc += texture(uScene, su).rgb * w;
            total += w;
        }
        vec3 blurred = acc / total;
        scene = mix(scene, blurred, 0.75);
    }

    // bloom adds BEFORE tonemapping (HDR energy), amount kept low: only true
    // HDR emitters (sun disc, emissives, hot speculars) ride the halo
    scene += texture(uBloom, uv).rgb * uBloomAmt;

    // ---- (c) water / lava tinting ----
    if (uUnder == 1) {
        uv += vec2(sin(uv.y * 42.0 + u_time * 2.4), cos(uv.x * 38.0 + u_time * 2.1)) * 0.0035;
        scene = texture(uScene, uv).rgb + texture(uBloom, uv).rgb * uBloomAmt;
        scene *= vec3(0.55, 0.78, 0.9);
    } else if (uUnder == 2) {
        scene *= vec3(1.25, 0.55, 0.28);
    }

    // ---- (d) blinded: HDR exposure spike, eye-adaptation decay (CPU side) ----
    if (uBlind > 0.01) {
        if (uDarkOut == 1) scene *= 1.0 - uBlind * 0.82;            // dark-out blindness
        else scene *= 1.0 + uBlind * 3.2;                            // HDR white-out spike
    }

    // ---- (e) exposure (hard-bounded) + tone map ----
    // clamp widened in Round 5: the old [0.25, 4.0] floor fought the user's
    // manual exposure (a setting of 0.25 was the floor no matter what the
    // menu said) - the manual slider now reaches a real darkening range
    float exposure = clamp(uExposure, 0.12, 4.0);
    scene *= exposure;
    vec3 c = (uToneMode == 1) ? aces(scene) : pbrNeutral(scene);

    // ---- (f) stun desaturation (60% at full stun) ----
    float lum = dot(c, vec3(0.299, 0.587, 0.114));
    c = mix(vec3(lum), c, 1.16 - uStunBlur * 0.60 * 1.16);

    // ---- (g) directional crimson damage vignette ----
    float dmg = u_combatFeedback.x;
    if (dmg > 0.005) {
        float th = u_combatFeedback.w - uPlayerYaw;
        vec2 ddir = vec2(sin(th), -cos(th));
        vec2 dir = normalize(fromCenter + 1e-6);
        float bias = pow(max(dot(dir, ddir), 0.0), 3.0);
        float edge = pow(length(fromCenter) * 1.45, 2.2);
        float veil = dmg * edge * (0.35 + 1.55 * bias);
        vec3 crimson = vec3(0.62, 0.02, 0.03);
        c = mix(c, crimson, clamp(veil, 0.0, 0.85));
    }

    // ---- (h) gloom encroachment (v3.1 optical contrast rule) ----
    // NEVER crush to flat #000000: a deep indigo-violet edge vignette keeps
    // silhouettes and emissives readable. Round 5: the animated film grain
    // was 5.5% amplitude re-randomized EVERY frame - a full-screen shimmer
    // that read as broken denoising ("why is everything so grainy"). It is
    // now a subtle static-per-scene dither at 1.6%, refreshed at only 12 Hz,
    // so silhouettes stay dithered against banding without shimmering.
    float gloom = u_gloomDensity;
    if (gloom > 0.01) {
        float edge = pow(clamp(length(fromCenter) * 1.55, 0.0, 1.0), 1.7);
        vec3 indigo = vec3(0.055, 0.045, 0.16);   // deep indigo-violet, not black
        vec3 darkened = c * (1.0 - gloom * (0.30 + 0.42 * edge));
        darkened += indigo * gloom * edge * 0.9;
        float grain = (hash12(uv * vec2(1547.7, 1237.9) + floor(u_time * 12.0) * 0.37) - 0.5) * 0.016;
        darkened += grain * (0.25 + gloom * 0.55);
        c = clamp(darkened, 0.0, 1.0);
    }

    // gentle S-contrast: richer color without posterizing
    c = clamp((c - 0.5) * 1.05 + 0.5 + 0.012, 0.0, 1.0);
    // gamma encode (working linear; albedo atlas is decoded by GL_SRGB8_ALPHA8)
    c = pow(c, vec3(1.0 / 2.2));
    float vig = 1.0 - uVignette * 0.32 * pow(length(vUV - 0.5) * 1.35, 3.0);
    fragColor = vec4(c * vig, 1.0);
}
