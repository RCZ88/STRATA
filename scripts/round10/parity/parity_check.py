#!/usr/bin/env python3
"""ROUND 10 PARITY CHECK SYSTEM - the checker.

Compares the game dump (SpatialProbe --parity-dump, produced by the LIVE
Java DesignBridge/StructureLoader) against the independent reference
implementation (reference.py, authored from the DesignBridge Studio
compiler semantics). This answers, mechanically and for EVERY shipped asset:

  1. does the game load every asset WITHOUT error? (missing keys, rejections)
  2. is the game's reconstruction of the geometry IDENTICAL to what the
     Studio compilers authored? (bone pivots, cube corners, sockets, cells,
     occupied bounds, placement metadata)
  3. do the texture bindings resolve? (materials sidecars bind colors the
     model actually has, to textures that actually exist)
  4. studio self-check lint (dbcheck.py semantics): boxes below ground,
     floating boxes, orphan bones.

Exit 0 only when every asset matches. FAILURES print the first differing
field with both values.
"""
import json
import os
import sys

sys.path.insert(0, os.path.dirname(os.path.abspath(__file__)))
import reference as ref  # noqa: E402

TOL = 1e-9
RES = ref.RES

failures = []
infos = []
stats = {"models_ok": 0, "models_fail": 0, "structs_ok": 0, "structs_fail": 0,
         "placeholders": 0, "procedural_ok": 0, "procedural_fail": 0,
         "models_missing": 0, "structs_missing": 0, "procedural_missing": 0,
         "unexpected_gameonly": 0}


def fail(asset, msg):
    failures.append(f"{asset}: {msg}")


def info(asset, msg):
    infos.append(f"{asset}: {msg}")


def close(a, b, tol=TOL):
    return abs(a - b) <= tol


def vec_close(a, b, tol=TOL):
    return len(a) == len(b) and all(close(x, y, tol) for x, y in zip(a, b))


def compare_boxmodel(asset, game, expect):
    if game["entityAnchored"] != expect["entityAnchored"]:
        fail(asset, f"entityAnchored game={game['entityAnchored']} ref={expect['entityAnchored']}")
    if game.get("name") != expect["name"]:
        fail(asset, f"name game={game.get('name')!r} ref={expect['name']!r}")
    gb = {b["name"]: b for b in game["bones"]}
    if len(gb) != len(expect["bones"]):
        fail(asset, f"bone count game={len(gb)} ref={len(expect['bones'])}")
    order = [b["name"] for b in game["bones"]]
    if order != [b["name"] for b in expect["bones"]]:
        fail(asset, "bone order differs (declaration order must be preserved)")
    for eb in expect["bones"]:
        gb2 = gb.get(eb["name"])
        if gb2 is None:
            fail(asset, f"bone {eb['name']} missing in game dump")
            continue
        if gb2.get("parent") != eb["parent"]:
            fail(asset, f"bone {eb['name']} parent game={gb2.get('parent')!r} ref={eb['parent']!r}")
        if not vec_close(gb2["pivot"], eb["pivot"]):
            fail(asset, f"bone {eb['name']} pivot game={gb2['pivot']} ref={eb['pivot']}")
    if len(game["cuboids"]) != len(expect["cuboids"]):
        fail(asset, f"cuboid count game={len(game['cuboids'])} ref={len(expect['cuboids'])}")
    for i, (gc, ec) in enumerate(zip(game["cuboids"], expect["cuboids"])):
        tag = f"cuboid#{i}({ec['bone']})"
        if gc["bone"] != ec["bone"]:
            fail(asset, f"{tag} bone game={gc['bone']!r} ref={ec['bone']!r}")
        if not vec_close(gc["from"], ec["from"]):
            fail(asset, f"{tag} from game={gc['from']} ref={ec['from']}")
        if not vec_close(gc["to"], ec["to"]):
            fail(asset, f"{tag} to game={gc['to']} ref={ec['to']}")
        if (gc.get("hex") or None) != (ec["hex"] or None):
            fail(asset, f"{tag} hex game={gc.get('hex')!r} ref={ec['hex']!r}")
        gr, er = gc.get("rot"), ec.get("rot")
        if (gr is None) != (er is None) or (gr is not None and not vec_close(gr, er)):
            fail(asset, f"{tag} rot game={gr} ref={er}")
    gs, es = game["sockets"], expect["sockets"]
    if set(gs) != set(es):
        fail(asset, f"sockets game={sorted(gs)} ref={sorted(es)}")
    for k in set(gs) & set(es):
        if gs[k]["bone"] != es[k]["bone"]:
            fail(asset, f"socket {k} bone game={gs[k]['bone']!r} ref={es[k]['bone']!r}")
        if not vec_close(gs[k]["pos"], es[k]["pos"]):
            fail(asset, f"socket {k} pos game={gs[k]['pos']} ref={es[k]['pos']}")
    gc, ec = game["clips"], expect["clips"]
    if set(gc) != set(ec):
        fail(asset, f"clips game={sorted(gc)} ref={sorted(ec)}")
    for k in set(gc) & set(ec):
        if gc[k]["loop"] != ec[k]["loop"]:
            fail(asset, f"clip {k} loop game={gc[k]['loop']} ref={ec[k]['loop']}")
        gt, et = gc[k]["tracks"], ec[k]["tracks"]
        if set(gt) != set(et):
            fail(asset, f"clip {k} track bones game={sorted(gt)} ref={sorted(et)}")
        for bone in set(gt) & set(et):
            if gt[bone]["n"] != et[bone]["n"]:
                fail(asset, f"clip {k} bone {bone} key count game={gt[bone]['n']} ref={et[bone]['n']}")
            elif gt[bone]["t"] != et[bone]["t"]:
                fail(asset, f"clip {k} bone {bone} key times game={gt[bone]['t']} ref={et[bone]['t']}")


def studio_lint_boxmodel(asset, expect):
    """dbcheck.py semantics (selfcheck): below-ground boxes FAIL in the
    studio; floating boxes, orphan bones are WARN. Reported, not fatal here
    (the shipped set is the shipped set) - these lines are the same checks
    the studio runs when a document arrives."""
    bones = {b["name"]: b for b in expect["bones"]}
    below = [c for c in expect["cuboids"] if c["from"][1] < -1e-6]
    if below:
        info(asset, f"studio-lint: {len(below)} box(es) below y=0 (dbcheck FAIL in studio)")
    orphans = [b["name"] for b in expect["bones"]
               if b["parent"] and b["parent"] not in bones]
    if orphans:
        info(asset, f"studio-lint: orphan bones {orphans}")
    rootless = [b["name"] for b in expect["bones"][1:] if not b["parent"]]
    if rootless:
        info(asset, f"studio-lint: non-root bones parented to nothing {rootless}")
    boxes = expect["cuboids"]
    floating = 0
    for i, c in enumerate(boxes):
        touches = False
        for j, o in enumerate(boxes):
            if i == j:
                continue
            if (all(o["from"][a] - 0.5 <= c["to"][a] and c["from"][a] - 0.5 <= o["to"][a]
                    for a in range(3))):
                touches = True
                break
        if not touches and c["from"][1] > 0.5:
            floating += 1
    if floating:
        info(asset, f"studio-lint: {floating} floating box(es) with nothing to attach to")


def audit_material_bindings(asset, expect):
    """The slotmap contract: boxmodels/materials/<key>.json binds colors the
    model ACTUALLY has to textures that ACTUALLY exist."""
    side = os.path.join(RES, "boxmodels", "materials", f"{asset}.json")
    if not os.path.exists(side):
        return
    with open(side) as f:
        d = json.load(f)
    slots = {s["color"].replace("#", "").lower(): s["texture"]
             for s in d.get("slots", []) if "color" in s and "texture" in s}
    model_colors = {c["hex"] for c in expect["cuboids"] if c["hex"]}
    for color, tex in slots.items():
        if color not in model_colors:
            info(asset, f"materials sidecar binds #{color} -> {tex} but the model has no such color")
        if tex:
            png = os.path.join(RES, "textures", f"{tex}.png")
            if not os.path.exists(png):
                fail(asset, f"materials sidecar binds #{color} -> MISSING texture {tex}.png")
    for color in model_colors:
        if color not in slots:
            info(asset, f"color #{color} unbound in sidecar (palette-nearest fallback at render)")


def compare_structure(asset, game, expect):
    for k in ("w", "h", "d", "count"):
        if game[k] != expect[k]:
            fail(asset, f"{k} game={game[k]} ref={expect[k]}")
    if game["occupied"]["min"] != expect["occupied"]["min"]:
        fail(asset, f"occupied min game={game['occupied']['min']} ref={expect['occupied']['min']}")
    if game["occupied"]["max"] != expect["occupied"]["max"]:
        fail(asset, f"occupied max game={game['occupied']['max']} ref={expect['occupied']['max']}")
    gm = {m["id"]: m for m in game["materials"]}
    em = {m["id"]: m for m in expect["materials"]}
    if set(gm) != set(em):
        fail(asset, f"material ids game={sorted(gm)} ref={sorted(em)}")
    for mid in set(gm) & set(em):
        if gm[mid]["alias"] != em[mid]["alias"]:
            fail(asset, f"material {mid} alias game={gm[mid]['alias']!r} ref={em[mid]['alias']!r}")
        if gm[mid]["block"] != em[mid]["block"]:
            fail(asset, f"material {mid} resolves to game block {gm[mid]['block']} ref {em[mid]['block']}")
    gcells = sorted(map(tuple, game["cells"]))
    ecells = sorted(map(tuple, expect["cells"]))
    if gcells != ecells:
        only_g = [c for c in gcells if c not in set(ecells)][:3]
        only_e = [c for c in ecells if c not in set(gcells)][:3]
        fail(asset, f"cells differ: game-only={only_g} ref-only={only_e}")
    # POST-R10 PARITY COVERAGE: the placement block is compared IN FULL for
    # every asset, authored or legacy - schema, anchor, ground plane, every
    # contact column (not just the count), the trunk column the fallback
    # chain would use, the footing band the stamp path applies, and which
    # link of that chain supplied the anchor. A geometry match without a
    # placement match is not a match.
    gp, ep = game["placement"], expect["placement"]
    if gp.get("authored") != ep["authored"]:
        fail(asset, f"placement authored game={gp.get('authored')} ref={ep['authored']}")
    if (gp.get("schema") or None) != (ep["schema"] or None):
        fail(asset, f"placement schema game={gp.get('schema')!r} ref={ep['schema']!r}")
    for k in ("anchorX", "anchorY", "anchorZ", "groundPlaneY", "contactCount"):
        if gp.get(k) != ep[k]:
            fail(asset, f"placement {k} game={gp.get(k)} ref={ep[k]}")
    gcontact = [tuple(c) for c in (gp.get("contact") or [])]
    econtact = [tuple(c) for c in ep["contact"]]
    if gcontact != econtact:
        fail(asset, f"placement contact columns differ: game={len(gcontact)} cols {gcontact[:4]}... "
                    f"ref={len(econtact)} cols {econtact[:4]}...")
    if list(gp.get("trunk") or []) != list(ep["trunk"]):
        fail(asset, f"placement trunk game={gp.get('trunk')} ref={ep['trunk']}")
    if list(gp.get("band") or []) != list(ep["band"]):
        fail(asset, f"placement footing band game={gp.get('band')} ref={ep['band']}")
    if gp.get("anchorSource") != ep["anchorSource"]:
        fail(asset, f"placement anchor source game={gp.get('anchorSource')!r} ref={ep['anchorSource']!r}")


def main():
    dumpdir = sys.argv[1]
    ref.BLOCKS = ref.load_blocks()
    ref.TEX_ALIASES = ref.load_texture_aliases()

    with open(os.path.join(dumpdir, "boxmodels.json")) as f:
        game_models = {m["key"]: m for m in json.load(f)["models"]}
    with open(os.path.join(dumpdir, "structures.json")) as f:
        game_structs = {s["key"]: s for s in json.load(f)["structures"]}

    # --- boxmodels: every source file must be loaded and identical ---
    bm_dir = os.path.join(RES, "boxmodels")
    for fn in sorted(os.listdir(bm_dir)):
        if not fn.endswith(".json"):
            continue
        key = fn[:-5]
        expect = ref.ref_boxmodel(os.path.join(bm_dir, fn))
        game = game_models.get(key)
        if game is None:
            fail(key, "shipped boxmodel NOT LOADED by the game (missing from dump)")
            stats["models_fail"] += 1
            stats["models_missing"] += 1
            continue
        n_before = len(failures)
        compare_boxmodel(key, game, expect)
        studio_lint_boxmodel(key, expect)
        audit_material_bindings(key, expect)
        if len(failures) == n_before:
            stats["models_ok"] += 1
        else:
            stats["models_fail"] += 1

    # game-only models (placeholders etc.) must be flagged PLACEHOLDER
    for key in sorted(set(game_models) - {fn[:-5] for fn in os.listdir(bm_dir) if fn.endswith(".json")}):
        if "PLACEHOLDER" in game_models[key].get("name", "").upper():
            info(key, "animated placeholder rig (no source file; documented loadAll fallback)")
            stats["placeholders"] += 1
        else:
            fail(key, "in game dump with NO source file and not a placeholder")
            stats["unexpected_gameonly"] += 1

    # --- structures: every source file must be loaded and identical ---
    st_dir = os.path.join(RES, "structures")
    expected_struct_keys = set()
    for fn in sorted(os.listdir(st_dir)):
        if not fn.endswith(".json"):
            continue
        expect = ref.ref_structure(os.path.join(st_dir, fn))
        expected_struct_keys.add(expect["key"])
        game = game_structs.get(expect["key"])
        if game is None:
            fail(expect["key"], "shipped structure NOT LOADED by the game (missing from dump)")
            stats["structs_fail"] += 1
            stats["structs_missing"] += 1
            continue
        n_before = len(failures)
        compare_structure(expect["key"], game, expect)
        if len(failures) == n_before:
            stats["structs_ok"] += 1
        else:
            stats["structs_fail"] += 1

    # --- procedural landmarks: expected IN-CODE assets, accounted and
    # compared against the generator reference (not silently skipped) ---
    for key, factory in sorted(ref.EXPECTED_PROCEDURAL.items()):
        expect = factory()
        game = game_structs.get(key)
        if game is None:
            fail(key, "EXPECTED PROCEDURAL landmark missing from the game dump")
            stats["procedural_fail"] += 1
            stats["procedural_missing"] += 1
            continue
        n_before = len(failures)
        compare_structure(key, game, expect)
        if game.get("procedural") is not True:
            fail(key, "expected procedural=true")
        if len(failures) == n_before:
            stats["procedural_ok"] += 1
        else:
            stats["procedural_fail"] += 1

    # game-only structures with neither a source file nor the documented
    # procedural set are MISSING (unexpected): the inventory must close.
    for key in sorted(set(game_structs) - expected_struct_keys - set(ref.EXPECTED_PROCEDURAL)):
        fail(key, "in game dump with NO source file and NOT in the documented procedural set")
        stats["unexpected_gameonly"] += 1

    print("=" * 78)
    print("STUDIO <-> ENGINE PARITY REPORT (strata.parity.dump.v1)")
    print("=" * 78)
    # EXPECTED INVENTORY, explicit: every production asset is accounted for.
    print(f"expected inventory: {len([fn for fn in os.listdir(bm_dir) if fn.endswith('.json')])} "
          f"boxmodel source JSONs + {stats['placeholders']} documented placeholder rigs "
          f"(engine fallback, no source by design)")
    print(f"expected inventory: {len(expected_struct_keys)} structure source JSONs + "
          f"{len(ref.EXPECTED_PROCEDURAL)} procedural landmark(s) generated in code "
          f"({', '.join(sorted(ref.EXPECTED_PROCEDURAL))})")
    print("-" * 78)
    print(f"boxmodels : {stats['models_ok']} IDENTICAL / {stats['models_fail']} INCOMPATIBLE / "
          f"{stats['models_missing']} MISSING / {stats['placeholders']} UNSUPPORTED-source "
          f"(documented placeholders, expected)")
    print(f"structures: {stats['structs_ok']} IDENTICAL / {stats['structs_fail']} INCOMPATIBLE / "
          f"{stats['structs_missing']} MISSING (of {len(expected_struct_keys)} expected source assets)")
    print(f"procedural: {stats['procedural_ok']} IDENTICAL-to-generator / {stats['procedural_fail']} "
          f"INCOMPATIBLE / {stats['procedural_missing']} MISSING (of {len(ref.EXPECTED_PROCEDURAL)} expected)")
    if stats["unexpected_gameonly"]:
        print(f"UNEXPECTED : {stats['unexpected_gameonly']} game-only asset(s) with no source and no documentation")
    auth = sum(1 for s in game_structs.values() if (s.get("placement") or {}).get("authored"))
    print(f"placement : {auth}/{len(game_structs)} structures carry AUTHORED placement metadata "
          f"(strata.placement.v1); every asset's placement block compared field-by-field")
    print(f"lint/info lines: {len(infos)} (studio dbcheck semantics: below-ground,"
          " floating, orphan bones, unbound colors, placeholders)")
    for line in infos:
        print("  INFO  " + line)
    for line in failures:
        print("  FAIL  " + line)
    print("=" * 78)
    if failures:
        print(f"PARITY: {len(failures)} FAILURE(S) - the game does NOT reproduce the authored space")
        sys.exit(1)
    print("PARITY: PASS - the game loads every shipped asset error-free and")
    print("reconstructs the Studio-authored geometry EXACTLY (coords, sockets,")
    print("cells, bounds, placement).")


if __name__ == "__main__":
    main()
