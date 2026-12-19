#!/usr/bin/env python3
"""W2 capture analyzer - reads observe.json captures and prints the gate evidence.

Usage: python3 analyze_capture.py <dir> [--attack-gate]
"""
import json, sys, math

path = sys.argv[1]
d = json.load(open(f"{path}/observe.json"))
frames = d.get("frames", [])
print(f"== {d.get('note','')[:140]}")
print(f"   glRenderer={d.get('glRenderer')}")
print(f"   frames={len(frames)} clipEvents={d.get('clipEventsRecorded')}")

# submission stats
n = len(frames)
rig = sum(1 for f in frames if f.get("rigSubmitted"))
hand = sum(1 for f in frames if f.get("handSubmitted"))
skips = {}
orient = {}
fpclip = {}
for f in frames:
    skips[f.get("skipReason")] = skips.get(f.get("skipReason"), 0) + 1
    orient[f.get("heldOrientationSource")] = orient.get(f.get("heldOrientationSource"), 0) + 1
    fpclip[f.get("fpClipName")] = fpclip.get(f.get("fpClipName"), 0) + 1
print(f"   rigSubmitted {rig}/{n}  handSubmitted {hand}/{n}")
print(f"   skipReason: {skips}")
print(f"   heldOrientationSource: {orient}")
print(f"   fpClipName: {fpclip}")
print(f"   handSocketName set: {sum(1 for f in frames if f.get('handSocketName'))}/{n}")

# clip events by entity
events = d.get("clipEvents", [])
by_entity = {}
for e in events:
    by_entity.setdefault(e["entityId"], []).append((e["tick"], e["frame"], e["name"]))
print(f"   clip events by entityId:")
for eid, evs in sorted(by_entity.items()):
    names = [n for _, _, n in evs]
    print(f"     {eid}: {len(evs)} events -> {sorted(set(names))}")

# player lane detail (entityId 0)
if 0 in by_entity:
    print(f"   PLAYER lane (entityId 0) event order: {[n for _,_,n in by_entity[0]]}")

# the attack-orientation gate: player clip time -> heldTip trace
if "--attack-gate" in sys.argv:
    pts = []
    for f in frames:
        if f.get("playerClipName") and f.get("heldTip"):
            pts.append((f["playerClipTimeMs"], tuple(f["heldTip"]), f.get("heldOrientationSource")))
    # sample at the gate times: t=0/171/270/450 ms
    targets = [0.0, 171.0, 270.0, 450.0]
    print("   held TIP trace (socket-forward ray, 0.45 m) at the gate sample times:")
    chosen = []
    for t in targets:
        best = min(pts, key=lambda p: abs(p[0] - t))
        chosen.append((t, best))
    last = None
    arc = 0.0
    for t, (tt, tip, src) in chosen:
        print(f"     t={t:6.0f}ms (frame clip {tt:6.1f}ms) tip=({tip[0]:7.3f}, {tip[1]:7.3f}, {tip[2]:7.3f}) src={src}")
    for i in range(1, len(pts)):
        a, b = pts[i - 1][1], pts[i][1]
        arc += math.dist(a, b)
    span = math.dist(pts[0][1], pts[-1][1]) if len(pts) > 1 else 0.0
    print(f"   tip path length={arc:.3f} m over {len(pts)} frames; straight-line span={span:.3f} m")
    print(f"   ARC check: path > 1.6x span and >3 frames with distinct positions = arc, not a straight line")

# dodge gate: iframes over time
if "--dodge-gate" in sys.argv:
    dodge = [(f["frame"], f.get("playerDodgeTicks", 0), f.get("playerIframes", 0),
              f.get("playerClipName"), f.get("hitStopMs"), f.get("cameraTrauma"), f.get("cameraRollDeg"))
             for f in frames if (f.get("playerDodgeTicks", 0) or f.get("playerIframes", 0))]
    print(f"   frames with dodge/iframes active: {len(dodge)}")
    for row in dodge[:14]:
        print(f"     frame {row[0]:3d} dodgeTicks={row[1]} iframes={row[2]} clip={row[3]} hitStopMs={row[4]} trauma={row[5]:.3f} roll={row[6]:.2f}")
    act = [r for r in frames if r.get("playerIframes", 0) > 0]
    if act:
        print(f"   i-frames positive on frames {act[0]['frame']}..{act[-1]['frame']} ({len(act)} frames)")
        print(f"   at ~10 fps, 20 ticks = 1000ms -> i-frame window ms ~= {len(act)*100}ms of the 2000ms tail; check 100-300ms window")

# idle-steady: median draws+tris over the tail (discard first 200 frames)
if "--idle" in sys.argv:
    tail = frames[200:]
    if tail:
        draws = sorted(f["drawCalls"] for f in tail)
        tris = sorted(f["tris"] for f in tail)
        med_d = draws[len(draws)//2]
        med_t = tris[len(tris)//2]
        el = sorted(f["elapsedNs"] for f in tail)
        print(f"   tail frames={len(tail)} (discarded {len(frames)-len(tail)})")
        print(f"   MEDIAN draws={med_d}  MEDIAN tris={med_t}")
        print(f"   median frame ms={el[len(el)//2]/1e6:.1f}  p99 frame ms={el[int(len(el)*0.99)]/1e6:.1f}")
