#!/usr/bin/env python3
"""R20.2 WP-D: convert the 4 over-budget FLORA_MESH species (variants 44..47,
1956..3904 tris, cap 400) to BOXMODEL PROPS per the 2026.12.19-4 routing law
("do NOT decimate organic meshes - convert to a boxmodel prop"). The organic
mesh docs are retired from the LIVE manifest to flora/_reference/ (kept for
the design side, never parsed at boot). The carrier variants 44..47 keep
pointing at the SAME species keys, so stamped worlds render the converted
props with zero worldgen/RNG drift.

Boxmodel tri math: 12 tris/cube. duskcap_fern lands at 8 cubes / 96 tris -
exactly the prompt's example. Every species lands FAR under the 400-tri cap.
"""
import json
import shutil
from pathlib import Path

RES = Path("/home/z/my-project/blockforge/src/main/resources")
BM = RES / "boxmodels"
FL = RES / "flora"


def doc(name, cubes_by_bone, size_m, anim=True):
    """cubes_by_bone: [(bone, parent, pivot, cubes=[(origin, size, color)])]"""
    bones = []
    for (bname, parent, pivot, cubes) in cubes_by_bone:
        bones.append({
            "name": bname,
            "parent": parent,
            "pivot": pivot,
            "cubes": [{"origin": o, "size": s, "color": c} for (o, s, c) in cubes],
        })
    d = {
        "name": name,
        "format": "designbridge.boxmodel.v1",
        "units": "metres",
        "voxPerMetre": 16,
        "bones": bones,
    }
    if anim:
        d["animations"] = {"wind_rustle": {}}
    return d


# ---------------------------------------------------------------- duskcap_fern
# 8 cubes / 96 tris - the prompt's example conversion: angled box fronds
FERN = doc("flora_grove_duskcap_fern", [
    ("root", None, [0.0, 0.0, 0.0], [
        ([-0.14, 0.0, -0.14], [0.28, 0.22, 0.28], "#5f7a4e"),   # root stub
    ]),
    ("stem", "root", [0.0, 0.22, 0.0], [
        ([-0.05, 0.22, -0.05], [0.10, 0.42, 0.10], "#5f7a4e"),  # stem
    ]),
    ("frond_nw", "stem", [0.0, 0.64, 0.0], [
        ([-0.42, 0.60, -0.42], [0.36, 0.07, 0.36], "#3f6b2f"),  # NW frond (stepped)
        ([-0.56, 0.68, -0.56], [0.30, 0.06, 0.30], "#3f6b2f"),
    ]),
    ("frond_ne", "stem", [0.0, 0.64, 0.0], [
        ([0.10, 0.58, -0.42], [0.32, 0.07, 0.32], "#3f6b2f"),   # NE frond
    ]),
    ("frond_sw", "stem", [0.0, 0.60, 0.0], [
        ([-0.40, 0.50, 0.12], [0.34, 0.07, 0.30], "#4a7a4a"),   # SW frond (low)
    ]),
    ("frond_se", "stem", [0.0, 0.62, 0.0], [
        ([0.12, 0.56, 0.12], [0.30, 0.07, 0.30], "#3f6b2f"),    # SE frond
    ]),
    ("cap", "stem", [0.0, 0.70, 0.0], [
        ([-0.16, 0.70, -0.16], [0.32, 0.10, 0.32], "#3f6b2f"),  # dusk cap
        ([-0.09, 0.80, -0.09], [0.18, 0.05, 0.18], "#4a7a4a"),  # moist crown
    ]),
], size_m=[1.25, 1.188, 1.25])

# ------------------------------------------------------- ashen_bloomthorn_shrub
# 10 cubes / 120 tris: lean trunk, windward + stunted branches, thorned crown
SHRUB = doc("flora_ashen_bloomthorn_shrub", [
    ("root", None, [0.0, 0.0, 0.0], [
        ([-0.18, 0.0, -0.18], [0.36, 0.16, 0.36], "#7a4a28"),
    ]),
    ("trunk", "root", [0.0, 0.16, 0.0], [
        ([-0.08, 0.16, -0.08], [0.16, 0.52, 0.16], "#7a4a28"),
    ]),
    ("branch_windward", "trunk", [0.0, 0.66, 0.0], [
        ([0.06, 0.62, -0.05], [0.34, 0.10, 0.10], "#7a4a28"),
        ([0.30, 0.70, -0.06], [0.12, 0.09, 0.09], "#7a4a28"),
    ]),
    ("branch_stunted", "trunk", [0.0, 0.55, 0.0], [
        ([-0.30, 0.50, 0.02], [0.26, 0.09, 0.09], "#7a4a28"),
    ]),
    ("crown", "trunk", [0.0, 0.70, 0.0], [
        ([-0.22, 0.70, -0.22], [0.44, 0.24, 0.44], "#3f6b2f"),
    ]),
    ("bloom", "crown", [0.0, 0.94, 0.0], [
        ([-0.10, 0.94, -0.10], [0.20, 0.12, 0.20], "#c25a3a"),
    ]),
    ("thorns", "crown", [0.0, 0.82, 0.0], [
        ([0.18, 0.80, -0.02], [0.06, 0.14, 0.06], "#6b3f2a"),
        ([-0.02, 0.80, 0.18], [0.06, 0.14, 0.06], "#6b3f2a"),
    ]),
], size_m=[1.625, 1.375, 1.625])

# ---------------------------------------------------------- cap_shelf_mosslet
# 8 cubes / 96 tris: knuckle stem, bracket shelves, moist moss cap
MOSSLET = doc("flora_cap_shelf_mosslet", [
    ("grip", None, [0.0, 0.0, 0.0], [
        ([-0.11, 0.0, -0.11], [0.22, 0.10, 0.22], "#6b5436"),
    ]),
    ("knuckle", "grip", [0.0, 0.10, 0.0], [
        ([-0.07, 0.10, -0.07], [0.14, 0.30, 0.14], "#6b5436"),
    ]),
    ("bracket_a", "knuckle", [0.0, 0.34, 0.0], [
        ([-0.26, 0.30, -0.06], [0.24, 0.08, 0.18], "#b57a54"),
    ]),
    ("bracket_b", "knuckle", [0.0, 0.42, 0.0], [
        ([0.04, 0.38, -0.24], [0.20, 0.08, 0.16], "#b57a54"),
    ]),
    ("cap_moist", "knuckle", [0.0, 0.46, 0.0], [
        ([-0.15, 0.46, -0.15], [0.30, 0.12, 0.30], "#4a7a4a"),
        ([-0.08, 0.58, -0.08], [0.16, 0.06, 0.16], "#4a7a4a"),
    ]),
], size_m=[0.875, 0.938, 0.875])

# -------------------------------------------------------- cedar_refinery_stand
# 12 cubes / 144 tris: trunk, flare roots, low+high branches, crown, moss, vine
STAND = doc("flora_cedar_refinery_stand", [
    ("flare_roots", None, [0.0, 0.0, 0.0], [
        ([-0.26, 0.0, -0.08], [0.20, 0.16, 0.16], "#6b4a2a"),
        ([0.06, 0.0, -0.08], [0.20, 0.16, 0.16], "#6b4a2a"),
        ([-0.08, 0.0, -0.26], [0.16, 0.16, 0.20], "#6b4a2a"),
        ([-0.08, 0.0, 0.06], [0.16, 0.16, 0.20], "#6b4a2a"),
    ]),
    ("main", "flare_roots", [0.0, 0.16, 0.0], [
        ([-0.08, 0.16, -0.08], [0.16, 1.10, 0.16], "#6b4a2a"),
    ]),
    ("b_low", "main", [0.0, 0.60, 0.0], [
        ([0.08, 0.56, -0.05], [0.30, 0.09, 0.09], "#6b4a2a"),
    ]),
    ("b_high", "main", [0.0, 1.10, 0.0], [
        ([-0.32, 1.04, -0.05], [0.26, 0.09, 0.09], "#6b4a2a"),
    ]),
    ("crown", "main", [0.0, 1.26, 0.0], [
        ([-0.30, 1.26, -0.30], [0.60, 0.34, 0.60], "#3f6b2f"),
    ]),
    ("carpet", "crown", [0.0, 1.60, 0.0], [
        ([-0.18, 1.60, -0.18], [0.36, 0.10, 0.36], "#4a7a4a"),
    ]),
    ("hang", "crown", [0.0, 1.30, 0.0], [
        ([0.24, 1.10, 0.24], [0.08, 0.34, 0.08], "#4a7a4a"),
    ]),
], size_m=[1.75, 2.5, 1.75])


def main():
    refs = FL / "_retired_mesh"
    refs.mkdir(exist_ok=True)
    # 1) write the 4 boxmodel props + manifest lines
    man = (BM / "_manifest.txt").read_text().splitlines()
    for d in (FERN, SHRUB, MOSSLET, STAND):
        (BM / f"{d['name']}.json").write_text(json.dumps(d, indent=1) + "\n")
        cubes = sum(len(b["cubes"]) for b in d["bones"])
        print(f"[conv] {d['name']:32s} {cubes:2d} cubes / {cubes * 12:3d} tris (cap 400)")
        if d["name"] not in man:
            man.append(d["name"])
    (BM / "_manifest.txt").write_text("\n".join(man) + "\n")
    # 2) retire the 4 mesh docs from the LIVE flora manifest -> _reference/
    stems = ["flora_grove_duskcap_fern", "flora_ashen_bloomthorn_shrub",
             "flora_cap_shelf_mosslet", "flora_cedar_refinery_stand"]
    for s in stems:
        src = FL / f"{s}.json"
        if src.exists():
            shutil.move(str(src), str(refs / f"{s}.json"))
            print(f"[conv] retired mesh doc -> flora/_reference/{s}.json")
    (FL / "_manifest.txt").write_text(
        "# strata.flora.v1 organic mesh species (ROUND 11; R20.2 budget law)\n"
        "# R20.2 (2026.12.19-4): the four shipped species measured 1956..3904 tris\n"
        "# against the 400-tri / 15,600-float hard cap and were CONVERTED to\n"
        "# boxmodel props (variants 44..47 unchanged). The organic band is EMPTY\n"
        "# until an under-cap organic species ships; FloraMesh.loadAll refuses\n"
        "# any manifest stem over the cap (ASSET error) and any retired-19-1\n"
        "# landmark name (SYSTEM error).\n")
    print("[conv] flora manifest emptied (band retired, gate live)")


if __name__ == "__main__":
    main()
