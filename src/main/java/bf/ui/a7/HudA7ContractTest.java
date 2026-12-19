package bf.ui.a7;

import bf.water.WaterOxygenAndTraversal;
import bf.water.WaterOxygenAndTraversal.OxygenResult;
import bf.water.WaterPhysics.CurrentResult;
import bf.water.WaterPhysics.PressureResult;
import bf.water.WaterRegion;

public final class HudA7ContractTest {

    public static void main(String[] args) {
        boolean jfrLoop = false;
        for (int i = 0; i < args.length; i++) {
            if ("--jfr-loop".equals(args[i])) jfrLoop = true;
        }

        testWaterCluster_GA7_1();
        testDirectionalDamageCompass_GA7_2();
        testReduceMotion_GA7_3();
        testGreyscaleStatusShapes_GA7_4();
        testFocusGuard_GA7_6();

        if (jfrLoop) {
            runFiveMinuteJfrLoop_GA7_5();
        }
    }

    private static void testWaterCluster_GA7_1() {
        HudA7Controller hud = new HudA7Controller();
        OxygenResult o2 = new OxygenResult();
        o2.o2Units = 20.0f; o2.maxO2Units = 40.0f; // 50% band
        o2.o2SecondsRemaining = 10.0f; o2.o2DrainPerSec = 2.0f;
        o2.draining = true;

        CurrentResult curr = new CurrentResult();
        curr.velX = 0.0f; curr.velZ = 0.6f; curr.horizontalSpeedMs = 0.6f;

        PressureResult press = new PressureResult();
        press.helmetStressCue01 = 0.50f;

        // Dry without helmet => zero water cluster primitives
        HudSnapshot w = hud.snapshots.beginWrite();
        w.copyFromA1(false, false, false, WaterRegion.TIER_0_SHALLOWS, 0, 0.0f, o2, curr, press);
        w.frameDtMs = 16.6f;
        hud.snapshots.publish();
        hud.updateAndBuildFrame(true);
        int dryCount = countOp(hud.commandRing, HudCommandRing.CMD_ARC_STROKE);

        // Submerged at 24.5 m => O2 arcs + tabular depth + compass + non-red pressure bezel
        w = hud.snapshots.beginWrite();
        w.copyFromA1(true, true, true, WaterRegion.TIER_2_ABYSSAL,
                WaterOxygenAndTraversal.CAP_PRESSURE_WARNING, 24.5f, o2, curr, press);
        w.camForwardX = 0.0f; w.camForwardZ = 1.0f;
        w.camRightX = 1.0f; w.camRightZ = 0.0f;
        w.frameDtMs = 16.6f;
        hud.snapshots.publish();
        hud.updateAndBuildFrame(true);
        int wetArcs = countOp(hud.commandRing, HudCommandRing.CMD_ARC_STROKE);
        int tabChars = countOp(hud.commandRing, HudCommandRing.CMD_TABULAR_CHAR);
        int pressureBezels = countVignette(hud.commandRing, HudCommandRing.VIGNETTE_PRESSURE_BEZEL);
        int band50 = HudA7Controller.o2BandColor(0.50f);
        int band25 = HudA7Controller.o2BandColor(0.25f);
        int band10 = HudA7Controller.o2BandColor(0.10f);
        System.out.println("G-A7.1 dryArcs=" + dryCount + " wetArcs=" + wetArcs
                + " tabChars=" + tabChars + " pressureBezels=" + pressureBezels
                + " bands=" + Integer.toHexString(band50) + "/" + Integer.toHexString(band25)
                + "/" + Integer.toHexString(band10));
    }

    private static void testDirectionalDamageCompass_GA7_2() {
        for (int tp = 0; tp < 2; tp++) {
            boolean thirdPerson = (tp == 1);
            float[] angles = new float[4];
            double[][] dirs = { {0, 10}, {10, 0}, {0, -10}, {-10, 0} }; // N, E, S, W
            for (int d = 0; d < 4; d++) {
                HudA7Controller hud = new HudA7Controller();
                HudSnapshot w = hud.snapshots.beginWrite();
                w.thirdPerson = thirdPerson;
                w.playerX = 0.0; w.playerY = 10.0; w.playerZ = 0.0;
                w.camForwardX = 0.0f; w.camForwardZ = 1.0f;
                w.camRightX = 1.0f; w.camRightZ = 0.0f;
                w.frameDtMs = 16.6f;
                hud.snapshots.publish();
                hud.immersion.recordDamageHit(dirs[d][0], dirs[d][1], 0.0, 0.0, 20.0f, 100.0f);
                hud.updateAndBuildFrame(true);
                angles[d] = firstArcCenterAngle(hud.commandRing);
            }
            System.out.println("G-A7.2 thirdPerson=" + thirdPerson
                    + " anglesRad=" + angles[0] + "," + angles[1] + "," + angles[2] + "," + angles[3]);
        }
    }

    private static void testReduceMotion_GA7_3() {
        HudA7Controller hud = new HudA7Controller();
        HudSnapshot w = hud.snapshots.beginWrite();
        w.headSubmerged = true; w.feetSubmerged = true; w.helmetEquipped = true;
        w.o2Units = 5.0f; w.maxO2Units = 40.0f; w.o2DrainPerSec = 4.0f; w.o2Draining = true;
        w.hp = 15.0f; w.maxHp = 100.0f; w.frameDtMs = 16.6f;
        hud.snapshots.publish();
        hud.updateAndBuildFrame(true); // init prevHeadSubmerged

        // Surface crossing + damage hit while reduceMotion is turned ON
        hud.accessibility.setReduceMotion(true);
        w = hud.snapshots.beginWrite();
        w.headSubmerged = false; w.feetSubmerged = false; w.helmetEquipped = true;
        w.o2Units = 5.0f; w.maxO2Units = 40.0f; w.o2DrainPerSec = 4.0f; w.o2Draining = true;
        w.hp = 15.0f; w.maxHp = 100.0f; w.frameDtMs = 16.6f;
        hud.snapshots.publish();
        hud.immersion.recordDamageHit(12.0, 0.0, 0.0, 0.0, 25.0f, 100.0f);
        hud.updateAndBuildFrame(true);

        boolean ambientZero = (hud.immersion.rippleAlpha01 == 0.0f)
                && (hud.immersion.breathFogAlpha01 == 0.0f)
                && (hud.immersion.dropletAlpha01 == 0.0f)
                && (hud.immersion.heartbeatAlpha01 == 0.0f)
                && (hud.immersion.bubbleEmitCount == 0);
        System.out.println("G-A7.3 ambientAllZero=" + ambientZero
                + " damageArcsRetained=" + hud.immersion.damageCount);
    }

    private static void testGreyscaleStatusShapes_GA7_4() {
        HudAccessibility grey = new HudAccessibility();
        grey.setGreyscalePreview(true);
        int res = 48;
        int[][] masks = new int[HudStatusGlyphs.STATUS_COUNT][res * res];
        int[] fills = new int[HudStatusGlyphs.STATUS_COUNT];
        HudCommandRing ring = new HudCommandRing(64);

        for (int g = 0; g < HudStatusGlyphs.STATUS_COUNT; g++) {
            ring.reset(HudA7Controller.DIRTY_STATUS);
            HudStatusGlyphs.emitGlyph(ring, grey, HudStatusGlyphs.ALL_BITS[g], 0.5f, 0.5f, 0.8f);
            rasterizeMask(ring, masks[g], res);
            int f = 0;
            for (int p = 0; p < masks[g].length; p++) if (masks[g][p] != 0) f++;
            fills[g] = f;
        }
        float maxIoU = 0.0f;
        for (int a = 0; a < HudStatusGlyphs.STATUS_COUNT; a++) {
            for (int b = a + 1; b < HudStatusGlyphs.STATUS_COUNT; b++) {
                int inter = 0, union = 0;
                for (int p = 0; p < res * res; p++) {
                    boolean ba = masks[a][p] != 0;
                    boolean bb = masks[b][p] != 0;
                    if (ba && bb) inter++;
                    if (ba || bb) union++;
                }
                float iou = (union > 0) ? ((float) inter / union) : 0.0f;
                if (iou > maxIoU) maxIoU = iou;
                System.out.println("G-A7.4 pair=" + HudStatusGlyphs.NAMES[a]
                        + "/" + HudStatusGlyphs.NAMES[b] + " IoU=" + iou);
            }
        }
        System.out.println("G-A7.4 maxPairwiseIoU=" + maxIoU + " fill0=" + fills[0]);
    }

    private static void testFocusGuard_GA7_6() {
        HudA7Controller hud = new HudA7Controller();
        boolean ok = true;
        for (int layer = HudCommandRing.LAYER_L0_HUD; layer <= HudCommandRing.LAYER_L4_MODAL; layer++) {
            if (hud.wantsFocus()) ok = false;
            if (hud.consumesInput(layer)) ok = false;
            if (hud.resolveEffectiveInputLayer(layer) != layer) ok = false;
            boolean expectedModal = layer >= HudCommandRing.LAYER_L2_WORKSPACE;
            if (hud.isUpperLayerModalActive(layer) != expectedModal) ok = false;
        }
        System.out.println("G-A7.6 focusGuardOk=" + ok);
    }

    private static void runFiveMinuteJfrLoop_GA7_5() {
        HudA7Controller hud = new HudA7Controller();
        HudObserveOrNone(hud);
        OxygenResult o2 = new OxygenResult();
        CurrentResult curr = new CurrentResult();
        PressureResult press = new PressureResult();
        int frames = 18000; // 5 min @ 60 fps
        int cmdSink = 0;

        for (int f = 0; f < frames; f++) {
            boolean sub = ((f / 300) % 2) == 0;
            o2.o2Units = 5.0f + (f % 35);
            o2.maxO2Units = 40.0f;
            o2.o2DrainPerSec = 2.0f + (f % 3);
            o2.o2SecondsRemaining = o2.o2Units / o2.o2DrainPerSec;
            o2.draining = sub;
            curr.velX = (f % 200) * 0.005f - 0.5f;
            curr.velZ = 0.3f;
            press.helmetStressCue01 = sub ? 0.6f : 0.0f;

            HudSnapshot w = hud.snapshots.beginWrite();
            w.copyFromA1(sub, sub, true, sub ? WaterRegion.TIER_2_ABYSSAL : WaterRegion.TIER_0_SHALLOWS,
                    0, sub ? 28.0f : 0.0f, o2, curr, press);
            w.playerX = 0.0; w.playerY = 10.0; w.playerZ = 0.0;
            w.camForwardX = 0.0f; w.camForwardZ = 1.0f;
            w.camRightX = 1.0f; w.camRightZ = 0.0f;
            w.hp = 20.0f; w.maxHp = 100.0f;
            w.statusMask = (1 << (f % HudStatusGlyphs.STATUS_COUNT));
            w.lightLevel = f % 16;
            w.gloomStripProgress01 = (f % 40) / 40.0f;
            w.frameDtMs = 16.6667f;
            hud.snapshots.publish();

            if (f % 90 == 0) {
                hud.immersion.recordDamageHit((f & 1) == 0 ? 10.0 : -10.0, 4.0, 0.0, 0.0, 18.0f, 100.0f);
            }
            hud.updateAndBuildFrame(false);
            cmdSink ^= hud.commandRing.count;
        }
        System.out.println("G-A7.5 frames=" + frames + " cmdSink=" + cmdSink);
    }

    private static void HudObserveOrNone(HudA7Controller hud) {
        HudA7Controller.HudObserveBuffer.ENABLED = false;
        hud.observe.reset();
    }

    private static int countOp(HudCommandRing ring, int op) {
        int c = 0;
        for (int i = 0; i < ring.count; i++) if (ring.opcode[i] == op) c++;
        return c;
    }

    private static int countVignette(HudCommandRing ring, int shapeKind) {
        int c = 0;
        for (int i = 0; i < ring.count; i++) {
            if (ring.opcode[i] == HudCommandRing.CMD_VIGNETTE_FRAME && ring.auxInt[i] == shapeKind) c++;
        }
        return c;
    }

    private static float firstArcCenterAngle(HudCommandRing ring) {
        for (int i = 0; i < ring.count; i++) {
            if (ring.opcode[i] == HudCommandRing.CMD_ARC_STROKE) {
                return ring.f3[i] + ring.f4[i] * 0.5f;
            }
        }
        return Float.NaN;
    }

    private static void rasterizeMask(HudCommandRing ring, int[] out, int res) {
        for (int i = 0; i < ring.count; i++) {
            int op = ring.opcode[i];
            for (int py = 0; py < res; py++) {
                float y = (py + 0.5f) / res;
                for (int px = 0; px < res; px++) {
                    float x = (px + 0.5f) / res;
                    boolean hit = false;
                    if (op == HudCommandRing.CMD_RECT_FILL) {
                        hit = x >= ring.f0[i] && x <= ring.f0[i] + ring.f2[i]
                                && y >= ring.f1[i] && y <= ring.f1[i] + ring.f3[i];
                    } else if (op == HudCommandRing.CMD_CIRCLE_FILL) {
                        float dx = x - ring.f0[i], dy = y - ring.f1[i];
                        hit = dx * dx + dy * dy <= ring.f2[i] * ring.f2[i];
                    } else if (op == HudCommandRing.CMD_CIRCLE_STROKE) {
                        float dx = x - ring.f0[i], dy = y - ring.f1[i];
                        float dist = (float) Math.sqrt(dx * dx + dy * dy);
                        hit = Math.abs(dist - ring.f2[i]) <= ring.f3[i] * 0.5f;
                    } else if (op == HudCommandRing.CMD_ARC_STROKE) {
                        float dx = x - ring.f0[i], dy = y - ring.f1[i];
                        float dist = (float) Math.sqrt(dx * dx + dy * dy);
                        if (Math.abs(dist - ring.f2[i]) <= ring.f5[i] * 0.5f) {
                            double ang = Math.atan2(dx, -dy);
                            double delta = ang - ring.f3[i];
                            double twoPi = Math.PI * 2.0;
                            while (delta < 0.0) delta += twoPi;
                            while (delta >= twoPi) delta -= twoPi;
                            hit = delta <= ring.f4[i];
                        }
                    } else if (op == HudCommandRing.CMD_LINE) {
                        hit = distToSeg(x, y, ring.f0[i], ring.f1[i], ring.f2[i], ring.f3[i]) <= ring.f4[i] * 0.5f;
                    } else if (op == HudCommandRing.CMD_TRI_FILL) {
                        hit = pointInTri(x, y, ring.f0[i], ring.f1[i], ring.f2[i], ring.f3[i], ring.f4[i], ring.f5[i]);
                    }
                    if (hit) out[py * res + px] = 1;
                }
            }
        }
    }

    private static float distToSeg(float px, float py, float x0, float y0, float x1, float y1) {
        float vx = x1 - x0, vy = y1 - y0;
        float lenSq = vx * vx + vy * vy;
        float t = (lenSq > 1e-8f) ? (((px - x0) * vx + (py - y0) * vy) / lenSq) : 0.0f;
        if (t < 0.0f) t = 0.0f;
        if (t > 1.0f) t = 1.0f;
        float dx = px - (x0 + t * vx), dy = py - (y0 + t * vy);
        return (float) Math.sqrt(dx * dx + dy * dy);
    }

    private static boolean pointInTri(float px, float py, float x0, float y0, float x1, float y1, float x2, float y2) {
        float d1 = (px - x1) * (y0 - y1) - (x0 - x1) * (py - y1);
        float d2 = (px - x2) * (y1 - y2) - (x1 - x2) * (py - y2);
        float d3 = (px - x0) * (y2 - y0) - (x2 - x0) * (py - y0);
        boolean hasNeg = (d1 < 0.0f) || (d2 < 0.0f) || (d3 < 0.0f);
        boolean hasPos = (d1 > 0.0f) || (d2 > 0.0f) || (d3 > 0.0f);
        return !(hasNeg && hasPos);
    }
}
