#!/usr/bin/env python3
# =============================================================================
# STRATA R22 - slice_item_atlas.py
#
# Slices the real-model icon atlas (capture_item_atlas.py output) into
# per-item PNG files keyed by the registry STRING key. The Java production
# host resolves numeric itemId -> key via the authoritative ItemRegistry at
# boot, then packs icon paths into the RmlUi row lists (tex/items/<key>.png).
#
# Every icon is THE REAL 3D-DESIGNED ITEM captured from one angle (the
# capture tool projects the authored boxmodels with the engine's exact
# icon math) - never a placeholder, never a random image.
#
# Inputs : design/rmlui_prod_assets/strata_ui_item_atlas.bin (1024x1024 RGBA)
#          design/rmlui_prod_assets/strata_ui_item_data.hpp  (key -> cell)
# Output : src/main/resources/rmlui_prod/tex/items/<key>.png + manifest.json
# =============================================================================
import json, os, re, struct, sys

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.abspath(os.path.join(HERE, '..', '..'))
ASSETS = os.path.join(ROOT, 'design', 'rmlui_prod_assets')
OUT = os.path.join(ROOT, 'src', 'main', 'resources', 'rmlui_prod', 'tex', 'items')
ATLAS = 2048  # R23 W1: matches the 2048 atlas of the full-registry capture
CELL = 64

from PIL import Image

def load_atlas():
    raw = open(os.path.join(ASSETS, 'strata_ui_item_atlas.bin'), 'rb').read()
    if len(raw) != ATLAS * ATLAS * 4:
        print('[slice] atlas.bin size mismatch: %d' % len(raw)); sys.exit(1)
    return Image.frombytes('RGBA', (ATLAS, ATLAS), raw)

def parse_hpp_entries():
    txt = open(os.path.join(ASSETS, 'strata_ui_item_data.hpp')).read()
    entries = []
    for line in txt.splitlines():
        s = line.strip()
        if not (s.startswith('{"') and s.endswith('},')):
            continue
        inner = s[:-2].lstrip('{')  # strip trailing '},' then '{'
        parts = re.findall(r'"((?:[^"\\]|\\.)*)"|(-?\d+(?:\.\d+)?f?)', inner)
        fields = [a if a else b for a, b in parts]
        if len(fields) < 19:
            continue
        key, name = fields[0], fields[1]
        col, row = int(fields[17]), int(fields[18])
        entries.append((key, name, col, row))
    if not entries:
        print('[slice] failed to parse item entries from hpp'); sys.exit(1)
    return entries

def main():
    atlas = load_atlas()
    entries = parse_hpp_entries()
    os.makedirs(OUT, exist_ok=True)
    manifest = {}
    seen_cells = set()
    for key, name, col, row in entries:
        cell = (col, row)
        if cell in seen_cells:
            continue
        seen_cells.add(cell)
        x, y = col * CELL, row * CELL
        img = atlas.crop((x, y, x + CELL, y + CELL))
        # The capture renders the icon INSIDE the cell with padding already
        # baked by the capture tool (same padding the engine's icon quad
        # sampler uses), so the cell is the icon as-is.
        img.save(os.path.join(OUT, key + '.png'))
        manifest[key] = {'cell': [col, row], 'name': name}
    with open(os.path.join(OUT, 'manifest.json'), 'w') as f:
        json.dump(manifest, f, indent=1)
    print('[slice] wrote %d item icon PNGs + manifest -> %s' % (len(manifest), OUT))

if __name__ == '__main__':
    main()
