#!/usr/bin/env python3
"""R33 / W-B RESOLVED - import the DesignBridge "assets_head_native" bundle.

The delivered bundle (114-assets_head_native, format: native, versions: head,
100 written / 14 skipped) contains the FIXED + PROPERLY MADE weapon art:
84 OBJ models (the full mk ladder lane, the 3 canon heads, family bases,
mk4 branches, the vanguard base rig v15, 4 untitled studies) and 8 material
texture tiles.

IMPORT LAW (deterministic, no invention - every step is a documented
transformation of delivered data):

  GEOMETRY  exact box recovery: each `o` group is a bone; each box is 12
            consecutive axis-aligned triangles; coordinates are already
            boxmodel units (verified bbox ratio 1.000 vs the live rigs).
  COLOURS   The native export strips the bind-by-vertex-colour channel
            (verified: every `v` line is x y z only) - colours are recovered:
              a) REFRESHED assets (a live boxmodel exists): positional
                 per-bone inheritance - verified 49/49 identical per-bone
                 cube counts, so the pairing is exact.
              b) vanguard_base_rig v15: per-bone dominant colour from the
                 authored live rig (the v15 lands under its own key; the
                 live animated rig is never touched).
              c) NEW assets: role-mapped palette colours - bone names map
                 to the asset's own materials.json palette slot (grip ->
                 cedar, capacitor/relic -> brass/copper, core/coil/glow ->
                 the asset's glow slot, blades -> steel, default -> iron).
  TEXTURES  the 8 delivered 16x16 tiles copy to textures/ under their stem
            names and register in textures/materials.txt (atlas law).
  MANIFESTS new assets get boxmodels/materials/<key>.json sidecars: every
            palette colour the model uses binds to its texture stem;
            stems the bundle did NOT deliver alias to the nearest shipped
            texture (alias table below, one line of reasoning each).

Usage: python3 import_head_native_assets.py <bundle_dir> <repo_root>
       python3 import_head_native_assets.py --report-only <bundle_dir> <repo_root>
"""
import json
import os
import re
import shutil
import sys

# ---------------------------------------------------------------- alias table
# delivered-stem-missing -> shipped stem, by material family + luminance class
TEXTURE_ALIAS = {
    'armor_s0_dark_steel': 'wpn_gunmetal_deep',      # dark structural steel
    'armor_s0_iron_highlight': 'wpn_iron',           # bright iron
    'armor_s0_shadow_rubber': 'wpn_gunmetal_deep',   # near-black rubber
    'armor_s1_brushed_brass': 'wpn_brushed_brass',   # delivered tile
    'armor_s1_cedar_bark': 'wpn_grip_cedar',         # wood family
    'armor_s1_cedar_dark': 'wpn_grip_cedar',         # wood family
    'armor_s1_concrete_laminate': 'cast_concrete_brut',  # concrete family
    'armor_s1_cyan_core': 'wpn_glow_cyan',           # cyan emissive
    'armor_s1_oxidized_copper': 'wpn_copper_ox',     # oxidized copper
    'armor_s1_river_slate': 'river_cobble',          # slate/stone
    'armor_s2_basalt_slate': 'wpn_soot_basalt_steel',  # delivered tile
    'armor_s2_brass_radiator': 'vanguard_brass',     # radiator brass
    'armor_s2_cast_iron': 'cast_iron_plate',         # cast iron family
    'armor_s2_forge_shadow': 'shadow_steel',         # dark steel family
    'armor_s2_riveted_iron': 'riveted_hull_plate',   # riveted iron family
    'armor_s2_slag_corrosion': 'slag_crust',         # slag family
    'armor_s2_soot_cast_iron': 'cast_iron_plate',    # sooted cast iron
    'armor_s2_thermal_ember': 'wpn_glow_thermal',    # ember emissive
    'armor_s2_white_hot_core': 'wpn_glow_hotcore',   # hot-core emissive
    'armor_s3_cyan_depth_light': 'wpn_glow_cyan',    # cyan emissive
    'armor_s3_diving_bronze': 'wpn_brass_aged',      # aged bronze
    'armor_s3_verdigris_patina': 'patina_copper_sheet',  # verdigris
    'armor_s4_amber_harmonic': 'wpn_glow_amber',     # amber emissive
    'armor_s4_orbital_bronze': 'wpn_brass',          # bronze family
    'armor_s4_prism_cyan': 'wpn_glow_cyan',          # cyan emissive
    'armor_s4_white_ceramic': 'wpn_ceramic',         # ceramic family
    'wpn_basalt_steel_lit': 'wpn_soot_basalt_steel',  # lit variant -> tile
    'wpn_gloom_violet': 'wpn_glow_optic',            # violet emissive
    'wpn_gunmetal_lift': 'wpn_gunmetal',             # gunmetal family
    'wpn_lumen_white': 'wpn_glow_optic',             # white emissive
    'wpn_s1_salvage_iron': 'weathered_iron_cladding',  # salvage iron
    'wpn_s2_furnace_core': 'wpn_glow_hotcore',       # furnace emissive
    'wpn_s3_abyssal_core': 'wpn_glow_teal',          # abyssal emissive
    'wpn_s4_gilded_brass': 'wpn_brass_aged',         # gilded brass
    'wpn_s4_gloom_core': 'wpn_glow_optic',           # gloom emissive
    'wpn_s4_spire_ceramic': 'spire_ceramic',         # ceramic family
}

# delivered material tiles (copied to textures/ + materials.txt)
DELIVERED_STEMS = ['wpn_abyssal_teal', 'wpn_brushed_brass', 'wpn_cast_concrete_brut',
                   'wpn_cedar_heartwood', 'wpn_oxidized_copper', 'wpn_soot_basalt_steel',
                   'wpn_steel_shadow', 'wpn_titanium_silver']

# bone-name role table -> palette texture-name hints (first match wins)
ROLE_TABLE = [
    (re.compile(r'grip|handle|pommel'),
     ['cedar', 'heartwood', 'rubber', 'grip']),
    (re.compile(r'capacitor|relic|socket'),
     ['brass', 'copper', 'oxidized', 'gilded', 'bronze']),
    (re.compile(r'core|coil|glow|lamp|tach|gauge|lumen|vfx|ember|hot|lens|visor|cyan'),
     ['core', 'glow', 'lumen', 'cyan', 'amber', 'hot', 'abyssal', 'optic']),
    (re.compile(r'blade|edge|tip|prong|spear|jaw|ram|anvil'),
     ['steel', 'titanium', 'silver', 'basalt', 'spire']),
    (re.compile(r'muzzle|vent|breech|grille|intake|exhaust'),
     ['shadow', 'dark', 'smoke', 'gunmetal']),
    (re.compile(r'.*'),
     ['iron', 'steel', 'cast', 'basalt', 'slate', 'shadow', 'salvage', 'gunmetal', 'plating']),
]


def parse_native_obj(path):
    verts = []
    groups = {}
    order = []
    cur = None
    with open(path) as f:
        for line in f:
            line = line.strip()
            if line.startswith('o '):
                cur = line[2:]
                groups[cur] = []
                order.append(cur)
            elif line.startswith('v '):
                p = line.split()
                verts.append((float(p[1]), float(p[2]), float(p[3])))
            elif line.startswith('f '):
                idx = [int(t.split('/')[0]) - 1 for t in line.split()[1:]]
                groups[cur].append(idx)
    bones = []
    for name in order:
        tris = groups[name]
        boxes = []
        if tris:
            if len(tris) % 12:
                raise SystemExit('group %s in %s: %d tris not multiple of 12'
                                 % (name, path, len(tris)))
            for c0 in range(0, len(tris), 12):
                vs = []
                for t in tris[c0:c0 + 12]:
                    if len(t) != 3:
                        raise SystemExit('non-tri face in %s group %s' % (path, name))
                    for i in t:
                        vs.append(verts[i])
                xs = sorted(set(round(v[0], 4) for v in vs))
                ys = sorted(set(round(v[1], 4) for v in vs))
                zs = sorted(set(round(v[2], 4) for v in vs))
                if len(xs) > 2 or len(ys) > 2 or len(zs) > 2:
                    raise SystemExit('12-tri chunk not axis-aligned: %s %s' % (path, name))
                boxes.append(((xs[0], ys[0], zs[0]),
                              (xs[-1] - xs[0], ys[-1] - ys[0], zs[-1] - zs[0])))
        bones.append((name, boxes))
    return bones


def bone_cubes(bones, color_fn):
    """-> list of bone dicts with cubes colored by color_fn(bone, index)."""
    out = []
    for name, boxes in bones:
        cubes = []
        lo = [1e30] * 3
        hi = [-1e30] * 3
        for bi, (origin, size) in enumerate(boxes):
            cubes.append({
                'origin': [round(float(origin[i]), 4) for i in range(3)],
                'size': [round(float(size[i]), 4) for i in range(3)],
                'color': color_fn(name, bi),
            })
            for i in range(3):
                lo[i] = min(lo[i], origin[i])
                hi[i] = max(hi[i], origin[i] + size[i])
        pivot = [round((lo[i] + hi[i]) / 2.0, 3) for i in range(3)] if cubes \
            else [0.0, 0.0, 0.0]
        out.append({'name': name, 'parent': None if name == 'root' else 'root',
                    'pivot': pivot, 'cubes': cubes})
    if not out or out[0]['name'] != 'root':
        out.insert(0, {'name': 'root', 'parent': None,
                       'pivot': [0.0, 0.0, 0.0], 'cubes': []})
    return out


def colors_refreshed(old_doc):
    """positional per-bone inheritance; returns color_fn."""
    old = {}
    for b in old_doc['bones']:
        old[b['name']] = [c['color'] for c in b['cubes']]

    def fn(bone, idx, _old=old):
        lst = _old.get(bone)
        if lst and idx < len(lst):
            return lst[idx]
        # bone missing/short: inherit the model's last known colour
        for anylst in _old.values():
            if anylst:
                return anylst[-1]
        return '#8a8a8a'
    return fn


def colors_precedent_dominant(live_doc):
    """per-bone dominant colour from a live authored rig (vanguard v15)."""
    dom = {}
    for b in live_doc['bones']:
        cnt = {}
        for c in b['cubes']:
            cnt[c['color']] = cnt.get(c['color'], 0) + 1
        if cnt:
            dom[b['name']] = sorted(cnt.items(), key=lambda kv: (-kv[1], kv[0]))[0][0]

    def fn(bone, idx, _dom=dom):
        if bone in _dom:
            return _dom[bone]
        return sorted(_dom.values())[0] if _dom else '#8a8a8a'
    return fn


def colors_role_palette(palette):
    """role-mapped palette colour per bone (new assets)."""
    slots = [s for s in (palette or {}).get('slots', [])
             if s.get('texture') and s.get('color')]

    def pick(hints):
        for s in slots:
            tex = str(s.get('texture', ''))
            for h in hints:
                if h in tex:
                    return s
        return None

    def fn(bone, idx, _slots=slots):
        if not _slots:
            return '#8a8a8a'
        for rex, hints in ROLE_TABLE:
            if rex.search(bone):
                s = pick(hints)
                if s is not None:
                    return str(s['color']).lower()
                # role found no palette slot: fall through to default role
                if rex.pattern == '.*':
                    return str(_slots[0]['color']).lower()
        return str(_slots[0]['color']).lower()
    return fn


def load_palette(bundle_dir, key):
    p = os.path.join(bundle_dir, key, 'materials.json')
    if not os.path.exists(p) and key.endswith('_copy'):
        # the studio's bulk export emits *_copy duplicates without a
        # materials.json sidecar; the non-copy twin carries the palette
        p = os.path.join(bundle_dir, key[:-len('_copy')], 'materials.json')
    if os.path.exists(p):
        with open(p) as f:
            return json.load(f)
    return None


def main():
    report_only = '--report-only' in sys.argv
    args = [a for a in sys.argv[1:] if not a.startswith('--')]
    if len(args) != 2:
        print(__doc__)
        sys.exit(2)
    bundle, repo = args
    bm_dir = os.path.join(repo, 'src/main/resources/boxmodels')
    mat_dir = os.path.join(repo, 'src/main/resources/boxmodels/materials')
    tex_dir = os.path.join(repo, 'src/main/resources/textures')
    tex_list = os.path.join(tex_dir, 'materials.txt')

    refreshed, new_assets, vanguard = [], [], []
    manifests_written = []

    for entry in sorted(os.listdir(bundle)):
        adir = os.path.join(bundle, entry)
        if not os.path.isdir(adir):
            continue
        objs = sorted(f for f in os.listdir(adir) if f.endswith('.obj'))
        if not objs:
            continue
        key = entry
        target_key = 'vanguard_base_rig_v15' if entry == 'vanguard_base_rig' else key
        live_path = os.path.join(bm_dir, target_key + '.json')
        bones = parse_native_obj(os.path.join(adir, objs[0]))
        palette = load_palette(bundle, entry)

        if entry == 'vanguard_base_rig':
            live = json.load(open(os.path.join(bm_dir, 'vanguard_base_rig.json')))
            fn = colors_precedent_dominant(live)
            vanguard.append(target_key)
        elif os.path.exists(live_path):
            live = json.load(open(live_path))
            old_counts = {b['name']: len(b['cubes']) for b in live['bones']}
            new_counts = {n: len(bx) for n, bx in bones}
            if old_counts != new_counts:
                raise SystemExit('per-bone cube count drift on %s - positional '
                                 'colour inheritance refused' % target_key)
            fn = colors_refreshed(live)
            refreshed.append(target_key)
        else:
            fn = colors_role_palette(palette)
            new_assets.append(target_key)

        doc = {'name': target_key, 'format': 'designbridge.boxmodel.v1',
               'bones': bone_cubes(bones, fn)}
        if not report_only:
            with open(live_path, 'w') as f:
                f.write(json.dumps(doc, indent=1) + '\n')

        # materials manifest for NEW assets (refreshed keep their live sidecar)
        if entry != 'vanguard_base_rig' and target_key in new_assets and palette:
            used = {c['color'] for b in doc['bones'] for c in b['cubes']}
            slots_out = []
            for s in palette.get('slots', []):
                col = str(s.get('color', '')).lower()
                if col not in used or not s.get('texture'):
                    continue
                stem = s['texture']
                resolved = stem if (os.path.exists(os.path.join(tex_dir, stem + '.png'))
                                    or stem in DELIVERED_STEMS) \
                    else TEXTURE_ALIAS.get(stem)
                if resolved is None:
                    continue
                slots_out.append({'color': s['color'], 'texture': resolved,
                                  'textureAsset': resolved, 'target': 'weapon',
                                  'sourceTexture': stem})
            if slots_out:
                man = {'format': 'strata.materials.v1', 'asset': target_key,
                       'note': 'R33 native-head import: palette slots from the '
                               'delivered materials.json; undelivered stems alias '
                               'to shipped textures (import_head_native_assets.py).',
                       'tileVoxels': 16, 'slots': slots_out}
                if not report_only:
                    with open(os.path.join(mat_dir, target_key + '.json'), 'w') as f:
                        f.write(json.dumps(man, indent=1) + '\n')
                manifests_written.append(target_key)

    # material tiles
    copied = []
    if not report_only:
        for stem in DELIVERED_STEMS:
            src = os.path.join(bundle, stem, stem + '_v2.png')
            if not os.path.exists(src):
                raise SystemExit('delivered tile missing: %s' % src)
            shutil.copyfile(src, os.path.join(tex_dir, stem + '.png'))
            copied.append(stem)
        cur = open(tex_list).read().split()
        add = [s for s in DELIVERED_STEMS if s not in cur]
        if add:
            with open(tex_list, 'a') as f:
                f.write('\n' + '\n'.join(add) + '\n')

    print('IMPORT %s' % ('REPORT-ONLY' if report_only else 'DONE'))
    print('  refreshed (positional colour inheritance): %d' % len(refreshed))
    print('  new assets (role-mapped palette):          %d' % len(new_assets))
    print('  vanguard v15 (precedent-dominant):         %d' % len(vanguard))
    print('  material manifests written:                %d' % len(manifests_written))
    print('  texture tiles copied:                      %d %s' % (len(copied), copied))
    print('  texture stems registered:                  %d' % (len(DELIVERED_STEMS)))


if __name__ == '__main__':
    main()
