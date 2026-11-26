package bf.entity;

import bf.game.Blocks;
import bf.phys.Aabb;
import bf.phys.Physics;
import bf.world.World;

/** 20 TPS. Velocity in blocks/tick. Coyote time + jump buffering + flight that survives takeoff. */
public final class Player {
    private final World world;
    public double x, y, z, px, py, pz, vx, vy, vz;
    public float yaw, pitch;
    public boolean onGround, flying, stepAssist = true;
    public boolean forward, back, left, right, jump, sneak, sprint;
    public double swing;
    public float bob;
    public int diagBoxes;
    public String diagUnder = "-";
    public double breakProgress;
    public int breakX, breakY, breakZ;
    public boolean breaking;

    public boolean traceOn;
    public int traceTicks;
    private int coyote, jumpBuffer;
    private boolean jumpPrev;
    private long tickNo;

    private static final int COYOTE = 6, JUMP_BUF = 6;

    public Player(World world) { this.world = world; }

    public void setPosition(double x, double y, double z) {
        this.x = px = x; this.y = py = y; this.z = pz = z; vx = vy = vz = 0;
    }

    public Aabb aabb() { return new Aabb(x - 0.3, y, z - 0.3, x + 0.3, y + 1.8, z + 0.3); }
    public double eyeH() { return sneak && !flying ? 1.5 : 1.62; }
    public boolean sprinting() { return sprint && forward && !sneak; }

    public boolean inWater() {
        int bx = (int) Math.floor(x), bz = (int) Math.floor(z);
        return world.getBlock(bx, (int) Math.floor(y + 0.2), bz) == Blocks.WATER
                || world.getBlock(bx, (int) Math.floor(y + 1.0), bz) == Blocks.WATER;
    }

    public boolean headUnder() {
        return world.getBlock((int) Math.floor(x), (int) Math.floor(y + eyeH()), (int) Math.floor(z)) == Blocks.WATER;
    }

    public void tick() {
        px = x; py = y; pz = z;
        tickNo++;
        double sy = Math.sin(yaw), cy = Math.cos(yaw);
        double wx = 0, wz = 0;
        if (forward) { wx += sy; wz -= cy; }
        if (back)    { wx -= sy; wz += cy; }
        if (left)    { wx -= cy; wz -= sy; }
        if (right)   { wx += cy; wz += sy; }
        double len = Math.hypot(wx, wz);
        if (len > 0) { wx /= len; wz /= len; }

        boolean water = inWater();
        boolean spr = sprinting();
        boolean ogIn = onGround;

        if (onGround) coyote = COYOTE; else if (coyote > 0) coyote--;
        if (jump && !jumpPrev) jumpBuffer = JUMP_BUF; else if (jumpBuffer > 0) jumpBuffer--;
        jumpPrev = jump;

        double speed = flying ? (sprint ? 21.8 : 10.9) : sneak ? 1.3 : spr ? 5.612 : 4.317;
        if (water && !flying) speed *= 0.55;
        double sp = speed / 20.0;

        if (flying) {
            vx += (wx * sp - vx) * 0.5;
            vz += (wz * sp - vz) * 0.5;
            vy += (((jump ? 1 : 0) - (sneak ? 1 : 0)) * sp - vy) * 0.5;
        } else {
            double acc = onGround ? 0.5 : (water ? 0.25 : 0.12);
            vx += (wx * sp - vx) * acc;
            vz += (wz * sp - vz) * acc;
            if (water) {
                vy = vy * 0.82 + (jump ? 0.045 : (sneak ? -0.05 : -0.012));
                if (jump && onGround) vy = 0.30;
            } else {
                boolean canJump = onGround || coyote > 0;
                if ((jump || jumpBuffer > 0) && canJump) {
                    vy = 0.52; coyote = 0; jumpBuffer = 0;
                    if (traceOn) System.out.println("  >> JUMP FIRED");
                    if (spr) { vx += wx * 0.2; vz += wz * 0.2; }
                }
                vy -= 0.08; vy *= 0.98;
                if (vy < -3.92) vy = -3.92;
            }
        }
        double vyIn = vy;

        Physics.Result r = Physics.move(world, aabb(), vx, vy, vz, stepAssist && !flying && !sneak);
        x = r.x; y = r.y; z = r.z;
        vx = r.vx; vy = r.vy; vz = r.vz;
        onGround = r.grounded;

        if (water && jump && (r.hitX || r.hitZ)) vy = Math.max(vy, 0.20);
        // only cancel flight when actually descending onto ground
        if (flying && onGround && vyIn < -0.001 && !jump) flying = false;
        if (y < -64) { y = Physics.rescueY(world, x, z, 120); vy = 0; }

        bob += (float) Math.hypot(x - px, z - pz) * 2.2f;
        if (swing > 0) swing = Math.max(0, swing - 0.14);

        int ux = (int) Math.floor(x), uy = (int) Math.floor(y - 0.05), uz = (int) Math.floor(z);
        int under = world.getBlock(ux, uy, uz);
        diagUnder = under == -1 ? "UNLOADED" : Blocks.label(under) + "#" + under
                + (Blocks.solid(under) ? " solid" : " NON-SOLID");
        diagBoxes = (int) Math.ceil(Math.max(Math.abs(vx), Math.max(Math.abs(vy), Math.abs(vz))) / 0.2);

        if (traceOn && traceTicks < 80) {
            traceTicks++;
            System.out.printf("[t%4d] J%d F%d S%d W%d | ogIn=%d vyIn=%+.4f | dep=%+.4f hitY=%d | "
                            + "y=%.4f vyOut=%+.4f ogOut=%d fly=%d coy=%d buf=%d%n",
                    tickNo, jump ? 1 : 0, forward ? 1 : 0, sneak ? 1 : 0, water ? 1 : 0,
                    ogIn ? 1 : 0, vyIn, r.depDelta, r.hitY ? 1 : 0,
                    y, vy, onGround ? 1 : 0, flying ? 1 : 0, coyote, jumpBuffer);
        }
    }

    public void startSwing() { swing = 1.0; }

    public boolean advanceMining(int tx, int ty, int tz, int id, boolean creative) {
        if (!breaking || tx != breakX || ty != breakY || tz != breakZ) {
            breakX = tx; breakY = ty; breakZ = tz; breakProgress = 0; breaking = true;
        }
        double h = Blocks.hardness(id);
        if (h < 0) { breakProgress = 0; return false; }
        breakProgress += creative ? 0.34 : 1.0 / Math.max(1.0, h * 30.0);
        if (breakProgress >= 1.0) { breakProgress = 0; breaking = false; return true; }
        return false;
    }

    public void cancelMining() { breaking = false; breakProgress = 0; }
}