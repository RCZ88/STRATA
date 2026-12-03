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

    /** Sprint 2B: HEAVY-ANCHOR MAG-BOOTS (equippable item - worn while held in
     *  the selected hotbar slot). Underwater they replace the floaty buoyancy
     *  with grounded seabed traction: amplified gravity, full
     *  jump/dodge/parry capability from the floor, and a thruster surge on
     *  held jump. */
    public boolean magBoots;
    /** Cadence flag: set each 10th moving seabed tick (consumed by Main for the
     *  mag-boot footstep SFX). */
    public boolean magBootStepped;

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
    /** G5.5c: flat damage reduction from the equipped ARMOR set (ArmorRegistry). */
    public int armorDefense;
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

    // ---- PHASE 10: RIG CHARGE + the defensive kit (Combat.md canon) ----
    /** The rig battery: lantern, breathing, visor and elemental hits all draw
     *  from it; refills inside grid light >= 12 or a tether aura. At 0 the
     *  lantern drops to a dying glow and drowning turns lethal. */
    public float rig = 100f, rigMax = 100f;
    /** Field heal charges (refill at any powered tether stake or the hub). */
    public int healCharges = 3;
    /** Active heal channel countdown (-1 = idle). Damage cancels it. */
    public int healChannelTicks = -1;
    /** Parry window: BLOCK tapped within the last 150 ms deflects one hit. */
    public int parryTicks;
    /** True while BLOCK is held (panic button: 30% damage cut, stamina drain). */
    public boolean blocking;
    /** Dimmed (Gloom attacks): lantern radius halved 6 s; light clears it. */
    public int dimmedTicks;
    /** Dynamo Core relic: successful parry charges the next N hits with Arc. */
    public int relicArcCharges;
    /** Resonance Keystone: light attacks alternate Lumen / Thermal. */
    public boolean keystoneEquipped;
    /** Keystone alternation flip (internal). */
    public boolean keystoneAlt;
    /** Equipped capacitor item id (0 = none) - converts 30% of damage to an
     *  element for 0.5 rig charge. */
    public int capacitorId;
    /** Equipped relic item id (0 = none). */
    public int relicId;
    /** RIG COSTS (per tick where applicable). */
    public static final float RIG_LANTERN_DRAIN = 0.25f / 20f;   // 0.25/s
    public static final float RIG_BREATH_DRAIN  = 2.0f / 20f;    // 2/s underwater
    public static final float RIG_VISOR_DRAIN   = 0.5f / 20f;    // 0.5/s
    public static final float RIG_REFILL        = 10f / 20f;     // 10/s in grid light
    /** PHASE 10 stamina canon: 25/s regen after a 600 ms delay. */
    public static final float STAMINA_REGEN_PER_TICK = 1.25f;
    public static final int   STAMINA_DELAY_TICKS = 12;

    /** Directional dodge (Q): stamina cost, i-frames, short burst. Returns false when on cooldown/no stamina/staggered. */
    public boolean dodge(double dirX, double dirZ) {
        if (staggerTicks > 0 || dodgeTicks > 0) return false;
        if (stamina < 20f) return false;
        stamina -= 20f;
        staminaDelay = 12;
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
    /** PHASE 10: mirrored from GameState so survivalTick can drain the visor. */
    public int visorMode;
    private int coyote, jumpBuffer;
    private boolean jumpPrev;
    private int mx, my, mz;

    private static final int COYOTE = 6, JUMP_BUF = 7;
    private static final double WALK = 0.19, SPRINT = 0.285, SNEAK = 0.07, FLY = 0.55, FLY_SPRINT = 0.90, SWIM = 0.115;

    public Player(World world) { this.world = world; }

    /** PHASE 10: UI-side access for proximity scans (recipe-book workbench check). */
    public World world() { return world; }

    public void setPosition(double x, double y, double z) {
        this.x = px = x; this.y = py = y; this.z = pz = z; vx = vy = vz = 0;
    }

    public Aabb aabb() { return new Aabb(x - 0.3, y, z - 0.3, x + 0.3, y + 1.8, z + 0.3); }
    public double eyeH() { return sneak && !flying ? 1.5 : 1.62; }

    /** Wave 3: smoothed vertical camera offset. A step-assist lift (<= 0.5 m)
     *  parks the camera at the OLD eye height and lets it catch up; a downhill
     *  ground-snap keeps it high and lets it settle. Decays with a ~60 ms
     *  half-life (Main decays it per rendered frame) so 1/8-block terrain
     *  reads as a glide instead of a staircase of teleporting hitches. */
    public float eyeOffsetY;
    public boolean sprinting() { return sprint && forward && !sneak && !inWater(); }

    public boolean inWater() {
        int bx = (int) Math.floor(x), bz = (int) Math.floor(z);
        return world.getBlock(bx, (int) Math.floor(y + 0.2), bz) == Blocks.WATER
                || world.getBlock(bx, (int) Math.floor(y + 1.0), bz) == Blocks.WATER;
    }

    /** PART 1: true when the player body sits adjacent to a mounted
     *  mag_rail_plate (the 4 horizontal neighbors at feet + knee height) -
     *  the climb-eligible state. */
    public boolean railAdjacent() {
        int bx = (int) Math.floor(x), bz = (int) Math.floor(z);
        int yFeet = (int) Math.floor(y + 0.2), yKnee = (int) Math.floor(y + 1.0);
        for (int[] d : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
            if (world.getBlock(bx + d[0], yFeet, bz + d[1]) == Blocks.MAG_RAIL_PLATE
                    || world.getBlock(bx + d[0], yKnee, bz + d[1]) == Blocks.MAG_RAIL_PLATE)
                return true;
        }
        return false;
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

    public void startSwing() { swing = 1.0; if (onSwing != null) onSwing.run(); }

    /** G1.5: swing sound hook (Main wires it to the AudioBus - every armed
     *  swing of the hand, weapon, tool or placement plays the whoosh). */
    public Runnable onSwing;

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
        // PHASE 10: an active heal channel breaks on the first hit.
        healChannelTicks = -1;
        // PHASE 10: holding BLOCK is the panic button - takes 30% off every
        // hit and bleeds stamina (damage x 0.8); a drained guard BREAKS.
        if (blocking) {
            stamina -= amount * 0.8f;
            if (stamina <= 0) {
                stamina = 0;
                sprintLock = true;
                staggerTicks = Math.max(staggerTicks, 30);   // guard break
                blocking = false;
            }
            amount = Math.max(1, (int) Math.round(amount * 0.7));
        }
        // G5.5c: the worn armor set shaves a flat slice off every incoming hit
        if (armorDefense > 0) amount = Math.max(1, amount - armorDefense);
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
            // PHASE 10: breathing draws the rig; an empty rig turns the water
            // lethal fast (canon: 5 dmg/s at rig 0).
            rig = Math.max(0, rig - RIG_BREATH_DRAIN);
            if (rig <= 0 && drownCd-- <= 0) { drownCd = 4; damage(1, "Rig dead - drowned"); }
        } else {
            air = Math.min(200, air + 6);
        }

        // ---- PHASE 10: rig economy (lantern / visor drain, grid-light refill)
        if (lanternOn) rig = Math.max(0, rig - RIG_LANTERN_DRAIN);
        if (visorMode > 0) rig = Math.max(0, rig - RIG_VISOR_DRAIN);
        if (world != null) {
            int lightHere = Math.max(world.getBlk((int) Math.floor(x), (int) Math.floor(y + 1), (int) Math.floor(z)),
                    world.getBlk((int) Math.floor(x), (int) Math.floor(y + 1.6), (int) Math.floor(z)));
            if (lightHere >= 12) {
                rig = Math.min(rigMax, rig + RIG_REFILL);
                if (dimmedTicks > 0) dimmedTicks = 0;   // grid light instantly clears Dimmed
            }
        }
        if (dimmedTicks > 0) dimmedTicks--;

        // ---- PHASE 10: the heal channel (1 s, +40 canon HP = 8 half-hearts,
        //      3 charges; any damage cancels it)
        if (healChannelTicks > 0) {
            healChannelTicks--;
            if (healChannelTicks == 0 && healCharges > 0) {
                healCharges--;
                health = Math.min(MAX_HEALTH, health + 8);
            }
        }

        if (health > 0 && health < MAX_HEALTH && regenCd-- <= 0 && !recentlyHurt() && !inLava()) {
            regenCd = 50;
            health = Math.min(MAX_HEALTH, health + 1);
        }

        // ---- Phase 2B: stamina + poise housekeeping ----
        if (iframes > 0) iframes--;
        if (staggerTicks > 0) staggerTicks--;
        if (dodgeTicks > 0) dodgeTicks--;
        if (parryTicks > 0) parryTicks--;
        if (staminaDelay > 0) staminaDelay--;
        else stamina = Math.min(MAX_STAMINA, stamina + STAMINA_REGEN_PER_TICK);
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

    /** True when a solid seabed contact sits within ~1.5 blocks under the feet
     *  (mag-boot traction anchor). */
    public boolean seabedNear() {
        int bx = (int) Math.floor(x), bz = (int) Math.floor(z);
        for (int dy = 0; dy <= 1; dy++) {
            int by = (int) Math.floor(y) - dy;
            if (world.getBlock(bx, by, bz) > 0 && Blocks.solid(world.getBlock(bx, by, bz))) return true;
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
        // Creative flight has its own sprint tier: Shift + W flies level and
        // fast instead of only being the descend key.
        double speed = flying ? (sprinting ? FLY_SPRINT : FLY)
                : swimming ? SWIM : sneak ? SNEAK : sprinting ? SPRINT : WALK;
        if (staggerTicks > 0 && !flying) speed *= 0.35f;   // staggered: sluggish

        // jump buffering + coyote time
        if (jump && !jumpPrev) jumpBuffer = JUMP_BUF;
        jumpPrev = jump;
        if (jumpBuffer > 0) jumpBuffer--;
        if (coyote > 0) coyote--;

        if (flying) {
            vx += (wx * speed - vx) * 0.25;
            vz += (wz * speed - vz) * 0.25;
            // G2.4: creative flight DESCENDS on Shift (sprint key) as well as
            // on the sneak key - the muscle-memory MC contract. The directive
            // gate: holding Shift while flying MUST yield vy < 0.
            // Shift + W = fly sprint (level); Shift with no forward input (or
            // sneak) still descends, so the old muscle memory keeps working.
            double vTarget = jump ? 0.42 : (sneak || (sprint && !forward)) ? -0.42 : 0;
            vy += (vTarget - vy) * 0.3;
        } else if (swimming) {
            if (magBoots && seabedNear()) {
                // ---- Sprint 2B: MAG-BOOT seabed traction (underwater branch) ----
                // floaty buoyancy is replaced by grounded traction: full
                // WALK/SPRINT speed, amplified gravity, normal jump/dodge/
                // parry capability from the seabed, thruster surge on HELD jump.
                double mSpeed = sneak ? SNEAK : sprinting ? SPRINT : WALK;
                double accel = onGround ? 0.55 : 0.085;
                vx += (wx * mSpeed - vx) * accel;
                vz += (wz * mSpeed - vz) * accel;
                vy = Math.max(vy - Physics.GRAVITY * 1.35, -Physics.TERMINAL);   // amplified gravity
                if (jumpBuffer > 0 && staggerTicks <= 0 && (onGround || coyote > 0)) {
                    vy = Physics.JUMP_V;
                    jumpBuffer = 0;
                    coyote = 0;
                    onGround = false;
                    if (isSurvival()) { stamina = Math.max(0, stamina - 6f); staminaDelay = Math.max(staminaDelay, 20); }
                } else if (jump) {
                    vy = Math.min(vy + 0.075, 0.28);          // thruster surge on held jump
                    if (isSurvival()) stamina = Math.max(0, stamina - 0.15f);
                }
                // footstep cadence for the Mag-Boot seabed SFX
                if (onGround && Math.abs(vx) + Math.abs(vz) > 0.05 && (tickNo % 10) == 0)
                    magBootStepped = true;
            } else {
                vx += (wx * speed - vx) * 0.2;
                vz += (wz * speed - vz) * 0.2;
                // buoyancy: submerged bodies sink SLOWER than free fall (density
                // ~0.4 of water); at the surface (feet in, head out) you float
                vy -= Physics.GRAVITY * 0.28;
                if (jump) vy = Math.min(vy + 0.055, 0.14);
                vy = Math.clamp(vy * 0.92, -0.28, 0.16);
            }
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
            // PART 1: MAG-RAIL PLATE climbing - a mounted mag_rail_plate (the
            // Design Bridge electrical kit) lets the player scale the wall:
            // standing adjacent to a rail suspends gravity on the rail, jump
            // climbs UP, sneak lowers. Works with or without mag-boots (the
            // boots only add the seabed traction branch above).
            if (railAdjacent()) {
                double climb = jump ? 0.24 : sneak ? -0.20 : 0;
                vy += (climb - vy) * 0.4;   // gravity suspended on the rail
                vx *= 0.82;                 // held against the wall
                vz *= 0.82;
                if (forward || back || left || right) {   // pushing at the rail also climbs
                    vy += 0.004;
                }
                if (jump && isSurvival()) {
                    stamina = Math.max(0, stamina - 0.25f);
                    staminaDelay = Math.max(staminaDelay, 10);
                }
                if (Math.abs(vy) > 0.05 && (tickNo % 8) == 0) magBootStepped = true;   // rail clang
                onGround = false;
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
        }

        // dodge burst: fixed impulse overrides steering for 9 ticks
        if (dodgeTicks > 0 && !flying) {
            vx = dodgeVx;
            vz = dodgeVz;
        }

        // integrate with collision (step assist only on ground, never while sneaking off edges)
        double feetBefore = y;
        boolean jumped = jumpBuffer > 0 && (onGround || coyote > 0) && !flying;
        Physics.MoveResult r = Physics.move(world, aabb(), vx, vy, vz, false, onGround && !sneak && !flying && stepAssist);
        double dx = r.x - x, dz = r.z - z;
        x = r.x; y = r.y; z = r.z;
        // ---- Wave 3: smooth camera over step-assist lifts ----
        double lift = y - feetBefore;
        if (r.stepped && lift > 0.01 && lift <= 0.5)
            eyeOffsetY -= (float) lift;   // camera stays at the old eye height, decays up
        diagBoxes = r.boxesChecked;
        if (r.hitX) vx = 0;
        if (r.hitZ) vz = 0;
        if (r.hitY) {
            if (vy < 0) coyote = COYOTE;
            vy = 0;
        }
        boolean wasGround = onGround;
        onGround = r.onGround;
        // ---- Wave 3: downhill ground-snap - walking off a 1/8..3/8 ledge does
        // not launch a fall: probe up to 0.375 m down and re-stick if it lands.
        if (wasGround && !onGround && !jumped && !flying && vy <= 0 && !inWater()) {
            Physics.MoveResult dn = Physics.move(world, aabb(), 0, -0.375, 0, false, false);
            if (dn.onGround && feetBefore - dn.y <= 0.375) {
                double drop = y - dn.y;
                y = dn.y;
                onGround = true;
                vy = Math.min(vy, 0);
                eyeOffsetY += (float) drop;   // camera stays high, decays down
            }
        }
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
