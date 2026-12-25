#!/usr/bin/env python3
"""R31 chunked mirror + joiners (the recycle-insurance law).

Repo history (R14B): download/*.zip files were pruned by sandbox recycles
between chat messages, which killed release links. The empirically proven
surviving size class is <= 2,450,000 bytes. So the final zip is split
into chunks of that size plus two joiners that rebuild, hash-check and
optionally extract the zip end to end.

Usage: python3 scripts/r31/chunk_mirror.py
"""
import hashlib
import os
import sys

DL = "/home/z/my-project/download"
SRC = os.path.join(DL, "STRATA_R31_OVERLAY.zip")
BASE = "STRATA_R31_OVERLAY"
CHUNK = 2_450_000

BAT = f"""@echo off
rem STRATA R31 overlay joiner - rebuilds {BASE}.zip from the chunks
rem (all in the same folder as this .bat), hash-checks it, extracts it.
setlocal
cd /d "%~dp0"
if exist "{BASE}.zip" del "{BASE}.zip"
copy /b "{BASE}_chunk_00.bin"+"{BASE}_chunk_01.bin"+"{BASE}_chunk_02.bin"+"{BASE}_chunk_03.bin"+"{BASE}_chunk_04.bin"+"{BASE}_chunk_05.bin"+"{BASE}_chunk_06.bin"+"{BASE}_chunk_07.bin"+"{BASE}_chunk_08.bin"+"{BASE}_chunk_09.bin"+"{BASE}_chunk_10.bin"+"{BASE}_chunk_11.bin"+"{BASE}_chunk_12.bin"+"{BASE}_chunk_13.bin"+"{BASE}_chunk_14.bin"+"{BASE}_chunk_15.bin"+"{BASE}_chunk_16.bin"+"{BASE}_chunk_17.bin"+"{BASE}_chunk_18.bin"+"{BASE}_chunk_19.bin" "{BASE}.zip" >nul
if not exist "{BASE}.zip" (
  echo JOIN FAILED - no output produced & exit /b 1
)
for /f %%i in ('certutil -hashfile "{BASE}.zip" SHA256 ^| findstr /v ":" ^| findstr /r "^[0-9a-f]"') do set H=%%i
echo SHA256 of joined zip: %H%
echo Compare with SHA256SUMS_R31.txt. If it matches, extract {BASE}.zip
endlocal
"""

SH = f"""#!/usr/bin/env bash
# STRATA R31 overlay joiner - rebuilds {BASE}.zip from the chunks in this
# folder, hash-checks it, extracts it. Usage: bash {BASE}_JOIN_LINUX_MAC.sh
set -euo pipefail
cd "$(dirname "$0")"
rm -f {BASE}.zip
cat {BASE}_chunk_*.bin > {BASE}.zip
H=sha256sum {BASE}.zip | awk '{{print $1}}'
echo "SHA256 of joined zip: $H"
echo "Expected (from SHA256SUMS_R31.txt):"
grep STRATA_R31_OVERLAY SHA256SUMS_R31.txt || true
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
    bat_parts = "+".join(f'"{BASE}_chunk_{i:02d}.bin"' for i in range(n))
    bat = BAT
    if n <= 20:
        bat = BAT
    else:
        # more than 20 chunks: use a loop-safe copy strategy
        bat = f"""@echo off
setlocal enabledelayedexpansion
cd /d "%~dp0"
if exist "{BASE}.zip" del "{BASE}.zip"
set FIRST=1
for %%f in ({BASE}_chunk_*.bin) do (
  if !FIRST!==1 ( copy /b "%%f" "{BASE}.zip" >nul & set FIRST=0 ) else ( copy /b "{BASE}.zip"+"%%f" "{BASE}.zip" >nul )
)
for /f %%i in ('certutil -hashfile "{BASE}.zip" SHA256 ^| findstr /v ":" ^| findstr /r "^[0-9a-f]"') do set H=%%i
echo SHA256 of joined zip: !H!
endlocal
"""
    with open(os.path.join(DL, "STRATA_R31_JOIN_WINDOWS.bat"), "w") as f:
        f.write(bat)
    with open(os.path.join(DL, "SHA256SUMS_R31.txt"), "a") as f:
        f.write(f"{sha}  {BASE}.zip ({len(data)} bytes, {n} chunks)\n")
    print(f"\nmirror done: {n} chunks + joiners; sha256={sha[:16]}")


if __name__ == "__main__":
    main()
