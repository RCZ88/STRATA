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

    /** Stage C2: GLOOM RECESSION consumer - when true at a spawn spot, dark-zone
     *  hostile spawns (gloom lurkers) are suppressed there (reclaimed sectors
     *  raise their clarity; the gloom never respawns inside them). Main wires
     *  this to RegionSectorState.reclaimed through the player's world. */
    public java.util.function.BiPredicate<Integer, Integer> hostileSpawnGate;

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
    /** PART 1: generic apex-boss death hook (loot + victory banner by kind). */
    public java.util.function.Consumer<Mob> bossDeathHook;

    // ------------------------------------------------------------------ PHASE 3.2: the custom mob/boss spawn registry

    /** Mob ids the spawn system accepts (autocomplete + eggs + /spawn mob). */
    public static List<String> mobIds() {
        List<String> out = new ArrayList<>();
        for (Mob.Kind k : Mob.Kind.values())
            out.add(k.name().toLowerCase());
        out.add("husk_king");
        return out;
    }

    /** Boss ids + their DESIGN BRIDGE ALIASES (valkor_boss/valkor ->
     * valkor_iron_colossus, ophir -> ophir_abyssal_leviathan, solis_zero ->
     * solis_zero_broken_relay). */
    public static List<String> bossIds() {
        return List.of("husk_king", "valkor", "iron_colossus", "kiln_warden",
                "valkor_iron_colossus", "valkor_boss", "ophir", "ophir_abyssal_leviathan",
                "solis_zero", "solis_zero_broken_relay", "bramble_sentinel");
    }

    /** Resolves a mob id (kind name or alias) to its Kind; null when unknown. */
    public static Mob.Kind resolveMobId(String id) {
        String k = id == null ? "" : id.trim().toLowerCase();
        for (Mob.Kind kind : Mob.Kind.values())
            if (kind.name().toLowerCase().equals(k)) return kind;
        if (k.equals("husk_king") || k.equals("king")) return Mob.Kind.HUSK_KING;
        if (k.equals("colossus")) return Mob.Kind.IRON_COLOSSUS;
        return null;
    }

    /** True when the id names a boss (registry + aliases). */
    public static boolean isBossId(String id) { return resolveBossId(id) != null; }

    /** Resolves a boss id/alias to its Kind (null when unknown). Aliases:
     *  valkor_boss/valkor2 -> valkor_iron_colossus, ophir -> ophir_abyssal_leviathan,
     *  solis_zero -> solis_zero_broken_relay, colossus -> iron_colossus, king -> husk_king. */
    public static Mob.Kind resolveBossId(String id) {
        String k = id == null ? "" : id.trim().toLowerCase();
        switch (k) {
            case "husk_king", "king", "huskking" -> { return Mob.Kind.HUSK_KING; }
            case "valkor", "cold_forge" -> { return Mob.Kind.VALKOR; }
            case "iron_colossus", "colossus" -> { return Mob.Kind.IRON_COLOSSUS; }
            case "kiln_warden" -> { return Mob.Kind.KILN_WARDEN; }
            // PART 1 (Design Bridge batch): the Act II-IV registrations + aliases
            case "valkor_iron_colossus", "valkor_boss", "valkor2" -> { return Mob.Kind.VALKOR_IRON_COLOSSUS; }
            case "ophir", "ophir_abyssal_leviathan" -> { return Mob.Kind.OPHIR_LEVIATHAN; }
            case "solis_zero", "solis_zero_broken_relay" -> { return Mob.Kind.SOLIS_ZERO; }
            // G5.2b: the S1 anchor boss of the hydro_substation arena
            case "bramble_sentinel", "spillway_warden" -> { return Mob.Kind.BRAMBLE_SENTINEL; }
            default -> { return null; }
        }
    }

    /** The boxmodel key a boss Kind renders through (bind at boot + diagnostics). */
    public static String bossModelKey(Mob.Kind kind) {
        return switch (kind) {
            case VALKOR -> "valkor";
            case IRON_COLOSSUS -> "iron_colossus";
            case KILN_WARDEN -> "kiln_warden";
            case VALKOR_IRON_COLOSSUS -> "valkor_iron_colossus";
            case OPHIR_LEVIATHAN -> "ophir_abyssal_leviathan";
            case SOLIS_ZERO -> "solis_zero_broken_relay";
            case BRAMBLE_SENTINEL -> "moss_stalker";
            default -> null;
        };
    }

    /**
     * PHASE 3.2 / PART 1: spawns a CUSTOM mob by id (kind name or alias) with
     * structured diagnostics - every spawn attempt logs its outcome so a
     * silent fallback is never silent again.
     */
    public Mob spawnMobById(String id, World w, double x, double y, double z) {
        Mob.Kind kind = resolveMobId(id);
        if (kind == null) {
            System.out.println("[spawn] UNKNOWN MOB ID '" + id + "' (known: " + mobIds() + ")");
            return null;
        }
        Mob m = new Mob(kind, x, y, z, rng);
        mobs.add(m);
        System.out.println("[spawn] mob " + kind.name() + " at " + (int) x + "," + (int) y + "," + (int) z);
        return m;
    }

    /**
     * PHASE 3.2 / PART 1: spawns a BOSS by id or alias. The boxmodel rigs bind
     * at boot; a spawn attempt for an UNBOUND rig logs the fallback instead of
     * silently rendering nothing.
     */
    public Mob spawnBossById(String id, World w, double x, double y, double z) {
        Mob.Kind kind = resolveBossId(id);
        if (kind == null) {
            System.out.println("[spawn] UNKNOWN BOSS ID '" + id + "' (known: " + bossIds() + ")");
            return null;
        }
        Mob m = switch (kind) {
            case HUSK_KING -> new Mob(Mob.Kind.HUSK_KING, x, y, z, rng);
            case VALKOR -> new Valkor(x, y, z);
            case IRON_COLOSSUS -> new IronColossus(x, y, z, rng);
            case KILN_WARDEN -> new KilnWarden(x, y, z, rng);
            case VALKOR_IRON_COLOSSUS -> new ValkorIronColossus(x, y, z, rng);
            case OPHIR_LEVIATHAN -> new OphirAbyssalLeviathan(x, y, z, rng);
            case SOLIS_ZERO -> new SolisZeroBrokenRelay(x, y, z, rng);
            // G5.2b: the S1 anchor boss (hydro_substation arena)
            case BRAMBLE_SENTINEL -> new BrambleSentinel(x, y, z, rng);
            default -> null;
        };
        if (m == null) {
            System.out.println("[spawn] boss kind " + kind + " is not a boss");
            return null;
        }
        mobs.add(m);
        String modelKey = bossModelKey(kind);
        System.out.println("[spawn] boss " + kind.name() + " at " + (int) x + "," + (int) y + "," + (int) z
                + (modelKey != null ? " (rig " + modelKey + " bound=" + BoxmodelMob.bindOk(modelKey) + ")" : ""));
        return m;
    }

    /** PHASE 10: pending lurker spawns - the canon 1.5 s telegraph (floor
     *  ripple + low hiss) between the Gloom choosing a spot and delivering. */
    private record PendingSpawn(String kind, double x, double y, double z, int ticksLeft) { }
    private final ArrayList<PendingSpawn> pendingSpawns = new ArrayList<>();

    public void update(World w, Player player, boolean night) {
        update(w, player, night, null);
    }

    public void update(World w, Player player, boolean night, GameState state) {
        // G2.4 CREATIVE IMMUNITY: every hostile AI path (base wander-chase, all
        // subclass state machines, tryAttack, boss AOEs) keys off this flag -
        // a Creative player is never locked onto, never chased, never hit.
        boolean vulnerable = !player.isCreative();
        for (Iterator<Mob> it = mobs.iterator(); it.hasNext(); ) {
            Mob m = it.next();
            m.playerVulnerable = vulnerable;
            m.seePlayer(player.x, player.y, player.z);   // G5.2a: clamped head look-at feed
            m.mobTick(w, player.x, player.y, player.z, !night);
            // Stage D1 LIGHT LAW: the second threshold - powered light >= 12
            // (or an active tether-stake aura) strips Gloom-shroud armor and
            // applies periodic burn damage to Gloom-tagged entities.
            bf.game.LightLaw.applyGloomBurn(w, m);
            // Phase 5: Valkor's charge slam runs BEFORE his contact jab - the
            // big AOE hit claims the damage window, the jab follows
            if (m instanceof Valkor v && v.slammedThisTick) {
                double sdx = player.x - v.x, sdz = player.z - v.z, sdy = player.y - v.y;
                if (player.onGround && sdx * sdx + sdz * sdz < 25.0 && Math.abs(sdy) < 4.0
                        && playerHit(player, v, v.slamDamage(), "Slammed by Valkor, the Cold Forge", state)) {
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
            // Stage A: KilnWarden's overhead slam AOE (same claim order as Valkor)
            if (m instanceof KilnWarden kw && kw.slammedThisTick) {
                double sdx = player.x - kw.x, sdz = player.z - kw.z, sdy = player.y - kw.y;
                if (player.onGround && sdx * sdx + sdz * sdz < 9.0 && Math.abs(sdy) < 3.0
                        && playerHit(player, kw, kw.slamDamage(), "Crushed by the Kiln Warden's slam", state)) {
                    double len = Math.max(0.01, Math.sqrt(sdx * sdx + sdz * sdz));
                    player.vx += sdx / len * 0.6;
                    player.vz += sdz / len * 0.6;
                    player.vy = Math.max(player.vy, 0.34);
                    if (state != null) {
                        state.fx.onDamaged(kw.x, kw.z, player.x, player.z);
                        state.fx.applyStun(0.45f);
                    }
                }
            }
            // PART 1: ValkorIronColossus - the hook sweep (melee cone) and the
            // molten ladle pour (ranged scalding AOE at the player position)
            if (m instanceof ValkorIronColossus vic && vic.attackLanded) {
                vic.attackLanded = false;
                if (vic.attackState == 1) {
                    double sdx = player.x - vic.x, sdz = player.z - vic.z;
                    if (sdx * sdx + sdz * sdz < 4.5 * 4.5
                            && playerHit(player, vic, vic.sweepDamage(), "Hook-swept by Valkor, the Iron Colossus", state)
                            && state != null) {
                        double len = Math.max(0.01, Math.sqrt(sdx * sdx + sdz * sdz));
                        player.vx += sdx / len * 0.55;
                        player.vz += sdz / len * 0.55;
                        state.fx.applyStun(0.4f);
                    }
                } else {
                    if (playerHit(player, vic, vic.pourDamage(), "Scalded by the Iron Colossus' molten pour", state)
                            && state != null) {
                        state.fx.applyBlind(0.3f);
                    }
                }
            }
            // PART 1: OphirAbyssalLeviathan - the jaw snap (bite cone) and the
            // charged capacitor-surge dash
            if (m instanceof OphirAbyssalLeviathan oph && oph.attackLanded) {
                oph.attackLanded = false;
                double sdx = player.x - oph.x, sdz = player.z - oph.z;
                if (sdx * sdx + sdz * sdz < (oph.attackState == 1 ? 3.5 : 2.5) * (oph.attackState == 1 ? 3.5 : 2.5)
                        && playerHit(player, oph, oph.attackState == 1 ? oph.snapDamage() : oph.surgeDamage(),
                        oph.attackState == 1 ? "Bitten clean through by Ophir, the Abyssal Leviathan"
                                : "Surged through by the Abyssal Leviathan", state)
                        && state != null) {
                    double len = Math.max(0.01, Math.sqrt(sdx * sdx + sdz * sdz));
                    player.vx += sdx / len * 0.5;
                    player.vz += sdz / len * 0.5;
                    state.fx.applyStun(0.35f);
                }
            }
            // PART 1: SolisZeroBrokenRelay - the split sun beam and the
            // point-blank overload arc
            if (m instanceof SolisZeroBrokenRelay szr && szr.attackLanded) {
                szr.attackLanded = false;
                double sdx = player.x - szr.x, sdz = player.z - szr.z;
                double reach = szr.attackState == 1 ? 18.0 : 3.0;
                if (sdx * sdx + sdz * sdz < reach * reach
                        && playerHit(player, szr, szr.attackState == 1 ? szr.splitDamage() : szr.overloadDamage(),
                        szr.attackState == 1 ? "Split by Solis Zero's broken sun" : "Overloaded by the Broken Relay", state)
                        && state != null) {
                    state.fx.applyBlind(0.45f);
                    state.fx.applyStun(0.3f);
                }
            }
            int dmg = m.tryAttack(player.x, player.y, player.z);
            if (dmg > 0 && playerHit(player, m, dmg,
                        m.kind == Mob.Kind.HUSK_KING ? "Crushed by the Husk King"
                        : m.kind == Mob.Kind.VALKOR ? "Gored by Valkor, the Cold Forge"
                        : m.kind == Mob.Kind.CINDER ? "Burned by a Cinder"
                        : m.kind == Mob.Kind.STALKER ? "Cut down by a Stalker"
                        : m.kind == Mob.Kind.GLOOM_STALKER ? "Slain by a Gloom Stalker"
                        : m.kind == Mob.Kind.IRON_COLOSSUS ? "Flattened by the Iron Colossus"
                        : m.kind == Mob.Kind.VALKOR_IRON_COLOSSUS ? "Crushed by Valkor, the Iron Colossus"
                        : m.kind == Mob.Kind.OPHIR_LEVIATHAN ? "Drowned by Ophir, the Abyssal Leviathan"
                        : m.kind == Mob.Kind.SOLIS_ZERO ? "Unmade by Solis Zero, the Broken Relay"
                        : m.kind == Mob.Kind.FERAL_AUTOMATON ? "Welded apart by a Feral Automaton"
                        : m.kind == Mob.Kind.MOSS_STALKER ? "Ambushed by a Moss Stalker"
                        : m.kind == Mob.Kind.GLOOM_LURKER ? "Carved by a Gloom Lurker"
                        : m.kind == Mob.Kind.SLAG_HOUND ? "Run down by a Slag Hound"
                        : m.kind == Mob.Kind.KILN_WARDEN ? "Flattened by the Kiln Warden"
                        : "Slain by a Husk", state)) {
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
                // PART 1: generic apex-boss kill hook (Act II-IV rig bosses)
                if (m.boss && !(m instanceof Valkor) && !(m instanceof IronColossus)
                        && !(m instanceof KilnWarden) && !m.lootDropped && bossDeathHook != null)
                    bossDeathHook.accept(m);
                it.remove();
            }
        }

        // PHASE 10: deliver telegraphed spawns (the canon 1.5 s ripple window
        // has elapsed - the Gloom delivers)
        for (int i = pendingSpawns.size() - 1; i >= 0; i--) {
            PendingSpawn ps = pendingSpawns.get(i);
            if (ps.ticksLeft() <= 1) {
                if ("gloom_lurker".equals(ps.kind()))
                    mobs.add(new GloomLurker(ps.x(), ps.y(), ps.z(), rng));
                pendingSpawns.remove(i);
            } else {
                pendingSpawns.set(i, new PendingSpawn(ps.kind(), ps.x(), ps.y(), ps.z(), ps.ticksLeft() - 1));
            }
        }

        if (--spawnCd > 0) return;
        spawnCd = 40 + rng.nextInt(50);

        int husks = 0, grazers = 0, cinders = 0, stalkers = 0, gloomStalkers = 0, colossi = 0, ferals = 0, critters = 0;
        int mossStalkers = 0, gloomLurkers = 0, slagHounds = 0, kilnWardens = 0;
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
                // Stage A (Sprint 2A): the four v5 rigged mobs
                case MOSS_STALKER -> mossStalkers++;
                case GLOOM_LURKER -> gloomLurkers++;
                case SLAG_HOUND -> slagHounds++;
                case KILN_WARDEN -> kilnWardens++;
                default -> { }
            }
        }
        // pack rush: >= 2 slag hounds engaged on the player at once rush faster
        if (slagHounds >= 2)
            for (Mob m : mobs)
                if (m instanceof SlagHound sh) sh.packRush = true;

        if (night && husks < 8) {
            double[] spot = findSpot(w, player, 12, 26);
            if (spot != null) mobs.add(new Mob(Mob.Kind.HUSK, spot[0], spot[1], spot[2], rng));
        }
        if (!night && grazers < 6) {
            double[] spot = findSpot(w, player, 10, 24);
            if (spot != null) {
                int below = w.getBlock((int) Math.floor(spot[0]), (int) Math.floor(spot[1] - 0.5), (int) Math.floor(spot[2]));
                if (below == Blocks.GRASS || below == Blocks.SNOW_GRASS || below == Blocks.SAND
                        // G5.5b: regional wildlife grazes the STRATUM surfaces too
                        || below == Blocks.MOSS_CONCRETE_DECK || below == Blocks.QUARRY_BASALT_BENCH
                        || below == Blocks.SPIRE_CERAMIC_SLAB || below == Blocks.ABYSSAL_SEABED_ROCK)
                    mobs.add(new Mob(Mob.Kind.GRAZER, spot[0], spot[1], spot[2], rng));
            }
        }
        // ---- G5.5b: REGIONAL SQUADS - stratum-keyed ambient hostiles ----
        // S1 spillway (moss stalker packs), S2 foundry (slag hounds), S3 trench
        // (gloom lurkers), S4 spire (gloom stalkers), S5 rift (feral automatons).
        if (night || w.gen.getStratumAt((int) player.x, (int) player.z) >= 2) {
            double[] spot = findSpot(w, player, 12, 26);
            if (spot != null) {
                int st = w.gen.getStratumAt((int) spot[0], (int) spot[2]);
                Mob.Kind k = switch (st) {
                    case 1 -> Mob.Kind.MOSS_STALKER;
                    case 2 -> Mob.Kind.SLAG_HOUND;
                    case 3 -> Mob.Kind.GLOOM_LURKER;
                    case 4 -> Mob.Kind.GLOOM_STALKER;
                    default -> Mob.Kind.FERAL_AUTOMATON;
                };
                int same = 0;
                for (Mob m : mobs) if (m.kind == k) same++;
                if (same < 3) mobs.add(new Mob(k, spot[0], spot[1], spot[2], rng));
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
        // ---- Stage A (Sprint 2A): v5 rigged mob spawn weights ----
        // moss_stalker: ambush forest/ruin stalker - daytime flora biomes, rare
        if (mossStalkers < 2 && rng.nextInt(5) == 0) {
            double[] spot = findSpot(w, player, 12, 30);
            if (spot != null && w.getBlock((int) Math.floor(spot[0]), (int) Math.floor(spot[1] - 0.5), (int) Math.floor(spot[2]))
                    == Blocks.GRASS)
                mobs.add(new MossStalker(spot[0], spot[1], spot[2], rng));
        }
        // gloom_lurker: dark-zone predator - light level <= 7 (gloom_vein_stone /
        // smolder_slag_vent country)
        // Stage C2: reclaimed sectors gate the lurker (gloom recession - the
        // spawn rule consults hostileSpawnGate so cleared country stays clear)
        // Stage D1: NIGHT DEBT frontier spawn weighting - the cap scales
        // x 1.5^night.debt.tier at the PLAYER's position (secured sectors are
        // immune internally: spawnWeightAt returns 1.0 inside them).
        if (gloomLurkers + pendingSpawns.size() < (int) Math.ceil(2 * w.nightDebt.spawnWeightAt(
                (int) Math.floor(player.x), (int) Math.floor(player.z)))) {
            // PHASE 10: canon spawn rule - at least 16 m out, and the Gloom
            // TELEGRAPHS the arrival 1.5 s ahead (floor ripple + low hiss)
            double[] spot = findDarkSpot(w, player, 16, 34, 60);
            if (spot != null) {
                int bx = (int) Math.floor(spot[0]), by = (int) Math.floor(spot[1]), bz = (int) Math.floor(spot[2]);
                int light = Math.max(w.getBlk(bx, by, bz), w.getSky(bx, by + 1, bz));
                boolean gated = hostileSpawnGate != null && hostileSpawnGate.test(bx, bz);
                if (light <= 7 && !gated) {
                    pendingSpawns.add(new PendingSpawn("gloom_lurker", spot[0], spot[1], spot[2], 30));
                    if (state != null) state.toast("THE FLOOR RIPPLES NEARBY...");
                }
            }
        }
        // slag_hound: fast forge/kiln pack predator - near metal/forge materials or lava
        if (slagHounds < 4) {
            double[] spot = findDarkSpot(w, player, 12, 30, 60);
            if (spot != null) {
                int bx = (int) Math.floor(spot[0]), by = (int) Math.floor(spot[1]), bz = (int) Math.floor(spot[2]);
                boolean nearForge = false;
                for (int dx = -6; dx <= 6 && !nearForge; dx += 3)
                    for (int dy = -4; dy <= 4 && !nearForge; dy += 2)
                        for (int dz = -6; dz <= 6 && !nearForge; dz += 3) {
                            int b = w.getBlock(bx + dx, by + dy, bz + dz);
                            if (b == Blocks.LAVA || b == Blocks.FORGE_HEARTH_GRATE || b == Blocks.FOUNDRY_RIVETED_STEEL
                                    || b == Blocks.RUSTED_PIPES || b == Blocks.THERMAL_SMELTER || b == Blocks.BLAST_FURNACE)
                                nearForge = true;
                        }
                if (nearForge) mobs.add(new SlagHound(spot[0], spot[1], spot[2], rng));
            }
        }
        // kiln_warden: heavy armored industrial guardian - rare, deep kiln country
        if (kilnWardens < 1 && rng.nextInt(10) == 0) {
            double[] spot = findDarkSpot(w, player, 22, 40, 46);
            if (spot != null) {
                int bx = (int) Math.floor(spot[0]), by = (int) Math.floor(spot[1]), bz = (int) Math.floor(spot[2]);
                boolean nearKiln = false;
                for (int dx = -8; dx <= 8 && !nearKiln; dx += 4)
                    for (int dy = -4; dy <= 4 && !nearKiln; dy += 2)
                        for (int dz = -8; dz <= 8 && !nearKiln; dz += 4) {
                            int b = w.getBlock(bx + dx, by + dy, bz + dz);
                            if (b == Blocks.FORGE_HEARTH_GRATE || b == Blocks.BLAST_FURNACE || b == Blocks.THERMAL_SMELTER
                                    || b == Blocks.SOOT_BASALT_STEEL || b == Blocks.WET_SOOT)
                                nearKiln = true;
                        }
                if (nearKiln) mobs.add(new KilnWarden(spot[0], spot[1], spot[2], rng));
            }
        }
    }

    /** Phase 8: summons the Iron Colossus at a forge arena (blast hall). Returns him. */
    public IronColossus spawnIronColossus(World w, double x, double y, double z) {
        IronColossus col = new IronColossus(x, y, z, rng);
        mobs.add(col);
        return col;
    }

    /** Summons the Husk King 16-22 blocks from the player. Returns him.
     *  Fix for "no sense of where the boss is": the spot search now tries the
     *  player's VIEW CONE first (within ~55 degrees of the facing yaw), so the
     *  King rises where the player is LOOKING - visible at spawn, and the HUD
     *  boss locator (bearing arrow + distance + elevation) tracks him from
     *  there. Random full-circle spots remain the fallback. */
    public Mob spawnBoss(World w, Player player) {
        if (boss() != null) return boss();   // already risen
        double[] spot = findSpotAhead(w, player, 16, 22);
        if (spot == null) spot = findSpot(w, player, 16, 22);
        if (spot == null) spot = findDarkSpot(w, player, 14, 24, 128);
        if (spot == null) spot = new double[]{player.x + 14, player.y + 1, player.z};
        Mob king = new Mob(Mob.Kind.HUSK_KING, spot[0], spot[1], spot[2], rng);
        mobs.add(king);
        return king;
    }

    /** Surface spot minR..maxR from the player, biased INTO the player's view
     *  cone (yaw +-55 degrees, 7 rays fan + 1 jitter). Null when the fan
     *  finds no open surface. */
    private double[] findSpotAhead(World w, Player p, int minR, int maxR) {
        for (int attempt = 0; attempt < 8; attempt++) {
            // fan across the view cone: -55 .. +55 degrees around the yaw
            double spread = (attempt - 3.5) / 3.5 * Math.toRadians(55);
            double ang = p.yaw + spread + (attempt == 7 ? (rng.nextDouble() - 0.5) * 0.2 : 0);
            int r = minR + rng.nextInt(Math.max(1, maxR - minR));
            int x = (int) Math.floor(p.x + Math.sin(ang) * r);
            int z = (int) Math.floor(p.z - Math.cos(ang) * r);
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

    /** Phase 5: Valkor rises at the EXACT foundry pad position (no spot
     *  search - the arena is his home). */
    public Valkor spawnValkor(World w, double x, double y, double z) {
        Valkor v = new Valkor(x, y, z);
        mobs.add(v);
        return v;
    }

    /** PART 1: the Act II-IV apex bosses at an arena pad / command position. */
    public ValkorIronColossus spawnValkorIronColossus(World w, double x, double y, double z) {
        ValkorIronColossus vic = new ValkorIronColossus(x, y, z, rng);
        mobs.add(vic);
        return vic;
    }

    public OphirAbyssalLeviathan spawnOphir(World w, double x, double y, double z) {
        OphirAbyssalLeviathan oph = new OphirAbyssalLeviathan(x, y, z, rng);
        mobs.add(oph);
        return oph;
    }

    public SolisZeroBrokenRelay spawnSolisZero(World w, double x, double y, double z) {
        SolisZeroBrokenRelay szr = new SolisZeroBrokenRelay(x, y, z, rng);
        mobs.add(szr);
        return szr;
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
     *  or null. Stage A overload: also reports the ray entry distance into the
     *  winning hitbox (outHit[0]) so the melee path can resolve hit POSITIONS
     *  (KilnWarden weakpoint drum needs the exact strike point). */
    public Mob raycast(double ex, double ey, double ez, double dx, double dy, double dz, double reach, double[] outHit) {
        Mob best = null;
        double bestT = reach;
        for (Mob m : mobs) {
            if (m.dead) continue;
            double[] hb = hitboxOf(m);
            double t = rayAabb(ex, ey, ez, dx, dy, dz,
                    m.x - hb[0], m.y, m.z - hb[2], m.x + hb[0], m.y + hb[1], m.z + hb[2]);
            if (t >= 0 && t < bestT) { bestT = t; best = m; }
        }
        if (outHit != null && outHit.length > 0) outHit[0] = bestT;
        return best;
    }

    public Mob raycast(double ex, double ey, double ez, double dx, double dy, double dz, double reach) {
        return raycast(ex, ey, ez, dx, dy, dz, reach, null);
    }

    /** PHASE 10: every alive mob within `r` metres of a point (XZ + Y) - the
     *  Arc chain and the Thermal steam burst resolve their targets here. */
    public List<Mob> mobsInRadius(double x, double y, double z, double r) {
        List<Mob> out = new ArrayList<>();
        double rSq = r * r;
        for (Mob m : mobs) {
            if (m.dead) continue;
            double dx = m.x - x, dy = (m.y + 0.8) - y, dz = m.z - z;
            if (dx * dx + dy * dy + dz * dz <= rSq) out.add(m);
        }
        return out;
    }

    /**
     * PHASE 10: the defensive gate EVERY mob attack passes through.
     * 1. PARRY window (BLOCK tapped within the last 150 ms): the hit deflects,
     *    the attacker eats +30 poise, 55 ms hitstop, amber toast. The Dynamo
     *    Core relic charges the next 3 hits with Arc on a successful parry.
     * 2. Gloom attackers mark the player DIMMED (lantern halved 6 s).
     * 3. Plain damage (Player.damage applies the block/guard-break layer).
     * Returns true only when the hit actually LANDED (caller fx/knockback).
     */
    private boolean playerHit(Player p, Mob m, int dmg, String cause, GameState st) {
        if (p.isCreative()) return false;   // G2.4: creative players are untouchable
        if (p.parryTicks > 0 && !m.dead) {
            p.parryTicks = 0;
            m.hurt(0, p.x + 0.01, p.z, 30);   // deflect: attacker +30 poise damage
            if ("dynamo_core_relic".equals(bf.game.ItemRegistry.relic(p.relicId))) p.relicArcCharges = 3;
            if (st != null) {
                st.hitstopTicks = 3; st.toast("PARRY!");
                // G1.5: parry clang
                st.audio.play(p.world(), "parry", p.x, p.y + 1.4, p.z, 1.2f);
            }
            return false;
        }
        boolean landed = p.damage(dmg, cause);
        if (landed && m.gloomTagged) p.dimmedTicks = 120;   // canon: 6 s Dimmed
        return landed;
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
            // Stage A: v5 rigged mobs
            case MOSS_STALKER -> new double[]{0.55, 0.95, 0.55};
            case GLOOM_LURKER -> new double[]{0.40, 1.90, 0.40};
            case SLAG_HOUND -> new double[]{0.45, 1.00, 0.55};
            case KILN_WARDEN -> new double[]{0.90, 2.30, 0.90};
            // PART 1 (Design Bridge batch): the Act II-IV apex bosses
            case VALKOR_IRON_COLOSSUS -> new double[]{ValkorIronColossus.RENDER_SCALE * 3.6,
                    ValkorIronColossus.RENDER_SCALE * 12.0, ValkorIronColossus.RENDER_SCALE * 3.0};
            case OPHIR_LEVIATHAN -> new double[]{OphirAbyssalLeviathan.RENDER_SCALE * 4.2,
                    OphirAbyssalLeviathan.RENDER_SCALE * 8.5, OphirAbyssalLeviathan.RENDER_SCALE * 5.5};
            case SOLIS_ZERO -> new double[]{SolisZeroBrokenRelay.RENDER_SCALE * 3.8,
                    SolisZeroBrokenRelay.RENDER_SCALE * 10.0, SolisZeroBrokenRelay.RENDER_SCALE * 3.8};
            // G5.2b: the BrambleSentinel hitbox scales by worldScale (aabb() applies it too)
            case BRAMBLE_SENTINEL -> new double[]{0.55 * BrambleSentinel.WORLD_SCALE,
                    0.95 * BrambleSentinel.WORLD_SCALE, 0.55 * BrambleSentinel.WORLD_SCALE};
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
