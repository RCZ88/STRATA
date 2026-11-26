package bf.debug;

import bf.game.Blocks;
import bf.phys.Aabb;
import bf.phys.Physics;
import bf.world.World;

public final class PhysicsProbe {
    public static void run(World w, double x, double y, double z) {
        System.out.println("=== PHYSICS PROBE ===");
        int bx = (int) Math.floor(x), bz = (int) Math.floor(z);
        System.out.println("column x=" + bx + " z=" + bz + "  spawnY=" + y);
        for (int yy = (int) Math.floor(y) + 2; yy >= (int) Math.floor(y) - 6; yy--) {
            int id = w.getBlock(bx, yy, bz);
            System.out.printf("  y=%3d id=%3d %-18s solid=%s%n", yy, id,
                    id == -1 ? "UNLOADED" : Blocks.label(id), Blocks.solid(id));
        }
        Aabb box = new Aabb(x - 0.3, y, z - 0.3, x + 0.3, y + 1.8, z + 0.3);
        double vy = 0;
        boolean landed = false;
        for (int t = 1; t <= 80; t++) {
            vy -= 0.08; vy *= 0.98;
            if (vy < -3.92) vy = -3.92;
            Physics.Result r = Physics.move(w, box, 0, vy, 0, false);
            box = new Aabb(r.x - 0.3, r.y, r.z - 0.3, r.x + 0.3, r.y + 1.8, r.z + 0.3);
            vy = r.vy;
            if (t <= 10 || t % 10 == 0)
                System.out.printf("  tick %2d y=%9.4f vy=%8.4f grounded=%s rescued=%s%n",
                        t, r.y, vy, r.grounded, r.rescued);
            if (r.grounded) { System.out.println("  LANDED tick " + t + " at y=" + r.y); landed = true; break; }
            if (r.y < -20) { System.out.println("  *** FELL OUT OF WORLD ***"); break; }
        }
        if (!landed) System.out.println("  *** NEVER GROUNDED ***");
        System.out.println("  supportTop at rest = " + Physics.supportTop(w, box));
        System.out.println("=====================");
    }
    private PhysicsProbe() {}
}