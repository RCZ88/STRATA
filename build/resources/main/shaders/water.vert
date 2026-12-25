#version 450 core
// shared game-state UBO (see bf.gfx.ShaderUniformManager)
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

layout(location = 0) in vec3 aPos;
layout(location = 1) in float aSky;
layout(location = 2) in float aBlk;
layout(location = 3) in float aEmis;
layout(location = 4) in float aLvl;   // flow level 0..1 (1 = full source)
layout(location = 5) in float aFlowX; // Phase 8: dominant outflow dir (-1..1)
layout(location = 6) in float aFlowZ;
// R32 (water-body eligibility, the "every surface is one ocean" fix):
// per-corner values baked by Mesher.liquidCells through
// bf.water.WaterEligibility - the mask is a MESH-TIME attribute computed
// identically on both sides of every chunk border (the R21 crack law), so
// gating displacement with it can never split a shared quad.
layout(location = 7) in float aGeoWeight;  // 0 = flat (shore/puddle/river bed face), 1 = open swell
layout(location = 8) in float aWaterState; // 0=FLAT 1=RIPPLING 2=FLOWING 3=SWELL 4=BREAKING

uniform mat4 uVP;
// R21 WAVES: master amplitude. 0.0 = flat legacy water (BF_WATER_WAVES_OFF
// or the settings row), 1.0 = full living surface. Any displacement is a
// pure function of (world x, z, time) - shared vertices between
// neighbouring quads compute the identical value, so the surface can
// never crack at block seams. R32: the SETTINGS row may enable the wave
// SYSTEM; the per-body mask below decides whether a surface actually
// displaces (a puddle never heaves, a pond ripples, an ocean swells).
uniform float uWaveAmp = 0.0;
// STAGE-3A (region water identity): the authored REGION curl
// (WaterRegionRegistry curlAmpMs / curlWaveLenM / curlFreqHz at the camera,
// pushed by Renderer). The three swell octaves below are driven by it
// instead of the single fixed R21 storm-chop, so each water region renders
// its own surface: default_shallows rolls a gentle 5 cm @ 48 m shelf
// ripple; the abyssal trench gets heavy 35 cm @ 64 m rollers. water.frag
// folds the SAME curl's slope into the normal (identical constants) so
// shading follows the displaced geometry.
uniform float uCurlAmp = 0.05;     // metres (defaults = default_shallows)
uniform float uCurlWaveLen = 48.0;  // metres (the primary swell wavelength)
uniform float uCurlFreq = 0.06;    // Hz (the temporal frequency)

// ---- R27: THE WAVEFIELD PORT (the single-evaluation law) ------------------
// bf.water.WaveField is the CPU authority (buoyancy, boats, the F3 overlay).
// Its per-wave parameters + the PER-FRAME PREWRAPPED PHASES are uploaded as
// this exact set (float64 prewrap on the CPU once per frame -> float32), and
// this loop evaluates the SAME Gerstner sum with the SAME shared Taylor
// sin/cos the CPU transcription uses - so the visible surface, the buoyancy
// and the overlay are ONE evaluation (parity battery: < 1 mm).
// The shader NEVER multiplies omega*t (the t=86400 precision hole); it reads
// the prewrapped uWfPhase[]. Horizontal (Q*A) displacement is applied to the
// normal slope only: the MESH keeps vertical-only displacement so shore
// alignment + shared-quad seams stay exact (the R21 crack law).
// R6 COMPLETION: when uWfMaster is live the Gerstner field is THE surface,
// alone - the STAGE-3A region curl below is gated off on this path, because
// the CPU buoyancy evaluates only the field (stacking the curl broke the
// single-evaluation contract by up to 0.35 m in the trench). The curl keeps
// owning the whole surface exactly as authored on the NO-FIELD path.
// R32 ELIGIBILITY: the field is THE surface for the FETCH-ELIGIBLE body it
// belongs to - masked cells (aGeoWeight ~ 0: puddles, ponds, rivers, the
// shoreline fringe) take ZERO Gerstner displacement; FLOWING bodies keep
// their channel churn below (the CPU buoyancy authority never evaluated
// flowing sheets, so the field contract is untouched).
uniform float uWfMaster = 0.0;      // 1.0 = the Gerstner field is live
uniform vec2  uWfDir[8];            // unit direction per wave
uniform float uWfK[8];             // wave number k = 2*PI/lambda
uniform float uWfAmp[8];           // amplitude per wave (metres)
uniform float uWfPhase[8];         // PREWRAPPED phase offsets [-PI, PI] (uploaded)

// the shared branchless Taylor trig (ONE source with WaveField.java;
// sin to x^13 <= 2.3e-5 rad, cos to x^14 <= 4.4e-6 rad on [-pi, pi])
float wfSin(float x) {
    float x2 = x * x;
    return x * (1.0
        + x2 * (-1.6666666666666665e-1
        + x2 * (8.333333333333333e-3
        + x2 * (-1.984126984126984e-4
        + x2 * (2.7557319223985893e-6
        + x2 * (-2.505210838544172e-8
        + x2 * 1.605904383682145e-10))))));
}
float wfCos(float x) {
    float x2 = x * x;
    return 1.0
        + x2 * (-0.5
        + x2 * (4.1666666666666664e-2
        + x2 * (-1.3888888888888889e-3
        + x2 * (2.48015873015873e-5
        + x2 * (-2.755731922398589e-7
        + x2 * (2.0876756987868098e-9
        + x2 * -1.1470745597729724e-11))))));
}
float wfWrapPi(float x) {
    float twoPi = 6.283185307179586;
    float r = x - twoPi * floor(x / twoPi);   // [0, 2pi)
    return r > 3.141592653589793 ? r - twoPi : r;  // (-pi, pi]
}

// R32: the per-state micro-life weight. FLAT (isolated cells, tiny puddles)
// gets ZERO geometric motion; RIPPLING (ponds) rides the flow churn at 40%;
// FLOWING (rivers/falls) and SWELL/BREAKING ride it fully. Interpolates
// smoothly across quad corners (state is corner-averaged by the mesher).
float r32RippleWeight(float s) {
    float w = smoothstep(0.5, 1.0, s) * 0.4;   // FLAT -> RIPPLING (0.40)
    w += smoothstep(1.5, 2.0, s) * 0.6;        // RIPPLING -> FLOWING (1.0)
    return w;
}

out vec3 vPos;
out float vSky;
out float vBlk;
out float vEmis;
out float vLvl;
out vec2 vFlow;
out vec2 vWfSlope;   // R27: the Gerstner field's analytic dY/dXZ (normal fold)
out float vWfY;      // R27: the Gerstner height at this vertex (debug/parity)
out float vGeoWeight;   // R32: the eligibility mask (foam/normal gates in frag)
out float vWaterState;  // R32: the 5-state body classification

void main() {
    vec3 p = aPos;
    vWfSlope = vec2(0.0);
    vWfY = 0.0;
    vGeoWeight = aGeoWeight;
    vWaterState = aWaterState;
    if (aEmis < 0.5) { // water only - lava keeps its slow thick churn
        float flowMag = clamp(length(vec2(aFlowX, aFlowZ)), 0.0, 1.0);
        if (uWaveAmp > 0.0) {
            // ---- R27: the Gerstner field (the CPU authority's waves).
            // Same sum, same trig, same prewrapped phases -> the visible
            // surface IS the buoyancy surface. Gated by uWfMaster (the field
            // is installed + waves on) AND the R32 eligibility mask; thin
            // sheets keep their film scaling. Masked cells fall through to
            // zero displacement (puddles stay glass-still) - the flow lane
            // below re-adds only the channel churn where water MOVES.
            if (uWfMaster > 0.5 && aGeoWeight > 0.001) {
                float gy = 0.0;
                float dydx = 0.0;
                float dydz = 0.0;
                for (int i = 0; i < 8; i++) {
                    float th = uWfK[i] * dot(uWfDir[i], p.xz) + uWfPhase[i];
                    th = wfWrapPi(th);
                    float c = wfCos(th);
                    gy += uWfAmp[i] * wfSin(th);
                    // the vertical-face slope terms (dY/dx0, dY/dz0)
                    dydx += uWfAmp[i] * uWfK[i] * uWfDir[i].x * c;
                    dydz += uWfAmp[i] * uWfK[i] * uWfDir[i].y * c;
                }
                float film = 0.35 + 0.65 * aLvl;
                // R32: the mask scales height AND slope together so the
                // frag's normal fold and the geometry stay coherent as the
                // swell damps to zero at the shoreline.
                gy *= aGeoWeight;
                dydx *= aGeoWeight;
                dydz *= aGeoWeight;
                vWfY = gy;
                vWfSlope = vec2(dydx, dydz);
                p.y += gy * film;
            }
            // ---- STAGE-3A: the living surface, driven by the authored REGION
            // curl (three directional swell octaves) - THE NO-FIELD PATH
            // (gated off while the Gerstner master is live; see the R6 note
            // above). Octave 1 rides the curl exactly (wavelength =
            // uCurlWaveLen, amplitude = uCurlAmp, phase speed =
            // 2*PI*uCurlFreq); octaves 2/3 ride the SAME curl as harmonics
            // (wavelength / 2.8 and / 5.6, 0.50 / 0.24 of the amplitude,
            // directions per-octave) so the interference pattern stays
            // organic (the R21 law) while the REGION owns the scale:
            // the shelf's 48 m ripple reads gentle next to the trench's heavy
            // 64 m rollers. All wavelengths stay far above the 1 m vertex
            // grid (min 48 / 5.6 = 8.6 m), so shared quads never crack.
            // R32: the region rollers scale by the eligibility mask - a
            // courtyard pond no longer rolls the trench's 35 cm swell.
            if (uWfMaster < 0.5) {
            float t = u_time;
            float k1 = 6.2831853 / uCurlWaveLen;
            // octave 1 - the slow diagonal swell (the big mover; the same
            // 0.894/0.447 direction + constants water.frag folds into N)
            float w1 = dot(p.xz, vec2(0.894, 0.447)) * k1 + t * 6.2831853 * uCurlFreq;
            // octave 2 - the cross-direction chop (curl harmonic)
            float w2 = dot(p.xz, vec2(-0.447, 0.894)) * k1 * 2.8 + t * 6.2831853 * uCurlFreq * 2.3 + 2.3;
            // octave 3 - fine shimmer, fastest (curl harmonic)
            float w3 = dot(p.xz, vec2(0.707, 0.707)) * k1 * 5.6 + t * 6.2831853 * uCurlFreq * 3.7 + 4.1;
            float swell = sin(w1) * 0.55 + sin(w2) * 0.28 + sin(w3) * 0.17;
            swell *= uCurlAmp;
            // wind-of-time: the whole surface breathes over ~8 s so even a
            // still lake never freezes into a fixed pose
            swell *= 0.72 + 0.28 * sin(t * 0.79);
            // flowing water churns harder + faster along its channel
            float churn = sin(p.x * 1.35 + t * (1.35 + flowMag * 1.6)) * (0.020 + flowMag * 0.026)
                        + cos(p.z * 1.75 + t * (1.05 + flowMag * 1.2)) * (0.020 + flowMag * 0.022);
            // thin flow sheets sit lower and shimmer less
            float film = 0.35 + 0.65 * aLvl;
            // R32 (the per-body mask): the region swell only displaces
            // fetch-eligible bodies; the channel churn rides the state's
            // micro-life weight (puddles dead still, ponds at 40%, rivers
            // full) - never a flat global boolean again.
            p.y += (swell * aGeoWeight + churn * r32RippleWeight(aWaterState)) * uWaveAmp * film;
            } // end of the no-field curl path (the R6 single-evaluation gate)
            // ---- R32 (the flow lane): when the Gerstner field owns the
            // surface, FLOWING bodies (rivers, spill lips, fall sources)
            // keep their channel churn - the flow shimmer is a CA-derived
            // property of the cell, not ocean swell, and the CPU buoyancy
            // authority never evaluated flowing sheets (single-evaluation
            // law intact). Everything else (puddle/pond/shore fringe) stays
            // perfectly still on this path.
            else if (uWfMaster > 0.5 && aWaterState > 1.5 && aWaterState < 2.5) {
                float t = u_time;
                float churn = sin(p.x * 1.35 + t * (1.35 + flowMag * 1.6)) * (0.020 + flowMag * 0.026)
                            + cos(p.z * 1.75 + t * (1.05 + flowMag * 1.2)) * (0.020 + flowMag * 0.022);
                float film = 0.35 + 0.65 * aLvl;
                p.y += churn * uWaveAmp * film;
            }
        } else {
            // legacy path (kill-switch): the original bob only
            float flowAmp = 0.020 + (1.0 - aLvl) * 0.035 + flowMag * 0.02;
            p.y += sin(p.x * 1.35 + u_time * (1.35 + flowMag * 1.6)) * flowAmp
                 + cos(p.z * 1.75 + u_time * (1.05 + flowMag * 1.2)) * flowAmp;
        }
    }
    vPos = p;
    vSky = aSky;
    vBlk = aBlk;
    vEmis = aEmis;
    vLvl = aLvl;
    vFlow = vec2(aFlowX, aFlowZ);
    gl_Position = uVP * vec4(p, 1.0);
}
