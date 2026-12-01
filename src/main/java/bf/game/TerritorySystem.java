package bf.game;

import bf.world.ElectricalSystem;
import bf.world.World;
import bf.world.save.WorldStateLedger;

import java.util.HashMap;
import java.util.Map;

/**
 * STRATA Stage D1: THE TWO TERRITORY TIERS (docs/STRATA_V5_2_CONTRACT.md §3.3).
 *
 * <b>frontier</b> - unreclaimed country with active player power / Tether
 * Stakes: Night Debt pressure applies, and if grid power is lost a
 * <b>90-second flickering grace countdown</b> runs before gloom_lurker spawns
 * resume (the frontier's lights keep the dark at bay for one last minute).
 *
 * <b>secured</b> - a reclaimed sector: <b>never decays</b>, camps stay safe
 * build zones, lurkers never spawn, and only its border edges feel Gloom
 * Tides.
 *
 * The authority key is {@code sector.<id>.tier} ("frontier" | "secured"),
 * derived-on-write from the existing persistence substrate
 * ({@code sector.<id>.reclaimed} / {@code sector.<id>.powered}). The 90 s
 * blackout grace persists as {@code sector.<id>.blackout_remaining} (int
 * ticks) + the event key {@code sector.<id>.event.blackout} (bool) so
 * save/load mid-grace restores exactly. Spawning, gloom haze, build rights
 * and Tide targeting read the LEDGER through this class - no duplicate
 * state caches.
 */
public final class TerritorySystem {

    /** The 90 s flickering grace after a frontier sector loses grid power. */
    public static final int BLACKOUT_GRACE_TICKS = 90 * 20;

    private final World world;
    private RegionSectorState sectors;
    private WorldStateLedger ledger;
    /** Per-sector "has live player grid power" scan cache (rebuilt each tick
     *  from ElectricalSystem.knownCells - a derived view, never authority). */
    private final Map<String, Boolean> powered = new HashMap<>();
    /** Per-sector grid-power edge detector (power lost -> grace countdown). */
    private final Map<String, Boolean> hadPower = new HashMap<>();

    public TerritorySystem(World world) { this.world = world; }

    /** Stage D1 wiring: sector state + ledger + the reclaim listener. */
    public void configure(RegionSectorState sectors, WorldStateLedger ledger) {
        this.sectors = sectors;
        this.ledger = ledger;
        if (ledger == null) return;
        // a sector reclaiming mid-game writes its secured tier instantly (and
        // permanently - secured never decays)
        ledger.addListener((k, t, v, s) -> {
            if (k.startsWith("sector.") && k.endsWith(".reclaimed") && v != 0) {
                String id = k.substring("sector.".length(), k.length() - ".reclaimed".length());
                writeTier(id, "secured");
            }
        });
        // boot: derive tiers for every sector from the persisted substrate
        for (RegionSectorState.Sector sec : sectors.all()) {
            String existing = tierOf(sec.id);
            if (existing == null) {
                if (sectors.reclaimed(ledger, sec.id)) writeTier(sec.id, "secured");
            }
        }
    }

    // ------------------------------------------------------------------ tier authority

    /** The tier key for a sector id, or null when unset. */
    public String tierOf(String sectorId) {
        return ledger == null ? null : ledger.getString("sector." + sectorId + ".tier", null);
    }

    /** The effective territory tier at a world position: "secured" (reclaimed),
     *  "frontier" (unreclaimed with live player grid power), or "wild" (no
     *  player presence yet). Reads the ledger first, derives otherwise. */
    public String tierAt(int x, int z) {
        if (sectors == null || ledger == null) return "wild";
        RegionSectorState.Sector s = sectors.sectorAt(world.gen.strata, x, z);
        if (s == null) return "wild";
        String t = tierOf(s.id);
        if (t != null) return t;
        if (sectors.reclaimed(ledger, s.id)) return "secured";
        return "wild";
    }

    private void writeTier(String sectorId, String tier) {
        ledger.setString("sector." + sectorId + ".tier", tier);
    }

    // ------------------------------------------------------------------ blackout grace

    /** True while the 90 s flickering grace countdown runs for the sector at
     *  this position (frontier power just lost - lurkers still suppressed). */
    public boolean graceActiveAt(int x, int z) {
        if (sectors == null || ledger == null) return false;
        RegionSectorState.Sector s = sectors.sectorAt(world.gen.strata, x, z);
        if (s == null) return false;
        return ledger.getInt(blackoutKey(s.id), 0) > 0;
    }

    private static String blackoutKey(String sectorId) { return "sector." + sectorId + ".blackout_remaining"; }
    public static String blackoutEventKey(String sectorId) { return "sector." + sectorId + ".event.blackout"; }

    // ------------------------------------------------------------------ tick

    /** Runs once per game tick: scans the live grid for player power per
     *  sector, writes frontier/secured tier keys, and drives the 90 s
     *  blackout-grace countdowns (persisted in the ledger). */
    public void tick() {
        if (sectors == null || ledger == null) return;
        // ---- 1. per-sector live player grid power (derived view, rebuilt
        //          every tick from the electrical knownCells)
        powered.clear();
        ElectricalSystem es = world.electrical;
        for (int[] c : es.knownCells.values()) {
            if (!es.isCellEnergized(c[0], c[1], c[2])) continue;
            RegionSectorState.Sector s = sectors.sectorAt(world.gen.strata, c[0], c[2]);
            if (s == null) continue;
            powered.put(s.id, true);
        }

        // ---- 2. tier writes + the power-loss edge detector per sector
        for (RegionSectorState.Sector s : sectors.all()) {
            boolean hasPower = Boolean.TRUE.equals(powered.get(s.id));
            boolean had = Boolean.TRUE.equals(hadPower.get(s.id));
            if (sectors.reclaimed(ledger, s.id)) {
                writeTier(s.id, "secured");                       // never decays
                hadPower.put(s.id, false);
                // a secured sector's grace state (if any) is void
                if (ledger.getInt(blackoutKey(s.id), 0) > 0) {
                    ledger.setInt(blackoutKey(s.id), 0);
                    ledger.setBool(blackoutEventKey(s.id), false);
                }
                continue;
            }
            if (hasPower) {
                if (!"frontier".equals(tierOf(s.id))) writeTier(s.id, "frontier");
                // power returned: the grace countdown dies (lights back on)
                if (ledger.getInt(blackoutKey(s.id), 0) > 0) {
                    ledger.setInt(blackoutKey(s.id), 0);
                    ledger.setBool(blackoutEventKey(s.id), false);
                }
                hadPower.put(s.id, true);
            } else if (had) {
                // the frontier just lost its grid: 90 s of flickering grace
                if (ledger.getInt(blackoutKey(s.id), 0) <= 0) {
                    ledger.setInt(blackoutKey(s.id), BLACKOUT_GRACE_TICKS);
                    ledger.setBool(blackoutEventKey(s.id), true);
                }
                hadPower.put(s.id, false);
            }
        }

        // ---- 3. run every active grace countdown down (persisted per tick)
        for (RegionSectorState.Sector s : sectors.all()) {
            int left = ledger.getInt(blackoutKey(s.id), 0);
            if (left <= 0) continue;
            ledger.setInt(blackoutKey(s.id), left - 1);
            if (left - 1 == 0) ledger.setBool(blackoutEventKey(s.id), false);
        }
    }

    /** True while any frontier sector's grace countdown is running (the HUD
     *  flicker hook + tests). */
    public boolean anyGraceActive() {
        for (RegionSectorState.Sector s : sectors.all())
            if (ledger.getInt(blackoutKey(s.id), 0) > 0) return true;
        return false;
    }

    /** Telemetry for the HUD/F3 + tests. */
    public String telemetry() {
        int secured = 0, frontier = 0, grace = 0;
        for (RegionSectorState.Sector s : sectors.all()) {
            String t = tierOf(s.id);
            if ("secured".equals(t)) secured++;
            else if ("frontier".equals(t)) frontier++;
            if (ledger.getInt(blackoutKey(s.id), 0) > 0) grace++;
        }
        return "territory " + secured + " secured / " + frontier + " frontier"
                + (grace > 0 ? " / " + grace + " BLACKOUT GRACE" : "");
    }
}
