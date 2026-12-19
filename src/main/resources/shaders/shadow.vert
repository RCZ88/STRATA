#version 450 core
// STRATA Phase 7: cascade shadow-map depth pass (CSM).
// Works on BOTH vertex layouts:
//  - chunk 13-float layout (terrain, machines, entity boxmodels): aPos 0, aUV 1, aLayer 2
//  - mob 10-float layout (cube limbs): aPos 0 (aUV/aLayer unbound -> zeros, alpha-test off)
// Foliage sway matches chunk.vert so leaf shadows follow the visible canopy.
layout(location = 0) in vec3 aPos;
layout(location = 1) in vec2 aUV;
layout(location = 2) in float aLayer;
layout(location = 6) in float aAO;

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

uniform mat4 uLightVP;
uniform vec3 uOffset;   // crack-overlay style world shift (0 for everything else)
uniform vec2 uWindDir;   // ENG-T4: matches chunk.vert's Environmental Shear Vector
uniform float uWindPhase; // ENG-T4: the wind clock phase (radians)

out vec2 vUV;
flat out int vLayer;

void main() {
    vec3 p = aPos + uOffset;
    // vegetation sway (same math as chunk.vert; marker range 1.5..6 only -
    // power/stress bands 8..23 must NOT wobble machines)
    // ENG-T4: displacement runs along the Environmental Shear Vector.
    if (aAO > 1.5 && aAO < 6.0) {
        float amt = (aAO - 1.5) * 0.55;
        float w1 = sin(u_time * 1.9 + aPos.x * 0.9 + aPos.z * 0.7 + uWindPhase);
        float w2 = cos(u_time * 2.7 + aPos.x * 1.3 + aPos.z * 0.4 + uWindPhase);
        vec2 windPerp = vec2(-uWindDir.y, uWindDir.x);
        p.xz += uWindDir * (w1 * 0.055 * amt) + windPerp * (w2 * 0.045 * amt);
    }
    vUV = aUV;
    vLayer = int(floor(aLayer + 0.5));
    gl_Position = uLightVP * vec4(p, 1.0);
}
