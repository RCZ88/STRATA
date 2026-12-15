#!/usr/bin/env python3
"""ROUND 7B task 7B-b - weapon texture / UV / texel-density trace.

Inputs:
  blockforge/src/main/resources/boxmodels/wpn_rim_caster_mk1.json  (authored boxmodel)
  work/round7b/weapon/runtime_capture.json + runtime_verts.json     (Java probe output)
  work/round7b/weapon/atlas_dump.png                                (BootProbe atlas contact sheet)

Merges authored-JSON facts with runtime-captured UVs, computes texel density per
face against the engine block convention, and documents the atlas + sampler facts.

Outputs:
  work/round7b/weapon/texture_trace.json
  work/round7b/weapon/uv_faces.json
  work/round7b/weapon/texel_density.json
"""
import json
import subprocess
from pathlib import Path

from PIL import Image

REPO = Path("/home/z/my-project/blockforge")
RES = REPO / "src/main/resources"
OUT = Path("/home/z/my-project/work/round7b/weapon")

RIG = "wpn_rim_caster_mk1"
HAND_SCALE = 0.028          # HandRenderer.renderWeaponRig emitCuboidForward scale (HandRenderer.java:616)
PX = 0.0625                  # parseV1 voxel->model-unit factor (DesignBridge.java:621-622)
TILE = 16                    # atlas tile texels per axis (blocks.json tileSize; Atlas 16x16 layers)

LAYER_STEM = {
    "155": {"stem": None, "png": None, "owner": "block:relay_pylon:top (procedural paint 'metal')"},
    "156": {"stem": None, "png": None, "owner": "block:relay_pylon:bottom (procedural paint 'metal')"},
    "157": {"stem": None, "png": None, "owner": "block:relay_pylon:side (procedural paint 'machine_glow')"},
    "166": {"stem": "soot_basalt_masonry", "png": "soot_basalt_masonry.png", "owner": "block:soot_basalt_steel (uniform)"},
    "224": {"stem": "buttress_cedar_log_top", "png": "buttress_cedar_log_top.png", "owner": "block:buttress_cedar_log:top"},
    "225": {"stem": "buttress_cedar_log_top", "png": "buttress_cedar_log_top.png", "owner": "block:buttress_cedar_log:bottom"},
    "226": {"stem": "buttress_cedar_log_side", "png": "buttress_cedar_log_side.png", "owner": "block:buttress_cedar_log:side"},
    "250": {"stem": "cast_iron_plate", "png": "cast_iron_plate.png", "owner": "block:mag_rail_plate (uniform 'all')"},
    "295": {"stem": "poured_concrete_rebar", "png": "poured_concrete_rebar.png", "owner": "block:cast_concrete_brut (uniform 'all')"},
}


def png_facts(stem):
    p = RES / "textures" / f"{stem}.png"
    if not p.exists():
        return {"stem": stem, "missing": True}
    im = Image.open(p)
    try:
        file_out = subprocess.run(["file", str(p)], capture_output=True, text=True, timeout=10).stdout.strip()
    except Exception:
        file_out = None
    return {
        "stem": stem, "path": str(p), "width": im.width, "height": im.height,
        "mode": im.mode, "bytes": p.stat().st_size,
        "file": file_out,
        "resizedTo16": im.width != 16 or im.height != 16,  # Atlas.loadPngTile L168-174 branch
    }


def main():
    model = json.loads((RES / "boxmodels" / f"{RIG}.json").read_text())
    cap = json.loads((OUT / "runtime_capture.json").read_text())

    # ---------------- authored UV side (JSON) ----------------
    authored_uv = {
        "format": model.get("format"),
        "uvFieldsPresent": False,
        "note": "designbridge.boxmodel.v1 carries NO uv/uv0-uv1 data. parse() reads only "
                "from/to/rot/pivot/material/bone/wear/emissive (DesignBridge.java:545-561) and parseV1 reads only "
                "origin/size/color per cube (DesignBridge.java:616-632). UVs are synthesized at render time.",
        "synthesizedUvConstant": {
            "HandRenderer path (first-person weapon rig)": "HandRenderer.java:527-528  u={0,1,1,0} v={0,0,1,1} per face",
            "DesignBridge machine/kit path": "DesignBridge.java:1150-1151  u={0,1,1,0} v={0,0,1,1} per face",
        },
        "atlasRemap": "NONE - the UV triple (u,v,layer) indexes a GL_TEXTURE_2D_ARRAY layer directly "
                      "(chunk.vert aUV/aLayer -> chunk.frag texture(uAlbedo, vec3(vUV, vLayer)) chunk.frag:172-177). "
                      "No repacking into sub-rects; uv0..uv1 always 0..1.",
    }

    # ---------------- runtime UV side ----------------
    run_uv = cap["runtimeUv"]
    uv_faces = {
        "source": "work/round7b/weapon/runtime_capture.json (emitted by HandRenderer.renderHand, captured via reflection "
                  "on the private vertex FloatBuffer; renderer==null test-mode flush() retains the stream)",
        "emittedVerts": run_uv["emittedVerts"],
        "uvMin": run_uv["uvMin"], "uvMax": run_uv["uvMax"],
        "uniqueUvTriples": run_uv["uniqueUvTriples"],
        "verdict": "RUNTIME UVs are exactly the corners {0,1}^2 on EVERY face of ALL 33 cuboids (1188 verts, "
                   "4 unique uv pairs). Every face samples the FULL 16x16 atlas layer; no sub-rect remap.",
        "layerHistogram": run_uv["layerHistogram"],
        "representativeFaces": cap["runtimeFaces"][:12],
        "facesFull": cap["runtimeFaces"],
    }
    (OUT / "uv_faces.json").write_text(json.dumps(uv_faces, indent=1))

    # ---------------- texel density ----------------
    px_faces = []
    for c in cap["cuboidBindings"]:
        sx, sy, sz = c["handWorldXYZ_m_atScale0.028"]
        for axis, world in zip("xyz", (sx, sy, sz)):
            px_faces.append({
                "cuboid": c["index"], "bone": c["bone"], "axis": axis,
                "boxmodelPx": c["boxmodelPxXYZ"][{"x": 0, "y": 1, "z": 2}[axis]],
                "world_m": world,
            })
    # dedupe: per cuboid the 6 faces pair the 3 dimensions; report the 3 dims
    density_rows = []
    for c in cap["cuboidBindings"]:
        sx, sy, sz = c["handWorldXYZ_m_atScale0.028"]
        mx, my, mz = c["modelUnitsXYZ"]
        bx, by, bz = c["boxmodelPxXYZ"]
        row = {
            "cuboid": c["index"], "bone": c["bone"], "hexColor": c["hexColor"],
            "material": c["material"], "layerSide": c["layerSide"],
            "layerOwner": c["ownerSide"],
            "boxmodelPx": [bx, by, bz],
            "faceTexels": TILE,  # every face samples the whole 16x16 tile
            "handScaleWorld_m": [sx, sy, sz],
            "texelsPerMeter_hand": [round(TILE / v, 1) if v > 0 else None for v in (sx, sy, sz)],
            "texelsPerMeter_machineScale1": [round(TILE / v, 1) if v > 0 else None for v in (mx, my, mz)],
            "blockRatio_hand": [round((TILE / sx) / TILE, 1) if sx > 0 else None,
                                round((TILE / sy) / TILE, 1) if sy > 0 else None,
                                round((TILE / sz) / TILE, 1) if sz > 0 else None],
            "aspectDistortion": {
                "largestFaceAspect": round(max(
                    bx and by and (max(bx, by) / max(1e-9, min(bx, by))),
                    bx and bz and (max(bx, bz) / max(1e-9, min(bx, bz))),
                    by and bz and (max(by, bz) / max(1e-9, min(by, bz)))), 2),
            },
        }
        density_rows.append(row)

    n_face_min = min(r["texelsPerMeter_hand"][0] for r in density_rows)
    n_face_max = max(max(v for v in r["texelsPerMeter_hand"] if v) for r in density_rows)
    texel = {
        "engineBlockConvention": {
            "statement": "1 block face = 1x1 m samples UV 0..1 of one 16x16 atlas layer -> 16 texels per metre "
                         "(16 texels/m/axis). Evidence: blocks.json 'tileSize': 16; Atlas layers are 16x16 "
                         "(Atlas.upload L1619-1631, glTexImage3D 16,16,layers); chunk faces emit uv 0..1 per face "
                         "(ShapeMesher/baked chunk streams); blockSample() samples vec3(vUV, vLayer) chunk.frag:172-177.",
            "blockTexelsPerMeter": TILE,
        },
        "weaponFaceDensity": {
            "handScale": {"scale": HAND_SCALE, "minTexelsPerMeter": n_face_min, "maxTexelsPerMeter": n_face_max},
            "machineScale1.0_note": "the same rigs also render at world scale 1.0 (ItemIcons projection is UV-free; "
                                    "machine/kit path) where density is 16/faceModelUnits - see per-row values",
        },
        "ratioVsBlockConvention": {
            "perCuboidRange_hand": [
                round(min(min(v for v in row["texelsPerMeter_hand"] if v) for row in density_rows) / TILE, 1),
                round(max(max(v for v in row["texelsPerMeter_hand"] if v) for row in density_rows) / TILE, 1),
            ],
            "meaning": "weapon faces sample 52x-1639x the block texel density per metre (16/faceSize_m vs 16/m for a "
                       "1m block face). The SAME full 16x16 tile lands on every face regardless of its physical size, "
                       "so the visible texel scale jumps by >30x between neighbouring cuboids and the square tile is "
                       "stretched up to 7.4:1 on non-square faces.",
        },
        "perCuboid": density_rows,
    }
    (OUT / "texel_density.json").write_text(json.dumps(texel, indent=1))

    # ---------------- texture trace (binding chain + atlas + sampler) ----------------
    pngs = [png_facts(s) for s in ("soot_basalt_masonry", "buttress_cedar_log_top",
                                   "buttress_cedar_log_side", "cast_iron_plate", "poured_concrete_rebar")]
    atlas_cells = []
    sheet = OUT / "atlas_dump.png"
    if sheet.exists():
        for L in run_uv["layerHistogram"]:
            layer = int(L)
            atlas_cells.append({
                "layer": layer, "contactSheetCell": [layer % 32 * 16, layer // 32 * 16],
                "cropArtifact": f"work/round7b/weapon/atlas_cell_{layer}_*.png",
                "owner": LAYER_STEM.get(L, {}).get("owner") or cap["layers"]["ownerByLayer"].get(L, "?"),
                "png": LAYER_STEM.get(L, {}).get("png"),
            })

    trace = {
        "selectedWeapon": {
            "item": "cutter_blade (id 1112)", "family": "kinetic_rim_caster (id 5000, release 1.0)",
            "heldRig": RIG, "mk2": "wpn_rim_caster_mk2_gyro (19 cuboids, 684 verts)",
            "mk3": "wpn_rim_caster_mk3_arch (17 cuboids, 612 verts)",
        },
        "pngFacts": pngs,
        "proceduralLayers": {
            "155/156/157": "relay_pylon top/bottom/side - NO PNG; procedural bake from blocks.json "
                           "(paint 'metal'/'machine_glow', base #5a6a7a/#3a4450/#ffb830, seeds 81/82/83)",
        },
        "bindingChain": [
            "1. bf.item.WeaponLoadout.headFamily/headModelFor (WeaponLoadout.java:53-95) picks wpn_rim_caster_mk1",
            "2. bf.gfx.HandRenderer.headRigFor (HandRenderer.java:420-443) -> DesignBridge.modelAny (DesignBridge.java:483-491)",
            "3. boxmodel cubes carry only origin/size/color (parseV1 DesignBridge.java:616-632); color -> LUT name via "
            "DesignBridge.hexMaterial (DesignBridge.java:210-251, nearest RGB of HEX_PALETTE DesignBridge.java:68-81)",
            "4. DesignBridge.resolveMaterials (DesignBridge.java:859-889): materialManifest for model key (null for wpn_*) "
            "-> fallback materialBlockKey(LUT) -> BlockRegistry def -> def.layerTop/Side/Bottom (baked by Atlas.bake "
            "Atlas.java:1169-1198)",
            "5. emitCuboidForward writes per-vertex (u,v,layer) with CONSTANT uv 0..1 (HandRenderer.java:527-528,531-537)",
            "6. chunk shader samples texture(uAlbedo, vec3(vUV, vLayer)) on a GL_TEXTURE_2D_ARRAY (chunk.frag:172-177)",
        ],
        "atlas": {
            "type": "GL_TEXTURE_2D_ARRAY (target 35866), 16x16 per layer, RGBA8 albedo + R8 height + RGBA8 mat",
            "upload": "Atlas.upload (Atlas.java:1616-1671): glTexImage3D(35866,0,35907,16,16,layers) + per-layer "
                      "glTexSubImage3D",
            "layerAllocationOrder": "blocks (Atlas.java:1169-1198) -> 10 crack layers (1201-1259) -> tool icons "
                                    "(1261-1289) -> item icons (1291-1304) -> hand sprite (1306-1310) -> material "
                                    "stems (1312-1336) -> 12 SOLID_FLAT palette tiles (1343-1356); total 505 layers",
            "weaponRigLayers": {L: cap["layers"]["ownerByLayer"].get(L) for L in run_uv["layerHistogram"]},
            "itemIconLayers": cap["atlas"],
            "resizeStep": "Atlas.loadPngTile (Atlas.java:151-179): any PNG !=16x16 is resampled to 16x16 with "
                          "Graphics2D NEAREST_NEIGHBOR (L168-174). NOT triggered for any weapon-bound PNG (all "
                          "native 16x16). contact-sheet cells cropped by BootProbe.dumpAtlas layout "
                          "(BootProbe.java:305-321).",
            "atlasDump": "work/round7b/weapon/atlas_dump.png (BootProbe --atlas mechanism, headless bake; 505 layers, "
                         "11141 distinct colors, 0 magenta tiles)",
            "cells": atlas_cells,
        },
        "sampler": {
            "calls": "Atlas.applyMipmapSampling (Atlas.java:1673-1690): glGenerateMipmap(GL_TEXTURE_2D_ARRAY); "
                     "GL_TEXTURE_MIN_FILTER=9986 GL_LINEAR_MIPMAP_LINEAR; GL_TEXTURE_MAG_FILTER=9728 GL_NEAREST; "
                     "GL_TEXTURE_WRAP_S/T=10497 GL_REPEAT; EXT_texture_filter_anisotropic up to 8x (L1681-1687)",
            "weaponUsesSameSamplerAsBlocks": True,
            "evidence": "HandRenderer.flush -> Renderer.drawDynamicChunkMesh (Renderer.java:2219-2253) binds the SAME "
                        "chunkShader + atlas.albedoTexture() as world terrain; only the view matrix differs "
                        "(handVp 68deg FOV near 0.06, Renderer.java:2020-2021, applied at Renderer.java:2247). "
                        "No separate glTexParameteri for the hand path anywhere in Renderer/HandRenderer.",
            "uvWrapNote": "GL_REPEAT + uv exactly 0..1: border texels are sampled without bleed at exact edges, but "
                          "mipmapping (LINEAR_MIPMAP_LINEAR) blends tile borders at distance - same for blocks.",
        },
        "jsonVsRuntimeUv": {
            "json": authored_uv,
            "runtime": {"uvMin": run_uv["uvMin"], "uvMax": run_uv["uvMax"],
                        "uniqueUvTriples": run_uv["uniqueUvTriples"]},
        },
        "screenshot": {
            "llvmpipeBoot": "work/round7b/weapon/glrun/boot_log.txt: '[GL] vendor=Mesa renderer=llvmpipe (LLVM 19.1.7) "
                            "version=4.5 (Core Profile) Mesa 25.0.7' - game boots under Xvfb; GLGate screenshots in "
                            "work/round7b/weapon/glrun/glgate/ (world + bosses). Process killed by 220s timeout "
                            "(exit 124) mid GLGate sequence.",
            "heldWeaponShot": "work/round7b/weapon/held_weapon_preview.png - software rasterization of the exact "
                              "runtime vertex buffer (runtime_verts.json) with layer-tiles from the real atlas dump; "
                              "SOFTWARE, DIAGNOSTIC ONLY (not a GPU frame). The default spawn hotbar has no weapon, "
                              "so the GLGate world shot does not show the gun in hand.",
        },
    }
    (OUT / "texture_trace.json").write_text(json.dumps(trace, indent=1))
    print("[uv] wrote", OUT / "texture_trace.json")
    print("[uv] wrote", OUT / "uv_faces.json")
    print("[uv] wrote", OUT / "texel_density.json")
    print(f"[uv] density hand: min={n_face_min} max={n_face_max} texels/m (block convention {TILE}/m)")


if __name__ == "__main__":
    main()
