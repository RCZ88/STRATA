#!/usr/bin/env python3
"""R34: apply the v6 palette remap to every rmlui_prod document (inline
style colors), the same deterministic mapping as remap_v6.py uses for the
theme source. Binding attributes, ids, data-* and model paths are
untouched (color literals only)."""
import re
import glob
import os

RGBA_MAP = {
    (242, 213, 154): (242, 208, 139),
    (255, 233, 189): (242, 208, 139),
    (199, 154, 75): (212, 166, 86),
    (102, 240, 255): (28, 232, 255),
    (224, 104, 90): (217, 72, 59),
    (183, 122, 234): (217, 189, 255),
    (220, 216, 204): (234, 230, 223),
    (157, 176, 122): (28, 232, 255),
    (16, 20, 26): (17, 20, 24),
    (21, 26, 33): (25, 28, 32),
}
HEX_MAP = {
    '#93a6b0': '#9aa1a8',
    '#ffb454': '#f2d08b',
    '#39d3c5': '#1ce8ff',
    '#ece4d3': '#eae6df',
    '#c9a35a': '#d4a656',
    '#e0685a': '#d9483b',
    '#ff5f52': '#d9483b',
    '#ffd9a0': '#f2d08b',
    '#5b6f7c': '#9aa1a8',
    '#4a5a64': '#626871',
    '#131d25': '#111418',
    '#1a2731': '#111418',
}

RGBA_RE = re.compile(r'rgba\((\d+),\s*(\d+),\s*(\d+),\s*([0-9.]+)\)')
HEX_RE = re.compile(r'#([0-9a-fA-F]{6})(([0-9a-fA-F]{2})?)\b')


RGBA_LEGACY = {(147, 166, 176): (154, 161, 168), (255, 180, 84): (242, 208, 139), (57, 211, 197): (28, 232, 255), (236, 228, 211): (234, 230, 223), (201, 163, 90): (212, 166, 86), (255, 95, 82): (217, 72, 59), (255, 217, 160): (242, 208, 139), (91, 111, 124): (154, 161, 168), (74, 90, 100): (98, 104, 113), (19, 29, 37): (17, 20, 24), (26, 39, 49): (17, 20, 24), (14, 21, 27): (17, 20, 24), (10, 15, 20): (17, 20, 24), (11, 13, 16): (11, 13, 16)}

def remap(text):
    def rgba_sub(m):
        key = (int(m.group(1)), int(m.group(2)), int(m.group(3)))
        rgb = RGBA_MAP.get(key) or RGBA_LEGACY.get(key)
        if rgb is not None:
            return 'rgba(%d, %d, %d, %s)' % (rgb[0], rgb[1], rgb[2], m.group(4))
        return m.group(0)

    def hex_sub(m):
        core = '#' + m.group(1).lower()
        suffix = m.group(2) or ''
        repl = HEX_MAP.get(core)
        if repl is not None:
            return repl + suffix
        return m.group(0)

    text = RGBA_RE.sub(rgba_sub, text)
    text = HEX_RE.sub(hex_sub, text)
    return text


def main():
    n = 0
    for p in sorted(glob.glob('src/main/resources/rmlui_prod/*.rml')):
        t = open(p).read()
        r = remap(t)
        if r != t:
            open(p, 'w').write(r)
            n += 1
            print('remapped', os.path.basename(p))
    print('done:', n, 'docs updated')


if __name__ == '__main__':
    main()
