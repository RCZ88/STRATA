package bf.entity;

import bf.game.GameState;
import bf.game.Blocks;
import bf.util.Rng;
import bf.world.World;

import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

/**
 * Spawns and despawns mobs around the player: husks prowl at night, cinders
 * crawl out of lava country and deep caves, stalkers haunt the dark, peaceful
 * grazers roam grassland by day, and the HUSK KING rises when the quests
 * summon him. Bounded populations.
 *
 * Phase 2B: all randomness comes from one seeded Rng (deterministic spawns -
 * Audit Risk #7), and player-damage events feed the Phase 2A sensory post-FX
 * (directional vignette + recoil, cinder burns blind).
 */
public final class MobManager {
    public final List<Mob> mobs = new ArrayList<>();
    private final Rng rng;
    private int spawnCd = 40;

    public MobManager() { this(0x53EEDL); }        // headless tests: fixed stream
    public MobManager(long seed) { rng = new Rng(seed); }

    /** The live boss of any kind (Husk King, Valkor - for the HUD bar). */
    public Mob boss() {
        for (Mob m : mobs) if (m.boss) return m;
        return null;
    }

    /** Phase 5: the live Valkor, or null. */
    public Valkor valkor() {
        for (Mob m : mobs) if (m instanceof Valkor v) return v;
        return null;
    }

    /** Phase 5: kills + loot drops are hooked by Main (victory banner, drops). */
    public java.util.function.Consumer<Valkor> valkorDeathHook;
    /** Phase 8: colossus kills are hooked by Main (blast-hall victory). */
    public java.util.function.Consumer<IronColossus> colossusDeathHook;

    public void update(World w, Player player, boolean night) {
        update(w, player, night, null);
    }

    public void update(World w, Player player, boolean night, GameState state) {
        for (Iterator<Mob> it = mobs.iterator(); it.hasNext(); ) {
            Mob m = it.next();
            m.mobTick(w, player.x, player.y, player.z, !night);
            // Phase 5: Valkor's charge slam runs BEFORE his contact jab - the
            // big AOE hit claims the damage window, the jab follows
            if (m instanceof Valkor v && v.slammedThisTick) {
                double sdx = player.x - v.x, sdz = player.z - v.z, sdy = player.y - v.y;
                if (player.onGround && sdx * sdx + sdz * sdz < 25.0 && Math.abs(sdy) < 4.0
                        && player.damage(v.slamDamage(), "Slammed by Valkor, the Cold Forge")) {
                    double len = Math.max(0.01, Math.sqrt(sdx * sdx + sdz * sdz));
                    player.vx += sdx / len * 0.75;
                    player.vz += sdz / len * 0.75;
                    player.vy = Math.max(player.vy, 0.42);
                    if (state != null) {
                        state.fx.onDamaged(v.x, v.z, player.x, player.z);
                        state.fx.applyStun(0.5f);
                    }
                }
            }
            int dmg = m.tryAttack(player.x, player.y, player.z);
            if (dmg > 0 && player.damage(dmg, m.kind == Mob.Kind.HUSK_KING ? "Crushed by the Husk King"
                        : m.kind == Mob.Kind.VALKOR ? "Gored by Valkor, the Cold Forge"
                        : m.kind == Mob.Kind.CINDER ? "Burned by a Cinder"
                        : m.kind == Mob.Kind.STALKER ? "Cut down by a Stalker"
                        : m.kind == Mob.Kind.GLOOM_STALKER ? "Slain by a Gloom Stalker"
                        : m.kind == Mob.Kind.IRON_COLOSSUS ? "Flattened by the Iron Colossus"
                        : m.kind == Mob.Kind.FERAL_AUTOMATON ? "Welded apart by a Feral Automaton"
                        : "Slain by a Husk")) {
                if (state != null) {
                    state.fx.onDamaged(m.x, m.z, player.x, player.z);
                    if (m.kind == Mob.Kind.CINDER) state.fx.applyBlind(0.35f);
                    if (m.kind == Mob.Kind.HUSK_KING) state.fx.applyStun(0.35f);
                    if (m.kind == Mob.Kind.VALKOR) state.fx.applyStun(0.35f);
                }
                double kx = player.x - m.x, kz = player.z - m.z;
                double len = Math.max(0.01, Math.sqrt(kx * kx + kz * kz));
                double kb = m.kind == Mob.Kind.HUSK_KING ? 0.55 : 0.3;
                player.vx += kx / len * kb;
                player.vz += kz / len * kb;
                player.vy = Math.max(player.vy, m.kind == Mob.Kind.HUSK_KING ? 0.34 : 0.18);
            }
            if (m.dead) {
                // Phase 5: one-shot Valkor kill hook (loot + victory banner)
                if (m instanceof Valkor vv && !vv.lootDropped && valkorDeathHook != null)
                    valkorDeathHook.accept(vv);
                // Phase 8: one-shot Iron Colossus kill hook (forge victory)
                if (m instanceof IronColossus ic && !ic.lootDropped && colossusDeathHook != null)
                    colossusDeathHook.accept(ic);
                it.remove();
            }
        }

        if (--spawnCd > 0) return;
        spawnCd = 40 + rng.nextInt(50);

        int husks = 0, grazers = 0, cinders = 0, stalkers = 0, gloomStalkers = 0, colossi = 0, ferals = 0, critters = 0;
        for (Mob m : mobs) {
            switch (m.kind) {
                case HUSK -> husks++;
                case GRAZER -> grazers++;
                case CINDER -> cinders++;
                case STALKER -> stalkers++;
                case GLOOM_STALKER -> gloomStalkers++;
                case IRON_COLOSSUS -> colossi++;
                case FERAL_AUTOMATON -> ferals++;
                case CRITTER_45A1 -> critters++;
                default -> { }
            }
        }

        if (night && husks < 8) {
            double[] spot = findSpot(w, player, 12, 26);
            if (spot != null) mobs.add(new Mob(Mob.Kind.HUSK, spot[0], spot[1], spot[2], rng));
        }
        if (!night && grazers < 6) {
            double[] spot = findSpot(w, player, 10, 24);
            if (spot != null) {
                int below = w.getBlock((int) Math.floor(spot[0]), (int) Math.floor(spot[1] - 0.5), (int) Math.floor(spot[2]));
                if (below == Blocks.GRASS || below == Blocks.SNOW_GRASS || below == Blocks.SAND)
                    mobs.add(new Mob(Mob.Kind.GRAZER, spot[0], spot[1], spot[2], rng));
            }
        }
        // cinders: near lava at night, or in deep caves any time
        if ((night && cinders < 4) || cinders < 2) {
            double[] spot = findDarkSpot(w, player, 10, 28, 46);
            if (spot != null && (night || spot[1] < 50)) {
                boolean nearLava = false;
                int bx = (int) Math.floor(spot[0]), by = (int) Math.floor(spot[1]), bz = (int) Math.floor(spot[2]);
                for (int dx = -4; dx <= 4 && !nearLava; dx += 2)
                    for (int dy = -3; dy <= 3 && !nearLava; dy += 2)
                        for (int dz = -4; dz <= 4 && !nearLava; dz += 2)
                            if (w.getBlock(bx + dx, by + dy, bz + dz) == Blocks.LAVA) nearLava = true;
                if (nearLava || w.getBlock(bx, by, bz) == Blocks.LAVA)
                    mobs.add(new Mob(Mob.Kind.CINDER, spot[0], spot[1], spot[2], rng));
            }
        }
        // stalkers: only in real darkness (caves or midnight surface)
        if (stalkers < 3) {
            double[] spot = findDarkSpot(w, player, 14, 32, 60);
            if (spot != null) mobs.add(new Mob(Mob.Kind.STALKER, spot[0], spot[1], spot[2], rng));
        }
        // Phase 7: gloom stalkers prowl true darkness (same niche, hates light)
        if (gloomStalkers < 3) {
            double[] spot = findDarkSpot(w, player, 14, 32, 60);
            if (spot != null) mobs.add(new GloomStalker(spot[0], spot[1], spot[2], rng));
        }
        // Phase 7: one iron colossus guards the deep dark (boss-class, rare)
        if (colossi < 1 && rng.nextInt(6) == 0) {
            double[] spot = findDarkSpot(w, player, 22, 40, 40);
            if (spot != null) mobs.add(new IronColossus(spot[0], spot[1], spot[2], rng));
        }
        // Phase 8: feral automatons ambush dark machine strata (near metal blocks)
        if (ferals < 3) {
            double[] spot = findDarkSpot(w, player, 14, 34, 55);
            if (spot != null && rng.nextInt(3) == 0) {
                int bx = (int) Math.floor(spot[0]), by = (int) Math.floor(spot[1]), bz = (int) Math.floor(spot[2]);
                boolean nearMetal = false;
                for (int dx = -6; dx <= 6 && !nearMetal; dx += 3)
                    for (int dy = -4; dy <= 4 && !nearMetal; dy += 2)
                        for (int dz = -6; dz <= 6 && !nearMetal; dz += 3) {
                            int b = w.getBlock(bx + dx, by + dy, bz + dz);
                            if (b == Blocks.RUSTED_PIPES || b == Blocks.CONDUIT_TRIM || b == Blocks.CUSHIONED_BULKHEAD
                                    || b == Blocks.FOUNDRY_RIVETED_STEEL || b == Blocks.WEATHERED_IRON)
                                nearMetal = true;
                        }
                if (nearMetal) mobs.add(new FeralAutomaton(spot[0], spot[1], spot[2], rng));
            }
        }
        // Phase 8: ambient studio critters graze daylight biomes (passive)
        if (!night && critters < 5 && rng.nextInt(3) == 0) {
            double[] spot = findSpot(w, player, 10, 26);
            if (spot != null) mobs.add(new Critter45a1(spot[0], spot[1], spot[2], rng));
        }
    }

    /** Phase 8: summons the Iron Colossus at a forge arena (blast hall). Returns him. */
    public IronColossus spawnIronColossus(World w, double x, double y, double z) {
        IronColossus col = new IronColossus(x, y, z, rng);
        mobs.add(col);
        return col;
    }

    /** Summons the Husk King 16-22 blocks from the player. Returns him. */
    public Mob spawnBoss(World w, Player player) {
        if (boss() != null) return boss();   // already risen
        double[] spot = findSpot(w, player, 16, 22);
        if (spot == null) spot = findDarkSpot(w, player, 14, 24, 128);
        if (spot == null) spot = new double[]{player.x + 14, player.y + 1, player.z};
        Mob king = new Mob(Mob.Kind.HUSK_KING, spot[0], spot[1], spot[2], rng);
        mobs.add(king);
        return king;
    }

    /** Phase 5: Valkor rises at the EXACT foundry pad position (no spot
     *  search - the arena is his home). */
    public Valkor spawnValkor(World w, double x, double y, double z) {
        Valkor v = new Valkor(x, y, z);
        mobs.add(v);
        return v;
    }

    /** Random loaded surface spot minR..maxR from the player, or null. */
    private double[] findSpot(World w, Player p, int minR, int maxR) {
        for (int attempt = 0; attempt < 8; attempt++) {
            double ang = rng.nextDouble() * Math.PI * 2;
            int r = minR + rng.nextInt(Math.max(1, maxR - minR));
            int x = (int) Math.floor(p.x + Math.cos(ang) * r);
            int z = (int) Math.floor(p.z + Math.sin(ang) * r);
            if (!w.isLoaded(x, z)) continue;
            for (int y = 120; y >= 8; y--) {
                int b = w.getBlock(x, y, z);
                if (b == -1) return null;
                if (b > 0 && Blocks.solid(b)) {
                    if (w.getBlock(x, y + 1, z) == 0 && w.getBlock(x, y + 2, z) == 0
                            && w.getBlock(x, y + 1, z) != Blocks.WATER
                            && w.getSky(x, y + 1, z) >= 10)   // surface, not inside a cave
                        return new double[]{x + 0.5, y + 1.02, z + 0.5};
                    break; // buried or water-covered column
                }
            }
        }
        return null;
    }

    /** Random loaded spot in LOW LIGHT (cave or night surface), searching up to yMax. */
    private double[] findDarkSpot(World w, Player p, int minR, int maxR, int yMax) {
        for (int attempt = 0; attempt < 10; attempt++) {
            double ang = rng.nextDouble() * Math.PI * 2;
            int r = minR + rng.nextInt(Math.max(1, maxR - minR));
            int x = (int) Math.floor(p.x + Math.cos(ang) * r);
            int z = (int) Math.floor(p.z + Math.sin(ang) * r);
            if (!w.isLoaded(x, z)) continue;
            int top = Math.min(yMax, 150);
            for (int y = top; y >= 8; y--) {
                int b = w.getBlock(x, y, z);
                if (b == -1) return null;
                if (b > 0 && Blocks.solid(b)) {
                    if (w.getBlock(x, y + 1, z) == 0 && w.getBlock(x, y + 2, z) == 0
                            && w.getBlock(x, y + 1, z) != Blocks.WATER
                            && w.getSky(x, y + 1, z) < 8)     // dark = cave or deep night
                        return new double[]{x + 0.5, y + 1.02, z + 0.5};
                    break;
                }
            }
        }
        return null;
    }

    /** Nearest mob whose per-kind hitbox intersects the eye ray within reach,
     *  or null. Phase 6 quality fix: the old single fixed box (x±0.45, y+1.95)
     *  made Valkor's full body unclickable above the shoulder and beyond
     *  x±0.45 - now every kind uses its own reach box (Valkor's covers the
     *  whole 2.0 x 2.75 x 4.5 rendered body: x/z±1.0, height 2.75). */
    public Mob raycast(double ex, double ey, double ez, double dx, double dy, double dz, double reach) {
        Mob best = null;
        double bestT = reach;
        for (Mob m : mobs) {
            if (m.dead) continue;
            double[] hb = hitboxOf(m);
            double t = rayAabb(ex, ey, ez, dx, dy, dz,
                    m.x - hb[0], m.y, m.z - hb[2], m.x + hb[0], m.y + hb[1], m.z + hb[2]);
            if (t >= 0 && t < bestT) { bestT = t; best = m; }
        }
        return best;
    }

    /** Per-kind targetable half-extents {xw, yh, zw} (Valkor matches the
     *  RENDER_SCALE-d body exactly; bosses read slightly generous on purpose). */
    private static double[] hitboxOf(Mob m) {
        return switch (m.kind) {
            case HUSK ->      new double[]{0.34, 1.9, 0.34};
            case GRAZER ->    new double[]{0.52, 1.35, 0.52};
            case CINDER ->    new double[]{0.32, 1.05, 0.32};
            case STALKER ->   new double[]{0.34, 2.25, 0.34};
            case HUSK_KING -> new double[]{0.62, 3.4, 0.62};
            case VALKOR ->    new double[]{Valkor.RENDER_SCALE * 2.0, Valkor.RENDER_SCALE * 5.5, Valkor.RENDER_SCALE * 2.0};
            // Phase 7: Wave-2 boxmodel mobs (authored voxel bounds x render scale)
            case GLOOM_STALKER -> new double[]{0.45, GloomStalker.RENDER_SCALE * 1.62, 0.55};
            case IRON_COLOSSUS -> new double[]{IronColossus.RENDER_SCALE * 3.56,
                    IronColossus.RENDER_SCALE * 14.0, IronColossus.RENDER_SCALE * 2.5};
            // Phase 8: Wave 3 boxmodel mobs
            case FERAL_AUTOMATON -> new double[]{0.3, 1.45, 0.3};
            case CRITTER_45A1 -> new double[]{0.28, 0.9, 0.28};
        };
    }

    /** Entry distance of a ray into an AABB, or -1 if it misses. */
    private static double rayAabb(double ox, double oy, double oz, double dx, double dy, double dz,
                                  double x0, double y0, double z0, double x1, double y1, double z1) {
        double tmin = 0, tmax = Double.MAX_VALUE;
        if (Math.abs(dx) < 1e-9) { if (ox < x0 || ox > x1) return -1; }
        else {
            double t1 = (x0 - ox) / dx, t2 = (x1 - ox) / dx;
            tmin = Math.max(tmin, Math.min(t1, t2));
            tmax = Math.min(tmax, Math.max(t1, t2));
        }
        if (Math.abs(dy) < 1e-9) { if (oy < y0 || oy > y1) return -1; }
        else {
            double t1 = (y0 - oy) / dy, t2 = (y1 - oy) / dy;
            tmin = Math.max(tmin, Math.min(t1, t2));
            tmax = Math.min(tmax, Math.max(t1, t2));
        }
        if (Math.abs(dz) < 1e-9) { if (oz < z0 || oz > z1) return -1; }
        else {
            double t1 = (z0 - oz) / dz, t2 = (z1 - oz) / dz;
            tmin = Math.max(tmin, Math.min(t1, t2));
            tmax = Math.min(tmax, Math.max(t1, t2));
        }
        return tmax >= tmin && tmax > 0 ? Math.max(tmin, 0) : -1;
    }

    public void clear() { mobs.clear(); }

    public int count(Mob.Kind k) {
        int n = 0;
        for (Mob m : mobs) if (m.kind == k) n++;
        return n;
    }
}
