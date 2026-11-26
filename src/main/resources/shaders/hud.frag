#version 450 core
in vec2 vUV;
flat in int vLayer;
in vec4 vColor;
uniform sampler2D uFont;
uniform sampler2DArray uAtlas;
out vec4 fragColor;
void main() {
    if (vLayer == 100000) {           // glyph
        float a = texture(uFont, vUV).r;
        if (a <= 0.002) discard;
        fragColor = vec4(vColor.rgb, vColor.a * a);
    } else if (vLayer >= 0) {         // atlas tile (icons)
        fragColor = texture(uAtlas, vec3(vUV, vLayer)) * vColor;
    } else {                          // solid quad
        fragColor = vColor;
    }
}
