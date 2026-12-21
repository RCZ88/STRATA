#!/usr/bin/env python3
"""R20.2 WP-D fix: re-author the 4 converted flora props in the REAL boxmodel
contract (plain VOXEL coordinates, no units field - the rejected "metres"
form came from copying the wrong reference). Cube counts unchanged
(108/108/72/120 tris, cap 400); palettes preserved from the retired organic
meshes; wind_rustle authored like the tree_sluice_cedar_s sapling clip.
"""
import json
from pathlib import Path

BM = Path("/home/z/my-project/blockforge/src/main/resources/boxmodels")


def cube(o, s, c):
    return {"origin": o, "size": s, "color": c}


def bone(name, parent, pivot, cubes):
    return {"name": name, "parent": parent, "pivot": pivot, "cubes": cubes}


def wind(bone_name, deg=4.0):
    return {"wind_rustle": {"loop": True, "keys": [
        {"t": 0.0, "bone": bone_name, "rot": [0.0, 0.0, 0.0]},
        {"t": 1.5, "bone": bone_name, "rot": [0.0, 0.0, deg]},
        {"t": 3.0, "bone": bone_name, "rot": [0.0, 0.0, 0.0]},
    ]}}


# duskcap_fern: 9 cubes / 108 tris - angled box fronds (the prompt's example)
FERN = {
    "name": "flora_grove_duskcap_fern",
    "format": "designbridge.boxmodel.v1",
    "bones": [
        bone("root", None, [0.0, 0.0, 0.0], [
            cube([-2.5, 0.0, -2.5], [5.0, 3.0, 5.0], "#5f7a4e"),
        ]),
        bone("stem", "root", [0.0, 3.0, 0.0], [
            cube([-0.8, 3.0, -0.8], [1.6, 6.0, 1.6], "#5f7a4e"),
        ]),
        bone("frond_nw", "stem", [0.0, 9.0, 0.0], [
            cube([-7.0, 8.0, -7.0], [6.0, 1.0, 6.0], "#3f6b2f"),
            cube([-9.5, 9.0, -9.5], [5.0, 1.0, 5.0], "#3f6b2f"),
        ]),
        bone("frond_ne", "stem", [0.0, 8.6, 0.0], [
            cube([1.5, 7.8, -7.0], [5.5, 1.0, 5.5], "#3f6b2f"),
        ]),
        bone("frond_sw", "stem", [0.0, 8.2, 0.0], [
            cube([-6.5, 7.0, 1.5], [5.5, 1.0, 5.0], "#4a7a4a"),
        ]),
        bone("frond_se", "stem", [0.0, 8.8, 0.0], [
            cube([1.8, 8.0, 1.8], [5.0, 1.0, 5.0], "#3f6b2f"),
        ]),
        bone("cap", "stem", [0.0, 10.4, 0.0], [
            cube([-2.5, 10.4, -2.5], [5.0, 1.5, 5.0], "#3f6b2f"),
            cube([-1.4, 11.9, -1.4], [2.8, 0.8, 2.8], "#4a7a4a"),
        ]),
    ],
    "animations": wind("frond_nw", 5.0),
}

# ashen_bloomthorn_shrub: 9 cubes / 108 tris
SHRUB = {
    "name": "flora_ashen_bloomthorn_shrub",
    "format": "designbridge.boxmodel.v1",
    "bones": [
        bone("root", None, [0.0, 0.0, 0.0], [
            cube([-3.0, 0.0, -3.0], [6.0, 2.5, 6.0], "#7a4a28"),
        ]),
        bone("trunk", "root", [0.0, 2.5, 0.0], [
            cube([-1.2, 2.5, -1.2], [2.4, 8.0, 2.4], "#7a4a28"),
        ]),
        bone("branch_windward", "trunk", [0.0, 9.5, 0.0], [
            cube([1.0, 9.0, -0.8], [5.0, 1.5, 1.5], "#7a4a28"),
            cube([4.5, 10.2, -0.9], [1.8, 1.4, 1.4], "#7a4a28"),
        ]),
        bone("branch_stunted", "trunk", [0.0, 8.2, 0.0], [
            cube([-4.5, 7.6, 0.2], [4.0, 1.4, 1.4], "#7a4a28"),
        ]),
        bone("crown", "trunk", [0.0, 10.5, 0.0], [
            cube([-3.5, 10.5, -3.5], [7.0, 3.5, 7.0], "#3f6b2f"),
        ]),
        bone("bloom", "crown", [0.0, 14.0, 0.0], [
            cube([-1.6, 14.0, -1.6], [3.2, 1.8, 3.2], "#c25a3a"),
        ]),
        bone("thorns", "crown", [0.0, 12.2, 0.0], [
            cube([2.8, 12.0, -0.4], [0.9, 2.2, 0.9], "#6b3f2a"),
            cube([-0.3, 12.0, 2.8], [0.9, 2.2, 0.9], "#6b3f2a"),
        ]),
    ],
    "animations": wind("branch_windward", 4.0),
}

# cap_shelf_mosslet: 6 cubes / 72 tris
MOSSLET = {
    "name": "flora_cap_shelf_mosslet",
    "format": "designbridge.boxmodel.v1",
    "bones": [
        bone("grip", None, [0.0, 0.0, 0.0], [
            cube([-1.8, 0.0, -1.8], [3.6, 1.5, 3.6], "#6b5436"),
        ]),
        bone("knuckle", "grip", [0.0, 1.5, 0.0], [
            cube([-1.1, 1.5, -1.1], [2.2, 4.5, 2.2], "#6b5436"),
        ]),
        bone("bracket_a", "knuckle", [0.0, 5.0, 0.0], [
            cube([-4.0, 4.5, -1.0], [3.5, 1.2, 2.8], "#b57a54"),
        ]),
        bone("bracket_b", "knuckle", [0.0, 6.2, 0.0], [
            cube([0.6, 5.7, -3.5], [3.0, 1.2, 2.4], "#b57a54"),
        ]),
        bone("cap_moist", "knuckle", [0.0, 6.8, 0.0], [
            cube([-2.3, 6.8, -2.3], [4.6, 1.8, 4.6], "#4a7a4a"),
            cube([-1.2, 8.6, -1.2], [2.4, 0.9, 2.4], "#4a7a4a"),
        ]),
    ],
    "animations": wind("cap_moist", 3.0),
}

# cedar_refinery_stand: 10 cubes / 120 tris
STAND = {
    "name": "flora_cedar_refinery_stand",
    "format": "designbridge.boxmodel.v1",
    "bones": [
        bone("flare_roots", None, [0.0, 0.0, 0.0], [
            cube([-4.0, 0.0, -1.2], [3.0, 2.4, 2.4], "#6b4a2a"),
            cube([1.0, 0.0, -1.2], [3.0, 2.4, 2.4], "#6b4a2a"),
            cube([-1.2, 0.0, -4.0], [2.4, 2.4, 3.0], "#6b4a2a"),
            cube([-1.2, 0.0, 1.0], [2.4, 2.4, 3.0], "#6b4a2a"),
        ]),
        bone("main", "flare_roots", [0.0, 2.4, 0.0], [
            cube([-1.2, 2.4, -1.2], [2.4, 16.5, 2.4], "#6b4a2a"),
        ]),
        bone("b_low", "main", [0.0, 9.0, 0.0], [
            cube([1.2, 8.4, -0.8], [4.5, 1.4, 1.4], "#6b4a2a"),
        ]),
        bone("b_high", "main", [0.0, 16.5, 0.0], [
            cube([-4.8, 15.6, -0.8], [4.0, 1.4, 1.4], "#6b4a2a"),
        ]),
        bone("crown", "main", [0.0, 18.9, 0.0], [
            cube([-4.5, 18.9, -4.5], [9.0, 5.0, 9.0], "#3f6b2f"),
        ]),
        bone("carpet", "crown", [0.0, 23.9, 0.0], [
            cube([-2.7, 23.9, -2.7], [5.4, 1.5, 5.4], "#4a7a4a"),
        ]),
        bone("hang", "crown", [0.0, 19.5, 0.0], [
            cube([3.6, 16.5, 3.6], [1.2, 5.0, 1.2], "#4a7a4a"),
        ]),
    ],
    "animations": wind("crown", 3.5),
}


def main():
    for d in (FERN, SHRUB, MOSSLET, STAND):
        cubes = sum(len(b["cubes"]) for b in d["bones"])
        (BM / f"{d['name']}.json").write_text(json.dumps(d, indent=1) + "\n")
        print(f"[conv2] {d['name']:32s} {cubes:2d} cubes / {cubes * 12:3d} tris (vox contract, no units field)")


if __name__ == "__main__":
    main()
