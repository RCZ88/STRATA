#!/usr/bin/env python3
"""ROUND 9 BEFORE measurements on the shipped asset JSONs.

Measures the spatial-interpretation defects found by the Round 9 mapping,
against the ASSETS AS SHIPPED (blockforge/src/main/resources). Produces a
JSON + text report under work/round9/before/.
"""
import json, glob, os, sys, collections

ROOT = "/home/z/my-project/blockforge/src/main/resources"
OUT = "/home/z/my-project/work/round9/before"
os.makedirs(OUT, exist_ok=True)

STRUCT_DIR = os.path.join(ROOT, "structures")
BOX_DIR = os.path.join(ROOT, "boxmodels")

# --- structure.v1 ---------------------------------------------------------
struct_report = []
total_cells = 0
oob_structs = 0
oob_cells = 0
fmt_present = 0
for f in sorted(glob.glob(os.path.join(STRUCT_DIR, "*.json"))):
    d = json.load(open(f))
    key = os.path.basename(f)[:-5]
    w, h, dd = d["size"]
    cells = d["cells"]
    total_cells += len(cells)
    has_fmt = d.get("format") == "strata.structure.v1"
    if has_fmt:
        fmt_present += 1
    oob = []
    xs = [c["at"][0] for c in cells]
    ys = [c["at"][1] for c in cells]
    zs = [c["at"][2] for c in cells]
    for c in cells:
        x, y, z = c["at"]
        if not (0 <= x < w and 0 <= y < h and 0 <= z < dd):
            oob.append(c["at"])
    mats = d.get("materials", [])
    mat_ids = [m["id"] for m in mats]
    oob_mat = [m["id"] for m in mats if not (0 <= m["id"] < 32)]
    occ_w = max(xs) - min(xs) + 1
    occ_h = max(ys) - min(ys) + 1
    occ_d = max(zs) - min(zs) + 1
    bbox = w * h * dd
    if oob:
        oob_structs += 1
        oob_cells += len(oob)
    struct_report.append({
        "key": key, "format_ok": has_fmt, "size": [w, h, dd],
        "cells": len(cells), "oob_cells": oob[:10], "oob_count": len(oob),
        "materials": len(mats), "mat_id_oob": oob_mat,
        "mat_id_range": [min(mat_ids), max(mat_ids)] if mat_ids else None,
        "forms_declared": len(d.get("forms", [])),
        "occupied_bbox": [occ_w, occ_h, occ_d],
        "bbox_fill_pct": round(100.0 * len(cells) / max(1, bbox), 2),
    })

# trunk displacement for tree structures (trunk = densest column, R8 heuristic)
tree_disp = []
for f in sorted(glob.glob(os.path.join(STRUCT_DIR, "tree_*.json"))):
    d = json.load(open(f))
    w, h, dd = d["size"]
    colcount = collections.Counter((c["at"][0], c["at"][2]) for c in d["cells"])
    best = None; bestn = -1
    for x in range(w):
        for z in range(dd):
            n = colcount.get((x, z), 0)
            if n > bestn:
                bestn = n; best = (x, z)
    dx = best[0] - w // 2
    dz = best[1] - dd // 2
    tree_disp.append({"key": os.path.basename(f)[:-5], "size": [w, dd],
                      "trunk": list(best), "cells_in_trunk": bestn,
                      "disp_from_w2d2": [dx, dz],
                      "even_size": (w % 2 == 0 or dd % 2 == 0)})

# --- boxmodel.v1 ----------------------------------------------------------
box_report = {"files": 0, "sockets_ignored": 0, "units_declared": 0,
              "anim_keys_ignored": collections.Counter(), "bones": 0,
              "cubes": 0, "empty_bone_sockets": 0, "fx_files": 0}
box_list = []
for f in sorted(glob.glob(os.path.join(BOX_DIR, "*.json"))):
    d = json.load(open(f))
    key = os.path.basename(f)[:-5]
    box_report["files"] += 1
    if d.get("format") != "designbridge.boxmodel.v1":
        box_list.append({"key": key, "legacy": True})
        continue
    if "units" in d:
        box_report["units_declared"] += 1
    if "sockets" in d:
        box_report["sockets_ignored"] += 1
    if "fx" in d:
        box_report["fx_files"] += 1
    nb = nc = 0
    es = 0
    for an, a in (d.get("animations") or {}).items():
        for k in a.get("keys", []):
            for fld in ("scale", "ease", "visible", "color"):
                if fld in k:
                    box_report["anim_keys_ignored"][fld] += 1
    for b in d.get("bones", []):
        nb += 1
        cs = b.get("cubes") or []
        nc += len(cs)
        if not cs:
            es += 1
    box_report["bones"] += nb
    box_report["cubes"] += nc
    box_report["empty_bone_sockets"] += es
    box_list.append({"key": key, "bones": nb, "cubes": nc,
                     "sockets": len(d.get("sockets", {})),
                     "clips": len(d.get("animations", {}))})

report = {
    "structures": {
        "files": len(struct_report),
        "format_strata_structure_v1_present": fmt_present,
        "total_cells": total_cells,
        "files_with_oob_cells": oob_structs,
        "oob_cells_total": oob_cells,
        "bbox_fill_pct_min": min(r["bbox_fill_pct"] for r in struct_report),
        "bbox_fill_pct_max": max(r["bbox_fill_pct"] for r in struct_report),
        "detail": struct_report,
    },
    "tree_trunk_displacement": tree_disp,
    "boxmodels": dict(box_report, anim_keys_ignored=dict(box_report["anim_keys_ignored"])),
    "boxmodels_detail": box_list,
}
with open(os.path.join(OUT, "asset_defect_measurements.json"), "w") as fh:
    json.dump(report, fh, indent=1)

print("=== STRUCTURES ===")
print(f"files: {len(struct_report)}  format field correct: {fmt_present}")
print(f"cells total: {total_cells}  OOB cells: {oob_cells} in {oob_structs} files")
print(f"bbox fill %: min {report['structures']['bbox_fill_pct_min']}  max {report['structures']['bbox_fill_pct_max']}")
print("=== TREE TRUNK vs (w/2,d/2) ===")
for t in tree_disp:
    print(f"  {t['key']:34s} size={t['size']} trunk={t['trunk']} disp={t['disp_from_w2d2']} even={t['even_size']}")
print("=== BOXMODELS ===")
print(f"files: {box_report['files']}  units declared: {box_report['units_declared']}")
print(f"sockets objects IGNORED by v1 parser: {box_report['sockets_ignored']} files")
print(f"fx objects (no runtime consumer): {box_report['fx_files']} files")
print(f"anim keys ignored: {dict(box_report['anim_keys_ignored'])}")
print(f"bones: {box_report['bones']}  cubes: {box_report['cubes']}  empty-bone sockets: {box_report['empty_bone_sockets']}")
print(f"\nfull report -> {OUT}/asset_defect_measurements.json")
