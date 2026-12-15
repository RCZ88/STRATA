#version 450 core
// STRATA Phase 1A: mob (box) prepass vertex shader - 10-float layout (pos3, normal3, rgba4).
layout(location = 0) in vec3 aPos;
layout(location = 1) in vec3 aNormal;
layout(location = 2) in vec4 aColor;

uniform mat4 uVP;

out vec3 vNormal;

void main() {
    vNormal = aNormal;
    gl_Position = uVP * vec4(aPos, 1.0);
}
