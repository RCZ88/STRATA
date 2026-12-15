#version 450 core
layout(location = 0) in vec3 aPos;
layout(location = 1) in vec3 aNormal;
layout(location = 2) in vec4 aColor;   // rgb = color, a = emissive strength (glow)
uniform mat4 uVP;
out vec3 vPos;
out vec3 vNormal;
out vec4 vColor;
void main() {
    vPos = aPos;
    vNormal = aNormal;
    vColor = aColor;
    gl_Position = uVP * vec4(aPos, 1.0);
}
