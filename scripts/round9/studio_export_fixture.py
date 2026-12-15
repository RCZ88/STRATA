#!/usr/bin/env python3
"""ROUND 9 (COMMIT B): exporter->runtime roundtrip for the placement metadata.

Builds Fixture B (L-shaped structure with large empty bbox regions) and
Fixture C (hollow box with an explicit empty centre) as structurebridge .sb
documents, exports them through the PATCHED exporter
(structurebridge_placement.py - emits strata.placement.v1 metadata), and
writes the JSONs for the Java side to parse with the strict adapter.
"""
import importlib.util
import json
import os
import sys

HERE = os.path.dirname(os.path.abspath(__file__))
OUT = "/home/z/my-project/work/round9/commitB"
os.makedirs(OUT, exist_ok=True)

spec = importlib.util.spec_from_file_location(
    "sbp", os.path.join(HERE, "studio_patch", "structurebridge_placement.py"))
sbp = importlib.util.module_from_spec(spec)
spec.loader.exec_module(sbp)

FIXTURE_B = '''
structure "r9_fixture_b_lshape" size=(9,5,9) seed=7
note "ROUND 9 fixture B: L-shape, 24.4% bbox fill, empty regions must survive"
material leg weathered_steel color=#3A3F45
fill (0,0,0) (2,4,2) material=leg
fill (3,0,0) (8,2,2) material=leg
'''

FIXTURE_C = '''
structure "r9_fixture_c_hollow" size=(7,5,7) seed=9
note "ROUND 9 fixture C: hollow box, empty centre must stay empty"
material shell soot_iron_plate color=#43484F
fill (0,0,0) (6,4,6) material=shell hollow=true
'''

fixtures = []
for name, text in (("fixture_b_lshape", FIXTURE_B), ("fixture_c_hollow", FIXTURE_C)):
    doc = sbp.parse(text)
    if doc.errors:
        print(f"{name}: COMPILE ERRORS: {doc.errors}")
        sys.exit(1)
    out_path = os.path.join(OUT, f"{name}.json")
    sbp.export_json(doc, out_path)
    d = json.load(open(out_path))
    occ = len(d["cells"])
    w, h, dd = d["size"]
    bbox = w * h * dd
    pl = d.get("placement")
    n_contact = len(pl["contact"]) if pl else 0
    print(f"{name}: bbox {w}x{h}x{dd} ({bbox}) occupied {occ} "
          f"({100.0*occ/bbox:.1f}%) anchor={pl['anchor'] if pl else None} "
          f"groundPlaneY={pl['groundPlaneY'] if pl else None} contactColumns={n_contact}")
    fixtures.append((name, out_path))

print(f"\nexported: {len(fixtures)} fixtures -> {OUT}")
for name, p in fixtures:
    print("  " + p)
