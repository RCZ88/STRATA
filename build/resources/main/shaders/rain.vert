#version 450 core
// v5.6.2 weather: procedural rain streaks. Zero attribute buffers - every
// drop is derived from gl_VertexID so the pass costs one empty VAO + one
// draw call and allocates nothing per frame (Phase 0 zero-alloc rule).
uniform mat4 uVP;
uniform vec3 uCamPos;
uniform vec3 uCamRight;
uniform float uTime;
uniform float uAmount;   // 0..1 rain intensity
uniform float uStorm;    // 0..1 storm slant
uniform float uIndoor;   // 0 outdoors .. 0.85 deep indoors (skylight gated)
out float vAlpha;

float hash1(float n) { return fract(sin(n) * 43758.5453123); }

void main() {
    int id = gl_VertexID / 6;
    int v = gl_VertexID % 6;
    float h1 = hash1(float(id) * 12.9898 + 1.0);
    float h2 = hash1(float(id) * 78.233 + 2.0);
    float h3 = hash1(float(id) * 39.425 + 3.0);
    float h4 = hash1(float(id) * 53.117 + 4.0);

    float span = 30.0;
    float band = 19.0;
    float speed = 21.0 + 10.0 * h2;
    vec2 wind = vec2(2.4, 1.1) * uStorm * 2.0;

    // wrapping cell around the camera (XZ ring + Y fall band)
    vec3 base;
    base.x = uCamPos.x + (h1 - 0.5) * span;
    base.z = uCamPos.z + (h3 - 0.5) * span;
    float fall = mod(h4 * band + uTime * speed, band);
    base.y = uCamPos.y + 18.0 - fall;

    // streak quad: thin along camera-right, long along the fall direction
    vec2 c = v == 0 ? vec2(-0.5, 0.0) : v == 1 ? vec2( 0.5, 0.0) : v == 2 ? vec2( 0.5, 1.0)
           : v == 3 ? vec2(-0.5, 0.0) : v == 4 ? vec2( 0.5, 1.0) : vec2(-0.5, 1.0);
    float width = 0.013 + 0.011 * h2;
    float len = (0.42 + 0.5 * h4) * (0.75 + 0.5 * uAmount);
    vec3 fallDir = normalize(vec3(wind.x, -speed, wind.y));
    vec3 world = base + uCamRight * (c.x * width) + fallDir * (c.y * len);
    // wind slant shifts the spawn column so streaks land where they visually fall
    world.xz += wind * (c.y * len) * -0.0;

    // soft fade near the ring edge so drops never pop in
    // R28 W3: (a) the near-camera fade now starts at 45% of the ring (was
    // 32% — the old fade-in began at 9.6 m, so the space right in front of
    // the player looked dry); (b) per-drop density: a drop whose hash is
    // above the storm intensity goes fully transparent, so light rain is
    // actually sparse and storms actually thicken; (c) head/tail alpha
    // gradient along the streak (c.y): bright head, fading tail — the old
    // constant-alpha quad read as a flat harsh needle.
    float d = distance(world.xz, uCamPos.xz);
    float fade = 1.0 - smoothstep(span * 0.45, span * 0.5, d);
    fade *= 0.55 + 0.45 * hash1(float(id) * 91.7 + 5.0);
    fade *= step(h2, 0.25 + 0.75 * uAmount);
    float headTail = 0.35 + 0.65 * c.y;
    vAlpha = uAmount * fade * headTail * (1.0 - uIndoor);

    gl_Position = uVP * vec4(world, 1.0);
}
