#version 450 core
// STRATA Phase 1A: mobs now sample the ray-traced lighting buffer, so they sit
// IN the RT shadows and one-bounce GI instead of floating on a flat analytic term.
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
uniform float uShadow;        // 0/1 RT shadow lookup strength
uniform float uGI;            // 0/1 GI application strength
out vec4 fragColor;

void main() {
    vec3 N = normalize(vNormal);
    // RT screen-space lookup (same convention as chunk.frag)
    vec4 rt = texture(uRT, gl_FragCoord.xy / uSceneRes);
    float sunVis = mix(1.0, clamp(rt.a, 0.0, 1.0), uShadow);
    vec3 gi = rt.rgb;

    float diff = max(dot(N, u_sunDir), 0.0);
    vec3 light = uSunColor * diff * 0.85 * sunVis
               + uSkyAmbient * (0.55 + 0.45 * N.y)
               + gi * (0.85 * uGI);          // bounced light grounds mobs in the scene
    light = max(light, vec3(0.05));           // never pitch black
    vec3 col = vColor.rgb * light;
    col += vColor.rgb * vColor.a * 2.4;       // emissive glow (cinder eyes, crown...)
    float dist = length(uCamPos - vPos);
    float fogF = 1.0 - exp(-dist * dist * uFogDensity);
    col = mix(col, uFogColor, clamp(fogF, 0.0, 0.9));
    fragColor = vec4(col, 1.0);
}
