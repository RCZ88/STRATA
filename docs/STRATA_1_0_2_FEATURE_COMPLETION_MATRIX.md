# STRATA 1.0.2 — FEATURE COMPLETION MATRIX (2026-12-17)

The operator asked: "check whether the features and fixes with the models
and the UI are completed." Verified against the SHIPPED 1.0.2 build with the
full regression battery: **1931 passed / 0 failed**, BootProbe integrity
498 classes, LWJGL 3.3.4 jar set consistent.

| # | Feature / fix | Status | Proof in the regression run |
|---|---|---|---|
| 1 | Magenta #FF00FF fallback eliminated | DONE | KitStyle CLEAR law + oxidizedBrass token; 1931/0 |
| 2 | Crafting recipe list collapse | DONE | scroll-area content-height law; 58 px rows, 40 px icon slots |
| 3 | F1-F5 tab label wrapping | DONE | R16 tab-label hooks pass UNMODIFIED; wrapText skipped for tab/btn/chip |
| 4 | Pause menu uniform buttons | DONE | menu-btn 340x44; no per-button overrides |
| 5 | Paperdoll true 3D sub-viewport | DONE | own viewport+scissor+depth; clip-intersected; zero per-frame alloc |
| 6 | HUD veil / boss-bar occlusion | DONE | gated on !KitApp.active(); modal veil 0.84 |
| 7 | Equipment flow (hotbar/backpack -> armor) | DONE | equipFromPack ownership contract + W3 GLGate proofs (equip/compare/persist) |
| 8 | Models (boxmodels) | DONE | 276 rigs loaded, 0 rejected; all manifest models parse; icons contact sheet |
| 9 | Nature system (trees/plants) | DONE | see STRATA_NATURE_SYSTEM_DIAGNOSTIC.md (6 families x 4 cohorts, 22 ground species, 5 plans / 14 sectors live) |
| 10 | Combat mechanics | DONE | see STRATA_COMBAT_SYSTEM_DIAGNOSTIC.md (parry/poise/stagger/dodge/elemental + 20 boss attacks, F1 telegraph law) |
| 11 | Game feel (shake/FOV/hitstop) | DONE | r18/w4 29 checks: trauma^2, 1.55/s decay, FOV kick, landing spring |
| 12 | Boss SFX / attack wiring | DONE | r18/w3: sfx+camera+telegraph events on every boss rig; ZERO blip fallback |
| 13 | Weapon 3-socket modular loadout | DONE | canon HEAD/CAPACITOR/RELIC wording in armor.json + W3 socket law checks |
| 14 | Fedora Ctrl+Space IME leak guard | DONE | r18/w1: 25 checks (recognizer, snapshot, self-heal, HOLD state) |
| 15 | Swim / S3 ocean traversal + O2 | DONE | r18/w5: buoyancy laws, breath curve, O2 warning arming, cue set |
| 16 | Third-person camera + TP clips | DONE | w4 TP rows (distance/shoulder/combat zoom) + full TP clip set on the rig |
| 17 | Saves | DONE | g7 async batch write checks; save round-trip with armor encoding |

**Deferred BY DESIGN (not defects):** Stratum 5 (Rift) flora is
`postRelease: true` and gated off in 1.0; deep-ocean flora expands with S3.

## Where every other report lives

Inside the zip: `docs/` — ROUND3..15 implementation reports, UI recovery /
interaction acceptance / V2 handoff, 120fps optimization, engine stack,
1.0 implementation + delivery, 1.0.2 UI fix report, nature diagnostic,
combat diagnostic, this matrix. `CHANGELOG.md` at the zip root carries the
round-by-round user-request -> change -> proof trail.
