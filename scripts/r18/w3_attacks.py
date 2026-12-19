#!/usr/bin/env python3
"""R18 W3 — append the anchor-boss + elite attack move sets to attacks.json.
AOE PARITY LAW respected on every entry: the telegraph reuses the hitbox
shape family + dims exactly. Telegraph >= 350 ms on every player-parryable
attack (F1/F5 laws of the R18 ops plan). Recovery punish windows 700-1200 ms
so aggression after a clean dodge is always rewarded."""
import json

P = "src/main/resources/attacks.json"
d = json.load(open(P))
existing = {a["id"] for a in d["attacks"]}

def con(atk_id, actor, radius, angle, tele, active, rec, dmg, poise, reach, swing, hit,
        element=None, parryable=True, pun=900, comment=None):
    a = {
        "id": atk_id, "actor": actor, "requiredState": "ANY",
        "startupMs": 0, "activeMs": active, "recoveryMs": rec,
        "damageScale": dmg, "poiseScale": poise, "reach": reach,
        "hitbox": {"shape": "CONE", "dims": {"radius": radius, "angleDeg": angle}},
        "telegraph": {"shape": "CONE", "dims": {"radius": radius, "angleDeg": angle},
                      "durationMs": tele},
        "anim": {"blendMs": 90},
        "audio": {"swing": swing, "hit": hit},
        "parryable": parryable, "dodgeable": True,
        "recoveryPunishMs": pun,
    }
    if element: a["element"] = element
    if comment: a["comment_live"] = comment
    return a

def circ(atk_id, actor, radius, tele, active, rec, dmg, poise, reach, swing, hit,
         element=None, parryable=True, pun=900, comment=None):
    a = {
        "id": atk_id, "actor": actor, "requiredState": "ANY",
        "startupMs": 0, "activeMs": active, "recoveryMs": rec,
        "damageScale": dmg, "poiseScale": poise, "reach": reach,
        "hitbox": {"shape": "CIRCLE", "dims": {"radius": radius}},
        "telegraph": {"shape": "CIRCLE", "dims": {"radius": radius},
                      "durationMs": tele},
        "anim": {"blendMs": 90},
        "audio": {"swing": swing, "hit": hit},
        "parryable": parryable, "dodgeable": True,
        "recoveryPunishMs": pun,
    }
    if element: a["element"] = element
    if comment: a["comment_live"] = comment
    return a

def ring(atk_id, actor, inner, outer, tele, active, rec, dmg, poise, swing, hit,
         element=None, pun=900, comment=None):
    a = {
        "id": atk_id, "actor": actor, "requiredState": "ANY",
        "startupMs": 0, "activeMs": active, "recoveryMs": rec,
        "damageScale": dmg, "poiseScale": poise, "reach": outer,
        "hitbox": {"shape": "RING", "dims": {"innerRadius": inner, "outerRadius": outer}},
        "telegraph": {"shape": "RING", "dims": {"innerRadius": inner, "outerRadius": outer},
                      "durationMs": tele},
        "anim": {"blendMs": 90},
        "audio": {"swing": swing, "hit": hit},
        "parryable": False, "dodgeable": True,
        "recoveryPunishMs": pun,
    }
    if element: a["element"] = element
    if comment: a["comment_live"] = comment
    return a

NEW = [
    # ---- Act I: Bramble Sentinel (bespoke machine stays the damage authority)
    circ("bramble_floodgate_slam", "mob:BRAMBLE_SENTINEL", 3.4, 700, 150, 1150,
         10, 35, 3.4, "telegraph_hum", "boss_slam_crack",
         comment="Bramble's bespoke sluice-slam machine stays the damage authority; the volume is the telegraph decal + amber flip."),
    con("bramble_vine_whip_lash", "mob:BRAMBLE_SENTINEL", 4.2, 70, 550, 120, 800,
        7, 20, 4.2, "telegraph_hum", "hit",
        comment="Wide arm-vine sweep; 550 ms legible windup."),
    ring("bramble_root_burst", "mob:BRAMBLE_SENTINEL", 1.5, 5.5, 850, 100, 1000,
         8, 18, "mortar_charge", "slam",
         comment="Root spore burst around the boss - dodge OUT, unparryable AOE with 850 ms ground warning."),
    # ---- Act II: Valkor (gantry slam exists) — crucible sweep + ingot hurl
    con("valkor_crucible_sweep", "mob:VALKOR_IRON_COLOSSUS", 5.5, 100, 600, 140, 1200,
        12, 40, 5.5, "telegraph_hum", "boss_slam_crack",
        comment="Crucible-arm wide sweep; damage applied by the bespoke path at attackState land."),
    con("valkor_ingot_hurl", "mob:VALKOR_IRON_COLOSSUS", 12.0, 18, 900, 200, 1100,
        9, 15, 12.0, "mortar_charge", "mortar_launch",
        comment="Molten ingot lob at range; narrow long-throw cone."),
    # ---- Act III: Ophir (jaw_snap/close + capacitor surge/ranged + undertow)
    con("ophir_jaw_snap", "mob:OPHIR_LEVIATHAN", 3.5, 60, 600, 150, 900,
        14, 30, 3.5, "telegraph_hum", "boss_slam_crack",
        comment="The leviathan's bite (bespoke attackState 1 stays the damage authority)."),
    ring("ophir_capacitor_surge", "mob:OPHIR_LEVIATHAN", 2.0, 6.5, 900, 120, 1100,
         12, 20, "arc_discharge", "chain_zap", element="ARC",
         comment="Arc ring from the dorsal capacitors while they are live (severing one kills this attack)."),
    circ("ophir_undertow_drag", "mob:OPHIR_LEVIATHAN", 5.0, 1000, 200, 1000,
         6, 12, 5.0, "tide_pull", "water_splash",
         comment="Undertow cell around the serpent - drags the swimmer toward the maw (bespoke path applies the pull)."),
    # ---- Act IV: Solis-Zero (sun_split/long + overload/short + resonance)
    con("solis_mirror_beam_sweep", "mob:SOLIS_ZERO", 14.0, 30, 800, 200, 1000,
        12, 15, 14.0, "mirror_ping", "lumen_flash", element="LUMEN",
        comment="Her split beam: parryable (Abyssal Lens fantasy) and mirror-reflectable by the arena panels."),
    ring("solis_petal_shatter_ring", "mob:SOLIS_ZERO", 1.5, 7.0, 700, 100, 900,
         10, 18, "lumen_flash", "lumen_flash", element="LUMEN",
         comment="Shatters a mirror petal into an outward ring; mirrors can absorb it."),
    circ("solis_resonance_pulse", "mob:SOLIS_ZERO", 5.0, 600, 150, 850,
         8, 22, 5.0, "telegraph_hum", "overcrit",
         comment="Close-range resonance burst when the player hugs the core."),
    # ---- Kiln Warden (crucible slam exists) — shield bash + thermal vent
    con("kiln_warden_shield_bash", "mob:KILN_WARDEN", 3.2, 80, 450, 100, 700,
        6, 25, 3.2, "telegraph_hum", "guard_block",
        comment="Floodgate shield check-bash; opens the furnace door briefly."),
    ring("kiln_warden_vent_burst", "mob:KILN_WARDEN", 1.0, 4.5, 500, 100, 800,
         5, 10, "steam_vent", "steam_vent", element="THERMAL",
         comment="Chest fire-grate vent burst (the Wet->Steam counterplay window)."),
    # ---- Elites (the R18 attack loops are new - they could not attack before)
    ring("foreman_mortar_lob", "mob:FURNACE_FOREMAN_K9", 2.0, 6.0, 800, 100, 1000,
         8, 12, "mortar_charge", "thermal_slam", element="THERMAL",
         comment="Slag-mortar lob from the left arm caste (elite foreman)."),
    con("foreman_poker_ram", "mob:FURNACE_FOREMAN_K9", 4.0, 50, 500, 120, 700,
        7, 25, 4.0, "rebar_charge", "hit",
        comment="Right poker-ram: the punish opener after its windup."),
    con("warden_chain_anchor_sweep", "mob:BATHYSPHERE_WARDEN", 4.5, 120, 650, 130, 900,
        9, 22, 4.5, "tide_pull", "boss_slam_crack",
        comment="Twin chain-anchor wide sweep (bathysphere warden)."),
    con("warden_linked_lunge", "mob:TWIN_RELAY_WARDEN", 5.0, 40, 550, 120, 750,
        8, 18, 5.0, "arc_discharge", "hit", element="ARC",
        comment="Linked arc lunge; faster while the tether is alive."),
    con("warden_beam_pulse", "mob:TWIN_RELAY_WARDEN", 10.0, 25, 750, 150, 900,
        7, 10, 10.0, "mirror_ping", "lumen_flash", element="LUMEN",
        comment="Tether-beam pulse toward the player (break LOS with pillars to sever)."),
]

added = 0
for a in NEW:
    if a["id"] not in existing:
        d["attacks"].append(a)
        added += 1
json.dump(d, open(P, "w"), indent=1)
print(f"attacks.json: +{added} new defs ({len(d['attacks'])} total)")
