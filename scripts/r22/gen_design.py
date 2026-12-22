#!/usr/bin/env python3
# =============================================================================
# STRATA R22 - gen_design.py
#
# The FIELD SURVEY // LIVING GRID design pipeline for the RmlUi production UI.
#
#  1. TOKENS: design/rmlui_design/00_design_system/tokens.css is the single
#     source of truth. RCSS has no CSS custom properties, so every var(--x)
#     reference in the authored .src.rcss is flattened to its literal value
#     here (the flattener also strips unsupported-at-runtime syntax).
#  2. TEXTURES: the signature chamfered panel nine-patches, survey brackets,
#     focus rings and hairline tiles are generated from the SAME token colors
#     (PIL), into src/main/resources/rmlui_prod/tex/. grain/grid/hazard are
#     copied from the delivered design assets.
#
# Run: python3 scripts/r22/gen_design.py
# =============================================================================
import os
import re
import shutil

HERE = os.path.dirname(os.path.abspath(__file__))
ROOT = os.path.abspath(os.path.join(HERE, '..', '..'))
DESIGN = os.path.join(ROOT, 'design', 'rmlui_design', '00_design_system')
SRC = os.path.join(ROOT, 'src', 'main', 'resources', 'rmlui_prod')
TEX = os.path.join(SRC, 'tex')

from PIL import Image, ImageDraw

# --------------------------------------------------------------------------- tokens
def parse_tokens(path):
    css = open(path).read()
    toks = {}
    for m in re.finditer(r'--([a-z0-9-]+):\s*([^;]+);', css):
        toks[m.group(1)] = m.group(2).strip()
    return toks

TOKENS = parse_tokens(os.path.join(DESIGN, 'tokens.css'))
# RmlUi font-family law: registered single-word family names, no quotes, no
# generic fallbacks (the tokens' browser stacks do not port to RCSS), and
# NO family LISTS: RmlUi resolves the whole font-family string as ONE
# family-map key ("Barlow, Strata" matches nothing -> zero glyphs, proven
# live). Per-glyph fallback is a GLOBAL mechanism instead: the 'Strata'
# family (DejaVu Sans) is registered at boot with fallback_face=true, so
# every glyph the design faces miss resolves through it.
TOKENS['font-display'] = 'ChakraPetch'
TOKENS['font-body'] = 'Barlow'
TOKENS['font-mono'] = 'IBMPlexMono'

def flat(css_text):
    """Flatten var(--x[, fallback]) references; loop until stable (nested vars)."""
    def sub(m):
        name = m.group(1)
        fb = m.group(2)
        if name in TOKENS:
            return TOKENS[name]
        return fb if fb else 'inherit'
    prev = None
    text = css_text
    for _ in range(8):
        if text == prev:
            break
        prev = text
        text = re.sub(r'var\(--([a-z0-9-]+)(?:,\s*([^)]+))?\)', sub, text)
    return text

# --------------------------------------------------------------------------- colors
def hex_rgba(spec, default=(14, 21, 27, 255)):
    spec = spec.strip()
    m = re.match(r'^#([0-9a-fA-F]{6})$', spec)
    if m:
        h = m.group(1)
        return tuple(int(h[i:i + 2], 16) for i in (0, 2, 4)) + (255,)
    m = re.match(r'^#([0-9a-fA-F]{3})$', spec)
    if m:
        h = m.group(1)
        return tuple(int(c * 2, 16) for c in h) + (255,)
    m = re.match(r'^rgba?\(([^)]+)\)', spec)
    if m:
        parts = [p.strip() for p in m.group(1).split(',')]
        r = int(float(parts[0]) * 255) if parts[0].endswith('%') else int(float(parts[0]))
        g = int(float(parts[1]) * 255) if parts[1].endswith('%') else int(float(parts[1]))
        b = int(float(parts[2]) * 255) if parts[2].endswith('%') else int(float(parts[2]))
        a = 255
        if len(parts) > 3:
            av = float(parts[3])
            a = int(av * 255) if av <= 1.0 else int(av)
        return (r, g, b, a)
    return default

T = {k: hex_rgba(v) for k, v in TOKENS.items()}

def token_rgba(name, default=(14, 21, 27, 255)):
    raw = TOKENS.get(name)
    if raw is None:
        return default
    return hex_rgba(raw)

# --------------------------------------------------------------------------- texture atlas
def chamfer_panel(size, chamfer, fill, edge, inner_glow, cut_tl=True, cut_br=True,
                  fill_alpha_mult=1.0):
    """The STRATA signature: 2 chamfered corners (TL+BR 10px, 45 deg)."""
    w = h = size
    img = Image.new('RGBA', (w, h), (0, 0, 0, 0))
    d = ImageDraw.Draw(img)
    c = chamfer
    # polygon: TL cut -> along top -> TR -> BR cut -> BL
    pts = []
    pts.append((c, 0) if cut_tl else (0, 0))
    pts.append((w, 0))
    pts.append((w, h - c) if cut_br else (w, h))
    pts.append((w - c, h) if cut_br else (0, h))
    pts.append((0, h))
    pts.append((0, c) if cut_tl else (0, 0))
    f = (fill[0], fill[1], fill[2], int(fill[3] * fill_alpha_mult))
    d.polygon(pts, fill=f)
    # hairline edge along the chamfer outline
    d.line(pts + [pts[0]], fill=edge, width=1)
    # inner top highlight: 1px lighter line under the top edge
    if inner_glow[3] > 0:
        d.line([(c + 1, 1), (w - 2, 1)], fill=inner_glow, width=1)
    return img

def brackets(img_size, corner, color, thick=2, inset=0):
    """Survey brackets: four L corners (transparent middle)."""
    s = img_size
    img = Image.new('RGBA', (s, s), (0, 0, 0, 0))
    d = ImageDraw.Draw(img)
    a = inset
    b = inset + corner
    c = s - inset
    e = s - inset - corner
    d.line([(a, b), (a, a), (b, a)], fill=color, width=thick)
    d.line([(e, a), (c, a), (c, b)], fill=color, width=thick)
    d.line([(c, e), (c, c), (e, c)], fill=color, width=thick)
    d.line([(b, c), (a, c), (a, e)], fill=color, width=thick)
    return img

def build_atlas():
    os.makedirs(TEX, exist_ok=True)
    A = 40  # ninepatch cell size (chamfer 10 => inner 10..30)
    C = 10
    cells = []

    base = token_rgba('base', (14, 21, 27, 255))
    surf = token_rgba('surf', (19, 29, 37, 255))
    glass = token_rgba('glass', (10, 15, 20, 208))
    hair = token_rgba('hair', (201, 163, 90, 41))
    hair2 = token_rgba('hair2', (201, 163, 90, 97))
    glow = token_rgba('panel-inner-glow', (255, 180, 84, 10))
    amber = token_rgba('amber', (255, 180, 84, 255))
    amber_hi = token_rgba('amber-hi', (255, 217, 160, 255))
    teal = token_rgba('teal', (57, 211, 197, 255))
    raise_ = token_rgba('raise', (26, 39, 49, 255))

    # 0: panel base (chamfered)     1: panel glass
    # 2: panel elevated (hot edge)  3: panel inset (darker, no chamfer)
    # 4: focus brackets            5: survey brackets (framed)
    # 6: slot base                  7: slot selected (amber hair)
    # 8: toggle track on            9: toggle track off
    # 10: slider track             11: keycap
    W = A * 12
    sheet = Image.new('RGBA', (W, A), (0, 0, 0, 0))

    sheet.paste(chamfer_panel(A, C, base, hair, glow), (0 * A, 0))
    sheet.paste(chamfer_panel(A, C, glass, hair, glow, fill_alpha_mult=1.0), (1 * A, 0))
    sheet.paste(chamfer_panel(A, C, surf, hair2, glow), (2 * A, 0))
    inset = chamfer_panel(A, 2, (10, 15, 20, 140), (51, 69, 79, 160), (0, 0, 0, 0), False, False)
    sheet.paste(inset, (3 * A, 0))
    sheet.paste(brackets(A, 10, amber_hi, 2), (4 * A, 0))
    sheet.paste(brackets(A, 8, hair2, 1), (5 * A, 0))
    slot = chamfer_panel(A, 4, (19, 29, 37, 235), (51, 69, 79, 200), (255, 220, 160, 6), False, False)
    sheet.paste(slot, (6 * A, 0))
    slot_sel = chamfer_panel(A, 4, (19, 29, 37, 255), amber, amber_hi, False, False)
    sheet.paste(slot_sel, (7 * A, 0))

    # toggle tracks: pill shape
    tw, th = A - 8, 20
    pill = Image.new('RGBA', (A, A), (0, 0, 0, 0))
    dp = ImageDraw.Draw(pill)
    dp.rounded_rectangle([4, (A - th) // 2, 4 + tw, (A + th) // 2], radius=th // 2, fill=teal)
    sheet.paste(pill, (8 * A, 0))
    pill2 = Image.new('RGBA', (A, A), (0, 0, 0, 0))
    dp2 = ImageDraw.Draw(pill2)
    dp2.rounded_rectangle([4, (A - th) // 2, 4 + tw, (A + th) // 2], radius=th // 2, fill=(51, 69, 79, 255))
    sheet.paste(pill2, (9 * A, 0))

    # slider track: 6px rounded bar centered
    sl = Image.new('RGBA', (A, A), (0, 0, 0, 0))
    ds = ImageDraw.Draw(sl)
    ds.rounded_rectangle([4, A // 2 - 3, A - 4, A // 2 + 3], radius=3, fill=(26, 39, 49, 255))
    ds.rectangle([4, A // 2 - 1, A - 4, A // 2 + 1], fill=(51, 69, 79, 255))
    sheet.paste(sl, (10 * A, 0))

    # keycap: raised slab with bevel highlight
    kc = chamfer_panel(A, 3, raise_, hair, (255, 220, 160, 26), False, False)
    sheet.paste(kc, (11 * A, 0))

    # second row: the atmosphere tiles live in the SAME sheet so the image
    # decorator can address them as sprites (row 2 y=40: band 350..470, grain 480..608)
    sheet = sheet.crop((0, 0, 640, A * 2))
    design = os.path.join(DESIGN, 'assets', 'textures')
    grain = Image.open(os.path.join(design, 'grain.png')).convert('RGBA').resize((128, 128))
    band = Image.open(os.path.join(TEX, 'strata-band.png')).convert('RGBA')
    sheet.paste(band, (350, 40))
    sheet.paste(grain, (480, 40))

    sheet.save(os.path.join(TEX, 'kit.png'))

    # hairline horizontal tile: 1px brass line for dividers (8x2)
    hl = Image.new('RGBA', (8, 2), (0, 0, 0, 0))
    dh = ImageDraw.Draw(hl)
    dh.line([(0, 0), (7, 0)], fill=hair, width=1)
    hl.save(os.path.join(TEX, 'hairline.png'))

    # amber divider + teal divider
    for name, col in (('div-amber', amber), ('div-teal', teal)):
        dv = Image.new('RGBA', (6, 2), (0, 0, 0, 0))
        dd = ImageDraw.Draw(dv)
        dd.rectangle([0, 0, 5, 0], fill=col)
        dv.save(os.path.join(TEX, name + '.png'))

    # strata band motif: 3 stepped strata for the header bands (120x10)
    band = Image.new('RGBA', (120, 10), (0, 0, 0, 0))
    db = ImageDraw.Draw(band)
    b1 = token_rgba('brass', (138, 106, 53, 255))
    b2 = token_rgba('verdigris', (63, 125, 111, 255))
    b3 = token_rgba('ink-faint', (91, 111, 124, 255))
    for x in range(120):
        h = 10 if x % 40 < 14 else (7 if x % 40 < 26 else 4)
        col = b1 if x % 40 < 14 else (b2 if x % 40 < 26 else b3)
        db.rectangle([x, 10 - h, x, 10], fill=col)
    band.save(os.path.join(TEX, 'strata-band.png'))

    # copy the delivered atmosphere tiles
    for tex in ('grain.png', 'grid.png', 'hazard.png'):
        srcp = os.path.join(DESIGN, 'assets', 'textures', tex)
        if os.path.exists(srcp):
            shutil.copy(srcp, os.path.join(TEX, tex))
        else:
            print('[gen_design] WARNING: design texture missing:', tex)

    print('[gen_design] texture atlas + tiles ->', TEX)

# --------------------------------------------------------------------------- rcss flatten
def flatten_rcss():
    src_dir = os.path.join(SRC, 'src')
    if not os.path.isdir(src_dir):
        print('[gen_design] no', src_dir, '- nothing to flatten')
        return
    for f in sorted(os.listdir(src_dir)):
        if not f.endswith('.src.rcss'):
            continue
        text = open(os.path.join(src_dir, f)).read()
        out = flat(text)
        out_name = f.replace('.src.rcss', '.rcss')
        header = ('/* GENERATED from ' + f + ' by scripts/r22/gen_design.py - '
                  'var(--x) tokens flattened from the design tokens.css. DO NOT EDIT. */\n')
        open(os.path.join(SRC, out_name), 'w').write(header + out)
        print('[gen_design] flattened', f, '->', out_name)

if __name__ == '__main__':
    build_atlas()
    flatten_rcss()
    print('[gen_design] done')
