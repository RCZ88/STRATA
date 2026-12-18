# STRATA UI V2 — OPERATOR HANDOFF (Survey Instrument + Frontier Atlas)

This round integrated the UI prototype into the production Java UiKit and then
re-skinned + hardened everything against the two newest design references
("Survey Instrument v2" and "Frontier Atlas"). The UI is the production KitApp
stack (KitApp/KitDocument/KitStyle/KitLayout/KitFont, `strata.ui.doc.v1`
documents, ui_theme.json + ui_kit_styles.json, bf.gfx.SettingsRegistry) — no new
framework, no C++ migration, cursor/pointer-lock state machine untouched.

## Run it

```
./play-linux-mac.sh            # normal boot (self-healing: verifies + rebuilds)
./play-linux-mac.sh --rebuild  # force a clean rebuild from source
```
Needs Java 21+. First boot compiles shaders (~30 s). Your save is untouched:
every gate below ran in scratch dirs against throwaway databases.

## What changed, wave by wave

| Wave | Commit | What it did |
|---|---|---|
| BASELINE | ba684af | Preserved your uncommitted R13-R17 working tree exactly as received before anything was touched |
| W0 | (baseline) | Restored the 14 verified LWJGL 3.3.3 jars, fresh full-source build, BootProbe constant-pool integrity 491 classes, HeadlessTest 1825/0 (1 pre-existing G1.3 wall-clock flake, re-run clean), GLGate uiprod 47/0 under Xvfb. The two crash classes from your Fedora log are closed: mixed-install `World$LightScratch` NoClassDefFoundError (BootProbe resolves every constant-pool reference + launcher self-rebuilds) and mixed LWJGL versions (jar guardian quarantines foreign versions) |
| W1 | e721ced | First design port: tokens, fonts, chamfer law (superseded by W6) |
| W2 | f754045 | Settings/GPU honesty: nvidia-smi precondition gate, four-facts display screen, APPLY & RESTART relabel, settings-search findability proof (31/31) |
| W3 | 8a87d17 | Rig/cargo contract proofs: mag_boots can never appear in any picker, boots->FEET mapping, 3-socket law, unequip-with-full-pack refuses with zero loss |
| W4 | 69e6dd2 | MAIN MENU reachable from pause (saves first), NEW WORLD now confirm-gated + save-first, armor pieces render their real boxmodels, BootProbe `icons` contact-sheet evidence |
| W5 | 4f1b632 | Responsiveness: KitLayout shrink + cross-clamp + adaptive grids; every doc restructured to pinned headers + scrollable content; 5076-box fixture proof across 6 viewports x 80-140% scale = ZERO clipping; F10 double-fire fixed (GI keeps F10, debug view -> P, auto-migration) |
| W6 | c2c41bc | The two new references applied: void/deep/base/surf/raise glass ladder, hairline brass frames, Inter / Space Grotesk Medium / JetBrains Mono (bundled OFL, real instanced weights), survey corner-bracket selection signature, strata-bands motif, acid-green success |

## Verification (all actually run, not just compiled)

- **HeadlessTest: 1859 passed / 0 failed** (up from 1825 at baseline; every wave
  added the checks that prove its claims).
- **GLGate uiprod under Xvfb: 47/47, 0 GL errors** — real game boot, real UI:
  FOV slider reaches the live projection, display 12-second confirm/timeout
  transaction, equipment equip/compare/persist, crafting consume, inventory
  move/split counts, textinput, gamepad path, fixtures restored.
- **Responsive fixtures: 5112 element boxes across 6 viewports
  (1280x1080, 1280x720, 1366x768, 1920x1080, 2560x1440, 3440x1440) x UI scale
  80/100/140% = 0 clips.** Hotbar centered with >=12px margins at all six.
- **Visual evidence**: `docs/STRATA_UI_V2_VISUAL_EVIDENCE/` (11 gate captures +
  gate report + the 89-icon boxmodel contact sheet). Pixel analysis confirms
  the v2 law renders: glass base surfaces 58-82% of frame, amber/brass/ink
  accents, teal telemetry.

## Settings honesty (the screen shows four separate facts, never conflated)

1. SAVED PREFERENCE — auto / integrated / nvidia (persisted in gpu_prefs.json)
2. DRIVER AVAILABILITY — nvidia-smi probe; when it fails the screen says
   "NVIDIA DRIVER: NOT AVAILABLE" and APPLY REFUSES, keeping AUTO (no broken
   restart that silently boots on the iGPU again)
3. DETECTED ADAPTERS — OS enumeration (/sys/class/drm)
4. ACTIVE RENDERER — the real glGetString(GL_RENDERER) of this process

All 31 registered settings are searchable by label/help/id and every one has a
real consumer (registry -> apply -> persist -> consumer; FOV feeds the projection
the same frame; display modes go through the 12-second confirm transaction).

## What to verify on your Fedora laptop (hardware-only items)

1. `./play-linux-mac.sh` → check the `[GL] vendor=... renderer=...` line.
   Baseline on your machine was `Intel Mesa Arc` — the display screen's
   ACTIVE RENDERER line must always match this log, never the preference.
2. Settings > DISPLAY > Preferred GPU = nvidia → APPLY & RESTART. If
   nvidia-smi fails (Secure Boot MOK missing / akmod not built) the apply
   refuses with the reason — fix the driver first.
3. After a real NVIDIA relaunch: log line + screen must show
   "NVIDIA GeForce RTX 4050"; if it did not change, the game shows a warning,
   never a success claim.
4. F11 exclusive fullscreen on real Wayland/Arc, real monitor enumeration in
   the display rows, and the 12-second display confirm against your panel.

## Keys (post audit)

F3 compact diagnostics, F4 expanded graphs (also from pause > PERFORMANCE
DIAGNOSTICS), F10 RTX voxel-GI cycle (kept), debug view moved to **P**
(saved controls.json files migrate automatically on first load), F11 fullscreen,
F12 culling. Zero duplicate-key conflicts across all 49 actions.

## Known open items (honest list)

- Inventory gear substats (enhLevel/pins/pity) are session-local — the save
  format only round-trips itemId/count/durability/maxDurability. Changing that
  needs an additive save-schema migration (new meta key), deliberately not
  smuggled into this round.
- World slots (3-slot library UI) do not exist yet; seeds coexist in strata.db
  and MAIN MENU > NEW WORLD archives the old seed, but there is no slot
  browser/export/import yet.
- Headless/llvmpipe captures prove layout and paint; GPU selection + real
  monitor modes are the operator-side checks listed above.
