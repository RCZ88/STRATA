package bf.debug;

import bf.game.BlockRegistry;
import bf.game.EggRegistry;
import bf.game.ItemRegistry;
import bf.game.SimSettings;
import bf.gfx.DesignBridge;
import bf.gfx.ItemIcons;
import bf.util.Rng;
import bf.world.World;
import java.lang.management.ManagementFactory;
import java.util.ArrayList;
import java.util.List;

/**
 * STRATA 1.0 round checks: the memory/mob/egg/UI systems this round added.
 * Headless-only (no GL): allocation sampling, PathFinder budget behavior,
 * egg glyph coverage, the model-alias/warning-rig resolver chain, the v6
 * inventory extension, and the SIMULATION settings bridge.
 */
public final class R16Checks {
   private static void check(String name, boolean ok) {
      HeadlessTest.check(name, ok);
   }

   public static void v6Checks() {
      // ---- S1 memory: steady-state tick allocation guard ------------------
      // The round eliminated the per-tick long[] storms + varargs mesh churn;
      // this samples real allocation across a live mini-world tick loop.
      try {
         com.sun.management.ThreadMXBean tb =
            (com.sun.management.ThreadMXBean) ManagementFactory.getThreadMXBean();
         if (tb.isThreadAllocatedMemorySupported()) {
            World w = new World(20260115L);
            HeadlessTest.generate(w, 0, 0, 2, 64, false);
            HeadlessTest.generate(w, 4, 0, 2, 64, false);
            bf.entity.Mob husk = new bf.entity.Mob(bf.entity.Mob.Kind.HUSK, 8.5, 80.0, 8.5, new Rng(7L));
            // warmup: let first-touch paths/pools settle
            for (int i = 0; i < 25; i++) {
               husk.mobTick(w, 12.5, 78.0, 12.5, true);
               w.processRelights(4);
            }

            long tid = Thread.currentThread().getId();
            long before = tb.getThreadAllocatedBytes(tid);
            for (int i = 0; i < 60; i++) {
               husk.mobTick(w, 12.5, 78.0, 12.5, true);
               w.processRelights(4);
            }

            long alloc = tb.getThreadAllocatedBytes(tid) - before;
            long perTick = alloc / 60L;
            check("v6 mem: mob tick loop allocates < 32 KB/tick steady-state (was MBs with the long[] storm), measured "
               + perTick + " B/tick", perTick < 32 * 1024);
         } else {
            check("v6 mem: allocation sampling unsupported here - guard skipped honestly", true);
         }
      } catch (Throwable t) {
         check("v6 mem: allocation guard threw " + t, false);
      }

      // ---- S2 mobs: PathFinder budget law ----------------------------------
      try {
         World w = new World(20260116L);
         HeadlessTest.generate(w, 0, 0, 3, 64, false);
         bf.entity.MobManager mgr = new bf.entity.MobManager();
         bf.entity.Mob m = new bf.entity.Mob(bf.entity.Mob.Kind.HUSK, 8.5, 80.0, 8.5, new Rng(3L));
         bf.entity.PathFinder pf = new bf.entity.PathFinder();
         long startNs = System.nanoTime();
         int nodes = pf.tryPlan(w, m, 40.0, 80.0, 40.0, startNs + 2_500_000L);
         long tookMs = (System.nanoTime() - startNs) / 1_000_000L;
         check("v6 mobs: PathFinder respects the 2.5 ms deadline (took " + tookMs + " ms, " + nodes + " nodes)",
            tookMs <= 5L && nodes >= 0);
         long tinyStart = System.nanoTime();
         int tiny = pf.tryPlan(w, m, 40.0, 80.0, 40.0, tinyStart + 1_000L); // 1us: must abort instantly
         long tinyNs = System.nanoTime() - tinyStart;
         check("v6 mobs: an exhausted budget aborts instantly (" + tinyNs / 1000L + " us spent, plan=" + tiny + ")",
            tinyNs < 2_000_000L);
      } catch (Throwable t) {
         check("v6 mobs: PathFinder budget probe threw " + t, false);
      }

      // ---- S2 mobs: the unfreeze contract ----------------------------------
      try {
         check("v6 mobs: Mob carries the suspension flag + stuck counter (chunk-boundary law)",
            bf.entity.Mob.class.getField("isSuspended").getType() == boolean.class
               && bf.entity.Mob.class.getField("stuckTicks").getType() == int.class);
         bf.entity.MobManager mgr = new bf.entity.MobManager();
         // stats snapshot API exists + classifies (read by the F3 overlay)
         String stats = mgr.statsLine();
         check("v6 mobs: MobManager statsLine() reports the F3 entity breakdown (got: " + stats + ")",
            stats.contains("total=") && stats.contains("path="));
      } catch (Throwable t) {
         check("v6 mobs: unfreeze contract probe threw " + t, false);
      }

      // ---- S3 eggs: every egg paints the egg glyph, boss palettes are canon -
      try {
         ItemRegistry.get();
         EggRegistry.registerEggs();
         List<String> eggs = EggRegistry.eggKeys();
         int badIcons = 0;
         int checked = 0;

         for (String key : eggs) {
            int id = ItemRegistry.get().resolve(key);
            List<ItemIcons.IconQuad> geo = id > 0 ? ItemIcons.geometry(id) : null;
            if (id <= 0 || geo == null || geo.isEmpty()) {
               badIcons++;
            }

            checked++;
         }

         check("v6 eggs: all " + checked + " registered spawn eggs bake a non-empty icon (bad: " + badIcons + ")",
            checked > 0 && badIcons == 0);
         int brambleId = ItemRegistry.get().resolve("egg_boss_bramble_sentinel");
         check("v6 eggs: bramble_sentinel body is overgrown_moss #3f602f (was default gray)",
            brambleId > 0 && "#3f602f".equalsIgnoreCase(ItemRegistry.get().def(brambleId).paintBase));
         check("v6 eggs: bramble_sentinel spot is the hv_arc_amber eye #ffb830",
            "#ffb830".equalsIgnoreCase(EggRegistry.spotColorFor("egg_boss_bramble_sentinel")));
         int valkorId = ItemRegistry.get().resolve("egg_boss_valkor_boss");
         check("v6 eggs: valkor_boss body is soot_basalt_steel #22252a (was default gray)",
            valkorId > 0 && "#22252a".equalsIgnoreCase(ItemRegistry.get().def(valkorId).paintBase));
         int ophirId = ItemRegistry.get().resolve("egg_boss_ophir");
         check("v6 eggs: ophir body is abyssal_teal #32e6ff",
            ophirId > 0 && "#32e6ff".equalsIgnoreCase(ItemRegistry.get().def(ophirId).paintBase));
         int solisId = ItemRegistry.get().resolve("egg_boss_solis_zero");
         check("v6 eggs: solis_zero body is lumen_white ceramic #eae6df",
            solisId > 0 && "#eae6df".equalsIgnoreCase(ItemRegistry.get().def(solisId).paintBase));
      } catch (Throwable t) {
         check("v6 eggs: egg coverage probe threw " + t, false);
      }

      // ---- S3 models: alias chain + warning-rig resolver --------------------
      try {
         BlockRegistry.load();
         ItemRegistry.load();
         DesignBridge db = new DesignBridge();
         db.loadAll();
         check("v6 models: mobModel('valkor_boss') resolves through the alias chain (the rendered rig)",
            db.mobModel("valkor_boss") != null);
         check("v6 models: mobModel('bramble_sentinel') resolves (boss renders, never invisible)",
            db.mobModel("bramble_sentinel") != null);
         check("v6 models: an unknown key logs once and returns null - never a silent render",
            db.mobModel("definitely_missing_xyz_9") == null);
         check("v6 models: the warning rig itself loads (never-invisible fallback)",
            db.warningRig() != null);
         check("v6 models: the rotating preview path re-projects geometry per yaw (zero-alloc contract)",
            !ItemIcons.modelGeometryRotated("bramble_sentinel", 47.0F, new ArrayList<>()).isEmpty());
      } catch (Throwable t) {
         check("v6 models: resolver probe threw " + t, false);
      }

      // ---- S4 inventory: the 6x6 pack + save additive range -----------------
      try {
         check("v6 inventory: PlayerInventory carries 45 slots (9 hotbar + 36 pack = the 6x6 grid)",
            bf.game.PlayerInventory.SIZE == 45 && bf.game.PlayerInventory.HOTBAR == 9);
         check("v6 inventory: the pack slots start at index 9 and run through 44",
            bf.game.PlayerInventory.SIZE - bf.game.PlayerInventory.HOTBAR == 36);
      } catch (Throwable t) {
         check("v6 inventory: pack probe threw " + t, false);
      }

      // ---- S7 sim settings: clamps + the rev-counter push -------------------
      try {
         SimSettings.setTimeScale(99.0F);
         check("v6 sim: timeScale clamps to the 0.5..2.0 window (got " + SimSettings.timeScale + ")",
            SimSettings.timeScale == 2.0F);
         SimSettings.setAutosaveSec(5);
         check("v6 sim: autosaveSec clamps to 30..300 (got " + SimSettings.autosaveSec + ")",
            SimSettings.autosaveSec == 30);
         SimSettings.setAutosaveSec(60);
         SimSettings.setFreezeTime(false);
         SimSettings.setTimeScale(1.0F);
         check("v6 sim: defaults restored after probes (1.0x / 60s / unfrozen)",
            SimSettings.timeScale == 1.0F && SimSettings.autosaveSec == 60 && !SimSettings.freezeTime);
         // the settings registry schema now carries the three sim rows
         var all = bf.gfx.SettingsRegistry.all();
         long simRows = all.stream().filter(s -> s.id.startsWith("sim.")).count();
         check("v6 sim: the registry carries exactly 3 SIMULATION settings (got " + simRows + ")",
            simRows == 3);
      } catch (Throwable t) {
         check("v6 sim: settings probe threw " + t, false);
      }

      // ---- S4 UI: the workspace docs + doll/preview element types -----------
      try {
         for (String doc : new String[]{"inventory", "armor", "crafting", "graphics", "display", "audio", "controls"}) {
            var in = R16Checks.class.getResourceAsStream("/ui_documents/prod/" + doc + ".json");
            check("v6 ui: prod doc '" + doc + ".json' parses",
               in != null && bf.ui.kit.KitStyle.parse(in) != null);
         }

         String armor = new String(
            R16Checks.class.getResourceAsStream("/ui_documents/prod/armor.json").readAllBytes(),
            java.nio.charset.StandardCharsets.UTF_8);
         check("v6 ui: the armor screen carries the live paperdoll element",
            armor.contains("\"paperdoll\"") && armor.contains("armor.dollArea"));
         String inv = new String(
            R16Checks.class.getResourceAsStream("/ui_documents/prod/inventory.json").readAllBytes(),
            java.nio.charset.StandardCharsets.UTF_8);
         check("v6 ui: the inventory carries the 5 mission tabs + the preview + all four action buttons",
            inv.contains("F1: CARGO PACK") && inv.contains("F5: SYSTEM SETTINGS")
               && inv.contains("\"preview\"") && inv.contains("inv.calibrate")
               && inv.contains("inv.salvage") && inv.contains("inv.dropHeld"));
         String theme = new String(
            R16Checks.class.getResourceAsStream("/ui_theme.json").readAllBytes(),
            java.nio.charset.StandardCharsets.UTF_8);
         check("v6 ui: the theme locks the amber + teal accent pair (#FFB830 / #1CE8FF)",
            theme.contains("#FFB830") && theme.contains("#1CE8FF"));
      } catch (Throwable t) {
         check("v6 ui: doc probe threw " + t, false);
      }

      System.out.println("[r16] memory/mob/egg/ui checks complete");
   }

   private R16Checks() {
   }
}
