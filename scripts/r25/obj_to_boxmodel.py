#!/usr/bin/env python3
"""R25 / R24 W-B - the OBJ -> designbridge.boxmodel.v1 converter.

Converts a triangle-mesh .obj (the studio's ladder/head exports) into the
engine's boxmodel grammar: bones -> cubes {origin, size, color}, the same
format every rig in src/main/resources/boxmodels/ uses.

Pipeline (deterministic, no external deps):
  1. parse .obj: vertices, faces, usemtl spans; the materials.json sidecar
     beside the OBJ maps material names -> palette hexes ("#rrggbb")
  2. normalize: floor at y=0, scale the longest axis to --grid voxels
  3. voxelize: watertight fill by x-axis parity ray casting
  4. greedy merge: x-runs -> xy-rects -> xyz-boxes (keeps cube counts low)
  5. emit one bone ("root") with the merged cubes; colors by nearest-face
     material vote

Usage:
  python3 obj_to_boxmodel.py <model.obj> [-o out.json] [--grid 20]
  python3 obj_to_boxmodel.py --self-test        # round-trip proof, exit 0/1

BLOCKED note (recorded in the R25 round report): the 12 ladder + 3 head OBJ
exports the handoff describes were never delivered to this workspace - the
converter ships now, is proven by the self-test, and converts the bundle the
moment it lands. No geometry is invented.
"""
import json
import os
import sys
import tempfile


def parse_obj(path):
    verts = []
    faces = []  # (idx list, material name)
    cur_mat = None
    with open(path) as f:
        for line in f:
            line = line.strip()
            if line.startswith("v "):
                parts = line.split()
                verts.append((float(parts[1]), float(parts[2]), float(parts[3])))
            elif line.startswith("f "):
                idx = []
                for tok in line.split()[1:]:
                    i = tok.split("/")[0]
                    idx.append(int(i) - 1 if int(i) > 0 else len(verts) + int(i))
                faces.append((idx, cur_mat))
            elif line.startswith("usemtl"):
                cur_mat = line.split()[1] if len(line.split()) > 1 else None
    return verts, faces


def load_palette(model_path):
    """materials.json sits beside the OBJ in the bundle (per-asset)."""
    side = os.path.join(os.path.dirname(model_path) or ".", "materials.json")
    if os.path.exists(side):
        try:
            with open(side) as f:
                return json.load(f)
        except Exception:
            return {}
    return {}


def normalize(verts, grid):
    xs = [v[0] for v in verts]
    ys = [v[1] for v in verts]
    zs = [v[2] for v in verts]
    minx, maxx = min(xs), max(xs)
    miny, maxy = min(ys), max(ys)
    minz, maxz = min(zs), max(zs)
    span = max(maxx - minx, maxy - miny, maxz - minz) or 1.0
    s = grid / span
    return [((x - minx) * s, (y - miny) * s, (z - minz) * s) for x, y, z in verts]


def voxelize(verts, faces, grid):
    """watertight fill via x-axis parity casting; returns {(i,j,k): matKey}."""
    tris = []
    for idx, mat in faces:
        for a in range(1, len(idx) - 1):
            tris.append((verts[idx[0]], verts[idx[a]], verts[idx[a + 1]], mat))
    solid = {}

    def inside(i, j, k):
        cx, cy, cz = i + 0.5, j + 0.5, k + 0.5
        crossings = 0
        for (v0, v1, v2, mat) in tris:
            # (y,z)-plane containment by edge-sign test
            def sgn(px, py, ax, ay, bx, by):
                return (px - bx) * (ay - by) - (ax - bx) * (py - by)
            d1 = sgn(cy, cz, v0[1], v0[2], v1[1], v1[2])
            d2 = sgn(cy, cz, v1[1], v1[2], v2[1], v2[2])
            d3 = sgn(cy, cz, v2[1], v2[2], v0[1], v0[2])
            has_neg = d1 < 0 or d2 < 0 or d3 < 0
            has_pos = d1 > 0 or d2 > 0 or d3 > 0
            if has_neg and has_pos:
                continue
            # plane equation through v0 with normal (v1-v0)x(v2-v0)
            e1 = (v1[0] - v0[0], v1[1] - v0[1], v1[2] - v0[2])
            e2 = (v2[0] - v0[0], v2[1] - v0[1], v2[2] - v0[2])
            nx = e1[1] * e2[2] - e1[2] * e2[1]
            ny = e1[2] * e2[0] - e1[0] * e2[2]
            nz = e1[0] * e2[1] - e1[1] * e2[0]
            if abs(nx) < 1e-12:
                continue  # triangle parallel to the ray
            px = v0[0] - (ny * (cy - v0[1]) + nz * (cz - v0[2])) / nx
            if px > cx:
                crossings += 1
        return crossings % 2 == 1

    for j in range(grid):
        for k in range(grid):
            for i in range(grid):
                if inside(i, j, k):
                    # nearest-face material vote (deterministic)
                    best, bestd = None, 1e30
                    for (v0, v1, v2, mat) in tris:
                        gx = (v0[0] + v1[0] + v2[0]) / 3.0
                        gy = (v0[1] + v1[1] + v2[1]) / 3.0
                        gz = (v0[2] + v1[2] + v2[2]) / 3.0
                        d = (gx - i - 0.5) ** 2 + (gy - j - 0.5) ** 2 + (gz - k - 0.5) ** 2
                        if d < bestd:
                            bestd, best = d, mat
                    solid[(i, j, k)] = best
    return solid


def greedy_boxes(solid):
    """x-run -> xy-rect -> xyz-box greedy merge (deterministic scan order)."""
    unused = set(solid.keys())
    boxes = []
    while unused:
        i0, j0, k0 = min(unused)
        i1 = i0
        while (i1 + 1, j0, k0) in unused:
            i1 += 1
        j1 = j0
        while all((i, j1 + 1, k0) in unused for i in range(i0, i1 + 1)):
            j1 += 1
        k1 = k0
        while all((i, j, k1 + 1) in unused
                  for i in range(i0, i1 + 1) for j in range(j0, j1 + 1)):
            k1 += 1
        boxes.append((i0, j0, k0, i1 - i0 + 1, j1 - j0 + 1, k1 - k0 + 1))
        for i in range(i0, i1 + 1):
            for j in range(j0, j1 + 1):
                for k in range(k0, k1 + 1):
                    unused.discard((i, j, k))
    return boxes


def convert(obj_path, grid=20, out_path=None):
    verts, faces = parse_obj(obj_path)
    if not verts or not faces:
        raise SystemExit(f"obj_to_boxmodel: {obj_path} has no vertices/faces")
    palette = load_palette(obj_path)
    verts = normalize(verts, grid)
    solid = voxelize(verts, faces, grid)
    if not solid:
        raise SystemExit("obj_to_boxmodel: voxelization produced an empty solid "
                         "(is the mesh watertight?)")
    boxes = greedy_boxes(solid)

    def color_of(i0, j0, k0):
        mat = solid.get((i0, j0, k0))
        if mat and mat in palette:
            hexv = palette[mat]
            return hexv if str(hexv).startswith("#") else "#" + str(hexv)
        return "#8a8a8a"  # neutral gunmetal fallback (declared, visible)

    doc = {
        "name": os.path.basename(obj_path).replace(".obj", ""),
        "format": "designbridge.boxmodel.v1",
        "bones": [{
            "name": "root",
            "parent": None,
            "pivot": [0.0, 0.0, 0.0],
            "cubes": [{
                "origin": [float(i0), float(j0), float(k0)],
                "size": [float(w), float(h), float(d)],
                "color": color_of(i0, j0, k0),
            } for (i0, j0, k0, w, h, d) in boxes],
        }],
    }
    if out_path:
        with open(out_path, "w") as f:
            f.write(json.dumps(doc, indent=1) + "\n")
    return doc, solid


def self_test():
    """Synthetic round-trip proof: a closed 2x4x2 tower, voxelized, merged,
    coverage-checked, palette-mapped, grammar-checked."""
    tmp = tempfile.mkdtemp(prefix="obj2bm_")

    def wall(mat, x0, y0, z0, x1, y1, z1):
        return [(mat, [(x0, y0, z0), (x1, y1, z1), (x0, y0, z1)]),
                (mat, [(x0, y0, z0), (x1, y1, z1), (x1, y1, z0)])]

    tris = []
    # closed box: top, bottom, four walls (all "brushed_brass")
    for y in (0, 4):
        for mat in ("brushed_brass",):
            tris.append((mat, [(0, y, 0), (2, y, 2), (0, y, 2)]))
            tris.append((mat, [(0, y, 0), (2, y, 2), (2, y, 0)]))
    tris += wall("brushed_brass", 0, 0, 0, 0, 4, 2)
    tris += wall("brushed_brass", 2, 0, 0, 2, 4, 2)
    tris += wall("brushed_brass", 0, 0, 0, 2, 4, 0)
    tris += wall("brushed_brass", 0, 0, 2, 2, 4, 2)

    obj = os.path.join(tmp, "selftest.obj")
    with open(obj, "w") as f:
        f.write("mtllib unused.mtl\n")
        for mat, tri in tris:
            f.write(f"usemtl {mat}\n")
            for v in tri:
                f.write(f"v {v[0]} {v[1]} {v[2]}\n")
        vi = 1
        for mat, tri in tris:
            a, b, c = vi, vi + 1, vi + 2
            f.write(f"f {a} {b} {c}\n")
            vi += 3
    # (single-sided faces: the parity fill counts each surface crossing once)
    with open(os.path.join(tmp, "materials.json"), "w") as f:
        json.dump({"brushed_brass": "#E8C86A"}, f)

    doc, solid = convert(obj, grid=8)
    cubes = doc["bones"][0]["cubes"]
    problems = []
    covered = set()
    for c in cubes:
        i0, j0, k0 = int(c["origin"][0]), int(c["origin"][1]), int(c["origin"][2])
        w, h, d = int(c["size"][0]), int(c["size"][1]), int(c["size"][2])
        if w <= 0 or h <= 0 or d <= 0:
            problems.append("non-positive cube size")
        for i in range(i0, i0 + w):
            for j in range(j0, j0 + h):
                for k in range(k0, k0 + d):
                    if (i, j, k) in covered:
                        problems.append("cube overlap")
                    covered.add((i, j, k))
                    if (i, j, k) not in solid:
                        problems.append("cube covers an empty voxel")
    missing = set(solid) - covered
    if missing:
        problems.append(f"{len(missing)} solid voxels not covered")
    if not any(c["color"] == "#E8C86A" for c in cubes):
        problems.append("palette color not applied")
    if len(cubes) > 12:
        problems.append(f"greedy merge weak: {len(cubes)} cubes for a plain box")
    if doc.get("format") != "designbridge.boxmodel.v1":
        problems.append("wrong format tag")
    for b in doc.get("bones", []):
        for c in b.get("cubes", []):
            if set(c.keys()) - {"origin", "size", "color"}:
                problems.append("unknown cube keys")
    if problems:
        print("SELF-TEST FAIL:")
        for p in problems:
            print("  -", p)
        return 1
    print(f"SELF-TEST PASS: {len(solid)} voxels -> {len(cubes)} cubes, "
          f"palette OK, coverage exact, grammar designbridge.boxmodel.v1")
    return 0


def main():
    if "--self-test" in sys.argv:
        sys.exit(self_test())
    args = sys.argv[1:]
    if not args:
        print(__doc__)
        sys.exit(2)
    obj = args[0]
    out = None
    grid = 20
    if "-o" in args:
        out = args[args.index("-o") + 1]
    if "--grid" in args:
        grid = int(args[args.index("--grid") + 1])
    doc, _ = convert(obj, grid, out)
    if out is None:
        print(json.dumps(doc, indent=1))
    else:
        print(f"obj_to_boxmodel: wrote {out} "
              f"({len(doc['bones'][0]['cubes'])} cubes)")
    sys.exit(0)


if __name__ == "__main__":
    main()
