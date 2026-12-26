# R37 — WETNESS / PUDDLE / DROPLET RESEARCH (the "research it properly" directive)

**Scope:** the operator's report — "the wet system just makes everything
transparent and like see-through the entire world like spectator mode...
make sure the flood or like the water droplets is RESEARCHED properly and
thoroughly BEFORE implementing."

This document is the research pass that should have preceded R33C. Every
constant below cites the physical source; the diff between the old shipped
law and the new one is in §4.

---

## 1. What rain does to a surface (the physics)

Three distinct regimes, all driven by how much water sits on the surface:

1. **DAMP / SATURATED (no visible water layer).** Rain fills the
   micro-cavities (pores) of a rough surface. A pore full of water stops
   scattering diffusely: light entering it refracts through the water and
   is absorbed instead of bouncing back out. Net effect (Torrance &
   Sparrow 1967, and the measurement summary in Hoffman's "Physics and
   Math of Shading" talks): **diffuse albedo drops, specular rises**.
   * The darkening saturates sublinearly — capillary fill is mostly
     complete once the surface is ~60% "wet"; past that, more rain
     changes nothing (a soaked stone does not keep getting darker).
   * Darkening is material-dependent: porous asphalt/soil/stone lose
     25-45% of their albedo; sealed/constructed materials (fired brick,
     concrete, metal) lose far less. A single 32% linear factor is a
     reasonable middle for a voxel palette.
   * The water film's surface is SMOOTH but sits ON a rough base: the
     film inherits a fraction of the substrate roughness. A flat
     roughness target (the old 0.055) is wrong in both directions — real
     films gloss toward max(0.08..0.12, 25% of base roughness).

2. **PUDDLES (a visible, CONTINUOUS water layer).** Standing water forms
   only where runoff cannot escape:
   * **strict local minima** — dips below ALL neighbors. Water pools
     there on ANY material once the ground saturates (soil saturates
     first, then sheds).
   * **flat impermeable surfaces** — concrete/asphalt/metal sheets: the
     film has nowhere to go and the material cannot absorb, so a thin
     (millimetre-scale) sheet spreads. This is the "wet asphalt mirror
     at night" look.
   * **flat PERMEABLE ground never sheets** — grass/soil/sand infiltrate
     at 10-1000x the rain rate (Horton 1945 infiltration capacity; a
     12 mm/h shower against ~250 mm/h loam infiltration). A flat field
     gets DARK and GLOSSY, it does not become a lake. The R33C law
     treated every flat-tie column as a runoff minimum — physically
     false for the majority of the world's surface.

3. **THE PUDDLE'S OWN APPEARANCE — Fresnel, the part R33C got wrong.**
   Water has an index of refraction n = 1.33. The Fresnel reflectance of
   the air/water interface (Schlick's approximation with F0 = ((n-1)/(n+1))^2
   = 0.020, used in production as F0 ≈ 0.02-0.06 with the standard
   (1-cosθ)^5 falloff):

   | view angle from vertical | reflectance |
   |---|---|
   | 0° (looking straight down) | **2.0%** |
   | 30° | 2.1% |
   | 60° (typical standing view of the ground 3 m away) | ~5% |
   | 75° | ~20-27% |
   | 85° (grazing) | ~65% |

   **A puddle viewed from above is nearly transparent — you see the wet
   ground THROUGH the water film.** Only grazing angles mirror the sky.
   That is why real puddles read as dark glossy patches while you walk,
   and only become mirrors at a distance/low camera. The R33C shader used
   the fake `0.55 + 0.4·(1-NdotV)²` — **55% sky replacement when looking
   straight down** — so at the first shower every up-facing wet flat
   surface in the world rendered as mostly SKY COLOR instead of its own
   surface. That is precisely the operator's "everything transparent /
   see-through the entire world like spectator mode" report: the ground
   looked like it had been replaced by sky.

## 2. The lens droplets (already R28 W3 — the model, for the record)

The rain-on-camera effect in `post.frag` (uRainWet lane) follows the
standard screen-space droplet model (the family popularized by "Crean et
al. 2014, Rendering Rain" and every racing game since PGR3):
* drops are refracting LENSES, not smudges: the screen-space sample is
  mirrored about the drop centre (inverted offset — magnifies what is
  behind the drop);
* drops SLIDE down the glass on wall-clock time (2-8 s per cell), leaving
  a tapered streak tail BELOW the head;
* spawn probability and radius ramp with storm density;
* a soft 5-tap defocus grows behind the wet frame (what sells "glass").
This lane was audited R37 and left as shipped — it is the part of the
wet system that matches its references.

## 3. What R37 shipped (the fixes)

| # | Old (R33C) law | New (R37) law | Source |
|---|---|---|---|
| 1 | puddle on ANY flat tie, full depth (every flat natural column in the world) | strict-minimum basins pool on any material; **impermeable ties sheet at HALF depth**; **natural ground infiltrates (zero)** | Horton infiltration; runoff basins |
| 2 | missing neighbor chunk = infinitely high ground (frontier columns always "tie-win" → puddle ring at the loaded edge) | any unloaded neighbor **disqualifies** the column | artifact law |
| 3 | darkening `albedo *= 1 - 0.32·wet` (linear, keeps darkening to the end) | `wk = 1 - (1-wet)^2.2` saturating curve, then `albedo *= 1 - 0.32·wk` | capillary-fill saturation |
| 4 | gloss toward flat 0.055 (every wet surface a mirror) | `roughness = mix(rough, max(0.09, 0.25·rough), wk)` — a per-material floor | thin film on rough base |
| 5 | puddle mirror weight `0.55 + 0.4·(1-NdotV)²` (55% sky at nadir — the "see-through world") | **Schlick F0=0.06, exponent 5** (`0.06 + 0.94·(1-NdotV)^5`): 6% at nadir, ~9% at standing view, up to 85% at grazing; the sharp sun glint (pow 220) stays so puddles still READ as water | air/water Fresnel, n=1.33 |

The kill switch (`BF_WET_OFF`, the `graphics.rainWetness` row) is
unchanged. The battery pins are updated: R33C W2 now proves the rigid
sheet at half depth, the natural infiltration zero, the strict basin and
the raised-negative on a live world; W4 pins the new shader law strings.

## 4. Reproduction

`bf.debug.HeadlessTest` → the R33CChecks block (W1..W4). Visual: load a
world, `/weather storm`, stand on concrete (sheets, half depth, dark +
gloss + grazing mirrors) vs a grass field (dark + gloss, NO mirror film),
then look at a puddle dip from eye height vs from a low grazing angle.
