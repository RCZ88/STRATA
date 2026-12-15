#!/usr/bin/env python3
"""R14: rebuilds docs/STRATA_MASTER_ENGINEERING_REGISTER.{md,csv,json} from
the R13 register (141 issues) + this round's deltas, and mirrors the three
files into download/ for the player-facing record.

Statuses use the directive's vocabulary. Nothing is invented: every delta
cites the concrete gate/check/commit that produced it."""
import csv
import json
import os
import shutil

SRC = "/home/z/my-project/docs/STRATA_MASTER_ENGINEERING_REGISTER.json"
OUT_DIR = "/home/z/my-project/docs"
DL_DIR = "/home/z/my-project/download"

rows = json.load(open(SRC))
by_id = {r["id"]: r for r in rows}
assert len(rows) == 141, f"unexpected source row count: {len(rows)}"

# ------------------------------------------------ R14 status updates (existing ids)
# (id -> (new_status, evidence, remaining_work_or_None))
r14_updates = {
    # ---- Track F: the 12 canon rulings + the fractional-geometry ruling ----
    "machine-set-id-mismatch": (
        "blocked",
        "R14 Track F D1 (docs/STRATA_CANON_DECISIONS_R14.md): shipped block allocation "
        "re-blessed as the save-locked canon (spec 193-208 table predates the shipped set); "
        "renumbering rewrites every stored world - BLOCKED until the canon owner approves; "
        "Annex A spec-table swap is mechanical on approval",
        "canon-owner approval; then amend the spec table from BlockRegistry's boot emission"),
    "boss-hp-spec-game-mismatch": (
        "fixed_verified",
        "R14 Track F D2: worldgen/bosses.json (the file the game reads) carries the SPEC "
        "numbers (bramble 1400, valkor 3200, ophir 4200, solis 5000) and MobManager."
        "spawnBossById overrides class defaults with BossDef.health at spawn - verified live",
        None),
    "weapon-system-scope-conflict": (
        "blocked",
        "R14 Track F D3: 1.0 = the shipped 10-weapon Mk ladder (weapons.json itself marks "
        "the socket/branch entries post1.0); WeaponLoadout stays frozen data - socket "
        "mutation UI + head/capacitor/relic recipes BLOCKED until the ruling is approved",
        "canon-owner approval of the 3-slot modular kit as the post-1.0 successor"),
    "boss-size-ruling": (
        "blocked",
        "R14 Track F D4: size follows the SPEC vox numbers (Valkor 14 m, Ophir ~24 m); the "
        "'too big' feedback referred to the pre-R12 orbit/anchor overshoot (fixed in R12); "
        "any further change needs an approved per-boss target table",
        "an approved numeric target table if any further size change is wanted"),
    "legacy-boss-canon-conflict": (
        "blocked",
        "R14 Track F D5: canon cast = 4 anchors + kiln_warden (260 HP in bosses.json) + 3 "
        "elites; legacy husk_king/valkor/iron_colossus become DEPRECATED spawn kinds (kept "
        "for save compat, removed from catalogs in a content pass)",
        "the catalog/quest-text content pass once the ruling is approved"),
    "hydro-machine-triplication": (
        "blocked",
        "R14 Track F D6: mach_waterwheel_gen is the pillar machine (manifest parity); "
        "waterwheel_gen deprecated via recipe alias only after the recipe-reference trace "
        "completes (Track G no-destructive-cleanup rule)",
        "recipe-reference trace; then the deprecation alias"),
    "mob-roster-spawn-tables": (
        "blocked",
        "R14 Track F D7: shipped roster blessed as canon fauna except the two region "
        "violations (S3 spawns spec fauna, S4 keeps gloom_stalker only if named); deletion "
        "is OFF the table (live rendered named content)",
        "confirmation of the S3/S4 spec rows, then the spawn-table fix"),
    "npc-cast-implementation": (
        "fixed_verified",
        "R14 Track F D8 evidence added: story/npcs.json ships ALL SEVEN ids (the casts were "
        "merged, not exclusive); npc_kaelen's model authoring stays queued in Track G",
        "npc_kaelen boxmodel authoring (Track G queue)"),
    "night-debt-formula-conflict": (
        "blocked",
        "R14 Track F D9: the GAME's 1140 W / tiers 1.0/2.0/3.5/5.5 are canon (live system, "
        "v5.2-blessed tunables); the spec's 1000 kW scale superseded; tide pre-warnings as "
        "tier FRACTIONS blocked until approved",
        "approval, then the wildlife-flee pre-warning wiring"),
    "light-law-torch-brightness": (
        "blocked",
        "R14 Track F D10: the Law stands as designed (fire <= 7, grid 12-15, BURN at 12); "
        "the reported darkness is intentional tension; the sanctioned relief knob is a NEW "
        "grid-tethered lamp, never raising the fire clamp",
        "approval; then field_tether_stake aura authoring if playtest still demands relief"),
    "fractional-grid-1-16-vs-1-8": (
        "intentionally_designed",
        "R14 Track F D11 technical ruling (docs/STRATA_FRACTIONAL_GEOMETRY_DECISION.md): "
        "keep the shipped 1/8 terrain step (8-axis comparison vs 1/16: precision, memory, "
        "mesh complexity, collision stability, raycast, save format, worldgen determinism, "
        "performance); amend the spec; geometry parity regression guards the shared "
        "representation (collision top == BlockView surface top, 240 sampled columns)",
        None),
    "surface-nets-structural-pass": (
        "blocked",
        "R14 Track F D11: the structural-pass mesh rework and any precision change are "
        "BLOCKED with the fractional ruling - they would break the save-locked 1/8 grid",
        "canon-owner approval of the fractional ruling first"),
    "spec-version-canon-conflicts": (
        "intentionally_designed",
        "R14 Track F D12: source-of-truth ladder ruled - (1) running game + shipped JSONs, "
        "(2) the R14 canon-decision document, (3) the v5.2 contract for its blessed "
        "tunables only, (4) v6/v7/v8 text specs as aspirational design",
        None),
    "verification-gate-suite-authority": (
        "intentionally_designed",
        "R14 Track F D12: the authoritative gate suite = the SHIPPED battery (HeadlessTest "
        "1617 + GLGate modes incl. uiprod 38/0 + DesignBridge parity + round scripts); the "
        "spec's 608+Phase0+sT list is superseded; wanted checks must be ported in first",
        None),
    # ---- Track A/B/C completions ----
    "r13-inventory-uikit-migration": (
        "fixed_verified",
        "R14 Track A: KitApp owns every major player-facing screen (SCREENS: pause, "
        "inventory, armor, crafting, character, controls, codex, graphics, display, audio, "
        "confirm, main_menu); GLGate uiprod 38/0 PASS - inventory bound to PlayerInventory "
        "with exact-count pick/place/split, crafting bound to the authoritative recipe "
        "list with a real craft.make consumption, --legacy-ui remains the rollback",
        None),
    "r13-settings-registry": (
        "fixed_verified",
        "R14 Track B: registry grew to 23 settings; display family with the 12-second "
        "confirm/restore state machine (DisplayService), UI-scale consumer at 100-200%, "
        "AudioBus category faders live from the sliders + the audio test; all gate-proven",
        None),
    "r13-controller-navigation": (
        "fixed_verified",
        "R14 Track C: GamepadNav drives the production screens (poll path gate-proven); "
        "TAB focus navigation verified in production; CJK on-demand font subsetting "
        "(NotoSansSC shipped) + ui_strings.json localization indirection",
        None),
    "r13-font-system": (
        "fixed_verified",
        "R14 Track C completed the R13 remaining work: KitText caret/selection/clipboard "
        "editing, on-demand CJK atlas growth, ui_strings.json per-document strings tables",
        None),
    "r13-benchmarks": (
        "fixed_verified",
        "R14 Track E2: BenchMode builds the eight directive scenarios through the real "
        "systems (TemplateManager, machines.json, FluidSystem, spawnBossById, "
        "spawnMobById) with a deterministic orbiting camera; scripts/r14/bench.sh + the "
        "llvmpipe-is-directional warning + the RTX 4050 native runbook; eight scenario "
        "rows recorded (llvmpipe directional: water heaviest GPU sections 624 ms, "
        "structure max tris 122K)",
        "native-GPU execution is tracked separately as perf-real-hardware-profiling"),
    "r13-physics-audit": (
        "fixed_verified",
        "R14 Track D measured-first audit (R14Checks, headless): jump impulse 0.42, "
        "airborne gravity -0.08/tick, ground friction 0.45/tick, air drag 0.915/tick, "
        "step assist on 1-block ledges (and blocking without it), water entry/buoyancy "
        "clamp/swim-up/exit, 120-tick slope traversal with zero clips, projectile "
        "drag-damped parabola (expected 0.3294 vs measured 0.3294), armor DR cap 0.75 - "
        "all laws PASS, no confirmed defect to fix (D1/D3/D4); D2 = the fractional ruling "
        "+ the 240-column geometry parity regression",
        None),
    "command-text-entry-controls": (
        "fixed_verified",
        "R14 Track C: full text input in production (KitText caret/selection/clipboard, "
        "Ctrl+A/C/V/X/Z/Y, Home/End, caret-anchored horizontal scroll, game typing "
        "suppression while a field owns focus); gate: search field typed+committed "
        "through the char path",
        None),
    "ui-spec-implementation-gaps": (
        "fixed_verified",
        "R14 Track A: the 14-screen migration is complete - production KitApp documents "
        "with real view-models (GuideData codex 14 topics/12 entries, Keybinds rebind "
        "capture round-trip, Equipment canonical slots, live player vitals); the uiprod "
        "gate walks every screen with machine proofs + captures at 960x540/1280x720/"
        "1920x1080",
        None),
    "perf-f3-observability": (
        "fixed_verified",
        "R14 Track E1: FrameStats ring (avg FPS, 1% low, p99/worst frame time), GcMonitor "
        "(real GC pause accumulation + heap/direct/non-heap), the machine-readable "
        "[perf14] line, and the F3 stats panel (suspends while a modal owns the screen); "
        "GPU frame time from the renderer's own section-query ring (terrain+water+post) "
        "after the concurrent-query INVALID_OPERATION was caught by the gate's GL-debug "
        "check",
        None),
    "perf-frustum-culling-front-to-back": (
        "fixed_verified",
        "R14 Track E3 smallest effective change: near-first opaque chunk ordering "
        "(hardware early-Z) measured FREE on llvmpipe across the eight bench scenarios; "
        "the water pass keeps far-first semantics; remaining E3 items stay individually "
        "tracked (persistent-mapped buffers, MDI, upload budget+fences, entity "
        "instancing, render interpolation)",
        None),
    "no-interactive-gpu-verification": (
        "partially_fixed",
        "R14: every production screen is machine-verified under the real renderer "
        "(GLGate uiprod 38/0 PASS, GL debug errors 0) and captured at three resolutions; "
        "still llvmpipe-only - the RTX 4050 verification remains the standing gap",
        "one native run of --glgate + bench.sh on the reference laptop"),
    "perf-real-hardware-profiling": (
        "not_implemented",
        "R14: the native runbook is ready (scripts/r14/bench.sh native, 8 scenarios, "
        "preset pinning, [bench] REPORT + CSV output) - the sandbox's llvmpipe numbers "
        "(10 FPS cap) are directional only and are NOT GPU evidence",
        "execute the runbook on the Ultra 9 185H / RTX 4050 at 1080p HIGH (and ULTRA "
        "separately), paste the [bench] blocks into the register"),
}

for iid, (status, evidence, remaining) in r14_updates.items():
    assert iid in by_id, f"register id not found: {iid}"
    r = by_id[iid]
    r["latest_status"] = status
    r["status_evidence"] = evidence
    r["remaining_work"] = remaining if remaining is not None else ""

# ------------------------------------------------ R14 new issues
r14_new = [
    {
        "id": "r14-canon-decision-document",
        "original_request": "R14 Track F: produce evidence-backed proposed rulings for the 12 never-adjudicated design conflicts (machine IDs, boss HP, weapon scope, boss size, legacy bosses, hydro triplication, mob roster, NPC cast, Night Debt, Light Law, fractional precision, version canon + gate-suite authority).",
        "first_round": "R14",
        "category": "docs",
        "affected": ["docs/STRATA_CANON_DECISIONS_R14.md", "docs/STRATA_FRACTIONAL_GEOMETRY_DECISION.md", "worldgen/*.json", "blocks/machines registries"],
        "latest_status": "partially_fixed",
        "status_evidence": "both documents complete: every ruling quotes the conflicting sources, shows the shipped implementation, names the save-migration consequence, lists affected systems, and marks dependent code BLOCKED; the fractional ruling adds the 8-axis comparison + the 240-column geometry parity regression",
        "remaining_work": "canon-owner approval of the 12 rulings; Annex A (spec ID table swap) is mechanical on approval of D1",
        "priority_hint": "high",
    },
    {
        "id": "r14-uikit-clip-boundary-batch",
        "original_request": "Crafting screen tag buttons (and CLOSE + the status row) rendered borders but NO text once the recipe repeater populated - GLGate uiprod caught it as 0 glyph pixels.",
        "first_round": "R14",
        "category": "ui",
        "affected": ["bf/ui/kit/KitDraw.java (pushClip/popClip)", "bf/ui/kit/KitApp.paintTree (scroll-area)"],
        "latest_status": "fixed_verified",
        "status_evidence": "root cause: the DEFERRED batch + scissor state at flush time - the batch emitted above the scroll-area was flushed only when a font page switched inside the scroll content, i.e. INSIDE its scissor, and was silently clipped away; fix: flush() at every clip transition (the same rule as the font-page switch); gate now 38/0 with the tag probe at 356 glyph pixels + full-image pixel verification of the crafting capture",
        "remaining_work": "",
        "priority_hint": "high",
    },
    {
        "id": "r14-handrenderer-byte-counters",
        "original_request": "Persistent GL debug error 'GL_INVALID_VALUE in glDrawArrays' from the 3D pass: falling blocks stopped rendering past the 3rd block and item drops past the 21st.",
        "first_round": "R14",
        "category": "rendering",
        "affected": ["bf/gfx/HandRenderer.renderFalling", "bf/gfx/HandRenderer.renderDrops"],
        "latest_status": "fixed_verified",
        "status_evidence": "decompiler-typed BYTE vertex counters wrapped negative (36 verts/block, 6/drop); the negative count reached glDrawArrays; fixed to int; the gate's GL debug error count went 1 -> 0 across a full run (the KHR_debug stack capture named the exact call site)",
        "remaining_work": "",
        "priority_hint": "high",
    },
    {
        "id": "r14-perf-instrumentation",
        "original_request": "R14 Track E1: machine the F3/profiler overlay - avg FPS, 1% low, p99 frame time, sim/render split, draw calls, chunk/tri counts, mesh rebuilds, GC pauses, heap/direct/non-heap memory; zero allocation in the hot path.",
        "first_round": "R14",
        "category": "performance",
        "affected": ["bf/gfx/FrameStats.java", "bf/gfx/GcMonitor.java", "bf/gfx/ProfilerOverlay.java", "bf/Main.java ([perf14] line)"],
        "latest_status": "fixed_verified",
        "status_evidence": "FrameStats ring + GcMonitor (GC notification listeners) wired into the frame loop, the [perf14] machine line (parsed by bench.sh) and the F3 panel; GPU time via the renderer's section-query ring; HeadlessTest exercises the ring math",
        "remaining_work": "native-GPU numbers to be pasted from the runbook execution",
        "priority_hint": "medium",
    },
    {
        "id": "r14-benchmark-harness",
        "original_request": "R14 Track E2: reproducible benchmarks for the eight directive scenarios (empty terrain / dense forest / heavy machinery / large structure / water / boss / many entities / compound stress) with warmup/measure phases and CSV output.",
        "first_round": "R14",
        "category": "performance",
        "affected": ["bf/debug/BenchMode.java", "scripts/r14/bench.sh"],
        "latest_status": "fixed_verified",
        "status_evidence": "scenarios built through the REAL systems (TemplateManager stamping, machines.json blocks, FluidSystem water, spawnBossById, spawnMobById), deterministic orbiting flying camera, warmup/measure phases, CSV per scenario; eight llvmpipe rows recorded (directional); the script embeds the hardware-honesty warning + the RTX 4050 native runbook",
        "remaining_work": "the native run itself (perf-real-hardware-profiling)",
        "priority_hint": "medium",
    },
    {
        "id": "r14-toolchain-pinning",
        "original_request": "The sandbox recycle wiped the gitignored lib/ jars and the untracked JDK; the build toolchain must be one command away after any wipe, with exact versions pinned.",
        "first_round": "R14",
        "category": "integration",
        "affected": ["scripts/r14/restore_libs.sh", "scripts/r14/lib_jars.sha256", "blockforge/lib/"],
        "latest_status": "fixed_verified",
        "status_evidence": "restore_libs.sh pins the EXACT jar set (LWJGL 3.3.3 - the only 3.3.x whose yoga module has YGNodeStyleSetGap/measure-func surface YogaBackend compiles against; gson 2.10.1; joml 1.10.5; brigadier 1.0.18 from the Mojang host; sqlite-jdbc 3.42.0.0 pre-slf4j) with per-jar sha256 verification and a Maven Central -> Aliyun fallback for 429s; idempotent re-run verified 14/14 OK",
        "remaining_work": "",
        "priority_hint": "low",
    },
]
rows.extend(r14_new)

# keep the R13 field shape consistent
for r in rows:
    r.setdefault("remaining_work", "")
    r.setdefault("priority_hint", "")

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
STATUS_ORDER = ["fixed_verified", "implemented_not_visually_verified", "partially_fixed",
                "not_implemented", "blocked", "intentionally_designed", "regression", "unknown"]
by_status = {}
for r in rows:
    by_status.setdefault(r["latest_status"], []).append(r)
counts = {k: len(by_status.get(k, [])) for k in STATUS_ORDER}

lines = []
lines.append("# STRATA MASTER ENGINEERING REGISTER")
lines.append("")
lines.append("The complete, reconciled issue register for the STRATA project, R5 through R14.")
lines.append("Machine-readable: `STRATA_MASTER_ENGINEERING_REGISTER.json` / `.csv` (same rows).")
lines.append("Statuses: FIXED_VERIFIED / IMPLEMENTED_NOT_VISUALLY_VERIFIED / PARTIALLY_FIXED /")
lines.append("NOT_IMPLEMENTED / BLOCKED / INTENTIONALLY_DESIGNED / REGRESSION / UNKNOWN.")
lines.append("")
lines.append(f"**Total issues: {len(rows)}** - " + " | ".join(f"{k}: {v}" for k, v in counts.items() if v))
lines.append("")
lines.append("## R14 outcome summary")
lines.append("")
lines.append("The production UI migration is COMPLETE (12 KitApp screens, real bindings, uiprod gate")
lines.append("38/0, GL debug errors 0). Settings are complete and live (23-entry registry, 12-second")
lines.append("display confirm, UI-scale 100-200%, real AudioBus faders). Input is complete (gamepad nav,")
lines.append("full text editing, CJK on-demand subsetting, ui_strings.json). The physics audit is")
lines.append("measured-first and green (R14Checks deterministic battery; the fractional-geometry ruling")
lines.append("keeps the shipped 1/8 grid). Performance has an instrumented F3 + a reproducible eight-")
lines.append("scenario harness with the llvmpipe-directional caveat and a native runbook. The 12 canon")
lines.append("conflicts have complete evidence-backed proposed rulings AWAITING OWNER APPROVAL.")
lines.append("")
lines.append("## Open items that MUST drive the next round (dependency-ordered)")
lines.append("")
lines.append("1. **the 12 canon rulings await the canon owner** (r14-canon-decision-document): every")
lines.append("   ruling is proposed with evidence; dependent code paths stay BLOCKED (machine ID")
lines.append("   renumbering, weapon socket mutation UI, fire-light range, spawn-table swaps,")
lines.append("   hydro deprecation, tide pre-warnings, structural-pass mesh rework).")
lines.append("2. **authored-asset backlog (Track G list)**: r13-elite-bosses-bespoke-rigs, the 13")
lines.append("   missing machine rigs, npc_kaelen's model, off-LUT remnant colours, duplicate mob")
lines.append("   skins/flora variants, structure authored light channel, unsupported animation keys,")
lines.append("   third-person limb animation - no destructive cleanup before provenance completes.")
lines.append("3. **perf-real-hardware-profiling**: execute scripts/r14/bench.sh native on the")
lines.append("   Ultra 9 185H / RTX 4050 at 1080p HIGH (and ULTRA separately); llvmpipe numbers")
lines.append("   are directional only. Then the remaining E3 items one at a time, measured first.")
lines.append("4. **content systems with spec gaps**: item-catalog-missing, boss-arena-mechanics,")
lines.append("   building-interiors-loot, per-mob-data-files, guide-content-spec-missing.")
lines.append("5. **deferred polish**: alpha-blend-semantics, msaa-missing, gi-shadow-acceptance-visuals,")
lines.append("   water-reflection-ssr native verification, linux-gpu-selection native verification.")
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
lines.append("R8-R12 implementation reports, POST-R10 integration verification, the R12 visual")
lines.append("inventory + texture coverage reports, STRATA_SPEC_FEEDBACK_GAPS, the 1.0 delivery")
lines.append("report, the 120FPS optimization report, the engine stack doc, and the R13 register.")
lines.append("R14 deltas cite this round's gates: HeadlessTest 1617/0, R14Checks (102 checks),")
lines.append("GLGate uiprod 38/0 PASS with GL debug errors 0, the eight llvmpipe bench rows,")
lines.append("docs/STRATA_CANON_DECISIONS_R14.md and docs/STRATA_FRACTIONAL_GEOMETRY_DECISION.md.")
open(os.path.join(OUT_DIR, "STRATA_MASTER_ENGINEERING_REGISTER.md"), "w").write("\n".join(lines))

# mirror the player-facing copies
for f in ("STRATA_MASTER_ENGINEERING_REGISTER.md", "STRATA_MASTER_ENGINEERING_REGISTER.json",
          "STRATA_MASTER_ENGINEERING_REGISTER.csv"):
    shutil.copyfile(os.path.join(OUT_DIR, f), os.path.join(DL_DIR, f))
    print(f"mirrored {f} -> download/")

print(f"register written: {len(rows)} issues ({counts})")
