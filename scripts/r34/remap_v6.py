#!/usr/bin/env python3
"""R34 MONOLITH RIG v6.0 - remap the authored strata.src.rcss from the
LAMPWORK v2 palette literals to the v6 Monolith palette (deterministic
1:1 token mapping, no judgment calls inside rules), then splice the v6
component layer in before the frozen R32 settings-overflow section.

The R32 section (from its banner comment to EOF) is copied byte-identical.
"""
import re
import sys

SRC = 'src/main/resources/rmlui_prod/src/strata.src.rcss'
V6_LAYER = 'scripts/r34/v6_layer.rcss'
R32_BANNER = '/* ------------------------------------------------------------------ settings overflow law (R32)'

# old (v2 LAMPWORK) -> new (v6 MONOLITH). RGBA tuples keep their alpha.
RGBA_MAP = {
    (242, 213, 154): (242, 208, 139),   # v2 lamp amber -> v6 pale gold #F2D08B
    (255, 233, 189): (242, 208, 139),   # v2 amber-hi   -> v6 pale gold
    (199, 154, 75): (212, 166, 86),     # v2 brass      -> v6 brushed brass #D4A656
    (102, 240, 255): (28, 232, 255),    # v2 cyan       -> v6 abyssal cyan #1CE8FF
    (224, 104, 90): (217, 72, 59),      # v2 crit       -> v6 oxide crimson #D9483B
    (183, 122, 234): (217, 189, 255),   # v2 gloom      -> v6 dark-tertiary #D9BDFF
    (220, 216, 204): (234, 230, 223),   # v2 bone       -> v6 ceramic white #EAE6DF
    (157, 176, 122): (28, 232, 255),    # v2 ok green   -> v6 cyan (live telemetry)
    (145, 142, 133): (154, 161, 168),   # v2 ink-dim tone -> muted meta
    (109, 106, 99): (98, 104, 113),     # v2 ink-faint  -> #626871
    (16, 20, 26): (17, 20, 24),         # v2 surf tone  -> #111418
    (21, 26, 33): (25, 28, 32),         # v2 raise      -> #191C20
}
HEX_MAP = {
    '#c79a4b': '#d4a656',   # brass -> brushed brass
    '#f2d59a': '#f2d08b',   # lamp amber -> pale gold
    '#ffe9bd': '#f2d08b',
    '#66f0ff': '#1ce8ff',
    '#e0685a': '#d9483b',
    '#b77aea': '#d9bdff',
    '#dcd8cc': '#eae6df',
    '#918e85': '#9aa1a8',
    '#6d6a63': '#626871',
    '#8a877e': '#858c94',
    '#ffb830': '#ff6a1a',   # warn -> furnace orange
    '#a5392f': '#d9483b',
    '#77906a': '#d4a656',
    '#a8a397': '#1ce8ff',
    '#8e2f28': '#d9483b',
    '#10141a': '#111418',
    '#151a21': '#191c20',
    '#57705d': '#4d8a74',
}


RGBA_LEGACY = {(147, 166, 176): (154, 161, 168), (255, 180, 84): (242, 208, 139), (57, 211, 197): (28, 232, 255), (236, 228, 211): (234, 230, 223), (201, 163, 90): (212, 166, 86), (255, 95, 82): (217, 72, 59), (255, 217, 160): (242, 208, 139), (91, 111, 124): (154, 161, 168), (74, 90, 100): (98, 104, 113), (19, 29, 37): (17, 20, 24), (26, 39, 49): (17, 20, 24), (14, 21, 27): (17, 20, 24), (10, 15, 20): (17, 20, 24), (11, 13, 16): (11, 13, 16)}

def remap(text):
    def rgba_sub(m):
        r, g, b = int(m.group(1)), int(m.group(2)), int(m.group(3))
        a = m.group(4)
        key = (r, g, b)
        rgb = RGBA_MAP.get(key) or RGBA_LEGACY.get(key)
        if rgb is not None:
            nr, ng, nb = rgb
            return 'rgba(%d, %d, %d, %s)' % (nr, ng, nb, a)
        return m.group(0)

    text = re.sub(r'rgba\((\d+),\s*(\d+),\s*(\d+),\s*([0-9.]+)\)', rgba_sub, text)

    def hex_sub(m):
        h = m.group(1).lower()
        suffix = m.group(2) or ''
        if h in HEX_MAP:
            return HEX_MAP[h] + suffix
        return m.group(0)

    text = re.sub(r'#([0-9a-fA-F]{6})(([0-9a-fA-F]{2})?)\b', hex_sub, text)
    return text


def main():
    text = open(SRC).read()
    # 1. remap colors everywhere EXCEPT inside the frozen R32 section
    i = text.find(R32_BANNER)
    assert i > 0, 'R32 banner not found'
    head, r32 = text[:i], text[i:]
    head = remap(head)
    # 2. header comment: note the v6 law
    head = head.replace(
        'STRATA - FIELD SURVEY // LIVING GRID - RmlUi component kit (source form)',
        'STRATA - MONOLITH RIG UI v6.0 - RmlUi component kit (source form)', 1)
    # 3. splice the v6 layer before the R32 section
    layer = open(V6_LAYER).read()
    if 'v6 layer (R34)' not in head:
        head = head + layer
    open(SRC, 'w').write(head + r32)
    print('v6 remap done: head=%d bytes, r32 frozen=%d bytes' % (len(head), len(r32)))


if __name__ == '__main__':
    main()
