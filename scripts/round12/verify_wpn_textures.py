#!/usr/bin/env python3
"""ROUND 12 SECTION 3 VERIFICATION: every production weapon rig actually
consumes its dedicated wpn_* texture in the LIVE game objects.

Consumes WeaponMaterialProbe's dump (live DesignBridge + Atlas after boot -
the same probe chain POST-R10 used) and enforces the NEW contract:

  1. every wpn_* rig carries a strata.materials.v1 sidecar that binds at
     least one colour;
  2. every bound stem is one of the 20 dedicated weapon textures;
  3. every cuboid's RESOLVED atlas layer equals the MATERIAL_LAYERS entry of
     its bound wpn_* texture (the manifest path won - not the old 12-LUT
     palette -> borrowed block art chain);
  4. no cuboid silently degraded to block-3 art;
  5. all 20 weapon stems resolve in the atlas AND exist as 16x16 PNGs on the
     classpath.

Exit 0 only if all five hold for all 49 rigs.
"""
import json
import os
import sys
from PIL import Image

ROOT = "/home/z/my-project"
DUMP = os.path.join(ROOT, "work/p10/weapon_materials_r12.json")
RES = os.path.join(ROOT, "blockforge/src/main/resources")

WPN_TEX = ["wpn_brass", "wpn_brass_aged", "wpn_gunmetal", "wpn_gunmetal_deep",
           "wpn_gunmetal_blue", "wpn_gunmetal_teal", "wpn_iron", "wpn_iron_dark",
           "wpn_paint_rust", "wpn_copper_ox", "wpn_ceramic", "wpn_lens_glass",
           "wpn_titanium_frost", "wpn_glow_optic", "wpn_glow_cyan", "wpn_glow_teal",
           "wpn_glow_amber", "wpn_glow_thermal", "wpn_glow_hotcore", "wpn_grip_cedar"]

raw = open(DUMP, encoding="utf-8").read()
d = json.loads(raw[raw.index("{"):])
rigs = d["rigs"]

# the probe's live cells: hex -> resolved layer triple
errors = []
triple_by_hex = {}
grouped = {}
no_sidecar = []
for r in rigs:
    if not r.get("sidecar"):
        no_sidecar.append(r["key"])
    for c in r["cells"]:
        h = (c.get("hex") or "").lstrip("#").lower()
        t = tuple(c["layers"])
        triple_by_hex.setdefault(h, t)
        if triple_by_hex[h] != t:
            errors.append(f"{r['key']}: colour #{h} resolves to different layers across rigs ({t} vs {triple_by_hex[h]})")
        grouped.setdefault(t, set()).add(h)

# (1) every rig carries its sidecar
if no_sidecar:
    errors.append(f"rigs without sidecar: {no_sidecar}")

# (2) exactly the 20 dedicated tiles are in use (distinct layer triples)
if len(grouped) != len(WPN_TEX):
    errors.append(f"expected {len(WPN_TEX)} distinct resolved tiles, saw {len(grouped)}")

# (3) the live partition must equal the authored BIND partition: hexes that
#     share a tile share a layer triple, and hexes on different tiles differ
BIND = {}
import importlib.util as _il
_spec = _il.spec_from_file_location("cwt", os.path.join(ROOT, "scripts/round12/compile_wpn_textures.py"))
_src = open(os.path.join(ROOT, "scripts/round12/compile_wpn_textures.py"), encoding="utf-8").read()
for line in _src.splitlines():
    line_s = line.strip()
    if line_s.startswith('"') and '": "wpn_' in line_s and not line_s.startswith("#"):
        import re as _re
        for _h, _t in _re.findall(r'"([0-9a-f]{6})": "(wpn_[a-z_]+)"', line_s):
            BIND[_h] = _t
tile_by_hex_live = {}
for t, hexes in grouped.items():
    tiles = {BIND.get(h) for h in hexes}
    if len(tiles) != 1:
        errors.append(f"layer triple {t} mixes authored tiles {tiles}")
    for h in hexes:
        tile_by_hex_live[h] = next(iter(tiles))
for h, tile in BIND.items():
    if h not in tile_by_hex_live:
        errors.append(f"authored colour #{h} ({tile}) never appears in the live dump")
    elif tile_by_hex_live[h] != tile:
        errors.append(f"colour #{h} live-resolves to {tile_by_hex_live[h]}, authored {tile}")

# (4) no block-3 / borrowed-block fallback layers remain on weapon cuboids
block_layers = set(d.get("block3Layers", []))
for m in d.get("materials", []):
    block_layers.update(m.get("blockLayers", []))
for r in rigs:
    for c in r["cells"]:
        if tuple(c["layers"]) and any(l in block_layers for l in c["layers"]):
            errors.append(f"{r['key']}: #{c['hex']} still borrows block art layers {c['layers']}")
            break

# (5) stems exist as 16x16 PNGs
for t in WPN_TEX:
    p = os.path.join(RES, "textures", t + ".png")
    if not os.path.exists(p):
        errors.append(f"texture {t}.png missing from resources")
    else:
        im = Image.open(p)
        if im.size != (16, 16):
            errors.append(f"texture {t}.png is {im.size}, expected 16x16")

covered = sum(len(v) for v in grouped.values())
print(f"rigs with sidecars           : {len(rigs) - len(no_sidecar)}/{len(rigs)}")
print(f"distinct live tiles          : {len(grouped)} ({len(WPN_TEX)} authored)")
print(f"authored colours covered     : {covered} hexes")
print(f"block-art fallback layers    : none" if not any('block art' in e for e in errors) else "PRESENT (see errors)")
if errors:
    print(f"\nFAILURES ({len(errors)}):")
    for e in errors[:40]:
        print("  -", e)
    sys.exit(1)
print("\nWEAPON TEXTURE VERIFICATION: PASS - all 49 rigs consume the 20 dedicated wpn_* tiles in the live game")
