package bf.entity;

import bf.game.Blocks;
import bf.game.ItemRegistry;
import bf.phys.Physics;
import bf.util.Rng;
import bf.world.World;

import java.util.HashMap;
import java.util.Map;

/**
 * STRATA Phase 5: VALKOR, THE COLD FORGE - the heavy thermal quadruped boss.
 *
 * Rendered as a posed DesignBridge boxmodel ("valkor", bones + vent shutters
 * over a recessed thermal core) instead of MobRenderer cube limbs; Main skips
 * the generic cube pass for Kind.VALKOR and Renderer.renderBoxmodelEntity
 * draws him through the chunk shader (PBR + sun + fog + live pose).
 *
 * Lifecycle (Phase enum):
 *   IDLE -> PHASE_1 (stalk & smash) -> PHASE_2 (thermal overdrive, <= 50% hp) -> DEAD.
 *
 * PHASE_1: stalks the player, telegraphs a charge (stands still, core flare),
 * then charges at 3x speed; ending the charge within 4 blocks detonates a
 * SLAM: 12 damage in a 5-block grounded radius + a radial floor shockwave
 * (Renderer.triggerShockwave) + structural damage to nearby stone-brick
 * cover pillars.
 *
 * PHASE_2 (<= 50% health): vent shutters OPEN (exposed core, 1.35x melee
 * damage taken), charge cadence 70-100 ticks, x1.3 slam damage, relentless
 * movement (no stalk pauses).
 *
 * THERMAL SHOCK counterplay: in phase 2, standing with his feet cells in
 * WATER (a ruptured coolant tank flooding the arena floor) quenches the
 * core - STUNNED for 120 ticks, emissive quenched to 0.3, 1.5x damage taken.
 *
 * All boss randomness flows through the seeded Rng (deterministic, same
 * pattern as Mob) - one dedicated stream seeded from the spawn position.
 */
public class Valkor extends Mob {

    /** Lifecycle phases (see the class doc). */
    public enum Phase { IDLE, PHASE_1, PHASE_2, DEAD }

    /** In-phase action ladder. */
    private static final int STALK = 0, TELEGRAPH = 1, CHARGE = 2, RECOVER = 3;

    // ---- renderer contract (Main / MobRenderer read these every frame) ----
    public boolean telegraph;        // charge wind-up: stands still, core flares
    public boolean charging;         // 3x speed rush
    public boolean shuttersOpen;     // phase 2: vents open, core exposed
    public boolean stunned;          // thermal shock: quenched + vulnerable
    public boolean slammedThisTick; // Main consumes this for the shockwave
    public long slamSeq;             // increments per slam (shockwave trigger edge)
    public boolean lootDropped;      // death loot handed to the EntityManager
    public long foundryKey = -1;     // packed home-foundry center (defeat tracking)

    public Phase phase = Phase.IDLE;

    private int actionState = STALK;
    private int actionTimer;
    private int chargeCd = 80;       // ticks until the next telegraph
    private int stunTicks;           // thermal shock countdown
    private final Rng bossRng;

    public Valkor(double x, double y, double z) {
        super(Kind.VALKOR, x, y, z);
        // dedicated deterministic behavior stream (same pattern as the Mob
        // default constructor salt) - never draws from the manager's shared
        // stream so generic mob spawning stays untouched
        bossRng = new Rng(0xBA055EEDL ^ Double.hashCode(x) ^ Double.hashCode(z));
    }

    // ------------------------------------------------------------------ behavior tick

    @Override
    public void mobTick(World w, double plX, double plY, double plZ, boolean day) {
        age++;
        alive = !dead;
        snapshotPose();   // Sprint 1: previous-tick pose + yaw for render interpolation
        if (hurtFlash > 0) hurtFlash--;
        if (attackCd > 0) attackCd--;
        if (hitCd > 0) hitCd--;
        if (staggerTicks > 0) staggerTicks--;
        if (poise < maxPoise) poise = Math.min(maxPoise, poise + 0.25f);
        slammedThisTick = false;
        if (dead) {
            phase = Phase.DEAD;
            stunned = false;
            alive = false;
            return;
        }

        double dx = plX - x, dz = plZ - z;
        double distSq = dx * dx + dz * dz;

        // ---- lifecycle ladder ----
        if (phase == Phase.IDLE && playerVulnerable && distSq < 40 * 40) phase = Phase.PHASE_1;   // G2.4
        if (phase == Phase.PHASE_1 && health <= maxHealth * 0.5f) {
            phase = Phase.PHASE_2;
            shuttersOpen = true;      // vents snap open: exposed thermal core
        }

        // ---- THERMAL SHOCK: phase 2 feet in water quenches the core ----
        if (stunTicks > 0) {
            stunTicks--;
            stunned = stunTicks > 0;
        } else {
            stunned = false;
            if (phase == Phase.PHASE_2 && feetInWater(w)) {
                stunTicks = 120;
                stunned = true;
                actionState = STALK;      // the charge dies with the core
            }
        }

        double speed = 0;
        telegraph = false;
        charging = false;
        if (stunTicks > 0) {
            // quenched: legs folded, no movement, core dims (see emisMult())
        } else if (phase == Phase.PHASE_1 || phase == Phase.PHASE_2) {
            boolean relentless = phase == Phase.PHASE_2;
            switch (actionState) {
                case TELEGRAPH -> {
                    telegraph = true;                      // renderer flag: stand + flare
                    if (--actionTimer <= 0) {
                        actionState = CHARGE;
                        actionTimer = 20;
                        yaw = (float) Math.atan2(dx, -dz); // lock the charge line
                    }
                }
                case CHARGE -> {
                    charging = true;
                    speed = moveSpeed * 3;
                    if (distSq < 3 * 3) actionTimer = 0;   // ran the player down early
                    else if (--actionTimer > 0) break;
                    // charge ends: within 4 blocks -> SLAM
                    if (distSq < 4 * 4) slam(w);
                    actionState = RECOVER;
                    actionTimer = 16;
                }
                case RECOVER -> {
                    if (--actionTimer <= 0) {
                        actionState = STALK;
                        // cadence: 100-140 ticks (phase 1), 70-100 (phase 2)
                        chargeCd = relentless ? 70 + bossRng.nextInt(31) : 100 + bossRng.nextInt(41);
                    }
                }
                default -> { // STALK
                    if (distSq > 2.2 * 2.2) {
                        yaw = (float) Math.atan2(dx, -dz);
                        speed = moveSpeed * (relentless ? 1.15f : 1.0f);
                    }
                    if (--chargeCd <= 0 && distSq < 30 * 30) {
                        actionState = TELEGRAPH;
                        actionTimer = 30;
                    }
                    // phase 1 stalk pauses (phase 2 is relentless - no pauses)
                    if (!relentless && bossRng.chance(0.008)) speed = 0;
                }
            }
        }

        // ---- shared movement physics (same pattern as Mob.mobTick) ----
        double sy = Math.sin(yaw), cy = Math.cos(yaw);
        vx += (sy * speed - vx) * 0.25;
        vz += (-cy * speed - vz) * 0.25;

        // heavy quadruped: does NOT float - wades through coolant on the floor
        int feet = w.getBlock((int) Math.floor(x), (int) Math.floor(y + 0.3), (int) Math.floor(z));
        if (feet == Blocks.WATER) {
            vy = Math.max(vy - Physics.GRAVITY * 0.35, -0.08);
            vx *= 0.96;
            vz *= 0.96;
        } else {
            vy = Math.max(vy - Physics.GRAVITY, -Physics.TERMINAL);
        }

        // strides over 2-block obstacles while moving (heavy legs, like the King)
        boolean moving = Math.abs(vx) + Math.abs(vz) > 0.02;
        if (moving && onGround && staggerTicks <= 0 && stunTicks <= 0) {
            int fx = (int) Math.floor(x + Math.signum(vx) * 0.7), fz = (int) Math.floor(z + Math.signum(vz) * 0.7);
            int fy = (int) Math.floor(y);
            boolean blocked = w.isSolidAt(fx, fy, fz) || w.isSolidAt(fx, fy + 1, fz);
            if (blocked && !w.isSolidAt(fx, fy + 2, fz)) vy = Physics.JUMP_V;
        }

        Physics.MoveResult r = Physics.move(w, aabb(), vx, vy, vz, false, false);
        x = r.x; y = r.y; z = r.z;
        if (r.hitX) vx = 0;
        if (r.hitZ) vz = 0;
        if (r.hitY) vy = 0;
        onGround = r.onGround;

        double hs = Math.sqrt((x - px) * (x - px) + (z - pz) * (z - pz));
        if (hs > 0.005) walkAnim += hs * 5.0;
        if (y < -4) dead = true;           // fell out of the world
        alive = !dead;
    }

    /** 2-3 sample points under the body: is the boss standing in coolant?
     *  Same cell convention as the Mob water check (feet cell = y + 0.3). */
    private boolean feetInWater(World w) {
        int fy = (int) Math.floor(y + 0.3);
        return w.getBlock((int) Math.floor(x), fy, (int) Math.floor(z)) == Blocks.WATER
                || w.getBlock((int) Math.floor(x + 0.55), fy, (int) Math.floor(z - 0.55)) == Blocks.WATER
                || w.getBlock((int) Math.floor(x - 0.55), fy, (int) Math.floor(z + 0.55)) == Blocks.WATER;
    }

    // ------------------------------------------------------------------ slam

    /** Charge impact: player damage is applied by MobManager (it owns the
     *  player), pillar damage + the renderer shockwave flags are ours. */
    private void slam(World w) {
        slammedThisTick = true;
        slamSeq++;
        damagePillars(w);
    }

    /** Slam damage to the grounded player (x1.3 in phase 2). */
    public int slamDamage() {
        return phase == Phase.PHASE_2 ? (int) Math.round(12 * 1.3) : 12;
    }

    /**
     * Structural counterplay: a slam within 6 blocks of stone-brick cover
     * knocks 1-2 pillar cells loose through the normal world edit path
     * (World.setBlock -> structural revalidation -> the pillar above cascades
     * through the existing StructuralSystem collapse queue).
     */
    private void damagePillars(World w) {
        int bx = (int) Math.floor(x), by = (int) Math.floor(y), bz = (int) Math.floor(z);
        java.util.ArrayList<int[]> candidates = new java.util.ArrayList<>();
        for (int dx = -6; dx <= 6; dx++)
            for (int dz = -6; dz <= 6; dz++)
                for (int dy = 0; dy <= 6; dy++) {
                    int id = w.getBlock(bx + dx, by + dy, bz + dz);
                    if (id == Blocks.STONE_BRICKS || id == Blocks.CRACKED_STONE_BRICKS)
                        candidates.add(new int[]{bx + dx, by + dy, bz + dz});
                }
        if (candidates.isEmpty()) return;
        int hits = 1 + (bossRng.nextInt(2) == 0 ? 1 : 0);   // 1-2 cells per slam
        for (int i = 0; i < hits && !candidates.isEmpty(); i++) {
            int pick = bossRng.nextInt(candidates.size());
            int[] c = candidates.remove(pick);
            w.setBlock(c[0], c[1], c[2], 0, true);
        }
    }

    /** Quenched cores do not bite: no counterattack while stunned (the
     *  water-cooling window is a true opening for the player). */
    @Override
    public int tryAttack(double plX, double plY, double plZ) {
        if (stunned) return 0;
        return super.tryAttack(plX, plY, plZ);
    }

    // ------------------------------------------------------------------ damage intake

    @Override
    public void hurt(double dmg, double fromX, double fromZ, double poiseDmg) {
        if (dead || hitCd > 0) return;
        if (stunned) dmg *= 1.5;             // thermal shock: quenched core, 1.5x taken
        else if (shuttersOpen) dmg *= 1.35;  // open vents: exposed thermal core
        super.hurt(dmg, fromX, fromZ, poiseDmg);
    }

    /**
     * Explicit core strike: melee landing while the shutters are open (phase
     * 2). The 1.35x multiplier rides the hurt() override because the shared
     * melee path (InputController) calls plain hurt() for every mob kind -
     * this entry point exists for callers that KNOW they hit the core.
     */
    public void hurtCore(double dmg, double fromX, double fromZ) {
        hurt(dmg, fromX, fromZ);
    }

    // ------------------------------------------------------------------ death loot

    /** Phase 5 loot: 4x ferric_billet + 4x cupric_billet + 1x archive_tablet. */
    public void dropLoot(EntityManager em) {
        if (lootDropped || !dead || em == null) return;
        lootDropped = true;
        int ferric = ItemRegistry.get().resolve("ferric_billet");
        int cupric = ItemRegistry.get().resolve("cupric_billet");
        int tablet = ItemRegistry.get().resolve("archive_tablet");
        em.spawnDrop(x, y + 1.4, z, ferric, 4);
        em.spawnDrop(x + 0.8, y + 1.4, z + 0.5, cupric, 4);
        em.spawnDrop(x - 0.8, y + 1.4, z - 0.5, tablet, 1);
    }

    // ------------------------------------------------------------------ pose + emissive (renderer contract)

    /**
     * Phase 6: the v1 boxmodel is authored 4 x 5.5 x 9 blocks; the render
     * pass scales him around his feet anchor so the visible body is
     * ~2.0 x 2.75 x 4.5 blocks (the Phase 5 silhouette). MobManager's
     * per-kind raycast box uses the same numbers.
     */
    public static final float RENDER_SCALE = 0.5f;

    // ---- Phase 6 keyframe animation state (clips bound at boot) ----
    /** Parsed valkor.json clips (name -> Clip). Bound once by Main/GLBootTest
     *  via {@link #bindModel}; null until then (static pose fallback). */
    private static Map<String, bf.gfx.DesignBridge.Clip> boundClips;
    /** Full bone-name set of the bound model (blend union - bones absent from
     *  the active clip relax back to neutral instead of freezing). */
    private static java.util.Set<String> boundBones = java.util.Set.of();

    /** The live blended pose map the renderer + socket queries read (float[6]
     *  {rx,ry,rz,tx,ty,tz} per bone). Persistent - zero per-frame GC. */
    public final Map<String, float[]> livePose = new HashMap<>();
    /** Scratch clip-evaluation maps (reused every frame). */
    private final Map<String, float[]> primaryPose = new HashMap<>();
    private final Map<String, float[]> overlayPose = new HashMap<>();
    private String activeClip = "";
    private float clipTime;

    /** Binds the parsed valkor.json model (called after designBridge.loadAll()). */
    public static void bindModel(bf.gfx.DesignBridge.Model model) {
        boundClips = model == null ? null : model.clips;
        boundBones = model == null ? java.util.Set.of() : model.bones.keySet();
    }

    /** Boot-gate query: is a parsed model bound (clips + bone set)? */
    public static boolean bindOk() { return boundClips != null && !boundClips.isEmpty(); }

    /**
     * Live pose per render frame, fully clip-driven with clean blending:
     *  - thermal stun    -> "thermal_stun"      (folded legs + drooped shutters)
     *  - telegraph       -> "slam_telegraph"     (non-loop, holds the crouch)
     *  - moving          -> "prowl_stride"      (advance scales with speed:
     *                                             3x while charging)
     *  - phase 2         -> "phase2_overdrive"  ADDITIVE overlay (open vent
     *                                             shutters + overdrive bob)
     * The blended result accumulates exponentially into {@link #livePose} so
     * every clip transition crossfades (k = 1 - e^(-12 dt)) - no snapping.
     */
    public Map<String, float[]> pose(float dt) {
        // ---- pick + advance the primary clip
        boolean moving = Math.abs(vx) + Math.abs(vz) > 0.02;
        String primary = stunned ? "thermal_stun"
                : actionState == TELEGRAPH ? "slam_telegraph"
                : moving || phase == Phase.PHASE_1 || phase == Phase.PHASE_2 ? "prowl_stride"
                : "prowl_stride";
        if (!primary.equals(activeClip)) { activeClip = primary; clipTime = 0f; }
        if (boundClips != null && !boundClips.isEmpty()) {
            bf.gfx.DesignBridge.Clip c = boundClips.get(activeClip);
            if (c != null) {
                float scale = activeClip.equals("prowl_stride")
                        ? (charging ? 3f : moving ? 1f : 0.3f)
                        : 1f;
                clipTime += dt * scale;
            }
        }
        // ---- evaluate primary + additive phase-2 overlay into scratch maps
        primaryPose.clear();
        overlayPose.clear();
        bf.gfx.DesignBridge.Clip pc = boundClips == null ? null : boundClips.get(activeClip);
        if (pc != null) bf.gfx.DesignBridge.evalClip(pc, clipTime, primaryPose);
        boolean overdrive = phase == Phase.PHASE_2 && !stunned && actionState != TELEGRAPH;
        if (overdrive) {
            bf.gfx.DesignBridge.Clip oc = boundClips.get("phase2_overdrive");
            if (oc != null) {
                bf.gfx.DesignBridge.evalClip(oc, clipTime, overlayPose);
                // additive: shutter flutter + torso bob layered over the stride
                for (Map.Entry<String, float[]> e : overlayPose.entrySet()) {
                    float[] base = primaryPose.get(e.getKey());
                    if (base == null) {
                        base = new float[6];
                        primaryPose.put(e.getKey(), base);
                    }
                    for (int i = 0; i < 6; i++) base[i] += e.getValue()[i];
                }
            }
        }
        // ---- exponential blend into the persistent live pose
        if (!boundBones.isEmpty()) {
            float k = 1f - (float) Math.exp(-dt * 12f);
            for (String bone : boundBones) {
                float[] tgt = primaryPose.get(bone);        // null = neutral rest
                float[] live = livePose.computeIfAbsent(bone, b -> new float[6]);
                for (int i = 0; i < 6; i++) {
                    float tv = tgt == null ? 0f : tgt[i];
                    live[i] += (tv - live[i]) * k;
                }
            }
        }
        return livePose;
    }

    /** Thermal core emissive multiplier (caps at 6 inside DesignBridge). */
    public float emisMult() {
        if (stunned) return 0.3f;              // quenched: thermal shock
        if (telegraph) return 1.1f;            // wind-up flare behind the shutters
        if (phase == Phase.PHASE_2) return 2.6f; // overdrive
        return 0.45f;                          // dim idle core behind closed shutters
    }
}
