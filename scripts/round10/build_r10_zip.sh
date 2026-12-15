#!/usr/bin/env bash
# FINAL deliverable zip (POST-R10 verified): the playable game + the
# authoritative DesignBridge compilers + every gate the reports cite.
# Layout mirrors the R6A/R8/R10 playable zips (root folder, no symlinks,
# precompiled classes so it runs before any local javac).
set -uo pipefail
ROOT="/home/z/my-project"
STAGE="$ROOT/work/p10/zip_stage/STRATA_R10_PLAYABLE"
OUT="$ROOT/download/STRATA_R10_PLAYABLE_LATEST.zip"
rm -rf "$ROOT/work/p10/zip_stage"
mkdir -p "$STAGE"

# the game (final source + libs + compiled classes + launch files)
cp -r "$ROOT/blockforge/src"        "$STAGE/src"
cp -r "$ROOT/blockforge/lib"        "$STAGE/lib"
mkdir -p "$STAGE/build" && cp -r "$ROOT/blockforge/build/classes" "$STAGE/build/classes"
cp "$ROOT/blockforge/settings.json" "$STAGE/" 2>/dev/null || true
cp "$ROOT/blockforge/controls.json" "$STAGE/" 2>/dev/null || true
cp "$ROOT/blockforge/play-linux-mac.sh" "$STAGE/" 2>/dev/null || true
cp "$ROOT/blockforge/PLAY_WINDOWS.bat" "$STAGE/" 2>/dev/null || true
cp -r "$ROOT/blockforge/probe"      "$STAGE/probe" 2>/dev/null || true
cp -r "$ROOT/blockforge/templates"  "$STAGE/templates" 2>/dev/null || true

# the authoritative DesignBridge compilers (placement-emitting
# structurebridge.py + its import dependency + the studio lint) and the
# studio integration documentation
mkdir -p "$STAGE/designbridge"
cp "$ROOT"/designbridge/*.py "$STAGE/designbridge/"
cp "$ROOT/docs/FLORA_PIPELINE.md" "$STAGE/designbridge/"

# engine docs + every round report the provenance chain cites
mkdir -p "$STAGE/docs"
cp "$ROOT"/docs/*.md "$STAGE/docs/" 2>/dev/null || true
cp "$ROOT"/download/ROUND*_*.md "$STAGE/docs/" 2>/dev/null || true

# the round tooling the user is meant to be able to re-run
mkdir -p "$STAGE/scripts"
cp -r "$ROOT/scripts/round10" "$STAGE/scripts/round10"
cp -r "$ROOT/scripts/round9"  "$STAGE/scripts/round9"  2>/dev/null || true
cp -r "$ROOT/scripts/round7b" "$STAGE/scripts/round7b" 2>/dev/null || true
cp -r "$ROOT/scripts/round4"  "$STAGE/scripts/round4"  2>/dev/null || true
cp -r "$ROOT/scripts/round5c" "$STAGE/scripts/round5c" 2>/dev/null || true
cp "$ROOT/scripts/compile_only.sh" "$STAGE/scripts/"
cp "$ROOT/scripts/run_headless.sh" "$STAGE/scripts/"
cp "$ROOT/scripts/run_glgate.sh" "$STAGE/scripts/"

# reproduction instructions at the zip root
cat > "$STAGE/README_POST_R10.txt" <<'EOF'
STRATA R10 (POST-R10 VERIFIED) - FINAL BUILD
============================================

PLAY:
  Linux/macOS:  ./play-linux-mac.sh        (needs Java 21; lib/ natives bundled)
  Windows:      PLAY_WINDOWS.bat

WHAT IS IN THIS BUILD
  - All Round 8/9/10 fixes preserved (see docs/ROUND8/9/10 reports).
  - The 32 production structures carry AUTHORING placement metadata
    (strata.placement.v1) emitted by the real DesignBridge compiler in
    designbridge/structurebridge.py (proven worldgen-identical to the
    legacy fallback: SHA-256-equal worlds on 3 seeds).
  - The procedural hydro_substation is accounted for in the parity gate
    and its occupied bounds are computed from its real cells.

REBUILD FROM SOURCE (Java 21):
  bash scripts/compile_only.sh          # or: javac -d build/classes ...
  # (classes are precompiled in build/classes - a rebuild is optional)

RUN EVERY GATE (all must exit 0):
  bash scripts/run_headless.sh                      # HeadlessTest 1458/0
  bash scripts/round10/run_parity.sh                # Studio<->Engine parity
  bash scripts/round10/run_placement_ab.sh          # worldgen A/B identity
  bash scripts/round4/run_fix1_battery.sh            # 20/0
  bash scripts/round4/run_fix2_battery.sh            # 13/0
  bash scripts/round5c/run_turret_battery.sh         # 20/0
  bash scripts/run_glgate.sh                         # visual gate (needs Xvfb)
  java -cp build/classes:src/main/resources:lib/* bf.debug.BootProbe
  python3 designbridge/structurebridge.py reauthor \
        src/main/resources/structures/<tree>.json --check   # per-asset

REGENERATE A STRUCTURE through the authoritative compiler:
  python3 designbridge/structurebridge.py reauthor <file.json> --out <new.json>
  python3 designbridge/structurebridge.py build <doc.sb> --out ./out

NOTES
  - HeadlessTest MUST run from the repo root (the harness law: a CWD of
    blockforge/ makes its g7.1 check write the real save).
  - The parity gate prints the EXPECTED inventory explicitly (248+13
    boxmodels, 32+1 structures) and separates IDENTICAL / INCOMPATIBLE /
    MISSING / UNSUPPORTED-source statuses.
  - scripts/round10_parity_out/ in the sandbox holds the last dump; the
    gate regenerates its own scratch on every run.
  - Outstanding production tasks (do not silently drop): 10 missing flora
    _2/_3 stage models; dedicated weapon textures (all 49 rigs borrow
    block textures via the palette); studio flora preview/export
    integration; flora mesh->structure voxelizer. See docs/FLORA_PIPELINE.md
    and the POST-R10 report.
EOF

cd "$ROOT/work/p10/zip_stage"
rm -f "$OUT"
zip -r -q "$OUT" STRATA_R10_PLAYABLE
echo "ZIP: $OUT"
unzip -l "$OUT" | tail -3
