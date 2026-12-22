#!/usr/bin/env python3
# AUDITOR E (STRATA R23 ROUND 3) - E3 icon key cross-check.
#
# Simulates EXACTLY what the runtime resolver does (read-only, static):
#   * RmlUi.buildIconIndex  (src/main/java/bf/ui/rml/RmlUi.java:430-443):
#       for id 0..60000: def = ItemRegistry.get().def(id);  <-- ItemRegistry.def()
#       is defs.get(id) (bf/game/ItemRegistry.java:345-347). defs holds ONLY
#       items.json items (id 1100+, tool ids for tool keys - ItemRegistry.java:175-186),
#       armor pieces (ArmorRegistry.registerArmor -> registerRuntime, ids 3000+),
#       weapons (registerStrataWeapons, ids 5000+), eggs (EggRegistry.registerEggs).
#       BLOCK ids (<1000) are NEVER in defs (Screens.java:539-543 comment admits
#       "planks etc. are not in ItemRegistry.def").
#       Then: iconFileExists(key) -> staged PNG at classpath /rmlui_prod/tex/items/<key>.png
#       (RmlUi.java:445-452). If yes -> iconPathByItemId[id] = "tex/items/<key>.png".
#   * Codex (guide.json) cards: Screens.java:1124-1126 put icon=GuideData.iconId(e.icon);
#       GuideData.iconId (bf/ui/GuideData.java:114-126) = ItemRegistry.resolve(key)
#       (idsByKey, else Tools.idOfKey, else BlockRegistry.id) -> then RmlUi
#       pushCodexRows (RmlUi.java:786-793) -> iconPath(id); resolved only when the
#       id is in iconPathByItemId.
#   * Codex mobs: Screens.java:1138-1141 ask "egg_" + title(lower, ' '->'_').
#   * Inventory slots: Screens.java:526 m.put("icon", st.itemId) (itemId can be a
#       BLOCK id for mined stacks) -> RmlUi.pushRowsGeneric (RmlUi.java:741-749)
#       -> iconPath(id).
#
# Output: E3_key_table.txt (three columns + verdicts + totals).
import json, os, re, sys

ROOT = '/home/z/my-project/blockforge'
RES = os.path.join(ROOT, 'src/main/resources')
ITEMS_DIR = os.path.join(RES, 'rmlui_prod/tex/items')

staged = {f[:-4] for f in os.listdir(ITEMS_DIR) if f.endswith('.png')}

items_json = json.load(open(os.path.join(RES, 'items.json')))['items']
item_keys = [i['key'] for i in items_json]
blocks_json = json.load(open(os.path.join(RES, 'blocks.json')))['blocks']
block_keys = [b['key'] for b in blocks_json]
block_ids = {b['key']: b['id'] for b in blocks_json}
weapons_json = json.load(open(os.path.join(RES, 'weapons.json')))['weapons']
weapon_keys = [w['key'] for w in weapons_json]

# armor SHIPPED list (ArmorRegistry.java:24-88) - only keys matching
# ^armor_(.+)_mk[123]_(head|chest|legs|boots)$ register (ArmorRegistry.java:168-193)
ar_src = open(os.path.join(ROOT, 'src/main/java/bf/game/ArmorRegistry.java')).read()
shipped = re.findall(r'"(armor_[a-z0-9_]+)"',
                     re.search(r'SHIPPED = new String\[\]\{(.*?)\};', ar_src, re.S).group(1))
armor_pat = re.compile(r'^armor_(.+)_mk([123])_(head|chest|legs|boots)$')
armor_keys = [k for k in shipped if armor_pat.match(k)]
armor_excluded = [k for k in shipped if not armor_pat.match(k)]

# tools: items.json keys that are Tools keys get Tool ids (1000+) but stay in defs
# (ItemRegistry.java:175-182) - all items.json keys are in defs either way.

# eggs (EggRegistry.java:38-55, 57-82; MobManager.bossIds; TemplateManager builtin)
mob_src = open(os.path.join(ROOT, 'src/main/java/bf/entity/Mob.java')).read()
kinds = re.findall(r'^\s*([A-Z][A-Z_0-9]+)\s*[,\(]',
                   re.search(r'enum Kind\s*\{(.*?)\n   \}', mob_src, re.S).group(1), re.M)
mob_egg_keys = ['egg_mob_' + k.lower() for k in kinds if k != 'HUSK_KING']
mm_src = open(os.path.join(ROOT, 'src/main/java/bf/entity/MobManager.java')).read()
bosses = re.findall(r'"([a-z0-9_]+)"',
                    re.search(r'bossIds\(\)\s*\{(.*?)\n   \}', mm_src, re.S).group(1))
boss_egg_keys = ['egg_boss_' + b for b in bosses]
landmarks = re.findall(r'"([a-z0-9_]+)"',
    re.search(r'LANDMARK_KEYS = new String\[\]\{(.*?)\};', ar_src if False else
              open(os.path.join(ROOT, 'src/main/java/bf/game/EggRegistry.java')).read(), re.S).group(1))
templates = [f[:-5] for f in os.listdir(os.path.join(RES, 'templates')) if f.endswith('.json')]
struct_egg_keys = ['egg_structure_' + k for k in landmarks + templates]
egg_keys = mob_egg_keys + boss_egg_keys + struct_egg_keys

# defs simulation = keys registered into ItemRegistry.defs (RmlUi asks ONLY these)
defs = set(item_keys) | set(armor_keys) | set(weapon_keys) | set(egg_keys)

def resolves(key):
    """RmlUi icon resolution: id must come from ItemRegistry.defs AND PNG staged."""
    return key in defs and key in staged

# guide.json codex icon keys (cards) + mob titles
guide = json.load(open(os.path.join(RES, 'guide.json')))
guide_card_icons = []
guide_mobs = []
for t in guide['topics']:
    for e in t.get('entries', []):
        if 'icon' in e and isinstance(e['icon'], str):
            guide_card_icons.append((t['id'], e.get('title', '?'), e['icon']))
        if 'mob' in e:
            mob = e['mob'] if isinstance(e['mob'], dict) else {}
            guide_mobs.append((t['id'], mob.get('name', e.get('name', '?')), mob.get('tag', e.get('tag', ''))))

rows = []
def add(sec, key, note=''):
    rows.append((sec, key, key in staged, resolves(key), note))

# 1) items.json
for k in item_keys:
    add('items.json', k)
# 2) blocks.json
for k in block_keys:
    if k == 'air':
        continue
    add('blocks.json', k, 'BLOCK id %d - never in ItemRegistry.defs' % block_ids.get(k, -1))
# 3) armor (registered pieces)
for k in armor_keys:
    add('armor (ArmorRegistry SHIPPED, pattern-registered)', k)
for k in armor_excluded:
    add('armor (SHIPPED but NOT pattern-registered -> never in defs)', k, 'no runtime item id')
# 4) weapons.json
for k in weapon_keys:
    add('weapons.json', k, 'registered id 5000+ (defs) but no PNG captured')
# 5) eggs (registered CONSUMABLE defs)
for k in egg_keys:
    add('egg defs (EggRegistry)', k, 'no PNG captured')

# 6) guide/codex cards under the EXACT asked key
for topic, title, ic in guide_card_icons:
    if ic in ('', 'none'):
        continue
    ik = ic.strip().lower()
    in_defs = ik in defs
    note = []
    if in_defs and ik in staged:
        pass
    elif in_defs:
        note.append('in defs but NO staged PNG')
    elif ik in block_keys:
        note.append('guide key is a BLOCK -> iconId<1000 -> iconPath "" -> EMPTY <img>')
    else:
        note.append('key matches NO registry (iconId=0)')
    add('guide.json codex card (topic %s: %s)' % (topic, title), ik, '; '.join(note))

# 7) guide mobs: resolver asks "egg_" + title with spaces->underscores (Screens.java:1140)
for topic, name, tag in guide_mobs:
    asked = 'egg_' + name.strip().lower().replace(' ', '_').replace("'", "")
    registered = asked in defs
    reg_full = None
    for cand in mob_egg_keys + boss_egg_keys:
        if cand.endswith(asked[len('egg_'):]):
            reg_full = cand
            break
    note = 'asked key %r %s; registered egg key is %r -> badge fallback (hasIcon=0)' % (
        asked, 'NOT registered' if not registered else 'registered', reg_full)
    add('guide.json mob card (topic %s: %s)' % (topic, name), asked, note)

# ---------------- write table ----------------
out = open(os.path.join(ROOT, 'evidence/audit/raw/E3_key_table.txt'), 'w')
out.write('E3 ICON KEY CROSS-CHECK - auditor E, STRATA R23 ROUND3 (read-only)\n')
out.write('staged?      = PNG exists at src/main/resources/rmlui_prod/tex/items/<key>.png (%d PNGs on disk)\n' % len(staged))
out.write('resolves?    = key lands in ItemRegistry.defs (RmlUi.buildIconIndex RmlUi.java:430-443) AND staged\n')
out.write('             = non-empty iconPath() at runtime -> the only icons the RmlUi host can ever show\n')
out.write('format: [section] key | staged? | resolves-at-runtime? | note\n\n')
for sec, key, st, rs, note in rows:
    out.write('[%s] %s | staged=%s | resolves=%s | %s\n' % (sec, key, 'YES' if st else 'NO', 'YES' if rs else 'NO', note))
out.write('\n==== TOTALS ====\n')
uniq = {}
for sec, key, st, rs, note in rows:
    uniq.setdefault(key, [st, rs])
total = len(uniq)
staged_n = sum(1 for v in uniq.values() if v[0])
resolved_n = sum(1 for v in uniq.values() if v[1])
staged_not_resolved = [k for k, v in sorted(uniq.items()) if v[0] and not v[1]]
resolved_all = [k for k, v in sorted(uniq.items()) if v[1]]
not_staged_not_resolved = [k for k, v in sorted(uniq.items()) if not v[0] and not v[1]]
out.write('unique keys checked: %d\n' % total)
out.write('staged PNGs: %d\n' % len(staged))
out.write('keys staged: %d\n' % staged_n)
out.write('keys that RESOLVE at runtime (non-empty iconPath): %d\n' % resolved_n)
out.write('keys staged but NEVER resolve (dead weight): %d\n' % len(staged_not_resolved))
out.write('keys not staged and not resolved: %d\n' % len(not_staged_not_resolved))
out.write('\n-- resolves (%d) --\n%s\n' % (len(resolved_all), ', '.join(resolved_all)))
out.write('\n-- staged but NEVER resolve (%d): ALL blocks.json keys --\n' % len(staged_not_resolved))
out.write(', '.join(staged_not_resolved) + '\n')
out.write('\n-- not staged, never resolve (%d): weapons + eggs --\n' % len(not_staged_not_resolved))
out.write(', '.join(not_staged_not_resolved) + '\n')
out.write('\n-- armor SHIPPED-but-unregistered: %s\n' % ', '.join(armor_excluded))
out.close()

# console digest
print('unique keys:', total, '| staged:', staged_n, '| resolve:', resolved_n,
      '| staged-but-dead:', len(staged_not_resolved), '| never-anywhere:', len(not_staged_not_resolved))
print('resolve list (%d):' % len(resolved_all))
print(' items :', [k for k in resolved_all if k in item_keys])
print(' armor :', [k for k in resolved_all if k.startswith('armor')])
print('others :', [k for k in resolved_all if k not in item_keys and not k.startswith('armor')])
print('worst mismatches (guide/codex):')
for sec, key, st, rs, note in rows:
    if sec.startswith('guide') and not rs:
        print('  %-38s staged=%s resolves=%s %s' % (key, st, rs, note))
