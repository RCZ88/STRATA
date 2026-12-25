#!/usr/bin/env python3
"""R33: builds the drop-in overlay ZIP (all changed + all new files).

The delivery contract (user, standing since R30): the ZIP must contain
EVERY file change and every new file so it can be extracted over an
existing install as a drop-in replacement. User-owned files
(settings.json, gpu_prefs.json, controls.json, saves, strata.db) are
deliberately NOT included (the R32 lesson: shipping settings.json
silently flipped the operator's crisp-texture setup).

Usage: python3 scripts/r33/make_overlay_zip.py [out.zip]
Default out: download/STRATA_R33_OVERLAY.zip (repo-relative) and mirrors
to ../../download/ (the workspace-visible copy).
"""
import hashlib
import os
import sys
import zipfile

ROOT = os.path.abspath(os.path.join(os.path.dirname(__file__), "..", ".."))

CHANGED = [
    # Java - the LAMPWORK UI system + the perf continuation
    "src/main/java/bf/gfx/Hud.java",
    "src/main/java/bf/gfx/SettingsRegistry.java",
    "src/main/java/bf/ui/rml/RmlUi.java",
    "src/main/java/bf/ui/prod/Screens.java",
    "src/main/java/bf/world/World.java",
    "src/main/java/bf/debug/HeadlessTest.java",
    "src/main/java/bf/debug/R14Checks.java",
    "src/main/java/bf/debug/BenchMode.java",
    # the design pipeline (v2 atlas painter + Marcellus + token flatten)
    "scripts/r22/gen_design.py",
    # the RmlUi production kit: the v2 theme (generated + source)
    "src/main/resources/rmlui_prod/strata.rcss",
    "src/main/resources/rmlui_prod/src/strata.src.rcss",
    "src/main/resources/rmlui_prod/tex/kit.png",
    "src/main/resources/rmlui_prod/tex/strata-band.png",
    # all 15 documents (the reduced-motion class law on every body;
    # rails/scrims/wordmark where designed)
    "src/main/resources/rmlui_prod/armor.rml",
    "src/main/resources/rmlui_prod/boot.rml",
    "src/main/resources/rmlui_prod/character.rml",
    "src/main/resources/rmlui_prod/codex.rml",
    "src/main/resources/rmlui_prod/confirm.rml",
    "src/main/resources/rmlui_prod/controls.rml",
    "src/main/resources/rmlui_prod/crafting.rml",
    "src/main/resources/rmlui_prod/ghost.rml",
    "src/main/resources/rmlui_prod/inventory.rml",
    "src/main/resources/rmlui_prod/main_menu.rml",
    "src/main/resources/rmlui_prod/machine.rml",
    "src/main/resources/rmlui_prod/pause.rml",
    "src/main/resources/rmlui_prod/settings.rml",
    "src/main/resources/rmlui_prod/toasts.rml",
    "src/main/resources/rmlui_prod/tooltip.rml",
    "src/main/resources/fonts/MANIFEST.txt",
]

NEW = [
    "src/main/resources/fonts/Marcellus-Regular.ttf",
    "design/rmlui_design/00_design_system/tokens.css",
    "src/main/java/bf/debug/R33Checks.java",
    "docs/R33_DESIGN_UI_V2.md",
    "docs/R33_REPORT.md",
    "docs/R33_README_INSTALL.md",
    "docs/R33_CONTINUATION_PLAN.md",
    "scripts/r33/make_overlay_zip.py",
]


def sha256(path):
    h = hashlib.sha256()
    with open(path, "rb") as f:
        for chunk in iter(lambda: f.read(1 << 20), b""):
            h.update(chunk)
    return h.hexdigest()


def collect_evidence():
    """This round's full evidence set: the 3-resolution gate logs, the
    per-resolution capture sets, the bench CSVs + log, the battery log,
    the KitBudgetProbe - the whole evidence/r33 tree, walked."""
    ev = []
    base = os.path.join(ROOT, "evidence", "r33")
    for dirpath, _dirs, files in os.walk(base):
        for name in sorted(files):
            if name.endswith((".log", ".csv", ".txt", ".png")):
                src = os.path.join(dirpath, name)
                arc = "evidence/r33/" + os.path.relpath(src, base).replace(os.sep, "/")
                ev.append((src, arc))
    return ev


def main():
    out = sys.argv[1] if len(sys.argv) > 1 else os.path.join(ROOT, "download", "STRATA_R33_OVERLAY.zip")
    os.makedirs(os.path.dirname(out), exist_ok=True)
    entries, missing = [], []
    for rel in CHANGED + NEW:
        p = os.path.join(ROOT, rel)
        if os.path.isfile(p):
            entries.append((p, rel))
        else:
            missing.append(rel)
    if missing:
        print("MISSING FILES (refusing to package):")
        for m in missing:
            print("  " + m)
        sys.exit(1)
    entries += collect_evidence()

    with zipfile.ZipFile(out, "w", zipfile.ZIP_DEFLATED, compresslevel=9) as z:
        for src, arc in entries:
            z.write(src, arc)
        manifest = []
        manifest.append("STRATA R33 OVERLAY MANIFEST")
        manifest.append("generated: " + out)
        manifest.append("")
        manifest.append("== CHANGED (drop-in replace) ==")
        for rel in CHANGED:
            manifest.append(rel + "  sha256=" + sha256(os.path.join(ROOT, rel)))
        manifest.append("")
        manifest.append("== NEW ==")
        for rel in NEW:
            manifest.append(rel + "  sha256=" + sha256(os.path.join(ROOT, rel)))
        manifest.append("")
        manifest.append("== EVIDENCE ==")
        for src, arc in entries:
            if arc.startswith("evidence/"):
                manifest.append(arc + "  sha256=" + sha256(src))
        z.writestr("MANIFEST_R33.txt", "\n".join(manifest) + "\n")

    size = os.path.getsize(out)
    with zipfile.ZipFile(out) as z:
        n = len(z.namelist())
        bad = z.testzip()
    print(f"OK {out} ({n} entries, {size} bytes, integrity={'CLEAN' if bad is None else 'CORRUPT: ' + str(bad)})")
    print(f"sha256={sha256(out)}")
    ws = os.path.abspath(os.path.join(ROOT, "..", "download", os.path.basename(out)))
    if os.path.abspath(ws) != os.path.abspath(out):
        os.makedirs(os.path.dirname(ws), exist_ok=True)
        with open(out, "rb") as f, open(ws, "wb") as g:
            g.write(f.read())
        print(f"mirrored to {ws} (sha256={sha256(ws)})")


if __name__ == "__main__":
    main()
