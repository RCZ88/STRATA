#!/usr/bin/env python3
"""ROUND 12: geometric audit of the 8 boss rigs (and the 2 placeholder elite
rigs they ride). Checks: exact duplicate cubes, coplanar overlapping face
pairs (Z-fighting risk), bbox, per-bone structure, colours vs the 12-LUT,
emissive colours, and the valkor coolant-pipe offset geometry question."""
import json
import math
import os

RES = "/home/z/my-project/blockforge/src/main/resources"
BOSSES = {
    "bramble_sentinel": None, "valkor_iron_colossus": None, "ophir_abyssal_leviathan": None,
    "solis_zero_broken_relay": None, "kiln_warden": None, "foundry_furnace_lord": None,
    # placeholder rigs the two unwired elites ride
    "bathysphere_warden": "slag_hound", "twin_relay_wardens": "gloom_lurker_299f",
}
PALETTE = [("22252a", 34, 37, 42), ("2f3338", 47, 51, 56), ("c79a4b", 199, 154, 75),
           ("3f602f", 63, 96, 47), ("32e6ff", 50, 230, 255), ("4e7d70", 78, 125, 112),
           ("8c8982", 140, 137, 130), ("6b5436", 107, 84, 54), ("ffb830", 255, 184, 48),
           ("ff6a1a", 255, 106, 26), ("eae6df", 234, 230, 223), ("301e40", 48, 30, 64)]


def cubes(doc):
    out = []
    for b in doc["bones"]:
        for c in b.get("cubes", []):
            out.append((b["name"], c))
    return out


def aabb(c):
    o, s = c.get("origin", [0, 0, 0]), c.get("size", [0, 0, 0])
    return (o[0], o[1], o[2], o[0] + s[0], o[1] + s[1], o[2] + s[2])


def overlap_zfight(a, b):
    """coplanar on some axis AND overlapping in the other two -> z-fight risk"""
    ax0, ay0, az0, ax1, ay1, az1 = a
    bx0, by0, bz0, bx1, by1, bz1 = b
    for axis in range(3):
        a_lo, a_hi = (ax0, ax1) if axis == 0 else ((ay0, ay1) if axis == 1 else (az0, az1))
        b_lo, b_hi = (bx0, bx1) if axis == 0 else ((by0, by1) if axis == 1 else (bz0, bz1))
        coplanar = (abs(a_lo - b_lo) < 1e-6 and abs(a_hi - b_hi) < 1e-6) or \
                   (abs(a_lo - b_hi) < 1e-6) or (abs(a_hi - b_lo) < 1e-6)
        if not coplanar:
            continue
        o1 = o2 = None
        if axis != 0:
            o1 = max(0, min(ax1, bx1) - max(ax0, bx0))
        if axis != 1:
            o2 = max(0, min(az1, bz1) - max(az0, bz0))
        if axis != 2:
            o2 = max(0, min(ay1, by1) - max(ay0, by0))
        if (o1 or 0) > 1e-6 and (o2 or 0) > 1e-6:
            return True
    return False


for boss, ride in BOSSES.items():
    key = ride or boss
    path = os.path.join(RES, "boxmodels", key + ".json")
    doc = json.load(open(path))
    cs = cubes(doc)
    lo = [1e9] * 3
    hi = [-1e9] * 3
    for _bn, c in cs:
        a = aabb(c)
        lo = [min(lo[i], a[i]) for i in range(3)]
        hi = [max(hi[i], a[i + 3]) for i in range(3)]
    dims = [round(hi[i] - lo[i], 1) for i in range(3)]
    # exact duplicate cubes (same bone, origin, size, color)
    seen = {}
    dups = 0
    for bn, c in cs:
        sig = (bn, tuple(round(x, 3) for x in c.get("origin", [])), tuple(round(x, 3) for x in c.get("size", [])), c.get("color"))
        if sig in seen:
            dups += 1
        seen[sig] = True
    # z-fight pairs (cap the scan for big rigs)
    zf = 0
    boxes = [(bn, aabb(c), c) for bn, c in cs]
    n = len(boxes)
    for i in range(n):
        for j in range(i + 1, n):
            if overlap_zfight(boxes[i][1], boxes[j][1]):
                zf += 1
                if zf <= 3:
                    print(f"    zf-pair: {boxes[i][0]} vs {boxes[j][0]} "
                          f"{[round(v,1) for v in boxes[i][1]]} / {[round(v,1) for v in boxes[j][1]]}")
    # colours
    hexes = {}
    max_dist = 0
    worst = ""
    for _bn, c in cs:
        h = (c.get("color") or "").lstrip("#").lower()
        try:
            r, g, b = int(h[0:2], 16), int(h[2:4], 16), int(h[4:6], 16)
        except ValueError:
            continue
        hexes[h] = hexes.get(h, 0) + 1
        d = min(math.dist((r, g, b), (p[1], p[2], p[3])) for p in PALETTE)
        if d > max_dist:
            max_dist, worst = d, h
    emissive = [h for h in hexes if h in ("ffb830", "ff6a1a", "32e6ff", "eae6df")]
    print(f"{boss} (rig {key}): bones={len(doc['bones'])} cubes={len(cs)} "
          f"dims_vox={dims} dups={dups} zfight_pairs={zf} distinct_colors={len(hexes)} "
          f"worst_palette_dist={max_dist:.0f} ({worst}) emissive_colors={emissive}")
    anims = list(doc.get("animations", {}).keys())
    print(f"    clips: {anims}")
