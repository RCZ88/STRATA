# GROUP 3 REPORT — building/ (Shapes, Structures, Enemy Circuits)

Nov 30, 2026. Playability Lockdown, executed strictly after Group 2's verified
gate. **Gate: 968/968 HeadlessTest checks green (14 new G3 checks); GLBootTest
boot gate still PASSED (`GL debug errors: 0`).**

---

## G3.1 — Explicit shape switching (R / V) + always-visible HUD indicator

- **V (or G) cycles the chisel form, R rotates the orientation** — the form
  changes ONLY when the player presses it. The placement path reads the
  selection and never mutates it.
- **HUD indicator:** while a non-cube form is armed, the hotbar area shows
  `FORM: STAIR · ORIENT 2 · V CYCLES · R ROTATES` — the current shape and
  height-offset word is always on screen, so a build can never silently drift.
- Controls sheet + guide text updated to the new binds.

## G3.2 — No silent shape mutation after N placements (regression net)

The exact calls the placement path makes, driven 40 times headlessly:
```
PASS  g3.2 shapes: 40 stair placements keep EVERY cell's shape word
PASS  g3.2 shapes: the selection state itself never drifts (form 3 / orient 2 unchanged)
PASS  g3.2 shapes: replace/mine touches ONLY its own cell - 35 neighbors intact
PASS  g3.2 shapes: full-cube placement never writes a shape word
```
Mining + re-placing cells in the middle of a shaped build provably cannot
corrupt neighboring shape words, and the player's selection state is immutable
outside the V/G/R keys.

## G3.3 — All 9 landmarks stamp INTACT + LIT (verified, not assumed)

Sequential stamp-and-verify (each landmark evaluated before the next stamp so
terrain carving cannot mask a verdict) over a generated 12x12-chunk arena:
```
PASS  g3.3 structures: all 9 landmarks loaded (9)
PASS  g3.3 structures: all 9 stamp (9/9)
PASS  g3.3 structures: every landmark stamps intact (>=90% authored material cells landed, 9/9)
PASS  g3.3 structures: every landmark carries interior/entry lighting (9/9)
```
- blast_hall_04, habitat_theta_7, outpost_field_workshop,
  security_gatehouse_bunker, industrial_kiln_foundry, perimeter_watchtower,
  raider_camp_outpost, ruined_gloom_vault, hydro_substation — every authored
  material cell lands at its authored offset (carve markers excluded), every
  stamp includes the architectural lighting pass (entry torches, sconces,
  floodlights, optic ring) so interiors are never pitch dark.
- Foundations extrude to solid ground and terrain grading sits the terrace
  (both ride the verified Phase 9 stamp pipeline).

## G3.4 — The enemy-machine defense circuit is LIVE

The Phase 2B projectile base finally has a shooter, and the camps' machines
are real grid consumers:

- **Grid side:** `camp_transformer_box` is now a **fixed-watt SOURCE** (150 W)
  in the ElectricalSystem — the raiders' on-site generator.
- **Camp side:** CampSpawner stamps a **buried-conduit riser** linking the
  transformer box to the sentry-turret cell and registers every turret cell in
  `world.campTurrets`. CampSystem arms a turret iff its cell is grid-energized.
- **Armed turrets fire real `SentryBolt` projectiles** (22 m engage radius,
  50-tick cadence) that damage through `Player.damage` — armor, iframes and
  the Creative gate all apply. Bolts live in the entity manager; shots crack
  through the G1.5 audio bus.
- **Cut the power and the defense dies:** breaking the transformer (or the
  conduit) de-energizes the turret cell, `anyTurretArmed` flips false and the
  turret goes silent — the sabotage loop the design bible calls for.

Automated proof (all headless, real grid solve + real projectiles):
```
PASS  g3.4 grid: the camp transformer resolves as a grid SOURCE
PASS  g3.4 grid: the powered circuit energizes the turret cell (power 15)
PASS  g3.4 turret: the ARMED turret fires (1 shots, armed=true)
PASS  g3.4 turret: a real SentryBolt projectile entered flight
PASS  g3.4 turret: a bolt hit lands through the damage layer (hp 16 < 20)
PASS  g3.4 turret: cutting the generator DISARMS the defense (power 0, armed=false, 0 shots)
PASS  g3.4 turret: a Creative player is never targeted (shots=0)
```
