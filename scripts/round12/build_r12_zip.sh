#!/usr/bin/env bash
# FINAL deliverable zip (ROUND 12): the playable game + the authoritative
# DesignBridge compilers + every gate the round report cites + the round's
# visual evidence. Layout mirrors the R6A/R8/R10/R11 playable zips (root
# folder, no symlinks, precompiled classes so it runs before any local
# javac). Built AFTER the round report lands; SHA256SUMS quotes THIS
# artifact's own entry count (the POST-R10 1,216/1,217 lesson).
set -uo pipefail
ROOT="/home/z/my-project"
STAGE="$ROOT/work/round12_zip/STRATA_R12_PLAYABLE"
OUT="$ROOT/download/STRATA_R12_PLAYABLE_LATEST.zip"
rm -rf "$ROOT/work/round12_zip"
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

# the authoritative DesignBridge compilers + studio
mkdir -p "$STAGE/designbridge"
cp "$ROOT"/designbridge/*.py "$STAGE/designbridge/"
cp -r "$ROOT/designbridge/studio" "$STAGE/designbridge/studio"
cp "$ROOT/docs/FLORA_PIPELINE.md" "$STAGE/designbridge/" 2>/dev/null || true

# engine docs + every round report the provenance chain cites (INCLUDING the
# ROUND 12 report - the zip is built only after it is written)
mkdir -p "$STAGE/docs"
cp "$ROOT"/docs/*.md "$STAGE/docs/" 2>/dev/null || true
cp "$ROOT"/download/ROUND*_*.md "$STAGE/docs/" 2>/dev/null || true
cp "$ROOT"/download/POST_R10_INTEGRATION_VERIFICATION_REPORT.md "$STAGE/docs/" 2>/dev/null || true

# the round tooling the user is meant to be able to re-run
mkdir -p "$STAGE/scripts"
for d in round4 round5c round7b round9 round10 round11 round12; do
  cp -r "$ROOT/scripts/$d" "$STAGE/scripts/$d" 2>/dev/null || true
done
cp "$ROOT/scripts/compile_only.sh" "$STAGE/scripts/"
cp "$ROOT/scripts/run_headless.sh" "$STAGE/scripts/"
cp "$ROOT/scripts/run_glgate.sh"  "$STAGE/scripts/"
cp "$ROOT/scripts/build_blockforge.sh" "$STAGE/scripts/"

# ROUND 12 authored sources: texture DSL + variant/armor model DSL + the
# compiled tile/recipe/material-map artifacts (the preserved authoring chain)
mkdir -p "$STAGE/docs/r12_sources"
cp -r "$ROOT/scripts/round12/assets" "$STAGE/docs/r12_sources/assets"
cp -r "$ROOT/scripts/round12/out/wpn_textures" "$STAGE/docs/r12_sources/wpn_textures"
cp -r "$ROOT/scripts/round12/out/variants" "$STAGE/docs/r12_sources/variants"

# ROUND 12 visual evidence (the comparison sheets the report cites)
mkdir -p "$STAGE/docs/glgate_shots"
cp "$ROOT"/download/R12_boss_sheet_*.png "$STAGE/docs/glgate_shots/" 2>/dev/null || true
cp "$ROOT"/download/R12_weapon_viewmodels.png "$STAGE/docs/glgate_shots/" 2>/dev/null || true
cp "$ROOT"/download/R12_weapon_sheet_before.png "$STAGE/docs/glgate_shots/" 2>/dev/null || true
cp "$ROOT"/download/R12_weapon_sheet_after.png "$STAGE/docs/glgate_shots/" 2>/dev/null || true
cp "$ROOT"/download/R12_variation_sheet.png "$STAGE/docs/glgate_shots/" 2>/dev/null || true
cp -r "$ROOT/blockforge/glgate/bossdoc" "$STAGE/docs/glgate_shots/bossdoc" 2>/dev/null || true

# the in-game boss gate shots from the final classic run
cp "$ROOT"/blockforge/glgate/glgate_boss_*.png "$STAGE/docs/glgate_shots/" 2>/dev/null || true
cp "$ROOT"/blockforge/glgate/glgate_00_world.png "$STAGE/docs/glgate_shots/" 2>/dev/null || true

# reproduction instructions at the zip root
cat > "$STAGE/README_POST_R12.txt" <<'EOF'
STRATA R12 - FINAL BUILD (THE VISUAL QUALITY PASS)
==================================================

PLAY:
  Linux/macOS:  ./play-linux-mac.sh        (needs Java 21; lib/ natives bundled)
  Windows:      PLAY_WINDOWS.bat

WHAT IS IN THIS BUILD (over R11)
  - BOSS QUALITY: the entity-anchor classification is complete for every
    live entity rig (bosses, mobs, skins, NPCs, the F5 paper-doll base and
    all armor pieces - they were rendering 0.5 m off their entities and
    rotating around a corner); bramble/ophir/solis/furnace-lord signature
    parts now render as exact-LUT emissive glow; valkor's 8 coolant-pipe
    weakpoints have visible, rooted pipe hardware they stick to.
  - WEAPONS: 20 dedicated weapon-material tiles authored through the
    DesignBridge texture compiler; all 49 rigs bind them through
    strata.materials.v1 sidecars (verified in the live objects - zero
    borrowed block art remains on any weapon).
  - TEXTURES: the S3 abyssal seabed has its own tile (it was borrowing the
    voidsteel ORE art); the full 106-tile coverage report is in docs/.
  - VARIATION: the ten R11 stage models now have genuinely different _3
    variant specimens; the five broken armor pieces are re-shipped and
    registered (60/60); weld_hound no longer looks identical to
    gloom_stalker.
  - Every claim is backed by in-engine captures: see docs/glgate_shots/
    (8 bosses x 8 views before/after, 9 weapon viewmodels, 49-rig weapon
    sheets, the variation sheet) and docs/ROUND12_IMPLEMENTATION_REPORT.md.

RE-RUN THE GATES:
  scripts/compile_only.sh                          # compile
  java -cp build/classes:src/main/resources:lib/* bf.debug.HeadlessTest
  bash scripts/run_glgate.sh --glgate-bossdoc      # the boss documentation run
  bash scripts/round10/run_parity.sh               # Studio<->Engine parity
  python3 designbridge/florabridge.py selftest

All test runs use one-shot scratch saves; your real worlds are untouched.
EOF

# build + verify + sums (THIS artifact, counted here - not carried over)
cd "$ROOT/work/round12_zip"
rm -f "$OUT"
zip -qr "$OUT" STRATA_R12_PLAYABLE
ENTRIES=$(unzip -l "$OUT" | tail -1 | awk '{print $2}')
SHA=$(sha256sum "$OUT" | awk '{print $1}')
SIZE=$(stat -c%s "$OUT")
{
  echo "file: STRATA_R12_PLAYABLE_LATEST.zip"
  echo "sha256: $SHA"
  echo "entries: $ENTRIES"
  echo "bytes: $SIZE"
} > "$ROOT/download/SHA256SUMS.txt"
echo "ZIP built: $OUT"
echo "entries=$ENTRIES sha256=$SHA bytes=$SIZE"
