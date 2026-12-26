#version 450 core
in vec3 vColor;
out vec4 fragColor;
void main() {
    vec2 d = gl_PointCoord * 2.0 - 1.0;
    float a = clamp(1.0 - dot(d, d), 0.0, 1.0);
    if (a < 0.15) discard;
    fragColor = vec4(vColor, a);
}
