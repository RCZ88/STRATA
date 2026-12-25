#!/usr/bin/env python3
# =============================================================================
# STRATA R28 VERIFY & COMPLETE - W2 ICON STAGING FIX (agent A3b)
# paint_w2_icons.py
#
# Stages the 22 missing UI icon PNGs the W2 icon audit flagged:
#   D1 - 12 craftable tier tools (wooden/stone/iron/diamond x pickaxe/axe/
#        shovel, tool ids 1000-1015): NO staged PNG AND the ids were absent
#        from ItemRegistry.defs, so RmlUi.buildIconIndex never walked them.
#   D2 - 10 weapons.json family keys (ids 5000-5009): walked by
#        buildIconIndex but no staged PNG existed.
#
# The icons are painted with the EXACT engine icon math (never placeholders):
#   TOOLS  - the ItemIcons.glyph() 2D shapes ported verbatim from
#            scripts/capture_item_atlas.py (itself the port of
#            bf/gfx/ItemIcons.java glyph()/handle()/box()), with the engine's
#            tool-tier palette (ItemIcons.java:487-489: tier base + accent =
#            base+0.2 clamped). This is the same provenance as the staged
#            copper_pickaxe/axe/shovel PNGs (copper tier ordinal 2).
#   WEAPONS - the ItemIcons.projectModelInto port (capture_item_atlas.py
#            project_model: yaw 0, iso 30 deg, top/left/right face shading
#            1.15+0.03 / 0.62 / 0.40, painter sort) capturing each family's
#            mk1 boxmodel via the WEAPON_MODEL_PREFIX law
#            (ItemIcons.java:24-45 + resolve() lines 222-226: try
#            "<prefix>_mk1" then "<prefix>_mk1_copy"). Same provenance as the
#            staged cutter_blade.png (= wpn_rim_caster_mk1).
#
# Output: src/main/resources/rmlui_prod/tex/items/<registry key>.png
#         (the EXACT key RmlUi.iconPathForKey asks for), 64x64 PNG-24+alpha.
# Usage:  python3 scripts/r28_verify/paint_w2_icons.py [--dry-run]
# =============================================================================
import json
import os
import sys

from PIL import Image

ROOT = '/home/z/my-project/blockforge'
RES = os.path.join(ROOT, 'src/main/resources')
OUT = os.path.join(RES, 'rmlui_prod/tex/items')
CELL = 64

# ----------------------------------------------------------------------------
# engine-faithful boxmodel loading + projection
# (capture_item_atlas.py load_boxmodel/project_model - the ItemIcons ports)
# ----------------------------------------------------------------------------
def hex_int(s):
    s = s.lstrip('#')
    return int(s, 16)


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


ISO_X = 0.8660254


def project_model(cubes):
    # ItemIcons.projectModelInto port (yaw 0) - the capture angle
    xs0 = [c[0][0] for c in cubes]
    ys0 = [c[0][1] for c in cubes]
    zs0 = [c[0][2] for c in cubes]
    xs1 = [c[0][0] + c[1][0] for c in cubes]
    ys1 = [c[0][1] + c[1][1] for c in cubes]
    zs1 = [c[0][2] + c[1][2] for c in cubes]
    minx, maxx = min(xs0), max(xs1)
    miny, maxy = min(ys0), max(ys1)
    minz, maxz = min(zs0), max(zs1)
    ex, ey, ez = maxx - minx, maxy - miny, maxz - minz
    projW = (ex + ez) * ISO_X
    projH = (ex + ez) * 0.5 + ey
    norm = 1.0 / max(max(projW, projH), 1e-4)
    cx, cz, cy = (minx + maxx) / 2, (minz + maxz) / 2, (miny + maxy) / 2

    def corner(px_, py_, pz_):
        dx, dz, dy = px_ - cx, pz_ - cz, py_ - cy
        return [(dx - dz) * ISO_X * norm, ((dx + dz) * 0.5 - dy) * norm,
                (dx + dz) * 0.5 + dy]

    cubes2 = []
    for (o, s, col) in cubes:
        x0, y0, z0 = o
        w, h, d = s
        x1, y1, z1 = x0 + w, y0 + h, z0 + d
        sk = (x0 - cx) + (z0 - cz) + y0
        r = (col >> 16 & 0xFF) / 255.0
        g = (col >> 8 & 0xFF) / 255.0
        b = (col & 0xFF) / 255.0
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
# ItemIcons.glyph() port - flat 2D shapes (capture_item_atlas.py _box/_handle)
# ----------------------------------------------------------------------------
def _box(qs, x, y, w, h, c):
    qs.append(([x, y, x + w, y, x + w, y + h, x, y + h], c[0], c[1], c[2]))
    qs.append(([x, y + h - 0.03, x + w, y + h - 0.03, x + w, y + h, x, y + h],
               c[0] * 0.55, c[1] * 0.55, c[2] * 0.55))


def _handle(qs, c):
    for i in range(6):
        t0 = i / 6.0
        t1 = (i + 1) / 6.0
        _box(qs, 0.14 + t0 * 0.6, 0.86 - t0 * 0.66 - 0.045,
             (0.14 + t1 * 0.6) - (0.14 + t0 * 0.6) + 0.06, 0.07, c)


def glyph_quads(glyph_key, base, accent):
    qs = []
    if glyph_key == 'pickaxe':
        _handle(qs, accent)
        _box(qs, 0.1, 0.16, 0.8, 0.13, base)
        _box(qs, 0.16, 0.05, 0.1, 0.16, base)
        _box(qs, 0.74, 0.05, 0.1, 0.16, base)
    elif glyph_key == 'axe':
        _handle(qs, accent)
        _box(qs, 0.52, 0.06, 0.3, 0.26, base)
        _box(qs, 0.56, 0.1, 0.1, 0.18, accent)
    elif glyph_key == 'shovel':
        _handle(qs, accent)
        _box(qs, 0.38, 0.04, 0.24, 0.3, base)
        _box(qs, 0.42, 0.34, 0.16, 0.06, accent)
    else:
        raise ValueError('unsupported glyph ' + glyph_key)
    return qs


# ItemIcons.glyph tier table (ItemIcons.java:487-489), index = Tools.Tier
# ordinal (WOOD=0, STONE=1, COPPER=2, IRON=3, DIAMOND=4); accent = base+0.2
# clamped - the engine law.
TIER_BASE = [
    (0.48, 0.35, 0.22),   # WOODEN
    (0.42, 0.42, 0.46),   # STONE
    (0.72, 0.47, 0.29),   # COPPER
    (0.58, 0.58, 0.62),   # IRON
    (0.62, 0.88, 1.00),   # DIAMOND
]


def tier_paints(ordinal):
    base = TIER_BASE[ordinal]
    accent = tuple(min(1.0, c + 0.2) for c in base)
    return base, accent


# D1: the 12 craftable tier tools (Tools.java keys; ids 1000-1015)
TOOL_KEYS = [
    ('wooden_pickaxe', 'pickaxe', 0), ('wooden_axe', 'axe', 0), ('wooden_shovel', 'shovel', 0),
    ('stone_pickaxe', 'pickaxe', 1), ('stone_axe', 'axe', 1), ('stone_shovel', 'shovel', 1),
    ('iron_pickaxe', 'pickaxe', 3), ('iron_axe', 'axe', 3), ('iron_shovel', 'shovel', 3),
    ('diamond_pickaxe', 'pickaxe', 4), ('diamond_axe', 'axe', 4), ('diamond_shovel', 'shovel', 4),
]

# D2: the 10 weapons.json family keys -> mk1 boxmodel, via the
# ItemIcons.WEAPON_MODEL_PREFIX law (ItemIcons.java:24-45) + the resolve()
# mk1 file spellings ("<prefix>_mk1" then "<prefix>_mk1_copy").
WEAPON_MODEL_PREFIX = {
    'kinetic_rim_caster': 'wpn_rim_caster',
    'seam_pinner': 'wpn_seam_pinner',
    'induction_arc_bola': 'wpn_arc_bola',
    'crucible_vacuum_forge': 'wpn_vacuum_forge',
    'hydraulic_anvil_clamp': 'wpn_anvil_clamp',
    'cavitation_implosion_bell': 'wpn_cavitation_bell',
    'ballast_winch_pendulum': 'wpn_ballast_pendulum',
    'heliostat_prism_loom': 'wpn_prism_loom',
    'harmonic_gyro_vane': 'wpn_gyro_vane',
    'fold_axis_singularity': 'wpn_fold_frame',
}


def mk1_model_for(family):
    prefix = WEAPON_MODEL_PREFIX[family]
    for cand in (prefix + '_mk1', prefix + '_mk1_copy'):
        if load_boxmodel(cand):
            return cand
    return None


# ----------------------------------------------------------------------------
# rasterizer - scanline quad fill into a standalone 64x64 cell
# (capture_item_atlas.py fill_quad, offset-free)
# ----------------------------------------------------------------------------
def render_cell(quads):
    img = Image.new('RGBA', (CELL, CELL), (0, 0, 0, 0))
    px = img.load()
    for (xy, r, g, b) in quads:
        pts = [(xy[i * 2] * CELL, xy[i * 2 + 1] * CELL) for i in range(4)]
        ys = [p[1] for p in pts]
        y0, y1 = max(0, int(min(ys))), min(CELL - 1, int(max(ys)))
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
            for pxx in range(x0, x1 + 1):
                r8 = max(0, min(255, int(r * 255)))
                g8 = max(0, min(255, int(g * 255)))
                b8 = max(0, min(255, int(b * 255)))
                px[pxx, py] = (r8, g8, b8, 255)
    return img


# ----------------------------------------------------------------------------
# per-file pixel stats
# ----------------------------------------------------------------------------
def stats(img):
    w, h = img.size
    px = img.convert('RGBA').load()
    solid = 0
    colors = set()
    asum = 0
    for y in range(h):
        for x in range(w):
            r, g, b, a = px[x, y]
            asum += a
            if a > 0:
                solid += 1
                colors.add((r, g, b))
    return {
        'size': (w, h),
        'solid': solid,
        'coverage': solid / float(w * h),
        'mean_alpha': asum / float(w * h),
        'colors': len(colors),
    }


def contact_sheet(path):
    """Evidence sheet: the 22 staged icons + the 3 canon twins they mirror."""
    from PIL import ImageDraw
    cells = [k for k, _s, _t in TOOL_KEYS] + list(WEAPON_MODEL_PREFIX) + [
        'cutter_blade', 'arc_pike', 'breaker_maul']
    cols = 5
    rows = (len(cells) + cols - 1) // cols
    cell_w, cell_h = 72, 86
    sheet = Image.new('RGBA', (cols * cell_w, rows * cell_h + 18), (6, 9, 12, 255))
    dr = ImageDraw.Draw(sheet)
    dr.text((6, 4), 'R28 W2 icon staging fix - 22 new staged icons (12 tier tools + 10 weapon families) + canon twins',
            fill=(236, 228, 211, 255))
    for i, k in enumerate(cells):
        cx, cy = (i % cols) * cell_w, (i // cols) * cell_h + 18
        try:
            ic = Image.open(os.path.join(OUT, k + '.png')).convert('RGBA')
        except IOError:
            continue
        sheet.paste(ic, (cx + 4, cy + 4), ic)
        dr.rectangle([cx + 2, cy + 2, cx + 2 + 64, cy + 2 + 64], outline=(91, 111, 124, 255))
        dr.text((cx + 3, cy + 68), k[:11], fill=(147, 166, 176, 255))
    sheet.save(path)
    return len(cells)


def main():
    dry = '--dry-run' in sys.argv
    painted = []
    skipped = []
    failed = []

    def paint(key, quads):
        target = os.path.join(OUT, key + '.png')
        img = render_cell(quads)
        st = stats(img)
        # a valid icon: real coverage (not fully transparent) and shading
        # variety (not a flat block)
        ok = st['coverage'] > 0.03 and st['colors'] >= 3
        if not ok:
            failed.append(key)
            return
        if dry:
            skipped.append(key)
            return
        img.save(target)
        painted.append((key, st))

    # D1: 12 tier tools - glyph shapes + engine tier palettes
    for key, kind, tier in TOOL_KEYS:
        base, accent = tier_paints(tier)
        paint(key, glyph_quads(kind, base, accent))

    # D2: 10 weapon families - mk1 boxmodel capture
    for family in WEAPON_MODEL_PREFIX:
        model = mk1_model_for(family)
        if model is None:
            print('!! no mk1 boxmodel for ' + family)
            failed.append(family)
            continue
        paint(family, project_model(load_boxmodel(model)))

    total_png = len([f for f in os.listdir(OUT) if f.endswith('.png')])
    print('W2 ICON PAINT REPORT')
    for key, st in painted:
        print('  %-26s %s  solid=%4d (%5.1f%%)  colors=%3d  meanAlpha=%5.1f'
              % (key, st['size'], st['solid'], st['coverage'] * 100, st['colors'], st['mean_alpha']))
    if skipped:
        print('  (dry-run, would write) ' + ', '.join(skipped))
    print('painted=%d failed=%d  staged icon set now: %d PNGs' % (len(painted), len(failed), total_png))

    # canon-twin validation: the 3 released families are the item-key twins
    # of cutter_blade/arc_pike/breaker_maul (same mk1 models) - the new family
    # captures must be pixel-identical to the atlas-sliced canon PNGs.
    twins = {'kinetic_rim_caster': 'cutter_blade', 'seam_pinner': 'arc_pike',
             'hydraulic_anvil_clamp': 'breaker_maul'}
    for fam, twin in twins.items():
        fp = os.path.join(OUT, fam + '.png')
        tp = os.path.join(OUT, twin + '.png')
        if dry or not os.path.exists(fp):
            continue
        a = Image.open(fp).convert('RGBA')
        bimg = Image.open(tp).convert('RGBA')
        if a.size != bimg.size:
            print('  twin %-22s vs %-14s SIZE DIFF %s vs %s' % (fam, twin, a.size, bimg.size))
            continue
        pa, pb = a.load(), bimg.load()
        diff = sum(1 for y in range(a.size[1]) for x in range(a.size[0]) if pa[x, y] != pb[x, y])
        print('  twin %-22s vs %-14s %s (%d differing px)'
              % (fam, twin, 'IDENTICAL' if diff == 0 else 'DIFFERS', diff))

    if failed:
        sys.exit(1)

    sheet_arg = [a for a in sys.argv if a.startswith('--sheet=')]
    if sheet_arg:
        n = contact_sheet(sheet_arg[0].split('=', 1)[1])
        print('contact sheet: %d cells -> %s' % (n, sheet_arg[0].split('=', 1)[1]))


if __name__ == '__main__':
    main()
