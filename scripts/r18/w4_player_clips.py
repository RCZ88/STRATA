#!/usr/bin/env python3
"""R18 W4 — author the player TP combat clips for char_lineman (the TP
paper doll was a FROZEN mannequin before this round: it rendered with an
empty pose map). Clips are visual-only: the player's combat SFX already
fire through the authoritative gameplay paths (startSwing cues, parry
clang, dodge whoosh), so NO sfx events here (no double audio)."""
import json, os

P = "src/main/resources/boxmodels/char_lineman.json"
d = json.load(open(P))
anims = d.setdefault("animations", {})

def key(t, bone, rot=None, pos=None):
    k = {"t": t, "bone": bone}
    if rot is not None: k["rot"] = rot
    if pos is not None: k["pos"] = pos
    return k

def clip(keys, loop=False):
    return {"loop": loop, "keys": keys}

NEW = {
    # sprint: brisk cadence, forward lean
    "run": clip([
        key(0.0, "leg_l_upper", rot=[-28,0,0]), key(0.25, "leg_l_upper", rot=[24,0,0]),
        key(0.5, "leg_l_upper", rot=[-28,0,0]),
        key(0.0, "leg_r_upper", rot=[24,0,0]), key(0.25, "leg_r_upper", rot=[-28,0,0]),
        key(0.5, "leg_r_upper", rot=[24,0,0]),
        key(0.0, "arm_l_upper", rot=[30,0,0]), key(0.25, "arm_l_upper", rot=[-40,0,0]),
        key(0.5, "arm_l_upper", rot=[30,0,0]),
        key(0.0, "arm_r_upper", rot=[-40,0,0]), key(0.25, "arm_r_upper", rot=[30,0,0]),
        key(0.5, "arm_r_upper", rot=[-40,0,0]),
        key(0.0, "torso", rot=[6,0,0]), key(0.5, "torso", rot=[6,0,0]),
    ], loop=True),
    # airborne: legs tucked, arms slightly out
    "jump": clip([
        key(0.0, "leg_l_upper", rot=[-38,0,0]), key(0.4, "leg_l_upper", rot=[-22,0,0]),
        key(0.0, "leg_r_upper", rot=[-30,0,0]), key(0.4, "leg_r_upper", rot=[-12,0,0]),
        key(0.0, "arm_l_upper", rot=[-55,0,-25]), key(0.4, "arm_l_upper", rot=[-65,0,-35]),
        key(0.0, "arm_r_upper", rot=[-55,0,25]), key(0.4, "arm_r_upper", rot=[-65,0,35]),
        key(0.0, "torso", rot=[-6,0,0]), key(0.4, "torso", rot=[4,0,0]),
    ]),
    # the dodge roll: full body pitch around the pelvis (root motion stays
    # with Player.dodge's velocity impulse - the clip is the visual only)
    "roll": clip([
        key(0.0, "root", rot=[0,0,0]), key(0.2, "root", rot=[-120,0,0]),
        key(0.4, "root", rot=[-240,0,0]), key(0.6, "root", rot=[-360,0,0]),
        key(0.0, "leg_l_upper", rot=[-60,0,0]), key(0.3, "leg_l_upper", rot=[-70,0,0]),
        key(0.6, "leg_l_upper", rot=[0,0,0]),
        key(0.0, "leg_r_upper", rot=[-60,0,0]), key(0.3, "leg_r_upper", rot=[-70,0,0]),
        key(0.6, "leg_r_upper", rot=[0,0,0]),
        key(0.0, "arm_l_upper", rot=[-70,0,-20]), key(0.3, "arm_l_upper", rot=[-80,0,-30]),
        key(0.6, "arm_l_upper", rot=[0,0,0]),
        key(0.0, "arm_r_upper", rot=[-70,0,20]), key(0.3, "arm_r_upper", rot=[-80,0,30]),
        key(0.6, "arm_r_upper", rot=[0,0,0]),
        key(0.0, "head", rot=[20,0,0]), key(0.3, "head", rot=[25,0,0]), key(0.6, "head", rot=[0,0,0]),
    ]),
    # neutral backstep: weight back, arms flaring out
    "backstep": clip([
        key(0.0, "torso", rot=[0,0,0]), key(0.2, "torso", rot=[-14,0,0]), key(0.45, "torso", rot=[0,0,0]),
        key(0.0, "arm_l_upper", rot=[-20,0,-40]), key(0.2, "arm_l_upper", rot=[-30,0,-55]),
        key(0.45, "arm_l_upper", rot=[0,0,0]),
        key(0.0, "arm_r_upper", rot=[-20,0,40]), key(0.2, "arm_r_upper", rot=[-30,0,55]),
        key(0.45, "arm_r_upper", rot=[0,0,0]),
        key(0.0, "leg_l_upper", rot=[10,0,0]), key(0.2, "leg_l_upper", rot=[-35,0,0]),
        key(0.45, "leg_l_upper", rot=[0,0,0]),
        key(0.0, "leg_r_upper", rot=[-15,0,0]), key(0.2, "leg_r_upper", rot=[-8,0,0]),
        key(0.45, "leg_r_upper", rot=[0,0,0]),
    ]),
    # guard: weapon up, brace
    "guard": clip([
        key(0.0, "arm_r_upper", rot=[-70,25,0]), key(0.15, "arm_r_upper", rot=[-80,30,0]),
        key(0.15, "arm_r_upper", rot=[-80,30,0]),
        key(0.0, "arm_r_forearm", rot=[-30,0,0]), key(0.15, "arm_r_forearm", rot=[-45,0,0]),
        key(0.15, "arm_r_forearm", rot=[-45,0,0]),
        key(0.0, "arm_l_upper", rot=[-55,-20,0]), key(0.15, "arm_l_upper", rot=[-62,-25,0]),
        key(0.15, "arm_l_upper", rot=[-62,-25,0]),
        key(0.0, "torso", rot=[4,0,0]), key(0.15, "torso", rot=[7,0,0]),
        key(0.15, "torso", rot=[7,0,0]),
    ]),
    # parry: the snap deflect - fast inward sweep, sharp settle
    "parry": clip([
        key(0.0, "arm_r_upper", rot=[-85,-40,0]), key(0.1, "arm_r_upper", rot=[-60,45,0]),
        key(0.25, "arm_r_upper", rot=[0,0,0]),
        key(0.0, "arm_r_forearm", rot=[-70,0,0]), key(0.1, "arm_r_forearm", rot=[-20,0,0]),
        key(0.25, "arm_r_forearm", rot=[0,0,0]),
        key(0.0, "torso", rot=[0,10,0]), key(0.1, "torso", rot=[0,-8,0]),
        key(0.25, "torso", rot=[0,0,0]),
        key(0.0, "head", rot=[0,-6,0]), key(0.25, "head", rot=[0,0,0]),
    ]),
}

added = []
for name, c in NEW.items():
    if name not in anims:
        anims[name] = c
        added.append(name)
json.dump(d, open(P, "w"), indent=1)
print("char_lineman: added", added)
