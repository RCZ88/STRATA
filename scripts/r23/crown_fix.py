#!/usr/bin/env python3
"""R23 W7b crown_fix: CONTIGUOUS BAND CROWNS for strata tree structures.

Replaces the discrete floating-plate crowns (4,119 floating canopy cells
across the 18 shipped trees) with the W7b band language:

  - canopy layers are FULL Chebyshev discs ("contiguous cube bands");
  - a canopy disc of radius r at layer y is grown only from a disc of
    radius r-1 at y-1 (interior support) PLUS a CORBEL RING of radius r at
    y-1 (rim support) -> every canopy cell has DIRECT face-contact below
    (gate: floating-crown cells = 0);
  - the crown chain anchors with a disc r0 on the trunk-top cell; growth is
    +1 radius per layer (the corbel law: no overhang > 1); corbel rings are
    ONLY needed at growth steps (holds and tapers are subsets of the layer
    below);
  - corbel rings use the species' bark material + natural_column form - the
    same edge-stepped language the trunks/buttresses/stilts already speak;
  - crown forms: slab_half BANNED in crowns (W7b). Canopy = cube (form 0);
    the TOP disc's outer ring is plate_quarter (form 2) - the prescribed rim;
  - band-topper decor (moss patches, glow pods, crystal spikes, metal
    spouts) sits ON TOP of a band/corbel cell, so it is face-supported too;
  - fit_crown() searches (R, hold, taper-doubling) profiles deterministically
    and pads with toppers to hit the pinned cell total EXACTLY (772/1074/
    1571/2179 for the titans; original totals for the other 14 - no pin
    migration anywhere).

Canonical regen paths import this module:
  - scripts/r20/generate_titans.py (in-process, the four XL titans)
  - scripts/r23/fix_crown_bands.py (direct JSON transform, the other 14)
"""
import json

FORM_CUBE = 0
FORM_SLAB = 1     # banned in crowns (W7b)
FORM_QUARTER = 2
FORM_COLUMN = 7
FORM_GIRDER = 8


def disc(cx, cz, r):
    return [(x, z) for x in range(cx - r, cx + r + 1) for z in range(cz - r, cz + r + 1)
            if max(abs(x - cx), abs(z - cz)) <= r]


def ring(cx, cz, r):
    return [(x, z) for (x, z) in disc(cx, cz, r) if max(abs(x - cx), abs(z - cz)) == r]


def disc_n(r):
    return (2 * r + 1) * (2 * r + 1)


def ring_n(r):
    return 8 * r


class CellStore:
    """(x,y,z) -> (mat, form, orient, light); add() overwrites."""

    def __init__(self):
        self.c = {}

    def copy(self):
        n = CellStore()
        n.c = dict(self.c)
        return n

    def add(self, x, y, z, mat, form=0, orient=0, light=0):
        self.c[(x, y, z)] = (mat, form, orient, light)

    def add_new(self, x, y, z, mat, form=0, orient=0, light=0):
        if (x, y, z) not in self.c:
            self.add(x, y, z, mat, form, orient, light)

    def has(self, x, y, z):
        return (x, y, z) in self.c

    def __len__(self):
        return len(self.c)

    def from_json(self, d):
        for c in d["cells"]:
            p = c["packed"]
            self.add(c["at"][0], c["at"][1], c["at"][2],
                     p & 0xFF, (p >> 16) & 0x3F, (p >> 22) & 0x3F, (p >> 51) & 0xF)
        return self

    def to_sorted_list(self):
        out = []
        for (x, y, z) in sorted(self.c):
            mat, form, orient, light = self.c[(x, y, z)]
            out.append({"at": [x, y, z],
                        "packed": mat | (form << 16) | (orient << 22) | (light << 51)})
        return out


def count_floating(cells, canopy_mats):
    """W7b gate metric: canopy cells with NO face-contact below."""
    n = 0
    for (x, y, z), (mat, _f, _o, _l) in cells.c.items():
        if mat in canopy_mats and not cells.has(x, y - 1, z):
            n += 1
    return n


def profile_sequence(R, hold, dbl, taper=True):
    """Radius per layer: 0..R (growth), hold x R, then taper R..0 (each radius
    doubled when dbl=True). taper=False ends at the top growth band (flat-top
    crowns for short boxes). Returns list of radii."""
    seq = list(range(0, R + 1))
    seq += [R] * hold
    if not taper:
        return seq
    tap = list(range(R - 1, -1, -1))
    if dbl:
        tap = [r for r in tap for _ in range(2)]
    return seq + tap


def profile_cost(seq):
    """Canopy discs + corbel rings (rings only at +1 growth steps)."""
    canopy = sum(disc_n(r) for r in seq)
    corbels = 0
    for i in range(len(seq) - 1):
        if seq[i + 1] > seq[i]:
            corbels += ring_n(seq[i + 1])
    return canopy, corbels, canopy + corbels


def fit_crown(budget, y_first, y_last, r_geom, *, max_toppers=256, allow_delta=16):
    """Deterministic search for the profile that hits the budget exactly;
    when no exact fit exists (short boxes), the SMALLEST documented delta
    wins (positive overrun preferred over losing silhouette).
    Preference order: exact fit, then min delta; larger R breaks ties.
    Returns (seq, toppers, cost, delta). The seq is laid out BOTTOM-UP from
    y_first (the caller places layer i at y_first + i)."""
    return _fit(budget, y_first, y_last, r_geom, max_toppers, allow_delta)


def fit_crown_top(budget, y_last, max_layers, r_geom, *, max_toppers=256,
                  allow_delta=16):
    """TOP-ANCHORED variant for static files whose trunks run through the
    crown zone: the crown's top layer is pinned at y_last (the box top) and
    the profile grows downward; layer i sits at y_last - (len-1) + i.
    Returns (seq, y_first, toppers, cost, delta)."""
    best = None
    for layers in range(3, max_layers + 1):
        y_first = y_last - layers + 1
        if y_first < 1:
            break
        try:
            seq, toppers, cost, delta = _fit(budget, y_first, y_last, r_geom,
                                             max_toppers, allow_delta,
                                             exact_len=layers)
        except RuntimeError:
            continue
        cand = (0 if delta == 0 else 1, delta if delta else 0, -seq[-1], layers)
        val = (cand, seq, y_first, toppers, cost, delta)
        if best is None or val[0] < best[0]:
            best = val
    if best is None:
        raise RuntimeError(f"fit_crown_top: no profile in {max_layers} layers")
    _k, seq, y_first, toppers, cost, delta = best
    return seq, y_first, toppers, cost, delta
def _fit(budget, y_first, y_last, r_geom, max_toppers, allow_delta,
         exact_len=None):
    best = None  # key tuple -> (seq, toppers, cost, delta, R)
    layers_avail = y_last - y_first + 1
    for R in range(min(r_geom, layers_avail - 2), 0, -1):
        for taper in (True, False):
            for dbl in (False, True):
                base = profile_sequence(R, 0, dbl, taper)
                for hold in range(0, layers_avail - len(base) + 1):
                    seq = profile_sequence(R, hold, dbl, taper)
                    if len(seq) > layers_avail or len(seq) < 3:
                        continue
                    if exact_len is not None and len(seq) != exact_len:
                        continue
                    canopy, corbels, cost = profile_cost(seq)
                    if cost <= budget:
                        toppers = budget - cost
                        if toppers > max_toppers:
                            continue
                        key = (0, 0, -R, len(seq))
                        cand = (key, seq, toppers, cost, 0, R)
                    else:
                        delta = cost - budget
                        if delta > allow_delta:
                            continue
                        key = (1, delta, -R, len(seq))
                        cand = (key, seq, 0, cost, delta, R)
                    if best is None or cand[0] < best[0]:
                        best = cand
    if best is None:
        raise RuntimeError(f"fit_crown: no profile fits budget {budget} in "
                           f"{layers_avail} layers (r_geom {r_geom})")
    _key, seq, toppers, cost, delta, _R = best
    return seq, toppers, cost, delta


def build_crown(cells, cx, cz, seq, y_first, canopy_mat, corbel_mat,
                collar_r=None, collar_mat=None):
    """Place the fitted crown. canopy_mat(x,y,z,r)->mat; corbel_mat(x,y,z,r)->mat.
    collar: a growth-step corbel ring rendered in collar_mat (metal band)."""
    canopy_added = 0
    corbel_added = 0
    for i, r in enumerate(seq):
        y = y_first + i
        for (x, z) in disc(cx, cz, r):
            if not cells.has(x, y, z):
                cells.add(x, y, z, canopy_mat(x, y, z, r), FORM_CUBE, 0, 0)
                canopy_added += 1
        if i + 1 < len(seq) and seq[i + 1] > r:
            nr = seq[i + 1]
            metal = collar_mat is not None and collar_r is not None and nr == collar_r
            for (x, z) in ring(cx, cz, nr):
                if not cells.has(x, y, z):
                    if metal:
                        m = collar_mat(x, y, z, nr) if callable(collar_mat) else collar_mat
                        cells.add(x, y, z, m, FORM_GIRDER, 0, 0)
                    else:
                        m = corbel_mat(x, y, z, nr) if callable(corbel_mat) else corbel_mat
                        cells.add(x, y, z, m, FORM_COLUMN, 0, 0)
                    corbel_added += 1
    return canopy_added, corbel_added


def crown_topper_positions(cells, cx, cz, seq, y_first, y_max, r_extra=2):
    """Complete face-supported decor scan: EVERY structure cell near the
    crown (Chebyshev <= R + r_extra) with a free cell above it is a topper
    slot. Ordered highest-y first (crown zone decor), then nearest to the
    axis. The W7b gate stays green because every topper sits ON a cell."""
    R = seq[-1]
    seen = set()
    poss = []
    for (x, y, z) in list(cells.c):
        if y + 1 <= y_max and (x, y + 1, z) not in seen \
                and not cells.has(x, y + 1, z) \
                and max(abs(x - cx), abs(z - cz)) <= R + r_extra:
            seen.add((x, y + 1, z))
            poss.append((x, y + 1, z))
    poss.sort(key=lambda p: (-p[1], max(abs(p[0] - cx), abs(p[2] - cz)), p[0], p[2]))
    return poss


def finalize_forms(cells, cx, cz, canopy_mats, top_y, top_r):
    """W7b form law: canopy cells -> cube; top disc's outer ring -> quarter;
    slab_half must not survive anywhere in the crown."""
    for (x, y, z), (mat, form, orient, light) in list(cells.c.items()):
        if mat in canopy_mats:
            if form == FORM_SLAB:
                form = FORM_CUBE
            if y == top_y and top_r > 0 and max(abs(x - cx), abs(z - cz)) == top_r:
                form = FORM_QUARTER
            cells.c[(x, y, z)] = (mat, form, orient, light)
