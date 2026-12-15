#!/usr/bin/env python3
"""ROUND 12 SECTION 2: apply the boss-visual-quality fixes.

1. ENTITY_ANCHORED: add every live entity-path rig (bosses, mobs, skins,
   NPCs, the F5 paper-doll base + its armor attachments) that is authored
   origin-centred but classified block-anchored - they rendered +0.5 m off
   the entity and yaw-rotated around a corner 0.71 m from the true centre.
   Mirrored into the parity reference (reference.py) so both parsers agree.
2. Emissive/readability colour swaps (identity-preserving, LUT-exact):
   bramble lamp-eye + gate slats -> optic cyan; ophir capacitors/head/jaw ->
   optic cyan; solis petals -> optic cyan + core -> arc amber; furnace lord
   belly fire -> arc amber.
3. Valkor: eight dedicated pipe_coolant bones with visible pipe geometry at
   the weakpoint zone centres (6 of 8 zones floated 1.9-3.05 m from any
   cube), bosses.json subparts re-bound to them (offsets removed; idle
   zone positions preserved exactly).
"""
import json
import os
import re

ROOT = "/home/z/my-project"
DB = os.path.join(ROOT, "blockforge/src/main/java/bf/gfx/DesignBridge.java")
PARITY = os.path.join(ROOT, "scripts/round10/parity/reference.py")
RES = os.path.join(ROOT, "blockforge/src/main/resources")

# ---- 1. the entity-anchor fix -------------------------------------------
files = {f[:-5] for f in os.listdir(os.path.join(RES, "boxmodels")) if f.endswith(".json")}
armor = {p["key"] for p in json.load(open(os.path.join(RES, "armor.json")))["pieces"] if p["key"] in files}
ADD = sorted(set(
    {"valkor_boss", "bramble_sentinel", "crusher_juggernaut", "slag_lobber",
     "weld_hound", "untitled_45a1", "feral_automaton", "wildlife_cinder_beetle",
     "cinder_scavenger", "gloom_lurker_299f", "moss_stalker_d7f2",
     "npc_sluice_keeper", "npc_relay_surveyor", "npc_unit_1740", "char_lineman"}
    | armor))

src = open(DB, encoding="utf-8").read()
old_block = src[src.index("private static final Set<String> ENTITY_ANCHORED = Set.of("):src.index("   );", src.index("ENTITY_ANCHORED")) + len("   );")]
new_keys = ["valkor", "gloom_stalker", "iron_colossus", "moss_stalker", "gloom_lurker",
            "slag_hound", "kiln_warden", "valkor_iron_colossus",
            "ophir_abyssal_leviathan", "solis_zero_broken_relay"] + ADD
lines = ["   private static final Set<String> ENTITY_ANCHORED = Set.of("]
row = "     "
for k in new_keys:
    entry = f'"{k}",'
    if len(row) + len(entry) > 96:
        lines.append(row.rstrip())
        row = "     "
    row += entry + " "
lines.append(row.rstrip().rstrip(","))
lines.append("   );")
new_block = "\n".join(lines) + "\n"
comment = (
    "   /** V5.9 entity-anchored rig classification. A rig listed here is\n"
    "    * entity-space: no +0.5 x/z parse shift, yaw rotation around the\n"
    "    * entity origin. ROUND 12: completed for every LIVE entity-path rig\n"
    "    * (bosses, mobs, artist skins, NPCs, the F5 paper-doll base and its\n"
    "    * armor attachments). All of these rigs are authored origin-centred\n"
    "    * (verified: cube bbox centres within 4 vox of 0,0), but the\n"
    "    * classification had not been updated since v5.7, so they parsed as\n"
    "    * BLOCK-anchored: the mesh rendered 0.5 m off the entity position and\n"
    "    * yaw-rotated around a corner 0.71 m from the true centre (a turning\n"
    "    * bramble sentinel orbited its anchor; F5 body + armour sat 0.5 m off\n"
    "    * the camera centre). Kit/block models (machines, props, weapons,\n"
    "    * flora carriers) are intentionally NOT listed - they anchor at the\n"
    "    * block centre by contract. Parity reference.py mirrors this list.\n"
    "    */\n"
)
src = src.replace(old_block, comment + new_block)
open(DB, "w", encoding="utf-8").write(src)
print(f"DesignBridge.ENTITY_ANCHORED: +{len(ADD)} keys -> {len(new_keys)} total")

# parity mirror
psrc = open(PARITY, encoding="utf-8").read()
old_set = psrc[psrc.index("ENTITY_ANCHORED = {"):psrc.index("}", psrc.index("ENTITY_ANCHORED = {")) + 1]
body = ",\n    ".join(f'"{k}"' for k in new_keys)
new_set = ("ENTITY_ANCHORED = {\n    " + body + ",\n}")
psrc = psrc.replace(old_set, new_set)
open(PARITY, "w", encoding="utf-8").write(psrc)
print("parity reference.py ENTITY_ANCHORED mirrored")

# ---- 2. emissive/readability swaps --------------------------------------
def swap(path, hexfrom, hexto, cubes=None):
    p = os.path.join(RES, "boxmodels", path)
    d = json.load(open(p))
    n = 0
    for b in d["bones"]:
        for c in b["cubes"]:
            if c.get("color", "").lower() == "#" + hexfrom:
                if cubes is None or b["name"] in cubes:
                    c["color"] = "#" + hexto
                    n += 1
    json.dump(d, open(p, "w", encoding="utf-8"), indent=1)
    with open(p, "a", encoding="utf-8") as f:
        f.write("\n")
    print(f"{path}: #{hexfrom} -> #{hexto} on {n} cubes")

# bramble: lamp-eye cubes + the gate slats glow (both read as the sentinel's
# wardens_lamp identity); the #ffd9a0 trim bands stay as authored trim.
swap("bramble_sentinel.json", "71c6d8", "32e6ff")
# ophir: dorsal capacitors, tail fins, head band, jaw interior -> bioluminal
swap("ophir_abyssal_leviathan.json", "71c6d8", "32e6ff")
# solis: mirror petals -> optic; the core beam -> arc amber (her beam)
swap("solis_zero_broken_relay.json", "71c6d8", "32e6ff")
swap("solis_zero_broken_relay.json", "ffd9a0", "ffb830", cubes={"core"})
# furnace lord: the belly fire grate -> arc amber
swap("foundry_furnace_lord.json", "fff0a6", "ffb830")

# ---- 3. valkor coolant-pipe bones ---------------------------------------
p = os.path.join(RES, "boxmodels/valkor_boss.json")
d = json.load(open(p))
bones = {b["name"]: b for b in d["bones"]}
# zone centres in METRES (socket pivot + authored offset), authored voxels = m*16
zones = [
    ("pipe_coolant_1", "vent_shutter_l", (-1.6, 2.0, 0.8)),
    ("pipe_coolant_2", "vent_shutter_r", (1.6, 2.0, 0.8)),
    ("pipe_coolant_3", "vent_shutter_l", (-1.6, 3.6, -0.8)),
    ("pipe_coolant_4", "vent_shutter_r", (1.6, 3.6, -0.8)),
    ("pipe_coolant_5", "vent_shutter_l", (-1.2, 5.2, 0.4)),
    ("pipe_coolant_6", "vent_shutter_r", (1.2, 5.2, 0.4)),
    ("pipe_coolant_7", "dorsal_heat_sinks", (0.0, 6.4, -1.2)),
    ("pipe_coolant_8", "smokestacks_and_pipes", (0.0, 6.4, 1.2)),
]
have = {b["name"] for b in d["bones"]}
for name, socket, off in zones:
    pv = bones[socket]["pivot"]
    cx = (pv[0] * 0.0625 + off[0]) * 16.0
    cy = (pv[1] * 0.0625 + off[1]) * 16.0
    cz = (pv[2] * 0.0625 + off[2]) * 16.0
    if name in have:
        continue
    d["bones"].append({
        "name": name, "parent": "thorax_root", "pivot": [round(cx, 2), round(cy, 2), round(cz, 2)],
        "cubes": [
            # the visible coolant run: brass pipe body, copper collars, thermal
            # glow band at the weakpoint centre (the rig's own material ids)
            {"origin": [round(cx - 1.5, 2), round(cy - 9.0, 2), round(cz - 1.5, 2)], "size": [3.0, 18.0, 3.0], "color": "#c79a4b"},
            {"origin": [round(cx - 2.0, 2), round(cy - 9.0, 2), round(cz - 2.0, 2)], "size": [4.0, 2.0, 4.0], "color": "#4e7d70"},
            {"origin": [round(cx - 2.0, 2), round(cy + 7.0, 2), round(cz - 2.0, 2)], "size": [4.0, 2.0, 4.0], "color": "#4e7d70"},
            {"origin": [round(cx - 1.0, 2), round(cy - 2.0, 2), round(cz - 1.0, 2)], "size": [2.0, 4.0, 2.0], "color": "#ff6a1a"},
        ],
    })
json.dump(d, open(p, "w", encoding="utf-8"), indent=1)
open(p, "a", encoding="utf-8").write("\n")
print(f"valkor_boss.json: +{len(zones)} pipe_coolant bones ({len(d['bones'])} bones total)")

# bosses.json: re-bind the 8 subparts to the pipe bones (offsets dropped -
# the bone pivot IS the old pivot+offset centre, so idle zones are unchanged)
bp = os.path.join(RES, "worldgen/bosses.json")
bd = json.load(open(bp))
for b in bd["bosses"]:
    if b["id"] != "valkor_iron_colossus":
        continue
    for i, sp in enumerate(b["subparts"], 1):
        sp["socket"] = f"pipe_coolant_{i}"
        sp.pop("offset", None)
json.dump(bd, open(bp, "w", encoding="utf-8"), indent=1)
open(bp, "a", encoding="utf-8").write("\n")
print("bosses.json: valkor subparts re-bound to pipe_coolant_1..8")
