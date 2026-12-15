#version 450 core
// FSR1 RCAS sharpening pass: fullscreen triangle, uv passthrough.
layout(location = 0) in vec2 aPos;
out vec2 vUV;
void main() {
    vUV = aPos * 0.5 + 0.5;
    gl_Position = vec4(aPos, 0.0, 1.0);
}
