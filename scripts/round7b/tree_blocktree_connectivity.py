#!/usr/bin/env python3
"""tree_blocktree_connectivity.py - ROUND 7B Task 7B-a section 2 (block trees).

Connectivity audit of the BLOCK-BUILT strata trees (WorldGen.stampButtressCedar
L719-746 + StructureLoader tree_sluice_cedar_* stamps) in the user save
blockforge/saves/strata.db:
  - 6-connected components over BUTTRESS_CEDAR_LOG(168)/CEDAR_CANOPY_PLATE(169)/
    BUTTRESS_CEDAR_ROOT(214) (+BRAMBLE_VINE(170) drape in a second pass)
  - floating canopy: canopy plates whose component contains no log/root
  - floating trunk segments: logs with air below (v5.8-era floater regression)
  - nearest component to the saved player position

Writes: work/round7b/tree/blocktree_connectivity.json
"""
import json
import os
import sqlite3
import struct
import zlib
from collections import Counter, deque

DB = "/home/z/my-project/blockforge/saves/strata.db"
OUT = "/home/z/my-project/work/round7b/tree/blocktree_connectivity.json"

LOG, CANOPY, ROOT, VINE = 168, 169, 214, 170
TREE_IDS = {LOG, CANOPY, ROOT}


def main():
    con = sqlite3.connect("file:%s?mode=ro" % DB, uri=True)
    cur = con.cursor()
    cur.execute("SELECT k, v FROM meta")
    meta = dict(cur.fetchall())
    seed = int(meta["seed"])
    px, pz = float(meta["px"]), float(meta["pz"])

    chunks = {}
    cur.execute("SELECT cx, cz, data, shapes FROM chunks WHERE seed = ?", (seed,))
    for cx, cz, data, _shapes in cur.fetchall():
        blob = zlib.decompress(data)
        chunks[(cx, cz)] = blob[:65536]

    def block_at(x, y, z):
        if y < 0 or y > 255:
            return 0
        c = chunks.get((x >> 4, z >> 4))
        if c is None:
            return -1  # unloaded neighbor: treat as unknown boundary
        return c[(y << 8) | ((z & 15) << 4) | (x & 15)]

    # collect tree voxels
    tree_cells = []
    for (cx, cz), blocks in chunks.items():
        for i in range(65536):
            b = blocks[i]
            if b in TREE_IDS or b == VINE:
                y = i >> 8
                z = (i >> 4) & 15
                x = i & 15
                tree_cells.append((cx * 16 + x, y, cz * 16 + z, b))

    cellset = {(x, y, z): b for x, y, z, b in tree_cells}
    print("tree-family voxels (168/169/214/170):", len(tree_cells))

    seen = set()
    comps = []
    for start in tree_cells:
        p = (start[0], start[1], start[2])
        if p in seen:
            continue
        q = deque([p])
        seen.add(p)
        comp = []
        has_log = False
        while q:
            x, y, z = q.popleft()
            b = cellset[(x, y, z)]
            comp.append((x, y, z, b))
            if b in TREE_IDS:
                has_log = has_log or b in (LOG, ROOT)
            for dx, dy, dz in ((1, 0, 0), (-1, 0, 0), (0, 1, 0), (0, -1, 0), (0, 0, 1), (0, 0, -1)):
                n = (x + dx, y + dy, z + dz)
                if n in cellset and n not in seen:
                    seen.add(n)
                    q.append(n)
        comps.append((comp, has_log))

    comps.sort(key=lambda t: -len(t[0]))
    print("components:", len(comps))

    report = []
    for comp, has_log in comps[:20]:
        xs = [c[0] for c in comp]; ys = [c[1] for c in comp]; zs = [c[2] for c in comp]
        kinds = Counter(c[3] for c in comp)
        cx0, cz0 = (min(xs) + max(xs)) / 2, (min(zs) + max(zs)) / 2
        dist = ((cx0 - px) ** 2 + (cz0 - pz) ** 2) ** 0.5
        # floating trunk segments: logs with air (0) directly below, ignoring
        # the ground-root cases (214 below is fine; ground blocks break it)
        floaters = []
        for x, y, z, b in comp:
            if b == LOG:
                below = block_at(x, y - 1, z)
                if below == 0:
                    floaters.append((x, y, z))
        # ROUND 7B-a2 completion: component class + base grounding
        has_canopy = kinds.get(CANOPY, 0) > 0
        if has_log:
            cls = "tree_system"
        elif has_canopy:
            cls = "canopy_only_floating"   # canopy with no log/root anywhere in component
        else:
            cls = "vine_only"             # bramble groundcover carpet (not a tree body)
        # base grounding of a tree_system: bottom-most LOG layer, what is under it?
        base_under = Counter()
        if cls == "tree_system":
            log_ys = [y for x, y, z, b in comp if b == LOG]
            if log_ys:
                miny = min(log_ys)
                for x, y, z, b in comp:
                    if b == LOG and y == miny:
                        base_under[block_at(x, y - 1, z)] += 1
        report.append({
            "size": len(comp),
            "blocks": dict(kinds),
            "connected_to_trunk": has_log,
            "component_class": cls,
            "base_under_bottom_logs": {str(k): v for k, v in base_under.most_common()} if cls == "tree_system" else None,
            "bbox": [min(xs), min(ys), min(zs), max(xs), max(ys), max(zs)],
            "center": [cx0, cz0],
            "dist_to_player": round(dist, 1),
            "floating_log_segments": floaters[:10],
            "floating_log_count": len(floaters),
        })
        print("comp size=%5d log=%4d canopy=%4d root=%3d vine=%4d trunk=%s dist=%6.1f floaters=%d bbox_y=%d..%d"
              % (len(comp), kinds.get(LOG, 0), kinds.get(CANOPY, 0), kinds.get(ROOT, 0),
                 kinds.get(VINE, 0), has_log, dist, len(floaters), min(ys), max(ys)))

    # canopy-only floaters across all components
    canopy_only = [c for c, hl in comps if not hl]
    # ROUND 7B-a2 completion: classified totals over ALL components
    cls_counts = Counter()
    cls_voxels = Counter()
    for comp, hl in comps:
        kinds = Counter(c[3] for c in comp)
        if hl:
            k = "tree_system"
        elif kinds.get(CANOPY, 0):
            k = "canopy_only_floating"
        else:
            k = "vine_only"
        cls_counts[k] += 1
        cls_voxels[k] += len(comp)
    tree_systems = [c for c, hl in comps if hl]
    canopy_only_comps = [c for c, hl in comps if not hl and any(c3[3] == CANOPY for c3 in c)]
    # every tree_system component summarized (not just the top-20 report)
    all_tree_systems = []
    for comp, hl in comps:
        if not hl:
            continue
        kinds = Counter(c[3] for c in comp)
        xs = [c[0] for c in comp]; ys = [c[1] for c in comp]; zs = [c[2] for c in comp]
        cx0, cz0 = (min(xs) + max(xs)) / 2, (min(zs) + max(zs)) / 2
        logs = [(x, y, z) for x, y, z, b in comp if b == LOG]
        floaters_all = [(x, y, z) for (x, y, z) in logs if block_at(x, y - 1, z) == 0]
        base = Counter()
        if logs:
            miny = min(y for _x, y, _z in logs)
            base = Counter(block_at(x, miny - 1, z) for x, y, z in logs if y == miny)
        all_tree_systems.append({
            "size": len(comp), "logs": kinds.get(LOG, 0), "canopy": kinds.get(CANOPY, 0),
            "roots": kinds.get(ROOT, 0), "vine_in_comp": kinds.get(VINE, 0),
            "bbox_y": [min(ys), max(ys)],
            "dist_to_player": round(((cx0 - px) ** 2 + (cz0 - pz) ** 2) ** 0.5, 1),
            "floating_log_count": len(floaters_all),
            "base_under_bottom_logs": {str(k): v for k, v in base.most_common()},
        })
    air_base = [t for t in all_tree_systems if t["base_under_bottom_logs"].get("0")]
    out = {
        "db": DB,
        "player": {"px": px, "pz": pz, "seed": seed},
        "tree_voxels_total": len(tree_cells),
        "components_total": len(comps),
        "components_canopy_only_floating": len(canopy_only),
        "component_class_totals": {"components": dict(cls_counts), "voxels": dict(cls_voxels)},
        "tree_system_components": len(tree_systems),
        "canopy_only_floating_components_true": len(canopy_only_comps),
        "all_tree_systems_summary": {
            "count": len(all_tree_systems),
            "with_air_under_bottom_logs": len(air_base),
            "floating_log_total": sum(t["floating_log_count"] for t in all_tree_systems),
            "log_total": sum(t["logs"] for t in all_tree_systems),
            "canopy_total": sum(t["canopy"] for t in all_tree_systems),
            "root_total": sum(t["roots"] for t in all_tree_systems),
            "largest": sorted(all_tree_systems, key=lambda t: -t["size"])[:12],
        },
        "classification_note": "components_canopy_only_floating (legacy field) counts every component "
                               "without a log/root INCLUDING pure BRAMBLE_VINE(170) groundcover blobs; "
                               "canopy_only_floating_components_true counts only components containing "
                               "CEDAR_CANOPY_PLATE(169) with no log/root; vine_only components are "
                               "bramble carpet, not tree bodies.",
        "largest_components": report,
        "nearest_component": min(report, key=lambda r: r["dist_to_player"]) if report else None,
        "method": "6-connected BFS over blocks 168/169/214/170 across all saved chunks; unloaded neighbor chunks counted as unknown boundary",
    }
    os.makedirs(os.path.dirname(OUT), exist_ok=True)
    json.dump(out, open(OUT, "w"), indent=1)
    print("wrote", OUT)


if __name__ == "__main__":
    main()
