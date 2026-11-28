package bf.entity;

import bf.game.Blocks;
import bf.phys.Aabb;
import bf.phys.Physics;
import bf.world.World;

/**
 * 20 TPS player with fixed jump physics (clears 1.25-block ledges with margin),
 * coyote time, jump buffering, swimming, flight, step assist and mining progress.
 *
 * Game modes (M key or /gamemode):
 *  SURVIVAL - hearts, damage, timed mining, NO flight
 *  CREATIVE - no hearts, invulnerable, instant mining, flight allowed
 *
 * Phase 2B: live Stamina (sprint/jump/dodge/melee costs, delayed regen) and
 * Poise (hits drain it; a break staggers you, opens riposte windows and feeds
 * the stun post-FX). Directional dodge with brief i-frames (Q).
 */
public final class Player extends Entity {
    public enum Mode { SURVIVAL, CREATIVE }

    private final World world;

    public float yaw, pitch;
    public boolean flying, stepAssist = true;
    public boolean forward, back, left, right, jump, sneak, sprint;
    public double swing;
    public float bob;
    public int diagBoxes;
    public String diagUnder = "-";
    public double breakProgress;
    public int breakX, breakY, breakZ;
    public boolean breaking;
    public Mode mode = Mode.SURVIVAL;

    /** Phase 8: player-carried LANTERN (off-hand warm light, toggle with L or
     *  /lantern on|off) - feeds Binding-1 DynamicLights + the GloomStalker
     *  light-flinch threshold. */
    public volatile boolean lanternOn;

    // ---- Phase 8: enhanced potion secondary regen window ----
    public int potionRegenTicks;
    public float potionRegenPerTick;

    /** Phase 8: drinks a potion tier (called from the CONSUMABLE right-click). */
    public void drinkPotion(float heal, float stamina, float potency, int durationTicks) {
        health = (int) Math.min(MAX_HEALTH, health + heal);
        this.stamina = Math.min(MAX_STAMINA, this.stamina + stamina);
        poise = Math.min(MAX_POISE, poise + 4f);
        potionRegenTicks = durationTicks;
        potionRegenPerTick = durationTicks > 0 ? potency / durationTicks : 0f;
    }

    public boolean isCreative() { return mode == Mode.CREATIVE; }
    public boolean isSurvival() { return mode == Mode.SURVIVAL; }

    /** Switch mode; survival always cancels flight (clear switch contract). */
    public String setMode(Mode m) {
        if (m == mode) return "already in " + m;
        mode = m;
        breaking = false;
        breakProgress = 0;
        if (m == Mode.SURVIVAL) { flying = false; vy = 0; }
        return m == Mode.CREATIVE ? "CREATIVE" : "SURVIVAL";
    }

    // ---- survival ----
    public static final int MAX_HEALTH = 20;   // half-hearts
    public int health = MAX_HEALTH;
    public int hurtFlash;                      // render flash ticks
    public int air = 200;                      // drowning air, ticks

    // ---- Phase 2B: stamina + poise ----
    public static final float MAX_STAMINA = 100f;
    public static final float MAX_POISE = 100f;
    public float stamina = MAX_STAMINA;
    public float poise = MAX_POISE;
    public int staminaDelay;                   // ticks until regen resumes
    public int staggerTicks;                   // poise break: brief loss of control
    public int iframes;                        // dodge i-frames (invulnerable window)
    public int dodgeTicks;                     // active dodge burst
    public double dodgeVx, dodgeVz;            // dodge impulse (constant while dodging)
    private boolean sprintLock;                // stamina bottomed out: no sprint until 20
    private int noPoiseDamageTicks;            // poise regen delay after a hit

    public boolean staggered() { return staggerTicks > 0; }

    public boolean canAct() { return staggerTicks <= 0; }

    /** Directional dodge (Q): stamina cost, i-frames, short burst. Returns false when on cooldown/no stamina/staggered. */
    public boolean dodge(double dirX, double dirZ) {
        if (staggerTicks > 0 || dodgeTicks > 0) return false;
        if (stamina < 22f) return false;
        stamina -= 22f;
        staminaDelay = 45;
        double len = Math.sqrt(dirX * dirX + dirZ * dirZ);
        if (len < 1e-4) { dirX = Math.sin(yaw); dirZ = -Math.cos(yaw); len = 1; }  // fallback: forward
        dodgeVx = dirX / len * 0.5;
        dodgeVz = dirZ / len * 0.5;
        dodgeTicks = 9;
        iframes = 10;
        vx += dodgeVx * 0.6;
        vz += dodgeVz * 0.6;
        return true;
    }

    /** Melee swing stamina cost (InputController calls on every landed attack). */
    public void onMeleeSwing(float cost) {
        stamina = Math.max(0, stamina - cost);
        staminaDelay = 35;
    }

    public boolean sprintBlocked() { return sprintLock; }

    /** Fired when poise fully breaks (Main wires it to the stun post-FX). */
    public Runnable onPoiseBreak;
    private int noDamageCd, regenCd, lavaCd, drownCd, voidCd;
    private long lastDamageTick = -1000;
    public int xp, level;
    public int deathTick = -1;
    public String lastDamageCause = "";
    private long tickNo;
    private double fallVy;                     // vy at the moment of landing

    public boolean traceOn;
    public int traceTicks;
    private int coyote, jumpBuffer;
    private boolean jumpPrev;
    private int mx, my, mz;

    private static final int COYOTE = 6, JUMP_BUF = 7;
    private static final double WALK = 0.19, SPRINT = 0.285, SNEAK = 0.07, FLY = 0.55, SWIM = 0.115;

    public Player(World world) { this.world = world; }

    public void setPosition(double x, double y, double z) {
        this.x = px = x; this.y = py = y; this.z = pz = z; vx = vy = vz = 0;
    }

    public Aabb aabb() { return new Aabb(x - 0.3, y, z - 0.3, x + 0.3, y + 1.8, z + 0.3); }
    public double eyeH() { return sneak && !flying ? 1.5 : 1.62; }
    public boolean sprinting() { return sprint && forward && !sneak && !inWater(); }

    public boolean inWater() {
        int bx = (int) Math.floor(x), bz = (int) Math.floor(z);
        return world.getBlock(bx, (int) Math.floor(y + 0.2), bz) == Blocks.WATER
                || world.getBlock(bx, (int) Math.floor(y + 1.0), bz) == Blocks.WATER;
    }

    public boolean inLava() {
        int bx = (int) Math.floor(x), bz = (int) Math.floor(z);
        return world.getBlock(bx, (int) Math.floor(y + 0.2), bz) == Blocks.LAVA
                || world.getBlock(bx, (int) Math.floor(y + 1.0), bz) == Blocks.LAVA;
    }

    public boolean headUnder() {
        return world.getBlock((int) Math.floor(x), (int) Math.floor(y + eyeH()), (int) Math.floor(z)) == Blocks.WATER;
    }

    public boolean headInLava() {
        return world.getBlock((int) Math.floor(x), (int) Math.floor(y + eyeH()), (int) Math.floor(z)) == Blocks.LAVA;
    }

    public void startSwing() { swing = 1.0; }

    // ------------------------------------------------------------------ survival

    public int xpToNext() { return 15 + level * 10; }

    public void grantXp(int amount) {
        xp += amount;
        while (xp >= xpToNext()) {
            xp -= xpToNext();
            level++;
            health = MAX_HEALTH;
            lastDamageTick = tickNo; // level-up heals
        }
    }

    /** Apply damage (half-heart units). Returns true if this hit landed.
     *  Creative mode is invulnerable: no damage, no death screen.
     *  Dodge i-frames (iframes > 0) also absorb the hit entirely.
     *  Every landed hit drains Poise; a poise break staggers the player. */
    public boolean damage(int amount, String cause) {
        if (isCreative()) return false;
        if (amount <= 0 || noDamageCd > 0) return false;
        if (iframes > 0) return false;          // dodge i-frames
        health -= amount;
        noDamageCd = 10;
        hurtFlash = 14;
        regenCd = 100;
        lastDamageTick = tickNo;
        lastDamageCause = cause;
        applyPoiseDamage(amount * 2.4f);
        if (health <= 0) {
            health = 0;
            deathTick = (int) tickNo;
        }
        return true;
    }

    /** Drains poise; a full break staggers (45 ticks) and half-refills the bar. */
    public void applyPoiseDamage(float amount) {
        if (amount <= 0) return;
        poise -= amount;
        noPoiseDamageTicks = 45;
        if (poise <= 0) {
            poise = MAX_POISE * 0.4f;
            staggerTicks = 45;
            iframes = Math.max(iframes, 6);
            if (onPoiseBreak != null) onPoiseBreak.run();
        }
    }

    public boolean recentlyHurt() { return tickNo - lastDamageTick < 60; }

    /** Environmental damage + regen + drowning; call once per tick. */
    private void survivalTick() {
        if (noDamageCd > 0) noDamageCd--;
        if (hurtFlash > 0) hurtFlash--;
        if (deathTick >= 0) return;

        if (inLava() && lavaCd-- <= 0) { lavaCd = 10; damage(3, "Melted in lava"); }
        if (y < -2 && voidCd-- <= 0) { voidCd = 5; damage(5, "Fell out of the world"); }

        boolean under = headUnder();
        if (under) {
            air--;
            if (air <= 0 && drownCd-- <= 0) { drownCd = 20; damage(2, "Drowned"); }
        } else {
            air = Math.min(200, air + 6);
        }

        if (health > 0 && health < MAX_HEALTH && regenCd-- <= 0 && !recentlyHurt() && !inLava()) {
            regenCd = 50;
            health = Math.min(MAX_HEALTH, health + 1);
        }

        // ---- Phase 2B: stamina + poise housekeeping ----
        if (iframes > 0) iframes--;
        if (staggerTicks > 0) staggerTicks--;
        if (dodgeTicks > 0) dodgeTicks--;
        if (staminaDelay > 0) staminaDelay--;
        else stamina = Math.min(MAX_STAMINA, stamina + 0.55f);
        if (stamina <= 0.01f) sprintLock = true;
        if (sprintLock && stamina >= 20f) sprintLock = false;
        if (noPoiseDamageTicks > 0) noPoiseDamageTicks--;
        else if (poise < MAX_POISE) poise = Math.min(MAX_POISE, poise + 0.8f);
    }

    /** Reset after respawn. */
    public void revive(double x, double y, double z) {
        setPosition(x, y, z);
        health = MAX_HEALTH;
        air = 200;
        deathTick = -1;
        hurtFlash = 0;
        xp = (int) (xp * 0.75);
    }

    public void cancelMining() {
        breaking = false;
        breakProgress = 0;
        mx = Integer.MIN_VALUE;
    }

    /** Called each tick while LMB held. Returns true when the block breaks this tick.
     *  Creative: instant. Survival: hardness-based time sped up by the right tool. */
    public boolean advanceMining(int heldId, int tx, int ty, int tz, int tid, boolean confirm) {
        if (!confirm || tid <= 0 || Blocks.hardness(tid) < 0) { cancelMining(); return false; }
        if (mx != tx || my != ty || mz != tz) {
            mx = tx; my = ty; mz = tz;
            breakProgress = 0;
        }
        breaking = true;
        breakX = tx; breakY = ty; breakZ = tz;
        if (isCreative()) {            // instant break, still shows the 1st crack frame for a tick
            breakProgress = 0;
            breaking = false;
            return true;
        }
        float speed = bf.game.Tools.miningSpeed(heldId, tid);
        double ticks = Math.max(2, Blocks.hardness(tid) * 7.0 / speed);
        breakProgress += 1.0 / ticks;
        if (breakProgress >= 1.0) {
            breakProgress = 0;
            breaking = false;
            return true;
        }
        return false;
    }

    public void tick() {
        px = x; py = y; pz = z;
        tickNo++;
        swing = Math.max(0, swing - 0.12);
        survivalTick();
        // Phase 8: potion secondary regen window
        if (potionRegenTicks > 0) {
            potionRegenTicks--;
            health = (int) Math.min(MAX_HEALTH, health + potionRegenPerTick);
        }

        // flight is a creative-mode ability; leaving creative kills it instantly
        if (flying && isSurvival()) { flying = false; vy = 0; }

        boolean swimming = inWater();
        double sy = Math.sin(yaw), cy = Math.cos(yaw);
        double wx = 0, wz = 0;
        // CAMERA CONSISTENCY FIX: camera forward is (sin yaw, -cos yaw) (see the
        // view matrix / raycast in Main + Renderer). Strafe MUST be that vector
        // rotated by 90 degrees: right = (-fz, fx) = (cos yaw, sin yaw), left = -right.
        // The old code used (±cos yaw, ∓sin yaw): a mirrored basis that only agrees
        // with the camera at yaw 0/180 deg. Turn the camera and strafe skewed off by
        // 45+ degrees, combos like W+A dragged each other toward zero and at yaw 45
        // W+A cancelled completely ("controls break / A and D feel inverted").
        if (forward) { wx += sy; wz += -cy; }
        if (back) { wx += -sy; wz += cy; }
        if (left) { wx += -cy; wz += -sy; }
        if (right) { wx += cy; wz += sy; }
        double wl = Math.sqrt(wx * wx + wz * wz);
        if (wl > 1e-6) { wx /= wl; wz /= wl; }

        // sprint costs stamina in survival (bottoming out locks sprint until 20)
        boolean sprinting = sprinting() && !sprintLock;
        if (isSurvival() && sprinting && wl > 0) {
            stamina = Math.max(0, stamina - 0.3f);
            staminaDelay = Math.max(staminaDelay, 25);
        }
        double speed = flying ? FLY : swimming ? SWIM : sneak ? SNEAK : sprinting ? SPRINT : WALK;
        if (staggerTicks > 0 && !flying) speed *= 0.35f;   // staggered: sluggish

        // jump buffering + coyote time
        if (jump && !jumpPrev) jumpBuffer = JUMP_BUF;
        jumpPrev = jump;
        if (jumpBuffer > 0) jumpBuffer--;
        if (coyote > 0) coyote--;

        if (flying) {
            vx += (wx * speed - vx) * 0.25;
            vz += (wz * speed - vz) * 0.25;
            double vTarget = jump ? 0.42 : sneak ? -0.42 : 0;
            vy += (vTarget - vy) * 0.3;
        } else if (swimming) {
            vx += (wx * speed - vx) * 0.2;
            vz += (wz * speed - vz) * 0.2;
            // buoyancy: submerged bodies sink SLOWER than free fall (density
            // ~0.4 of water); at the surface (feet in, head out) you float
            vy -= Physics.GRAVITY * 0.28;
            if (jump) vy = Math.min(vy + 0.055, 0.14);
            vy = Math.clamp(vy * 0.92, -0.28, 0.16);
            // Phase 9: FLUID CURRENT push - the CA outflow vector drags the
            // player toward the spill edge (breach a dam, get swept downstream)
            if (world != null) {
                float[] fv = world.fluid.flowVector((int) Math.floor(x), (int) Math.floor(y), (int) Math.floor(z));
                if (fv[3] > 0.5f) {   // moving water only
                    double push = Math.min(0.06, fv[3] * 0.012);
                    vx += fv[0] * push;
                    vz += fv[2] * push;
                }
            }
        } else {
            double accel = onGround ? 0.55 : 0.085;
            vx += (wx * speed - vx) * accel;
            vz += (wz * speed - vz) * accel;
            vy = Math.max(vy - Physics.GRAVITY, -Physics.TERMINAL);
            // the jump fix: JUMP_V = 0.45 with GRAVITY = 0.08 -> apex 1.27 blocks
            if (jumpBuffer > 0 && staggerTicks <= 0 && (onGround || coyote > 0)) {
                vy = Physics.JUMP_V;
                jumpBuffer = 0;
                coyote = 0;
                onGround = false;
                if (isSurvival()) { stamina = Math.max(0, stamina - 6f); staminaDelay = Math.max(staminaDelay, 20); }
                if (sprinting && wl > 0) { vx += wx * 0.18; vz += wz * 0.18; }
            }
        }

        // dodge burst: fixed impulse overrides steering for 9 ticks
        if (dodgeTicks > 0 && !flying) {
            vx = dodgeVx;
            vz = dodgeVz;
        }

        // integrate with collision (step assist only on ground, never while sneaking off edges)
        Physics.MoveResult r = Physics.move(world, aabb(), vx, vy, vz, world.smooth, onGround && !sneak && !flying && stepAssist);
        double dx = r.x - x, dz = r.z - z;
        x = r.x; y = r.y; z = r.z;
        diagBoxes = r.boxesChecked;
        if (r.hitX) vx = 0;
        if (r.hitZ) vz = 0;
        if (r.hitY) {
            if (vy < 0) coyote = COYOTE;
            vy = 0;
        }
        boolean wasGround = onGround;
        onGround = r.onGround;
        if (vy < -0.05) fallVy = vy;
        if (!wasGround && onGround) coyote = COYOTE;
        // fall damage: vy at landing tells how far we fell (v^2 = 2*g*h)
        if (wasGround && !onGround && vy <= 0 && !flying && !inWater()) {
            // walked off an edge - start coyote window
            if (coyote <= 0) coyote = COYOTE;
        }
        if (!wasGround && onGround && !flying) {
            double fallBlocks = Math.max(0, fallVy * fallVy / (2 * Physics.GRAVITY));
            if (fallBlocks > 3.5 && fallVy < -0.4) {
                int dmg = (int) Math.floor(fallBlocks - 3.0);
                if (dmg > 0) damage(dmg, "Fell from a high place");
            }
        }

        // head bump
        if (r.hitY && vy > 0) vy = 0;

        // bob
        double hs = Math.sqrt(dx * dx + dz * dz);
        if (onGround && hs > 0.01) bob += (float) hs * 1.6f;
        else bob *= 0.86f;

        // diagnostics
        int ux = (int) Math.floor(x), uy = (int) Math.floor(y - 0.2), uz = (int) Math.floor(z);
        int ub = world.getBlock(ux, uy, uz);
        diagUnder = ub > 0 ? Blocks.name(ub) : ub == 0 ? "air" : "-";

        if (traceOn) {
            traceTicks++;
            if (traceTicks % 10 == 0)
                System.out.printf("[trace t%d] pos=(%.3f, %.3f, %.3f) v=(%.3f, %.3f, %.3f) ground=%s step=%d boxes=%d%n",
                        tickNo, x, y, z, vx, vy, vz, onGround, r.stepped ? 1 : 0, r.boxesChecked);
        }
    }
}
