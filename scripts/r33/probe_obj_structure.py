#!/usr/bin/env python3
"""R33: probe the DesignBridge native OBJ export structure.

Hypothesis to verify across every uploaded asset:
  - `o <name>` groups are BONES
  - every box is exported as 12 consecutive triangles (6 quad faces x 2)
  - vertex format `v x y z slot` where slot = 1-based materials.json slot index
  - each 12-tri chunk is a closed axis-aligned box with ONE uniform slot
Exit 0 + summary on success; prints violations otherwise.
"""
import glob, os, sys

root = sys.argv[1] if len(sys.argv) > 1 else '/tmp/upload_check'
ok_files = 0
bad = []
total_boxes = 0
zero_boxes = 0
files = sorted(glob.glob(os.path.join(root, '*/*.obj')))
for objf in files:
    key = os.path.dirname(objf)
    verts = []
    groups = {}
    cur = None
    for line in open(objf):
        line = line.strip()
        if line.startswith('o '):
            cur = line[2:]
            groups[cur] = []
        elif line.startswith('v '):
            p = line.split()
            verts.append((float(p[1]), float(p[2]), float(p[3]),
                          float(p[4]) if len(p) > 4 else -1))
        elif line.startswith('f '):
            idx = [int(t.split('/')[0]) - 1 for t in line.split()[1:]]
            groups[cur].append(idx)
    file_ok = True
    for g, tris in groups.items():
        if not tris:
            continue
        if len(tris) % 12:
            file_ok = False
            bad.append((key, g, 'tris%12=%d' % len(tris)))
            continue
        for c0 in range(0, len(tris), 12):
            chunk = tris[c0:c0 + 12]
            vs = []
            for t in chunk:
                if len(t) != 3:
                    file_ok = False
                    bad.append((key, g, 'non-triangle face'))
                    break
                for i in t:
                    vs.append(verts[i])
            if not file_ok:
                break
            xs = set(round(v[0], 4) for v in vs)
            ys = set(round(v[1], 4) for v in vs)
            zs = set(round(v[2], 4) for v in vs)
            slots = set(v[3] for v in vs)
            if len(xs) > 2 or len(ys) > 2 or len(zs) > 2:
                file_ok = False
                bad.append((key, g, 'not axis-aligned'))
                break
            if len(slots) != 1:
                file_ok = False
                bad.append((key, g, 'mixed slot %s' % slots))
                break
            sz = (max(xs) - min(xs), max(ys) - min(ys), max(zs) - min(zs))
            if 0 in sz:
                zero_boxes += 1
            total_boxes += 1
    if file_ok:
        ok_files += 1
print('FILES OK %d / %d   boxes=%d zero-size=%d' % (ok_files, len(files), total_boxes, zero_boxes))
for b in bad[:20]:
    print('  BAD', b)
sys.exit(0 if ok_files == len(files) and not bad else 1)
