package bf.entity;

import bf.phys.Aabb;

/**
 * STRATA Phase 2B: minimal entity base. Position, previous position (for
 * render interpolation), velocity, ground contact and the alive flag.
 * Player, Mob, ItemEntity and Projectile all share this; each subclass keeps
 * its own tick() behaviour.
 */
public abstract class Entity {
    public double x, y, z;
    public double px, py, pz;       // previous tick position (render alpha)
    public double vx, vy, vz;
    public boolean onGround;
    public boolean alive = true;
    public long age;                // ticks

    /** One 20-TPS step. */
    public abstract void tick();

    /** Collision box in world space. */
    public abstract Aabb aabb();

    /** Center height used for magnet/pickup/interaction math. */
    public double midY() { return y + 0.5; }
}
