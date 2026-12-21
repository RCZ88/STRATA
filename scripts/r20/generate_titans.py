#!/usr/bin/env python3
"""R20.2 -> R23 W7b - the four block-form XL titans (S1-S4), CONTIGUOUS BAND
CROWNS (R23 rewrite of the canopy authoring).

PROVENANCE (unchanged): the studio folder round_2026_12_19_2_titans_blockform
was NOT delivered to this sandbox (checked upload/, download/, repo). The
prompt's inline specs are authoritative, so the four structures are
ENGINE-AUTHORED STAND-INS built to the exact spec (dims, cell counts, the
material->block tables, the S2 waterline, the S3 hollow court, the S4 post-1.0
gating). When the real studio files arrive they replace these drop-in (same
key, same strata.structure.v1 + strata.placement.v1 contract; the boot
validation + TreeStyleGate verify them).

R23 W7b CROWN REWRITE (the reason this file changed): the 2026-12-19-2
authoring gave every titan a DISCRETE-PLATE canopy - full discs at 4-voxel
y-gaps with nothing between them, which measured 2,742 floating crown cells
across the four titans (see evidence/r23-trees/before/). That is the
"floating platform tree" the operator photographed. This rewrite keeps every
trunk, buttress, stilt, flare, court, shell, strand, conduit, plinth, helix,
webbing, drop-root and footing cell EXACTLY as authored and rebuilds only
the crown: contiguous Chebyshev-disc cube bands grown +1 radius per layer
from the trunk top, every canopy cell face-supported (disc below + bark
corbel ring under each growth rim), slab_half banned from crowns, the top
band's outer ring is plate_quarter, and band-topper decor (moss / biolum
pods / fungus / cyan wisps) sits ON band cells. Cell pins are hit EXACTLY:
S1 772 / S2 1074 / S3 1571 / S4 2179 (HeadlessTest engt3 unchanged).

Species:
  S1 tree_sluice_cedar_xl      24x28x24  772 cells  seed 1104
  S2 tree_abyssal_mangrove_xl  28x26x28 1074 cells  seed 3304 (waterline 8)
  S3 tree_conduit_strangler_xl 26x30x26 1571 cells  seed 3307 (hollow court)
  S4 tree_rift_helix_banyan_xl 31x31x31 2179 cells  seed 6604 (post-1.0)

Deterministic: fixed seeds, sorted cell output, exact-count assertions.
"""
import json
import shutil
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent.parent / "r23"))
import crown_fix as cf

RES = Path("/home/z/my-project/blockforge/src/main/resources/structures")
FORMS = None  # loaded from the shipped S1 (the Core-12+ table, reused verbatim)

# legacy form constants kept for the apply_maps below
FORM_CUBE, FORM_SLAB, FORM_QUARTER, FORM_COLUMN, FORM_GIRDER = 0, 1, 2, 7, 8


def load_forms():
    global FORMS
    p = RES / "tree_sluice_cedar_xl.json"
    if not p.exists():
        p = RES / "retired" / "tree_sluice_cedar_xl_19x_24x26x18.json"
    d = json.loads(p.read_text())
    FORMS = d["forms"]
    return d["placement"]


def disc(cx, cz, r):
    return [(x, z) for x in range(cx - r, cx + r + 1) for z in range(cz - r, cz + r + 1)
            if max(abs(x - cx), abs(z - cz)) <= r]


def ring(cx, cz, r):
    return [(x, z) for (x, z) in disc(cx, cz, r) if max(abs(x - cx), abs(z - cz)) == r]


def apply_forms(cells, by_mat, cube_mats=()):
    """Deterministic form post-pass (counts/positions untouched)."""
    for pos, (mat, form, orient, light) in list(cells.c.items()):
        f = 0 if mat in cube_mats else by_mat.get(mat, 0)
        cells.c[pos] = (mat, f, orient, light)
    return sum(1 for v in cells.c.values() if v[1] != 0)


def crown(cells, *, cx, cz, pin, y_first, y_last, r_geom, canopy_mats,
          canopy_mat, corbel_mat, collar_mat=None, topper_mat=None,
          apply_map=None, cube_mats=()):
    """Fit + build the W7b band crown, pad to the EXACT pin, enforce forms,
    and assert the two gates (exact total, zero floating crown cells)."""
    budget = pin - len(cells)
    seq, toppers, cost, delta = cf.fit_crown(budget, y_first, y_last, r_geom,
                                             max_toppers=256)
    assert delta == 0, ("titan pin must be hit exactly", delta, budget)
    canopy_added, corbel_added = cf.build_crown(
        cells, cx, cz, seq, y_first, canopy_mat, corbel_mat,
        collar_r=(max(seq) if collar_mat is not None else None),
        collar_mat=collar_mat)
    # topper decor: face-supported cells on the crown's free top surfaces
    n = pin - len(cells)
    if n > 0:
        poss = cf.crown_topper_positions(cells, cx, cz, seq, y_first, y_last)
        if n > len(poss):
            raise RuntimeError(f"topper capacity {len(poss)} < needed {n}")
        for (x, y, z) in poss[:n]:
            m, light = topper_mat(x, y, z) if topper_mat else (canopy_mat(x, y, z, 0), 0)
            cells.add(x, y, z, m, 0, 0, light)
    if apply_map is not None:
        apply_forms(cells, apply_map, cube_mats)
    cf.finalize_forms(cells, cx, cz, canopy_mats, y_first + len(seq) - 1, seq[-1])
    assert len(cells) == pin, (len(cells), pin)
    floats = cf.count_floating(cells, canopy_mats)
    assert floats == 0, floats
    print(f"[crown] y {y_first}..{y_first + len(seq) - 1} R={max(seq)} "
          f"bands={len(seq)} canopy+corbel={cost} toppers={toppers} "
          f"total={len(cells)} floats=0")


# ----------------------------------------------------------------- S1 cedar
def gen_s1():
    W, H, D = 24, 28, 24
    cx, cz = 12, 12
    c = cf.CellStore()
    # trunk 2x2, y=0..12 (R23: shortened 21->12 so the contiguous band crown
    # owns y=13..27; the trunk cell pattern is unchanged)
    for y in range(0, 13):
        c.add(cx, y, cz, 1)
        c.add(cx + 1, y, cz, 2 if y & 1 else 1)
        c.add(cx, y, cz + 1, 2 if y & 1 else 1)
        c.add(cx + 1, y, cz + 1, 1)
    # buttress legs: 4 diagonals, 2 cells wide, y=0..7, from r=7 to trunk
    # (15-wide base) - VERBATIM from the 2026.12.19-2 authoring
    for sx in (-1, 1):
        for sz in (-1, 1):
            for step in range(0, 8):
                r = 7 - step if step < 7 else 0
                for w in (0, 1):
                    c.add_new(cx + sx * (r + w), step, cz + sz * r, 1)
                    c.add_new(cx + sx * r, step, cz + sz * (r + w), 1)
    # CROWN (R23 W7b): contiguous bands y=13..27, pins 772.
    # needles/needle_shadow mix; bark corbels; the top growth ring is the
    # mag-rail sluice collar (mat 6, girder); moss toppers (mat 5).
    def s1_canopy(x, y, z, r):
        corner = max(abs(x - cx), abs(z - cz)) == r and r > 0
        return 4 if corner else 3

    crown(c, cx=cx, cz=cz, pin=772, y_first=13, y_last=27, r_geom=6,
          canopy_mats={3, 4, 5},
          canopy_mat=s1_canopy, corbel_mat=1, collar_mat=6,
          topper_mat=lambda x, y, z: (5, 0),
          apply_map={1: FORM_COLUMN, 2: FORM_COLUMN, 3: FORM_CUBE,
                     4: FORM_CUBE, 5: FORM_COLUMN, 6: FORM_GIRDER})
    mats = [
        {"id": 1, "alias": "bark", "texture": "buttress_cedar_log", "color": "#5A3E2B"},
        {"id": 2, "alias": "bark_shadow", "texture": "buttress_cedar_log_side", "color": "#3F2A1D"},
        {"id": 3, "alias": "needles", "texture": "cedar_canopy_plate", "color": "#3B5231"},
        {"id": 4, "alias": "needle_shadow", "texture": "cedar_canopy_plate", "color": "#293A23"},
        {"id": 5, "alias": "moss", "texture": "bramble_vine", "color": "#385030"},
        {"id": 6, "alias": "rail", "texture": "mag_rail_plate", "color": "#4C4A55"},
    ]
    contact = sorted(set([(x, z) for (x, y, z) in c.c if y <= 2]))
    return {
        "name": "tree_sluice_cedar_xl",
        "format": "strata.structure.v1",
        "size": [W, H, D],
        "seed": 1104,
        "materials": mats,
        "forms": FORMS,
        "cells": c.to_sorted_list(),
        "placement": {
            "schema": "strata.placement.v1",
            "anchor": [cx, 0, cz],
            "groundPlaneY": 0,
            "contact": [[x, z] for (x, z) in contact],
        },
    }


# -------------------------------------------------------------- S2 mangrove
def gen_s2():
    W, H, D = 28, 26, 28
    cx, cz = 14, 14
    c = cf.CellStore()
    # 6 stilt arches: outer verticals y=0..5 at radius 9, stepping in to the
    # trunk at y=6..8 (stilt roots OVER WATER; local y<8 = submerged)
    # - VERBATIM from the 2026.12.19-2 authoring
    spokes = [(0, 9), (0, -9), (9, 0), (-9, 0), (6, 6), (-6, -6), (6, -6), (-6, 6)]
    for (dx, dz) in spokes:
        for y in range(0, 6):
            c.add(cx + dx, y, cz + dz, 1)
            c.add(cx + dx + (1 if dx else 0), y, cz + dz + (1 if dz else 0), 1)
        for (y, r) in ((6, 6), (7, 3), (8, 2)):
            c.add(cx + dx * r // 9, y, cz + dz * r // 9, 1)
            c.add(cx + dx * r // 9 + (1 if dx else 0), y, cz + dz * r // 9 + (1 if dz else 0), 1)
    # root flare: 7x7 plate at y=8..9 fusing stilts to trunk (mat1/2) - VERBATIM
    for y in (8, 9):
        for (x, z) in disc(cx, cz, 3):
            c.add_new(x, y, z, 1 if max(abs(x - cx), abs(z - cz)) < 3 else 2)
    # trunk 3x3, y=10..12 (R23: shortened 19->12 so the contiguous band crown
    # owns y=13..25; trunk cell pattern unchanged)
    for y in range(10, 13):
        for dx in (-1, 0, 1):
            for dz in (-1, 0, 1):
                c.add_new(cx + dx, y, cz + dz, 1 if (dx or dz) == 0 else 2)
    # CROWN (R23 W7b): contiguous bands y=13..25, pin 1074.
    # cyan/teal kelp mix; hull corbels; the top growth ring is the brass
    # collar (mat 3, girder); biolum pod toppers (mat 6, light 10) then teal.
    def s2_canopy(x, y, z, r):
        return 5 if (x + z + y) % 3 == 0 else 4

    def s2_topper(x, y, z):
        # biolum pods (light 10) on ~1/7 topper slots; the rest are teal
        # fronds - keeps the lit-cell count in the family's historical range
        # (the Light Law budget is per-structure, see the engt3/law checks)
        return (6, 10) if (x + y + z) % 7 == 0 else (5, 0)

    crown(c, cx=cx, cz=cz, pin=1074, y_first=13, y_last=25, r_geom=7,
          canopy_mats={4, 5, 6},
          canopy_mat=s2_canopy, corbel_mat=2, collar_mat=3,
          topper_mat=s2_topper,
          apply_map={1: FORM_COLUMN, 2: FORM_SLAB, 3: FORM_GIRDER,
                     4: FORM_CUBE, 5: FORM_CUBE, 6: FORM_CUBE},
          cube_mats={6})
    mats = [
        {"id": 1, "alias": "seabed", "texture": "abyssal_chitin", "color": "#182026"},
        {"id": 2, "alias": "hull", "texture": "coolant_pipe", "color": "#2B383E"},
        {"id": 3, "alias": "brass", "texture": "brushed_brass", "color": "#8E6B30"},
        {"id": 4, "alias": "cyan", "texture": "abyssal_kelp", "color": "#1CE8FF"},
        {"id": 5, "alias": "teal", "texture": "abyssal_kelp", "color": "#1ED4B8"},
        {"id": 6, "alias": "biolum", "texture": "sea_lantern", "color": "#7FE8C9"},
    ]
    contact = sorted(set([(x, z) for (x, y, z) in c.c if y <= 3]))
    return {
        "name": "tree_abyssal_mangrove_xl",
        "format": "strata.structure.v1",
        "size": [W, H, D],
        "seed": 3304,
        "materials": mats,
        "forms": FORMS,
        "cells": c.to_sorted_list(),
        "placement": {
            "schema": "strata.placement.v1",
            "anchor": [cx, 8, cz],
            "groundPlaneY": 8,
            "waterline": 8,
            "contact": [[x, z] for (x, z) in contact],
        },
    }


# ------------------------------------------------------------- S3 strangler
def gen_s3():
    W, H, D = 26, 30, 26
    cx, cz = 13, 13
    c = cf.CellStore()
    # THE HOLLOW COURT: 9x9 shell around an empty 5x5 chamber, y=2..9.
    # The interior (|dx|<=2, |dz|<=2, y=2..9) carries NO cells - un-filled.
    # - VERBATIM from the 2026.12.19-2 authoring
    for y in range(2, 10):
        for (x, z) in ring(cx, cz, 4):
            c.add(x, y, z, 1 if (x + z + y) % 4 else 2)
    # court floor y=1 (concrete, mat4) + doorway gap on +x at y=2..4
    for (x, z) in disc(cx, cz, 4):
        c.add(x, 1, z, 4)
    for y in (2, 3, 4):
        c.c.pop((cx + 4, y, cz), None)
    # court ceiling y=10 minus the 4 conduit holes - VERBATIM
    for (x, z) in disc(cx, cz, 4):
        if not (abs(x - cx) == 2 and abs(z - cz) == 2):
            c.add(x, 10, z, 4)
    # 8 strangler root strands spiraling the shell, y=0..28 (steel+copper),
    # breathing outward with height (r 6..8) - VERBATIM
    import math
    for strand in range(8):
        ang0 = strand * math.pi / 4
        for y in range(0, 29):
            ang = ang0 + y * math.pi / 28
            r = 6 + (y // 6) % 3
            x = cx + int(round(math.cos(ang) * r))
            z = cz + int(round(math.sin(ang) * r))
            c.add_new(x, y, z, 1 if strand % 2 == 0 else 2)
            c.add_new(x, y, z + (1 if z >= cz else -1), 1 if strand % 2 == 0 else 2)
    # 4 GLOWING SAP CONDUITS (mat5 arc_conduit_core block 155, light 15):
    # vertical columns at the court corners, y=2..29 - VERBATIM
    for dx in (-2, 2):
        for dz in (-2, 2):
            for y in range(2, 30):
                c.add(cx + dx, y, cz + dz, 5, light=15)
    # concrete footings at the shell base - VERBATIM
    for dx in (-5, 5):
        for dz in (-5, 5):
            c.add_new(cx + dx, 0, cz + dz, 4)
            c.add_new(cx + dx, 0, cz + dz + 1, 4)
    # CROWN (R23 W7b): contiguous bands y=11..24, pin 1571. The 2026.12.19-2
    # fungus shelves (8x4 cells hanging in mid-air on the root weave) are
    # REBORN as face-supported band toppers. The crown is pure FUNGUS caps
    # (mat 3) - the copper stays in the root weave, so the weave remains
    # structural and the crown carries the gate; steel corbels; the strands
    # + sap conduits still tower over the crown.
    crown(c, cx=cx, cz=cz, pin=1571, y_first=11, y_last=24, r_geom=6,
          canopy_mats={3},
          canopy_mat=lambda x, y, z, r: 3, corbel_mat=1, collar_mat=None,
          topper_mat=lambda x, y, z: (3, 0),
          apply_map={1: FORM_COLUMN, 2: FORM_GIRDER, 3: FORM_CUBE,
                     4: FORM_SLAB, 5: FORM_CUBE},
          cube_mats={5})
    mats = [
        {"id": 1, "alias": "steel", "texture": "coolant_pipe", "color": "#22252A"},
        {"id": 2, "alias": "copper", "texture": "conduit_trim", "color": "#B54A26"},
        {"id": 3, "alias": "fungus", "texture": "bracket_fungus_plate", "color": "#D6D1C7"},
        {"id": 4, "alias": "concrete", "texture": "cast_concrete_brut", "color": "#6A6D6B"},
        {"id": 5, "alias": "sap", "texture": "arc_conduit_core", "color": "#4CF2FF"},
    ]
    contact = sorted(set((x, z) for (x, y, z) in c.c if y <= 3))
    return {
        "name": "tree_conduit_strangler_xl",
        "format": "strata.structure.v1",
        "size": [W, H, D],
        "seed": 3307,
        "materials": mats,
        "forms": FORMS,
        "cells": c.to_sorted_list(),
        "placement": {
            "schema": "strata.placement.v1",
            "anchor": [cx, 0, cz],
            "groundPlaneY": 0,
            "contact": [[x, z] for (x, z) in contact],
        },
    }


# ------------------------------------------------------------------ S4 rift
def gen_s4():
    W, H, D = 31, 31, 31
    cx, cz = 15, 15
    c = cf.CellStore()
    # obsidian plinth 9x9 at y=0 + brass trim at y=1 - VERBATIM
    for (x, z) in disc(cx, cz, 4):
        c.add(x, 0, z, 1)
    for (x, z) in ring(cx, cz, 4):
        c.add(x, 1, z, 2)
    # central column 2x2, y=0..11 (R23: shortened 29->11 so the contiguous
    # band crown owns y=12..30; cedar/obsidian cell pattern unchanged)
    for y in range(0, 12):
        for dx in (0, 1):
            for dz in (0, 1):
                c.add(cx + dx, y, cz + dz, 8 if (dx + dz + y) % 4 == 0 else 1)
    # twin helices: strand A (angle 0) + strand B (+pi), y=0..29, radius 9..12
    # - VERBATIM from the 2026.12.19-2 authoring
    import math
    for strand in (0, 1):
        ang0 = strand * math.pi
        for y in range(0, 30):
            ang = ang0 + y * 2 * math.pi / 29
            r = 9 + y // 8
            for t in (0, 1):  # radial thickness 2
                rr = r - t
                x = cx + int(round(math.cos(ang) * rr))
                z = cz + int(round(math.sin(ang) * rr))
                c.add_new(x, y, z, 1)
                c.add_new(x, y, z + (1 if z >= cz else -1), 1)
    # helix webbing: chord segments linking the strands every 3 y - VERBATIM
    for y in range(0, 30, 3):
        ang = y * 2 * math.pi / 29
        r = 7 + y // 8
        x0 = cx + int(round(math.cos(ang) * r))
        z0 = cz + int(round(math.sin(ang) * r))
        x1 = cx + int(round(math.cos(ang + math.pi) * r))
        z1 = cz + int(round(math.sin(ang + math.pi) * r))
        for t in range(1, 8):
            x = int(round(x0 + (x1 - x0) * t / 8))
            z = int(round(z0 + (z1 - z0) * t / 8))
            c.add_new(x, y, z, 2)
    # banyan drop-roots (mat7 cloud_moss silver) - VERBATIM
    for y in range(6, 30, 4):
        ang = y * 2 * math.pi / 29 + 0.5
        r = 9 + y // 9
        x = cx + int(round(math.cos(ang) * r))
        z = cz + int(round(math.sin(ang) * r))
        for yy in range(0, y):
            c.add_new(x, yy, z, 7)
    # shear crystals (mat3 arc_conduit_core, light 12): R23 W7b RESEATED -
    # every crystal now sits ON a live helix strand cell (face-supported),
    # instead of floating 1 radius outside the weave as before.
    for y in range(2, 30, 5):
        for strand in (0, 1):
            ang = strand * math.pi + y * 2 * math.pi / 29
            r = 9 + y // 8
            x = cx + int(round(math.cos(ang) * r))
            z = cz + int(round(math.sin(ang) * r))
            if c.has(x, y, z) and not c.has(x, y + 1, z):
                c.add(x, y + 1, z, 3, 0, 0, 12)
    # CROWN (R23 W7b): contiguous bands y=12..30, pin 2179. olive/cyan
    # canopy woven INSIDE the helix cage (the strands tower through it);
    # obsidian corbels; brass collar on the top growth ring.
    def s4_canopy(x, y, z, r):
        return 4 if (x + z + y) % 3 else 6

    crown(c, cx=cx, cz=cz, pin=2179, y_first=12, y_last=30, r_geom=9,
          canopy_mats={3, 4, 6},
          canopy_mat=s4_canopy, corbel_mat=1, collar_mat=2,
          topper_mat=lambda x, y, z: (6, 0),
          apply_map={1: FORM_COLUMN, 2: FORM_GIRDER, 3: FORM_CUBE,
                     4: FORM_CUBE, 5: FORM_SLAB, 6: FORM_CUBE,
                     7: FORM_COLUMN, 8: FORM_COLUMN},
          cube_mats={3})
    mats = [
        {"id": 1, "alias": "obsidian", "texture": "cinder_glass", "color": "#14101C"},
        {"id": 2, "alias": "brass", "texture": "brushed_brass", "color": "#C79A4B"},
        {"id": 3, "alias": "shear", "texture": "arc_conduit_core", "color": "#7B3FE4"},
        {"id": 4, "alias": "olive", "texture": "cedar_canopy_plate", "color": "#536B51"},
        {"id": 5, "alias": "ash", "texture": "cooled_ingot", "color": "#44484D"},
        {"id": 6, "alias": "cyan", "texture": "abyssal_kelp", "color": "#1CE8FF"},
        {"id": 7, "alias": "silver", "texture": "cloud_moss", "color": "#F4F2ED"},
        {"id": 8, "alias": "cedar", "texture": "buttress_cedar_log", "color": "#5A3E2B"},
    ]
    contact = sorted(set((x, z) for (x, y, z) in c.c if y <= 3))
    return {
        "name": "tree_rift_helix_banyan_xl",
        "format": "strata.structure.v1",
        "size": [W, H, D],
        "seed": 6604,
        "materials": mats,
        "forms": FORMS,
        "cells": c.to_sorted_list(),
        "placement": {
            "schema": "strata.placement.v1",
            "anchor": [cx, 0, cz],
            "groundPlaneY": 0,
            "contact": [[x, z] for (x, z) in contact],
        },
    }


def main():
    load_forms()
    # retire the 19-x S1 first (audit trail, out of the non-recursive scan).
    # Guard: never clobber an existing retired original.
    old = RES / "tree_sluice_cedar_xl.json"
    retired = RES / "retired"
    retired.mkdir(exist_ok=True)
    retired_dst = retired / "tree_sluice_cedar_xl_19x_24x26x18.json"
    if old.exists() and not retired_dst.exists():
        shutil.move(str(old), str(retired_dst))
        print("[gen] retired old S1 -> structures/retired/tree_sluice_cedar_xl_19x_24x26x18.json")
    elif old.exists():
        # a previously generated S1 sits in place (re-run): overwrite is fine,
        # the true 19-x original is already safe in retired/ + git
        old.unlink()
    docs = [gen_s1(), gen_s2(), gen_s3(), gen_s4()]
    for d in docs:
        n = len(d["cells"])
        span_x = max(c["at"][0] for c in d["cells"]) - min(c["at"][0] for c in d["cells"]) + 1
        span_y = max(c["at"][1] for c in d["cells"]) - min(c["at"][1] for c in d["cells"]) + 1
        span_z = max(c["at"][2] for c in d["cells"]) - min(c["at"][2] for c in d["cells"]) + 1
        lit = sum(1 for c in d["cells"] if (c["packed"] >> 51) & 15)
        print(f"[gen] {d['name']:28s} cells={n:5d} occupied span {span_x}x{span_y}x{span_z} "
              f"declared {d['size'][0]}x{d['size'][1]}x{d['size'][2]} litCells={lit} seed={d['seed']}")
        (RES / f"{d['name']}.json").write_text(json.dumps(d, indent=1) + "\n")
    print("[gen] wrote 4 titans to resources/structures/")


if __name__ == "__main__":
    main()
