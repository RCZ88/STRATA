#!/usr/bin/env bash
# R14 FINAL deliverable zip: the playable game with the completed production UI,
# the canon-decision + fractional-geometry ruling documents, the DesignBridge
# compilers + studio, the rebuilt master register (147 issues), every gate the
# round cites, the bench harness, and the visual evidence (uiprod captures at
# three resolutions). Layout mirrors the R6A/R8/R10-R13 playable zips.
set -euo pipefail
ROOT="/home/z/my-project"
STAGE="$ROOT/work/round14_zip/STRATA_1_0_PLAYABLE"
OUT="$ROOT/download/STRATA_1_0_PLAYABLE_LATEST.zip"
rm -rf "$ROOT/work/round14_zip"
mkdir -p "$STAGE"

# the game (source incl. ui_documents/fonts resources, compiled classes,
# libs, launch files, probe classes, templates)
cp -r "$ROOT/blockforge/src"        "$STAGE/src"
cp -r "$ROOT/blockforge/lib"        "$STAGE/lib"
mkdir -p "$STAGE/build" && cp -r "$ROOT/blockforge/build/classes" "$STAGE/build/classes"
mkdir -p "$STAGE/native" && cp "$ROOT/blockforge/native/rmlui_bridge.cpp" "$STAGE/native/" 2>/dev/null || true
cp "$ROOT/blockforge/settings.json" "$STAGE/" 2>/dev/null || true
cp "$ROOT/blockforge/controls.json" "$STAGE/" 2>/dev/null || true
cp "$ROOT/blockforge/play-linux-mac.sh" "$STAGE/" 2>/dev/null || true
cp "$ROOT/blockforge/PLAY_WINDOWS.bat" "$STAGE/" 2>/dev/null || true
cp -r "$ROOT/blockforge/probe"      "$STAGE/probe" 2>/dev/null || true
cp -r "$ROOT/blockforge/templates"   "$STAGE/templates" 2>/dev/null || true

# the authoritative DesignBridge compilers + studio
mkdir -p "$STAGE/designbridge"
cp "$ROOT"/designbridge/*.py "$STAGE/designbridge/" 2>/dev/null || true
cp -r "$ROOT/designbridge/studio" "$STAGE/designbridge/studio" 2>/dev/null || true

# docs: the master register + canon rulings + every cited round report
mkdir -p "$STAGE/docs"
cp "$ROOT"/docs/*.md "$STAGE/docs/" 2>/dev/null || true
cp "$ROOT"/download/ROUND*_*.md "$STAGE/docs/" 2>/dev/null || true
cp "$ROOT"/download/POST_R10_INTEGRATION_VERIFICATION_REPORT.md "$STAGE/docs/" 2>/dev/null || true
cp "$ROOT"/download/R12_*.md "$STAGE/docs/" 2>/dev/null || true
cp "$ROOT"/download/ROUND14_IMPLEMENTATION_REPORT.md "$STAGE/docs/" 2>/dev/null || true

# round tooling the user is meant to re-run
mkdir -p "$STAGE/scripts"
for d in round4 round5c round7b round9 round10 round11 round12 r13 r14; do
  cp -r "$ROOT/scripts/$d" "$STAGE/scripts/$d" 2>/dev/null || true
done
cp "$ROOT/scripts/compile_only.sh" "$STAGE/scripts/"
cp "$ROOT/scripts/build_blockforge.sh" "$STAGE/scripts/"

# R14 visual + bench evidence: the uiprod captures (3 resolutions, 9 screens)
# and the eight llvmpipe-directional bench rows
mkdir -p "$STAGE/docs/r14_evidence/uiprod"
# R15: the uiprod capture source may be gone after a recycle - the R14B
# captures ship in backup_r14/STRATA_R14_PART4_VISUAL_EVIDENCE.zip, so
# restore them from there when the live folder is empty
if ls "$ROOT"/work/r14_test/uiprod_run/glgate/uiprod/*.png >/dev/null 2>&1; then
for f in "$ROOT"/work/r14_test/uiprod_run/glgate/uiprod/*.png; do
  case "$f" in
    *probe_button_band*|*fontpage_*) ;;   # defect-hunt scaffolding, not evidence
    *) cp "$f" "$STAGE/docs/r14_evidence/uiprod/" ;;
  esac
done
fi
# fallback: restore the R14B visual evidence from the tracked parts
if ! ls "$STAGE"/docs/r14_evidence/uiprod/*.png >/dev/null 2>&1; then
  mkdir -p /tmp/r14b_ev && unzip -qo "$ROOT/backup_r14/STRATA_R14_PART4_VISUAL_EVIDENCE.zip" -d /tmp/r14b_ev 2>/dev/null || true
  find /tmp/r14b_ev -name '*.png' -path '*uiprod*' -exec cp {} "$STAGE/docs/r14_evidence/uiprod/" \; 2>/dev/null || true
  rm -rf /tmp/r14b_ev
fi
cp "$ROOT"/work/r14_test/uiprod_run/glgate/uiprod/report.txt "$STAGE/docs/r14_evidence/uiprod/" 2>/dev/null || true
# R14B: the tree evidence set - far/mid/near captures + the trees report
mkdir -p "$STAGE/docs/r14_evidence/trees"
for f in "$ROOT"/work/r14_test/trees_run/glgate/trees/r14b_tree_*.png; do
  [ -e "$f" ] && cp "$f" "$STAGE/docs/r14_evidence/trees/" || true
done
cp "$ROOT"/work/r14_test/trees_run/glgate/trees/report.txt "$STAGE/docs/r14_evidence/trees/" 2>/dev/null || true
cp "$ROOT"/work/r14_test/trees_run/run.log "$STAGE/docs/r14_evidence/trees/trees_gate_run.log" 2>/dev/null || true
mkdir -p "$STAGE/docs/r14_evidence/bench"
cp "$ROOT"/blockforge/bench_*.csv "$STAGE/docs/r14_evidence/bench/" 2>/dev/null || true

echo "== building zip =="
cd "$ROOT/work/round14_zip"
rm -f "$OUT"
zip -qr "$OUT" STRATA_1_0_PLAYABLE -x "*.db" -x "*.db-wal" -x "*.db-shm" -x "*/saves/*" -x "*.jar.sha256"
echo "== verifying =="
unzip -t "$OUT" > "$ROOT/work/round14_zip/unzip_test.txt"
tail -1 "$ROOT/work/round14_zip/unzip_test.txt"
ENTRIES=$(unzip -l "$OUT" | tail -1 | awk '{print $2}')
SHA=$(sha256sum "$OUT" | awk '{print $1}')
echo "entries=$ENTRIES sha256=$SHA"

# SHA256SUMS quotes THIS artifact's own entry count (the R11 lesson), with
# the R13 record preserved.
SUMS="$ROOT/download/SHA256SUMS.txt"
touch "$SUMS"
python3 - "$OUT" "$SUMS" "$ENTRIES" "$SHA" <<'PYEOF'
import sys
zip_path, sums, entries, sha = sys.argv[1], sys.argv[2], sys.argv[3], sys.argv[4]
lines = open(sums).read().splitlines()
name = zip_path.split("/")[-1]
lines = [l for l in lines if name not in l] + [f"{sha}  {name}  # STRATA 1.0 playable ({entries} entries)"]
open(sums, "w").write("\n".join(lines) + "\n")
print("SHA256SUMS updated")
PYEOF
ls -la "$OUT"
