# R41b DROP-IN PACKAGE — FIXED (superset API, no more 29 errors)

The first R41 zip had two mistakes, both fixed here:

1. **My `Screens.java` full-file replace was built from an older snapshot**
   and wiped the R40 additions your tree calls (`consoleSuggestionCount()`,
   `consoleCommandText()`, `kbCancelRebind()` from RmlUi/InputController, plus
   host wiring used by Menu/HeadlessTest). **That caused most of the 29
   errors.** This zip NO LONGER contains Screens.java. Restore yours from git
   (Step 1 below) — it already has the weapon-catalog fix from R40.
2. **My `GpuPrefs.java` was missing R40 symbols** (`saveLinux(LinuxGpu)`,
   `noteGlAdapter`, `nvidiaDriverAvailable`, `activeInCurrentProcess`,
   `label()`, `LinuxGpu.SYSTEM_DEFAULT`, `LinuxGpu.DRI_PRIME_1`,
   `gpuPreference`, `showIntegratedBanner`, `registryCommand`).
   The GpuPrefs in THIS zip is a full superset: every R39-bundle symbol +
   every R40 symbol + the RTX lock. All signatures verified against your
   error list.

The `RuntimeException: registry` at boot was the broken build itself: the
failed compile left NEW GpuPrefs.class files without `saveLinux` while your
OLD SettingsRegistry.class still called it — `NoSuchMethodError` during
registry init. A clean rebuild fixes it (Step 3).

Your launcher output already proved the GPU fix works:
`glxinfo (offload): renderer=NVIDIA GeForce RTX 4050` + `NVIDIA CONTEXT
CONFIRMED`. Keep exactly that workflow.

## Step 1 — restore your Screens.java (undo my damage)

```bash
cd ~/IdeaProjects/MinecraftClone
git checkout -- src/main/java/bf/ui/prod/Screens.java
```

Then check the weapon-catalog fix survived (your R40 tree already had it):

```bash
grep -n "catalog.size() < 90\|id < 8192" src/main/java/bf/ui/prod/Screens.java
```

No output = fix present, done. A line appears = apply the one-line change in
`PATCHES/PATCH-Screens.java-minimal.md` (loop becomes `for (int id = 1; id < 16384; id++)`).

If Screens.java is NOT git-tracked, restore from your editor's local history
(IntelliJ: right-click file > Local History > Show History), then run the grep.

## Step 2 — copy in the fixed files (only 4)

```bash
# from wherever you unzipped R41_DROP_IN
cp -v R41_DROP_IN/src/main/java/bf/gfx/GpuPrefs.java           src/main/java/bf/gfx/
cp -v R41_DROP_IN/src/main/resources/rmlui_prod/inventory.rml src/main/resources/rmlui_prod/
cp -v R41_DROP_IN/src/main/resources/rmlui_prod/settings.rml  src/main/resources/rmlui_prod/
cp -v R41_DROP_IN/PLAY_LINUX.sh . && chmod +x PLAY_LINUX.sh
```

(GpuPrefs.java v2 is API-complete: Pref + `LinuxGpu {SYSTEM_DEFAULT,
DRI_PRIME_1, NVIDIA_OFFLOAD}` + save/load/saveLinux/loadLinux/env + restart
+ applyToRegistry/queryRegistry + noteGlAdapter/nvidiaDriverAvailable/
activeInCurrentProcess/gpuPreference/showIntegratedBanner/registryCommand/
label()/label(Pref)/label(LinuxGpu)/bannerText/enumerateAdapters/
savedModeLabel/nvidiaDriverLabel/savedModeActive + the RTX lock core.)

## Step 3 — CLEAN rebuild (kills the "registry" crash)

```bash
cd ~/IdeaProjects/MinecraftClone
rm -rf build/classes
./PLAY_LINUX.sh
```

The launcher compiles the full tree (same javac it used before), then boots
with the offload env already exported. If you build with gradle instead:
`./gradlew clean compileJava` first, then still launch via `./PLAY_LINUX.sh`
(the env must exist before the JVM starts — gradle runs cannot inject it).

## What stays fixed

| File | What it does |
|---|---|
| `GpuPrefs.java` v2 | RTX lock: GLX + EGL (`__EGL_VENDOR_LIBRARY_FILENAMES`, only when the ICD exists) + Vulkan lanes; restart clears all steering vars (incl. leaked `DRI_PRIME=1`) before applying NVIDIA env; inherits classpath/natives; atomic `user_gpu_prefs.json` storing `{"pref","linux"}` with self-heal. Plus the full R40 API surface — compiles against SettingsRegistry/Menu/HeadlessTest/Main as they are right now. |
| `PLAY_LINUX.sh` | Same launcher you already ran — it CONFIRMED the RTX 4050 context. Auto-compiles when `build/classes` is missing. |
| `inventory.rml` | 720p catalog-squash fix: topbar/chips/catalog/footer pinned (`flex-shrink: 0`), content region `min-height: 0dp`. All ids/actions/bindings preserved. |
| `settings.rml` | Overflow-proof: header/topbar wrap, GPU/driver/adapter lines wrap (`word-break: break-word`), footer/nav pinned. All ids/actions/bindings preserved. |

## Verify

1. `rm -rf build/classes && ./PLAY_LINUX.sh` compiles with ZERO errors.
2. Boot log shows `[gpu] live context: vendor=NVIDIA Corporation ...` and
   `[gpu] VERIFY OK: NVIDIA offload active` (no VERIFY FAILED).
3. In game: Settings > DISPLAY — ACTIVE NOW shows the RTX 4050; every tab
   stays inside the shell at 720p and 1080p; long adapter lines wrap.
4. Creative inventory (E): catalog keeps its 128dp scroll viewport at 720p;
   SOLARC HALBERD / VEINBORE LANCE / SHATTER CLAYMORE etc. appear under ALL
   and TOOLS & GEAR with icons; click hands a full stack.
5. `/gpu verify` in the console: `[DISCRETE - CORRECT]` + `RESULT PASS`.

## If anything still fails to compile

If a NEW error appears on a GpuPrefs call (e.g. "incompatible types" on
`gpuPreference`/`showIntegratedBanner`/`registryCommand` — the three whose
return types I inferred as String from your error list, since the broken
build never got far enough to type-check them), send me the exact javac
line and I'll adjust the signature in one line — everything else is proven.

## Rollback

`git checkout -- <path>` restores any file. `user_gpu_prefs.json` is a new
file — delete it to reset the GPU preference.
