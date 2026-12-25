#version 450 core
in vec2 vUV;
// shared game-state UBO: u_time drives the underwater refraction wobble
layout(std140, binding = 0) uniform GameplayStateUBO {
    float u_time;
    float u_gloomDensity;
    vec3  u_sunDir;
    float u_worldGravity;
    vec4  u_shockwaveOriginTime;
    vec4  u_combatFeedback;   // x damage, y stun, z blind, w damageAngleRad (world)
    int   u_visorLensMode;
    int   u_activePointLights;
};
uniform sampler2D uScene;
uniform sampler2D uBloom;
uniform sampler2D uExposureTex;   // Phase 7: 1x1 R16F GPU eye-adaptation state
uniform float uManualEV;          // user exposure setting (EV multiplier)
uniform int   uAdaptOn;           // Phase 7: 1 = use the adaptive exposure, 0 = manual only
uniform int   uToneMode;     // 0 = PBR Neutral, 1 = ACES, 2 = AgX filmic (default)
uniform int   uUnder;
uniform float uBloomAmt;
uniform float uVignette;
// ---- R21 WET SCREEN: accumulated lens wetness (0..1). Rises while it
// rains outdoors, dries out over ~25 s after. uUnder suppresses it ----
uniform float uRainWet = 0.0;
// R28 W3: WALL-CLOCK seconds for the droplet lifecycle (the ubo u_time is
// frame-counted — one tick per frame made the R21 drops effectively frozen).
uniform float uRainTime = 0.0;
// ---- STRATA Phase 2A sensory combat uniforms ----
uniform float uAberrPulse;   // 120 ms chromatic aberration burst after a hit
uniform int   uDarkOut;      // accessibility: blind = dark dimming (not white flash)
uniform float uPlayerYaw;     // converts the world damage angle into screen space
uniform float uStunBlur;     // radial blur + desaturation strength
uniform float uBlind;        // HDR exposure spike (eye-adaptation decayed on CPU)
// R2/T1 (A3): the CameraFeedback FLASH channel (parry/poise-break
// moments; already photosensitivity-clamped + 0.25-capped on the CPU)
uniform float uCamFlash = 0.0;
out vec4 fragColor;

// ---- Khronos-style PBR Neutral tone mapper (hue-preserving highlight rolloff).
// Design: compress ONLY the luminance above the knee and rescale every channel
// by the same ratio (exact hue preservation, no channel clip, no ACES-style
// desaturation wash); extreme whites fold toward neutral so pure HDR emitters
// roll to white smoothly while daylight surfaces keep their albedo texture.
// Below the knee the mapping is the IDENTITY. Mirrored + locked by
// HeadlessTest (monotone, bounded, identity-below-knee, hue-locked).
vec3 pbrNeutral(vec3 v) {
    float l = max(dot(v, vec3(0.2126, 0.7152, 0.0722)), 1e-6);
    const float knee = 0.80;           // where soft compression starts
    const float comp  = 0.20;           // shoulder curvature (lower = harder)
    float lC = knee + (l - knee) / (1.0 + max(l - knee, 0.0) * comp);
    vec3 outc = v * (lC / l);           // same scale on every channel: hue kept
    // extreme highlights may still exceed 1.0 channel-wise: fold to white
    float m = max(outc.r, max(outc.g, outc.b));
    if (m > 1.0) outc = mix(outc, vec3(min(m, 1.35)), 0.5);
    return clamp(outc, 0.0, 1.0);
}

vec3 aces(vec3 x) {
    const float a = 2.51, b = 0.03, c = 2.43, d = 0.59, e = 0.14;
    return clamp((x * (a * x + b)) / (x * (c * x + d) + e), 0.0, 1.0);
}

// ---- Phase 7: AgX filmic tone mapper (Troy Sobotka / Benjamin Wrensch
// approximation). AgX maps a WIDE dynamic range onto display with gentle
// pastel highlights and rich saturated shadows - the filmic look the
// grainy washed-out pipeline was missing. IMPORTANT: the contrast polynomial
// already incorporates the ~2.2 display encoding curve - do NOT apply
// pow(1/2.2) after agxToneMap or the midtones wash out.
vec3 agxDefaultContrastApprox(vec3 x) {
    vec3 x2 = x * x;
    vec3 x4 = x2 * x2;
    return + 15.5     * x4 * x2
           - 40.14    * x4 * x
           + 31.96    * x4
           - 6.868    * x2 * x
           + 0.4298   * x2
           + 0.1191   * x
           - 0.00232;
}

vec3 agxToneMap(vec3 val) {
    const mat3 agx_mat = mat3(
        0.842479062253094,  0.0423282422610123, 0.0423756549057051,
        0.0784335999999992, 0.878468636469772,  0.0784336,
        0.0792237451477643, 0.0791661274605434, 0.879142973793104
    );
    const mat3 agx_mat_inv = mat3(
         1.19687900512017,   -0.0528968517574562, -0.0529716355144438,
        -0.0980208811401368,  1.15190312990417,   -0.0980434501171241,
        -0.0990297440797205, -0.0989611768448433,  1.15107367264116
    );
    const float min_ev = -12.47393;
    const float max_ev =   4.026069;

    val = agx_mat * max(val, vec3(1e-6));
    val = clamp(log2(val), min_ev, max_ev);
    val = (val - min_ev) / (max_ev - min_ev);
    val = agxDefaultContrastApprox(val);
    val = agx_mat_inv * val;

    // punchy look: gentle contrast + slight saturation lift in midtones
    vec3 luma = vec3(dot(val, vec3(0.2126, 0.7152, 0.0722)));
    val = pow(max(val, vec3(0.0)), vec3(1.15));
    val = mix(luma, val, 1.22);
    return clamp(val, 0.0, 1.0);
}

float hash12(vec2 p) {
    vec3 p3 = fract(vec3(p.xyx) * 0.1031);
    p3 += dot(p3, p3.yzx + 33.33);
    return fract((p3.x + p3.y) * p3.z);
}

void main() {
    vec2 uv = vUV;
    vec2 fromCenter = uv - 0.5;

    // ---- (r0) R21 WET LENS: rain droplets refract the whole frame ----
    // Computed FIRST so every scene read (aberration, stun blur, tints,
    // bloom) looks THROUGH the wet glass. R28 W3 REWORK of the droplet
    // field (the old one read as flat static noise):
    //   * wall-clock uRainTime -> drops actually SLIDE (2-8 s per cell)
    //   * the tail now trails BELOW the slide direction (was above)
    //   * per-drop INVERTED refraction (a droplet magnifies, not smears)
    //   * density ramps with the storm (spawn prob + radius grow with wet)
    //   * a soft 5-tap blur grows behind the whole wet frame
    float lensGloss = 0.0;
    float r28WetBlur = 0.0;
    if (uRainWet > 0.015 && uUnder == 0) {
        float wet = clamp(uRainWet, 0.0, 1.0);
        float density = smoothstep(0.015, 0.6, uRainWet);
        vec2 lensOff = vec2(0.0);
        for (int i = 0; i < 3; i++) {
            float cell = 17.0 - float(i) * 4.0;                 // 17 / 13 / 9 cells
            vec2 gp = vUV * vec2(cell * 1.6, cell);
            vec2 cid = floor(gp);
            vec2 f = fract(gp);
            float r1 = hash12(cid + float(i) * 37.7);
            float r2 = hash12(cid.yx + float(i) * 91.3);
            float r3 = hash12(cid + float(i) * 53.1 + 17.0);
            // wall-clock slide: fast drops every ~2 s, slow ones ~8 s,
            // with an in-back start (anticipation) and a fade-in near birth
            float slide = fract(uRainTime * (0.12 + 0.38 * r3) + r1);
            float birth = smoothstep(0.0, 0.08, slide);
            vec2 dpos = vec2(0.15 + 0.7 * r1, 0.95 - slide * 0.9);
            float rad = (0.08 + 0.14 * r3) * (0.75 + 0.45 * density);
            vec2 dv = f - dpos;
            float dl = length(dv);
            // spawn probability ramps with the storm: ~30% of cells in
            // drizzle, ~85% in a downpour (was fixed 35%)
            float spawn = step(0.70 - 0.55 * density, r2);
            float droplet = (1.0 - smoothstep(rad * 0.7, rad, dl)) * spawn * birth;
            // INVERTED refraction: sample mirrored about the drop centre —
            // a real droplet is a lens, it magnifies what is behind it.
            // (The old outward push read as a bump-like smudge.)
            lensOff += (dpos - f) * droplet * (0.055 + 0.035 * r3) * wet;
            lensGloss = max(lensGloss, droplet);
            // the streak tail the drop leaves as it slides — BELOW it
            // (dv.y < 0 is screen-below the drop centre) with a soft head
            float tail = smoothstep(0.05, 0.0, abs(dv.x))
                       * step(-dv.y, 0.0) * (1.0 - smoothstep(0.0, 0.42, -dv.y))
                       * smoothstep(0.30, 0.65, r2) * birth;
            lensGloss = max(lensGloss, tail * 0.55);
            lensOff.y += tail * 0.0045 * wet;
        }
        uv += lensOff;
        // soft lens blur that grows with the wetness + droplet coverage:
        // what sells "water on glass" is the slight defocus behind it
        r28WetBlur = (0.35 * wet + 0.65 * clamp(lensGloss, 0.0, 1.0)) * 2.2e-3;
        fromCenter = uv - 0.5;
    }

    // ---- (a) 120 ms chromatic aberration pulse on hit ----
    float aberr = uAberrPulse * 0.0045;
    vec2 off = normalize(fromCenter + 1e-6) * aberr * length(fromCenter);
    vec3 scene;
    if (r28WetBlur > 0.0) {
        // R28 W3: the wet-lens defocus — a 5-tap poisson blur of the scene
        // behind the droplet field (cheap: fixed taps, no loops beyond 5)
        vec2 rb = vec2(r28WetBlur);
        scene = texture(uScene, uv).rgb * 0.36
              + texture(uScene, uv + vec2( rb.x,  rb.y)).rgb * 0.16
              + texture(uScene, uv + vec2(-rb.x,  rb.y)).rgb * 0.16
              + texture(uScene, uv + vec2( rb.x, -rb.y)).rgb * 0.16
              + texture(uScene, uv + vec2(-rb.x, -rb.y)).rgb * 0.16;
        if (aberr > 0.0001) {
            scene.r = texture(uScene, uv + off).r;
        }
    } else if (aberr > 0.0001) {
        scene.r = texture(uScene, uv + off).r;
        scene.g = texture(uScene, uv).g;
        scene.b = texture(uScene, uv - off).b;
    } else {
        scene = texture(uScene, uv).rgb;
    }

    // ---- (b) stun / poise break: radial motion blur (5 taps) ----
    if (uStunBlur > 0.01) {
        float strength = uStunBlur * 0.028;
        vec3 acc = vec3(0.0);
        float total = 0.0;
        for (int i = 1; i <= 5; i++) {
            float t = float(i) / 5.0;
            vec2 su = uv - fromCenter * strength * t;
            float w = 1.0 - t * 0.6;
            acc += texture(uScene, su).rgb * w;
            total += w;
        }
        vec3 blurred = acc / total;
        scene = mix(scene, blurred, 0.75);
    }

    // bloom adds BEFORE tonemapping (HDR energy), amount kept low: only true
    // HDR emitters (sun disc, emissives, hot speculars) ride the halo
    scene += texture(uBloom, uv).rgb * uBloomAmt;

    // ---- (c) water / lava tinting ----
    if (uUnder == 1) {
        uv += vec2(sin(uv.y * 42.0 + u_time * 2.4), cos(uv.x * 38.0 + u_time * 2.1)) * 0.0035;
        scene = texture(uScene, uv).rgb + texture(uBloom, uv).rgb * uBloomAmt;
        scene *= vec3(0.55, 0.78, 0.9);
    } else if (uUnder == 2) {
        scene *= vec3(1.25, 0.55, 0.28);
    }

    // ---- (d) blinded: HDR exposure spike, eye-adaptation decay (CPU side) ----
    if (uBlind > 0.01) {
        if (uDarkOut == 1) scene *= 1.0 - uBlind * 0.82;            // dark-out blindness
        else scene *= 1.0 + uBlind * 3.2;                            // HDR white-out spike
    }

    // ---- (e) Phase 7 adaptive exposure (GPU eye-adaptation state x manual EV) ----
    // The adapt compute clamps to the authored TimeOfDay band already; the
    // manual EV slider keeps full authority over the user's brightness.
    float autoExp = (uAdaptOn == 1) ? texelFetch(uExposureTex, ivec2(0, 0), 0).r : 1.0;
    float exposure = clamp(autoExp * uManualEV, 0.10, 8.0);
    scene *= exposure;
    vec3 c = (uToneMode == 1) ? aces(scene)
           : (uToneMode == 2) ? agxToneMap(scene)
           : pbrNeutral(scene);

    // gamma encode ONLY for the linear tone mappers (0/1): AgX's contrast
    // polynomial already carries the display encoding curve
    if (uToneMode != 2) {
        // ---- (f) stun desaturation (60% at full stun) ----
        float lum = dot(c, vec3(0.299, 0.587, 0.114));
        c = mix(vec3(lum), c, 1.16 - uStunBlur * 0.60 * 1.16);

        // ---- (g) directional crimson damage vignette ----
        float dmg = u_combatFeedback.x;
        if (dmg > 0.005) {
            float th = u_combatFeedback.w - uPlayerYaw;
            vec2 ddir = vec2(sin(th), -cos(th));
            vec2 dir = normalize(fromCenter + 1e-6);
            float bias = pow(max(dot(dir, ddir), 0.0), 3.0);
            float edge = pow(length(fromCenter) * 1.45, 2.2);
            float veil = dmg * edge * (0.35 + 1.55 * bias);
            vec3 crimson = vec3(0.62, 0.02, 0.03);
            c = mix(c, crimson, clamp(veil, 0.0, 0.85));
        }

        // ---- (h) gloom encroachment (v3.1 optical contrast rule) ----
        float gloom = u_gloomDensity;
        if (gloom > 0.01) {
            float edge = pow(clamp(length(fromCenter) * 1.55, 0.0, 1.0), 1.7);
            vec3 indigo = vec3(0.055, 0.045, 0.16);   // deep indigo-violet, not black
            vec3 darkened = c * (1.0 - gloom * (0.20 + 0.30 * edge));
            darkened += indigo * gloom * edge * 0.9;
            // static dither (no per-frame re-randomization -> no shimmer)
            float grain = (hash12(uv * vec2(1547.7, 1237.9)) - 0.5) * 0.016;
            darkened += grain * (0.25 + gloom * 0.55);
            c = clamp(darkened, 0.0, 1.0);
        }

        // gentle S-contrast + gamma encode
        c = clamp((c - 0.5) * 1.05 + 0.5 + 0.012, 0.0, 1.0);
        c = pow(c, vec3(1.0 / 2.2));
    } else {
        // AgX path: combat overlays apply on the display-encoded result
        // ---- (f) stun desaturation ----
        float lum = dot(c, vec3(0.299, 0.587, 0.114));
        c = mix(vec3(lum), c, 1.16 - uStunBlur * 0.60 * 1.16);

        // ---- (g) directional crimson damage vignette ----
        float dmg = u_combatFeedback.x;
        if (dmg > 0.005) {
            float th = u_combatFeedback.w - uPlayerYaw;
            vec2 ddir = vec2(sin(th), -cos(th));
            vec2 dir = normalize(fromCenter + 1e-6);
            float bias = pow(max(dot(dir, ddir), 0.0), 3.0);
            float edge = pow(length(fromCenter) * 1.45, 2.2);
            float veil = dmg * edge * (0.35 + 1.55 * bias);
            vec3 crimson = vec3(0.62, 0.02, 0.03);
            c = mix(c, crimson, clamp(veil, 0.0, 0.85));
        }

        // ---- (h) gloom encroachment: film grain ONLY while gloom is active
        // (amplitude 3%, static per-pixel - no per-frame shimmer anywhere else)
        float gloom = u_gloomDensity;
        if (gloom > 0.05) {
            float edge = pow(clamp(length(fromCenter) * 1.55, 0.0, 1.0), 1.7);
            vec3 indigo = vec3(0.055, 0.045, 0.16);
            vec3 darkened = c * (1.0 - gloom * (0.20 + 0.30 * edge));
            darkened += indigo * gloom * edge * 0.9;
            float grain = (hash12(uv * vec2(1547.7, 1237.9)) - 0.5) * 0.03;
            darkened += grain * gloom;
            c = clamp(darkened, 0.0, 1.0);
        }
    }

    float vig = 1.0 - uVignette * 0.32 * pow(length(vUV - 0.5) * 1.35, 3.0);
    c *= vig;

    // ---- (r1) R21 WET LENS: glass shadow + specular sheen on the drops ----
    // R28 W3: softened (the old flat 0.20 shadow + 0.30 white add read as a
    // milky haze patch through the AgX curve; the shadow now only darkens
    // where a droplet actually covers, the sheen is a rim-tinted half).
    if (uRainWet > 0.015 && uUnder == 0) {
        c *= 1.0 - lensGloss * lensGloss * 0.24;                 // droplet shadow (core-weighted)
        c += vec3(0.82, 0.90, 1.0) * lensGloss * (1.0 - lensGloss) * 0.45;   // rim sheen, not a flat wash
    }

    // ---- R2/T1 (A3): the camera flash - a short warm-white lift on the
    // parry/poise-break moments (uDarkOut keeps accessibility: a dark
    // dimming instead of a strobe for photosensitive players).
    if (uCamFlash > 0.002) {
        if (uDarkOut == 1) {
            c *= 1.0 - uCamFlash * 0.5;
        } else {
            c += vec3(1.0, 0.96, 0.88) * uCamFlash * 0.6;
        }
    }

    // G1.2: NaN/Inf firewall - a single bad pixel from any upstream pass
    // (SSR, GTAO, TAA expand) must never paint a permanent black/garbage
    // splat: neutral gray out, never propagate.
    if (any(isnan(c)) || any(isinf(c))) c = vec3(0.5);
    fragColor = vec4(clamp(c, 0.0, 1.0), 1.0);
}
