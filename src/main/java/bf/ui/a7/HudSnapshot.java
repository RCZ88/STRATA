package bf.ui.a7;

import bf.water.WaterOxygenAndTraversal.OxygenResult;
import bf.water.WaterPhysics.CurrentResult;
import bf.water.WaterPhysics.PressureResult;

/**
 * Double-buffered authoritative HUD snapshot (Law 7 — zero heap allocation).
 * Copies directly from A1's emitted outputs without recomputing simulation values.
 */
public final class HudSnapshot {

    public long tickSeq;
    public double simTimeSec;
    public float frameDtMs;

    // A1 authoritative water / O2 / current / pressure fields
    public boolean headSubmerged;
    public boolean feetSubmerged;
    public boolean helmetEquipped;
    public int waterTier;
    public int traversalCapsMask;
    public float o2Units;
    public float maxO2Units;
    public float o2SecondsRemaining;
    public float o2DrainPerSec;
    public boolean o2Draining;
    public boolean o2Suffocating;
    public float depthM;
    public float waterVx;
    public float waterVz;
    public float waterSpeedMs;
    public float helmetStressCue01;

    // Camera horizontal basis & avatar pose (FP & TP handedness-safe)
    public boolean thirdPerson;
    public double playerX;
    public double playerY;
    public double playerZ;
    public float camForwardX;
    public float camForwardZ = 1.0f;
    public float camRightX = 1.0f;
    public float camRightZ;

    // Health, canon 6 statuses, Law 1 Light Law
    public float hp = 100.0f;
    public float maxHp = 100.0f;
    public int statusMask;
    public int lightLevel = 12;
    public float gloomStripProgress01;

    // Active top layer on the 5-layer UI stack (L0..L4)
    public int activeTopLayer = HudCommandRing.LAYER_L0_HUD;

    /** Copies authoritative A1 fields straight into this snapshot — zero recomputation. */
    public void copyFromA1(
            boolean headSub, boolean feetSub, boolean helmetOn,
            int tier, int capsMask, float currentDepthM,
            OxygenResult o2, CurrentResult curr, PressureResult press) {

        this.headSubmerged = headSub;
        this.feetSubmerged = feetSub;
        this.helmetEquipped = helmetOn;
        this.waterTier = tier;
        this.traversalCapsMask = capsMask;
        this.depthM = currentDepthM;

        if (o2 != null) {
            this.o2Units = o2.o2Units;
            this.maxO2Units = o2.maxO2Units;
            this.o2SecondsRemaining = o2.o2SecondsRemaining;
            this.o2DrainPerSec = o2.o2DrainPerSec;
            this.o2Draining = o2.draining;
            this.o2Suffocating = o2.suffocating;
        }
        if (curr != null) {
            this.waterVx = curr.velX;
            this.waterVz = curr.velZ;
            this.waterSpeedMs = curr.horizontalSpeedMs;
        }
        if (press != null) {
            this.helmetStressCue01 = press.helmetStressCue01;
        }
    }

    /** Zero-allocation double buffer: sim thread writes back buffer, publish flips index. */
    public static final class HudSnapshotBuffer {
        private final HudSnapshot[] buffers = new HudSnapshot[] {
            new HudSnapshot(),
            new HudSnapshot()
        };
        private volatile int readIdx;

        public HudSnapshot beginWrite() {
            return buffers[1 - readIdx];
        }

        public void publish() {
            readIdx = 1 - readIdx;
        }

        public HudSnapshot acquireRead() {
            return buffers[readIdx];
        }
    }
}
