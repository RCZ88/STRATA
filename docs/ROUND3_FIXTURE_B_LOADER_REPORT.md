# ROUND3_FIXTURE_B_LOADER_REPORT.md

**Round:** 3 (load the new shared fixture through the real game). **Date:** 2026-12-07.
**Author:** MinecraftClone agent. **Scope guard:** focused diagnostic only — **no engine source, shader, lighting, culling, vertex-stride, graphics-setting or performance change was made.** All new files live outside the engine tree (`scripts/round3/`, `work/round3/`). Nothing was cleaned, reset, overwritten or deleted; the untracked engine tree is byte-untouched.

**Deliverable method.** Fixture B's original bytes (JSON / sidecar / two GLBs) **never reached this sandbox** — see §1. To still execute the round's instruction ("import through the actual game runtime loader, do not stop at a standalone parser probe"), the round reconstructed **Fixture B-prime (B′)** through the **real DesignBridge studio intake/export doors** from the studio source shipped in the bundle, to the exact feature specification the round-3 instruction names (3 bones, 4 cubes, 2 sockets, 3 events fx/sfx/hit, 1 FX recipe, texture sidecar, non-zero intermediate pivot, fractional geometry, ease=in_out key), then imported B′ through the **real game runtime loader** (`BlockRegistry.load → Atlas.bake → DesignBridge.loadAll`, the exact `Main.java:178/463` boot sequence) from a disposable scratch CWD, and additionally captured the **real in-game render** via the existing unattended GLGate boot-and-capture harness. Every claim below cites code and/or a reproducible runtime result produced this round.

---

## 0. Repository state (start of round)

| Item | Value | Evidence |
| --- | --- | --- |
| Git HEAD | `967402d2c5ccda79a7081d60e43922a6a9013b54` "Initial commit" 2026-12-07 05:34:58 +0000 — the sandbox was **recycled by the environment** at 05:34 and the system re-snapshotted the tree (round-1's `de0a1a17…` and round-2's `a18c8a85…` commit objects no longer exist; `git reflog` shows one fresh init) | `git log -1`, `/tmp/boot-timeline.log` ("Git setup … git: init done … commit") |
| Engine tree | `blockforge/` present and untracked-but-committed by the system snapshot; **untouched by this round** | `git status`; file hashes unchanged vs round-2 manifest items 18–24 |
| Studio source | `work/round2/designbridge_studio/` (hash-fixed in round 2) — used **read-only** as the running studio; its workspace was a fresh scratch dir `work/round3/studio_ws/` | `studio_server.py --workspace` arg; server log |
| Studio server | Real HTTP server run on `127.0.0.1:8917` (BUILD_ID `2026.12.4-7`, CAD Compiler Bridge ACTIVE), stopped at round end | `/api/health` output in `work/round3/evidence/studio_server.log` |

---

## 1. Hash verification (instruction step 1) — the exact verdicts

| Claimed artifact | Claimed SHA-256 | Verdict |
| --- | --- | --- |
| Fixture B boxmodel JSON | `1eba41cd3a88dfdadcdef45d6e63b54ccdddd5d94770da2bb57034c608a2d809` | **ABSENT** — no file anywhere in this environment hashes to this value. Searched: all of `/home/z/my-project` (every file under `upload/`, `work/`, `audit_assets/`, `download/`, `blockforge/`), `/tmp/my-project`, all zip members, and every blob of the new git object store. |
| Fixture B material sidecar | `83dc4ff8f2b1607b425a4a24dacafe3f1bce9443200e95d93e462ab7253e848c` | **ABSENT** (same search). |
| Fixture B `rusted_iron` 16×16 PNG | `67e80585da09a0c5d24b35f8fef753a77c146adee5c12f33731f5f3f8ff8a101` | **PRESENT — EXACT MATCH.** The DesignBridge studio's own **seed texture asset** `rusted_iron` (texture DSL `size=16`, `studio/seeds.py:109`), exported through the real PNG door `GET /api/export/rusted_iron/t1/png`, is 304 bytes, 16×16 RGBA, SHA-256 **`67e80585da09a0c5d24b35f8fef753a77c146adee5c12f33731f5f3f8ff8a101`** — byte-identical to the hash in the round-3 instruction. Conclusions: (a) the newer DesignBridge agent built Fixture B on the **same studio bundle** (same seed texture, same deterministic PNG renderer); (b) the cross-repo hash chain **is** verifiable when bytes arrive; (c) B′ below uses these **exact Fixture B texture bytes**. |
| Studio GLB | `adbd4804cf8409d33fcc47d83558dcea38f65f7fa78ab66f46f6922599ab32b7` | **ABSENT**. |
| CLI GLB | `7431540d4b7b0b786cc1138899c3d8aef5f091e44dc9a9d0a0a00511d257e00f` | **ABSENT**. |
| `commit c2476a2` source DSL | "in the supplied SHARED_FIXTURE_MANIFEST.md" | **NOT RECOVERABLE** — the only `SHARED_FIXTURE_MANIFEST.md` on disk is the round-2 one (git copy == worktree copy, SHA `d9951889…`); it contains no commit `c2476a2` and no Fixture B DSL. (The studio's own VCS ids have the shape `YYYYMMDD-HHMMSS-digest-nonce`, `studio/storage/vcs.py:174-177` — `c2476a2` does not match that shape either, so it is presumably the DesignBridge repo's own git id, unverifiable here.) |
| Fixture A (legacy regression) | `3587dccbc6a0b430c93f6233f7d0aa2f0b6c36d3abe3e219c4fc6cd11e8f4f33` | **INTACT and kept as a separate legacy test** — re-verified this round, and the round-2 loader probe re-run on it reproduces every round-2 number exactly (262 models, 24 cuboids / 6 bones / 3 clips, bounds 2.000×7.000×2.000, 696 verts / 9048 floats / 13.0 per vertex / 116 faces, sockets still dropped). **Fixture A regression: GREEN.** |

**Consequence.** Every statement below about "Fixture B" bytes is really about the reconstruction **B′**; where a claim could only be settled by the original B bytes, it is labeled **NOT TESTED**. The texture is the one byte-exact component.

---

## 2. Fixture B-prime provenance — produced through the real studio doors

Doors exercised over HTTP against the real running studio (no hand-editing of any export):

| Step | Door | Result |
| --- | --- | --- |
| 1 | `POST /api/intake` (mode=assets) with the B′ DSL | Project `floodlight_pylon` filed, head tag **v1**, status **PASS** (0 errors) — "3 bones, 4 boxes, 1 animation(s), 3 event(s), 1 fx, 1 sfx cue(s)" |
| 2 | texture | the studio seed asset `rusted_iron` (already present; my separate PNG import was correctly **rejected** by the name-clash guard, `studio/storage/textures.py:241-244`) |
| 3 | `POST /api/slots/bind` (`#6e5a4e → rusted_iron`) | binding stored; `asset_slots` shows `bindings {"#6E5A4E": "rusted_iron"}` |
| 4 | `POST /api/vcs/commit` | studio VCS commit **`20261207-054920-2c0b40-fbae`** (this environment's id; the round-3 instruction's `c2476a2` is not verifiable here) |
| 5 | `GET /api/export/bulk.zip?fmt=json` (bulk door, `studio/storage/exports.py:72-152`) | zip `b1791565…` with members: `floodlight_pylon/floodlight_pylon_v1.boxmodel.json` (3,893 B, **SHA-256 `3dc16c39f6cd1e24f229cad1e0a855887633df2fd3a5b9fee518c6dd88b46c9b`**) and `floodlight_pylon/materials.json` (386 B, **SHA-256 `5db85fef410a1c61f2f829e40eb46d273dbe876f08e8b907ee86ad0a4576bfe3`**) + MANIFEST |
| 6 | `GET /api/export/rusted_iron/t1/png` (PNG door) | 304 B, **SHA-256 `67e80585…` = the exact Fixture B texture** |
| 7 | `GET /api/export/floodlight_pylon/c1012a6/glb` (studio GLB door → `real_exports` → `fix_glb_child_pivots`, `exports.py:224-253`) | 9,264 B, **SHA-256 `2db7fdeae749ebffc5dfa910f9440ed97d724fa2bc464a23475a35c8960dcb5e`** |
| 8 | CLI door `python3 designbridge.py build fixture_b_prime.db -o …` (`designbridge.py:5433+`, `export_any:5079`) | `floodlight_pylon.glb` **SHA-256 `8ebcd850bf84faaef7122bbda7aa813fe1f8d2f520f389745f9943adbdc0508c``; its `floodlight_pylon.boxmodel.json` is **byte-identical** to the studio bulk export (same SHA `3dc16c39…`) — the engine-native format is deterministic across both doors |
| 9 | `GET /api/export/floodlight_pylon/c1012a6/sfx` (bank door, `exports.py:257-295`) | `floodlight_pylon_v1_sfx_bank.zip` (SHA `300d1eb2…`) with `relay_clunk.wav` + `sfx.json` (units seconds, sampleRate 44100) |

B′ content (all verified in the exported JSON): `units:"vox", voxPerMetre:16`; bones `base (0,0,0)` → `mast (0,1.5,0)` (**non-zero intermediate pivot**) → `lamp_head (0,20.5,0)`; 4 cubes with **fractional** from/to (e.g. `(-3.5,0,-3.5)…(3.5,1.5,3.5)`, lens thickness 0.125); sockets `power_in = base:(-3.5,0.5,0)`, `light_origin = lamp_head:(0,1.5,-2.5)`; clip `flicker` (loop) with keys `t=0/0.2/0.5/0.8` on lamp_head (multi-axis Euler `(-4,7,2)`, `(2,-5,-1)`, **ease=in_out** on 3 keys, a `pos` key) and a **scale** track on mast (`(1,0.94,1)` at t=0.4); events `sfx relay_clunk t=0`, `fx sparks t=0.2 fx=pylon_sparks`, `hit lamp_impact t=0.5 socket=light_origin damage=2`; fx recipe `pylon_sparks = spark color=#ffd34d color2=#ff7a1a count=18 life=0.4 speed=52 spread=30 gravity=55`; sidecar slot `#6E5A4E → rusted_iron` (`tileVoxels: 16`).

---

## 3. The import run — exact paths opened and their hashes

Scratch CWD `work/round3/loader_run/`, boot sequence identical to the game (`BlockRegistry.load` → `Atlas.bake` → `DesignBridge.loadAll`, `Main.java:178/463`). Probe: `scripts/round3/Round3LoaderProbe.java` → `work/round3/evidence/round3_probe_output.txt` (all numbers below are from that run).

```
model    …/loader_run/boxmodels/floodlight_pylon.json           sha256=3dc16c39f6cd1e24f229cad1e0a855887633df2fd3a5b9fee518c6dd88b46c9b  bytes=3893
sidecar  …/loader_run/boxmodels/materials/floodlight_pylon.json sha256=5db85fef410a1c61f2f829e40eb46d273dbe876f08e8b907ee86ad0a4576bfe3  bytes=386
texture  …/loader_run/textures/rusted_iron.png                  sha256=67e80585da09a0c5d24b35f8fef753a77c146adee5c12f33731f5f3f8ff8a101  bytes=304   (= Fixture B's PNG, byte-exact)
mattxt   …/loader_run/textures/materials.txt                    (classpath stem list + rusted_iron appended; a CWD list REPLACES the classpath list, Atlas.java:1428-1452)
glb      …/loader_run/boxmodels/floodlight_pylon.glb            sha256=2db7fdeae749ebffc5dfa910f9440ed97d724fa2bc464a23475a35c8960dcb5e  (GLB canary)
canary   …/loader_run/boxmodels/canary_vpm32.json               (B′ with voxPerMetre forced to 32)
```

Loader stdout confirms the CWD doors fired: `[designbridge] 1 strata.materials.v1 manifests loaded`; `key 'floodlight_pylon' present=true`; `modelAny('mach_floodlight_pylon') -> this CWD B-prime instance (via MODEL_ALIASES)`.

---

## 4. The ten questions, answered with labels

### Q1 — boxmodel JSON, GLB, or both? — **CONFIRMED: boxmodel JSON only; GLB is never read**

- The CWD discovery door lists `boxmodels/` and accepts files `endsWith(".json")` only (`DesignBridge.java:257-272`); the classpath fallback reads `/boxmodels/<key>.json` via `_manifest.txt` (`:367-394`).
- **Runtime canary:** the studio GLB was placed in `boxmodels/floodlight_pylon.glb` — no model key `floodlight_pylon.glb` exists after load, no parse error, no stderr line; `models loaded total = 262` unchanged by its presence.
- No glTF/GLB parser exists anywhere in the engine source (the only source hits for "glb" are LWJGL `glBind*` calls).

### Q2 — is `strata.materials.v1` discovered and read? where does the sidecar live, how does `rusted_iron` resolve? — **CONFIRMED, with one deploy trap**

- Sidecar discovery door: CWD directory listing of `boxmodels/materials/*.json` (`DesignBridge.java:415-424`); fallback to 15 hardcoded classpath stems only **if the CWD dir is empty** (`:425-436`). Manifest key = filename minus `.json`; it must **equal the model key** (`resolveMaterials`, `:815-819`: `materialManifests.get(model.key)`).
- **Deploy trap (new, runtime-proven):** once any CWD sidecar exists, the 15 classpath manifests are **shadowed** — this run loaded `materialManifests = {floodlight_pylon}` only (round-2 control run: 15 stems). A mod that drops one sidecar into a live install silently unbinds every shipped sidecar asset.
- `rusted_iron` resolution chain, all verified at runtime: sidecar slot `#6e5a4e → rusted_iron` → `Atlas.textureLayerAny("rusted_iron") = 493` → `MATERIAL_LAYERS` filled during `Atlas.bake` from `textures/materials.txt` (CWD-first, `Atlas.java:1428-1452`) → `textures/rusted_iron.png` loaded via `loadPngTile` (CWD-first, `:151-184`) → **the mast cuboid renders at atlas layer 493/493/493 = the Fixture B texture**. `atlas layers=506, pngTilesLoaded=80`.
- **Where the sidecar must be deployed:** `boxmodels/materials/<model-key>.json` in the game CWD (the classpath door is closed to new assets — stems are hardcoded). For machine blocks the model key **must be the block key** (see §5).

### Q3 — does an unbound color stay the exact authored color, or is it quantized to the 12-LUT and replaced by block art? — **CONTRADICTED: quantized + replaced**

- Runtime (B′ has three unbound colors):
  - `#7d7468` (not a LUT entry) → snapped to nearest LUT entry `cast_concrete_brut` → anchor block `cast_concrete_brut` id 231 → **`textures/poured_concrete_rebar.png`** atlas layers 295/295/295. The authored hex is quantized and the color never reaches the vertex stream as a color.
  - `#292f34` → LUT `titanium_silver` → `mag_rail_plate` id 188 → `cast_iron_plate.png` (layers 250); `#fff0a6` → LUT `lumen_white` (emissive, optic) → `spire_ceramic` id 125 → `spire_ceramic.png` (layers 167). For LUT-exact colors the hue survives but the texture is still substituted block art.
- Studio contract: boxmodel v1 carries colors only; per-vertex colour rendering is the stated intent (`designbridge.py:1477-1479`); the sidecar is the *optional* binding ("Bind by vertex colour", `studio/storage/textures.py:148-180`).
- **Net:** unbound ⇒ LUT-quantized block art (round-2 FIX 3 unchanged); bound ⇒ correct texture (this round proves the whole bound chain works end-to-end in the real game).

### Q4 — planar world-position UV projection at 16 voxels/tile, or per-face full-tile UV? — **CONTRADICTED: per-face full-tile UV**

- `appendFace` writes one fixed quad UV set `{0,1,1,0}/{0,0,1,1}` for every face regardless of face size in world units (`DesignBridge.java:1103-1104`).
- Runtime dump (B′): every vertex UV is exactly 0.0 or 1.0 at quad corners (probe prints the first 8 vertices). The base cube's 7-voxel (0.4375-block) face gets one **full** tile; the sidecar contract says `tileVoxels: 16, "One tile per block (16 voxels on a model)"` — i.e. the studio intent is a 7/16 crop of a tile for that face, and a 19-vox mast face should tile ~1.2×. The game squeezes/stretches exactly one tile over every face.
- Mesh stats: `appendModel vertices=120 floats=1560 floats/vertex=13.0 faces=20 (of 24 uncullable max)` — stride 13 floats / 52 B confirmed again (no change).

### Q5 — are sockets retained as bone-local voxel offsets; does `socketWorld` match DesignBridge at rest and under pose? — **CONTRADICTED: sockets are dropped; the game API never receives them**

- The file exports `power_in = base:(-3.5,0.5,0)` and `light_origin = lamp_head:(0,1.5,-2.5)`; after the real load, `m.sockets = []`, `m.socketBones = []`, `socketResolves(...)=false`, `socketWorld(...)=null` **at rest and under pose** (probe evaluated `flicker t=0.3` and passed the pose in — still null). `parseV1` never reads the `sockets` block (`DesignBridge.java:551-646`).
- Expected values under the round-2 FIX-1 semantics (pivot + offset×0.0625): `power_in = (0.28125, 0.03125, 0.5)+cell`, `light_origin = (0.5, 1.375, 0.34375)+cell` — these are the acceptance numbers for the fix; none can be produced by the current build.

### Q6 — are fx/sfx/hit events and parameters retained? are FX recipes loaded? how does the SFX bank reach the game? — **CONTRADICTED (events/fx dropped); the SFX bank has NO door into the game**

- The file exports 3 events with parameters (`sfx=relay_clunk`, `fx=pylon_sparks`, `hit socket=light_origin damage=2`) and 1 fx recipe. The `Model` class has **no fields** for events or fx (declared fields: `key name cuboids bones boneOrder sockets socketBones clips entityAnchored faces`); the clip parser reads `loop`+`keys` only (`DesignBridge.java:596-643`). Silent drop — zero warnings on stderr for any of it.
- FX recipes: dropped with the same silence. Studio contract: recipes are compiler-owned; "the game builds its own version from the same recipe" (`ui/js/52-vfx.js:22-24`) — but the game never receives the recipe.
- SFX bank: the studio exports a real bank (`floodlight_pylon_v1_sfx_bank.zip` = `relay_clunk.wav` + `sfx.json`, produced this round through the bank door). The game source contains **no reader** for `sfx.json` or bank zips (grep over `src/main/java`: zero hits). **The bank reaches the game only as a manual asset-wiring task; today it has no door.**

### Q7 — are units / voxPerMetre validated and applied? — **CONFIRMED: neither; the field is never read, conversion is hardcoded 1/16**

- Runtime canary: a second copy of B′ with `voxPerMetre` forced to **32** was loaded alongside (`canary_vpm32`); its parsed pivots are **identical** to B′'s (`mast` pivot `(0.5, 0.09375, 0.5)` in both) — the field has zero effect.
- Code: `V1_S = 0.0625` hardcoded (`DesignBridge.java:175`), applied in `parseV1` (`:566-578`); the JSON fields are never read. The studio cannot emit ≠16 today (`VOX_PER_METRE=16`, `designbridge.py:1473`), so this is latent-only — but unvalidated, exactly as round 2 recorded.

### Q8 — multi-axis Euler vs the Studio XYZ evaluator; ease=in_out; scale keys — **CONTRADICTED on all three**

- **Euler composition.** Game applies pose rotations extrinsically X→Y→Z (matrix `Rz·Ry·Rx`, `DesignBridge.java:1185-1220`); the studio/three.js 'XYZ' is `Rx·Ry·Rz` (`designbridge.py:1380-1389`). On B′'s multi-axis key `(-4,7,2)` applied to the `light_origin` offset `(0,1.5,-2.5)` vox: studio `(-0.35663, 1.32279, -2.57353)`, game `(-0.36263, 1.31010, -2.57918)`, **max|Δ| = 0.01269 vox = 0.00079 blocks** (sub-visual at this arm length; the round-2 corpus number for large rigs, up to ~28 vox, stands).
- **ease=in_out.** The parser drops `ease` (round-3 runtime: the key's ease never appears anywhere in the parsed clip), and `evalClip` is pure linear interpolation (`DesignBridge.java:675-715`). At `t=0.3` between the `t=0.2 (-4,7,2)` and `t=0.5 (2,-5,-1)` keys: game evaluates `(-2.0000, 3.0000, 1.0000)`° (linear f=1/3); the studio's in_out gives f=2/9 → `(-2.6667, 4.3333, 1.3333)`° — **divergence up to 1.333° on a single key**, visible as wrong timing weight on any eased rig.
- **Scale keys.** The file's mast track is scale-only (`(1,0.94,1)` at t=0.4). After parse, the mast track exists but every key is `rot=(0,0,0) pos=(0,0,0)` — the scale data is gone and the track is a no-op (`Track` has no scale storage; `parseV1:607-611` reads `t/bone/rot/pos` only).

### Q9 — does the model ground correctly on a fractional 5/8 terrain column? — **CONTRADICTED: it floats by the fractional remainder**

- Runtime: `appendModel` anchored B′'s base at exactly integer cell Y (measured `64.00000` in the probe's mesh dump; `Renderer.java:2712-2716` passes integer cell coords on the kit path).
- The fractional-surface math exists but is applied only to plants/flat quads: `Mesher.groundDrop = -(1 − fracSteps/8)` (`Mesher.java:269-282`); for `fracSteps=5` the surface sits `0.375` blocks below the cell base, so a kit model on a 5/8 column floats with a **0.375-block base gap**.
- **In-game visual proof (this round's capture, §5):** the injected pylon stands on a `cedar_canopy_plate` (thin kit block, id 169) and the capture shows the plinth visibly floating above the plate's actual surface — the same anchoring defect, caught on camera.

### Q10 — Studio GLB vs CLI GLB — **mechanism CONFIRMED (reproduced); the two original hashes NOT TESTED (files absent)**

- Reproduction on B′ (same source DSL, same compiler): Studio-door GLB `2db7fdea…` ≠ CLI GLB `8ebcd850…`. Byte-level comparison (`work/round3/evidence/glb_compare.txt`):
  - The **binary chunks are identical** (vertex/index data SHA `781a00b8…`, 5056 B) and the animation sets match.
  - The **only** difference is nested-bone node translations: the CLI (`export_glb`, `designbridge.py:1207-1377`) writes each bone's pivot **absolute** (`lamp_head = [0, 20.5, 0]`); the studio door rewrites them **parent-relative** on the way out (`fix_glb_child_pivots`, `studio/storage/compile_bridge.py:274-328`: `studio_t = cli_t − parent_t` → `[0, 19.0, 0]`), because glTF composes a child's transform on top of its parent's.
  - Verified arithmetically: `studio [0,19,0] == cli [0,20.5,0] − parent(mast) [0,1.5,0]`.
- **Conclusion for the round's two hashes:** they differ by exactly this repair pass (and nothing else, on this evidence). Which one is "right" depends on the consumer: the studio GLB is correct in glTF consumers; the CLI GLB's nested bones are displaced by their parent's pivot. The engine-native `.boxmodel.json` is absolute throughout and **byte-identical across both doors** (`3dc16c39…`), so the game is unaffected by this divergence — it never reads GLB (Q1).

---

## 5. NEW ROOT CAUSE FOUND THIS ROUND — machines render by **exact key**; `MODEL_ALIASES` never applies on the render path

This is the round's material discovery, runtime-proven three independent ways:

1. **Code.** The machine/kit render path resolves models with `appendModel(buf, key, …)` whose first act is `models.get(key)` — an **exact-map lookup** with a silent `return 0` on miss (`DesignBridge.java:942-944`). The call sites pass the raw block key: `Blocks.key(blockId)` (`Renderer.java:2412,2670` machine mesh path; `Renderer.java:2695,2716` kit path via `kitModelKey`, `:2725-2748`). `MODEL_ALIASES` is only followed by `modelAny()` — whose callers are `AssetValidator`, `PaperDollRenderer`, `HandRenderer` (grep over engine) — **never** the machine/kit render path.
2. **Headless runtime proof** (`KeyCheck`/`KeyCheck2` probes):
   ```
   appendModel('floodlight_pylon')         = 120 verts   models.containsKey=true
   appendModel('mach_floodlight_pylon')    =   0 verts   models.containsKey=false   modelAny!=null=true   <- INVISIBLE
   appendModel('mach_hv_relay_transformer')=   0 verts   models.containsKey=false   modelAny!=null=true   <- INVISIBLE
   appendModel('untitled_model_f942')      =1224 verts   (the rig the transformer alias points at)
   Blocks.key(206) = mach_floodlight_pylon ; Blocks.key(205) = mach_hv_relay_transformer
   ```
   Both v5.9.1 alias entries are affected. The v5.9.1 comment — "keys with a MODEL_ALIASES fallback never get a placeholder - modelAny() resolves them to the shipped bespoke rig instead" (`DesignBridge.java:347-349`) — is **true for the placeholder suppression but false for rendering**: because the placeholder is suppressed *and* the alias is not followed at draw time, **the shipped `mach_floodlight_pylon` (id 206) and `mach_hv_relay_transformer` (id 205) blocks render nothing at all in the current game.** (The 13 placeholder rigs render because placeholders are keyed exactly.)
3. **In-game A/B proof.** The pylon block was injected into the saved world (chunk blob edit — game data only) and two real boots were run from the same save, same camera (pitch/yaw 0), differing **only** in whether the fixture was deployed as `boxmodels/floodlight_pylon.json` (studio asset key) or `boxmodels/mach_floodlight_pylon.json` (block key):
   - without the block-key file: the pylon block exists, the electrical grid knows it (`known cell -3,82,-3 block=206 (Floodlight Pylon) … isGridCellNow=true`), but the screenshot shows nothing;
   - with the block-key file: the world shot gains **2,695 pixels forming a coherent 56×148-px vertical structure** at x 513-569 / y 276-424 (pixel diff of the two shots), and an independent vision check of the zoomed capture reads back the model part-for-part: *"wide dark boxy head … long narrow vertical column, dark reddish-brown / rust-coloured [mast] … wide, flat dark block at the bottom [plinth]"* — i.e. **B′ rendering in-game, with the mast wearing the `rusted_iron` sidecar texture** (the bound-color chain of Q2 working in the live game), the head in `titanium_silver` block art, the plinth in concrete block art. The capture also shows the base floating above the thin support plate (Q9).
   - Full GLGate run with B′ loaded through the real boot: **17 passed, 0 failed, GL debug errors 0** (`glgate_run4.log`) — loading the fixture breaks nothing.

**Deployment contract that makes a studio export render as a machine (zero code change):**
`<export>.boxmodel.json` → `boxmodels/<BLOCK-KEY>.json` (e.g. `mach_floodlight_pylon.json`), sidecar → `boxmodels/materials/<BLOCK-KEY>.json`, texture PNG → `textures/<name>.png` **and** the stem added to `textures/materials.txt` (CWD list replaces the classpath list — include the full classpath stem list plus the new stem). This is exactly how B′ was made to render this round, and it is also the smallest immediate repair for the two invisible shipped machines.

---

## 6. Smallest patch proposal (ordered; none applied this round)

| # | Change | Size | Why smallest | Risk |
| --- | --- | --- | --- | --- |
| **R3-P0** | **Deploy-time key fix (no code):** rename deployed machine boxmodels to their block keys — `boxmodels/mach_floodlight_pylon.json` + `boxmodels/mach_hv_relay_transformer.json` (+ sidecars under the same keys). Add `rusted_iron` (and any new texture stems) to `textures/materials.txt`. | 0 lines | Pure deployment; proven this round by the A/B capture; makes both invisible machines render today | Lowest — no engine behavior changes for any existing exact-key model (the CWD files win per `DesignBridge.java:264-272,386`) |
| **R3-P1** | **Alias fallback at the draw call:** in `appendModel`, on exact-key miss try `MODEL_ALIASES.get(key)` before returning 0 (≈3 lines, `DesignBridge.java:942-944`); or resolve once at the two `Renderer` call sites via `modelAny`. | ≈3 lines | Fixes the whole alias class (both machines, any future asset) at the single choke point both render paths already share | Low — exact keys keep winning; only currently-invisible models change; guard with the existing `MODEL_ALIASES` map so nothing else moves |
| **R3-P2** | Warn (one stderr line) when a kit/machine block id resolves to no model — the silent-0 defect class this round exposed. | ≈6 lines | Makes the next invisible machine a log line instead of a bug hunt | Negligible |
| R3-P3 | Sidecar shadowing: when the CWD `boxmodels/materials/` dir is non-empty, **merge** classpath manifests instead of replacing them (load classpath stems whose keys are absent). | ≈8 lines | The current replace-semantics silently unbinds 15 shipped assets for any mod that drops one sidecar file | Low — additive only |
| R3-P4 | Round-2 FIX 1–5 unchanged and still the plan for sockets/events/fx parse, exact-color rendering, Euler order, and fractional ground sink — B′ now provides the acceptance fixtures for all of them (socket world positions in §4-Q5; ease/scale drop evidence in §4-Q8; 5/8-column gap in §4-Q9). | — | — | — |

**Test plan:** (T1) key-resolution unit probe asserting `appendModel("mach_floodlight_pylon") > 0` after R3-P1 (the `KeyCheck2` harness is the template); (T2) A/B screenshot pair — the `world_nokey_R5.png` vs `world_withkey_R6.png` diff method, promoted into a scripted gate (pixel-diff must contain the model's footprint); (T3) Fixture A legacy suite stays green (re-verified this round); (T4) GLB door-parity check (studio vs CLI GLB differ only in node translations; BIN chunk hash equal) as a studio-side self-test.

**Rollback:** R3-P0 is a file rename (delete the renamed copies); R3-P1/P2/P3 are isolated one-commit changes on the round-2 FIX-0 baseline, each independently revertible.

---

## 7. Compatibility constraints honored this round

Vertex stride 13 floats / 52 B untouched (re-measured: 13.0 floats/vertex on B′). No shader, lighting, culling, vertex-stride, graphics-setting or performance change. The engine tree is byte-untouched (all new files in `scripts/round3/`, `work/round3/`; scratch CWDs only). Fixture A retained as a separate legacy regression test (hash intact, round-2 probe numbers reproduced exactly). The studio source bundle was used read-only; its exports were never hand-edited (the one attempted PNG import was rejected by the studio's own name-clash guard, and the seed asset's door export was used instead).

## 8. Open items (blocking nothing above)

1. The DesignBridge agent should deliver the actual Fixture B bytes (JSON, sidecar, both GLBs) or re-export them; every hash in §1 is ready to verify them on arrival, and the B′ probe chain (`Round3LoaderProbe` accepts any CWD `boxmodels/` content) is fixture-agnostic for the re-run.
2. `commit c2476a2` remains unverifiable here; the studio-side VCS id of the B′ reconstruction is `20261207-054920-2c0b40-fbae`.
3. Q10's two original GLB hashes: NOT TESTED at byte level (files absent) — the mechanism that separates them is, however, reproduced and proven on B′.
4. The emissive lens face (`#fff0a6`, LUT `lumen_white`, emissive) reads dark in the current capture; whether the kit path drops the emissive term or the cell was unrelit at shot time is unresolved — worth one follow-up probe before touching anything (candidate: the relight backlog, `relightQ=1488` in the perf log).
