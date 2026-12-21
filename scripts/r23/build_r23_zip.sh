#!/usr/bin/env bash
# R23 FINAL deliverable zip: the playable game with the W7b contiguous-band
# tree crowns (zero floating crown cells), the W1 full-registry icon set
# (334 staged icons), the W5 weapon-bridge manifest + WB gates, the W6 feel
# probe, the W8 titan-provenance boot validation, the migrated engt3 style
# pin, the tree + sway visual evidence, and every round report.
# Delivery mirrors R22 (single zip in blockforge/release/) + the R21
# proven-surviving chunked tier in download/ (parts <= 19.5 MB, joiners,
# SHA256SUMS) because download/*.zip is recycle-pruned.
set -euo pipefail
ROOT="/home/z/my-project"
STAGE="$ROOT/work/r23_zip/STRATA_R23_ROUND3"
OUTDIR="$ROOT/blockforge/release"
OUT="$OUTDIR/STRATA_R23_ROUND3.zip"
DL="$ROOT/download"
rm -rf "$ROOT/work/r23_zip"
mkdir -p "$STAGE" "$OUTDIR"

# the game
cp -r "$ROOT/blockforge/src"        "$STAGE/src"
cp -r "$ROOT/blockforge/lib"       "$STAGE/lib"
mkdir -p "$STAGE/build" && cp -r "$ROOT/blockforge/build/classes" "$STAGE/build/classes"
mkdir -p "$STAGE/native"
cp "$ROOT/blockforge/native/"*.cpp "$STAGE/native/" 2>/dev/null || true
mkdir -p "$STAGE/lib/native"
cp "$ROOT/blockforge/lib/native/"* "$STAGE/lib/native/" 2>/dev/null || true
cp "$ROOT/blockforge/settings.json" "$STAGE/" 2>/dev/null || true
cp "$ROOT/blockforge/controls.json" "$STAGE/" 2>/dev/null || true
cp "$ROOT/blockforge/play-linux-mac.sh" "$STAGE/" 2>/dev/null || true
cp "$ROOT/blockforge/PLAY_WINDOWS.bat" "$STAGE/" 2>/dev/null || true
cp -r "$ROOT/blockforge/probe"      "$STAGE/probe" 2>/dev/null || true
cp -r "$ROOT/blockforge/templates"   "$STAGE/templates" 2>/dev/null || true
mkdir -p "$STAGE/designbridge"
cp "$ROOT"/designbridge/*.py "$STAGE/designbridge/" 2>/dev/null || true
cp -r "$ROOT/designbridge/studio" "$STAGE/designbridge/studio" 2>/dev/null || true

# docs: round reports + the master register
mkdir -p "$STAGE/docs"
cp "$ROOT"/docs/*.md "$STAGE/docs/" 2>/dev/null || true

# round tooling the user is meant to re-run
mkdir -p "$STAGE/scripts"
for d in r14 r22 r23 r20; do
  cp -r "$ROOT/scripts/$d" "$STAGE/scripts/$d" 2>/dev/null || true
done
cp "$ROOT/scripts/capture_item_atlas.py" "$STAGE/scripts/" 2>/dev/null || true
cp "$ROOT/scripts/r23/compile_only.sh" "$STAGE/scripts/" 2>/dev/null || true
cp "$ROOT/scripts/build_blockforge.sh" "$STAGE/scripts/" 2>/dev/null || true

# R23 evidence: the tree crown fix (before/after counters + sway capture +
# the canon tree gate captures) and the icon atlas contact sheet
mkdir -p "$STAGE/docs/r23_evidence/trees/before" "$STAGE/docs/r23_evidence/trees/after"
cp "$ROOT/blockforge/evidence/r23-trees/before/floating_before.json" "$STAGE/docs/r23_evidence/trees/before/" 2>/dev/null || true
cp "$ROOT/blockforge/evidence/r23-trees/before/"tree_*.json "$STAGE/docs/r23_evidence/trees/before/" 2>/dev/null || true
cp "$ROOT/blockforge/evidence/r23-trees/after/floating_after.json" "$STAGE/docs/r23_evidence/trees/after/" 2>/dev/null || true
cp -r "$ROOT/blockforge/evidence/r23-trees/after/observe_sway_capture" "$STAGE/docs/r23_evidence/trees/after/" 2>/dev/null || true
if [ -d "$ROOT/work/r23_test/trees_run/glgate/trees" ]; then
  mkdir -p "$STAGE/docs/r23_evidence/trees/captures"
  cp "$ROOT"/work/r23_test/trees_run/glgate/trees/*.png "$STAGE/docs/r23_evidence/trees/captures/" 2>/dev/null || true
  cp "$ROOT"/work/r23_test/trees_run/glgate/trees/report.txt "$STAGE/docs/r23_evidence/trees/captures/" 2>/dev/null || true
  cp "$ROOT"/work/r23_test/trees_run/run.log "$STAGE/docs/r23_evidence/trees/captures/trees_gate_run.log" 2>/dev/null || true
fi
mkdir -p "$STAGE/docs/r23_evidence/icons"
cp "$ROOT/blockforge/design/rmlui_prod_assets/strata_ui_atlas_sheet.png" "$STAGE/docs/r23_evidence/icons/" 2>/dev/null || true
if [ -d "$ROOT/work/r23_test/rmlui_run/glgate/rmlui" ]; then
  mkdir -p "$STAGE/docs/r23_evidence/ui"
  cp "$ROOT"/work/r23_test/rmlui_run/glgate/rmlui/*.png "$STAGE/docs/r23_evidence/ui/" 2>/dev/null || true
  cp "$ROOT"/work/r23_test/rmlui_run/glgate/rmlui/report.txt "$STAGE/docs/r23_evidence/ui/" 2>/dev/null || true
fi

# build the single zip
echo "== building zip =="
cd "$ROOT/work/r23_zip"
rm -f "$OUT"
zip -qr9 "$OUT" "STRATA_R23_ROUND3" -x "*/saves/*" -x "*/.db" -x "*.log"
SZ=$(stat -c %s "$OUT")
echo "single zip: $OUT ($SZ bytes)"
unzip -t -qq "$OUT" || { echo "unzip -t FAILED"; exit 1; }
echo "unzip -t OK"
sha=$(sha256sum "$OUT" | awk '{print $1}')
echo "sha256($OUT) = $sha"

# the proven-surviving chunked tier in download/ (parts + joiners + sums)
echo "== chunking to download/ =="
rm -f "$DL"/STRATA_R23_ROUND3.zip* "$DL"/STRATA_R23_JOIN_* 2>/dev/null || true
cd "$DL"
split -b 19400000 -d -a 3 "$OUT" "STRATA_R23_ROUND3.zip.part"
cat > STRATA_R23_JOIN_LINUX_MAC.sh <<'EOS'
#!/usr/bin/env bash
# STRATA R23 - rejoin + verify + extract (Linux/macOS)
set -euo pipefail
cat STRATA_R23_ROUND3.zip.part* > STRATA_R23_ROUND3.zip
sha256sum -c STRATA_R23_SHA256.txt
rm -rf STRATA_R23_ROUND3
unzip -q STRATA_R23_ROUND3.zip
echo "STRATA R23 extracted -> STRATA_R23_ROUND3/"
EOS
cat > STRATA_R23_JOIN_WINDOWS.bat <<'EOS'
@echo off
REM STRATA R23 - rejoin + extract (Windows)
copy /b STRATA_R23_ROUND3.zip.part000+STRATA_R23_ROUND3.zip.part001+STRATA_R23_ROUND3.zip.part002+STRATA_R23_ROUND3.zip.part003 STRATA_R23_ROUND3.zip
certutil -hashfile STRATA_R23_ROUND3.zip SHA256
powershell -Command "Expand-Archive -Path STRATA_R23_ROUND3.zip -DestinationPath . -Force"
echo STRATA R23 extracted
EOS
chmod +x STRATA_R23_JOIN_LINUX_MAC.sh
{ echo "$sha  STRATA_R23_ROUND3.zip"; for p in STRATA_R23_ROUND3.zip.part*; do echo "$(sha256sum "$p" | awk '{print $1}')  $p"; done; } > STRATA_R23_SHA256.txt
cat > README_STRATA_R23.txt <<EOT
STRATA R23 (ROUND 3) - THE TREE CROWN REPAIR + FULL ICON COVERAGE
================================================================
W7b: all 18 authored tree structures rebuilt with CONTIGUOUS BAND
crowns - 4,119 floating canopy cells -> 0, slab_half banned from
crowns, plate_quarter rim, exact titan pins kept (772/1074/1571/2179).
W1: every codex + inventory entry resolves a real captured icon -
46 -> 334 staged icons, zero grey placeholder cards.
W5: the weapon-bridge manifest (7 melee + 3 ranged) + WB-01..06 gates.
W6: the fixed-capacity feel probe at the 11 feel sites (build only).
W8: per-titan studio-vs-stand-in provenance at boot.
Battery: HeadlessTest 2253/0 (x3 identical). TreeStyleGate: the
intended 4 fixture failures only; rift _m thin crown FIXED.

INSTALL: keep all STRATA_R23_ROUND3.zip.part* + the joiners together.
  Linux/macOS: bash STRATA_R23_JOIN_LINUX_MAC.sh
  Windows:     run STRATA_R23_JOIN_WINDOWS.bat
Play: cd STRATA_R23_ROUND3 && bash play-linux-mac.sh (or PLAY_WINDOWS.bat).
Single-zip sha256: $sha
EOT
echo "parts:"
ls -la "$DL"/STRATA_R23_ROUND3.zip.part* "$DL"/STRATA_R23_SHA256.txt
echo "== done =="
