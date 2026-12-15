#!/usr/bin/env python3
"""ROUND 12: compose the bossdoc captures into readable sheets.

One sheet per 4 bosses: rows = bosses, cols = views (front/side/rear/tq/
gameplay/front_close/tq_close/pose2), thumbs 320x180. Output under
scripts/round12/out/boss_sheets/.
"""
import os
import sys
from PIL import Image

SRC = "/home/z/my-project/blockforge/glgate/bossdoc"
OUT = "/home/z/my-project/scripts/round12/out/boss_sheets"
VIEWS = ["front", "side", "rear", "tq", "gameplay", "front_close", "tq_close", "pose2"]
BOSSES = ["bramble_sentinel", "valkor_iron_colossus", "ophir", "solis_zero",
          "kiln_warden", "furnace_foreman_k9", "bathysphere_warden", "twin_relay_wardens"]
TW, TH = 320, 180
PAD = 26  # label strip height


def boss_row(boss):
    row = Image.new("RGB", (TW * len(VIEWS), TH + PAD), (24, 24, 28))
    from PIL import ImageDraw
    d = ImageDraw.Draw(row)
    d.text((6, 6), boss, fill=(255, 220, 120))
    for i, v in enumerate(VIEWS):
        p = os.path.join(SRC, f"bossdoc_{boss}_{v}.png")
        if os.path.exists(p):
            im = Image.open(p).resize((TW, TH), Image.LANCZOS)
            row.paste(im, (i * TW, PAD))
        d.text((i * TW + 6, PAD + 2), v, fill=(150, 150, 160))
    return row


def sheet(name, bosses, tag):
    rows = [boss_row(b) for b in bosses]
    W = rows[0].width
    H = sum(r.height for r in rows)
    img = Image.new("RGB", (W, H), (12, 12, 14))
    y = 0
    for r in rows:
        img.paste(r, (0, y))
        y += r.height
    path = os.path.join(OUT, name)
    img.save(path)
    print("wrote", path, img.size)


if __name__ == "__main__":
    os.makedirs(OUT, exist_ok=True)
    tag = sys.argv[1] if len(sys.argv) > 1 else "before"
    sheet(f"R12_boss_sheet_A_{tag}.png", BOSSES[:4], tag)
    sheet(f"R12_boss_sheet_B_{tag}.png", BOSSES[4:], tag)
