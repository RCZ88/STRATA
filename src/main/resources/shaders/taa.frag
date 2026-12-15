#version 450 core
// STRATA Phase 7: Temporal Anti-Aliasing resolve.
//  - 3x3 closest-depth velocity dilation (sharp silhouette reprojection),
//  - YCoCg variance clipping (gamma 1.15) in Reinhard-compressed HDR space
//    (HDR fireflies can never corrupt the blend weights),
//  - v5.9.1: JITTERED current/previous view-projection for the reprojection.
//    The scene color AND depth are rendered with the jittered VP, and the
//    history was rendered with the previous frame's jittered VP, so exact
//    reprojection needs jittered matrices on BOTH ends. (v5.8 used unjittered
//    matrices, leaving a Halton-varying half-texel error = the "everything
//    shakes while moving" wobble.) History is invalid for one frame after
//    resize/teleport -> passthrough.
in vec2 vUV;
out vec4 fragColor;

uniform sampler2D uCurrentColor;
uniform sampler2D uHistoryColor;
uniform sampler2D uCurrentDepth;
uniform mat4 uInvCurVP;      // inverse of the UNJITTERED current VP
uniform mat4 uPrevVP;       // UNJITTERED previous VP
uniform int  uHistoryValid;

vec3 rgbToYCoCg(vec3 c) {
    return vec3(
        0.25 * c.r + 0.5 * c.g + 0.25 * c.b,
        0.5  * c.r - 0.5  * c.b,
        -0.25 * c.r + 0.5 * c.g - 0.25 * c.b
    );
}
vec3 yCoCgToRgb(vec3 c) {
    return vec3(
        c.x + c.y - c.z,
        c.x + c.z,
        c.x - c.y - c.z
    );
}
// Reinhard-weighted color space: compresses HDR fireflies for clipping
vec3 compressHDR(vec3 c) { return c / (1.0 + max(c.r, max(c.g, c.b))); }
vec3 expandHDR(vec3 c)   { return c / max(1.0 - max(c.r, max(c.g, max(c.b, 0.0))), 1e-4); }

void main() {
    vec2 texel = 1.0 / vec2(textureSize(uCurrentColor, 0));
    vec3 curColor = texture(uCurrentColor, vUV).rgb;
    if (uHistoryValid == 0) {
        fragColor = vec4(curColor, 1.0);
        return;
    }

    // 1. closest depth in the 3x3 neighborhood -> best reprojected surface
    float minDepth = 1.0;
    vec2 bestUV = vUV;
    vec3 m1 = vec3(0.0);
    vec3 m2 = vec3(0.0);
    for (int y = -1; y <= 1; y++)
        for (int x = -1; x <= 1; x++) {
            vec2 suv = vUV + vec2(x, y) * texel;
            float d = texture(uCurrentDepth, suv).r;
            if (d < minDepth) { minDepth = d; bestUV = suv; }
            vec3 s = rgbToYCoCg(compressHDR(texture(uCurrentColor, suv).rgb));
            m1 += s;
            m2 += s * s;
        }

    // 2. reproject that surface position into the previous frame
    vec4 clipPos = vec4(bestUV * 2.0 - 1.0, minDepth * 2.0 - 1.0, 1.0);
    vec4 worldPos = uInvCurVP * clipPos;
    worldPos /= worldPos.w;
    vec4 prevClip = uPrevVP * worldPos;
    vec2 prevUV = (prevClip.xy / prevClip.w) * 0.5 + 0.5;
    if (prevUV.x < 0.0 || prevUV.x > 1.0 || prevUV.y < 0.0 || prevUV.y > 1.0) {
        fragColor = vec4(curColor, 1.0);
        return;
    }

    // 3. YCoCg variance clipping (kills ghosting behind moving mobs/particles)
    vec3 mu = m1 / 9.0;
    vec3 sigma = sqrt(max(m2 / 9.0 - mu * mu, vec3(0.0)));
    const float gamma = 1.15;
    vec3 boxMin = mu - gamma * sigma;
    vec3 boxMax = mu + gamma * sigma;
    vec3 hist = rgbToYCoCg(compressHDR(texture(uHistoryColor, prevUV).rgb));
    hist = clamp(hist, boxMin, boxMax);

    // 4. velocity-adaptive blend: slow on statics, fast on motion
    vec3 curY = rgbToYCoCg(compressHDR(curColor));
    float velocity = length((vUV - prevUV) * vec2(textureSize(uCurrentColor, 0)));
    float blend = mix(0.08, 0.22, clamp(velocity * 0.15, 0.0, 1.0));

    vec3 resolved = expandHDR(yCoCgToRgb(mix(hist, curY, blend)));
    fragColor = vec4(max(resolved, vec3(0.0)), 1.0);
}
