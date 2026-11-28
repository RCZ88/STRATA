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
    public enum Kind { HUSK, GRAZER, CINDER, STALKER, HUSK_KING, VALKOR, GLOOM_STALKER, IRON_COLOSSUS, FERAL_AUTOMATON, CRITTER_45A1 }

    public final Kind kind;
    public float yaw;
    public float health, maxHealth;
    public float poise, maxPoise;
    public int staggerTicks;
    public int hurtFlash, attackCd, wanderCd, burnCd, hitCd;
    public boolean dead;
    public double walkAnim;
    public double wanderYaw;
    public double fallSpeedPeak;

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
            default ->        { maxHealth = 20;  moveSpeed = 0.15f;  damage = 2; xpReward = 10;  hostile = true;  burnsInDay = true;  knockbackResist = 0f;   boss = false; maxPoise = 20f; }
        }
        this.health = maxHealth;
        this.poise = maxPoise;
        this.wanderYaw = rng.nextDouble() * Math.PI * 2;
    }

    public boolean staggered() { return staggerTicks > 0; }

    @Override
    public Aabb aabb() {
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
        };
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
        if (poiseDmg > 0) {
            poise -= poiseDmg;
            if (poise <= 0) {
                poise = maxPoise * 0.5f;
                staggerTicks = boss ? 25 : 40;
                vy = Math.max(vy, 0.1);
            }
        }
        if (health <= 0) { dead = true; alive = false; }
    }

    /** The no-arg Entity hook: mobs are driven by MobManager via {@link #mobTick},
     *  which carries the world/player context a bare Entity does not hold. */
    @Override
    public void tick() { }

    public void mobTick(World w, double plX, double plY, double plZ, boolean day) {
        age++;
        alive = !dead;
        px = x; py = y; pz = z;
        if (hurtFlash > 0) hurtFlash--;
        if (attackCd > 0) attackCd--;
        if (hitCd > 0) hitCd--;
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
        if (hostile() && staggerTicks <= 0) {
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

        // hop over 1-block obstacles while moving (2 blocks for the king - he strides)
        boolean moving = Math.abs(vx) + Math.abs(vz) > 0.02;
        if (moving && onGround && staggerTicks <= 0) {
            int fx = (int) Math.floor(x + Math.signum(vx) * 0.5), fz = (int) Math.floor(z + Math.signum(vz) * 0.5);
            int fy = (int) Math.floor(y);
            boolean blocked = w.isSolidAt(fx, fy, fz);
            blocked = blocked || w.isSolidAt((int) Math.floor(x + Math.signum(vx) * 0.6), fy, (int) Math.floor(z + Math.signum(vz) * 0.6));
            if (blocked && !w.isSolidAt(fx, fy + 1, fz)) vy = Physics.JUMP_V;
        }

        Physics.MoveResult r = Physics.move(w, aabb(), vx, vy, vz, false, false);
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

    /** Melee damage this mob deals to the player this tick (0 = none). */
    public int tryAttack(double plX, double plY, double plZ) {
        if (!hostile() || attackCd > 0 || staggerTicks > 0) return 0;
        double dx = plX - x, dy = plY + 0.9 - (y + 1.0), dz = plZ - z;
        double reach = boss ? 5.5 : 2.6;
        if (dx * dx + dz * dz < reach && Math.abs(dy) < (boss ? 2.6 : 1.8)) {
            attackCd = boss ? 22 : 16;
            return damage;
        }
        return 0;
    }
}
