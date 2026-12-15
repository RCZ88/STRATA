#!/usr/bin/env python3
"""R13: builds docs/STRATA_MASTER_ENGINEERING_REGISTER.md + .csv + .json
from (a) the 132-issue historical reconstruction mined from every round
report (work/register_issues_raw.json) and (b) this round's changes.

Statuses use the directive's vocabulary. Nothing is invented: statuses come
from the mined evidence; R13 additions cite concrete files/gates."""
import csv
import json
import os

RAW = "/home/z/my-project/work/register_issues_raw.json"
OUT_DIR = "/home/z/my-project/docs"
os.makedirs(OUT_DIR, exist_ok=True)

raw = json.load(open(RAW))

# ---------------------------------------------------------------- R13 deltas
# issues this round CHANGED the status of (mined id -> (new status, evidence))
r13_status_updates = {
    "ui-hand-coded-swing-like-menu": (
        "partially_fixed",
        "R13: the pause-menu modal role is now the UiKit retained-mode UI "
        "(UiProto PRODUCTION mode, GLGate uiprod 8/0); Inventory/Codex/Controls "
        "pages still use the legacy hand-coded screens - tracked as the migration step"),
    "settings-that-do-nothing": (
        "partially_fixed",
        "R13: bf.gfx.SettingsRegistry is the typed schema (18 settings, consumers, "
        "rollback, stage/revert); GLGate uiprod PROVES live renderer value changes, "
        "persistence, and revert semantics; frame cap + vsync now have real Main-loop consumers"),
    "no-interactive-gpu-verification": (
        "partially_fixed",
        "R13: every UI claim is backed by in-game captures under the real renderer "
        "(GLGate uiproto/uiprod + VLM verification); still llvmpipe-only - real-GPU "
        "verification on the reference laptop remains open"),
    "font-uppercase-bitmap": (
        "fixed_verified",
        "R13: KitFont ships a DejaVu TTF atlas (full case, Latin-1 + Latin Ext-A, "
        "AA) used by the production UI; verified by VLM reads of every settings label"),
}

# new issues created/finished this round
r13_new = [
    {
        "id": "r13-ui-architecture",
        "original_request": "Replace the hand-coded UI approach with a modern, customizable, modular player-facing UI architecture; build and MEASURE prototypes of the leading technologies first.",
        "first_round": "R13",
        "category": "ui",
        "affected": ["bf.ui.kit (KitFont/KitDraw/KitStyle/KitLayout/KitDocument)", "bf.ui.prototype (UiProto/RmlHost/KitHost)", "native/rmlui_bridge.cpp", "resources/ui_documents", "resources/rmlui", "resources/ui_kit_styles.json"],
        "latest_status": "fixed_verified",
        "status_evidence": "docs/STRATA_UI_TECHNOLOGY_COMPARISON.md; GLGate uiproto mode: both candidates 19 PASS/0 FAIL; production mode default-on with --legacy-ui rollback; VLM-verified captures",
        "remaining_work": "",
        "priority_hint": "high",
    },
    {
        "id": "r13-settings-registry",
        "original_request": "Settings menu must correspond to real engine behavior: typed registry, live apply, rollback, persistence, migration, no orphan settings.",
        "first_round": "R13",
        "category": "settings",
        "affected": ["bf/gfx/SettingsRegistry.java", "src/main/resources/ui_documents/{graphics,display,audio}.json", "bf/Main.java (frame cap + vsync consumers)"],
        "latest_status": "partially_fixed",
        "status_evidence": "GLGate uiprod 8/0: tier click -> staged+applied preset; registry->live Settings value change verified; apply() leaves no pending; stage->revert verified; settings.json persisted",
        "remaining_work": "resolution/window-mode rows need the GLGate display-change confirm flow (12s auto-restore); UI-scale row needs the Kit dpi plumbing (currently 125% default, resize re-layout already works); audio row -> AudioBus backend fader hook",
        "priority_hint": "high",
    },
    {
        "id": "r13-font-system",
        "original_request": "The UI must be localization-ready with professional typography (the shipped 5x7 uppercase bitmap font cannot express lowercase or accents).",
        "first_round": "R13",
        "category": "ui",
        "affected": ["bf/ui/kit/KitFont.java", "resources/fonts/DejaVuSans.ttf", "resources/fonts/DejaVuSans-Bold.ttf"],
        "latest_status": "fixed_verified",
        "status_evidence": "AWT headless-safe rasterization proven; VLM read every label; hud-shader red-channel packing verified in-game",
        "remaining_work": "CJK glyph subsetting + ui_strings.json localization indirection (KitDocument already loads a strings table per document)",
        "priority_hint": "medium",
    },
    {
        "id": "r13-elite-bosses-bespoke-rigs",
        "original_request": "Build bespoke models for Bathysphere Warden and Twin Relay Wardens; they must not inherit another boss's appearance.",
        "first_round": "R12 (disclosed), R13 (re-confirmed)",
        "category": "bosses",
        "affected": ["bosses.json", "boxmodels (pressure_crab / gloom_lurker fallback rigs)", "DesignBridge model grammar"],
        "latest_status": "not_implemented",
        "status_evidence": "R12 report section 2: the two elites remain the manifest's documented missing-bespoke-rig entries (fallback rigs), NOT claimed done",
        "remaining_work": "author the two rigs through the R12 model grammar (scripts/round12/assets/boxmodels toolchain), re-point bosses.json entity keys, add GLGate bossdoc expectations, VLM-verify the silhouettes at gameplay distance",
        "priority_hint": "high",
    },
    {
        "id": "r13-physics-audit",
        "original_request": "Review player/environment/combat/entity physics: locate authoritative implementations, identify defects, deterministic regression scenarios, fix, verify.",
        "first_round": "R13",
        "category": "physics",
        "affected": ["bf/phys", "Player movement", "Combat", "projectiles"],
        "latest_status": "not_implemented",
        "status_evidence": "not attempted this round - the round budget went to the directive's required UI tracks (execution rules 1-8)",
        "remaining_work": "phys audit: PhysicsProbe.java exists as the harness seed; build deterministic per-subsystem scenarios (jump arcs, water buoyancy, projectile traces), measure, fix confirmed defects only",
        "priority_hint": "high",
    },
    {
        "id": "r13-off-lut-remaining-count",
        "original_request": "Determine precisely how many of the 230 off-LUT boxmodels remain affected after R12, and correct each.",
        "first_round": "R12 (measured) / R13 (register)",
        "category": "textures",
        "affected": ["scripts/round12/texture_coverage_report.py", "boxmodels palette fallback"],
        "latest_status": "partially_fixed",
        "status_evidence": "R12: all 49 weapon rigs bound (0 weapons remaining in the population); the non-weapon remainder of the 230 was measured but not individually re-authored",
        "remaining_work": "re-run the R12 coverage script with a per-model off-LUT delta report; author dedicated tiles for the highest-visibility models; do NOT nearest-snap unusual colors blindly",
        "priority_hint": "medium",
    },
    {
        "id": "r13-benchmarks",
        "original_request": "Reproducible benchmark scenarios + budgets (avg FPS, 1% low, CPU/GPU frame time, draw calls...), GPU timer queries, 60 FPS target at 1080p High on the reference laptop.",
        "first_round": "R13",
        "category": "performance",
        "affected": ["bf/debug/PerfLogger.java", "PerfTrace", "scripts/r13/bench.sh"],
        "latest_status": "partially_fixed",
        "status_evidence": "the engine's per-phase GPU timers (gpuSkyMs/gpuTerrainMs/...) and [perf] heartbeat exist and are captured by gates; scripts/r13/bench.sh runs the scenarios under the harness",
        "remaining_work": "real-GPU numbers on the RTX 4050 reference laptop CANNOT be produced in this sandbox (llvmpipe only - any such claim would be fabricated); user-side runbook documented in the register",
        "priority_hint": "high",
    },
    {
        "id": "r13-controller-navigation",
        "original_request": "Gamepad support: focus navigation, gamepad prompts, controller keybinding interaction.",
        "first_round": "R13",
        "category": "ui",
        "affected": ["bf/ui/prototype/KitHost.key", "Keybinds"],
        "latest_status": "partially_fixed",
        "status_evidence": "Kit focus navigation (tab + directional arrows) is implemented and active; the game has no GLFW joystick polling anywhere yet",
        "remaining_work": "glfwGetGamepad state polling -> synthesize the four focus moves + A/B/cancel; gamepad prompt glyphs in the KitFont set",
        "priority_hint": "medium",
    },
    {
        "id": "r13-inventory-uikit-migration",
        "original_request": "The production UI architecture must own every player-facing screen (inventory, armor/loadout, crafting).",
        "first_round": "R13",
        "category": "ui",
        "affected": ["bf/ui/Inventory.java (legacy renderer)", "resources/ui_documents/inventory.json, armor.json"],
        "latest_status": "not_implemented",
        "status_evidence": "prototype screens exist and are captured (GLGate uiproto kit: inventory/armor PASS); production still renders the legacy Inventory because the paper-doll + drag-drop logic is deep",
        "remaining_work": "port PlayerInventory data bindings to KitDocument.MODEL + slot drag-drop in KitDraw; keep legacy as --legacy-ui rollback until at parity",
        "priority_hint": "medium",
    },
]

STATUS_ORDER = ["fixed_verified", "implemented_not_visually_verified", "partially_fixed",
                "not_implemented", "blocked", "intentionally_designed", "regression", "unknown"]

rows = []
for issue in raw:
    iid = issue.get("id", "")
    if iid in r13_status_updates:
        issue["latest_status"], issue["status_evidence"] = r13_status_updates[iid]
        issue["status_evidence"] = issue["status_evidence"] + " [R13 update]"
    rows.append(issue)
rows.extend(r13_new)

# ---------------------------------------------------------------- write JSON
json_out = os.path.join(OUT_DIR, "STRATA_MASTER_ENGINEERING_REGISTER.json")
json.dump(rows, open(json_out, "w"), indent=1, ensure_ascii=False)

# ---------------------------------------------------------------- write CSV
csv_out = os.path.join(OUT_DIR, "STRATA_MASTER_ENGINEERING_REGISTER.csv")
with open(csv_out, "w", newline="") as f:
    w = csv.writer(f)
    w.writerow(["id", "original_request", "first_round", "category", "affected", "status",
                "evidence", "remaining_work", "priority"])
    for r in rows:
        w.writerow([r["id"], r["original_request"], r["first_round"], r["category"],
                    "; ".join(r["affected"]) if isinstance(r["affected"], list) else r["affected"],
                    r["latest_status"], r["status_evidence"],
                    r["remaining_work"], r.get("priority_hint", "")])

# ---------------------------------------------------------------- write MD
by_status = {}
for r in rows:
    by_status.setdefault(r["latest_status"], []).append(r)

counts = {k: len(by_status.get(k, [])) for k in STATUS_ORDER}
lines = []
lines.append("# STRATA MASTER ENGINEERING REGISTER")
lines.append("")
lines.append("The complete, reconciled issue register for the STRATA project, R5 through R13.")
lines.append("Machine-readable: `STRATA_MASTER_ENGINEERING_REGISTER.json` / `.csv` (same rows).")
lines.append("Statuses: FIXED_VERIFIED / IMPLEMENTED_NOT_VISUALLY_VERIFIED / PARTIALLY_FIXED /")
lines.append("NOT_IMPLEMENTED / BLOCKED / INTENTIONALLY_DESIGNED / REGRESSION / UNKNOWN.")
lines.append("")
lines.append(f"**Total issues: {len(rows)}** - " + " | ".join(f"{k}: {v}" for k, v in counts.items() if v))
lines.append("")
lines.append("## Open items that MUST drive the next round (dependency-ordered)")
lines.append("")
lines.append("1. **r13-elite-bosses-bespoke-rigs** - the two elites are still on fallback rigs")
lines.append("   (R12-disclosed). Author via the R12 model grammar -> bosses.json -> bossdoc -> VLM.")
lines.append("2. **machine-set-id-mismatch / boss-hp-spec-game-mismatch / weapon-system-scope-conflict** -")
lines.append("   the three never-adjudicated design rulings; they block machine pillars, balance and")
lines.append("   the item catalog. A canon ruling document is the deliverable (no code first).")
lines.append("3. **r13-physics-audit** - PhysicsProbe scenarios for player/water/combat/entity;")
lines.append("   measure before changing; preserve determinism (worldgen SHA-A/B test exists).")
lines.append("4. **r13-benchmarks on real hardware** - this sandbox is llvmpipe-only; the runbook:")
lines.append("   `scripts/r13/bench.sh` on the RTX 4050 laptop at 1080p HIGH, paste [perf] lines")
lines.append("   + F9 dumps into the register; llvmpipe numbers are NOT GPU evidence.")
lines.append("5. **r13-settings-registry completion** - display confirm flow (12s auto-restore),")
lines.append("   UI-scale consumer, audio backend fader hook; then delete the legacy rows from Menu.")
lines.append("6. **r13-inventory-uikit-migration** + legacy page migration (Codex/Controls) - the")
lines.append("   UiKit system owns the modal role; finish ownership of the remaining screens.")
lines.append("7. **r13-off-lut-remaining-count** - per-model delta report, then targeted re-authors.")
lines.append("8. **unsupported-animation-keys (scale/ease/visible/color)** + **structure-light-channel-")
lines.append("   not-applied** + **third-person-static-pose** - carried per the R12 manifest.")
lines.append("")
lines.append("## Full register")
lines.append("")
for status in STATUS_ORDER:
    items = by_status.get(status, [])
    if not items:
        continue
    lines.append(f"### {status.upper().replace('_', ' ')} ({len(items)})")
    lines.append("")
    for r in sorted(items, key=lambda x: x.get("first_round", "")):
        lines.append(f"- **{r['id']}** [{r.get('first_round','?')}|{r['category']}] "
                     f"{r['original_request'][:220]}{'...' if len(r['original_request'])>220 else ''}")
        if r.get("remaining_work"):
            lines.append(f"  - remaining: {r['remaining_work'][:240]}")
    lines.append("")

lines.append("## Provenance")
lines.append("")
lines.append("Mined from: STRATA_Master_Issue_Register_R5C_update.md, ROUND7B asset audit,")
lines.append("R8/R9/R10/R11/R12 implementation reports, POST-R10 integration verification,")
lines.append("R12 visual inventory manifest + texture coverage report, STRATA_SPEC_FEEDBACK_GAPS,")
lines.append("STRATA 1.0 delivery report, the 120FPS optimization report, engine stack doc,")
lines.append("and the R5C master issue register upload. R13 deltas cite this round's gates:")
lines.append("GLGate uiproto (rml 19/0 exit 134, kit 19/0 exit 0), GLGate uiprod (8/0, exit 0),")
lines.append("UiClickProbe, UiLayoutDump, and the VLM reads of the captured screens.")
open(os.path.join(OUT_DIR, "STRATA_MASTER_ENGINEERING_REGISTER.md"), "w").write("\n".join(lines))
print(f"register written: {len(rows)} issues -> {json_out}, {csv_out}, and the .md")
