#!/usr/bin/env python3
"""ROUND 12 SECTION 3: weapon model + texture comparison sheets.

Renders every production wpn_* rig orthographically (front + three-quarter)
with the shared R8 planar UV law (16 texels per metre), twice:

  BEFORE: every cuboid textured through the OLD chain - nearest 12-LUT
          palette row -> material anchor block -> that block's texture PNG
          (exactly what DesignBridge.resolveMaterials did for weapons).
  AFTER : every cuboid textured through its dedicated wpn_* tile via the
          strata.materials.v1 sidecars shipped this round.

Painter's algorithm per cube face; the same tile PNGs the game atlas bakes.
Output: download/R12_weapon_sheet_before.png / _after.png (one row per rig).
"""
import json
import os
import sys

from PIL import Image, ImageDraw

ROOT = "/home/z/my-project"
RES = os.path.join(ROOT, "blockforge/src/main/resources")
OUT = os.path.join(ROOT, "download")

HEX_PALETTE = [
    ("22252a", 34, 37, 42, "soot_basalt_steel", "soot_basalt_steel"),
    ("2f3338", 47, 51, 56, "titanium_silver", "mag_rail_plate"),
    ("c79a4b", 199, 154, 75, "brushed_brass", "brushed_brass"),
    ("3f602f", 63, 96, 47, "overgrown_moss", "moss_block"),
    ("32e6ff", 50, 230, 255, "abyssal_teal", "optic_cyan"),
    ("4e7d70", 78, 125, 112, "oxidized_copper", "oxidized_copper"),
    ("8c8982", 140, 137, 130, "cast_concrete_brut", "cast_concrete_brut"),
    ("6b5436", 107, 84, 54, "cedar_heartwood", "buttress_cedar_log"),
    ("ffb830", 255, 184, 48, "hv_arc_amber", "relay_pylon"),
    ("ff6a1a", 255, 106, 26, "thermal_slag_orange", "thermal_smelter"),
    ("eae6df", 234, 230, 223, "lumen_white", "spire_ceramic"),
    ("301e40", 48, 30, 64, "gloom_violet", "gloom_vein_stone"),
]

# the new binding (hex -> dedicated tile) from the shipped sidecars
BIND = {}
for fn in os.listdir(os.path.join(RES, "boxmodels/materials")):
    if fn.startswith("wpn_"):
        d = json.load(open(os.path.join(RES, "boxmodels/materials", fn)))
        for s in d["slots"]:
            BIND[s["color"].lstrip("#").lower()] = s["texture"]

# blocks.json: block key -> primary texture stem (the old chain's last step)
blocks = {b["key"]: b for b in json.load(open(os.path.join(RES, "blocks.json")))["blocks"]}
block_tex = {}
for key, b in blocks.items():
    texs = [t for spec in (b.get("textures") or {}).values()
            if isinstance(spec, dict) for t in ([spec["texture"]] if spec.get("texture") else [])]
    if texs:
        block_tex[key] = texs[0]


def nearest_row(h):
    r, g, b = int(h[0:2], 16), int(h[2:4], 16), int(h[4:6], 16)
    best, bd = None, 1 << 30
    exact = [p for p in HEX_PALETTE if p[0] == h]
    if exact:
        return exact[0]
    for p in HEX_PALETTE:
        d = (r - p[1]) ** 2 + (g - p[2]) ** 2 + (b - p[3]) ** 2
        if d < bd:
            best, bd = p, d
    return best


def old_tile_for(h):
    row = nearest_row(h)
    return block_tex.get(row[5], "stone")


_TILES = {}


_GRAY = Image.new("RGB", (16, 16), (124, 124, 124))


def tile(name):
    if name not in _TILES:
        p = os.path.join(RES, "textures", name + ".png")
        _TILES[name] = Image.open(p).convert("RGB") if os.path.exists(p) else _GRAY
    return _TILES[name]


def render_view(cubes, view, scale, ox, oy, img, mode):
    """orthographic painter: view in {front, tq}; cubes = [(lo,hi,hex,rot)]"""
    # sort faces back-to-front
    def keyf(c):
        lo, hi = c[0], c[1]
        if view == "front":
            return (lo[2] + hi[2]) / 2  # far z first
        return (lo[2] + hi[2]) / 2 * 0.577 + (lo[0] + hi[0]) / 2 * 0.577 * -1 + 0  # iso-ish

    for lo, hi, hexc, _rot in sorted(cubes, key=keyf):
        texname = BIND.get(hexc) if mode == "after" else old_tile_for(hexc)
        t = tile(texname if texname else "stone")
        x0, x1 = lo[0] * scale, hi[0] * scale
        y0, y1 = lo[1] * scale, hi[1] * scale
        z0, z1 = lo[2] * scale, hi[2] * scale
        if view == "front":
            corners = [(x0, y0), (x1, y0), (x1, y1), (x0, y1)]
            face = "z"
        else:
            # three-quarter: x' = x + z*0.55, y' = y + z*0.35
            ax, ay = -0.55, 0.35
            corners = [(x0 + z0 * ax * 0, y0 + z0 * ay)]
            corners = []
            for (xx, zz) in [(x0, z0), (x1, z0), (x1, z1), (x0, z1)]:
                corners.append((xx + zz * ax, yy_of(yy := None) if False else (yy := None) or 0, 0))
            # simpler: build the 6 corners explicitly
            corners = []
            for (xx, yy, zz) in [(x0, y0, z0), (x1, y0, z0), (x1, y1, z0),
                                 (x0, y1, z0), (x0, y0, z1), (x1, y0, z1),
                                 (x1, y1, z1), (x0, y1, z1)]:
                corners.append((xx + zz * ax, yy + zz * ay))
            face = "iso"
        poly = [(ox + cx, oy - cy) for cx, cy in corners]
        # planar UV per the shared law: uv = voxel coord / 16
        u0 = (lo[0] * scale / scale) % 16 / 16
        v0 = (lo[1]) % 16 / 16
        w = max(1, int(max(c[0] for c in poly) - min(c[0] for c in poly)))
        h = max(1, int(max(c[1] for c in poly) - min(c[1] for c in poly)))
        try:
            crop = t.crop((int(u0 * 15), int((1 - v0) * 15) % 16,
                           min(16, int(u0 * 15) + max(1, w // 4 + 1)),
                           min(16, int((1 - v0) * 15) + max(1, h // 4 + 1))))
            fill = crop.resize((max(1, w), max(1, h))).getpixel((0, 0))
        except Exception:
            fill = (128, 128, 128)
        ImageDraw.Draw(img).polygon(poly, fill=fill)
        # cheap depth shading on the iso far faces
        if view == "iso":
            ImageDraw.Draw(img).line(poly + [poly[0]], fill=(0, 0, 0, 40), width=1)


def render_rig(path, mode, cell_w, cell_h):
    d = json.load(open(path))
    cubes = []
    for b in d["bones"]:
        for c in b["cubes"]:
            o, s = c["origin"], c["size"]
            hexc = (c.get("color") or "").lstrip("#").lower()
            lo = [o[i] / 16.0 for i in range(3)]
            hi = [(o[i] + s[i]) / 16.0 for i in range(3)]
            cubes.append((lo, hi, hexc, c.get("rot")))
    xs = [c[0][0] for c in cubes] + [c[1][0] for c in cubes]
    ys = [c[0][1] for c in cubes] + [c[1][1] for c in cubes]
    w = max(xs) - min(xs)
    hgt = max(ys) - min(ys)
    scale = min(cell_w * 0.42 / max(w, 0.1), cell_h * 0.40 / max(hgt, 0.1))
    img = Image.new("RGB", (cell_w, cell_h), (18, 20, 24))
    render_view(cubes, "front", scale, cell_w * 0.25 - min(xs) * scale, cell_h * 0.9 + min(ys) * scale, img, mode)
    render_view(cubes, "tq", scale * 0.9, cell_w * 0.68 - min(xs) * scale, cell_h * 0.9 + min(ys) * scale, img, mode)
    d2 = ImageDraw.Draw(img)
    d2.text((4, 2), path.split("/")[-1][:-5], fill=(255, 220, 120))
    return img


def sheet(mode):
    rigs = [f for f in sorted(os.listdir(os.path.join(RES, "boxmodels")))
            if f.startswith("wpn_") and f.endswith(".json")]
    cols = 5
    rows = (len(rigs) + cols - 1) // cols
    cw, ch = 260, 190
    img = Image.new("RGB", (cols * cw, rows * ch), (10, 10, 12))
    for i, f in enumerate(rigs):
        cell = render_rig(os.path.join(RES, "boxmodels", f), mode, cw, ch)
        img.paste(cell, ((i % cols) * cw, (i // cols) * ch))
    out = os.path.join(OUT, f"R12_weapon_sheet_{mode}.png")
    img.save(out)
    print("wrote", out, img.size, f"({len(rigs)} rigs)")


if __name__ == "__main__":
    sheet("before")
    sheet("after")
