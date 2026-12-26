#version 450 core
// v5.6.2 weather: rain streak fragment - sky-tinted translucent streak.
in float vAlpha;
out vec4 fragColor;
uniform vec3 uTint;
void main() {
    if (vAlpha <= 0.004) discard;
    fragColor = vec4(uTint, vAlpha * 0.55);
}
