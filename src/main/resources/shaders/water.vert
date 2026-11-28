#version 450 core
// shared game-state UBO (see bf.gfx.ShaderUniformManager)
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

layout(location = 0) in vec3 aPos;
layout(location = 1) in float aSky;
layout(location = 2) in float aBlk;
layout(location = 3) in float aEmis;
layout(location = 4) in float aLvl;   // flow level 0..1 (1 = full source)
layout(location = 5) in float aFlowX; // Phase 8: dominant outflow dir (-1..1)
layout(location = 6) in float aFlowZ;

uniform mat4 uVP;

out vec3 vPos;
out float vSky;
out float vBlk;
out float vEmis;
out float vLvl;
out vec2 vFlow;

void main() {
    vec3 p = aPos;
    if (aEmis < 0.5) { // water bob: flowing water churns harder than a still source
        float flowMag = clamp(length(vec2(aFlowX, aFlowZ)), 0.0, 1.0);
        float flowAmp = 0.020 + (1.0 - aLvl) * 0.035 + flowMag * 0.02;
        p.y += sin(p.x * 1.35 + u_time * (1.35 + flowMag * 1.6)) * flowAmp
             + cos(p.z * 1.75 + u_time * (1.05 + flowMag * 1.2)) * flowAmp;
    }
    vPos = p;
    vSky = aSky;
    vBlk = aBlk;
    vEmis = aEmis;
    vLvl = aLvl;
    vFlow = vec2(aFlowX, aFlowZ);
    gl_Position = uVP * vec4(p, 1.0);
}
