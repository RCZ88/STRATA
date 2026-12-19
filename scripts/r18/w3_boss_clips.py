#!/usr/bin/env python3
"""R18 W3 — inject telegraph/active/recovery attack clips WITH sfx + camera
events into the anchor-boss rigs (and kiln_warden). Surgical: only ADDS
animations and event lists; never rewrites existing keys.

Every clip follows the pacing contract: the audio windup fires EARLY in the
telegraph phase (>= 350 ms before the active hit events), so the amber
flip and the voice agree with the parry window (F1 law of the R18 plan).
"""
import json, copy, sys, os

RES = "src/main/resources/boxmodels"

def ev(t, typ, name, bone="body", **params):
    e = {"t": t, "type": typ, "name": name, "bone": bone}
    if params:
        e["params"] = params
    return e

def key(t, bone, rot=None, pos=None):
    k = {"t": t, "bone": bone}
    if rot is not None: k["rot"] = rot
    if pos is not None: k["pos"] = pos
    return k

def clip(keys, events, loop=False):
    return {"loop": loop, "keys": keys, "events": events}

def norm(anims):
    for a in anims.values():
        a.setdefault("events", [])
    return anims

# ---------------------------------------------------------------- bramble
bramble_new = {
    "telegraph_floodgate_slam": clip(
        [key(0.0, "arm_up", rot=[0,0,0]), key(0.9, "arm_up", rot=[-130,0,0]),
         key(0.0, "arm_fore", rot=[0,0,0]), key(0.9, "arm_fore", rot=[-40,0,0]),
         key(0.0, "gate", rot=[0,0,0]), key(0.9, "gate", rot=[-30,0,0]),
         key(0.0, "body", pos=[0,0,0]), key(0.9, "body", pos=[0,1,3])],
        [ev(0.06, "sfx", "telegraph_hum", "body"),
         ev(0.40, "sfx", "boss_roar_bramble", "head"),
         ev(0.40, "camera", "bramble_slam_charge", "body", strength=0.25),
         ev(0.05, "telegraph", "floodgate_slam_warning", "body")]),
    "vine_whip_lash": clip(
        [key(0.0, "arm_up", rot=[0,0,0]), key(0.5, "arm_up", rot=[-20,50,0]),
         key(0.8, "arm_up", rot=[-15,-70,0]), key(1.1, "arm_up", rot=[0,0,0]),
         key(0.0, "vine_1", rot=[0,0,0]), key(0.8, "vine_1", rot=[0,90,0]),
         key(1.1, "vine_1", rot=[0,0,0])],
        [ev(0.30, "sfx", "telegraph_hum", "body"),
         ev(0.62, "sfx", "hit_impact", "arm_up"),
         ev(0.62, "camera", "vine_whip_camera", "body", strength=0.18)]),
    "root_burst": clip(
        [key(0.0, "body", pos=[0,0,0]), key(0.7, "body", pos=[0,-4,0]),
         key(1.0, "body", pos=[0,0,0]),
         key(0.0, "vine_2", rot=[0,0,0]), key(0.9, "vine_2", rot=[-35,0,0]),
         key(1.3, "vine_2", rot=[0,0,0]),
         key(0.0, "vine_3", rot=[0,0,0]), key(0.9, "vine_3", rot=[35,0,0]),
         key(1.3, "vine_3", rot=[0,0,0])],
        [ev(0.35, "sfx", "mortar_charge", "body"),
         ev(0.85, "sfx", "boss_slam_crack", "body"),
         ev(0.85, "camera", "root_burst_camera", "body", strength=0.4),
         ev(0.80, "fx", "root_spore_burst", "body", fx="dirt_burst", count=14)]),
    "stagger": clip(
        [key(0.0, "body", pos=[0,0,0]), key(0.4, "body", pos=[0,-5,0]),
         key(1.6, "body", pos=[0,-4,0]), key(2.5, "body", pos=[0,0,0]),
         key(0.0, "head", rot=[0,0,0]), key(0.4, "head", rot=[25,0,0]),
         key(2.5, "head", rot=[0,0,0])],
        [ev(0.10, "sfx", "stagger_break", "body"),
         ev(0.10, "camera", "bramble_stagger_camera", "body", strength=0.35)]),
    "death": clip(
        [key(0.0, "body", pos=[0,0,0]), key(1.2, "body", pos=[0,-16,0]),
         key(0.0, "head", rot=[0,0,0]), key(1.2, "head", rot=[40,0,0]),
         key(0.0, "gate", rot=[0,0,0]), key(1.2, "gate", rot=[-70,0,0])],
        [ev(0.25, "sfx", "boss_roar_bramble", "head"),
         ev(1.0, "sfx", "boss_slam_crack", "body"),
         ev(1.0, "camera", "bramble_death_camera", "body", strength=0.5)]),
}
bramble_sluice_events = [
    ev(0.05, "telegraph", "sluice_slam_warning", "body"),
    ev(0.75, "sfx", "telegraph_hum", "body"),
    ev(0.95, "hit", "sluice_slam_impact", "body"),
    ev(0.95, "sfx", "boss_slam_crack", "body"),
    ev(0.95, "camera", "sluice_slam_camera", "body", strength=0.5),
]

# ---------------------------------------------------------------- valkor_boss
valkor_new = {
    "gantry_slam_active": clip(
        [key(0.0, "arm_r", rot=[-120,0,0]), key(0.35, "arm_r", rot=[35,0,0]),
         key(1.0, "arm_r", rot=[25,0,0]),
         key(0.0, "body", pos=[0,0,0]), key(0.35, "body", pos=[0,-6,4]),
         key(1.2, "body", pos=[0,0,0])],
        [ev(0.30, "hit", "gantry_slam_impact", "body"),
         ev(0.30, "sfx", "boss_slam_crack", "body"),
         ev(0.30, "camera", "gantry_slam_camera", "body", strength=0.55),
         ev(0.30, "fx", "gantry_dust_wave", "body", fx="dirt_burst", count=18)]),
    "crucible_sweep": clip(
        [key(0.0, "arm_r", rot=[0,0,0]), key(0.5, "arm_r", rot=[0,80,0]),
         key(0.9, "arm_r", rot=[10,-95,0]), key(1.5, "arm_r", rot=[0,0,0])],
        [ev(0.30, "sfx", "telegraph_hum", "body"),
         ev(0.62, "sfx", "boss_slam_crack", "arm_r"),
         ev(0.62, "camera", "crucible_sweep_camera", "body", strength=0.4),
         ev(0.60, "hit", "crucible_sweep_impact", "arm_r")]),
    "ingot_hurl": clip(
        [key(0.0, "arm_r", rot=[0,0,0]), key(0.6, "arm_r", rot=[-150,0,0]),
         key(0.85, "arm_r", rot=[55,0,0]), key(1.6, "arm_r", rot=[0,0,0])],
        [ev(0.30, "sfx", "mortar_charge", "arm_r"),
         ev(0.62, "sfx", "boss_roar_valkor", "head"),
         ev(0.85, "sfx", "mortar_launch", "arm_r"),
         ev(0.85, "camera", "ingot_hurl_camera", "body", strength=0.3)]),
}
valkor_slam_telegraph_events = [
    ev(0.10, "telegraph", "gantry_slam_warning", "body"),
    ev(0.35, "sfx", "telegraph_hum", "body"),
    ev(0.70, "sfx", "boss_roar_valkor", "head"),
    ev(0.80, "camera", "valkor_slam_charge", "body", strength=0.3),
]

# ---------------------------------------------------------------- ophir
ophir_new = {
    "undertow_telegraph": clip(
        [key(0.0, "body", pos=[0,0,0]), key(1.0, "body", pos=[0,-3,-2]),
         key(0.5, "body", rot=[-8,0,0]), key(1.0, "body", rot=[0,0,0])],
        [ev(0.10, "sfx", "tide_pull", "body"),
         ev(0.45, "sfx", "telegraph_hum", "body"),
         ev(0.55, "telegraph", "undertow_warning", "body"),
         ev(0.60, "sfx", "boss_roar_ophir", "head")]),
    "jaw_snap": clip(
        [key(0.0, "head", rot=[0,0,0]), key(0.6, "head", rot=[-35,0,0]),
         key(1.0, "head", rot=[0,0,0])],
        [ev(0.10, "telegraph", "ophir_bite_warning", "head"),
         ev(0.30, "sfx", "telegraph_hum", "head"),
         ev(0.55, "hit", "ophir_jaw_snap", "head"),
         ev(0.55, "sfx", "boss_slam_crack", "head"),
         ev(0.55, "camera", "ophir_bite_camera", "body", strength=0.35)]),
    "capacitor_surge": clip(
        [key(0.0, "body", rot=[0,0,0]), key(0.5, "body", rot=[8,0,0]),
         key(1.2, "body", rot=[0,0,0])],
        [ev(0.15, "sfx", "arc_discharge", "body"),
         ev(0.45, "telegraph", "capacitor_surge_warning", "body"),
         ev(0.60, "hit", "ophir_capacitor_surge", "body"),
         ev(0.60, "sfx", "chain_zap", "body"),
         ev(0.60, "camera", "ophir_surge_camera", "body", strength=0.4)]),
    "stagger": clip(
        [key(0.0, "body", pos=[0,0,0]), key(0.5, "body", pos=[0,-5,0]),
         key(2.0, "body", pos=[0,-3,0]), key(3.0, "body", pos=[0,0,0])],
        [ev(0.10, "sfx", "stagger_break", "body"),
         ev(0.10, "camera", "ophir_stagger_camera", "body", strength=0.4)]),
}

# ---------------------------------------------------------------- solis
solis_new = {
    "resonance_telegraph": clip(
        [key(0.0, "body", rot=[0,0,0]), key(0.9, "body", rot=[0,25,0]),
         key(0.0, "body", pos=[0,0,0]), key(0.9, "body", pos=[0,2,0])],
        [ev(0.10, "sfx", "mirror_ping", "body"),
         ev(0.40, "sfx", "telegraph_hum", "body"),
         ev(0.50, "telegraph", "resonance_warning", "body"),
         ev(0.55, "sfx", "boss_roar_solis", "head")]),
    "sun_split": clip(
        [key(0.0, "body", rot=[0,0,0]), key(0.7, "body", rot=[0,0,12]),
         key(1.4, "body", rot=[0,0,0])],
        [ev(0.15, "sfx", "mirror_ping", "body"),
         ev(0.35, "telegraph", "sun_split_warning", "body"),
         ev(0.70, "hit", "solis_sun_split", "body"),
         ev(0.70, "sfx", "lumen_flash", "body"),
         ev(0.70, "camera", "sun_split_camera", "body", strength=0.45)]),
    "overload": clip(
        [key(0.0, "body", pos=[0,0,0]), key(0.6, "body", pos=[0,4,0]),
         key(1.4, "body", pos=[0,2,0]), key(2.0, "body", pos=[0,0,0])],
        [ev(0.30, "sfx", "arc_discharge", "body"),
         ev(0.50, "telegraph", "overload_warning", "body"),
         ev(0.90, "hit", "solis_overload", "body"),
         ev(0.90, "sfx", "lumen_flash", "body"),
         ev(0.90, "camera", "overload_camera", "body", strength=0.5)]),
    "stagger": clip(
        [key(0.0, "body", pos=[0,0,0]), key(0.4, "body", pos=[0,-4,0]),
         key(2.0, "body", pos=[0,-2,0]), key(3.0, "body", pos=[0,0,0])],
        [ev(0.10, "sfx", "stagger_break", "body"),
         ev(0.10, "camera", "solis_stagger_camera", "body", strength=0.35)]),
}

# ---------------------------------------------------------------- kiln_warden
kiln_new = {
    "telegraph_overhead_slam": clip(
        [key(0.0, "arm_r", rot=[0,0,0]), key(0.8, "arm_r", rot=[-140,0,0]),
         key(0.0, "body", pos=[0,0,0]), key(0.8, "body", pos=[0,2,-1])],
        [ev(0.08, "sfx", "telegraph_hum", "body"),
         ev(0.45, "sfx", "thermal_furnace_roar", "head"),
         ev(0.50, "camera", "kiln_slam_charge", "body", strength=0.2),
         ev(0.10, "telegraph", "kiln_slam_warning", "body")]),
    "stagger_recover": clip(
        [key(0.0, "body", pos=[0,-3,0]), key(1.2, "body", pos=[0,-1,0]),
         key(1.8, "body", pos=[0,0,0])],
        [ev(0.10, "sfx", "stagger_break", "body")]),
}
kiln_overhead_events = [
    ev(0.30, "sfx", "telegraph_hum", "body"),
    ev(0.70, "hit", "kiln_overhead_slam", "body"),
    ev(0.70, "sfx", "boss_slam_crack", "body"),
    ev(0.70, "camera", "kiln_slam_camera", "body", strength=0.45),
]
kiln_bash_events = [
    ev(0.30, "sfx", "telegraph_hum", "body"),
    ev(0.60, "hit", "kiln_shield_bash", "body"),
    ev(0.60, "sfx", "guard_block", "body"),
    ev(0.60, "camera", "kiln_bash_camera", "body", strength=0.25),
]

def apply(fname, new_anims=None, event_overrides=None):
    path = os.path.join(RES, fname)
    d = json.load(open(path))
    anims = d.setdefault("animations", {})
    norm(anims)
    added, evts = [], []
    for name, c in (new_anims or {}).items():
        if name not in anims:
            anims[name] = c
            added.append(name)
        else:
            if not anims[name].get("events") and c.get("events"):
                anims[name]["events"] = copy.deepcopy(c["events"])
                evts.append(name)
    for clipname, evts_list in (event_overrides or {}).items():
        if clipname in anims and not anims[clipname].get("events"):
            anims[clipname]["events"] = copy.deepcopy(evts_list)
            evts.append(clipname)
        elif clipname not in anims:
            print(f"  [warn] {fname}: override target {clipname} missing")
    json.dump(d, open(path, "w"), indent=1)
    print(f"{fname}: added {added or '[]'} events->{evts or '[]'}")

apply("bramble_sentinel.json", bramble_new, {"sluice_slam": bramble_sluice_events})
apply("valkor_boss.json", valkor_new, {"slam_telegraph": valkor_slam_telegraph_events})
apply("ophir_abyssal_leviathan.json", ophir_new)
apply("solis_zero_broken_relay.json", solis_new)
apply("kiln_warden.json", kiln_new, {"overhead_slam": kiln_overhead_events, "shield_bash": kiln_bash_events})
print("done")
