#!/usr/bin/env python3
"""R23 W7 / S9b: count FLOATING CROWN CELLS in the authored tree structures.

A crown cell is FLOATING when no structure cell exists directly below it
(no face-contact below). W7b gate: floating-crown cells = 0; slab_half
(form 1) banned from crowns; contiguous cube bands with overhang <= 1
per step (corbel under anything larger).

Per-species canopy material sets derived from each JSON's own alias table
(crown aliases: needles/needle_shadow/moss/rust/magma/plume/gold_plume/
cyan/teal/biolum/copper/fungus/olive/shear - structural aliases like
bark/steel/concrete/sap/brass/iron/rail/ceramic/carbon are NOT crown).

Usage: python3 count_floating_crowns.py [--json out.json]
"""
import json, glob, os, sys

STRUCT = "/home/z/my-project/blockforge/src/main/resources/structures"

# per-file canopy material ids (from each file's alias table; verified above)
CANOPY = {
    "tree_sluice_cedar_l":       {3, 4, 5},
    "tree_sluice_cedar_m":       {3, 4, 5},
    "tree_sluice_cedar_xl":      {3, 4, 5},
    "tree_cinder_banyan_l":      {4, 5, 7},
    "tree_cinder_banyan_m":      {4, 5, 7},
    "tree_cinder_banyan_xl":     {4, 5, 7},
    "tree_abyssal_mangrove_l":   {4, 5},
    "tree_abyssal_mangrove_m":   {4, 5},
    "tree_abyssal_mangrove_xl":  {4, 5, 6},
    # strangler crowns are FUNGUS caps; copper belongs to the root weave
    # (structural, exempt) - see scripts/r20/generate_titans.py R23 note
    "tree_conduit_strangler_l":  {3},
    "tree_conduit_strangler_m":  {3},
    "tree_conduit_strangler_xl": {3},
    "tree_rift_helix_banyan_l":  {3, 4, 6},
    "tree_rift_helix_banyan_m":  {3, 4, 6},
    "tree_rift_helix_banyan_xl": {3, 4, 6},
    "tree_spire_cypress_l":      {5, 6},
    "tree_spire_cypress_m":      {5, 6},
    "tree_spire_cypress_xl":     {5, 6},
}
# forms (strata.structure.v1 form table): 1 = slab_half
FORM_SLAB = 1


def packed_mat(p):
    return p & 0xFF


def packed_form(p):
    return (p >> 16) & 0x3F


def analyze(path):
    d = json.load(open(path))
    name = os.path.basename(path)[:-5]
    cells = {(c["at"][0], c["at"][1], c["at"][2]): c["packed"] for c in d["cells"]}
    canopy = CANOPY[name]
    crown = {pos: p for pos, p in cells.items() if packed_mat(p) in canopy}
    floating = {}
    slab_crown = 0
    for (x, y, z), p in crown.items():
        if (x, y - 1, z) not in cells:
            floating[(x, y, z)] = p
        if packed_form(p) == FORM_SLAB:
            slab_crown += 1
    # per-y breakdown of floating cells
    per_y = {}
    for (x, y, z), p in floating.items():
        per_y[y] = per_y.get(y, 0) + 1
    # per-mat breakdown
    per_mat = {}
    for (x, y, z), p in floating.items():
        m = packed_mat(p)
        per_mat[m] = per_mat.get(m, 0) + 1
    return {
        "file": name,
        "total_cells": len(cells),
        "crown_cells": len(crown),
        "floating_crown_cells": len(floating),
        "slab_half_in_crown": slab_crown,
        "floating_per_y": dict(sorted(per_y.items())),
        "floating_per_mat": dict(sorted(per_mat.items())),
    }


def main():
    out_json = "--json" in sys.argv
    results = []
    for path in sorted(glob.glob(f"{STRUCT}/tree_*.json")):
        results.append(analyze(path))
    if out_json:
        j = sys.argv[sys.argv.index("--json") + 1]
        json.dump(results, open(j, "w"), indent=1)
        print(f"[counter] {len(results)} files -> {j}")
    tot_f = sum(r["floating_crown_cells"] for r in results)
    tot_s = sum(r["slab_half_in_crown"] for r in results)
    print(f"{'file':30s} {'cells':>6s} {'crown':>6s} {'FLOAT':>6s} {'slabH':>6s}")
    for r in results:
        print(f"{r['file']:30s} {r['total_cells']:6d} {r['crown_cells']:6d} "
              f"{r['floating_crown_cells']:6d} {r['slab_half_in_crown']:6d}")
    print(f"{'TOTAL':30s} {'':6s} {'':6s} {tot_f:6d} {tot_s:6d}")
    for r in results:
        if r["floating_crown_cells"]:
            print(f"  {r['file']}: floating per y {r['floating_per_y']} per mat {r['floating_per_mat']}")


if __name__ == "__main__":
    main()
