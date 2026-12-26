#version 450 core
in vec3 vPos;
in float vSky;
in float vBlk;
in float vEmis;
in float vLvl;   // flow level 0..1: 1 = source, lower = flowing
in vec2 vFlow;   // Phase 8: dominant outflow direction (-1..1)
in vec2 vWfSlope; // R27: the Gerstner field's analytic dY/dXZ (water.vert)
in float vWfY;    // R27: the Gerstner height at this vertex (water.vert)
in float vGeoWeight;   // R32: the per-corner eligibility mask (water.vert)
in float vWaterState;  // R32: 0=FLAT 1=RIPPLING 2=FLOWING 3=SWELL 4=BREAKING

uniform sampler2D uScene;   // opaque scene color
uniform sampler2D uDepth;   // scene depth
uniform sampler2D uRT;      // rgb GI, a sun visibility
uniform vec2 uRes;          // scene pass resolution (screen UV + RT lookup)
uniform mat4 uVP;
uniform mat4 uInvVP;
uniform vec3 uCamPos;
// GLSL uniform blocks are PER-STAGE: the fragment shader reads u_sunDir/u_time
// from the shared GameplayStateUBO itself - it is NOT inherited from water.vert.
layout(std140, binding = 0) uniform GameplayStateUBO {
    float u_time;
    float u_gloomDensity;
    vec3  u_sunDir;
    float u_worldGravity;
    vec4  u_shockwaveOriginTime;
    vec4  u_combatFeedback;
    int   u_visorLensMode;
    int   u_activePointLights;
};

uniform vec3 uSunColor;
uniform vec3 uSkyAmbient;
uniform vec3 uFogColor;
uniform float uFogDensity;
uniform int uSSR;
uniform float uShadow;
uniform int uCheap;         // 1 = software renderer: skip noise-heavy paths
uniform float uRain;        // R33C: live rain 0..1 (rain-chop amplitude)
// ---- STAGE-3A: the per-stratum biome atmosphere (UBO binding 2; the same
// block chunk.frag reads) + the material scalars vec4 carrying the
// Gloom-ZONE density on .w. The surface fog below gates the biome composite
// to the ABOVE-water camera (uCamUnder == 0) so flooded trench dives keep
// the authored #061626 @ region-mult identity untouched.
layout(std140, binding = 2) uniform BiomeAtmosphereUBO {
    vec4 u_biomeFogColorDensity;   // rgb = blended stratum fog palette, a = density mult
};
uniform vec4 u_glassAndChamfer;   // x = glass flag, yz reserved, w = Gloom-ZONE density
uniform int uCamUnder;            // 1 = the camera is underwater: stock dive fog
// ---- STAGE-3A (region water identity): the authored region curl
// (WaterRegionRegistry curlAmpMs / curlWaveLenM / curlFreqHz at the camera,
// pushed by Renderer). The SAME three uniforms drive the vertex swell in
// water.vert (the displacement) and the analytic slope fold below (the
// shading), replacing the single hardcoded analytical wave.
uniform float uCurlAmp;      // metres (default_shallows 0.05 / abyssal trench 0.35)
uniform float uCurlWaveLen;  // metres (48 / 64)
uniform float uCurlFreq;    // Hz (0.06 / 0.08)
// ---- W2 (A3/T2): the spillway water UV binding. D0.4 proved the three
// spillway PNGs are baked into the atlas but sampled by NOTHING (water
// rendered fully procedural). This block binds them into the water pass,
// keyed off the live fluid state.
uniform int uWaterTex;              // 1 = all three layers bound + sampled
uniform sampler2DArray uWaterAtlas; // the shared block albedo atlas (16x16/array)
uniform int uWaterLayerSurface;     // spillway_water_surface   - STATIC_POOL
uniform int uWaterLayerSheet;      // spillway_water_horizontal - SPREADING_SHEET / ADVECTIVE_CURRENT
uniform int uWaterLayerFall;       // spillway_water_vertical  - DRAINING_FALL (vertical curtains)
// ---- Phase 7: CSM shadows + dynamic socket lights on water ----
uniform sampler2DArrayShadow uShadowMap;
uniform mat4  uLightVP[3];
uniform float uCascadeSplits[3];
uniform float uCascadeTexel[3];
uniform int   uShadowTaps;
uniform float uCSM;
layout(std140, binding = 1) uniform DynamicLightsUBO {
    vec4 u_lightPosRadius[16];
    vec4 u_lightColorInt[16];
    vec4 u_lightDirCone[16];
    int  u_lightCount;
};

float interleavedGradientNoise(vec2 p) {
    return fract(52.9829189 * fract(dot(p, vec2(0.06711056, 0.00583715))));
}

float sampleCascade(int c, vec3 worldPos, vec3 geomNormal) {
    float normalBias = uCascadeTexel[c] * 1.85;
    vec3 biasedPos = worldPos + geomNormal * normalBias;
    vec4 sc = uLightVP[c] * vec4(biasedPos, 1.0);
    vec3 proj = sc.xyz / sc.w * 0.5 + 0.5;
    if (proj.z >= 1.0 || proj.x < 0.0 || proj.x > 1.0 || proj.y < 0.0 || proj.y > 1.0)
        return 1.0;
    float rot = interleavedGradientNoise(gl_FragCoord.xy) * 6.2831853;
    float filterRadius = (c == 0 ? 1.8 : (c == 1 ? 1.5 : 1.2)) / float(textureSize(uShadowMap, 0).x);
    float sum = 0.0;
    for (int i = 0; i < uShadowTaps; i++) {
        float r = sqrt((float(i) + 0.5) / float(uShadowTaps)) * filterRadius;
        float theta = float(i) * 2.39996323 + rot;
        vec2 off = vec2(cos(theta), sin(theta)) * r;
        sum += texture(uShadowMap, vec4(proj.xy + off, float(c), proj.z - 0.0004));
    }
    return sum / float(uShadowTaps);
}

float sampleCSM(vec3 worldPos, vec3 geomNormal, float viewDist) {
    if (viewDist > uCascadeSplits[2]) return 1.0;
    int c = (viewDist < uCascadeSplits[0]) ? 0 : ((viewDist < uCascadeSplits[1]) ? 1 : 2);
    float vis = sampleCascade(c, worldPos, geomNormal);
    if (c < 2) {
        float split = uCascadeSplits[c];
        float band = split * 0.12;
        if (viewDist > split - band) {
            float t = (viewDist - (split - band)) / band;
            float nextVis = sampleCascade(c + 1, worldPos, geomNormal);
            vis = mix(vis, nextVis, t);
        }
    } else {
        float fadeStart = uCascadeSplits[2] * 0.85;
        vis = mix(vis, 1.0, smoothstep(fadeStart, uCascadeSplits[2], viewDist));
    }
    return vis;
}

out vec4 fragColor;

const float PI = 3.14159265;

float hash12(vec2 p) {
    vec3 p3 = fract(vec3(p.xyx) * 0.1031);
    p3 += dot(p3, p3.yzx + 33.33);
    return fract((p3.x + p3.y) * p3.z);
}

float vnoise(vec2 p) {
    vec2 i = floor(p), f = fract(p);
    f = f * f * (3.0 - 2.0 * f);
    return mix(mix(hash12(i), hash12(i + vec2(1, 0)), f.x),
               mix(hash12(i + vec2(0, 1)), hash12(i + vec2(1, 1)), f.x), f.y);
}
float fbm2(vec2 p) {
    float v = 0.0, a = 0.5;
    for (int i = 0; i < 3; i++) { v += vnoise(p) * a; p *= 2.11; a *= 0.5; }
    return v;
}

// R32 (water-body eligibility): the per-state micro-life weight, ONE source
// with water.vert's r32RippleWeight. FLAT (isolated cells / tiny puddles)
// rides micro detail at 0; RIPPLING (ponds) at 0.4; FLOWING/SWELL at 1.0.
float r32RippleWeight(float s) {
    float w = smoothstep(0.5, 1.0, s) * 0.4;   // FLAT -> RIPPLING (0.40)
    w += smoothstep(1.5, 2.0, s) * 0.6;        // RIPPLING -> FLOWING (1.0)
    return w;
}

vec3 skyColor(vec3 dir) {
    float up = clamp(dir.y * 0.5 + 0.5, 0.0, 1.0);
    vec3 c = mix(uFogColor, uSkyAmbient * 1.15, pow(up, 0.7));
    float s = max(dot(dir, u_sunDir), 0.0);
    c += uSunColor * pow(s, 48.0) * 0.9;
    return c;
}

// screen-space reflection march
vec3 ssr(vec3 pos, vec3 dir, out bool hit) {
    hit = false;
    vec3 p = pos + dir * 0.30;
    // ROUND 10: 10 -> 16 steps, finer near-field stride (0.45+0.35i ->
    // 0.40+0.30i). The old march missed near shores and structures,
    // falling back to procedural sky - the 'reflections not working'
    // look. Near-field hits land in the first 4-5 steps now.
    for (int i = 0; i < 16; i++) {
        vec4 clip = uVP * vec4(p, 1.0);
        if (clip.w <= 0.0) return skyColor(dir);
        vec2 uv = clip.xy / clip.w * 0.5 + 0.5;
        if (uv.x < 0.0 || uv.x > 1.0 || uv.y < 0.0 || uv.y > 1.0) break;
        float d = texture(uDepth, uv).r;
        if (d < 1.0) {
            if (d < clip.z / clip.w * 0.5 + 0.5) {
                hit = true;
                return texture(uScene, uv).rgb;
            }
        }
        p += dir * (0.40 + 0.30 * i);
    }
    return skyColor(dir);
}

void main() {
    vec2 screenUV = gl_FragCoord.xy / uRes;
    float depth = texture(uDepth, screenUV).r;

    // G1.4 FACE-PLANE NOISE BASIS: the analytic wave normal is now computed in
    // the face's OWN plane. Top faces keep the classic vPos.xz basis; VERTICAL
    // faces (waterfall curtains) get (along-face, world-Y) so the texture
    // EXISTS along the fall and visibly scrolls DOWN the curtain - the old
    // xz-only basis was constant along a vertical face (flat untextured sheet:
    // "the vertical texture of water doesn't exist").
    vec3 fdx = dFdx(vPos), fdy = dFdy(vPos);
    vec3 geoN = normalize(cross(fdx, fdy) + vec3(1e-5));
    bool verticalFace = abs(geoN.y) < 0.55;

    // Phase 8: DUAL-SCROLL analytic wave normal - the scroll axis follows
    // the live CA outflow direction (vFlow), the scroll speed follows the
    // flow magnitude: still pools ripple gently, streams race along their
    // channel. Fallback scroll when the flow is ~zero.
    float flowMag = clamp(length(vFlow), 0.0, 1.0);
    vec2 flowDir = (flowMag > 1e-3) ? normalize(vFlow) : vec2(0.85, 0.42);
    float scrollSpeed = 0.42 + flowMag * 1.9;

    // the face-plane texture coordinate + its per-axis scroll
    vec2 wuv;
    vec2 scrollA, scrollB;
    if (!verticalFace) {
        wuv = vPos.xz;
        float tA = u_time * scrollSpeed;
        float tB = u_time * scrollSpeed * 0.55 + 3.1;
        vec2 sA = flowDir;
        vec2 sB = vec2(-flowDir.y, flowDir.x);
        scrollA = tA * sA + tB * sB * 0.31;
        scrollB = tA * sA * 0.37 + tB * sB;
    } else {
        // waterfall: V is world-Y, scrolls DOWN the face; U is the
        // along-face axis with a slow cross drift
        wuv = vec2(abs(geoN.x) > abs(geoN.z) ? vPos.z : vPos.x, vPos.y);
        float fall = u_time * (1.15 + scrollSpeed * 1.35);
        scrollA = vec2(u_time * 0.11 + 2.7, fall);
        scrollB = vec2(-fall * 0.13, fall * 0.31);
    }

    vec3 N;
    if (uCheap == 1 && vEmis <= 0.5) {
        N = normalize(vec3(0.0, 0.22, 0.0));
    } else {
        float e = 0.09;
        // primary scroll along the flow; secondary cross-scroll keeps texture
        if (vEmis > 0.5) { // lava: slow thick churn
            float l0 = fbm2(wuv * 1.1 - u_time * vec2(0.05, 0.02));
            float lx = fbm2((wuv + vec2(e, 0)) * 1.1 - u_time * vec2(0.05, 0.02));
            float lz = fbm2((wuv + vec2(0, e)) * 1.1 - u_time * vec2(0.05, 0.02));
            N = normalize(vec3(l0 - lx, 0.22, l0 - lz));
        } else {
            float h0 = fbm2(wuv * 2.3 - scrollA);
            float hx = fbm2((wuv + vec2(e, 0)) * 2.3 - scrollA - scrollB * 0.31);
            float hz = fbm2((wuv + vec2(0, e)) * 2.3 - scrollA - scrollB * 0.31);
            if (verticalFace) {
                // map the in-plane gradient into WORLD space: A = the
                // horizontal in-plane axis, U = up, F = the face normal
                vec3 A = abs(geoN.x) > abs(geoN.z) ? vec3(0, 0, 1) : vec3(1, 0, 0);
                vec3 U = vec3(0, 1, 0);
                N = normalize(geoN * 0.15 + A * (h0 - hx) * 1.35 + U * (h0 - hz));
                if (dot(N, geoN) < 0.0) N = -N;   // keep it off the surface
            } else {
                N = normalize(vec3(h0 - hx, 0.11, h0 - hz));
            }
            // R32 (state-scaled micro ripple): FLAT cells keep only an
            // ultra-subtle 15% shimmer ("optional tiny normal ripple"),
            // ponds ~46%, rivers/swell full detail - interpolates smoothly
            // across quad corners (the mesher corner-averages the state).
            if (!verticalFace) {
                float ripW = 0.15 + 0.85 * max(r32RippleWeight(vWaterState), vGeoWeight);
                N = normalize(mix(vec3(0.0, 1.0, 0.0), N, ripW));
            }

            // R33C: RAIN CHOP - raindrops dimple every open surface while
            // it rains; flat/pond cells keep it subtle, swell carries the
            // full storm chop. Two cheap sine octaves in the face plane.
            if (uRain > 0.01 && !verticalFace) {
                vec2 rp = vPos.xz;
                float rt = u_time * 6.5;
                float d1 = sin(rp.x * 7.3 + rt) * sin(rp.y * 6.1 - rt * 1.31);
                float d2 = sin((rp.x - rp.y) * 9.7 + rt * 1.87) * 0.5;
                vec3 rainN = vec3((d1 + d2) * 0.045 * uRain, 0.0, (d1 - d2) * 0.045 * uRain);
                N = normalize(N + rainN * (0.4 + 0.6 * vGeoWeight));
            }
        }
        // STAGE-3A (region water identity): fold the authored region curl's
        // analytic slope into the normal so lighting + specular read the
        // SAME swell the vertex displacement renders (water.vert drives its
        // displacement from these three uniforms - identical wavelength,
        // frequency and octave-1 direction 0.894/0.447, so shading and
        // geometry stay coherent). Only the horizontal-plane faces take
        // the swell slope; waterfall curtains keep their curtain normal.
        if (!verticalFace) {
            float curlK = 6.2831853 / uCurlWaveLen;
            float curlPh = dot(vPos.xz, vec2(0.894, 0.447)) * curlK
                         + u_time * 6.2831853 * uCurlFreq;
            float curlSlope = cos(curlPh) * uCurlAmp * curlK * 0.55;
            // R32: the region curl is swell-scale - masked bodies (puddles,
            // ponds, rivers, the shoreline fringe) never take its slope;
            // their micro ripple lives in the fbm block above instead.
            curlSlope *= (vEmis > 0.5) ? 1.0
                       : (0.15 + 0.85 * max(r32RippleWeight(vWaterState), vGeoWeight));
            N = normalize(N + vec3(0.894, 0.0, 0.447) * curlSlope);
        }
        // R27 (the WaveField port): fold the Gerstner field's ANALYTIC slope
        // (computed per-vertex in water.vert from the SAME uploaded wave set
        // the CPU authority evaluates) into the horizontal-face normal, so
        // specular + reflections read the world-seeded ocean swell exactly
        // as the buoyancy feels it. Slope magnitude carries steepness-bounded
        // terms; the blend is clamped so a rare crest alignment can never
        // tip the normal below the surface plane.
        if (!verticalFace && abs(vWfY) < 4.0) {
            vec2 wfSlope = clamp(vWfSlope, vec2(-1.35), vec2(1.35));
            N = normalize(N + vec3(wfSlope.x, 0.0, wfSlope.y) * 1.0);
        }
    }
    vec3 V = normalize(uCamPos - vPos);
    // R28 W2: DOUBLE-SIDED SHADING. The pass rasterizes cull-off (so the
    // top face DOES draw from below), but the normal used to be hardcoded
    // upward: from below, fres->0.99 and the shade collapsed to bright
    // sky at alpha 0.97 - the underside read as a lit window onto the sky,
    // i.e. the "hole in the world". Flip N toward the viewer (mirroring
    // chunk.frag) so the underside shades as a surface, not a window.
    if (dot(N, V) < 0.0) N = -N;
    float NdotV = max(dot(N, V), 1e-3);

    vec4 rt = texture(uRT, gl_FragCoord.xy / uRes);
    float sunVis = mix(1.0, clamp(rt.a, 0.0, 1.0), uShadow);
    if (uCSM > 0.5) {
        float camDist = length(uCamPos - vPos);
        sunVis = sampleCSM(vPos, vec3(0.0, 1.0, 0.0), camDist);
    }

    if (vEmis > 0.5) {
        // ---------------- lava ----------------
        float hot = fbm2(wuv * 1.6 - u_time * vec2(0.06, 0.03));
        vec3 lava = mix(vec3(0.55, 0.08, 0.01), vec3(1.0, 0.55, 0.08), hot);
        lava += vec3(1.0, 0.8, 0.25) * pow(max(fbm2(wuv * 5.0 + u_time * 0.1), 0.0), 6.0) * 3.0;
        float dist = length(uCamPos - vPos);
        float fogF = 1.0 - exp(-dist * dist * uFogDensity);
        fragColor = vec4(mix(lava, uFogColor, clamp(fogF, 0.0, 0.95)), 1.0);
        return;
    }

    // ---------------- water ----------------
    float fres = 0.02 + 0.98 * pow(1.0 - NdotV, 5.0);
    float flow = 1.0 - vLvl;   // 0 = still source, 1 = thinnest flow

    // Phase 8: UNDERWATER REFRACTION - the scene behind the surface is
    // sampled through a normal-perturbed screen offset (clear shallows show
    // the distorted floor; deep columns fade into the absorption tint). A
    // subtle caustic shimmer rides the refracted floor sample.
    float refAmt = 0.020 + 0.045 * clamp(flowMag + flow * 0.5, 0.0, 1.0);
    vec2 refrUV = clamp(screenUV + N.xz * refAmt, vec2(0.002), vec2(0.998));
    vec3 behind = texture(uScene, refrUV).rgb;
    // underwater caustics: animated interference on the refracted floor
    if (uCheap == 0 && texture(uDepth, refrUV).r < 1.0) {
        float caus = pow(max(fbm2(wuv * 3.1 + u_time * vec2(0.4, 0.35)), 0.0), 3.0);
        behind += vec3(0.10, 0.14, 0.12) * caus * (0.5 + 0.5 * sunVis);
    }

    // reflection: SSR first, procedural sky fallback
    vec3 reflDir = reflect(-V, N);
    // R28 W2: the "reflection always points up" hack is ABOVE-WATER only -
    // from below it forced every reflected ray into the sky, painting the
    // underside as sky. A submerged camera reflects into the water body.
    if (uCamUnder == 0 && reflDir.y < 0.02) reflDir.y = 0.02 + abs(reflDir.y) * 0.25;
    vec3 refl;
    bool hit;
    if (uSSR == 1) refl = ssr(vPos + N * 0.1, reflDir, hit); else refl = skyColor(reflDir);
    if (!hit || uSSR == 0) refl = skyColor(reflDir);
    // sharp sun glint
    vec3 H = normalize(reflDir + V);
    float glint = pow(max(dot(N, H), 0.0), 420.0);
    refl += uSunColor * glint * sunVis * 1.1;

    // absorption tint from how deep the water column below is
    vec3 camN = uCamPos;
    // depth of water below: sample scene depth slightly offset under the surface
    vec3 below = vPos - vec3(0, 1.0, 0);
    vec4 clipB = uVP * vec4(below, 1.0);
    vec2 uvB = clipB.xy / max(clipB.w, 1e-3) * 0.5 + 0.5;
    float dBelow = 0.5;
    if (uvB.x >= 0.0 && uvB.x <= 1.0 && uvB.y >= 0.0 && uvB.y <= 1.0) {
        float dScene = texture(uDepth, uvB).r;
        if (dScene < 1.0) {
            vec4 clipS = vec4(uvB * 2.0 - 1.0, dScene * 2.0 - 1.0, 1.0);
            vec4 ws = uInvVP * clipS;
            vec3 worldS = ws.xyz / ws.w;
            dBelow = clamp(max(worldS.y, vPos.y - 0.5) - (vPos.y - 1.0), 0.0, 12.0);
        }
    }
    vec3 shallowC = vec3(0.12, 0.42, 0.48);
    vec3 deepC = vec3(0.015, 0.07, 0.18);
    vec3 body = mix(shallowC, deepC, 1.0 - exp(-dBelow * 0.55)) * (0.35 + vSky * 0.65);
    body += uSunColor * 0.22 * sunVis * max(dot(N, u_sunDir), 0.0);
    // R28 W2 ("water reveals the whole planet"): REAL Beer-Lambert
    // extinction on the transmitted scene, per channel (red dies first).
    // The old fixed (0.62,0.82,0.86) tint left ~44-78% of the raw scene
    // visible through ANY depth - the seabed rendered nearly full-bright
    // through a 12 m column, reading as "everything is glass".
    vec3 r28Ext = exp(-dBelow * vec3(0.34, 0.14, 0.10));
    vec3 r28Behind = behind * r28Ext * vec3(0.80, 0.92, 0.94);
    // Phase 8: refraction composites the (distorted, now absorbed) scene
    // into shallow water; Beer-Lambert absorption takes over as the column
    // deepens
    body = mix(r28Behind, body, clamp(dBelow * 0.42, 0.0, 0.88));

    // W2 (A3/T2): sample the designed spillway layer, keyed off the live
    // fluid state - vLvl (source level 0..1), flow magnitude (vFlow) and
    // the face plane map onto the canon states:
    //   STATIC_POOL        (full source, no outflow)      -> _surface layer
    //   SPREADING_SHEET    (level < 1, gentle flow)        -> _horizontal layer
    //   ADVECTIVE_CURRENT  (strong outflow, azimuth follows
    //                       the flow dir already baked into scrollA/B) -> _horizontal layer
    //   DRAINING_FALL      (vertical curtain face)         -> _vertical layer
    // The UV basis is the SAME face-plane scrolled coordinate the wave
    // noise uses (wuv - scrollA), so the texture scrolls WITH the wave and
    // the flow azimuth; tiling = one 16x16 tile per metre (block law). The
    // Beer-Lambert absorption composite ABOVE and the Fresnel mix BELOW
    // are untouched - the layer TINTS the body, it never replaces the water
    // look. uWaterTex = 0 (a layer missing from the atlas) degrades to the
    // exact previous procedural body.
    if (uWaterTex == 1) {
        int wLayer = verticalFace
            ? uWaterLayerFall
            : (vLvl < 0.999 || flowMag > 0.15 ? uWaterLayerSheet : uWaterLayerSurface);
        vec3 wTex = texture(uWaterAtlas, vec3(fract(wuv - scrollA), float(wLayer))).rgb;
        body *= mix(vec3(1.0), wTex * 1.45, 0.42);
    }

    // Phase 7: dynamic socket-anchored lights ripple colored light on water
    vec3 dyn = vec3(0.0);
    for (int i = 0; i < u_lightCount; i++) {
        vec3 L = u_lightPosRadius[i].xyz - vPos;
        float d = length(L);
        float radius = u_lightPosRadius[i].w;
        if (radius <= 0.0 || d >= radius) continue;
        float q = d / radius;
        float w = 1.0 - q * q;
        float f = w * w;
        vec3 Ln = L / max(d, 1e-4);
        if (u_lightDirCone[i].w > -1.0) {
            float dotC = dot(Ln, u_lightDirCone[i].xyz);
            if (dotC < u_lightDirCone[i].w) continue;
            f *= (dotC - u_lightDirCone[i].w) / max(1e-3, 1.0 - u_lightDirCone[i].w) * 0.6 + 0.4;
        }
        dyn += u_lightColorInt[i].rgb * (u_lightColorInt[i].a * f * max(dot(N, Ln), 0.0));
    }
    body += dyn * vec3(0.05, 0.18, 0.22);

    // foam at shorelines + on flowing water (noise skipped in cheap mode);
    // streaks live in the face plane so waterfalls foam DOWN the curtain
    // R32 (conditional foam law): shore foam only where a SWELL/BREAKING
    // body meets the land (ponds + puddles never paint a white contact
    // ring - the old smoothstep(0.45, 0.05, dBelow) ringed EVERY shallow
    // cell); flow foam only where the fluid actually moves (a still pond's
    // bank band no longer foams like a waterfall); crest whitecaps only on
    // steep Gerstner crests of swell-classified surfaces.
    float r32ShoreGate = (vEmis > 0.5) ? 1.0 : smoothstep(2.5, 3.0, vWaterState);
    float r32FlowGate = (vEmis > 0.5) ? 1.0 : smoothstep(1.5, 2.0, vWaterState);
    float shoreFoam = (uCheap == 1) ? 0.0
            : smoothstep(0.45, 0.05, dBelow) * (0.5 + 0.5 * fbm2(wuv * 9.0 + u_time * 0.9))
              * r32ShoreGate;
    // flowing streams streak with foam; a full source pool stays calm
    float flowFoam = (uCheap == 1) ? 0.0
            : (flow * 0.7 + (verticalFace ? 0.55 * clamp(flowMag * 3.0, 0.0, 1.0) : 0.0))
              * (0.35 + 0.65 * fbm2(wuv * 7.0 - scrollA * 0.6))
              * r32FlowGate;
    // R32: crest whitecaps - only a SWELL/BREAKING surface whose Gerstner
    // slope is genuinely steep (the Miche 1/7 steepness law, read off the
    // field's analytic slope), noise-broken so it reads as spray rather
    // than a solid stripe; deep calm water + tiny pools never foam.
    float crestFoam = 0.0;
    if (uCheap != 1 && !verticalFace && vEmis <= 0.5 && vWaterState >= 2.5) {
        float steep = length(vWfSlope);
        crestFoam = smoothstep(0.35, 0.75, steep)
                  * smoothstep(0.35, 0.70, fbm2(wuv * 3.1 + u_time * 0.35)) * 0.8;
    }
    float foam = clamp(shoreFoam + flowFoam * 0.8 + crestFoam, 0.0, 1.0);
    vec3 col = mix(body, refl, clamp(fres, 0.0, 0.92));
    col += foam * vec3(0.9) * 0.55 * (0.4 + vSky);

    // thinner flows read more transparent, deep pools stay dense
    float alpha = clamp(0.55 + fres * 0.42 + foam * 0.4, 0.0, 0.97);
    alpha -= flow * 0.28;
    // R28 W2: DEPTH-AWARE OPACITY. The old fresnel-only alpha (~0.56 looking
    // straight down, floor 0.22 on thin flows) left the floor visible through
    // ANY depth. Opacity now rises with the measured water column below the
    // fragment; thin flows stay light, deep pools go dense.
    alpha = clamp(max(alpha, 0.55 + dBelow * 0.045), 0.35, 0.97);

    float dist = length(uCamPos - vPos);
    float fogF = 1.0 - exp(-dist * dist * uFogDensity);
    if (uCamUnder == 1) {
        // R28 W2: from below, the surface is a CEILING, not a window:
        // near-opaque dive tint with a bright Snell window only where the
        // view pierces the surface steeply (looking straight up). Without
        // this the underside blended most of the sky through at high fres
        // and read as the "hole in the world".
        float r28Up = clamp(N.y, 0.0, 1.0);
        float r28Window = pow(r28Up, 3.0);
        vec3 r28Ceil = mix(uFogColor * 1.25 + vec3(0.02, 0.06, 0.09),
                           col, 0.25 + 0.60 * r28Window);
        col = mix(col, r28Ceil, 0.85);
        alpha = clamp(max(alpha, 0.88 - 0.35 * r28Window), 0.53, 0.97);
        // STAGE-3A: underwater camera - the authored dive fog identity
        // (#061626 @ the region density mult) is EXACTLY preserved: the
        // CPU's uFogColor/uFogDensity pair carries it, the biome palette
        // stays out of the water column.
        col = mix(col, uFogColor, clamp(fogF, 0.0, 0.95));
    } else {
        // STAGE-3A: above water the surface fog is the PER-STRATUM
        // atmosphere - the same composite chunk.frag's air branch renders
        // (palette x tod-luma, Gloom-ZONE lerp through u_glassAndChamfer.w,
        // Beer-Lambert scaled by the palette's authored density multiplier)
        // so a shelf pool and a spire pool read differently in the same
        // weather.
        float todLuma = dot(uFogColor, vec3(0.299, 0.587, 0.114));
        float todScale = clamp(todLuma * 2.2, 0.12, 1.3);
        vec3 biomeFog = u_biomeFogColorDensity.rgb * todScale;
        float gk = 0.72 * u_glassAndChamfer.w;
        biomeFog = mix(biomeFog, vec3(0.048, 0.062, 0.075), gk);
        float biomeFogF = 1.0 - exp(-dist * dist * uFogDensity * u_biomeFogColorDensity.a);
        col = mix(col, biomeFog, clamp(biomeFogF, 0.0, 0.95));
    }

    // G1.2: NaN/Inf firewall on the water composite (SSR + refraction paths)
    if (any(isnan(col)) || any(isinf(col))) { col = uFogColor; alpha = 0.5; }
    if (isnan(alpha) || isinf(alpha)) alpha = 0.5;
    fragColor = vec4(clamp(col, 0.0, 1.0), clamp(alpha, 0.0, 1.0));
}
