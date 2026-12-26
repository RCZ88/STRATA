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
uniform vec2 uWindDir;   // ENG-T4: the Environmental Shear Vector (strata_layout
                         // landforms.hexBenches.windDir, normalized, camera stratum)
uniform float uWindPhase; // ENG-T4: the wind clock phase (radians, time-driven)

out vec3 vPos;
out vec2 vUV;
flat out int vLayer;
out vec3 vNormal;
out float vSky;
out float vBlk;
out float vAO;
out float vEmis;
out float vShock;   // Phase 5: radial ground shockwave ring band 0..1

void main() {
    vec3 p = aPos + uOffset;
    float shock = 0.0;
    // Phase 5: Valkor's heavy slams arm u_shockwaveOriginTime = (x, y, z, t0).
    // The expanding ring lifts vertices briefly across the monolith floor;
    // the fragment pass tints the passing front thermal (the cost color).
    if (u_shockwaveOriginTime.w > 0.0) {
        float age = u_time - u_shockwaveOriginTime.w;
        if (age >= 0.0 && age < 1.1) {
            float r = length(p.xz - u_shockwaveOriginTime.xz);
            float front = age * 14.0;            // wave speed (blocks/s)
            float band = 1.0 - abs(r - front) / 1.6;
            if (band > 0.0) {
                float decay = 1.0 - age / 1.1;
                p.y += band * band * 0.22 * decay;
                shock = band * decay;
            }
        }
    }
    // sway marker encoded in the AO slot: >1.5 means vegetation/leaves
    // ENG-T4: the displacement now runs ALONG the Environmental Shear Vector
    // (uWindDir) with the wind clock phase - canopy bends with the authored
    // stratum wind; trunks (never in the sway band) stay rigid.
    // R37 (two sway bands): markers < 2.5 = LEAF CANOPIES - the R28 smooth
    // per-vertex phase stays (adjacent leaf cubes share corners; any
    // per-block phase would tear the canopy open). Markers >= 2.5 =
    // SINGLE-CELL PLANTS (tall grass, ferns, flowers, kelp, cross tufts):
    // the phase comes ONLY from the per-block hash baked into the marker -
    // all corners of the block share it, so the plant sways as ONE RIGID
    // body. The old single formula gave every corner of a grass cube its
    // own phase: the cube deformed and tore open see-through slits along
    // its own edges ~2x/second (the "grass textures glitching" report).
    if (aAO > 1.5 && aAO < 6.0) {   // sway markers only - power/stress bands (8..23) never wobble
        float amt = (aAO - 1.5) * 0.55;
        vec2 windPerp = vec2(-uWindDir.y, uWindDir.x);
        if (aAO >= 2.5) {
            // R37 rigid plant band: phase per BLOCK (baked in the marker).
            float w1 = sin(u_time * 1.9 + aAO * 17.31 + uWindPhase);
            float w2 = cos(u_time * 2.7 + aAO * 13.73 + uWindPhase);
            p.xz += uWindDir * (w1 * 0.055 * amt) + windPerp * (w2 * 0.045 * amt);
        } else {
            float w1 = sin(u_time * 1.9 + aPos.x * 0.9 + aPos.z * 0.7 + uWindPhase);
            float w2 = cos(u_time * 2.7 + aPos.x * 1.3 + aPos.z * 0.4 + uWindPhase);
            p.xz += uWindDir * (w1 * 0.055 * amt) + windPerp * (w2 * 0.045 * amt);
        }
    }
    vPos = p;
    vUV = aUV;
    vLayer = int(floor(aLayer + 0.5));
    vNormal = aNormal;
    vSky = aSky;
    vBlk = aBlk;
    vAO = (aAO > 6.0) ? aAO : min(aAO, 1.0);   // R28: the stress/power band (8..23) passes through for chunk.frag's decoder (was clamped dead)
    vEmis = aEmis;
    vShock = shock;
    gl_Position = uVP * vec4(p, 1.0);
}
