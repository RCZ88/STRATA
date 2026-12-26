#!/usr/bin/env python3
"""
R37 RELEASE BUILDER - the import-proof delivery convention.

Builds from the live tree:
  download/STRATA_R37_PROJECT.zip  - the whole blockforge/ project (build +
        sources + libs + docs + scripts + evidence), EXCLUDING the root
        user-state files so unzipping an update over an existing install can
        never stomp the operator's tuned settings/keybinds/GPU choice again
        (the R37 import-proof law; the game reads those as pre-R37 fallbacks
        and writes user_settings.json / user_controls.json /
        user_gpu_prefs.json from the first save on).
  download/STRATA_R37_DOCS.zip    - docs/ + the round reports.
  download/SHA256SUMS_R37.txt      - every artifact hash.

Run:  python3 scripts/r37/make_r37_release.py
"""
import hashlib
import os
import zipfile

ROOT = os.path.abspath(os.path.join(os.path.dirname(__file__), "..", ".."))
DL = os.path.abspath(os.path.join(ROOT, "..", "download"))

# ---- the R37 IMPORT-PROOF LAW: these ROOT files carry LIVE PLAYER STATE.
# The game WRITES user_settings.json / user_controls.json / user_gpu_prefs.json
# (names this ZIP never carries) and READS these shipped names only as the
# pre-R37 fallback. Excluding them from the ZIP means an update import can
# never reset the operator's settings, keybinds or GPU preference.
EXCLUDE_ROOT_FILES = [
    "settings.json",       # pre-R37 live settings (now the fallback read)
    "controls.json",       # pre-R37 live keybinds (now the fallback read)
    "gpu_prefs.json",      # pre-R37 GPU prefs (now the fallback read)
    "user_settings.json",  # never ship ANY live user file
    "user_controls.json",
    "user_gpu_prefs.json",
]
# generated/ephemeral junk that never belongs in a project zip
EXCLUDE_DIRS = {"saves", "logs", "shader_cache", "download", ".git", "probe"}
EXCLUDE_NAME_PREFIXES = ("glgate_", "crash.log", "asset_report.json",
                         "settings.json.corrupt", "user_settings.json.tmp")


def include_file(rel_dir, name):
    if name in EXCLUDE_ROOT_FILES and rel_dir == "blockforge":
        return False
    for p in EXCLUDE_NAME_PREFIXES:
        if name.startswith(p):
            return False
    if name.endswith(".class") is False and name.endswith(".log") and rel_dir == "blockforge":
        return False
    return True


def add_tree(zf, top, arc_top):
    count = 0
    for dirpath, dirnames, filenames in os.walk(top):
        dirnames[:] = sorted(d for d in dirnames if d not in EXCLUDE_DIRS)
        rel_dir = os.path.relpath(dirpath, ROOT)
        for f in sorted(filenames):
            if not include_file(rel_dir, f):
                continue
            full = os.path.join(dirpath, f)
            arc = os.path.join(arc_top, os.path.relpath(full, top))
            zf.write(full, arc)
            count += 1
    return count


def sha256(path):
    h = hashlib.sha256()
    with open(path, "rb") as f:
        for chunk in iter(lambda: f.read(1 << 20), b""):
            h.update(chunk)
    return h.hexdigest()


def main():
    os.makedirs(DL, exist_ok=True)
    project_zip = os.path.join(DL, "STRATA_R37_PROJECT.zip")
    docs_zip = os.path.join(DL, "STRATA_R37_DOCS.zip")
    with zipfile.ZipFile(project_zip, "w", zipfile.ZIP_DEFLATED, compresslevel=6) as zf:
        n = add_tree(zf, os.path.join(ROOT, "src"), os.path.join("blockforge", "src"))
        n += add_tree(zf, os.path.join(ROOT, "build", "classes"),
                      os.path.join("blockforge", "build", "classes"))
        n += add_tree(zf, os.path.join(ROOT, "lib"), os.path.join("blockforge", "lib"))
        n += add_tree(zf, os.path.join(ROOT, "native"), os.path.join("blockforge", "native"))
        n += add_tree(zf, os.path.join(ROOT, "docs"), os.path.join("blockforge", "docs"))
        n += add_tree(zf, os.path.join(ROOT, "scripts"), os.path.join("blockforge", "scripts"))
        n += add_tree(zf, os.path.join(ROOT, "templates"), os.path.join("blockforge", "templates"))
        n += add_tree(zf, os.path.join(ROOT, "design"), os.path.join("blockforge", "design"))
        n += add_tree(zf, os.path.join(ROOT, "evidence"), os.path.join("blockforge", "evidence"))
        # the launchers + root docs (skip every excluded root file)
        for f in sorted(os.listdir(ROOT)):
            full = os.path.join(ROOT, f)
            if os.path.isfile(full) and include_file("blockforge", f):
                zf.write(full, os.path.join("blockforge", f))
                n += 1
    print("project zip:", project_zip, os.path.getsize(project_zip), "bytes,", n, "files")

    with zipfile.ZipFile(docs_zip, "w", zipfile.ZIP_DEFLATED, compresslevel=6) as zf:
        add_tree(zf, os.path.join(ROOT, "docs"), "docs")
        for f in sorted(os.listdir(ROOT)):
            full = os.path.join(ROOT, f)
            if os.path.isfile(full) and f.endswith(".md") and not f.startswith("R3"):
                zf.write(full, os.path.join("docs", f))
    print("docs zip:", docs_zip, os.path.getsize(docs_zip), "bytes")

    sums = os.path.join(DL, "SHA256SUMS_R37.txt")
    with open(sums, "w") as f:
        for p in (project_zip, docs_zip):
            f.write(sha256(p) + "  " + os.path.basename(p) + "\n")
    print("sums:", sums)


if __name__ == "__main__":
    main()
