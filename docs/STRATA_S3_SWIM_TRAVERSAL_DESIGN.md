# STRATA — S3 ABYSSAL TRENCH SWIM & TRAVERSAL DESIGN
## "How the player actually lives in the water world"
**Round:** R18 W5 · **Status:** IMPLEMENTED (player controller, O2 economy, cues, HUD) · **Companion:** STRATA_CFB_002_R18_OPS_PLAN.md W5

---

## 1. WHY THIS DOCUMENT EXISTS
The operator demanded a proper design for "how the player is able to interact and navigate through the water world properly" (Stratum 3). The trench is STRATA's largest single stratum — flooded reservoir halls, kelp cathedrals, pump-vault mazes, and the Ophir arena — and until R18 the swim branch could only RISE (jump) while gravity sank the player. Descent, depth-keeping, oxygen awareness and the armor interaction were not designed. This file is the canon contract; the code cites it.

## 2. THE DEPTH BANDS (design, fed by existing worldgen)
| Band | Depth | Light | Navigation feel | Hazards |
| --- | --- | --- | --- | --- |
| **Sunlit Shelf** | 0–8 m | sky-lit (light ≥ 12 near surface) | free 3-axis swimming; buoy chains mark lanes | strong `HydroField` current lanes (undertow cells) |
| **Twilight Works** | 8–24 m | pylon/kelp-lamp pockets (light 7–12) | tether-stake hops between light pockets; `lantern_ray` escort glows (light 6) | `conduit_eel` arc chains across 4 m in water; gloom buildup in the dark |
| **The Abyssal Floor** | 24 m+ | dark (light ≤ 7) | mag-boots seabed walking (existing), slow deliberate dives, drain-valve arenas | `pressure_crab` tower-shield duels; Ophir's undertow cells |

## 3. THE SWIM CONTROLLER (implemented, R18 W5)
- **Three-axis control** — JUMP ascends (canon), **SNEAK DIVES** at −0.22 m/s, **no input auto-levels** toward neutral buoyancy (`vy → 0` at 12%/tick). A diver can hold depth; the trench stops being a fight against sinking.
- **Dash-stroke** — the [Q] dodge underwater is the same CombatClock contract as the land roll (400 ms, i-frames 100–300 ms, 20 stamina) with a bubble burst + `water_stroke` cue; direction = held input (backstep = a reverse surge).
- **Currents** — `HydroField` drag + turbulence already push the swimmer; the `vanguard_sluice` **Hydro-Traction** set bonus (−40% drag) is the traversal upgrade, and tether stakes anchor against pull cells.
- **Mag-boots seabed mode** — unchanged (canon): near the floor the boots re-arm ground walking so the `pressure_crab` fights read like ground duels.

## 4. THE O2 ECONOMY (implemented, R18 W5)
Two resources, two curves (SPEC-01 canon):
1. **BREATH (air)** — 200 ticks = **10 s** submerged, 2 dmg/s at zero (drowning), refill 6/tick at the surface (~1.7 s). Bathysphere armor does NOT change breath (it is a RIG feature, below) — the HUD O2 bar turns red at 30%, `o2_warn` double-beeps once, and surfacing from a low-air dive plays one `drown_gasp`.
2. **RIG O2 (the suit)** — 100 units draining **2.0/s** underwater; at zero the suit dies and the player takes 1 dmg/4 ticks ("Rig dead - drowned"). **The armor interaction (implemented):** full `bathysphere` set ×0.5 (→1.0/s, the Abyssal Seal), 2 pieces ×0.75 (half the protection, SPEC-01 §2.2 partial-bonus rule), regen 0.5/tick under open sky (existing LightLaw recharge unchanged).
3. **Hazard gates stay fair (SPEC-01 §5.2):** every underwater stretch is survivable with EITHER 2-piece armor OR consumables/infrastructure (bubble vents, air pockets, surface trips, tether relays) — never soft-locked by one drop.

## 5. SURVIVAL READS (what the player sees/hears — implemented)
- **O2 BREATH bar** appears in the VITALS stack only while diving (red < 30%, "DROWNING" label at zero).
- **O2 warning** `o2_warn` (authored synth case) at 30% breath, once per dive; **gasp** `drown_gasp` on surfacing from a low-air dive.
- **Depth acoustics** — the live `Acoustics` underwater path already muffles + low-passes the world; swim strokes (`water_stroke`), splashes and bubbles ride it.
- **Light pockets** — `floodlight_pylon` wiring and `lantern_ray` escorts remain the anti-gloom navigation (LightLaw ≥ 12 strips `gloom_lurker` DR — unchanged canon).

## 6. NAVIGATION AIDS (canon, existing + tuned)
1. **Buoy chains** (worldgen props) mark safe lanes across the reservoir.
2. **Tether stakes** anchor against currents and mark routes.
3. **Lantern** [L] is the personal light — at the Rig cost already modeled.
4. **The Abyssal Lens relic** (Ophir drop) turns parried projectiles/beams into reflected light — the trench's signature defensive tool.

## 7. WHAT WAS CHANGED IN CODE (the honest list)
| File | Change |
| --- | --- |
| `bf/entity/Player.java` | three-axis swim branch (dive/auto-level), armor-aware RIG O2 drain (`o2DrainMult`: 4-piece ×0.5, 2-piece ×0.75), breath unchanged 10 s, O2 latch fields |
| `bf/gfx/Hud.java` | the O2 BREATH bar in the VITALS stack (dive-only, red < 30%) |
| `bf/Main.java` | `o2_warn` at 30% breath + `drown_gasp` surfacing cue + latch reset |
| `bf/game/InputController.java` | the dash-stroke: water dodge = bubble burst + `water_stroke` cue |
| `R18Checks.w5SwimChecks` | O2 drain matrix, dive velocity sign, auto-level convergence, dash parity |

## 8. WHAT IS DELIBERATELY NOT IN THIS WAVE
- **Underwater combat rebalance** — parry/dodge already work through the shared resolver; dedicated swim-attack animations ride the W6/W4 clip system later.
- **Ophir arena drain-valve scripting** — bespoke machine stays authority (R15 decision).
- **Bubble-vent props** — worldgen content, tracked for the next worldgen wave.
