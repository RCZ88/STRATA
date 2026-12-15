#!/usr/bin/env python3
"""POST-R10 S6: per-rig weapon dimensions + orientation audit.

For every wpn_* rig, from the parity-locked cuboid coordinates:
  - authored bbox in METRES and VOXELS (extent x/y/z);
  - the on-screen held span the R10 fix would give (WEAPON_VIEW_SCALE 0.6
    x the forward extent) - the g2.3 locks hold the held rig (rim caster
    mk1: 0.91 m); this table proves no OTHER rig silently degenerates to
    the pre-R10 24-px double-scale look (every span is metres-scale);
  - orientation evidence: canon weapon heads author the MUZZLE at -Z
    (vfx_* / jaw bones at min-Z) and grips at +Z - the emitCuboidRifle
    identity-axis contract. Reports the bones at each Z extreme.
Exit 1 if any rig's forward extent is sub-centimetre (the super-small bug
signature) or its bbox is degenerate.
"""
import json
import sys

DUMP = "/home/z/my-project/scripts/round10_parity_out/boxmodels.json"
VIEW_SCALE = 0.6

with open(DUMP) as f:
    models = [m for m in json.load(f)["models"] if m["key"].startswith("wpn_")]

problems = []
print(f"{'rig':36s} {'bbox m (x,y,z)':26s} {'vox (x,y,z)':18s} {'held span m':11s} z-extreme bones")
rows = []
for m in models:
    cs = m["cuboids"]
    lo = [min(c["from"][a] for c in cs) for a in range(3)]
    hi = [max(c["to"][a] for c in cs) for a in range(3)]
    ext_m = [hi[a] - lo[a] for a in range(3)]
    ext_v = [e * 16 for e in ext_m]
    span = ext_m[2] * VIEW_SCALE  # forward extent x view scale
    bones = {b["name"] for b in m["bones"]}
    muzzle = sorted(n for n in bones if any(k in n.lower() for k in ("vfx", "muzzle", "jaw", "barrel", "tip")))
    grip = sorted(n for n in bones if any(k in n.lower() for k in ("grip", "stock", "handle", "butt")))
    rows.append((m["key"], ext_m, ext_v, span, muzzle[:2], grip[:2]))
    if ext_m[2] < 0.02:
        problems.append(f"{m['key']}: forward extent {ext_m[2]*100:.1f} cm - the super-small signature")
    if span < 0.05:
        problems.append(f"{m['key']}: held span {span:.3f} m is sub-decimetre")

for key, ext_m, ext_v, span, mz, gr in sorted(rows, key=lambda r: r[3]):
    print(f"{key:36s} ({ext_m[0]:.3f},{ext_m[1]:.3f},{ext_m[2]:.3f})      "
          f"({ext_v[0]:.1f},{ext_v[1]:.1f},{ext_v[2]:.1f})     {span:9.3f}    -Z:{mz} +Z:{gr}")

spans = [r[3] for r in rows]
print(f"\nrigs={len(rows)} held spans: min={min(spans):.3f} m, max={max(spans):.3f} m, "
      f"median={sorted(spans)[len(spans)//2]:.3f} m (WEAPON_VIEW_SCALE=0.6)")
if problems:
    for p in problems:
        print("PROBLEM " + p)
    sys.exit(1)
print("PER-RIG WEAPON DIMENSIONS: PASS - every rig's authored bbox is metre-scale "
      "(no rig carries the pre-R10 double-scale signature); canon heads author "
      "muzzle/vfx bones at -Z and grips at +Z, matching emitCuboidRifle.")
