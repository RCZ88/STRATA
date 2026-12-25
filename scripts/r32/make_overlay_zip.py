#!/usr/bin/env python3
"""R32: builds the drop-in overlay ZIP (all changed + all new files).

The delivery contract (user): the ZIP must contain EVERY file change and
every new file so it can be extracted over an existing install as a
drop-in replacement. User-owned files (settings.json, gpu_prefs.json,
controls.json, saves, strata.db) are deliberately NOT included.

Usage: python3 scripts/r32/make_overlay_zip.py [out.zip]
Default out: download/STRATA_R32_OVERLAY.zip (repo-relative) and mirrors
to ../../download/ (the workspace-visible copy).
"""
import hashlib
import os
import sys
import zipfile

ROOT = os.path.abspath(os.path.join(os.path.dirname(__file__), "..", ".."))

CHANGED = [
    # Java
    "src/main/java/bf/gfx/Atlas.java",
    "src/main/java/bf/gfx/Renderer.java",
    "src/main/java/bf/gfx/Settings.java",
    "src/main/java/bf/gfx/VertexFormat.java",
    "src/main/java/bf/world/Mesher.java",
    "src/main/java/bf/world/SurfaceNets.java",
    "src/main/java/bf/water/WaveField.java",
    "src/main/java/bf/ui/rml/RmlUi.java",
    "src/main/java/bf/debug/HeadlessTest.java",
    "src/main/java/bf/debug/R28Checks.java",
    "src/main/java/bf/debug/BenchMode.java",
    "src/main/java/bf/debug/GLGate.java",
    # shaders (Shadow Shader Law: sources of truth)
    "src/main/resources/shaders/water.vert",
    "src/main/resources/shaders/water.frag",
    # RmlUi production kit
    "src/main/resources/rmlui_prod/settings.rml",
    "src/main/resources/rmlui_prod/inventory.rml",
    "src/main/resources/rmlui_prod/character.rml",
    "src/main/resources/rmlui_prod/crafting.rml",
    "src/main/resources/rmlui_prod/armor.rml",
    "src/main/resources/rmlui_prod/codex.rml",
    "src/main/resources/rmlui_prod/ghost.rml",
    "src/main/resources/rmlui_prod/strata.rcss",
    "src/main/resources/rmlui_prod/MANIFEST.txt",
    "src/main/resources/rmlui_prod/src/strata.src.rcss",
]

NEW = [
    "src/main/java/bf/water/WaterEligibility.java",
    "src/main/java/bf/debug/R32WaterChecks.java",
    "src/main/java/bf/debug/R32IconChecks.java",
    "src/main/java/bf/debug/BenchCsvWriter.java",
    "src/main/java/bf/perf/PerfEvents.java",
    "src/main/java/bf/gfx/GlTimerRing.java",
    "src/main/java/bf/gfx/GlDebugHook.java",
    "src/main/resources/rmlui_prod/tex/items/_missing.png",
    "docs/R32_ROOT_CAUSE_TABLE.md",
    "docs/R32_README_INSTALL.md",
    "docs/R32_CONTINUATION_PLAN.md",
    "scripts/r32/make_overlay_zip.py",
]


def sha256(path):
    h = hashlib.sha256()
    with open(path, "rb") as f:
        for chunk in iter(lambda: f.read(1 << 20), b""):
            h.update(chunk)
    return h.hexdigest()


def collect_evidence():
    """Gate logs + the fresh gate captures, copied in as evidence/."""
    ev = []
    for log in ("/tmp/glgate_720.log", "/tmp/glgate_1080.log", "/tmp/glgate_800.log",
                "/tmp/glgate_rmlui_720.log", "/tmp/glgate_rmlui_800.log"):
        if os.path.exists(log):
            ev.append((log, "evidence/" + os.path.basename(log)))
    for sub, arcsub in (("glgate", "glgate"), ("glgate/rmlui", "glgate_rmlui")):
        base = os.path.join(ROOT, sub)
        if os.path.isdir(base):
            for name in sorted(os.listdir(base)):
                p = os.path.join(base, name)
                if name.endswith(".png"):
                    ev.append((p, "evidence/" + arcsub + "/" + name))
    return ev


def main():
    out = sys.argv[1] if len(sys.argv) > 1 else os.path.join(ROOT, "download", "STRATA_R32_OVERLAY.zip")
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
        manifest.append("STRATA R32 OVERLAY MANIFEST")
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
        z.writestr("MANIFEST_R32.txt", "\n".join(manifest) + "\n")

    size = os.path.getsize(out)
    with zipfile.ZipFile(out) as z:
        n = len(z.namelist())
        bad = z.testzip()
    print(f"OK {out} ({n} entries, {size} bytes, integrity={'CLEAN' if bad is None else 'CORRUPT: ' + str(bad)})")
    print(f"sha256={sha256(out)}")
    # mirror to the workspace-visible download dir
    ws = os.path.abspath(os.path.join(ROOT, "..", "download", os.path.basename(out)))
    if os.path.abspath(ws) != os.path.abspath(out):
        os.makedirs(os.path.dirname(ws), exist_ok=True)
        with open(out, "rb") as f, open(ws, "wb") as g:
            g.write(f.read())
        print(f"mirrored to {ws} (sha256={sha256(ws)})")


if __name__ == "__main__":
    main()
