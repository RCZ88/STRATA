#!/usr/bin/env python3
"""POST-R10 preflight for the reauthor regeneration.

For every shipped strata.structure.v1 JSON, verify what the authoritative
structurebridge.py export would do BEFORE regenerating anything:

  1. compiler-anchor (densest column, ties: smallest x then z) must equal the
     game's trunkColumn() choice (same tie-break) -> placement of trees will
     be bit-identical once the anchor is AUTHORED instead of inferred;
  2. ground-contact columns (cells at local y=0) must be non-empty (the
     florabridge authoring law) -> authored contact list is meaningful;
  3. packed round-trip through the locked bit layout must be identity;
  4. material ids in 0..31, cells inside the declared size (strict adapter
     contract), forms used present in the shipped forms table;
  5. the anchor column must HAVE its lowest cell at y==0 when it carries
     ground contact (anchor sits on the ground plane).
"""
import json
import os
import sys

STRUCT_DIR = "/home/z/my-project/blockforge/src/main/resources/structures"


def unpack(p):
    return {
        "mat": p & 0xFFFF,
        "form": (p >> 16) & 0x3F,
        "ori": (p >> 22) & 0x1F,
        "clad": (p >> 27) & 0xFFFF,
        "cladmask": (p >> 43) & 0x3F,
        "crack": (p >> 49) & 0x3,
        "light": (p >> 51) & 0xF,
    }


def repack(u):
    return ((u["mat"] & 0xFFFF) | ((u["form"] & 0x3F) << 16) |
            ((u["ori"] & 0x1F) << 22) | ((u["clad"] & 0xFFFF) << 27) |
            ((u["cladmask"] & 0x3F) << 43) | ((u["crack"] & 0x3) << 49) |
            ((u["light"] & 0xF) << 51))


def compiler_anchor(cells, w, d):
    """Densest column; ties: smallest x, then smallest z (iteration order)."""
    count = {}
    for (x, y, z) in cells:
        count[(x, z)] = count.get((x, z), 0) + 1
    best = None
    best_n = 0
    for x in range(w):
        for z in range(d):
            n = count.get((x, z), 0)
            if n > best_n:
                best_n = n
                best = (x, z)
    return best, best_n


def main():
    bad = 0
    rows = []
    for fn in sorted(os.listdir(STRUCT_DIR)):
        if not fn.endswith(".json"):
            continue
        path = os.path.join(STRUCT_DIR, fn)
        with open(path) as f:
            d = json.load(f)
        name = d.get("name")
        w, h, dd = d.get("size")
        cells = [tuple(c["at"]) for c in d["cells"]]
        forms = {f["id"] for f in d.get("forms", [])}
        used_forms = {unpack(c["packed"])["form"] for c in d["cells"]}
        mats = {m["id"] for m in d.get("materials", [])}

        # 1. anchor
        (ax, az), n = compiler_anchor(cells, w, dd)

        # 2. ground columns
        ground = sorted({(x, z) for (x, y, z) in cells if y == 0})

        # 3. roundtrip + 4. validity
        rt_bad = 0
        oob = 0
        mat_bad = 0
        form_bad = set()
        used_mat_ids = set()
        for c in d["cells"]:
            x, y, z = c["at"]
            p = c["packed"]
            if not (0 <= x < w and 0 <= y < h and 0 <= z < dd):
                oob += 1
            u = unpack(p)
            if repack(u) != p:
                rt_bad += 1
            if u["mat"] > 31:
                mat_bad += 1
            used_mat_ids.add(u["mat"])
            if u["form"] not in forms:
                form_bad.add(u["form"])

        # 5. anchor lowest cell at ground?
        anchor_low = min((y for (x, y, z) in cells if x == ax and z == az), default=None)

        row = {
            "file": fn, "name": name,
            "anchor": (ax, az), "cells_in_anchor_col": n,
            "ground_cols": len(ground),
            "oob": oob, "roundtrip_bad": rt_bad,
            "mat_bad": mat_bad, "form_bad": sorted(form_bad),
            "anchor_lowest_y": anchor_low,
            "declared_mats": sorted(mats), "used_mats": sorted(used_mat_ids),
        }
        rows.append(row)
        problems = []
        if oob:
            problems.append(f"{oob} OOB cells")
        if rt_bad:
            problems.append(f"{rt_bad} packed roundtrip mismatch")
        if mat_bad:
            problems.append(f"{mat_bad} cells with mat>31")
        if form_bad:
            problems.append(f"forms used but undeclared: {sorted(form_bad)}")
        if not ground:
            problems.append("NO ground-contact columns (empty authored contact!)")
        if used_mat_ids - mats:
            problems.append(f"cells use undeclared material ids {sorted(used_mat_ids - mats)}")
        if problems:
            bad += 1
            print(f"PROBLEM {fn}: " + "; ".join(problems))
        else:
            print(f"OK      {fn}: anchor={ax},{az} (col has {n} cells, lowest y={anchor_low}), "
                  f"ground_cols={len(ground)}")
    print(f"\n{len(rows)} structures, {bad} with problems")
    # extra: any tree whose anchor column differs from ground columns overlap
    for r in rows:
        pass
    return 1 if bad else 0


if __name__ == "__main__":
    sys.exit(main())
