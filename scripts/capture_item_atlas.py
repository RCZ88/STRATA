#!/usr/bin/env python3
# =============================================================================
# STRATA R-UI — capture_item_atlas.py
#
# THE REAL-MODEL ICON CAPTURE PIPELINE (G4).
#
# Every icon in the C++ UI must be THE REAL 3D-DESIGNED ITEM captured from one
# angle - not a placeholder egg, not a flat colour square, not a hand-invented
# C++ approximation. This tool captures the icons exactly the way the Java
# engine renders them in-game:
#
#   MODEL items  (weapon heads, armor pieces, machines):
#       the authored boxmodels/*.json (the same files WeaponLoadout and
#       PaperDollRenderer load) projected with the EXACT math of
#       ItemIcons.projectModelInto (yaw 0, iso 30 deg, top/left/right face
#       shading 1.15+0.03 / 0.62 / 0.40, painter sort).
#   GLYPH items  (tools, progression swords, materials, potions, cores):
#       the EXACT ItemIcons.glyph() 2D shapes, with the item's real
#       paintBase/paintAccent (or tool-tier palette when the registry has no
#       paint, matching the engine's fallback).
#   BLOCK items:
#       the EXACT Ui2D.icon() 3-face isometric composite (top 1.05 / left
#       0.74 / right 0.52) sampling 16x16 tiles painted by the EXACT
#       Atlas.paint() algorithm (hash/mix/shade, flat/speckle/grass_side/
#       planks/log_top/log_side cases, per-block seed).
#
# Output (into the directory given by --out, default work/ui):
#   strata_ui_item_atlas.bin   raw RGBA 1024x1024 (the C++ harness fread()s it
#                              once at init; zero JSON, zero parsing, zero
#                              runtime decode)
#   strata_ui_item_data.hpp     generated C table: real registry names + REAL
#                              stats (damage/poise/stamina/reach from
#                              items.json, DR from armor.json) + atlas cell
#   strata_ui_atlas_sheet.png  labelled contact sheet (evidence)
#   stdout capture report      per item: capture source, quad count, stats
#
# The C++ runtime never reads JSON. The atlas IS the capture.
# =============================================================================
import json, os, sys, zlib, struct, argparse

RES = '/home/z/my-project/blockforge/src/main/resources'
CELL = 64
ATLAS = 2048  # R23 W1: full-registry coverage (334 keys) needs > 256 cells
CELLS_PER_ROW = ATLAS // CELL

# ----------------------------------------------------------------------------
# engine-faithful colour helpers (Atlas.java)
# ----------------------------------------------------------------------------
def hash_f(seed, x, y):
    # long seed * -7046029254386353131 ^ x * -4417276706812531889 ^ y * 1609587929392839161
    # Java: 64-bit signed long wraparound with ^, then >>>33, * -49064778989728563, >>>33
    M = (1 << 64) - 1
    v = (seed * -7046029254386353131) & M
    v ^= (x * -4417276706812531889) & M
    v ^= (y * 1609587929392839161) & M
    v ^= (v >> 33)
    v = (v * -49064778989728563) & M
    v ^= (v >> 33)
    return (v >> 40 & 0xFFFFFF) / 16777215.0

def shade_int(c, m):
    return (int((c >> 16 & 0xFF) * m) & 0xFF) << 16 | (int((c >> 8 & 0xFF) * m) & 0xFF) << 8 | (int((c & 0xFF) * m) & 0xFF)

def mix_int(a, b, t):
    ar, ag, ab = a >> 16 & 0xFF, a >> 8 & 0xFF, a & 0xFF
    br, bg, bb = b >> 16 & 0xFF, b >> 8 & 0xFF, b & 0xFF
    return (int(ar + (br - ar) * t) & 0xFF) << 16 | (int(ag + (bg - ag) * t) & 0xFF) << 8 | (int(ab + (bb - ab) * t) & 0xFF)

def hex_int(s):
    s = s.lstrip('#')
    return int(s, 16) & 0xFFFFFF

def hex_rgb01(s):
    c = hex_int(s)
    return [(c >> 16 & 0xFF) / 255.0, (c >> 8 & 0xFF) / 255.0, (c & 0xFF) / 255.0]

def shade01(c, m, lift=0.0):
    return [max(0.0, min(1.0, c[i] * m + lift)) for i in range(3)]

def cyan():
    return [0.2, 0.9, 1.0]

# ----------------------------------------------------------------------------
# Atlas.paint() port — 16x16 block tiles
# ----------------------------------------------------------------------------
def paint_tile(kind, base, accent, spread, seed):
    spread = max(1, spread)
    px = [[0] * 16 for _ in range(16)]
    for y in range(16):
        for x in range(16):
            h0 = hash_f(seed, x, y)
            if kind == 'flat':
                c, a = base, 0.5
            elif kind == 'speckle':
                c = _speckle(base, accent, spread, seed, x, y, h0)
                a = 0.45 + h0 * 0.2
            elif kind == 'grass_side':
                edge = 3 + int(hash_f(seed + 3, x, 0) * 3.0)
                if y < edge:
                    c = mix_int(base, accent, h0 * 24.0 / spread); a = 0.75
                else:
                    c = mix_int(base, accent, min(1.0, hash_f(seed, x, y) * 26.0 / spread)); a = 0.4
                if y == edge:
                    c = shade_int(c, 0.8)
            elif kind == 'snow_side':
                edge = 3 + int(hash_f(seed + 3, x, 0) * 3.0)
                if y < edge:
                    c = mix_int(base, accent, h0 * 10.0 / spread); a = 0.8
                else:
                    c = mix_int(base, accent, hash_f(seed, x, y) * 22.0 / spread); a = 0.4
            elif kind == 'log_top':
                dx, dy = x - 7.5, y - 7.5
                r = (dx * dx + dy * dy) ** 0.5
                c = base if int(r * 0.9) % 2 == 0 else accent
                c = mix_int(c, shade_int(accent, 1.25), 1.0 if r > 6.5 else 0.0)
                c = shade_int(c, 0.94 + hash_f(seed, x, y) * 0.12)
                a = 0.6 - r * 0.02
            elif kind == 'log_side':
                hcol = hash_f(seed + x * 13, 0, 0)
                c = accent if hcol < 0.22 else base
                if hash_f(seed + 5, x, y) < 0.05:
                    c = shade_int(accent, 0.8)
                c = shade_int(c, 0.9 + hash_f(seed + 11, x, y // 3) * 0.2)
                a = 0.35 if hcol < 0.22 else 0.55
            elif kind == 'planks':
                row = y // 4
                c = mix_int(base, accent, hash_f(seed + row * 17, x, 0) * 30.0 / spread)
                if y % 4 == 0:
                    c = shade_int(accent, 0.7)
                if x == (4 if row % 2 == 0 else 12):
                    c = shade_int(accent, 0.72)
                a = 0.5
            elif kind == 'ore':
                c = mix_int(base, shade_int(accent, 0.4), min(1.0, h0 * 26.0 / spread))
                blob = 0.0
                for i in range(5):
                    bx = hash_f(seed + i * 3, 1, 0) * 14.0
                    by = hash_f(seed + i * 3, 0, 1) * 14.0
                    blob = max(blob, 4.5 - ((x - bx) ** 2 + (y - by) ** 2))
                if blob > 0.0:
                    c = accent; a = 0.85
                else:
                    a = 0.4 + hash_f(seed, x, y) * 0.15
            else:
                c, a = base, 0.5
            px[y][x] = (c, a)
    return px

def _speckle(base, accent, spread, seed, x, y, h0):
    c = mix_int(base, accent, min(1.0, h0 * 32.0 / spread))
    c = shade_int(c, 0.92 + hash_f(seed + 7, x, y) * 0.16)
    return c

# ----------------------------------------------------------------------------
# boxmodel loading (ItemIcons.loadModel)
# ----------------------------------------------------------------------------
def load_boxmodel(key):
    path = os.path.join(RES, 'boxmodels', key + '.json')
    if not os.path.exists(path):
        return None
    d = json.load(open(path))
    cubes = []
    for bone in d.get('bones', []):
        for cu in bone.get('cubes', []):
            if 'origin' in cu and 'size' in cu:
                col = cu.get('color', '#3A3F45')
                cubes.append((cu['origin'], cu['size'], hex_int(col) | 0x1000000))
    return cubes or None

# ----------------------------------------------------------------------------
# ItemIcons.projectModelInto port (yaw 0) — the capture angle
# ----------------------------------------------------------------------------
ISO_X = 0.8660254

def project_model(cubes):
    xs0 = [c[0][0] for c in cubes]; ys0 = [c[0][1] for c in cubes]; zs0 = [c[0][2] for c in cubes]
    xs1 = [c[0][0] + c[1][0] for c in cubes]; ys1 = [c[0][1] + c[1][1] for c in cubes]; zs1 = [c[0][2] + c[1][2] for c in cubes]
    minx, maxx = min(xs0), max(xs1); miny, maxy = min(ys0), max(ys1); minz, maxz = min(zs0), max(zs1)
    ex, ey, ez = maxx - minx, maxy - miny, maxz - minz
    projW = (ex + ez) * ISO_X
    projH = (ex + ez) * 0.5 + ey
    norm = 1.0 / max(max(projW, projH), 1e-4)
    cx, cz, cy = (minx + maxx) / 2, (minz + maxz) / 2, (miny + maxy) / 2

    def corner(px_, py_, pz_):
        dx, dz, dy = px_ - cx, pz_ - cz, py_ - cy
        return [(dx - dz) * ISO_X * norm, ((dx + dz) * 0.5 - dy) * norm, (dx + dz) * 0.5 + dy]

    cubes2 = []
    for (o, s, col) in cubes:
        x0, y0, z0 = o; w, h, d = s
        x1, y1, z1 = x0 + w, y0 + h, z0 + d
        sk = (x0 - cx) + (z0 - cz) + y0
        r = (col >> 16 & 0xFF) / 255.0; g = (col >> 8 & 0xFF) / 255.0; b = (col & 0xFF) / 255.0
        cubes2.append((sk, x0, y0, z0, x1, y1, z1, r, g, b))
    cubes2.sort(key=lambda c: c[0])

    quads = []
    for (sk, x0, y0, z0, x1, y1, z1, r, g, b) in cubes2:
        p = []
        for i in range(8):
            cornerIdx = i & 3
            px_ = x0 if cornerIdx in (0, 3) else x1
            pz_ = z0 if cornerIdx in (0, 1) else z1
            py_ = y0 if i < 4 else y1
            p.append(corner(px_, py_, pz_))
        def quad(a, b_, c, d):
            return [a[0] + 0.5, -a[1] + 0.5, b_[0] + 0.5, -b_[1] + 0.5,
                    c[0] + 0.5, -c[1] + 0.5, d[0] + 0.5, -d[1] + 0.5]
        quads.append((quad(p[4], p[5], p[6], p[7]), r * 1.15 + 0.03, g * 1.15 + 0.03, b * 1.15 + 0.03))
        quads.append((quad(p[0], p[4], p[7], p[3]), r * 0.62, g * 0.62, b * 0.62))
        quads.append((quad(p[1], p[2], p[6], p[5]), r * 0.40, g * 0.40, b * 0.40))
    return quads

# ----------------------------------------------------------------------------
# ItemIcons.glyph() port — flat 2D shapes
# ----------------------------------------------------------------------------
def _box(qs, x, y, w, h, c):
    qs.append(([x, y, x + w, y, x + w, y + h, x, y + h], c[0], c[1], c[2]))
    qs.append(([x, y + h - 0.03, x + w, y + h - 0.03, x + w, y + h, x, y + h],
               c[0] * 0.55, c[1] * 0.55, c[2] * 0.55))

def _rect(qs, x, y, w, h, c):
    qs.append(([x, y, x + w, y, x + w, y + h, x, y + h], c[0], c[1], c[2]))

def _handle(qs, c):
    for i in range(6):
        t0 = i / 6.0; t1 = (i + 1) / 6.0
        _box(qs, 0.14 + t0 * 0.6, 0.86 - t0 * 0.66 - 0.045,
             (0.14 + t1 * 0.6) - (0.14 + t0 * 0.6) + 0.06, 0.07, c)

def _ingot(qs, x, y, base, acc):
    qs.append(([x + 0.05, y + 0.07, x + 0.25, y + 0.07, x + 0.25, y + 0.18, x + 0.05, y + 0.18], acc[0], acc[1], acc[2]))
    qs.append(([x + 0.05, y + 0.07, x, y + 0.18, x + 0.2, y + 0.3, x + 0.25, y + 0.18], base[0], base[1], base[2]))
    qs.append(([x + 0.05, y + 0.18, x, y + 0.18, x, y + 0.3, x + 0.05, y + 0.3], base[0] * 0.6, base[1] * 0.6, base[2] * 0.6))
    qs.append(([x + 0.25, y + 0.18, x + 0.2, y + 0.3, x + 0.05, y + 0.3, x + 0.05, y + 0.18], base[0] * 0.75, base[1] * 0.75, base[2] * 0.75))

def _diamond(qs, cx, cy, r, c):
    qs.append(([cx - r, cy, cx, cy - r, cx + r, cy, cx, cy + r], c[0], c[1], c[2]))

def glyph_quads(glyph_key, base, accent):
    qs = []
    if glyph_key == 'pickaxe':
        _handle(qs, accent); _box(qs, 0.1, 0.16, 0.8, 0.13, base)
        _box(qs, 0.16, 0.05, 0.1, 0.16, base); _box(qs, 0.74, 0.05, 0.1, 0.16, base)
    elif glyph_key == 'axe':
        _handle(qs, accent); _box(qs, 0.52, 0.06, 0.3, 0.26, base); _box(qs, 0.56, 0.1, 0.1, 0.18, accent)
    elif glyph_key == 'shovel':
        _handle(qs, accent); _box(qs, 0.38, 0.04, 0.24, 0.3, base); _box(qs, 0.42, 0.34, 0.16, 0.06, accent)
    elif glyph_key == 'sword':
        _box(qs, 0.42, 0.04, 0.16, 0.62, base); _box(qs, 0.3, 0.62, 0.4, 0.07, accent)
        _box(qs, 0.46, 0.68, 0.08, 0.26, accent); _box(qs, 0.44, 0.02, 0.12, 0.06, accent)
    elif glyph_key == 'chisel':
        _handle(qs, accent); _box(qs, 0.52, 0.1, 0.18, 0.3, base); _box(qs, 0.56, 0.04, 0.1, 0.08, accent)
        _box(qs, 0.48, 0.38, 0.26, 0.05, base)
    elif glyph_key == 'billet':
        _ingot(qs, 0.1, 0.3, base, accent); _ingot(qs, 0.42, 0.3, base, accent); _ingot(qs, 0.26, 0.1, base, accent)
    elif glyph_key == 'rod':
        _box(qs, 0.18, 0.08, 0.64, 0.09, base); _box(qs, 0.22, 0.08, 0.08, 0.09, accent)
        _box(qs, 0.7, 0.08, 0.12, 0.09, accent)
    elif glyph_key == 'cell':
        _box(qs, 0.22, 0.1, 0.56, 0.52, base); _box(qs, 0.3, 0.18, 0.4, 0.22, accent)
        _box(qs, 0.4, 0.34, 0.2, 0.2, cyan())
    elif glyph_key == 'core':
        _diamond(qs, 0.5, 0.5, 0.42, accent); _diamond(qs, 0.5, 0.5, 0.24, cyan())
        _diamond(qs, 0.5, 0.5, 0.1, [1.0, 1.0, 1.0])
    elif glyph_key == 'potion':
        _box(qs, 0.36, 0.1, 0.28, 0.46, base); _box(qs, 0.42, 0.3, 0.16, 0.24, accent)
        _box(qs, 0.44, 0.02, 0.12, 0.1, [0.8, 0.8, 0.85])
    else:
        _box(qs, 0.2, 0.2, 0.6, 0.6, base)
    return qs

TIER_PAINTS = [  # ItemIcons.glyph tier table (index = tool tier ordinal)
    ([0.48, 0.35, 0.22], [0.62, 0.55, 0.42]),  # WOODEN  (accent = base+0.2)
    ([0.42, 0.42, 0.46], [0.62, 0.62, 0.66]),  # STONE
    ([0.72, 0.47, 0.29], [0.92, 0.67, 0.49]),  # COPPER
    ([0.58, 0.58, 0.62], [0.78, 0.78, 0.82]),  # IRON
    ([0.62, 0.88, 1.00], [0.82, 1.00, 1.00]),  # DIAMOND
]

# ----------------------------------------------------------------------------
# block icon: Ui2D.icon() 3-face iso composite
# ----------------------------------------------------------------------------
def block_icon_quads(block):
    top = block.get('textures', {}).get('top') or block.get('textures', {}).get('all')
    side = block.get('textures', {}).get('side') or block.get('textures', {}).get('all')
    for t in (top, side):
        if t is None:
            return None
    def tex(t):
        return paint_tile(t.get('paint', 'flat'), hex_int(t.get('base', '#808080')),
                          hex_int(t.get('accent', '#606060')), t.get('spread', 8), t.get('seed', 1))
    return tex(top), tex(side)

# ----------------------------------------------------------------------------
# rasterizer — convex/any quad fill into the atlas cell (painter order given)
# ----------------------------------------------------------------------------
def fill_quad(pix, ox, oy, xy, r, g, b):
    # scanline fill; xy = 8 floats (x0 y0 x1 y1 x2 y2 x3 y3) in 0..1 cell space
    pts = [(xy[i * 2] * CELL, xy[i * 2 + 1] * CELL) for i in range(4)]
    ys = [p[1] for p in pts]; y0, y1 = max(0, int(min(ys))), min(CELL - 1, int(max(ys)))
    xs_ = [p[0] for p in pts]
    for py in range(y0, y1 + 1):
        fy = py + 0.5
        xs = []
        for i in range(4):
            j = (i + 1) & 3
            ya, yb = pts[i][1], pts[j][1]
            if (ya <= fy < yb) or (yb <= fy < ya):
                t = (fy - ya) / (yb - ya) if yb != ya else 0
                xs.append(pts[i][0] + (pts[j][0] - pts[i][0]) * t)
        if not xs:
            continue
        xa, xb = min(xs), max(xs)
        x0, x1 = max(0, int(xa)), min(CELL - 1, int(xb - 1e-6))
        for px in range(x0, x1 + 1):
            idx = (oy + py) * ATLAS + ox + px
            a = 1.0
            r8 = max(0, min(255, int(r * 255))); g8 = max(0, min(255, int(g * 255))); b8 = max(0, min(255, int(b * 255)))
            pr, pg, pb, pa = pix[idx]
            pix[idx] = (int(r8 * a + pr * (1 - a)), int(g8 * a + pg * (1 - a)),
                        int(b8 * a + pb * (1 - a)), max(pa, 255))

def fill_block_iso(pix, ox, oy, toptex, sidetex):
    # EXACT Ui2D.icon() geometry with size=CELL: h=CELL/2, q=CELL/4
    #   top diamond   (h,0) (2h,q) (h,2q) (0,q)      — full cell width
    #   left  face    (0,q) (h,2q) (h,2q+h) (0,q+h)   — x 0..h, depth h
    #   right face    (h,2q) (2h,q) (2h,q+h) (h,2q+h) — x h..2h
    s = float(CELL); h = s * 0.5; q = s * 0.25
    def sample(tex, u, v):
        tx = max(0, min(15, int(u * 16))); ty = max(0, min(15, int(v * 16)))
        c = tex[ty][tx][0]
        return (c >> 16 & 0xFF) / 255.0, (c >> 8 & 0xFF) / 255.0, (c & 0xFF) / 255.0
    for py in range(CELL):
        fy = py + 0.5
        for px in range(CELL):
            fx = px + 0.5
            idx = (oy + py) * ATLAS + ox + px
            if fy <= 2 * q:  # top rhombus region
                dx = abs(fx - h) / h; dy = abs(fy - q) / q
                if dx + dy <= 1.0:
                    u = 0.5 + (fx - h) / (2 * h); v = 0.5 + (fy - q) / (2 * q)
                    r, g, b = sample(toptex, u, v)
                    pix[idx] = (min(255, int(r * 255 * 1.05)), min(255, int(g * 255 * 1.05)),
                                min(255, int(b * 255 * 1.05)), 255)
            elif fx <= h:   # left face: x 0..h, top edge q + x/h*q, depth h
                u = fx / h; top = q + u * q
                if top <= fy <= top + h:
                    r, g, b = sample(sidetex, u, (fy - top) / h)
                    pix[idx] = (int(r * 255 * 0.74), int(g * 255 * 0.74), int(b * 255 * 0.74), 255)
            else:           # right face: x h..2h, top edge 2q - (x-h)/h*q, depth h
                u = (fx - h) / h; top = 2 * q - u * q
                if top <= fy <= top + h:
                    r, g, b = sample(sidetex, u, (fy - top) / h)
                    pix[idx] = (int(r * 255 * 0.52), int(g * 255 * 0.52), int(b * 255 * 0.52), 255)

# ----------------------------------------------------------------------------
# registry load + curated item set
# ----------------------------------------------------------------------------
items_json = json.load(open(os.path.join(RES, 'items.json')))
REG = {it['key']: it for it in items_json['items']}
armor_json = json.load(open(os.path.join(RES, 'armor.json')))
ARMOR = {p['key']: p for p in armor_json['pieces']}
blocks_json = json.load(open(os.path.join(RES, 'blocks.json')))
BLOCKS = {b['key']: b for b in blocks_json['blocks']}

HEAD_MODEL = {'cutter_blade': 'wpn_rim_caster_mk1',
              'arc_pike': 'wpn_seam_pinner_mk1',
              'breaker_maul': 'wpn_anvil_clamp_mk1_copy'}
TOOL_KIND = {'copper_pickaxe': 'pickaxe', 'copper_axe': 'axe', 'copper_shovel': 'shovel',
             'reshape_chisel': 'chisel'}
TOOL_TIER = {k: 2 for k in TOOL_KIND}  # copper family -> tier ordinal 2
PROG_SWORD_TIER = {'wooden_sword': 0, 'stone_sword': 1, 'copper_sword': 2,
                   'iron_sword': 3, 'diamond_sword': 4}

def glyph_key_for_item(key, cat):
    if key in HEAD_MODEL: return None  # canon heads are MODEL captures
    if 'billet' in key: return 'billet'
    if key == 'stick' or 'rod' in key: return 'rod'
    if 'pick' in key: return 'pickaxe'
    if 'sword' in key or 'blade' in key: return 'sword'
    if 'chisel' in key: return 'chisel'
    if 'cell' in key or 'capacitor' in key: return 'cell'
    if cat == 'CORE': return 'core'
    if cat == 'CONSUMABLE': return 'potion'
    if cat == 'MATERIAL': return 'billet'
    return 'rod'

# R23 W1 (G-R3-I): FULL-REGISTRY coverage - every codex and inventory
# entry must resolve a real captured icon; zero grey placeholder cards.
# The set is now EVERY block (242, machines included), EVERY armor piece
# (60) and EVERY registry item (32) - additive only, the original curated
# keys keep their cells (same order head).
def build_set():
    out = []
    # BLOCKS: 6 real natural blocks + 2 real machines (real boxmodels) - the
    # historical curated head, kept first so existing cells do not move
    for key in ['grass', 'dirt', 'stone', 'copper_ore', 'iron_ore', 'coal_ore']:
        if key in BLOCKS: out.append(('BLOCK', key))
    for key in ['ore_crusher', 'relay_pylon']:
        if key in BLOCKS: out.append(('BLOCK', key))
    # every registry item, registry order
    for it in items_json['items']:
        cat = it['category']
        if cat in ('MATERIAL', 'CORE', 'ARCHIVE', 'TOOL', 'WEAPON', 'CONSUMABLE'):
            out.append((cat, it['key']))
    # armor: vanguard_sluice mk1 4 pieces + kiln_breaker legs + bathysphere boots
    # (curated head, kept)
    for key in ['armor_vanguard_sluice_mk1_head', 'armor_vanguard_sluice_mk1_chest',
                'armor_vanguard_sluice_mk1_legs', 'armor_vanguard_sluice_mk1_boots',
                'armor_kiln_breaker_mk1_legs', 'armor_bathysphere_mk1_boots']:
        if key in ARMOR: out.append(('ARMOR', key))
    # R23 W1: ALL remaining armor pieces (every equipment entry resolvable)
    for p in armor_json['pieces']:
        if not any(k == p['key'] for (_c, k) in out):
            out.append(('ARMOR', p['key']))
    # R23 W1: ALL remaining blocks (machines, materials, lights, mach_* keys
    # the codex references - every block an inventory slot can hold)
    for b in blocks_json['blocks']:
        if not any(k == b['key'] for (_c, k) in out):
            out.append(('BLOCK', b['key']))
    return out

SLOT_MAP = {'HEAD': 0, 'CHEST': 1, 'LEGS': 2, 'BOOTS': 3}
GRADE_HEADS = {'cutter_blade': 1, 'arc_pike': 2, 'breaker_maul': 2}
GRADE_SWORD = {'wooden_sword': 0, 'stone_sword': 1, 'copper_sword': 2,
               'iron_sword': 3, 'diamond_sword': 4}
CAT_INDEX = {'BLOCK': 0, 'MATERIAL': 1, 'TOOL': 2, 'WEAPON': 3, 'ARMOR': 4, 'CORE': 5, 'CONSUMABLE': 6, 'ARCHIVE': 5}
CAT_ENUM = {0: 'CAT_BLOCK', 1: 'CAT_MATERIAL', 2: 'CAT_TOOL', 3: 'CAT_WEAPON',
            4: 'CAT_ARMOR', 5: 'CAT_RELIC', 6: 'CAT_CONSUM'}

# canon descriptions carried from the reviewed earlier rounds; new registry
# items get a factual one-liner built from their real stats
DESCS = {
 'cutter_blade': "Light slash. 450 ms swing, 2.2 m reach, shortest parry recovery.",
 'arc_pike': "Thrust. 550 ms, 3.2 m reach, +25 percent Arc conductivity.",
 'breaker_maul': "Slam. 750 ms, 2.4 m reach, 2.0x poise damage and armor shatter.",
 'thermal_cell': "Ignites Burning. Wet plus Thermal triggers Steam stagger.",
 'arc_cell': "Chains 4 m on Wet. Fills Machine Overload to a 3 s shutdown.",
 'lumen_cell': "Strips Gloomed DR on contact and burns for 6 Lumen per second.",
 'mag_boots': "Relic footwear. Anchors the operator on sheer surfaces.",
 'strata_core': "Strata Core. Consumed at the Research Terminal to open Era branches.",
 'wardens_lamp': "Relic lamp. Emits light 12 and marks the carrier.",
}
ACQ = {
 'cutter_blade': "Drop pod 08", 'arc_pike': "Drop pod 10", 'breaker_maul': "Lathe calibration",
 'thermal_cell': "Drop pod 09", 'arc_cell': "Conduit Eel / Lathe",
 'lumen_cell': "Prism Bastion", 'strata_core': "Great Sluice Dam",
}

def desc_for(cat, key, it):
    if key in DESCS: return DESCS[key]
    if cat == 'BLOCK': return (BLOCKS.get(key, {}).get('name', key) +
        ". Real block geometry; hardness " + str(BLOCKS.get(key, {}).get('hardness', '?')) + ".")
    if cat == 'WEAPON':
        w = it.get('weapon', {})
        return "Registry weapon. Impact " + str(w.get('damage', '?')) + ", poise " + \
               str(w.get('poiseDamage', '?')) + ", reach " + str(w.get('reach', '?')) + " m."
    if cat == 'ARMOR':
        p = ARMOR[key]
        return "Rig armor piece. Kinetic DR " + str(round(p.get('dr', 0) * 100)) + " percent."
    if cat == 'CONSUMABLE':
        po = it.get('potion', {})
        return "Draught. Heals " + str(po.get('heal', 0)) + ", stamina " + str(po.get('stamina', 0)) + "."
    return "Registry item (" + cat.lower() + ")."

# ----------------------------------------------------------------------------
# main capture
# ----------------------------------------------------------------------------
def main():
    ap = argparse.ArgumentParser()
    ap.add_argument('--out', default='/home/z/my-project/work/ui')
    args = ap.parse_args()
    os.makedirs(args.out, exist_ok=True)

    pix = [(0, 0, 0, 0)] * (ATLAS * ATLAS)
    report = []
    defs = []

    for n, (cat, key) in enumerate(build_set()):
        col, row = n % CELLS_PER_ROW, n // CELLS_PER_ROW
        ox, oy = col * CELL, row * CELL
        quads = None
        src = ''
        stats = {}
        grade = 0
        slot = -1
        stack = 1
        weight = 0.1
        salvage = 1
        use = 0
        cond = 0
        dmg = poise = 0.0; stam = 0.0; reachX10 = 0; prot = 0

        if cat == 'BLOCK':
            b = BLOCKS[key]
            machine = b.get('category') == 'machine' and load_boxmodel(key)
            if machine:
                quads = [(q, r, g, bb) for (q, r, g, bb) in project_model(machine)]
                src = 'MODEL boxmodels/' + key + '.json'
            else:
                texs = block_icon_quads(b)
                if texs:
                    fill_block_iso(pix, ox, oy, texs[0], texs[1])
                    src = 'BLOCK tiles (Atlas.paint + Ui2D.icon)'
                else:
                    quads = glyph_quads(None, hex_rgb01(b.get('textures', {}).get('all', {}).get('base', '#808080')), [0.4, 0.4, 0.4])
                    src = 'fallback glyph'
            name = b['name']
            stack = 64
            weight = float(b.get('mass', 0.5) or 0.5)
            salvage = max(1, int(float(b.get('hardness', 1) or 1) * 4))
        elif cat == 'ARMOR':
            p = ARMOR[key]
            cubes = load_boxmodel(key)
            quads = project_model(cubes) if cubes else None
            src = ('MODEL boxmodels/' + key + '.json') if cubes else 'MISSING MODEL'
            name = p['name']
            slot = SLOT_MAP[p['slot']]
            prot = int(round(p.get('dr', 0) * 100))
            grade = 1 + (p.get('mk', 1) - 1)
            cond = 100
            weight = 2.0
            salvage = 4 + 2 * p.get('mk', 1)
        else:
            it = REG[key]
            name = it['name']
            stack = it.get('stack', 1)
            weight = 0.2
            if key in HEAD_MODEL:
                cubes = load_boxmodel(HEAD_MODEL[key])
                quads = project_model(cubes) if cubes else None
                src = 'MODEL boxmodels/' + HEAD_MODEL[key] + '.json (head family mk1)'
                grade = GRADE_HEADS[key]
                slot = 4  # SL_HEAD
                cond = 100
            if quads is None and cat == 'WEAPON':
                w = it.get('weapon', {})
                dmg = float(w.get('damage', 0)); poise = float(w.get('poiseDamage', 0))
                stam = float(w.get('staminaCost', 0)); reachX10 = int(round(float(w.get('reach', 0)) * 10))
                if key in PROG_SWORD_TIER:
                    base, acc = TIER_PAINTS[PROG_SWORD_TIER[key]]
                    quads = glyph_quads('sword', base, acc)
                    src = 'GLYPH sword (tier palette ' + str(PROG_SWORD_TIER[key]) + ')'
                    grade = PROG_SWORD_TIER[key]
                elif key in HEAD_MODEL and quads is None:
                    base, acc = hex_rgb01(it.get('paintBase', '#8fa0aa')), hex_rgb01(it.get('paintAccent', '#ffb545'))
                    quads = glyph_quads('sword', base, acc)
                    src = 'GLYPH sword (head fallback)'
                cond = 100
                salvage = 3 + grade
            if quads is None and cat == 'TOOL':
                base, acc = TIER_PAINTS[TOOL_TIER[key]]
                quads = glyph_quads(TOOL_KIND[key], base, acc)
                src = 'GLYPH ' + TOOL_KIND[key] + ' (copper tier)'
                grade = 2; cond = 100; salvage = 3
            if quads is None:
                gk = glyph_key_for_item(key, cat)
                base = hex_rgb01(it.get('paintBase', '#8c8c94'))
                acc = hex_rgb01(it.get('paintAccent', '#b0b0b8'))
                if cat == 'CONSUMABLE':
                    po = it.get('potion', {})
                    use = 1 if po.get('heal', 0) >= po.get('stamina', 0) else 2
                if 'cell' in key or 'capacitor' in (it.get('capacitor') or {}).get('element', '').lower():
                    slot = 5  # SL_CAP
                if it.get('capacitor') or key.endswith('_cell'):
                    slot = 5
                if key in ('strata_core', 'wardens_lamp', 'dynamo_core_relic', 'abyssal_lens',
                           'archive_tablet', 'resonance_keystone', 'aqueduct_blueprint'):
                    grade = 4
                quads = glyph_quads(gk, base, acc)
                src = 'GLYPH ' + str(gk) + ' (paintBase/paintAccent)'
            stats = dict(dmg=dmg, poise=poise, stam=stam, reachX10=reachX10)

        if quads:
            for (xy, r, g, b) in quads:
                fill_quad(pix, ox, oy, xy, r, g, b)
        nquads = len(quads) if quads else 0
        if cat == 'BLOCK' and 'tiles' in src:
            nquads = 3

        defs.append(dict(key=key, name=name, cat=CAT_INDEX[cat], grade=grade, weight=weight,
                         stack=stack, desc=desc_for(cat, key, REG.get(key, {})), acq=ACQ.get(key, 'SALVAGE / FABRICATOR'),
                         slot=slot, dmg=stats.get('dmg', 0), poise=stats.get('poise', 0),
                         stam=stats.get('stam', 0), reachX10=stats.get('reachX10', 0),
                         prot=prot, cond=cond, salvage=salvage, use=use,
                         col=col, row=row))
        report.append((key, name, src, nquads))

    # ---- write atlas bin ----
    buf = bytearray()
    for p in pix:
        buf += bytes(p)
    with open(os.path.join(args.out, 'strata_ui_item_atlas.bin'), 'wb') as f:
        f.write(buf)

    # ---- write C header ----
    h = ['// ============================================================================',
         '// STRATA - strata_ui_item_data.hpp   [GENERATED by capture_item_atlas.py]',
         '// Real registry capture. DO NOT HAND-EDIT: regenerate via the capture tool.',
         '//   python3 scripts/capture_item_atlas.py --out <dir>',
         '// Sources: items.json v6 registry, armor.json, blocks.json, boxmodels/*.json',
         '// (the real designed models), projected with the exact engine icon math',
         '// (ItemIcons.projectModelInto yaw=0 iso-30, glyph shapes, Ui2D.icon blocks).',
         '// ============================================================================',
         '#pragma once',
         '',
         'struct ItemDefData {',
         '    const char* id; const char* name; int cat; int grade;',
         '    float weight; int maxStack; const char* desc; const char* acq;',
         '    int slot; float dmg; int poise; float stam; int reachX10;',
         '    int prot; int cond; int salvage; int use;',
         '    int atlasCol; int atlasRow;',
         '};',
         'static const ItemDefData STRATA_ITEM_DEFS[] = {']
    for d in defs:
        desc = d['desc'].replace('"', '\\"')
        acq = d['acq'].replace('"', '\\"')
        h.append('    {"%s","%s",%d,%d,%.2ff,%d,"%s","%s",%d,%.1ff,%d,%.1ff,%d,%d,%d,%d,%d,%d,%d},' % (
            d['key'], d['name'].replace('"', '\\"'), d['cat'], d['grade'], d['weight'], d['stack'],
            desc, acq, d['slot'], d['dmg'], d['poise'], d['stam'], d['reachX10'],
            d['prot'], d['cond'], d['salvage'], d['use'], d['col'], d['row']))
    h.append('};')
    h.append('static const int STRATA_ITEM_DEF_N = (int)(sizeof(STRATA_ITEM_DEFS)/sizeof(STRATA_ITEM_DEFS[0]));')
    h.append('')
    with open(os.path.join(args.out, 'strata_ui_item_data.hpp'), 'w') as f:
        f.write('\n'.join(h))

    # ---- evidence contact sheet (PIL) ----
    try:
        from PIL import Image, ImageDraw
        img = Image.frombytes('RGBA', (ATLAS, ATLAS), bytes(buf))
        rows = (len(defs) + CELLS_PER_ROW - 1) // CELLS_PER_ROW
        sheet = Image.new('RGBA', (ATLAS, rows * CELL + 28), (6, 9, 12, 255))
        sheet.paste(img, (0, 28))
        dr = ImageDraw.Draw(sheet)
        dr.text((8, 6), 'STRATA UI ITEM ATLAS - REAL MODEL CAPTURE (engine icon math, one angle)', fill=(236, 228, 211, 255))
        for i, d in enumerate(defs):
            col, row = d['col'], d['row']
            dr.rectangle([col * CELL, row * CELL + 28, col * CELL + CELL, row * CELL + 28 + CELL],
                        outline=(91, 111, 124, 255))
            dr.text((col * CELL + 2, row * CELL + 30), d['key'][:11], fill=(147, 166, 176, 255))
            dr.text((col * CELL + 2, row * CELL + 28 + CELL - 9), '#%d' % i, fill=(255, 184, 48, 255))
        sheet.save(os.path.join(args.out, 'strata_ui_atlas_sheet.png'))
    except ImportError:
        print('PIL unavailable - skipped contact sheet')

    # ---- report ----
    print('CAPTURE REPORT — %d items' % len(defs))
    model_captures = 0
    for i, (key, name, src, nq) in enumerate(report):
        print('%3d %-28s %-34s %-46s quads=%d' % (i, key, name[:32], src, nq))
        if src.startswith('MODEL'): model_captures += 1
    print('MODEL captures (real 3D geometry, one angle): %d' % model_captures)
    missing = [r for r in report if 'MISSING' in r[2]]
    if missing:
        print('!! MISSING MODELS:'); [print('   ', m) for m in missing]
        sys.exit(1)
    print('ATLAS OK -> %s/strata_ui_item_atlas.bin (%d bytes)' % (args.out, len(buf)))
    print('HEADER  -> %s/strata_ui_item_data.hpp' % args.out)

if __name__ == '__main__':
    main()
