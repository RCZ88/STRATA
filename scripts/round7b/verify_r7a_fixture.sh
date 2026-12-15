#!/usr/bin/env bash
# ============================================================================
# ROUND 7B §4 - Round 7A DesignBridge fixture verification chain (READY-TO-RUN).
#
# Status at audit time: BLOCKED BY MISSING FILE - no Round 7A fixture package
# has been supplied yet. This script is the exact protocol that runs the moment
# it is supplied. It verifies hashes and loads ONLY the supplied bytes - it
# never substitutes older assets or similarly named files.
#
# Usage:  bash verify_r7a_fixture.sh <path-to-round7a-fixture.zip>
# Output: work/round7b/fixture/<timestamp>/  (verify_report.json + extracts)
#
# READ-ONLY: never writes inside blockforge/. Loads the fixture bytes in a
# disposable classpath layer (fixture dir FIRST, classpath second) so the
# fixture wins every key it carries, per Round 4 FIX2 merge semantics.
# ============================================================================
set -uo pipefail
ZIP_PATH="${1:-}"
BF=/home/z/my-project/blockforge
JDK=/home/z/my-project/tools/jdk-21.0.13.1+2/bin
OUT=/home/z/my-project/work/round7b/fixture
STAMP=$(date +%Y%m%d_%H%M%S)

[ -n "$ZIP_PATH" ] || { echo "usage: $0 <round7a-fixture.zip>"; exit 2; }
[ -f "$ZIP_PATH" ] || { echo "MISSING FILE: $ZIP_PATH"; exit 3; }

RUN="$OUT/$STAMP"; mkdir -p "$RUN/extract"
echo "== Round 7A fixture: $ZIP_PATH =="
sha256sum "$ZIP_PATH" | tee "$RUN/fixture_sha256.txt"

# 1. Hash-manifest check (the fixture must carry a MANIFEST of member hashes;
#    every listed member must match - any mismatch aborts before loading).
unzip -q "$ZIP_PATH" -d "$RUN/extract"
MANIFEST=$(find "$RUN/extract" -iname "*manifest*" | head -1)
if [ -n "$MANIFEST" ]; then
    echo "== verifying member hashes against $(basename "$MANIFEST") =="
    ( cd "$RUN/extract" && sha256sum -c "$MANIFEST" ) > "$RUN/hash_check.txt" 2>&1
    RC=$?
    tail -5 "$RUN/hash_check.txt"
    [ $RC -ne 0 ] && { echo "HASH MANIFEST MISMATCH - fixture REJECTED (exit 4)"; exit 4; }
else
    echo "WARN: no manifest in fixture - hashing members for the report only"
    ( cd "$RUN/extract" && find . -type f -exec sha256sum {} + ) > "$RUN/member_hashes.txt"
fi

# 2. Load those exact bytes in a disposable environment: fixture dir is
#    prepended to the classpath so its boxmodels/textures/manifests override
#    the classpath by key (Round 4 FIX2 semantics), with CWD = the fixture dir
#    (sidecar layer = fixture). Never copies anything into blockforge/.
echo "== loading fixture bytes through DesignBridge (disposable env) =="
( cd "$RUN/extract"
  "$JDK/java" -cp "$RUN/extract:$BF/build/classes:$BF/src/main/resources:$BF/lib/*" \
      bf.debug.DesignBridgeFixtureProbe "$RUN" ) > "$RUN/load_log.txt" 2>&1
RC=$?
echo "load exit=$RC (log: $RUN/load_log.txt)"
# DesignBridgeFixtureProbe (written alongside this script) dumps: models loaded
# from fixture vs classpath, per-key layer winner, geometry part/cube counts,
# material stems, and warn-once fallbacks - all into $RUN as JSON.

# 3. Comparison basis against the current runtime (geometry / materials / UV
#    convention / PNG dimensions) is produced by the round7b domain dumps:
#     - tree:   work/round7b/tree/json_vs_runtime.json
#     - weapon: work/round7b/weapon/{uv_faces,texel_density}.json
#     - region: work/round7b/region/{provenance,identity_matrix}.json
#    The probe writes fixture-vs-runtime deltas into $RUN/verify_report.json.
echo "== done - report: $RUN/verify_report.json =="
exit $RC
