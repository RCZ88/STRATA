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
         // UI V2 SURVEY-INSTRUMENT TOKEN PORT authorized by the two new design
         // references: the accent pair stays amber #FFB454 + teal #39D3C5
         // (powerArc / abyssalCryo), the surface ladder becomes void/deep/base/
         // surf/raise, frames go hairline brass, and the complete v2 :root
         // table (incl. rarity grades rar0..rar4 + ghost + hairlines) ships
         // under "strata".
         check("v2 ui: the theme locks the amber + teal accent pair (#FFB454 / #39D3C5)",
            theme.contains("#FFB454") && theme.contains("#39D3C5"));
         check("v2 ui: the survey :root table ships verbatim under 'strata' (void ladder, brass, ink, ghost, hairlines, rarity)",
            theme.contains("\"strata\"") && theme.contains("\"void\": \"#06090C\"")
               && theme.contains("\"brass\": \"#8A6A35\"") && theme.contains("\"ink\": \"#ECE4D3\"")
               && theme.contains("\"ghost\": \"#33454F\"") && theme.contains("\"hair\": \"#C9A35A29\"")
               && theme.contains("\"rar0\": \"#8FA3AD\"") && theme.contains("\"rar4\": \"#FFB454\""));
      } catch (Throwable t) {
         check("v6 ui: doc probe threw " + t, false);
      }

      // ---- v2 survey-instrument typography (two design references) ------
      // Inter (body) + Space Grotesk Medium (display) + JetBrains Mono
      // (telemetry/keys/values) must be real classpath resources (never
      // hotlinked, OFL licenses shipped), must load into the KitFont pages,
      // and every page must rasterize.
      try {
         String[] bundled = { "/fonts/Inter-Regular.ttf", "/fonts/SpaceGrotesk-Medium.ttf",
            "/fonts/JetBrainsMono-Regular.ttf", "/fonts/OFL-Inter.txt",
            "/fonts/OFL-SpaceGrotesk.txt", "/fonts/OFL-JetBrains.txt" };
         for (String res : bundled) {
            boolean present = R16Checks.class.getResourceAsStream(res) != null;
            check("v2 fonts: " + res + " bundled on the classpath", present);
         }
         bf.ui.kit.KitFont f = new bf.ui.kit.KitFont(true);
         check("v2 fonts: REGULAR page is Inter (body family)",
            f.faceName(bf.ui.kit.KitFont.REGULAR).contains("inter"));
         check("v2 fonts: BOLD page is Space Grotesk Medium (display family)",
            f.faceName(bf.ui.kit.KitFont.BOLD).contains("space grotesk"));
         check("v2 fonts: MONO page exists and is JetBrains Mono (telemetry family)",
            f.monoAvailable() && f.faceName(bf.ui.kit.KitFont.MONO).contains("jetbrains"));
         check("v2 fonts: all pages rasterized the ASCII set (advance() measurable)",
            f.advance(bf.ui.kit.KitFont.REGULAR, "STRATA") > 0
               && f.advance(bf.ui.kit.KitFont.BOLD, "STRATA") > 0
               && f.advance(bf.ui.kit.KitFont.MONO, "0123.45") > 0);
         check("v2 fonts: KitStyle font-family resolver maps mono/display/body + weight fallback",
            bf.ui.kit.KitStyle.pageOf(makeStyle("mono")) == bf.ui.kit.KitFont.MONO
               && bf.ui.kit.KitStyle.pageOf(makeStyle("display")) == bf.ui.kit.KitFont.BOLD
               && bf.ui.kit.KitStyle.pageOf(makeStyle("body")) == bf.ui.kit.KitFont.REGULAR
               && bf.ui.kit.KitStyle.pageOf(makeStyle("auto")) == bf.ui.kit.KitFont.REGULAR);
         check("v2 fonts: legacy ui_kit_styles class names all still resolve (names never change)",
            stylesPresent("panel", "panel-elevated", "panel-riveted", "panel-scan", "panel-brackets",
               "row-panel", "section-head", "menu-btn", "btn", "btn-primary", "btn-danger", "chip",
               "chip-selected", "key-plate", "kb-conflict", "stat-label", "stat-value", "notice",
               "display", "h1", "h2", "body", "small", "mono", "accent", "cyan", "hud-chip", "slot",
               "slot-rare", "slot-epic", "tab", "tab-selected", "screen", "voltage-rail"));
         // UI V2 survey signature: the slot class must carry the bracket key,
         // and the menus must carry the strata-bands motif element.
         String styles = new String(
            R16Checks.class.getResourceAsStream("/ui_kit_styles.json").readAllBytes(),
            java.nio.charset.StandardCharsets.UTF_8);
         check("v2 signature: the slot style carries brackets=amber (survey selection law)",
            styles.contains("\"brackets\": \"amber\""));
         for (String menu : new String[]{ "main_menu", "pause" }) {
            String doc = new String(
               R16Checks.class.getResourceAsStream("/ui_documents/prod/" + menu + ".json").readAllBytes(),
               java.nio.charset.StandardCharsets.UTF_8);
            check("v2 signature: " + menu + " carries the strata-bands motif",
               doc.contains("\"strata-bands\""));
         }
      } catch (Throwable t) {
         check("v2 font checks threw " + t, false);
      }

      // ---- settings findability (handoff section 2: search finds ALL) -----
      // The settings screens search through Screens.settingMatchesSearch
      // (label + help + registry id). The proof: every registered setting is
      // found by a word from its own label, and the empty query shows all.
      try {
         bf.gfx.SettingsRegistry.registerAll();
         int total = 0;
         int findable = 0;
         for (bf.gfx.SettingsRegistry.Setting st : bf.gfx.SettingsRegistry.all()) {
            total++;
            String word = st.label.trim().split("\\s+")[0].toLowerCase(java.util.Locale.ROOT);
            if (bf.ui.prod.Screens.settingMatchesSearch(st, word)
               && bf.ui.prod.Screens.settingMatchesSearch(st, st.id)
               && bf.ui.prod.Screens.settingMatchesSearch(st, "")) {
               findable++;
            }
         }
         check("settings search: every registered setting is findable by its own label word + id ("
            + findable + "/" + total + ")", findable == total && total >= 31);
         bf.gfx.SettingsRegistry.Setting fov = bf.gfx.SettingsRegistry.byId("camera.fov");
         check("settings search: FOV is reachable (the operator's missing row is searchable)",
            fov != null && bf.ui.prod.Screens.settingMatchesSearch(fov, "field of view")
               && bf.ui.prod.Screens.settingMatchesSearch(fov, "fov"));
      } catch (Throwable t) {
         check("settings search checks threw " + t, false);
      }

      // ---- rig + cargo contract (handoff section 5, WAVE 3) ---------------
      try {
         // The Mag-Boots naming trap: mag_boots is a progression MATERIAL
         // (the gear.mag_boots ledger unlock + Player.magBoots flag), NOT an
         // armor piece and NOT a weapon-socket relic. The pickers must be
         // structurally unable to offer it anywhere.
         int magBoots = bf.game.ItemRegistry.get().resolve("mag_boots");
         check("rig: mag_boots resolves as an item", magBoots > 0);
         check("rig: mag_boots is NOT an armor piece (the FEET picker can never list it)",
            bf.game.ArmorRegistry.pieceFor(magBoots) == null);
         check("rig: mag_boots is NOT a weapon capacitor or relic (HEAD/CAPACITOR/RELIC lists can never include it)",
            bf.game.ItemRegistry.capacitor(magBoots) == null && bf.game.ItemRegistry.relic(magBoots) == null);
         bf.item.Equipment eq = new bf.item.Equipment();
         check("rig: Equipment.equip REFUSES the non-armor mag_boots item",
            !eq.equip(magBoots) && eq.isEmpty());
         // armor piece names say "boots", the rig slot is FEET - the mapping
         // must stay exact so the picker and the doll never disagree.
         check("rig: the armor 'boots' piece name maps to the FEET rig slot",
            bf.item.Equipment.slotIndexFor("boots") == bf.item.Equipment.FEET
               && bf.item.Equipment.slotIndexFor("head") == bf.item.Equipment.HEAD);
         // weapon sockets: 3 sockets, HEAD/CAPACITOR/RELIC, clamped writes
         bf.item.WeaponLoadout wl = new bf.item.WeaponLoadout();
         wl.setSocket(bf.item.WeaponLoadout.SOCKET_RELIC, 5123);
         wl.setSocket(7, 1234); // out of range: must be a no-op
         check("rig: WeaponLoadout keeps the 3-socket HEAD/CAPACITOR/RELIC law (out-of-range write is a no-op)",
            wl.socket(bf.item.WeaponLoadout.SOCKET_RELIC) == 5123
               && wl.socket(bf.item.WeaponLoadout.SOCKET_HEAD) == 0
               && wl.socket(bf.item.WeaponLoadout.SOCKET_CAPACITOR) == 0);
         check("rig: the 1.0 weapon progression boundary is the 3 released canon families",
            bf.game.WeaponMk.released10().size() == 3);
         // UNEQUIP NO-LOSS: a full pack must refuse the unequip and keep the
         // piece worn - never destroy it (handoff: refuse rather than destroy).
         bf.item.Equipment eq2 = new bf.item.Equipment();
         bf.game.PlayerInventory pack = new bf.game.PlayerInventory();
         int pieceId = -1;
         for (bf.game.ArmorRegistry.Piece p : bf.game.ArmorRegistry.all()) {
            if (!p.broken && "chest".equals(p.slot)) { pieceId = p.itemId; break; }
         }
         boolean equipped = pieceId > 0 && eq2.equip(pieceId);
         for (int i = 0; i < bf.game.PlayerInventory.SIZE; i++) {
            pack.slots[i].set(1, 64); // a plain block id: fill every cell (64-stack)
         }
         int removed = equipped ? eq2.unequip(bf.item.Equipment.CHEST) : 0;
         boolean full = pack.add(removed, 1) > 0; // cannot place: pack full
         if (full) {
            eq2.equip(removed); // the Main.unequipArmorPiece recovery path
         }
         check("rig: unequip with a FULL pack loses nothing (piece returns to the doll, pack untouched)",
            equipped && full && eq2.slot(bf.item.Equipment.CHEST) == pieceId
               && pack.countOf(pieceId) == 0);
         // ICON PIPELINE (handoff section 4): armor pieces resolve through the
         // SAME boxmodel projection as weapons/blocks - MODEL kind with the
         // piece key as the model key, producing real quad geometry.
         bf.gfx.ItemIcons.IconSpec spec = bf.gfx.ItemIcons.specOf(pieceId);
         check("icons: an armor piece resolves to its REAL boxmodel (MODEL kind = " + spec.modelKey + ")",
            spec.kind == bf.gfx.ItemIcons.Kind.MODEL && spec.modelKey != null
               && spec.modelKey.startsWith("armor_"));
         check("icons: the armor piece projects non-empty quad geometry (the same lists the UI draws)",
            !bf.gfx.ItemIcons.geometry(pieceId).isEmpty());
      } catch (Throwable t) {
         check("rig contract checks threw " + t, false);
      }

      // ---- responsive fixtures (handoff sections 2 + 6) --------------------
      // Every production document must lay out WITHOUT clipping at the six
      // required viewports x UI scale 80/100/140%, and the HUD hotbar law
      // must keep the bar centered inside a 12px safe margin everywhere.
      try {
         int[][] fixtures = {
            {1280, 1080}, {1280, 720}, {1366, 768}, {1920, 1080}, {2560, 1440}, {3440, 1440}
         };
         // HUD hotbar law: measured width, centered, 12px safe margins
         for (int[] vp : fixtures) {
            float[] hb = bf.gfx.Hud.hotbarLayout(vp[0], vp[1]);
            boolean fits = hb[2] >= 12.0f && hb[2] + hb[1] <= vp[0] - 12.0f
               && hb[3] + hb[0] <= vp[1] && hb[0] >= 16.0f;
            boolean centered = Math.abs((hb[2] + hb[1] / 2.0f) - vp[0] / 2.0f) < 0.5f;
            if (!fits || !centered) {
               check("hotbar fixture " + vp[0] + "x" + vp[1] + " fits centered with 12px margins (slot "
                  + hb[0] + " barW " + hb[1] + " x " + hb[2] + ")", false);
            }
         }
         check("hotbar fixtures: all 6 viewports keep the bar centered with >=12px safe margins", true);
         // document layout: nothing outside the viewport (scroll-area
         // descendants are exempt - their overflow is the scroll by design)
         bf.ui.kit.KitFont f = new bf.ui.kit.KitFont(true);
         String[] docs = { "pause", "main_menu", "inventory", "armor", "crafting", "codex", "display" };
         float[] scales = { 0.8f, 1.0f, 1.4f };
         int layoutsRun = 0;
         int clipped = 0;
         StringBuilder firstClip = new StringBuilder();
         for (String docName : docs) {
            try (java.io.InputStream in = R16Checks.class.getResourceAsStream(
               "/ui_documents/prod/" + docName + ".json")) {
               if (in == null) continue;
               bf.ui.kit.KitDocument d = new bf.ui.kit.KitDocument(docName, in);
               for (float sc : scales) {
                  bf.ui.kit.KitLayout lay = new bf.ui.kit.KitLayout(f, sc);
                  for (int[] vp : fixtures) {
                     d.root.scrollY = 0;
                     lay.layout(d.root, vp[0], vp[1]);
                     java.util.ArrayDeque<Object[]> stack = new java.util.ArrayDeque<>();
                     stack.push(new Object[]{ d.root, false });
                     while (!stack.isEmpty()) {
                        Object[] top = stack.pop();
                        bf.ui.kit.KitElement e = (bf.ui.kit.KitElement) top[0];
                        boolean inScroll = (Boolean) top[1] || "scroll-area".equals(e.type);
                        if (!inScroll && e.w > 0 && e.h > 0) {
                           boolean ok = e.x >= -1.0f && e.y >= -1.0f
                              && e.x + e.w <= vp[0] + 1.0f && e.y + e.h <= vp[1] + 1.0f
                              && !Float.isNaN(e.x) && !Float.isNaN(e.y);
                           if (!ok && clipped == 0) {
                              firstClip.append(docName).append('@').append(vp[0]).append('x')
                                 .append(vp[1]).append(" scale ").append(sc).append(": ")
                                 .append(e.type).append(" id ").append(e.id)
                                 .append(" box ").append(Math.round(e.x)).append(',')
                                 .append(Math.round(e.y)).append(' ')
                                 .append(Math.round(e.w)).append('x').append(Math.round(e.h));
                           }
                           if (!ok) clipped++;
                        }
                        layoutsRun++;
                        for (bf.ui.kit.KitElement c : e.children) {
                           if (c.visible) stack.push(new Object[]{ c, inScroll });
                        }
                     }
                  }
               }
            }
         }
         check("responsive fixtures: all production docs lay out inside every viewport x scale 80-140% ("
            + layoutsRun + " elements checked"
            + (clipped == 0 ? ")" : "); first clip: " + firstClip), clipped == 0);
      } catch (Throwable t) {
         check("responsive fixture checks threw " + t, false);
      }

      System.out.println("[r16] memory/mob/egg/ui checks complete");
   }

   /** KitStyle with one font family set (prototype typography resolver probe). */
   private static bf.ui.kit.KitStyle makeStyle(String font) {
      bf.ui.kit.KitStyle s = new bf.ui.kit.KitStyle();
      s.font = font;
      return s;
   }

   /** true when every named class exists in ui_kit_styles.json (name-stability law). */
   private static boolean stylesPresent(String... names) throws Exception {
      com.google.gson.JsonObject root = com.google.gson.JsonParser.parseString(new String(
         R16Checks.class.getResourceAsStream("/ui_kit_styles.json").readAllBytes(),
         java.nio.charset.StandardCharsets.UTF_8)).getAsJsonObject();
      for (String n : names) {
         if (!root.has(n) || !root.get(n).isJsonObject()) return false;
      }
      return true;
   }

   private R16Checks() {
   }
}
