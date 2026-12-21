#version 450 core
// STRATA Phase 1A -> Phase 7: mob (box) shading with the SAME lighting stack
// as terrain: CSM sun shadows, GTAO, dynamic socket-anchored lights + fog.
// u_sunDir comes from the shared GameplayStateUBO (binding 0).
layout(std140, binding = 0) uniform GameplayStateUBO {
    float u_time;
    float u_gloomDensity;
    vec3  u_sunDir;
    float u_worldGravity;
    vec4  u_shockwaveOriginTime;
    vec4  u_combatFeedback;
    int   u_visorLensMode;
    int   u_activePointLights;
};

// Phase 7: socket-anchored dynamic lights (floodlight cones light mobs)
layout(std140, binding = 1) uniform DynamicLightsUBO {
    vec4 u_lightPosRadius[16];
    vec4 u_lightColorInt[16];
    vec4 u_lightDirCone[16];
    int  u_lightCount;
};

in vec3 vPos;
in vec3 vNormal;
in vec4 vColor;
uniform sampler2D uRT;        // rgb = bounced GI light (denoised), a = sun visibility
uniform vec2 uSceneRes;       // scene pass resolution (screen UV for RT lookup)
uniform vec3 uSunColor;
uniform vec3 uSkyAmbient;
uniform vec3 uFogColor;
uniform float uFogDensity;
uniform vec3 uCamPos;
uniform float uShadow;        // legacy RT shadow lookup strength
uniform float uGI;            // GI application strength
uniform sampler2DArrayShadow uShadowMap;   // Phase 7: CSM
uniform mat4  uLightVP[3];
uniform float uCascadeSplits[3];
uniform float uCascadeTexel[3];
uniform int   uShadowTaps;
uniform float uCSM;           // 1 = CSM shadows on
uniform sampler2D uGTAO;      // Phase 7: ambient occlusion
out vec4 fragColor;

float interleavedGradientNoise(vec2 p) {
    return fract(52.9829189 * fract(dot(p, vec2(0.06711056, 0.00583715))));
}

float sampleCascade(int c, vec3 worldPos, vec3 geomNormal) {
    float normalBias = uCascadeTexel[c] * 1.85;
    vec3 biasedPos = worldPos + geomNormal * normalBias;
    vec4 sc = uLightVP[c] * vec4(biasedPos, 1.0);
    vec3 proj = sc.xyz / sc.w * 0.5 + 0.5;
    if (proj.z >= 1.0 || proj.x < 0.0 || proj.x > 1.0 || proj.y < 0.0 || proj.y > 1.0)
        return 1.0;
    float rot = interleavedGradientNoise(gl_FragCoord.xy) * 6.2831853;
    float filterRadius = (c == 0 ? 1.8 : (c == 1 ? 1.5 : 1.2)) / float(textureSize(uShadowMap, 0).x);
    float sum = 0.0;
    for (int i = 0; i < uShadowTaps; i++) {
        float r = sqrt((float(i) + 0.5) / float(uShadowTaps)) * filterRadius;
        float theta = float(i) * 2.39996323 + rot;
        vec2 off = vec2(cos(theta), sin(theta)) * r;
        sum += texture(uShadowMap, vec4(proj.xy + off, float(c), proj.z - 0.0004));
    }
    return sum / float(uShadowTaps);
}

float sampleCSM(vec3 worldPos, vec3 geomNormal, float viewDist) {
    if (viewDist > uCascadeSplits[2]) return 1.0;
    int c = (viewDist < uCascadeSplits[0]) ? 0 : ((viewDist < uCascadeSplits[1]) ? 1 : 2);
    float vis = sampleCascade(c, worldPos, geomNormal);
    if (c < 2) {
        float split = uCascadeSplits[c];
        float band = split * 0.12;
        if (viewDist > split - band) {
            float t = (viewDist - (split - band)) / band;
            float nextVis = sampleCascade(c + 1, worldPos, geomNormal);
            vis = mix(vis, nextVis, t);
        }
    } else {
        float fadeStart = uCascadeSplits[2] * 0.85;
        vis = mix(vis, 1.0, smoothstep(fadeStart, uCascadeSplits[2], viewDist));
    }
    return vis;
}

void main() {
    vec3 N = normalize(vNormal);
    // RT screen-space lookup (same convention as chunk.frag)
    vec4 rt = texture(uRT, gl_FragCoord.xy / uSceneRes);
    float dist = length(uCamPos - vPos);
    float sunVis = 1.0;
    if (uCSM > 0.5) sunVis = sampleCSM(vPos, N, dist);
    else sunVis = mix(1.0, clamp(rt.a, 0.0, 1.0), uShadow);
    vec3 gi = rt.rgb;

    // GTAO grounds mobs into corners like the terrain
    float ao = texture(uGTAO, gl_FragCoord.xy / uSceneRes).r;

    float diff = max(dot(N, u_sunDir), 0.0);
    // Phase 8 RTGI whiteout fix: GI irradiance passes through the mob's diffuse
    // albedo (vColor.rgb) instead of landing raw - mobs stopped washing pale white
    vec3 light = uSunColor * diff * 0.85 * sunVis
               + uSkyAmbient * (0.55 + 0.45 * N.y) * ao
               + gi * vColor.rgb * (0.85 * uGI);          // bounced light grounds mobs in the scene

    // Phase 7: dynamic socket-anchored lights (floodlight beams hit mobs)
    for (int i = 0; i < u_lightCount; i++) {
        vec3 L = u_lightPosRadius[i].xyz - vPos;
        float d = length(L);
        float radius = u_lightPosRadius[i].w;
        if (radius <= 0.0 || d >= radius) continue;
        float q = d / radius;
        float w = 1.0 - q * q;
        float f = w * w;
        vec3 Ln = L / max(d, 1e-4);
        if (u_lightDirCone[i].w > -1.0) {
            float dotC = dot(Ln, u_lightDirCone[i].xyz);
            if (dotC < u_lightDirCone[i].w) continue;
            f *= (dotC - u_lightDirCone[i].w) / max(1e-3, 1.0 - u_lightDirCone[i].w) * 0.6 + 0.4;
        }
        light += u_lightColorInt[i].rgb * (u_lightColorInt[i].a * f * max(dot(N, Ln), 0.0));
    }

    light = max(light, vec3(0.05));           // never pitch black
    vec3 col = vColor.rgb * light;
    col += vColor.rgb * vColor.a * 2.4;       // emissive glow (cinder eyes, crown...)
    float fogF = 1.0 - exp(-dist * dist * uFogDensity);
    col = mix(col, uFogColor, clamp(fogF, 0.0, 0.9));
    fragColor = vec4(col, 1.0);
}
