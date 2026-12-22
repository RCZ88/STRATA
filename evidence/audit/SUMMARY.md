# STRATA FORENSIC AUDIT — SUMMARY
Read-only round. Every claim below carries a pointer into `evidence/audit/` (section
files A-G + `ledger.json` + `raw/`). Nothing was edited; every uncommitted file
preserved (before 2608 untracked + 149 modified -> after 2709 + 149, 0 lost).

## The one-sentence situation
The game you are running IS the tree we audited (zip sha256 `e5b89abf...` ==
disk, byte-proven), its battery really is 2253/0 x3 — and it still glitches because
four of the operator-facing complaints live OUTSIDE the battery's coverage: a native
shutdown crash every session, a resolver that can only ever show 92 icons, real
CPU/GC pressure the gates never measure, and an IME layer that eats Ctrl+Space.

## Four-gate table (AUTHORED -> IMPORTED -> SHIPPED -> VISIBLE)
| Subsystem | A | I | S | V | Where it dies |
|---|---|---|---|---|---|
| History/round SHAs (61a7c25, f2cef56, 0154534, cbb8917, f1e2e7f) | - | - | - | - | SHAs absent; R15-R23 NEVER COMMITTED (A2) |
| Release zip R23 | Y | Y | Y | Y | no .build-stamp -> force recompile on 1st launch (A5) |
| RTX path | Y | Y | Y | N/R | nothing blocks it in code; Linux launcher sets no PRIME vars (B6) |
| Battery 2253/0 x3 | Y | Y | Y | Y | reproducible — but see perf row |
| Perf/lag | Y | Y | Y | FAIL | 10% GC wall, 170 ms pauses, per-tick alloc, 16 MB GI uploads (C5/C6/C7) |
| Ctrl+Space | Y | Y | Y | PASS | dies ABOVE the app (desktop IME; fcitx5 unguarded) (D4/D6) |
| Icons | Y | Y | Y | FAIL | resolver shows 92/410 keys; block+egg cards blank (E3/E6) |
| Animation/weapon bridge | Y | Y | Y | PASS | minor: 2 rigs reference nonexistent bone 'arm_r' (F3) |
| VFX banks | Y(engine) | Y | Y | PARTIAL | studio banks FAILED TO EXPORT; recipe lane unconsumed (F6) |
| SFX banks | Y(engine) | Y | Y | PARTIAL | WAV banks not in the bundle; cues resolve 29/29; audible=NOT_RUN (F7) |
| Trees/structures | Y | Y | Y | PASS* | *as ENGINE STAND-INs — zero studio exports; W8 says so at boot (G1) |
| Flora drops (§10 handoff) | SPEC | N | N | N | flora_drops.json absent; no consumer (G2) |
| Textures | Y | Y | Y | PASS | 1 unbound PNG; 10 rt3 sidecar/blocks.json disagreements (G3) |
| Machines/NPCs/armor | partial | partial | partial | partial | 13 machines MISSING MODEL; 16 entity keys warn-rig; armor icon-only (G5) |
| **Shutdown crash (NEW)** | Y | Y | Y | **FAIL** | libstrata_rml.so SIGSEGV/SIGABRT at exit, 9/9 sessions |

## Top 10 reasons the game is broken (ranked by player impact)
1. **It crashes on exit, every session** — native crash in `libstrata_rml.so`
   (Rml::Element::GetAddress teardown) after every RmlUi-hosted session; exit 134,
   9/9 reproductions this audit (`raw/hs_err_during_audit/`). No gate ever exits the
   real loop, so every round reported PASS while the player sees a crash.
2. **Icons: the resolver shows 92 of 410 keys.** Claimed "334/334, zero placeholders"
   is staging-side true, runtime-side false: 241 staged block PNGs + 77 egg/boss keys
   can never resolve -> codex/guide cards render EMPTY `<img>` (E3, `raw/E3_script_output.txt`).
3. **Real CPU/GC pressure, never gated:** 8.76 GB allocated in 318 s, 110 GC pauses
   (10.13% of wall), worst 170 ms; per-tick offenders (FluidSystem.tick 60.6 MB Long
   boxing; drainFinished 800 MB per-frame) — measured by this audit's JFR (C5).
4. **Chunk streaming cost:** radius-4 fill = 6.4-11.4 s main-thread worldgen; decorate
   is the hottest CPU path (JFR); relight queue sheds 250,000 jobs x4 per battery run
   (C2/C5/C6) — the operator's "lags badly" while walking/flying.
5. **GI upload design:** every changed chunk re-uploads the ENTIRE 128x256x128 volume
   (16 MB glTexSubImage3D x3 buffers) — no dirty slices; several chunks remeshing in
   a frame = tens of MB on the GL thread (C7/P0.1).
6. **Ctrl+Space is the desktop IME's key, not the engine's** — in-engine the combo is
   proven (poll+ship+tests), but on fcitx5/KDE the IME consumes it before GLFW; the
   R18 guard covers only gsettings desktops (D4). Legacy help text contradicts canon.
7. **RTX never engages by default on Linux** — launcher sets no PRIME vars; the fix
   exists in-game (PREFERRED GPU + APPLY injects the env at restart) but the operator
   must find it; Windows registry path is automatic (B6).
8. **The studio pipeline is broken where the campaign needs it:** every VFX/SFX bank
   export FAILED ('BankDocV2/SoundbankDoc has no attribute parts', upload MANIFEST),
   the vanguard GLB is missing (handoff §11.1 admits it), so trees/weapons/banks ship
   as ENGINE STAND-INS (F6/F7/G1) — "fixed trees" are the engine's own stand-ins, not
   the studio's canon art.
9. **Content gaps the boot log itself advertises:** 13 machines MISSING MODEL, 16
   entity keys on warning rigs, NPCs 1/7 live, armor models icon-only (G5) — the
   operator sees placeholders the round reports rarely mention.
10. **Round reports describe a different repository:** all five cited SHAs are absent;
    R15-R23 was never committed; the newest handoff claims "HEAD f1e2e7f" — nothing
    pins the claims to this tree, so "PASS x3" never guaranteed the operator's zip
    (though this round DID byte-prove zip==disk, A5).

## Genuinely FIXED and provable (re-verified this round)
- Battery 2253/0 x3, identical (C2) — including WB-01..06 weapon-bridge pins.
- Kit budget Option A: statics ALL(16,554) drawn / 0 dropped at radius 8 (C4).
- Animation chain to pixels: clips/eases/events/bridge all live; 0 unknown eases;
  TP held weapon orientation from bone_matrix every frame (F1-F4, F8).
- RmlUi production host boots and its gate passes 24/24 with GL errors 0 (E5).
- Tree stamping contract (R14B owner-pass) + contiguous crowns present in shipped
  structures; W8 provenance honestly labels every titan ENGINE STAND-IN (G1).
- Windows launcher GPU preference is correctly written (full-path GpuPreference=2).

## Claimed but UNPROVABLE in this tree
- "HeadlessTest 2253/0 on HEAD f1e2e7f" — the SHA doesn't exist; the battery itself
  reproduces, but the claimed history doesn't (A2).
- "334/334 icons, zero placeholder cards" (README:6, report:95) — false at the
  resolver; the boot's own "icons=92" line disproves it (E3/E6).
- "P0.1 GI dirty Y-slices", "P0.2 post-water modified=false", "P0.7 persistent
  off-heap" — absent in code (C7).
- "GpuFrameTimer" (R14 commit message) — no such class; the feature lives inside
  Renderer.gpuQueries (C8).
- Handoff MEASURED bank claims (61 FX / 44 cues / 5+4 banks PASS) — the upload's own
  MANIFEST shows all 13 bank exports failed; zero .wav/.glb in the bundle (F6/F7).

## Nobody has ever measured
- The exit path (crash 9/9 — invisible to all gates).
- Icon resolution as a gate (the rmlui gate asserts row counts, never icons).
- Live audio on the operator's machine (no audio device in any test environment).
- Save-frame cost under the async writer (P0.3's "<16 ms" figure has no probe).
- The operator's actual GL boot line / IME desktop / hardware — this sandbox cannot
  see them; the one-line answers are requested in ledger open_questions.
