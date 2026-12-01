# STAGE B HANDOFF — Regions, Alien Terrain, Asset Registry, Campaign

Stage B (Sprint 3B) ships the three specs the planning audit found missing:
the **Worldgen & Alien Terrain Math Spec**, the **Canonical Asset ID Manifest**
and the **Story/World-State Persistence Spec** — not just as documents but as
live, data-driven engine modules. Stage A (Sprint 2A/2B/3A) was already green
(466 checks) and is untouched.

## 1. Gates (both green)

- **HeadlessTest: 514 passed, 0 failed** (466 Stage-A baseline + 48 Stage-B checks
  in `stageBChecks`: asset registry, strata topology, landforms, macro sites,
  campaign machine, tactical sectors, structure integration).
- **GLBootTest boot gate: PASSED** under Xvfb 640x360 llvmpipe — 0 GL debug
  errors, 0 lum gate failures, 9 landmarks staged, water breach live (13 flowing
  cells), 70 structural revalidations / 0 ghosts. (Two stale Stage-A-era count
  expectations — 25 boxmodels / 10 machine defs — updated to 35 / 15.)

## 2. New data files (`src/main/resources/worldgen/`)

| File | Contents |
| --- | --- |
| `strata_layout.json` | 5 concentric strata rings + every landform parameter |
| `macro_sites.json` | 4 macro landmarks, 3 sump cylinders, 30 camp sockets |
| `asset_registry.json` | Canonical role→asset manifest (34 texture aliases, materials, mobs, structures, fixtures, backlog) |
| `campaign_milestones.json` | 8 Act I–V milestone triggers + grants |
| `sectors.json` | 14 named tactical sectors with water/drain defaults |

## 3. New Java modules

- `bf/world/gen/StrataLayout.java` — topology + landform math (tilted slabs,
  hex benches, trench wedges, spire monoliths, rift faults, ring blending).
- `bf/world/gen/MacroSiteRegistry.java` — seed-time reservation pre-pass +
  carve profiles + reserved-site guard for landmark placement.
- `bf/game/AssetRegistry.java` — canonical manifest loader/validator.
- `bf/game/CampaignStateMachine.java` — data-driven milestone machine over the ledger.
- `bf/game/RegionSectorState.java` — 14 tactical sectors, ledger-backed state.
- `Main.java` — campaign boots off the restored ledger, auto-fires via the
  ledger pub/sub bus (reentrancy-guarded).

## 4. Terrain pipeline change (`WorldGen.terrainHeight`)

`legacy eroded-core -> strata.shape() -> macroSites.carve() -> clamp[8,190]`.
Continuity/height budget preserved (quantization 6/7 m, Hermite skirts, one-block
delta budget respected) — every pre-existing worldgen test still passes
unchanged. `biomeAt` stays the ecology palette; the stratum layer is the
campaign classification.

## 5. Structure pool: 3 -> 9 landmarks

The 6 v5 Studio structure exports (outpost_field_workshop,
security_gatehouse_bunker, industrial_kiln_foundry, perimeter_watchtower,
raider_camp_outpost, ruined_gloom_vault) copied into `resources/structures/`,
materials resolve through the asset registry, material table widened 16 -> 32
slots (ruined_gloom_vault exports 17 materials). The two untitled exports were
duplicates of habitat_theta_7 / blast_hall_04 (same internal names) and were
dropped. Region placement dodges reserved macro sites (6 deterministic
re-rolls, then refuse).

## 6. Bugs found & fixed during this sprint

- Trench wedge mask was inverted (inside-wedge test added; the "drowns below
  sea level" check had been passing for the wrong reason).
- S3's overlapping ring swallowed S4's `[2100,2600)` band -> `trenchOnly`
  strata are excluded from the ring sequence.
- One-sided ring blend was discontinuous at the exact boundary -> two-sided
  Hermite blend.
- Missing `dressed_basalt_masonry` alias (now -> `basalt`).

## 7. How to run

```
javac @srcs (or the full find | javac command from prior handoffs)
java -cp build/classes:src/main/resources:<libs incl. sqlite-jdbc> bf.debug.HeadlessTest   # 514
Xvfb :99 & DISPLAY=:99 java -cp ... GLBootTest                                             # boot gate
```

## 8. Stage-C queue (from the shipped specs)

1. Animated water drawdown (sector override lerp + FluidSystem wake).
2. Gloom-recession consumers (ambient clarity, lurker spawn gating, camp conversion).
3. The four `.strata_prefab` macro landmarks (Dam, Excavator-09, Sump-Cathedral,
   Crown Tether Drum) — sites already reserve + carve terrain.
4. Rib-arch SDF landforms + Core-12 shapes (density-field path).
5. The 12 backlog PBR texture stems + POM.
6. Camp sockets -> spawnable enemy camps (boxmodel sentries + ledger POI clears).
