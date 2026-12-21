#!/usr/bin/env bash
# R14 distribution split: the 50MB single release zip exceeds some download
# paths' ~20MB per-file limit, so the SAME release tree is published as three
# independently downloadable part zips, each hard-verified <= 19,500,000
# bytes. All parts share the STRATA_R14_PLAYABLE/ top-level prefix, so
# extracting every part into the same folder byte-reconstructs the release
# (proven by the reconstruction diff below). Exclusions match the full zip.
#
# Measured zipped sizes (2026-12-14):
#   PART1 libs+launchers  ~17.7MB  (jars barely compress)
#   PART2 code+content    ~18.0MB  (src + compiled classes; compress 2.5-4x)
#   PART3 docs+tooling   ~14.2MB  (register, round reports, uiprod+bench
#                                  evidence, DesignBridge, round scripts)
set -euo pipefail
ROOT="/home/z/my-project"
STAGE="$ROOT/work/round14_zip/STRATA_R14_PLAYABLE"
DL="$ROOT/download"
LIMIT=19500000
XCL=(-x "*.db" -x "*.db-wal" -x "*.db-shm" -x "*/saves/*" -x "*.jar.sha256")

declare -A UNITS=(
  [STRATA_R14_PART1_LIBS_AND_LAUNCHERS]="lib settings.json controls.json play-linux-mac.sh PLAY_WINDOWS.bat native probe templates"
  [STRATA_R14_PART2_GAME_CODE_AND_CONTENT]="src build"
  [STRATA_R14_PART3_DOCS_AND_TOOLING]="docs designbridge scripts"
)

# R14B: the visual evidence set (uiprod screens + tree captures + bench) grew
# past the 20MB limit inside PART3, so it ships as its own part. The parts are
# units of the SAME release tree - extracting all parts into one folder
# still reconstructs it byte-for-byte (proved below).
declare -A EVIDENCE_MOVES=(
  [r14_evidence]="docs/r14_evidence"
)

# zip from the PARENT so every part carries the STRATA_R14_PLAYABLE/ prefix,
# matching the full release zip: extracting all parts into one folder merges
cd "${STAGE%/*}"
BASE="${STAGE##*/}"
echo "== zipping parts (limit $LIMIT bytes) =="
rm -f "$DL"/STRATA_R14_PART*.zip
TOTAL_ENTRIES=0
# the evidence tree moves out of PART3 and into PART4 before zipping
EVSTAGE="$ROOT/work/round14_zip/STRATA_R14_EVIDENCE_STAGE"
rm -rf "$EVSTAGE"
mkdir -p "$EVSTAGE/STRATA_R14_PLAYABLE/docs"
mv "$STAGE/docs/r14_evidence" "$EVSTAGE/STRATA_R14_PLAYABLE/docs/" 2>/dev/null || true

for name in STRATA_R14_PART1_LIBS_AND_LAUNCHERS STRATA_R14_PART2_GAME_CODE_AND_CONTENT STRATA_R14_PART3_DOCS_AND_TOOLING STRATA_R14_PART4_VISUAL_EVIDENCE; do
  out="$DL/$name.zip"
  rm -f "$out"
  if [ "$name" = "STRATA_R14_PART4_VISUAL_EVIDENCE" ]; then
    ( cd "$EVSTAGE/.." && zip -qr "$out" "STRATA_R14_EVIDENCE_STAGE/STRATA_R14_PLAYABLE" "${XCL[@]}" ) >/dev/null 2>&1 || true
    # re-root: rename the staging prefix inside the zip
    if [ -s "$out" ]; then
      python3 - "$out" <<'PY'
import sys, zipfile, shutil, os
zp = sys.argv[1]
tmp = zp + ".tmp"
with zipfile.ZipFile(zp) as zin, zipfile.ZipFile(tmp, "w", zipfile.ZIP_DEFLATED) as zout:
    for it in zin.infolist():
        data = zin.read(it.filename)
        nf = it.filename.replace("STRATA_R14_EVIDENCE_STAGE/STRATA_R14_PLAYABLE/", "STRATA_R14_PLAYABLE/", 1)
        zout.writestr(nf, data)
os.replace(tmp, zp)
PY
    fi
  else
    # shellcheck disable=SC2086
    zip -qr "$out" $(for u in ${UNITS[$name]}; do printf '%s/%s ' "$BASE" "$u"; done) "${XCL[@]}"
  fi
  size=$(stat -c%s "$out")
  if [ "$size" -gt "$LIMIT" ]; then
    echo "OVER LIMIT: $name is $size bytes"; exit 1
  fi
  unzip -t "$out" > /dev/null          # integrity of every part
  entries=$(unzip -l "$out" | tail -1 | awk '{print $2}')
  TOTAL_ENTRIES=$((TOTAL_ENTRIES + entries))
  printf "%-42s %9d bytes  %5d entries  OK\n" "$name" "$size" "$entries"
done

# put the evidence back so the reconstruction proof compares the COMPLETE tree
mv "$EVSTAGE/STRATA_R14_PLAYABLE/docs/r14_evidence" "$STAGE/docs/" 2>/dev/null || true
rm -rf "$EVSTAGE"

echo "== reconstruction proof: extract all parts, diff against staging =="
RECON=$(mktemp -d)
for z in "$DL"/STRATA_R14_PART*.zip; do
  unzip -q "$z" -d "$RECON"
done
if diff -r "$RECON/STRATA_R14_PLAYABLE" "$STAGE" > "$RECON/diff.txt" 2>&1; then
  echo "RECONSTRUCTION OK: the four parts byte-reconstruct the release tree ($TOTAL_ENTRIES entries)"
else
  echo "RECONSTRUCTION MISMATCH:"; head -20 "$RECON/diff.txt"; exit 1
fi
rm -rf "$RECON"

echo "== SHA256SUMS update =="
SUMS="$DL/SHA256SUMS.txt"
python3 - "$DL" "$SUMS" <<'PYEOF'
import os, hashlib, sys
dl, sums = sys.argv[1], sys.argv[2]
lines = open(sums).read().splitlines()
names = sorted(f for f in os.listdir(dl) if f.startswith("STRATA_R14_PART") and f.endswith(".zip"))
for n in names:
    h = hashlib.sha256(open(os.path.join(dl, n), "rb").read()).hexdigest()
    cnt = 0
    import zipfile
    with zipfile.ZipFile(os.path.join(dl, n)) as z:
        cnt = sum(1 for i in z.infolist() if not i.is_dir())
    tag = n.replace("STRATA_R14_", "").replace(".zip", "")
    lines = [l for l in lines if "STRATA_R14_PART" not in l]
    lines.append(f"{h}  {n}  # R14 part ({cnt} file entries) - extract all parts into the same folder")
open(sums, "w").write("\n".join(lines) + "\n")
print("\n".join(l for l in lines if "PART" in l))
PYEOF

echo "== recycle insurance: copy parts next to the git bundle in backup_r14/ =="
cp "$DL"/STRATA_R14_PART*.zip "$ROOT/backup_r14/" 2>/dev/null || true
ls -la "$DL"/STRATA_R14_PART*.zip
