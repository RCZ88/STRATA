package bf.debug;

import bf.game.Blocks;
import bf.ui.CommandDispatcher;
import bf.ui.Console;
import bf.world.ChunkManager;
import bf.entity.MobManager;
import bf.entity.Player;
import bf.world.World;

/** R20.2 bisect: replicate HeadlessTest g4.5 (tp landmark) verbosely. */
public final class TpLandmarkProbe {
   public static void main(String[] args) {
      try {
         bf.game.BlockRegistry.load();
         bf.game.ItemRegistry.load();
         bf.gfx.DesignBridge dbProbe = new bf.gfx.DesignBridge();
         dbProbe.loadAll();
         World w = new World(1337L);
         // generate 3x3 like the test
         java.lang.reflect.Method gen = HeadlessTest.class.getDeclaredMethod("generate",
             World.class, int.class, int.class, int.class, int.class, boolean.class);
         gen.setAccessible(true);
         gen.invoke(null, w, 0, 0, 3, 3, true);
         Player p = new Player(w);
         p.x = 8.0; p.z = 8.0;
         for (int y = 120; y >= 8; y--) {
            if (w.getBlock(8, y, 8) > 0) { p.y = y + 1.02; break; }
         }
         Console con = new Console();
         ChunkManager cm = new ChunkManager(w, 2);
         MobManager mm = new MobManager(1337L);
         CommandDispatcher cd = new CommandDispatcher(new bf.game.GameState(), w, p, null, cm, mm, con,
             new CommandDispatcher.Host() {
                public void regenerate(long s) {}
                public void loadFromSave() {}
                public int saveNow() { return 0; }
                public void setVsync(boolean v) {}
                public void setGpuPref(bf.gfx.GpuPrefs.Pref p) {}
             });
         con.exec = s -> cd.dispatch(s);
         long before = w.gen.landmarks.stampCount();
         con.setText("/tp landmark hydro_substation");
         con.submit();
         System.out.println("[probe] console lines:");
         for (String line : con.messages) {
            System.out.println("   | " + line);
         }
         System.out.println("[probe] stamps before=" + before + " after=" + w.gen.landmarks.stampCount());
         System.out.println("[probe] player now at " + p.x + "," + p.y + "," + p.z);
      } catch (Throwable t) {
         t.printStackTrace();
      }
      System.exit(0);
   }
}
