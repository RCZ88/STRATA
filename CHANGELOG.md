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
