#!/usr/bin/env python3
"""R33 chunked mirror + joiners (the recycle-insurance law).

Repo history (R14B): download/*.zip files were pruned by sandbox recycles
between chat messages, which killed release links. The empirically proven
surviving size class is <= 2,450,000 bytes. So the final zip is split
into chunks of that size plus two joiners that rebuild, hash-check and
optionally extract the zip end to end.

Usage: python3 scripts/r33/chunk_mirror.py
"""
import hashlib
import os
import sys

DL = "/home/z/my-project/download"
SRC = os.path.join(DL, "STRATA_R33_OVERLAY.zip")
BASE = "STRATA_R33_OVERLAY"
CHUNK = 2_450_000

SH = f"""#!/usr/bin/env bash
# STRATA R33 overlay joiner - rebuilds {BASE}.zip from the chunks in this
# folder, hash-checks it, extracts it. Usage: bash {BASE}_JOIN_LINUX_MAC.sh
set -euo pipefail
cd "$(dirname "$0")"
rm -f {BASE}.zip
cat {BASE}_chunk_*.bin > {BASE}.zip
H=sha256sum {BASE}.zip | awk '{{print $1}}'
echo "SHA256 of joined zip: $H"
echo "Expected (from SHA256SUMS_R33.txt):"
grep STRATA_R33_OVERLAY SHA256SUMS_R33.txt || true
if command -v unzip >/dev/null 2>&1; then
  unzip -t {BASE}.zip > /dev/null && echo "ZIP integrity OK - extract with: unzip -o {BASE}.zip"
else
  echo "unzip not found - extract with any zip tool"
fi
"""


def main():
    if not os.path.isfile(SRC):
        print(f"missing {SRC}")
        sys.exit(1)
    data = open(SRC, "rb").read()
    sha = hashlib.sha256(data).hexdigest()
    n = (len(data) + CHUNK - 1) // CHUNK
    print(f"splitting {len(data)} bytes into {n} chunks (<= {CHUNK} each)")
    for i in range(n):
        part = data[i * CHUNK:(i + 1) * CHUNK]
        out = os.path.join(DL, f"{BASE}_chunk_{i:02d}.bin")
        with open(out, "wb") as f:
            f.write(part)
        print(f"  {os.path.basename(out)} {len(part)} bytes")
    # joiner scripts sized to the actual chunk count
    cat_list = "+".join(f"{BASE}_chunk_{i:02d}.bin" for i in range(n))
    sh = SH.replace("cat {BASE}_chunk_*.bin", f"cat {cat_list}")
    with open(os.path.join(DL, f"{BASE}_JOIN_LINUX_MAC.sh"), "w") as f:
        f.write(sh)
    # windows: exact chunk list (n is known here - never reference a
    # non-existent chunk file)
    bat_parts = "+".join(f'"{BASE}_chunk_{i:02d}.bin"' for i in range(n))
    bat = f"""@echo off
rem STRATA R33 overlay joiner - rebuilds {BASE}.zip from the {n} chunks in
rem this folder, hash-checks it, extracts it. Run from the chunk folder.
setlocal
cd /d "%~dp0"
if exist "{BASE}.zip" del "{BASE}.zip"
copy /b {bat_parts} "{BASE}.zip" >nul
if not exist "{BASE}.zip" (
  echo JOIN FAILED - no output produced & exit /b 1
)
for /f %%i in ('certutil -hashfile "{BASE}.zip" SHA256 ^| findstr /v ":" ^| findstr /r "^[0-9a-f]"') do set H=%%i
echo SHA256 of joined zip: %H%
echo Compare with SHA256SUMS_R33.txt. If it matches: unzip -o {BASE}.zip
endlocal
"""
    with open(os.path.join(DL, "STRATA_R33_JOIN_WINDOWS.bat"), "w") as f:
        f.write(bat)
    with open(os.path.join(DL, "SHA256SUMS_R33.txt"), "a") as f:
        f.write(f"{sha}  {BASE}.zip ({len(data)} bytes, {n} chunks)\n")
    print(f"\nmirror done: {n} chunks + joiners; sha256={sha[:16]}")


if __name__ == "__main__":
    main()
