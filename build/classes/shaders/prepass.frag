#version 450 core
// STRATA Phase 1A: depth + world-normal prepass (fragment).
// Attachment 0 = RGB16F world normals ((n * 0.5 + 0.5) encoded); depth is the
// scene depth attachment shared with the scene FBO, so rt.comp unprojects
// CURRENT-frame geometry and the 1-frame stale-depth smear is gone.
in vec2 vUV;
flat in int vLayer;
in vec3 vNormal;

uniform sampler2DArray uAlbedo;

layout(location = 0) out vec4 outNormal;

void main() {
    // cutout leaves/cross flora: discard matches the scene pass so their depth
    // lands in the prepass exactly where the scene pass will later draw them
    vec4 a = texture(uAlbedo, vec3(vUV, vLayer));
    if (a.a < 0.4) discard;
    outNormal = vec4(normalize(vNormal) * 0.5 + 0.5, 1.0);
}
