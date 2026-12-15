#!/usr/bin/env bash
# FINAL deliverable zip (ROUND 11): the playable game + the authoritative
# DesignBridge compilers + every gate the reports cite.
# Layout mirrors the R6A/R8/R10 playable zips (root folder, no symlinks,
# precompiled classes so it runs before any local javac).
# ROUND 11 lesson from the POST-R10 1,216/1,217 discrepancy: this builder is
# run AFTER the round report lands in docs/, and SHA256SUMS quotes the count
# of THIS artifact (unzip -l run here, not carried over from a draft).
set -uo pipefail
ROOT="/home/z/my-project"
STAGE="$ROOT/work/round11_zip/STRATA_R11_PLAYABLE"
OUT="$ROOT/download/STRATA_R11_PLAYABLE_LATEST.zip"
rm -rf "$ROOT/work/round11_zip"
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

# the authoritative DesignBridge compilers (flora compiler + placement-
# emitting structurebridge + studio bundle + the studio flora integration)
mkdir -p "$STAGE/designbridge"
cp "$ROOT"/designbridge/*.py "$STAGE/designbridge/"
cp -r "$ROOT/designbridge/studio" "$STAGE/designbridge/studio"
cp "$ROOT/docs/FLORA_PIPELINE.md" "$STAGE/designbridge/"

# engine docs + every round report the provenance chain cites (INCLUDING the
# ROUND 11 report - build this zip only after the report is written)
mkdir -p "$STAGE/docs"
cp "$ROOT"/docs/*.md "$STAGE/docs/" 2>/dev/null || true
cp "$ROOT"/download/ROUND*_*.md "$STAGE/docs/" 2>/dev/null || true
cp "$ROOT"/download/POST_R10_INTEGRATION_VERIFICATION_REPORT.md "$STAGE/docs/" 2>/dev/null || true

# the round tooling the user is meant to be able to re-run
mkdir -p "$STAGE/scripts"
cp -r "$ROOT/scripts/round10" "$STAGE/scripts/round10"
cp -r "$ROOT/scripts/round11" "$STAGE/scripts/round11"
cp -r "$ROOT/scripts/round9"  "$STAGE/scripts/round9"  2>/dev/null || true
cp -r "$ROOT/scripts/round7b" "$STAGE/scripts/round7b" 2>/dev/null || true
cp -r "$ROOT/scripts/round4"  "$STAGE/scripts/round4"  2>/dev/null || true
cp -r "$ROOT/scripts/round5c" "$STAGE/scripts/round5c" 2>/dev/null || true
cp "$ROOT/scripts/compile_only.sh" "$STAGE/scripts/"
cp "$ROOT/scripts/run_headless.sh" "$STAGE/scripts/"
cp "$ROOT/scripts/run_glgate.sh" "$STAGE/scripts/"
cp "$ROOT/scripts/build_blockforge.sh" "$STAGE/scripts/"
# the flora evidence renders (before/after diagnostic images)
mkdir -p "$STAGE/docs/flora_previews"
cp -r "$ROOT/scripts/round11/out/flora_grove_duskcap_fern" "$STAGE/docs/flora_previews/" 2>/dev/null || true
cp -r "$ROOT/scripts/round11/out/flora_ashen_bloomthorn_shrub" "$STAGE/docs/flora_previews/" 2>/dev/null || true
cp -r "$ROOT/scripts/round11/out/flora_cap_shelf_mosslet" "$STAGE/docs/flora_previews/" 2>/dev/null || true
cp -r "$ROOT/scripts/round11/out/flora_cedar_refinery_stand" "$STAGE/docs/flora_previews/" 2>/dev/null || true
mkdir -p "$STAGE/docs/glgate_shots"
cp "$ROOT"/blockforge/glgate/glgate_flora_fern.png "$STAGE/docs/glgate_shots/" 2>/dev/null || true
cp "$ROOT"/blockforge/glgate/glgate_flora_removed.png "$STAGE/docs/glgate_shots/" 2>/dev/null || true
cp "$ROOT"/scripts/round11/out/evidence/flora_studio_vs_ingame.png "$STAGE/docs/glgate_shots/" 2>/dev/null || true

# reproduction instructions at the zip root
cat > "$STAGE/README_POST_R11.txt" <<'EOF'
STRATA R11 - FINAL BUILD (FLORA PIPELINE COMPLETE)
==================================================

PLAY:
  Linux/macOS:  ./play-linux-mac.sh        (needs Java 21; lib/ natives bundled)
  Windows:      PLAY_WINDOWS.bat

WHAT IS IN THIS BUILD (over R10)
  - The DesignBridge Studio flora track is WIRED: viewport previews show the
    compiler's own triangles; export writes strata.flora.v1 JSON + STL + OBJ
    + preview PNG (flora never routes through the prop exporter).
  - The game has a strata.flora.v1 RUNTIME CONSUMER (bf.gfx.FloraMesh): the
    exported grammar is deterministically rebuilt in-engine and must match
    the Studio build vertex-for-vertex (verified against the _reference
    dumps on every headless run). Four organic species spawn through their
    groundcover plans: duskcap fern (S1), ashen bloomthorn shrub + cedar
    refinery stand (S2), cap shelf mosslet (S4).
  - The ten ROUND 7B missing flora stage models are closed: NEWLY AUTHORED
    (their original sources never existed) through the real designbridge.py
    grammar, with species-texture sidecars. Not restorations.
  - All R8/R9/R10 fixes preserved (see docs/ round reports).

REBUILD FROM SOURCE (Java 21):
  bash scripts/compile_only.sh          # or: javac -d build/classes ...
  # (classes are precompiled in build/classes - a rebuild is optional)

RUN EVERY GATE (all must exit 0):
  bash scripts/run_headless.sh                      # HeadlessTest 1526/0
  bash scripts/round10/run_parity.sh                # Studio<->Engine parity (258+13 / 32+1)
  bash scripts/round10/run_placement_ab.sh          # worldgen A/B identity
  bash scripts/round4/run_fix1_battery.sh           # 20/0
  bash scripts/round4/run_fix2_battery.sh           # 13/0
  bash scripts/round5c/run_turret_battery.sh        # 20/0
  bash scripts/run_glgate.sh                        # visual gate incl. the R11 flora phase
  java -cp build/classes:src/main/resources:lib/* bf.debug.BootProbe

ROUND 11 FLORA GATES:
  python3 designbridge/florabridge.py selftest                    # 2860 tris PASS
  python3 scripts/round11/studio_flora_check.py                  # 16/16
  python3 scripts/round11/gen_flora_assets.py                    # regen exports + _reference
  for m in scripts/round11/assets/boxmodels/*.model; do
    python3 designbridge/designbridge.py check "$m"; done         # the ten stage models
  python3 designbridge/designbridge.py build <model> -o out      # per-asset export

NOTES
  - HeadlessTest MUST run from the repo root (the harness law) or via
    scripts/run_headless.sh (scratch CWD, protects the real save).
  - The parity gate prints the EXPECTED inventory explicitly (258+13
    boxmodels, 32+1 structures) and separates IDENTICAL / INCOMPATIBLE /
    MISSING / UNSUPPORTED statuses.
  - No user saves are included or touched (saves/ excluded by construction).
  - Outstanding production tasks (do not silently drop): dedicated weapon
    textures (49 rigs borrow block textures via the palette). See
    designbridge/FLORA_PIPELINE.md and docs/ROUND11_IMPLEMENTATION_REPORT.md.
EOF

cd "$ROOT/work/round11_zip"
rm -f "$OUT"
zip -r -q "$OUT" STRATA_R11_PLAYABLE
echo "ZIP: $OUT"
unzip -l "$OUT" | tail -3
echo "== integrity =="
unzip -t "$OUT" > /dev/null && echo "unzip -t exit 0, $(unzip -l "$OUT" | tail -1 | awk '{print $2}') entries OK"
sha256sum "$OUT"
