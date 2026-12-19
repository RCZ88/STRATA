package bf.ui.a7;

import bf.water.WaterPhysics;
import bf.water.WaterRegion;
import bf.ui.a7.HudSnapshot.HudSnapshotBuffer;

/**
 * Authoritative L0 HUD controller for Agent A7:
 *  - Water Instrument Cluster (O2 arc 50/25/10%, tabular depth, current compass, pressure bezel >20m)
 *  - Directional Damage Arcs (400 ms, FP & TP, camera-basis projected)
 *  - Event-driven Immersion Layer (delegating audio duck to A2 by default)
 *  - 6 Canon Status Glyphs (distinct shapes, icon-only rare utility)
 *  - Law 1 Light Law indicator (<=7 Gloom / >=12 safe + 2.0s strip progress)
 *  - 64-bit dirty masks, zero-alloc tabular formatting, strict L0 non-focus guard (Law 7).
 */
public final class HudA7Controller {

    // 64-bit dirty mask bits
    public static final long DIRTY_O2_ARC          = 1L << 0;
    public static final long DIRTY_DEPTH           = 1L << 1;
    public static final long DIRTY_CURRENT         = 1L << 2;
    public static final long DIRTY_PRESSURE        = 1L << 3;
    public static final long DIRTY_DAMAGE          = 1L << 4;
    public static final long DIRTY_RIPPLE          = 1L << 5;
    public static final long DIRTY_BREATH_FOG      = 1L << 6;
    public static final long DIRTY_BUBBLES         = 1L << 7;
    public static final long DIRTY_DROPLETS        = 1L << 8;
    public static final long DIRTY_HEARTBEAT       = 1L << 9;
    public static final long DIRTY_STATUS          = 1L << 10;
    public static final long DIRTY_LIGHT_LAW       = 1L << 11;
    public static final long DIRTY_ACCESSIBILITY   = 1L << 12;
    public static final long DIRTY_ALL             = (1L << 13) - 1L;

    // STRATA survey palette anchors (mapped via HudAccessibility CVD remapper)
    public static final int COL_NOMINAL_TEAL     = 0xFF66F0FF; // O2 > 50%, abyssal_teal
    public static final int COL_CAUTION_AMBER    = 0xFFFFB830; // O2 25..50%, hv_arc_amber
    public static final int COL_CRITICAL_ORANGE  = 0xFFFF6A1A; // O2 10..25%, thermal_slag_orange
    public static final int COL_URGENT_RED       = 0xFFE63946; // O2 <= 10% arc / damage arc ONLY
    public static final int COL_STEEL_FRAME      = 0xFF3A3F45; // soot_basalt_steel
    public static final int COL_TITANIUM         = 0xFFC9D1D9; // titanium_silver
    public static final int COL_BRASS            = 0xFFC79A4B; // brushed_brass
    public static final int COL_LUMEN_WHITE      = 0xFFFFD9A0; // lumen_white (>=12 safe)
    public static final int COL_GLOOM_VIOLET     = 0xFF6A249E; // gloom_violet (<=7 / pressure bezel)
    public static final int COL_PRESSURE_BEZEL   = 0xFF2B3440; // cool deep steel (NOT red flash)
    public static final int COL_BREATH_FOG       = 0xFFD9E6EE; // pale condensation
    public static final int COL_DROPLET          = 0xFF9EE8F5; // water sheen

    // Relevancy-scaled layout constants (normalized screen coords; critical reads largest)
    public static final float O2_ARC_CX = 0.87f;
    public static final float O2_ARC_CY = 0.82f;
    public static final float O2_ARC_RADIUS = 0.072f;     // primary critical gauge
    public static final float DEPTH_RIGHT_X = 0.905f;
    public static final float DEPTH_CY = 0.835f;          // secondary tabular readout
    public static final float CURRENT_CX = 0.76f;
    public static final float CURRENT_CY = 0.84f;
    public static final float CURRENT_RADIUS = 0.032f;    // compact directional needle
    public static final float DAMAGE_RING_RADIUS = 0.24f; // prominent reticle-edge signal
    public static final float DAMAGE_ARC_SWEEP = 0.62f;   // ~35 deg arc segment
    public static final float LIGHT_BADGE_CX = 0.50f;
    public static final float LIGHT_BADGE_CY = 0.055f;
    public static final float STATUS_START_X = 0.055f;
    public static final float STATUS_Y = 0.88f;
    public static final float STATUS_SIZE = 0.026f;       // compact icon-only rare utilities
    public static final float STATUS_STEP_X = 0.036f;

    public final HudSnapshotBuffer snapshots = new HudSnapshotBuffer();
    public final HudAccessibility accessibility = new HudAccessibility();
    public final HudImmersionState immersion = new HudImmersionState();
    public final HudCommandRing commandRing = new HudCommandRing(HudCommandRing.DEFAULT_CAPACITY);
    public final HudObserveBuffer observe = new HudObserveBuffer(2048);

    // Preallocated scratch for zero-alloc tabular digits
    private final char[] digitScratch = new char[16];

    // Previous-frame state for exact 64-bit dirty masks
    private boolean prevShowWater;
    private float prevO2Sec = -1.0f;
    private float prevO2Frac = -1.0f;
    private float prevDepthM = -1.0f;
    private float prevWaterVx;
    private float prevWaterVz;
    private float prevStress;
    private int prevStatusMask;
    private int prevLightLevel = -1;
    private float prevStripProg = -1.0f;
    private long prevSettingsVer = -1L;
    private boolean prevHadDamage;
    private boolean prevHadRipple;
    private boolean prevHadFog;
    private boolean prevHadBubbles;
    private boolean prevHadDroplets;
    private boolean prevHadHeartbeat;

    public long lastDirtyMask;

    // ─── Layer / Focus Guard (G-A7.6) ─────────────────────────────────────────

    /** L0 HUD never requests or steals focus from L2/L3/L4. */
    public boolean wantsFocus() {
        return false;
    }

    /** L0 HUD never consumes keyboard/mouse input regardless of active layer. */
    public boolean consumesInput(int activeTopLayer) {
        return false;
    }

    /** Pass-through invariant: input routing always remains on activeTopLayer. */
    public int resolveEffectiveInputLayer(int activeTopLayer) {
        return activeTopLayer;
    }

    public boolean isUpperLayerModalActive(int activeTopLayer) {
        return activeTopLayer >= HudCommandRing.LAYER_L2_WORKSPACE;
    }

    // ─── Main Per-Frame Entry Point (Law 7: zero heap allocation) ─────────────

    public void updateAndBuildFrame(boolean forceFullRedraw) {
        HudSnapshot snap = snapshots.acquireRead();
        immersion.update(snap, accessibility, snap.frameDtMs);

        boolean showWater = snap.headSubmerged || snap.feetSubmerged || snap.helmetEquipped;
        float o2Frac = (snap.maxO2Units > 0.0f) ? clamp01(snap.o2Units / snap.maxO2Units) : 1.0f;

        long dirty = computeDirtyMask(snap, showWater, o2Frac);
        lastDirtyMask = dirty;

        if (!forceFullRedraw && dirty == 0L) {
            observe.record(immersion.damageCount, immersion.rippleAlpha01, immersion.breathFogAlpha01,
                    immersion.dropletAlpha01, immersion.heartbeatAlpha01, immersion.bubbleEmitCount,
                    snap.o2SecondsRemaining, snap.depthM);
            return;
        }

        commandRing.reset(forceFullRedraw ? DIRTY_ALL : dirty);

        // 1. Pressure frame vignette (depth > 20 m, cool steel/violet bezel — NOT red flash)
        if (showWater && accessibility.isEnabled(HudAccessibility.FLAG_WATER_PRESSURE_VIGNETTE)
                && snap.depthM > WaterRegion.SUBMERGED_MAX_DEPTH_M && snap.helmetStressCue01 > 0.0f) {
            int bezelColor = accessibility.mapColor(HudAccessibility.withAlpha01(
                    COL_PRESSURE_BEZEL, 0.22f + 0.50f * snap.helmetStressCue01));
            commandRing.pushVignetteFrame(HudCommandRing.VIGNETTE_PRESSURE_BEZEL,
                    snap.helmetStressCue01, 0.78f - 0.14f * snap.helmetStressCue01, 0.22f, bezelColor);
            // Subtle violet corner tick marks at high pressure
            int tickCol = accessibility.mapColor(HudAccessibility.withAlpha01(
                    COL_GLOOM_VIOLET, 0.45f + 0.45f * snap.helmetStressCue01));
            commandRing.pushLine(0.03f, 0.05f, 0.08f, 0.05f, 0.004f, tickCol);
            commandRing.pushLine(0.03f, 0.05f, 0.03f, 0.11f, 0.004f, tickCol);
            commandRing.pushLine(0.97f, 0.05f, 0.92f, 0.05f, 0.004f, tickCol);
            commandRing.pushLine(0.97f, 0.05f, 0.97f, 0.11f, 0.004f, tickCol);
            commandRing.pushStaticLabel(0.50f, 0.945f, 0.85f, HudCommandRing.LABEL_BARO, tickCol);
        }

        // 2. Event-driven immersion effects (all strictly zero when reduceMotion ON)
        if (immersion.heartbeatAlpha01 > 0.0f) {
            int hbCol = accessibility.mapColor(HudAccessibility.withAlpha01(COL_URGENT_RED, immersion.heartbeatAlpha01));
            commandRing.pushVignetteFrame(HudCommandRing.VIGNETTE_HEARTBEAT,
                    immersion.heartbeatAlpha01, 0.72f, 0.28f, hbCol);
        }
        if (immersion.breathFogAlpha01 > 0.0f) {
            int fogCol = accessibility.mapColor(HudAccessibility.withAlpha01(COL_BREATH_FOG, immersion.breathFogAlpha01));
            commandRing.pushVignetteFrame(HudCommandRing.VIGNETTE_BREATH_FOG,
                    immersion.breathFogAlpha01, 0.64f, 0.36f, fogCol);
        }
        if (immersion.rippleAlpha01 > 0.0f) {
            int ripCol = accessibility.mapColor(HudAccessibility.withAlpha01(COL_NOMINAL_TEAL, immersion.rippleAlpha01));
            commandRing.pushRippleRing(0.50f, 0.50f, immersion.rippleRadiusNorm, 0.0045f, immersion.rippleAlpha01, ripCol);
        }
        if (immersion.dropletAlpha01 > 0.0f) {
            int dCol = accessibility.mapColor(HudAccessibility.withAlpha01(COL_DROPLET, immersion.dropletAlpha01 * 0.85f));
            for (int i = 0; i < HudImmersionState.DROPLET_COUNT; i++) {
                commandRing.pushDroplet(
                        HudImmersionState.DROPLET_X[i], HudImmersionState.DROPLET_Y[i],
                        HudImmersionState.DROPLET_RX[i], HudImmersionState.DROPLET_RY[i],
                        immersion.dropletAlpha01, dCol);
            }
        }
        for (int i = 0; i < immersion.bubbleEmitCount; i++) {
            int bCol = accessibility.mapColor(HudAccessibility.withAlpha01(COL_NOMINAL_TEAL, 0.70f));
            commandRing.pushCircleStroke(
                    immersion.bubbleX[i], immersion.bubbleY[i], immersion.bubbleSize[i], 0.002f, bCol);
        }

        // 3. Water Instrument Cluster (ONLY when submerged or helmet-equipped)
        if (showWater) {
            emitWaterCluster(snap, o2Frac);
        }

        // 4. Law 1 Light Law indicator (visible dry or wet so player learns rule in-screen)
        if (accessibility.isEnabled(HudAccessibility.FLAG_LIGHT_LAW_INDICATOR)) {
            emitLightLawIndicator(snap);
        }

        // 5. Status glyphs (6 distinct shapes, icon-only rare utility)
        if (accessibility.isEnabled(HudAccessibility.FLAG_STATUS_GLYPHS) && snap.statusMask != 0) {
            emitStatusGlyphs(snap.statusMask);
        }

        // 6. Directional damage arcs (400 ms, FP & TP, NEVER hidden by reduceMotion)
        if (accessibility.isEnabled(HudAccessibility.FLAG_DIRECTIONAL_DAMAGE) && immersion.damageCount > 0) {
            emitDirectionalDamage(snap);
        }

        observe.record(immersion.damageCount, immersion.rippleAlpha01, immersion.breathFogAlpha01,
                immersion.dropletAlpha01, immersion.heartbeatAlpha01, immersion.bubbleEmitCount,
                snap.o2SecondsRemaining, snap.depthM);
    }

    private void emitWaterCluster(HudSnapshot snap, float o2Frac) {
        // O2 Arc (largest instrument — colour shifts at 50% / 25% / 10% + stroke weight steps)
        if (accessibility.isEnabled(HudAccessibility.FLAG_WATER_O2_ARC)) {
            int rawBandColor = o2BandColor(o2Frac);
            float stroke = o2BandStroke(o2Frac);
            int arcColor = accessibility.mapColor(rawBandColor);
            int trackColor = accessibility.mapColor(HudAccessibility.withAlpha01(COL_STEEL_FRAME, 0.70f));

            // Full 270-deg survey dial track (-135 deg -> +135 deg)
            float startRad = (float) (-Math.PI * 0.75);
            float maxSweep = (float) (Math.PI * 1.5);
            commandRing.pushArcStroke(O2_ARC_CX, O2_ARC_CY, O2_ARC_RADIUS, startRad, maxSweep, 0.0045f, trackColor);
            if (o2Frac > 0.0f) {
                commandRing.pushArcStroke(O2_ARC_CX, O2_ARC_CY, O2_ARC_RADIUS, startRad, maxSweep * o2Frac, stroke, arcColor);
            }
            // Non-hue threshold ticks at 50% / 25% / 10%
            emitDialTick(O2_ARC_CX, O2_ARC_CY, O2_ARC_RADIUS, startRad + maxSweep * 0.50f, 0.008f, trackColor);
            emitDialTick(O2_ARC_CX, O2_ARC_CY, O2_ARC_RADIUS, startRad + maxSweep * 0.25f, 0.011f, arcColor);
            emitDialTick(O2_ARC_CX, O2_ARC_CY, O2_ARC_RADIUS, startRad + maxSweep * 0.10f, 0.014f, arcColor);

            // Authoritative seconds remaining (tabular fixed-advance digits)
            commandRing.pushStaticLabel(O2_ARC_CX, O2_ARC_CY - 0.026f, 0.90f, HudCommandRing.LABEL_O2,
                    accessibility.mapColor(COL_TITANIUM));
            emitTabularFloat1Dec(snap.o2SecondsRemaining, O2_ARC_CX + 0.036f, O2_ARC_CY - 0.002f,
                    0.011f, 0.022f, 's', arcColor);
        }

        // Depth readout in metres (tabular figures)
        if (accessibility.isEnabled(HudAccessibility.FLAG_WATER_DEPTH)) {
            int depthCol = accessibility.mapColor(
                    snap.depthM > WaterRegion.SUBMERGED_MAX_DEPTH_M ? COL_CAUTION_AMBER : COL_TITANIUM);
            commandRing.pushStaticLabel(DEPTH_RIGHT_X - 0.030f, DEPTH_CY + 0.024f, 0.72f,
                    HudCommandRing.LABEL_DEPTH, accessibility.mapColor(COL_STEEL_FRAME | 0xFF606060));
            emitTabularFloat1Dec(snap.depthM, DEPTH_RIGHT_X, DEPTH_CY + 0.044f,
                    0.010f, 0.020f, 'm', depthCol);
        }

        // Current direction compass needle (driven by authoritative waterVx/waterVz in camera frame)
        if (accessibility.isEnabled(HudAccessibility.FLAG_WATER_CURRENT_COMPASS)) {
            int ringCol = accessibility.mapColor(COL_STEEL_FRAME);
            int needleCol = accessibility.mapColor(COL_NOMINAL_TEAL);
            commandRing.pushCircleStroke(CURRENT_CX, CURRENT_CY, CURRENT_RADIUS, 0.003f, ringCol);
            commandRing.pushStaticLabel(CURRENT_CX, CURRENT_CY + CURRENT_RADIUS + 0.016f, 0.70f,
                    HudCommandRing.LABEL_CURR, accessibility.mapColor(COL_TITANIUM));

            double speedSq = (double) snap.waterVx * snap.waterVx + (double) snap.waterVz * snap.waterVz;
            if (speedSq > 1e-6) {
                float relF = snap.waterVx * snap.camForwardX + snap.waterVz * snap.camForwardZ;
                float relR = snap.waterVx * snap.camRightX + snap.waterVz * snap.camRightZ;
                float angle = (float) Math.atan2(relR, relF);
                float sx = WaterPhysics.sinLut(angle);
                float cy = WaterPhysics.cosLut(angle);
                float tipX = CURRENT_CX + sx * (CURRENT_RADIUS * 0.86f);
                float tipY = CURRENT_CY - cy * (CURRENT_RADIUS * 0.86f);
                float tailX = CURRENT_CX - sx * (CURRENT_RADIUS * 0.36f);
                float tailY = CURRENT_CY + cy * (CURRENT_RADIUS * 0.36f);
                commandRing.pushLine(tailX, tailY, tipX, tipY, 0.0038f, needleCol);
                // Arrowhead chevron at needle tip
                float px = cy * 0.006f;
                float py = sx * 0.006f;
                float bx = CURRENT_CX + sx * (CURRENT_RADIUS * 0.56f);
                float by = CURRENT_CY - cy * (CURRENT_RADIUS * 0.56f);
                commandRing.pushTriFill(tipX, tipY, bx + px, by + py, bx - px, by - py, needleCol);
            } else {
                commandRing.pushCircleFill(CURRENT_CX, CURRENT_CY, 0.004f, ringCol);
            }
        }
    }

    private void emitLightLawIndicator(HudSnapshot snap) {
        if (snap.lightLevel >= 12) {
            int col = accessibility.mapColor(COL_LUMEN_WHITE);
            float r = 0.013f;
            // Solid radiant diamond + 4 short rays (>= 12 safe / Gloomed strip zone)
            commandRing.pushTriFill(LIGHT_BADGE_CX, LIGHT_BADGE_CY - r, LIGHT_BADGE_CX - r, LIGHT_BADGE_CY,
                    LIGHT_BADGE_CX + r, LIGHT_BADGE_CY, col);
            commandRing.pushTriFill(LIGHT_BADGE_CX, LIGHT_BADGE_CY + r, LIGHT_BADGE_CX - r, LIGHT_BADGE_CY,
                    LIGHT_BADGE_CX + r, LIGHT_BADGE_CY, col);
            commandRing.pushStaticLabel(LIGHT_BADGE_CX + 0.042f, LIGHT_BADGE_CY, 0.78f,
                    HudCommandRing.LABEL_LIGHT_SAFE, col);
            if ((snap.statusMask & HudStatusGlyphs.STATUS_GLOOMED) != 0 && snap.gloomStripProgress01 > 0.0f) {
                commandRing.pushArcStroke(LIGHT_BADGE_CX, LIGHT_BADGE_CY, 0.020f, 0.0f,
                        (float) (Math.PI * 2.0) * clamp01(snap.gloomStripProgress01), 0.003f, col);
            }
        } else if (snap.lightLevel <= 7) {
            int col = accessibility.mapColor(COL_GLOOM_VIOLET);
            int rim = accessibility.mapColor(COL_TITANIUM);
            float s = 0.022f;
            // Heavy shrouded Gloom warning badge (<= 7)
            commandRing.pushRectFill(LIGHT_BADGE_CX - s * 0.5f, LIGHT_BADGE_CY - s * 0.5f, s, s, col);
            commandRing.pushCircleStroke(LIGHT_BADGE_CX, LIGHT_BADGE_CY, s * 0.65f, 0.0025f, rim);
            commandRing.pushStaticLabel(LIGHT_BADGE_CX + 0.048f, LIGHT_BADGE_CY, 0.78f,
                    HudCommandRing.LABEL_LIGHT_GLOOM, rim);
        } else {
            int col = accessibility.mapColor(COL_TITANIUM);
            commandRing.pushCircleStroke(LIGHT_BADGE_CX, LIGHT_BADGE_CY, 0.009f, 0.002f, col);
            commandRing.pushStaticLabel(LIGHT_BADGE_CX + 0.032f, LIGHT_BADGE_CY, 0.70f,
                    HudCommandRing.LABEL_LIGHT_MID, col);
        }
    }

    private void emitStatusGlyphs(int statusMask) {
        float x = STATUS_START_X;
        for (int i = 0; i < HudStatusGlyphs.STATUS_COUNT; i++) {
            int bit = HudStatusGlyphs.ALL_BITS[i];
            if ((statusMask & bit) != 0) {
                HudStatusGlyphs.emitGlyph(commandRing, accessibility, bit, x, STATUS_Y, STATUS_SIZE);
                x += STATUS_STEP_X;
            }
        }
    }

    private void emitDirectionalDamage(HudSnapshot snap) {
        for (int i = 0; i < immersion.damageCount; i++) {
            float dx = (float) (immersion.damageSrcX[i] - immersion.damageVicX[i]);
            float dz = (float) (immersion.damageSrcZ[i] - immersion.damageVicZ[i]);
            float relF = dx * snap.camForwardX + dz * snap.camForwardZ;
            float relR = dx * snap.camRightX + dz * snap.camRightZ;
            float angle = (float) Math.atan2(relR, relF);
            float timeAlpha = clamp01(immersion.damageRemainingMs[i] / HudImmersionState.DAMAGE_ARC_DURATION_MS);
            float alpha = timeAlpha * immersion.damageIntensity01[i];
            int color = accessibility.mapColor(HudAccessibility.withAlpha01(COL_URGENT_RED, alpha));
            float stroke = 0.008f + 0.008f * immersion.damageIntensity01[i];
            commandRing.pushArcStroke(0.50f, 0.50f, DAMAGE_RING_RADIUS,
                    angle - DAMAGE_ARC_SWEEP * 0.5f, DAMAGE_ARC_SWEEP, stroke, color);
        }
    }

    private void emitDialTick(float cx, float cy, float r, float angleRad, float len, int color) {
        float sx = WaterPhysics.sinLut(angleRad);
        float cyDir = WaterPhysics.cosLut(angleRad);
        commandRing.pushLine(
                cx + sx * (r - len * 0.5f), cy - cyDir * (r - len * 0.5f),
                cx + sx * (r + len * 0.5f), cy - cyDir * (r + len * 0.5f),
                0.0025f, color);
    }

    /** Zero-allocation right-aligned fixed-width 1-decimal tabular emission. */
    private void emitTabularFloat1Dec(
            float value, float rightEdgeX, float centerY,
            float cellW, float cellH, char unitChar, int color) {

        float safe = Float.isFinite(value) ? value : 0.0f;
        boolean neg = safe < 0.0f;
        float mag = Math.abs(safe);
        if (mag > 9999.9f) mag = 9999.9f;
        long tenths = Math.round((double) mag * 10.0);

        int len = 0;
        if (unitChar != 0) {
            digitScratch[len++] = unitChar;
        }
        digitScratch[len++] = (char) ('0' + (int) (tenths % 10L));
        digitScratch[len++] = '.';
        long whole = tenths / 10L;
        do {
            digitScratch[len++] = (char) ('0' + (int) (whole % 10L));
            whole /= 10L;
        } while (whole > 0L && len < digitScratch.length - 1);
        if (neg && tenths > 0L && len < digitScratch.length) {
            digitScratch[len++] = '-';
        }

        float startX = rightEdgeX - (len - 0.5f) * cellW;
        for (int i = 0; i < len; i++) {
            char ch = digitScratch[len - 1 - i];
            commandRing.pushTabularChar(startX + i * cellW, centerY, cellW, cellH, ch, color);
        }
    }

    public static int o2BandColor(float o2Frac) {
        if (o2Frac <= 0.10f) return COL_URGENT_RED;
        if (o2Frac <= 0.25f) return COL_CRITICAL_ORANGE;
        if (o2Frac <= 0.50f) return COL_CAUTION_AMBER;
        return COL_NOMINAL_TEAL;
    }

    public static float o2BandStroke(float o2Frac) {
        if (o2Frac <= 0.10f) return 0.0110f;
        if (o2Frac <= 0.25f) return 0.0090f;
        if (o2Frac <= 0.50f) return 0.0075f;
        return 0.0060f;
    }

    private long computeDirtyMask(HudSnapshot snap, boolean showWater, float o2Frac) {
        long mask = 0L;
        long sv = accessibility.getSettingsVersion();
        if (sv != prevSettingsVer) {
            mask |= DIRTY_ACCESSIBILITY | DIRTY_ALL;
            prevSettingsVer = sv;
        }
        if (showWater != prevShowWater) {
            mask |= DIRTY_O2_ARC | DIRTY_DEPTH | DIRTY_CURRENT | DIRTY_PRESSURE;
            prevShowWater = showWater;
        }
        if (snap.o2SecondsRemaining != prevO2Sec || o2Frac != prevO2Frac) {
            mask |= DIRTY_O2_ARC;
            prevO2Sec = snap.o2SecondsRemaining;
            prevO2Frac = o2Frac;
        }
        if (snap.depthM != prevDepthM) {
            mask |= DIRTY_DEPTH | DIRTY_PRESSURE;
            prevDepthM = snap.depthM;
        }
        if (snap.waterVx != prevWaterVx || snap.waterVz != prevWaterVz) {
            mask |= DIRTY_CURRENT;
            prevWaterVx = snap.waterVx;
            prevWaterVz = snap.waterVz;
        }
        if (snap.helmetStressCue01 != prevStress) {
            mask |= DIRTY_PRESSURE;
            prevStress = snap.helmetStressCue01;
        }
        if (snap.statusMask != prevStatusMask) {
            mask |= DIRTY_STATUS;
            prevStatusMask = snap.statusMask;
        }
        if (snap.lightLevel != prevLightLevel || snap.gloomStripProgress01 != prevStripProg) {
            mask |= DIRTY_LIGHT_LAW;
            prevLightLevel = snap.lightLevel;
            prevStripProg = snap.gloomStripProgress01;
        }

        boolean hasDmg = immersion.damageCount > 0;
        if (hasDmg || prevHadDamage) { mask |= DIRTY_DAMAGE; prevHadDamage = hasDmg; }

        boolean hasRip = immersion.rippleAlpha01 > 0.0f;
        if (hasRip || prevHadRipple) { mask |= DIRTY_RIPPLE; prevHadRipple = hasRip; }

        boolean hasFog = immersion.breathFogAlpha01 > 0.0f;
        if (hasFog || prevHadFog) { mask |= DIRTY_BREATH_FOG; prevHadFog = hasFog; }

        boolean hasBub = immersion.bubbleEmitCount > 0;
        if (hasBub || prevHadBubbles) { mask |= DIRTY_BUBBLES; prevHadBubbles = hasBub; }

        boolean hasDrop = immersion.dropletAlpha01 > 0.0f;
        if (hasDrop || prevHadDroplets) { mask |= DIRTY_DROPLETS; prevHadDroplets = hasDrop; }

        boolean hasHb = immersion.heartbeatAlpha01 > 0.0f;
        if (hasHb || prevHadHeartbeat) { mask |= DIRTY_HEARTBEAT; prevHadHeartbeat = hasHb; }

        return mask;
    }

    private static float clamp01(float v) {
        return (v <= 0.0f) ? 0.0f : (v >= 1.0f ? 1.0f : v);
    }

    /**
     * Observe instrumentation matching existing parallel-array shape:
     * one `if (ENABLED)` branch per hook, serialization ONLY on flush.
     */
    public static final class HudObserveBuffer {
        public static boolean ENABLED = false;

        public final int[] damageArcCount;
        public final float[] rippleAlpha;
        public final float[] breathFogAlpha;
        public final float[] dropletAlpha;
        public final float[] heartbeatAlpha;
        public final int[] bubblesEmitted;
        public final float[] o2SecondsSeen;
        public final float[] depthSeen;
        public int count;

        public HudObserveBuffer(int maxFrames) {
            int cap = Math.max(1, maxFrames);
            this.damageArcCount = new int[cap];
            this.rippleAlpha = new float[cap];
            this.breathFogAlpha = new float[cap];
            this.dropletAlpha = new float[cap];
            this.heartbeatAlpha = new float[cap];
            this.bubblesEmitted = new int[cap];
            this.o2SecondsSeen = new float[cap];
            this.depthSeen = new float[cap];
        }

        public void reset() {
            count = 0;
        }

        public void record(int dmgCount, float ripA, float fogA, float dropA, float hbA,
                           int bubbles, float o2Sec, float depth) {
            if (!ENABLED) return;
            if (count < damageArcCount.length) {
                damageArcCount[count] = dmgCount;
                rippleAlpha[count] = ripA;
                breathFogAlpha[count] = fogA;
                dropletAlpha[count] = dropA;
                heartbeatAlpha[count] = hbA;
                bubblesEmitted[count] = bubbles;
                o2SecondsSeen[count] = o2Sec;
                depthSeen[count] = depth;
                count++;
            }
        }

        public void flushJsonInto(StringBuilder out) {
            appendIntArray(out, "damageArcCount", damageArcCount); out.append(',');
            appendFloatArray(out, "rippleAlpha", rippleAlpha); out.append(',');
            appendFloatArray(out, "breathFogAlpha", breathFogAlpha); out.append(',');
            appendFloatArray(out, "dropletAlpha", dropletAlpha); out.append(',');
            appendFloatArray(out, "heartbeatAlpha", heartbeatAlpha); out.append(',');
            appendIntArray(out, "bubblesEmitted", bubblesEmitted); out.append(',');
            appendFloatArray(out, "o2SecondsSeen", o2SecondsSeen); out.append(',');
            appendFloatArray(out, "depthSeen", depthSeen);
        }

        private void appendIntArray(StringBuilder out, String key, int[] arr) {
            out.append('"').append(key).append("\":[");
            for (int i = 0; i < count; i++) {
                if (i > 0) out.append(',');
                out.append(arr[i]);
            }
            out.append(']');
        }

        private void appendFloatArray(StringBuilder out, String key, float[] arr) {
            out.append('"').append(key).append("\":[");
            for (int i = 0; i < count; i++) {
                if (i > 0) out.append(',');
                out.append(arr[i]);
            }
            out.append(']');
        }
    }
}
