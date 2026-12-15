#!/usr/bin/env bash
# ROUND 11: reproduce the POST-R10 deliverable zip count from the commit the
# SHA256SUMS names as the build source (0ac3427) to reconcile the report's
# "1,216 entries" against SHA256SUMS' "1,217 entries". Mirrors
# scripts/round10/build_r10_zip.sh with every path rebased onto the worktree;
# the download/ROUND*_*.md glob uses the live download dir (those files have
# not changed since the original build - verified by mtime).
set -uo pipefail
REPRO="/home/z/my-project/work/p10/r10_repro"
LIVE="/home/z/my-project"
STAGE="/home/z/my-project/work/p10/repro_stage/STRATA_R10_PLAYABLE"
OUT="/home/z/my-project/work/p10/repro_stage/STRATA_R10_PLAYABLE_repro.zip"
rm -rf "/home/z/my-project/work/p10/repro_stage"
mkdir -p "$STAGE"

cd "$REPRO/blockforge" || exit 1
# compile the exact 0ac3427 source (fresh build dir)
JDK="/home/z/my-project/tools/jdk-21.0.13.1+2"
rm -rf build/classes && mkdir -p build/classes
CP="src/main/resources"
for j in lib/*.jar; do CP="$CP:$j"; done
find src/main/java -name "*.java" > /tmp/r10_repro_srcs.txt
"$JDK/bin/javac" -nowarn -encoding UTF-8 -d build/classes -cp "$CP" @/tmp/r10_repro_srcs.txt 2>/tmp/r10_repro_javac.err
STATUS=$?
if [ $STATUS -ne 0 ]; then echo "COMPILE FAILED"; head -20 /tmp/r10_repro_javac.err; exit 1; fi
echo "compiled $(find build/classes -name '*.class' | wc -l) classes"

# mirror build_r10_zip.sh, rebased
cp -r "$REPRO/blockforge/src"        "$STAGE/src"
cp -r "$REPRO/blockforge/lib"        "$STAGE/lib"
mkdir -p "$STAGE/build" && cp -r "$REPRO/blockforge/build/classes" "$STAGE/build/classes"
cp "$REPRO/blockforge/settings.json" "$STAGE/" 2>/dev/null || true
cp "$REPRO/blockforge/controls.json" "$STAGE/" 2>/dev/null || true
cp "$REPRO/blockforge/play-linux-mac.sh" "$STAGE/" 2>/dev/null || true
cp "$REPRO/blockforge/PLAY_WINDOWS.bat" "$STAGE/" 2>/dev/null || true
cp -r "$REPRO/blockforge/probe"      "$STAGE/probe" 2>/dev/null || true
cp -r "$REPRO/blockforge/templates"  "$STAGE/templates" 2>/dev/null || true
mkdir -p "$STAGE/designbridge"
cp "$REPRO"/designbridge/*.py "$STAGE/designbridge/"
cp "$REPRO/docs/FLORA_PIPELINE.md" "$STAGE/designbridge/"
mkdir -p "$STAGE/docs"
cp "$REPRO"/docs/*.md "$STAGE/docs/" 2>/dev/null || true
cp "$LIVE"/download/ROUND*_*.md "$STAGE/docs/" 2>/dev/null || true
mkdir -p "$STAGE/scripts"
cp -r "$REPRO/scripts/round10" "$STAGE/scripts/round10"
cp -r "$REPRO/scripts/round9"  "$STAGE/scripts/round9"  2>/dev/null || true
cp -r "$REPRO/scripts/round7b" "$STAGE/scripts/round7b" 2>/dev/null || true
cp -r "$REPRO/scripts/round4"  "$STAGE/scripts/round4"  2>/dev/null || true
cp -r "$REPRO/scripts/round5c" "$STAGE/scripts/round5c" 2>/dev/null || true
cp "$REPRO/scripts/compile_only.sh" "$STAGE/scripts/"
cp "$REPRO/scripts/run_headless.sh" "$STAGE/scripts/"
cp "$REPRO/scripts/run_glgate.sh" "$STAGE/scripts/"
cat > "$STAGE/README_POST_R10.txt" <<'EOF'
STRATA R10 (POST-R10 VERIFIED) - FINAL BUILD (REPRODUCTION)
EOF

cd "/home/z/my-project/work/p10/repro_stage" || exit 1
rm -f "$OUT"
zip -r -q "$OUT" STRATA_R10_PLAYABLE
echo "== reproduction entry count =="
unzip -l "$OUT" | tail -2
echo "== integrity =="
unzip -t "$OUT" > /dev/null && echo "unzip -t exit 0"
sha256sum "$OUT"
