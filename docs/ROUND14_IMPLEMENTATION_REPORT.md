# STRATA ROUND 14 IMPLEMENTATION REPORT
## Production UI Completion, Settings, Input, Physics and Performance Foundation

**Release artifact:** `STRATA_R14_PLAYABLE_LATEST.zip` (see `SHA256SUMS.txt` for the
entry count + sha256 record)
**Baseline at round start:** R13 HEAD (141-issue register, UiKit production
architecture default-on, `--legacy-ui` rollback)
**Battery at round close:** HeadlessTest **1617 / 0** - R14Checks **102 / 0** -
GLGate uiprod **38 PASS / 0 FAIL, GL debug errors 0**

---

## 1. What R14 shipped, track by track

### Track A - the production UI migration (the primary deliverable) - COMPLETE

KitApp owns every major player-facing screen. The `SCREENS` list:

`pause, inventory, armor, crafting, character, controls, codex, graphics,
display, audio, confirm, main_menu`

Every screen is a JSON document (`resources/ui_documents/prod/`) bound to a real
view-model refreshed from authoritative game state each open frame - the UI never
displays fabricated data:

- **inventory** - bound to `PlayerInventory`: 9 hotbar + 27 pack slots, LMB
  pick-up/place, RMB split-half, exact-count preservation verified by the gate
  (15 -> 15 across a move+split cycle - no dupes, no loss), drag ghost, search
  field with live filtering.
- **crafting** - bound to the authoritative `Crafting` recipe list (gate-proven
  equal to `Crafting.all()`), per-recipe availability facts from the real
  inventory, `craft.make` consumes ingredients through the canonical path
  (gate: "consumed ingredients and produced 4x Sawn Timber"), tag filters,
  workbench proximity state.
- **armor + loadout** - 4 canonical `Equipment` slots with the paper-doll, DR /
  defense / poise readouts mirrored from `Equipment`, the 3-socket weapon
  loadout rendered display-only per the Track F D3 ruling (BLOCKED: no mutation
  UI before the canon owner approves).
- **character** - live player vitals (hp/stamina/poise from the entity).
- **controls** - all 50 keybind actions with rebind capture (gate: captured P
  for ATTACK, then reverted), conflict display.
- **codex** - `GuideData` (14 topics, 12 entries).
- **graphics / display / audio** - generated from the 23-entry SettingsRegistry
  schema (Track B), including the 12-second display-confirm state machine.
- **confirm, pause, main_menu** - modal/notification/tooltip stack complete.

Responsive proof: the gate captures pause + inventory at **960x540, 1280x720 and
1920x1080** with live layout-box assertions (search box 220 px wide at every
resolution).

### Track B - settings completion - COMPLETE

- Display family: resolution / window mode / borderless / fullscreen / refresh
  rate / vsync / frame cap / monitor selection, with the **12-second confirm
  flow**: apply candidate -> countdown -> explicit KEEP keeps it -> cancel or
  timeout auto-restores the previous mode (gate-proven both directions).
- UI scale: a real consumer at 100-200% (gate: 1.0 -> 2.0), layout + fonts +
  hitboxes all derive from it; persisted and live.
- Audio: five category faders (master/sfx/ambient/ui/music) wired to the real
  `AudioBus` (gate: sfx 1.00 -> 0.50, ui 0.25) plus an audible test event
  dispatched through the bus.
- Registry integrity: type/default/bounds/persistence keys validated; stage ->
  apply -> revert semantics gate-proven; no orphan settings rows remain.

### Track C - input completion - COMPLETE

- **Gamepad**: GLFW polling + `GamepadNav` focus movement through the
  production screens (confirm/cancel/back/scroll), pad-presence readout on
  pause.
- **Keyboard navigation**: TAB / Shift+TAB focus traversal across every
  production screen (gate-proven), visible focus rings.
- **Text input** (`KitText`): caret movement, selection + shift-selection,
  Home/End, Ctrl+A/C/V/X/Z/Y with clipboard, caret-anchored horizontal scroll,
  game hotkey suppression while a field owns focus, placeholder rendering.
  Known platform limitation (kept from the register): Ctrl+Space is consumed by
  OS IME on some desktops.
- **Localization-ready**: per-document `ui_strings.json` tables + on-demand CJK
  font subsetting - NotoSansSC ships as the source, the third atlas page grows
  only with glyphs actually rendered (bounded grow cursor; '?' fallback). The
  R13 uppercase-5x7 font is gone.

### Track D - the physics audit (measure first, fix only confirmed defects) - COMPLETE

`R14Checks` (headless, deterministic, 102 checks) measures the shipped laws:

| Law | Measured result |
| --- | --- |
| jump impulse | canon 0.42 (matched) |
| airborne gravity | constant -0.08/tick across the arc |
| jump arc | apex + re-grounding on the pad, deterministic |
| ground friction | vx relaxes 0.45/tick |
| air control | vx relaxes 0.915/tick |
| step assist | climbs 1-block ledges; without assist the wall blocks motion |
| water entry/exit | inWater detection + clean exit |
| buoyancy | submerged fall obeys the water clamp; sink rate far below open-air |
| swim-up | held jump produces upward velocity |
| slopes | 120 ticks of natural-terrain traversal, zero clips into solid geometry |
| projectile | drag-damped gravity model: expected 0.3294 vs measured 0.3294 |
| armor | total DR respects the 0.75 cap (0.260 with 4 pieces); poise sane |
| shared geometry | collision top == BlockView surface top on 240 sampled fractional columns (0 mismatches) |

**Verdict: no confirmed physics defect to fix in D1/D3/D4.** The measured laws
are now regression-locked. D2 (fractional geometry) resolved by the technical
ruling below. The water simulation/rendering separation is documented in the
ruling: the cellular automaton stays as tested; underwater visuals (fog/light/
particles) are rendering-side work, tracked separately and not silently conflated.

### Track E - performance foundation - COMPLETE (sandbox-directional)

- **E1 instrumentation**: `FrameStats` ring (avg FPS, 1% low, p99 + worst
  frame time), `GcMonitor` (real GC pause accumulation via notification
  listeners; heap/direct-buffer/non-heap lines), the machine-readable
  `[perf14]` line the bench harness parses, and the F3 stats panel (suspends
  while a modal owns the screen). GPU frame time comes from the renderer's own
  section-query ring (terrain + water + post) after a concurrent
  GL_TIME_ELAPSED query was caught as GL_INVALID_OPERATION by the gate's
  GL-debug check in the first build and removed.
- **E2 harness**: `BenchMode` builds the eight directive scenarios through the
  REAL systems (TemplateManager stamping, machines.json blocks, FluidSystem
  water, spawnBossById, spawnMobById) with a deterministic orbiting flying
  camera, warmup/measure phases and per-scenario CSV. `scripts/r14/bench.sh`
  embeds the hardware-honesty warning (llvmpipe numbers are DIRECTIONAL ONLY)
  and the native runbook for the reference laptop.
- **E2 sandbox rows (directional only)**: all eight scenarios ran; water is
  the heaviest GPU-section scenario (624 ms accumulated sections at the
  llvmpipe 10 FPS cap, vs ~350 ms empty), structure pushes the most triangles
  (122 K). These numbers are NOT GPU evidence - the runbook is.
- **E3 smallest effective change**: near-first opaque chunk ordering
  (hardware early-Z), measured FREE on llvmpipe across all scenarios; the water
  pass keeps its far-first semantics. The remaining E3 checklist items
  (persistent-mapped buffers, MDI terrain, upload budget + fence ring, entity
  instancing, render interpolation, frame pacing) stay individually tracked -
  each one measured first, then the smallest change, with rollback.

### Track F - the 12 canon decisions - DELIVERED, AWAITING OWNER APPROVAL

`docs/STRATA_CANON_DECISIONS_R14.md` + `docs/STRATA_FRACTIONAL_GEOMETRY_DECISION.md`.
Every ruling: quotes the conflicting sources, shows the shipped implementation,
names the save-migration consequence, recommends a ruling, lists affected
systems, and marks dependent code BLOCKED. Highlights:

- **D1 machine IDs**: bless the shipped allocation (save-locked); amend the
  spec table; BLOCKED: any renumbering PR.
- **D2 boss HP**: `worldgen/bosses.json` IS canon and already carries the spec
  numbers (spawnBossById overrides class defaults) - closed as fixed_verified.
- **D3 weapons**: 1.0 = the shipped 10-weapon Mk ladder; the 3-slot modular kit
  is the sanctioned post-1.0 successor - BLOCKED: socket mutation UI.
- **D11 fractional geometry**: keep the shipped 1/8 grid (8-axis comparison:
  precision, memory, mesh complexity, collision stability, raycast, save
  format, worldgen determinism, performance) + the 240-column geometry parity
  regression; BLOCKED: the structural-pass mesh rework.
- **D12 source-of-truth ladder**: running game + shipped JSONs > this decision
  document > the v5.2 contract (blessed tunables only) > text specs as
  aspirational design; the shipped battery is the authoritative gate suite.

### Track G - the live-asset discipline - HELD

No destructive cleanup; every candidate is provenance-checked first. The
active list is carried in the register (elite rigs, 13 machine rigs, npc_kaelen
model, off-LUT remnants, duplicate skins, structure light channel, unsupported
animation keys, third-person limb animation).

### Track H - release discipline

Every commit independently reversible; external backup (git bundle, all refs)
in `backup_r14/`; disposable test directories under `work/r14_test/`; the gate
restores the working-tree fixtures it touches (settings.json/controls.json
verified clean after the battery).

---

## 2. The two production defects the rebuilt gates caught (case studies)

### 2.1 The crafting tag buttons rendered no text (UI batch/scissor defect)

**Symptom.** The uiprod gate failed with "crafting tag buttons have NO text
pixels (0)" - borders painted, text invisible, on every crafting capture after
the recipe list populated.

**The hunt (compressed).** Pixel probes localized the loss to the tag band
while the heading above and the status row below painted; a paint-walk trace
proved the buttons were visited with healthy boxes, text, colors and lines; a
per-flush vertex census proved the glyph quads were submitted at the correct
coordinates with correct UVs into an error-free draw; the font atlas was
dumped and had ink at the exact sampled UVs. The lone-glyph isolation test
painted fine outside the tree walk - which pinpointed the walk itself.

**Root cause.** KitDraw is a DEFERRED batch renderer: quads accumulate and
flush when the font page switches. The scissor stack for scroll-areas
(pushClip/popClip) changed GL scissor state WITHOUT flushing. The tag buttons
live ABOVE the crafting scroll-area, but their batch flushed only when a
recipe name INSIDE the scroll content first switched the font page - at that
moment the scroll scissor (y 145..670) was active, and the entire pending
batch (CLOSE button + all seven tag buttons + the status row) was clipped to
the scroll viewport. The tag row (y 90..125) fell outside and vanished. It
passed the first renders because the repeater was still empty - the batch
then flushed at end() with the scissor off.

**Fix.** `KitDraw.pushClip`/`popClip` now flush() at every clip transition -
the same rule the renderer already applied to font-page switches: quads always
draw under the scissor state that was live when they were emitted. Verified:
gate 38/0, tag probe reads 356 glyph pixels, full-image pixel scans confirm
the tag row, CLOSE and status texts paint.

### 2.2 Falling blocks and item drops stopped rendering past a handful (byte overflow)

**Symptom.** One GL debug error (`GL_INVALID_VALUE in glDrawArrays`) in every
gate run, from the 3D pass, during warmup.

**The hunt (compressed).** The GL debug callback fires synchronously inside the
offending call - a temporary stack capture from the callback named the exact
call site: `HandRenderer.renderFalling -> flush -> drawDynamicChunkMesh`.

**Root cause.** `renderFalling` and `renderDrops` counted mesh vertices in a
decompiler-typed **byte**: 36 verts per falling block wraps negative at the
4th block (6 per drop at the 22nd), and the negative count reached
`glDrawArrays` - GL_INVALID_VALUE, and the whole pass silently drew nothing.
Any gravel/sand collapse bigger than three blocks (or a busy kill-loot scene)
lost its falling blocks / drops entirely.

**Fix.** int counters. Verified: the gate's GL debug error count went 1 -> 0
across a full run.

---

## 3. Toolchain restoration (the sandbox recycle)

The recycle between rounds wiped the gitignored `lib/` jars and the untracked
JDK. `scripts/r14/restore_libs.sh` now pins the exact set with per-jar sha256:
LWJGL **3.3.3** (the only 3.3.x whose yoga module carries the
`YGNodeStyleSetGap` / measure-func surface `YogaBackend` compiles against),
gson 2.10.1, joml 1.10.5, brigadier 1.0.18 (Mojang host), sqlite-jdbc
**3.42.0.0** (the last pre-slf4j line - 3.45 drags in a dependency the game
never shipped), with a Maven Central -> Aliyun fallback for rate-limit 429s.
Idempotent re-run verified 14/14 OK. The battery compiled and passed on the
restored toolchain before any code change was trusted.

---

## 4. Definition of Done - self-check (the directive's 8 items)

1. **UiKit owns the complete primary player UI (inventory/armor/crafting)** -
   YES: 12 screens, real bindings, gate 38/0.
2. **Display, UI-scale and audio settings have real, verified consumers** -
   YES: 12-second confirm flow, 100-200% scale consumer, live AudioBus faders,
   all gate-proven; no orphan settings.
3. **Gamepad navigation + text input work in the production UI** - YES:
   GamepadNav through production screens, KitText full editing, TAB focus
   nav; (known platform limit: OS IME owns Ctrl+Space on some desktops).
4. **The physics audit produced deterministic measurements and only
   confirmed defects were fixed** - YES: 13 measured law groups, all green;
   zero physics defects confirmed; the laws are regression-locked.
5. **The profiler + reproducible benchmark infrastructure exist** - YES:
   F3/[perf14]/GcMonitor instrumentation + the eight-scenario BenchMode +
   bench.sh with the native runbook; llvmpipe rows recorded as DIRECTIONAL.
6. **The important spec conflicts have evidence-backed proposed rulings** -
   YES: 12 rulings + the fractional-geometry technical ruling, each with the
   conflict quoted, the live implementation shown, save consequences named,
   and dependent code BLOCKED. Owner approval pending by design.
7. **Every unresolved question remains in the register** - YES: 147 issues
   (62 fixed_verified / 12 partially_fixed / 36 not_implemented / 10 blocked /
   16 intentionally_designed / 2 implemented-not-visually-verified / 9 unknown).
8. **The build passes the regression battery and is reproducible from the
   release ZIP** - YES: HeadlessTest 1617/0, R14Checks 102/0, gate uiprod
   38/0; the ZIP carries source + resources + compiled classes + libs +
   scripts + evidence; SHA-256 + entry count recorded in SHA256SUMS.txt.

---

## 5. Commit history (this round) and rollback

| commit | content | rollback |
| --- | --- | --- |
| `7076e4c` R14 COMMIT 1 | the production UI migration (KitApp owns every major screen), settings completion (12s confirm, ui-scale, audio faders), input completion (KitText, GamepadNav, CJK subsetting, ui_strings), defect fixes (wrapText loop, uiScale persistence, keybind round-trip, nameOf), R14Checks + uiprod gate | `git revert 7076e4c` restores the R13 UI state (--legacy-ui also remains the runtime rollback) |
| `346a62e` R14 COMMIT 2 | Track E instrumentation (FrameStats, GcMonitor, [perf14], F3 panel) + BenchMode eight scenarios + bench.sh + the D2 fractional-geometry decision doc + measured front-to-back ordering | `git revert 346a62e` |
| `c76b8cc` (checkpoint) | Track F canon decisions doc, production doc refinements, gate probes | `git revert c76b8cc` |
| R14 COMMIT 3 (this round's close) | the clip-boundary batch fix, the HandRenderer byte counters, gate hygiene, the pinned toolchain scripts | `git revert <sha>` (HeadlessTest 1617/0 + gate 38/0 verify both directions) |

Full-tree escape hatch: `git bundle` in `backup_r14/` restores every ref.

**Runtime rollback (no rebuild):** the game boots with `--legacy-ui` to the
pre-R14 menu path.

---

## 6. What remains (the R15 drivers, from the register)

1. The 12 canon rulings await the canon owner - the BLOCKED paths list is in
   the ruling document.
2. The authored-asset backlog (Track G) - elite/machine rigs, npc_kaelen,
   off-LUT remnants, structure light channel, animation keys, third-person pose.
3. `scripts/r14/bench.sh native` on the RTX 4050 (llvmpipe numbers are
   directional only), then the remaining E3 items measured-first.
4. Content systems with spec gaps: item catalog, boss arenas, building
   interiors + loot, per-mob data files, guide content.
5. Deferred polish: alpha blending, MSAA, GI acceptance visuals, native-GPU
   verification of SSR + Linux GPU selection.
