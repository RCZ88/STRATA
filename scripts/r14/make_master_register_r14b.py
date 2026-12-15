#!/usr/bin/env python3
"""R14B: extends the Master Engineering Register with this round's deltas.

Adds the R14B issue set (P0 UI/input defects, the tree phantom-anchor root
cause, the design system, the autosave verification, the GPU selector, the
pre-existing seed-4242 water/strata failures discovered by the new probe)
and updates the tree entries that R14B reopened with hard measurements.
Nothing is invented: every entry cites the gate/probe/commit that produced
it. Mirrors all three formats into download/."""
import csv
import json
import os
import shutil

SRC = "/home/z/my-project/docs/STRATA_MASTER_ENGINEERING_REGISTER.json"
OUT_DIR = "/home/z/my-project/docs"
DL_DIR = "/home/z/my-project/download"

rows = json.load(open(SRC))
by_id = {r["id"]: r for r in rows}
print("source rows:", len(rows))

# ------------------------------------------------ status updates (existing ids)
updates = {
    "trees-not-spawning": (
        "fixed_verified",
        "R14B REOPENED + CLOSED the real defect: the greedy Chebyshev-14 spacing "
        "filter ran per DECORATING chunk over its own 3x3 candidate view, so the "
        "same anchor won one chunk's pass and lost the pass of a chunk it must "
        "stamp through - it stamped NOWHERE (measured: 39 'accepted' vs 12 real "
        "trees on seed 4242, 0/5 XL cedars; provenance reported phantom trees). "
        "R14B fix: acceptance is judged once in the OWNER chunk's pass; every "
        "stamping chunk derives the identical verdict. Probe: 60/60 stamped, "
        "60/60 grounded, 0 floating (seed 4242); 63/63 (seed 1337); GLGate trees "
        "mode: 3 cedars captured far/mid/near, surfaceGap=0, materials verified",
    ),
    "structure-placement-anchor-offset": (
        "fixed_verified",
        "R14B NOTE: the R9 authored-anchor contract held for every anchor that "
        "stamps; the R14B phantom-anchor defect was the ACCEPTANCE rule, not the "
        "anchor math (probe: 60/60 stamps exactly at the authored anchor column)",
    ),
}
for rid, (status, evidence) in updates.items():
    r = by_id.get(rid)
    if r is None:
        print("WARN: missing id", rid)
        continue
    r["latest_status"] = status
    r["status_evidence"] = (str(r.get("status_evidence") or "") + " | " + evidence).strip(" |")
    print("updated", rid)

# ------------------------------------------------ new R14B issues
r14b_new = [
    {
        "id": "r14b-p0-giant-profiler-overlay",
        "original_request": "User-reported: huge central performance text covered most of the world in normal play. F3 must be a compact corner overlay; the expanded profiler needs its own toggle.",
        "first_round": "R14B",
        "category": "ui",
        "affected": ["bf/gfx/ProfilerOverlay.java", "bf/gfx/Hud.java", "bf/game/GameState.java", "bf/game/InputController.java"],
        "latest_status": "fixed_verified",
        "status_evidence": "root cause: drawR14Stats received s = 8 * (height/720) - the 8px margin folded into the FONT scale, so glyphs were 40px wide and the panel 2976px wide; GameState.debug also defaulted ON. Fixed the scale to the graphs' 720p baseline, debug defaults OFF, F3 = compact 6-line corner readout with content-measured panel width (the old fixed 348px background let scaled text overflow it), the full 18-line diagnostics moved to the new F4 STATS page (frame graph + E1 metrics + diagnostics), the whole expanded profiler suspends under production screens; default boot verified unobstructed in the uiprod gate (39/0)",
        "remaining_work": "",
        "priority_hint": "high",
    },
    {
        "id": "r14b-p0-cursor-state-machine",
        "original_request": "User-reported: ESC did not release the cursor (menus unusable until a click or Alt), and closing menus left it freed in gameplay. Alt hold/Alt+Tab must work without stuck states.",
        "first_round": "R14B",
        "category": "input",
        "affected": ["bf/game/InputController.java", "bf/ui/kit/KitApp.java"],
        "latest_status": "fixed_verified",
        "status_evidence": "grab polarity was INVERTED at all three KitApp sites (opening captured, closing freed); uiOpen() did not know KitApp screens so Alt stole the cursor under them. Now grab(!active()) everywhere, an explicit CAPTURED/ALT_PEEK/FREED/UI_MODAL state machine (holding Alt temporarily exposes the cursor; release restores capture unless a modal owns it; Alt+Tab leaves it freed for the OS), the v5.9.1 stale-alt + STRATA 1.0 corrections preserved, screens closed by their own buttons recapture via frameUpdate, window focus loss clears Alt/hover state",
        "remaining_work": "",
        "priority_hint": "high",
    },
    {
        "id": "r14b-p0-sticky-hover",
        "original_request": "User-reported: the gold Crafting outline stayed after the pointer left; a click must not permanently convert a button into a selected state.",
        "first_round": "R14B",
        "category": "ui",
        "affected": ["bf/ui/kit/KitApp.java (clearHoverState)", "bf/game/InputController.java (focus callback)"],
        "latest_status": "fixed_verified",
        "status_evidence": "push/pop/close nulled the hover REFERENCE without resetting the element's hovered FIELD, so the clicked button repainted its gold border when you returned. clearHoverState() resets the field + any latched press + tooltips at every screen transition; focus loss clears transient pointer state; keyboard focus keeps its own cyan ring",
        "remaining_work": "",
        "priority_hint": "high",
    },
    {
        "id": "r14b-p0-pause-destinations",
        "original_request": "Inventory/Loadout/Character/Crafting must not be pause-menu destinations; E opens the unified workspace with Inventory/Equipment/Character tabs; QUIT WITHOUT SAVING removed from player navigation.",
        "first_round": "R14B",
        "category": "ui",
        "affected": ["ui_documents/prod/pause.json", "ui_documents/prod/{inventory,armor,character}.json", "scripts/r14b_ws_tabs.py"],
        "latest_status": "fixed_verified",
        "status_evidence": "pause menu = CONTINUE/SETTINGS/CONTROLS/CODEX/SAVE WORLD/SAVE AND QUIT + the E-workspace hint + live save status; workspace tab strip (INVENTORY/EQUIPMENT/CHARACTER) on all three screens with the owning tab marked selected (settings tabs got the same fix - the tab-selected class existed but no document ever set it); dev /quit remains the protected path; uiprod gate 39/0 including the inventory workspace proofs",
        "remaining_work": "",
        "priority_hint": "high",
    },
    {
        "id": "r14b-p0-crafting-screen",
        "original_request": "User-reported: overlapping header/search/tabs/status/recipe list and exposed placeholder text on the crafting screen; want a selected-recipe details panel with real ingredient data and an honestly enabled CRAFT action.",
        "first_round": "R14B",
        "category": "ui",
        "affected": ["bf/ui/kit/KitApp.java (rebuildScale)", "ui_documents/prod/crafting.json", "bf/ui/prod/Screens.java (bindCrafting)"],
        "latest_status": "fixed_verified",
        "status_evidence": "overlap root cause: fixed ~900px panels multiplied by 150-200% UI-scale exceed the window - the effective scale is now capped so the widest production screen always fits (the 100% -> capped-200% consumer is gate-proven at 1920x1080); crafting rebuilt as recipe list + SELECTED details panel (icon/name/station/desc, per-ingredient icon+name+have/need+short count, era line, precise lockedReason, honest CRAFT enable); clicking a row SELECTS (gate drives select -> details binding -> CRAFT and verifies consumption through the authoritative crafter); search + tags filter real recipes",
        "remaining_work": "",
        "priority_hint": "high",
    },
    {
        "id": "r14b-p0-autosave-visible-verified",
        "original_request": "Autosave must be safe (never lose/duplicate world data), visible (status + last-save time), flushed at shutdown, and PROVEN by a restart/reload cycle - not claimed.",
        "first_round": "R14B",
        "category": "save-system",
        "affected": ["bf/debug/R14Checks.autosaveChecks", "bf/gfx/Hud.java (save chip)", "bf/Main.saveStatusLine", "bf/world/save/SaveManager.java (writerBusy)"],
        "latest_status": "fixed_verified",
        "status_evidence": "the async writer + 60s timer + WAL + shutdown flush existed; R14B added the missing verification and visibility: a new headless battery drives submitAutosave -> awaitWriter -> close -> REOPEN -> reads back the chunk image AND player meta (HeadlessTest 1625/0), a HUD save-status chip (SAVING / AUTOSAVE 60s - SAVED Ns AGO / NOT SAVED YET) and a pause row; Save & Quit kept, QUIT WITHOUT SAVING gone from player navigation",
        "remaining_work": "",
        "priority_hint": "high",
    },
    {
        "id": "r14b-p0-gpu-selector",
        "original_request": "Real GPU selection: Auto/Intel-integrated/NVIDIA-discrete with adapter enumeration, active renderer/vendor shown separately from the saved preference, NVIDIA mode relaunching with the correct env and the new process's real GL vendor verified.",
        "first_round": "R14B",
        "category": "settings",
        "affected": ["bf/gfx/SettingsRegistry.java (display.gpuMode)", "bf/gfx/GpuPrefs.java", "ui_documents/prod/display.json", "bf/ui/prod/Screens.java", "bf/Main.java (boot verify)"],
        "latest_status": "implemented_not_visually_verified",
        "status_evidence": "display.gpuMode registry setting (Auto/integrated/NVIDIA on Linux hybrid via DRI_PRIME/PRIME-offload env injection; system default/power saving/high performance on Windows via the UserGpuPreferences registry), DETECTED ADAPTERS via /sys/class/drm or wmic, ACTIVE NOW reports the real GL renderer+vendor separately from the SAVED preference, SAVE+RESTART button only when the saved mode is not the one this process booted with, boot compares the saved mode against the real GL vendor and toasts an honest mismatch; llvmpipe verifies the full logic chain",
        "remaining_work": "native hybrid-laptop verification: run the RTX 4050 runbook (scripts/r14/bench.sh notes) and paste the two boot verify lines",
        "priority_hint": "high",
    },
    {
        "id": "r14b-design-system",
        "original_request": "Create docs/DESIGN.md: the STRATA visual identity, tokens, typography, grid, surfaces, components, states, motion, wireframes, accessibility - and make settings searchable.",
        "first_round": "R14B",
        "category": "ui",
        "affected": ["docs/DESIGN.md", "ui_kit_styles.json", "ui_theme.json", "ui_documents/prod/{graphics,display,audio}.json", "bf/ui/prod/Screens.java"],
        "latest_status": "fixed_verified",
        "status_evidence": "THE LIVING GRID published as the canonical design document on the real token/style assets (semantic color law tied to the Light Law + 12-LUT materials, 4px grid, four-layer surface ladder, the five interaction states, motion limits, screen wireframes for pause/E-workspace/crafting/settings/HUD, correct-vs-incorrect usage, change control through the JSON assets); searchable settings filter the typed registry by label/help/id with an honest match-count note (gate 39/0)",
        "remaining_work": "",
        "priority_hint": "medium",
    },
    {
        "id": "r14b-tree-phantom-anchors",
        "original_request": "User-reported: trees still visibly corrupted/missing/unnatural despite R8/R9 passes. Reproduce in the actual game, find the real defect, fix it.",
        "first_round": "R14B",
        "category": "worldgen",
        "affected": ["bf/world/gen/RegionFlora.java", "bf/debug/TreeStampProbe.java", "bf/debug/GLGate.java (trees mode)", "scripts/r14/run_trees_gate.sh"],
        "latest_status": "fixed_verified",
        "status_evidence": "reproduced headlessly (new TreeStampProbe): 68% of plan-accepted anchors stamped NOTHING (39 accepted vs 12 real, 0/5 XL, provenance lying); root cause: the per-decorating-chunk greedy spacing pass; fix: one verdict per tree in the owner chunk's pass; after: 60/60 stamped + grounded (4242), 63/63 (1337), 0 floating; GLGate trees mode captures far/mid/near with surfaceGap=0 and material-palette verification (bark/needles/moss present in pixel analysis)",
        "remaining_work": "",
        "priority_hint": "high",
    },
    {
        "id": "r14b-tree-species-coverage",
        "original_request": "Audit ALL production species (sluice cedar, abyssal mangrove, cinder banyan, spire cypress) at far/mid/near on flat, slope and uneven terrain.",
        "first_round": "R14B",
        "category": "worldgen",
        "affected": ["bf/debug/GLGate.java (trees mode spiral)", "scripts/r14/run_trees_gate.sh"],
        "latest_status": "partially_fixed",
        "status_evidence": "the trees gate spirals 24 rings for each species and captures far/mid/near with terrain classification + grounding checks; this spawn's 384-block neighborhood only reaches the T1 cedar band: 3 cedars captured (all FLAT terrain, all GROUNDED)",
        "remaining_work": "extend the gate to teleport to each stratum band (cinder banyan / spire cypress / abyssal mangrove) and capture SLOPE + UNEVEN profiles - the species exist and stamp (probe proves per-seed), only the capture set is cedar-only",
        "priority_hint": "medium",
    },
    {
        "id": "r14b-tree-organic-prototypes",
        "original_request": "FIRST VALIDATION SET: three genuinely different production-quality tree prototypes (roots -> tapered trunk -> primary -> secondary branches -> volumetric canopy at 3+ cluster scales, per-species character, deterministic variation) in the real authoring grammar, DesignBridge vs in-game compared before mass authoring.",
        "first_round": "R14B",
        "category": "art-authoring",
        "affected": ["designbridge/structurebridge.py", "structures/tree_*.json"],
        "latest_status": "not_implemented",
        "status_evidence": "placement corruption fixed first (the prerequisite - 68% of trees never stamped, so no prototype comparison was meaningful); the placement + probe + capture tooling now exists to judge prototypes honestly",
        "remaining_work": "THE EXPLICIT CONTINUATION TASK: author tree_sluice_cedar_m, tree_spire_cypress_m, tree_cinder_banyan_m upgrades through structurebridge (reauthor path) with the organic hierarchy (root flare at the contact band, tapered trunk cells, stepped primary/secondary branch arms, 3+ canopy cluster scales with authored openings), keep strata.placement.v1 anchors + contact bands intact, rebuild, probe (60/60 grounding must hold), capture far/mid/near, and compare DesignBridge preview vs in-game before authoring the remaining sizes",
        "priority_hint": "high",
    },
    {
        "id": "r14b-light-authoring-preview",
        "original_request": "DesignBridge lighting must be authorable and previewable: light gizmos (emissive marker, range sphere, ground ring), viewport picking + click-to-focus, numeric property editing, enable/disable + isolation, day/night scenario presets, snapshots reviewing lights + assets + animation together.",
        "first_round": "R14B",
        "category": "designbridge",
        "affected": ["designbridge/studio/storage/worlds.py (zones/scenarios)", "designbridge/studio/payload.py", "designbridge/studio/scene_timeline.py", "designbridge/structurebridge.py (propagate_light/light_survey)"],
        "latest_status": "partially_fixed",
        "status_evidence": "existing contracts inventoried and reused: light zones (at/radius/intensity, gizmo markerSize clamps), named lighting scenarios (sun + zone sets), the game's own light model in the preview (propagate_light/light_survey/LIGHT_MAX 15/DARK_THRESHOLD 7), structure light channels in the viewport payload, scene timelines for multi-asset animated vignettes",
        "remaining_work": "the viewport interaction layer: picking a zone gizmo, click-to-focus camera, translate handles, range-sphere + ground-ring rendering decoupled from intensity, numeric edit panel, per-light enable/isolate, day/night preset buttons over the scenario rig",
        "priority_hint": "medium",
    },
    {
        "id": "r14b-seed4242-water-strata-fails",
        "original_request": "DISCOVERED (pre-existing, not a regression): on seed 4242 HeadlessTest fails 5 checks - p8 water mass gain in a sealed box (3045 -> 3439), impermeable pressure escape, settled pool never sleeps (queue 279 > 64), sB non-trench ring below water (h=60.0), rift shear faults discontinuous (32.3 delta).",
        "first_round": "R14B",
        "category": "worldgen",
        "affected": ["bf/world/FluidSystem.java", "bf/world/gen strata shaping"],
        "latest_status": "unknown",
        "status_evidence": "verified PRE-EXISTING by stashing the R14B changes (identical 5 fails at baseline); the default battery seed (1337) passes 1625/0, so the defect is seed-conditioned",
        "remaining_work": "bisect the seed-conditioned strata/water interaction: run the p8 + sB batteries across a seed sweep, then trace the mass-gain path (suspect: fractional-height cells interacting with the CA pressure rule on specific strata shapes)",
        "priority_hint": "medium",
    },
]

have = {r["id"] for r in rows}
added = 0
for n in r14b_new:
    if n["id"] in have:
        by_id[n["id"]].update(n)
    else:
        rows.append(n)
        added += 1
print("added", added, "rows; total", len(rows))

json.dump(rows, open(SRC, "w"), indent=1, ensure_ascii=False)

# ---- mirror the three formats (same code as the R14 script) ----------------
rows = json.load(open(SRC))
with open(os.path.join(OUT_DIR, "STRATA_MASTER_ENGINEERING_REGISTER.csv"), "w", newline="") as f:
    w = csv.DictWriter(f, fieldnames=list(rows[0].keys()))
    w.writeheader()
    for r in rows:
        w.writerow(r)

by_status = {}
for r in rows:
    by_status.setdefault(r.get("latest_status", "?"), []).append(r)
lines = []
lines.append("# STRATA MASTER ENGINEERING REGISTER")
lines.append("")
lines.append("The complete, reconciled issue register for the STRATA project, R5 through R14B.")
lines.append("Machine-readable: `STRATA_MASTER_ENGINEERING_REGISTER.json` / `.csv` (same rows).")
lines.append("Statuses: FIXED_VERIFIED / IMPLEMENTED_NOT_VISUALLY_VERIFIED / PARTIALLY_FIXED /")
lines.append("NOT_IMPLEMENTED / BLOCKED / INTENTIONALLY_DESIGNED / REGRESSION / UNKNOWN.")
lines.append("")
order = ["fixed_verified", "implemented_not_visually_verified", "partially_fixed",
         "not_implemented", "blocked", "intentionally_designed", "regression", "unknown"]
for st in order:
    lst = by_status.get(st, [])
    lines.append(f"## {st.upper()} ({len(lst)})")
    lines.append("")
    for r in lst:
        lines.append(f"### {r['id']}")
        lines.append(f"- **First seen:** {r.get('first_round','')}")
        lines.append(f"- **Request:** {r.get('original_request','')}")
        ev = str(r.get("status_evidence", "") or "")
        lines.append(f"- **Status/evidence:** {ev}")
        rw = str(r.get("remaining_work", "") or "")
        if rw:
            lines.append(f"- **Remaining:** {rw}")
        lines.append("")
    lines.append("")
open(os.path.join(OUT_DIR, "STRATA_MASTER_ENGINEERING_REGISTER.md"), "w").write("\n".join(lines) + "\n")

for ext in ("md", "json", "csv"):
    shutil.copy(os.path.join(OUT_DIR, f"STRATA_MASTER_ENGINEERING_REGISTER.{ext}"),
                os.path.join(DL_DIR, f"STRATA_MASTER_ENGINEERING_REGISTER.{ext}"))
print("register rebuilt:", len(rows), "issues,", {k: len(v) for k, v in by_status.items()})
