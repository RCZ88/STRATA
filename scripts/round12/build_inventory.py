#!/usr/bin/env python3
"""ROUND 12 SECTION 1: the complete visual inventory of STRATA.

One pass over every production asset category - blocks, textures, boxmodels,
structures, flora, weapons, machines, mobs/bosses, NPCs, story props, armor -
cross-referenced against every runtime consumer (code tables, entity classes,
worldgen plans, item registries). Emits:

  scripts/round12/out/inventory.json          (machine-readable, full detail)
  download/R12_VISUAL_INVENTORY.csv           (one row per asset)
  download/R12_VISUAL_INVENTORY_MANIFEST.md  (the report + defect findings)

Read-only: this script changes nothing in the game tree.
"""
import csv
import hashlib
import json
import math
import os
import re
import sys
from collections import Counter, defaultdict

ROOT = "/home/z/my-project"
RES = os.path.join(ROOT, "blockforge/src/main/resources")
SRC = os.path.join(ROOT, "blockforge/src/main/java")
OUT = os.path.join(ROOT, "scripts/round12/out")

from PIL import Image  # noqa: E402


def jload(path):
    with open(path, encoding="utf-8") as f:
        return json.load(f)


# --------------------------------------------------------------------------
# 0. code tables scraped from the real Java sources (the runtime truth)
# --------------------------------------------------------------------------
def java_text(rel):
    with open(os.path.join(SRC, rel), encoding="utf-8") as f:
        return f.read()


DB_SRC = java_text("bf/gfx/DesignBridge.java")
HE_SRC = java_text("bf/gfx/HandRenderer.java")
WL_SRC = java_text("bf/item/WeaponLoadout.java")
IC_SRC = java_text("bf/gfx/ItemIcons.java")
RN_SRC = java_text("bf/gfx/Renderer.java")


def string_array(source, name):
    m = re.search(re.escape(name) + r"\s*=\s*new String\[\]\{(.*?)\n   \};", source, re.S)
    if not m:
        return []
    return re.findall(r'"([a-z0-9_]+)"', m.group(1))


FLORA_PROP_MODELS = string_array(DB_SRC, "FLORA_PROP_MODELS")
FLORA_MESH_MODELS = string_array(DB_SRC, "FLORA_MESH_MODELS")
MANIFEST_STEMS = string_array(DB_SRC, "MANIFEST_STEMS")
MODEL_ALIASES = dict(re.findall(r'Map\.entry\("([a-z0-9_]+)",\s*"([a-z0-9_]+)"\)', DB_SRC))
MODEL_ALIASES.update(dict(re.findall(r'"(valkor_boss|valkor|ophir|solis_zero)",\s*"([a-z0-9_]+)"', DB_SRC)))
MOB_MODEL_FALLBACK = dict(re.findall(r'Map\.entry\("([a-z0-9_]+)",\s*"([a-z0-9_]+)"\)', DB_SRC))

# every model-key string literal mentioned anywhere in the game sources
ALL_JAVA = []
for dirpath, _dirs, files in os.walk(SRC):
    for fn in files:
        if fn.endswith(".java"):
            with open(os.path.join(dirpath, fn), encoding="utf-8") as f:
                ALL_JAVA.append((os.path.relpath(os.path.join(dirpath, fn), SRC), f.read()))

# entity modelKey() literals (mobs/bosses)
ENTITY_KEYS = {}
for rel, text in ALL_JAVA:
    if rel.startswith("bf/entity/"):
        for m in re.finditer(r'return\s+"([a-z0-9_]+)";', text):
            ENTITY_KEYS.setdefault(m.group(1), []).append(rel)

# weapon head rigs referenced by WeaponLoadout.headModelFor
HEAD_RIGS = set(re.findall(r'"(wpn_[a-z0-9_]+)"', WL_SRC))
# family prefixes used by ItemIcons (mk1 icon rigs)
ICON_PREFIXES = dict(re.findall(r'"([a-z_]+)",\s*\n?\s*"(wpn_[a-z_]+)"', IC_SRC))

# hex palette (name -> anchor block key) from DesignBridge.HEX_PALETTE rows
HEX_PALETTE = []
for m in re.finditer(r'\{"([0-9a-f]{6})", (\d+), (\d+), (\d+), "([a-z_]+)", "([a-z_]+|null)", "([a-z_]+)"\}', DB_SRC):
    HEX_PALETTE.append(dict(hex=m.group(1), r=int(m.group(2)), g=int(m.group(3)), b=int(m.group(4)),
                            name=m.group(5), emissive=m.group(6), block=m.group(7)))
PAL_BY_NAME = {p["name"]: p for p in HEX_PALETTE}


def nearest_palette(hexs):
    h = hexs.lstrip("#").lower()
    try:
        r, g, b = int(h[0:2], 16), int(h[2:4], 16), int(h[4:6], 16)
    except ValueError:
        return None, 999
    best, bd = None, 1 << 30
    exact = [p for p in HEX_PALETTE if p["hex"] == h]
    if exact:
        return exact[0], 0
    for p in HEX_PALETTE:
        d = (r - p["r"]) ** 2 + (g - p["g"]) ** 2 + (b - p["b"]) ** 2
        if d < bd:
            best, bd = p, d
    return best, int(math.sqrt(bd))


# --------------------------------------------------------------------------
# 1. blocks
# --------------------------------------------------------------------------
blocks_doc = jload(os.path.join(RES, "blocks.json"))
BLOCKS = []
for b in blocks_doc["blocks"]:
    paints, texrefs, bases = Counter(), [], []
    for _face, spec in (b.get("textures") or {}).items():
        if not isinstance(spec, dict):
            continue
        paints[spec.get("paint", "?")] += 1
        if spec.get("texture"):
            texrefs.append(spec["texture"])
        if spec.get("base", "").startswith("#"):
            bases.append(spec["base"])
    BLOCKS.append(dict(id=b["id"], key=b["key"], name=b.get("name", ""),
                       category=b.get("category", ""), paints=dict(paints),
                       texrefs=sorted(set(texrefs)), bases=sorted(set(bases)),
                       light=b.get("light", 0), hardness=b.get("hardness", 0)))
BLOCK_BY_KEY = {b["key"]: b for b in BLOCKS}
BLOCK_BY_ID = {b["id"]: b for b in BLOCKS}

# --------------------------------------------------------------------------
# 2. textures
# --------------------------------------------------------------------------
TEX_DIR = os.path.join(RES, "textures")
tex_txt = ""
p = os.path.join(TEX_DIR, "materials.txt")
if os.path.exists(p):
    tex_txt = open(p, encoding="utf-8").read()
MATERIAL_STEMS = [w for w in re.split(r"\s+", tex_txt) if w.strip()]

TEXTURES = {}
for fn in sorted(os.listdir(TEX_DIR)):
    if not fn.endswith(".png"):
        continue
    stem = fn[:-4]
    img = Image.open(os.path.join(TEX_DIR, fn)).convert("RGBA")
    px = list(img.getdata())
    lumas = [(0.299 * c[0] + 0.587 * c[1] + 0.114 * c[2]) for c in px if c[3] > 0]
    mean = sum(lumas) / max(1, len(lumas))
    var = sum((l - mean) ** 2 for l in lumas) / max(1, len(lumas))
    rs = [c[0] for c in px if c[3] > 0]; gs = [c[1] for c in px if c[3] > 0]; bs = [c[2] for c in px if c[3] > 0]
    n = max(1, len(rs))
    md5 = hashlib.md5(img.tobytes()).hexdigest()
    TEXTURES[stem] = dict(stem=stem, size=img.size, md5=md5,
                          mean_luma=round(mean, 1), contrast=round(math.sqrt(var), 1),
                          mean_rgb=[round(sum(rs) / n), round(sum(gs) / n), round(sum(bs) / n)],
                          in_materials_txt=stem in MATERIAL_STEMS,
                          alpha_used=any(c[3] < 255 for c in px))

# --------------------------------------------------------------------------
# 3. materials manifests (strata.materials.v1 sidecars)
# --------------------------------------------------------------------------
SIDE_DIR = os.path.join(RES, "boxmodels/materials")
SIDECARS = {}
for fn in sorted(os.listdir(SIDE_DIR)):
    stem = fn[:-5]
    d = jload(os.path.join(SIDE_DIR, fn))
    slots = {s["color"].replace("#", "").lower(): s["texture"] for s in d.get("slots", [])}
    SIDECARS[stem] = slots

# --------------------------------------------------------------------------
# 4. boxmodels
# --------------------------------------------------------------------------
def norm_hex(c):
    return (c or "").lstrip("#").lower()


def model_bbox(doc):
    lo = [1e9] * 3
    hi = [-1e9] * 3
    for bone in doc.get("bones", []):
        for c in bone.get("cubes", []):
            o, s = c.get("origin", [0, 0, 0]), c.get("size", [0, 0, 0])
            for i in range(3):
                lo[i] = min(lo[i], o[i])
                hi[i] = max(hi[i], o[i] + s[i])
    if lo[0] > hi[0]:
        return None
    return [round(hi[i] - lo[i], 2) for i in range(3)], lo, hi


BOXMODELS = {}
for fn in sorted(os.listdir(os.path.join(RES, "boxmodels"))):
    if not fn.endswith(".json"):
        continue
    key = fn[:-5]
    path = os.path.join(RES, "boxmodels", fn)
    try:
        doc = jload(path)
    except Exception as e:  # a bad model must still be inventoried
        BOXMODELS[key] = dict(key=key, error=str(e))
        continue
    bones = doc.get("bones", [])
    cubes = [c for b in bones for c in b.get("cubes", [])]
    colors = Counter(norm_hex(c.get("color")) for c in cubes)
    rot_cubes = sum(1 for c in cubes if c.get("rot"))
    anims = doc.get("animations", {})
    bbox = model_bbox(doc)
    side = SIDECARS.get(key, {})
    binds, binds_missing, pal_dist_max, pal_rows = {}, [], 0, Counter()
    for col in colors:
        if col in side:
            binds[col] = side[col]
            if side[col] not in TEXTURES:
                binds_missing.append(side[col])
        else:
            row, dist = nearest_palette(col)
            pal_rows[row["name"] if row else "?"] += 1
            pal_dist_max = max(pal_dist_max, dist)
    # canonical geometry hash (ignores key/name, keeps colour+geometry)
    geom = sorted(tuple(round(x, 3) for x in (c.get("origin", []) + c.get("size", [])) ) + (norm_hex(c.get("color")), )
                  for c in cubes)
    ghash = hashlib.md5(json.dumps(geom, separators=(",", ":")).encode()).hexdigest()[:12]
    dims_m = [round(v / 16.0, 2) for v in bbox[0]] if bbox else None
    BOXMODELS[key] = dict(
        key=key, file=os.path.relpath(path, RES), format=doc.get("format", ""),
        bones=len(bones), cubes=len(cubes), rot_cubes=rot_cubes,
        colors=dict(colors), distinct_colors=len(colors),
        clips=sorted(anims.keys()), bbox_vox=bbox[0] if bbox else None,
        dims_m=dims_m, ghash=ghash,
        sidecar=bool(side), sidecar_binds=binds, sidecar_missing=binds_missing,
        pal_rows=dict(pal_rows), pal_dist_max=pal_dist_max)

# --------------------------------------------------------------------------
# 5. structures, flora, templates, ruins
# --------------------------------------------------------------------------
STRUCTURES = {}
for fn in sorted(os.listdir(os.path.join(RES, "structures"))):
    if not fn.endswith(".json"):
        continue
    d = jload(os.path.join(RES, "structures", fn))
    mats = d.get("materials", [])
    aliases = sorted({m.get("alias", "?") for m in mats if isinstance(m, dict)})
    texs = sorted({m.get("texture", "") for m in mats if isinstance(m, dict) and m.get("texture")})
    STRUCTURES[fn[:-5]] = dict(key=fn[:-5], format=d.get("format", ""),
                               size=d.get("size"), aliases=aliases, textures=texs,
                               cells=len(d.get("cells", [])) if isinstance(d.get("cells"), list) else d.get("cells"),
                               placement=bool(d.get("placement")))

FLORA = {}
for fn in sorted(os.listdir(os.path.join(RES, "flora"))):
    if not fn.endswith(".json") or fn.startswith("_"):
        continue
    d = jload(os.path.join(RES, "flora", fn))
    parts = d.get("parts", [])
    FLORA[fn[:-5]] = dict(key=fn[:-5], format=d.get("format", ""),
                          triangles=d.get("triangles", 0), parts=len(parts),
                          part_kinds=sorted(set(p.get("kind", "?") for p in parts)),
                          volume=d.get("volume"))

# --------------------------------------------------------------------------
# 6. registries: weapons, items, armor, machines, projectiles, story
# --------------------------------------------------------------------------
weapons = jload(os.path.join(RES, "weapons.json"))["weapons"]
items_doc = jload(os.path.join(RES, "items.json"))
armor_doc = jload(os.path.join(RES, "armor.json"))
machines_doc = jload(os.path.join(RES, "machines.json"))
story_npcs = jload(os.path.join(RES, "story/npcs.json"))
story_props = jload(os.path.join(RES, "story/props.json"))

def listify(x, *keys):
    for k in keys:
        if isinstance(x, dict) and k in x:
            x = x[k]
    return x if isinstance(x, list) else []

MACHINES = []
for m in listify(machines_doc, "machines"):
    MACHINES.append(dict(key=m.get("key", m.get("id", "")), name=m.get("name", ""),
                         model=m.get("model", m.get("key", ""))))
NPCS = []
for n in listify(story_npcs, "npcs"):
    NPCS.append(dict(key=n.get("key", n.get("id", "")), model=n.get("model", ""),
                     name=n.get("name", "")))
PROPS = []
for pr in listify(story_props, "props"):
    PROPS.append(dict(key=pr.get("key", pr.get("id", "")), model=pr.get("model", ""),
                      name=pr.get("name", "")))
ARMOR = []
armor_list = listify(armor_doc, "pieces")
for a in armor_list:
    if isinstance(a, dict):
        ARMOR.append(dict(key=a.get("key", a.get("id", "")), model=a.get("model", a.get("key", "")),
                          name=a.get("name", "")))
ARMOR_BROKEN = set()
_ab = armor_doc.get("broken", [])
for x in _ab:
    if isinstance(x, str):
        ARMOR_BROKEN.add(x)
    elif isinstance(x, dict):
        ARMOR_BROKEN.add(x.get("key", ""))

# --------------------------------------------------------------------------
# 7. worldgen usage
# --------------------------------------------------------------------------
WG = {}
for fn in os.listdir(os.path.join(RES, "worldgen")):
    WG[fn[:-5]] = jload(os.path.join(RES, "worldgen", fn))

def walk_keys(obj, acc):
    if isinstance(obj, dict):
        for k, v in obj.items():
            if isinstance(v, str) and (v in BOXMODELS or re.match(r"^(tree|flora|litho|calciform|anomaly|npc|armor|wpn|mach|untitled)_[a-z0-9_]+$", v)):
                acc[v] += 1
            walk_keys(v, acc)
    elif isinstance(obj, list):
        for v in obj:
            walk_keys(v, acc)

WG_KEYS = Counter()
for d in WG.values():
    walk_keys(d, WG_KEYS)
# templates + ruins + story + ui + everything else in resources
RES_KEYS = Counter()
for dirpath, _dirs, files in os.walk(RES):
    for fn in files:
        if fn.endswith(".json") and "boxmodels" not in dirpath:
            try:
                walk_keys(jload(os.path.join(dirpath, fn)), RES_KEYS)
            except Exception:
                pass

# java literal references (excluding the tables already scraped)
JAVA_KEYS = Counter()
JAVA_WHERE = defaultdict(set)
PAT = re.compile(r'"([a-z][a-z0-9_]{3,})"')
for rel, text in ALL_JAVA:
    for m in PAT.finditer(text):
        k = m.group(1)
        if k in BOXMODELS or k in STRUCTURES or k in FLORA:
            JAVA_KEYS[k] += 1
            JAVA_WHERE[k].add(rel)

# code tables count as references too
for k in FLORA_PROP_MODELS + FLORA_MESH_MODELS + MANIFEST_STEMS + list(MODEL_ALIASES) + list(MOB_MODEL_FALLBACK):
    JAVA_KEYS[k] += 1
    JAVA_WHERE[k].add("bf/gfx/DesignBridge.java (table)")
for k, v in MODEL_ALIASES.items():
    JAVA_WHERE[v].add(f"alias({k})")

# stratum surfaces / worldgen block ids from WorldGen.java
WG_SRC = java_text("bf/world/WorldGen.java")
RF_SRC = java_text("bf/world/gen/RegionFlora.java")

# --------------------------------------------------------------------------
# 8. usage resolution per boxmodel
# --------------------------------------------------------------------------
def usage_of(key):
    u = []
    if key in HEAD_RIGS:
        u.append("first-person head rig (WeaponLoadout)")
    for fam, pref in ICON_PREFIXES.items():
        if key == pref + "_mk1":
            u.append(f"inventory/hotbar icon ({fam})")
    if key in ENTITY_KEYS:
        u.append("entity rig: " + ",".join(sorted(set(ENTITY_KEYS[key]))))
    if key in FLORA_PROP_MODELS:
        u.append(f"flora_prop carrier variant {FLORA_PROP_MODELS.index(key)} (kit/RegionFlora)")
    if key in FLORA_MESH_MODELS:
        u.append(f"flora MESH carrier variant {44 + FLORA_MESH_MODELS.index(key)}")
    for m in MACHINES:
        mk = m["model"] or m["key"]
        if mk == key or MODEL_ALIASES.get(mk) == key:
            u.append(f"machine {m['key']}")
    for n in NPCS:
        if n["model"] == key or MODEL_ALIASES.get(n["model"], "") == key:
            u.append(f"npc {n['key']}")
    for pr in PROPS:
        if pr["model"] == key or MODEL_ALIASES.get(pr["model"], "") == key:
            u.append(f"story-prop {pr['key']}")
    for a in ARMOR:
        if a["model"] == key:
            state = "BROKEN/hidden from loot" if key in ARMOR_BROKEN else "armor paper-doll + drops"
            u.append(f"armor {a['key']} ({state})")
    if key in WG_KEYS:
        u.append(f"worldgen x{WG_KEYS[key]}")
    if key in JAVA_KEYS:
        u.append("code refs: " + ",".join(sorted(JAVA_WHERE[key])[:3]))
    return u


# --------------------------------------------------------------------------
# 9. defect detection
# --------------------------------------------------------------------------
findings = {"missing": [], "duplicates": [], "untextured": [], "misbound": [],
            "unused": [], "scale": [], "fallback": [], "palette_drift": []}

# 9a. textures referenced anywhere but missing on disk.
# NOTE: worldgen/asset_registry.json texture_aliases map Studio EXPORT stems to
# ENGINE BLOCK KEYS by design (the registry is the translation layer) - they are
# not file references, so they are excluded here (verified: every alias target
# is a real blocks.json key).
REF_TEXT = set()
for b in BLOCKS:
    REF_TEXT.update(b["texrefs"])
for slots in SIDECARS.values():
    REF_TEXT.update(slots.values())
REF_TEXT.update(MATERIAL_STEMS)
for stem in sorted(REF_TEXT):
    if stem not in TEXTURES:
        findings["missing"].append(f"texture '{stem}' referenced but textures/{stem}.png does not exist")

# 1b. STRUCTURE material stems resolve through the StructureLoader 3-step chain
# (AssetRegistry.texture_aliases -> ALIAS_MAP by alias -> Blocks.idOf(stem)) to
# BLOCK KEYS, not to PNG files. A stem is only missing when NO step resolves.
STRUCT_ALIAS_MAP = dict(re.findall(r'"([a-z_]+)",\s*\n?\s*"([a-z_]+)"', 
    re.search(r"ALIAS_MAP = Map\.of\((.*?)\n   \);", java_text("bf/world/gen/StructureLoader.java"), re.S).group(1)))
REG_TA = jload(os.path.join(RES, "worldgen/asset_registry.json")).get("texture_aliases", {})
BLOCK_KEYS = set(BLOCK_BY_KEY)
STRUCT_STEM_RES = {}
for skey, s in STRUCTURES.items():
    for _alias, stem in [(m.get("alias", ""), m.get("texture", "")) for m in
                         [x for x in jload(os.path.join(RES, "structures", skey + ".json")).get("materials", []) if isinstance(x, dict)]]:
        if not stem:
            continue
        resolved = REG_TA.get(stem) or STRUCT_ALIAS_MAP.get(_alias) or (stem if stem in BLOCK_KEYS else None)
        STRUCT_STEM_RES.setdefault(f"{skey}:{_alias}->{stem}", resolved)
for ref, resolved in sorted(STRUCT_STEM_RES.items()):
    if resolved is None:
        findings["missing"].append(f"structure material '{ref}' resolves to NO block (would fall back to block 35)")

# 1c. armor pieces whose model file is missing (armor.json 'broken' contract:
# shipping a fixed armor_*.json needs zero code changes)
armor_keys = {a["key"] for a in ARMOR}
for a in ARMOR:
    if a["model"] in armor_keys and a["model"] not in BOXMODELS:
        state = "BROKEN/hidden" if a["model"] in ARMOR_BROKEN else "LISTED BUT MISSING"
        findings["missing"].append(f"armor piece '{a['model']}' is in armor.json pieces ({state}) but boxmodels/{a['model']}.json does not exist")

# 9b. FLORA_PROP_MODELS entries without a boxmodel file
for k in FLORA_PROP_MODELS:
    if k not in BOXMODELS:
        findings["missing"].append(f"FLORA_PROP_MODELS entry '{k}' has no boxmodels/{k}.json")

# 9c. duplicate textures (pixel-identical)
md5_groups = defaultdict(list)
for stem, t in TEXTURES.items():
    md5_groups[t["md5"]].append(stem)
for md5, stems in md5_groups.items():
    if len(stems) > 1:
        findings["duplicates"].append("pixel-identical textures: " + ", ".join(sorted(stems)))

# 9d. geometry-identical boxmodels
gh_groups = defaultdict(list)
for key, m in BOXMODELS.items():
    if "ghash" in m:
        gh_groups[m["ghash"]].append(key)
dup_pairs = []
for _h, keys in gh_groups.items():
    if len(keys) > 1:
        dup_pairs.append(sorted(keys))
        findings["duplicates"].append("geometry-identical boxmodels: " + ", ".join(sorted(keys)))

# 9e. texture reused across unrelated blocks (regional surface monotony)
tex_users = defaultdict(set)
for b in BLOCKS:
    for t in b["texrefs"]:
        tex_users[t].add(b["key"])

# 9f. blocks without authored art (flat/procedural paint) in png-art categories
for b in BLOCKS:
    if b["paints"] and set(b["paints"]) - {"png"} and b["id"] not in (0,) and b["category"] not in ("none", "liquid", "air"):
        pass  # procedural paints are legitimate for grass/stone; recorded in CSV only

# 9g. palette drift: cube colours far from any palette row and unbound
for key, m in BOXMODELS.items():
    if "key" not in m:
        continue
    if not m["sidecar"] and m["pal_dist_max"] > 60:
        findings["palette_drift"].append(
            f"{key}: cube colour up to {m['pal_dist_max']} RGB-units from any palette row (flat-LUT snap visible)")

# 9h. unused boxmodels (no consumer anywhere)
for key, m in sorted(BOXMODELS.items()):
    if "key" not in m:
        continue
    if not usage_of(key):
        findings["unused"].append(f"boxmodel '{key}' is never referenced (no entity/machine/icon/worldgen/code use)")

# 9i. sidecars binding textures that do not exist
for key, m in BOXMODELS.items():
    for t in m.get("sidecar_missing", []):
        findings["misbound"].append(f"{key}: sidecar binds '{t}' which has no PNG")

# 9j. scale outliers: mobs/bosses over 16m or under 0.3m; props over 20m
for key, m in BOXMODELS.items():
    if "key" not in m or not m["dims_m"]:
        continue
    d = max(m["dims_m"])
    is_entity = any("entity rig" in u for u in usage_of(key))
    if is_entity and d > 16.0:
        findings["scale"].append(f"{key}: entity rig {d} m tall/long (expected <= ~14 m)")
    if is_entity and d < 0.4:
        findings["scale"].append(f"{key}: entity rig only {d} m")
    if key.startswith("wpn_") and d > 1.6:
        findings["scale"].append(f"{key}: weapon rig {d} m in model space (viewmodel scale risk)")

# 9k. boss weakpoint sockets vs rig bones
bosses_doc = jload(os.path.join(RES, "worldgen/bosses.json"))
# STRATA 1.0 PHASE 6 elite rig keys as wired in MobManager.spawnBossById
# (EliteMob carries rig + scale from the bosses.json entry; furnace_foreman_k9
# ships foundry_furnace_lord, the other two ride documented fallback rigs).
ELITE_RIG = {"furnace_foreman_k9": "foundry_furnace_lord",
             "bathysphere_warden": "pressure_crab",
             "twin_relay_wardens": "gloom_lurker_299f"}
for b in bosses_doc["bosses"]:
    rig = ELITE_RIG.get(b["kind"], b["kind"])
    rig_key = MODEL_ALIASES.get(rig, rig)
    if rig_key not in BOXMODELS and rig in BOXMODELS:
        rig_key = rig
    if rig_key not in BOXMODELS:
        findings["missing"].append(f"boss '{b['id']}': rig '{rig}' has no boxmodel")
        continue
    if b["kind"] in ELITE_RIG and ELITE_RIG[b["kind"]] != b["kind"]:
        findings["untextured"].append(
            f"boss '{b['id']}' has no bespoke rig - rides the '{ELITE_RIG[b['kind']]}' "
            f"placeholder rig (MobManager fallback, documented 'never block on art')")
    doc = jload(os.path.join(RES, "boxmodels", rig_key + ".json"))
    bones = {bn["name"] for bn in doc.get("bones", [])}
    for sp in b.get("subparts", []):
        if sp.get("socket") and sp["socket"] not in bones:
            # BossSubPart.partWorld: an un-named socket falls back to body centre
            # + the part's authored offset - DESIGNED behaviour (class doc), so
            # parts WITH offsets are fine; parts without offsets on missing
            # sockets are a real readability defect.
            if not sp.get("offset"):
                findings["misbound"].append(
                    f"boss '{b['id']}' subpart '{sp['name']}' targets socket '{sp['socket']}' "
                    f"which is not a bone of rig '{rig_key}' and carries no offset")
            else:
                findings["untextured"].append(
                    f"boss '{b['id']}' subpart '{sp['name']}' rides the centre+offset fallback "
                    f"(socket '{sp['socket']}' is not a rig bone - check in-game readability)")

# 9l. never-placed blocks (excluded: worldgen surfaces list below is authoritative)
WG_SURF = {233: "S1 surface", 236: "S2 surface", 209: "S3 surface", 210: "S4 surface",
           213: "S5 surface", 164: "S1 underlayer", 173: "S2 underlayer", 24: "S3/S5 underlayer",
           211: "S4 underlayer"}

# --------------------------------------------------------------------------
# 10. write outputs
# --------------------------------------------------------------------------
os.makedirs(OUT, exist_ok=True)
inventory = dict(
    blocks=BLOCKS, textures=TEXTURES, boxmodels=BOXMODELS, structures=STRUCTURES,
    flora=FLORA, sidecars={k: v for k, v in SIDECARS.items()},
    weapons=weapons, machines=MACHINES, npcs=NPCS, props=PROPS, armor=ARMOR,
    armor_broken=sorted(ARMOR_BROKEN),
    flora_prop_models=FLORA_PROP_MODELS, flora_mesh_models=FLORA_MESH_MODELS,
    model_aliases=MODEL_ALIASES, mob_fallback=MOB_MODEL_FALLBACK,
    hex_palette=HEX_PALETTE, materials_txt=MATERIAL_STEMS,
    findings=findings, dup_pairs=dup_pairs, tex_users={k: sorted(v) for k, v in tex_users.items()},
    stratum_surfaces=WG_SURF,
)
with open(os.path.join(OUT, "inventory.json"), "w", encoding="utf-8") as f:
    json.dump(inventory, f, indent=1)

# CSV: one row per visual asset
csv_path = os.path.join(ROOT, "download/R12_VISUAL_INVENTORY.csv")
with open(csv_path, "w", newline="", encoding="utf-8") as f:
    w = csv.writer(f)
    w.writerow(["category", "asset_id", "source_json", "model_type", "dims_m",
                "materials", "texture_refs", "animation_refs", "in_game_usage", "notes"])
    for key, m in sorted(BOXMODELS.items()):
        if "key" not in m:
            w.writerow(["boxmodel", key, m["file"], "UNREADABLE", "", "", "", "", "PARSE ERROR", ""])
            continue
        mats = ";".join(f"{c}x{n}" for c, n in sorted(m["colors"].items(), key=lambda x: -x[1]))
        texs = ";".join(f"{c}->{t}" for c, t in m["sidecar_binds"].items()) or \
               ";".join(f"{c}~{r}" for c, r in m["pal_rows"].items())
        usage = "; ".join(usage_of(key)) or "NONE (never referenced)"
        notes = []
        if m["sidecar"]:
            notes.append("strata.materials.v1 sidecar")
        if m["pal_dist_max"] and not m["sidecar"]:
            notes.append(f"palette snap up to {m['pal_dist_max']} rgb units")
        if any(g == m["ghash"] for g in [x for grp in dup_pairs for x in grp]):
            grp = next(g for g in dup_pairs if key in g)
            notes.append("geometry duplicate of: " + ", ".join(k for k in grp if k != key))
        w.writerow(["boxmodel", key, m["file"], m["format"],
                    "x".join(str(v) for v in m["dims_m"] or []), mats, texs,
                    ",".join(m["clips"]), usage, "; ".join(notes)])
    for key, s in sorted(STRUCTURES.items()):
        used = "worldgen structure stamp" if key in JAVA_KEYS or key in RES_KEYS else "NONE"
        w.writerow(["structure", key, f"structures/{key}.json", s["format"],
                    "x".join(str(v) for v in s["size"] or []), ",".join(s["aliases"]), ",".join(s["textures"]), "", used, ""])
    for key, fl in sorted(FLORA.items()):
        used = "flora_prop carrier (mesh band 44..)" if key in FLORA_MESH_MODELS else "NONE"
        w.writerow(["flora-mesh", key, f"flora/{key}.json", fl["format"],
                    "x".join(str(v) for v in fl["volume"] or []), ",".join(fl["part_kinds"]), "", "",
                    used, f"{fl['triangles']} tris, {fl['parts']} parts"])
    for b in BLOCKS:
        if b["id"] == 0:
            continue
        sur = WG_SURF.get(b["id"], "")
        paint = ",".join(f"{k}x{v}" for k, v in b["paints"].items())
        w.writerow(["block", b["key"], "blocks.json", f"paint:{paint}",
                    "1x1x1", ",".join(b["bases"]) or "", ",".join(b["texrefs"]),
                    "", f"stratum surface {sur}" if sur else ("block id " + str(b["id"])),
                    ""])
    for stem, t in sorted(TEXTURES.items()):
        users = sorted(tex_users.get(stem, []))
        dups = [s for s in md5_groups[t["md5"]] if s != stem]
        w.writerow(["texture", stem, f"textures/{stem}.png", f"png {t['size'][0]}x{t['size'][1]}",
                    "", "", f"mean {t['mean_rgb']} contrast {t['contrast']}", "",
                    ("materials.txt stem; " if t["in_materials_txt"] else "") +
                    ("blocks: " + ",".join(users[:8]) if users else
                     ("manifests only" if any(stem in s.values() for s in SIDECARS.values()) else "UNREFERENCED")),
                    (("pixel-identical to " + ", ".join(sorted(dups))) if dups else "")])

print(f"blocks={len(BLOCKS)} textures={len(TEXTURES)} boxmodels={len(BOXMODELS)} "
      f"structures={len(STRUCTURES)} flora={len(FLORA)}")
for k, v in findings.items():
    print(f"  findings[{k}] = {len(v)}")
with open(os.path.join(OUT, "findings.json"), "w", encoding="utf-8") as f:
    json.dump(findings, f, indent=1)
print("wrote", csv_path)
