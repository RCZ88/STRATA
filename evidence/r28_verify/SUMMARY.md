# SUMMARY.md — STRATA OPERATION VERIFY & COMPLETE (one page, plain language)

**Round:** R28-verify (2026-12-22/23) · **Battery: 2449 passed / 0 failed**
(was 2403/0 at round start; every added pass is a new pin, zero moved
budgets) · **Deliverable:** `STRATA_R29_VERIFY_COMPLETE_LATEST.zip` (+ 29
chunks + joiners + SHA256SUMS in `download/`).

## WHAT WAS BROKEN AND IS NOW FIXED

**The environment itself first.** The sandbox recycle had silently pruned
the JDK, the 14 library jars, 5 engine sources, 2 newer UI files, 7 fonts,
and the studio was six days stale vs your newest upload. The tree was
restored to byte-parity with your delivered R28 zip FIRST (proven by
recursive diff + sha256 + a chunk-join round-trip), then built forward.

1. **Inventory right-click + shift-click never worked — in either UI
   host.** The footer advertised "RMB SPLIT / PLACE ONE · SHIFT-CLICK
   QUICK-MOVE", but no real input could ever trigger either: the UI library
   only "clicked" the left button, the input controller never forwarded
   right-button releases to the UI, the bridge dropped modifier keys, and
   the RMB branch tested a button value no host could produce. Fixed at all
   four layers (vendored core, JNI bridge, input controller, screen logic),
   with the pin migration documented. Live gate probes now drive real
   right-click splits, place-one, and shift-click quick-moves.
2. **12 keybind remaps were display-only.** ATTACK/USE/PICK, SLOT_1-9 and
   REWIND polled hardcoded codes — you could remap them in settings and the
   game ignored it. All 12 now honor the saved remap through a zero-alloc
   resolver (defaults byte-identical; the old code stops firing).
3. **116 of 141 authored VFX events spawned nothing.** Both animation-fx
   consumers dropped the event's name and anchor: your cutter_trail (and
   every mob fx) was dead. Both lanes now resolve the model's fx bank
   (count/color/size/life/kind) and anchor the spawn at the event's own
   bone/socket. The swing RIBBON itself is still deferred — see "still
   broken" below.
4. **22 items had no icon** (12 craftable tier tools — which were also
   missing from the item registry — and 10 weapon families). All 22 painted
   at the exact resolver keys the UI asks for; the boot log now resolves
   383 icons (was 361).
5. **All 15 machine rigs were placeholder boxes.** Every placed machine
   (rotary drill, jaw crusher, blast furnace, assembler, waterwheel,
   reactor, battery bank, ...) rendered a generic animated placeholder.
   All 15 are now authored rigs (204 cubes, distinct silhouettes, material
   sidecars, idle rotation clips). Boot log: 0 MISSING MODEL lines.
6. **Two world-block paint bugs**: the upright mirror panel drew ceramic
   tile and the grid lamp's lit head drew relay pylon (missing sidecar
   slots). Both now draw their authored textures.
7. **7 settings/armor controls existed as code but were invisible** in the
   production UI (AUDIO TEST, MUTE ALL, RESTART GPU NOW, the MACHINES and
   SPECIAL crafting chips, armor UNEQUIP ×2) — a regression from the UI
   host switch. All restored.
8. **The fluid simulation boxed a Long per cell per tick** (found by the
   JFR allocation audit) — swapped for the primitive set, the per-tick
   boxing is gone.
9. **Your studio's bulk native export crashed on banks** ("'BankDocV2'
   object has no attribute 'parts'" — 12 of your assets skipped with a
   traceback). The exporter now classifies documents: banks/soundbanks/vfx
   ride their own native doors or skip with an honest reason. New studio
   check verify_v54 (34/0).
10. **The launcher never selected the discrete GPU.** play-linux-mac.sh now
    exports DRI_PRIME=1 + the NVIDIA offload variables BEFORE the JVM
    starts on hybrid-graphics machines.

## WHAT IS STILL BROKEN (honest list — see BLOCKED.md)

- **What only YOU can verify (B3/B4/B6):** the real-GPU renderer string and
  frame feel on your machine, the human fun pass (dodge snap, hitstop
  crunch, telegraph legibility — all measured timing is published in
  w5_combat_baseline.md), and a real-mouse pass of the new RMB/shift/keys
  behavior. The sandbox has no dGPU and no hands.
- **The swing TRAIL is a socket-anchored particle cluster, not a ribbon**
  (W4 deferred by design: a half-built ribbon would be worse than none).
- **Simultaneous-attacker cap does not exist** (W5 measured absence — a
  design finding with numbers, not touched without your call).
- **TTK bands:** 99 LOW / 25 HIGH of 220 weapon×target pairs are out of the
  fun bands — every number is in the baseline table, zero tuning was done.
- **Your two pasted evidence artifacts** (B1/B2): the v51 bank fixture and 8
  of 9 studio round zips exist only on your disk; nothing was fabricated.
- **wpn_vacuum_forge_mk4b_vortex** still does not compile (content-level;
  read its REPORT tab in your studio — B5).
- The combat VFX ribbon layer (~35% of the spec's §3.2) is the biggest
  remaining spec gap (w7_spec_completeness.md).

## HOW TO VERIFY BY PLAYING

1. Unzip → `play-linux-mac.sh` (or the Windows .bat). First boot compiles
   shaders (~30 s).
2. Settings → change TAA/quality → APPLY: values flip live and persist.
   Remap ATTACK to a key + SLOT_3 to another → they fire.
3. Open the inventory: right-click a stack (splits half), right-click an
   empty slot (places one), shift-click (quick-move). No grey icons
   anywhere; craft the tier tools — they have icons now.
4. Place any machine: it renders its authored rig (drill cage spins,
   waterwheel turns, floodlight head is lit).
5. Check ACTIVE GPU in settings — it must show your discrete adapter, not
   llvmpipe/softpipe (if it does, the launcher's PRIME block is the fix —
   B3 tells you what to install).

## WHERE THE EVIDENCE IS (in the zip + download/)

`baseline.lock` (the ratchet) · `evidence.csv` (one row per claim, exact
commands) · `contradictions.md` (10 conflicts ruled with citations) ·
`BLOCKED.md` · `w1_game_ui_report.md` (216 controls, zero dead) ·
`w2_icon_manifest.csv` (436 keys) · `w3/w4/w5/w6/w7/w8` reports · the
final GLGate log + captures (`logs/glgate_rmlui_final.log` +
`evidence/r28_verify/captures/`) · `r28_battery.jfr` (the 151 s allocation
profile) · `MANIFEST.json` (sha256 per file) · `SHA256SUMS` (zip + chunks).
