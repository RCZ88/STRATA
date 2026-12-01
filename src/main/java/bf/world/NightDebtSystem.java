package bf.world;

import bf.entity.GloomLurker;
import bf.entity.Mob;
import bf.entity.MobManager;
import bf.game.RegionSectorState;
import bf.util.Rng;
import bf.world.gen.StrataLayout;
import bf.world.save.WorldStateLedger;
import com.google.gson.Gson;
import com.google.gson.JsonObject;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.function.Consumer;

/**
 * STRATA Stage D1: THE NIGHT DEBT ENGINE + GLOOM TIDE SCHEDULER.
 *
 * "Fire lets you see. Current keeps you safe. Every watt you draw is
 * borrowed from the dark." (docs/STRATA_V5_2_CONTRACT.md §3.2)
 *
 * The Conservation of Night, felt:
 *  - {@code nightDebtScore = (totalDeliveredWattage / referenceWattage) x
 *    philosophyMultiplier} where totalDeliveredWattage is the watts the grid
 *    actually SERVES ({@link ElectricalSystem#totalDelivered} - the
 *    I2R-adjusted aggregate) and the philosophy multiplier is 1.0 until the
 *    1.0 ending permanently sets it (Rekindle 0.6 / Harvest 1.5);
 *  - Tiers 0..4 by score thresholds (< 1.0 / 1.0 / 2.0 / 3.5 / 5.5), stored
 *    as {@code night.debt.tier} in the ledger;
 *  - Frontier hostile spawn weight scales {@code x 1.5^tier} (secured sectors
 *    immune internally);
 *  - Crossing UPWARD into a new tier schedules ONE frontier Gloom Tide after
 *    a loud 60 s telegraph (hub beacon flicker + low hum + Spire pulse hook
 *    keys). The Tide spawns a bounded frontier wave, drops gloom_tendril
 *    residue (the gloom_vein_stone family) on defeat, and NEVER breaks or
 *    destroys any player-placed block - a tide only ever adds entities;
 *  - Mid-Tide state survives save/load exactly: the tide machine state rides
 *    the ledger ({@code night.tide.phase} / {@code night.tide.remaining} /
 *    {@code night.tide.tier}).
 *
 * The reveal: from minute 1 the oscilloscope_field_console displays the
 * UNLABELLED RESIDUAL waveform tracking live Night Debt
 * ({@link #residual()}) - Okafor names it in Act III. It was never noise.
 *
 * Every calibration number lives in worldgen/night_debt.json - the ONLY
 * tunables the v5.2 contract blesses.
 */
public final class NightDebtSystem {

    // ------------------------------------------------------------------ config (night_debt.json)

    /** The reference draw: substation baseline + 1 repaired dam turbine + 4
     *  active floodlights (1140 W with the shipped numbers). */
    public float referenceWattage = 1140f;
    /** Philosophy multipliers (night.philosophy ledger key drives selection). */
    public float philosophyPre = 1.0f, philosophyRekindle = 0.6f, philosophyHarvest = 1.5f;
    /** Tier upper bounds by index (tier i covers [prev, tierMax[i])). */
    public float[] tierMaxScore = {1.0f, 2.0f, 3.5f, 5.5f, Float.MAX_VALUE};
    /** Frontier spawn weight multiplier per debt tier. */
    public float frontierSpawnWeightPerTier = 1.5f;
    /** Telegraph countdown (ticks) before a tide breaks - 60 s. */
    public int tideWarningTicks = 60 * 20;
    /** Active tide wave duration cap (ticks). */
    public int tideWaveTicks = 120 * 20;
    /** Bounded wave size cap (3 + tier, capped here). */
    public int tideWaveCap = 8;
    /** Residue material block id (gloom_vein_stone family). */
    public int residueBlockId = 160;
    /** Config loaded flag (tests assert the JSON round-trip). */
    public boolean configLoaded;

    // ------------------------------------------------------------------ live state

    /** Live score - the unlabelled RESIDUAL waveform value. */
    public float nightDebtScore;
    /** Live tier 0..4 (ledger mirror; the ledger key is the authority). */
    public int tier;
    /** Live philosophy string (ledger mirror). */
    public String philosophy = "neutral";

    /** Tide machine phase: 0 = none, 1 = telegraph (60 s warning), 2 = active wave. */
    public int tidePhase;
    /** Countdown / wave-clock ticks remaining in the current phase. */
    public int tideRemaining;
    /** The debt tier that triggered the current tide (wave size driver). */
    public int tideTier;
    /** The tide's live wave (frontier gloom_lurkers). */
    private final List<Mob> tideMobs = new ArrayList<>();

    private final World world;
    private RegionSectorState sectors;
    private StrataLayout layout;
    private WorldStateLedger ledger;
    private MobManager mobs;
    private Rng rng = new Rng(0x71DEL);
    /** Main wires the residue-drop callback (x,y,z -> spawn item). */
    public Consumer<double[]> residueDrop;
    /** Main wires the tide notification hooks (telegraph break / tide break). */
    public Consumer<String> tideToast;

    public NightDebtSystem(World world) { this.world = world; }

    // ------------------------------------------------------------------ keys

    public static final String KEY_TIER = "night.debt.tier";
    public static final String KEY_PHILOSOPHY = "night.philosophy";
    public static final String KEY_TIDE_PHASE = "night.tide.phase";
    public static final String KEY_TIDE_REMAINING = "night.tide.remaining";
    public static final String KEY_TIDE_TIER = "night.tide.tier";
    /** Per-sector event keys set while a tide runs (beacon flicker / hum / Spire pulse hooks). */
    public static String sectorEventKey(String sectorId, String event) { return "sector." + sectorId + ".event." + event; }

    // ------------------------------------------------------------------ wiring

    /** Stage D1 wiring: loads night_debt.json, restores persisted tide state
     *  from the ledger (mid-tide save/load), and tracks the philosophy. */
    public void configure(RegionSectorState sectors, StrataLayout layout, WorldStateLedger ledger, MobManager mobs) {
        this.sectors = sectors;
        this.layout = layout;
        this.ledger = ledger;
        this.mobs = mobs;
        loadConfig();
        if (ledger != null) {
            tier = Math.clamp(ledger.getInt(KEY_TIER, 0), 0, 4);
            philosophy = ledger.getString(KEY_PHILOSOPHY, "neutral");
            tidePhase = Math.clamp(ledger.getInt(KEY_TIDE_PHASE, 0), 0, 2);
            tideRemaining = ledger.getInt(KEY_TIDE_REMAINING, 0);
            tideTier = Math.clamp(ledger.getInt(KEY_TIDE_TIER, 0), 0, 4);
        }
    }

    /** Loads the data-driven calibration (worldgen/night_debt.json). */
    public void loadConfig() {
        configLoaded = false;
        try (InputStream in = NightDebtSystem.class.getResourceAsStream("/worldgen/night_debt.json")) {
            if (in == null) throw new IllegalStateException("night_debt.json missing from classpath");
            JsonObject root = new Gson().fromJson(new String(in.readAllBytes(), StandardCharsets.UTF_8), JsonObject.class);
            JsonObject ref = root.getAsJsonObject("reference");
            referenceWattage = ref.get("referenceWattage").getAsFloat();
            JsonObject phi = root.getAsJsonObject("philosophy");
            philosophyPre = phi.get("pre_ending").getAsFloat();
            philosophyRekindle = phi.get("rekindle").getAsFloat();
            philosophyHarvest = phi.get("harvest").getAsFloat();
            List<Float> maxes = new ArrayList<>();
            for (var e : root.getAsJsonArray("tiers"))
                maxes.add(e.getAsJsonObject().has("maxScore") && !e.getAsJsonObject().get("maxScore").isJsonNull()
                        ? e.getAsJsonObject().get("maxScore").getAsFloat() : Float.MAX_VALUE);
            tierMaxScore = new float[maxes.size()];
            for (int i = 0; i < maxes.size(); i++) tierMaxScore[i] = maxes.get(i);
            frontierSpawnWeightPerTier = root.get("frontierSpawnWeightPerTier").getAsFloat();
            JsonObject tide = root.getAsJsonObject("tide");
            tideWarningTicks = tide.get("warningSeconds").getAsInt() * 20;
            residueBlockId = bf.game.Blocks.idOf(tide.has("residueMaterial")
                    ? tide.get("residueMaterial").getAsString() : "gloom_vein_stone");
            JsonObject res = root.getAsJsonObject("reservoir");
            if (res != null && res.has("stageHeights")) {
                int[] h = new int[res.getAsJsonArray("stageHeights").size()];
                for (int i = 0; i < h.length; i++) h[i] = res.getAsJsonArray("stageHeights").get(i).getAsInt();
                defaultReservoirStages = h;
            }
            configLoaded = true;
        } catch (Exception e) {
            System.err.println("[night-debt] config load failed: " + e);
        }
    }

    /** Default authored reservoir stage heights (night_debt.json reservoir.stageHeights). */
    public int[] defaultReservoirStages = {62, 50, 39, 28};

    // ------------------------------------------------------------------ the engine

    /** The philosophy multiplier right now (ledger night.philosophy). */
    public float philosophyMultiplier() {
        if (ledger != null) philosophy = ledger.getString(KEY_PHILOSOPHY, "neutral");
        return switch (philosophy) {
            case "rekindle" -> philosophyRekindle;
            case "harvest" -> philosophyHarvest;
            default -> philosophyPre;   // neutral / pre-ending: 1.0
        };
    }

    /** The live Night Debt score: (delivered / reference) x philosophy. */
    public float score() {
        float delivered = world.electrical != null ? world.electrical.totalDelivered : 0f;
        if (referenceWattage <= 0f) return 0f;
        return (delivered / referenceWattage) * philosophyMultiplier();
    }

    /** Tier for a score (0..4). */
    public int tierFor(float score) {
        for (int i = 0; i < tierMaxScore.length; i++)
            if (score < tierMaxScore[i]) return i;
        return tierMaxScore.length - 1;
    }

    /** The UNLABELLED RESIDUAL waveform value the oscilloscope console
     *  displays from minute 1 - the raw live Night Debt score (monotone in
     *  delivered wattage AND in the philosophy multiplier). */
    public float residual() { return nightDebtScore; }

    /** Normalized 0..1 waveform amplitude for the console screen render. */
    public float residualNormalized() {
        float top = tierMaxScore.length > 0 ? tierMaxScore[tierMaxScore.length - 2 >= 0 ? tierMaxScore.length - 1 : 0] : 5.5f;
        top = Math.max(1e-3f, Math.min(top, 5.5f));   // the tier-4 gate
        return Math.clamp(nightDebtScore / top, 0f, 1f);
    }

    /** Frontier hostile spawn weight at a position (1.5^tier in frontier /
     *  unreclaimed country; 1.0 inside secured sectors - immune internally). */
    public float spawnWeightAt(int x, int z) {
        if (layout != null && ledger != null && sectors != null) {
            RegionSectorState.Sector s = sectors.sectorAt(layout, x, z);
            if (s != null && "secured".equals(ledger.getString("sector." + s.id + ".tier", "")))
                return 1.0f;   // secured: never scaled
        }
        return (float) Math.pow(frontierSpawnWeightPerTier, tier);
    }

    /** True while the 60 s telegraph is running (beacon flicker + hum + Spire pulse). */
    public boolean tideTelegraph() { return tidePhase == 1; }

    /** True while the tide wave is live over the frontier. */
    public boolean tideActive() { return tidePhase == 2; }

    /** Runs once per game tick (20 TPS) with the player position. */
    public void tick(double px, double pz) {
        // ---- 1. score + tier (the ledger key night.debt.tier is the authority)
        nightDebtScore = score();
        int newTier = tierFor(nightDebtScore);
        if (newTier != tier) {
            boolean upward = newTier > tier;
            tier = newTier;
            if (ledger != null) ledger.setInt(KEY_TIER, tier);
            if (upward && tidePhase == 0) {
                // ---- 2. an UPWARD crossing schedules ONE frontier Gloom Tide
                //         behind a 60 s telegraph (beacon flicker, hum, Spire pulse)
                startTelegraph(newTier);
            }
        }

        // ---- 3. the tide state machine
        switch (tidePhase) {
            case 1 -> {   // telegraph countdown
                if (--tideRemaining <= 0) breakTide(px, pz);
                else persistTide();
            }
            case 2 -> {   // the active wave: dead tide mobs drop residue; the
                // tide ends when the wave is defeated or the clock runs out.
                // The defeat check runs BEFORE the residue harvest empties the
                // wave list (an empty wave list alone never ends a tide).
                boolean defeated = !tideMobs.isEmpty() && tideMobs.stream().allMatch(m -> m.dead);
                harvestResidue();
                if (defeated || --tideRemaining <= 0) endTide(defeated);
                else persistTide();
            }
            default -> { }
        }
    }

    /** Schedules the tide: sets the telegraph event keys + starts the countdown. */
    private void startTelegraph(int debtTier) {
        tidePhase = 1;
        tideRemaining = tideWarningTicks;
        tideTier = Math.min(debtTier, 4);
        tideMobs.clear();
        if (ledger != null) {
            ledger.setInt(KEY_TIDE_PHASE, tidePhase);
            ledger.setInt(KEY_TIDE_REMAINING, tideRemaining);
            ledger.setInt(KEY_TIDE_TIER, tideTier);
            for (RegionSectorState.Sector s : sectors.all())
                if (!isSecured(s.id)) ledger.setBool(sectorEventKey(s.id, "tide_telegraph"), true);
        }
        if (tideToast != null)
            tideToast.accept("NIGHT DEBT TIER " + tideTier + " - THE GLOOM STIRS. A TIDE GATHERS (" + (tideWarningTicks / 20) + " S)");
    }

    /** The telegraph ends: the tide breaks over the frontier as a bounded wave. */
    private void breakTide(double px, double pz) {
        tidePhase = 2;
        tideRemaining = tideWaveTicks;
        if (ledger != null) {
            for (RegionSectorState.Sector s : sectors.all())
                if (!isSecured(s.id)) {
                    ledger.setBool(sectorEventKey(s.id, "tide_telegraph"), false);
                    ledger.setBool(sectorEventKey(s.id, "gloom_tide"), true);
                }
            ledger.setInt(KEY_TIDE_PHASE, tidePhase);
            ledger.setInt(KEY_TIDE_REMAINING, tideRemaining);
        }
        spawnWave(px, pz);
        if (tideToast != null)
            tideToast.accept("A GLOOM TIDE BREAKS OVER THE FRONTIER (" + tideMobs.size() + " LURKERS)");
    }

    /** Spawns the bounded frontier wave (3 + tier lurkers, capped). Secured
     *  sectors never host the wave (immune internally); NO block is touched. */
    private void spawnWave(double px, double pz) {
        if (mobs == null) return;
        int want = Math.min(tideWaveCap, 3 + tideTier);
        for (int i = 0; i < want * 3 && tideMobs.size() < want; i++) {   // bounded retries
            double[] spot = findFrontierSpot(px, pz);
            if (spot == null) continue;
            GloomLurker lurker = new GloomLurker(spot[0], spot[1], spot[2], rng);
            lurker.tideSpawned = true;
            mobs.mobs.add(lurker);
            tideMobs.add(lurker);
        }
    }

    /** A dark frontier surface spot within 16..40 blocks of the player, or null. */
    private double[] findFrontierSpot(double px, double pz) {
        for (int attempt = 0; attempt < 10; attempt++) {
            double ang = rng.nextDouble() * Math.PI * 2;
            int r = 16 + rng.nextInt(24);
            int x = (int) Math.floor(px + Math.cos(ang) * r);
            int z = (int) Math.floor(pz + Math.sin(ang) * r);
            if (!world.isLoaded(x, z)) continue;
            RegionSectorState.Sector s = sectors.sectorAt(layout, x, z);
            if (s != null && isSecured(s.id)) continue;   // secured: tide-immune
            for (int y = 150; y >= 8; y--) {
                int b = world.getBlock(x, y, z);
                if (b == -1) return null;
                if (b > 0 && bf.game.Blocks.solid(b)) {
                    if (world.getBlock(x, y + 1, z) == 0 && world.getBlock(x, y + 2, z) == 0
                            && world.getBlk(x, y + 1, z) <= 7 && world.getSky(x, y + 1, z) < 8)
                        return new double[]{x + 0.5, y + 1.02, z + 0.5};
                    break;
                }
            }
        }
        return null;
    }

    /** Dead tide mobs drop gloom_tendril residue (the gloom_vein_stone family). */
    private void harvestResidue() {
        Iterator<Mob> it = tideMobs.iterator();
        while (it.hasNext()) {
            Mob m = it.next();
            if (!m.dead) continue;
            it.remove();
            if (residueDrop != null && residueBlockId > 0)
                residueDrop.accept(new double[]{m.x, m.y + 0.5, m.z});
        }
    }

    /** Ends the tide: clears the sector event keys + the machine state. */
    private void endTide(boolean defeated) {
        tidePhase = 0;
        tideRemaining = 0;
        tideMobs.clear();
        if (ledger != null) {
            for (RegionSectorState.Sector s : sectors.all()) {
                ledger.setBool(sectorEventKey(s.id, "gloom_tide"), false);
                ledger.setBool(sectorEventKey(s.id, "tide_telegraph"), false);
            }
            ledger.setInt(KEY_TIDE_PHASE, 0);
            ledger.setInt(KEY_TIDE_REMAINING, 0);
        }
        if (tideToast != null)
            tideToast.accept(defeated ? "THE TIDE RECEDES - GLOOM TENDRIL RESIDUE LEFT BEHIND"
                    : "THE TIDE RECEDES");
    }

    /** Mid-tide persistence: the machine state rides the ledger keys so
     *  save/load restores the exact phase + countdown. */
    private void persistTide() {
        if (ledger != null) ledger.setInt(KEY_TIDE_REMAINING, tideRemaining);
    }

    private boolean isSecured(String sectorId) {
        return ledger != null && "secured".equals(ledger.getString("sector." + sectorId + ".tier", ""));
    }

    // ------------------------------------------------------------------ test/telemetry surface

    /** Live tide mobs (tests assert the bounded wave + residue drops). */
    public List<Mob> tideWave() { return tideMobs; }

    /** Tide telemetry line for the HUD/F3. */
    public String telemetry() {
        return String.format("night debt %.2f (%.0fW / %.0fW x %.1f)  tier %d  %s",
                nightDebtScore,
                world.electrical != null ? world.electrical.totalDelivered : 0f,
                referenceWattage,
                philosophyMultiplier(), tier,
                tidePhase == 1 ? "TIDE WARNING " + (tideRemaining / 20) + "s"
                        : tidePhase == 2 ? "GLOOM TIDE " + (tideRemaining / 20) + "s" : "calm");
    }

    /** Restores the tide state from the ledger keys (mid-tide save/load). */
    public void restoreTideFromLedger() {
        if (ledger == null) return;
        tidePhase = Math.clamp(ledger.getInt(KEY_TIDE_PHASE, 0), 0, 2);
        tideRemaining = ledger.getInt(KEY_TIDE_REMAINING, 0);
        tideTier = Math.clamp(ledger.getInt(KEY_TIDE_TIER, 0), 0, 4);
        tier = Math.clamp(ledger.getInt(KEY_TIER, 0), 0, 4);
    }
}
