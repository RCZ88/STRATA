# STRATA — Phase 4 Completion Handoff Report
**"Current": Hydro-Power, the Electrical Grid, Ore Processing & the Boxmodel Pipeline — plus the Round 4 P0 visual/combat stabilization**
Repo: `terraflux` (package `bf.*`) · Java 21 · LWJGL 3.3.4 · OpenGL 4.5 Core · SQLite v3

---

## 0. ROUND 4 PRIORITY-0 FIXES (diagnosed from the live tree, then fixed & locked by tests)

### Issue A — Blinding whiteout / pitch-black crush
Root causes found in the real pipeline (not guessed):
1. **sRGB/linear mismatch**: the albedo atlas was a plain `GL_RGBA8` texture sampled as
   linear while `post.frag` gamma-encoded — every authored sRGB texel rendered ~1.7× too
   bright (measured: mean luminance 197–200/255 across every old boot scene).
2. **Unbounded additive stacking** + ACES shoulder desaturation + 1.25 exposure washed
   lit surfaces into near-white.
3. **No ambient floor** — GI replaced 60% of the analytic ambient AND the hemisphere fill
   was gated on `vSky`: caves/interiors crushed toward true `#000000`.
4. **The sky itself was a white sheet**: `sky.frag` painted `uSkyAmbient × 1.25` (linear
   0.75–1.0 after recalibration) as dome color, and clouds ran to 1.05 linear.

Fixes (all verified by the GL boot gate + screenshot histograms):
- **Albedo atlas → `GL_SRGB8_ALPHA8`** — GL decodes texels; lighting now runs true linear,
  post gamma-encodes back (`Atlas.upload`).
- **Khronos-style PBR Neutral tonemapper** (default; `/tone neutral|aces` A/B): compresses
   only the luminance above an 0.8 knee and rescales every channel by the same ratio —
   exact hue preservation below the knee, bounded 0..1, white folding at extremes. Locked
   by a Java mirror in HeadlessTest (identity-below-knee, monotone, bounded, hue-locked,
   white-point).
- **Bounded GI** (additive, capped), **unconditional hemispheric fill**, **deep-indigo
   ambient floor** (`color = max(color, vec3(0.008, 0.010, 0.018))`) — shadows stay moody,
   never pure black.
- **Recalibrated linear light** (noon sun ≈ 2.5, ambient ≈ 0.6, fog ≈ 0.4 linear) +
   **eye-adaptation day curve** (exposure ×2.4 night → ×1.0 noon, hard-bounded 0.25–4.0 in
   shader) + bloom retuned (threshold 1.05→1.35 HDR-only, amount 0.55→0.22).
- **Sky/cloud dimming** (ambient dome ×0.40, clouds capped 0.52 linear; only the sun disc,
   emissives and speculars stay HDR-bright — "light is the only thing allowed to be bright").
- **Measured result**: noon mean luminance **196.3 → 162.5 (block) / 187.3 → 152.0
   (smooth)**, near-white 19.5% → 3.7%/1.7%, near-black 0.00%. The luminance band
   (70–165, near-white <12%) is asserted in-process by the boot gate.

### Issue B — Holey/missing block textures
1. **THE root cause**: `BlockRegistry.color()` parsed 6-digit hex WITHOUT alpha bits —
   `"#242424"` became `0x00242424`. Every paint branch that assigns `c = accent` raw
   (ore blobs, lantern frames, stonebrick mortar, sea-lantern cores, cactus ribs…)
   wrote **transparent pixels into opaque blocks** — literal see-through holes. Fixed at
   the loader (force `0xFF000000`) + hardened at the Atlas write (fully-opaque tiles can
   never leak alpha-0). Locked by `auditOpaqueAlpha` over all 122 blocks.
2. **Hollow leaf canopies**: cutout full cubes were meshed into the *opaque* buffer with
   same-type face merging — alpha holes exposed the culled canopy interior. Leaves now
   route to the **cutout buffer** and never merge faces ("fancy leaves").
3. **Glass was alpha=255** — now a 130-alpha translucent body. Locked by test.
4. **Weathered iron / Era 1–2 materials landed**: `weathered_iron` (metal 0.30, rough
   0.78 — oxidized, not shiny steel), `cut_timber`, `poured_concrete`, `pressure_glass`,
   `hazard_enamel`, `wet_soot`, `abyssal_chitin` (122-block registry, +11).

### Issue C — Stacks, damage feedback, naming
- **Tools/weapons already never stack** (registry default 1); added the defensive
  `PlayerInventory.sanitize()` clamp on legacy-save restore (locked by test).
- **Diegetic damage readout**: `DamageNumbers` — world-anchored tabular numerals projected
  through the live VP (voltage-amber, crits 1.35× with white impact flash, cumulative
  per-target tally with ×N counter, 1.5 s decay). Drawn after post at native res — never
  tonemapped. Wired into the melee path.
- **Original naming table landed** (display names only — keys, ids, durability maps and
  saves untouched): Salvaged/Basalt/Brass-Arc/Riveted/Resonance tiers → *Salvaged Cleaver,
  Forged Basalt Blade, Brass-Arc Cutter, Riveted Iron Falchion, Vanguard Resonance Lance*
  (20 tools); *Hewn Rod, Foundry Coke*; blocks: *Rubblestone, Sawn Timber, Lumenstone,
  Tidal Lumen, Worldstratum, Voidglass, Carbon/Ferric/Cupric/Auric/Voltaic/Azurite/Verdant/
  Resonance Crystal Seam…*. Locked by a Minecraft-derivative denylist scan over all
  block/tool/item names.

---

## 1. Phase 4 — Hydro-Power & the Electrical Grid ("Current")

| Piece | Implementation |
|---|---|
| **`bf/world/ElectricalSystem.java`** (new) | Event-driven grid solver, `machines.json`-driven. Zero idle CPU: seeds from `World.setBlock` (machine/conduit changes) + fluid wake-ups next to machines. Bounded BFS per component (≤512 cells) → turbines anchor at hop 0 → per-cell I²R hop loss (`lossPerHop 0.03`) → load ratio → per-cell level 0..15 cached in `Chunk.power` (remesh only on band change, like the stress cache) |
| **Hydroelectric Turbine** | Watts = `FluidSystem.getHeadPressure(x, y+1, z)` × 45 (head 1..32 → 45..1440 W). Dry turbine = dead (locked by test) |
| **Relay Pylons** | Lattice conduit cells carrying voltage across structures; idle pylons carry `(1-loss)^hops`, loaded pylons show the network load ratio |
| **Brownout** | Raw demand vs supply → throttle processing speed; `/power` + HUD telemetry: `supply 180W demand 240W BROWNOUT` (verified live in the boot gate) |
| **Self-healing** | New chunks are scanned (≤4/tick) for grid blocks — saves/loads restore the grid and boxmodel visibility with zero DB plumbing; dead cells pruned each tick |
| **Electrical Visor (`u_visorLensMode = 1`)** | V now cycles OFF → CURRENT → STRUCTURAL. Cool-navy `#1E3A6E` → amber `#D4A33D` → warm-white `#FFF2D6` heatmap on the power bands + ~35% world dim; HUD badge "VISOR: CURRENT" + live grid telemetry line. Rides the existing ao-slot band — zero new vertex floats, UBO contract untouched |

## 2. Phase 4 — Early Industrial Ore Processing

- **Ore Crusher** (240 W) — intact ore blocks in, crushed materials out: `iron_ore → 2× crushed_ferric`, `copper_ore → 2× crushed_cupric`, `coal_ore → 3× Foundry Coke`.
- **Thermal Smelter** (480 W) — `2× crushed_ferric → iron_block`, `2× crushed_cupric → copper_block`, `4× coke → coal_block`.
- Right-click with a recipe input loads the machine (one gesture), right-click empty extracts finished goods; `/machine` inspects the target. Machine states advance on 20 TPS ticks scaled by the cell's power level (brownout = slower).
- New items: `crushed_ferric, crushed_cupric, ferric_billet, cupric_billet` (Vanguard material chain, ready for Phase 5 forging).

## 3. Phase 4 — DesignBridge Boxmodel Pipeline (`strata_boxmodel_v2`)

- **`bf/gfx/DesignBridge.java`** (new): loads `boxmodels/*.json`; cuboids carry
  `from/to`, `rot` (X/Y/Z degrees around a `pivot`), `material` (block key → atlas
  layers + PBR via the material atlas — full GGX sun/RT/fog for free), `wear` (ao-slot
  grime), `emissive` (vEmis=1 → faction-colored glow tiles), and `sockets`
  (`power_in/out`, `fluid_intake`, `feed`, `vfx_*`).
- **Sealed-volume face culling**: axis-aligned cuboids that tile against each other drop
  their shared interior faces (2 stacked cuboids → 10 faces, not 12 — locked by test);
  rotated cuboids never cull (correctness over overdraw). The machine BLOCK itself is
  `renderType 3` + opaque, so chunk-level neighbor culling is exact — no air gaps by
  construction.
- **4 authored models**: hydro_turbine (rotor blades, voltage ring), relay_pylon
  (splayed lattice legs, hazard base, beacon), ore_crusher (jaws + thermal vent),
  thermal_smelter (chimney + heat bed). Machines render through `Renderer.renderMachines`
  as one dynamic 13-float mesh with live power bands feeding the visor heatmap.
- Interior machine states persist per session; machine caches self-heal on chunk scan.

## 4. Verification & Gate Results

- **HeadlessTest: 200 passed, 0 failed** (Phase 3 was 169 → **+31 Round 4 tests**):
  - tonemap mirror (identity-below-knee, monotone, bounded, hue-locked, white point)
  - atlas opaque-alpha audit (all 122 blocks, no see-through pixels), glass alpha, leaves→cutout routing, renderType 3 + opaque machine cells
  - naming denylist (blocks/tools/items) + the Vanguard table landed
  - maxStack=1 for all 20 tools; legacy over-stack clamp
  - electrical: turbine watts = head×45, network solve, pylon power, brownout, machine processing end-to-end, dry turbine dead, Chunk.power roundtrip, tryExtract (found + fixed a real ordering bug: outKey cleared before resolve)
  - boxmodels: 4 parse, sockets, layer resolution, rotated cuboids, 13-float compile, interior-face culling parity
- **Real OpenGL 4.5 boot gate: PASSED** — all programs compiled (new chunk.frag visor 1+2
  paths, post.frag PBR Neutral/uToneMode), **zero GL debug errors** across block + smooth
  mode with visor modes 1/2 and both tonemappers, live hydro grid (180 W supply, 240 W
  demand, BROWNOUT), 5 machine boxmodels rendered, clean shutdown.
- **Luminance regression asserted in-gate**: noon mean 162.5 block / 152.0 smooth (was
  196.3/187.3 washed-out), near-white 3.7%/1.7% (was 19.5%), near-black 0.00%.
  Evidence: `boot_block_normal.png`, `boot_block_current.png` (vis. CURRENT),
  `boot_block_visor.png` (STRUCTURAL), `boot_smooth_normal.png`.

## 5. Architecture Notes for Phase 5

1. **UBO contract untouched** (80 bytes, std140, binding 0) — visor mode 1 was already
   reserved in Phase 3 and is now live. `u_shockwaveOriginTime` remains reserved.
2. **Power rides the same ao-slot band as stress** (8..23) with stress priority at the
   mesher; machines carry their band through the DesignBridge mesh instead of chunk
   geometry (renderType 3 cells emit no chunk mesh).
3. **The grid is worldedit-event-driven** — fluid changes adjacent to machines wake the
   turbine head column (dams now change turbine output live).
4. Machine buffers are session state (not yet persisted); the chunk scan self-heals the
   grid on load — a v4 `machines` table (buffer + power state) is the natural Phase 5
   persistence upgrade, additive like the v3 extras.
5. **The weathered_iron PBR profile** (metal 0.30 / rough 0.78) is the calibration target
   for all future Era 1–2 oxidized metals; hazard_enamel and pressure_glass give the
   industrial kit its silhouette language.
6. Found + fixed in-flight bugs worth remembering: raw-hex alpha bug (Issue B root),
   tryExtract ordering, network double-solve telemetry, EMPTY-stage chunk guard in mesh
   tests, duplicate-declaration in chunk.frag, sky-dome brightness (Issue A contributor).

## 6. Exact File Inventory (Round 4 delta)

**New:** `bf/world/ElectricalSystem.java`, `bf/gfx/DesignBridge.java`,
`bf/gfx/DamageNumbers.java`, `src/main/resources/machines.json`,
`src/main/resources/boxmodels/{hydro_turbine,relay_pylon,ore_crusher,thermal_smelter}.json`

**Modified:** `post.frag` (PBR Neutral + uToneMode + bounded exposure), `chunk.frag`
(bounded GI, ambient floor, visor mode 1), `sky.frag` (dome/cloud dimming), `Atlas.java`
(sRGB upload, weathered/hazard/machine_glow styles, alpha audit), `BlockRegistry.java`
(hex alpha fix), `Blocks.java` (+11 constants), `blocks.json` (+11 blocks, glass alpha,
29 renames), `items.json` (renames + 4 machine-chain items), `Tools.java` (20 renames),
`ItemRegistry.java` (reverse key()), `Mesher.java` (cutout routing, renderType 3, power
band), `BlockView.java` (powerAt), `Chunk.java` (power array), `World.java` (electrical
wiring + hooks), `FluidSystem.java` (machine wake-ups), `GameState.java` (visorMode +
damageNumbers), `PlayerInventory.java` (sanitize), `InputController.java` (visor cycle,
machine RMB, damage numbers), `Hud.java` (badges, telemetry, damage numbers), `Renderer.java`
(calibration, toneMode, renderMachines, designBridge), `Main.java` (Phase 4 wiring),
`CommandDispatcher.java` (/visor /tone /power /machine), `HeadlessTest.java` (+31).

[PHASE 4 COMPLETE — READY FOR PHASE 5 ARCHITECT REVIEW]
