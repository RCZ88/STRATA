#!/usr/bin/env python3
"""ROUND 11 STUDIO FLORA CHECK - drives the actual Studio pipeline functions
(compile_source -> mesh_payload / export_artifacts / preview dispatch) on real
flora documents and prints a verdict per stage. Run before AND after the
integration fix to produce honest before/after evidence.

Usage: python3 studio_flora_check.py [asset.flora ...] [--out DIR]
"""
import os
import sys
import shutil
import traceback
from pathlib import Path

HERE = os.path.dirname(os.path.abspath(__file__))
DB = os.path.join(HERE, "..", "..", "designbridge")
sys.path.insert(0, DB)

from studio.compile_bridge import compile_source, export_artifacts, fb_core  # noqa: E402
from studio.payload import mesh_payload  # noqa: E402

ASSETS = [
    os.path.join(HERE, "assets", "cedar_refinery_stand.flora"),
]


def check_stage(name, ok, detail=""):
    print(f"{'PASS' if ok else 'FAIL'}  {name}" + (f"  [{detail}]" if detail else ""))
    return 0 if ok else 1


def main():
    fails = 0
    outdir = os.path.join(HERE, "out", "studio_check")
    shutil.rmtree(outdir, ignore_errors=True)
    os.makedirs(outdir, exist_ok=True)

    for path in sys.argv[1:] or ASSETS:
        slug = os.path.splitext(os.path.basename(path))[0]
        src = open(path).read()
        print(f"\n=== {slug} ===")

        # 1. compile
        try:
            result = compile_source(src)
            fails += check_stage(
                f"{slug}: compile_source kind=flora, syntax PASS",
                result.kind == "flora" and result.verdicts.get("syntax") == "PASS",
                f"kind={result.kind} verdicts={result.verdicts.get('syntax')}/{result.verdicts.get('geometry')}")
            fails += check_stage(
                f"{slug}: geometry PASS (real surface contact)",
                result.verdicts.get("geometry") == "PASS",
                str(result.verdicts.get("geometry_reasons", ""))[:80])
        except Exception as exc:
            fails += check_stage(f"{slug}: compile_source raised", False, repr(exc))
            traceback.print_exc()
            continue

        # 2. viewport mesh payload - the defect: flora used to return EMPTY
        try:
            payload = mesh_payload(result)
            pos = payload.get("positions") or []
            groups = payload.get("groups") or []
            fails += check_stage(
                f"{slug}: mesh_payload returns real triangles", len(pos) >= 9,
                f"{len(pos)//9} tris on the wire")
            fails += check_stage(
                f"{slug}: mesh_payload groups per part", len(groups) >= 1,
                f"{len(groups)} groups: {[g.get('kind') for g in groups]}")
            kinds = {g.get("kind") for g in groups}
            want = {"trunk", "root", "branch", "canopy"}
            fails += check_stage(
                f"{slug}: trunk/root/branch/canopy groups present",
                want.issubset(kinds), ",".join(sorted(str(k) for k in kinds)))
            fails += check_stage(
                f"{slug}: flora payload bounds non-null",
                payload.get("min") is not None and payload.get("max") is not None,
                f"min={payload.get('min')} max={payload.get('max')}")
        except Exception as exc:
            fails += check_stage(f"{slug}: mesh_payload raised", False, repr(exc))
            traceback.print_exc()

        # 3. export artifacts - the defect: flora fell into the prop exporter
        try:
            files = export_artifacts(result, Path(os.path.join(outdir, slug)), slug)
            has_flora = any(f.endswith(".flora.json") for f in files)
            has_stl = any(f.endswith(".stl") for f in files)
            has_obj = any(f.endswith(".obj") for f in files)
            has_png = any(f.endswith("_preview.png") for f in files)
            fails += check_stage(
                f"{slug}: export writes strata.flora.v1 JSON", has_flora,
                ",".join(sorted(files)))
            fails += check_stage(f"{slug}: export writes STL", has_stl)
            fails += check_stage(f"{slug}: export writes OBJ", has_obj)
            fails += check_stage(f"{slug}: export writes preview PNG", has_png)
            if has_flora:
                import json
                fj = json.load(open(os.path.join(outdir, slug, f"{slug}.flora.json")))
                fails += check_stage(
                    f"{slug}: exported JSON is strata.flora.v1",
                    fj.get("format") == "strata.flora.v1"
                    and fj.get("px_per_m") == 16
                    and len(fj.get("parts") or []) == len(result.doc.parts),
                    f"format={fj.get('format')} tris={fj.get('triangles')}")
        except Exception as exc:
            fails += check_stage(f"{slug}: export_artifacts raised", False, repr(exc))
            traceback.print_exc()

        # 4. preview dispatch (what storage.preview_png/thumbnail call through)
        try:
            tmp = os.path.join(outdir, slug, "thumb_probe.png")
            fb_ok = False
            if fb_core is not None:
                fb_core.preview_png(result.doc, tmp)
                fb_ok = os.path.exists(tmp) and os.path.getsize(tmp) > 500
            fails += check_stage(
                f"{slug}: flora preview PNG renders (thumbnail path)", fb_ok,
                f"{os.path.getsize(tmp) if os.path.exists(tmp) else 0} bytes")
        except Exception as exc:
            fails += check_stage(f"{slug}: flora preview render raised", False, repr(exc))
            traceback.print_exc()

    # 5. error identification: a document with a GEOMETRY error (out-of-bounds
    #    orphan branch - the same construct the florabridge selftest uses) must
    #    come back FAIL with the syntax/geometry stages named and reasons
    bad = ("flora bad_orphan size=(24,32,24) seed=3\n"
           "trunk main\n  path (12,0,12) (12,10,12) (12,22,12)  radius 2.0 taper 0.4\n"
           "branch orphan\n  on=main at=0.9 direction=(1.0,0.1,0) length 20\n"
           "  radius 0.8\n")
    # 5b. and a SYNTAX error doc
    bad_syn = "flora bad_syntax size=(16,24,16) seed=1\ntrunk t\n  path (8,0,8)\n"
    try:
        r2 = compile_source(bad)
        v = r2.verdicts
        fails += check_stage(
            "geo-error doc: status FAIL, syntax PASS, geometry FAIL",
            (not r2.ok) and v.get("syntax") == "PASS" and v.get("geometry") == "FAIL",
            f"status={r2.status} syntax={v.get('syntax')} geometry={v.get('geometry')}")
        fails += check_stage(
            "geo-error doc: geometry reasons name the failing parts",
            bool(v.get("geometry_reasons")), str(v.get("geometry_reasons"))[:100])
        # the studio download path must refuse it with an honest reason
        msg = ""
        try:
            export_artifacts(r2, Path(os.path.join(outdir, "bad_orphan")), "bad_orphan")
        except Exception as exc:
            msg = str(exc)
        fails += check_stage(
            "geo-error doc: export refuses, naming asset + stage",
            ("flora" in msg.lower() and ("syntax" in msg.lower() or "geometry" in msg.lower())),
            msg[:120])
    except Exception as exc:
        fails += check_stage("geo-error doc: compile raised", False, repr(exc))
    try:
        r3 = compile_source(bad_syn)
        fails += check_stage(
            "syntax-error doc: status FAIL with syntax FAIL",
            (not r3.ok) and r3.verdicts.get("syntax") == "FAIL",
            f"status={r3.status} syntax={r3.verdicts.get('syntax')} errors={r3.errors}")
    except Exception as exc:
        fails += check_stage("syntax-error doc: compile raised", False, repr(exc))

    print(f"\n=== STUDIO FLORA CHECK: {'OK' if fails == 0 else str(fails) + ' FAILURES'} ===")
    return 0 if fails == 0 else 1


if __name__ == "__main__":
    sys.exit(main())
