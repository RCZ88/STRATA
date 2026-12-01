package bf.entity;

import bf.phys.Aabb;
import bf.world.World;

import java.util.function.BiConsumer;

/**
 * G3.4: the raider camp sentry turret's bolt - a real Projectile subclass
 * (the base class existed since Phase 2B with zero shooters). Straight
 * ballistics; when it crosses the player's hitbox the wired callback applies
 * the damage (routed through the same MobManager/Player damage layer), so the
 * camp's defense circuit is LIVE: a powered transformer + intact conduit =
 * armed turret; cut either and the turret goes dark and silent.
 */
public final class SentryBolt extends Projectile {

    /** Player hit callback: (damage, cause). Wired by Main (survival path). */
    public BiConsumer<Integer, String> onPlayerHit;
    /** Sparks/tracer hook for the renderer/audio (optional). */
    public Runnable onImpact;

    private final Player target;
    private final int damage;
    private final String cause;

    public SentryBolt(double x, double y, double z, double vx, double vy, double vz,
                      Player target, int damage, String cause) {
        super(x, y, z, vx, vy, vz);
        this.target = target;
        this.damage = damage;
        this.cause = cause;
        this.life = 60;   // ~3 s of flight
        this.owner = null;
    }

    @Override
    protected World world() {
        return target != null ? target.world() : null;
    }

    /** Public passthrough so headless tests can drive the hit check. */
    public void hitTickForTest() { hitTick(); }

    @Override
    protected void hitTick() {
        if (target == null || onPlayerHit == null) return;
        Aabb bolt = aabb();
        Aabb body = target.aabb();
        if (bolt.intersects(body)) {
            onPlayerHit.accept(damage, cause);
            alive = false;
            if (onImpact != null) onImpact.run();
        }
    }

    @Override
    protected void hitBlock(int bx, int by, int bz) {
        if (onImpact != null) onImpact.run();
    }
}
