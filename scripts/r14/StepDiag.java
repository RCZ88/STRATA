import bf.entity.Player;
import bf.world.World;

/** R14 physics diagnostic: step-assist on a 1-block ledge. */
public class StepDiag {
    public static void main(String[] a) throws Exception {
        World w = new World(1337L);
        try {
            var m = bf.debug.HeadlessTest.class.getDeclaredMethod("generate",
                bf.world.World.class, int.class, int.class, int.class, int.class, boolean.class);
            m.setAccessible(true);
            m.invoke(null, w, -2, -2, 4, 4, false);
        } catch (Exception e) {
            System.out.println("gen failed: " + e);
        }
        // build the pad AFTER generation (setBlock needs existing chunks)
        for (int x = -4; x <= 4; x++) {
            for (int z = -4; z <= 14; z++) {
                w.setBlock(x, 59, z, 1, false);
                for (int y = 60; y < 64; y++) w.setBlock(x, y, z, 0, false);
            }
        }
        Player p = new Player(w);
        p.stepAssist = true;
        p.x = 0; p.z = 0; p.y = 60.02;
        for (int i = 0; i < 20; i++) p.tick();
        System.out.printf("settled y=%.3f onGround=%s%n", p.y, p.onGround);
        // the ledge: z = 6..9, one block tall on the pad
        for (int x = -3; x <= 3; x++) {
            for (int z = 6; z <= 9; z++) w.setBlock(x, 60, z, 1, false);
        }
        p.forward = true;
        p.yaw = 90.0F;
        for (int i = 0; i < 40; i++) {
            p.tick();
            if (i < 20 || i % 5 == 0) {
                System.out.printf("t=%2d y=%.3f z=%.3f vy=%.3f vz=%.3f ground=%s collides=%s%n",
                    i, p.y, p.z, p.vy, p.vz, p.onGround,
                    bf.phys.Physics.collides(w, p.aabb(), false, null));
        }
        }
        p.forward = false;
        System.out.printf("final: assist y=%.3f z=%.3f%n", p.y, p.z);
        // no assist
        for (int x = -3; x <= 3; x++) {
            for (int z = 6; z <= 9; z++) w.setBlock(x, 60, z, 1, false);
        }
        Player p2 = new Player(w);
        p2.stepAssist = false;
        p2.x = 0; p2.z = 0; p2.y = 60.02;
        for (int i = 0; i < 10; i++) p2.tick();
        p2.forward = true;
        p2.yaw = 90.0F;
        for (int i = 0; i < 40; i++) p2.tick();
        p2.forward = false;
        System.out.printf("final: no-assist y=%.3f z=%.3f%n", p2.y, p2.z);
    }
}
