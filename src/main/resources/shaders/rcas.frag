#version 450 core
// STRATA Phase 1A: AMD FidelityFX SUPER RESOLUTION 1 [RCAS] - Robust Contrast
// Adaptive Sharpening. Faithful GLSL port of ffx_fsr1.h v1.20210629 (MIT-0,
// Copyright (c) 2021 Advanced Micro Devices, Inc.), 32-bit path, FSR_RCAS_DENOISE
// enabled. Runs at native resolution AFTER the ACES post pass, per the locked
// Phase 1 pass order (Bloom -> EASU -> ACES -> RCAS -> UI).
in vec2 vUV;

uniform sampler2D uTex;      // tonemapped native-resolution image
uniform float uSharpness;    // stops: 0 = maximum sharpness, N>0 = N stops softer

layout(location = 0) out vec4 fragColor;

// FSR_RCAS_LIMIT: set at the limit of providing unnatural results for sharpening
const float FSR_RCAS_LIMIT = (0.25 - (1.0 / 16.0));

vec4 FsrRcasLoadF(ivec2 p) {
    return texelFetch(uTex, clamp(p, ivec2(0), textureSize(uTex, 0) - 1), 0);
}

void main() {
    ivec2 ip = ivec2(vUV * vec2(textureSize(uTex, 0)));
    // Algorithm uses minimal 3x3 pixel neighborhood.
    //    b
    //  d e f
    //    h
    vec3 b = FsrRcasLoadF(ip + ivec2( 0, -1)).rgb;
    vec3 d = FsrRcasLoadF(ip + ivec2(-1,  0)).rgb;
    vec3 e = FsrRcasLoadF(ip).rgb;
    vec3 f = FsrRcasLoadF(ip + ivec2( 1,  0)).rgb;
    vec3 h = FsrRcasLoadF(ip + ivec2( 0,  1)).rgb;

    // Luma times 2.
    float bL = b.b * 0.5 + (b.r * 0.5 + b.g);
    float dL = d.b * 0.5 + (d.r * 0.5 + d.g);
    float eL = e.b * 0.5 + (e.r * 0.5 + e.g);
    float fL = f.b * 0.5 + (f.r * 0.5 + f.g);
    float hL = h.b * 0.5 + (h.r * 0.5 + h.g);
    // Noise detection.
    float nz = 0.25 * bL + 0.25 * dL + 0.25 * fL + 0.25 * hL - eL;
    float rng = max(max(max(bL, dL), eL), max(fL, hL)) - min(min(min(bL, dL), eL), min(fL, hL));
    nz = clamp(abs(nz) / max(rng, 1e-8), 0.0, 1.0);   // APrxMedRcpF1 on the range
    nz = -0.5 * nz + 1.0;
    // Min and max of ring.
    vec3 mn4 = min(min(b, d), min(f, h));
    vec3 mx4 = max(max(b, d), max(f, h));
    // Immediate constants for peak range.
    vec2 peakC = vec2(1.0, -1.0 * 4.0);
    // Limiters (high precision rcp).
    vec3 hitMin = min(mn4, e) / max(4.0 * mx4, 1e-6);
    vec3 hitMax = (peakC.x - max(mx4, e)) / max(4.0 * mn4 + peakC.y, 1e-6);
    vec3 lobeRGB = max(-hitMin, hitMax);
    float lobe = max(-FSR_RCAS_LIMIT, min(max(lobeRGB.r, max(lobeRGB.g, lobeRGB.b)), 0.0));
    // Transform from stops to linear value (FsrRcasCon).
    float con = exp2(-uSharpness);
    lobe *= con;
    // Apply noise removal (FSR_RCAS_DENOISE).
    lobe *= nz;
    // Resolve.
    float rcpL = 1.0 / (4.0 * lobe + 1.0);
    vec3 pix = (lobe * b + lobe * d + lobe * h + lobe * f + e) * rcpL;
    fragColor = vec4(pix, 1.0);
}
