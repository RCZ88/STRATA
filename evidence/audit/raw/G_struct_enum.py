#!/usr/bin/env python3
# G1 audit helper: enumerate every structures/*.json with declared size,
# cell count, seed, and the W8 STAND-IN vs STUDIO EXPORT verdict rule
# (StructureLoader.java:324-331: 1104/3304/3307/6604 -> ENGINE STAND-IN R20.2;
#  2204/4404 -> ENGINE STAND-IN mesh-species; 11/21/4711 -> STUDIO EXPORT).
import json, os, sys, glob

BASE = "/home/z/my-project/blockforge/src/main/resources/structures"
files = sorted(glob.glob(os.path.join(BASE, "*.json")))
retired = sorted(glob.glob(os.path.join(BASE, "retired", "*.json")))

def verdict(seed, key):
    if seed is None:
        return "UNKNOWN SEED (authoring gap)"
    if seed in (1104, 3304, 3307, 6604):
        return "ENGINE STAND-IN (R20.2 spec)"
    if seed in (2204, 4404):
        return "ENGINE STAND-IN (mesh-species conversion)"
    if seed in (11, 21, 4711):
        return "STUDIO EXPORT"
    return "other seed (no W8 rule; boot report prints only tree_*_xl)"

def emit(path, tag):
    try:
        d = json.load(open(path))
    except Exception as e:
        print(f"{os.path.basename(path)}\tPARSE ERROR {e}")
        return
    size = d.get("size")
    cells = d.get("cells", [])
    seed = d.get("seed")
    name = d.get("name", "?")
    n = len(cells)
    # verify all cells inside declared bounds (read-only check)
    out_of_bounds = 0
    if size:
        for c in cells:
            at = c.get("at", [0, 0, 0])
            if any(at[i] >= size[i] for i in range(3)) or any(at[i] < 0 for i in range(3)):
                out_of_bounds += 1
    v = verdict(seed, name)
    print(f"{os.path.basename(path)}\tname={name}\tsize={size}\tcells={n}\tseed={seed}\toob={out_of_bounds}\t{tag}\t{v}")

print("file\tname\tsize\tcells\tseed\toob\tlocation\tW8-verdict")
tot = 0
for f in files:
    emit(f, "resources/structures")
    d = json.load(open(f))
    tot += len(d.get("cells", []))
print(f"--TOTAL top-level files: {len(files)} cells: {tot}")
for f in retired:
    emit(f, "resources/structures/retired")
