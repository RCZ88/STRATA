# PHASE 10 HANDOFF — Input Repair + Combat Core + Crafting Ladder + Story Layer

Nov 30, 2026. Gate: **880/880 HeadlessTest checks green** (`java -cp build/classes:src/main/resources:libs/* bf.debug.HeadlessTest`).

## 1. Input repair (your report: ESC dead, ALT pointer, Ctrl+Space)

- **ESC FIXED (root cause found):** the Phase-2 keybind table wrote ESC as ASCII `27`, but GLFW's real Escape code is **256**. PAUSE was bound to a dead value, so ESC never opened the menu and the pointer could never be released. The code table is corrected (ESC=256, TAB=258, BACKSPACE=259) and a scrub in `Keybinds` remaps any stale `27` in an existing `controls.json` to 256 — your save fixes itself on first boot.
- **ALT = mouse pointer (new, always-on):** tap ALT while playing → pointer frees; tap ALT while free → recaptures; hold ALT → sprint (no flicker, 300 ms tap threshold). Right-ALT works too. Clicking LMB still recaptures.
- **Focus loss:** alt-tabbing out now ALWAYS frees the pointer (`glfwSetWindowFocusCallback`), so the "stuck invisible cursor" state cannot recur.
- **Ctrl+Space (Windows IME):** the game now detaches the Windows IME from the game window at boot (`bf.util.WinIme` → `ImmAssociateContext(hwnd, NULL)` via LWJGL's native-call bridge — no new dependency). OS IME hotkeys (Ctrl+Space, Alt+Shift) no longer fire while STRATA has focus. Self-healing: if imm32 is missing, one log line and the game runs as before.
- Bonus: typing in the recipe search no longer closes the inventory (E) or pops the console (T) — with text in the field, keys route into the field; ESC still closes, and E closes only when the search is empty.

## 2. Combat core (Combat.md canon, everything that needs no new art)

- **Elements:** `bf.game.Combat` — Kinetic/Arc/Thermal/Lumen. Combos live: Arc-on-Wet chains 4 m at half damage, Thermal-on-Wet steam bursts (8 dmg + 2.5 m stagger), Kinetic-on-Shocked ×2 poise, Lumen strips Gloomed armor and is harmless to machines.
- **Statuses:** Wet (8 s, from water), Burning (5 dmg/s, 4 s, doused by water), Shocked (1.5 s, cannot act), Dimmed (player, 6 s, lantern halved — renderer enforces the halving). **Machine Overload**: Arc poise fills a bar at 50% max poise → 3 s shutdown (Kiln Warden, Iron Colossus, Feral Automaton, apex bosses).
- **The kit:** PARRY = tap **B** (150 ms window, deflect +30 poise to attacker, 55 ms hitstop, Dynamo Core relic loads 3 Arc hits on a parry); BLOCK = hold **B** (30% cut, stamina bleed, guard break staggers); HEAVY = hold LMB ≥ 400 ms (charge-scaled 2.0–2.6×, ×3 poise, Breaker Maul shakes strained structures); RIPOSTE = light ×3 on poise-broken targets and non-elites die; 3-hit light string (3rd ×1.2); HEAL = **N** (1 s channel, +8 half-hearts, 3 charges, damage cancels); dodge canon cost 20; stamina regen 25/s after 600 ms.
- **Rig Charge:** 100 pool. Lantern 0.25/s, breath 2/s, visor 0.5/s, elemental hit 0.5; refills 10/s in grid light ≥ 12; empty rig = dying lantern (light 4) + lethal drowning. HUD: cyan RIG bar + heal-charge pips + status line (DIMMED/GUARD/element/ARC charges).
- **Hitstop:** 2 ticks light, 3 heavy/parry, 5 poise break — the world genuinely freezes (Main tick gate).
- **Weapons:** Cutter Blade / Arc Pike / Breaker Maul (data-driven, craftable at the workbench), 3 capacitors (equip by right-click; 30% conversion, 0.5 rig/hit), 4 boss relics (drop from Valkor/Ophir/Solis-Zero; Warden's Lamp Lumen flash strips Gloom in 4 m; Abyssal Lens equip-ready).
- **Fixes found while in there:** the Kiln Warden's overhead slam AOE **never fired in game** (double windup decrement); fixed. Weakpoint is the canon 2.5×; the heat gauge vents the drum after 3 heavies (or a wet forced vent) exposing it wide for 3 s. Gloom lurkers spawn ≥ 16 m out with a 1.5 s "THE FLOOR RIPPLES NEARBY..." telegraph.

## 3. Crafting ladder + recipe book UX (your flagship ask)

- **The path is now explicit:** pods/surface scrap → drawer basics → craft a **workbench** → power the **first grid light (ERA 1)** → build stakes/pylons/floodlights/thermal cell → deliver **1000 W (ERA 2)** → ore_crusher → thermal_smelter → billets → better tools + machines. Era-3 keys stay armed for post-Valkor. The old "M1/M5 never fire" dead-end is fixed with one-shot proxy writers (`campaignProxiesTick`).
- **New recipes (55 total):** workbench machine tier (relay_pylon, field_tether_stake, floodlight_tower, arc_brazier, camp_transformer_box, ore_crusher, thermal_smelter, blast_furnace, waterwheel_generator, conveyor, capacitor_bank, dynamo_core, catenary_pylon, sentry_turret, oscilloscope, mag_boots), all three weapon heads, all three capacitors, the missing tool families (wooden/stone/copper/diamond gaps), glass paths (drawer + smelter).
- **Recipe book rebuilt:** the two click-mapping bugs fixed (hit-test offset + short loop), the drawer scrolls its own list (the old clamp hid half the recipes), text search, category chips, CRAFTABLE-ONLY switch, per-ingredient green/red have/need counts (no truncation), WORKBENCH/ERA badges with the exact unlock phrase, hover spec card (description + full ledger), honest toasts (missing vs bench vs era), and `Crafting.craft` now rolls back cleanly instead of eating ingredients.

## 4. Story layer (everything code-side that needs no art)

- **24 barks** (`barks.json`, verbatim canon lines) fire once per seed off ledger triggers via the pub/sub bus, queue serially, and render on a wrapping subtitle band with the `[RADIO]` mark (spoken-in-hub once the NPC bodies land). Game-start bark, first-night, Night-Debt tiers, boss defeats, logs read — wired.
- **12 relay-console logs** (`relay_logs.json`, verbatim): right-click a **powered** oscilloscope console or relay pylon → the next unheard log plays as a subtitle and archives in the ledger (`log.heard.*`). Dark consoles play nothing — every log is a reward for engineering.
- **Milestone trigger writers:** `boss.defeated.valkor/ophir/solis_zero` now actually written at kill time; era proxies above; first-night key. Dormant keys (bramble_sentinel, Okafor rescue, mirror hall, Rift Anchor) are armed in `barks.json` and fire the day that content lands.
- Apex bosses drop their canon relics.

## 5. Verification

- **880/880 HeadlessTest** (was 834): +46 checks across three new groups — `phase10CombatChecks` (chain/steam/overload/lumen/rig/kit/vent/weakpoint/capacitors), `phase10CraftingChecks` (era gates, station rules, refund/swap contract), `phase10StoryChecks` (24 barks parse, fire-once, ordering, 12 logs verbatim, read order).
- **UI shots** (`download/phase10_evidence/`, 0 GL errors): recipe book default + search + HUD cluster.
- Packaging: `download/strata_v5.2_phase10_FULL_PROJECT.zip`.

## Known deferrals (no art available — all documented in the combat plan)

Abyssal Lens projectile-reflection (needs live projectiles), Tether-stake respawn points + capacitor mode + 6-stake cap, Night-Debt tier recalibration to 0.5/1.0/2.0/4.0 (deliberate Stage-D1 numbers kept; the test lattice is tuned to them), NPC bodies/routines (assets pending), Rift Anchor levers + endings UI, prism_wraith/loom_knight/conduit_eel/pressure_crab/rusted_scuttler + elites (assets pending — briefs written).
