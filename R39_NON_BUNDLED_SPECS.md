# STRATA R39 — NON-BUNDLED FILE PATCH SPECS

These files were NOT in the R39 handoff bundle, so this round could not edit
them. OpenCode must apply these symbol-exact patches. Each spec is minimal and
follows the same evidence discipline as the bundled fixes.

---

## 1. `src/main/java/bf/gfx/Settings.java` — THE "settings never persist" core

Proven API surface (from bundled call sites — verify, don't reinvent):
`static Settings get()`, `double num(String,double)`, `boolean bool(String)`,
`boolean bool(String,boolean)`, `void set(String,boolean)`, `void setBool(String,boolean)`,
`void setNum(String,double)`, `void setScalePct(int)`, `void apply(Renderer)`,
`void applyPreset(String)`, `boolean freshInstall()`, `String presetName`,
`void poll(Renderer)`, `boolean hasNum(String)`, `boolean hasBool(String)`.

### Change 1 — ONE authoritative path
- Resolve a single absolute path at construction: prefer
  `System.getProperty("strata.settings")`, else
  `<user.home>/.config/strata/user_settings.json`, else the legacy CWD
  `user_settings.json` ONLY if it already exists.
- Migration: if the chosen `user_settings.json` does not exist but a CWD
  `settings.json` does → read it, write it to the authoritative path, rename
  `settings.json` → `settings.json.retired` (never delete), log
  `[settings] migrated settings.json -> <authoritative>`. After migration
  `settings.json` is NEVER read or written again.
- Store the resolved absolute `Path` in `sourcePath`.

### Change 2 — `freshInstall()` hardening
- `true` ONLY when the authoritative file was ABSENT at load. A load
  exception (corrupt json / permissions / IO) must return `false` and set an
  internal `loadFailed` flag — the RC-3 `applyPreset("high")` clobber can then
  never fire on a broken file.

### Change 3 — atomic, loud `save()` (kills the silent swallow)
```java
public boolean save() {
   long t0 = System.nanoTime();
   try {
      java.nio.file.Path tmp = sourcePath.resolveSibling(sourcePath.getFileName() + ".tmp");
      java.nio.file.Files.createDirectories(sourcePath.getParent());
      byte[] body = toJsonBytes(); // existing serialization, unchanged
      java.nio.file.Files.write(tmp, body,
         java.nio.file.StandardOpenOption.CREATE, java.nio.file.StandardOpenOption.TRUNCATE_EXISTING,
         java.nio.file.StandardOpenOption.WRITE, java.nio.file.StandardOpenOption.SYNC);
      java.nio.file.Files.move(tmp, sourcePath,
         java.nio.file.StandardCopyOption.ATOMIC_MOVE, java.nio.file.StandardCopyOption.REPLACE_EXISTING);
      long ms = (System.nanoTime() - t0) / 1000000L;
      System.out.println("[settings] save path=" + sourcePath.toAbsolutePath()
         + " result=ok bytes=" + body.length + " ms=" + ms);
      return true;
   } catch (Exception e) {
      System.err.println("[settings] save path=" + sourcePath.toAbsolutePath()
         + " result=FAIL err=" + e);
      return false;
   }
}
```
- Remove EVERY `catch (Exception e) {}` around load/save.
- The load catch must log
  `[settings] load path=... result=FAIL (corrupt json) - defaults active, file NOT overwritten, freshInstall=false`
  and NOT write the file (prevents the reset cascade: load fails → defaults
  live → first `set*` writes DEFAULTS over the user's file).

### Change 4 — truth accessors (feeds the Main boot/exit truth lines)
```java
public String truthLine() { // path + size + sha256-8 + fresh + load status
   ... return "authoritative=" + sourcePath.toAbsolutePath() + " size=" + size
      + " hash=" + hash + " fresh=" + freshInstallFlag + " load=" + (loadFailed ? "FAIL" : "ok");
}
public void flushOnExit() { if (dirty) save(); else System.out.println("[settings] exit flush: in sync (0 writes)"); }
```
Wire `flushOnExit()` into the Main exit block next to the exit-truth line.

### Change 5 — presetName honesty
If `presetName` is derived from row states, ALSO log the STORED preset row in
`truthLine()` — the operator's file says `preset=ultra` while every live log
reads `preset=custom`; that mismatch must become diagnosable in one line.

---

## 2. `src/main/java/bf/gfx/GpuPrefs.java` — the NVIDIA restart env

Proven API: `LinuxGpu.env()`, `restartProcess(List<String>, Map<String,String>)`,
`looksDiscrete(String)`, `looksIntegrated(String)`, `save(Pref)`, `loadLinux()`.

### Change 1 — `LinuxGpu.env()` must return the NVIDIA GLX pair
```java
case NVIDIA_OFFLOAD:
   env.put("__NV_PRIME_RENDER_OFFLOAD", "1");
   env.put("__GLX_VENDOR_LIBRARY_NAME", "nvidia");
   env.put("__VK_LAYER_NV_optimus", "NVIDIA_only"); // harmless for GLX
   env.remove("DRI_PRIME"); // Mesa-to-Mesa only - it is why the restart landed on Intel
case INTEGRATED:
   env.put("DRI_PRIME", "0"); env.remove both __NV vars;
case DISCRETE_MESA:
   env.put("DRI_PRIME", "1"); env.remove both __NV vars;
```
### Change 2 — `restartProcess` overlays, never replaces
`pb.environment().putAll(env)` (overlay), keep `DISPLAY`, `WAYLAND_DISPLAY`,
`XDG_RUNTIME_DIR`, `XAUTHORITY`, `PATH`, `JAVA_HOME`, `LD_LIBRARY_PATH`;
`inheritIO()` so the child's `[GL] vendor=` line verifies on the same stdout.
### Change 3 — `looksDiscrete` must exclude integrated
`looksDiscrete` returns `!looksIntegrated(s)` + an explicit allowlist — the
RC-3 preset clobber currently fires on `Mesa Intel(R) Arc(tm) Graphics (MTL)`
if "arc" matches a discrete regex.

---

## 3. `src/main/java/bf/gfx/SettingsRegistry.java` — flat-key audit + persistence routing

### Change 1 — row ids must write the flat keys Main reads
Screens addresses rows as `display.renderDistance` etc. while Main reads
`renderDistance`, `winW`, `winH`, `vsync`, `taa`, `rtgi`, `pom`, `ssr`,
`bloom`, `denoise`, `sharpen`, `textureQualityIdx`, `playerRigIdx`,
`uiScale`. Verify each registry row's `apply()` writes the FLAT key — any
mismatch = two fighting values = "the settings screen row resets at boot".
### Change 2 — `apply()` routes through `Settings.set*` (now logged + persisted)
and prints `[settings] applied <n> row(s)`.
### Change 3 — `applyDisplayFamily()` must persist winW/winH through
`Settings.setNum` AND respect a CLI pin (a windowed DisplayService candidate
must never restage over a `--win`-pinned size).
### Change 4 — `detectStagedPreset()==custom` must NOT write
`presetName=custom` to disk unless the user explicitly picked CUSTOM
(the file says `ultra`, the runtime says `custom`).

---

## 4. `src/main/resources/rmlui_prod/pause.rml` — the glass backdrop

The Java side already calls `renderer.drawUiGlass()` (real post-process blur)
before the veil — but the RML paints its OWN opaque backdrop over it. The
bundled `strata.rcss` now ships `.v6-draft` as `rgba(17,20,24,0.55)`;
`pause.rml` (not in the bundle) needs the same treatment:
- every full-screen backdrop element must use translucent rgba (0.45-0.6), no opaque fill;
- any inline `style="...var(--x)..."` tokens must be flattened to literals
  (`--fs-mono`→13dp, `--fs-mono-micro`/`--fs-micro`→11dp, `--ink`→#EAE6DF,
  `--ink-dim`→#9AA1A8, `--font-body`→SpaceGrotesk) — RmlUi has no var();
- comma font stacks → single registered faces (IBMPlexMono / Barlow / JetBrainsMono /
  SpaceGrotesk / ChakraPetch / Cinzel / Marcellus).
Add the runtime probe: log `uiGlassBlur` (Settings row) + that drawUiGlass ran
when pause opens, so the glass state is provable per session.

## 5. `src/main/resources/rmlui_prod/ghost.rml` — the white held-ghost quad

- Guard the ghost image with a `data-if` on a NON-EMPTY source — an empty
  image source must never render as a white untextured rectangle;
- give the ghost cell a dark backing so a missing icon cannot flash white.

## 6. The 12 other production documents (var() flattening)

`main_menu.rml`, `crafting.rml`, `armor.rml`, `codex.rml`, `controls.rml`,
`confirm.rml`, `machine.rml`, `toasts.rml`, `tooltip.rml`, `boot.rml`,
`character.rml`, `pause.rml` — every inline `var(--x)` style + every comma
font stack must be flattened exactly as §4. (The R39 gate log showed 32
`var(--font-body)` + `var(--fs-*)` failures from these docs.)

## 7. `native/rmlui_bridge.cpp` — three surgical changes (then rebuild libstrata_rml.so)

1. **Textinput value** — `ProdForwardListener::ProcessEvent` (≈L767) reads the
   element's `value` ATTRIBUTE, which RmlUi text widgets do not refresh per
   keystroke — every `ui_search` push wrote the text WITHOUT the char just
   typed (the filter lags one char forever). Use the event parameter:
   `value = e.GetParameter<Rml::String>("value", "")`, falling back to the
   attribute only when empty.
2. **Prod loader pre-layout** — re-add the prototype loader's
   `doc->Show(); doc->Hide();` trick (prototype L997-998) to the PRODUCTION
   `nLoadDocument` (L1487-1498) so element boxes are queryable before the
   first nUpdate (all screens + the paperdoll benefit).
3. **Log dedup** — `BridgeSystemInterface::LogMessage` (L195-203): keep a
   `std::set<std::string>` of seen bodies, print the first occurrence only
   (kills the 17× attach + 284× font-face warning floods without touching
   semantics).

## 8. `bf.world.save.SaveManager` — hardening checks (behavior-preserving)

1. `open()` logs the ABSOLUTE db path (already does) and reports
   `journal=<wal|delete>`; enable `PRAGMA journal_mode=WAL; PRAGMA
   synchronous=NORMAL;` if not already set (crash-safety).
2. `awaitWriter(ms)` on timeout logs
   `[save] WARNING writer await timed out after <ms>ms (pending=<n> rows) - proceeding`
   (the exit path and both gpuRestart sites currently cannot tell a clean
   drain from a stuck one).
3. Completed write batches log `[save] write chunks=<n> ms=<t> db=<abs>`.
4. `close()` flushes + logs `[save] closed (db=<abs>, total stored=<n>)`.

## 9. Non-bundled boxmodels (missing from the bundle, per asset_report.json)

- `boxmodels/valkor_boss.json` — 4 findings: `arm_r`→drop (exact `body`
  duplicates), `body` merges (spec'd in the population report).
- `boxmodels/kiln_warden.json` — 1 finding: `telegraph_overhead_slam`→
  `arm_r`→`maul_arm` remap.
- `boxmodels/evac_tram_car.json` — 1 warning: 0-duration loop.
- The 16 unresolved runtime model keys (`bathysphere_warden`, `cinder`,
  `critter_45a1`, `furnace_foreman_k9`, `grazer`, `husk`, `husk_king`, `npc`,
  `npc_kaelen`, `npc_okafor`, `npc_sol_remnant`, `npc_unit_07`,
  `ophir_leviathan`, `stalker`, `twin_relay_warden(s)`) — export them from
  the DesignBridge catalog (`GET http://127.0.0.1:8765/api/query?what=assets`)
  into `boxmodels/`, or alias them to existing rigs in `DesignBridge.MODEL_ALIASES`
  (the full census protocol is in the population report).

## 10. `/fov`, `/brightness`, `/csm`, `/adapt`, `/fog`, `/darkout` persistence

These read/write `renderer.rtx` live state while `GameSettings.loadAndApply()`
restores the persisted rows at boot. Either add Settings rows for
(`fov`,`exposure`,`csm`,`eyeAdapt`,`fog`,`darkOut`) — preferred, the settings
screen then shows them — or make the console twins write the GameSettings keys.
The console now labels them "(session only)" so the behavior is at least honest.
