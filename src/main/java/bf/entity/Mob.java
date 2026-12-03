package bf.entity;

import bf.game.Blocks;
import bf.phys.Aabb;
import bf.phys.Physics;
import bf.util.Rng;
import bf.world.World;

/**
 * Blocky creature: HUSK (hostile night stalker, burns in daylight),
 * GRAZER (passive herd animal), CINDER (fast lava imp), STALKER (tall
 * cave horror) and HUSK_KING (boss). 20 TPS physics via the shared solver.
 * Phase 5: VALKOR, the Cold Forge (heavy thermal quadruped boss) lives in
 * his own subclass with a full state machine - see bf/entity/Valkor.java.
 *
 * Phase 2B: extends the Entity base, carries Poise (breaks -> stagger +
 * riposte window) and ALL randomness flows through the shared seeded Rng
 * (deterministic mob behavior - Audit Risk #7 resolved).
 */
public class Mob extends Entity {
    public enum Kind { HUSK, GRAZER, CINDER, STALKER, HUSK_KING, VALKOR, GLOOM_STALKER, IRON_COLOSSUS, FERAL_AUTOMATON, CRITTER_45A1,
            MOSS_STALKER, GLOOM_LURKER, SLAG_HOUND, KILN_WARDEN,
            // PART 1 (Design Bridge batch): the Act II-IV apex bosses
            VALKOR_IRON_COLOSSUS, OPHIR_LEVIATHAN, SOLIS_ZERO,
            // G5.2: the S1 anchor boss (hydro_substation arena, moss_stalker rig)
            BRAMBLE_SENTINEL }

    public final Kind kind;
    public float yaw;
    /** PART 1: packed arena key when this boss rose from a registered arena
     *  (defeat clears it through world.defeatedArenas); -1 = none. */
    public long arenaKey = -1;
    /** PART 1: one-shot death-loot guard for the generic apex hook. */
    public boolean lootDropped;
    /** Sprint 1: previous-tick yaw (render interpolation - snapped "if yaw
     *  snaps" shortest-angle lerp). Snapshot at the top of every mobTick. */
    public float pyaw;
    public float health, maxHealth;
    public float poise, maxPoise;
    public int staggerTicks;
    public int hurtFlash, attackCd, wanderCd, burnCd, hitCd;
    public boolean dead;
    public double walkAnim;
    public double wanderYaw;
    public double fallSpeedPeak;

    /** Stage D1 LIGHT LAW: flat damage reduction of Gloom-shroud armor. The
     *  second light threshold (powered light >= 12 or an active tether-stake
     *  aura) STRIPS it and applies periodic burn damage - placing a
     *  floodlight mid-fight is an attack, not a toggle. Default 0 = unchanged
     *  baseline for every non-gloom mob. */
    public float armor;
    /** True once the shroud was burned off (it never grows back). */
    public boolean armorStripped;
    /** Cooldown between Gloom burn ticks (Stage D1 LIGHT LAW). */
    public int gloomBurnCd;
    /** Stage D1 LIGHT LAW: true for Gloom-tagged entities (the lurker and the
     *  stalker) - the burn/armor-strip threshold applies to these only. */
    public boolean gloomTagged;
    /** Stage D1 NIGHT DEBT: true while this mob belongs to the live Gloom Tide
     *  wave - its death drops gloom_tendril residue (gloom_vein_stone). */
    public boolean tideSpawned;
    /** G2.4 CREATIVE IMMUNITY: set by MobManager every tick from the player's
     *  game mode. FALSE (Creative) means hostile AI NEVER locks onto, chases,
     *  or attacks the player - mobs keep their wander behavior only. */
    public boolean playerVulnerable = true;

    // ---- PHASE 10: the elemental status layer (Combat.java drives these) ----
    /** Wet: enables the Arc chain and the Thermal steam burst; dries in 8 s. */
    public int wetTicks;
    /** Burning: 5 dmg/s for 4 s; doused instantly by water. */
    public int burningTicks;
    /** Shocked: cannot act for 1.5 s; the next Kinetic hit deals x2 poise. */
    public int shockedTicks;
    /** Machine Overload bar (Arc damage fills it; capacity = 50% max poise). */
    public float overload;
    /** Overload shutdown: the machine is dead in the water for 3 s. */
    public int overloadShutdownTicks;

    // per-kind combat/behavior stats (set in constructor)
    public final float moveSpeed;
    public final int damage;
    public final int xpReward;
    public final boolean hostile;
    public final boolean burnsInDay;
    public final float knockbackResist;   // 0 = full knockback, 1 = immovable
    public final boolean boss;

    private double fallStart;
    private final Rng rng;

    public Mob(Kind kind, double x, double y, double z) {
        this(kind, x, y, z, new Rng(0x4D0B ^ Double.hashCode(x) ^ Double.hashCode(z)));
    }

    public Mob(Kind kind, double x, double y, double z, Rng rng) {
        this.kind = kind;
        this.rng = rng;
        this.x = px = x;
        this.y = py = y;
        this.z = pz = z;
        this.pyaw = yaw;   // Sprint 1: first-tick guard - no yaw streak either
        switch (kind) {
            case HUSK ->      { maxHealth = 20;  moveSpeed = 0.155f; damage = 2; xpReward = 12;  hostile = true;  burnsInDay = true;  knockbackResist = 0f;   boss = false; maxPoise = 20f; }
            case GRAZER ->    { maxHealth = 10;  moveSpeed = 0.045f; damage = 0; xpReward = 5;   hostile = false; burnsInDay = false; knockbackResist = 0f;   boss = false; maxPoise = 10f; }
            case CINDER ->    { maxHealth = 12;  moveSpeed = 0.21f;  damage = 3; xpReward = 18;  hostile = true;  burnsInDay = false; knockbackResist = 0.2f; boss = false; maxPoise = 16f; }
            case STALKER ->   { maxHealth = 16;  moveSpeed = 0.19f;  damage = 3; xpReward = 25;  hostile = true;  burnsInDay = false; knockbackResist = 0.1f; boss = false; maxPoise = 26f; }
            case HUSK_KING -> { maxHealth = 120; moveSpeed = 0.11f;  damage = 5; xpReward = 250; hostile = true;  burnsInDay = false; knockbackResist = 0.75f; boss = true; maxPoise = 80f; }
            case VALKOR ->    { maxHealth = 240; moveSpeed = 0.10f;  damage = 7; xpReward = 400; hostile = true;  burnsInDay = false; knockbackResist = 0.85f; boss = true; maxPoise = 120f; }
            // Phase 7: Wave-2 boxmodel mobs (rendered as posed DesignBridge models)
            case GLOOM_STALKER -> { maxHealth = 34; moveSpeed = 0.165f; damage = 4; xpReward = 40; hostile = true; burnsInDay = true; knockbackResist = 0.05f; boss = false; maxPoise = 30f; }
            case IRON_COLOSSUS -> { maxHealth = 200; moveSpeed = 0.085f; damage = 9; xpReward = 320; hostile = true; burnsInDay = false; knockbackResist = 0.9f; boss = true; maxPoise = 100f; }
            // Phase 8: Wave 3 boxmodel mobs
            case FERAL_AUTOMATON -> { maxHealth = 26; moveSpeed = 0.14f; damage = 3; xpReward = 28; hostile = true; burnsInDay = false; knockbackResist = 0.15f; boss = false; maxPoise = 22f; }
            case CRITTER_45A1 -> { maxHealth = 6; moveSpeed = 0.10f; damage = 0; xpReward = 2; hostile = false; burnsInDay = false; knockbackResist = 0f; boss = false; maxPoise = 6f; }
            // Stage A (Sprint 2A): the four rigged v5 boxmodel mobs
            case MOSS_STALKER -> { maxHealth = 26; moveSpeed = 0.20f; damage = 4; xpReward = 30; hostile = true; burnsInDay = false; knockbackResist = 0.10f; boss = false; maxPoise = 20f; }
            // G5.2: the S1 anchor boss - the moss_stalker rig at monumental scale
            case BRAMBLE_SENTINEL -> { maxHealth = 200; moveSpeed = 0.13f; damage = 6; xpReward = 350; hostile = true; burnsInDay = false; knockbackResist = 0.80f; boss = true; maxPoise = 100f; }
            case GLOOM_LURKER -> { maxHealth = 30; moveSpeed = 0.17f; damage = 5; xpReward = 45; hostile = true; burnsInDay = false; knockbackResist = 0.05f; boss = false; maxPoise = 24f; }
            case SLAG_HOUND -> { maxHealth = 18; moveSpeed = 0.24f; damage = 3; xpReward = 22; hostile = true; burnsInDay = false; knockbackResist = 0.05f; boss = false; maxPoise = 14f; }
            case KILN_WARDEN -> { maxHealth = 160; moveSpeed = 0.085f; damage = 8; xpReward = 280; hostile = true; burnsInDay = false; knockbackResist = 0.85f; boss = true; maxPoise = 90f; }
            // PART 1 (Design Bridge batch): the Act II-IV apex bosses
            case VALKOR_IRON_COLOSSUS -> { maxHealth = 320; moveSpeed = 0.082f; damage = 9;  xpReward = 500; hostile = true; burnsInDay = false; knockbackResist = 0.9f;  boss = true; maxPoise = 130f; }
            case OPHIR_LEVIATHAN    -> { maxHealth = 420; moveSpeed = 0.11f;  damage = 10; xpReward = 650; hostile = true; burnsInDay = false; knockbackResist = 0.92f; boss = true; maxPoise = 150f; }
            case SOLIS_ZERO         -> { maxHealth = 520; moveSpeed = 0.10f;  damage = 11; xpReward = 800; hostile = true; burnsInDay = false; knockbackResist = 0.95f; boss = true; maxPoise = 170f; }
            default ->        { maxHealth = 20;  moveSpeed = 0.15f;  damage = 2; xpReward = 10;  hostile = true;  burnsInDay = true;  knockbackResist = 0f;   boss = false; maxPoise = 20f; }
        }
        this.health = maxHealth;
        // Stage D1 LIGHT LAW: the Gloom family carries Gloom-shroud armor
        // (burned off permanently by powered light >= 12 / a tether aura).
        if (kind == Kind.GLOOM_LURKER || kind == Kind.GLOOM_STALKER)
            bf.game.LightLaw.tag(this);
        this.poise = maxPoise;
        this.wanderYaw = rng.nextDouble() * Math.PI * 2;
    }

    public boolean staggered() { return staggerTicks > 0; }

    /** PHASE 10: poise damage without the hitCd gate - the elemental combo
     *  layer (Kinetic on Shocked x2) applies its share between hits. */
    public void addPoise(double p) {
        if (p <= 0) return;
        poise -= p;
        if (poise <= 0) {
            poise = maxPoise * 0.5f;
            staggerTicks = boss ? bf.game.Combat.STAGGER_TICKS_BOSS : bf.game.Combat.STAGGER_TICKS;
            vy = Math.max(vy, 0.1);
        }
    }

    /** Sprint 1: snapshots the previous-tick pose (position AND yaw) for
     *  render interpolation. MUST be the first statement of every mobTick so
     *  pyaw captures the last tick's final heading; subclasses call this
     *  instead of hand-writing {@code px = x; py = y; pz = z;}. */
    protected final void snapshotPose() { px = x; py = y; pz = z; pyaw = yaw; }

    /** Sprint 1: interpolated render position at fixed-step fraction alpha. */
    public double ix(float a) { return px + (x - px) * a; }
    public double iy(float a) { return py + (y - py) * a; }
    public double iz(float a) { return pz + (z - pz) * a; }

    /** Sprint 1: shortest-angle yaw interpolation (never spins the long way
     *  around when a heading snaps across the +/-PI seam). */
    public float yawAt(float a) {
        float d = yaw - pyaw;
        while (d > (float) Math.PI) d -= (float) (2 * Math.PI);
        while (d < (float) -Math.PI) d += (float) (2 * Math.PI);
        return pyaw + d * a;
    }


    private Aabb aabbBase() {
        return switch (kind) {
            case HUSK ->      new Aabb(x - 0.3,  y, z - 0.3,  x + 0.3,  y + 1.9,  z + 0.3);
            case GRAZER ->    new Aabb(x - 0.45, y, z - 0.45, x + 0.45, y + 1.35, z + 0.45);
            case CINDER ->    new Aabb(x - 0.28, y, z - 0.28, x + 0.28, y + 1.05, z + 0.28);
            case STALKER ->   new Aabb(x - 0.3,  y, z - 0.3,  x + 0.3,  y + 2.25, z + 0.3);
            case HUSK_KING -> new Aabb(x - 0.55, y, z - 0.55, x + 0.55, y + 3.4,  z + 0.55);
            case VALKOR ->    new Aabb(x - 0.8,  y, z - 0.8,  x + 0.8,  y + 2.6,  z + 0.8);
            // Phase 7: Wave-2 boxmodel mobs (match the rendered silhouettes)
            case GLOOM_STALKER -> new Aabb(x - 0.45, y, z - 0.55, x + 0.45, y + GloomStalker.RENDER_SCALE * 1.62, z + 0.55);
            case IRON_COLOSSUS -> new Aabb(x - IronColossus.RENDER_SCALE * 3.56, y, z - IronColossus.RENDER_SCALE * 2.5,
                    x + IronColossus.RENDER_SCALE * 3.56, y + IronColossus.RENDER_SCALE * 14.0, z + IronColossus.RENDER_SCALE * 2.5);
            // Phase 8: Wave 3 boxmodel mobs (authored 8x23x8 units -> ~0.5x1.45 blocks,
            // critter 8x14x8 -> ~0.5x0.9)
            case FERAL_AUTOMATON -> new Aabb(x - 0.3, y, z - 0.3, x + 0.3, y + 1.45, z + 0.3);
            case CRITTER_45A1 -> new Aabb(x - 0.28, y, z - 0.28, x + 0.28, y + 0.9, z + 0.28);
            // Stage A: v5 rigged mobs (hitboxes match the rendered boxmodel silhouettes)
            case MOSS_STALKER -> new Aabb(x - 0.55, y, z - 0.55, x + 0.55, y + 0.95, z + 0.55);
            case GLOOM_LURKER -> new Aabb(x - 0.40, y, z - 0.40, x + 0.40, y + 1.90, z + 0.40);
            case SLAG_HOUND -> new Aabb(x - 0.45, y, z - 0.55, x + 0.45, y + 1.0, z + 0.55);
            case KILN_WARDEN -> new Aabb(x - 0.90, y, z - 0.90, x + 0.90, y + 2.30, z + 0.90);
            // PART 1 (Design Bridge batch): the Act II-IV apex hitboxes
            // (authored voxel bounds x render scale, same rule as the rigs)
            case VALKOR_IRON_COLOSSUS -> {
                double hw = ValkorIronColossus.RENDER_SCALE * 3.6, hh = ValkorIronColossus.RENDER_SCALE * 12.0;
                yield new Aabb(x - hw, y, z - hw, x + hw, y + hh, z + hw);
            }
            case OPHIR_LEVIATHAN -> {
                double hw = OphirAbyssalLeviathan.RENDER_SCALE * 4.2, hh = OphirAbyssalLeviathan.RENDER_SCALE * 8.5;
                yield new Aabb(x - hw, y, z - hw, x + hw, y + hh, z + hw);
            }
            case SOLIS_ZERO -> {
                double hw = SolisZeroBrokenRelay.RENDER_SCALE * 3.8, hh = SolisZeroBrokenRelay.RENDER_SCALE * 10.0;
                yield new Aabb(x - hw, y, z - hw, x + hw, y + hh, z + hw);
            }
            // G5.2: the moss-stalker rig; the worldScale wrapper below scales it
            case BRAMBLE_SENTINEL -> new Aabb(x - 0.55, y, z - 0.55, x + 0.55, y + 0.95, z + 0.55);
        };
    }

    /** G5.2: the in-world size multiplier for ANCHOR BOSSES (1 = authored
     *  size). Scales the collision AABB + hitbox + the boss HUD gate
     *  proportionally so bosses read as monumental structure-scale fights.
     *  Overridden by the anchor boss classes. */
    public float worldScale() { return 1f; }

    /** The collision AABB; the authored kind box expanded by worldScale
     *  (every consumer - physics, bolts, AOEs - sees the boss's true size). */
    public Aabb aabb() {
        Aabb b = aabbBase();
        float ws = worldScale();
        if (ws == 1f) return b;
        // expand around the bottom-center anchor so giants stay grounded
        double cx = (b.x1 + b.x2) / 2, cz = (b.z1 + b.z2) / 2;
        return new Aabb(cx - (b.x2 - b.x1) / 2 * ws, y, cz - (b.z2 - b.z1) / 2 * ws,
                cx + (b.x2 - b.x1) / 2 * ws, y + (b.y2 - b.y1) * ws, cz + (b.z2 - b.z1) / 2 * ws);
    }

    /** G5.2a: last-seen player position (fed by MobManager.update every tick)
     *  so the render-side animator can drive a clamped head look-at. */
    public double lookX, lookY, lookZ;
    public boolean playerSeen;

    public void seePlayer(double px, double py, double pz) {
        lookX = px; lookY = py; lookZ = pz; playerSeen = true;
    }

    public boolean hostile() { return hostile; }

    /** Phase 8 boss-locator TRAIT gate: stealthy bosses (the Iron Colossus
     *  lurking in dark blast halls) suppress the locator even on CALM. */
    public boolean stealthyBoss() { return boss && kind == Kind.IRON_COLOSSUS; }

    /** Melee hit from the player. poiseDamage drains the stagger bar; a break
     *  staggers the mob for 40 ticks (bonus riposte damage lands meanwhile). */
    public void hurt(double dmg, double fromX, double fromZ) {
        hurt(dmg, fromX, fromZ, dmg * 1.6);
    }

    public void hurt(double dmg, double fromX, double fromZ, double poiseDmg) {
        if (dead || hitCd > 0) return;
        // Stage D1 LIGHT LAW: Gloom-shroud armor absorbs a flat slice of every
        // incoming hit until the light strips it (armor > 0 only on gloom mobs).
        if (armor > 0) dmg = Math.max(0.5, dmg - armor);
        health -= dmg;
        hurtFlash = 12;
        hitCd = boss ? 3 : 6;
        double dx = x - fromX, dz = z - fromZ;
        double len = Math.max(0.01, Math.sqrt(dx * dx + dz * dz));
        double kb = 0.34 * (1 - knockbackResist);
        vx += dx / len * kb;
        vz += dz / len * kb;
        if (onGround) vy = 0.21 * (1 - knockbackResist * 0.8);
        // poise
        addPoise(poiseDmg);
        if (health <= 0) { dead = true; alive = false; }
    }

    /** The no-arg Entity hook: mobs are driven by MobManager via {@link #mobTick},
     *  which carries the world/player context a bare Entity does not hold. */
    @Override
    public void tick() { }

    public void mobTick(World w, double plX, double plY, double plZ, boolean day) {
        age++;
        alive = !dead;
        snapshotPose();   // Sprint 1: previous-tick pose for render interpolation
        if (hurtFlash > 0) hurtFlash--;
        if (attackCd > 0) attackCd--;
        if (hitCd > 0) hitCd--;
        // PHASE 10: the elemental status layer (wet / burning / shocked /
        // overload) ticks BEFORE behavior so burning can kill and statuses
        // decay even while staggered.
        bf.game.Combat.tickStatuses(w, this);
        if (staggerTicks > 0) {
            staggerTicks--;
            wanderCd = Math.max(wanderCd, 4);
        }
        if (wanderCd > 0) wanderCd--;
        // poise slowly recovers
        if (poise < maxPoise) poise = Math.min(maxPoise, poise + 0.25f);

        double dx = plX - x, dz = plZ - z;
        double distSq = dx * dx + dz * dz;

        double speed = 0;
        boolean chasing = false;
        if (hostile() && playerVulnerable && staggerTicks <= 0 && shockedTicks <= 0 && overloadShutdownTicks <= 0) {
            double aggroR = boss ? 40 : 18;
            if (distSq < aggroR * aggroR) {
                chasing = true;
                yaw = (float) Math.atan2(dx, -dz);
                speed = distSq > 2.2 ? moveSpeed : 0;
            }
            // daylight burn (only when directly exposed to the sky)
            if (burnsInDay && day && w.getSky((int) Math.floor(x), (int) Math.floor(y + 1.5), (int) Math.floor(z)) >= 14) {
                if (--burnCd <= 0) { burnCd = 20; hurt(1.0, x + 0.01, z); hurtFlash = 8; }
            }
        }
        if (!chasing) {
            if (wanderCd <= 0) {
                wanderCd = 60 + rng.nextInt(120);
                wanderYaw = rng.nextDouble() * Math.PI * 2;
                if (rng.chance(0.35)) wanderCd = 30; // idle pause
            }
            boolean fleeing = hurtFlash > 0 && !hostile();
            if (fleeing) {
                yaw = (float) Math.atan2(-dx, dz);
                speed = 0.21;
            } else if (wanderCd > 30) {
                yaw = (float) wanderYaw;
                speed = hostile() ? 0.055 : 0.045;
            }
        }

        double sy = Math.sin(yaw), cy = Math.cos(yaw);
        vx += (sy * speed - vx) * 0.25;
        vz += (-cy * speed - vz) * 0.25;

        boolean inWater = w.getBlock((int) Math.floor(x), (int) Math.floor(y + 0.3), (int) Math.floor(z)) == Blocks.WATER;
        if (inWater) {
            vy += 0.055;            // float up
            vy = Math.clamp(vy, -0.12, 0.12);
            vx *= 0.8;
            vz *= 0.8;
        } else {
            vy = Math.max(vy - Physics.GRAVITY, -Physics.TERMINAL);
        }

        // hop over 1-block obstacles while moving (2 blocks for the king - he strides).
        // Wave 3: fractional ledges no longer trigger the jump - the exact top of
        // the front cell decides: <= 0.5 m is handled by step-assist, only a
        // 0.5..1.25 m step gets a real jump.
        boolean moving = Math.abs(vx) + Math.abs(vz) > 0.02;
        if (moving && onGround && staggerTicks <= 0) {
            int fx = (int) Math.floor(x + Math.signum(vx) * 0.5), fz = (int) Math.floor(z + Math.signum(vz) * 0.5);
            int fy = (int) Math.floor(y);
            double frontTop = Physics.topAt(w, fx, fy, fz);
            if (frontTop < 0) frontTop = Physics.topAt(w, (int) Math.floor(x + Math.signum(vx) * 0.6), fy, (int) Math.floor(z + Math.signum(vz) * 0.6));
            boolean blocked = frontTop >= 0;
            if (blocked && !w.isSolidAt(fx, fy + 1, fz)) {
                double step = frontTop - y;
                if (step > 0.5 && step <= 1.25) vy = Physics.JUMP_V;   // Wave 3: only a real ledge jumps
            }
        }

        // Wave 3: mobs climb 1/8-block terrain with step assist (no hop-spam)
        Physics.MoveResult r = Physics.move(w, aabb(), vx, vy, vz, false, onGround);
        x = r.x; y = r.y; z = r.z;
        if (r.hitX) vx = 0;
        if (r.hitZ) vz = 0;
        if (r.hitY) {
            if (vy < 0) { // landed
                double fall = fallStart - y;
                if (fall > 4) hurt(Math.floor(fall - 3), x, z + 0.01);
                fallStart = y;
            }
            vy = 0;
        }
        if (r.onGround || vy > 0) fallStart = y;
        onGround = r.onGround;

        double hs = Math.sqrt((x - px) * (x - px) + (z - pz) * (z - pz));
        if (hs > 0.005) walkAnim += hs * 5.0;
        if (y < -4) dead = true;              // fell out of the world
        double despawnR = boss ? 110 : 72;
        if (distSq > despawnR * despawnR) dead = true;    // despawn far from player
        alive = !dead;
    }

    /** Melee damage this mob deals to the player this tick (0 = none).
     *  G2.4: a creative player is never attacked (AI never locks on). */
    public int tryAttack(double plX, double plY, double plZ) {
        if (!hostile() || !playerVulnerable || attackCd > 0 || staggerTicks > 0) return 0;
        double dx = plX - x, dy = plY + 0.9 - (y + 1.0), dz = plZ - z;
        double reach = boss ? 5.5 : 2.6;
        if (dx * dx + dz * dz < reach && Math.abs(dy) < (boss ? 2.6 : 1.8)) {
            attackCd = boss ? 22 : 16;
            return damage;
        }
        return 0;
    }
}
