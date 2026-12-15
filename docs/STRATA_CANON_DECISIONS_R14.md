# STRATA CANON DECISIONS - R14 RULING DOCUMENT (TRACK F)

**Status: RECOMMENDATIONS FOR APPROVAL. Every ruling below quotes the
conflicting sources, shows the shipped implementation, names the save-
migration consequence and lists affected systems. Code changes marked
BLOCKED stay blocked until the canon owner approves.**

Register issues resolved by this document: `machine-set-id-mismatch`,
`boss-hp-spec-game-mismatch`, `weapon-system-scope-conflict`,
`boss-size-ruling`, `legacy-boss-canon-conflict`, `hydro-machine-triplication`,
`mob-roster-spawn-tables`, `npc-cast-implementation`,
`night-debt-formula-conflict`, `light-law-torch-brightness`,
`spec-version-canon-conflicts`, `verification-gate-suite-authority`
(+ `surface-nets-structural-pass` fractional precision: see
`docs/STRATA_FRACTIONAL_GEOMETRY_DECISION.md`).

---

## D1. Machine set + block ID allocation

**Conflict.** Spec: "The spec locks 16 machines to block IDs 193-208; the game
has 16 machines - but a DIFFERENT 16, on different IDs (mag_rail_plate on
193, buried_conduit on 194, grid_lamp on 195...), and spec field blocks are
displaced everywhere (cooled_ingot should be 176, game 184; coolant_pipe
177 vs 185; vent_basalt 183 vs 179; mirror_panel 185 vs 190...)."

**Implementation (live).** `machines.json` loads 29 machine defs (14 legacy
+ 13 `mach_*` pillars + 2 shared), block 209 = the R12-locked S3 abyssal
seabed, 108 = workbench. Every machine block, texture sidecar and structure
in the shipped assets is bound to the game's IDs; worldgen A/B SHA parity is
locked to them.

**Save consequence.** Renumbering block IDs rewrites every stored world
(SaveManager stores block ints); every DesignBridge model/texture sidecar,
structure JSON, machine screen and recipe that names or numbers a machine
must be re-shipped together.

**RECOMMENDED RULING.** Re-bless the SHIPPED allocation as canon: block IDs
are engine-internal, save-locked and invisible to the player; the spec's
193-208 table predates the shipped set. Amend the spec table to the live
mapping (annex A). The spec's missing pillar features (Refine pillar
doubling, MNA 24 V tiers) become FEATURE work on the shipped IDs - never an
ID migration.

**Affected:** BlockRegistry, machines.json, DesignBridge sidecars, recipes,
worldgen structures, SaveManager. **BLOCKED:** any renumbering PR.

---

## D2. Boss HP: spec JSONs vs game values

**Conflict.** "Game boss HP is 5-13x lower than spec (Bramble 200 vs 1400):
the spec JSONs were never loaded into the game; bosses.json holds the legacy
numbers."

**Implementation (live, R14-verified).** `worldgen/bosses.json` (the file the
game reads) carries bramble_sentinel 1400, valkor_iron_colossus 3200, ophir
4200, solis_zero 5000, kiln_warden 260, furnace_foreman_k9 600,
bathysphere_warden 450, twin_relay_wardens 380. `MobManager.spawnBossById`
OVERRIDES the class defaults with `BossDef.health` at spawn time. The class
constants (e.g. 200) are unreachable defaults on the catalog path.

**RECOMMENDED RULING.** `worldgen/bosses.json` IS canon (its numbers already
match the spec intent). Class HP constants stay as defensive defaults only.
Register entry updates from `unknown` to `fixed_verified` with this evidence.

**Affected:** MobManager, entity classes, bossdoc gate. **BLOCKED:** nothing.

---

## D3. Weapon scope: 3-slot modular kit vs 10-weapon Mk ladder

**Conflict.** "The spec's 1.0 scope is a 3-slot modular weapon kit - 1 Head
(Cutter Blade / Arc Pike / Breaker Maul) + 1 Capacitor + 1 Boss Relic,
upgraded Mk I->III on the arc_calibration_lathe, with the 10-weapon
4-socket system explicitly post-1.0. The game ships all 10 weapons with a
Mk1->Mk4 A/B-branch ladder."

**Implementation (live).** `weapons.json` ships exactly 10 weapons, and the
FILE ITSELF labels every socket-unlock and A/B branch entry
`"release": "post1.0"`. `WeaponLoadout` (3 sockets: HEAD/CAPACITOR/RELIC,
heads cutter_blade/arc_pike/breaker_maul) exists as data + helper API but
has NO persisted runtime instance and NO production mutation path; the R14
armor screen renders it display-only. All 10 weapons have live recipes,
viewmodels, R12 dedicated textures and Mk ladder upgrades.

**RECOMMENDED RULING.** 1.0 = the shipped 10-weapon Mk ladder (the spec's
own "post-1.0" markers in weapons.json agree). The 3-slot modular kit is
the sanctioned post-1.0 successor: keep `WeaponLoadout` as the frozen data
surface, do not build mutation UI before the 1.0 gate closes.

**Affected:** WeaponLoadout, weapons.json, arc_calibration_lathe, armor
screen (display-only notice). **BLOCKED:** loadout socket mutation UI;
recipe/loot for heads/capacitors/relics.

---

## D4. Boss size

**Conflict.** "You previously said the bosses are too big and must shrink -
but the spec explicitly sizes Valkor at 14 m / 160x224x128 vox and Ophir at
~24 m; what size do you actually want?"

**Implementation (live).** R12 shipped per-boss `worldScale` factors and the
bossdoc orbit captures; entity-anchor classification fixed the +0.5 m orbit
defect (80 keys). Bosses render at their current rig+scale combination.

**RECOMMENDED RULING.** Boss SIZE follows the SPEC vox numbers (Valkor 14 m,
Ophir ~24 m) - the "too big" feedback referred to the pre-R12 overshoot
(orbit/anchor misclassification), not the spec sizes. Any further size change
must come with a target number per boss; "smaller" without a number is not a
ruling.

**Affected:** MobManager scale factors, bossdoc captures. **BLOCKED:** any
scale change without an approved target table.

---

## D5. Legacy bosses / duplicated Valkor

**Conflict.** "Are legacy husk_king, valkor and iron_colossus (as separate
mini-bosses) still canon... VALKOR exists as two different bosses;
husk_king is hand-coded shapes with no model; kiln_warden is a spec base
mob but a game boss (90 HP)."

**Implementation (live).** `spawnBossById` still resolves HUSK_KING,
VALKOR (legacy), IRON_COLOSSUS, KILN_WARDEN and the 4 anchors + 3 elites.
kiln_warden health now reads 260 in bosses.json (the 90 HP figure in the
register predates the catalog). drawHuskKing hand-coded rendering survives.

**RECOMMENDED RULING.** Canon cast = 4 anchors + kiln_warden (regional
overboss) + 3 elites. Legacy husk_king / valkor / iron_colossus become
DEPRECATED spawn kinds: keep the classes (saves may contain them) but remove
them from catalogs, arenas and quest text in a content pass. The two-Valkor
identity conflict resolves by renaming the legacy `VALKOR` kind to
`LEGACY_VALKOR_PRESERVATION` in a code pass (spawn-name only, no save
impact).

**Affected:** MobManager resolveBossId, campaign milestones, arenas.
**BLOCKED:** catalog text changes until the content pass is scheduled.

---

## D6. Hydro machine triplication

**Conflict.** "Three hydro machines coexist (hydro_turbine, waterwheel_gen,
waterwheel_generator); the spec has one. Which survive?"

**Implementation (live).** machines.json carries `waterwheel_gen` (legacy)
and `mach_waterwheel_gen` (pillar), each with boxmodel + machine screen
duplicates; `hydro_turbine` exists in the hydro/electrical layer.

**RECOMMENDED RULING.** One machine per function per tier: keep
`mach_waterwheel_gen` as the pillar machine (it has the `_manifest` parity
entry) and keep `waterwheel_gen` only if a region/campaign recipe still
references it; otherwise deprecate with a recipe alias (recipes can redirect
without save impact). `hydro_turbine` stays an electrical-system component
(name-internal), not a placeable duplicate.

**Affected:** machines.json, recipes, boxmodel manifests. **BLOCKED:**
deletion until the recipe-reference trace completes (Track G rule: no
destructive cleanup without traced references).

---

## D7. Mob roster + spawn tables

**Conflict.** "Six legacy mobs (husk, grazzer, cinder, stalker,
gloom_stalker, feral_automaton) + critter_45a1 fill the spawn tables but
appear in no spec... S3 spawns GLOOM_LURKER (wrong region per spec) and S4
spawns GLOOM_STALKER (legacy). Delete, or bless as canon fauna?"

**Implementation (live).** `worldgen/spawns.json` region tables include the
legacy six; R12 already re-identified weld_hound off gloom_stalker and
authored five flora variants, proving the roster is player-visible content.

**RECOMMENDED RULING.** Bless the shipped roster as canon fauna EXCEPT for
the two region violations: S3 spawns its spec set (deep/abyssal fauna),
S4 keeps gloom_stalker only if the S4 spec names it, else swaps to the S4
native. Roster deletion is OFF the table (they are live, rendered, named
content); spec-side roster tables get amended to the shipped set.

**Affected:** spawns.json, per-mob data files (Track G). **BLOCKED:** none
(the S3/S4 table fix is implementable once its spec row is confirmed).

---

## D8. NPC cast

**Conflict.** "Four mutually exclusive NPC casts (spec UNIT-07/Dr.
Okafor/Sol-Remnant + 3 specialists vs the game's 3 different NPC models
npc_sluice_keeper/npc_relay_surveyor/npc_unit_1740 vs campaign-scheduled
Kaelen with a beacon prop but no model)."

**Implementation (live).** `story/npcs.json` ships ALL SEVEN ids: npc_kaelen,
npc_unit_07, npc_okafor, npc_sol_remnant, npc_sluice_keeper,
npc_relay_surveyor, npc_unit_1740 - the R14 audit shows the casts were
merged, not exclusive. Boot prints "[story] NPCs 1/7 live" (Kaelen), so 6
are data-present but not world-placed.

**RECOMMENDED RULING.** One cast of seven: the spec names + the game's three
models are the same people where model keys exist; npc_kaelen needs its model
authored (register `npc-kaelen-model`), npc_unit_07/okafor/sol_remnant place
on campaign milestones (already scheduled in campaign_milestones.json).
No deletion.

**Affected:** NpcManager, campaign schedule, boxmodel backlog.
**BLOCKED:** the Kaelen model authoring task stays queued (Track G).

---

## D9. Night Debt formula

**Conflict.** "Spec: Night Debt = sum(W_delivered) / 1000 kW
(great_sluice_dam full output) x philosophyMult, warnings at 0.5/1.0/2.0/4.0.
Game (night_debt.json): referenceWattage = 1140 W (substation 60 + dam 720 +
4 floodlights x 90), tiers 1.0/2.0/3.5/5.5, philosophy 0.6/1.5."

**Implementation (live).** `night_debt.json` declares itself
"STRATA v5.2 Night Debt calibration - the ONLY tunables the v5.2 contract
blesses (docs/STRATA_V5_2_CONTRACT.md s3.2)... LIVE: read by
bf.world.NightDebtSystem (Stage D1)". Tier 0..4 mapped; frontier spawn
weight 1.5/tier; tide + territory blocks present.

**RECOMMENDED RULING.** The GAME's 1140 W / tiers 1.0/2.0/3.5/5.5 are canon
(live system + blessed tunables). The spec's 1000 kW scale is a different
genre of number (dam FULL OUTPUT vs frontier draw) - the two formulas are
not reconcilable by rescaling; the spec row is superseded. Tide warnings
(0.5/1.0/2.0/4.0) may be adopted as FRACTIONS of tier thresholds if the
wildlife-flee feature wants earlier signals.

**Affected:** NightDebtSystem, tide warning wiring (Track G).
**BLOCKED:** the tide pre-warning feature until this ruling is approved.

---

## D10. Light Law + torch brightness

**Conflict.** "The spec says player-craftable fire torches must clamp at
light <= 7 (only GRID light reaches 12-15 and burns Gloomed); the user also
reported 'light blocks too dark' - the same rule biting. Brighter
early-game light is a spec change (e.g. fire light <= 9), not a bug fix -
say the number."

**Implementation (live).** `LightLaw.BURN_LIGHT_THRESHOLD = 12`
(block 103 = torch); grid light reaches 12-15 (ui_theme.json Locks the
Light Law semantics into the UI palette too). Torch light clamps at the
fire band.

**RECOMMENDED RULING.** Keep the Law as designed: fire <= 7, grid 12-15.
The darkness the user reports is INTENTIONAL (the game's core tension:
Night Debt punishes under-lit frontiers). If playtest still demands relief,
the sanctioned knob is a NEW early-game lamp (e.g. a grid-tethered
`field_tether_stake` aura range bump), NOT raising the fire clamp - the
clamp is what makes grid power valuable.

**Affected:** LightLaw, blocks.json light values, worldgen light channel.
**BLOCKED:** any fire-light range change.

---

## D11. Fractional geometry precision

**RESOLVED AS A SEPARATE TECHNICAL RULING:**
`docs/STRATA_FRACTIONAL_GEOMETRY_DECISION.md` (keep the shipped 1/8 terrain
step; amend the spec; BLOCKED: precision changes + the structural-pass
mesh rework).

---

## D12. Version canon + the authoritative verification-gate suite

**Conflict.** "The sync header says v7.0 Part 1 + v8.0 Part 2 are canon and
everything older is archived - but the working repo also consults
docs/STRATA_V5_2_CONTRACT.md... the v6.0 geomorphology spec and a handoff
doc describing a different feature set. At least 3 live sources of truth
disagree." And: "which gate suite is authoritative now - the handoff's
1088 checks or the spec's 608+Phase0+sT set? They are not the same list."

**Implementation (live).** HeadlessTest runs 1608 checks (R14), GLGate runs
the capture gates, DesignBridge parity gates run from scripts/round10; the
v5.2 contract is blessed by night_debt.json for ITS tunables only; the
v6.0 spec's sT/seamGate checks were never written.

**RECOMMENDED RULING.** Source-of-truth ladder, in order:
1. **The running game + its shipped JSON resources** (they are what players
   play and what the regression battery locks).
2. **This decision document** for cross-source conflicts.
3. `docs/STRATA_V5_2_CONTRACT.md` ONLY for the tunables it explicitly
   blesses (night debt).
4. v6.0/v7.0/v8.0 text specs: aspirational feature design, never numeric
   authority where the game disagrees (they are the source for FUTURE
   features: arenas, micro-crag, sT terrain).

The authoritative gate suite = the SHIPPED battery (HeadlessTest 1608 + the
GLGate modes + DesignBridge parity + the round-specific scripts). The
spec's 608+Phase0+sT gate list is superseded; any check still wanted from it
must be ported into HeadlessTest/GLGate first (the sT seam checks fold into
the D11 parity checks where applicable).

**Affected:** docs/ headers, register maintenance, every future round.
**BLOCKED:** none - this ruling is procedural.

---

## Annex A - machine/block ID canon table (to be produced on approval)

The live ID map is emitted by BlockRegistry at boot and by
`HeadlessTest`'s registry group; on approval of D1 the spec annex replaces
its 193-208 table with that emission (mechanical, no code change).
