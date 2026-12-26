#version 450 core
in vec3 vPos;
in vec2 vUV;
flat in int vLayer;
in vec3 vNormal;
in float vSky;
in float vBlk;
in float vAO;
in float vEmis;
in float vShock;   // Phase 5: radial ground shockwave ring band 0..1

// GLSL uniform blocks are PER-STAGE: the fragment shader reads u_sunDir from
// the shared GameplayStateUBO itself - it is NOT inherited from chunk.vert.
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

// Phase 7: socket-anchored dynamic light list (floodlight cones, brazier glow,
// machine charge bars) - thermal orange / voltage amber / optic cyan channels.
layout(std140, binding = 1) uniform DynamicLightsUBO {
    vec4 u_lightPosRadius[16];   // xyz = world pos, w = radius
    vec4 u_lightColorInt[16];    // rgb = linear color, a = intensity
    vec4 u_lightDirCone[16];     // xyz = aim dir, w = coneCos (-2 = omni)
    int  u_lightCount;
};

// STAGE-3A: the per-stratum biome atmosphere block (UBO binding 2).
// VERIFIED COLLISION-FREE at authoring time: bindings 0 (GameplayStateUBO)
// and 1 (DynamicLightsUBO) are frozen and untouched; Renderer.runEyeAdaptation
// binds its SSBOs through the SEPARATE GL_SHADER_STORAGE_BUFFER namespace
// (binding points 0/1, std430 buffer blocks in eye_histogram.comp /
// eye_adapt.comp) - no other shader in the tree declares a uniform block at
// binding = 2 and no other code path calls glBindBufferBase(GL_UNIFORM_BUFFER, 2).
// u_biomeFogColorDensity: rgb = the camera's BLENDED stratum fog palette
// (ring palettes smoothstep-blended across ringBlend, the S3 trench sector
// mask blended in, the Under-Shelf tint below Y 55), a = the authored density
// multiplier (S1 1.0 / S2 1.6 / S3 2.2 / S4 0.6 / under-shelf 1.5).
layout(std140, binding = 2) uniform BiomeAtmosphereUBO {
    vec4 u_biomeFogColorDensity;
};

// STAGE-3A material scalars: x = the glass-pass flag (mirrors uGlass),
// y/z = reserved for the post-3A glass/chamfer material channel, w = the
// Gloom-ZONE density (Main.gloomAt, 0..1) - carried on this vec4 so the
// per-stratum fog gets its gloom tint WITHOUT growing UBO binding 0/1.
uniform vec4 u_glassAndChamfer;

uniform sampler2DArray uAlbedo;   // rgb + a (alpha / cutout)
uniform sampler2DArray uMat;      // rg = tangent normal.xy, b = metallic, a = roughness
uniform sampler2D uRT;            // rgb = bounced GI light (denoised), a = sun visibility
uniform vec2 uSceneRes;           // resolution of the scene pass (for RT screen lookup)
uniform vec3 uSunColor;
uniform vec3 uSkyAmbient;
uniform vec3 uGroundBounce;       // Phase 7: lower-hemisphere bounce fill
uniform vec3 uFogColor;
uniform vec3 uCamPos;
uniform float uFogDensity;
uniform int uDebug;      // 0 full, 1 albedo, 2 normal, 3 sky, 4 blk, 5 ao, 6 uv, 7 layer
uniform float uGI;
uniform float uShadow;   // legacy voxel-RT shadow lookup (used when CSM is off)
uniform int uUnder;      // 0 none, 1 water, 2 lava
uniform float uUnderDepth;
uniform int uCheap;      // 1 = software renderer: skip per-pixel noise
uniform int uGhost;      // 1 = reconstruction ghost overlay pass
uniform int uStressVis = 1;   // G1.2: 0 = structural veins/darkening OFF (the hazard is opt-in)
// R25 (R24 W-E, handoff §5 Axis 2): the held weapon's micro-refinement
// temper glow, 0.00/0.33/0.66/1.00 by rank. Set ONLY around the first-person
// hand/viewmodel draw (handVpActive); every other chunk/kit/entity draw
// carries 0.0, so terrain and mobs are visually untouched.
uniform float u_refinementGlow = 0.0;
uniform sampler2D uSceneTex;   // Phase 8: opaque scene color (glass refraction)
uniform float uGlass;         // Phase 8: 1 during the translucent (glass) pass
uniform float uPom;          // Phase 8: parallax occlusion mapping strength
uniform sampler2DArray uHeight; // Phase 8: relief/height atlas (POM source)

// ---- Phase 7: 3-cascade directional shadow map (CSM) ----
uniform sampler2DArrayShadow uShadowMap;
uniform mat4  uLightVP[3];
uniform float uCascadeSplits[3];
uniform float uCascadeTexel[3];
uniform int   uShadowTaps;    // 16 hardware, 8 software
uniform float uCSM;           // 1 = CSM path on (default), 0 = legacy/none

// ---- Phase 7: GTAO (screen-space ambient occlusion) ----
uniform sampler2D uGTAO;
uniform sampler2D uWetTex;   // R33C: the 128x128 region wet/puddle column store (RG8)
uniform vec2  uWetRegion;   // region origin (world XZ)
uniform float uWetOn;       // 1 = the rain-wetness pipeline is on
uniform float uRain;        // R33C: live rain 0..1 (ripple amplitude)

out vec4 fragColor;

const float PI = 3.14159265;

// ---------------- procedural noise for micro-geometry ----------------
float hash13(vec3 p) {
    p = fract(p * 0.1031);
    p += dot(p, p.zyx + 31.32);
    return fract((p.x + p.y) * p.z);
}
float vnoise(vec3 p) {
    vec3 i = floor(p), f = fract(p);
    f = f * f * (3.0 - 2.0 * f);
    float n000 = hash13(i), n100 = hash13(i + vec3(1, 0, 0));
    float n010 = hash13(i + vec3(0, 1, 0)), n110 = hash13(i + vec3(1, 1, 0));
    float n001 = hash13(i + vec3(0, 0, 1)), n101 = hash13(i + vec3(1, 0, 1));
    float n011 = hash13(i + vec3(0, 1, 1)), n111 = hash13(i + vec3(1, 1, 1));
    return mix(mix(mix(n000, n100, f.x), mix(n010, n110, f.x), f.y),
               mix(mix(n001, n101, f.x), mix(n011, n111, f.x), f.y), f.z);
}
float fbm3(vec3 p) {
    float v = 0.0, a = 0.5;
    for (int i = 0; i < 3; i++) { v += vnoise(p) * a; p *= 2.03; a *= 0.5; }
    return v;
}

// ---------------- CSM sampling: Vogel-disk PCF ----------------
float interleavedGradientNoise(vec2 p) {
    return fract(52.9829189 * fract(dot(p, vec2(0.06711056, 0.00583715))));
}

float sampleCascade(int c, vec3 worldPos, vec3 geomNormal) {
    // normal-offset bias eliminates acne on fractional terrain steps
    float normalBias = uCascadeTexel[c] * 1.85;
    vec3 biasedPos = worldPos + geomNormal * normalBias;

    vec4 sc = uLightVP[c] * vec4(biasedPos, 1.0);
    vec3 proj = sc.xyz / sc.w * 0.5 + 0.5;
    if (proj.z >= 1.0 || proj.x < 0.0 || proj.x > 1.0 || proj.y < 0.0 || proj.y > 1.0)
        return 1.0;

    float rot = interleavedGradientNoise(gl_FragCoord.xy) * 6.2831853;
    float filterRadius = (c == 0 ? 1.8 : (c == 1 ? 1.5 : 1.2)) / float(textureSize(uShadowMap, 0).x);
    float sum = 0.0;
    int taps = uShadowTaps;
    for (int i = 0; i < taps; i++) {
        float r = sqrt((float(i) + 0.5) / float(taps)) * filterRadius;
        float theta = float(i) * 2.39996323 + rot;
        vec2 off = vec2(cos(theta), sin(theta)) * r;
        sum += texture(uShadowMap, vec4(proj.xy + off, float(c), proj.z - 0.0004));
    }
    return sum / float(taps);
}

/** Sun visibility: CSM cascades with a 12% transition band + far fade-out.
 *  Falls back to the legacy voxel-RT shadow estimate when CSM is off and GI
 *  is tracing, else full sun. */
float sampleCSM(vec3 worldPos, vec3 geomNormal, float viewDist) {
    if (viewDist > uCascadeSplits[2]) return 1.0;
    int c = (viewDist < uCascadeSplits[0]) ? 0 : ((viewDist < uCascadeSplits[1]) ? 1 : 2);
    float vis = sampleCascade(c, worldPos, geomNormal);
    if (c < 2) {
        // smooth cascade transition band (kills visible seams)
        float split = uCascadeSplits[c];
        float band = split * 0.12;
        if (viewDist > split - band) {
            float t = (viewDist - (split - band)) / band;
            float nextVis = sampleCascade(c + 1, worldPos, geomNormal);
            vis = mix(vis, nextVis, t);
        }
    } else {
        // gentle fade at the far cascade edge
        float fadeStart = uCascadeSplits[2] * 0.85;
        vis = mix(vis, 1.0, smoothstep(fadeStart, uCascadeSplits[2], viewDist));
    }
    return vis;
}

// ---------------- dynamic socket-anchored lights ----------------
vec3 dynamicLightContribution(vec3 pos, vec3 Ng, vec3 albedo, float metallic) {
    vec3 acc = vec3(0.0);
    for (int i = 0; i < u_lightCount; i++) {
        vec3 L = u_lightPosRadius[i].xyz - pos;
        float dist = length(L);
        float radius = u_lightPosRadius[i].w;
        if (radius <= 0.0 || dist >= radius) continue;
        float q = dist / radius;
        float w = 1.0 - q * q;
        float f = w * w;                     // (1-(d/r)^2)^2 window
        if (f <= 0.0) continue;
        vec3 Ln = L / max(dist, 1e-4);
        if (u_lightDirCone[i].w > -1.0) {    // spot cone (floodlight)
            float dotC = dot(Ln, u_lightDirCone[i].xyz);
            if (dotC < u_lightDirCone[i].w) continue;
            f *= (dotC - u_lightDirCone[i].w) / max(1e-3, 1.0 - u_lightDirCone[i].w) * 0.6 + 0.4;
        }
        float ndl = max(dot(Ng, Ln), 0.0);
        acc += u_lightColorInt[i].rgb * (u_lightColorInt[i].a * f * ndl);
    }
    // bounded: colored diffuse with PI normalization (no specular: cheap + stable)
    return acc * albedo * (1.0 - metallic) * (1.0 / PI);
}

// ---------------- block texture sampling ----------------
vec4 blockSample(sampler2DArray tex) {
    return texture(tex, vec3(vUV, vLayer));
}

vec4 blockSampleAt(sampler2DArray tex, vec2 uv) {
    return texture(tex, vec3(uv, vLayer));
}

// ---------------- PBR ----------------
float D_GGX(float NdotH, float a2) {
    float d = NdotH * NdotH * (a2 - 1.0) + 1.0;
    return a2 / max(PI * d * d, 1e-4);
}
float G_Smith(float NdotV, float NdotL, float r) {
    float k = r * 0.5;
    float gv = NdotV / (NdotV * (1.0 - k) + k);
    float gl = NdotL / (NdotL * (1.0 - k) + k);
    return gv * gl;
}
vec3 F_Schlick(float u, vec3 F0) {
    return F0 + (1.0 - F0) * pow(clamp(1.0 - u, 0.0, 1.0), 5.0);
}

void main() {
    vec3 N = normalize(vNormal);
    vec3 V = normalize(uCamPos - vPos);
    if (dot(N, V) < 0.0 && !gl_FrontFacing) N = -N;

    float roughness, metallic;
    vec4 base;

    vec3 T, B;
    if (abs(N.y) > 0.7)      { T = vec3(1, 0, 0); B = vec3(0, 0, 1); }
    else if (abs(N.x) > 0.7) { T = vec3(0, 0, 1); B = vec3(0, 1, 0); }
    else                      { T = vec3(1, 0, 0); B = vec3(0, 1, 0); }
    // Phase 8: PARALLAX OCCLUSION MAPPING - the height atlas drives a
    // single-occlusion relief march along the tangent-space view ray,
    // fading out between 5..15 blocks so distance stays ZERO-grain clean
    // (the Phase 7 anti-shimmer contract). Skipped for glass + ghosts.
    // Wave 2: works cleanly on fractional tops and partial side faces -
    // their UVs stay within the unit tile.
    vec2 pomUV = vUV;
    if (uPom > 0.5 && uGlass < 0.5 && uGhost == 0) {
        float pomDist = length(uCamPos - vPos);
        float pomFade = 1.0 - smoothstep(5.0, 15.0, pomDist);
        if (pomFade > 0.02) {
            vec3 vt = vec3(dot(V, T), dot(V, B), dot(V, N));
            vec2 dir = vt.xy / max(abs(vt.z), 0.4);
            float h0 = texture(uHeight, vec3(vUV, vLayer)).r;
            pomUV = vUV - dir * (h0 * 2.0 - 1.0) * 0.022 * pomFade;
        }
    }
    base = blockSampleAt(uAlbedo, pomUV);
    vec4 m = blockSampleAt(uMat, pomUV);
    vec3 tsn = vec3(m.rg * 2.0 - 1.0, 0.0);
    tsn = normalize(T * tsn.x + B * tsn.y + N * tsn.z);
    roughness = m.a;
    metallic = m.b;

    // alpha cutout
    if (base.a < 0.4) discard;
    vec3 albedo = base.rgb;

    // ---- R33C: RAIN WETNESS (uWetTex region column store) ----
    // Straight-down rain law: only UP-facing, non-glass fragments wet.
    // R = column wetness 0..1 (darken + gloss), G = puddle depth (the
    // runoff-minimum mask the CPU wetness sim gates by wet^2).
    float wetness = 0.0;
    float puddleDepth = 0.0;
    if (uWetOn > 0.5 && vNormal.y > 0.55 && uGlass < 0.5) {
        ivec2 wc = ivec2(floor(vPos.xz) - uWetRegion);
        wc = clamp(wc, ivec2(0), ivec2(127));
        vec2 wp = texelFetch(uWetTex, wc, 0).rg;
        wetness = wp.r;
        puddleDepth = wp.g;
    }
    if (wetness > 0.004) {
        // R37 WET MODEL (docs/R37_WETNESS_RESEARCH.md): water filling a
        // rough surface's pores eliminates their diffuse scattering - the
        // darkening SATURATES sublinearly (capillary fill is mostly done by
        // ~60% wetness; a linear ramp to 32% kept darkening long past the
        // point a real surface stops changing). The sheen mixes toward a
        // per-material FLOOR (a thin film over a rough base keeps ~25% of
        // its roughness): the old flat 0.055 turned every up-facing surface
        // into a mirror and the world read as glass.
        float wk = 1.0 - pow(1.0 - clamp(wetness, 0.0, 1.0), 2.2);
        albedo *= 1.0 - 0.32 * wk;                                  // pore-filling darkening
        roughness = mix(roughness, max(0.09, roughness * 0.25), wk); // film gloss floor
    }

    float camDist = length(uCamPos - vPos);

    // ---- Phase 7: distance-faded micro-normal detail ----
    // The 3D-texture feel stays for close-range inspection; it now fades out
    // between 4 and 18 blocks so distant surfaces never sparkle (the old
    // full-strength micro noise read as per-pixel grain at range).
    float microFade = 1.0 - smoothstep(4.0, 18.0, camDist);
    if (uCheap == 0 && microFade > 0.001) {
        N = normalize(N * 0.84 + tsn * 0.10);
        vec3 p = vPos * 11.0 + 7.31;
        vec3 g = vec3(
            fbm3(p + vec3(0.03, 0.0, 0.0)) - fbm3(p - vec3(0.03, 0.0, 0.0)),
            fbm3(p + vec3(0.0, 0.03, 0.0)) - fbm3(p - vec3(0.0, 0.03, 0.0)),
            fbm3(p + vec3(0.0, 0.0, 0.03)) - fbm3(p - vec3(0.0, 0.0, 0.03))
        );
        N = normalize(N - g * (0.14 * microFade));
    } else {
        N = normalize(N * 0.88 + tsn * 0.12);
    }

    // geometric face normal (flat, stable) vs material normal (detailed).
    // KEY LIGHTING FIX (kept from Phase 3): the sun DIFFUSE uses the stable
    // face normal - noise-perturbed normals in NdotL speckled every sunlit
    // surface. The perturbed normal drives specular + micro-shading only.
    vec3 Ng = normalize(vNormal);
    if (dot(Ng, V) < 0.0 && !gl_FrontFacing) Ng = -Ng;
    vec3 Ns = N;   // carries the material-normal perturbation

    // ---- Phase 7: Toksvig-style roughness AA (screen-space normal variance
    // raises the roughness floor near edges: kills specular fireflies) ----
    vec3 dNdx = dFdx(Ns);
    vec3 dNdy = dFdy(Ns);
    float normalVariance = clamp(dot(dNdx, dNdx) + dot(dNdy, dNdy), 0.0, 1.0);
    float rough = clamp(sqrt(roughness * roughness + normalVariance * 0.35), 0.09, 1.0);
    float a = rough * rough;
    float a2 = a * a;

    // ---- sun visibility: CSM (default) / legacy voxel-RT / none ----
    vec2 rtUV = gl_FragCoord.xy / uSceneRes;
    vec4 rt = texture(uRT, rtUV);
    float sunVis = 1.0;
    if (uCSM > 0.5) {
        sunVis = sampleCSM(vPos, Ng, camDist);
    } else if (uGI > 0.5 && uShadow > 0.5) {
        sunVis = clamp(rt.a, 0.0, 1.0);      // legacy voxel tracer path
    }
    vec3 giLight = rt.rgb;

    // ---- direct lighting: PI-normalized Cook-Torrance ----
    float NdotL = max(dot(Ng, u_sunDir), 0.0);
    float NdotV = max(dot(Ng, V), 1e-3);
    vec3 H = normalize(u_sunDir + V);
    float NdotH = max(dot(Ns, H), 0.0);

    vec3 F0 = mix(vec3(0.04), albedo, metallic);
    vec3 F = F_Schlick(max(dot(H, V), 0.0), F0);
    float D = D_GGX(NdotH, a2);
    float G = G_Smith(NdotV, max(dot(Ns, V), 1e-3), rough + 0.001)
            * G_Smith(max(NdotL, 1e-3), max(dot(Ns, u_sunDir), 1e-3), rough + 0.001);
    vec3 specBRDF = (D * G * F) / max(4.0 * NdotV * NdotL, 1e-4);
    // firefly clamp on the specular lobe: glints may be BRIGHT (HDR) but never
    // unbounded (the old unclamped 4x stack blew hundreds of nits into bloom)
    vec3 specC = min(specBRDF, vec3(8.0)) * step(0.001, NdotL);
    // subtle terminator softening (faceted voxel terrain folds into light)
    float wrap = clamp((NdotL + 0.08) / 1.08, 0.0, 1.0);
    wrap = wrap * wrap * (3.0 - 2.0 * wrap);

    vec3 diffuse = albedo * (1.0 - metallic);
    vec3 direct = uSunColor * sunVis * NdotL * (diffuse / PI)
                + uSunColor * sunVis * specC * wrap;

    // ---- Phase 3A: decode the packed ao/stress/power slot (Mesher.encodeAO) ----
    float band = 0.0;         // 0..1 decoded band value (stress OR power)
    float vAOdecoded = vAO;
    if (vAO >= 8.0) {
        band = (vAO - 8.0) / 15.0;
        vAOdecoded = 1.0;
    }
    float stress = band;   // semantic alias: which system wrote the band depends
    float power   = band;   // on the cell (structure vs machine); visor mode picks

    // ---- Phase 7: GTAO + vertex AO combined ----
    float aoTex = texture(uGTAO, gl_FragCoord.xy / uSceneRes).r;
    float totalAO = clamp(vAOdecoded * aoTex, 0.08, 1.0);

    // ---- indirect: hemispheric sky/ground irradiance + sun bounce + GI ----
    float hemi = Ng.y * 0.5 + 0.5;
    vec3 skyIrradiance = mix(uGroundBounce, uSkyAmbient, hemi);
    vec3 sunBounceFill = uSunColor * 0.065 * (0.35 + 0.65 * clamp(-dot(Ng, u_sunDir), 0.0, 1.0)) * vSky;
    vec3 indirectDiffuse = (skyIrradiance * vSky + sunBounceFill) * (diffuse / PI) * totalAO;
    // GI is a BOUNDED ADDITIVE contribution (rt.comp GI when enabled).
    // Phase 8 RTGI whiteout fix: the GI estimate is INCOMING irradiance - it
    // must pass through the receiving surface's diffuse BRDF (albedo/PI) like
    // every other indirect term. Applying it raw washed dark/colored surfaces
    // to pale white (the Phase 8 playtest "pale blowout" report).
    indirectDiffuse += min(giLight, skyIrradiance * 0.9 + 0.10) * (diffuse / PI) * totalAO * uGI * 0.55;
    // hemispheric fill floor: unconditional (caves read moody, not void) -
    // raised in Phase 7 calibration so moonlit nights keep silhouette detail
    indirectDiffuse += uSkyAmbient * (0.5 + 0.5 * Ng.y) * 0.075 * diffuse;

    // ---- environment specular (metals / wet stone pick up the sky dome) ----
    vec3 R = reflect(-V, Ns);
    vec3 envSpecColor = mix(uGroundBounce, uSkyAmbient * 1.35, clamp(R.y * 0.5 + 0.5, 0.0, 1.0));
    vec3 F_ibl = F0 + (max(vec3(1.0 - rough), F0) - F0) * pow(1.0 - NdotV, 5.0);
    vec3 indirectSpec = envSpecColor * vSky * F_ibl * mix(0.25, 1.0, totalAO);

    // ---- warm physically-scaled block light (torches, furnaces, lava) ----
    // G7 LIGHTING OVERHAUL v3 (user report, round 2: "nothing better than a
    // torch to light things / lights don't emit enough"): v2's pow(bl,1.5)*4.4
    // still crushed the outer half of the pool - light 8 read at 22% of light
    // 15. v3 softens the gamma to 1.2 (near-linear falloff), lifts the scalar
    // to 6.0 and brightens the warm tint so a torch reads as a real light
    // source at 5-6 blocks, not a dim ember.
    float bl = pow(vBlk, 1.2) * 6.0;
    vec3 blockContrib = vec3(1.0, 0.70, 0.40) * bl * (diffuse / PI) * mix(0.72, 1.0, totalAO);

    // ---- Phase 7: dynamic socket-anchored lights (floodlights, braziers) ----
    vec3 dynLight = dynamicLightContribution(vPos, Ng, albedo, metallic);

    vec3 ambient = indirectDiffuse + indirectSpec + blockContrib + dynLight;

    vec3 color = direct + ambient + diffuse * vEmis * 3.0;
    // calibrated ambient floor: deep-indigo minimum so shadows stay moody but
    // NEVER pure #000000 (paired with the gloom rule in post.frag)
    color = max(color, vec3(0.014, 0.016, 0.026));

    // Phase 3A: graceful strain warnings - hairline stress cracks on cells in
    // the strained band (0.75 <= ratio < 1.0). Subtle dark veins, not black.
    if (stress > 0.739 && uGhost == 0 && uStressVis == 1) {   // G1.2: opt-in hazard veins
        float vein = step(0.80, vnoise(vPos * 19.0)) * (0.35 + 0.65 * vnoise(vPos * 47.0));
        float s = clamp((stress - 0.74) * 3.0, 0.0, 1.0);
        color *= 1.0 - vein * s * 0.35;
        color += vec3(0.18, 0.045, 0.02) * vein * s * 0.8;
    }

    // Phase 5: the shockwave ring front reads thermal (the cost color) as it
    // races across the monolith floor - Valkor's slam made visible
    if (vShock > 0.01) {
        color += vec3(0.55, 0.16, 0.02) * vShock * 0.9;
    }

    // ---- R33C: PUDDLE MIRROR (R37 Fresnel law) ----
    // Runoff minima mirror sky-and-sun with animated rain-ripple normals.
    // R37: the mirror weight is the REAL water Fresnel term (Schlick,
    // F0 = 0.06, exponent 5 - water's n = 1.33; see
    // docs/R37_WETNESS_RESEARCH.md): a puddle viewed from above is nearly
    // TRANSPARENT - you see the wet ground through the film - and only
    // grazing angles mirror the sky. The old fake (0.55 + 0.4 * (1-NdotV)^2)
    // gave 55% SKY at straight-down viewing, so every wet flat surface in
    // the world replaced its own color with the sky - reported as
    // "everything transparent, see through the entire world like spectator
    // mode". The sharp sun glint (pow 220) stays: it is what makes a
    // puddle READ as water at walking angles.
    if (puddleDepth > 0.004 && uWetOn > 0.5) {
        vec2 ruv = vPos.xz * 1.7;
        float rt = u_time;
        float r1 = sin(ruv.x * 5.1 + rt * 9.0) + sin(ruv.y * 4.3 - rt * 7.3);
        float r2 = sin((ruv.x + ruv.y) * 6.7 + rt * 11.0) * 0.5;
        float ramp = 0.010 * (0.35 + uRain);
        vec3 ripN = normalize(vec3((r1 + r2) * ramp, 1.0, (r1 - r2) * ramp));
        vec3 R = reflect(-V, ripN);
        float upR = clamp(R.y * 0.5 + 0.5, 0.0, 1.0);
        vec3 env = mix(uFogColor, uSkyAmbient * 1.15, pow(upR, 0.7));
        env += uSunColor * pow(max(dot(R, u_sunDir), 0.0), 220.0) * 1.6;
        float fres = 0.06 + 0.94 * pow(1.0 - max(dot(ripN, V), 0.0), 5.0);
        float mir = clamp(puddleDepth, 0.0, 1.0) * fres;
        color = mix(color, env, clamp(mir, 0.0, 0.85));
    }

    // distance fog with sun-direction scattering
    float dist = length(uCamPos - vPos);
    float fogF = 1.0 - exp(-dist * dist * uFogDensity);
    if (uUnder == 1) {
        // W1 (Stratum 3 water visibility): underwater fog is DISTANCE-based
        // (Beer-Lambert through the uFogDensity the CPU sets for the dive,
        // lamp-lifted by Renderer), NOT the old constant uUnderDepth*0.35
        // wall that flattened the whole drowned stratum at 92% mix one
        // block from the eye. uFogColor already carries the CPU's underwater
        // fog color (computeSky), so lamp counterplay brightens the whole
        // channel; vSky keeps deep/cave water naturally darker.
        vec3 uwFog = uFogColor * (0.25 + vSky * 0.75);
        color = mix(color, uwFog, clamp(fogF, 0.0, 0.95));
    } else if (uUnder == 2) {
        color = mix(color, vec3(0.42, 0.1, 0.02), clamp(uUnderDepth * 0.5, 0.0, 0.95));
    } else {
        // STAGE-3A: the AIR branch renders the PER-STRATUM atmosphere off UBO
        // binding 2. Composite = (blended stratum palette) x (uFogColor's
        // tod-luma, clamped to the authored window) - the exact mirror of the
        // CPU's biomeSkyFog the sky pass renders - then the Gloom-ZONE tint
        // lerp (the same 0.72 x gloom shift toward the gloom tint computeSky
        // bakes into the ambient path, now carried by u_glassAndChamfer.w so
        // UBO bindings 0/1 stay untouched). The Beer-Lambert density scales
        // by the palette's authored multiplier (.a); for the NEUTRAL
        // post-1.0 strata the CPU uploads fogColor with both transforms
        // undone, so this composite reproduces the stock fog bit-exactly.
        float todLuma = dot(uFogColor, vec3(0.299, 0.587, 0.114));
        float todScale = clamp(todLuma * 2.2, 0.12, 1.3);
        vec3 biomeFog = u_biomeFogColorDensity.rgb * todScale;
        float gk = 0.72 * u_glassAndChamfer.w;
        biomeFog = mix(biomeFog, vec3(0.048, 0.062, 0.075), gk);
        float biomeFogF = 1.0 - exp(-dist * dist * uFogDensity * u_biomeFogColorDensity.a);
        color = mix(color, biomeFog, clamp(biomeFogF, 0.0, 0.95));
    }

    if (uDebug == 1) color = albedo;
    else if (uDebug == 2) color = N * 0.5 + 0.5;
    else if (uDebug == 3) color = vec3(vSky);
    else if (uDebug == 4) color = vec3(1.0, 0.62, 0.30) * bl;
    else if (uDebug == 5) color = vec3(totalAO);
    else if (uDebug == 6) color = vec3(vUV, 0.0);
    else if (uDebug == 7) color = vec3(float(vLayer) / 64.0);

    // Phase 3A/4: visor lens heatmaps. Mode 2 (STRUCTURAL): emerald -> amber ->
    // crimson from the stress band. Mode 1 (CURRENT): cool navy -> amber -> warm
    // white from the electrical load band + ~35% world dim so telemetry reads.
    if (u_visorLensMode == 2 && uGhost == 0) {
        float sb = clamp(stress / 0.9, 0.0, 1.0);
        vec3 safeC = vec3(0.10, 0.95, 0.48);
        vec3 amberC = vec3(0.98, 0.62, 0.10);
        vec3 critC = vec3(0.96, 0.12, 0.10);
        vec3 heat = sb < 0.55
                ? mix(safeC, amberC, sb / 0.55)
                : mix(amberC, critC, (sb - 0.55) / 0.45);
        color = mix(color, heat * (0.45 + 0.75 * sb), 0.55 + 0.35 * sb);
    } else if (u_visorLensMode == 1 && uGhost == 0) {
        // electrical lens: unpowered world dims ~35%; live grid telemetry ramps
        // #1E3A6E (idle) -> #D4A33D (loaded) -> #FFF2D6 (saturated/overload)
        float pb = clamp(power, 0.0, 1.0);
        vec3 idleC = vec3(0.118, 0.227, 0.431);
        vec3 loadC = vec3(0.831, 0.639, 0.239);
        vec3 hotC  = vec3(1.000, 0.949, 0.839);
        vec3 heat = pb < 0.6
                ? mix(idleC, loadC, pb / 0.6)
                : mix(loadC, hotC, (pb - 0.6) / 0.4);
        color = mix(color * 0.65, heat * (0.55 + 0.65 * pb), 0.40 + 0.45 * pb);
    }

    // Phase 3A: reconstruction ghost overlay - translucent cyan blueprint shell
    if (uGhost == 1) {
        fragColor = vec4(mix(color * 0.25, vec3(0.30, 0.85, 0.95), 0.72), 0.42);
        return;
    }
    // G5.3: the build-ghost validity tints (2 = crimson OBSTRUCTED, 3 = amber FORM-LOCKED)
    if (uGhost == 2) {
        fragColor = vec4(mix(color * 0.25, vec3(0.86, 0.16, 0.22), 0.80), 0.46);
        return;
    }
    if (uGhost == 3) {
        fragColor = vec4(mix(color * 0.25, vec3(0.92, 0.66, 0.19), 0.80), 0.46);
        return;
    }

    // Phase 8: REALISTIC GLASS - physically-based translucent pass. The
    // refracted opaque scene (sampled through a subtle normal-perturbed screen
    // offset) composites behind the tinted glass; angle-dependent Fresnel and
    // the existing specular lobe layer on top. The albedo alpha nibble carries
    // the pane tint (glass 130/255, optic_glass 92/255).
    if (uGlass > 0.5) {
        vec2 glassUV = gl_FragCoord.xy / uSceneRes;
        vec2 refrOff = Ns.xz * 0.045;
        vec3 behind = texture(uSceneTex, clamp(glassUV + refrOff, vec2(0.002), vec2(0.998))).rgb;
        float gfres = 0.05 + 0.95 * pow(1.0 - max(dot(Ng, V), 0.0), 5.0);
        float pane = clamp(base.a, 0.10, 0.62);
        vec3 tint = mix(albedo, vec3(1.0), 0.35);
        vec3 glassCol = behind * mix(vec3(1.0), tint, 0.35);
        glassCol += envSpecColor * gfres * 1.5;                 // angle-dependent Fresnel glints
        glassCol += uSunColor * 0.18 * sunVis * max(dot(Ns, u_sunDir), 0.0);  // pane sun glint
        fragColor = vec4(mix(glassCol, color, pane * 0.35), clamp(pane + gfres * 0.30, 0.10, 0.92));
        return;
    }

    // R25: the refinement temper sheen on the held-weapon viewmodel only -
    // a soft emissive lift on the albedo edges, scaled by the temper rank.
    if (u_refinementGlow > 0.001) {
        float temperEdge = pow(1.0 - max(dot(N, V), 0.0), 2.2);
        color += albedo * temperEdge * u_refinementGlow * 0.55;
    }

    fragColor = vec4(color, 1.0);
}
