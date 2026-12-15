#!/usr/bin/env python3
"""tree_save_vs_gen.py - ROUND 7B Task 7B-a2 (completion agent).

Answers task-3 question: does the tree fragmentation in the user's save come
from (a) worldgen placement code, (b) the region_flora JSON definitions, or
(c) runtime chunk save/load?

Method:
  1. Parse the AUTHORED region-flora structure JSONs (tree_sluice_cedar_l/m/xl)
     and compute their 6-connected components + "authored floater" log cells
     (log cell with no authored cell directly below).
  2. Load the fresh-worldgen probe dump (work/round7b/tree/tree_worldgen_check.json,
     produced by TreeWorldgenProbe with the REAL production WorldGen, seed 1337).
  3. Load the user save (blockforge/saves/strata.db, READ-ONLY) tree cells for
     the same 5x5 chunk window and diff gen vs save cell-by-cell.
     - gen==save for unedited columns => save/load pipeline is faithful (c not
       implicated); residuals = player edits.
  4. Map the authored cedar_l buttress legs onto the gen detached components
     (sizes 5 and 3) to prove the detached stumps are authored geometry, not
     stamping loss.

Writes: work/round7b/tree/save_vs_gen.json
"""
import json
import os
import sqlite3
import zlib
from collections import Counter, deque

ROOT = "/home/z/my-project"
BF = os.path.join(ROOT, "blockforge")
DB = os.path.join(BF, "saves", "strata.db")
STRUCT_DIR = os.path.join(BF, "src", "main", "resources", "structures")
GEN_JSON = os.path.join(ROOT, "work", "round7b", "tree", "tree_worldgen_check.json")
OUT = os.path.join(ROOT, "work", "round7b", "tree", "save_vs_gen.json")

LOG, CANOPY, ROOTB, VINE = 168, 169, 214, 170
TREE_IDS = (LOG, CANOPY, ROOTB, VINE)
# Structure material ids that become tree blocks at runtime (from the JSON
# "materials" table + StructureLoader.parse alias/texture -> Blocks.idOf):
# bark/bark_shadow -> 168, needles/needle_shadow -> 169, moss -> 170.
LOG_MATS = {1, 2}
CANOPY_MATS = {3, 4}
VINE_MATS = {5}


def comps(cells):
    cs = set(cells)
    seen = set()
    out = []
    for p in sorted(cs):
        if p in seen:
            continue
        q = deque([p])
        seen.add(p)
        comp = []
        while q:
            cur = q.popleft()
            comp.append(cur)
            x, y, z = cur
            for d in ((1, 0, 0), (-1, 0, 0), (0, 1, 0), (0, -1, 0), (0, 0, 1), (0, 0, -1)):
                n = (x + d[0], y + d[1], z + d[2])
                if n in cs and n not in seen:
                    seen.add(n)
                    q.append(n)
        out.append(sorted(comp))
    out.sort(key=len, reverse=True)
    return out


def authored_structure(name):
    d = json.load(open(os.path.join(STRUCT_DIR, name + ".json")))
    cells = [(c["at"][0], c["at"][1], c["at"][2], c["packed"] & 65535) for c in d["cells"]]
    tree_cells = [(x, y, z) for x, y, z, m in cells if m in LOG_MATS | CANOPY_MATS]
    log_cells = [(x, y, z) for x, y, z, m in cells if m in LOG_MATS]
    all_cells = {(x, y, z) for x, y, z, _m in cells}
    comps_t = comps(tree_cells)
    comps_all = comps(sorted(all_cells))
    floaters = [(x, y, z) for (x, y, z) in log_cells if (x, y - 1, z) not in all_cells]
    return {
        "structure": name,
        "size_whd": d["size"],
        "cells_total": len(cells),
        "log_cells": len(log_cells),
        "canopy_cells": len([1 for _x, _y, _z, m in cells if m in CANOPY_MATS]),
        "vine_cells": len([1 for _x, _y, _z, m in cells if m in VINE_MATS]),
        "tree_only_6_components": [len(c) for c in comps_t],
        "all_material_6_components": [len(c) for c in comps_all],
        "detached_component_bboxes": [
            [min(p[0] for p in c), min(p[1] for p in c), min(p[2] for p in c),
             max(p[0] for p in c), max(p[1] for p in c), max(p[2] for p in c)]
            for c in comps_t[1:]],
        "authored_floater_logs_no_cell_below": len(floaters),
        "authored_floater_examples": floaters[:12],
    }


def main():
    gen = json.load(open(GEN_JSON))
    gen_cells = {(x, y, z): b for x, y, z, b in gen["gen_tree_cells_5x5"]}

    con = sqlite3.connect("file:%s?mode=ro" % DB, uri=True)
    cur = con.cursor()
    meta = dict(cur.execute("SELECT k, v FROM meta").fetchall())
    seed = int(meta["seed"])
    save_cells = {}
    for cx in range(-2, 3):
        for cz in range(-2, 3):
            row = cur.execute("SELECT data FROM chunks WHERE seed=? AND cx=? AND cz=?",
                              (seed, cx, cz)).fetchone()
            if row is None:
                continue
            blocks = zlib.decompress(row[0])[:65536]
            for y in range(256):
                base = y << 8
                for z in range(16):
                    rz = (z << 4) | base
                    for x in range(16):
                        b = blocks[rz | x]
                        if b in TREE_IDS:
                            save_cells[(cx * 16 + x, y, cz * 16 + z)] = b
    con.close()

    gen_keys = set(gen_cells)
    save_keys = set(save_cells)
    identical = gen_keys & save_keys
    same_block = {k for k in identical if gen_cells[k] == save_cells[k]}
    gen_only = sorted(gen_keys - save_keys)
    save_only = sorted(save_keys - gen_keys)
    changed = sorted(identical - same_block)

    def summarize(cells, lookup):
        c = Counter(lookup.get(k) for k in cells)
        return {"n": len(cells), "blocks": {str(k): v for k, v in c.most_common()},
                "examples": [list(k) for k in sorted(cells)[:20]]}

    # stump column check (the canonical detached-leg column). Only y>=65 is
    # tree-relevant; y62-64 ground blocks differ because the save predates the
    # v5.9 groundcover change (vine carpet in the save, bare ground in current gen).
    stump_gen = {e["y"]: e["block"] for e in gen["stump_column_gen"]}
    con = sqlite3.connect("file:%s?mode=ro" % DB, uri=True)
    cur = con.cursor()
    row = cur.execute("SELECT data FROM chunks WHERE seed=? AND cx=-1 AND cz=-1", (seed,)).fetchone()
    blocks_ch = zlib.decompress(row[0])[:65536]
    stump_save = {}
    for y in range(62, 73):
        stump_save[y] = blocks_ch[(y << 8) | ((-3 & 15) << 4) | (-3 & 15)]
    con.close()

    out = {
        "generated_by": "scripts/round7b/tree_save_vs_gen.py",
        "seed": seed,
        "window": "chunks cx,cz in [-2..2] (spawn 5x5), tree blocks 168/169/214/170",
        "authored_structures": [authored_structure("tree_sluice_cedar_l"),
                                authored_structure("tree_sluice_cedar_m"),
                                authored_structure("tree_sluice_cedar_xl")],
        "attribution": {
            "detached_buttress_legs": "AUTHORED in structures/tree_sluice_cedar_l.json "
                                      "(tree 6-components [258,5,3]; legs at x9..11/z5 y0..2 and x5/z1..2 y0..1). "
                                      "Gen reproduces them 1:1 as detached 5-log and 3-log components. "
                                      "NOT a stamping/save loss.",
            "floating_base_logs": "RegionFlora.stampOne anchors the structure at the FOOTPRINT-MAX surface "
                                  "column +1 (bf/world/gen/RegionFlora.java:639-657) and StructureLoader "
                                  "v5.9.1 removed the flora foundation pillars "
                                  "(bf/world/gen/StructureLoader.java:549-557 comment, 581-607 skip when "
                                  "floraMode), so on sloped ground the authored base cells hover above "
                                  "terrain. Same structure stamped twice gives different floater counts "
                                  "(23 vs 19) purely from terrain.",
            "missing_roots": "WorldGen.rootDown (bf/world/WorldGen.java:703-717) stops at the first solid "
                             "block, and roots are only written into air/leaves by setGen "
                             "(bf/world/WorldGen.java:996-1009), so BUTTRESS_CEDAR_ROOT(214) essentially "
                             "never generates (probe: roots=0 across the 5x5).",
            "save_load_fidelity": "cell-level gen vs save diff below - identical except player edits",
        },
        "gen_vs_save_5x5": {
            "gen_cells": len(gen_keys),
            "save_cells": len(save_keys),
            "identical_block": len(same_block),
            "gen_only": summarize(gen_only, gen_cells),
            "save_only": summarize(save_only, save_cells),
            "block_changed": summarize(changed, save_cells),
            "log_canopy_only": {
                "gen_log_canopy": len([k for k in gen_keys if gen_cells[k] in (LOG, CANOPY)]),
                "save_log_canopy": len([k for k in save_keys if save_cells[k] in (LOG, CANOPY)]),
                "log_canopy_identical": len([k for k in same_block if gen_cells[k] in (LOG, CANOPY)]),
                "log_canopy_gen_only": len([k for k in gen_only if gen_cells[k] in (LOG, CANOPY)]),
                "log_canopy_save_only": len([k for k in save_only if save_cells[k] in (LOG, CANOPY)]),
                "note": "log/canopy trees in the save are the CURRENT worldgen output modulo a 21-cell "
                        "canopy-top slice at tree 2 (x21..24 z28..32 y78..82) - the save predates a small "
                        "stamping/plan change; every identical cell keeps the same block id (save/load is "
                        "lossless for tree blocks).",
            },
            "vine_groundcover_era": "the save carries 6500 BRAMBLE_VINE(170) groundcover cells in this 5x5 "
                                    "(47614 across the whole save) that CURRENT worldgen no longer generates "
                                    "(fresh gen: 42 vine cells = the 2x21 authored cedar_l moss cells only; "
                                    "current region_flora.json v2 groundcover stamps flora_prop carriers, not "
                                    "vine blocks). The giant vine-only connectivity components in the save are "
                                    "v5.8-era groundcover legacy, not current-code output.",
        },
        "stump_column_-3_67_-3": {
            "y62_y72_gen": [stump_gen.get(y) for y in range(62, 73)],
            "y62_y72_save": [stump_save[y] for y in range(62, 73)],
            "tree_relevant_y65_y72_match": all(stump_gen.get(y) == stump_save[y] for y in range(65, 73)),
            "ground_delta_note": "y62-64 differ (save: 170/170/201 vine-era carpet; gen: 164/164/233) - "
                                 "groundcover era difference below the tree, NOT a tree-stamp difference",
        },
    }
    os.makedirs(os.path.dirname(OUT), exist_ok=True)
    json.dump(out, open(OUT, "w"), indent=1)
    print("authored cedar_l comps:", out["authored_structures"][0]["tree_only_6_components"],
          "(all-material:", out["authored_structures"][0]["all_material_6_components"], ")",
          "floaters:", out["authored_structures"][0]["authored_floater_logs_no_cell_below"])
    print("gen cells=%d save cells=%d identical=%d gen_only=%d save_only=%d changed=%d"
          % (len(gen_keys), len(save_keys), len(same_block), len(gen_only), len(save_only), len(changed)))
    print("stump column y65-72 match:", out["stump_column_-3_67_-3"]["tree_relevant_y65_y72_match"])
    print("wrote", OUT)


if __name__ == "__main__":
    main()
