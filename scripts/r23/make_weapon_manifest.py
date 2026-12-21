#!/usr/bin/env python3
"""R23 W5: the WEAPON BRIDGE MANIFEST (WB-01).

Enumerates the 1.0 weapon-bridge surface - the seven melee FSM families and
the three ranged families (the projectile carriers) - with, per entry:
  * the on-disk boxmodel keys per mk (exactly what WeaponLoadout resolves:
    familyWeaponModel for the seven, headModelFor for the ranged heads),
  * the release tag (weapons.json),
  * the moveset + the authoritative attack clip (attacks.json anim.clip) and
    the DECLARED fallback clip alias when no authored clip exists,
  * modelStatus: "resolved" (real boxmodel document on disk) or
    "fallback-declared" (reported here, never silent - WB-05).

The battery (HeadlessTest wb01..06) cross-checks EVERY claim against the
live engine resolvers, so a silent drift between manifest and engine fails
the gate. Output: src/main/resources/data/weapon_bridge_manifest.json.
"""
import json
from pathlib import Path

RES = Path("/home/z/my-project/blockforge/src/main/resources")
weapons = {w["key"]: w for w in json.load(open(RES / "weapons.json"))["weapons"]}
attacks = json.load(open(RES / "attacks.json"))
box = {p.stem for p in (RES / "boxmodels").glob("*.json")}

# the engine resolvers, replicated EXACTLY (WeaponLoadout.java):
HEADS = {  # headModelFor (mk 1..3)
    "kinetic_rim_caster": ["wpn_rim_caster_mk1", "wpn_rim_caster_mk2_gyro", "wpn_rim_caster_mk3_arch"],
    "seam_pinner": ["wpn_seam_pinner_mk1", "wpn_seam_pinner_mk2_cap", "wpn_seam_pinner_mk3_collar"],
    "hydraulic_anvil_clamp": ["wpn_anvil_clamp_mk1_copy", "wpn_anvil_clamp_mk2_rams_copy", "wpn_anvil_clamp_mk3_core_copy"],
}
FAMILY = {  # familyWeaponModel (mk 1..3)
    "crucible_vacuum_forge": ["wpn_vacuum_forge_mk1", "wpn_vacuum_forge_mk2_crucible", "wpn_vacuum_forge_mk3_thrusters"],
    "heliostat_prism_loom": ["wpn_prism_loom_mk1", "wpn_prism_loom_mk2_carousel", "wpn_prism_loom_mk3_petals"],
    "harmonic_gyro_vane": ["wpn_gyro_vane_mk1_copy", "wpn_gyro_vane_mk2_halo_copy", "wpn_gyro_vane_mk3_chimes_copy"],
    "ballast_winch_pendulum": ["wpn_ballast_pendulum_mk1_copy", "wpn_ballast_pendulum_mk2_flukes_copy", "wpn_ballast_pendulum_mk3_hydrojets_copy"],
    "induction_arc_bola": ["wpn_arc_bola_mk1_copy", "wpn_arc_bola_mk2_forks_copy", "wpn_arc_bola_mk3_cage_copy"],
    "fold_axis_singularity": ["wpn_fold_frame_mk1_copy", "wpn_fold_frame_mk2_gimbal_copy", "wpn_fold_frame_mk3_crown_copy"],
}
# the ranged families = the projectile carriers in weapons.json
RANGED = {k for k, w in weapons.items() if w.get("projectile")}
# the canon head attacks with AUTHORED clips (attacks.json anim.clip)
AUTHORED_CLIPS = {
    "hydraulic_anvil_clamp": "attack_maul_heavy",   # MAUL_HEAD moveset (cutter/pike/maul heads)
    "kinetic_rim_caster": "attack_cutter_light",   # CUTTER_HEAD moveset
    "seam_pinner": "attack_pike_thrust",            # PIKE_HEAD moveset
}
# Renderer.TP_CLIP_ALIASES - the DECLARED fallbacks (reported, never silent)
ALIAS_FALLBACK = {"attack": "attack_cutter_light", "attack_2": "attack_cutter_heavy"}

entries = []
for fam, w in sorted(weapons.items()):
    tier = "RANGED" if fam in RANGED else "MELEE"
    models = (HEADS.get(fam) or FAMILY.get(fam)) or []
    missing = [m for m in models if m not in box]
    entry = {
        "key": fam,
        "name": w.get("name", fam),
        "tier": tier,
        "release": w.get("release", "?"),
        "projectile": w.get("projectile", ""),
        "resolver": "headModelFor" if fam in HEADS else (
            "familyWeaponModel" if fam in FAMILY else "NONE"),
        "models": {f"mk{i+1}": models[i] for i in range(len(models))},
        "modelStatus": ("resolved" if models and not missing
                        else ("fallback-declared" if not models else "fallback-declared")),
        "missingModels": missing,
        "authoredClip": AUTHORED_CLIPS.get(fam, ""),
        "declaredClipFallback": ALIAS_FALLBACK,
    }
    entries.append(entry)

doc = {
    "format": "strata.weapon_bridge_manifest.v1",
    "comment": [
        "R23 W5 (WB-01): the weapon-bridge manifest for the seven 1.0 melee",
        "and three ranged FSM families. The battery cross-checks every model",
        "key through the LIVE WeaponLoadout resolvers + DesignBridge, so the",
        "manifest can never silently drift from the engine. cavitation_implosion_",
        "bell carries NO boxmodel yet: reported here (fallback-declared), never",
        "silently claimed (WB-05).",
    ],
    "families": entries,
}
out = RES / "data" / "weapon_bridge_manifest.json"
out.parent.mkdir(exist_ok=True)
out.write_text(json.dumps(doc, indent=1) + "\n")
print(f"[manifest] {len(entries)} families -> {out}")
for e in entries:
    print(f"  {e['key']:28s} {e['tier']:6s} release={e['release']:9s} "
          f"resolver={e['resolver']:18s} models={sum(1 for v in e['models'].values() if v)} "
          f"status={e['modelStatus']} clip={e['authoredClip'] or e['declaredClipFallback'].get('attack','-')}")
