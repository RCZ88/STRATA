#version 450 core
// STRATA Phase 7: cascade shadow-map fragment (depth-only + cutout alpha test).
in vec2 vUV;
flat in int vLayer;

uniform sampler2DArray uAtlas;
uniform int uAlphaTest;   // 1 = cutout pass (leaves/flora), 0 = solid geometry

void main() {
    if (uAlphaTest == 1) {
        if (texture(uAtlas, vec3(vUV, vLayer)).a < 0.4) discard;
    }
    // depth-only: no color attachment
}
