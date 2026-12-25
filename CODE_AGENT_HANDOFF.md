# Coding agent handoff: STRATA rendering, UI, and save reliability

Implement the work in this order. Preserve existing uncommitted changes: the workspace is already heavily dirty (575 tracked paths at inspection), so do not reset, clean, or overwrite unrelated files. Make focused source changes and provide a list of files changed.

## Verified terminal evidence

I ran the existing read-only/headless probe:

```sh
java -cp 'build/classes:build/resources/main:lib/*' bf.debug.KitBudgetProbe 1337 8
```

Current checkout result: 225 generated/decorated chunks, 16,562 kit cells, 17,819,100 required floats against a 524,288-float accumulator (34.0x). Simulated current behavior draws 665 cells (4.0%) and drops 16,085 (97.1%). Kit geometry is 67.40 MB for static chunks plus the existing 2 MB dynamic accumulator at radius 8. This independently confirms the static kit overflow finding. These current figures differ from older reports because assets/source have changed since those captures.

The same probe classified only 8 cells as dynamic and found all 16,554 remaining cells suitable for static per-chunk baking. Tree foliage materials resolve to renderType 3 kit blocks (for example cedar canopy id 169, bramble vine id 170, rail plate id 188), so dropped kit geometry directly removes tree parts. This does not by itself prove an alpha-channel/depth-state bug; reproduce and isolate that separately.

The run printed relight-queue overflow warnings during world setup. Investigate whether that is expected in this diagnostic-only generator or a runtime source of world-generation stalls; do not silently suppress it without measuring.

Persistence source inspection confirms `SaveManager` opens SQLite at `saves/strata.db`, uses WAL and NORMAL synchronous mode, and migrates schemas. Main has background autosave submission and a synchronous budgeted fallback. Settings are persisted through `Settings`/`SettingsRegistry`. Verify completeness and user-visible success/failure rather than replacing the DB system without evidence.

UI source/build inspection confirms native LWJGL/OpenGL rendering through Java UI code (`Ui2D`, `Hud`, `SettingsLayout`) plus Yoga for layout. Yoga is Flexbox layout, not a browser renderer; the presence of HTML/CSS design files does not mean runtime screens use DOM/CSS. Fix runtime clipping, scaling, scrolling, hit-testing and inventory slot geometry in the actual renderer.

## Work items

### A. Fix kit rendering and profile lag

1. In `Renderer`, bake static kit meshes into per-chunk GPU buffers at chunk mesh rebuild time. Reuse the existing chunk visibility/frustum/distance path. Keep only truly animated kit elements in the dynamic accumulator.
2. Check buffer ownership and GL lifecycle: create/update/delete on the GL thread, invalidate on edits/reloads, handle chunk unload and device teardown, avoid leaks and stale geometry.
3. Do not bake a large static population into a single always-visible batch. Ensure visibility and distance culling happen before draw submission.
4. Add counters for loaded/static/dynamic/visible/submitted/skipped kit cells, bytes/vertices, rebuild time, and per-frame CPU submission time. Expose them in a debug overlay or probe.
5. Rerun `KitBudgetProbe 1337 8`; assert zero drops for the visible set and that the dynamic accumulator fits. Capture frame-time and VRAM at several radii/seeds; check that edits and chunk unload/reload update the mesh correctly.

### B. Investigate transparent trees and voids

1. Capture deterministic scenes with a fixed seed, camera, render distance, and known tree/terrain locations. Keep the before captures.
2. For foliage inspect the actual atlas alpha values, material render type, shader sampling, alpha cutoff, blend state, depth test/write state, culling, and draw order. Verify in-game draw state rather than assuming the texture is faulty.
3. For world holes log chunk coordinates and mesh state. Determine whether a hole is generated air, missing chunk mesh, omitted face, atlas alpha, or stale/replaced mesh. Add a temporary debug visualization for missing/unbuilt chunks and transparent materials if needed.
4. Fix each proven cause independently. Compare the same scenes and ensure foliage no longer pops/vanishes and terrain has no camera-visible holes.

### C. Repair the native UI

1. Inspect the runtime route used for settings and inventory; do not implement against design-only HTML/CSS unless the runtime actually loads it.
2. Make settings content fit the usable viewport at supported resolutions/UI scales. Add a clipped scroll viewport for long categories, correct scroll wheel/drag behavior, and keep action controls reachable. Prevent content from drawing or receiving clicks outside its panel.
3. Use the exact same computed rectangles for rendering and pointer hit-testing. Test resize, fullscreen, small window, high UI scale, and long localized labels.
4. Rebuild inventory as a deliberate slot grid with stable row/column spacing, complete item icon/count/durability rendering, tooltips, and consistent click/drag targets. Verify all slots stay inside the inventory panel.
5. Capture screens at 1280x720, 1920x1080, and one small supported size; include settings and inventory captures and record interaction checks.

### D. Verify automatic persistence

1. Map every settings control from edit -> apply -> disk write -> restart -> restored value. Fix values that are only applied in memory or saved under inconsistent keys.
2. Map world data through create/select, chunk edits, player position, inventory, ledger/world state, autosave, close, and reopen. Verify that multiple worlds do not overwrite one another if multiple-world support is exposed.
3. Ensure autosave success timestamps advance only after durable completion; display saving/saved/failed state and actionable errors in UI. Confirm orderly shutdown drains pending writer work.
4. Exercise the SQLite WAL path, interrupted write/reopen recovery, schema migrations, and background-writer unavailable fallback. Keep the fallback bounded so it cannot cause a long render-thread hitch.
5. Add focused automated round-trip tests and a manual smoke checklist. Never use the user's existing `saves/strata.db` as a disposable test database; tests should use temp paths.

## Local tools and constraints

- Existing Java probes: `bf.debug.KitBudgetProbe`, `bf.debug.AssetProbe`, `bf.debug.HeadlessTest`.
- Existing GL capture runner: `scripts/run_gl.sh`; existing captures under `evidence/stage2/glgate_rmlui_run1/`.
- No Playwright/browser MCP tool was available in this session. Playwright would not validate native OpenGL widgets; use the in-game GL capture/observe harness and input automation where available.
- Do not run broad cleanup/reset commands. Do not modify saves or generated build outputs as part of implementation.

## Acceptance criteria

- No kit geometry is silently dropped from visible chunks; trees remain stable when moving and chunk boundaries stream.
- Confirmed transparency/void defects have a reproducible root cause and fixed before/after evidence.
- Settings and inventory fit, clip, scroll, draw, and accept input correctly at the tested resolutions.
- Settings and world state survive restart, autosaves report truthful completion, and DB failure is visible.
- Include probe/test outputs, screenshots, measured frame timing/VRAM, and only relevant source/assets in the change review.
