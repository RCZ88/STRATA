#!/usr/bin/env python3
"""STRATA release builder (WO2 protocol: every prompt's changes ship a ZIP).

Builds <NAME>.zip of the latest project state (source + compiled classes +
libs + configs + evidence + reports), then splits it TWO ways, both proven
to survive the sandbox recycle:
  tier A: 4 human-sized parts  <NAME>.zip.1 .. .4        (copy /b / cat join)
  tier B: <=2,450,000-byte chunks <NAME>.zip.001 .. .NNN (proven survivor size)
plus SHA256SUMS_<NAME>.txt and a README with exact join commands.

Usage: python3 scripts/make_release.py <NAME> [report_file ...]
"""
import hashlib, os, sys, zipfile, shutil

ROOT = os.path.dirname(os.path.dirname(os.path.abspath(__file__)))
DL = os.path.normpath(os.path.join(ROOT, "..", "download"))

NAME = sys.argv[1] if len(sys.argv) > 1 else "STRATA_RELEASE"
EXTRA_REPORTS = sys.argv[2:]
TOP = NAME  # top-level folder inside the zip
CHUNK = 2450000

def want(path):
    p = path.replace("\\", "/")
    if p.startswith("saves/") or p.startswith("logs/") or p.startswith("shader_cache/"):
        return False
    if p.startswith("glgate/") or p.startswith("screenshots/"):
        return False
    if p.endswith(".db") or p.endswith(".db-wal") or p.endswith(".db-shm"):
        return False
    if p == "build/.sources.txt" or "/.git/" in p or p == "crash.log":
        return False
    if p.startswith("probe/"):  # stale probe/MeshBreakProbe.class scratch
        return False
    return True

def add_dir(z, src_dir, arc_prefix):
    n = 0
    for base, dirs, files in os.walk(src_dir):
        dirs[:] = [d for d in dirs if want(os.path.join(os.path.relpath(base, src_dir), d).replace("\\", "/") + "/x")]
        for f in sorted(files):
            rel = os.path.relpath(os.path.join(base, f), src_dir).replace("\\", "/")
            if not want(rel):
                continue
            z.write(os.path.join(base, f), arc_prefix + "/" + rel)
            n += 1
    return n

def add_file(z, f, arc):
    if os.path.exists(f):
        z.write(f, arc)
        return 1
    return 0

def sha256(p):
    h = hashlib.sha256()
    with open(p, "rb") as fh:
        for blk in iter(lambda: fh.read(1 << 20), b""):
            h.update(blk)
    return h.hexdigest()

def main():
    os.makedirs(DL, exist_ok=True)
    zpath = os.path.join(DL, NAME + ".zip")
    if os.path.exists(zpath):
        os.remove(zpath)
    count = 0
    with zipfile.ZipFile(zpath, "w", zipfile.ZIP_DEFLATED, compresslevel=9) as z:
        count += add_dir(z, os.path.join(ROOT, "src"), TOP + "/src")
        count += add_dir(z, os.path.join(ROOT, "build", "classes"), TOP + "/build/classes")
        count += add_dir(z, os.path.join(ROOT, "lib"), TOP + "/lib")
        count += add_dir(z, os.path.join(ROOT, "docs"), TOP + "/docs")
        count += add_dir(z, os.path.join(ROOT, "templates"), TOP + "/templates")
        # W2 observe evidence + scene specs
        for ev in ("observe_captures_w2", "observe_captures_w1", "observe_captures_g1", "observe_captures", "observe_captures_wo2"):
            d = os.path.join(ROOT, ev)
            if os.path.isdir(d):
                count += add_dir(z, d, TOP + "/" + ev)
        for f in os.listdir(ROOT):
            if f.startswith("observe_scene_") and f.endswith(".json") or f in ("asset_probe_w2.json", "asset_report.json"):
                count += add_file(z, os.path.join(ROOT, f), TOP + "/" + f)
        for f in ("CHANGELOG.md", "PLAY_WINDOWS.bat", "play-linux-mac.sh",
                  "settings.json", "controls.json", "gpu_prefs.json"):
            count += add_file(z, os.path.join(ROOT, f), TOP + "/" + f)
        for f in os.listdir(ROOT):
            if f.startswith("bench_") and f.endswith(".csv"):
                count += add_file(z, os.path.join(ROOT, f), TOP + "/" + f)
        # ledger (SHARED LEDGER protocol) if present
        ld = os.path.join(ROOT, "ledger")
        if os.path.isdir(ld):
            count += add_dir(z, ld, TOP + "/ledger")
        # hand-picked delivery reports
        n = 0
        for r in EXTRA_REPORTS:
            rp = r if os.path.isabs(r) else os.path.join(DL, r)
            if os.path.exists(rp):
                count += add_file(z, rp, TOP + "/download_reports/" + os.path.basename(rp))
                n += 1
        print("[release] bundled %d extra report(s)" % n)
    size = os.path.getsize(zpath)
    print("[release] %s -> %d files, %.1f MB" % (zpath, count, size / 1e6))

    # tier A: 4 parts
    parts = 4
    psize = size // parts + 1
    with open(zpath, "rb") as f:
        data = f.read()
    for i in range(parts):
        with open(zpath + "." + str(i + 1), "wb") as g:
            g.write(data[i * psize:(i + 1) * psize])
    # tier B: <=2.45MB chunks
    k = 0
    while k * CHUNK < size:
        with open("%s.zip.%03d" % (zpath[:-4] + "", k + 1), "wb") as g:
            g.write(data[k * CHUNK:(k + 1) * CHUNK])
        k += 1
    nchunks = (size + CHUNK - 1) // CHUNK
    print("[release] tier A: %d parts (each ~%.1f MB), tier B: %d chunks (<=2.45 MB)" %
          (parts, psize / 1e6, nchunks))

    with open(os.path.join(DL, "SHA256SUMS_%s.txt" % NAME), "w") as s:
        s.write(sha256(zpath) + "  " + NAME + ".zip\n")
        for i in range(parts):
            s.write(sha256(zpath + "." + str(i + 1)) + "  %s.zip.%d\n" % (NAME, i + 1))
        for i in range(nchunks):
            s.write(sha256(zpath + ".%03d" % (i + 1)) + "  %s.zip.%03d\n" % (NAME, i + 1))
    readme = os.path.join(DL, "README_%s_PARTS.txt" % NAME)
    nc = "%03d" % nchunks
    with open(readme, "w") as r:
        r.write(NAME + " — DOWNLOAD & PLAY\n")
        r.write("===============================\n")
        r.write("MAIN FILE (if the chat can carry it): " + NAME + ".zip (%.1f MB)\n\n" % (size / 1e6))
        r.write("FALLBACK A — 4 parts (" + NAME + ".zip.1 .. .4). Join, then unzip:\n")
        r.write("  Windows : copy /b " + "+".join(NAME + ".zip.%d" % (i + 1) for i in range(4)) + " " + NAME + ".zip\n")
        r.write("  Linux/mac: cat " + NAME + ".zip.[1234] > " + NAME + ".zip\n\n")
        r.write("FALLBACK B — %d chunks of <=2.45 MB (%s.zip.001 .. .%s). Join:\n" % (nchunks, NAME, nc))
        r.write("  Windows : copy /b " + NAME + ".zip.001+" + NAME + ".zip.002+...+" + NAME + ".zip." + nc + " " + NAME + ".zip\n")
        r.write("  Linux/mac: cat " + NAME + ".zip.0* > " + NAME + ".zip\n\n")
        r.write("Integrity: see SHA256SUMS_" + NAME + ".txt (sha256sum -c after join).\n")
        r.write("PLAY: unzip anywhere -> Java 21+ -> PLAY_WINDOWS.bat (Windows)\n")
        r.write("      or ./play-linux-mac.sh (Linux/macOS). Classes are precompiled\n")
        r.write("      (build/classes) - no rebuild needed.\n")
        r.write("Reports are inside the zip: docs/ and download_reports/.\n")
    print("[release] wrote " + readme)
    print("[release] SHA256(zip) = " + sha256(zpath))

if __name__ == "__main__":
    main()
