#!/usr/bin/env python3
# G3 audit helper: texture binding cross-reference.
# Channels (per audit brief G3):
#   1 = blocks.json paint fields (only paint:"png" faces carry a PNG stem,
#       BlockRegistry.java:580 "this.png = ... paint.equals(\"png\") ...")
#   2 = boxmodels/materials/*.json sidecars ("texture"/"textureAsset" slots)
#   3 = textures/materials.txt atlas stems (Atlas.java:1192-1196 bakes only
#       stems whose textures/<stem>.png loads)
# Unbound = PNG on disk referenced by NONE of the three.
import json, os, glob, re

R = "/home/z/my-project/blockforge/src/main/resources"
texdir = os.path.join(R, "textures")
disk_pngs = sorted(os.path.basename(p)[:-4] for p in glob.glob(os.path.join(texdir, "*.png")))

# ---- channel 1: blocks.json
ch1 = set()
d = json.load(open(os.path.join(R, "blocks.json")))
for b in d.get("blocks", []):
    for face, f in (b.get("textures") or {}).items():
        if isinstance(f, dict) and f.get("paint") == "png" and f.get("texture"):
            ch1.add(f["texture"])

# ---- channel 2: sidecars
ch2 = set()
side_files = sorted(glob.glob(os.path.join(R, "boxmodels", "materials", "*.json")))
for sf in side_files:
    sd = json.load(open(sf))
    for slot in sd.get("slots", []):
        for k in ("texture", "textureAsset"):
            if slot.get(k):
                ch2.add(slot[k])
        # also allow manifest-level "texture" fields
    for k in ("texture", "textureAsset"):
        if sd.get(k):
            ch2.add(sd[k])

# ---- channel 3: materials.txt
ch3 = set()
for line in open(os.path.join(texdir, "materials.txt")):
    for tok in line.split():
        ch3.add(tok)

disk = set(disk_pngs)
def bound(s):  # bound AND existing on disk
    return {x for x in s if x in disk}

def missing(s):  # referenced but NO png on disk (dangling)
    return {x for x in s if x not in disk}

b1, b2, b3 = bound(ch1), bound(ch2), bound(ch3)
union = b1 | b2 | b3
unbound = sorted(disk - union)

print("PNGs on disk in textures/:", len(disk_pngs))
print("ch1 blocks.json png-paint stems: %d distinct, %d exist on disk, dangling: %s" % (len(ch1), len(b1), sorted(missing(ch1)) or "none"))
print("ch2 sidecar stems: %d distinct (from %d sidecars), %d exist on disk, dangling: %s" % (len(ch2), len(side_files), len(b2), sorted(missing(ch2)) or "none"))
print("ch3 materials.txt stems: %d, %d exist on disk, dangling: %s" % (len(ch3), len(b3), sorted(missing(ch3)) or "none"))
print("union bound (existing on disk):", len(union))
print("UNBOUND PNGs (on disk, referenced by none of the three):", len(unbound))
for u in unbound:
    where = []
    if u in ch1: where.append("ch1")
    if u in ch2: where.append("ch2")
    if u in ch3: where.append("ch3")
    print("  UNBOUND:", u)
print()
print("--- per-PNG binding table ---")
for p in disk_pngs:
    tags = []
    if p in b1: tags.append("blocks.json")
    if p in b2: tags.append("sidecar")
    if p in b3: tags.append("materials.txt")
    print("%s\t%s" % (p, ",".join(tags) if tags else "UNBOUND"))
