#!/usr/bin/env python3
"""ROUND 11 diagnostic composite: Studio-authored geometry vs the final
in-game render, side by side with labels. Left: the compiler's own preview
of the duskcap fern (what the author saw in DesignBridge). Right: the
actual game frame (GLGate, worldgen-stamped carrier, camera 4 m)."""
from PIL import Image, ImageDraw

studio = Image.open('/home/z/my-project/scripts/round11/out/flora_grove_duskcap_fern/flora_grove_duskcap_fern_preview.png').convert('RGB')
game = Image.open('/home/z/my-project/blockforge/glgate/glgate_flora_fern.png').convert('RGB')

# crop the game frame around the plant (bottom-center band, full-res)
W, H = game.size
crop = game.crop((440, 400, 960, 780))

LH = 46
sw, sh = studio.size
cw, ch = crop.size
H2 = max(sh, ch) + LH
W2 = sw + cw + 40
canvas = Image.new('RGB', (W2, H2), (24, 26, 30))
d = ImageDraw.Draw(canvas)
canvas.paste(studio, (0, LH))
canvas.paste(crop, (sw + 40, LH))
d.rectangle([0, 0, W2, LH - 1], fill=(36, 40, 46))
d.text((10, 14), 'STUDIO-AUTHORED  (florabridge build, the author\'s preview of flora_grove_duskcap_fern)', fill=(230, 230, 230))
d.text((sw + 50, 14), 'IN-GAME RENDER  (GLGate, worldgen-stamped carrier @ (12,66,17), camera 4 m)', fill=(230, 230, 230))
out = '/home/z/my-project/scripts/round11/out/evidence/flora_studio_vs_ingame.png'
canvas.save(out)
print('wrote', out, canvas.size)
