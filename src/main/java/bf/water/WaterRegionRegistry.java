package bf.water;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * Structure-of-Arrays (SoA) WaterRegion registry with pure-JDK additive-safe JSON load
 * and an exact zero-allocation primitive-keyed voxel memo cache (Law 7).
 */
public final class WaterRegionRegistry {

    public static final int DEFAULT_CAPACITY = 64;
    public static final int DEFAULT_SHALLOWS_IDX = 0;

    private static final int MEMO_SIZE = 4096;
    private static final int MEMO_MASK = MEMO_SIZE - 1;
    private static final int MAX_VOXEL_COORD = 2_097_151; // 22-bit signed range

    // Bitmask for explicit JSON field presence so key order cannot clobber Stratum 3 presets
    private static final int SEEN_FOG_RGB = 1 << 0;
    private static final int SEEN_FOG_MULT = 1 << 1;
    private static final int SEEN_CAUSTIC_NEAR = 1 << 2;
    private static final int SEEN_CAUSTIC_FAR = 1 << 3;
    private static final int SEEN_AUDIO_DARK = 1 << 4;
    private static final int SEEN_AUDIO_RECLAIMED = 1 << 5;
    private static final int SEEN_INNER_R = 1 << 6;
    private static final int SEEN_OUTER_R = 1 << 7;
    private static final int SEEN_MIN_Y = 1 << 8;
    private static final int SEEN_MAX_Y = 1 << 9;

    // Parallel primitive arrays (SoA)
    public final String[] ids;
    public final int[] strata;
    public final int[] priorities;
    public final double[] minX, minY, minZ;
    public final double[] maxX, maxY, maxZ;
    public final double[] innerRadiusM, outerRadiusM;
    public final double[] innerRadiusSq, outerRadiusSq;
    public final int[] fogRgb;
    public final float[] fogDensityMult;
    public final int[] causticNearRgb;
    public final int[] causticFarRgb;
    public final float[] causticIntensity;
    public final float[] visibilityMetres;
    public final float[] baseO2DrainPerSec;
    public final float[] tier2BaseDrainMult;
    public final float[] pressureDrainSlopePerM;
    public final float[] pressureStaminaSlopePerM;
    public final float[] maxStressDepthSpanM;
    public final float[] curlAmpMs;
    public final float[] curlWaveLenM;
    public final float[] curlFreqHz;
    public final String[] ambientAudioBusDark;
    public final String[] ambientAudioBusReclaimed;
    public final int[] maxTraversalTier;

    // Precomputed priority scan order (descending priority, tie-break by id order at load)
    private final int[] scanOrder;
    private int count;
    private int loadEpoch = 1;
    private String lastLoadWarning = "";

    // Direct-mapped primitive-keyed memo cache (zero heap alloc)
    private final long[] memoKeys = new long[MEMO_SIZE];
    private final int[] memoRegionIdx = new int[MEMO_SIZE];
    private final int[] memoEpoch = new int[MEMO_SIZE];

    public WaterRegionRegistry(int capacity) {
        int cap = Math.max(capacity, 2);
        this.ids = new String[cap];
        this.strata = new int[cap];
        this.priorities = new int[cap];
        this.minX = new double[cap];
        this.minY = new double[cap];
        this.minZ = new double[cap];
        this.maxX = new double[cap];
        this.maxY = new double[cap];
        this.maxZ = new double[cap];
        this.innerRadiusM = new double[cap];
        this.outerRadiusM = new double[cap];
        this.innerRadiusSq = new double[cap];
        this.outerRadiusSq = new double[cap];
        this.fogRgb = new int[cap];
        this.fogDensityMult = new float[cap];
        this.causticNearRgb = new int[cap];
        this.causticFarRgb = new int[cap];
        this.causticIntensity = new float[cap];
        this.visibilityMetres = new float[cap];
        this.baseO2DrainPerSec = new float[cap];
        this.tier2BaseDrainMult = new float[cap];
        this.pressureDrainSlopePerM = new float[cap];
        this.pressureStaminaSlopePerM = new float[cap];
        this.maxStressDepthSpanM = new float[cap];
        this.curlAmpMs = new float[cap];
        this.curlWaveLenM = new float[cap];
        this.curlFreqHz = new float[cap];
        this.ambientAudioBusDark = new String[cap];
        this.ambientAudioBusReclaimed = new String[cap];
        this.maxTraversalTier = new int[cap];
        this.scanOrder = new int[cap];
        resetToDefaults();
    }

    public void resetToDefaults() {
        count = 0;
        addRegionInternal(
                WaterRegion.DEFAULT_SHALLOWS_ID, 1, Integer.MIN_VALUE,
                -100000.0, -64.0, -100000.0, 100000.0, 256.0, 100000.0,
                0.0, 0.0,
                0x162A36, 1.0f, WaterRegion.S3_CAUSTIC_NEAR_RGB, WaterRegion.S3_CAUSTIC_FAR_RGB,
                0.35f, 28.0f,
                WaterRegion.DEFAULT_BASE_O2_DRAIN_PER_SEC,
                WaterRegion.DEFAULT_TIER2_BASE_DRAIN_MULT,
                WaterRegion.DEFAULT_PRESSURE_DRAIN_SLOPE_PER_M,
                WaterRegion.DEFAULT_PRESSURE_STAMINA_SLOPE_PER_M,
                WaterRegion.DEFAULT_MAX_STRESS_DEPTH_SPAN_M,
                WaterRegion.DEFAULT_CURL_AMP_MS,
                WaterRegion.DEFAULT_CURL_WAVE_LEN_M,
                WaterRegion.DEFAULT_CURL_FREQ_HZ,
                WaterRegion.SHALLOWS_AUDIO_DARK,
                WaterRegion.SHALLOWS_AUDIO_RECLAIMED,
                WaterRegion.TIER_2_ABYSSAL
        );
        rebuildPriorityOrder();
        invalidateMemo();
    }

    public static WaterRegionRegistry loadFromFile(Path path) {
        WaterRegionRegistry reg = new WaterRegionRegistry(DEFAULT_CAPACITY);
        try {
            String json = Files.readString(path, StandardCharsets.UTF_8);
            reg.loadFromJson(json);
        } catch (IOException e) {
            reg.lastLoadWarning = "WaterRegionRegistry: failed reading file, using defaults: " + e.getMessage();
        }
        return reg;
    }

    /** Load-time only. Additive-safe: unknown keys skipped, missing keys use canon defaults. */
    public void loadFromJson(String json) {
        lastLoadWarning = "";
        if (json == null || json.isEmpty()) {
            lastLoadWarning = "WaterRegionRegistry: empty JSON, retaining default_shallows";
            resetToDefaults();
            return;
        }
        // Preserve index 0 fallback shallows before loading; replace only if explicit entry parsed
        int prevCount = count;
        count = 1; // keep slot 0 guaranteed as fallback default_shallows
        try {
            JsonCursor cur = new JsonCursor(json);
            cur.skipWs();
            cur.expect('{');
            boolean hasAnyKey = false;
            while (true) {
                cur.skipWs();
                if (cur.peek() == '}') {
                    cur.pos++;
                    break;
                }
                if (hasAnyKey) {
                    cur.expect(',');
                    cur.skipWs();
                }
                hasAnyKey = true;
                String key = cur.parseString();
                cur.skipWs();
                cur.expect(':');
                cur.skipWs();
                if ("regions".equals(key)) {
                    parseRegionsArray(cur);
                } else {
                    cur.skipValue();
                }
            }
        } catch (RuntimeException ex) {
            lastLoadWarning = "WaterRegionRegistry: malformed JSON (" + ex.getMessage() + "), restored defaults";
            resetToDefaults();
            return;
        }
        if (count == 1 && prevCount >= 1 && lastLoadWarning.isEmpty()) {
            // No custom regions provided; fallback default_shallows stays at index 0
            lastLoadWarning = "WaterRegionRegistry: no regions array entries; using default_shallows";
        }
        rebuildPriorityOrder();
        invalidateMemo();
    }

    public String getLastLoadWarning() {
        return lastLoadWarning;
    }

    public int getRegionCount() {
        return count;
    }

    public int findIndexById(String id) {
        if (id == null || id.isEmpty()) {
            return DEFAULT_SHALLOWS_IDX;
        }
        for (int i = 0; i < count; i++) {
            if (id.equals(ids[i])) {
                return i;
            }
        }
        return DEFAULT_SHALLOWS_IDX;
    }

    public String getAmbientAudioBus(int regionIdx, boolean reclaimed) {
        int idx = (regionIdx >= 0 && regionIdx < count) ? regionIdx : DEFAULT_SHALLOWS_IDX;
        return reclaimed ? ambientAudioBusReclaimed[idx] : ambientAudioBusDark[idx];
    }

    public int getTierAt(int regionIdx, float depthM) {
        int idx = (regionIdx >= 0 && regionIdx < count) ? regionIdx : DEFAULT_SHALLOWS_IDX;
        return WaterRegion.effectiveTier(maxTraversalTier[idx], depthM);
    }

    /**
     * Zero-allocation deterministic region lookup using a primitive-keyed voxel memo.
     * Voxels straddling fractional AABB or curved radial borders bypass memo insertion
     * and evaluate exact double geometry so boundaries are always exact.
     */
    public int sampleRegion(double x, double y, double z) {
        int ix = (int) Math.floor(x);
        int iy = (int) Math.floor(y);
        int iz = (int) Math.floor(z);
        boolean inMemoRange = ix >= -MAX_VOXEL_COORD && ix <= MAX_VOXEL_COORD
                && iy >= -524288 && iy <= 524287
                && iz >= -MAX_VOXEL_COORD && iz <= MAX_VOXEL_COORD;

        if (inMemoRange) {
            long key = packKey(ix, iy, iz);
            int slot = hashSlot(key);
            if (memoEpoch[slot] == loadEpoch && memoKeys[slot] == key) {
                return memoRegionIdx[slot];
            }
            int found = evaluateExact(x, y, z);
            if (isVoxelUniform(ix, iy, iz)) {
                memoKeys[slot] = key;
                memoRegionIdx[slot] = found;
                memoEpoch[slot] = loadEpoch;
            }
            return found;
        }
        return evaluateExact(x, y, z);
    }

    public void invalidateMemo() {
        loadEpoch++;
        if (loadEpoch == 0) {
            loadEpoch = 1;
            for (int i = 0; i < MEMO_SIZE; i++) {
                memoEpoch[i] = 0;
            }
        }
    }

    private int evaluateExact(double x, double y, double z) {
        double rSq = x * x + z * z;
        for (int k = 0; k < count; k++) {
            int i = scanOrder[k];
            if (x < minX[i] || x >= maxX[i] || y < minY[i] || y >= maxY[i] || z < minZ[i] || z >= maxZ[i]) {
                continue;
            }
            if (outerRadiusSq[i] > 0.0) {
                if (rSq < innerRadiusSq[i] || rSq >= outerRadiusSq[i]) {
                    continue;
                }
            }
            return i;
        }
        return DEFAULT_SHALLOWS_IDX;
    }

    private boolean isVoxelUniform(int ix, int iy, int iz) {
        double x0 = ix;
        double x1 = ix + 1.0;
        double y0 = iy;
        double y1 = iy + 1.0;
        double z0 = iz;
        double z1 = iz + 1.0;

        // Closest and farthest XZ corners from origin for radial ring check
        double nearX = (x0 <= 0.0 && x1 >= 0.0) ? 0.0 : Math.min(Math.abs(x0), Math.abs(x1));
        double nearZ = (z0 <= 0.0 && z1 >= 0.0) ? 0.0 : Math.min(Math.abs(z0), Math.abs(z1));
        double farX = Math.max(Math.abs(x0), Math.abs(x1));
        double farZ = Math.max(Math.abs(z0), Math.abs(z1));
        double minRSq = nearX * nearX + nearZ * nearZ;
        double maxRSq = farX * farX + farZ * farZ;

        for (int i = 1; i < count; i++) {
            boolean boxDisjoint = (x1 <= minX[i] || x0 >= maxX[i]
                    || y1 <= minY[i] || y0 >= maxY[i]
                    || z1 <= minZ[i] || z0 >= maxZ[i]);
            if (boxDisjoint) {
                continue;
            }
            boolean boxFullyInside = (x0 >= minX[i] && x1 <= maxX[i]
                    && y0 >= minY[i] && y1 <= maxY[i]
                    && z0 >= minZ[i] && z1 <= maxZ[i]);
            if (!boxFullyInside) {
                return false;
            }
            if (outerRadiusSq[i] > 0.0) {
                boolean outsideOuter = minRSq >= outerRadiusSq[i];
                boolean insideOuter = maxRSq < outerRadiusSq[i];
                boolean outsideInner = (innerRadiusSq[i] <= 0.0) || (minRSq >= innerRadiusSq[i]);
                boolean insideInner = (innerRadiusSq[i] > 0.0) && (maxRSq < innerRadiusSq[i]);
                boolean fullyInRing = insideOuter && outsideInner;
                boolean fullyOutRing = outsideOuter || insideInner;
                if (!fullyInRing && !fullyOutRing) {
                    return false;
                }
            }
        }
        return true;
    }

    private void rebuildPriorityOrder() {
        for (int i = 0; i < count; i++) {
            scanOrder[i] = i;
        }
        // Deterministic insertion sort by descending priority, ascending index on ties
        for (int i = 1; i < count; i++) {
            int keyIdx = scanOrder[i];
            int keyPrio = priorities[keyIdx];
            int j = i - 1;
            while (j >= 0 && (priorities[scanOrder[j]] < keyPrio
                    || (priorities[scanOrder[j]] == keyPrio && scanOrder[j] > keyIdx))) {
                scanOrder[j + 1] = scanOrder[j];
                j--;
            }
            scanOrder[j + 1] = keyIdx;
        }
    }

    private void addRegionInternal(
            String id, int stratum, int priority,
            double rMinX, double rMinY, double rMinZ,
            double rMaxX, double rMaxY, double rMaxZ,
            double rInner, double rOuter,
            int rFogRgb, float rFogMult, int rCausticNear, int rCausticFar,
            float rCausticInt, float rVisM,
            float rBaseO2, float rTier2Mult,
            float rPressDrainSlope, float rPressStamSlope, float rMaxStressSpan,
            float rCurlAmp, float rCurlWave, float rCurlFreq,
            String rBusDark, String rBusReclaimed, int rMaxTier) {

        int targetIdx;
        if (WaterRegion.DEFAULT_SHALLOWS_ID.equals(id) && count >= 1 && WaterRegion.DEFAULT_SHALLOWS_ID.equals(ids[0])) {
            targetIdx = 0; // override fallback slot 0 cleanly without duplicating
        } else {
            if (count >= ids.length) {
                lastLoadWarning = "WaterRegionRegistry: capacity reached (" + ids.length + "), skipped region " + id;
                return;
            }
            targetIdx = count++;
        }

        ids[targetIdx] = id;
        strata[targetIdx] = stratum;
        priorities[targetIdx] = priority;
        minX[targetIdx] = rMinX;
        minY[targetIdx] = rMinY;
        minZ[targetIdx] = rMinZ;
        maxX[targetIdx] = rMaxX;
        maxY[targetIdx] = rMaxY;
        maxZ[targetIdx] = rMaxZ;
        double safeInner = Math.max(0.0, rInner);
        double safeOuter = Math.max(0.0, rOuter);
        innerRadiusM[targetIdx] = safeInner;
        outerRadiusM[targetIdx] = safeOuter;
        innerRadiusSq[targetIdx] = safeInner * safeInner;
        outerRadiusSq[targetIdx] = (safeOuter > 0.0) ? (safeOuter * safeOuter) : 0.0;
        fogRgb[targetIdx] = rFogRgb;
        fogDensityMult[targetIdx] = rFogMult;
        causticNearRgb[targetIdx] = rCausticNear;
        causticFarRgb[targetIdx] = rCausticFar;
        causticIntensity[targetIdx] = rCausticInt;
        visibilityMetres[targetIdx] = rVisM;
        baseO2DrainPerSec[targetIdx] = rBaseO2;
        tier2BaseDrainMult[targetIdx] = rTier2Mult;
        pressureDrainSlopePerM[targetIdx] = rPressDrainSlope;
        pressureStaminaSlopePerM[targetIdx] = rPressStamSlope;
        maxStressDepthSpanM[targetIdx] = Math.max(1.0f, rMaxStressSpan);
        curlAmpMs[targetIdx] = rCurlAmp;
        curlWaveLenM[targetIdx] = Math.max(1.0f, rCurlWave);
        curlFreqHz[targetIdx] = rCurlFreq;
        ambientAudioBusDark[targetIdx] = rBusDark;
        ambientAudioBusReclaimed[targetIdx] = rBusReclaimed;
        maxTraversalTier[targetIdx] = rMaxTier;
    }

    private void parseRegionsArray(JsonCursor cur) {
        cur.expect('[');
        cur.skipWs();
        if (cur.peek() == ']') {
            cur.pos++;
            return;
        }
        while (true) {
            cur.skipWs();
            parseRegionObject(cur);
            cur.skipWs();
            char next = cur.peek();
            if (next == ',') {
                cur.pos++;
            } else if (next == ']') {
                cur.pos++;
                break;
            } else {
                throw new IllegalArgumentException("Expected ',' or ']' at pos " + cur.pos);
            }
        }
    }

    private void parseRegionObject(JsonCursor cur) {
        cur.expect('{');
        String id = "";
        int stratum = 1;
        int priority = 0;
        double rMinX = -100000.0, rMinY = -64.0, rMinZ = -100000.0;
        double rMaxX = 100000.0, rMaxY = 256.0, rMaxZ = 100000.0;
        double rInner = 0.0, rOuter = 0.0;
        int rFogRgb = 0x162A36;
        float rFogMult = 1.0f;
        int rCausticNear = WaterRegion.S3_CAUSTIC_NEAR_RGB;
        int rCausticFar = WaterRegion.S3_CAUSTIC_FAR_RGB;
        float rCausticInt = 0.35f;
        float rVisM = 28.0f;
        float rBaseO2 = WaterRegion.DEFAULT_BASE_O2_DRAIN_PER_SEC;
        float rTier2Mult = WaterRegion.DEFAULT_TIER2_BASE_DRAIN_MULT;
        float rPressDrain = WaterRegion.DEFAULT_PRESSURE_DRAIN_SLOPE_PER_M;
        float rPressStam = WaterRegion.DEFAULT_PRESSURE_STAMINA_SLOPE_PER_M;
        float rMaxStress = WaterRegion.DEFAULT_MAX_STRESS_DEPTH_SPAN_M;
        float rCurlAmp = WaterRegion.DEFAULT_CURL_AMP_MS;
        float rCurlWave = WaterRegion.DEFAULT_CURL_WAVE_LEN_M;
        float rCurlFreq = WaterRegion.DEFAULT_CURL_FREQ_HZ;
        String rBusDark = WaterRegion.SHALLOWS_AUDIO_DARK;
        String rBusReclaimed = WaterRegion.SHALLOWS_AUDIO_RECLAIMED;
        int rMaxTier = WaterRegion.TIER_2_ABYSSAL;
        int seen = 0;

        boolean any = false;
        while (true) {
            cur.skipWs();
            if (cur.peek() == '}') {
                cur.pos++;
                break;
            }
            if (any) {
                cur.expect(',');
                cur.skipWs();
            }
            any = true;
            String k = cur.parseString();
            cur.skipWs();
            cur.expect(':');
            cur.skipWs();

            if ("id".equals(k)) { id = cur.parseString(); }
            else if ("stratum".equals(k)) { stratum = (int) cur.parseNumber(); }
            else if ("priority".equals(k)) { priority = (int) cur.parseNumber(); }
            else if ("minX".equals(k)) { rMinX = cur.parseNumber(); }
            else if ("minY".equals(k)) { rMinY = cur.parseNumber(); seen |= SEEN_MIN_Y; }
            else if ("minZ".equals(k)) { rMinZ = cur.parseNumber(); }
            else if ("maxX".equals(k)) { rMaxX = cur.parseNumber(); }
            else if ("maxY".equals(k)) { rMaxY = cur.parseNumber(); seen |= SEEN_MAX_Y; }
            else if ("maxZ".equals(k)) { rMaxZ = cur.parseNumber(); }
            else if ("innerRadiusM".equals(k)) { rInner = cur.parseNumber(); seen |= SEEN_INNER_R; }
            else if ("outerRadiusM".equals(k)) { rOuter = cur.parseNumber(); seen |= SEEN_OUTER_R; }
            else if ("fogColorHex".equals(k)) { rFogRgb = parseHexRgb(cur.parseString(), rFogRgb); seen |= SEEN_FOG_RGB; }
            else if ("fogDensityMult".equals(k)) { rFogMult = (float) cur.parseNumber(); seen |= SEEN_FOG_MULT; }
            else if ("causticNearHex".equals(k)) { rCausticNear = parseHexRgb(cur.parseString(), rCausticNear); seen |= SEEN_CAUSTIC_NEAR; }
            else if ("causticFarHex".equals(k)) { rCausticFar = parseHexRgb(cur.parseString(), rCausticFar); seen |= SEEN_CAUSTIC_FAR; }
            else if ("causticIntensity".equals(k)) { rCausticInt = (float) cur.parseNumber(); }
            else if ("visibilityMetres".equals(k)) { rVisM = (float) cur.parseNumber(); }
            else if ("baseO2DrainPerSec".equals(k)) { rBaseO2 = (float) cur.parseNumber(); }
            else if ("tier2BaseDrainMult".equals(k)) { rTier2Mult = (float) cur.parseNumber(); }
            else if ("pressureDrainSlopePerM".equals(k)) { rPressDrain = (float) cur.parseNumber(); }
            else if ("pressureStaminaSlopePerM".equals(k)) { rPressStam = (float) cur.parseNumber(); }
            else if ("maxStressDepthSpanM".equals(k)) { rMaxStress = (float) cur.parseNumber(); }
            else if ("curlAmpMs".equals(k)) { rCurlAmp = (float) cur.parseNumber(); }
            else if ("curlWaveLenM".equals(k)) { rCurlWave = (float) cur.parseNumber(); }
            else if ("curlFreqHz".equals(k)) { rCurlFreq = (float) cur.parseNumber(); }
            else if ("ambientAudioBusDark".equals(k)) { rBusDark = cur.parseString(); seen |= SEEN_AUDIO_DARK; }
            else if ("ambientAudioBusReclaimed".equals(k)) { rBusReclaimed = cur.parseString(); seen |= SEEN_AUDIO_RECLAIMED; }
            else if ("maxTraversalTier".equals(k)) { rMaxTier = (int) cur.parseNumber(); }
            else { cur.skipValue(); } // additive-safe unknown key skip
        }

        // Apply canon Stratum 3 defaults for any omitted fields
        if (stratum == 3) {
            if ((seen & SEEN_FOG_RGB) == 0) rFogRgb = WaterRegion.S3_FOG_RGB;
            if ((seen & SEEN_FOG_MULT) == 0) rFogMult = WaterRegion.S3_FOG_DENSITY_MULT;
            if ((seen & SEEN_CAUSTIC_NEAR) == 0) rCausticNear = WaterRegion.S3_CAUSTIC_NEAR_RGB;
            if ((seen & SEEN_CAUSTIC_FAR) == 0) rCausticFar = WaterRegion.S3_CAUSTIC_FAR_RGB;
            if ((seen & SEEN_AUDIO_DARK) == 0) rBusDark = WaterRegion.S3_AUDIO_DARK;
            if ((seen & SEEN_AUDIO_RECLAIMED) == 0) rBusReclaimed = WaterRegion.S3_AUDIO_RECLAIMED;
            if ((seen & SEEN_INNER_R) == 0) rInner = WaterRegion.S3_INNER_RADIUS_M;
            if ((seen & SEEN_OUTER_R) == 0) rOuter = WaterRegion.S3_OUTER_RADIUS_M;
            if ((seen & SEEN_MIN_Y) == 0) rMinY = WaterRegion.S3_MIN_Y;
            if ((seen & SEEN_MAX_Y) == 0) rMaxY = WaterRegion.S3_MAX_Y;
        }
        if (id.isEmpty()) {
            id = "region_s" + stratum + "_" + count;
        }
        addRegionInternal(
                id, stratum, priority,
                rMinX, rMinY, rMinZ, rMaxX, rMaxY, rMaxZ,
                rInner, rOuter,
                rFogRgb, rFogMult, rCausticNear, rCausticFar,
                rCausticInt, rVisM, rBaseO2, rTier2Mult,
                rPressDrain, rPressStam, rMaxStress,
                rCurlAmp, rCurlWave, rCurlFreq,
                rBusDark, rBusReclaimed, rMaxTier
        );
    }

    private static long packKey(int ix, int iy, int iz) {
        return (((long) ix) & 0x3FFFFFL)
                | ((((long) iy) & 0xFFFFFL) << 22)
                | ((((long) iz) & 0x3FFFFFL) << 42);
    }

    private static int hashSlot(long key) {
        long h = key;
        h ^= (h >>> 30);
        h *= 0xbf58476d1ce4e5b9L;
        h ^= (h >>> 27);
        h *= 0x94d049bb133111ebL;
        h ^= (h >>> 31);
        return (int) (h & MEMO_MASK);
    }

    private static int parseHexRgb(String s, int fallback) {
        if (s == null) return fallback;
        int start = (s.length() > 0 && s.charAt(0) == '#') ? 1 : 0;
        if (s.length() - start != 6) return fallback;
        int val = 0;
        for (int i = start; i < start + 6; i++) {
            char c = s.charAt(i);
            int d;
            if (c >= '0' && c <= '9') d = c - '0';
            else if (c >= 'a' && c <= 'f') d = 10 + (c - 'a');
            else if (c >= 'A' && c <= 'F') d = 10 + (c - 'A');
            else return fallback;
            val = (val << 4) | d;
        }
        return val;
    }

    /** Load-time minimal JSON cursor (JDK 21 stdlib only, zero external deps). */
    private static final class JsonCursor {
        final String src;
        final int len;
        int pos;

        JsonCursor(String src) {
            this.src = src;
            this.len = src.length();
        }

        void skipWs() {
            while (pos < len) {
                char c = src.charAt(pos);
                if (c == ' ' || c == '\t' || c == '\r' || c == '\n') pos++;
                else break;
            }
        }

        char peek() {
            if (pos >= len) throw new IllegalArgumentException("Unexpected EOF at pos " + pos);
            return src.charAt(pos);
        }

        void expect(char expected) {
            char got = peek();
            if (got != expected) {
                throw new IllegalArgumentException("Expected '" + expected + "' got '" + got + "' at pos " + pos);
            }
            pos++;
        }

        String parseString() {
            expect('"');
            StringBuilder sb = new StringBuilder(16);
            while (pos < len) {
                char c = src.charAt(pos++);
                if (c == '"') return sb.toString();
                if (c == '\\') {
                    if (pos >= len) throw new IllegalArgumentException("Dangling escape");
                    char esc = src.charAt(pos++);
                    if (esc == '"' || esc == '\\' || esc == '/') sb.append(esc);
                    else if (esc == 'n') sb.append('\n');
                    else if (esc == 'r') sb.append('\r');
                    else if (esc == 't') sb.append('\t');
                    else sb.append(esc);
                } else {
                    sb.append(c);
                }
            }
            throw new IllegalArgumentException("Unterminated string");
        }

        double parseNumber() {
            int start = pos;
            while (pos < len) {
                char c = src.charAt(pos);
                if ((c >= '0' && c <= '9') || c == '-' || c == '+' || c == '.' || c == 'e' || c == 'E') {
                    pos++;
                } else {
                    break;
                }
            }
            if (pos == start) throw new IllegalArgumentException("Expected number at pos " + pos);
            return Double.parseDouble(src.substring(start, pos));
        }

        void skipValue() {
            skipWs();
            char c = peek();
            if (c == '"') {
                parseString();
            } else if (c == '{') {
                pos++;
                skipWs();
                if (peek() == '}') { pos++; return; }
                while (true) {
                    skipWs();
                    parseString();
                    skipWs();
                    expect(':');
                    skipValue();
                    skipWs();
                    char sep = peek();
                    if (sep == ',') pos++;
                    else if (sep == '}') { pos++; return; }
                    else throw new IllegalArgumentException("Bad object at pos " + pos);
                }
            } else if (c == '[') {
                pos++;
                skipWs();
                if (peek() == ']') { pos++; return; }
                while (true) {
                    skipValue();
                    skipWs();
                    char sep = peek();
                    if (sep == ',') pos++;
                    else if (sep == ']') { pos++; return; }
                    else throw new IllegalArgumentException("Bad array at pos " + pos);
                }
            } else if (c == 't' && pos + 4 <= len) {
                pos += 4;
            } else if (c == 'f' && pos + 5 <= len) {
                pos += 5;
            } else if (c == 'n' && pos + 4 <= len) {
                pos += 4;
            } else {
                parseNumber();
            }
        }
    }
}
