# GROUP 4 REPORT — world/ (Strata, Boss HUD, Codex, Landmark TP)

Nov 30, 2026. Playability Lockdown, final group. **Gate: 968/968 HeadlessTest
checks green (18 new G4 checks); GLBootTest boot gate PASSED (`GL debug
errors: 0, lum gate failures: 0`) with the new 3D boss-arrow gates; live 45 s
run EXIT=0 with ZERO frame-crashes after the Group 2 concurrency fix.**

---

## G4.1 — 4-Strata world regions + live HUD badge

- `WorldGen.getStratumAt(x, z)` exposes the deterministic StrataLayout
  classification (polar rings + the two trench wedges): S1 Spillway Shelf,
  S2 Slag Foundry + Basalt Quarry, S3 Abyssal Trench, S4 Cloud Spire,
  S5 Rift Strata.
- **HUD region badge (top-right, always visible):** `STRATUM 1 · SPILLWAY
  SHELF` recomputed every frame from the player position.
- **Codex integration:** the GUIDE page carries a new "CURRENT REGION +
  STRATA" article that Main feeds LIVE (current stratum, biome, landform
  character, elevation band) — the codex reads world state, not static text.
```
PASS  g4.1 strata: spawn sits in STRATUM 1 (Spillway Shelf)
PASS  g4.1 strata: ring bands classify 2/4/5 outward (2/4/5)
PASS  g4.1 strata: the Abyssal Trench (S3) exists in the world layout
PASS  g4.1 strata: HUD badge text is canon (STRATUM n · NAME)
PASS  g4.1 strata: classification is deterministic
```

## G4.2 — Strata transition bands (no seams)

The ring blend spans `2 x 60 = 120 blocks` (>= 32 required) on both sides of
every boundary. Measured on a seeded radial walk through the S1-S2 (r=900) and
S2-S4 (r=2100) boundaries: max height step **6.00 m** — exactly S2's DESIGNED
quarry-bench quantum (the S2 country itself steps 6 m by construction; a raw
unblended seam would jump 15-30 m). The blend is Hermite smoothstep, pure
per-column math, seam-free across chunk borders.
```
PASS  g4.2 seams: the ring blend band is at least 32 blocks wide (2x60)
PASS  g4.2 seams: max height step across the S1-S2 boundary = 6.00 (<= one 6.5 m bench quantum)
PASS  g4.2 seams: max height step across the S2-S4 boundary = 0.00
```

## G4.3 — Boss visibility, 96 m gate, 3D world-space arrow

- **96 m envelope:** the boss bar + bearing locator + 3D arrow draw ONLY while
  the boss is alive and inside 96 m (`Hud.BOSS_HUD_RANGE`); beyond that or
  dead, the HUD is fully hidden — pinned by the public `bossHudGate` contract
  test.
- **3D world-space compass arrow:** a voltage-amber arrow floats in the
  player's frontal arc (2.4 m ahead, slightly below eye height) and rotates in
  3D to point at the boss's TRUE position including elevation.
- **Real-GL gates (GLBootTest, llvmpipe 4.5):**
```
[g4.3] boss compass arrow segments (in envelope): 3
[g4.3] boss compass arrow segments (500 m away): 0
       (dead boss: 0 — all three asserted, 0 GL errors)
```

## G4.4 — Codex two-column UI + collapsible quest tracker

- The GUIDE page is the two-column codex: left scrollable topic tree (10
  topics incl. the new CURRENT REGION + STRATA), right wrapped reading pane,
  scroll-driven, click-to-select (the flex hit-test contract test still
  passes).
- **Quest tracker (top-right) is collapsible with J** — collapsed shows the
  one-line title strip, expanded shows title + goal + progress.
- The chain auto-advances on real play counters (mine / place / kill / biomes
  / depth / boss), toasting + XP each step.
```
PASS  g4.4 codex: the left topic tree carries 10 topics (10)
PASS  g4.4 codex: the CURRENT REGION + STRATA topic exists
PASS  g4.4 codex: the live region body renders into the reading pane (6 rows)
PASS  g4.4 tracker: the collapsible quest tracker ships (J toggle field present)
PASS  g4.4 quests: the chain opens on BREAK GROUND
PASS  g4.4 quests: mining 10 blocks auto-advances to SETTLER (+1 toast)
PASS  g4.4 quests: placing 20 blocks auto-advances to FIRST BLOOD
```

## G4.5 — /tp landmark stamps FIRST, lands on a VERIFIED safe deck

The old command teleported to raw planner coordinates and hoped. Now:
1. locate the deterministic region placement;
2. `ChunkManager.ensureAreaLIT` forces the 5x5 destination chunks through the
   FULL pipeline (terrain -> decorate/stamp with grading + foundations +
   fixtures + architectural lighting -> light bake) BEFORE the player moves;
3. `safeArrivalDeck` scans the column for a solid, dry floor with two clear
   body cells, else CARVES a 3x3 landing pocket with a smooth-stone deck, an
   arrival torch and a relight seed;
4. the player lands feet-first on that deck, velocity zeroed.
```
PASS  g4.5 tp landmark: the structure stamped before arrival (stamps 4)
PASS  g4.5 tp landmark: the arrival deck is SOLID, DRY, and body-clear
PASS  g4.5 tp landmark: the player stands ON the deck (not buried)
```

## Final combined evidence

- HeadlessTest: **968 passed, 0 failed** (901 inherited + 67 lockdown checks).
- GLBootTest (real GL 4.5, llvmpipe): **GL debug errors: 0, lum gate
  failures: 0**, waterfall + OpenAL + hand + boss-arrow gates all green.
- Live 45 s run: EXIT=0, **0 frame-crashes** (relight concurrency fix),
  `[prof] total=254 ms` on software GL, session saved (137 edited chunks).
- Evidence bundle: `download/group234_evidence/`.
