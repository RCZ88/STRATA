# STRATA R31 — INSTALL / REPLACE INSTRUCTIONS

    Artifact: STRATA_R31_OVERLAY.zip  (the COMPLETE R31 file state)
    What it is: every changed + new file of the R31 round - designed to be
    extracted OVER an existing STRATA install to bring it to R31.

## HOW TO INSTALL (replace your folder)

1. You need a Java 21 runtime (the launcher checks and tells you if not).
2. Back up your `saves/` folder if you care about your worlds (the R31
   save format is unchanged from R29/R30 - WAL SQLite, additive schema -
   but a backup is always free).
3. Extract the ENTIRE zip into your game folder (the one that contains
   `play-linux-mac.sh` / `PLAY_WINDOWS.bat`), letting it OVERWRITE.
   The zip's top folder is `STRATA_R31/` - copy its CONTENTS over your
   install root.
4. Run the launcher. It is SELF-HEALING:
   - Linux/macOS:  `./play-linux-mac.sh`
   - Windows:      double-click `PLAY_WINDOWS.bat`
   The launcher verifies every class, detects the new sources, rebuilds
   `build/classes` from `src/main/java` automatically (its documented
   contract - no prebuilt classes ship in this zip), and prunes stale
   LWJGL jars to `lib/stale/`.
   If you want to force it: `./play-linux-mac.sh --rebuild`.
5. Boot the game. The pause screen reads `STRATA R31`.

## WHAT R31 ADDS (design first, then implementation - per the directive)

Four DESIGN DOCUMENTS (docs/, also mirrored inside the zip):
- `R31_DESIGN_UI_SYSTEM.md`      - the whole UI system: layers, binding
                                   contract, density law, input, states
- `R31_DESIGN_INVENTORY_UI.md`   - the inventory UI + full interaction law
- `R31_DESIGN_DATABASE.md`       - the save system: SQLite WAL, async
                                   writer, transactions, isolation, the
                                   new ATOMIC settings write
- `R31_DESIGN_PERFORMANCE.md`     - the anti-lag engineering: the 8
                                   guardrails, frame budget, the
                                   no-blur texture law

Implemented this round (all battery-proven):
- SORT PACK button (inventory footer): consolidates + orders the 36-slot
  pack through the authoritative sortPack (hotbar untouched, counts
  conserved; gear with durability/mk never merges).
- Keys 1-9 on the inventory screen place the cursor-held stack on the
  matching hotbar slot (place / merge / swap), with toasts.
- Atomic settings.json write (write temp + POSIX atomic rename): a crash
  can no longer leave a torn settings file (the R30 boot-interrupt
  hazard, now closed and gate-proven).
- Inventory footer cheatsheet updated; version stamps to STRATA R31.

## HARD LAWS HELD (the redlines)

- NO LAG: every addition is click/key-driven and change-gated. The gate
  battery re-measured the same software-GL pacing as the R30 baseline
  (fps~10 llvmpipe, simTickMs ~2.1-3.3, gcPauseMs 0 in the sampled
  windows). See docs/R31_DESIGN_PERFORMANCE.md.
- NO BLUR: no sampler state, mip level, or icon scale was touched; world
  atlases stay NEAREST/NEAREST (Renderer.java:609-610).

## WHAT IS IN THE ZIP

Everything under `STRATA_R31/`:
- `src/main/java/**`      all sources (the 193 modified + new R15-R31 files)
- `src/main/resources/**` all runtime assets incl. rmlui_prod/*.rml
- `lib/**`                the 14 pinned jars + `lib/native/libstrata_rml.so`
- `native/`               rmlui_bridge.cpp + fonts + probe sources
- `scripts/**`            all round scripts (r22..r31)
- `docs/**`               all round reports + the 4 R31 design docs
- `evidence/`             the R31 test logs + gate report + captures
- launchers, settings.json, controls.json, templates, test_fixtures

Deliberately NOT in the zip (documented, none needed to play):
- `native/deps/`  (52M RmlUi C++ SDK - only to REBUILD the .so, which is
  shipped prebuilt in `lib/native/`)
- `design/rmlui_prod_assets/` (17M icon SOURCES; runtime uses baked
  resources)
- `release/` (65M of older release artifacts), `build/` (rebuilt by the
  launcher), `saves/` (yours), old evidence bulk

## VERIFYING YOUR INSTALL

- `./play-linux-mac.sh --verify` checks every shipped file against the
  manifest.
- The in-game pause menu shows SAVE state live (SAVING / SAVED); the
  battery that proves it is described in evidence/R31_REPORT.md.
