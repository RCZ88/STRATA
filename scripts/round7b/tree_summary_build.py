#!/usr/bin/env python3
"""tree_summary_build.py - ROUND 7B Task 7B-a2 (completion agent).

Assembles work/round7b/tree/summary.json (machine-readable deliverable) from
the verified artifacts: provenance.json, tree_worldgen_check.json,
save_vs_gen.json, blocktree_connectivity.json, json_vs_runtime.json,
save_scan.json. Read-only over blockforge; writes only the deliverable.
"""
import json
import os

ROOT = "/home/z/my-project"
W = os.path.join(ROOT, "work", "round7b", "tree")
OUT = os.path.join(W, "summary.json")


def load(name):
    with open(os.path.join(W, name)) as f:
        return json.load(f)


def short(s):
    return (s or "")[:16]


def main():
    prov = load("provenance.json")
    gen = load("tree_worldgen_check.json")
    svg = load("save_vs_gen.json")
    conn = load("blocktree_connectivity.json")
    jvr = load("json_vs_runtime.json")
    saves = load("save_scan.json")

    rows = []
    for r in prov["flora_prop_boxmodels"]:
        base = {
            "asset_id": r["asset_id"], "kind": "flora_prop_boxmodel", "block_id": 241,
            "variant_index": r.get("variant_index"),
            "version": r.get("expected_version") or "v1",
            "runtime_path": (r.get("resolved_path") or "").replace(ROOT + "/", "") or None,
            "winning_layer": r.get("winning_layer"),
            "size_bytes": r.get("size_bytes"),
            "sha256_16": short(r.get("sha256")),
            "loader": "bf/gfx/DesignBridge.java loadAll L253-394 (CWD sidecar L257-262, manifest classpath L382-394); parseV1 L595-690",
            "format": "designbridge.boxmodel.v1",
            "provenance_class": r.get("provenance_class", ""),
            "table_line": r.get("in_designbridge_table_line"),
        }
        if not r.get("resolved_path"):
            base.update({
                "render_effect": "modelForRender null -> warn-once L519-529; appendModel 0 verts; "
                                 "modelFloatNeed=0 (Renderer L3115-3122); kit render draws nothing",
                "provenance_class": "MISSING ASSET (FLORA_PROP_MODELS entry without boxmodel JSON)",
            })
        else:
            base["render_path"] = "Renderer.appendKit L2687 -> kitModelKey L2733-2749 -> appendModel L977-1015"
        rows.append(base)
    for r in prov["tree_structures"]:
        rows.append({
            "asset_id": r["asset_id"], "kind": "region_flora_structure",
            "block_id": "168/169/170 via matBlocks texture->block mapping",
            "version": r.get("expected_version"),
            "runtime_path": (r.get("resolved_path") or "").replace(ROOT + "/", ""),
            "winning_layer": r.get("winning_layer"),
            "size_bytes": r.get("size_bytes"), "sha256_16": short(r.get("sha256")),
            "loader": "bf/world/gen/StructureLoader.java loadAll L100-164 (ALL_STRUCTURE_KEYS L28), "
                      "parse L166-211; stamped by bf/world/gen/RegionFlora.stampOne L590-679 -> "
                      "stampFlora L474-487 -> stampIntersection L545-647",
            "format": "strata.structure.v1",
            "provenance_class": r.get("provenance_class", ""),
        })
    for b in prov["block_built_trees"]:
        rows.append({
            "asset_id": b["asset_id"], "kind": "voxel_block", "block_id": b["block_id"],
            "version": None,
            "runtime_path": "blockforge/src/main/resources/blocks.json entry",
            "winning_layer": "classpath (single layer)",
            "size_bytes": None, "sha256_16": None,
            "loader": "bf/world/WorldGen.java strataFlora L614-639, stampButtressCedar L719-746, "
                      "setGen L996-1009, rootDown L703-717; flora_prop carrier stamped at "
                      "RegionFlora L660-676",
            "format": "voxel block id",
            "provenance_class": "legacy WorldGen strata flora; id 214 (root) dead in current code "
                                "(rootDown stops at first solid block; roots=0 in save and fresh gen)",
        })
    for t in prov["textures"]:
        rows.append({
            "asset_id": t["asset_id"], "kind": "texture_png",
            "version": t.get("expected_version") or "v1",
            "runtime_path": (t.get("classpath_path") or "").replace(ROOT + "/", "") if t.get("exists") else None,
            "winning_layer": "classpath", "size_bytes": t.get("size_bytes"),
            "sha256_16": short(t.get("sha256")),
            "loader": "Atlas bake + BlockRegistry def atlas layers",
            "format": "png", "provenance_class": t.get("provenance_class", ""),
        })

    summary = {
        "agent": "ROUND 7B Task 7B-a2 (completion agent, tree/flora domain)",
        "date": "2026-12-08",
        "readonly_compliance": "blockforge/ untouched (reads+runs only); all writes under "
                               "scripts/round7b/tree_* and work/round7b/tree/; the GLGate screenshot "
                               "runs executed inside work/round7b/tree/bf_shot (a full snapshot copy) "
                               "so CWD-relative writes (saves/strata.db, shader_cache, glgate/, logs/) "
                               "never touched the real install",
        "representative_tree": {
            "chosen": "tree_sluice_cedar_s (boxmodel flora prop) + tree_sluice_cedar_l (region-flora "
                      "block structure) as the pair that reproduces the user complaint",
            "why": "tree_sluice_cedar_s is FLORA_PROP_MODELS[0] (DesignBridge.java:101-102), the "
                   "sapling variant actually stamped 21x near the saved spawn (save_scan.json); "
                   "tree_sluice_cedar_l is the structure the 5x5 worldgen probe proves stamps BOTH "
                   "spawn trees (tree_provenance_at.json: region_flora_key=tree_sluice_cedar_l) and "
                   "carries the authored detached legs + floating base",
        },
        "assets": rows,
        "worldgen_fragmentation": {
            "probe_5x5_fresh_gen_seed1337": {
                "counts": gen["counts_chunks_5x5"],
                "strict_components": gen["strict_tree_components"],
                "largest": gen["largest"],
                "stump_column_gen": gen["stump_column_gen"],
                "note": "fresh production WorldGen regenerates the same fragmented trees the save "
                        "shows: two tree_sluice_cedar_l stamps, each 75 logs + 181 canopy connected "
                        "+ 8 logs detached as 5/3-block leg components + 23/19 floating logs (air "
                        "directly below)",
            },
            "save_vs_gen_cell_diff_5x5": {
                "gen_cells": svg["gen_vs_save_5x5"]["gen_cells"],
                "save_cells": svg["gen_vs_save_5x5"]["save_cells"],
                "identical_block": svg["gen_vs_save_5x5"]["identical_block"],
                "block_changed": svg["gen_vs_save_5x5"]["block_changed"]["n"],
                "log_canopy_only": svg["gen_vs_save_5x5"]["log_canopy_only"],
                "stump_column_y65_72_match": svg["stump_column_-3_67_-3"]["tree_relevant_y65_y72_match"],
                "vine_groundcover_era": svg["gen_vs_save_5x5"]["vine_groundcover_era"],
            },
            "save_wide_connectivity": {
                "tree_voxels_total": conn["tree_voxels_total"],
                "components_total": conn["components_total"],
                "component_class_totals": conn["component_class_totals"],
                "tree_system_components": conn["tree_system_components"],
                "canopy_only_floating_components_true": conn["canopy_only_floating_components_true"],
                "all_tree_systems_summary": {k: v for k, v in conn["all_tree_systems_summary"].items()
                                             if k != "largest"},
                "save_block_totals": saves["tree_block_totals"],
            },
        },
        "json_vs_runtime_verdict": jvr["verdicts"],
        "first_pipeline_boundary": {
            "authored_detached_buttress_legs":
                "the ASSET itself: structures/tree_sluice_cedar_l.json already contains 3 tree "
                "6-components ([256,5,3]; all-material [286,11,4] with concrete pads) and "
                "tree_sluice_cedar_xl.json contains 6 ([690,6,2,2,1,1]); runtime stamps 1:1 (fresh-gen "
                "components identical to authored components)",
            "floating_base_logs":
                "bf/world/gen/RegionFlora.java:639-657 anchor-at-footprint-MAX+1 combined with "
                "bf/world/gen/StructureLoader.java:549-557 (v5.9.1 terrain law; floraMode skips the "
                "foundation-footing loop L581-607): on sloped ground the authored base cells hover "
                "above terrain; the same structure stamped twice yields different floater counts "
                "(23 vs 19) purely from slope",
            "missing_cedar_roots":
                "bf/world/WorldGen.java:703-717 rootDown returns at the first solid block and "
                "setGen L996-1009 only writes into air/leaves - BUTTRESS_CEDAR_ROOT(214) = 0 across "
                "the entire save AND fresh gen",
            "save_load": "NOT implicated - 0 block ids changed cell-for-cell between fresh gen and "
                         "save in the 5x5 window; stump column y65-72 identical",
        },
        "missing_dependencies": {
            "flora_boxmodels_missing": jvr["missing_dependencies_in_flora_table"],
            "reachability": "the 10 missing keys are the _2/_3 ground variants of species that DO "
                            "have region structures (litho_slag_dendrite_spire / "
                            "litho_siphon_glass_chimney / litho_resonant_tuning_spire / "
                            "anomaly_prism_lattice_arbor / flora_conduit_mycelium_column); "
                            "worldgen/region_flora.json references the BASE keys which stamp as "
                            "structures, and save_scan.json finds no flora_prop block carrying those "
                            "variants, so no warn-once fired in the real game (GLGate run3/a2b logs); "
                            "they are dead FLORA_PROP_MODELS entries that would render nothing if "
                            "ever stamped",
            "machine_fallbacks_seen_in_game_log": "13 mach_* MISSING MODEL animated-placeholder-rig "
                                                  "lines (non-tree domain, DesignBridge loadAll)",
            "tree_textures": "all 13 tree/flora textures resolve; sha256 matches zip83 export "
                             "(provenance.json textures[])",
        },
        "screenshots": {
            "primary": "work/round7b/tree/tree_spawn_screenshot_llvmpipe_v2.png (1280x1080, "
                       "llvmpipe (LLVM 19.1.7) Mesa 25.0.7 GL 4.5 Core under Xvfb :77, GLGate "
                       "--glgate world shot, player restored at -20.5,68.0,8.5 yaw 0.865 pitch 0.28 "
                       "aimed at the fragmented cedar_l at ~17.7 m; DIAGNOSTIC ONLY)",
            "v1": "work/round7b/tree/tree_spawn_screenshot_llvmpipe.png (first aim, terrain in "
                  "bottom quarter)",
            "prior_agent": "work/round7b/tree/prior_agent_run3_spawn_cam.png (copy of the previous "
                           "agent's glgate_run3 world shot at the saved spawn camera)",
            "hue_composition_v2": {"gray": 42.9, "sky_fog": 37.0, "brown": 10.6, "other": 6.8,
                                   "green": 2.7,
                                   "note": "heavy fog wash at distance on llvmpipe; tree/terrain "
                                           "content in the lower 2/3 of frame"},
        },
        "classifications": {
            "trees_fragmented_block_level": "CONFIRMED (user save + fresh-gen repro)",
            "fragmentation_origin_block_trees": "CONFIRMED: authored asset detachment (region-flora "
                                                "structures) + worldgen anchor law (RegionFlora "
                                                "L639-657 / StructureLoader v5.9.1 floraMode footing "
                                                "removal) + dead root code (WorldGen rootDown); "
                                                "NOT chunk save/load",
            "boxmodel_flora_path_fragmentation": "CONTRADICTED (single connected piece, conversion "
                                                 "lossless)",
            "missing_flora_boxmodel_variants": "CONFIRMED missing files, LOW impact (unreachable via "
                                               "current region_flora plans; warn-once never fires in "
                                               "game)",
            "save_load_tree_corruption": "CONTRADICTED (0 changed cells)",
            "canopy_only_floating_components": "CONFIRMED but small (6 components / 69 voxels in the "
                                               "save; the earlier count of 77 was vine-inflated - "
                                               "classification corrected in blocktree_connectivity.json)",
            "vine_groundcover_mega_blobs": "CONFIRMED save-era legacy (v5.8-era groundcover; current "
                                           "code no longer writes block 170 outside authored cedar "
                                           "moss cells)",
        },
    }
    with open(OUT, "w") as f:
        json.dump(summary, f, indent=1)
    print("wrote", OUT, os.path.getsize(OUT), "bytes,", len(rows), "asset rows")


if __name__ == "__main__":
    main()
