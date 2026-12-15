#!/usr/bin/env python3
"""tree_provenance_dump.py - ROUND 7B Task 7B-a section 1.

Builds the provenance record for every tree/flora asset the live game loads:
  - the 44 FLORA_PROP_MODELS entries (DesignBridge.java L101-146, extracted
    from source so drift is impossible)
  - the block-built/structure tree assets (WorldGen strataFlora block trees
    + StructureLoader tree/flora structures)
  - their texture dependencies.

For each asset it reports: the runtime-resolved file path (CWD sidecar layer
`<CWD>/boxmodels|structures|textures` vs classpath
`blockforge/src/main/resources/...` - mirrors DesignBridge.loadAll L253-394
and StructureLoader.loadAll L100-164), size, sha256, membership of
boxmodels/_manifest.txt, expected version from the DesignBridge export
manifests, sha256 cross-check against audit_assets/zip83|zip108|zip247,
zip bundles and final_classification.json.

Writes: work/round7b/tree/provenance.json
"""
import hashlib
import json
import os
import re
import zipfile

ROOT = "/home/z/my-project"
BF = os.path.join(ROOT, "blockforge")
RES = os.path.join(BF, "src", "main", "resources")
OUT = os.path.join(ROOT, "work", "round7b", "tree", "provenance.json")

DESIGNBRIDGE = os.path.join(BF, "src", "main", "java", "bf", "gfx", "DesignBridge.java")
STRUCTURE_LOADER = os.path.join(BF, "src", "main", "java", "bf", "world", "gen", "StructureLoader.java")

ZIPS = {
    "zip83_png": os.path.join(ROOT, "upload", "83-assets_head_png_20261205-125951.zip"),
    "zip108_json": os.path.join(ROOT, "upload", "108-assets_head_json_20261205-130934.zip"),
    "zip247_json": os.path.join(ROOT, "upload", "247-assets_head_json_20261205-131158.zip"),
    "glm_bundle": os.path.join(ROOT, "upload", "glmDesignBridgeBundle(16)(1).zip"),
}
EXTRACTED = {
    "zip247_dir": os.path.join(ROOT, "audit_assets", "zip247"),
    "zip83_dir": os.path.join(ROOT, "audit_assets", "zip83"),
    "zip108_dir": os.path.join(ROOT, "audit_assets", "zip108"),
}
FINAL_CLASS = os.path.join(ROOT, "audit_assets", "final_classification.json")

# Texture names the flora/tree pipeline depends on (materials manifests,
# block defs, HEX_PALETTE anchor blocks, boxmodel colors).
TREE_TEXTURES = [
    "buttress_cedar_log.png", "buttress_cedar_log_side.png", "buttress_cedar_log_top.png",
    "cedar_canopy_plate_surface.png", "bramble_vine_surface.png", "abyssal_kelp_surface.png",
    "cloud_moss_surface.png", "lush_moss_turf.png", "mossy_vine_foliage.png",
    "overgrown_canopy_leaves.png", "pine_needle_leaves.png", "weathered_timber_bark.png",
    "charred_scrub_bark.png",
]
# Block ids of the WorldGen block-built trees (bf/game/Blocks.java).
BLOCK_TREE_IDS = {
    168: "buttress_cedar_log", 169: "cedar_canopy_plate", 170: "bramble_vine",
    214: "buttress_cedar_root", 215: "iron_pine_trunk", 216: "iron_pine_needle",
    217: "cable_kelp_stem", 218: "kelp_glow_tip", 219: "tuning_fork_vane",
    223: "gloom_fracture_bramble", 241: "flora_prop",
}


def sha256(path):
    h = hashlib.sha256()
    with open(path, "rb") as f:
        for chunk in iter(lambda: f.read(1 << 20), b""):
            h.update(chunk)
    return h.hexdigest()


def sha256_bytes(b):
    return hashlib.sha256(b).hexdigest()


def canon(o):
    """Canonicalize: drop export-only metadata keys, sort dict keys."""
    if isinstance(o, dict):
        return {k: canon(v) for k, v in sorted(o.items())
                if k not in ("units", "voxPerMetre", "note")}
    if isinstance(o, list):
        return [canon(v) for v in o]
    return o


def semantic_match(key, live_path):
    """True when the live JSON is semantically identical to the zip247 export
    (live files are minified re-serializations - whitespace differs so raw
    sha256 differs)."""
    try:
        with zipfile.ZipFile(ZIPS["zip247_json"]) as z:
            names = [n for n in z.namelist()
                     if n.split("/")[-1].startswith(key + "_v")
                     and n.endswith(".json") and "boxmodel" in n]
            if not names:
                return None
            a = json.load(open(live_path))
            b = json.loads(z.read(names[0]))
            return canon(a) == canon(b)
    except Exception:
        return None


def extract_flora_table():
    """FLORA_PROP_MODELS straight out of DesignBridge.java (source of truth)."""
    src = open(DESIGNBRIDGE, encoding="utf-8").read()
    m = re.search(r"FLORA_PROP_MODELS = new String\[\]\{(.*?)\};", src, re.S)
    entries = re.findall(r'"([a-z0-9_]+)"', m.group(1))
    # line number of the table start
    line_no = src[: m.start()].count("\n") + 1
    return entries, line_no


def extract_structure_keys():
    src = open(STRUCTURE_LOADER, encoding="utf-8").read()
    m = re.search(r"ALL_STRUCTURE_KEYS = new String\[\]\{(.*?)\};", src, re.S)
    return re.findall(r'"([a-z0-9_]+)"', m.group(1))


def export_manifests():
    """Parse the DESIGNBRIDGE STUDIO bulk-export MANIFEST.txt files that ship
    inside zip83/zip247 (expected head versions at export time)."""
    out = {}
    for tag, zpath in ZIPS.items():
        try:
            with zipfile.ZipFile(zpath) as z:
                name = [n for n in z.namelist() if n.endswith("MANIFEST.txt")]
                if not name:
                    continue
                text = z.read(name[0]).decode("utf-8", "replace")
                header = text.splitlines()[1] if len(text.splitlines()) > 1 else ""
                rows = {}
                skipped = []
                in_skip = False
                for line in text.splitlines():
                    s = line.strip()
                    if s.startswith("EXPORTED"):
                        in_skip = False
                        continue
                    if s.startswith("SKIPPED"):
                        in_skip = True
                        continue
                    mm = re.match(r"^([a-z0-9_]+) - ([a-z0-9_]+_v\d+\.[a-z]+(?:\.[a-z]+)?) \((v\d+)\)$", s)
                    if mm and not in_skip:
                        rows[mm.group(1)] = {"export_file": mm.group(2), "version": mm.group(3)}
                    elif in_skip and s:
                        skipped.append(s)
                out[tag] = {"zip": zpath, "header": header, "rows": rows, "skipped": skipped}
        except Exception as e:
            out[tag] = {"error": str(e)}
    return out


def zip_entry_index():
    """Map every zip entry (by basename and by sha256) to its zip + inner path."""
    idx = {}
    for tag, zpath in ZIPS.items():
        try:
            with zipfile.ZipFile(zpath) as z:
                for info in z.infolist():
                    if info.is_dir():
                        continue
                    b = os.path.basename(info.filename)
                    digest = sha256_bytes(z.read(info.filename))
                    idx.setdefault(b, []).append({"zip": tag, "path": info.filename, "sha256": digest})
                    idx.setdefault("sha:" + digest, []).append({"zip": tag, "path": info.filename})
        except Exception:
            pass
    return idx


def classify_layer(kind, key):
    """Mirror DesignBridge.loadAll / StructureLoader.loadAll resolution:
    CWD sidecar dir first (Path.of(kind)), classpath second."""
    cwd_path = os.path.join(BF, kind, key + ".json")
    cp_path = os.path.join(RES, kind, key + ".json")
    cwd_exists = os.path.isfile(cwd_path)
    cp_exists = os.path.isfile(cp_path)
    if cwd_exists:
        resolved, layer = cwd_path, "CWD-sidecar (wins per key)"
    elif cp_exists:
        resolved, layer = cp_path, "classpath (CWD sidecar absent)"
    else:
        resolved, layer = None, "MISSING IN BOTH LAYERS"
    return {
        "cwd_sidecar_path": cwd_path, "cwd_exists": cwd_exists,
        "classpath_path": cp_path, "classpath_exists": cp_exists,
        "resolved_path": resolved, "winning_layer": layer,
        "same_key_in_both_layers": cwd_exists and cp_exists,
    }


def audit_row(name, final_rows):
    r = final_rows.get(name)
    if r is None:
        for k in final_rows:
            if k.startswith(name):
                return final_rows[k]
    return r


def main():
    flora_keys, flora_line = extract_flora_table()
    struct_keys = extract_structure_keys()
    manifests = export_manifests()
    zidx = zip_entry_index()
    final_rows = {}
    try:
        fc = json.load(open(FINAL_CLASS))
        final_rows = {r["name"]: r for r in fc["rows"]}
    except Exception as e:
        print("final_classification.json unavailable:", e)

    manifest_txt_path = os.path.join(RES, "boxmodels", "_manifest.txt")
    manifest_keys = {}
    with open(manifest_txt_path) as f:
        for i, line in enumerate(f, 1):
            k = line.strip()
            if k and not k.startswith("#"):
                manifest_keys[k] = i

    assets = []

    # --- flora_prop boxmodels (DesignBridge table) -------------------------
    for i, key in enumerate(flora_keys):
        rec = classify_layer("boxmodels", key)
        rec.update({
            "asset_id": key,
            "kind": "flora_prop_boxmodel",
            "variant_index": i,
            "loader": "bf/gfx/DesignBridge.java loadAll() L253 (CWD dir L257-262, classpath _manifest.txt L382-394), parseV1 L595-690",
            "render_path": "Renderer.kitModelKey L2733-2749 -> modelForRender L503-517 -> appendModel L977-1015",
            "in_designbridge_table_line": flora_line,
            "in_classpath_manifest": manifest_keys.get(key),
        })
        if rec["resolved_path"]:
            rec["size_bytes"] = os.path.getsize(rec["resolved_path"])
            rec["sha256"] = sha256(rec["resolved_path"])
            hit = zidx.get("sha:" + rec["sha256"])
            rec["export_match"] = hit
            sem = semantic_match(key, rec["resolved_path"])
            rec["semantic_match_zip247"] = sem
            exp = manifests.get("zip247_json", {}).get("rows", {}).get(key)
            rec["expected_version"] = exp["version"] if exp else None
            rec["expected_export_file"] = exp["export_file"] if exp else None
            if hit:
                rec["provenance_class"] = "recent DesignBridge export (byte-identical sha256 to %s)" % hit[0]["zip"]
            elif sem:
                rec["provenance_class"] = ("recent DesignBridge export (zip247 %s; minified re-serialization - "
                                           "semantically identical, whitespace differs)" % (exp["export_file"] if exp else "?"))
            else:
                rec["provenance_class"] = "no export-bundle match"
            rec["audit_classification"] = audit_row(key, final_rows)
        else:
            rec["provenance_class"] = "MISSING ASSET (table entry without boxmodel JSON)"
            rec["audit_classification"] = audit_row(key, final_rows)
        assets.append(rec)

    # --- tree/flora structures ---------------------------------------------
    struct_flora = [k for k in struct_keys if any(
        t in k for t in ("tree", "flora", "calciform", "litho", "anomaly"))]
    for key in struct_flora:
        rec = classify_layer("structures", key)
        rec.update({
            "asset_id": key,
            "kind": "structure_json",
            "loader": "bf/world/gen/StructureLoader.java loadAll() L100-164 (CWD dir L107-121, classpath ALL_STRUCTURE_KEYS L130-143), stampFlora via RegionFlora.stampOne L590-679",
            "in_classpath_manifest": None,
        })
        if rec["resolved_path"]:
            rec["size_bytes"] = os.path.getsize(rec["resolved_path"])
            rec["sha256"] = sha256(rec["resolved_path"])
            hit = zidx.get("sha:" + rec["sha256"])
            rec["export_match"] = hit
            exp = manifests.get("zip247_json", {}).get("rows", {}).get(key)
            rec["expected_version"] = exp["version"] if exp else None
            rec["expected_export_file"] = exp["export_file"] if exp else None
            rec["provenance_class"] = ("recent DesignBridge export (byte-identical sha256 to %s)"
                                       % hit[0]["zip"] if hit else "no export-bundle sha match (structure may be newer than export)")
            rec["audit_classification"] = audit_row(key, final_rows)
        assets.append(rec)

    # --- block-built tree block ids (WorldGen strataFlora) -----------------
    blocks_json = json.load(open(os.path.join(RES, "blocks.json")))
    block_assets = []
    for bid, key in sorted(BLOCK_TREE_IDS.items()):
        entry = blocks_json.get(key) if isinstance(blocks_json, dict) else None
        block_assets.append({
            "asset_id": key, "block_id": bid, "kind": "voxel_block",
            "blocks_json_entry": entry,
            "stamper": "bf/world/WorldGen.java strataFlora L614-639 (cedar L719, pine L748, kelp L775, tuning ~L560)",
            "strata_manifest": None,
        })

    # --- textures ------------------------------------------------------------
    texture_assets = []
    tex_names = {t[:-4] for t in TREE_TEXTURES}
    for t in TREE_TEXTURES:
        p = os.path.join(RES, "textures", t)
        rec = {"asset_id": t, "kind": "texture_png",
               "classpath_path": p, "exists": os.path.isfile(p)}
        if rec["exists"]:
            rec["size_bytes"] = os.path.getsize(p)
            rec["sha256"] = sha256(p)
            hit = zidx.get("sha:" + rec["sha256"])
            rec["export_match"] = hit
            exp = manifests.get("zip83_png", {}).get("rows", {}).get(t[:-4])
            rec["expected_version"] = exp["version"] if exp else None
            rec["expected_export_file"] = exp["export_file"] if exp else None
            rec["provenance_class"] = ("recent DesignBridge export (sha256 matches %s)"
                                       % hit[0]["zip"] if hit else "no export-bundle sha match")
        texture_assets.append(rec)

    out = {
        "generated_by": "scripts/round7b/tree_provenance_dump.py",
        "production_cwd": BF,
        "launcher": "blockforge/play-linux-mac.sh (cd \"$(dirname \"$0\")\"; CP=build/classes:src/main/resources:lib/*)",
        "cwd_sidecar_layers_present": {
            "blockforge/boxmodels": os.path.isdir(os.path.join(BF, "boxmodels")),
            "blockforge/boxmodels/materials": os.path.isdir(os.path.join(BF, "boxmodels", "materials")),
            "blockforge/structures": os.path.isdir(os.path.join(BF, "structures")),
            "repo-root/boxmodels (alt CWD)": os.path.isdir(os.path.join(ROOT, "boxmodels")),
        },
        "resolution_rule": "DesignBridge.loadAll L253-394: CWD Path.of(\"boxmodels\") dir listing wins per key; classpath /boxmodels/<key>.json only for keys not already loaded (manifest loop L382-394 skips loaded keys L386). StructureLoader.loadAll L100-143 same order. FIX2 materials-merge L423-438: CWD boxmodels/materials wins per stem, classpath stems added if absent.",
        "flora_table_source": {"file": DESIGNBRIDGE, "line": flora_line, "count": len(flora_keys)},
        "export_manifests": {k: {"zip": v.get("zip"), "header": v.get("header"),
                                 "rows_for_flora": {kk: vv for kk, vv in v.get("rows", {}).items()
                                                    if any(t in kk for t in ("tree", "flora", "calciform", "litho", "anomaly", "cedar", "bramble", "kelp"))},
                                 "skipped_count": len(v.get("skipped", []))}
                             for k, v in manifests.items()},
        "flora_prop_boxmodels": assets,
        "tree_structures": [a for a in assets if a.get("kind") == "structure_json"],
        "block_built_trees": block_assets,
        "textures": texture_assets,
    }
    os.makedirs(os.path.dirname(OUT), exist_ok=True)
    with open(OUT, "w") as f:
        json.dump(out, f, indent=1)
    print("flora table entries:", len(flora_keys), "(DesignBridge.java L%d)" % flora_line)
    print("structure keys (tree/flora):", len(struct_flora))
    missing = [a["asset_id"] for a in assets if not a.get("resolved_path")]
    print("missing boxmodels:", missing)
    matched = sum(1 for a in assets if a.get("export_match"))
    print("sha256 matched to export zips: %d/%d" % (matched, len(assets)))
    print("wrote", OUT)


if __name__ == "__main__":
    main()
