#version 450 core
layout(location = 0) in vec3 aPos;
layout(location = 1) in vec3 aColor;
layout(location = 2) in float aSize;
uniform mat4 uVP;
uniform vec2 uRes;
uniform vec3 uCamPos;
out vec3 vColor;
void main() {
    vec4 p = uVP * vec4(aPos, 1.0);
    gl_Position = p;
    float d = max(distance(aPos, uCamPos), 0.5);
    gl_PointSize = clamp(aSize * uRes.y * 0.0016 / d, 1.0, 18.0);
    vColor = aColor;
}
