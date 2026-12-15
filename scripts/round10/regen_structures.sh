#!/usr/bin/env bash
# POST-R10: regenerate every production structure JSON through the REAL
# authoritative compiler (designbridge/structurebridge.py reauthor) so the
# placement metadata is authored by the compiler, not hand-edited.
# Stages to work/p10/reauthor_stage, verifies each diff is placement-only,
# then installs into blockforge resources and re-verifies in place.
set -uo pipefail
ROOT="/home/z/my-project"
SRC="$ROOT/blockforge/src/main/resources/structures"
STAGE="$ROOT/work/p10/reauthor_stage"
SB="$ROOT/designbridge/structurebridge.py"
rm -rf "$STAGE"
mkdir -p "$STAGE"
rc=0
for f in "$SRC"/*.json; do
  n=$(basename "$f")
  python3 "$SB" reauthor "$f" --out "$STAGE/$n" >/dev/null || { echo "REAUTHOR FAILED: $n"; rc=1; }
done
[ $rc -ne 0 ] && exit 1

echo "== verifying each staged file differs from the source ONLY by the placement block =="
python3 - "$SRC" "$STAGE" <<'PY' || exit 1
import json, os, sys
src, stage = sys.argv[1], sys.argv[2]
bad = 0
for fn in sorted(os.listdir(stage)):
    a = json.load(open(os.path.join(src, fn)))
    b = json.load(open(os.path.join(stage, fn)))
    problems = []
    if set(b) - set(a) != {"placement"}:
        problems.append(f"keys changed: +{sorted(set(b)-set(a))} -{sorted(set(a)-set(b))}")
    for k in ("cells", "materials", "forms", "size", "name", "seed", "format"):
        if a.get(k) != b.get(k):
            problems.append(f"field {k} changed")
    pl = b.get("placement")
    if not isinstance(pl, dict) or pl.get("schema") != "strata.placement.v1":
        problems.append("placement block malformed")
    else:
        anc, gp, ct = pl.get("anchor"), pl.get("groundPlaneY"), pl.get("contact")
        if not (isinstance(anc, list) and len(anc) == 3):
            problems.append("anchor malformed")
        if gp != 0:
            problems.append(f"groundPlaneY {gp} != 0")
        if not (isinstance(ct, list) and ct and all(len(c) == 2 for c in ct)):
            problems.append("contact columns malformed/empty")
    if problems:
        bad += 1
        print(f"BAD  {fn}: " + "; ".join(problems))
    else:
        print(f"OK   {fn}: +placement anchor={pl['anchor']} contact={len(pl['contact'])} cols")
print(f"{len(os.listdir(stage))} staged, {bad} bad")
sys.exit(1 if bad else 0)
PY

echo "== installing into blockforge resources =="
for f in "$STAGE"/*.json; do
  cp "$f" "$SRC/$(basename "$f")"
done
echo "== in-place re-verification through the compiler =="
ok=0
for f in "$SRC"/*.json; do
  python3 "$SB" reauthor "$f" --check >/dev/null 2>&1 && ok=$((ok+1)) || echo "CHECK FAILED: $f"
done
echo "in-place reauthor --check OK: $ok/$(ls "$SRC"/*.json | wc -l)"
