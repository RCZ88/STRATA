#version 450 core
// STRATA Phase 1A: game-wide state lives in the shared GameplayStateUBO (binding 0,
// std140, fed by bf.gfx.ShaderUniformManager) instead of scattered per-program uniforms.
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
layout(location = 1) in vec2 aUV;
layout(location = 2) in float aLayer;
layout(location = 3) in vec3 aNormal;
layout(location = 4) in float aSky;
layout(location = 5) in float aBlk;
layout(location = 6) in float aAO;
layout(location = 7) in float aEmis;

uniform mat4 uVP;
uniform vec3 uOffset;   // crack overlay shift (0,0,0 for terrain)

out vec3 vPos;
out vec2 vUV;
flat out int vLayer;
out vec3 vNormal;
out float vSky;
out float vBlk;
out float vAO;
out float vEmis;

void main() {
    vec3 p = aPos + uOffset;
    // sway marker encoded in the AO slot: >1.5 means vegetation/leaves
    if (aAO > 1.5) {
        float amt = (aAO - 1.5) * 0.55;
        float w1 = sin(u_time * 1.9 + aPos.x * 0.9 + aPos.z * 0.7);
        float w2 = cos(u_time * 2.7 + aPos.x * 1.3 + aPos.z * 0.4);
        p.x += w1 * 0.055 * amt;
        p.z += w2 * 0.045 * amt;
    }
    vPos = p;
    vUV = aUV;
    vLayer = int(floor(aLayer + 0.5));
    vNormal = aNormal;
    vSky = aSky;
    vBlk = aBlk;
    vAO = min(aAO, 1.0);
    vEmis = aEmis;
    gl_Position = uVP * vec4(p, 1.0);
}
