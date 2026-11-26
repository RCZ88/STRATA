#version 450 core
// STRATA Phase 1A: mob prepass fragment - world normal to the g-buffer.
in vec3 vNormal;
layout(location = 0) out vec4 outNormal;

void main() {
    outNormal = vec4(normalize(vNormal) * 0.5 + 0.5, 1.0);
}
