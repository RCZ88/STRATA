package bf.debug;

import bf.gfx.DesignBridge;

/**
 * v5.7 QA probe: verify the two NEW boss rigs (valkor_boss, bramble_sentinel)
 * load + bind through the exact runtime path (DesignBridge.model + BoxmodelMob
 * binding tables), and print bone/clip counts.
 */
public final class RigBindProbe {
   public static void main(String[] args) throws Exception {
      bf.game.BlockRegistry.load();
      DesignBridge db = new DesignBridge();
      db.loadAll();
      int fail = 0;
      String[] keys = {
         "valkor_boss", "bramble_sentinel", "ophir_abyssal_leviathan",
         "solis_zero_broken_relay", "iron_colossus", "valkor_iron_colossus",
         "moss_stalker", "tree_sluice_cedar_s", "npc_relay_surveyor",
         "crusher_juggernaut", "wpn_rim_caster_mk4a_claw"
      };
      for (String k : keys) {
         DesignBridge.Model m = db.model(k);
         if (m == null) {
            System.out.println("FAIL  " + k + " -> not loaded by DesignBridge");
            fail++;
            continue;
         }
         bf.entity.BoxmodelMob.bindModel(m);
         boolean bound = bf.entity.BoxmodelMob.bindOk(k);
         // wpn_* and static props carry no animation clips by design
         boolean clips = bf.entity.BoxmodelMob.clipsBound(k) || k.startsWith("wpn_");
         System.out.println(
            (bound && clips ? "PASS " : "FAIL ")
            + k + " bones=" + m.bones.size() + " clips=" + m.clips.size()
            + " bound=" + bound);
         if (!bound || !clips)
            fail++;
      }
      System.out.println(fail == 0 ? "=== RIG BIND PROBE: ALL OK ===" : "=== RIG BIND PROBE: " + fail + " FAILURES ===");
      System.exit(fail == 0 ? 0 : 1);
   }
}
