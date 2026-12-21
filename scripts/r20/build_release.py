#!/usr/bin/env python3
"""R20.2 release builder: STRATA_R20_NATURE_FULL_PROJECT.zip — the ENTIRE,
NEWEST updated project tree after the R20.2 nature round, as ONE file.

Same structure/exclusions as the ENG-TITAN release: blockforge/ (source,
resources, LWJGL libs, the FRESH-COMPILED build/classes, launchers, docs,
evidence), plus the repo's docs/, scripts/, designbridge/, audit_assets/ and
evidence/. Excluded: player saves, logs, shader caches, glgate capture scratch,
screenshots, crash logs, *.db.
"""
import hashlib
import subprocess
import sys
from pathlib import Path

REPO = Path("/home/z/my-project")
OUT = REPO / "download" / "STRATA_R20_NATURE_FULL_PROJECT.zip"
NAME = "STRATA_R20_NATURE_FULL_PROJECT.zip"

EXCLUDES = [
    "blockforge/saves", "blockforge/logs", "blockforge/shader_cache",
    "blockforge/glgate", "blockforge/screenshots", "blockforge/crash.log",
    "blockforge/*.db", "blockforge/*.db-wal", "blockforge/*.db-shm",
    "blockforge/bench_*.csv", "blockforge/bench_report.csv",
    "blockforge/probe", "blockforge/ledger", "blockforge/asset_probe_titan",
    "blockforge/asset_probe_w2.json", "blockforge/asset_report.json",
    "blockforge/observe_captures*", "blockforge/asset_probe_*",
    "backup_r14", "download", "upload", "tool-results", "tools", "work",
    ".git", "node_modules", "skills", "patch_content_*",
]

ZIP_ARGS = ["zip", "-q", "-r", str(OUT)]
for ex in EXCLUDES:
    ZIP_ARGS += ["-x", ex + "*", ex]
ZIP_ARGS += ["-x", "*.db", "*.db-wal", "*.db-shm"]

# the tree to zip: everything except the excluded roots
INCLUDES = [
    "blockforge", "docs", "scripts", "designbridge", "audit_assets",
    "evidence", "CROSS_REPO_CLAIM_LEDGER.md", "MINECRAFTCLONE_IMPORT_CONTRACT.md",
    "README_FIRST.txt", "ROOT_CAUSE_AND_PATCH_PLAN.md", "SHARED_FIXTURE_MANIFEST.md",
    "PLAY_STRATA_R6A.sh", "README.md",
]


def sha256_of(p: Path) -> str:
    h = hashlib.sha256()
    with open(p, "rb") as f:
        for b in iter(lambda: f.read(1 << 20), b""):
            h.update(b)
    return h.hexdigest()


def main() -> int:
    if OUT.exists():
        OUT.unlink()
    cmd = ["zip", "-q", "-r", str(OUT)] + [i for i in INCLUDES if (REPO / i).exists()]
    for ex in EXCLUDES:
        cmd += ["-x", ex + "*", ex]
    cmd += ["-x", "*.db", "*.db-wal", "*.db-shm"]
    print("[release] zipping:", " ".join(cmd[:1]), "...")
    r = subprocess.run(cmd, cwd=REPO, capture_output=True, text=True)
    if r.returncode != 0:
        print("[release] zip FAILED:", r.stderr[:2000])
        return 1
    size = OUT.stat().st_size
    digest = sha256_of(OUT)
    listing = subprocess.run(["unzip", "-l", str(OUT)], cwd=REPO, capture_output=True, text=True)
    n = int(listing.stdout.strip().splitlines()[-1].split()[0]) if listing.returncode == 0 else -1
    print(f"[release] {NAME}: {size} bytes, {n} entries, sha256 {digest}")
    # integrity: unzip -t
    t = subprocess.run(["unzip", "-t", str(OUT)], capture_output=True, text=True)
    ok = "No errors detected" in t.stdout
    print("[release] unzip -t:", "OK" if ok else "FAILED\n" + t.stdout[-500:])
    # no saves/db leak
    bad = [ln for ln in listing.stdout.splitlines() if ("saves/" in ln or ".db" in ln)]
    print("[release] saves/db leak:", "NONE" if not bad else bad[:5])
    return 0 if ok and not bad else 1


if __name__ == "__main__":
    sys.exit(main())
