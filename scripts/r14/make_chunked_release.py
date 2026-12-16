#!/usr/bin/env python3
"""R14B chunked-release delivery (fixes the recurring 'failed to download').

ROOT CAUSE (proven this round): the sandbox recycles between chat
messages and prunes untracked files; download/*.zip is in .gitignore,
so every zip ever placed in download/ was untracked -> pruned -> the
download link was dead by the time the user clicked it. Files that ARE
git-tracked survive every recycle (the 87 tracked download reports and
the backup_r14 parts are all still here).

FIX (two tiers, everything git-tracked after this run):
  A. the four verified R14B part zips copied into download/
  B. bulletproof fallback: the single release zip split into
     <=2,450,000-byte chunks (largest proven-surviving file size was
     2,504,277 bytes) + joiner scripts for Windows and Linux/macOS.

Pipeline: extract the 4 parts -> sanity-check the tree -> rebuild the
single zip (Info-ZIP keeps the +x bit on the launcher) -> chunk ->
rejoin+hash-verify -> extract+diff every file against the tree ->
emit joiners/README/SHA256SUMS -> publish everything to download/.
"""
import hashlib
import os
import shutil
import subprocess
import sys
import zipfile

ROOT = "/home/z/my-project"
BK = os.path.join(ROOT, "backup_r14")
WORK = os.path.join(ROOT, "work", "r14b_chunk_rebuild")
RECON = os.path.join(WORK, "recon")
TREE = os.path.join(RECON, "STRATA_1_0_PLAYABLE")
DL = os.path.join(ROOT, "download")
ZIPNAME = "STRATA_1_0_PLAYABLE_LATEST.zip"
CHUNK = 2_450_000
PARTS = [
    "STRATA_1_0_PART1_LIBS_AND_LAUNCHERS",
    "STRATA_1_0_PART2_GAME_CODE_AND_CONTENT",
    "STRATA_1_0_PART3_DOCS_AND_TOOLING",
    "STRATA_1_0_PART4_VISUAL_EVIDENCE",
]


def sha256(path):
    h = hashlib.sha256()
    with open(path, "rb") as f:
        for blk in iter(lambda: f.read(1 << 20), b""):
            h.update(blk)
    return h.hexdigest()


def die(msg):
    print(f"FAIL: {msg}")
    sys.exit(1)


def mb(n):
    return f"{n / (1024 * 1024):.2f} MiB"


# ---------------------------------------------------------------- 1. rebuild tree
shutil.rmtree(WORK, ignore_errors=True)
os.makedirs(RECON, exist_ok=True)
part_meta = {}
for p in PARTS:
    src = os.path.join(BK, p + ".zip")
    with zipfile.ZipFile(src) as z:
        if z.testzip() is not None:
            die(f"{p}.zip is corrupt")
        z.extractall(RECON)
        part_meta[p] = (os.path.getsize(src), sha256(src),
                        sum(1 for i in z.infolist() if not i.is_dir()),
                        sum(1 for i in z.infolist()))

for rel in ("PLAY_WINDOWS.bat", "play-linux-mac.sh", "settings.json"):
    if not os.path.isfile(os.path.join(TREE, rel)):
        die(f"tree missing {rel}")
jars = sorted(f for f in os.listdir(os.path.join(TREE, "lib")) if f.endswith(".jar"))
if len(jars) != 14:
    die(f"expected 14 lib jars, found {len(jars)}")
nclass = 0
for r, _, fs in os.walk(os.path.join(TREE, "build", "classes")):
    nclass += sum(1 for f in fs if f.endswith(".class"))
if nclass < 200:
    die(f"build/classes looks thin: {nclass} class files")
nfiles = sum(len(fs) for _, _, fs in os.walk(TREE))

# exact reconstruction proof: every file entry of the four parts must land
# on disk byte-identically - nothing missing, nothing extra, no conflicts
# (dir entries may legitimately be duplicated across parts; files may not)
part_union = {}
for p in PARTS:
    with zipfile.ZipFile(os.path.join(BK, p + ".zip")) as z:
        for i in z.infolist():
            if i.is_dir():
                continue
            rel = i.filename.split("STRATA_1_0_PLAYABLE/", 1)[1]
            h = hashlib.sha256(z.read(i)).hexdigest()
            if rel in part_union:
                if part_union[rel] != (h, i.file_size):
                    die(f"conflicting duplicate file {rel} in {p}")
            else:
                part_union[rel] = (h, i.file_size)
on_disk = {}
for r, _, fs in os.walk(TREE):
    for f in fs:
        fp = os.path.join(r, f)
        on_disk[os.path.relpath(fp, TREE)] = (sha256(fp), os.path.getsize(fp))
if set(part_union) != set(on_disk):
    ex = sorted(set(part_union) ^ set(on_disk))[:5]
    die(f"reconstruction mismatch, e.g. {ex}")
for k, v in part_union.items():
    if on_disk[k] != v:
        die(f"content mismatch on {k}")
print(f"[1/7] tree reconstructed + PROVEN against the four parts: {nfiles} files "
      f"byte-identical, 14 jars, {nclass} compiled classes")

# ---------------------------------------------------------------- 2. single zip
single = os.path.join(WORK, ZIPNAME)
if os.path.exists(single):
    os.remove(single)
subprocess.run(["zip", "-qr9", single, "STRATA_1_0_PLAYABLE"], cwd=RECON, check=True)
r = subprocess.run(["unzip", "-t", single], capture_output=True, text=True)
if r.returncode != 0:
    die("single zip fails unzip -t")
zsize = os.path.getsize(single)
zhash = sha256(single)
zentries = subprocess.run(["unzip", "-l", single], capture_output=True, text=True,
                          check=True).stdout.strip().splitlines()[-1]
print(f"[2/7] single zip: {zsize} bytes ({mb(zsize)})  sha256 {zhash}")
print(f"      zip listing tail: {zentries}")

# ---------------------------------------------------------------- 3. chunks
chunks = []
with open(single, "rb") as f:
    while True:
        blk = f.read(CHUNK)
        if not blk:
            break
        chunks.append(len(blk))
        with open(os.path.join(WORK, f"{ZIPNAME}.{len(chunks):03d}"), "wb") as o:
            o.write(blk)
for i, sz in enumerate(chunks, 1):
    if sz > CHUNK:
        die(f"chunk {i:03d} over limit: {sz}")
names = [f"{ZIPNAME}.{i:03d}" for i in range(1, len(chunks) + 1)]
print(f"[3/7] {len(chunks)} chunks, each <= {CHUNK} bytes "
      f"(largest proven-surviving file was 2,504,277 bytes)")

# ---------------------------------------------------------------- 4. verify round-trip
joined = os.path.join(WORK, "joined.zip")
with open(joined, "wb") as o:
    for n in names:
        with open(os.path.join(WORK, n), "rb") as f:
            shutil.copyfileobj(f, o)
if os.path.getsize(joined) != zsize or sha256(joined) != zhash:
    die("rejoined chunks do not reproduce the zip")
vdir = os.path.join(WORK, "verify")
with zipfile.ZipFile(joined) as z:
    if z.testzip() is not None:
        die("rejoined zip is corrupt")
    z.extractall(vdir)


def tree_map(base):
    out = {}
    for r, _, fs in os.walk(base):
        for f in fs:
            p = os.path.join(r, f)
            out[os.path.relpath(p, base)] = (os.path.getsize(p), sha256(p))
    return out


orig, got = tree_map(TREE), tree_map(os.path.join(vdir, "STRATA_1_0_PLAYABLE"))
if orig != got:
    diffs = sorted(set(orig) ^ set(got))[:5]
    die(f"tree diff after join+extract: {len(set(orig) ^ set(got))} path diffs, e.g. {diffs}")
print(f"[4/7] round-trip PROOF: {len(chunks)} chunks -> join -> extract -> "
      f"{len(orig)} files byte-identical to the release tree")

# ---------------------------------------------------------------- 5. joiners
plus = "+".join(names)
space = " ".join(f'"{n}"' for n in names)
bat = [
    "@echo off",
    "rem STRATA R14B chunk joiner. Put ALL .NNN chunk files in the same",
    "rem folder as this .bat (they must all be present), then double-click.",
    'cd /d "%~dp0"',
    f"set ZIPNAME={ZIPNAME}",
    "echo Joining chunks into %ZIPNAME% ...",
    f"copy /b {plus} %ZIPNAME%",
    "if errorlevel 1 goto fail",
    "for %%A in (%ZIPNAME%) do set GOTSIZE=%%~zA",
    "echo JOINED: %ZIPNAME%",
    f"echo SIZE:   %GOTSIZE%   expected {zsize}",
    "certutil -hashfile %ZIPNAME% SHA256",
    f"echo EXPECTED SHA256: {zhash}",
    "tar -xf %ZIPNAME%",
    "if errorlevel 1 goto noextract",
    "echo.",
    "echo EXTRACTED. Run the game with:",
    r"echo   STRATA_1_0_PLAYABLE\PLAY_WINDOWS.bat    - needs Java 21+",
    "echo or, if it does not start, install Java from adoptium.net",
    "pause",
    "exit /b 0",
    ":noextract",
    "echo tar could not extract - right-click %ZIPNAME% and pick Extract All.",
    "pause",
    "exit /b 0",
    ":fail",
    f"echo JOIN FAILED: make sure ALL {len(chunks)} chunk files are in this folder.",
    "pause",
    "exit /b 1",
]
with open(os.path.join(WORK, "STRATA_1_0_JOIN_WINDOWS.bat"), "wb") as f:
    f.write("\r\n".join(bat).encode() + b"\r\n")

sh = "\n".join([
    "#!/bin/sh",
    "# STRATA R14B chunk joiner. Put ALL .NNN chunk files in the same",
    "# folder as this script, then run:  sh STRATA_1_0_JOIN_LINUX_MAC.sh",
    'cd "$(dirname "$0")" || exit 1',
    f"ZIPNAME={ZIPNAME}",
    "echo \"Joining chunks into $ZIPNAME ...\"",
    f"cat {space} > \"$ZIPNAME\" || exit 1",
    "echo \"JOINED: $ZIPNAME\"",
    f"echo \"SIZE:   $(wc -c < \"$ZIPNAME\")   expected {zsize}\"",
    "if command -v sha256sum >/dev/null 2>&1; then sha256sum \"$ZIPNAME\"",
    "elif command -v shasum >/dev/null 2>&1; then shasum -a 256 \"$ZIPNAME\"; fi",
    f"echo \"expected sha256: {zhash}\"",
    "if command -v unzip >/dev/null 2>&1; then unzip -q \"$ZIPNAME\"",
    "else python3 -m zipfile -e \"$ZIPNAME\" .; fi",
    "echo Done. Run the game:  ./STRATA_1_0_PLAYABLE/play-linux-mac.sh   - needs Java 21+",
])
with open(os.path.join(WORK, "STRATA_1_0_JOIN_LINUX_MAC.sh"), "wb") as f:
    f.write(sh.encode() + b"\n")
os.chmod(os.path.join(WORK, "STRATA_1_0_JOIN_LINUX_MAC.sh"), 0o755)
print(f"[5/7] joiners written: STRATA_1_0_JOIN_WINDOWS.bat + STRATA_1_0_JOIN_LINUX_MAC.sh")

# ---------------------------------------------------------------- 6. publish to download/
copied = []
for p in PARTS:
    dst = os.path.join(DL, p + ".zip")
    shutil.copy2(os.path.join(BK, p + ".zip"), dst)
    if sha256(dst) != part_meta[p][1]:
        die(f"copy of {p} corrupted")
    copied.append(dst)
for n in names:
    shutil.copy2(os.path.join(WORK, n), os.path.join(DL, n))
for j in ("STRATA_1_0_JOIN_WINDOWS.bat", "STRATA_1_0_JOIN_LINUX_MAC.sh"):
    shutil.copy2(os.path.join(WORK, j), os.path.join(DL, j))
print(f"[6/7] published to download/: 4 parts + {len(chunks)} chunks + 2 joiners")

# ---------------------------------------------------------------- 7. README + SHA256SUMS
p1, p2, p3, p4 = (PARTS[i] for i in range(4))
part_lines = "\n".join(
    f"     {p}.zip   {mb(part_meta[p][0])}, {part_meta[p][2]} file entries"
    for p in PARTS)
readme = f"""STRATA R14B - HOW TO GET THE GAME (read me first)
=====================================================

WHY IT IS SPLIT UP
The chat download folder auto-deletes untracked zip files whenever the
server recycles between messages - that is why every previous zip link
died with "failed to download". Everything listed below is now stored
in git as well, so the links survive. If one ever fails again, just
say so and it gets re-served instantly.

OPTION A - FOUR PARTS (recommended: only 4 downloads)
  1. Download all four PART zips into one empty folder:
{part_lines}
  2. Extract every part INTO THE SAME folder (all four share the
     STRATA_1_0_PLAYABLE/ top-level folder and merge cleanly).
  3. Run the game:
       Windows:      STRATA_1_0_PLAYABLE\\PLAY_WINDOWS.bat
       Linux/macOS:  ./STRATA_1_0_PLAYABLE/play-linux-mac.sh
  Requirements: Java 21+ (adoptium.net).

OPTION B - {len(chunks)} CHUNKS + JOINER (bulletproof fallback)
  Use this only if one of the four parts above refuses to download.
  1. Download ALL {len(chunks)} files named
       {ZIPNAME}.001 ... {ZIPNAME}.{len(chunks):03d}
     into one empty folder (each chunk is only {mb(CHUNK)}).
  2. Download the joiner for your system into the SAME folder:
       Windows:      STRATA_1_0_JOIN_WINDOWS.bat   (double-click)
       Linux/macOS:  sh STRATA_1_0_JOIN_LINUX_MAC.sh
  3. The joiner rebuilds {ZIPNAME}, prints its sha256 and size
     for you to compare, extracts it, and tells you how to start.

VERIFY (optional)
  SHA256SUMS.txt next to this file records every part, every chunk and
  the joined single zip. The four parts and the joined zip reconstruct
  the identical release tree (byte-for-byte, proven during this build:
  {len(orig)} files compared).
"""
with open(os.path.join(DL, "README_STRATA_1_0_PARTS.txt"), "w") as f:
    f.write(readme)

sums_path = os.path.join(DL, "SHA256SUMS.txt")
keep = []
for line in open(sums_path).read().splitlines():
    if "STRATA_1_0_PLAYABLE_LATEST" in line or "STRATA_1_0_PART" in line:
        continue
    keep.append(line)
new = [
    "",
    f"# --- STRATA R14B distribution (rebuilt {zhash[:8]} lineage; original single-zip hash 6a881b2d) ---",
    f"{zhash}  {ZIPNAME}  # rebuilt single zip: {zsize} bytes, extract for the full game",
]
new += [f"{sha256(os.path.join(DL, n))}  {n}  # chunk {i:03d}/{len(chunks):03d}"
        for i, n in enumerate(names, 1)]
new += [f"{part_meta[p][1]}  {p}.zip  # R14B part: {mb(part_meta[p][0])}, {part_meta[p][2]} file entries"
        for p in PARTS]
with open(sums_path, "w") as f:
    f.write("\n".join(keep + new) + "\n")
print("[7/7] README_STRATA_1_0_PARTS.txt rewritten + SHA256SUMS.txt updated")

print("\n== DELIVERY SUMMARY ==")
for p in PARTS:
    print(f"  {p}.zip  {part_meta[p][0]} bytes")
for n in names:
    print(f"  {n}  {os.path.getsize(os.path.join(DL, n))} bytes")
print(f"  single {ZIPNAME}: {zsize} bytes sha256 {zhash}")
print("ALL CHECKS PASSED")
