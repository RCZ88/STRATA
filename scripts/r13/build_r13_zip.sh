#!/usr/bin/env bash
# R13 FINAL deliverable zip: the playable game (with the UiKit production UI),
# the RmlUi comparison artifacts + its buildable bridge, the DesignBridge
# compilers, the master engineering register, every gate the round cites, and
# the visual evidence. Layout mirrors the R6A/R8/R10/R11/R12 playable zips.
set -euo pipefail
ROOT="/home/z/my-project"
STAGE="$ROOT/work/round13_zip/STRATA_R13_PLAYABLE"
OUT="$ROOT/download/STRATA_R13_PLAYABLE_LATEST.zip"
rm -rf "$ROOT/work/round13_zip"
mkdir -p "$STAGE"

# the game (source incl. ui_documents/rmlui/fonts resources, compiled classes,
# libs + the RmlUi bridge native, launch files, probe classes)
cp -r "$ROOT/blockforge/src"        "$STAGE/src"
cp -r "$ROOT/blockforge/lib"        "$STAGE/lib"
mkdir -p "$STAGE/build" && cp -r "$ROOT/blockforge/build/classes" "$STAGE/build/classes"
mkdir -p "$STAGE/native" && cp "$ROOT/blockforge/native/rmlui_bridge.cpp" "$STAGE/native/"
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

# docs: master engineering register + UI comparison + every cited round report
mkdir -p "$STAGE/docs"
cp "$ROOT"/docs/*.md "$STAGE/docs/" 2>/dev/null || true
cp "$ROOT"/download/ROUND*_*.md "$STAGE/docs/" 2>/dev/null || true
cp "$ROOT"/download/POST_R10_INTEGRATION_VERIFICATION_REPORT.md "$STAGE/docs/" 2>/dev/null || true
cp "$ROOT"/download/R12_*.md "$STAGE/docs/" 2>/dev/null || true

# round tooling the user is meant to re-run
mkdir -p "$STAGE/scripts"
for d in round4 round5c round7b round9 round10 round11 round12 r13; do
  cp -r "$ROOT/scripts/$d" "$STAGE/scripts/$d" 2>/dev/null || true
done
cp "$ROOT/scripts/compile_only.sh" "$STAGE/scripts/"
cp "$ROOT/scripts/run_headless.sh" "$STAGE/scripts/" 2>/dev/null || true
cp "$ROOT/scripts/run_glgate.sh"  "$STAGE/scripts/" 2>/dev/null || true
cp "$ROOT/scripts/build_blockforge.sh" "$STAGE/scripts/"

# R13 visual evidence: both UI candidates, the production gate, the VLM reads
mkdir -p "$STAGE/docs/r13_evidence"
cp -r "$ROOT/blockforge/glgate/uiproto" "$STAGE/docs/r13_evidence/uiproto" 2>/dev/null || true
cp -r "$ROOT/blockforge/glgate/uiprod"  "$STAGE/docs/r13_evidence/uiprod" 2>/dev/null || true
for f in "$ROOT"/download/R12_*.png; do
  cp "$f" "$STAGE/docs/r13_evidence/" 2>/dev/null || true
done

echo "== building zip =="
cd "$ROOT/work/round13_zip"
rm -f "$OUT"
zip -qr "$OUT" STRATA_R13_PLAYABLE -x "*.db" -x "*.db-wal" -x "*.db-shm" -x "*/saves/*"
echo "== verifying =="
unzip -t "$OUT" > "$ROOT/work/round13_zip/unzip_test.txt"
tail -1 "$ROOT/work/round13_zip/unzip_test.txt"
ENTRIES=$(unzip -l "$OUT" | tail -1 | awk '{print $2}')
SHA=$(sha256sum "$OUT" | awk '{print $1}')
echo "entries=$ENTRIES sha256=$SHA"

# SHA256SUMS quotes THIS artifact's own entry count (the R11 lesson), with
# the R12 record preserved.
SUMS="$ROOT/download/SHA256SUMS.txt"
touch "$SUMS"
python3 - "$OUT" "$SUMS" "$ENTRIES" "$SHA" <<'PYEOF'
import sys
zip_path, sums, entries, sha = sys.argv[1], sys.argv[2], sys.argv[3], sys.argv[4]
lines = open(sums).read().splitlines()
name = zip_path.split("/")[-1]
lines = [l for l in lines if name not in l] + [f"{sha}  {name}  # R13 playable ({entries} entries)"]
open(sums, "w").write("\n".join(lines) + "\n")
print("SHA256SUMS updated")
PYEOF
ls -la "$OUT"
