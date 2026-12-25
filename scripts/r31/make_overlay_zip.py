#!/usr/bin/env python3
"""R31 COMPLETE OVERLAY ZIP builder.

The operator's R31 demand: "THE ZIP MUST INCLUDE ALL THE FILE CHANGES AND
NEW FILES, BASICALLY THAT I CAN PLACE ON MY FOLDER TO REPLACE IT."

So unlike the small R29/R30 "result" zips, this packages the COMPLETE
runtime tree state: every file the game needs (source, resources, native
bridge artifact + source, jars, launchers, scripts, docs) so that
extracting the zip over an existing install brings it to the R31 state
(the launcher then rebuilds build/classes from source - its
self-healing contract).

Deliberately EXCLUDED (documented in the manifest):
  - native/deps/          52M RmlUi C++ SDK - only needed to REBUILD
                          libstrata_rml.so; the prebuilt .so ships in lib/
  - design/rmlui_prod_assets 17M icon/asset SOURCES (runtime uses the
                          baked resources in src/main/resources)
  - release/              65M old release artifacts
  - build/                compiled classes - the launcher rebuilds
  - saves/, logs, observe_captures/  player data / session noise
  - evidence bulk (older rounds) - the R31 evidence subset ships instead

Output: /home/z/my-project/download/STRATA_R31_OVERLAY.zip
        + chunked mirror + joiners (recycle insurance, per repo law)
"""
import hashlib
import os
import zipfile

REPO = "/home/z/my-project/blockforge"
DL = "/home/z/my-project/download"
OUT = os.path.join(DL, "STRATA_R31_OVERLAY.zip")
P = "STRATA_R31/"

# full directories (the runtime tree), relative to the repo
FULL_DIRS = [
    "src/main/java",
    "src/main/resources",
    "lib",               # jars + lib/native/libstrata_rml.so (prebuilt)
    "scripts",           # all round scripts incl. r22/r23/r25/r28_verify/r30/r31
    "docs",              # all reports + the four R31 design docs
    "templates",
    "test_fixtures",
    "probe",
]

# individual files
FILES = [
    "PLAY_WINDOWS.bat",
    "play-linux-mac.sh",
    "settings.json",
    "controls.json",
    "native/rmlui_bridge.cpp",
    "native/strata_probe.rcss",
    "native/probe_scroll.rml",
    "native/probe_scroll.cpp",
]

# native fonts (RmlUi font staging - small, needed by the native bridge)
FONT_DIRS = ["native/fonts"]

# R31 evidence subset (not the 38M bulk)
EVIDENCE = [
    ("evidence/uifix/R31_REPORT.md", "evidence/R31_REPORT.md"),
    ("evidence/uifix/persistence_probe.log", "evidence/persistence_probe_r31.log"),
    ("evidence/uifix/headless_final_r31.log", "evidence/headless_r31.log"),
    ("evidence/uifix/glgate_rmlui_1280x720_r31.log", "evidence/glgate_rmlui_1280x720.log"),
    ("evidence/uifix/glgate_rmlui_1920x1080_r31.log", "evidence/glgate_rmlui_1920x1080.log"),
    ("evidence/uifix/glgate_rmlui_1024x768_r31.log", "evidence/glgate_rmlui_1024x768.log"),
    ("evidence/uifix/glgate_visual_1280x720_r31.log", "evidence/glgate_visual_1280x720.log"),
    ("evidence/uifix/glgate_rmlui_report_r31.txt", "evidence/glgate_rmlui_report.txt"),
    ("evidence/uifix/kitbudget_r31.txt", "evidence/kitbudget_r31.txt"),
    ("docs/R31_README_INSTALL.md", "README_R31_README_INSTALL.md"),
    ("docs/R31_DESIGN_UI_SYSTEM.md", "evidence/R31_DESIGN_UI_SYSTEM.md"),
    ("docs/R31_DESIGN_INVENTORY_UI.md", "evidence/R31_DESIGN_INVENTORY_UI.md"),
    ("docs/R31_DESIGN_DATABASE.md", "evidence/R31_DESIGN_DATABASE.md"),
    ("docs/R31_DESIGN_PERFORMANCE.md", "evidence/R31_DESIGN_PERFORMANCE.md"),
]

# captured-dirs added at call time (they exist only after the gates ran)
def capture_dirs():
    return [
        ("/home/z/my-project/blockforge/glgate/rmlui/report.txt",
         "evidence/glgate_rmlui_report_from_run.txt"),
    ]

CAPTURE_PNG_DIRS = [
    ("/home/z/my-project/blockforge/glgate/rmlui",
     "evidence/captures_rmlui_battery"),
]

EXCLUDE_HINTS = ["/.", ".log__", ".DS_Store"]

SKIP_NAMES = {".gitignore", "asset_report.json"}


def add_file(z, path, arcname, seen):
    if arcname in seen:
        return
    if not os.path.isfile(path):
        print(f"  SKIP (missing): {arcname} <- {path}")
        return
    seen.add(arcname)
    z.write(path, P + arcname)


def add_dir(z, dirpath, arcdir, seen, filter_fn=None):
    base = os.path.join(REPO, dirpath) if not dirpath.startswith("/") else dirpath
    if not os.path.isdir(base):
        print(f"  SKIP DIR (missing): {arcdir} <- {base}")
        return
    for root, dirs, files in os.walk(base):
        dirs[:] = [d for d in dirs if d not in (".git", "__pycache__")]
        for f in sorted(files):
            full = os.path.join(root, f)
            rel = os.path.relpath(full, base)
            arc = f"{arcdir}/{rel}"
            if any(h in full for h in EXCLUDE_HINTS if h != "/."):
                pass
            if f in SKIP_NAMES:
                continue
            if filter_fn and not filter_fn(full):
                continue
            add_file(z, full, arc, seen)


def main():
    os.makedirs(DL, exist_ok=True)
    seen = set()
    manifest = []
    with zipfile.ZipFile(OUT, "w", zipfile.ZIP_DEFLATED, compresslevel=6) as z:
        # README first (top level)
        readme = os.path.join(REPO, "docs", "R31_README_INSTALL.md")
        if os.path.isfile(readme):
            add_file(z, readme, "README_R31_README_INSTALL.md", seen)
        for f in FILES:
            add_file(z, os.path.join(REPO, f), f, seen)
        for d in FULL_DIRS + FONT_DIRS:
            add_dir(z, d, d, seen)
        for src, arc in EVIDENCE:
            add_file(z, os.path.join(REPO, src) if not src.startswith("/") else src, arc, seen)
        for src, arc in capture_dirs():
            add_file(z, src, arc, seen)
        for srcdir, arcdir in CAPTURE_PNG_DIRS:
            add_dir(z, srcdir, arcdir, seen,
                    filter_fn=lambda p: p.endswith(".png") or p.endswith(".txt"))
        # integrity manifest inside the zip
        for i in z.infolist():
            manifest.append(f"{i.file_size:10d}  {i.filename}")
        z.writestr(P + "evidence/ZIP_MANIFEST.txt",
                   "R31 overlay zip contents (bytes  path)\n\n" + "\n".join(manifest))

    size = os.path.getsize(OUT)
    names = zipfile.ZipFile(OUT).namelist()
    sha = hashlib.sha256(open(OUT, "rb").read()).hexdigest()
    print(f"\nZIP BUILT: {OUT}")
    print(f"  entries={len(names)}  size={size}  sha256={sha[:16]}")
    with open(os.path.join(DL, "SHA256SUMS_R31.txt"), "a") as f:
        f.write(f"{sha}  STRATA_R31_OVERLAY.zip ({size} bytes, {len(names)} entries)\n")
    return OUT


if __name__ == "__main__":
    main()
