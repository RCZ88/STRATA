package bf.gfx;

import java.util.ArrayList;
import java.util.List;

/**
 * R35: the MAIN CHARACTER registry - which operative rig the third-person
 * player body renders on, how it is scaled, where its grip socket is and
 * whether the armor overlays may anchor to it.
 *
 * The owner's demand: the delivered DesignBridge native bundle becomes the
 * selectable main character (vein_walker, runeblade_vanguard), the CURRENT
 * rigs stay selectable (vanguard_base_rig, char_lineman), a character-select
 * UI picks the model + mode, and a debug key cycles all of them at runtime.
 *
 * DESIGN (docs/R35_DESIGN_CHARACTER_SYSTEM.md section 3):
 *  - one authoritative table; nothing else in the engine hardcodes a rig
 *    choice (Renderer.tpRigKey resolves THROUGH this registry);
 *  - persistence rides the existing Settings store (num key "playerRigIdx",
 *    the same atomic-save file every other setting uses);
 *  - the fallback chain is declared and loud: a missing/broken selected rig
 *    falls back vanguard -> char_lineman with a one-time warn, never a
 *    silent swap (Rule 19);
 *  - the frame law: every rig renders at 28/frameHeight vox so the player
 *    silhouette stays at the authored 1.75 m frame (PaperDollRenderer's
 *    28/34 law generalized per rig);
 *  - armor overlays anchor only on rigs that carry the vanguard anchor bones
 *    (head/chest/pelvis/foot_l): the two imports skip the overlays rather
 *    than float them (their frames differ; armor is authored for the
 *    vanguard silhouette).
 */
public final class CharacterRigs {
   /** one selectable operative rig. */
   public record Entry(String key, String name, String role, String origin,
                       float frameVox, String gripSocket, boolean armorAnchors,
                       String description) {
   }

   /** the selectable set, in cycle order (debug C-key + UI rows). */
   private static final List<Entry> ENTRIES = List.of(
      new Entry(
         "vanguard_base_rig", "VANGUARD SHELL", "RECLAMATION STANDARD",
         "AUTHORED LIVE RIG", 34.0F, "grip_r", true,
         "THE AUTHORED SECOND-GENERATION BASE RIG: 14 BONES, 27 CLIPS, GRIP "
            + "SOCKETS AND THE FULL FX BANK. THE DEFAULT EXPEDITION BODY; "
            + "ARMOR OVERLAYS ANCHOR TO ITS FRAME."),
      new Entry(
         "vein_walker", "VEIN WALKER", "DEEP SEAM MINER",
         "NATIVE IMPORT V5", 36.0F, "grip_r", false,
         "THE DELIVERED NATIVE-BUNDLE MINER: 200 CUBES ACROSS 13 BONES - "
            + "FURNACE CORE, BOILER PACK, LANCE ARM AND DRILL CLAW. THE "
            + "VANGUARD CLIP SET IS RETARGETED ONTO ITS WEAPON ARMS."),
      new Entry(
         "runeblade_vanguard", "RUNEBLADE VANGUARD", "ARC LANCE DUELIST",
         "NATIVE IMPORT V3", 34.0F, "grip_r", false,
         "THE DELIVERED NATIVE-BUNDLE DUELIST: 40 CUBES ACROSS 7 BONES WITH "
            + "AN INTEGRAL RUNEBLADE ARM. THE VANGUARD CLIP SET SWINGS THE "
            + "SWORD BONE THROUGH THE STRIKE-ARM TRACKS."),
      // R37 HERO KITS (the operator's strata_hero_kits_final bundle): three
      // new selectables - the plate knight, the surveyor and the v9 deep-seam
      // refit - each with its signature weapon built into the strike arm
      // (the runeblade_vanguard integral-weapon law) + the standalone weapon
      // models registered for the TP held-item lane. Same ENTRIES list the
      // character-select screen + the C-key cycle read; selection persists
      // through Settings playerRigIdx (the R37 import-proof user file).
      new Entry(
         "core_knight", "CORE KNIGHT", "PLATE VANGUARD",
         "HERO KIT V6", 34.2F, "grip_r", true,
         "THE HERO-KIT PLATE KNIGHT: POLISHED LIGHT / MID / DARK CK-PLATE "
            + "LADDER, EMBER CORE, GREAT HELM AND THE INTEGRAL SHATTER "
            + "CLAYMORE ON THE STRIKE ARM. ANCHORS THE FULL ARMOR OVERLAYS."),
      new Entry(
         "horizon_vane", "HORIZON VANE", "FIELD SURVEYOR",
         "HERO KIT V3", 33.6F, "grip_r", true,
         "THE HERO-KIT SURVEYOR: SLATE FIELD COAT, ALABASTER PLATE, LEATHER "
            + "HARNESS, THE HORIZON FIN ON THE PACK AND THE INTEGRAL SOLARC "
            + "HALBERD. THE OPTIC MONOCLE READS THE SEAM AHEAD."),
      new Entry(
         "vein_walker_v9", "VEIN WALKER V9", "DEEP SEAM MINER REFIT",
         "HERO KIT V9", 36.0F, "grip_r", false,
         "THE V9 BRONZE-AND-CANVAS REFIT OF THE DEEP-SEAM MINER: SLAG FRAME, "
            + "BRONZE FURNACE PLATING, CANVAS BOILER WRAP AND THE VEINBORE "
            + "LANCE ARM. THE PROVEN V5 GRAMMAR AT THE V9 MATERIAL LADDER."),
      new Entry(
         "char_lineman", "CHARTER LINEMAN", "LEGACY SURVEY RIG",
         "AUTHORED LIVE RIG", 28.0F, "weapon_hand_r", true,
         "THE LEGACY BASE MANNEQUIN: 26 BONES AND THE ORIGINAL 10-CLIP "
            + "VOCABULARY. THE TP FALLBACK SINCE ROUND 10; KEPT SELECTABLE "
            + "FOR COMPARISON."));

   private static final Settings SETTINGS = Settings.get();
   private static final String KEY_IDX = "playerRigIdx";
   private static boolean warnedFallback;

   private CharacterRigs() {
   }

   /** the full registry (cycle order). */
   public static List<Entry> selectable() {
      return ENTRIES;
   }

   /** count of selectable rigs. */
   public static int count() {
      return ENTRIES.size();
   }

   /** the persisted selection index (clamped into the table). */
   public static int selected() {
      double raw = SETTINGS.num(KEY_IDX, 0.0D);
      int idx = (int) Math.floor(raw + 0.5D);
      if (idx < 0 || idx >= ENTRIES.size()) {
         idx = 0;
      }
      return idx;
   }

   /** persist a selection (the same atomic Settings save every row uses).
    * R38: each NEW selection re-latches the fallback warn (a different rig
    * failing to load must warn on ITS switch - no silent fallback across a
    * selection change) and prints the one-line live switch trace the R38
    * handoff's rig-switch test demands. */
   public static boolean select(int idx) {
      if (idx < 0 || idx >= ENTRIES.size()) {
         return false;
      }
      SETTINGS.setNum(KEY_IDX, (double) idx);
      warnedFallback = false;
      Entry e = ENTRIES.get(idx);
      System.out.println("[r38] rig select -> idx=" + idx + " key=" + e.key()
         + " frameVox=" + e.frameVox() + " scale=" + scaleFor(e.key())
         + " gripSocket=" + e.gripSocket() + " armorAnchors=" + e.armorAnchors());
      return true;
   }

   /** the selected entry's registry row. */
   public static Entry selectedEntry() {
      return ENTRIES.get(selected());
   }

   /**
    * the ACTIVE rig key with the declared fallback chain: the selected rig
    * when it parses, else vanguard_base_rig, else char_lineman (one-time
    * loud warn on each fallback - never a silent swap).
    */
   public static String selectedKey(DesignBridge bridge) {
      if (bridge != null) {
         Entry sel = selectedEntry();
         if (bridge.modelAny(sel.key()) != null) {
            return sel.key();
         }
         if (!warnedFallback) {
            warnedFallback = true;
            System.err.println("[char-rig] selected rig '" + sel.key()
               + "' not loadable - the third-person body falls back to "
               + "vanguard_base_rig (fix the boxmodels/" + sel.key()
               + ".json document)");
         }
         if (bridge.modelAny("vanguard_base_rig") != null) {
            return "vanguard_base_rig";
         }
         if (bridge.modelAny("char_lineman") != null) {
            return "char_lineman";
         }
      }
      return "char_lineman";
   }

   /** display row for one key (null when unknown). */
   public static Entry entryFor(String key) {
      for (Entry e : ENTRIES) {
         if (e.key().equals(key)) {
            return e;
         }
      }
      return null;
   }

   /**
    * the render scale for one rig: 28/frameHeight vox (the authored 1.75 m
    * silhouette law; char_lineman is authored AT 28 vox so it renders 1.0).
    */
   public static float scaleFor(String key) {
      Entry e = entryFor(key);
      if (e == null || e.frameVox() <= 1.0F) {
         return 1.0F;
      }
      return 28.0F / e.frameVox();
   }

   /** the TP held-item grip socket for one rig. */
   public static String gripSocketFor(String key) {
      Entry e = entryFor(key);
      return e != null ? e.gripSocket() : "weapon_hand_r";
   }

   /** whether the armor overlays may anchor on this rig's bones. */
   public static boolean armorAnchorsOn(String key) {
      Entry e = entryFor(key);
      return e != null && e.armorAnchors();
   }

   /**
    * the debug C-key cycle: vanguard -> vein_walker -> runeblade ->
    * core_knight -> horizon_vane -> vein_walker_v9 -> lineman -> vanguard.
    * Returns the newly selected entry (null when the registry is somehow
    * empty).
    */
   public static Entry debugCycle() {
      if (ENTRIES.isEmpty()) {
         return null;
      }
      int next = (selected() + 1) % ENTRIES.size();
      select(next);
      return ENTRIES.get(next);
   }
}
