package bf.water;

/**
 * Authoritative O2 economy adapter (wraps existing engine O2 hook via OxygenSink),
 * allocation-free traversal capability bitmask (consumed by A4/A7),
 * additive-safe 1.0 save state, observe parallel arrays, and fluid dirty contract.
 */
public final class WaterOxygenAndTraversal {

    // Canon O2 economy: bare 20 s @ 2.0/s = 40 u; Rig O2 Cell (+25 s) = +50 u -> 45 s bare
    public static final float BASE_RIG_O2_UNITS = 40.0f;
    public static final float RIG_O2_CELL_BONUS_UNITS = 50.0f;
    public static final float BATHYSPHERE_DRAIN_MULT = 0.5f;   // 2.0 -> 1.0 /s
    public static final float SURFACE_REFILL_MULT = 3.0f;      // 3x base drain rate
    public static final float DEFAULT_SUFFOCATION_HP_PER_SEC = 5.0f; // non-canon tunable

    // Consumable defaults (Fluids & Cells family — no new item family)
    public static final float DEFAULT_HEAVY_WATER_BUFFER_DEPTH_M = 25.0f;
    public static final float DEFAULT_HEAVY_WATER_DURATION_SEC = 60.0f;

    // Traversal capability bitmask (zero-alloc return for A4 and A7)
    public static final int CAP_WADE               = 1 << 0;
    public static final int CAP_SURFACE_SWIM       = 1 << 1;
    public static final int CAP_DIVE_3D_SWIM       = 1 << 2;
    public static final int CAP_TIER1_VIABLE       = 1 << 3;
    public static final int CAP_CROSS_CURRENT      = 1 << 4;
    public static final int CAP_MAG_BOOT_ANCHOR    = 1 << 5;
    public static final int CAP_MAG_BOOT_EQUIPPED  = 1 << 6;
    public static final int CAP_ABYSSAL_LENS_PING  = 1 << 7;
    public static final int CAP_PRESSURE_BUFFERED  = 1 << 8;
    public static final int CAP_TIER2_VIABLE       = 1 << 9;
    public static final int CAP_CURRENT_RESIST     = 1 << 10;
    public static final int CAP_SUFFOCATING        = 1 << 11;
    public static final int CAP_UNDERTOW_ACTIVE    = 1 << 12;
    public static final int CAP_PRESSURE_WARNING   = 1 << 13;
    public static final int CAP_RECLAIMED_AUDIO    = 1 << 14;

    private WaterOxygenAndTraversal() {
    }

    /**
     * Thin hook onto the EXISTING engine oxygen state — prevents creating a parallel O2 system.
     * Implement on the player/rig O2 holder in the repo.
     */
    public interface OxygenSink {
        float getO2Units();
        void setO2Units(float units);
        void applySuffocationHealthDrain(float hpDelta);
    }

    /** Caller-owned O2 tick output (zero alloc). */
    public static final class OxygenResult {
        public float o2Units;
        public float maxO2Units;
        public float o2DrainPerSec;
        public float o2SecondsRemaining;
        public float suffocationHpDelta;
        public boolean draining;
        public boolean suffocating;
    }

    /** Single authoritative O2 controller driving OxygenSink. Zero hot-path allocation. */
    public static final class WaterOxygenController {
        public float suffocationHpPerSec = DEFAULT_SUFFOCATION_HP_PER_SEC;
        public float heavyWaterRemainingSec;
        public float heavyWaterBufferDepthM;
        public boolean heavyWaterSuppressesTier2Step = true;

        /**
         * Refuses consumption (returning false) rather than destroying an item when
         * an equal-or-stronger buffer is already active.
         */
        public boolean tryConsumeHeavyWaterCell(float bufferDepthM, float durationSec) {
            if (bufferDepthM <= 0.0f || durationSec <= 0.0f) {
                return false;
            }
            if (heavyWaterRemainingSec >= durationSec * 0.9f && heavyWaterBufferDepthM >= bufferDepthM) {
                return false;
            }
            heavyWaterBufferDepthM = bufferDepthM;
            heavyWaterRemainingSec = durationSec;
            return true;
        }

        public float getActiveHeavyWaterBufferDepthM() {
            return (heavyWaterRemainingSec > 0.0f) ? heavyWaterBufferDepthM : 0.0f;
        }

        public void tickHeavyWaterBuffer(float dtSec) {
            if (heavyWaterRemainingSec > 0.0f && dtSec > 0.0f) {
                heavyWaterRemainingSec -= dtSec;
                if (heavyWaterRemainingSec <= 0.0f) {
                    heavyWaterRemainingSec = 0.0f;
                    heavyWaterBufferDepthM = 0.0f;
                }
            }
        }

        public static float computeMaxO2Units(int rigO2CellCount) {
            int cells = (rigO2CellCount > 0) ? rigO2CellCount : 0;
            return BASE_RIG_O2_UNITS + cells * RIG_O2_CELL_BONUS_UNITS;
        }

        public void tick(
                OxygenSink sink,
                WaterRegionRegistry registry, int regionIdx,
                int tier, boolean headSubmerged, boolean undertowActive,
                int rigO2CellCount, int bathyspherePieces,
                float pressureO2Mult, float dtSec,
                OxygenResult out) {

            float dt = (dtSec > 0.0f) ? dtSec : 0.0f;
            float maxO2 = computeMaxO2Units(rigO2CellCount);
            float curO2 = sink.getO2Units();
            if (!Float.isFinite(curO2)) curO2 = maxO2;
            if (curO2 > maxO2) curO2 = maxO2;
            if (curO2 < 0.0f) curO2 = 0.0f;

            float baseRegionDrain = registry.baseO2DrainPerSec[regionIdx];
            float gearTier1Drain = (bathyspherePieces >= 4)
                    ? (baseRegionDrain * BATHYSPHERE_DRAIN_MULT)
                    : baseRegionDrain;

            boolean draining = headSubmerged || tier >= WaterRegion.TIER_1_SUBMERGED || undertowActive;
            out.draining = draining;
            out.maxO2Units = maxO2;

            if (draining) {
                float pMult = (pressureO2Mult >= 1.0f) ? pressureO2Mult : 1.0f;
                float drainRate = gearTier1Drain * pMult;
                float nextO2 = curO2 - drainRate * dt;
                if (nextO2 <= 0.0f) {
                    nextO2 = 0.0f;
                    float hpDelta = suffocationHpPerSec * dt;
                    sink.setO2Units(0.0f);
                    if (hpDelta > 0.0f) {
                        sink.applySuffocationHealthDrain(hpDelta);
                    }
                    out.suffocating = true;
                    out.suffocationHpDelta = hpDelta;
                } else {
                    sink.setO2Units(nextO2);
                    out.suffocating = false;
                    out.suffocationHpDelta = 0.0f;
                }
                out.o2Units = nextO2;
                out.o2DrainPerSec = drainRate;
                out.o2SecondsRemaining = (drainRate > 0.0f) ? (nextO2 / drainRate) : 0.0f;
            } else {
                // Refill at 3x region base rate so bathysphere never slows surface recovery
                float refillRate = baseRegionDrain * SURFACE_REFILL_MULT;
                float nextO2 = curO2 + refillRate * dt;
                if (nextO2 > maxO2) nextO2 = maxO2;
                sink.setO2Units(nextO2);
                out.o2Units = nextO2;
                out.o2DrainPerSec = 0.0f;
                out.o2SecondsRemaining = (gearTier1Drain > 0.0f) ? (nextO2 / gearTier1Drain) : 0.0f;
                out.suffocating = false;
                out.suffocationHpDelta = 0.0f;
            }
        }
    }

    /** Single allocation-free capability query returning bitmask for A4 and A7. */
    public static int queryTraversalCapabilities(
            int tier,
            int rigO2CellCount,
            int bathyspherePieces,
            int vanguardSluicePieces,
            boolean hasMagBoots,
            int contactedBlockId,
            boolean hasAbyssalLens,
            float heavyWaterBufferSec,
            boolean undertowActive,
            float helmetStressCue01,
            boolean suffocating,
            boolean regionReclaimed) {

        int mask = CAP_WADE | CAP_SURFACE_SWIM;
        boolean hasBathy4 = bathyspherePieces >= 4;
        boolean hasSluice4 = vanguardSluicePieces >= 4;
        boolean onAnchorBlock = (contactedBlockId == WaterRegion.BLOCK_RIVETED_HULL_PLATE
                || contactedBlockId == WaterRegion.BLOCK_MAG_RAIL_PLATE);

        if (rigO2CellCount > 0 || hasBathy4) mask |= CAP_DIVE_3D_SWIM;
        if (hasBathy4) mask |= CAP_TIER1_VIABLE;
        if (hasSluice4) mask |= (CAP_CROSS_CURRENT | CAP_CURRENT_RESIST);
        if (hasMagBoots) mask |= CAP_MAG_BOOT_EQUIPPED;
        if (hasMagBoots && onAnchorBlock) mask |= CAP_MAG_BOOT_ANCHOR;
        if (hasAbyssalLens) mask |= CAP_ABYSSAL_LENS_PING;
        if (heavyWaterBufferSec > 0.0f) mask |= CAP_PRESSURE_BUFFERED;
        if (hasBathy4 && (heavyWaterBufferSec > 0.0f || hasMagBoots)) mask |= CAP_TIER2_VIABLE;
        if (suffocating) mask |= CAP_SUFFOCATING;
        if (undertowActive) mask |= CAP_UNDERTOW_ACTIVE;
        if (tier >= WaterRegion.TIER_2_ABYSSAL && helmetStressCue01 > 0.0f) mask |= CAP_PRESSURE_WARNING;
        if (regionReclaimed) mask |= CAP_RECLAIMED_AUDIO;
        return mask;
    }

    /** Additive-safe 1.0 save state container. Missing keys always fall back to SHALLOWS/defaults. */
    public static final class WaterSaveState {
        public String regionId = WaterRegion.DEFAULT_SHALLOWS_ID;
        public int resolvedRegionIdx = WaterRegionRegistry.DEFAULT_SHALLOWS_IDX;
        public float o2Units = BASE_RIG_O2_UNITS;
        public int rigO2CellCount;
        public float heavyWaterRemainingSec;
        public float heavyWaterBufferDepthM;

        /** Call on 1.0 save load; null/missing/invalid keys never throw. */
        public void loadAdditive(
                WaterRegionRegistry registry,
                String savedRegionId,
                boolean hasO2Units, float savedO2Units,
                boolean hasCellCount, int savedCellCount,
                boolean hasHwSec, float savedHwSec,
                boolean hasHwDepth, float savedHwDepth) {

            int cells = (hasCellCount && savedCellCount > 0) ? savedCellCount : 0;
            float maxO2 = WaterOxygenController.computeMaxO2Units(cells);

            this.rigO2CellCount = cells;
            this.regionId = (savedRegionId != null && !savedRegionId.isEmpty())
                    ? savedRegionId
                    : WaterRegion.DEFAULT_SHALLOWS_ID;
            this.resolvedRegionIdx = registry.findIndexById(this.regionId);
            if (this.resolvedRegionIdx == WaterRegionRegistry.DEFAULT_SHALLOWS_IDX) {
                this.regionId = WaterRegion.DEFAULT_SHALLOWS_ID;
            }
            if (hasO2Units && Float.isFinite(savedO2Units)) {
                this.o2Units = Math.max(0.0f, Math.min(maxO2, savedO2Units));
            } else {
                this.o2Units = maxO2;
            }
            this.heavyWaterRemainingSec = (hasHwSec && Float.isFinite(savedHwSec) && savedHwSec > 0.0f)
                    ? savedHwSec : 0.0f;
            this.heavyWaterBufferDepthM = (hasHwDepth && Float.isFinite(savedHwDepth) && savedHwDepth > 0.0f && this.heavyWaterRemainingSec > 0.0f)
                    ? savedHwDepth : 0.0f;
        }
    }

    /**
     * Observe instrumentation matching existing parallel-array shape:
     * one `if (ENABLED)` branch per hook, serialization ONLY on flush.
     */
    public static final class WaterObserveBuffer {
        public static boolean ENABLED = false;

        public final float[] o2SecondsRemaining;
        public final float[] o2DrainPerSec;
        public int count;

        public WaterObserveBuffer(int maxFrames) {
            int cap = Math.max(1, maxFrames);
            this.o2SecondsRemaining = new float[cap];
            this.o2DrainPerSec = new float[cap];
        }

        public void reset() {
            count = 0;
        }

        public void record(float secondsRemaining, float drainPerSec) {
            if (!ENABLED) return;
            if (count < o2SecondsRemaining.length) {
                o2SecondsRemaining[count] = secondsRemaining;
                o2DrainPerSec[count] = drainPerSec;
                count++;
            }
        }

        /** Flush-time only (not hot path). */
        public void flushJsonInto(StringBuilder out) {
            out.append("\"o2SecondsRemaining\":[");
            for (int i = 0; i < count; i++) {
                if (i > 0) out.append(',');
                out.append(o2SecondsRemaining[i]);
            }
            out.append("],\"o2DrainPerSec\":[");
            for (int i = 0; i < count; i++) {
                if (i > 0) out.append(',');
                out.append(o2DrainPerSec[i]);
            }
            out.append(']');
        }
    }

    /**
     * Fluid sidecar packing & dirty-flag contract.
     * GAP: verify exact bit shifts against live fluid sidecar before wiring.
     * Flow-byte-only ticks mark meshDirty ONLY — never giDirty, never StructuralSystem.revalidate.
     */
    public static final class FluidDirtyContract {
        public static final int STATE_SHIFT = 0;
        public static final int DEPTH_SHIFT = 2;
        public static final int AZIMUTH_SHIFT = 6;

        public static int unpackState(int fluidByte) {
            return (fluidByte >>> STATE_SHIFT) & 0x3;
        }

        public static int unpackDepth(int fluidByte) {
            return (fluidByte >>> DEPTH_SHIFT) & 0xF;
        }

        public static int unpackAzimuth(int fluidByte) {
            return (fluidByte >>> AZIMUTH_SHIFT) & 0x3;
        }

        public static int pack(int state, int depth1to15, int azimuth) {
            return ((state & 0x3) << STATE_SHIFT)
                    | ((depth1to15 & 0xF) << DEPTH_SHIFT)
                    | ((azimuth & 0x3) << AZIMUTH_SHIFT);
        }

        public interface FlowDirtyTarget {
            /** MUST set meshDirty=true ONLY. Never giDirty, never StructuralSystem.revalidate. */
            void markMeshDirtyOnly(int chunkX, int chunkY, int chunkZ);
        }

        public static void notifyFlowByteChanged(FlowDirtyTarget target, int chunkX, int chunkY, int chunkZ) {
            target.markMeshDirtyOnly(chunkX, chunkY, chunkZ);
        }
    }
}
