#!/bin/bash
# ROUND 4 step: exhaustive search for official Fixture B bytes + missing reports.
# Read-only. Searches by SHA-256 over all regular files in /home/z, /tmp,
# and inside every zip member on disk.
TARGETS_JSON="1eba41cd3a88dfdadcdef45d6e63b54ccdddd5d94770da2bb57034c608a2d809"
TARGETS_SIDECAR="83dc4ff8f2b1607b425a4a24dacafe3f1bce9443200e95d93e462ab7253e848c"
TARGETS_PNG="67e80585da09a0c5d24b35f8fef753a77c146adee5c12f33731f5f3f8ff8a101"
TARGETS_GLB_STUDIO="adbd4804cf8409d33fcc47d83558dcea38f65f7fa78ab66f46f6922599ab32b7"
TARGETS_GLB_CLI="7431540d4b7b0b786cc1138899c3d8aef5f091e44dc9a9d0a0a00511d257e00f"
TARGETS_FIXTURE_A="3587dccbc6a0b430c93f6233f7d0aa2f0b6c36d3abe3e219c4fc6cd11e8f4f33"

echo "=== A. Name search: missing Round-4 artifacts ==="
for pat in "STRATA_Round3" "Round4" "Synthesis" "reference_dump"; do
  echo "-- name pattern: $pat"
  find /home/z /tmp -iname "*${pat}*" -not -path "*/probe-classes/*" 2>/dev/null | head -5
done

echo ""
echo "=== B. Hash search over all regular files (this can take a minute) ==="
{
  find /home/z /tmp -type f 2>/dev/null
} | while read -r f; do
  h=$(sha256sum "$f" 2>/dev/null | cut -d' ' -f1)
  case "$h" in
    "$TARGETS_JSON")     echo "MATCH official Fixture B JSON    : $f";;
    "$TARGETS_SIDECAR")  echo "MATCH official Fixture B sidecar : $f";;
    "$TARGETS_PNG")      echo "MATCH rusted_iron PNG (exact)    : $f";;
    "$TARGETS_GLB_STUDIO") echo "MATCH studio GLB                : $f";;
    "$TARGETS_GLB_CLI")  echo "MATCH CLI GLB                    : $f";;
    "$TARGETS_FIXTURE_A") echo "MATCH Fixture A (legacy)         : $f";;
  esac
done

echo ""
echo "=== C. Hash search INSIDE every zip (members) ==="
find /home/z /tmp -name "*.zip" -type f 2>/dev/null | while read -r z; do
  python3 - "$z" <<'EOF'
import sys, zipfile, hashlib
zp = sys.argv[1]
try:
    with zipfile.ZipFile(zp) as zf:
        for info in zf.infolist():
            if info.is_dir(): continue
            try:
                data = zf.read(info)
            except Exception:
                continue
            h = hashlib.sha256(data).hexdigest()
            targets = {
                "1eba41cd3a88dfdadcdef45d6e63b54ccdddd5d94770da2bb57034c608a2d809":"official Fixture B JSON",
                "83dc4ff8f2b1607b425a4a24dacafe3f1bce9443200e95d93e462ab7253e848c":"official Fixture B sidecar",
                "67e80585da09a0c5d24b35f8fef753a77c146adee5c12f33731f5f3f8ff8a101":"rusted_iron PNG (exact)",
                "adbd4804cf8409d33fcc47d83558dcea38f65f7fa78ab66f46f6922599ab32b7":"studio GLB",
                "7431540d4b7b0b786cc1138899c3d8aef5f091e44dc9a9d0a0a00511d257e00f":"CLI GLB",
                "3587dccbc6a0b430c93f6233f7d0aa2f0b6c36d3abe3e219c4fc6cd11e8f4f33":"Fixture A (legacy)",
            }
            if h in targets:
                print(f"MATCH {targets[h]}: {zp} :: {info.filename}")
except Exception:
    pass
EOF
done
echo "=== search complete ==="
