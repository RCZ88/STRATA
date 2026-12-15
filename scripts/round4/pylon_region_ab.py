#!/usr/bin/env python3
"""ROUND 4: compare the pylon's screen region (established by round 3's
R5->R6 diff: x 513-569, y 276-424) across:
  R5  = pre-fix code, no block-key file  (pylon INVISIBLE - round 3 proof)
  R6  = pre-fix code, block-key deployed (pylon visible - deploy workaround)
  NEW = post-FIX1 code, no block-key file (pylon must be visible via alias)
Also scans the full frame of NEW for the thin vertical rusty/dark structure.
"""
from PIL import Image

R5 = "/home/z/my-project/work/round3/evidence/world_nokey_R5.png"
R6 = "/home/z/my-project/work/round3/evidence/world_withkey_R6.png"
NEW = "/home/z/my-project/work/round3/glgate_diff/glgate/glgate_00_world.png"
REGION = (500, 260, 580, 440)  # x0,y0,x1,y1 - generous around 513-569/276-424

def region_stats(path, label):
    im = Image.open(path).convert("RGB")
    crop = im.crop(REGION)
    px = crop.load()
    w, h = crop.size
    # classify pixels
    dark = 0; rusty = 0; total = w * h
    for y in range(h):
        for x in range(w):
            r, g, b = px[x, y]
            if r < 90 and g < 90 and b < 90:
                dark += 1
            # rusted_iron / mast hue: reddish-brown, r>g>b
            elif r > 60 and r > b + 15 and g > b and r > g and r - b > 20 and r < 190:
                rusty += 1
    print(f"{label}: region {REGION}  dark={dark} ({100*dark/total:.1f}%)  rusty={rusty} ({100*rusty/total:.1f}%)")
    crop.save(f"/home/z/my-project/work/round4/region_{label}.png")
    return dark, rusty

d5, r5 = region_stats(R5, "R5_before_nofile")
d6, r6 = region_stats(R6, "R6_before_withfile")
dn, rn = region_stats(NEW, "NEW_after_fix1")

print()
print("== interpretation ==")
print(f"dark:  R5={d5}  R6={d6}  NEW={dn}   -> NEW {'LOOKS LIKE R6 (structure present)' if abs(dn-d6) < abs(dn-d5) else 'looks like R5 (empty)'}")
print(f"rusty: R5={r5}  R6={r6}  NEW={rn}")

# full-frame thin-vertical-structure scan on NEW (mast hunt, whole frame)
im = Image.open(NEW).convert("RGB")
px = im.load()
W, H = im.size
print()
print(f"== full-frame mast scan on NEW ({W}x{H}): columns with >=40px dark/rusty runs ==")
best = []
for x in range(0, W, 1):
    col = [px[x, y] for y in range(0, H)]
    run = 0; start = None; runs = []
    for y, c in enumerate(col):
        r, g, b = c
        if (r < 100 and g < 100 and b < 100) or (r > 60 and r > b + 15 and r > g):
            if start is None:
                start = y
            run += 1
        else:
            if start is not None and run >= 60:
                runs.append((start, start + run))
            start, run = None, 0
    if start is not None and run >= 60:
        runs.append((start, start + run))
    if runs:
        seg = max(runs, key=lambda s: s[1] - s[0])
        best.append((x, seg))
groups = []
for x, seg in best:
    if groups and x - groups[-1][1] <= 2:
        groups[-1] = (groups[-1][0], x, min(groups[-1][2], seg[0]), max(groups[-1][3], seg[1]))
    else:
        groups.append((x, x, seg[0], seg[1]))
for gx0, gx1, gy0, gy1 in groups:
    width = gx1 - gx0 + 1
    if 4 <= width <= 40:
        mid = (gx0 + gx1) // 2
        my = (gy0 + gy1) // 2
        r, g, b = px[mid, my]
        print(f"  candidate: x {gx0}..{gx1} (w={width})  y {gy0}..{gy1} (h={gy1-gy0+1})  mid-color=({r},{g},{b})")
