# TERRAFLUX — "Shards of the Fallen Sun" Design Plan

> **SUPERSEDED — HISTORICAL.** This is the pre-STRATA Terraflux-era plan and
> no longer governs any decision. The single source of truth is
> **`docs/STRATA_V5_2_CONTRACT.md` (STRATA Design Bible v5.2 Canon & Agent
> Contract)**, which supersedes the STRATA v5.1 bible and this document
> wherever they conflict. Read that first; this file remains for history only.

An Elden-Ring-flavored progression layer on top of the limitless voxel world.
Free exploration stays the core; challenge and rewards are *discovered*, never forced.

## 1. Vision & Pillars

1. **Limitless world, layered danger.** The terrain is infinite. Danger is not gated by
   invisible walls but by *distance from the spawn beacon*, *depth below the surface*, and
   *night time*. Walk far enough in any direction and the world quietly escalates.
2. **Discovery beats grinding.** Shrines, ruins and boss sigils are found by exploring,
   not by a quest arrow. Each discovery grants something permanent (perk, map fragment,
   lore, crafting recipe).
3. **Death is a lesson, not a punishment.** On death you drop a "Shard Cache" at the spot
   holding your flux currency — one retrieval run, Elden Ring style. Terrain edits persist
   (the Journal/rewind system already stores them).
4. **Builds matter.** Attributes + gear affixes + traversal skills support melee, ranged,
   miner, builder and sorcery-style ("Resonance") playstyles.

## 2. Core Loop

Explore -> Discover (shrine / ruin / bounty board) -> Prepare (craft, upgrade, stock up)
-> Challenge (mob camp -> dungeon -> boss sigil) -> Empower (loot, attribute points,
traversal skill) -> reach a farther/deeper region -> repeat.

The RTX day/night cycle drives tension: nights raise spawn rates and bring elite packs;
shrines create safe light zones (the existing block-light system feeds mob despawn rules).

## 3. World Tiers (implicit, visible through environment only)

| Tier | Where | Mood | Mobs | Boss Sigil |
|------|-------|------|------|-----------|
| T0 Verdant Start | spawn ring ~600 blocks | calm meadows/forest | husk, grazer | - |
| T1 Whitewood | beyond ~600 | pale forest, fog | stalker, husk archer | The Husk King |
| T2 Shattered Highlands | hills + floating rubble | wind, storms | brute, wisp | Stormheart Colossus |
| T3 Ember Deeps | y < 32 lava strata | heat, ember particles | spitter, cinder husk | Embermaw |
| T4 The Pale Hour | night-only invasion events | dark | pale variants of all | The Pale Warden |

Tier = spawn table + affix chance + loot table selection. No hard gates; a skilled T0
player can technically reach a T3 boss, the world just escalates density/HP/damage.

## 4. Quests (two sources, no checklist HUD)

- **Authored chain "The Sunken Forge" (intro, ~5 steps):** wake at the Beacon -> light 3
  standing stones nearby -> survive one night -> follow the ghost-fire to a ruin -> claim
  the first Resonance shard (unlocks the upgrade menu). Teaches every system diegetically.
- **Procedural bounty boards at shrines:** 3 randomized bounties refresh per visit
  (cull N of X, deliver Y, liberate camp, activate sigil). Rewards: flux shards, gear,
  map fragments pointing at real POIs in the world.

Quest state lives in `bf/game/Quests.java` + persists through the existing Journal.
UI: toasts + journal tab only. No minimap, no waypoint beams — compass hints only.

## 5. Mobs (start with 8 archetypes)

| Mob | Tier | Behavior | Threat |
|-----|------|----------|--------|
| Grazer | T0 | flees, drops meat/hide | passive |
| Glowmoth | T0 | attracted to light, ambient | passive |
| Husk | T0-T1 | walk-up melee, telegraphed windup | low |
| Stalker | T1 | crouch-waits in cover, lunges | medium |
| Husk Archer | T1 | keeps range, strafes, retreats | medium |
| Brute | T2 | armored front, guard-break slam | high |
| Wisp | T2 | flies, ranged orb, phases through leaves | medium |
| Spitter | T3 | lava pool denial, long range | high |

- **Elite affixes** (stack up to 2): Armored (+HP, knockback resist), Blazing (fire trail),
  Volatile (death burst), Chrono (short teleport dodge — pairs with the rewind lore).
- **AI**: shared `Mob` base class extending the existing entity system; small state machine
  (idle/wander/aggro/windup/attack/recover/flee) + 16-block voxel A* (reuse Raycast/Aabb).
- **Spawning**: budget per 32x32 area, light-level + tier rules, night surge multiplier,
  no spawns inside shrine light radius.

## 6. Bosses (4 launch bosses)

Common design rules: arena locked by sigil activation, 2-3 phases, every attack is
telegraphed >= 0.5s, HP bar with phase pips via Ui2D, guaranteed loot table + first-kill
unique. Dying to a boss leaves the cache at the arena door (short retrieval loop).

1. **The Husk King** (T1 forest arena): slam chains, summons husks, phase 2 = berserk speed.
2. **Stormheart Colossus** (T2): weak-point crystals on limbs, ground shockwaves, wind push.
3. **Embermaw** (T3 deeps): lava geysers on a timer, adds from magma vents, heat DoT zones.
4. **The Pale Warden** (T4 night event): teleport duelist, copies your last attack pattern
   (uses the Journal's recorded edits/positions as flavor).

## 7. Loot & Rarity

- **Rarity**: Common / Forged / Runed / Mythic (color-coded glow via emissive layer).
- **Affix pool** (1-3 on Runed+): +damage%, +crit, lifesteal, mining yield, move speed,
  flux regen, thorns, night vision, stagger power.
- **Boss uniques** (build changers): Sunsplitter (charged heavy breaks guards),
  Pale Needle (dash becomes a damaging blink), Ember Heart (immune lava 3s after hit),
  Warden's Echo (rewind stores 30s instead of 10s).
- **Currency**: Flux Shards — from kills, caches, bounties. Spent on upgrades/rerolls.

## 8. Progression & Upgrades

- **Attributes** (1 point per level from XP: kills, quests, discoveries):
  Vitality (+HP), Vigor (+stamina), Might (+melee), Focus (+Resonance), Fortune (+rarity rolls).
- **Resonance skill tree** (shrine shards): traversal and utility — Dash, Double Jump,
  Glider Cape, Stone-Sense (nearby ore shimmer), Chrono Shield.
- **Gear upgrade bench** (craftable block): +1..+5 per slot with shards + materials.
- **Torrent equivalent**: "Drift-Strider" — tameable large mount found in T1+, feed to
  befriend, unlocks fast traversal and a dash jump.

## 9. Technical Roadmap (mapped to this codebase)

| Phase | Deliverable | Touches |
|-------|-------------|---------|
| A (done) | runtime fixes: depth, UI flip, W/S, software-GL degrade | Renderer, Main, Player, hud.vert |
| B | Mob base + spawner + 3 mobs (husk, grazer, stalker) | bf/entity/*, bf/game/Spawner.java |
| C | Combat: damage, HP bars (Ui2D), knockback, death caches | bf/entity/*, bf/phys/*, Hud |
| D | Quests v1: intro chain + bounty board UI | bf/game/Quests.java, Journal, Ui2D panels |
| E | Shrines/ruins/bounty boards as WorldGen decorations | bf/world/WorldGen.java |
| F | Boss 1 (Husk King): arena, FSM phases, loot table | bf/game/Bosses.java, particles |
| G | Attributes + Resonance tree + upgrade bench block | bf/game/Progress.java, Blocks, Hud |
| H | Affix loot + rarity glow + Drift-Strider mount | bf/game/Loot.java, entity |

Phase B-H each land as paste-in patches like the bug fixes; every phase keeps the game
runnable. Save data rides on the Journal so rewind keeps working for mobs and quests.

## 10. Starter Numbers (tunable constants, one file)

- Husk: HP 20, dmg 4, speed 3.2 | Stalker: HP 14, dmg 7, lunge 8 blocks | Brute: HP 60,
  dmg 12, armor 30% | Wisp: HP 16, orb 6 | Spitter: HP 24, pool 3 dps.
- XP curve: level n needs 40 * n^1.35; kill XP = tier * 8 (elite x3, boss x40).
- Flask equivalent: "Ember Vial" charges 3, refills at shrines, heals 25% HP over 1.2s.
- Night surge: spawn budget x2.5, elite chance 8% -> 20%.
- Boss HP: T1 400, T2 900, T3 1600, T4 2400; enrage timers none — aggression ramps instead.
