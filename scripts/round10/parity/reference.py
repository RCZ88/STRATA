#!/usr/bin/env python3
"""ROUND 10 PARITY CHECK SYSTEM - reference implementation.

Independent Python re-implementation of the two spatial contracts the
DesignBridge Studio compilers author:

  designbridge.boxmodel.v1  (designbridge.py export_strata_json, audited
                             R10-a): bones/cubes/origin+size in VOXELS,
                             pivots absolute, sockets {bone, offset[vox]}.
  strata.structure.v1       (structurebridge.py export_json, audited R10-a):
                             size, materials[32], cells {at, packed 64-bit}.

Engine contract being verified (docs/ROUND9_SPATIAL_CONTRACTS.md):
  vox -> metres: m = vox * 0.0625, plus +0.5 m on X/Z for every model that is
  NOT entity-anchored (ENTITY_ANCHORED list below); Y unshifted.
  structure cells: (x,y,z) integer inside declared size (exclusive max),
  packed = mat:0-15 | form:16-21 | ori:22-26 | clad:27-42 | cladmask:43-48 |
  crack:49-50 | light:51-54; material resolution texture -> alias -> key ->
  block-35-fallback.

The game dump (SpatialProbe --parity-dump) comes from the LIVE Java loaders;
this reference reads the same source JSONs and must produce IDENTICAL
numbers. Any mismatch = the game is silently changing the authored space.
"""
import json
import os
import sys


def _find_resources():
    """Game resources dir: relative to this file (zip layout:
    <game>/scripts/round10/parity/) with the absolute sandbox path as
    fallback."""
    here = os.path.dirname(os.path.abspath(__file__))
    rel = os.path.normpath(os.path.join(here, "..", "..", "..", "blockforge", "src", "main", "resources"))
    if os.path.isfile(os.path.join(rel, "blocks.json")):
        return rel
    if os.path.isfile("/home/z/my-project/blockforge/src/main/resources/blocks.json"):
        return "/home/z/my-project/blockforge/src/main/resources"
    raise SystemExit("blocks.json not found - run from the shipped zip layout or the sandbox")


RES = _find_resources()

# DesignBridge.java ENTITY_ANCHORED (verbatim; the dump's flag must match).
ENTITY_ANCHORED = {
    "valkor",
    "gloom_stalker",
    "iron_colossus",
    "moss_stalker",
    "gloom_lurker",
    "slag_hound",
    "kiln_warden",
    "valkor_iron_colossus",
    "ophir_abyssal_leviathan",
    "solis_zero_broken_relay",
    "armor_bathysphere_mk1_boots",
    "armor_bathysphere_mk1_chest",
    "armor_bathysphere_mk1_head",
    "armor_bathysphere_mk1_legs",
    "armor_bathysphere_mk2_boots",
    "armor_bathysphere_mk2_chest",
    "armor_bathysphere_mk2_head",
    "armor_bathysphere_mk2_legs",
    "armor_bathysphere_mk3_boots",
    "armor_bathysphere_mk3_head",
    "armor_bathysphere_mk3_legs",
    "armor_charter_shift_mk1_boots",
    "armor_charter_shift_mk1_head",
    "armor_charter_shift_mk1_legs",
    "armor_charter_shift_mk2_boots",
    "armor_charter_shift_mk2_legs",
    "armor_charter_shift_mk3_boots",
    "armor_charter_shift_mk3_chest",
    "armor_charter_shift_mk3_head",
    "armor_charter_shift_mk3_legs",
    "armor_kiln_breaker_mk1_boots",
    "armor_kiln_breaker_mk1_chest",
    "armor_kiln_breaker_mk1_head",
    "armor_kiln_breaker_mk1_legs",
    "armor_kiln_breaker_mk2_boots",
    "armor_kiln_breaker_mk2_chest",
    "armor_kiln_breaker_mk2_head",
    "armor_kiln_breaker_mk2_legs",
    "armor_kiln_breaker_mk3_boots",
    "armor_kiln_breaker_mk3_chest",
    "armor_kiln_breaker_mk3_head",
    "armor_kiln_breaker_mk3_legs",
    "armor_solis_loom_mk1_boots",
    "armor_solis_loom_mk1_chest",
    "armor_solis_loom_mk1_head",
    "armor_solis_loom_mk1_legs",
    "armor_solis_loom_mk2_boots",
    "armor_solis_loom_mk2_chest",
    "armor_solis_loom_mk2_head",
    "armor_solis_loom_mk2_legs",
    "armor_solis_loom_mk3_boots",
    "armor_solis_loom_mk3_chest",
    "armor_solis_loom_mk3_head",
    "armor_solis_loom_mk3_legs",
    "armor_vanguard_sluice_mk1_boots",
    "armor_vanguard_sluice_mk1_head",
    "armor_vanguard_sluice_mk1_legs",
    "armor_vanguard_sluice_mk2_boots",
    "armor_vanguard_sluice_mk2_chest",
    "armor_vanguard_sluice_mk2_head",
    "armor_vanguard_sluice_mk2_legs",
    "armor_vanguard_sluice_mk3_boots",
    "armor_vanguard_sluice_mk3_chest",
    "armor_vanguard_sluice_mk3_head",
    "armor_vanguard_sluice_mk3_legs",
    "bramble_sentinel",
    "char_lineman",
    "cinder_scavenger",
    "crusher_juggernaut",
    "feral_automaton",
    "gloom_lurker_299f",
    "moss_stalker_d7f2",
    "npc_relay_surveyor",
    "npc_sluice_keeper",
    "npc_unit_1740",
    "slag_lobber",
    "untitled_45a1",
    "valkor_boss",
    "weld_hound",
    "wildlife_cinder_beetle",
}

# StructureLoader.java ALIAS_MAP (verbatim).
ALIAS_MAP = {
    "basalt": "monolith_plating",
    "debris": "rubble",
    "steel": "foundry_riveted_steel",
    "pipes": "rusted_pipes",
    "bus": "conduit_trim",
    "timber": "worn_timber_beam",
    "ceramic": "spire_ceramic",
    "bulkhead": "cushioned_bulkhead",
    "copper": "oxidized_copper_plate",
}

BLOCKS = None
TEX_ALIASES = None


def load_blocks():
    with open(os.path.join(RES, "blocks.json")) as f:
        blocks = json.load(f)["blocks"]
    return {b["key"]: b["id"] for b in blocks}


def load_texture_aliases():
    path = os.path.join(RES, "worldgen", "asset_registry.json")
    with open(path) as f:
        reg = json.load(f)
    return reg.get("texture_aliases", {})


def block_id_for_texture(texture, alias):
    """Replicates StructureLoader.parse material resolution, order verbatim:
    texture -> AssetRegistry.blockKeyForTexture -> ALIAS_MAP -> Blocks.idOf
    -> block-35 fallback."""
    key = TEX_ALIASES.get(texture, texture) if texture else ""
    bid = BLOCKS.get(key, 0) if key else 0
    if bid <= 0:
        bid = BLOCKS.get(ALIAS_MAP.get(alias, ""), 0)
    if bid <= 0:
        bid = BLOCKS.get(texture, 0)
    return bid if bid > 0 else 35


def ref_boxmodel(path):
    """Reference parse of one .boxmodel.json -> canonical form identical to
    the game dump (values rounded only where the game rounds)."""
    with open(path) as f:
        d = json.load(f)
    key = os.path.basename(path)[:-5]
    out = {"key": key, "name": d.get("name", key),
           "entityAnchored": key in ENTITY_ANCHORED}
    shift = 0.0 if out["entityAnchored"] else 0.5
    bones, cuboids = [], []
    sockets = {}
    bone_pivots = {}
    for b in d.get("bones", []):
        name = b.get("name", "bone")
        pv = b.get("pivot", [0, 0, 0])
        bone_pivots[name] = pv
        bones.append({"name": name, "parent": b.get("parent"),
                      "pivot": [pv[0] * 0.0625 + shift, pv[1] * 0.0625,
                                pv[2] * 0.0625 + shift]})
        cubes = b.get("cubes", [])
        for c in cubes:
            o, s = c.get("origin", [0, 0, 0]), c.get("size", [1, 1, 1])
            color = c.get("color")
            cuboids.append({
                "bone": name,
                "from": [o[0] * 0.0625 + shift, o[1] * 0.0625, o[2] * 0.0625 + shift],
                "to": [(o[0] + s[0]) * 0.0625 + shift, (o[1] + s[1]) * 0.0625,
                       (o[2] + s[2]) * 0.0625 + shift],
                "hex": None if color is None else color.replace("#", "").lower(),
            })
            if "rot" in c:
                cuboids[-1]["rot"] = c["rot"]
        if not cubes:
            # implicit socket at the bone pivot (parseV1 L796-799)
            sockets[name] = {"bone": name,
                             "pos": [pv[0] * 0.0625 + shift, pv[1] * 0.0625,
                                     pv[2] * 0.0625 + shift]}
    for sname, s in (d.get("sockets") or {}).items():
        bone = s.get("bone")
        if bone is None or bone not in bone_pivots:
            continue  # lint R2: unknown bone -> dropped
        off = s.get("offset", [0, 0, 0])
        pv = bone_pivots[bone]
        sockets[sname] = {"bone": bone,
                          "pos": [pv[0] * 0.0625 + shift + off[0] * 0.0625,
                                  pv[1] * 0.0625 + off[1] * 0.0625,
                                  pv[2] * 0.0625 + shift + off[2] * 0.0625]}
    clips = {}
    for cname, clip in (d.get("animations") or {}).items():
        tracks = {}
        agg = {}
        for k in clip.get("keys", []):
            bone = k.get("bone", "bone")
            agg.setdefault(bone, []).append(k.get("t", 0.0))
        for bone, ts in agg.items():
            ts = sorted(ts)
            tracks[bone] = {"n": len(ts), "t": [round(t, 4) for t in ts]}
        clips[cname] = {"loop": bool(clip.get("loop")), "tracks": tracks}
    out["bones"] = bones
    out["cuboids"] = cuboids
    out["sockets"] = sockets
    out["clips"] = clips
    return out


def ref_structure(path):
    """Reference parse of one strata.structure.v1 JSON -> canonical form."""
    with open(path) as f:
        d = json.load(f)
    out = {"key": d.get("name", "structure"), "name": d.get("name", "structure"),
           "procedural": False, "schema": "strata.structure.v1"}
    size = d.get("size", [0, 0, 0])
    out["w"], out["h"], out["d"] = size
    mats = {}
    for m in d.get("materials", []):
        mid = m.get("id")
        if 0 <= mid < 32:
            mats[mid] = {
                "id": mid,
                "alias": m.get("alias", ""),
                "block": block_id_for_texture(m.get("texture", ""), m.get("alias", "")),
            }
    cells = []
    occ = [None, None, None, None, None, None]
    count = 0
    for c in d.get("cells", []):
        at = c.get("at")
        packed = c.get("packed", 0)
        if not isinstance(at, list) or len(at) != 3:
            continue
        x, y, z = at
        if not (0 <= x < out["w"] and 0 <= y < out["h"] and 0 <= z < out["d"]):
            continue
        mat = packed & 0xFFFF
        if mat > 31:
            continue
        form = (packed >> 16) & 0x3F
        orient = (packed >> 22) & 0x1F
        damage = (packed >> 49) & 0x3
        light = (packed >> 51) & 0xF
        cells.append([x, y, z, mat, form, orient, damage, light])
        count += 1
        occ[0] = x if occ[0] is None else min(occ[0], x)
        occ[1] = y if occ[1] is None else min(occ[1], y)
        occ[2] = z if occ[2] is None else min(occ[2], z)
        occ[3] = x if occ[3] is None else max(occ[3], x)
        occ[4] = y if occ[4] is None else max(occ[4], y)
        occ[5] = z if occ[5] is None else max(occ[5], z)
    out["count"] = count
    out["occupied"] = {"min": occ[0:3], "max": occ[3:6]}
    pl = d.get("placement") or {}
    contact = [list(c) for c in pl.get("contact", [])]
    # The trunk column the game's documented fallback chain would use when
    # placement is NOT authored: densest (x,z) column, ties: smallest x,
    # then z (StructureLoader.trunkColumn tie-break - LOCKED with the
    # structurebridge authored_placement law).
    tcount = {}
    for c in cells:
        tcount[(c[0], c[2])] = tcount.get((c[0], c[2]), 0) + 1
    tx, tz = None, None
    best_n = 0
    for x in range(out["w"]):
        for z in range(out["d"]):
            n = tcount.get((x, z), 0)
            if n > best_n:
                best_n = n
                tx, tz = x, z
    trunk = [tx, tz] if tx is not None else [out["w"] // 2, out["d"] // 2]
    # Footing band exactly as StructureLoader.stampIntersection derives it:
    # authored groundPlaneY..+3, else the occupied minY..+3.
    gpy = pl.get("groundPlaneY", 0) if pl else 0
    band_lo = gpy if pl else occ[1]
    out["placement"] = {
        "authored": bool(pl),
        "schema": pl.get("schema") if pl else None,
        "anchorX": (pl.get("anchor") or [0, 0, 0])[0] if pl else 0,
        "anchorY": (pl.get("anchor") or [0, 0, 0])[1] if pl else 0,
        "anchorZ": (pl.get("anchor") or [0, 0, 0])[2] if pl else 0,
        "groundPlaneY": gpy,
        "contactCount": len(contact),
        "contact": contact,
        "trunk": trunk,
        "band": [band_lo, band_lo + 3],
        "anchorSource": "authored" if pl else ("trunk-column" if tx is not None else "centre"),
    }
    mats_list = [mats[k] for k in sorted(mats)]
    out["materials"] = mats_list
    out["cells"] = cells
    return out


def ref_hydro_substation():
    """Reference implementation of the ONE procedural landmark the game
    generates in code (StructureLoader.buildHydroSubstation, POST-R10
    occupied-bounds fix). Mirrors the generator statement by statement so
    the procedural asset gets the same coordinate-level accounting as the
    JSON-backed ones: floor, perimeter walls, interior pillars, turbine
    housing, then materials and the documented fallback placement state.
    """
    w, h, dd = 13, 9, 13
    cells = []

    def put(x, y, z, mat):
        cells.append([x, y, z, mat, 0, 0, 0, 0])

    for x in range(13):
        for z in range(13):
            border = x == 0 or x == 12 or z == 0 or z == 12
            put(x, 0, z, 1)
            if border:
                for y in range(1, 9):
                    put(x, y, z, 3)
            elif ((x + z) % 2 == 0 and 1 < x < 11 and 1 < z < 11
                  and (x < 4 or x > 8 or z < 4 or z > 8)):
                put(x, 1, z, 5)
    for x in range(4, 9):
        for z in range(4, 9):
            if x == 4 or x == 8 or z == 4 or z == 8:
                for y in range(1, 7):
                    put(x, y, z, 3)
    occ = [min(c[0] for c in cells), min(c[1] for c in cells), min(c[2] for c in cells),
           max(c[0] for c in cells), max(c[1] for c in cells), max(c[2] for c in cells)]
    # trunk fallback: the generator never sets trunkResolved -> centre
    # (w/2, d/2), exactly like StructureLoader.trunkColumn().
    return {
        "key": "hydro_substation", "name": "Hydro Substation",
        "procedural": True, "schema": "strata.structure.v1 (procedural)",
        "w": w, "h": h, "d": dd, "count": len(cells),
        "occupied": {"min": occ[0:3], "max": occ[3:6]},
        "materials": [
            {"id": 1, "alias": "basalt", "block": 109},
            {"id": 3, "alias": "steel", "block": 138},
            {"id": 5, "alias": "bus", "block": 140},
        ],
        "placement": {
            "authored": False, "schema": None,
            "anchorX": 0, "anchorY": 0, "anchorZ": 0,
            "groundPlaneY": 0, "contactCount": 0, "contact": [],
            "trunk": [w // 2, dd // 2], "band": [occ[1], occ[1] + 3],
            "anchorSource": "centre",
        },
        "cells": cells,
    }


# The procedural landmarks the game is EXPECTED to generate in code:
# accounted in the parity inventory instead of silently skipped.
EXPECTED_PROCEDURAL = {"hydro_substation": ref_hydro_substation}


def main():
    global BLOCKS, TEX_ALIASES
    BLOCKS = load_blocks()
    TEX_ALIASES = load_texture_aliases()
    what = sys.argv[1] if len(sys.argv) > 1 else "help"
    if what == "boxmodel":
        print(json.dumps(ref_boxmodel(sys.argv[2]), indent=1))
    elif what == "structure":
        print(json.dumps(ref_structure(sys.argv[2]), indent=1))
    else:
        print("usage: reference.py boxmodel <file> | structure <file>")


if __name__ == "__main__":
    main()
