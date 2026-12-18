# STRATA 1.0.1 — INTERACTION ACCEPTANCE

Per-feature acceptance: what interaction changes which authoritative state,
how persistence was tested, which automated checks cover it, and what visual
evidence exists. Hardware note: all captures come from the production code
path under Xvfb + llvmpipe (sandbox); see the remaining-hardware list in the
recovery report §10.

| # | Feature | User interaction | Authoritative state changed | Persistence | Automated test | Visual evidence |
| --- | --- | --- | --- | --- | --- | --- |
| 1 | Boot integrity | run launcher on a mixed install | (self-heal) classes rebuilt from src | n/a | BootProbe strict integrity + negative test (World$LightScratch removed → reported) | run log |
| 2 | LWJGL jar gate | unzip-over-install with stale jars | lib/stale/ quarantine (never deleted) | n/a | BootProbe lwjgl / lwjglfix | launcher output |
| 3 | Master graphics profile | SETTINGS > GRAPHICS > profile row | GRAPHIC_PRESETS table → every owned flat key | preset (custom persisted) | R17 stagePreset/detect battery | r14_graphics_1280x720.png |
| 4 | Shadow quality | row → OFF/LOW/HIGH/ULTRA | shadowQualityIdx → CSM texture realloc | shadowQualityIdx | R17 wiring + migration | graphics capture |
| 5 | Voxel GI / Bloom quality | rows | gi/bloom tier idx → rtx.gi, bloom tiers | *QualityIdx | R17 wiring + migration | graphics capture |
| 6 | Bloom intensity / sharpen strength | sliders | bloomIntensity/sharpenStrength → uBloomAmt/uSharpness | same keys | R17 wiring | graphics capture |
| 7 | FOV | SETTINGS > CAMERA slider 55–110 | Renderer.rtx.fov (per-frame projection) | fov | R17 + GLGate FOV choke-point live | camera capture |
| 8 | Exposure | CAMERA slider | rtx.exposure → uManualEV | exposure | R17 registration | camera capture |
| 9 | Display mode family | rows → APPLY | DisplayService 12s confirm transaction | *Idx | GLGate KEEP + timeout-revert checks | display capture |
| 10 | GPU preference | row + APPLY (restart) | gpu_prefs.json + relaunch env | gpu_prefs.json | R14B GPU battery | display capture |
| 11 | UI scale | DISPLAY row | KitApp.applyUiScale live relayout | uiScale | GLGate 100%→200%-capped check | inventory 3-res captures |
| 12 | Settings search | SEARCH box | row filter (label/help/id) | none | R14B P1 checks | graphics capture |
| 13 | Armor picker | RIG & EQUIPMENT > slot click | picker state (view-only until equip) | none | GLGate armor binding + R17 model checks | r14_armor_1280x720.png |
| 14 | Compare | select candidate | view model only (reads Equipment + pack) | none | R17 (deltas from real fields) | armor capture |
| 15 | Equip from pack | picker > EQUIP | Equipment slots + pack consume/swap + armorDefense mirror + paper doll re-render | **meta 'equipped' via Equipment.encoded()** | R17 equip contract (ownership/consume-one/swap/no-op/unequip) | armor capture |
| 16 | Equipment save round trip | equip → save → restart | worn rig restored at boot | meta 'equipped' | R17 codec round trip (incl. garbage refusal) | relaunch behavior |
| 17 | Unequip | picker > UNEQUIP SLOT | Equipment slot cleared, piece → pack | next save | R17 unequip check | armor capture |
| 18 | Codex visuals | CODEX topic browse | view model (icons resolved from registries) | none | R14 codex binding + GuideData iconDraw tests | r14_codex_1280x720.png |
| 19 | F4 graphs via UI | PAUSE > PERFORMANCE DIAGNOSTICS | hud.profiler.page = STATS + menu closed | none | GLGate profiler wiring | F3/F4 pages (R16 f3 gate) |
| 20 | Hotbar fit | narrow-window play | slot size clamped to 96% width | none | GLGate responsive inventory checks | world capture |
| 21 | Keybinds | CONTROLS rebind | Keybinds registry + conflict detection | controls.json | GLGate rebind capture/revert + conflicts | r14_controls_1280x720.png |
| 22 | Audio sliders | AUDIO rows | AudioBus faders (live) | gain keys | GLGate fader checks | r14_audio_1280x720.png |

## User-side Linux verification procedure (operator's machine)

1. **Boot**: extract the STRATA-1.0.1 zip over the install, run
   `./play-linux-mac.sh` once (one-time rebuild; the launcher prints repair
   progress). Expected: no LWJGL version error, no NoClassDefFoundError.
   *Existing 1.0 install quick-fix without the new zip:* run
   `./play-linux-mac.sh --rebuild`.
2. **Settings survive restart**: set MEDIUM preset, APPLY, quit, relaunch →
   the GRAPHICS rows show MEDIUM values.
3. **FOV**: SETTINGS > CAMERA, drag FOV 55 ↔ 110 → the in-game projection
   visibly widens the same frame; type a value outside 55–110 → refused.
4. **CUSTOM detection**: touch BLOOM QUALITY to STANDARD under an ULTRA
   profile → the profile row reads CUSTOM; REVERT restores ULTRA.
5. **Display transaction**: DISPLAY > window mode = borderless, APPLY → the
   12-second countdown dialog appears; let it time out → window reverts.
6. **GPU preference**: set PREFERRED GPU = nvidia (on hybrid), APPLY →
   SAVE+RESTART → check F3 line `[GL] vendor/renderer` changed. On
   Intel-only, the row reads auto and the ACTIVE renderer matches.
7. **Equipment**: give/craft any armor piece, open RIG & EQUIPMENT, click the
   matching slot, select the piece, EQUIP → the paper doll shows it;
   save & quit → relaunch → the piece is still worn (the new save round trip).
8. **Graphs**: ESC > PERFORMANCE DIAGNOSTICS → the F4 STATS graphs show in
   game; F4 cycles pages; F3 shows the compact overlay.
9. **Fullscreen**: F11 → borderless/fullscreen round-trip; the display row
   CURRENT line stays truthful (F11 toggle cancels any pending confirm).

## Acceptance law reminder

A screen is complete only when its UI interaction changes the correct
authoritative game state, the game reflects that state, persistence works
where required, and the feature passes both functional and visual acceptance.
This round's §7.2 black-screen incident is the standing proof of why the
visual half of that law is not optional: 39 interaction checks were green on
a build whose framebuffer rendered literally nothing.
