# STRATA — CHANGELOG

## STRATA-1.0.2 — UI FIX ROUND (2026-12-17)

User verbatim requests driving this round:
- "全力修复 UI 使其正常工作" (Phase 2 UI & rendering repairs — magenta fallback,
  collapsed recipe list, wrapping tabs, broken paperdoll projection).
- "WHY DID YOU STOP?? CONtinue to finsih everything" (finish the entire task
  list in one pass, no pauses).
- "那个zip file 在哪里？ 为什么你还没 attach it there? 我不会找那个。
  the latest version of the 游戏。" (ship the latest build as one clearly
  linked zip.)

### Fixed — UI & rendering (Phase 2)

1. **Magenta (#FF00FF) fallback eliminated.** `KitStyle.rgba()` returns a
   `CLEAR` constant for `"transparent"` / `"none"` before the magenta sentinel
   path; the KitApp button painter gates the chamfer pass on the same
   transparency law as containers; the missing `oxidizedBrass` color token
   (`#B89B5E`) is defined in `ui_theme.json` so armor.json references resolve.
2. **Recipe list collapse fixed.** `KitLayout.placeChildren` no longer flex-
   shrinks children of a `"scroll-area"`, so content keeps its full height and
   `scrollMax > 0`; `crafting.json` rows are 58 px with a 6 px gap inside the
   inner scroll-area, keeping the 40 px icon slots intact.
3. **Nested scroll clipping.** `KitApp.paintTree`/`paintOffset` +
   `KitDraw.pushClip`: each scroll-area pushes its own screen-space clip
   (intersected with the active clip), offsets by `scrollY`, and renders a
   scrollbar. The paperdoll rect is intersected with the active clip before
   the 3D sub-viewport takes over, so the doll can never paint outside the
   scroll viewport.
4. **Pause menu uniformity + tab wrapping.** `pause.json` per-button size
   overrides removed; the `menu-btn` style carries the uniform 340 x 44 hit
   box. The `tab` style sets `letterSpacing: 0` and `KitLayout.reflow` skips
   `wrapText` for tab/button/chip so F1-F5 labels never wrap mid-label.
5. **True 3D paperdoll sub-viewport.** `KitApp.paintPaperDoll` flushes the
   KitDraw batch, converts `armor.dollArea` to lower-left GL coordinates,
   gives the handle its own viewport + scissor (depth + back-face culling,
   clear-depth only) and resumes the batch via `draw.resumeAfterExternalDraw()`.
   `PaperDollRenderer` keeps a fixed 4-slot Model cache instead of rebuilding
   attachment maps every frame (zero per-frame heap allocation law held).
6. **STRATA spec compliance.** armor.json pending-ruling placeholder removed
   ("MODULAR VS MK-LADDER RULING PENDING" deleted; weapon socket section now
   states the canon "3-SOCKET MODULAR WEAPON LOADOUT (HEAD / CAPACITOR /
   RELIC)"). Character screen prints Poise as flat points (no trailing `%`).
   The boss bar and save-status chip are hidden while a production KitApp
   screen is up (`!KitApp.active()`), and the modal veil deepened to 0.84
   alpha (live workspace keeps the 0.62 see-through veil).

### Fixed — regression & platform stability

7. **r18/w5 2-piece set bonus check.** The check now fills TWO DISTINCT slots
   (registry order is not slot-ordered; two same-slot pieces replace each
   other), and `ArmorRegistry.scanKeys()` sorts the scanned file names so
   runtime item ids are identical on every filesystem (ext4 hash order vs
   NTFS alphabetical used to disagree; NTFS order was kept as canon, so
   Windows saves are unaffected).
8. **Regression status: HeadlessTest 1931 passed / 0 failed** (up from 1930/1).
   `R16Checks.java` F1-F5 tab label and `paperdoll`/`armor.dollArea` hooks
   pass unmodified.

### Version mechanics

- `BootProbe.BUILD_STAMP`, both self-healing launchers and the shipped
  `.build-stamp` are bumped to `STRATA-1.0.2` in lockstep, so the fast path
  boots without triggering a rebuild on JRE-only machines.

## 2026-12-19 — WORK ORDER 2: GAMEPLAY & FEEL (WO2)
- SHARED LEDGER installed (ledger/): ledger.json + contracts SEAM-A/SEAM-W/CLIP-ALIAS + append-only messages + evidence/STRATA-ENGINE/<gate>.
- SEAM-A closed by measurement: 301 authored ease keys resolve on the strata.ease/1 vocabulary, 0 latched-unknown tokens (the linear fallback is dead for the shipped corpus).
- G-C1 (SEAM-W): the three canon heads (cutter_blade/arc_pike/breaker_maul) are FSM families with canon windows (450/550/750 ms, cancel 315/385/525, maul 2.0x poise) + charged defs; a held head swings through the FSM and drives the TP body into the def clip; family weapons draw their held rigs at the live hand socket; the sweep capsule is measured from the exported rig documents (bladeExtentInto) and validated against the authored geometry — the code carries no reach constant.
- §3 pin: dodge i-frames are the ms-exact canon [100,300) sub-window (was 6 whole ticks from t=0, tail ~350 ms). Captures before/after: 5,3,1,0 → 0,1,1,0.
- §4 feedback: dodge/roll/backstep camera moments wired at the executor hook (trauma +0.10/+0.14, FOV +7.0 measured in capture); poise break +0.62/-9.0/150 ms; jump +0.05. Parry/land channels pre-existing (R18 W4), cited.
- §5 SFX: the six delivered bank recipes (swing_slash/thrust_whoosh/maul_thud/parry_clang/shot_crack/dodge_whoosh) are real synth cases; CueBank repointed; three previously-unbound rig voices (clang/thud/crack) now resolve; r18/w2 zero-blip parity holds.
- Assets: head-mapped vanguard_base_rig v6 ingested (24 clips, pack bone, 9 sockets — superset verified); materials sidecar + stem registered; 6 vanguard textures baked (34→40 stems).
- HeadlessTest: +21 wo2/* checks, series 1973/1, 1974/0, 1974/0 (single fail = the known G1.3 host straddle, R9: budget untouched).
- BLOCKED (honest): kit-buffer fix (Order 1 §3, needs a renderer wave), eco-drops (SEAM-4 producer data), §8-§11 follow-up wave — ledger message 0004.
