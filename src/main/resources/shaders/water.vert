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

uniform mat4 uVP;
// R21 WAVES: master amplitude. 0.0 = flat legacy water (BF_WATER_WAVES_OFF
// or the settings row), 1.0 = full living surface. Any displacement is a
// pure function of (world x, z, time) - shared vertices between
// neighbouring quads compute the identical value, so the surface can
// never crack at block seams.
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

out vec3 vPos;
out float vSky;
out float vBlk;
out float vEmis;
out float vLvl;
out vec2 vFlow;

void main() {
    vec3 p = aPos;
    if (aEmis < 0.5) { // water only - lava keeps its slow thick churn
        float flowMag = clamp(length(vec2(aFlowX, aFlowZ)), 0.0, 1.0);
        if (uWaveAmp > 0.0) {
            // ---- STAGE-3A: the living surface, driven by the authored REGION
            // curl (three directional swell octaves). Octave 1 rides the curl
            // exactly (wavelength = uCurlWaveLen, amplitude = uCurlAmp, phase
            // speed = 2*PI*uCurlFreq); octaves 2/3 ride the SAME curl as
            // harmonics (wavelength / 2.8 and / 5.6, 0.50 / 0.24 of the
            // amplitude, directions per-octave) so the interference pattern
            // stays organic (the R21 law) while the REGION owns the scale:
            // the shelf's 48 m ripple reads gentle next to the trench's heavy
            // 64 m rollers. All wavelengths stay far above the 1 m vertex
            // grid (min 48 / 5.6 = 8.6 m), so shared quads never crack.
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
            p.y += (swell + churn) * uWaveAmp * film;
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
