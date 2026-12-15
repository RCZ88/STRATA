#!/usr/bin/env python3
"""R10: dump the cube layout of a boxmodel to identify muzzle/grip ends."""
import json
import sys

BASE = "/home/z/my-project/blockforge/src/main/resources/boxmodels/"


def dump(name: str) -> None:
    d = json.load(open(BASE + name + ".json"))
    print("===", name, "===")
    print("bones:", [(b["name"], b["pivot"]) for b in d.get("bones", [])])
    for b in d.get("bones", []):
        for c in b.get("cubes", []):
            o, s = c["origin"], c["size"]
            print(
                f"{b['name']:16s} z[{o[2]:6.1f}:{o[2]+s[2]:6.1f}] "
                f"y[{o[1]:5.1f}:{o[1]+s[1]:5.1f}] x[{o[0]:5.1f}:{o[0]+s[0]:5.1f}]"
            )
    if "animations" in d:
        print("clips:", list(d["animations"].keys()))


for n in sys.argv[1:] or ["wpn_rim_caster_mk1"]:
    dump(n)
