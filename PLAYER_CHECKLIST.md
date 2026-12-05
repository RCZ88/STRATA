# STRATA v5.6.1 — PLAYER CHECKLIST

Fix-first pass (no new feature systems). Each item: **what changed** and **how
you verify it in-game**. Numbers in brackets refer to your report.

## 1. Boot crash (your posted log)

- [ ] The game starts even if a broken `blocks.json` sits in the game folder.
      If one exists it is backed up to `blocks.json.broken.bak` and the packaged
      registry loads instead; bad block defs render magenta/green debug tiles
      instead of crashing.

## 2. Controls [sprint / fly boost]

- [ ] **SHIFT sprints** on foot (walk speed ~1.5x, uses stamina in survival).
- [ ] **SHIFT boosts flight ~2.1x** in creative — press F (or double-space) to
      fly, hold W, hold SHIFT: clearly faster.
- [ ] **SHIFT no longer DESCENDS while flying** (old bug). SPACE = up, C = down.
- [ ] **CTRL does nothing in-game** anymore. If your old controls.json had
      sprint on CTRL, the game migrates it to SHIFT at first boot and logs
      `[keybinds] SPRINT was on CTRL - moved to ...`. Ctrl+Space / Ctrl+W no
      longer conflict while playing.
- [ ] Console (T): `/help` shows the new command list.

## 3. UI mouse [GUI control stealing, invisible cursor]

- [ ] Right-click a machine (crusher/smelter/brazier/floodlight/capacitor or
      the lathe): the **cursor becomes visible**, mouse-look stops, WASD stops.
- [ ] Press ESC or E: panel closes, **cursor recaptures automatically** (also
      recaptures itself if the machine breaks while the panel is open).
- [ ] Clicking inside a panel can no longer fire the weapon / break blocks
      through the UI.
- [ ] Inventory (E) and Menu (ESC) behave as before, cursor visible.

## 4. Bosses [invisible, self-neutralizing]

- [ ] Spawn one: `/boss bramble_sentinel`, `/boss valkor`, `/boss husk_king`.
- [ ] Walk 150+ blocks away and come back: **the boss is still there**
      (distance despawn removed for bosses).
- [ ] At night / in shade the boss is **clearly visible** (ambient floor raised).
- [ ] `/boss tp` teleports you onto the boss so you can always find it.
- [ ] Known remaining gap (asset track, in the report): `bramble_sentinel`
      still uses the moss_stalker rig and `husk_king` is a coded box rig.

## 5. Machine animations [none were playing]

- [ ] Power a **floodlight tower** (or watch one on the starter worksite grid):
      the head sweeps (`sweep_scan` clip now plays when powered).
- [ ] **Arc brazier** flames pulse (`ember_pulse`), **conveyor belt** runs its
      belt loop, capacitor bank pulses with grid charge — machines that were
      frozen now animate. Powered machines animate faster than idle ones.

## 6. World / lighting [too dark, render distance]

- [ ] Console: `/brightness 1.3` (or Settings > GRAPHICS > exposure row) — the
      whole scene lifts. Range 0.5..2.5, default 1.0.
- [ ] Console: `/rd 24` — render distance goes to 24 chunks (cap raised from
      16 to 32). Heavy — drop it back if fps suffers.
- [ ] First-run default preset is now **MEDIUM** (voxel GI off) — this alone
      removes most of the "water/relight = slideshow" stalls from BUG reports;
      pick HIGH/ULTRA again in Settings if your GPU is fine with it.

## 7. Commands [time, gamemode, difficulty, teleport]

- [ ] `/time noon`, `/time night`, `/time set 0..24000`, `/time add 500` —
      note `midnight` is now actually deep night (it used to resolve to dusk).
- [ ] `/gamemode creative` / `/gamemode survival` (or press M).
- [ ] `/difficulty peaceful` — hostile ambient spawns stop and existing ones
      despawn; `/difficulty easy|normal|hard` scales mob damage (0.7x / 1.0x /
      1.4x). Bosses are unaffected by peaceful (they are player-summoned).
- [ ] `/tp region <id>` / `/tp landmark <id>` land you on a safe surface deck
      (existing behavior, re-verified — if you still get stuck anywhere, send
      me the exact command + seed).

## 8. Graphics vs resolution [two separate things]

- [ ] Settings > GRAPHICS: choosing LOW/MEDIUM/HIGH/ULTRA **no longer changes
      your render scale or resolution** — those are separate rows now.
- [ ] BLOOM is OFF/LOW/HIGH (was just on/off).
- [ ] WINDOW ASPECT default is MONITOR (follows your screen); fixed ratios
      (16:9, 21:9...) letterbox if you want them.

## 9. Scroll [inverted]

- [ ] Settings panel: wheel-up scrolls the list UP (was inverted).
- [ ] Inventory catalog / console / hotbar unchanged.

## 10. GPU / performance [Intel Arc still rendering]

- [ ] Read `GPU-HELP.txt` (in the zip root) — 5 steps in order. The one that
      actually routes OpenGL games on Optimus laptops is **NVIDIA Control Panel
      > Manage 3D Settings > Program Settings > OpenGL rendering GPU**.
- [ ] In game: `T` then `/gpu verify` shows the live adapter (`GL_RENDERER`)
      and tells you the exact next action. F3 shows it too.
- [ ] If `GL_RENDERER` says "llvmpipe" / "Microsoft Basic Render Driver", the
      driver fell back to software rendering — clean-reinstall the NVIDIA
      driver.

## 11. World [oceans, floating trees, flat terrain, chunk vanish]

- [ ] **NEW WORLD** (or `/regen`): noticeably less ocean, more coastline.
- [ ] Trees stand ON the ground (no trunks floating over carved terrain).
- [ ] Terrain reads less "perfectly symmetric": domain-warped ridges, rougher
      close-up slopes. If it is still too smooth for your taste, that is the
      v6.0 geomorphology spec (5-layer chaos stack) — say the word and it
      lands next.
- [ ] **Break any block** (including stairs/columns/machine-adjacent): the
      chunk must NEVER go invisible now. Mesh uploads keep the old mesh until
      the new one is fully built, and any upload failure is logged with a real
      stack trace instead of silently emptying the chunk.
- [ ] Water visual glitches: if you still see missing water textures, send a
      screenshot + seed — the water shader draws procedurally (no texture file
      involved), so I need to see which state it is in.

## 12. Chisel / shapes [stuck on same block]

- [ ] Hold a building block, press G: cycles FULL CUBE -> HALF SLAB ->
      QUARTER PLATE -> STAIR -> ... with a toast each press; R rotates; X/ESC
      exits; place with right-click.
- [ ] If the placed block ignores the shape, look for the toast
      "SHAPING NEEDS A RESHAPE CHISEL" (survival requires the chisel tool) or
      "FORM LOCKED: CUBE ONLY" (some materials are shape-locked by design).
- [ ] If switching still ever gets stuck: hold SHIFT? No — shapes cycle with
      G regardless; but note **ALT+wheel** changes block HEIGHT step while in
      build mode, which can feel like "the wheel does nothing to the hotbar".
      If you can reproduce a stuck state, tell me the exact key sequence.

## Notes on your existing save

Worldgen changes (land ratio, warp, tree anchoring) apply to **newly generated
chunks**. Your modified chunks keep their saved layout, so an old world shows
seams where old meets new. Cleanest: start a fresh world for the new terrain
and keep the old one for your builds.

## Still open (tracked, not forgotten)

- Water-state hydrodynamics + flowing river physics: v6.0 spec section 2, big
  engine work, queued as its own pass.
- Machine/boss image textures: needs the cuboid-UV renderer feature (see the
  ASSET-JSON-REPORT.md section 5.1/7).
- Per-machine `animPowered`/`animIdle` fields: engine ready, JSON fields to
  author.
- Boot-time asset validator (warns on unknown bones/clips/recipes).
