#!/usr/bin/env bash
# R30 PERSISTENCE VERIFICATION RUNNER (R29's runner, carried forward; the
# probe source now also carries the R30 player-profile seed-isolation checks).
# Compiles bf.debug.PersistenceProbe (the ONLY probe file) and runs every
# probe mode sequentially, each inside its OWN fresh EMPTY temp cwd, so the
# repo's real saves/strata.db and settings.json are never touched.
set -u

REPO=/home/z/my-project/blockforge
JDK=/home/z/my-project/tools/jdk-21.0.13.1+2/bin
EVID="$REPO/evidence/uifix"
LOG="$EVID/persistence_probe.log"
CP="$REPO/build/classes:$REPO/lib/*"
MODES="settings_roundtrip corrupt_quarantine world_roundtrip writer_drain"
FAILMODES=0

mkdir -p "$EVID"
: > "$LOG"
echo "== persistence_probe.sh (r30) start $(date -Is) ==" | tee -a "$LOG"

echo "" | tee -a "$LOG"
echo "== STEP 1: javac PersistenceProbe ==" | tee -a "$LOG"
( cd "$REPO" && "$JDK/javac" -cp "build/classes:lib/*" -d build/classes \
    src/main/java/bf/debug/PersistenceProbe.java ) 2>&1 | tee -a "$LOG"
if [ "${PIPESTATUS[0]}" -ne 0 ]; then
  echo "FATAL: probe compile failed" | tee -a "$LOG"
  exit 1
fi

run_mode() {
  mode="$1"
  tmp="$(mktemp -d "/tmp/strata_persist_${mode}_XXXXXX")"
  echo "" | tee -a "$LOG"
  echo "================= MODE $mode (temp cwd: $tmp) =================" | tee -a "$LOG"
  ( cd "$tmp" && exec timeout 300 "$JDK/java" -Xmx1024m -cp "$CP" \
      -Dstrata.probe.cp="$CP" bf.debug.PersistenceProbe "$mode" ) 2>&1 | tee -a "$LOG"
  rc="${PIPESTATUS[0]}"
  echo "== MODE $mode exit=$rc (temp cwd kept for inspection: $tmp) ==" | tee -a "$LOG"
  if [ "$rc" -ne 0 ]; then FAILMODES=$((FAILMODES+1)); fi
}

for m in $MODES; do run_mode "$m"; done

echo "" | tee -a "$LOG"
echo "== DONE $(date -Is): failing modes = $FAILMODES ==" | tee -a "$LOG"
if [ "$FAILMODES" -ne 0 ]; then exit 1; fi
exit 0
