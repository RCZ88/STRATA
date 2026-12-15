import bf.Main;
import bf.game.BlockRegistry;
import bf.entity.Mob;
import bf.entity.MobManager;
import bf.entity.Player;
import bf.game.GameState;
import bf.world.Chunk;
import bf.world.ElectricalSystem;
import bf.world.World;

import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Map;

/**
 * ROUND 5C battery: the recurring turretTick NullPointerException.
 *
 * Observed error (user runtime log, repeated every frame):
 *   [frame-crash] java.lang.NullPointerException: Cannot read field "dead"
 *       because "var0" is null
 *       at bf.Main.lambda$turretTick$20(Main.java:2080)
 *       at java.base/java.util.Collection.removeIf(Collection.java:583)
 *       at bf.Main.turretTick(Main.java:2080)
 *
 * Root cause under test: Main.turretTick's target-loss branch stored a NULL
 * value into the static turretTarget map (turretTarget.put(key, null) when no
 * hostile is in range anymore), and the very next frame's dead-target cleanup
 * turretTarget.values().removeIf(var0 -> var0.dead) dereferenced that null.
 *
 * This battery drives the REAL Main.turretTick (reflection) against a REAL
 * powered turret circuit (the HeadlessTest g3.4 grid pattern: transformer -> 
 * conduit chain -> turret block 227) with real MobManager/Mob/GameState:
 *
 *   T1  lock acquisition still works (valid behavior preserved)
 *   T2  CRITICAL: losing the target (alive removal from the mob list - the
 *       peaceful-purge / walk-away precondition) stores NO null value
 *   T3  CRITICAL: repeated turretTick calls after target loss throw no NPE
 *       (this is the user's repeated frame-crash)
 *   T4  CRITICAL: boundary policy - a pre-existing null entry (legacy/corrupt
 *       state) plus a dead entry plus a live entry clean up without crashing
 *   T5  re-lock after target loss still works
 *   T6  dead-target cleanup unchanged (death path)
 *   T7  200 mixed-scenario ticks throw no NPE, map stays null-free
 *
 * Expected on OLD (pre-fix) classes: T1 passes, T2/T3/T4/T5/T6/T7 FAIL.
 * Expected on NEW (fixed) classes: all pass.
 *
 * The fire branch (needs renderer.particles) is suppressed by seeding
 * turretFireCd with a huge cooldown; the lock/cleanup logic under test is
 * unaffected by that.
 */
public final class TurretCrashBattery {

   static int pass = 0, fail = 0;
   static String lastInvokeError = null;

   static void check(String name, boolean ok, String detail) {
      System.out.println((ok ? "PASS  " : "FAIL  ") + name + (detail == null || detail.isEmpty() ? "" : "  [" + detail + "]"));
      if (ok) pass++; else fail++;
   }

   /** Invoke Main.turretTick; capture any throwable instead of propagating it. */
   static boolean safeTick(Method tick) {
      lastInvokeError = null;
      try {
         tick.invoke(null);
         return true;
      } catch (InvocationTargetException e) {
         lastInvokeError = String.valueOf(e.getCause());
         return false;
      } catch (Throwable t) {
         lastInvokeError = String.valueOf(t);
         return false;
      }
   }

   @SuppressWarnings("unchecked")
   public static void main(String[] args) throws Exception {
      System.out.println("== ROUND 5C TURRET-TICK CRASH BATTERY ==");
      System.out.println("user.dir = " + System.getProperty("user.dir"));

      // ---- reflection handles onto Main's private statics (no source changes) ----
      Field fWorld = Main.class.getDeclaredField("world");
      Field fPlayer = Main.class.getDeclaredField("player");
      Field fMobs = Main.class.getDeclaredField("mobs");
      Field fState = Main.class.getDeclaredField("state");
      Field fTarget = Main.class.getDeclaredField("turretTarget");
      Field fCd = Main.class.getDeclaredField("turretFireCd");
      Field fHeat = Main.class.getDeclaredField("turretHeat");
      for (Field f : new Field[]{fWorld, fPlayer, fMobs, fState, fTarget, fCd, fHeat}) f.setAccessible(true);
      Method tick = Main.class.getDeclaredMethod("turretTick");
      tick.setAccessible(true);

      // ---- real powered-turret world (HeadlessTest g3.4 circuit pattern) ----
      BlockRegistry.load();                                     // block defs required by worldgen
      World w = new World(1337L);
      for (int cx = 0; cx < 3; cx++) {
         for (int cz = 0; cz < 3; cz++) {
            Chunk c = new Chunk(cx, cz);
            w.gen.generateTerrain(c);
            w.map.put(Chunk.key(cx, cz), c);
         }
      }
      w.electrical.loadDefs();
      check("setup: camp transformer resolves as a grid source",
         w.electrical.campTransformerId > 0, "campTransformerId=" + w.electrical.campTransformerId);
      for (int y = 78; y < 80; y++) w.setBlock(8, y, 8, 91, false);
      w.setBlock(8, 80, 9, w.electrical.campTransformerId, false);
      w.setBlock(8, 81, 9, 189, false);
      w.setBlock(8, 82, 9, 189, false);
      w.setBlock(8, 82, 8, 227, false);                       // the turret
      w.electrical.enqueueSeed(8, 80, 9);
      w.electrical.tick();

      long turretKey = ElectricalSystem.key(8, 82, 8);
      float turretPower = w.powerAt(8, 82, 8);
      check("setup: turret cell (8,82,8) energized (power > 0.05 so turretTick arms it)",
         turretPower > 0.05F, "power=" + turretPower);
      boolean visible = false;
      for (int[] cell : w.electrical.visibleMachines(11.5, 11.5, 48.0)) {
         if (cell[0] == 8 && cell[1] == 82 && cell[2] == 8) visible = true;
      }
      check("setup: turret cell is returned by visibleMachines from the player position",
         visible, "knownCells=" + w.electrical.knownCells.size());

      // ---- install the real Main statics ----
      Player p = new Player(w);
      p.x = 11.5;
      p.y = 84.0;
      p.z = 11.5;
      MobManager mm = new MobManager(1337L);
      GameState gs = new GameState();                         // silent AudioBus backend - headless safe
      gs.audio.register("turret_lock", "turret_lock");
      gs.audio.register("turret_fire", "turret_fire");
      fWorld.set(null, w);
      fPlayer.set(null, p);
      fMobs.set(null, mm);
      fState.set(null, gs);

      Map<Long, Mob> target = (Map<Long, Mob>) fTarget.get(null);
      Map<Long, Integer> cd = (Map<Long, Integer>) fCd.get(null);
      Map<Long, Integer> heat = (Map<Long, Integer>) fHeat.get(null);
      target.clear();
      cd.clear();
      heat.clear();
      cd.put(turretKey, 1_000_000);                           // suppress the fire branch (renderer not installed)

      Mob husk = new Mob(Mob.Kind.HUSK, 10.0, 84.0, 10.0);
      check("setup: HUSK is a live hostile (lockable)", husk.hostile() && !husk.dead, "");

      System.out.println();
      System.out.println("== T1: LOCK ACQUISITION (valid behavior must be preserved) ==");
      mm.mobs.add(husk);
      boolean t1ok = safeTick(tick);
      check("T1 turretTick runs without throwing", t1ok, lastInvokeError);
      check("T1 lock: turretTarget[turretKey] is the hostile (lock acquired)",
         target.get(turretKey) == husk, "map=" + target);
      check("T1 lock: TARGET LOCKED toast fired",
         gs.toast != null && gs.toast.contains("TARGET LOCKED"), "toast='" + gs.toast + "'");

      System.out.println();
      System.out.println("== T2: ROOT CAUSE - TARGET LOST WHILE ALIVE (removed from the mob list) ==");
      System.out.println("     (the peaceful-difficulty purge / walk-away precondition: previous");
      System.out.println("      lock still in the map, no hostile in range anymore)");
      mm.mobs.remove(husk);                                    // alive removal - no dead flag set
      boolean t2ok = safeTick(tick);
      check("T2 turretTick runs without throwing", t2ok, lastInvokeError);
      check("T2 CRITICAL: target loss stores NO null value (old code did put(key,null) here)",
         !target.containsValue(null), "map=" + target);
      check("T2 CRITICAL: lock entry dropped entirely (no dangling key)",
         !target.containsKey(turretKey), "map=" + target);

      System.out.println();
      System.out.println("== T3: REPEATED TICKS AFTER TARGET LOSS (the user's repeated frame-crash) ==");
      boolean npe = false;
      String npeMsg = "";
      int repeats = 50;
      for (int i = 0; i < repeats && !npe; i++) {
         if (!safeTick(tick)) {
            npe = true;
            npeMsg = lastInvokeError;
         }
      }
      check("T3 CRITICAL: " + repeats + " repeated turretTick calls after target loss throw no NPE",
         !npe, npeMsg);
      check("T3 map still contains no null values", !target.containsValue(null), "map=" + target);

      System.out.println();
      System.out.println("== T4: BOUNDARY POLICY - legacy/corrupt null + dead + live in one pass ==");
      Mob liveMob = new Mob(Mob.Kind.HUSK, 10.0, 84.0, 10.0);
      Mob deadMob = new Mob(Mob.Kind.HUSK, 10.0, 84.0, 10.0);
      deadMob.dead = true;
      long kLive = turretKey + 1, kDead = turretKey + 2, kNull = turretKey + 3;
      target.put(kLive, liveMob);
      target.put(kDead, deadMob);
      target.put(kNull, null);                                 // simulates pre-fix legacy/corrupt state
      boolean t4ok = safeTick(tick);
      check("T4 CRITICAL: null + dead + live mix throws no NPE", t4ok, lastInvokeError);
      check("T4 null entry removed (a null value means 'no lock' - meaningless state)",
         !target.containsKey(kNull), "map=" + target);
      check("T4 dead entry removed (valid dead cleanup preserved)",
         !target.containsKey(kDead), "map=" + target);
      check("T4 live entry kept", target.get(kLive) == liveMob, "map=" + target);
      target.clear();
      mm.mobs.clear();

      System.out.println();
      System.out.println("== T5: RE-LOCK AFTER TARGET LOSS (behavior preservation) ==");
      Mob husk2 = new Mob(Mob.Kind.HUSK, 10.0, 84.0, 10.0);
      mm.mobs.add(husk2);
      boolean t5ok = safeTick(tick);
      check("T5 turret re-locks a new hostile after losing the old one",
         t5ok && target.get(turretKey) == husk2,
         t5ok ? "map=" + target : lastInvokeError);

      System.out.println();
      System.out.println("== T6: DEAD-TARGET CLEANUP UNCHANGED (death path) ==");
      husk2.dead = true;                                       // normal death, not removal
      boolean t6ok = safeTick(tick);
      check("T6 dead target cleaned by the removeIf (entry gone, no null stored)",
         t6ok && !target.containsKey(turretKey) && !target.containsValue(null),
         t6ok ? "map=" + target : lastInvokeError);

      System.out.println();
      System.out.println("== T7: 200 MIXED-SCENARIO TICKS (lock/loss/death cycles) ==");
      npe = false;
      npeMsg = "";
      for (int i = 0; i < 200 && !npe; i++) {
         if (i % 40 == 0) {
            mm.mobs.clear();                                   // target lost (alive removal)
         }
         if (i % 40 == 20) {
            Mob m = new Mob(Mob.Kind.HUSK, 10.0, 84.0, 10.0);
            if (i % 80 == 60) m.dead = true;                   // sometimes already dead on arrival
            mm.mobs.add(m);
         }
         if (!safeTick(tick)) {
            npe = true;
            npeMsg = lastInvokeError + " (i=" + i + ")";
         }
      }
      check("T7 200 mixed-scenario ticks throw no NPE", !npe, npeMsg);
      check("T7 final map has no null values", !target.containsValue(null), "map=" + target);

      System.out.println();
      System.out.println("== TURRET CRASH BATTERY: " + pass + " passed, " + fail + " failed ==");
      System.exit(fail == 0 ? 0 : 1);
   }
}
