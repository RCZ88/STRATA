#!/usr/bin/env python3
"""tree_save_scan.py - ROUND 7B Task 7B-a (tree/flora provenance audit).

Scans blockforge/saves/strata.db (READ-ONLY) and reports every tree/flora
block in chunks near the saved player position:
  - block-built strata trees: BUTTRESS_CEDAR_LOG 168 / CEDAR_CANOPY_PLATE 169 /
    BUTTRESS_CEDAR_ROOT 214, IRON_PINE 215/216, CABLE_KELP 217/218,
    TUNING_FORK_VANE 219, legacy oak/birch/spruce/acacia/cherry 6/7 45/46
    48/49 76/77 79/80, BRAMBLE_VINE 170
  - flora_prop carrier 241 with its 6-bit shape variant
    (shape >> 6 & 63) resolved through DesignBridge.FLORA_PROP_MODELS.

Save format (reverse-engineered from bf/world/save/SaveManager.java):
  data   = zlib deflate of blocks[65536] || flow[65536] || biome[256]
  shapes = pairs of (short idx, short shape) native-endian, idx = y<<8|z<<4|x
Writes: work/round7b/tree/save_scan.json
"""
import json
import os
import sqlite3
import sys
import zlib
from collections import Counter, defaultdict

BLOCKFORGE = "/home/z/my-project/blockforge"
DB = os.path.join(BLOCKFORGE, "saves", "strata.db")
OUT = "/home/z/my-project/work/round7b/tree/save_scan.json"

# DesignBridge.FLORA_PROP_MODELS (bf/gfx/DesignBridge.java L101-146)
FLORA_PROP_MODELS = [
    "tree_sluice_cedar_s", "tree_cinder_banyan_s", "tree_abyssal_mangrove_s",
    "tree_spire_cypress_s", "tree_conduit_strangler_s", "tree_rift_helix_banyan_s",
    "flora_sluice_siphon_reed_2", "flora_sluice_siphon_reed_3",
    "flora_capacitor_bracket_shelf_2", "flora_capacitor_bracket_shelf_3",
    "calciform_commuter_grove_2", "calciform_commuter_grove_3",
    "calciform_cinder_choir_pillar_2", "calciform_cinder_choir_pillar_3",
    "litho_slag_dendrite_spire_2", "litho_slag_dendrite_spire_3",
    "litho_bellows_vent_reed_2", "litho_bellows_vent_reed_3",
    "calciform_pressure_bloom_diver_2", "calciform_pressure_bloom_diver_3",
    "flora_cable_kelp_stalk_2", "flora_cable_kelp_stalk_3",
    "litho_siphon_glass_chimney_2", "litho_siphon_glass_chimney_3",
    "flora_pipe_coral_lattice_fan_2", "flora_pipe_coral_lattice_fan_3",
    "calciform_refracted_chorus_stele_2", "calciform_refracted_chorus_stele_3",
    "anomaly_prism_lattice_arbor_2", "anomaly_prism_lattice_arbor_3",
    "litho_resonant_tuning_spire_2", "litho_resonant_tuning_spire_3",
    "anomaly_cloud_moss_bramble_2", "anomaly_cloud_moss_bramble_3",
    "calciform_wall_graft_listener_2", "calciform_wall_graft_listener_3",
    "flora_conduit_mycelium_column_2", "flora_conduit_mycelium_column_3",
    "flora_substation_arc_fern_2", "flora_substation_arc_fern_3",
    "calciform_unspooled_architect_2", "calciform_unspooled_architect_3",
    "litho_shear_obsidian_lotus_2", "litho_shear_obsidian_lotus_3",
]

TREE_BLOCK_NAMES = {
    6: "LOG (legacy oak)", 7: "LEAVES (legacy oak)",
    45: "SPRUCE_LOG", 46: "SPRUCE_LEAVES",
    48: "ACACIA_LOG", 49: "ACACIA_LEAVES",
    76: "BIRCH_LOG", 77: "BIRCH_LEAVES",
    79: "CHERRY_LOG", 80: "CHERRY_LEAVES",
    168: "BUTTRESS_CEDAR_LOG", 169: "CEDAR_CANOPY_PLATE",
    170: "BRAMBLE_VINE", 214: "BUTTRESS_CEDAR_ROOT",
    215: "IRON_PINE_TRUNK", 216: "IRON_PINE_NEEDLE",
    217: "CABLE_KELP_STEM", 218: "KELP_GLOW_TIP",
    219: "TUNING_FORK_VANE",
}
TREE_BLOCK_IDS = set(TREE_BLOCK_NAMES)

RADIUS_CHUNKS = 6  # 6 chunks = 96 blocks around spawn


def idx(x, y, z):
    return (y << 8) | (z << 4) | x


def main():
    con = sqlite3.connect("file:%s?mode=ro" % DB, uri=True)
    cur = con.cursor()
    meta = dict()
    cur.execute("SELECT k, v FROM meta")
    for k, v in cur.fetchall():
        meta[k] = v
    px, pz = float(meta.get("px", 0)), float(meta.get("pz", 0))
    seed = meta.get("seed")
    print("player px=%s py=%s pz=%s seed=%s" % (meta.get("px"), meta.get("py"), pz, seed))

    cur.execute("SELECT cx, cz, data, shapes FROM chunks WHERE seed = ?", (int(seed),))
    rows = cur.fetchall()
    print("chunks for seed: %d" % len(rows))

    flora_counts = Counter()
    block_counts = Counter()
    flora_instances = []          # nearest flora props
    tree_clusters = defaultdict(lambda: Counter())  # (kind, cx, cz) -> counts
    chunk_scan = []

    for cx, cz, data, shapes in rows:
        blob = zlib.decompress(data)
        blocks = blob[0:65536]
        shape = {}
        if shapes:
            import struct
            n = len(shapes) // 4
            vals = struct.unpack("<%dh" % (2 * n), shapes)
            for i in range(n):
                shape[vals[2 * i] & 0xFFFF] = vals[2 * i + 1] & 0xFFFF

        f_count = Counter()
        b_count = Counter()
        for i in range(65536):
            b = blocks[i]
            if b == 0:
                continue
            if b == 241:
                var = (shape.get(i, 0) >> 6) & 63
                name = FLORA_PROP_MODELS[var] if var < len(FLORA_PROP_MODELS) else "OOB(%d)" % var
                f_count[name] += 1
            elif b in TREE_BLOCK_IDS:
                b_count[TREE_BLOCK_NAMES[b]] += 1
        if not f_count and not b_count:
            continue
        # distance from spawn in blocks
        wx = cx * 16 + 8
        wz = cz * 16 + 8
        dist = ((wx - px) ** 2 + (wz - pz) ** 2) ** 0.5
        chunk_scan.append({"cx": cx, "cz": cz, "dist_blocks": round(dist, 1),
                           "flora": dict(f_count), "tree_blocks": dict(b_count)})
        flora_counts.update(f_count)
        block_counts.update(b_count)
        if dist <= RADIUS_CHUNKS * 16:
            for y in range(256):
                base = y << 8
                for z in range(16):
                    for x in range(16):
                        i = base | (z << 4) | x
                        b = blocks[i]
                        if b == 241:
                            var = (shape.get(i, 0) >> 6) & 63
                            name = FLORA_PROP_MODELS[var] if var < len(FLORA_PROP_MODELS) else "OOB(%d)" % var
                            flora_instances.append({
                                "model": name, "variant": var,
                                "x": cx * 16 + x, "y": y, "z": cz * 16 + z,
                                "dist": round(((cx * 16 + x - px) ** 2 + (cz * 16 + z - pz) ** 2) ** 0.5, 1),
                            })
                        elif b in (168, 169, 214):
                            tree_clusters[("buttress_cedar", cx, cz)][TREE_BLOCK_NAMES[b]] += 1

    flora_instances.sort(key=lambda d: d["dist"])
    chunk_scan.sort(key=lambda d: d["dist_blocks"])

    out = {
        "db": DB,
        "player": {"px": px, "py": meta.get("py"), "pz": pz, "seed": seed,
                   "yaw": meta.get("yaw"), "pitch": meta.get("pitch")},
        "chunks_scanned": len(rows),
        "flora_prop_totals": dict(flora_counts),
        "tree_block_totals": dict(block_counts),
        "nearest_chunks": chunk_scan[:12],
        "nearest_flora_props": flora_instances[:40],
        "buttress_cedar_chunks_near_spawn": [
            {"cx": k[1], "cz": k[2], "blocks": dict(v)}
            for k, v in sorted(tree_clusters.items(),
                               key=lambda kv: ((kv[0][1] * 16 - px) ** 2 + (kv[0][2] * 16 - pz) ** 2))
        ][:12],
    }
    os.makedirs(os.path.dirname(OUT), exist_ok=True)
    with open(OUT, "w") as f:
        json.dump(out, f, indent=1)
    print("flora_prop totals:", dict(flora_counts))
    print("tree block totals:", dict(block_counts))
    print("nearest flora props:", json.dumps(flora_instances[:8], indent=1))
    print("wrote", OUT)


if __name__ == "__main__":
    main()
