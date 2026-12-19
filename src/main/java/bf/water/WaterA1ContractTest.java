package bf.water;

import bf.water.WaterOxygenAndTraversal.OxygenResult;
import bf.water.WaterOxygenAndTraversal.OxygenSink;
import bf.water.WaterOxygenAndTraversal.WaterOxygenController;
import bf.water.WaterOxygenAndTraversal.WaterSaveState;
import bf.water.WaterPhysics.BuoyancyResult;
import bf.water.WaterPhysics.CurrentResult;
import bf.water.WaterPhysics.PressureResult;
import java.nio.file.Path;

public final class WaterA1ContractTest {

    private static final class TestO2Sink implements OxygenSink {
        float o2;
        float hp = 100.0f;
        @Override public float getO2Units() { return o2; }
        @Override public void setO2Units(float units) { o2 = units; }
        @Override public void applySuffocationHealthDrain(float hpDelta) { hp -= hpDelta; }
    }

    public static void main(String[] args) {
        Path jsonPath = (args.length > 0) ? Path.of(args[0]) : Path.of("data/water_regions.json");
        boolean jfrLoop = false;
        for (int i = 0; i < args.length; i++) {
            if ("--jfr-loop".equals(args[i])) jfrLoop = true;
        }
        WaterRegionRegistry reg = WaterRegionRegistry.loadFromFile(jsonPath);
        if (!reg.getLastLoadWarning().isEmpty()) {
            System.out.println("LOAD_WARN: " + reg.getLastLoadWarning());
        }

        // G-A1.1 Determinism + radial boundary check
        int a = reg.sampleRegion(1199.9, 30.0, 0.0);
        int b = reg.sampleRegion(1200.0, 30.0, 0.0);
        int c = reg.sampleRegion(2599.9, 30.0, 0.0);
        int d = reg.sampleRegion(2600.0, 30.0, 0.0);
        int bRepeat = reg.sampleRegion(1200.0, 30.0, 0.0);
        System.out.println("G-A1.1 idx(1199.9,1200.0,2599.9,2600.0,repeat)="
                + a + "," + b + "," + c + "," + d + "," + bRepeat);

        // G-A1.2 Buoyancy 3 m drop settle probe @ 20 TPS (dt = 0.05 s)
        BuoyancyResult br = new BuoyancyResult();
        float surfaceY = 40.0f;
        float eqFeetY = surfaceY - WaterPhysics.NEUTRAL_SUBMERGED_FRAC * WaterPhysics.DEFAULT_CAPSULE_HEIGHT_M;
        float feetY = surfaceY + 3.0f;
        float velY = 0.0f;
        float maxOvershoot = 0.0f;
        int settleTick = -1;
        for (int t = 0; t < 400; t++) {
            WaterPhysics.computeBuoyancy(surfaceY, feetY, velY,
                    WaterPhysics.DEFAULT_CAPSULE_HEIGHT_M, t * 0.05, 0.0f, br);
            velY += br.accelY * 0.05f;
            feetY += velY * 0.05f;
            float belowEq = eqFeetY - feetY;
            if (belowEq > maxOvershoot) maxOvershoot = belowEq;
            if (Math.abs(feetY - eqFeetY) <= 0.08f && Math.abs(velY) <= 0.05f) {
                if (settleTick < 0) settleTick = t;
            } else {
                settleTick = -1;
            }
        }
        System.out.println("G-A1.2 settleTimeSec=" + (settleTick >= 0 ? settleTick * 0.05f : -1.0f)
                + " maxOvershootM=" + maxOvershoot);

        // G-A1.3 Current drag ordering
        CurrentResult crBare = new CurrentResult();
        CurrentResult crHydro = new CurrentResult();
        CurrentResult crMag = new CurrentResult();
        int s3Idx = reg.findIndexById("stratum3_abyssal_trench");
        WaterPhysics.computeCurrentField(reg, s3Idx, WaterPhysics.STATE_ADVECTIVE_CURRENT, 0,
                0.8f, 0.0f, 0.0f, 1500.0, 200.0, 1.0, 0, false, crBare);
        WaterPhysics.computeCurrentField(reg, s3Idx, WaterPhysics.STATE_ADVECTIVE_CURRENT, 0,
                0.8f, 0.0f, 0.0f, 1500.0, 200.0, 1.0, 4, false, crHydro);
        WaterPhysics.computeCurrentField(reg, s3Idx, WaterPhysics.STATE_ADVECTIVE_CURRENT, 0,
                0.8f, 0.0f, 0.0f, 1500.0, 200.0, 1.0, 4, true, crMag);
        System.out.println("G-A1.3 driftMs bare=" + crBare.horizontalSpeedMs
                + " hydro=" + crHydro.horizontalSpeedMs
                + " magBoot=" + crMag.horizontalSpeedMs);

        // G-A1.4 O2 duration checks (Tier 1, depth 10 m)
        System.out.println("G-A1.4 bareSec=" + runO2DrainSec(reg, s3Idx, 0, 0)
                + " cellSec=" + runO2DrainSec(reg, s3Idx, 1, 0)
                + " bathy4Sec=" + runO2DrainSec(reg, s3Idx, 0, 4)
                + " bathy3Sec=" + runO2DrainSec(reg, s3Idx, 0, 3));

        // G-A1.6 Additive 1.0 save fallback
        WaterSaveState save = new WaterSaveState();
        save.loadAdditive(reg, null, false, 0.0f, false, 0, false, 0.0f, false, 0.0f);
        System.out.println("G-A1.6 region=" + save.regionId + " idx=" + save.resolvedRegionIdx + " o2=" + save.o2Units);

        // G-A1.5 60 s submerged zero-alloc JFR loop (1200 ticks @ 20 TPS)
        if (jfrLoop) {
            TestO2Sink sink = new TestO2Sink();
            sink.o2 = 4000.0f;
            WaterOxygenController ctrl = new WaterOxygenController();
            OxygenResult or = new OxygenResult();
            PressureResult pr = new PressureResult();
            CurrentResult cr = new CurrentResult();
            int maskSum = 0;
            for (int tick = 0; tick < 1200; tick++) {
                double tSec = tick * 0.05;
                int idx = reg.sampleRegion(1500.0, 30.0, 100.0);
                int tier = reg.getTierAt(idx, 24.0f);
                ctrl.tickHeavyWaterBuffer(0.05f);
                WaterPhysics.computeBuoyancy(54.0f, 30.0f, 0.0f, 1.80f, tSec, 0.0f, br);
                WaterPhysics.computeCurrentField(reg, idx, WaterPhysics.STATE_ADVECTIVE_CURRENT, 0,
                        0.4f, 0.0f, 0.1f, 1500.0, 100.0, tSec, 4, false, cr);
                WaterPhysics.computePressure(reg, idx, 24.0f,
                        ctrl.getActiveHeavyWaterBufferDepthM(), ctrl.heavyWaterSuppressesTier2Step, pr);
                ctrl.tick(sink, reg, idx, tier, true, cr.undertowActive, 1, 4, pr.o2DrainMult, 0.05f, or);
                maskSum ^= WaterOxygenAndTraversal.queryTraversalCapabilities(
                        tier, 1, 4, 4, true, WaterRegion.BLOCK_RIVETED_HULL_PLATE,
                        true, ctrl.heavyWaterRemainingSec, cr.undertowActive,
                        pr.helmetStressCue01, or.suffocating, false);
            }
            System.out.println("G-A1.5 loopTicks=1200 maskSink=" + maskSum);
        }
    }

    private static float runO2DrainSec(WaterRegionRegistry reg, int idx, int cells, int bathyPieces) {
        TestO2Sink sink = new TestO2Sink();
        sink.o2 = WaterOxygenController.computeMaxO2Units(cells);
        WaterOxygenController ctrl = new WaterOxygenController();
        OxygenResult or = new OxygenResult();
        int ticks = 0;
        while (sink.o2 > 0.0f && ticks < 4000) {
            ctrl.tick(sink, reg, idx, WaterRegion.TIER_1_SUBMERGED, true, false,
                    cells, bathyPieces, 1.0f, 0.05f, or);
            ticks++;
        }
        return ticks * 0.05f;
    }
}
