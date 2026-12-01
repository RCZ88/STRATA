package bf.entity;

import bf.game.RegionSectorState;
import bf.world.World;
import bf.world.gen.StrataLayout;
import bf.world.save.WorldStateLedger;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Consumer;

/**
 * STRATA Stage C: the RUNTIME half of the enemy camps. While a player is
 * within {@link #ENGAGE_R} of an uncleared, unreclaimed camp center (stamped
 * by CampSpawner), the system keeps a per-stratum guard pack alive around
 * that camp - Stratum 1 raids field moss stalkers + a slag hound, Stratum 2
 * fields slag hounds + a feral automaton - and the moment the last guard of
 * a camp dies it flips the ledger key {@code poi.cleared.camp_<stratum>_<idx>}
 * and increments {@code poi.camps_cleared} (durable, milestone-visible).
 *
 * C2 GLOOM RECESSION consumers: camps inside a RECLAIMED sector never spawn
 * guards again (the camp converts to a safe build zone - the hostile
 * structure stays, the garrison does not), and camp turret spawn logic can
 * consult the same predicate through {@link #reclaimedCamp(int, int)}.
 */
public final class CampSystem {

    /** Guards spawn while the player is inside this radius of the camp. */
    public static final double ENGAGE_R = 48.0;

    // ---- G3.4: the sentry turret defense circuit ----
    /** The turret engages inside this radius of its own cell. */
    public static final double TURRET_R = 22.0;
    /** Fire cadence (ticks) per armed turret. */
    public static final int TURRET_CD = 50;
    /** Bolt damage (half-hearts) - comparable to a cinder hit. */
    public static final int TURRET_DMG = 4;
    /** Total bolts fired (telemetry + the G3.4 tests). */
    public int turretShots;
    /** True when the last tick saw at least one POWERED turret. */
    public boolean anyTurretArmed;

    private final World world;
    private final MobManager mobs;
    private RegionSectorState sectors;
    private StrataLayout layout;
    private WorldStateLedger ledger;
    private final Map<String, List<Mob>> guards = new HashMap<>();
    private final Map<String, Integer> spawnCd = new HashMap<>();
    /** Optional toast hook (Main wires the HUD). */
    public Consumer<String> toast;

    public CampSystem(World world, MobManager mobs) {
        this.world = world;
        this.mobs = mobs;
    }

    /** Stage C wiring: sector state + ledger access for the clear/reclaim rules. */
    public void configure(RegionSectorState sectors, StrataLayout layout, WorldStateLedger ledger) {
        this.sectors = sectors;
        this.layout = layout;
        this.ledger = ledger;
        if (ledger != null) ledger.addListener((k, t, v, s) -> {
            // a sector reclaiming mid-game converts its camps instantly
            if (k.startsWith("sector.") && k.endsWith(".reclaimed") && v != 0) dropReclaimedGuards();
        });
    }

    public static String key(int stratum, int idx) { return "poi.cleared.camp_" + stratum + "_" + idx; }

    public boolean cleared(int stratum, int idx) {
        return ledger != null && ledger.getBool(key(stratum, idx));
    }

    /** True when the position sits in a reclaimed sector (camp conversion rule). */
    public boolean reclaimedCamp(int x, int z) {
        if (sectors == null || layout == null || ledger == null) return false;
        RegionSectorState.Sector s = sectors.sectorAt(layout, x, z);
        return s != null && sectors.reclaimed(ledger, s.id);
    }

    /** Drops every guard whose camp now sits in a reclaimed sector. */
    private void dropReclaimedGuards() {
        for (List<Mob> g : guards.values())
            for (Mob m : new ArrayList<>(g))
                if (reclaimedCamp((int) m.x, (int) m.z)) { m.dead = true; }
    }

    /** Runs once per game tick with the player position. */
    public void tick(double px, double py, double pz) {
        tickSentryTurrets(px, py, pz);   // G3.4: the turret circuit runs regardless of the ledger
        if (ledger == null) return;
        for (int[] cc : world.campCenters) {
            int stratum = cc[3], idx = cc[4];
            String k = key(stratum, idx);
            double dx = px - cc[0], dz = pz - cc[2];
            double d = Math.hypot(dx, dz);
            if (cleared(stratum, idx)) continue;
            if (reclaimedCamp(cc[0], cc[2])) continue;         // converted: safe build zone
            if (d > ENGAGE_R) continue;

            List<Mob> pack = guards.computeIfAbsent(k, x -> new ArrayList<>());
            boolean allDead = !pack.isEmpty() && pack.stream().allMatch(m -> m.dead);
            pack.removeIf(m -> m.dead || !mobs.mobs.contains(m));
            if (allDead && d < ENGAGE_R * 1.5) {
                ledger.setBool(k, true);
                ledger.increment("poi.camps_cleared");
                guards.remove(k);
                if (toast != null) toast.accept("RAIDER CAMP CLEARED (" + ledger.getInt("poi.camps_cleared", 1) + ")");
                continue;
            }
            if (pack.isEmpty() && spawnCd.getOrDefault(k, 0) <= 0 && d < ENGAGE_R * 0.9) {
                spawnCd.put(k, 120);
                bf.util.Rng r = bf.util.Rng.seed2(world.seed, 0xC4A0, stratum, idx);
                for (int i = 0; i < 3; i++) {
                    double ang = r.nextDouble() * Math.PI * 2, rad = 6 + r.nextDouble() * 6;
                    double gx = cc[0] + Math.cos(ang) * rad, gz = cc[2] + Math.sin(ang) * rad;
                    int gy = surfaceAt(gx, gz);
                    if (gy <= 0) continue;
                    Mob m;
                    if (stratum == 1) {
                        m = (i == 0) ? new SlagHound(gx, gy + 1.02, gz, r)
                                : new MossStalker(gx, gy + 1.02, gz, r);
                    } else {
                        m = (i == 0) ? new FeralAutomaton(gx, gy + 1.02, gz, r)
                                : new SlagHound(gx, gy + 1.02, gz, r);
                    }
                    mobs.mobs.add(m);
                    pack.add(m);
                }
                if (toast != null) toast.accept("RAIDER CAMP GUARDS ALERTED");
            }
        }
        for (Map.Entry<String, Integer> e : spawnCd.entrySet())
            if (e.getValue() > 0) e.setValue(e.getValue() - 1);
    }

    /** G3.4: the camp sentry turret defense circuit. A turret is ARMED iff
     *  its block is intact AND the electrical grid energizes its cell (the
     *  camp transformer generator + the buried-conduit riser feed it). Armed
     *  turrets track the player inside TURRET_R and fire real bolts every
     *  TURRET_CD ticks. Creative players are never targeted (G2.4). */
    private void tickSentryTurrets(double px, double py, double pz) {
        anyTurretArmed = false;
        for (int[] t : world.campTurrets) {
            int tx = t[0], ty = t[1], tz = t[2];
            if (world.getBlock(tx, ty, tz) != bf.game.Blocks.CAMP_SENTRY_TURRET) continue;
            boolean powered = world.electrical.isCellEnergized(tx, ty, tz);
            if (powered) anyTurretArmed = true;
            if (!powered || fireCd > 0) continue;
            double dx = px - (tx + 0.5), dy = py - (ty + 0.6), dz = pz - (tz + 0.5);
            double d2 = dx * dx + dy * dy + dz * dz;
            if (d2 > TURRET_R * TURRET_R || d2 < 2.0) continue;
            // lead the shot slightly toward the player's chest
            double d = Math.sqrt(d2);
            double vx = dx / d * 0.85, vy = dy / d * 0.85 + 0.04, vz = dz / d * 0.85;
            SentryBolt bolt = new SentryBolt(tx + 0.5, ty + 0.6, tz + 0.5, vx, vy, vz,
                    playerRef, TURRET_DMG, "Shot down by a camp sentry turret");
            bolt.onPlayerHit = hitPlayer;
            bolt.onImpact = shotFx;
            if (projectiles != null) {
                projectiles.add(bolt);
                turretShots++;
                fireCd = TURRET_CD;
                if (shotFx != null) shotFx.run();
            }
        }
        if (fireCd > 0) fireCd--;
    }

    /** Bolt list (EntityManager.projectiles) - Main wires it. */
    public List<Projectile> projectiles;
    /** Live player reference (Main wires it; null = no targeting). */
    public Player playerRef;
    /** Damage callback: (dmg, cause) - Main routes it through Player.damage
     *  so armor/creative/iframes rules all apply. */
    public java.util.function.BiConsumer<Integer, String> hitPlayer;
    /** G1.5 + G3.4: turret shot FX hook (bolt crack sound) - Main wires it. */
    public Runnable shotFx;
    private int fireCd;

    /** First solid surface height under a position, or -1. */
    private int surfaceAt(double x, double z) {
        int bx = (int) Math.floor(x), bz = (int) Math.floor(z);
        for (int y = 200; y >= 1; y--) {
            int b = world.getBlock(bx, y, bz);
            if (b == -1) return -1;
            if (b > 0 && bf.game.Blocks.solid(b) && !bf.game.Blocks.liquid(b)) return y;
        }
        return -1;
    }

    /** Live guards per camp key (tests + telemetry). */
    public Map<String, List<Mob>> liveGuards() { return guards; }
}
