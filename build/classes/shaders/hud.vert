#version 450 core
layout(location = 0) in vec2 aPos;
layout(location = 1) in vec2 aUV;
layout(location = 2) in float aLayer;
layout(location = 3) in vec4 aColor;
uniform vec2 uRes;
out vec2 vUV;
flat out int vLayer;
out vec4 vColor;
void main() {
    vUV = aUV;
    // floor() not int(): int() truncates toward zero, so the solid-quad layer
    // -1 became int(-0.5) = 0 and every solid rect sampled (empty) atlas layer 0
    // -> invisible panels/hearts/crosshair
    vLayer = int(floor(aLayer + 0.5));
    vColor = aColor;
    gl_Position = vec4(aPos.x / uRes.x * 2.0 - 1.0, 1.0 - aPos.y / uRes.y * 2.0, 0.0, 1.0);
}
