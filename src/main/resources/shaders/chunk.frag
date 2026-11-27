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

uniform sampler2DArray uAlbedo;   // rgb + a (alpha / cutout)
uniform sampler2DArray uMat;      // rg = tangent normal.xy, b = metallic, a = roughness
uniform sampler2D uRT;            // rgb = bounced GI light (denoised), a = sun visibility
uniform vec2 uSceneRes;           // resolution of the scene pass (for RT screen lookup)
uniform vec3 uSunColor;
uniform vec3 uSkyAmbient;
uniform vec3 uFogColor;
uniform vec3 uCamPos;
uniform float uFogDensity;
uniform int uSmoothMode;
uniform int uDebug;      // 0 full, 1 albedo, 2 normal, 3 sky, 4 blk, 5 ao, 6 uv, 7 layer
uniform float uGI;
uniform float uShadow;   // 0/1 RT shadow lookup
uniform int uUnder;      // 0 none, 1 water, 2 lava
uniform float uUnderDepth;
uniform int uCheap;      // 1 = software renderer: skip per-pixel noise
uniform int uGhost;      // 1 = reconstruction ghost overlay pass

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

// ---------------- world-space triplanar sampling ----------------
vec4 triplanar(vec3 pos, vec3 n, sampler2DArray tex, out vec3 twNormal) {
    vec3 w = pow(abs(n), vec3(4.0));
    w /= (w.x + w.y + w.z) + 1e-5;
    // per-axis tangent frames (world space)
    vec3 tNx, tNy, tNz, tn;
    vec2 uvx = pos.zy;  vec2 uvy = pos.xz;  vec2 uvz = pos.xy;
    vec4 cx = texture(tex, vec3(uvx, vLayer));
    vec4 cy = texture(tex, vec3(uvy, vLayer));
    vec4 cz = texture(tex, vec3(uvz, vLayer));
    vec4 col = cx * w.x + cy * w.y + cz * w.z;

    // tangent-space normals from the RG channel, rotated per axis
    vec3 nx = vec3(cx.rg * 2.0 - 1.0, 0.0);
    vec3 ny = vec3(cy.rg * 2.0 - 1.0, 0.0);
    vec3 nz = vec3(cz.rg * 2.0 - 1.0, 0.0);
    // x-axis projection: uv=zy -> T=z, B=y
    tNx = normalize(vec3(0.0, nx.y, nx.x));
    // y-axis projection: uv=xz -> T=x, B=z
    tNy = normalize(vec3(ny.x, 0.0, ny.y));
    // z-axis projection: uv=xy -> T=x, B=y
    tNz = normalize(vec3(nz.x, nz.y, 0.0));
    twNormal = normalize(tNx * w.x + tNy * w.y + tNz * w.z);
    return col;
}

vec3 matTriplanar(vec3 pos, vec3 n, sampler2DArray tex, out float roughness, out float metallic) {
    vec3 w = pow(abs(n), vec3(4.0));
    w /= (w.x + w.y + w.z) + 1e-5;
    vec4 cx = texture(tex, vec3(pos.zy, vLayer));
    vec4 cy = texture(tex, vec3(pos.xz, vLayer));
    vec4 cz = texture(tex, vec3(pos.xy, vLayer));
    vec4 m = cx * w.x + cy * w.y + cz * w.z;
    roughness = m.a;
    metallic = m.b;
    return m.rgb;
}

vec4 blockSample(sampler2DArray tex) {
    return texture(tex, vec3(vUV, vLayer));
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
    if (dot(N, V) < 0.0 && uSmoothMode == 0 && !gl_FrontFacing) N = -N;

    vec3 albedo;
    vec3 tsn;  // texture-space (world) normal from tile
    float roughness, metallic;
    vec4 base;

    if (uSmoothMode == 1) {
        vec3 tpn;
        base = triplanar(vPos, N, uAlbedo, tpn);
        matTriplanar(vPos, N, uMat, roughness, metallic);
        tsn = tpn;
    } else {
        base = blockSample(uAlbedo);
        vec4 m = blockSample(uMat);
        tsn = vec3(m.rg * 2.0 - 1.0, 0.0);
        vec3 T, B;
        if (abs(N.y) > 0.7)      { T = vec3(1, 0, 0); B = vec3(0, 0, sign(N.y) * -1.0 + 0.0); B = vec3(0, 0, 1); }
        else if (abs(N.x) > 0.7) { T = vec3(0, 0, 1); B = vec3(0, 1, 0); }
        else                     { T = vec3(1, 0, 0); B = vec3(0, 1, 0); }
        tsn = normalize(T * tsn.x + B * tsn.y + N * tsn.z);
        roughness = m.a;
        metallic = m.b;
    }
    // correct triplanar tangent normals into world space
    if (uSmoothMode == 1) {
        tsn = normalize(mix(tsn, N, 0.35));
    }

    // procedural micro-normal detail (world-space fbm) - the "3D texture" feel.
    // Skipped on software renderers: 5 fbm3 calls per fragment melt the FPS.
    if (uCheap == 0) {
        float micro = fbm3(vPos * 5.5);
        float micro2 = fbm3(vPos * 17.0 + 7.31);
        vec3 grad = normalize(vec3(
            fbm3(vPos * 5.5 + vec3(0.12, 0, 0)) - micro,
            fbm3(vPos * 5.5 + vec3(0, 0.12, 0)) - micro,
            fbm3(vPos * 5.5 + vec3(0, 0, 0.12)) - micro) + 1e-5);
        N = normalize(N * 0.84 + tsn * 0.10 + grad * (micro2 - 0.5) * 0.30);
    } else {
        N = normalize(N * 0.88 + tsn * 0.12);
    }

    // alpha cutout
    if (base.a < 0.4) discard;
    albedo = base.rgb;

    // geometric face normal (flat, stable) vs material normal (detailed).
    // KEY LIGHTING FIX: the sun DIFFUSE must use the stable face normal - the
    // old code fed the noise-perturbed normal into NdotL, which speckled every
    // sunlit surface ("dirty grain" instead of clean faces). The perturbed
    // normal now only drives specular + micro-shading.
    vec3 Ng = normalize(vNormal);
    if (dot(Ng, V) < 0.0 && uSmoothMode == 0 && !gl_FrontFacing) Ng = -Ng;
    vec3 Ns = N;   // already carries the material/terplanar perturbation

    // RT shadow + GI (screen-space lookup, aligned to the scene pass resolution)
    vec2 rtUV = gl_FragCoord.xy / uSceneRes;
    vec4 rt = texture(uRT, rtUV);
    float sunVis = mix(1.0, clamp(rt.a, 0.0, 1.0), uShadow);
    vec3 giLight = rt.rgb;

    float NdotLg = dot(Ng, u_sunDir);
    // soft wrap terminator: shadows fold into light instead of a hard cutoff
    float wrap = clamp((NdotLg + 0.30) / 1.30, 0.0, 1.0);
    wrap = wrap * wrap * (3.0 - 2.0 * wrap);   // smoothstep shaping
    float NdotV = max(dot(Ng, V), 1e-3);
    vec3 H = normalize(u_sunDir + V);
    float NdotH = max(dot(Ns, H), 0.0);

    vec3 F0 = mix(vec3(0.04), albedo, metallic);
    vec3 F = F_Schlick(max(dot(H, V), 0.0), F0);
    // roughness floor: a2 (=r^4) below ~2e-3 turns the GGX lobe into a
    // delta spike (D peak 1/(pi*a2) in the thousands) - the "light shine SO
    // BRIGHT" complaint. AAA pipelines keep energy bounded with a firefly
    // clamp + a minimum lobe width; both live here.
    float rFloor = max(roughness, 0.15);
    float a2 = rFloor * rFloor * rFloor * rFloor;
    float spec = D_GGX(NdotH, a2) * G_Smith(NdotV, max(dot(Ns, V), 1e-3), rFloor + 0.001)
               / max(4.0 * NdotV * max(dot(Ns, u_sunDir), 1e-3), 1e-3);
    spec *= wrap;   // no sun glints in shadow
    // firefly clamp on the specular lobe: a sun glint may be BRIGHT (it is
    // HDR light, it should read as the brightest thing on a material) but
    // never unbounded - the old "spec * F * 4.0" stacked a 4x energy
    // multiplier on an unclamped lobe and blew hundreds of nits into the
    // tonemapper + bloom halo on every mid-rough sunlit face
    vec3 specC = min(spec * F, vec3(8.0));

    vec3 diffuse = albedo * (1.0 - metallic);
    vec3 direct = uSunColor * sunVis * wrap * (diffuse + specC * 1.25);
    // AMBIENT: sky gradient instead of a flat color - up-facing surfaces pick
    // up the clean zenith blue, side/down faces pick up horizon bounce.
    vec3 zenith = uSkyAmbient * 1.30;
    vec3 horizon = mix(uFogColor * 0.85, uSkyAmbient, 0.45);
    float upF = clamp(Ng.y * 0.5 + 0.5, 0.0, 1.0);
    vec3 skyLight = mix(horizon, zenith, upF) * vSky;

    // Phase 3A: decode the packed ao/stress/power slot (Mesher.encodeAO): values
    // >= 8 carry a quantized band - stress for the structural visor (mode 2) or
    // electrical load for the current visor (mode 1). Plain AO and sway markers
    // pass through untouched.
    float band = 0.0;         // 0..1 decoded band value (stress OR power)
    float vAOdecoded = vAO;
    if (vAO >= 8.0) {
        band = (vAO - 8.0) / 15.0;
        vAOdecoded = 1.0;
    }
    float stress = band;   // semantic alias: which system wrote the band depends
    float power   = band;   // on the cell (structure vs machine); visor mode picks

    float aoF = vAOdecoded * vAOdecoded * (3.0 - 2.0 * vAOdecoded) * 0.65 + vAOdecoded * 0.35;  // crease-weighted AO
    // GI is a BOUNDED ADDITIVE contribution, not a 60% replacement of the
    // analytic sky ambient: caves keep a readable analytic floor instead of
    // collapsing toward the (dark) half-res GI estimate.
    vec3 ambientLight = skyLight * aoF + min(giLight, skyLight * 0.9 + 0.10) * aoF * uGI * 0.55;
    // hemispheric fill: unconditional (was gated on vSky - caves lost it and
    // crushed to pure black; an interior should read moody, not void)
    ambientLight += uSkyAmbient * (0.5 + 0.5 * Ng.y) * 0.045;
    vec3 ambient = ambientLight * diffuse;

    float blkAmt = pow(vBlk, 1.45);
    vec3 warm = vec3(1.0, 0.62, 0.30);
    ambient += warm * blkAmt * 1.55 * vAOdecoded * diffuse;

    vec3 color = direct + ambient + diffuse * vEmis * 2.2;
    // calibrated ambient floor: deep-indigo minimum so shadows stay moody but
    // NEVER pure #000000 (paired with the gloom rule in post.frag)
    color = max(color, vec3(0.008, 0.010, 0.018));

    // Phase 3A: graceful strain warnings - hairline stress cracks on cells in
    // the strained band (0.75 <= ratio < 1.0). Subtle dark veins, not black.
    if (stress > 0.739 && uGhost == 0) {
        float vein = step(0.80, vnoise(vPos * 19.0)) * (0.35 + 0.65 * vnoise(vPos * 47.0));
        float s = clamp((stress - 0.74) * 3.0, 0.0, 1.0);
        color *= 1.0 - vein * s * 0.35;
        color += vec3(0.18, 0.045, 0.02) * vein * s * 0.8;
    }

    // subtle fresnel sheen on low-roughness surfaces (reduced: the old 0.35
    // washed flat faces toward pale blue)
    float fres = pow(1.0 - NdotV, 5.0);
    color += fres * uSkyAmbient * (1.0 - roughness) * 0.16 * vSky * diffuse;
    // faint sun back-scatter on faces turned away from the sun (sky rim)
    color += uSunColor * clamp(dot(Ng, -u_sunDir), 0.0, 1.0) * 0.06 * sunVis * diffuse * vSky;

    // Phase 5: the shockwave ring front reads thermal (the cost color) as it
    // races across the monolith floor - Valkor's slam made visible
    if (vShock > 0.01) {
        color += vec3(0.55, 0.16, 0.02) * vShock * 0.9;
    }

    // distance fog with sun-direction scattering
    float dist = length(uCamPos - vPos);
    float fogF = 1.0 - exp(-dist * dist * uFogDensity);
    if (uUnder == 1) {
        vec3 uwFog = vec3(0.035, 0.13, 0.18) * (0.25 + vSky * 0.75);
        color = mix(color, uwFog, clamp(uUnderDepth * 0.35, 0.0, 0.92));
    } else if (uUnder == 2) {
        color = mix(color, vec3(0.42, 0.1, 0.02), clamp(uUnderDepth * 0.5, 0.0, 0.95));
    } else {
        color = mix(color, uFogColor, clamp(fogF, 0.0, 0.95));
    }

    if (uDebug == 1) color = albedo;
    else if (uDebug == 2) color = N * 0.5 + 0.5;
    else if (uDebug == 3) color = vec3(vSky);
    else if (uDebug == 4) color = warm * blkAmt;
    else if (uDebug == 5) color = vec3(vAO);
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

    fragColor = vec4(color, 1.0);
}
