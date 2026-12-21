#!/usr/bin/env python3
"""R23 W7b: rebuild the crowns of the 14 NON-titan tree structures in place.

The 18 shipped tree structures carried 4,119 floating canopy cells (the
"floating platform trees" the operator photographed). The four XL titans are
fixed by scripts/r20/generate_titans.py (regenerated, pins 772/1074/1571/2179,
zero floats). THIS script fixes the remaining 14 (the _m/_l tiers plus the
two XL families the titan generator does not own: cinder_banyan_xl and
spire_cypress_xl) by a direct JSON transform:

  1. every OLD canopy cell (per-family material set) is removed;
  2. the crown is rebuilt with the SAME band language (crown_fix): contiguous
     Chebyshev-disc cube bands grown +1/layer from the trunk-top column,
     face-supported by bark corbel rings; slab_half banned; the top band's
     rim is plate_quarter; band-topper decor sits ON band cells;
  3. every trunk, stilt, leg, iron band, rim collar and glow column cell is
     kept VERBATIM (only canopy cells are touched);
  4. the file's original cell total is kept EXACTLY when the box allows it;
     where a short box forces a geometry delta (documented per file, <= ~16
     cells) the delta is reported in the provenance table this script prints.

Idempotent: re-running produces identical output (deterministic profiles).
"""
import json
import sys
from pathlib import Path

sys.path.insert(0, str(Path(__file__).resolve().parent))
import crown_fix as cf

STRUCT = Path("/home/z/my-project/blockforge/src/main/resources/structures")

# ---- per-family config ----------------------------------------------------
# canopy: material ids that make up the removable CROWN (the gate set).
#   strangler crowns are FUNGUS caps - copper belongs to the root weave.
# bark: the corbel material (each family's structural bark/hull/steel).
# collar: a metal growth ring (family identity band), None = bark corbels.
FAMILIES = {
    "sluice_cedar": dict(
        canopy={3, 4, 5}, bark=1, collar=None,
        canopy_mat=lambda x, y, z, r, cx, cz: (4 if (max(abs(x - cx), abs(z - cz)) == r and r > 0) else 3),
        topper=lambda x, y, z: (5, 0)),
    "cinder_banyan": dict(
        canopy={4, 5, 7}, bark=2, collar=None,
        canopy_mat=lambda x, y, z, r, cx, cz: (5 if (x + z + y) % 3 == 0 else 4),
        topper=lambda x, y, z: (4, 0)),
    "abyssal_mangrove": dict(
        canopy={4, 5, 6}, bark=2, collar=None,
        canopy_mat=lambda x, y, z, r, cx, cz: (5 if (x + z + y) % 3 == 0 else 4),
        topper=lambda x, y, z: (6, 10)),
    "conduit_strangler": dict(
        canopy={3}, bark=1, collar=None,
        canopy_mat=lambda x, y, z, r, cx, cz: 3,
        topper=lambda x, y, z: (3, 0)),
    "rift_helix_banyan": dict(
        canopy={3, 4, 6}, bark=1, collar=None,
        canopy_mat=lambda x, y, z, r, cx, cz: (4 if (x + z + y) % 3 else 6),
        topper=lambda x, y, z: (6, 0)),
    "spire_cypress": dict(
        canopy={5, 6}, bark=1, collar=None,
        canopy_mat=lambda x, y, z, r, cx, cz: (6 if (x + z + y) % 4 == 0 else 5),
        topper=lambda x, y, z: (6, 0)),
}


def family_of(name):
    for fam in FAMILIES:
        if name.startswith("tree_" + fam):
            return fam
    raise KeyError(name)


def transform(name):
    path = STRUCT / f"{name}.json"
    d = json.loads(path.read_text())
    fam = family_of(name)
    cfg = FAMILIES[fam]
    H = d["size"][1]
    ax, az = d["placement"]["anchor"][0], d["placement"]["anchor"][2]
    table_mats = {m["id"] for m in d["materials"]}
    cells = cf.CellStore().from_json(d)
    orig_total = len(cells)
    orig_canopy = [pos for pos, (m, _f, _o, _l) in cells.c.items() if m in cfg["canopy"]]
    old_r = max((max(abs(x - ax), abs(z - az)) for (x, y, z) in orig_canopy), default=0)
    old_ys = [y for (_x, y, _z) in orig_canopy]
    for pos in orig_canopy:
        del cells.c[pos]
    y_last = H - 1
    max_layers = min(H - 1, 14)
    W, D = d["size"][0], d["size"][2]
    half = min((W - 1) // 2, (D - 1) // 2)
    # ---- trunk axis FIRST (the crown center must sit on the trunk): the
    # column near the anchor with the most cells in the lower half of the box
    trunk_col, trunk_cov = None, None
    for win in (2, half):
        for dx in range(-win, win + 1):
            for dz in range(-win, win + 1):
                x, z = ax + dx, az + dz
                cov = sum(1 for (xx, yy, zz) in cells.c
                          if xx == x and zz == z and yy * 2 < H)
                if trunk_cov is None or cov > trunk_cov:
                    trunk_cov, trunk_col = cov, (x, z)
        if trunk_cov and trunk_cov > 0:
            break
    if not trunk_col or trunk_cov == 0:
        raise RuntimeError(f"{name}: no trunk column near the anchor")
    cx, cz = trunk_col
    trunk_top = max((y for (x, y, z) in cells.c if x == cx and z == cz), default=0)
    # r_geom is capped by the trunk's distance to EVERY box edge so no band,
    # corbel or topper cell can ever land outside the declared size (the
    # strata.structure.v1 contract rejects those cells - five templates were
    # rejected exactly for this before the clamp).
    edge = min(cx, W - 1 - cx, cz, D - 1 - cz)
    r_geom = max(1, min(old_r, half, edge))

    # ---- build-measure candidate search: every candidate profile is built
    # on a scratch copy, its true delta measured (trunk cells inside the
    # discs absorb positions, so estimates lie); pick exact-total first,
    # then min |delta|, preferring wider crowns. Nub tops (taper ending at
    # r0 on small crowns) are refused.
    best = None
    for r_min in (2, 1):  # prefer real crowns; tiny saplings may use R=1
        for layers in range(3, max_layers + 1):
            y_first = y_last - layers + 1
            if y_first < 1:
                break
            for R in range(r_min, min(r_geom, layers - 1) + 1):
                for taper in (True, False):
                    for dbl in (False, True):
                        base = cf.profile_sequence(R, 0, dbl, taper)
                        if taper and seq_top_is_nub(base, R):
                            continue
                        if len(base) > layers:
                            continue
                        for hold in range(0, layers - len(base) + 1):
                            seq = cf.profile_sequence(R, hold, dbl, taper)
                            if len(seq) != layers:
                                continue
                            trial = cells.copy()
                            yb = y_first - 1
                            while yb > trunk_top and not trial.has(cx, yb, cz):
                                trial.add(cx, yb, cz, cfg["bark"], 0, 0, 0)
                                yb -= 1
                            if not trial.has(cx, y_first - 1, cz):
                                trial.add(cx, y_first - 1, cz, cfg["bark"], 0, 0, 0)
                            cf.build_crown(trial, cx, cz, seq, y_first,
                                           lambda x, y, z, r: cfg["canopy_mat"](x, y, z, r, cx, cz),
                                           cfg["bark"], collar_r=None, collar_mat=None)
                            need = orig_total - len(trial)
                            placed = 0
                            if need > 0:
                                poss = cf.crown_topper_positions(trial, cx, cz, seq, y_first, y_last)
                                placed = min(need, len(poss))
                                for (x, y, z) in poss[:placed]:
                                    m, light = cfg["topper"](x, y, z)
                                    if m not in table_mats:
                                        # the file's material table is the
                                        # contract - never emit a mat id it
                                        # does not define (p8 gate); fall back
                                        # to the canopy mix for this position
                                        m = cfg["canopy_mat"](x, y, z, 0, cx, cz)
                                        light = 0
                                    trial.add(x, y, z, m, 0, 0, light)
                            delta = len(trial) - orig_total
                            if abs(delta) > 32:
                                continue
                            # box-safety: the strata.structure.v1 contract
                            # REJECTS any cell outside the declared size
                            if any(not (0 <= p[0] < W and 0 <= p[1] < H
                                        and 0 <= p[2] < D) for p in trial.c):
                                continue
                            # exact total first; among documented deltas, the
                            # WIDER crown wins (visual fidelity over cell thrift)
                            key = (0 if delta == 0 else 1, -max(seq), abs(delta), layers)
                            if best is None or key < best[0]:
                                best = (key, seq, y_first, trial)
        if best is not None:
            break  # found with the wider-crown minimum; stop before R=1 pass
    if best is None:
        raise RuntimeError(f"{name}: no legal band crown fits this box within +/-24 cells")
    _key, seq, y_first, trial = best
    cf.finalize_forms(trial, cx, cz, cfg["canopy"], y_first + len(seq) - 1, seq[-1])
    floats = cf.count_floating(trial, cfg["canopy"])
    assert floats == 0, (name, floats)
    new_total = len(trial)
    d["cells"] = trial.to_sorted_list()
    path.write_text(json.dumps(d, indent=1) + "\n")
    print(f"[fix] {name:30s} total {orig_total:5d} -> {new_total:5d} "
          f"(delta {new_total - orig_total:+d})  crown y {y_first}..{y_first + len(seq) - 1} "
          f"R={max(seq)} bands={len(seq)} floats=0 old_r={old_r} fam={fam}")
    return {"file": name, "before": orig_total, "after": new_total,
            "delta": new_total - orig_total, "R": max(seq),
            "bands": len(seq),
            "old_canopy_ys": (min(old_ys) if old_ys else -1,
                               max(old_ys) if old_ys else -1)}


def seq_top_is_nub(seq, R):
    """A taper that ends at r0 is a nub top: allowed only on big crowns
    (R >= 3); small crowns must keep a >= 3x3 top band."""
    return seq[-1] == 0 and R < 3


def main():
    only = sys.argv[1:]
    results = []
    for p in sorted(STRUCT.glob("tree_*.json")):
        name = p.stem
        if only and name not in only:
            continue
        if name.endswith("_xl") and any(
                name == f"tree_{f}_xl" for f in
                ("sluice_cedar", "abyssal_mangrove", "conduit_strangler", "rift_helix_banyan")):
            continue  # owned by scripts/r20/generate_titans.py (regenerated)
        results.append(transform(name))
    print("[provenance] per-file cell-count table:")
    for r in results:
        print(f"  {r['file']}: {r['before']} -> {r['after']} (delta {r['delta']:+d})")


if __name__ == "__main__":
    main()
