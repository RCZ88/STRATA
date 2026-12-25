#!/usr/bin/env python3
"""R30 result ZIP builder.

Packages the R30 workstream: the changed source files (for review), the r30
scripts, the evidence (report, spec-status report, logs, probe outputs) and
the GLGate captures from every resolution run, mirroring the R29 result-zip
layout (STRATA_R30_RESULT/ prefix).

Usage: python3 scripts/r30/make_result_zip.py
Output: /home/z/my-project/download/STRATA_R30_UI_SCALE_TOOLTIPS_PERSISTENCE_RESULT.zip
"""
import os
import zipfile

REPO = "/home/z/my-project/blockforge"
OUT = "/home/z/my-project/download/STRATA_R30_UI_SCALE_TOOLTIPS_PERSISTENCE_RESULT.zip"
P = "STRATA_R30_RESULT/"

JAVA = [
    "src/main/java/bf/Main.java",
    "src/main/java/bf/ui/rml/RmlUi.java",
    "src/main/java/bf/debug/GLGate.java",
    "src/main/java/bf/debug/PersistenceProbe.java",
    "src/main/java/bf/world/save/SaveManager.java",
]
RES = [
    "src/main/resources/rmlui_prod/strata.rcss",
    "src/main/resources/rmlui_prod/src/strata.src.rcss",
    "src/main/resources/rmlui_prod/tooltip.rml",
    "src/main/resources/rmlui_prod/MANIFEST.txt",
    "src/main/resources/rmlui_prod/inventory.rml",
    "src/main/resources/rmlui_prod/machine.rml",
    "src/main/resources/rmlui_prod/armor.rml",
    "src/main/resources/rmlui_prod/character.rml",
    "src/main/resources/rmlui_prod/crafting.rml",
    "src/main/resources/rmlui_prod/settings.rml",
    "src/main/resources/rmlui_prod/controls.rml",
    "src/main/resources/rmlui_prod/codex.rml",
    "src/main/resources/rmlui_prod/confirm.rml",
    "src/main/resources/rmlui_prod/main_menu.rml",
    "src/main/resources/rmlui_prod/pause.rml",
    "src/main/resources/rmlui_prod/toasts.rml",
    "src/main/resources/rmlui_prod/boot.rml",
    "src/main/resources/rmlui_prod/ghost.rml",
]
SCRIPTS = [
    "/home/z/my-project/scripts/sync_r29_zip.py",
    "scripts/r30/px_to_dp.py",
    "scripts/r30/persistence_probe.sh",
    "scripts/r30/run_glgate_res.sh",
    "scripts/r30/make_result_zip.py",
]
EVID = [
    ("evidence/uifix/REPORT.md", "evidence/REPORT.md"),
    ("evidence/uifix/DESIGNBRIDGE_SPEC_STATUS_R30.md",
     "evidence/DESIGNBRIDGE_SPEC_STATUS_R30.md"),
    ("evidence/uifix/persistence_probe.log", "evidence/persistence_probe.log"),
    ("evidence/uifix/headless_final_r30.log", "evidence/headless_final_r30.log"),
]
TMP_EVID = [
    ("/tmp/r30_evidence/glgate_baseline_1280.log", "evidence/glgate_baseline_1280.log"),
    ("/tmp/r30_evidence/glgate_r30_1280_v3.log", "evidence/glgate_r30_1280_d100.log"),
    ("/tmp/r30_evidence/glgate_r30_1280_final.log", "evidence/glgate_r30_1280_final_d10875.log"),
    ("/tmp/r30_evidence/glgate_r30_1280_v2.log", "evidence/glgate_r30_1280_pretooltfix_58of59.log"),
    ("/tmp/r30_evidence/glgate_r30_1920x1080.log", "evidence/glgate_r30_1920x1080.log"),
    ("/tmp/r30_evidence/glgate_r30_1024x768.log", "evidence/glgate_r30_1024x768.log"),
    ("/tmp/r30_evidence/kitbudget_r30.txt", "evidence/kitbudget_r30.txt"),
]
CAPTURE_DIRS = [
    ("/tmp/r30_evidence/captures_1280x720_full", "evidence/captures_1280x720"),
    ("/tmp/r30_evidence/captures_1920x1080", "evidence/captures_1920x1080"),
    ("/tmp/r30_evidence/captures_1024x768", "evidence/captures_1024x768"),
]


def add(z, path, arcname):
    if not os.path.isfile(path):
        print(f"  SKIP (missing): {arcname} <- {path}")
        return
    z.write(path, P + arcname)
    print(f"  + {arcname}")


def main():
    count = 0
    with zipfile.ZipFile(OUT, "w", zipfile.ZIP_DEFLATED, compresslevel=6) as z:
        for f in JAVA + RES:
            add(z, os.path.join(REPO, f), f)
        for f in SCRIPTS:
            if os.path.isabs(f):
                add(z, f, "scripts/" + os.path.basename(f))
            else:
                add(z, os.path.join(REPO, f), f)
        for src, arc in EVID:
            add(z, os.path.join(REPO, src), arc)
        for src, arc in TMP_EVID:
            add(z, src, arc)
        for srcdir, arcdir in CAPTURE_DIRS:
            if not os.path.isdir(srcdir):
                print(f"  SKIP DIR (missing): {arcdir} <- {srcdir}")
                continue
            for name in sorted(os.listdir(srcdir)):
                if name.endswith(".png") or name.endswith(".txt"):
                    add(z, os.path.join(srcdir, name), f"{arcdir}/{name}")
        # integrity metadata
        import hashlib
        manifest = []
        for i in z.infolist():
            manifest.append(f"{i.file_size:10d}  {i.filename}")
        z.writestr(P + "evidence/ZIP_MANIFEST.txt",
                   "R30 result zip contents (bytes  path)\n\n" + "\n".join(manifest))
    size = os.path.getsize(OUT)
    print(f"\nZIP BUILT: {OUT} ({size} bytes, {len(zipfile.ZipFile(OUT).namelist())} entries)")


if __name__ == "__main__":
    main()
