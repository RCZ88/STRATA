# Terraflux — Roadmap

Where the game goes next, in priority order. M3 (this build) delivered the
rendering/physics/worldgen overhaul; the phases below build on that foundation.

---

## GAME DESIGN — the fun, progressive, limitless Terraflux

**Target feel:** Minecraft's freedom × Elden Ring's structure. One seamless,
seed-derived world; danger and rewards scale with how far you push out; no
quest gates, only carrots. Everything below reuses systems that already exist
in M3 (entity framework, light BFS, the Journal/Chronoshard edit log, the
18-biome map, the two-phase structure generator).

### 1. Core loop
Explore → fight or evade → loot → upgrade → push further out → repeat.
Distance from spawn is the difficulty dial, so the world is endless **by
construction**: no "final biome", just deeper rings.

### 2. Threat rings (the engine of progression)
`TL = floor(distance_from_spawn / 1024 blocks)`, uncapped. TL drives mob stats,
affix counts on loot, dungeon density and rare-biome odds (amethyst wastes,
fractured ridge, ashlands only appear at TL2+). The F3 overlay already knows
player position — TL display is one line.

### 3. Landmark web → dungeons
Every ~256 blocks a point of interest (villages, pyramids, ruins, buried
vaults and swamp huts already generate in M3). Each POI type becomes a themed
dungeon with a guardian, a loot chest tier and a heart-shard chance.

### 4. Bosses (six, each teaching a mechanic)
- **Hollow King** (buried vault): summons skeleton waves — teaches crowd spacing.
- **Sun Tyrant** (desert pyramid): line fire-sweeps — teaches cover and verticality.
- **Drowned Choir** (ocean monument): darkens the water — teaches torch placement.
- **Warden of the Grove** (cherry shrine): heals on your hits — punishes passive play.
- **Ember Colossus** (deep lava cavern): environment damage check — gear gating.
- **The World Serpent**: roams ridges at TL3+; killable anywhere, drops Chronoshard cores.

### 5. Loot & gear
Five tiers: Driftwood → Iron → Verdant → Ember → Chronal. Archetypes: blade
(fast), hammer (breaks guard), bow (arrow entities reuse the raycast), and
Chronoshard tools (rewind-empowered). Procedural affixes — prefix and suffix
pools per slot, seeded per-world like the terrain, so loot is infinite too.

### 6. Upgrades (item-based, no XP bar)
- **Heart shards** (bosses) → +max HP.
- **Attunements** (vaults) → equippable passives: swim speed, step height,
  fall absorb, mining speed, night eyes.
- **Chronoshard tree** → spend rewind time on Stasis (freeze a mob 3 s),
  Echo (ghost replay of your last 10 s of movement), Timeline Dash (blink back).

### 7. Quests as carrots, not gates
A Wandering Cartographer spawns near villages and sells maps to the nearest
dungeon; a Bard hands out 3-act regional arcs that trigger when you first
enter a new TL ring. The Journal doubles as the quest log.

### 8. Endless endgame: Fracture storms
At TL5+, periodic storms corrupt a live region: swapped blocks, harder mobs,
better loot, and a timer — soft roguelike pressure that regenerates content
forever from the seed. The Chronoshard can restore a fractured region **once**.

---


## Phase M4 — Life & Combat (next)
- **Mobs**: entity framework already exists (`bf.entity`); add pathfinding (A* over
  the heightmap), animal spawns per biome (sheep/pig/chicken → wool/food),
  hostile night spawns (zombie/skeleton) with light-level rules (the light engine
  already computes the data needed).
- **Weapons/combat**: attack cooldown, damage stats per tool, bow with arrow
  entities (raycast already exists for projectiles), custom-made gear: ember blade
  (fire aspect from lava interaction), chronoshard blade (pairs with rewind).
- **Health/hunger**: hearts + food, regeneration tied to hunger; death/respawn
  reuses the spawn search.

## Phase M5 — World depth
- **More structures**: mineshafts in cheese caverns, ocean monuments (prismarine +
  sea lanterns are already in the block list), cherry grove shrines.
- **Weather**: rain/snow layers (shader pass + sky state machine), thunder with
  RT-shadow flashes.
- **Seasons & grass tint**: per-biome grass color via a shader tint table.
- **Save format**: chunk serialization to disk (arrays are already flat bytes),
  journal persistence so rewind survives restarts.

## Phase M6 — Rendering round 2
- **Vulkan RT backend**: the compute RT design maps 1:1 to VK_KHR_ray_query;
  replace the 3D voxel texture with an acceleration structure over chunk meshes
  for true triangle-accurate reflections.
- **Voxel Cone Tracing GI** as the "ultra" GI level (the 3D voxel texture is
  already maintained every frame).
- **Shadows cascade for point lights** (lanterns/torches) via the same DDA path.
- **Water flow maps**: pack flow direction into a per-cell texture for current-aligned foam.

## Phase M7 — Game systems
- Crafting (the 108-block registry + categories are the item database).
- Farming growth ticks (wheat already exists as a crop block; sugarcane/cactus spread).
- Simple redstone-ish logic using the existing light BFS infrastructure.
- Multiplayer: journal (Chronoshard) is already an authoritative edit log — it
  doubles as a network replay log.

## Technical debt / notes for the next dev
- `WorldGen.regionCache` is bounded at 96 entries (LRU) — fine for now.
- Fluid updates cap at 4000/tick; large drains ripple over a few seconds by design.
- The RT region texture covers 128×128 chunks around the player (±64 blocks);
  shadows beyond that fall back to 1 (open sky) — acceptable, invisible in practice.
- Shader compile errors print to stderr via GL debug callback; keep `-Dorg.lwjgl.opengl.debug=true`
  handy when editing GLSL.
