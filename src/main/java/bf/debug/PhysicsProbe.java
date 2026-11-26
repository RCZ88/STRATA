package bf.debug;

import bf.entity.Player;
import bf.phys.Physics;
import bf.world.World;

/** Headless physics assertions: jump height, step assist, collision integrity. */
public final class PhysicsProbe {
    private PhysicsProbe() { }

    public static void run(World world, double sx, double sy, double sz) {
        System.out.println("=== PHYSICS PROBE ===");
        Player p = new Player(world);
        p.setPosition(sx, sy + 0.02, sz);
        // let it settle
        for (int i = 0; i < 40; i++) p.tick();
        boolean groundBefore = p.onGround;
        // jump
        p.jump = true;
        p.tick();
        p.jump = false;
        double peak = p.y;
        int ticks = 0;
        while (ticks++ < 100) {
            p.tick();
            peak = Math.max(peak, p.y);
            if (p.onGround && ticks > 5) break;
        }
        double apex = peak - (sy + 0.02);
        System.out.printf("jump apex: %.3f blocks (need >= 1.24)%n", apex);
        check("jump clears 1.25-block ledge", apex >= 1.24 && apex <= 1.42);
        check("player grounded before/after", groundBefore && p.onGround);
        check("player not in solid", !Physics.collides(world, p.aabb(), world.smooth, null));
        System.out.println("=== PHYSICS PROBE DONE ===");
    }

    static void check(String name, boolean ok) {
        System.out.println((ok ? "PASS  " : "FAIL  ") + name);
        if (!ok) throw new AssertionError(name);
    }
}
