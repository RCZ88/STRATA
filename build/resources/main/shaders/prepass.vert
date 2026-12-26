#version 450 core
// STRATA Phase 1A: Opaque Depth + World-Normal prepass (terrain layout).
// Same 13-float vertex layout and sway math as chunk.vert so the depth written
// here matches the scene pass EXACTLY (scene pass re-draws with depthFunc GL_EQUAL).
layout(location = 0) in vec3 aPos;
layout(location = 1) in vec2 aUV;
layout(location = 2) in float aLayer;
layout(location = 3) in vec3 aNormal;
layout(location = 4) in float aSky;
layout(location = 5) in float aBlk;
layout(location = 6) in float aAO;
layout(location = 7) in float aEmis;

uniform mat4 uVP;
// R28: the wind state chunk.vert sways by - set by Renderer right beside
// the chunk shader's own copies so the two passes can never disagree.
uniform vec2 uWindDir;
uniform float uWindPhase;
// shared UBO: u_time drives the identical vegetation sway as chunk.vert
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

out vec2 vUV;
flat out int vLayer;
out vec3 vNormal;

void main() {
    vec3 p = aPos;
    // R28 (texture-glitch RC#3): sway math now mirrors chunk.vert EXACTLY
    // (same uWindPhase clock + same uWindDir-axis displacement). The old
    // phase-0, x/z-only formula desynced this depth prepass from the color
    // pass the moment windPhase advanced, so GTAO/GI/SSR read a differently
    // swayed surface than the scene draws -> animated dark seams hugging
    // every swaying trunk/canopy face.
    // R37: mirrors chunk.vert's TWO sway bands byte-for-byte (leaf canopies
    // < 2.5 keep the per-vertex phase; rigid plants >= 2.5 phase from the
    // marker only) - the depth prepass MUST keep reading the same geometry
    // the color pass draws, band for band.
    if (aAO > 1.5 && aAO < 6.0) {   // sway markers only - power/stress bands (8..23) never wobble
        float amt = (aAO - 1.5) * 0.55;
        vec2 windPerp = vec2(-uWindDir.y, uWindDir.x);
        if (aAO >= 2.5) {
            float w1 = sin(u_time * 1.9 + aAO * 17.31 + uWindPhase);
            float w2 = cos(u_time * 2.7 + aAO * 13.73 + uWindPhase);
            p.xz += uWindDir * (w1 * 0.055 * amt) + windPerp * (w2 * 0.045 * amt);
        } else {
            float w1 = sin(u_time * 1.9 + aPos.x * 0.9 + aPos.z * 0.7 + uWindPhase);
            float w2 = cos(u_time * 2.7 + aPos.x * 1.3 + aPos.z * 0.4 + uWindPhase);
            p.xz += uWindDir * (w1 * 0.055 * amt) + windPerp * (w2 * 0.045 * amt);
        }
    }
    vUV = aUV;
    vLayer = int(floor(aLayer + 0.5));
    vNormal = aNormal;
    gl_Position = uVP * vec4(p, 1.0);
}
