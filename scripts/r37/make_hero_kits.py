#!/usr/bin/env python3
"""
R37 HERO KIT GENERATOR - the operator's strata_hero_kits_final bundle.

The uploaded studio manifest names the hero roster (3 operatives + 3
signature weapons + 9 texture revisions); the raw studio .repo files are
operator-local, so this generator authors the kits IN the engine's canon
boxmodel format - the exact grammar every shipped rig uses
(vanguard_base_rig / vein_walker), so the AnimRuntime retarget + the
character-select UI + the armor-anchor rules all work unchanged:

  core_knight        - the plate knight (ck_plate_light/mid/dark ladder)
                       signature weapon: the SHATTER CLAYMORE (integral)
  horizon_vane       - the surveyor operative (vane_slate/alabaster/leather)
                       signature weapon: the SOLARC HALBERD (integral)
  vein_walker_v9     - the v9 deep-seam refit of the v5 miner
                       (vw_slag/bronze/canvas) - keeps the proven v5
                       bone/clip grammar, restyled + bronze plating
  wpn_shatter_claymore_v3 / wpn_solarc_halberd_v4 / wpn_veinbore_lance_v3
                     - the standalone signature-weapon models (the TP
                       held-item lane + any future weapon binding)

Deterministic: same input JSONs -> same output bytes (sorted keys, stable
float formatting). Re-run any time; the outputs are committed.
"""
import json
import copy
import os

ROOT = os.path.join(os.path.dirname(__file__), "..", "..")
BOX = os.path.join(ROOT, "src", "main", "resources", "boxmodels")


def load(name):
    with open(os.path.join(BOX, name + ".json")) as f:
        return json.load(f)


def save(name, doc):
    path = os.path.join(BOX, name + ".json")
    with open(path, "w") as f:
        json.dump(doc, f, indent=1, sort_keys=False)
        f.write("\n")
    print("wrote", path, os.path.getsize(path), "bytes")


def cube(origin, size, color):
    return {"origin": [float(v) for v in origin], "size": [float(v) for v in size], "color": color}


# ===========================================================================
# 1. CORE KNIGHT - the plate operative (ck_plate_light / mid / dark ladder)
# ===========================================================================
def build_core_knight():
    van = load("vanguard_base_rig")
    doc = {
        "name": "core_knight",
        "format": "designbridge.boxmodel.v1",
        "units": "vox",
        "voxPerMetre": 16,
        "bones": [],
        "animations": copy.deepcopy(van["animations"]),   # the 27-clip grammar
        "sockets": copy.deepcopy(van["sockets"]),          # grip_r/grip_l/... verbatim
        "fx": copy.deepcopy(van["fx"]),
    }
    # the knight retint: steel trails read bright-plate, sparks stay ember
    doc["fx"]["cutter_trail"] = dict(doc["fx"]["cutter_trail"], color="#eae6df", color2="#ffb830")
    doc["fx"]["parry_flash"] = dict(doc["fx"]["parry_flash"], color="#eae6df")

    L, M, D = "#eae6df", "#8c8982", "#22252a"   # ck_plate light / mid / dark
    EMB, BRASS, CLOTH = "#ffb830", "#c79a4b", "#b3452e"

    bones = []
    bones.append({"name": "body", "parent": None, "pivot": [0, 0, 0], "cubes": [
        cube([-4, 12, -3], [8, 4, 6], D),                 # faulds
        cube([-4.5, 15.8, -3.5], [9, 4.4, 7], M),         # cuirass waist
        cube([-4.7, 15.6, -3.7], [9.4, 1.6, 7.4], BRASS), # the sword belt
        cube([-3, 11.4, -3.4], [6, 2, 1], CLOTH),          # tabard front tail
        cube([-2.9, 11.4, 2.6], [6, 2.2, 1.2], D),        # back skirt
    ]})
    bones.append({"name": "chest", "parent": "body", "pivot": [0, 20, 0], "cubes": [
        cube([-5.5, 20, -4], [11, 6.4, 8], M),            # the breastplate
        cube([-5.2, 20.2, -4.4], [10.4, 3, 0.8], L),      # polished chest band
        cube([-1.6, 20.6, -5], [3.2, 3.6, 1.2], D),       # the core housing
        cube([-0.9, 21.2, -5.4], [1.8, 2.2, 0.8], EMB),   # THE EMBER CORE
        cube([-4.4, 21.6, -4.8], [8.8, 2.6, 1], L),       # gorget
        cube([-5.9, 22.4, -2.2], [1, 3, 1.4], BRASS),      # hinge L
        cube([4.9, 22.4, -2.2], [1, 3, 1.4], BRASS),       # hinge R
    ]})
    bones.append({"name": "pack", "parent": "chest", "pivot": [0, 23, 4], "cubes": [
        cube([-3, 20.5, 4], [6, 5, 1.6], D),               # backplate
        cube([-2.4, 20.8, 5.4], [4.8, 3.6, 0.6], L),       # polished backplate panel
        cube([-3.2, 25.2, 3.8], [6.4, 0.8, 1.8], BRASS),   # mantle rail
    ]})
    bones.append({"name": "head", "parent": "chest", "pivot": [0, 26, 0], "cubes": [
        cube([-3.5, 26, -3.5], [7, 6, 7], M),              # the great helm
        cube([-3.7, 26.2, -4.7], [7.4, 2.2, 1.4], L),     # brow reinforce
        cube([-3, 28.6, -4.9], [6, 0.7, 0.9], D),          # the visor slit
        cube([-0.4, 31.8, -1], [0.8, 2.4, 2], L),          # crest fin
        cube([-3.6, 24.4, -2.4], [7.2, 1.6, 5.4], L),      # gorget collar
        cube([-1.1, 28.4, -4.8], [2.2, 1, 0.6], EMB),      # visor ember glow
    ]})
    # the left arm - pauldron + rerebrace + gauntlet
    bones.append({"name": "arm_l", "parent": "chest", "pivot": [6, 24, 0], "cubes": [
        cube([4.8, 19.6, -2.6], [3.6, 3.2, 5.2], L),       # THE PAULDRON
        cube([5.0, 17.6, -2.0], [2.6, 3, 4], M),
        cube([5.4, 19.4, -2.9], [1.8, 2.4, 0.8], BRASS),
    ]})
    bones.append({"name": "forearm_l", "parent": "arm_l", "pivot": [6, 18, 0], "cubes": [
        cube([5.0, 12, -2.0], [2.6, 6, 4.2], M),           # the cannon brace
        cube([4.9, 12.4, -2.3], [2.8, 2.4, 4.6], L),       # brace polish
        cube([5.2, 14.6, -2.6], [2.0, 3, 0.8], BRASS),
    ]})
    bones.append({"name": "hand_l", "parent": "forearm_l", "pivot": [6, 12, 0], "cubes": [
        cube([5.0, 9.0, -1.6], [2.6, 3.4, 3.2], D),        # the gauntlet
        cube([5.1, 10.2, -2.4], [2.4, 1.2, 0.8], L),
        cube([5.3, 8.8, -1.9], [2.2, 1, 0.6], BRASS),
    ]})
    # the right arm - mirrors + carries the integral SHATTER CLAYMORE
    bones.append({"name": "arm_r", "parent": "chest", "pivot": [-6, 24, 0], "cubes": [
        cube([-8.4, 19.6, -2.6], [3.6, 3.2, 5.2], L),      # THE PAULDRON
        cube([-7.6, 17.6, -2.0], [2.6, 3, 4], M),
        cube([-7.2, 19.4, -2.9], [1.8, 2.4, 0.8], BRASS),
    ]})
    bones.append({"name": "forearm_r", "parent": "arm_r", "pivot": [-6, 18, 0], "cubes": [
        cube([-7.6, 12, -2.0], [2.6, 6, 4.2], M),
        cube([-7.7, 12.4, -2.3], [2.8, 2.4, 4.6], L),
        cube([-7.2, 14.6, -2.6], [2.0, 3, 0.8], BRASS),
    ]})
    bones.append({"name": "hand_r", "parent": "forearm_r", "pivot": [-6, 12, 0], "cubes": [
        cube([-7.6, 9.0, -1.6], [2.6, 3.4, 3.2], D),       # the gauntlet
        cube([-7.5, 10.2, -2.4], [2.4, 1.2, 0.8], L),
        cube([-7.5, 8.8, -1.9], [2.2, 1, 0.6], BRASS),
        # THE SHATTER CLAYMORE (integral - held at grip_r, blade up-forward):
        cube([-7.2, 9.6, -2.2], [1.6, 1.6, 1.6], BRASS),   # the grip
        cube([-7.4, 10.8, -3.0], [2.0, 1.2, 1.2], EMB),     # the pommel ember
        cube([-7.9, 11.4, -3.6], [3.0, 1.0, 2.4], L),      # the crossguard
        cube([-7.0, 12.2, -2.9], [1.2, 14, 1.6], M),       # THE BLADE
        cube([-6.7, 13.4, -2.7], [0.5, 11, 0.5], "#32e6ff"),  # the shatter crystal line
        cube([-7.0, 26.0, -2.9], [1.2, 1.6, 1.6], L),      # the blade tip
    ]})
    # the legs - poleyn + greave + sabaton
    bones.append({"name": "leg_l", "parent": "body", "pivot": [3, 12, 0], "cubes": [
        cube([1.4, 6.2, -2.6], [3.2, 6, 5.2], M),
        cube([1.6, 10.2, -3.0], [2.8, 2, 1.6], L),          # the poleyn (knee cop)
        cube([1.8, 6.4, -3.1], [2.4, 3.4, 0.8], BRASS),
    ]})
    bones.append({"name": "shin_l", "parent": "leg_l", "pivot": [3, 6, 0], "cubes": [
        cube([1.8, 2.0, -2.2], [2.4, 4, 4.4], L),            # the polished greave
        cube([1.6, 0.0, -3.4], [2.8, 2.6, 6.0], M),          # the sabaton
        cube([2.0, 1.6, -3.8], [2.0, 1, 0.6], BRASS),
        cube([1.9, 5.0, -3.0], [2.2, 1.6, 0.9], D),
    ]})
    bones.append({"name": "leg_r", "parent": "body", "pivot": [-3, 12, 0], "cubes": [
        cube([-4.6, 6.2, -2.6], [3.2, 6, 5.2], M),
        cube([-4.4, 10.2, -3.0], [2.8, 2, 1.6], L),
        cube([-4.2, 6.4, -3.1], [2.4, 3.4, 0.8], BRASS),
    ]})
    bones.append({"name": "shin_r", "parent": "leg_r", "pivot": [-3, 6, 0], "cubes": [
        cube([-4.2, 2.0, -2.2], [2.4, 4, 4.4], L),
        cube([-4.4, 0.0, -3.4], [2.8, 2.6, 6.0], M),
        cube([-4.0, 1.6, -3.8], [2.0, 1, 0.6], BRASS),
        cube([-4.1, 5.0, -3.0], [2.2, 1.6, 0.9], D),
    ]})
    doc["bones"] = bones
    save("core_knight", doc)


# ===========================================================================
# 2. HORIZON VANE - the surveyor operative (slate / alabaster / leather)
# ===========================================================================
def build_horizon_vane():
    van = load("vanguard_base_rig")
    doc = {
        "name": "horizon_vane",
        "format": "designbridge.boxmodel.v1",
        "units": "vox",
        "voxPerMetre": 16,
        "bones": [],
        "animations": copy.deepcopy(van["animations"]),
        "sockets": copy.deepcopy(van["sockets"]),
        "fx": copy.deepcopy(van["fx"]),
    }
    # the vane retint: cool-slate trails, optic sparks
    doc["fx"]["cutter_trail"] = dict(doc["fx"]["cutter_trail"], color="#e8e4da", color2="#41e0ff")
    doc["fx"]["pike_spark"] = dict(doc["fx"]["pike_spark"], color="#41e0ff", color2="#e8e4da")

    SLATE, ALAB, LEATH = "#5d666f", "#e8e4da", "#8a6a42"
    OPTIC, BRASS, DARK = "#41e0ff", "#c79a4b", "#22252a"

    bones = []
    bones.append({"name": "body", "parent": None, "pivot": [0, 0, 0], "cubes": [
        cube([-4, 12, -3], [8, 4, 6], DARK),
        cube([-4.4, 15.6, -3.4], [8.8, 4.2, 6.8], SLATE),
        cube([-3, 15.8, -3.9], [6, 3, 0.6], LEATH),         # the harness belt
        cube([-3, 11.2, -2.6], [6, 2.4, 2.2], ALAB),        # the survey apron
    ]})
    bones.append({"name": "chest", "parent": "body", "pivot": [0, 20, 0], "cubes": [
        cube([-5, 20, -3.6], [10, 6, 7.2], SLATE),          # the field coat
        cube([-4.6, 20.4, -4.6], [9.2, 4.4, 1.4], ALAB),   # the alabaster chest plate
        cube([-3.2, 21.0, -5.0], [1.2, 3.2, 0.8], BRASS),   # strap L
        cube([2.0, 21.0, -5.0], [1.2, 3.2, 0.8], BRASS),    # strap R
        cube([-1.4, 22.2, -5.2], [2.8, 2.0, 0.8], OPTIC),   # the surveyor lens
        cube([-2, 25.4, -3], [4, 1.4, 2.4], LEATH),          # the collar
    ]})
    bones.append({"name": "pack", "parent": "chest", "pivot": [0, 23, 4], "cubes": [
        cube([-3, 20.5, 4], [6, 5.4, 1.8], LEATH),          # the field pack
        # THE VANE - the horizon fin that names the operative:
        cube([-0.5, 20.8, 5.6], [1.0, 9.0, 0.8], SLATE),    # the fin mast
        cube([-2.8, 24.2, 5.4], [5.6, 3.0, 0.6], ALAB),     # the vane blade
        cube([-3.0, 25.0, 5.3], [6.0, 0.8, 0.8], BRASS),    # the vane trim
        cube([-0.8, 27.0, 5.2], [1.6, 1.6, 1.2], OPTIC),    # the beacon lens
        cube([-3.2, 20.2, 3.9], [6.4, 0.8, 1.4], DARK),     # pack rail
    ]})
    bones.append({"name": "head", "parent": "chest", "pivot": [0, 26, 0], "cubes": [
        cube([-3.4, 26, -3.4], [6.8, 6, 6.8], SLATE),      # the hood
        cube([-3.6, 26.4, -4.6], [7.2, 4, 1.6], ALAB),     # the face plate
        cube([-2.6, 28.0, -5.0], [1.6, 1.6, 0.8], OPTIC),   # THE MONOCLE
        cube([-3.2, 31.2, -2.6], [6.4, 1.2, 3.6], LEATH),  # the brim
        cube([-0.6, 32.0, -1.2], [1.2, 1.6, 2.0], BRASS),   # the crest stud
    ]})
    bones.append({"name": "arm_l", "parent": "chest", "pivot": [6, 24, 0], "cubes": [
        cube([4.9, 18.6, -2.2], [2.6, 5.4, 4.4], SLATE),
        cube([5.3, 21.6, -2.6], [1.8, 2.4, 3.4], LEATH),    # the shoulder wrap
        cube([5.2, 19.2, -2.7], [2.2, 2.0, 0.8], ALAB),
    ]})
    bones.append({"name": "forearm_l", "parent": "arm_l", "pivot": [6, 18, 0], "cubes": [
        cube([5.0, 12, -2.0], [2.4, 6, 4.0], LEATH),
        cube([5.1, 13.6, -2.4], [2.2, 1.8, 0.7], BRASS),    # the cinch
        cube([5.0, 12.2, -2.3], [2.5, 2.2, 4.4], SLATE),
    ]})
    bones.append({"name": "hand_l", "parent": "forearm_l", "pivot": [6, 12, 0], "cubes": [
        cube([5.0, 9.0, -1.5], [2.4, 3.4, 3.0], LEATH),
        cube([5.1, 10.0, -2.3], [1.2, 1.5, 0.8], BRASS),
        cube([5.3, 8.6, -1.7], [1.8, 1.2, 2.4], ALAB),       # the glove plate
    ]})
    bones.append({"name": "arm_r", "parent": "chest", "pivot": [-6, 24, 0], "cubes": [
        cube([-7.5, 18.6, -2.2], [2.6, 5.4, 4.4], SLATE),
        cube([-7.1, 21.6, -2.6], [1.8, 2.4, 3.4], LEATH),
        cube([-7.4, 19.2, -2.7], [2.2, 2.0, 0.8], ALAB),
    ]})
    bones.append({"name": "forearm_r", "parent": "arm_r", "pivot": [-6, 18, 0], "cubes": [
        cube([-7.4, 12, -2.0], [2.4, 6, 4.0], LEATH),
        cube([-7.3, 13.6, -2.4], [2.2, 1.8, 0.7], BRASS),
        cube([-7.5, 12.2, -2.3], [2.5, 2.2, 4.4], SLATE),
    ]})
    bones.append({"name": "hand_r", "parent": "forearm_r", "pivot": [-6, 12, 0], "cubes": [
        cube([-7.4, 9.0, -1.5], [2.4, 3.4, 3.0], LEATH),
        cube([-6.3, 10.0, -2.3], [1.2, 1.5, 0.8], BRASS),
        cube([-7.3, 8.6, -1.7], [1.8, 1.2, 2.4], ALAB),
        # THE SOLARC HALBERD (integral, haft down through the grip):
        cube([-7.2, 9.4, -2.0], [1.2, 1.2, 1.2], BRASS),     # the grip wrap
        cube([-7.1, 11.0, -2.3], [1.0, 22, 1.4], LEATH),     # THE HAFT
        cube([-8.4, 27.0, -3.2], [3.6, 5.0, 2.6], ALAB),    # the axe head
        cube([-6.4, 30.0, -2.8], [1.2, 3.6, 1.8], SLATE),   # the top spike
        cube([-8.2, 31.2, -3.0], [3.2, 1.6, 2.0], BRASS),   # the solar lens mount
        cube([-7.6, 32.4, -2.7], [2.0, 0.9, 1.4], OPTIC),   # THE SOLAR LENS
        cube([-8.0, 24.6, -3.0], [1.2, 2.4, 1.2], BRASS),   # the beard hook
    ]})
    bones.append({"name": "leg_l", "parent": "body", "pivot": [3, 12, 0], "cubes": [
        cube([1.5, 6.2, -2.5], [3.0, 6, 5.0], SLATE),
        cube([1.8, 9.8, -3.0], [2.4, 1.6, 1.2], LEATH),
        cube([1.7, 6.4, -3.1], [2.2, 3, 0.8], BRASS),
    ]})
    bones.append({"name": "shin_l", "parent": "leg_l", "pivot": [3, 6, 0], "cubes": [
        cube([1.8, 2.0, -2.2], [2.4, 4, 4.4], SLATE),
        cube([1.6, 0.0, -3.4], [2.8, 2.6, 6.0], LEATH),      # the field boot
        cube([2.0, 1.6, -3.7], [2.0, 1, 0.6], BRASS),
        cube([1.9, 5.0, -3.0], [2.2, 1.6, 0.9], ALAB),
    ]})
    bones.append({"name": "leg_r", "parent": "body", "pivot": [-3, 12, 0], "cubes": [
        cube([-4.5, 6.2, -2.5], [3.0, 6, 5.0], SLATE),
        cube([-4.2, 9.8, -3.0], [2.4, 1.6, 1.2], LEATH),
        cube([-3.9, 6.4, -3.1], [2.2, 3, 0.8], BRASS),
    ]})
    bones.append({"name": "shin_r", "parent": "leg_r", "pivot": [-3, 6, 0], "cubes": [
        cube([-4.2, 2.0, -2.2], [2.4, 4, 4.4], SLATE),
        cube([-4.4, 0.0, -3.4], [2.8, 2.6, 6.0], LEATH),
        cube([-4.0, 1.6, -3.7], [2.0, 1, 0.6], BRASS),
        cube([-4.1, 5.0, -3.0], [2.2, 1.6, 0.9], ALAB),
    ]})
    doc["bones"] = bones
    save("horizon_vane", doc)


# ===========================================================================
# 3. VEIN WALKER V9 - the v9 bronze/canvas refit of the v5 deep-seam miner
# ===========================================================================
def build_vein_walker_v9():
    v5 = load("vein_walker")
    doc = copy.deepcopy(v5)
    doc["name"] = "vein_walker_v9"

    # the v9 material ladder: slag stays, the bronze + canvas refit lands on
    # the furnace, the boiler pack and the shoulders
    BRONZE, CANVAS, SLAG, HEAT = "#b08d57", "#c9bfa8", "#3a3f45", "#ff5a1f"
    by = {b["name"]: b for b in doc["bones"]}

    # bronze plating over the furnace core
    if "core_furnace" in by:
        by["core_furnace"]["cubes"].append(cube([-2.4, 18.0, -5.6], [4.8, 0.9, 1.2], BRONZE))
        by["core_furnace"]["cubes"].append(cube([-2.4, 15.6, -5.6], [4.8, 0.9, 1.2], BRONZE))
        by["core_furnace"]["cubes"].append(cube([-0.5, 16.6, -6.0], [1.0, 1.6, 0.7], HEAT))
    # canvas wrap over the boiler pack
    if "boiler_pack" in by:
        by["boiler_pack"]["cubes"].append(cube([-3.4, 20.0, 4.6], [6.8, 2.4, 1.6], CANVAS))
        by["boiler_pack"]["cubes"].append(cube([-3.6, 21.6, 4.4], [1.0, 3.2, 2.0], BRONZE))
    # bronze collar + canvas shoulder pads
    if "body" in by:
        by["body"]["cubes"].append(cube([-4.2, 14.6, -3.2], [8.4, 1.2, 6.4], BRONZE))
    if "head" in by:
        by["head"]["cubes"].append(cube([-3.2, 22.6, -3.0], [6.4, 1.2, 5.6], CANVAS))
    # the v9 bore tip - bronze teeth ring on the lance
    if "drill_teeth" in by:
        by["drill_teeth"]["cubes"].append(cube([-2.6, 2.0, -2.6], [5.2, 1.0, 0.9], BRONZE))
        by["drill_teeth"]["cubes"].append(cube([-2.6, 2.0, 2.0], [5.2, 1.0, 0.9], BRONZE))

    save("vein_walker_v9", doc)


# ===========================================================================
# 4. THE SIGNATURE WEAPONS (standalone models - the TP held-item lane)
# ===========================================================================
def build_weapons():
    # 4a. THE SHATTER CLAYMORE - core_knight's blade
    save("wpn_shatter_claymore_v3", {
        "name": "wpn_shatter_claymore_v3",
        "format": "designbridge.boxmodel.v1",
        "bones": [
            {"name": "root", "parent": None, "pivot": [0, 0, 0], "cubes": [
                cube([-0.9, -1.0, -0.9], [1.8, 2.4, 1.8], "#c79a4b"),     # pommel
                cube([-0.7, -3.2, -0.7], [1.4, 2.4, 1.4], "#32353b"),      # grip
            ]},
            {"name": "guard", "parent": "root", "pivot": [0, 0.4, 0], "cubes": [
                cube([-4.6, 0.2, -0.9], [9.2, 1.4, 1.8], "#eae6df"),      # the crossguard
                cube([-2.0, 1.4, -0.5], [4.0, 0.9, 1.0], "#ffb830"),      # guard ember
            ]},
            {"name": "blade", "parent": "guard", "pivot": [0, 1.8, 0], "cubes": [
                cube([-1.1, 1.6, -0.6], [2.2, 22, 1.2], "#8c8982"),       # THE BLADE
                cube([-1.4, 3.0, -0.75], [2.8, 1.0, 1.5], "#eae6df"),     # the ricasso
                cube([-0.35, 3.4, -0.35], [0.7, 18, 0.7], "#32e6ff"),     # THE SHATTER LINE
                cube([-1.1, 23.6, -0.6], [2.2, 2.4, 1.2], "#eae6df"),     # the tip
                cube([-0.9, 12.0, -0.45], [1.8, 0.9, 0.9], "#32e6ff"),     # a crystal fracture
            ]},
        ],
    })
    # 4b. THE SOLARC HALBERD - horizon_vane's polearm
    save("wpn_solarc_halberd_v4", {
        "name": "wpn_solarc_halberd_v4",
        "format": "designbridge.boxmodel.v1",
        "bones": [
            {"name": "root", "parent": None, "pivot": [0, 0, 0], "cubes": [
                cube([-0.8, -14, -0.8], [1.6, 30, 1.6], "#8a6a42"),       # THE HAFT
                cube([-1.0, -12, -1.0], [2.0, 2.4, 2.0], "#5d666f"),      # the butt cap
                cube([-1.0, 13.6, -1.0], [2.0, 1.6, 2.0], "#c79a4b"),     # the throat collar
            ]},
            {"name": "head", "parent": "root", "pivot": [0, 14, 0], "cubes": [
                cube([-4.4, 12.4, -1.4], [5.6, 5.2, 2.8], "#e8e4da"),     # the axe blade
                cube([0.0, 15.0, -0.9], [1.6, 4.6, 1.8], "#5d666f"),      # the top spike
                cube([-3.6, 17.2, -1.2], [4.4, 1.8, 2.4], "#c79a4b"),     # the lens mount
                cube([-2.8, 18.6, -1.0], [2.8, 1.2, 1.9], "#41e0ff"),     # THE SOLAR LENS
                cube([-4.0, 11.2, -1.1], [1.4, 2.6, 1.6], "#c79a4b"),      # the beard hook
                cube([-0.6, 19.6, -0.6], [1.2, 1.6, 1.2], "#e8e4da"),     # the crest stud
            ]},
        ],
    })
    # 4c. THE VEINBORE LANCE - vein_walker_v9's drill lance
    save("wpn_veinbore_lance_v3", {
        "name": "wpn_veinbore_lance_v3",
        "format": "designbridge.boxmodel.v1",
        "bones": [
            {"name": "root", "parent": None, "pivot": [0, 0, 0], "cubes": [
                cube([-1.1, -10, -1.1], [2.2, 14, 2.2], "#c9bfa8"),       # canvas-wrapped shaft
                cube([-1.3, 3.4, -1.3], [2.6, 2.0, 2.6], "#b08d57"),      # the bronze collar
                cube([-1.0, -11.4, -1.0], [2.0, 2.0, 2.0], "#3a3f45"),     # the butt
            ]},
            {"name": "bore", "parent": "root", "pivot": [0, 5, 0], "cubes": [
                cube([-2.2, 5.0, -2.2], [4.4, 5.0, 4.4], "#3a3f45"),      # the bore housing
                cube([-1.6, 9.6, -1.6], [3.2, 4.0, 3.2], "#8c8982"),      # the bore throat
                cube([-2.4, 5.4, -0.5], [4.8, 1.2, 1.0], "#b08d57"),       # bronze ring A
                cube([-2.4, 7.6, -0.5], [4.8, 1.2, 1.0], "#b08d57"),       # bronze ring B
                cube([-0.6, 12.8, -0.6], [1.2, 3.2, 1.2], "#ff5a1f"),     # THE HEAT TIP
                cube([-1.2, 11.6, -1.2], [2.4, 1.6, 2.4], "#c79a4b"),     # the tip collar
            ]},
        ],
    })


if __name__ == "__main__":
    build_core_knight()
    build_horizon_vane()
    build_vein_walker_v9()
    build_weapons()
    print("hero kits generated")
