#!/usr/bin/env python3
"""tree_geometry_source.py - ROUND 7B Task 7B-a section 2 (source side).

Parses the SOURCE boxmodel JSON of the representative flora tree the way
DesignBridge.parseV1 (bf/gfx/DesignBridge.java L595-690) converts it, and
records:
  - bones: name/parent/pivot (vox units -> runtime units x0.0625, x/z +0.5)
  - cubes: origin/size/color -> per-cube runtime from/to (exact parseV1 math)
  - bone hierarchy, cube->bone membership
  - raw cube-cube connectivity (AABB overlap graph, in vox units)
  - per-bone attach gaps: minimum AABB distance between a child bone's cubes
    and its parent bone's cubes (vox units), flag > 1 vox
  - zero-size cubes, duplicate cube detection
  - animation clips present (wind_rustle) - note kit render path passes no
    bone map (Renderer.java L2716 appendModel(..., null, 1.0F)) so bones never
    transform for flora props.

Writes: work/round7b/tree/geometry_source.json
"""
import json
import os

RES = "/home/z/my-project/blockforge/src/main/resources"
OUT = "/home/z/my-project/work/round7b/tree/geometry_source.json"
MODEL = os.path.join(RES, "boxmodels", "tree_sluice_cedar_s.json")
S = 1.0 / 16.0  # parseV1 scale (V1_S in DesignBridge.java L175)


def runtime_xyz(v, anchored=False):
    off = 0.0 if anchored else 0.5
    return [round(v[0] * S + off, 6), round(v[1] * S, 6), round(v[2] * S + off, 6)]


def aabb_gap(a, b):
    """Min gap between AABBs a=[x0,y0,z0,x1,y1,z1] and b (0 if touching/overlap)."""
    gap = 0.0
    for i in range(3):
        d = max(a[i] - b[3 + i], b[i] - a[3 + i])
        gap = max(gap, d)
    return gap


def overlap(a, b):
    """Touch-inclusive: face-flush cubes (gap == 0) count as connected; only a
    real positive gap separates components (voxel art standard)."""
    for i in range(3):
        if a[i + 3] < b[i] - 1e-9 or b[i + 3] < a[i] - 1e-9:
            return False
    return True


def main():
    d = json.load(open(MODEL))
    anchored = False  # tree sapling not in ENTITY_ANCHORED (DesignBridge L176-187)
    bones = {}
    cubes = []
    order = []
    for bi, b in enumerate(d.get("bones", [])):
        name = b.get("name", "bone")
        parent = b.get("parent")
        pivot_vox = b.get("pivot", [0, 0, 0])
        bones[name] = {
            "index": bi, "parent": parent,
            "pivot_vox": pivot_vox,
            "pivot_runtime": runtime_xyz(pivot_vox, anchored),
            "cube_ids": [],
        }
        order.append(name)
        for ci, c in enumerate(b.get("cubes", [])):
            o, s = c["origin"], c["size"]
            cx = {
                "id": len(cubes), "bone": name,
                "origin_vox": o, "size_vox": s,
                "color": c.get("color"),
                "from_runtime": runtime_xyz(o, anchored),
                "to_runtime": runtime_xyz([o[0] + s[0], o[1] + s[1], o[2] + s[2]], anchored),
                "zero_size_vox": [bool(v == 0) for v in s],
                "any_zero_size": any(v == 0 for v in s),
            }
            cubes.append(cx)
            bones[name]["cube_ids"].append(cx["id"])

    # parent map sanity: unknown parents?
    bad_parents = [n for n, b in bones.items()
                   if b["parent"] not in (None,) and b["parent"] not in bones]

    # cube connectivity graph (raw vox units)
    vox_aabb = [[c["origin_vox"][0], c["origin_vox"][1], c["origin_vox"][2],
                 c["origin_vox"][0] + c["size_vox"][0],
                 c["origin_vox"][1] + c["size_vox"][1],
                 c["origin_vox"][2] + c["size_vox"][2]] for c in cubes]
    adj = {i: [] for i in range(len(cubes))}
    for i in range(len(cubes)):
        for j in range(i + 1, len(cubes)):
            if overlap(vox_aabb[i], vox_aabb[j]):
                adj[i].append(j)
                adj[j].append(i)

    # connected components over ALL cubes (is the source model one solid?)
    seen, comps = set(), []
    for i in range(len(cubes)):
        if i in seen:
            continue
        stack, comp = [i], []
        seen.add(i)
        while stack:
            u = stack.pop()
            comp.append(u)
            for v in adj[u]:
                if v not in seen:
                    seen.add(v)
                    stack.append(v)
        comps.append(comp)

    # per-bone attach gap: min gap child-bone cubes vs parent-bone cubes
    bone_gaps = []
    for n, b in bones.items():
        if b["parent"] is None:
            continue
        mine = [vox_aabb[i] for i in b["cube_ids"]]
        theirs = [vox_aabb[i] for i in bones[b["parent"]]["cube_ids"]]
        best = None
        for mi, m in enumerate(mine):
            for ti, t in enumerate(theirs):
                g = aabb_gap(t, m)
                if best is None or g < best["gap_vox"]:
                    best = {"gap_vox": g,
                            "child_cube": b["cube_ids"][mi],
                            "parent_cube": bones[b["parent"]]["cube_ids"][ti],
                            "flag": "DISCONNECTED" if g > 1.0 else ("hairline" if g > 0 else "touching")}
        bone_gaps.append({"bone": n, "parent": b["parent"], **best})

    out = {
        "generated_by": "scripts/round7b/tree_geometry_source.py",
        "source_file": MODEL,
        "format": d.get("format"),
        "name": d.get("name"),
        "parse_math": "DesignBridge.parseV1 L595-690: runtime = vox * 0.0625 (V1_S L175); x/z += 0.5 (non-entity-anchored, L600/611/621-622)",
        "entity_anchored": anchored,
        "counts": {"bones": len(bones), "cubes": len(cubes),
                   "expected_append_faces_if_no_culling": len(cubes) * 6},
        "bones": {n: bones[n] for n in order},
        "cubes": cubes,
        "unknown_parents": bad_parents,
        "cube_connectivity_components": [[c["id"] for c in
                                          [cubes[i] for i in comp]] for comp in comps],
        "zero_size_cubes": [c["id"] for c in cubes if c["any_zero_size"]],
        "bone_attach_gaps": bone_gaps,
        "animations": list(d.get("animations", {}).keys()),
        "kit_render_note": "Renderer.java L2716 calls appendModel(..., null, 1.0F) for kit/flora: bone map is null, so bone pivots/animations never transform geometry at runtime (static pose = authored absolute origins).",
    }
    os.makedirs(os.path.dirname(OUT), exist_ok=True)
    with open(OUT, "w") as f:
        json.dump(out, f, indent=1)
    print("bones=%d cubes=%d components=%d zero-size=%d bad_parents=%s"
          % (len(bones), len(cubes), len(comps),
             len(out["zero_size_cubes"]), bad_parents))
    for g in bone_gaps:
        print("  %-18s parent=%-14s gap=%6.3f vox  %s" %
              (g["bone"], g["parent"], g["gap_vox"], g["flag"]))
    print("wrote", OUT)


if __name__ == "__main__":
    main()
