#!/usr/bin/env python3
"""R34: splice the MONOLITH v6 app-shell header ribbon (the six-screen tab
nav + right contextual telemetry) into the eight data-driven overlay docs.
Insertion is right after each doc's shell root div; every existing binding
row below stays untouched. Tabs route REAL nav.* actions (the Screens
switch already maps all six)."""
import re

DOCS = {
    'inventory': dict(tab='FIELD PACK', tel='OVERGROWN SHELF - CARGO MANIFEST'),
    'armor':     dict(tab='RIG &amp; LOADOUT', tel='VANGUARD RIG // A-IX'),
    'crafting':  dict(tab='FORGE &amp; CRAFT', tel='CALIBRATION LATHE // A-IX'),
    'character': dict(tab='CHARACTER', tel='VANGUARD UNIT // A-IX-04'),
    'codex':     dict(tab='CODEX', tel='FIELD ARCHIVE // DISCOVERED'),
    'settings':  dict(tab='SYSTEM', tel='SYSTEM SETTINGS'),
    'controls':  dict(tab='SYSTEM', tel='CONTROLS &amp; RADIALS'),
    'machine':   dict(tab='SYSTEM', tel='MACHINE CALIBRATION'),
}
TABS = [
    ('nav.inventory', 'FIELD PACK'),
    ('nav.armor', 'RIG &amp; LOADOUT'),
    ('nav.crafting', 'FORGE &amp; CRAFT'),
    ('nav.character', 'CHARACTER'),
    ('nav.codex', 'CODEX'),
    ('nav.graphics', 'SYSTEM'),
]


def header_for(doc, meta):
    tabs = []
    for action, label in TABS:
        on = ' v6-tab--on' if label == meta['tab'] else ''
        tabs.append('<button class="v6-tab%s" data-action="%s">%s</button>' % (on, action, label))
    tabline = '\n            '.join(tabs)
    return ('''<!-- v6 app-shell header (R34 MONOLITH RIG): the six-screen tab
                 ribbon + right contextual telemetry. Tabs route the REAL
                 nav.* actions (Screens.java already maps all six). -->
            <div class="v6-header" style="padding: 10dp 20dp 8dp 20dp;">
                <div class="v6-header-nav">
                    <span class="v6-keycap">[Q]</span>
                    %s
                    <span class="v6-keycap">[E]</span>
                </div>
                <span class="v6-header-tel">%s</span>
            </div>''' % (tabline, meta['tel']))


def main():
    import os
    for doc, meta in DOCS.items():
        p = 'src/main/resources/rmlui_prod/%s.rml' % doc
        t = open(p).read()
        if 'v6 app-shell header (R34' in t:
            print('skip (already patched):', doc)
            continue
        # the shell root: the 960dp bounded container div (R29 fix form)
        m = re.search(r'<div style="position: absolute; top: 0; left: 50%;[^"]*">', t)
        if not m:
            # machine/settings variants may differ; fall back to the first
            # div that opens the shell after the body comment block
            m = re.search(r'<body[^>]*>\s*(?:<!--[\s\S]*?-->\s*)?(<div[^>]*>)', t)
            if not m or 'v6' in m.group(1):
                print('SHELL ROOT NOT FOUND:', doc)
                continue
        insert_at = m.end()
        t = t[:insert_at] + '\n            ' + header_for(doc, meta) + t[insert_at:]
        open(p, 'w').write(t)
        print('patched', doc)


if __name__ == '__main__':
    main()
