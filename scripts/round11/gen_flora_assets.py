#!/usr/bin/env python3
"""ROUND 11 - generate the strata.flora.v1 production exports + the parity
reference dumps.

For each authored .flora document:
  1. compile through the REAL compiler (florabridge.parse + build)
  2. export <key>.json (strata.flora.v1) into blockforge/src/main/resources/flora/
  3. export STL/OBJ + preview PNGs (evidence, scripts/round11/out/)
  4. dump a geometry REFERENCE (triangles, bounds, per-part ranges, sampled
     vertices/colours) the Java side must reproduce deterministically, into
     blockforge/src/main/resources/flora/_reference/<key>.json

The reference is the Studio-side truth: HeadlessTest and the R11 parity gate
compare the game's rebuilt FloraMesh against it.
"""
import json
import os
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.join(HERE, "..", "..")
sys.path.insert(0, os.path.join(ROOT, "designbridge"))
import florabridge as fb  # noqa: E402

ASSETS = [
    "flora_grove_duskcap_fern",
    "flora_ashen_bloomthorn_shrub",
    "flora_cap_shelf_mosslet",
    "flora_cedar_refinery_stand",
]
RES = os.path.join(ROOT, "blockforge", "src", "main", "resources", "flora")
OUT = os.path.join(HERE, "out")

SAMPLE_TRIS = 32  # triangles sampled for the vertex-level parity comparison


def main():
    os.makedirs(RES, exist_ok=True)
    os.makedirs(os.path.join(RES, "_reference"), exist_ok=True)
    manifest = []
    for key in ASSETS:
        src = os.path.join(HERE, "assets", key + ".flora")
        doc = fb.parse(open(src).read())
        tris = fb.build(doc)
        issues, comps = fb.validate(doc)
        errs = [i for i in issues if i[0] == "error"]
        assert not doc.errors, f"{key}: syntax errors: {doc.errors}"
        assert not errs, f"{key}: geometry errors: {errs}"
        assert tris, f"{key}: no triangles"

        # 1. the production export through the real compiler
        out_json = os.path.join(RES, key + ".json")
        fb.export_json(doc, out_json)
        manifest.append(key)

        # 2. meshes + previews (evidence)
        edir = os.path.join(OUT, key)
        os.makedirs(edir, exist_ok=True)
        fb.export_stl(doc, os.path.join(edir, key + ".stl"))
        fb.export_obj(doc, os.path.join(edir, key + ".obj"))
        views = fb.preview_views(doc, edir, slug=key)
        fb.preview_png(doc, os.path.join(edir, key + "_preview.png"))

        # 3. the parity reference - what the Java rebuild must reproduce
        xs = [v[0] for t in tris for v in t[:3]]
        ys = [v[1] for t in tris for v in t[:3]]
        zs = [v[2] for t in tris for v in t[:3]]
        parts = []
        for p in doc.parts:
            a, b = p.params.get("_tri_range", (0, 0))
            parts.append({"kind": p.kind, "id": p.pid, "triStart": a,
                          "triCount": min(b, len(tris)) - a})
        ref = {
            "format": "strata.flora.v1.reference",
            "key": key,
            "triangles": len(tris),
            "size_px": list(doc.size),
            "seed": doc.seed,
            "min": [round(min(xs), 4), round(min(ys), 4), round(min(zs), 4)],
            "max": [round(max(xs), 4), round(max(ys), 4), round(max(zs), 4)],
            "parts": parts,
            # sampled vertices: triangle i, corners flattened
            "sampleVerts": [
                [round(t[k][c], 4) for k in range(3) for c in range(3)]
                for t in tris[:SAMPLE_TRIS]
            ],
            "sampleColors": [
                [round(c, 3) for c in tris[i][3][:3]] for i in range(SAMPLE_TRIS)
            ],
            "materials": {a: {"texture": m["texture"],
                              "color": "#%02x%02x%02x" % m["color"][:3]}
                          for a, m in doc.materials.items()},
        }
        with open(os.path.join(RES, "_reference", key + ".json"), "w") as f:
            json.dump(ref, f, indent=1)

        print(f"{key}: {len(tris)} tris, bounds x[{min(xs):.2f},{max(xs):.2f}] "
              f"y[{min(ys):.2f},{max(ys):.2f}] z[{min(zs):.2f},{max(zs):.2f}], "
              f"{len(views)+1} preview files")

    with open(os.path.join(RES, "_manifest.txt"), "w") as f:
        f.write("# strata.flora.v1 organic mesh species (ROUND 11)\n")
        for key in manifest:
            f.write(key + "\n")
    print("manifest:", ", ".join(manifest))
    return 0


if __name__ == "__main__":
    sys.exit(main())
