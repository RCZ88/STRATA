#version 450 core
in vec2 vUV;
uniform sampler2D uTex;
uniform vec2 uDir;   // texel-sized direction
out vec4 fragColor;
void main() {
    vec3 c = texture(uTex, vUV).rgb * 0.227;
    c += (texture(uTex, vUV + uDir * 1.384).rgb + texture(uTex, vUV - uDir * 1.384).rgb) * 0.316;
    c += (texture(uTex, vUV + uDir * 3.230).rgb + texture(uTex, vUV - uDir * 3.230).rgb) * 0.070;
    fragColor = vec4(c, 1.0);
}
