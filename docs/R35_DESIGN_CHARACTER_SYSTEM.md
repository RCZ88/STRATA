# R35 DESIGN — MAIN CHARACTER SYSTEM (operative select + native bundle import)

Round goal, from the owner's demands, in order:
1. Import the delivered `27-assets_head_native` DesignBridge bundle and make the
   delivered models the selectable MAIN CHARACTER.
2. A character-selection UI screen (which model, which mode).
3. A debug toggle key that cycles the two new models AND the current ones
   (4 total: vanguard_base_rig, vein_walker, runeblade_vanguard, char_lineman).
4. SFX / VFX / animations implemented and PROVEN (battery checks, not claims).
5. TWO ZIPs in the artifact area and NOTHING ELSE: one docs/reports ZIP, one
   project ZIP — both persisted (git-tracked past .gitignore, the proven R14B
   survival law; no SHA256SUMS file, none was requested this round).

## 0. The artifact-area failure — root cause and the new contract

WHY the ZIP vanished last round: `download/*.zip` is matched by .gitignore, and
the sandbox recycles between chat messages prune every UNTRACKED file from
`download/` (proven in the R14B commit 03d5a93: all 87 git-tracked download
files survived every recycle while every untracked zip vanished). Fix this
round: after building, both ZIPs are `git add -f`-ed and committed, so the
recycle restores them with the working tree. The artifact area afterwards holds
EXACTLY two files:
- `STRATA_R35_DOCS.zip`    — every previous round report (the whole reports
  library that lived loose in `download/`) + the R35 round report + this
  design doc + the battery evidence log.
- `STRATA_R35_PROJECT.zip` — the complete playable project (source, resources,
  lib, compiled classes, launchers, README; no saves/, no logs/, no caches).

## 1. Delivered bundle inventory (facts)

`27-assets_head_native_20261225-154734.zip` — format: native, versions: head;
written 10, skipped 17 (MANIFEST.txt):

| Asset | Kind | Contents |
|---|---|---|
| vanguard_base_rig_v15 | OBJ model | 19 `o` groups, 1080 tris = 90 boxes, bbox [-8.2,0,-4.9]..[8.2,34,6] |
| vanguard_base_rig_copy_f302 | OBJ model | same 90-box geometry + the 5-slot materials.json |
| vein_walker | OBJ model | 13 groups (body, core_furnace, belt_rig, head, hood, boiler_pack, arm_r_lance, lance_piston, drill_teeth, arm_l_claw, claw_digits, leg_l, leg_r), 2400 tris = 200 boxes, bbox ..[11.8,36,10.6], materials.json 6 slots |
| runeblade_vanguard | OBJ model | 7 groups (body, head, arm_l, arm_r, sword, leg_l, leg_r), 480 tris = 40 boxes, materials.json 5 slots |
| vanguard_shell/plate/brass/visor/core/mech | textures | 6 PNG 16x16 tiles (all six stems already live in textures/materials.txt) |

The 17 SKIPPED assets: `vanguard_base_rig` v15 + `vanguard_crimson_cloth` v2
("does not compile") and FIFTEEN fx/sfx bank assets (cutter_trail, pike_spark,
maul_dust, muzzle_flash, parry_flash, dodge_puff, swing_slash, thrust_whoosh,
maul_thud, shot_crack, dodge_whoosh, parry_clang, death_thud,
player_vanguard_fx, player_vanguard_bank) — every one dying on
`'BankDocV2' object has no attribute 'parts'`: the pre-2026.12.22 bulk-export
bug where a BANK asset fell into the MESH exporter (studio/storage/exports.py
documents this exact failure class and its fix; the export session that
produced this bundle predates it). Engine-side equivalents for all fifteen
already exist (the authored fx bank in vanguard_base_rig.json + the WO2 sfx
bank in Synth/SfxV2) — R35Checks F PROVES each one renders, so nothing is
silently missing; the report states the failure honestly instead.

## 2. Import law (deterministic, extends the R33 precedent)

Every step is a documented transformation of delivered data — same contract as
scripts/r33/import_head_native_assets.py:

- GEOMETRY: each `o` group is a bone; each box is 12 consecutive axis-aligned
  triangles (verified: 1080/2400/480 are exact multiples of 12; the R33 probe
  proved bbox parity with the live rigs). Coordinates are already boxmodel units.
- COLOURS: the native export strips the bind-by-vertex-colour channel (every
  `v` line is x y z only — re-verified this round). Recovery, per asset class:
  (a) vanguard_base_rig_v15 refresh: per-bone positional inheritance from the
  existing v15 JSON after verifying per-bone cube counts are unchanged
  (refuse on drift, same guard as R33);
  (b) NEW assets (vein_walker, runeblade_vanguard): role-mapped palette —
  bone-name roles (core/glow/ember -> emissive slot, lance/drill/claw/sword ->
  the weapon-metal slot, hood/pack/belt -> the structural slot, default -> the
  primary hull slot) pick THEIR OWN materials.json slot colour, so every cube
  colour comes from the delivered palette.
- MATERIALS SIDECARS: boxmodels/materials/<key>.json in strata.materials.v1
  format: every palette colour the model uses binds to its texture stem;
  stems the bundle did NOT deliver alias to shipped textures via the R33
  TEXTURE_ALIAS table (armor_s3_cyan_core -> wpn_glow_cyan etc.) — one line of
  documented reasoning each. vanguard_base_rig's live sidecar UPGRADES from 2
  slots to the delivered 5 (shell #22252A, mech #2F3338, core #32E6FF,
  plate #8C8982, brass #C79A4B — all six stems already ship in textures/).
- TEXTURES: the 6 delivered tiles diff against textures/<stem>.png; a
  differing or missing tile is copied over and registered in materials.txt.
- ANIMATION RETARGET: the new rigs ship geometry-only (the bundle carries no
  clips). The vanguard rig's 27 animations copy verbatim, PLUS a declared
  per-rig BONE-RETARGET table duplicates the vanguard track keys under the new
  rig's own bone names — the documented tables:
  - vein_walker: arm_r -> arm_r_lance, forearm_r -> lance_piston,
    arm_l -> arm_l_claw, forearm_l -> claw_digits (the weapon-arms inherit the
    vanguard arm swings), plus pauldron_r -> belt_rig.
  - runeblade_vanguard: forearm_r -> sword (the integral blade swings with the
    strike arm), hand_r -> arm_r (name already matches for the rest).
  Tracks for bones the rig does not carry are inert by construction (evalClip
  writes pose rows only; the model walk only reads bones it has).
- SOCKETS: each new rig authors the vanguard socket set on retargeted bones
  (grip_r/grip_l/muzzle_r at the weapon-arm bone, foot_l/foot_r, core) so clip
  events, the TP held-item lane and fx anchors keep working.
- FX BANK: the vanguard rig's 13 fx recipes copy verbatim so clip fx events
  (cutter_trail, parry_flash, dodge_puff, ...) resolve on the new rigs.
- CLIP EVENTS: ride inside the copied animations verbatim (sfx/fx/camera/
  footstep lanes) — the SFX/VFX demand is satisfied engine-side through the
  same data the vanguard rig already proves.

## 3. The character registry — `bf/gfx/CharacterRigs.java`

One authoritative table + settings persistence:

| key | display | role | origin | frame (vox) | scale |
|---|---|---|---|---|---|
| vanguard_base_rig | VANGUARD SHELL | RECLAMATION STANDARD | live authored rig | 34 | 28/34 (authored) |
| vein_walker | VEIN WALKER | DEEP SEAM MINER | bundle import v5 | 36 | 28/36 |
| runeblade_vanguard | RUNEBLADE VANGUARD | ARC LANCE DUELIST | bundle import v3 | 34 | 28/34 |
| char_lineman | CHARTER LINEMAN | LEGACY SURVEY RIG | live base rig | 28 | 1.0 (authored) |

API: `selectable()`, `selected()` (Settings num `playerRigIdx`), `select(idx)`
(persists + returns applied), `selectedKey()` (null-checked fallback chain:
selected -> vanguard -> lineman, one-time loud warn), `scaleFor(key)`
(28/frameHeight, the authored 1.75 m silhouette law), `gripSocketFor(key)`
(grip_r for vanguard/new rigs, weapon_hand_r for lineman), `armorAnchorsOn(
key)` (true only for rigs carrying the head/chest/pelvis/foot_l anchor bones —
vanguard + lineman; the two imports skip armor overlays rather than floating
them), `debugCycle()` (the C-key toggle order: vanguard -> vein_walker ->
runeblade -> lineman -> vanguard).

Integration points (all existing code, minimal edits):
- `Renderer.tpRigKey()` resolves through CharacterRigs.selectedKey().
- `renderThirdPersonBody`: per-rig scale + per-rig grip socket + the armor
  attach loop gated on armorAnchorsOn.
- `Main` rebinds `AnimRuntime.Player` when playerRigKey() changes at runtime
  (new `ownerKey()` accessor; the C-key toggle takes effect same tick).
- Debug key: Keybinds.InputAction `CHAR_MODEL("C")` (C is unused; every F-key
  is taken) + an InputController branch in the existing debug chain, with
  toast + Settings persistence.

## 4. The character-select UI — `rmlui_prod/character_select.rml`

Follows the production screen recipe exactly (the R34 MONOLITH shell):
960dp shell, v6-header tab ribbon, st-rail diamonds, st-topbar, content row =
LEFT model card list (data-for over `charsel.models` rows: s0 name, s1 role,
s2 origin, s3 parts, sel class), RIGHT detail panel (st-panel--glass:
charsel.name/role/origin/frame/parts/clips/textures/description +
SELECT button) — every value binds an authoritative `charsel.*` model path.

Wiring (the Stage-3A law, no dead bindings):
- RmlUi.DOCS += "character_select" (loaded at boot, staged tree).
- ROW_PATHS += "charsel.models"; TEXT_PATHS += charsel.name/role/origin/
  frame/parts/clips/textures/description/note; NUM_PATHS += charsel.
  selectedIndex/isSelected/isVanguard/isVeinWalker/isRuneblade/isLineman.
- Screens.onAction: "nav.characterSelect" -> Ui.show("character_select");
  "charsel.pick" (data-index row click) -> CharacterRigs.select(index);
  "charsel.confirm" -> select + toast + close.
- Screens.bindFrame("character_select") -> bindCharacterSelect(s): pushes the
  registry rows (live DesignBridge stats: real bone/cuboid/clip/socket counts,
  the materials slots bound, per-rig description) + the selection state.
- Entry points: main_menu.rml command rail gains "OPERATIVE SELECT"
  (data-action nav.characterSelect) after NEW RECLAMATION; pause.rml gains an
  st-btn "OPERATIVE RIG" row. Both route the same action.
- R35Checks E: census pin — every binding-critical string in the doc, the
  DOCS/ROW/TEXT/NUM registrations in RmlUi.java, and the Screens routing.

## 5. Verification — `bf/debug/R35Checks.java` (wired into HeadlessTest)

- A IMPORT: vein_walker parses (13 bones, 200 cuboids, bbox z-span real),
  runeblade_vanguard parses (7 bones, 40 cuboids), vanguard_base_rig_v15
  refreshed (90 cuboids, colours inherited), live vanguard rig untouched
  (sockets + clips intact — H5 pattern).
- B MATERIALS: sidecar manifests load for both new keys; every slot colour the
  models use binds; every bound stem resolves to a real atlas layer (direct
  stems + TEXTURE_ALIAS aliases); vanguard sidecar upgraded 2 -> 5 slots.
- C RETARGET: both new rigs carry the full clip set (>= 27), the retarget
  bones appear in the walk/attack tracks, sockets resolve (grip_r world
  position non-degenerate via socketWorld), fx bank present (13 recipes).
- D SELECTION: registry rows, select() persists (Settings round-trip),
  selectedKey() fallback on a bogus key, scaleFor math, armorAnchorsOn truth
  table, debugCycle order.
- E UI: character_select.rml census, RmlUi path registrations, Screens
  routing, main_menu + pause entry buttons, reduced-motion class law.
- F SFX/VFX PROOF: Synth renders the WO2 combat cues non-silent
  (swing_slash, thrust_whoosh, maul_thud, shot_crack, dodge_whoosh,
  parry_clang, death_thud); the rig fx bank resolves every recipe the clips
  fire; attack clips carry their fx+sfx events (data-read, not source scan).
- G RENDER PATH: `DesignBridge.appendModel` emits real geometry for all four
  selectable rigs into a direct FloatBuffer (vertex counts > 0 per rig, the
  exact lane drawAccum draws) — the models provably render, headlessly, using
  the same code the frame loop calls.

Gate: full battery must reach 0 failures before any ZIP is built.

## 6. Deliverables

1. `STRATA_R35_DOCS.zip` — previous reports library + R35_ROUND_REPORT.md +
   this design + battery log.
2. `STRATA_R35_PROJECT.zip` — the playable project tree.
3. Both committed into git past .gitignore (survival law), download/ holds
   nothing else.
