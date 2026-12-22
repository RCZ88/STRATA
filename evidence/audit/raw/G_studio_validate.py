#!/usr/bin/env python3
# G4 audit helper: run the STUDIO validate (storage.error_overview(), the
# data source behind the runbook "validate" step - studio/runbook.py:1065
# _check_validate / studio/storage/library.py:121 error_overview) against
# the only studio workspace present on this disk (a COPY of
# /tmp/my-project/work/round3/studio_ws - the original is never touched).
import sys, json
from pathlib import Path

sys.path.insert(0, "/home/z/my-project/designbridge")
from studio.storage import StudioStorage

WS = "/tmp/studio_ws_G_audit"
st = StudioStorage(Path(WS))

print("=== studio validate (error_overview) ===")
ov = st.error_overview()
print(json.dumps(ov, indent=1))

print()
print("=== full project inventory (get_bootstrap_state) ===")
boot = st.get_bootstrap_state()
projs = boot.get("projects") or {}
print("total projects:", len(projs))
for pid, p in sorted(projs.items(), key=lambda kv: kv[1].get("name", "")):
    head = None
    hid = p.get("headCommitId")
    for c in (p.get("commits") or []):
        if hid and c.get("id") == hid:
            head = c
            break
        head = head or c
    print("asset=%s | folder=%s | track=%s | head=%s | status=%s | errors=%s | tag=%s" % (
        p.get("name"), p.get("folder"), p.get("track"),
        (head or {}).get("id", "?"), (head or {}).get("status", "?"),
        (head or {}).get("errors", 0), (head or {}).get("tag", "")))

print()
print("=== six tree heads lookup (the canon tree/titan structures) ===")
SIX = ["tree_sluice_cedar_xl", "tree_spire_cypress_xl", "tree_cinder_banyan_xl",
       "tree_abyssal_mangrove_xl", "tree_conduit_strangler_xl", "tree_rift_helix_banyan_xl"]
names = {p.get("name"): p for p in projs.values()}
for s in SIX:
    p = names.get(s)
    print(s, "->", "IN STORE folder=%s track=%s" % (p.get("folder"), p.get("track")) if p else "NOT IN THIS STUDIO WORKSPACE")

print()
print("=== exports on disk for the six tree heads (audit_assets/zip247) ===")
import os, glob
for s in SIX:
    hits = sorted(glob.glob(f"/home/z/my-project/audit_assets/zip*/{s}/*.structure.json"))
    print(s, "->", [h.replace("/home/z/my-project/audit_assets/", "") for h in hits] or "NO EXPORT on disk")
