#!/usr/bin/env python3
"""ROUND 7B task 7B-b - weapon provenance dump (read-only audit).

Selected weapon: CUTTER BLADE (item `cutter_blade`, family `kinetic_rim_caster`,
held rig `wpn_rim_caster_mk1`) + host/module assets.

Collects for every associated asset:
  id + expected version (upload-bundle manifest names / repo manifests),
  runtime resolution path (CWD sidecar vs classpath, empirically checked),
  size + SHA-256,
  loader class#method + file:line,
  format consumed,
  provenance classification (cross-checked against /home/z/my-project/audit_assets
  and /home/z/my-project/upload zips).

Output: /home/z/my-project/work/round7b/weapon/provenance.json
"""
import hashlib
import json
import os
import re
import zipfile
from pathlib import Path

REPO = Path("/home/z/my-project/blockforge")
RES = REPO / "src/main/resources"
AUDIT = Path("/home/z/my-project/audit_assets")
UPLOAD = Path("/home/z/my-project/upload")
OUT = Path("/home/z/my-project/work/round7b/weapon")
OUT.mkdir(parents=True, exist_ok=True)

WEAPON = {
    "item_key": "cutter_blade",
    "family_key": "kinetic_rim_caster",
    "rig_keys": ["wpn_rim_caster_mk1", "wpn_rim_caster_mk2_gyro", "wpn_rim_caster_mk3_arch"],
    "capacitor_default": "strata_core",
    "capacitor_alternates": ["thermal_cell", "arc_cell", "lumen_cell"],
    "relic_default": "wardens_lamp",
    "relic_alternates": ["dynamo_core_relic", "abyssal_lens", "resonance_keystone", "aqueduct_blueprint"],
    "rig_bound_pngs": {
        "166": "soot_basalt_masonry.png",
        "224": "buttress_cedar_log_top.png",
        "226": "buttress_cedar_log_side.png",
        "250": "cast_iron_plate.png",
        "295": "poured_concrete_rebar.png",
    },
}


def sha256(p: Path):
    h = hashlib.sha256()
    with open(p, "rb") as f:
        for chunk in iter(lambda: f.read(1 << 16), b""):
            h.update(chunk)
    return h.hexdigest()


def manifest_version_in_zips(stem: str):
    """Look for `<stem>_v<digit>` style versioned names inside the upload zips."""
    found = []
    for zp in sorted(UPLOAD.glob("*-assets_head_*.zip")):
        try:
            with zipfile.ZipFile(zp) as z:
                for n in z.namelist():
                    base = n.rsplit("/", 1)[-1]
                    m = re.match(rf"^{re.escape(stem)}_v(\d+)\.(png|json|boxmodel\.json)$", base)
                    if m:
                        found.append({"zip": zp.name, "member": n, "version": f"v{m.group(1)}"})
        except Exception as e:
            found.append({"zip": zp.name, "error": str(e)})
    return found


def loader_lines(rel_java: str, needles):
    """Return file:line for each needle regex found in a java file (1-based)."""
    p = REPO / rel_java
    out = {}
    if p.exists():
        for i, line in enumerate(p.read_text(errors="replace").splitlines(), 1):
            for nd in needles:
                if re.search(nd, line) and nd not in out:
                    out[nd] = f"{rel_java}:{i}"
    return out


def classify(stem: str, kind: str):
    """Cross-check against audit_assets/final_classification.json + bundle dirs."""
    fc = json.loads((AUDIT / "final_classification.json").read_text())
    row = next((r for r in fc["rows"] if r.get("name") == stem), None)
    matched = None
    # byte-identical match inside one of the extracted audit zips?
    for zdir, suffix in (("zip83", ".png"), ("zip108", ".json"), ("zip247", ".json")):
        d = AUDIT / zdir / stem
        if d.is_dir():
            for cand in sorted(d.iterdir()):
                repo_file = (RES / "textures" / f"{stem}.png") if kind == "png" else (RES / "boxmodels" / f"{stem}.json")
                if repo_file.exists() and cand.is_file() and sha256(cand) == sha256(repo_file):
                    matched = f"{zdir}/{stem}/{cand.name} (byte-identical)"
                    break
    return {"final_classification": row, "byteIdenticalMatch": matched}


def main():
    report = {"weapon": WEAPON, "generated_by": "scripts/round7b/weapon_provenance_dump.py", "assets": []}

    # ---- empirical runtime resolution: production CWD = blockforge/ ----
    cwd_probe = {}
    for rel in ["boxmodels", "boxmodels/materials", "textures", "textures/materials.txt",
                "items.json", "weapons.json"]:
        cwd_probe[rel] = (REPO / rel).exists()
    report["productionCwd"] = str(REPO)
    report["cwdSidecarExists"] = cwd_probe
    report["layerPrecedence"] = {
        "rule": "Round 4 FIX 2 merge: CWD sidecar wins per key; classpath fills the rest",
        "evidence_files": [
            "src/main/java/bf/gfx/DesignBridge.java:412-477 (loadMaterialManifests)",
            "src/main/java/bf/gfx/DesignBridge.java:253-272 (loadAll CWD boxmodels)",
            "src/main/java/bf/gfx/Atlas.java:1427-1492 (materialStemList/classpathMaterialStems)",
        ],
        "empirical": {
            "production_run": "work/round7b/weapon/runtime_capture.json -> cwdSidecarProbe all False -> classpath layer wins",
            "sidecar_run": "work/round7b/weapon/sidecar_run/runtime_capture.json -> CWD boxmodels/materials/grid_lamp.json "
                           "overrode classpath slots AND CWD wpn_rim_caster_mk1.json replaced the rig "
                           "(rimCasterModelName_effective='wpn_rim_caster_mk1 (ROUND7B SIDECAR OVERRIDE)')",
        },
    }

    # ---- item / catalog / rig assets ----
    assets = []

    def add(kind, key, path, loader, fmt, version_src):
        p = Path(path)
        e = {
            "kind": kind, "key": key, "runtimePath": str(path),
            "exists": p.exists(), "bytes": p.stat().st_size if p.exists() else None,
            "sha256": sha256(p) if p.exists() else None,
            "loader": loader, "format": fmt, "expectedVersionSource": version_src,
            "uploadZipVersionHits": manifest_version_in_zips(key),
        }
        e["classification"] = classify(key, "png" if str(kind).startswith("png") else "json")
        assets.append(e)

    add("item catalog (host family def)", "kinetic_rim_caster", RES / "weapons.json",
        "bf.game.WeaponMk.ensureLoaded -> getResourceAsStream(/weapons.json) (WeaponMk.java:27); "
        "items registered by bf.game.ItemRegistry.registerStrataWeapons (ItemRegistry.java:94-118, ids from 5000)",
        "JSON catalog strata.weapons.v1", "weapons.json 'format' field; zip upload 108/247 JSON heads")
    add("item catalog (all items incl. cutter_blade + modules)", "items.json", RES / "items.json",
        "bf.game.ItemRegistry.load -> CWD items.json first, else getResourceAsStream(/items.json) (ItemRegistry.java:42-51)",
        "JSON items list (v1, ids 1100+)", "items.json 'key' fields")
    add("held rig boxmodel", "wpn_rim_caster_mk1", RES / "boxmodels/wpn_rim_caster_mk1.json",
        "bf.gfx.DesignBridge.loadAll -> boxmodels/_manifest.txt loop (DesignBridge.java:382-400) -> parseV1 "
        "(DesignBridge.java:595-690); resolved for render by DesignBridge.modelForRender (DesignBridge.java:503-517); "
        "requested by bf.item.WeaponLoadout.headModelFor (WeaponLoadout.java:70-95) via bf.gfx.HandRenderer.headRigFor "
        "(HandRenderer.java:420-443)",
        "boxmodel designbridge.boxmodel.v1 (origin/size in 1/16-voxel units, NO uv fields)",
        "audit_assets/zip247/MANIFEST.txt: 'wpn_rim_caster_mk1 - wpn_rim_caster_mk1_v1.boxmodel.json (v1)'")
    add("held rig boxmodel", "wpn_rim_caster_mk2_gyro", RES / "boxmodels/wpn_rim_caster_mk2_gyro.json",
        "same DesignBridge._manifest.txt path; WeaponLoadout.headModelFor(id,2)", "designbridge.boxmodel.v1",
        "audit_assets/zip247 (asset batch)")
    add("held rig boxmodel", "wpn_rim_caster_mk3_arch", RES / "boxmodels/wpn_rim_caster_mk3_arch.json",
        "same DesignBridge._manifest.txt path; WeaponLoadout.headModelFor(id,3)", "designbridge.boxmodel.v1",
        "audit_assets/zip247 (asset batch)")
    add("model manifest (loads every wpn_*)", "_manifest.txt", RES / "boxmodels/_manifest.txt",
        "bf.gfx.DesignBridge.loadAll (DesignBridge.java:382-400)",
        "text manifest, one boxmodel key per line", "generated from resources dir")
    add("module item (default CAPACITOR)", "strata_core", RES / "items.json",
        "bf.game.ItemRegistry.parse (ItemRegistry.java:120-188); icon = procedural Atlas.paintItemIcon CORE diamond "
        "(Atlas.java:1521-1539); atlas item-icon layer baked at bake() (Atlas.java:1291-1304)",
        "JSON item def (Category CORE, paintBase/paintAccent only - no PNG)", "items.json")
    add("module item (default RELIC)", "wardens_lamp", RES / "items.json",
        "bf.game.ItemRegistry.parse; icon = procedural paintItemIcon; relic field 'wardens_lamp' (items.json L300)",
        "JSON item def (Category CORE)", "items.json")
    for alt in WEAPON["capacitor_alternates"]:
        add("module item (alternate CAPACITOR)", alt, RES / "items.json",
            "bf.game.ItemRegistry.parse; capacitor {element,share} parsed at ItemRegistry.java:156-162",
            "JSON item def (Category MATERIAL + capacitor block)", "items.json")
    for alt in WEAPON["relic_alternates"]:
        add("module item (alternate RELIC)", alt, RES / "items.json",
            "bf.game.ItemRegistry.parse; relic key parsed at ItemRegistry.java:164", "JSON item def (Category CORE)",
            "items.json")

    # textures actually bound to the rig (runtime layer->png, from runtime_capture.json)
    cap = OUT / "runtime_capture.json"
    layer_owner = {}
    if cap.exists():
        capd = json.loads(cap.read_text())
        layer_owner = capd.get("layers", {}).get("ownerByLayer", {})
    for layer, stem_png in WEAPON["rig_bound_pngs"].items():
        add("png texture (borrowed block art)", stem_png[:-4], RES / "textures" / stem_png,
            "bf.gfx.Atlas.loadPngTile -> CWD textures/ first else getResourceAsStream(/textures/) (Atlas.java:151-163); "
            "painted into atlas layer at Atlas.bake png branch (Atlas.java:1107-1126); block binding via "
            "blocks.json 'paint':'png' texture field; rig -> block anchor via DesignBridge.resolveMaterials "
            "(DesignBridge.java:859-889); atlas layer " + layer + " owner=" + layer_owner.get(layer, "?"),
            "PNG 16x16 RGBA8 (resized to 16x16 only if larger - Atlas.java:168-174; not triggered: all are native 16x16)",
            "audit_assets/zip83/<stem>/<stem>_vN.png versioned names")
    add("procedural layer (NO PNG)", "relay_pylon (procedural metal/machine_glow)", RES / "blocks.json",
        "Atlas.paint case 'metal'/'machine_glow' (Atlas.java:530+, case at ~L1050-1101); block def relay_pylon id 119 "
        "textures.top/side/base #5a6a7a/#ffb830 seeds 81-83",
        "procedural 16x16 bake from blocks.json params (no PNG file exists)",
        "blocks.json texture params (base/accent/spread/seed)")

    # weapon icon fact: no dedicated weapon icon PNG exists
    report["iconFact"] = {
        "headItemIcon": "cutter_blade id 1112 -> ItemIcons.resolve falls to GLYPH 'sword' "
                        "(ItemIcons.java:204-238; WEAPON_MODEL_PREFIX keys are FAMILY keys, head item keys absent) "
                        "- runtime_capture.json iconPath {kind: GLYPH, glyphKey: sword, geometryQuads: 8}",
        "familyItemIcon": "kinetic_rim_caster id 5000 -> Kind.MODEL wpn_rim_caster_mk1 projected to flat colored quads "
                          "(ItemIcons.projectModel ItemIcons.java:351-408) - samples NO texture",
        "hudDraw": "bf.gfx.Hud.java:488-497 ItemIcons.draw (Ui2D quads; no texture sampling for items>=1000)",
        "dedicatedWeaponPng": "NONE - no wpn_*.png / cutter*.png exists in textures/ (86 pngs are block/material art); "
                              "prompt candidate arc_conduit_core.png verified as BLOCK art "
                              "(blocks.json:5407 'arc_conduit_core' texture at :5418), not a weapon asset",
    }

    # zip inventory cross-check
    report["uploadZipInventory"] = [p.name for p in sorted(UPLOAD.glob("*.zip"))]
    report["auditBundleDirs"] = [p.name for p in AUDIT.iterdir() if p.is_dir()]
    report["assets"] = assets

    out = OUT / "provenance.json"
    out.write_text(json.dumps(report, indent=1))
    print(f"[provenance] wrote {out}  ({len(assets)} assets)")
    for a in assets:
        print(f"  {a['kind']:38s} {a['key']:28s} bytes={a['bytes']} sha256={a['sha256'][:16] if a['sha256'] else None}... "
              f"zipver={a['uploadZipVersionHits'][:1]}")


if __name__ == "__main__":
    main()
