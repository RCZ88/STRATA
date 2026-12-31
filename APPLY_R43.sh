#!/usr/bin/env bash
# STRATA R43 - SAVE LAG / WEAPON ARSENAL / THIRD-PERSON HAND / TEXTURE / UI
#
# This patch:
#   1. checkpoints the current tree (git add + git commit ONLY - the user's rule)
#   2. drops in 4 Java files + 2 RmlUi resources + 118 weapon boxmodels
#      + 2 tools (all complete files, no handoff docs)
#   3. merges the 75-weapon arsenal into weapons.json (byte-preserving,
#      idempotent, backup written first)
#   4. rebuilds from source (never trusting stale build/classes)
#   5. bakes the staged inventory PNGs for every WEAPON item (real geometry,
#      no placeholders)
#
# Usage:  cd /path/to/game && bash /path/to/R43_SAVE_WEAPONS_TP/APPLY_R43.sh
set -euo pipefail

PATCH_DIR="$(cd "$(dirname "$0")" && pwd)"
ROOT="$(pwd)"
cd "$ROOT"

echo "== R43 apply: project root = $ROOT =="

# ---------------------------------------------------------------- 1) checkpoint
if git rev-parse --git-dir >/dev/null 2>&1; then
  git add -A
  if git diff --cached --quiet; then
    echo "== checkpoint: nothing new to commit =="
  else
    git commit -m "Checkpoint before R43 patch (auto)" || true
  fi
else
  echo "!! not a git repo - skipping the checkpoint (make a manual backup!) !!"
fi

# ------------------------------------------------- 2) drop in the patch files
cp -v  "$PATCH_DIR/src/main/java/bf/Main.java"                    src/main/java/bf/Main.java
cp -v  "$PATCH_DIR/src/main/java/bf/gfx/Renderer.java"           src/main/java/bf/gfx/Renderer.java
cp -v  "$PATCH_DIR/src/main/java/bf/gfx/HandRenderer.java"       src/main/java/bf/gfx/HandRenderer.java
cp -v  "$PATCH_DIR/src/main/java/bf/gfx/ItemIcons.java"          src/main/java/bf/gfx/ItemIcons.java
cp -v  "$PATCH_DIR/src/main/java/bf/gfx/Atlas.java"              src/main/java/bf/gfx/Atlas.java
cp -v  "$PATCH_DIR/src/main/resources/rmlui_prod/inventory.rml"  src/main/resources/rmlui_prod/inventory.rml
cp -v  "$PATCH_DIR/src/main/resources/rmlui_prod/strata.rcss"    src/main/resources/rmlui_prod/strata.rcss

# 118 weapon boxmodels (new files - nothing existing is overwritten)
mkdir -p src/main/resources/boxmodels
cp -v  "$PATCH_DIR"/boxmodels/wpn_*.json src/main/resources/boxmodels/

# boxmodels manifest: append the 118 keys if the repo keeps a _manifest.txt
if [[ -f src/main/resources/boxmodels/_manifest.txt ]]; then
  while read -r k; do
    grep -qxF "$k" src/main/resources/boxmodels/_manifest.txt \
      || echo "$k" >> src/main/resources/boxmodels/_manifest.txt
  done < "$PATCH_DIR/boxmodels/_manifest_append_r43.txt"
  echo "== manifest: appended missing keys =="
fi

# CWD shadow guard (the loaders read a ROOT boxmodels/ dir BEFORE the
# classpath): mirror the weapon models there too if such a dir exists
if [[ -d boxmodels ]]; then
  cp -v "$PATCH_DIR"/boxmodels/wpn_*.json boxmodels/
  echo "== CWD shadow: root boxmodels/ mirrored =="
fi

# tools (MergeWeapons: pure JDK, single-file; BakeWeaponIcons: needs the build)
mkdir -p tools
cp -v "$PATCH_DIR/tools/MergeWeapons.java"     tools/MergeWeapons.java
cp -v "$PATCH_DIR/tools/BakeWeaponIcons.java"   tools/BakeWeaponIcons.java

# ------------------------------------------------ 3) merge the weapon arsenal
# Locates src/main/resources/weapons.json itself; preserves every existing
# byte, appends only missing entries, bumps the 4 hero reaches to the
# re-measured span. Re-running it is a no-op.
# (If your catalog spells the item fields id/label instead of key/name, add:
#     --key-field id --name-field label )
java tools/MergeWeapons.java

# ---------------------------------------------------------- 4) rebuild + bake
echo "== rebuilding from source =="
rm -rf build/classes
mkdir -p build/classes
javac -encoding UTF-8 -d build/classes -cp "src/main/resources:lib/*" \
  @<(find src/main/java -name '*.java')
echo "== build OK =="

echo "== baking weapon inventory icons (real geometry, no placeholders) =="
javac -encoding UTF-8 -cp "build/classes:src/main/resources:lib/*" \
  -d build/classes tools/BakeWeaponIcons.java
java -cp "build/classes:src/main/resources:lib/*" bf.tools.BakeWeaponIcons

echo ""
echo "== R43 applied. Launch with:  ./PLAY_LINUX_NVIDIA.sh  =="
