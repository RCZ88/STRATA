# STRATA v5.6.3 PATCH NOTES (incremental over v5.6.2)

## How to install (30 seconds)

1. Unzip this file. Open the `STRATA_v5.6.3_PATCH` folder it created.
2. Select EVERYTHING inside it, copy, and paste into your STRATA game folder
   (the one with `play-linux-mac.sh` / `PLAY_WINDOWS.bat`). Choose
   "Replace files" when asked.
3. Run the game exactly like before (`./play-linux-mac.sh` on Linux/macOS).

That's it. This zip intentionally contains ONLY the new and changed files -
the rest of your game folder is still correct from the full v5.6.2 install.

## What v5.6.3 fixes

### 1. The boot crash you reported (NoClassDefFoundError: StallWatchdog$QueueDepths)
Your crash was caused by a partially-copied `build/classes` folder (some class
files updated, some not, one missing). v5.6.3 makes that whole class of problem
impossible:

- The launcher is now **self-healing**. Before every boot it checks a build
  stamp and then loads+links every one of the ~293 classes
  (`bf.debug.BootProbe`). If ANYTHING is missing or inconsistent, it
  automatically rebuilds all classes from the shipped source code (needs a JDK;
  with a plain JRE it tells you exactly what is wrong instead of crashing).
- `--verify` checks EVERY file of your install against the shipped SHA-256
  manifest (`packaging/manifest-sha256.txt`) and lists anything missing or
  modified - the precise diagnosis tool for half-copied installs.

```bash
./play-linux-mac.sh                # normal boot (auto-repairs if needed)
./play-linux-mac.sh --rebuild      # force a clean rebuild from source
./play-linux-mac.sh --verify       # check every file against the manifest
./play-linux-mac.sh --atlas a.png  # dump the block-atlas contact sheet + audit
```

### 2. "Everything is the same red texture" - root cause found and closed
What you saw was the emergency **magenta debug tile** (looks red at distance).
Chain of events: an old version's registry-save wrote a `blocks.json` WITHOUT
texture data into your game folder; that broken local file then shadowed the
good built-in art on every boot, so all 225 blocks fell back to the debug tile.

v5.6.3 closes it permanently:
- On boot, a local `blocks.json` that is missing texture data is **moved aside
  to `blocks.json.trimmed.bak`** and the packaged art loads instead - and keeps
  loading on every future boot, including after future updates.
- A genuinely customized full save (from the in-game registry editor) is never
  touched.
- The atlas bake is verified by automated checks: **461 layers, 12,475 distinct
  colors, 0 debug tiles** - run `./play-linux-mac.sh --atlas atlas.png` yourself
  to see every block texture in one PNG.

Are textures loading properly? Yes - terrain art is 100% procedural paint
recipes + PNG tiles baked into a texture array at boot (the `--atlas` dump is
the proof). Do mobs have texture maps? By design they do NOT use PNG textures:
mobs/machines are colored cuboid rigs (`boxmodels/*.json`) with a 12-material
palette, and all surface detail is generated in the shader. That is the
canonical "entity material law" of this game.

### 3. Controls now follow the canon law (Track 1)
- **Left Ctrl** = SPRINT (ground sprint + flight speed boost)
- **Left Shift** = CROUCH on ground, **DESCEND (-Y)** while flying
- **Space** = JUMP on ground, **ASCEND (+Y)** while flying
- Left Shift never sprints. Your old controls.json is migrated automatically
  once (custom binds other than sprint/sneak are preserved).

### 4. Two new docs for AI-assisted engine work (in `docs/`)
- `docs/STRATA_ENGINE_STACK.md` - the complete, verified stack map: runtime,
  threads, render pipeline, UBO bindings, package-by-package map, data formats,
  extension points, and explicit "canon delta" notes where popular spec docs
  disagree with the real code.
- `docs/STRATA_120FPS_OPTIMIZATION_REPORT.md` - what is already optimized, the
  verified bottleneck list, 120/144/240 FPS frame budgets, and a prioritized
  implementation backlog with exact file/class anchors (interpolation alpha,
  FramePacer, upload budgets, MDI, frustum culling, zero-alloc gates).

## Verification (all green before shipping)

- HeadlessTest: **1165/1165** (up from 1157; new checks: boot-probe integrity,
  atlas color audit, trimmed-registry auto-heal, canon keybind law).
- GLGate visual: **17/17** (world, all 8 bosses, machines, UI, lighting) on a
  fresh world.
- Self-healing launcher tested end-to-end against a deliberately broken install
  (missing `StallWatchdog$QueueDepths.class`): detected, rebuilt, launched.

## If anything still fails

- Boot fails -> run `./play-linux-mac.sh --rebuild` once (needs a JDK).
- `--verify` reports missing files -> re-extract the FULL v5.6.2 zip over your
  folder first, then re-apply this patch.
- Include `crash.log` and the terminal output when reporting.
