#!/usr/bin/env python3
"""Round 20-2 audit part 1: measure every shipped tree-tier structure against
the S1-S4 specs from the 2026.12.19-2 block-form correction."""
import json
from pathlib import Path

BASE = Path("/home/z/my-project/blockforge/src/main/resources/structures")

SPECS = {
    "tree_sluice_cedar_xl":       {"dim": (24, 28, 24), "cells": 772},
    "tree_abyssal_mangrove_xl":    {"dim": (28, 26, 28), "cells": 1074},
    "tree_conduit_strangler_xl":   {"dim": (26, 30, 26), "cells": 1571},
    "tree_rift_helix_banyan_xl":   {"dim": (31, 31, 31), "cells": 2179},
}

def measure(path: Path):
    doc = json.loads(path.read_text())
    cells = doc.get("cells", doc.get("blocks", []))
    n = len(cells)
    xs, ys, zs = [], [], []
    mats = set()
    keys = set()
    for c in cells:
        if isinstance(c, dict):
            keys.update(c.keys())
            p = c.get("pos", c.get("p", [c.get("x", 0), c.get("y", 0), c.get("z", 0)]))
            m = c.get("mat", c.get("m", c.get("material")))
            if m is not None:
                mats.add(str(m))
            xs.append(p[0]); ys.append(p[1]); zs.append(p[2])
        elif isinstance(c, (list, tuple)) and len(c) >= 3:
            xs.append(c[0]); ys.append(c[1]); zs.append(c[2])
    dim = (max(xs) - min(xs) + 1 if xs else 0,
           max(ys) - min(ys) + 1 if ys else 0,
           max(zs) - min(zs) + 1 if zs else 0)
    return n, dim, sorted(mats), sorted(keys), sorted(doc.keys())

print(f"{'file':40s} {'cells':>6s} {'dim(x,y,z)':>14s}  mats")
for p in sorted(BASE.glob("tree_*.json")):
    n, dim, mats, ckeys, dockeys = measure(p)
    spec = SPECS.get(p.stem)
    tag = ""
    if spec:
        ok = (n == spec["cells"] and dim == spec["dim"])
        tag = f"  <== S-spec {spec['dim']}/{spec['cells']}: {'MATCH' if ok else 'DIFFERS'}"
    print(f"{p.name:40s} {n:6d} {str(dim):>14s}  {','.join(mats[:8])}{tag}")
    if spec and not (n == spec["cells"] and dim == spec["dim"]):
        print(f"    dockeys={dockeys} cellkeys={ckeys}")
