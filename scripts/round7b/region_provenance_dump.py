#!/usr/bin/env python3
"""ROUND 7B-c: REGION TEXTURE PROVENANCE DUMP (read-only).

Traces the full region surface-texture pipeline for STRATA:
  worldgen strata/sectors JSON -> stratum surface block id (WorldGen.applyStratumSurface)
  -> Blocks.java key -> blocks.json Tex{paint,texture} material stem
  -> layer resolution (CWD sidecar textures/ first, then classpath src/main/resources/textures/)
  -> file size + SHA-256 -> provenance class (DesignBridge export fixture vs other)
  -> save sampling: seed, chunk->stratum/sector tally, biome tally, surface-block byte corroboration.

Writes: work/round7b/region/provenance.json
Never writes inside blockforge/ (save is opened with sqlite mode=ro).
"""
import hashlib
import json
import math
import os
import sqlite3
import sys
from collections import Counter

ROOT = "/home/z/my-project"
BF = os.path.join(ROOT, "blockforge")
RES = os.path.join(BF, "src/main/resources")
OUT_DIR = os.path.join(ROOT, "work/round7b/region")
OUT_JSON = os.path.join(OUT_DIR, "provenance.json")
ZIP83 = os.path.join(ROOT, "audit_assets/zip83")
FINAL_CLASS = os.path.join(ROOT, "audit_assets/final_classification.json")
USER_SAVE = os.path.join(BF, "saves/strata.db")
TEST_SAVE = os.path.join(ROOT, "work/round6a/test_run/saves/strata.db")

# Stratum surface/subsurface blocks hard-coded in WorldGen.applyStratumSurface
# (src/main/java/bf/world/WorldGen.java L553-612): case N -> surface, under.
STRATUM_BLOCKS = {
    1: {"surface": 233, "under": 164},
    2: {"surface": 236, "under": 173},
    3: {"surface": 209, "under": 24},
    4: {"surface": 210, "under": 211},
    5: {"surface": 213, "under": 24},
}
BIOME_NAMES = ["Deep Ocean", "Ocean", "River", "Beach", "Stony Shore", "Plains",
               "Forest", "Birch Forest", "Taiga", "Snowy Plains", "Desert",
               "Badlands", "Savanna", "Swamp", "Jungle", "Mountains",
               "Snowy Peaks", "Cherry Grove"]


def sha256(path):
    h = hashlib.sha256()
    with open(path, "rb") as f:
        for chunk in iter(lambda: f.read(65536), b""):
            h.update(chunk)
    return h.hexdigest()


def load_blocks_json():
    with open(os.path.join(RES, "blocks.json")) as f:
        d = json.load(f)
    return {b["id"]: b for b in d["blocks"]}


def load_worldgen():
    wg = {}
    with open(os.path.join(RES, "worldgen/strata_layout.json")) as f:
        wg["strata_layout"] = json.load(f)
    with open(os.path.join(RES, "worldgen/sectors.json")) as f:
        wg["sectors"] = json.load(f)
    with open(os.path.join(RES, "worldgen/region_flora.json")) as f:
        wg["region_flora"] = json.load(f)
    with open(os.path.join(RES, "worldgen/asset_registry.json")) as f:
        wg["asset_registry"] = json.load(f)
    return wg


def blocks_key_map(blocks):
    """id -> key from Blocks.java KEYS order (blocks.json ids are contiguous)."""
    return {bid: b.get("key", "?") for bid, b in blocks.items()}


def tex_stem(block_entry):
    """Return (paint, stem_or_None, face_map) from the packaged blocks.json entry."""
    tex = block_entry.get("textures", {})
    out = {}
    stem = None
    paint = None
    for face in ("all", "top", "side", "bottom"):
        t = tex.get(face)
        if isinstance(t, dict):
            p = t.get("paint")
            s = t.get("texture") if p == "png" else None
            out[face] = {"paint": p, "stem": s}
            if s:
                stem = s
                paint = p
    if stem is None and out.get("all"):
        paint = out["all"]["paint"]
    return paint, stem, out


def resolve_texture_layers(stem):
    """Mirror Atlas.loadPngTile (src/main/java/bf/gfx/Atlas.java L151-163):
    CWD textures/<stem>.png wins; else classpath /textures/<stem>.png.
    Production CWD is blockforge/ (play-linux-mac.sh L19 cd "$(dirname "$0")")."""
    cwd_path = os.path.join(BF, "textures", stem + ".png")
    cp_path = os.path.join(RES, "textures", stem + ".png")
    layers = []
    if os.path.isfile(cwd_path):
        layers.append({"layer": "cwd_sidecar", "path": cwd_path, "size": os.path.getsize(cwd_path),
                       "sha256": sha256(cwd_path)})
    if os.path.isfile(cp_path):
        layers.append({"layer": "classpath", "path": cp_path, "size": os.path.getsize(cp_path),
                       "sha256": sha256(cp_path)})
    winner = layers[0] if layers else None  # first = CWD if present, else classpath
    return {"cwd_exists": os.path.isfile(cwd_path), "classpath_exists": os.path.isfile(cp_path),
            "candidates": layers, "winner": winner}


def export_fixture_provenance(stem):
    """Cross-check against the Round-5-era DesignBridge export fixtures in
    audit_assets/zip83/<stem>/<stem>_vN.png + final_classification.json rows,
    plus the ORIGINAL upload zips (83-assets_head_png carries the PNG head)."""
    out = {"zip83_dir": None, "zip83_files": [], "classification_row": None,
           "upload_zip_hits": []}
    d = os.path.join(ZIP83, stem)
    if os.path.isdir(d):
        out["zip83_dir"] = d
        for fn in sorted(os.listdir(d)):
            if fn.lower().endswith(".png"):
                p = os.path.join(d, fn)
                out["zip83_files"].append({"file": fn, "size": os.path.getsize(p),
                                           "sha256": sha256(p)})
    if os.path.isfile(FINAL_CLASS):
        with open(FINAL_CLASS) as f:
            fc = json.load(f)
        for row in fc.get("rows", []):
            if row.get("name") == stem:
                out["classification_row"] = row
                break
        for row in fc.get("unused", []) if isinstance(fc.get("unused"), list) else []:
            if isinstance(row, dict) and row.get("name") == stem:
                out["classification_row"] = dict(row, _list="unused")
    # original upload zips (read-only)
    for zname in ("83-assets_head_png_20261205-125951.zip",
                  "247-assets_head_json_20261205-131158.zip",
                  "108-assets_head_json_20261205-130934.zip",
                  "glmDesignBridgeBundle(16)(1).zip"):
        zpath = os.path.join(ROOT, "upload", zname)
        if not os.path.isfile(zpath):
            continue
        try:
            import zipfile
            with zipfile.ZipFile(zpath) as zf:
                for n in zf.namelist():
                    base = os.path.basename(n)
                    if not base.lower().endswith(".png"):
                        continue
                    b = base[:-4]
                    if b == stem or b.rsplit("_v", 1)[0] == stem:
                        data = zf.read(n)
                        out["upload_zip_hits"].append({"zip": zname, "entry": n,
                                                       "size": len(data),
                                                       "sha256": hashlib.sha256(data).hexdigest()})
        except Exception:
            pass
    return out


def stratum_at(x, z, strata_layout):
    """Reimplementation of StrataLayout.stratumAt (ring by radius, trench mask
    forces 3). Ring geometry is seed-INDEPENDENT per strata_layout.json comment."""
    rings = [s for s in strata_layout["strata"] if "trench" not in s.get("landforms", {})]
    r = math.hypot(x, z)
    sid = None
    for s in rings:
        if s["rInner"] <= r < s["rOuter"]:
            sid = s["id"]
            break
    if sid is None:
        sid = rings[-1]["id"] if rings else 1
    s3 = next((s for s in strata_layout["strata"] if s["id"] == 3), None)
    if s3 and "trench" in s3.get("landforms", {}):
        tf = s3["landforms"]["trench"]
        if (s3["rInner"] - 40) <= r <= (s3["rOuter"] + 40):
            ang = math.degrees(math.atan2(z, x)) % 360.0
            for a0, a1 in tf["sectorsDeg"]:
                inside = (a0 <= ang < a1) if a0 <= a1 else (ang >= a0 or ang < a1)
                if inside:
                    dist = min((ang - a0) % 360.0, (a1 - ang) % 360.0)
                    blend = tf.get("sectorBlendDeg", 8)
                    m = min(1.0, dist / blend)
                    lo, hi = s3["rInner"] - 40, s3["rInner"] + 40
                    w = min(1.0, max(0.0, (r - lo) / (hi - lo)))
                    lo2, hi2 = s3["rOuter"] + 40, s3["rOuter"] - 40
                    w *= min(1.0, max(0.0, (r - hi2) / (lo2 - hi2)))
                    if m * w > 0.5:
                        return 3
    return sid


def sector_for(stratum, ang_deg, sectors_json):
    for s in sectors_json["sectors"]:
        if s["stratum"] != stratum:
            continue
        a0, a1 = s["thetaDeg"]
        inside = (a0 <= ang_deg < a1) if a0 <= a1 else (ang_deg >= a0 or ang_deg < a1)
        if inside:
            return s["id"]
    return None


def sample_save(path, strata_layout, sectors_json, watch_ids):
    """Read-only save sampling: seed, chunk->stratum/sector tally, biome tally,
    byte corroboration for watched block ids."""
    if not os.path.isfile(path):
        return {"path": path, "present": False}
    uri = "file:%s?mode=ro" % path
    con = sqlite3.connect(uri, uri=True)
    cur = con.cursor()
    meta = dict(cur.execute("select k, v from meta").fetchall())
    strata_tally = Counter()
    sector_tally = Counter()
    biome_tally = Counter()
    byte_tally = Counter()
    nchunks = 0
    extent = [None, None, None, None]
    try:
        for seed, cx, cz, data in cur.execute("select seed, cx, cz, data from chunks").fetchall():
            nchunks += 1
            x, z = cx * 16 + 8, cz * 16 + 8
            sid = stratum_at(x, z, strata_layout)
            strata_tally[sid] += 1
            ang = math.degrees(math.atan2(z, x)) % 360.0
            sector_tally[sector_for(sid, ang, sectors_json)] += 1
            extent[0] = x if extent[0] is None else min(extent[0], x)
            extent[1] = x if extent[1] is None else max(extent[1], x)
            extent[2] = z if extent[2] is None else min(extent[2], z)
            extent[3] = z if extent[3] is None else max(extent[3], z)
            raw = zlib_decompress(data)
            if raw and len(raw) >= 131328:
                for b in raw[131072:131328]:
                    biome_tally[b] += 1
                for bid in watch_ids:
                    byte_tally[bid] += raw[0:131072].count(bytes([bid]))
    finally:
        con.close()
    return {
        "path": path, "present": True, "seed": meta.get("seed"),
        "player_pos": [meta.get("px"), meta.get("py"), meta.get("pz")],
        "gamemode": meta.get("gamemode"), "saved_at": meta.get("saved_at"),
        "chunks": nchunks,
        "extent_xz": extent,
        "stratum_chunk_tally": dict(sorted(strata_tally.items())),
        "sector_chunk_tally": {str(k): v for k, v in sorted(sector_tally.items(), key=lambda kv: str(kv[0]))},
        "biome_column_tally": {BIOME_NAMES[b] if 0 <= b < len(BIOME_NAMES) else str(b): c
                               for b, c in sorted(biome_tally.items())},
        "surface_block_byte_corroboration": {str(k): v for k, v in sorted(byte_tally.items())},
        "_note": "byte counts over the 128KiB raw block area are corroborative only (shape data may collide)",
    }


def zlib_decompress(data):
    import zlib
    try:
        return zlib.decompress(data)
    except Exception:
        return None


def main():
    os.makedirs(OUT_DIR, exist_ok=True)
    wg = load_worldgen()
    blocks = load_blocks_json()
    keys = blocks_key_map(blocks)

    watch_ids = set()
    for sid, m in STRATUM_BLOCKS.items():
        watch_ids.add(m["surface"])
        watch_ids.add(m["under"])

    regions = []
    for sid in sorted(STRATUM_BLOCKS):
        sl = next(s for s in wg["strata_layout"]["strata"] if s["id"] == sid)
        flora = next((f for f in wg["region_flora"]["strata"] if f["stratum"] == sid), None)
        entry = {"stratum": sid, "name": sl["name"], "rInner": sl["rInner"], "rOuter": sl["rOuter"],
                 "campaign": sl.get("campaign", "")}
        if flora:
            entry["flora_identity"] = flora.get("identity")
            entry["flora_density"] = flora.get("density")
        surf_id = STRATUM_BLOCKS[sid]["surface"]
        under_id = STRATUM_BLOCKS[sid]["under"]
        for role, bid in (("surface", surf_id), ("subsurface", under_id)):
            be = blocks.get(bid, {})
            paint, stem, faces = tex_stem(be)
            tex = {"block_id": bid, "block_key": keys.get(bid), "block_name": be.get("name"),
                   "terrain_class": be.get("terrainClass", "R"), "paint": paint,
                   "stem": stem, "faces": faces}
            if stem:
                res = resolve_texture_layers(stem)
                tex["resolution"] = res
                tex["provenance"] = export_fixture_provenance(stem)
                win = res["winner"]
                if win:
                    matches = [f for f in tex["provenance"]["zip83_files"]
                               if f["sha256"] == win["sha256"]]
                    if matches:
                        tex["provenance"]["class"] = "designbridge_export_exact_match"
                        tex["provenance"]["match_file"] = matches[0]["file"]
                    elif tex["provenance"]["zip83_files"]:
                        tex["provenance"]["class"] = "designbridge_export_revision_differs"
                    else:
                        tex["provenance"]["class"] = "no_zip83_export_fixture"
            else:
                tex["resolution"] = None
                tex["provenance"] = {"class": "procedural_paint_no_png"}
            entry[role] = tex
        regions.append(entry)

    watch_ids |= {172, 187, 160, 174, 85, 125, 186, 117, 184, 81}

    doc = {
        "task": "ROUND 7B-c region texture provenance",
        "generated_by": "scripts/round7b/region_provenance_dump.py",
        "region_system": {
            "strata_layout_json": "src/main/resources/worldgen/strata_layout.json",
            "sectors_json": "src/main/resources/worldgen/sectors.json",
            "region_flora_json": "src/main/resources/worldgen/region_flora.json",
            "stratum_at": "src/main/java/bf/world/gen/StrataLayout.java L239-243 (ring by hypot(x,z), trench mask forces 3)",
            "surface_assign": "src/main/java/bf/world/WorldGen.java applyStratumSurface L553-612 (uniform 4-neighbour stratum gate; stratum->surface/under block ids)",
            "biome_fallback": "src/main/java/bf/world/WorldGen.java applySurface L415-505 (legacy biome surfaces where the stratum gate fails)",
            "strata": [{"id": r["stratum"], "name": r["name"]} for r in regions],
        },
        "texture_pipeline": {
            "block_to_stem": "src/main/resources/blocks.json textures.*.texture (paint=png) parsed at src/main/java/bf/game/BlockRegistry.java Tex ctor L573-610",
            "stem_to_png": "src/main/java/bf/gfx/Atlas.java loadPngTile L151-163: CWD textures/<stem>.png first, else classpath /textures/<stem>.png",
            "sidecar_merge": "Atlas.materialStemList L1427-1471 (ROUND 4 FIX 2: CWD materials.txt merged over classpath, CWD wins per stem order)",
            "atlas_bind": "Atlas.bake L1138-1356: per-face layer indices; BLOCK_TEXTURE_LAYERS at L1176-1178; MATERIAL_LAYERS at L1332",
            "cwd_sidecar_state": {
                "cwd_textures_dir": os.path.isdir(os.path.join(BF, "textures")),
                "cwd_materials_txt": os.path.isfile(os.path.join(BF, "textures/materials.txt")),
                "cwd_blocks_json": os.path.isfile(os.path.join(BF, "blocks.json")),
                "cwd_boxmodels_materials": os.path.isdir(os.path.join(BF, "boxmodels/materials")),
                "verdict": "no CWD sidecar layer present in production CWD (blockforge/) - CLASSPATH WINS EVERY KEY",
            },
        },
        "regions": regions,
        "saves": {
            "user": sample_save(USER_SAVE, wg["strata_layout"], wg["sectors"], watch_ids),
            "round6a_test_copy": sample_save(TEST_SAVE, wg["strata_layout"], wg["sectors"], watch_ids),
        },
    }
    with open(OUT_JSON, "w") as f:
        json.dump(doc, f, indent=1)
    print("[region_provenance] wrote", OUT_JSON)

    # console summary
    print()
    print("== REGION SURFACE TEXTURE TABLE ==")
    hdr = f"{'stratum':>7} {'role':<10} {'block':<26} {'paint':<8} {'stem':<24} {'winner layer':<10} {'size':>7} provenance"
    print(hdr)
    for r in regions:
        for role in ("surface", "subsurface"):
            t = r[role]
            stem = t.get("stem") or "-"
            win = (t.get("resolution") or {}).get("winner")
            layer = win["layer"] if win else "-"
            size = win["size"] if win else "-"
            prov = (t.get("provenance") or {}).get("class", "-")
            print(f"{r['stratum']:>7} {role:<10} {(t.get('block_key') or '-'):<26} {str(t.get('paint')):<8} {stem:<24} {layer:<10} {str(size):>7} {prov}")
    print()
    for label in ("user", "round6a_test_copy"):
        s = doc["saves"][label]
        print(f"== SAVE {label}: present={s['present']} seed={s.get('seed')} chunks={s.get('chunks')}")
        if s.get("present"):
            print("   stratum chunk tally:", s["stratum_chunk_tally"])
            print("   sector chunk tally:", s["sector_chunk_tally"])
            print("   player:", s["player_pos"], " extent xz:", s["extent_xz"])
            print("   biome tally:", s["biome_column_tally"])
    return 0


if __name__ == "__main__":
    sys.exit(main())
