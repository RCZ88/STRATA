#!/usr/bin/env python3
"""ENG-T2: point the four tree-canopy strata.materials.v1 sidecars at their
blocks.json dedicated *_surface textures (the design side's stated repoint).

State: forward (needles). Use --back to flip to the historical timber-era
bindings for BEFORE evidence captures."""
import json, sys

STEMS = {
    "cedar_canopy_plate": ("cut_timber_deck", "cedar_canopy_plate_surface"),
    "bramble_vine":       ("oxidized_fiber",  "bramble_vine_surface"),
    "cloud_moss":         ("lush_moss_turf",  "cloud_moss_surface"),
    "abyssal_kelp":       ("abyssal_chitin",  "abyssal_kelp_surface"),
}

back = "--back" in sys.argv
for stem, (old, new) in STEMS.items():
    p = f"src/main/resources/boxmodels/materials/{stem}.json"
    d = json.load(open(p))
    src = new if back else old
    dst = old if back else new
    for slot in d["slots"]:
        if slot["texture"] == src:
            slot["texture"] = dst
            slot["textureAsset"] = dst
            print(f"{stem}: {src} -> {dst}")
    json.dump(d, open(p, "w"), indent=2)
    open(p, "a").write("\n")
