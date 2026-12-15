#!/usr/bin/env python3
"""ROUND 7B-c: REGION TEXTURE IDENTITY CHECK.

Answers the core question: when regional textures "look identical", is that
(a) genuinely identical ASSIGNMENT (same stem/PNG/atlas cell),
(b) genuinely identical BINDING (different cells, identical pixels), or
(c) different textures that merely LOOK similar (pixel-level metrics)?

Inputs:
  - atlas probe stdout: work/round7b/region/dumps/atlas_probe_stdout.txt
    (produced by RegionAtlasProbe; see region_ab_shots.sh / README)
  - classpath PNGs under blockforge/src/main/resources/textures/
  - atlas cell PNGs under work/round7b/region/atlas_cells/

Outputs:
  work/round7b/region/atlas_cells.json
  work/round7b/region/identity_matrix.json
  work/round7b/region/diff_images/diff_<a>_<b>.png  (per compared pair)

Read-only on blockforge/.
"""
import hashlib
import json
import os
import re
import sys

from PIL import Image, ImageChops

ROOT = "/home/z/my-project"
BF = os.path.join(ROOT, "blockforge")
RES = os.path.join(BF, "src/main/resources")
WORK = os.path.join(ROOT, "work/round7b/region")
PROBE_STDOUT = os.path.join(WORK, "dumps/atlas_probe_stdout.txt")
CELLS_DIR = os.path.join(WORK, "atlas_cells")
DIFF_DIR = os.path.join(WORK, "diff_images")
CELLS_JSON = os.path.join(WORK, "atlas_cells.json")
MATRIX_JSON = os.path.join(WORK, "identity_matrix.json")

# Region roles -> block ids (WorldGen.applyStratumSurface, WorldGen.java L553-612)
REGION_ROLES = {
    "S1_surface": 233, "S1_subsurface": 164,
    "S2_surface": 236, "S2_subsurface": 173,
    "S3_surface": 209, "S3_subsurface": 24,
    "S4_surface": 210, "S4_subsurface": 211,
    "S5_surface": 213, "S5_subsurface": 24,
}

# look-alike candidate blocks (family members worth comparing)
EXTRA = {
    "moss_block": 81, "basalt": 85, "abyssal_chitin_blk": 117, "spire_ceramic_blk": 125,
    "gloom_vein_stone": 160, "shelf_loam": 166, "river_cobble": 167, "ash_soil": 172,
    "hex_bench_basalt": 174, "trench_silt": 179, "vent_basalt": 183,
    "voidsteel_nodule_ore": 184, "spire_ceramic_tile": 186, "cloud_moss": 187,
}

# material-tile stems (DesignBridge sidecar bindings, Atlas.materialLayer)
MATERIALS = ["abyssal_chitin", "oxidized_fiber"]

# strata ring names (strata_layout.json)
STRATUM_NAMES = {1: "Overgrown Shelf", 2: "Ashen Foundry Basin", 3: "Abyssal Trench",
                 4: "Fractured Spire", 5: "Rift Strata"}

# Pairwise comparisons: (label, a_role_or_block, b_role_or_block, expectation)
PAIRS = [
    ("S1_surface_vs_S1_subsurface", "S1_surface", "S1_subsurface", "differ (deck vs mossed concrete walls)"),
    ("S1_surface_vs_S2_surface", "S1_surface", "S2_surface", "differ (strata palette intent)"),
    ("S2_surface_vs_S2_subsurface", "S2_surface", "S2_subsurface", "differ (bench top vs slag crust)"),
    ("S2_subsurface_vs_S3_surface", "S2_subsurface", "S3_surface", "differ (strata palette intent)"),
    ("S3_surface_vs_S3_subsurface", "S3_surface", "S3_subsurface", "differ (seabed vs deepslate)"),
    ("S3_surface_vs_S4_surface", "S3_surface", "S4_surface", "differ (strata palette intent)"),
    ("S4_surface_vs_S4_subsurface", "S4_surface", "S4_subsurface", "differ (slab vs trim)"),
    ("S1_surface_vs_S4_surface", "S1_surface", "S4_surface", "differ (strata palette intent)"),
    # identity-sharing suspects found in the binding dump
    ("S3_surface_vs_voidsteel_ore", "S3_surface", "voidsteel_nodule_ore", "differ (region surface vs ore)"),
    ("S3_surface_vs_material_abyssal_chitin", "S3_surface", "material:abyssal_chitin", "differ (region surface vs mob-material tile)"),
    ("S4_surface_vs_spire_ceramic_blk", "S4_surface", "spire_ceramic_blk", "differ (slab vs generic ceramic)"),
    # perceptual look-alike families
    ("moss_family:shelf_moss_turf_vs_lush_moss_turf", "S1_surface", "moss_block", "look-similar probe"),
    ("moss_family:shelf_moss_turf_vs_cloud_moss", "S1_surface", "cloud_moss", "look-similar probe"),
    ("moss_family:mossed_concrete_vs_cloud_moss", "S1_subsurface", "cloud_moss", "look-similar probe"),
    ("basalt_family:dressed_masonry_vs_hex_bench", "basalt", "hex_bench_basalt", "look-similar probe"),
    ("basalt_family:dressed_masonry_vs_vent_basalt", "basalt", "vent_basalt", "look-similar probe"),
    ("ceramic_family:spire_ceramic_vs_tile", "spire_ceramic_blk", "spire_ceramic_tile", "look-similar probe"),
    ("silt_family:abyssal_chitin_png_vs_trench_silt", "S3_surface", "trench_silt", "look-similar probe"),
    ("crust_family:ash_soil_vs_slag_crust", "ash_soil", "S2_subsurface", "look-similar probe"),
]


def sha256(path):
    h = hashlib.sha256()
    with open(path, "rb") as f:
        for chunk in iter(lambda: f.read(65536), b""):
            h.update(chunk)
    return h.hexdigest()


def parse_probe():
    """Parse RegionAtlasProbe stdout into cells/blocks/materials structures."""
    cells = []       # dict(block, key, face, stem, layer, cellsha)
    materials = {}   # stem -> dict(layer, cellsha)
    stem_layers = {}  # stem -> layer via textureLayerAny (BLOCK_TEXTURE_LAYERS or MATERIAL)
    stratum_map = {}
    atlas_layers = None
    with open(PROBE_STDOUT) as f:
        for line in f:
            m = re.match(r"ATLAS-SUMMARY layers=(\d+)", line)
            if m:
                atlas_layers = int(m.group(1))
            m = re.match(r"CELL block=(\d+) key=(\S+) face=(\S+) stem=(\S+) layer=(-?\d+) cellsha=([0-9a-f-]+)", line)
            if m:
                cells.append({"block": int(m.group(1)), "key": m.group(2), "face": m.group(3),
                              "stem": m.group(4), "layer": int(m.group(5)), "cellsha": m.group(6)})
            m = re.match(r"MATERIAL stem=(\S+) layer=(-?\d+) cellsha=([0-9a-f-]+)", line)
            if m:
                materials[m.group(1)] = {"layer": int(m.group(2)), "cellsha": m.group(3)}
            m = re.match(r"STEM-LAYER stem=(\S+) layer=(-?\d+) cellsha=([0-9a-f-]+)", line)
            if m:
                stem_layers[m.group(1)] = {"layer": int(m.group(2)), "cellsha": m.group(3)}
            m = re.match(r"STRATUM-MAP (.+)", line)
            if m:
                for part in m.group(1).split():
                    sid, rest = part.split(":")
                    surf, under = rest.split(",")
                    stratum_map[int(sid)] = {"surface": int(surf), "subsurface": int(under)}
    return cells, materials, stem_layers, stratum_map, atlas_layers


def blocks_json_entry(bid):
    with open(os.path.join(RES, "blocks.json")) as f:
        d = json.load(f)
    return next(b for b in d["blocks"] if b["id"] == bid)


def stem_of(bid, entry_cache={}):
    if bid not in entry_cache:
        entry_cache[bid] = blocks_json_entry(bid)
    tex = entry_cache[bid].get("textures", {})
    t = tex.get("all") or tex.get("top") or tex.get("side")
    if isinstance(t, dict) and t.get("paint") == "png":
        return t.get("texture")
    return None


def paint_of(bid, entry_cache={}):
    if bid not in entry_cache:
        entry_cache[bid] = blocks_json_entry(bid)
    tex = entry_cache[bid].get("textures", {})
    t = tex.get("all") or tex.get("top") or tex.get("side")
    return t.get("paint") if isinstance(t, dict) else None


def cell_info(bid, cells):
    tops = [c for c in cells if c["block"] == bid and c["face"] in ("top", "all")]
    return tops[0] if tops else None


def resolve_png(stem):
    """Atlas.loadPngTile order: CWD textures/ then classpath /textures/."""
    cwd = os.path.join(BF, "textures", stem + ".png")
    cp = os.path.join(RES, "textures", stem + ".png")
    if os.path.isfile(cwd):
        return cwd, "cwd_sidecar"
    if os.path.isfile(cp):
        return cp, "classpath"
    return None, None


def pixel_metrics(a_path, b_path, diff_out=None):
    """Mean abs diff per channel, % pixels differing beyond thresholds, avg colors."""
    a = Image.open(a_path).convert("RGB")
    b = Image.open(b_path).convert("RGB")
    if a.size != (16, 16):
        a = a.resize((16, 16), Image.NEAREST)
    if b.size != (16, 16):
        b = b.resize((16, 16), Image.NEAREST)
    pa, pb = a.load(), b.load()
    n = 256
    mad = gt16 = gt32 = 0
    ar = ag = ab_ = br = bg = bb = 0
    maxd = 0
    for y in range(16):
        for x in range(16):
            ra, ga, ba = pa[x, y]
            rb, gb, bbb = pb[x, y]
            d = (abs(ra - rb) + abs(ga - gb) + abs(ba - bbb)) / 3.0
            mad += d
            if d > 16:
                gt16 += 1
            if d > 32:
                gt32 += 1
            maxd = max(maxd, d)
            ar += ra; ag += ga; ab_ += ba
            br += rb; bg += gb; bb += bbb
    if diff_out:
        diff = ImageChops.difference(a, b)
        # amplify x8 so subtle diffs are visible
        diff = diff.point(lambda v: min(255, v * 8))
        diff.resize((128, 128), Image.NEAREST).save(diff_out)
    return {
        "mean_abs_diff_0_255": round(mad / n, 2),
        "max_abs_diff": round(maxd, 1),
        "pct_pixels_diff_gt16": round(100.0 * gt16 / n, 1),
        "pct_pixels_diff_gt32": round(100.0 * gt32 / n, 1),
        "avg_rgb_a": [ar // n, ag // n, ab_ // n],
        "avg_rgb_b": [br // n, bg // n, bb // n],
    }


def classify_pair(a_id_or_mat, b_id_or_mat, cells, materials):
    """Return dict with file/binding/pixel layers for one pair."""
    def res(spec):
        if isinstance(spec, str) and spec.startswith("material:"):
            stem = spec.split(":", 1)[1]
            m = materials.get(stem)
            return {"kind": "material_tile", "stem": stem,
                    "layer": m["layer"] if m else None,
                    "cellsha": m["cellsha"] if m else None,
                    "png": None, "png_layer": None}
        bid = spec
        stem = stem_of(bid)
        png_path, layer_name = (resolve_png(stem) if stem else (None, None))
        cell = cell_info(bid, cells)
        return {"kind": "block", "block": bid, "key": cell["key"] if cell else None,
                "paint": paint_of(bid), "stem": stem,
                "layer": cell["layer"] if cell else None,
                "cellsha": cell["cellsha"] if cell else None,
                "png": png_path, "png_layer": layer_name}

    A, B = res(a_id_or_mat), res(b_id_or_mat)
    out = {"a": A, "b": B}
    # 1) file identity
    if A.get("png") and B.get("png"):
        out["files_identical_sha"] = sha256(A["png"]) == sha256(B["png"])
    else:
        out["files_identical_sha"] = None  # at least one side is procedural
    # 2) binding identity (cell content)
    if A.get("cellsha") and B.get("cellsha"):
        out["binding_identical_cellsha"] = A["cellsha"] == B["cellsha"]
    else:
        out["binding_identical_cellsha"] = None
    out["cells_distinct_indices"] = (A.get("layer") is not None and B.get("layer") is not None
                                     and A["layer"] != B["layer"])
    # 3) pixel metrics (prefer PNG files; fall back to dumped cell PNGs)
    a_img = A.get("png") or cell_png(A)
    b_img = B.get("png") or cell_png(B)
    if a_img and b_img:
        diff_out = os.path.join(DIFF_DIR, "diff_%s_%s.png" % (os.path.basename(a_img)[:-4], os.path.basename(b_img)[:-4]))
        out["pixels"] = pixel_metrics(a_img, b_img, diff_out)
        out["diff_image"] = diff_out
        p = out["pixels"]
        if out["files_identical_sha"]:
            out["verdict"] = "IDENTICAL_ASSIGNMENT"
        elif out["binding_identical_cellsha"]:
            out["verdict"] = "IDENTICAL_BINDING_DIFFERENT_CELL_INDEX"
        elif p["mean_abs_diff_0_255"] < 8 and p["pct_pixels_diff_gt32"] < 10:
            out["verdict"] = "DIFFERENT_BUT_NEAR_IDENTICAL_PIXELS"
        elif p["pct_pixels_diff_gt32"] < 45:
            out["verdict"] = "DIFFERENT_SIMILAR_PALETTE"
        else:
            out["verdict"] = "GENUINELY_DISTINCT"
    else:
        out["verdict"] = "NOT_COMPARABLE_NO_PNG"
    return out


def cell_png(info):
    if not info or info.get("layer") is None:
        return None
    if info["kind"] == "material_tile":
        name = "%s_material_layer%d.png" % (info["stem"], info["layer"])
    elif info.get("stem"):
        name = "%s_layer%d.png" % (info["stem"], info["layer"])
    else:
        # procedural paint cell dumped as <key>_<face>_layer<N>.png by the probe
        name = "%s_top_layer%d.png" % (info.get("key") or ("block%d" % info["block"]), info["layer"])
    p = os.path.join(CELLS_DIR, name)
    return p if os.path.isfile(p) else None


def main():
    os.makedirs(DIFF_DIR, exist_ok=True)
    cells, materials, stem_layers, stratum_map, atlas_layers = parse_probe()

    # ---- atlas_cells.json ----
    blocks_doc = {}
    for role, bid in REGION_ROLES.items():
        entry = {"role": role, "block": bid, "stratum": int(role[1]),
                 "stratum_name": STRATUM_NAMES[int(role[1])],
                 "paint": paint_of(bid), "stem": stem_of(bid)}
        cell = cell_info(bid, cells)
        if cell:
            entry["atlas_layer"] = cell["layer"]
            entry["cellsha"] = cell["cellsha"]
        png, layer_name = (resolve_png(entry["stem"]) if entry["stem"] else (None, None))
        if png:
            entry["png_path"] = png
            entry["png_winner_layer"] = layer_name
            entry["png_sha256"] = sha256(png)
            entry["png_size"] = os.path.getsize(png)
        blocks_doc[role] = entry
    doc = {
        "source": "RegionAtlasProbe (work/round7b/region/src/RegionAtlasProbe.java)",
        "atlas_layers_total": atlas_layers,
        "stratum_block_map": stratum_map,
        "cells": cells,
        "materials": materials,
        "stem_layers": stem_layers,
        "region_roles": blocks_doc,
    }
    with open(CELLS_JSON, "w") as f:
        json.dump(doc, f, indent=1)
    print("[identity] wrote", CELLS_JSON)

    # ---- identity matrix ----
    pairs_out = []
    for label, a, b, expectation in PAIRS:
        a_spec = REGION_ROLES[a] if a in REGION_ROLES else EXTRA.get(a, a)
        b_spec = REGION_ROLES[b] if b in REGION_ROLES else EXTRA.get(b, b)
        r = classify_pair(a_spec, b_spec, cells, materials)
        r = {"pair": label, "expectation": expectation, **r}
        pairs_out.append(r)

    # verdict roll-up for the region roles themselves
    matrix = {
        "task": "ROUND 7B-c region texture identity",
        "generated_by": "scripts/round7b/region_identity_check.py",
        "atlas_layers_total": atlas_layers,
        "region_roles": blocks_doc,
        "pairs": pairs_out,
        "verdict_legend": {
            "IDENTICAL_ASSIGNMENT": "same PNG file bound (sha-identical) - genuinely identical",
            "IDENTICAL_BINDING_DIFFERENT_CELL_INDEX": "different atlas cell indices but pixel-identical content (same stem baked twice or material tile copy)",
            "DIFFERENT_BUT_NEAR_IDENTICAL_PIXELS": "different files, mean abs diff < 8/255 - 'looks identical' is perceptual",
            "DIFFERENT_SIMILAR_PALETTE": "different files sharing a palette family",
            "GENUINELY_DISTINCT": "different files, clearly different pixels",
            "NOT_COMPARABLE_NO_PNG": "no PNG on one side (procedural paint) or probe artifact missing",
        },
    }
    with open(MATRIX_JSON, "w") as f:
        json.dump(matrix, f, indent=1)
    print("[identity] wrote", MATRIX_JSON)

    print()
    print("== PAIRWISE IDENTITY ==")
    for r in pairs_out:
        px = r.get("pixels")
        extra = ""
        if px:
            extra = " mad=%.1f gt16=%.0f%% gt32=%.0f%%" % (px["mean_abs_diff_0_255"], px["pct_pixels_diff_gt16"], px["pct_pixels_diff_gt32"])
        print(f"{r['pair']:<52} file_ident={r['files_identical_sha']} bind_ident={r['binding_identical_cellsha']} -> {r['verdict']}{extra}")
    return 0


if __name__ == "__main__":
    sys.exit(main())
