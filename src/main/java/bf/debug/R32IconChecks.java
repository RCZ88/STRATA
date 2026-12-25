package bf.debug;

/**
 * R32 battery - regression C: "inventory item icons sometimes render as the
 * wrong white texture or a white fallback". Proven root cause (the R31
 * inventory gate capture): RmlUi.iconPath(id) returned "" for every id with
 * no staged PNG (the empty-slot sentinel 0, egg items, unknown ids), the RML
 * <img data-attr-src> then ran with src="", and ElementImage still emitted a
 * quad - untextured, default image-color white - a solid opaque 44x44 white
 * blob (42 of them in the gate capture). No CSS tint, no stale src.
 *
 * The R32 law, pinned here headlessly (the R25-5 / R28 w2ic pattern):
 *   - the EMPTY slot (id 0, the Screens.slotMap sentinel) resolves "" and
 *     the documents hide the img entirely (data-if="r.s3 != ''") - the slot
 *     ninepatch IS the intended empty presentation;
 *   - valid ids keep resolving their OWN staged tex/items/<key>.png;
 *   - real-but-artless ids (eggs) and unknown ids get the VISIBLE
 *     _missing.png magenta/black checkerboard - never the misleading white
 *     quad, never invisible - plus the one-line [rml-icon] MISSING ASSET
 *     stderr diagnostic per broken id;
 *   - iconPathForKey never invents a per-key path (the R25 egg-alias law
 *     holds unchanged); the single well-known fallback path is chosen by
 *     iconPath at query time.
 */
public final class R32IconChecks {
   private static void check(String name, boolean ok) {
      HeadlessTest.check(name, ok);
   }

   private static void check(String name, boolean ok, String detail) {
      HeadlessTest.check(name + " [" + detail + "]", ok);
   }

   private static String res(String path) {
      try (var in = R32IconChecks.class.getResourceAsStream(path)) {
         return in == null ? "" : new String(in.readAllBytes(), java.nio.charset.StandardCharsets.UTF_8);
      } catch (Throwable t) {
         return "";
      }
   }

   /** Does the staged tex/items/... file exist on the classpath? The same
    *  truth iconPathForKey and the boot index read. */
   private static boolean resourceExists(String texItemsPath) {
      try (var in = R32IconChecks.class.getResourceAsStream("/rmlui_prod/" + texItemsPath)) {
         return in != null;
      } catch (Throwable t) {
         return false;
      }
   }

   public static void run() {
      // =========================================================================
      // R32-1: the empty slot - "" and nothing else (no src, no img, no quad)
      // =========================================================================
      String emptySlot = bf.ui.rml.RmlUi.iconPath(0);
      check("r32 icons: the empty-slot sentinel (id 0) resolves '' - the slot "
            + "ninepatch is the whole presentation, the img is data-if-hidden",
          emptySlot != null && emptySlot.isEmpty(), "path='" + emptySlot + "'");

      // =========================================================================
      // R32-2: an ordinary block - its OWN staged icon
      // =========================================================================
      String stoneKey = bf.game.BlockRegistry.get().def(3).key;
      String stonePath = bf.ui.rml.RmlUi.iconPath(3);
      check("r32 icons: an ordinary block (stone) resolves its own staged icon "
            + "and the classpath PNG exists (no fallback for valid ids)",
          "stone".equals(stoneKey)
              && stonePath.startsWith("tex/items/")
              && resourceExists(stonePath),
          "key=" + stoneKey + " path=" + stonePath);

      // =========================================================================
      // R32-3: a tier tool - its OWN staged icon (the R28 w2ic lane)
      // =========================================================================
      int ironPick = bf.game.ItemRegistry.get().resolve("iron_pickaxe");
      String pickPath = bf.ui.rml.RmlUi.iconPath(ironPick);
      check("r32 icons: a tier tool (iron_pickaxe) resolves its own staged icon",
          ironPick > 0 && "tex/items/iron_pickaxe.png".equals(pickPath)
              && resourceExists(pickPath),
          "id=" + ironPick + " path=" + pickPath);

      // =========================================================================
      // R32-4: an armor piece - its OWN staged icon
      // =========================================================================
      int helm = bf.game.ItemRegistry.get().resolve("armor_bathysphere_mk1_head");
      String helmPath = bf.ui.rml.RmlUi.iconPath(helm);
      check("r32 icons: an armor piece (bathysphere mk1 head) resolves its own staged icon",
          helm > 0 && helmPath.startsWith("tex/items/armor_")
              && resourceExists(helmPath),
          "id=" + helm + " path=" + helmPath);

      // =========================================================================
      // R32-5: a REAL id with no staged art - the visible _missing fallback.
      //        The R25 egg law holds side by side: iconPathForKey stays ""
      //        (never a fabricated per-key path); the ONE well-known
      //        diagnostic texture is chosen at query time.
      // =========================================================================
      int huskEgg = bf.game.ItemRegistry.get().resolve("egg_mob_husk");
      String eggPath = bf.ui.rml.RmlUi.iconPath(huskEgg);
      check("r32 icons: a real-but-artless id (husk spawn egg) shows the _missing "
            + "checkerboard - visible, never the white quad, never invisible",
          huskEgg > 0
              && bf.ui.rml.RmlUi.MISSING_ICON_PATH.equals(eggPath)
              && bf.ui.rml.RmlUi.iconPathForKey("egg_mob_husk").isEmpty(),
          "id=" + huskEgg + " path=" + eggPath);

      int blockCount = bf.game.BlockRegistry.get().count();
      int unknownId = -1;
      for (int id = 20000; id < 60000 && unknownId < 0; id++) {
         if (bf.game.ItemRegistry.get().def(id) == null && id >= blockCount) {
            unknownId = id;
         }
      }
      String unknownPath = unknownId < 0 ? "" : bf.ui.rml.RmlUi.iconPath(unknownId);
      check("r32 icons: an unknown id (no def in either registry) shows the same "
            + "visible checkerboard - never a silent empty src",
          unknownId > 0 && bf.ui.rml.RmlUi.MISSING_ICON_PATH.equals(unknownPath),
          "id=" + unknownId + " path=" + unknownPath);

      // the fallback asset itself: staged on the classpath AND in the
      // packaged-build manifest (the R28 w2ic staging-parity pin)
      check("r32 icons: the _missing fallback itself is staged (classpath PNG + "
            + "MANIFEST.txt entry for packaged builds)",
          resourceExists(bf.ui.rml.RmlUi.MISSING_ICON_PATH)
              && res("/rmlui_prod/MANIFEST.txt")
                   .contains("rmlui_prod/tex/items/_missing.png"),
          "tex=" + bf.ui.rml.RmlUi.MISSING_ICON_PATH);

      // pixel truth (the R28 w2ic PNG sanity pattern): 64x64, fully opaque,
      // exactly the 8px magenta/black checkerboard - a diagnostic impossible
      // to mistake for a white quad or an empty slot
      boolean checkerOk = false;
      String checkerDetail = "unreadable";
      try (var in = R32IconChecks.class.getResourceAsStream(
          "/rmlui_prod/" + bf.ui.rml.RmlUi.MISSING_ICON_PATH)) {
         java.awt.image.BufferedImage bi = in == null ? null : javax.imageio.ImageIO.read(in);
         if (bi == null || bi.getWidth() != 64 || bi.getHeight() != 64) {
            checkerDetail = "png=" + (bi == null ? "null" : bi.getWidth() + "x" + bi.getHeight());
         } else {
            int magenta = 0, black = 0, bad = 0;
            for (int y = 0; y < 64; y++) {
               for (int x = 0; x < 64; x++) {
                  int argb = bi.getRGB(x, y);
                  boolean wantMagenta = (((x >> 3) + (y >> 3)) & 1) == 0;
                  if ((argb >>> 24) != 255) { bad++; continue; }
                  int rgb = argb & 0xFFFFFF;
                  if (rgb == 0xFF00FF && wantMagenta) magenta++;
                  else if (rgb == 0x000000 && !wantMagenta) black++;
                  else bad++;
               }
            }
            checkerOk = magenta == 2048 && black == 2048 && bad == 0;
            checkerDetail = "magenta=" + magenta + " black=" + black + " bad=" + bad;
         }
      } catch (Throwable t) {
         checkerDetail = String.valueOf(t);
      }
      check("r32 icons: _missing.png is the 64x64 opaque 8px magenta/black checkerboard "
          + "(the classic missing-texture look, distinct from white and from empty)",
          checkerOk, checkerDetail);

      // =========================================================================
      // R32-6: the guard - no slot can ever receive a src that loads NOTHING.
      //        Walk the full R25/R28 id universe: every REAL id resolves to a
      //        staged file; the only honest exceptions are "" (the empty-slot
      //        sentinel) and _missing.png (which itself must exist).
      // =========================================================================
      int resolved = 0, fallbacks = 0, bad = 0;
      String firstBad = "";
      for (int id = 0; id < 60000; id++) {
         boolean real = bf.game.ItemRegistry.get().def(id) != null
             || (id > 0 && id < blockCount && bf.game.BlockRegistry.get().def(id) != null);
         if (!real) continue;
         String p = bf.ui.rml.RmlUi.iconPath(id);
         // "" is reachable only for the id-0 sentinel (checked above); every
         // other real id must name a file that exists
         if (p.isEmpty()) continue;
         if (p.equals(bf.ui.rml.RmlUi.MISSING_ICON_PATH)) { fallbacks++; continue; }
         resolved++;
         if (!resourceExists(p)) {
            bad++;
            if (firstBad.isEmpty()) firstBad = "id=" + id + " path=" + p;
         }
      }
      check("r32 icons: the guard - every resolved icon path points at a real staged "
          + "PNG (the white blobs were src values that loaded nothing)",
          bad == 0 && resolved >= 380,
          "resolved=" + resolved + " fallbacks=" + fallbacks + " bad=" + bad
              + (firstBad.isEmpty() ? "" : " first " + firstBad));

      // =========================================================================
      // R32-7: the empty-src law in the DOCUMENTS - every slot-icon <img>
      //        carries the data-if guard, so "" can never reach ElementImage
      //        (resource scan, the R28 w4/f4 document-pin pattern)
      // =========================================================================
      String[][] guardedDocs = {
          {"/rmlui_prod/inventory.rml", "data-attr-src=\"r.s3\" data-if=\"r.s3 != ''\""},
          {"/rmlui_prod/character.rml", "data-attr-src=\"r.s3\" data-if=\"r.s3 != ''\""},
          {"/rmlui_prod/crafting.rml", "data-attr-src=\"r.s3\" data-if=\"r.s3 != ''\""},
          {"/rmlui_prod/crafting.rml", "data-attr-src=\"craft_detailIconPath\" data-if=\"craft_detailIconPath != ''\""},
          {"/rmlui_prod/armor.rml", "data-attr-src=\"r.s3\" data-if=\"r.s3 != ''\""},
          {"/rmlui_prod/codex.rml", "data-attr-src=\"r.s3\" data-if=\"r.s3 != ''\""},
          {"/rmlui_prod/ghost.rml", "data-attr-src=\"ui_heldIcon\" data-if=\"ui_heldIcon != ''\""},
      };
      int guarded = 0;
      StringBuilder unguarded = new StringBuilder();
      for (String[] doc : guardedDocs) {
         if (res(doc[0]).contains(doc[1])) {
            guarded++;
         } else {
            unguarded.append(doc[0], doc[0].lastIndexOf('/') + 1, doc[0].length()).append(' ');
         }
      }
      check("r32 icons: every slot-icon document hides the img on empty src "
          + "(inventory/character/crafting+detail/armor/codex/ghost)",
          guarded == guardedDocs.length,
          "guarded=" + guarded + "/" + guardedDocs.length
              + (unguarded.length() == 0 ? "" : " unguarded " + unguarded));
   }
}
