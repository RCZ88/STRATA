#!/usr/bin/env python3
"""ROUND 12 SECTION 3: compile the dedicated weapon textures through the REAL
DesignBridge texture compiler (parse_texture -> paint -> recipe_json ->
material_map), exactly the export_any('texture', ...) chain the Studio uses.

Outputs per texture (kept under scripts/round12/out/wpn_textures/):
  <stem>.png           16x16 albedo (THE shipped game tile)
  <stem>_material.png  PBR material map (preserved with the source)
  <stem>.recipe.json   the compiler's own recipe record (preserved)
Sources: scripts/round12/assets/textures/<stem>.tex

Then the 49 rig sidecars (strata.materials.v1) are written from the
colour->role map, the atlas stem list is appended, and the shipped PNGs are
installed into blockforge/src/main/resources/textures/.
"""
import json
import os
import shutil
import sys

ROOT = "/home/z/my-project"
SRC = os.path.join(ROOT, "scripts/round12/assets/textures")
OUT = os.path.join(ROOT, "scripts/round12/out/wpn_textures")
RES = os.path.join(ROOT, "blockforge/src/main/resources")

sys.path.insert(0, os.path.join(ROOT, "designbridge"))
import designbridge as db  # noqa: E402

# colour -> dedicated texture role (39 distinct authored colours -> 20 tiles)
BIND = {
    # brass metals
    "c79a4b": "wpn_brass", "b89b5e": "wpn_brass_aged",
    # dark gunmetal family
    "3a3f45": "wpn_gunmetal", "3b4045": "wpn_gunmetal",
    "32353b": "wpn_gunmetal",
    "171b20": "wpn_gunmetal_deep", "14101c": "wpn_gunmetal_deep",
    "1b191d": "wpn_gunmetal_deep", "22252a": "wpn_gunmetal_deep",
    "20262b": "wpn_gunmetal_blue", "262124": "wpn_gunmetal_blue",
    "292f34": "wpn_gunmetal_blue", "2a3a40": "wpn_gunmetal_blue",
    "2b383e": "wpn_gunmetal_teal",
    # worn irons
    "777c7a": "wpn_iron", "6a6d6b": "wpn_iron",
    "555044": "wpn_iron_dark", "555b5d": "wpn_iron_dark", "5f6462": "wpn_iron_dark",
    # painted + copper
    "b54a26": "wpn_paint_rust", "4e7d70": "wpn_copper_ox",
    # ceramics + optics
    "e6e4dc": "wpn_ceramic", "eae6df": "wpn_ceramic",
    "a8e6f0": "wpn_lens_glass",
    # titanium tier accent
    "c9d1d9": "wpn_titanium_frost", "9aa3ad": "wpn_titanium_frost",
    # emissive channels
    "dfffff": "wpn_glow_optic", "f4f8ff": "wpn_glow_optic",
    "1ce8ff": "wpn_glow_cyan", "4cf2ff": "wpn_glow_cyan",
    "1ed4b8": "wpn_glow_teal",
    "ffb830": "wpn_glow_amber", "ffae42": "wpn_glow_amber",
    "ff4500": "wpn_glow_thermal", "ff5a1f": "wpn_glow_thermal", "ff6a1a": "wpn_glow_thermal",
    "fff0a6": "wpn_glow_hotcore",
    # grips
    "6e4e37": "wpn_grip_cedar", "89533a": "wpn_grip_cedar",
}

os.makedirs(OUT, exist_ok=True)
stems = []
failures = 0
for fn in sorted(os.listdir(SRC)):
    if not fn.endswith(".tex"):
        continue
    stem = fn[:-4]
    text = open(os.path.join(SRC, fn), encoding="utf-8").read()
    doc = db.parse_texture(text)
    errs = doc.errors
    if errs:
        print(f"FAIL {stem}: {errs}")
        failures += 1
        continue
    alb = db.paint(doc)
    if alb.w != 16 or alb.h != 16:
        print(f"FAIL {stem}: expected 16x16 albedo, got {alb.w}x{alb.h}")
        failures += 1
        continue
    alb.save_png(os.path.join(OUT, stem + ".png"))
    db.material_map(doc, alb).save_png(os.path.join(OUT, stem + "_material.png"))
    with open(os.path.join(OUT, stem + ".recipe.json"), "w", encoding="utf-8") as f:
        json.dump(db.recipe_json(doc), f, indent=2)
    # install the shipped tile
    shutil.copyfile(os.path.join(OUT, stem + ".png"),
                    os.path.join(RES, "textures", stem + ".png"))
    stems.append(stem)
    print(f"compiled {stem}: {len(doc.layers)} layers, metallic={doc.metallic}, rough={doc.roughness}")

if failures:
    sys.exit(f"{failures} texture(s) failed - refusing to write bindings")

# ---- atlas stem list: APPEND (existing layer indices stay stable) --------
mt = os.path.join(RES, "textures/materials.txt")
current = [w for w in open(mt, encoding="utf-8").read().split() if w.strip()]
added = [s for s in stems if s not in current]
with open(mt, "w", encoding="utf-8") as f:
    f.write("\n".join(current + added) + "\n")
print(f"materials.txt: {len(current)} stems + {len(added)} new weapon stems")

# ---- the 49 strata.materials.v1 sidecars ---------------------------------
bm = os.path.join(RES, "boxmodels/materials")
rigs = [f[:-5] for f in sorted(os.listdir(os.path.join(RES, "boxmodels")))
        if f.startswith("wpn_") and f.endswith(".json")]
written = 0
missing = {}
for rig in rigs:
    d = json.load(open(os.path.join(RES, "boxmodels", rig + ".json")))
    slots = []
    seen = set()
    for b in d["bones"]:
        for c in b["cubes"]:
            h = (c.get("color") or "").replace("#", "").lower()
            if h in seen or h not in BIND:
                if h not in BIND:
                    missing.setdefault(h, 0)
                    missing[h] += 1
                continue
            seen.add(h)
            slots.append({"color": "#" + h.upper(), "texture": BIND[h],
                          "textureAsset": BIND[h], "target": "weapon"})
    doc = {"format": "strata.materials.v1", "asset": rig,
           "note": ("ROUND 12 dedicated weapon textures: bind by vertex colour; "
                    "every face of this colour uses its weapon-material tile "
                    "(16 px = 1 m, one tile per cuboid face through the shared "
                    "R8 planar projection). Compiled from "
                    "scripts/round12/assets/textures/*.tex."),
           "tileVoxels": 16, "slots": slots}
    with open(os.path.join(bm, rig + ".json"), "w", encoding="utf-8") as f:
        json.dump(doc, f, indent=1)
        f.write("\n")
    written += 1
print(f"sidecars written: {written} (unbound colours: {missing or 'none'})")
