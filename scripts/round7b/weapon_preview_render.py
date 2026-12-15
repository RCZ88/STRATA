#!/usr/bin/env python3
"""ROUND 7B task 7B-b - diagnostic preview render of the held weapon rig.

SOFTWARE RASTERIZATION (no GPU) of the exact runtime vertex stream captured by
scripts/round7b/WeaponRuntimeProbe.java (HandRenderer.renderHand vertex buffer).
Projects vertices with the engine's hand projection (68 deg FOV, near 0.06,
Renderer.java:2020) and samples the REAL atlas layer tiles from
work/round7b/weapon/atlas_dump.png with the captured (u,v,layer) coords - i.e.
it visualizes exactly the whole-tile-per-face UV mapping the engine emits.

DIAGNOSTIC ONLY - this is not a GPU/llvmpipe frame.

Output: work/round7b/weapon/held_weapon_preview.png (+ a side-by-side block
reference strip: how a 1x1 m block face samples the same tile).
"""
import json
import math
from pathlib import Path

from PIL import Image, ImageDraw

OUT = Path("/home/z/my-project/work/round7b/weapon")
W, H = 1280, 800
SS = 2  # supersample

FOV_DEG = 68.0
NEAR, FAR = 0.06, 8.0
EYE = (0.0, 70.0, 0.0)
RIGHT, UP, FWD = (1.0, 0.0, 0.0), (0.0, 1.0, 0.0), (0.0, 0.0, -1.0)  # true forward basis


def project(p):
    ex, ey, ez = p[0] - EYE[0], p[1] - EYE[1], p[2] - EYE[2]
    xc = ex * RIGHT[0] + ey * RIGHT[1] + ez * RIGHT[2]
    yc = ex * UP[0] + ey * UP[1] + ez * UP[2]
    zc = ex * (-FWD[2]) + ez  # view-space z (camera looks down -z)
    t = math.tan(math.radians(FOV_DEG) / 2)
    ya = 1.0 / t
    xa = ya / (W / H)
    ndc_x = xa * xc / -zc
    ndc_y = ya * yc / -zc
    ndc_z = ((FAR + NEAR) * zc + 2 * FAR * NEAR) / (NEAR - FAR) if False else 0.0  # depth unused (painter's)
    return ((ndc_x * 0.5 + 0.5) * W * SS, (1.0 - (ndc_y * 0.5 + 0.5)) * H * SS, zc)


def layer_tile(sheet, layer):
    col = (layer % 32) * 16
    row = (layer // 32) * 16
    return sheet.crop((col, row, col + 16, row + 16))


def sample_tile(tile, u, v):
    # GL convention: v=0 is bottom. Sheet stores rows top->bottom.
    tx = min(15, max(0, int(u * 16)))
    ty = min(15, max(0, int((1.0 - v) * 16)))
    return tile.getpixel((tx, ty))[:3]


def shade(rgb, n):
    light = (0.35, 0.8, 0.5)
    d = max(0.0, n[0] * light[0] + n[1] * light[1] + n[2] * light[2])
    k = 0.45 + 0.55 * d
    return tuple(min(255, int(c * k)) for c in rgb)


def raster_face(img_px, pts, uvs, tile, n, verts, zbuf):
    # bbox scanline fill with barycentric test, nearest uv sample (GPU mag filter is GL_NEAREST)
    xs = [p[0] for p in pts]
    ys = [p[1] for p in pts]
    x0, x1 = int(max(0, min(xs))), int(min(W * SS - 1, max(xs)))
    y0, y1 = int(max(0, min(ys))), int(min(H * SS - 1, max(ys)))
    if x1 < x0 or y1 < y0:
        return
    ax, ay = pts[0]
    bx, by = pts[1]
    cx, cy = pts[2]
    den = (by - cy) * (ax - cx) + (cx - bx) * (ay - cy)
    if abs(den) < 1e-9:
        return
    for py in range(y0, y1 + 1):
        for px in range(x0, x1 + 1):
            fx, fy = px + 0.5, py + 0.5
            w0 = ((by - cy) * (fx - cx) + (cx - bx) * (fy - cy)) / den
            w1 = ((cy - ay) * (fx - cx) + (ax - cx) * (fy - cy)) / den
            w2 = 1 - w0 - w1
            if w0 < -1e-6 or w1 < -1e-6 or w2 < -1e-6:
                continue
            # face is a quad (2 tris); interpolate with tri 0,1,2 or 0,2,3
            idx = (0, 1, 2) if (w0, w1, w2) == (w0, w1, w2) and True else (0, 1, 2)
            z = (w0 * pts[0][2] + w1 * pts[1][2] + w2 * pts[2][2])
            key = (px, py)
            if key in zbuf and zbuf[key] <= z:
                continue
            # interpolate uv on the corresponding tri
            if True:
                u = w0 * uvs[0][0] + w1 * uvs[1][0] + w2 * uvs[2][0]
                v = w0 * uvs[0][1] + w1 * uvs[1][1] + w2 * uvs[2][1]
            col = shade(sample_tile(tile, u, v), n)
            zbuf[key] = z
            img_px[px, py] = col


def render():
    verts = json.loads((OUT / "runtime_verts.json").read_text())
    sheet = Image.open(OUT / "atlas_dump.png").convert("RGB")
    img = Image.new("RGB", (W * SS, H * SS), (18, 20, 24))
    px = img.load()
    zbuf = {}
    tiles = {}

    nfaces = len(verts) // 6
    faces = []
    for f in range(nfaces):
        b = f * 6
        quad = verts[b:b + 6]
        proj = [project(v) for v in quad[:4]]
        zsum = sum(p[2] for p in proj) / 4
        layer = int(quad[0][5])
        n = (quad[0][6], quad[0][7], quad[0][8])
        uvs = [(quad[i][3], quad[i][4]) for i in range(4)]
        faces.append((zsum, proj, uvs, layer, n))
    faces.sort(key=lambda e: -e[0])  # far first (painter's fallback + zbuf)

    for zsum, proj, uvs, layer, n in faces:
        if layer not in tiles:
            tiles[layer] = layer_tile(sheet, layer)
        tile = tiles[layer]
        for tri in ((0, 1, 2), (0, 2, 3)):
            pts = [proj[i] for i in tri]
            uvt = [uvs[i] for i in tri]
            raster_face(px, pts, uvt, tile, n, None, zbuf)

    img = img.resize((W, H), Image.LANCZOS)
    d = ImageDraw.Draw(img)
    label = ("DIAGNOSTIC ONLY - software rasterization (no GPU) of the runtime HandRenderer vertex buffer; "
             "atlas tiles sampled from real atlas dump")
    d.text((12, 8), label, fill=(240, 220, 120))
    d.text((12, 24), "cutter_blade -> kinetic_rim_caster wpn_rim_caster_mk1 (mk1, hand scale 0.028, 68deg hand FOV)",
           fill=(180, 210, 240))
    d.text((12, 40), "EVERY face samples the FULL 16x16 atlas layer (uv 0..1) - the reported texel-scale artifact",
           fill=(240, 160, 160))
    out = OUT / "held_weapon_preview.png"
    img.save(out)
    print(f"[preview] wrote {out}")

    # 4x magnified inset of the weapon region (exclude label band)
    region = img.crop((0, 64, W, H))
    gp = region.convert("L")
    bbox = gp.point(lambda p: 255 if p > 14 else 0).getbbox()
    if bbox:
        pad = 24
        bx0, by0, bx1, by1 = max(0, bbox[0] - pad), 64 + max(0, bbox[1] - pad), min(W, bbox[2] + pad), 64 + min(H - 64, bbox[3] + pad)
        crop = img.crop((bx0, by0, bx1, by1))
        scale = 4 if max(crop.size) * 4 < 1400 else 2
        crop = crop.resize((crop.width * scale, crop.height * scale), Image.NEAREST)
        d2 = ImageDraw.Draw(crop)
        d2.text((8, 6), f"4x magnified crop ({scale}x nearest) of the held rig - SOFTWARE DIAGNOSTIC", fill=(240, 220, 120))
        out3 = OUT / "held_weapon_preview_zoom.png"
        crop.save(out3)
        print(f"[preview] wrote {out3} (crop {crop.size}, scale {scale}x)")

    # block reference: same tile on a 1x1 m face at 3 m (engine convention 16 texels/m)
    ref = Image.new("RGB", (W, 240), (18, 20, 24))
    rd = ImageDraw.Draw(ref)
    tile = layer_tile(sheet, 250)  # cast_iron_plate, as used by the receiver cuboid
    big = tile.resize((160, 160), Image.NEAREST)
    ref.paste(big, (16, 40))
    rd.text((200, 44), "REFERENCE - engine block convention: one 16x16 layer per 1x1 m face (16 texels/m).",
            fill=(220, 220, 220))
    rd.text((200, 62), "Left: cast_iron_plate.png layer 250, magnified 10x nearest (what a block face samples).",
            fill=(220, 220, 220))
    rd.text((200, 80), "Weapon receiver (4.4x11 px cuboid, 0.0077x0.01925 m at hand scale) maps the SAME full tile",
            fill=(220, 220, 220))
    rd.text((200, 98), "onto its side face -> ~831 texels/m = 52x the block density; the tach_frame (0.4x2.5 px face)",
            fill=(220, 220, 220))
    rd.text((200, 116), "reaches ~26230 texels/m = 1639x. Same tile everywhere -> per-face pattern-scale mismatch.",
            fill=(220, 220, 220))
    out2 = OUT / "block_reference_strip.png"
    ref.save(out2)
    print(f"[preview] wrote {out2}")


if __name__ == "__main__":
    render()
