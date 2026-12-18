# STRATA 1.0.2 — UI FIX ROUND REPORT (2026-12-17)

Scope: make the production KitApp UI work end to end (magenta fallback,
recipe list collapse, tab wrapping, paperdoll projection, spec placeholders,
equipment flow), then prove it with the headless regression battery.

## What the user saw vs what was wrong

| Symptom (user report) | Root cause | Fix |
|---|---|---|
| Magenta #FF00FF surfaces | `KitStyle.rgba()` fell through to the magenta sentinel for `"transparent"`/`"none"`, and the `oxidizedBrass` token used by armor.json was never defined | `CLEAR` constant returned before the sentinel; token defined `#B89B5E`; button chamfer gated on transparency like containers |
| Crafting/recipe list collapsed to nothing | flex shrink squeezed scroll-area children to the viewport height, so `scrollMax == 0` and content overlapped | scroll-area children keep full content height; rows 58 px, gap 6 px, 40 px icon slots preserved |
| F1-F5 tab labels wrapping (`]` breaking onto a second line) | reflow wrapped every text at the box width | `wrapText` skipped for tab/button/chip; tab letterSpacing 0 |
| Paperdoll projected 2D / broken | the doll was painted inside the KitDraw batch with no isolation | dedicated GL viewport + scissor + depth + back-face cull per frame; batch flushed and resumed; clip intersected first |
| HUD bleeding through pause screens | boss bar + save chip drew over the veil | gated on `!KitApp.active()`; veil 0.84 for modal screens |
| "RULING PENDING" placeholder text | spec undecided text shipped | removed; canon 3-socket loadout wording in place |

## Verification (actually run)

- `bf.debug.HeadlessTest`: **1931 passed / 0 failed** — includes the R16
  regression hooks (F1-F5 tab labels, `paperdoll`, `armor.dollArea`) passing
  unmodified, and the new r18/w5 slot-aware 2-piece bathysphere check.
- BootProbe integrity on the shipped `build/classes` (constant-pool
  resolution of every class reference, nested classes included).
- The zip is verified by extracting it to a scratch dir and running the same
  BootProbe integrity gate the launcher runs on first boot (fast path: no
  rebuild, no javac needed).

## Package layout (STRATA_1_0_2_PLAYABLE/)

- `src/` full source (Java 21, LWJGL 3.3.4)
- `build/classes` precompiled + `.build-stamp = STRATA-1.0.2`
- `lib/` runtime jars + `lib/native/libstrata_rml.so`
- `PLAY_WINDOWS.bat` / `play-linux-mac.sh` self-healing launchers (v1.0.2)
- `docs/` reports + visual evidence, `CHANGELOG.md` at the root
- `templates/`, `settings.json`, `controls.json`, `gpu_prefs.json`

First boot compiles shaders (~30 s). Saves are untouched; armor item ids are
now filesystem-independent and match the Windows (NTFS) order saves were
already created with.
