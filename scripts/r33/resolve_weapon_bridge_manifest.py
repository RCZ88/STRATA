#!/usr/bin/env python3
"""R33 / W-B RESOLVED - flip the weapon-bridge manifest's ladder + head
import lanes from 'pending-asset' to 'imported'.

The OBJ exports were delivered (114-assets_head_native bundle) and converted
by scripts/r33/import_head_native_assets.py (exact box recovery - geometry,
colours by art precedent / role-mapped palette). The manifest's own fields
keep their shape (models mk1..mk4, declaredClipFallback 8-clip law) so the
battery's structural assertions survive; only the status words and notes
change - and every model key now names a REAL on-disk boxmodel.
"""
import json
import os
import sys

repo = sys.argv[1] if len(sys.argv) > 1 else '.'
path = os.path.join(repo, 'src/main/resources/data/weapon_bridge_manifest.json')
bm_dir = os.path.join(repo, 'src/main/resources/boxmodels')

doc = json.load(open(path))
changed = 0
for lane in doc.get('ladderImports', []):
    assert lane['importStatus'] == 'pending-asset', lane['key']
    for mk, key in lane['models'].items():
        assert os.path.exists(os.path.join(bm_dir, key + '.json')), key
    lane['importStatus'] = 'imported'
    lane['modelStatus'] = 'resolved'
    lane['missingModels'] = []
    lane['assetNote'] = ('R33: the native OBJ export was delivered and converted '
                         '(import_head_native_assets.py, exact box recovery; colours by '
                         'art precedent). Every mk key now names a real boxmodel.')
    changed += 1
for head in doc.get('headImports', []):
    assert head['importStatus'] == 'pending-asset', head['key']
    assert os.path.exists(os.path.join(bm_dir, head['key'] + '.json')), head['key']
    head['importStatus'] = 'imported'
    head['modelStatus'] = 'resolved'
    head['assetNote'] = ('R33: delivered and converted from the native head export '
                         '(import_head_native_assets.py).')
    changed += 1

with open(path, 'w') as f:
    f.write(json.dumps(doc, indent=1) + '\n')
print('MANIFEST UPDATED: %d lanes flipped to imported/resolved' % changed)
