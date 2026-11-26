package bf.entity;

import bf.phys.Aabb;
import bf.phys.Physics;
import bf.world.World;

/**
 * STRATA Phase 2B: minimal projectile base, ready for Phase 5 ranged attacks
 * and turret emplacements. Straight ballistics + gravity + world collision +
 * lifetime; subclasses override hitEntity()/hitBlock() to add gameplay.
 */
public abstract class Projectile extends Entity {
    public double life = 200;      // ticks
    public Entity owner;           // who fired it (friendly-fire decisions)

    public Projectile(double x, double y, double z, double vx, double vy, double vz) {
        this.x = px = x;
        this.y = py = y;
        this.z = pz = z;
        this.vx = vx; this.vy = vy; this.vz = vz;
    }

    @Override
    public Aabb aabb() {
        return new Aabb(x - 0.08, y - 0.08, z - 0.08, x + 0.08, y + 0.08, z + 0.08);
    }

    @Override
    public void tick() {
        age++;
        px = x; py = y; pz = z;
        if (--life <= 0) { alive = false; return; }
        vy = Math.max(vy - Physics.GRAVITY, -0.6);

        World w = world();
        Physics.MoveResult r = Physics.move(w, aabb(), vx, vy, vz, false, false);
        x = r.x; y = r.y; z = r.z;
        if (r.hitX || r.hitZ || r.hitY) {
            hitBlock((int) Math.floor(x), (int) Math.floor(y), (int) Math.floor(z));
            alive = false;
            return;
        }
        hitTick();
    }

    /** The world the projectile flies in (EntityManager injects it). */
    protected abstract World world();

    /** Called every tick while flying (subclass: entity proximity checks). */
    protected void hitTick() { }

    /** Called once when the projectile strikes a block. */
    protected void hitBlock(int bx, int by, int bz) { }
}
