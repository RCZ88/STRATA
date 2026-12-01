package bf.game;

import bf.world.gen.StrataLayout;
import bf.world.save.WorldStateLedger;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * STRATA Stage B: Module 3 - REGION SECTOR STATE. Each stratum ring is
 * divided into NAMED TACTICAL SECTORS (S1_VALLEY_DAM, S2_FOUNDRY_RING,
 * S3_VALVE_WEST, ...) loaded from /worldgen/sectors.json; a world position
 * resolves to its sector by (stratum, theta) around World Origin.
 *
 * Runtime state - powered / reclaimed / waterLevelOverride / bossDefeated -
 * persists in the WorldStateLedger under sector.&lt;ID&gt;.&lt;field&gt; inside the
 * same SQLite transaction as chunks (no new tables, no new files):
 *   powered        - the sector's Substation/Dam/Turbine feeds an active grid
 *   reclaimed      - Gloom recession: raised ambient clarity, hostile camps
 *                    convert to safe build zones, gloom_lurker (light<=7)
 *                    spawns disable
 *   waterLevel     - nullable int override; powering an anchor_water_pump
 *                    animates the drawdown (e.g. S3_VALVE_WEST 62 -> 28) and
 *                    exposes dry factory floors WITHOUT regenerating chunks
 *   bossDefeated   - prevents respawn-on-load of cleared arena bosses
 */
public final class RegionSectorState {

    /** One tactical sector. */
    public static final class Sector {
        public String id, name;
        public int stratum;
        public double thetaMin, thetaMax;      // degrees, half-open [min, max)
        public int waterLevelDefault = 62;
        public int drainTarget = -1;           // -1 = not drainable
    }

    private final List<Sector> sectors = new ArrayList<>();

    private RegionSectorState() { }

    // ------------------------------------------------------------------ loading

    public static RegionSectorState load() {
        RegionSectorState rss = new RegionSectorState();
        try (InputStream in = RegionSectorState.class.getResourceAsStream("/worldgen/sectors.json")) {
            if (in == null) throw new IllegalStateException("sectors.json missing from classpath");
            JsonObject root = new Gson().fromJson(new String(in.readAllBytes(), StandardCharsets.UTF_8), JsonObject.class);
            for (JsonElement el : root.getAsJsonArray("sectors")) {
                JsonObject o = el.getAsJsonObject();
                Sector s = new Sector();
                s.id = o.get("id").getAsString();
                s.name = o.has("name") ? o.get("name").getAsString() : s.id;
                s.stratum = o.get("stratum").getAsInt();
                JsonArray th = o.getAsJsonArray("thetaDeg");
                s.thetaMin = th.get(0).getAsDouble();
                s.thetaMax = th.get(1).getAsDouble();
                if (o.has("waterLevelDefault")) s.waterLevelDefault = o.get("waterLevelDefault").getAsInt();
                if (o.has("drainTarget")) s.drainTarget = o.get("drainTarget").getAsInt();
                rss.sectors.add(s);
            }
        } catch (Exception e) {
            System.err.println("[sectors] JSON failed: " + e);
        }
        return rss;
    }

    // ------------------------------------------------------------------ queries

    public int count() { return sectors.size(); }
    public List<Sector> all() { return sectors; }
    public Sector sector(String id) {
        for (Sector s : sectors) if (s.id.equals(id)) return s;
        return null;
    }
    public List<Sector> sectorsof(int stratum) {
        List<Sector> out = new ArrayList<>();
        for (Sector s : sectors) if (s.stratum == stratum) out.add(s);
        return out;
    }

    /**
     * Resolves a world position to its tactical sector by stratum +
     * polar angle around World Origin (0,0). The FIRST sector of a stratum
     * also covers the wraparound wedge.
     */
    public Sector sectorAt(StrataLayout layout, int x, int z) {
        int stratum = layout.stratumAt(x, z);
        double theta = Math.toDegrees(Math.atan2(z, x));
        List<Sector> ring = sectorsof(stratum);
        if (ring.isEmpty()) return null;
        for (Sector s : ring) {
            if (inWedge(s, theta)) return s;
        }
        return ring.get(0);   // full-circle rings (e.g. S5) always match
    }

    private static boolean inWedge(Sector s, double theta) {
        double t = ((theta % 360.0) + 360.0) % 360.0;
        if (s.thetaMin <= s.thetaMax) return t >= s.thetaMin && t < s.thetaMax;
        return t >= s.thetaMin || t < s.thetaMax;   // wraparound wedge
    }

    // ------------------------------------------------------------------ state (WorldStateLedger-backed)

    public static String key(String sectorId, String field) { return "sector." + sectorId + "." + field; }

    public boolean powered(WorldStateLedger led, String id) { return led.getBool(key(id, "powered")); }
    public void setPowered(WorldStateLedger led, String id, boolean v) { led.setBool(key(id, "powered"), v); }

    public boolean reclaimed(WorldStateLedger led, String id) { return led.getBool(key(id, "reclaimed")); }
    public void setReclaimed(WorldStateLedger led, String id, boolean v) { led.setBool(key(id, "reclaimed"), v); }

    public boolean bossDefeated(WorldStateLedger led, String id) { return led.getBool(key(id, "bossDefeated")); }
    public void setBossDefeated(WorldStateLedger led, String id, boolean v) { led.setBool(key(id, "bossDefeated"), v); }

    /** Nullable water level override (null = use worldgen default). */
    public Integer waterLevelOverride(WorldStateLedger led, String id) {
        return led.has(key(id, "waterLevel")) ? led.getInt(key(id, "waterLevel"), 62) : null;
    }

    public void setWaterLevel(WorldStateLedger led, String id, int y) { led.setInt(key(id, "waterLevel"), y); }

    /** Effective water plane for a position: override if set, else the sector default. */
    public int waterLevelAt(StrataLayout layout, WorldStateLedger led, int x, int z) {
        Sector s = sectorAt(layout, x, z);
        if (s == null) return 62;
        Integer o = waterLevelOverride(led, s.id);
        return o == null ? s.waterLevelDefault : o;
    }
}
