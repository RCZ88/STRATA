#!/usr/bin/env python3
"""R33 / W-B RESOLVED - the DesignBridge native OBJ -> boxmodel converter.

The studio's "format: native, versions: head" bulk export (the delivered
114-assets bundle) writes each boxmodel as an OBJ whose structure is a
LOSSLESS encoding of the engine's designbridge.boxmodel.v1 grammar:

  - every `o <name>` group            = one BONE (name preserved exactly)
  - every box                          = 12 consecutive axis-aligned
                                         triangles (6 quad faces x 2)
  - every vertex                       = `v x y z SLOT` where SLOT is the
                                         1-based index into materials.json
                                         `slots` (bind-by-vertex-colour law)
  - coordinates are ALREADY boxmodel
    units (verified: bbox ratio 1.000 vs the live rigs; floor y=0, muzzle -Z)

So the conversion is EXACT - no voxelization, no geometry invention: each
12-tri chunk is re-closed into {origin, size, color}. Bone pivots are the
group bbox centre (the held-weapon and kit draw lanes consume cuboids; the
authored player/armor rigs are never touched by this converter).

Usage:
  python3 obj_to_boxmodel_native.py <bundle_dir> <out_dir> [--key NAME] [--vanguard-as vanguard_base_rig_v15]
  python3 obj_to_boxmodel_native.py --self-test
"""
import json
import os
import sys


def parse_native_obj(path):
    """-> (bones: [(name, boxes: [(origin,size,slot)])], palette_or_None)"""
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
                verts.append((float(p[1]), float(p[2]), float(p[3]),
                              int(float(p[4])) if len(p) > 4 else 1))
            elif line.startswith('f '):
                idx = [int(t.split('/')[0]) - 1 for t in line.split()[1:]]
                groups[cur].append(idx)
    bones = []
    for name in order:
        tris = groups[name]
        boxes = []
        if tris:
            if len(tris) % 12:
                raise SystemExit('obj_to_boxmodel_native: group %s in %s has '
                                 '%d tris (not a multiple of 12 - not a box '
                                 'export)' % (name, path, len(tris)))
            for c0 in range(0, len(tris), 12):
                vs = []
                for t in tris[c0:c0 + 12]:
                    if len(t) != 3:
                        raise SystemExit('obj_to_boxmodel_native: non-tri '
                                         'face in %s group %s' % (path, name))
                    for i in t:
                        vs.append(verts[i])
                xs = sorted(set(round(v[0], 4) for v in vs))
                ys = sorted(set(round(v[1], 4) for v in vs))
                zs = sorted(set(round(v[2], 4) for v in vs))
                slots = set(v[3] for v in vs)
                if len(xs) > 2 or len(ys) > 2 or len(zs) > 2:
                    raise SystemExit('obj_to_boxmodel_native: 12-tri chunk '
                                     'not axis-aligned in %s group %s'
                                     % (path, name))
                if len(slots) != 1:
                    raise SystemExit('obj_to_boxmodel_native: mixed palette '
                                     'slot %s in %s group %s'
                                     % (slots, path, name))
                origin = (xs[0], ys[0], zs[0])
                size = (xs[-1] - xs[0], ys[-1] - ys[0], zs[-1] - zs[0])
                boxes.append((origin, size, slots.pop()))
        bones.append((name, boxes))
    return bones


def load_palette(model_path):
    side = os.path.join(os.path.dirname(model_path) or '.', 'materials.json')
    if os.path.exists(side):
        with open(side) as f:
            return json.load(f)
    return None


def convert_one(obj_path, key):
    bones = parse_native_obj(obj_path)
    palette = load_palette(obj_path)
    slots = palette['slots'] if palette else []
    out_bones = []
    for name, boxes in bones:
        cubes = []
        lo = [1e30] * 3
        hi = [-1e30] * 3
        for origin, size, slot in boxes:
            color = '#8a8a8a'
            if 1 <= slot <= len(slots):
                color = str(slots[slot - 1]['color']).lower()
            cubes.append({
                'origin': [round(float(origin[0]), 4), round(float(origin[1]), 4), round(float(origin[2]), 4)],
                'size': [round(float(size[0]), 4), round(float(size[1]), 4), round(float(size[2]), 4)],
                'color': color,
            })
            for i in range(3):
                lo[i] = min(lo[i], origin[i])
                hi[i] = max(hi[i], origin[i] + size[i])
        if cubes:
            pivot = [round((lo[i] + hi[i]) / 2.0, 3) for i in range(3)]
        else:
            pivot = [0.0, 0.0, 0.0]
        out_bones.append({
            'name': name,
            'parent': None if name == 'root' else 'root',
            'pivot': pivot,
            'cubes': cubes,
        })
    if not out_bones or out_bones[0]['name'] != 'root':
        out_bones.insert(0, {'name': 'root', 'parent': None,
                             'pivot': [0.0, 0.0, 0.0], 'cubes': []})
    return {
        'name': key,
        'format': 'designbridge.boxmodel.v1',
        'bones': out_bones,
    }


def convert_bundle(bundle_dir, out_dir, key_override=None, vanguard_as='vanguard_base_rig_v15'):
    """Convert every <asset>/<asset>_*.obj in the bundle. The boxmodel KEY is
    the asset directory name (matches the live wired names); vanguard_base_rig
    is deliberately NOT written over the authored live rig - it lands under
    vanguard_base_rig_v15 (the animation rig keeps its hand-tuned bones,
    clips and sockets)."""
    os.makedirs(out_dir, exist_ok=True)
    written = []
    for entry in sorted(os.listdir(bundle_dir)):
        adir = os.path.join(bundle_dir, entry)
        if not os.path.isdir(adir):
            continue
        objs = sorted(f for f in os.listdir(adir) if f.endswith('.obj'))
        if not objs:
            continue
        key = key_override or entry
        if entry == 'vanguard_base_rig':
            key = vanguard_as
        doc = convert_one(os.path.join(adir, objs[0]), key)
        dst = os.path.join(out_dir, key + '.json')
        with open(dst, 'w') as f:
            f.write(json.dumps(doc, indent=1) + '\n')
        ncubes = sum(len(b['cubes']) for b in doc['bones'])
        written.append((key, len(doc['bones']), ncubes, dst))
    return written


def self_test():
    import tempfile
    tmp = tempfile.mkdtemp(prefix='objnative_')
    # one bone, two stacked boxes, two palette slots
    adir = os.path.join(tmp, 'test_asset')
    os.makedirs(adir)
    obj = os.path.join(adir, 'test_asset_v1.obj')
    with open(obj, 'w') as f:
        f.write('o root\n')
        f.write('o body\n')
        vcount = 0
        for (x0, y0, z0, x1, y1, z1, slot) in [(-1.0, 0.0, -1.0, 1.0, 2.0, 1.0, 1),
                                               (-0.5, 2.0, -0.5, 0.5, 3.0, 0.5, 2)]:
            corners = [(x0, y0, z0), (x1, y0, z0), (x1, y1, z0), (x0, y1, z0),
                       (x0, y0, z1), (x1, y0, z1), (x1, y1, z1), (x0, y1, z1)]
            quads = [(0, 3, 2, 1), (4, 5, 6, 7), (0, 1, 5, 4),
                     (2, 3, 7, 6), (0, 4, 7, 3), (1, 2, 6, 5)]
            idxs = []
            for (a, b, c, d) in quads:
                for i in (a, b, c):
                    x, y, z = corners[i]
                    f.write('v %.4f %.4f %.4f %d\n' % (x, y, z, slot))
                    idxs.append(vcount); vcount += 1
                for i in (a, c, d):
                    x, y, z = corners[i]
                    f.write('v %.4f %.4f %.4f %d\n' % (x, y, z, slot))
                    idxs.append(vcount); vcount += 1
            for t in range(0, 36, 3):
                f.write('f %d %d %d\n' % (idxs[t] + 1, idxs[t + 1] + 1, idxs[t + 2] + 1))
    with open(os.path.join(adir, 'materials.json'), 'w') as f:
        json.dump({'slots': [{'color': '#3A3F45', 'texture': 'armor_s2_cast_iron'},
                             {'color': '#C79A4B', 'texture': 'armor_s2_brass_radiator'}]}, f)
    doc = convert_one(obj, 'test_asset')
    bones = doc['bones']
    ok = (bones[0]['name'] == 'root' and bones[1]['name'] == 'body'
          and len(bones[1]['cubes']) == 2
          and bones[1]['cubes'][0]['origin'] == [-1.0, 0.0, -1.0]
          and bones[1]['cubes'][0]['size'] == [2.0, 2.0, 2.0]
          and bones[1]['cubes'][0]['color'] == '#3a3f45'
          and bones[1]['cubes'][1]['color'] == '#c79a4b'
          and bones[1]['pivot'] == [0.0, 1.5, 0.0]
          and doc['format'] == 'designbridge.boxmodel.v1')
    print('SELF-TEST %s' % ('PASS' if ok else 'FAIL'))
    return ok


def main():
    if '--self-test' in sys.argv:
        sys.exit(0 if self_test() else 1)
    if len(sys.argv) < 3:
        print(__doc__)
        sys.exit(2)
    bundle, out = sys.argv[1], sys.argv[2]
    key = None
    if '--key' in sys.argv:
        key = sys.argv[sys.argv.index('--key') + 1]
    written = convert_bundle(bundle, out, key)
    print('CONVERTED %d assets -> %s' % (len(written), out))
    for k, nb, nc, dst in written:
        print('  %-42s bones=%-3d cubes=%-4d %s' % (k, nb, nc, dst))


if __name__ == '__main__':
    main()
