#!/usr/bin/env bash
# STRATA R39 patch applier - drop-in replacement + checkpoint + rebuild.
#
# The user's rule: ONLY add + commit are allowed for git. This script:
#   1. checkpoints the current tree (git add -A + git commit)
#   2. copies the R39 files over the working tree (preserving paths)
#   3. rebuilds from source (never trusting stale build/classes)
#   4. runs the headless battery if present
#
# Usage:  ./APPLY_R39.sh            (from inside the unzipped R39_PATCH folder)
#         cd /path/to/MinecraftClone && bash /path/to/R39_PATCH/APPLY_R39.sh
set -euo pipefail

PATCH_DIR="$(cd "$(dirname "$0")" && pwd)"
if [ -f "$PATCH_DIR/PROJECT_ROOT" ]; then
  ROOT="$(cat "$PATCH_DIR/PROJECT_ROOT")"
else
  ROOT="$(pwd)"
fi
cd "$ROOT"

echo "== R39 apply: project root = $ROOT =="

# 1) checkpoint (add + commit ONLY - no other git commands)
if git rev-parse --git-dir >/dev/null 2>&1; then
  git add -A
  if git diff --cached --quiet; then
    echo "== checkpoint: nothing new to commit =="
  else
    git commit -m "Checkpoint before R39 patch (auto)" || true
  fi
else
  echo "!! not a git repo - skipping the checkpoint (make a manual backup!) !!"
fi

# 2) drop in the patch files (src/ + resources + native + launcher)
cp -v "$PATCH_DIR/PLAY_LINUX_NVIDIA.sh" . 2>/dev/null || true
chmod +x PLAY_LINUX_NVIDIA.sh 2>/dev/null || true
cp -rv "$PATCH_DIR/src/." src/
cp -rv "$PATCH_DIR/native/." native/ 2>/dev/null || true

# 3) rebuild from source
echo "== rebuilding from source =="
rm -rf build/classes
mkdir -p build/classes
javac -encoding UTF-8 -d build/classes -cp "src/main/resources:lib/*" \
  @<(find src/main/java -name '*.java')
echo "== build OK =="

# 4) headless battery (if the repo ships one)
if [ -f src/main/java/bf/debug/HeadlessTest.java ]; then
  echo "== running the headless battery =="
  java -cp "build/classes:src/main/resources:lib/*" bf.debug.HeadlessTest || true
fi

echo ""
echo "== R39 applied. Next: launch and capture the evidence matrix =="
echo "   ./PLAY_LINUX_NVIDIA.sh --win 1280x720 --rd 8 --seed 1337     (NVIDIA proof)"
echo "   java -cp \"build/classes:src/main/resources:lib/*\" bf.Main --win 1280x720 --rd 8 --seed 1337"
echo "   Then run the R39 live verification protocol (see R39_REPORTS zip)."
