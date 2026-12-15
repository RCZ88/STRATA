#!/usr/bin/env python3
"""ROUND 4: pixel-diff the post-FIX1 world capture against the round-3
'no key file' baseline (world_nokey_R5.png - pylon block present, pre-fix
code rendered NOTHING). Also against world_withkey_R6.png (block-key deploy
workaround) to show the alias now renders the same structure.
"""
import sys
from PIL import Image

def diff_stats(a_path, b_path, label):
    a = Image.open(a_path).convert("RGB")
    b = Image.open(b_path).convert("RGB")
    assert a.size == b.size, (a.size, b.size)
    pa, pb = a.load(), b.load()
    w, h = a.size
    changed = 0
    minx, miny, maxx, maxy = w, h, -1, -1
    for y in range(0, h, 2):        # 2px stride: enough for a 56x148 structure
        for x in range(0, w, 2):
            if pa[x, y] != pb[x, y]:
                changed += 1
                minx = min(minx, x); maxx = max(maxx, x)
                miny = min(miny, y); maxy = max(maxy, y)
    # scale back (we stepped by 2)
    est = changed * 4
    pct = 100.0 * est / (w * h)
    print(f"{label}: differing pixels ~{est} ({pct:.3f}% of {w}x{h})", end="")
    if maxx >= 0:
        print(f"  bounding box x {minx}..{maxx}  y {miny}..{maxy}  ({maxx-minx+1}x{maxy-miny+1} px)")
    else:
        print("  (no difference)")

if __name__ == "__main__":
    post = sys.argv[1]
    diff_stats(post, "/home/z/my-project/work/round3/evidence/world_nokey_R5.png",
               "post-FIX1 vs R3-nokey-baseline (pre-fix code, same world+layout)")
    diff_stats(post, "/home/z/my-project/work/round3/evidence/world_withkey_R6.png",
               "post-FIX1 vs R3-withkey (block-key deploy workaround)")
