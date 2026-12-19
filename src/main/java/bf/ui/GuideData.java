package bf.ui;

import bf.game.Blocks;
import bf.game.ItemRegistry;
import bf.gfx.ItemIcons;
import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;

/**
 * v6.0 GUIDE REVAMP ("ICON EDITION") - the CODEX content model.
 *
 * The old ESC > GUIDE page was a single unformatted wall of uppercase text
 * (two FlexNode styles, no icons, no structure). The revamp is fully
 * data-driven from guide.json so content can be edited with ZERO Java
 * changes, and every entry type carries visual structure:
 *
 *   h    - section header (accent bar)
 *   p    - wrapped paragraph (optionally with an icon tile)
 *   keys - LIVE keybind chip row (reads the current Keybinds table, so it is
 *          always correct after rebinding)
 *   card - item/machine/block card with a real rendered icon (ItemIcons:
 *          projected 3D boxmodel for weapons + machines, isometric cube for
 *          blocks) plus stat chips
 *   mob  - bestiary card with HP/DMG/POISE meters and a colored badge tile
 *          (amber "B" for bosses - no mob textures exist, so badges only)
 *   gap  - vertical spacer
 *
 * v6.0 adds the ICON layer: ANY entry may carry a top-level "icon" field
 * (a block key like "mach_jaw_crusher", an item key like "cutter_blade",
 * or "none"). iconDraw() turns that key into an IconDraw descriptor the
 * renderer turns into a 32-40 px tile: blocks render their block-face cube
 * via the Ui2D.icon atlas path, weapons/relics/machines render their
 * ItemIcons boxmodel projection, plain items render their glyph, and mobs
 * get colored letter badges. Resolution is pure registry work - headless
 * testable with zero GL.
 */
public final class GuideData {
   public static final String FORMAT = "strata.guide.v1";
   private static List<GuideData.Topic> cached;

   public static final class Entry {
      public static final int HEADER = 0;
      public static final int PARA = 1;
      public static final int KEYS = 2;
      public static final int CARD = 3;
      public static final int MOB = 4;
      public static final int GAP = 5;
      public final int type;
      public String text;
      public String label;
      public String[] actions;
      public String icon;
      public String title;
      public String desc;
      public String[] stats;
      public String tag;
      public int hp;
      public int dmg;
      public int poise;
      public float gap;

      Entry(int var1) {
         this.type = var1;
      }
   }

   public static final class Topic {
      public final String id;
      public final String title;
      public final List<GuideData.Entry> entries;

      Topic(String var1, String var2, List<GuideData.Entry> var3) {
         this.id = var1;
         this.title = var2;
         this.entries = var3;
      }
   }

   /** v6.0 draw descriptor for a guide icon tile. kind is one of NONE / CUBE
    * (block atlas tile via Ui2D.icon), WEAPON (ItemIcons boxmodel projection
    * - weapons, relics and machines with a boxmodel), GLYPH (flat ItemIcons
    * glyph) or BADGE (colored letters tile for mobs). id is the resolved
    * block/item id (>= 1 for CUBE/WEAPON/GLYPH, 0 otherwise). */
   public static final class IconDraw {
      public static final int NONE = 0;
      public static final int CUBE = 1;
      public static final int WEAPON = 2;
      public static final int GLYPH = 3;
      public static final int BADGE = 4;
      public final int kind;
      public final int id;
      public final String key;
      public final String letters;
      public final float[] color;

      IconDraw(int var1, int var2, String var3, String var4, float[] var5) {
         this.kind = var1;
         this.id = var2;
         this.key = var3;
         this.letters = var4;
         this.color = var5;
      }
   }

   /** Resolve a guide "icon" key to a real block or item id (0 = none/unknown). */
   public static int iconId(String var0) {
      if (var0 == null) {
         return 0;
      } else {
         String var1 = var0.trim().toLowerCase();
         if (var1.isEmpty() || "none".equals(var1)) {
            return 0;
         } else {
            int var2 = ItemRegistry.get().resolve(var1);
            return var2 > 0 ? var2 : Blocks.idOf(var1);
         }
      }
   }

   /** The icon-rendering helper: key -> IconDraw descriptor (never null).
    * Items in the WEAPON category and anything with an ItemIcons boxmodel
    * (MODEL kind, e.g. the canon machines) are WEAPON descriptors because
    * both render through the same ItemIcons projection path. */
   public static GuideData.IconDraw iconDraw(String var0) {
      String var1 = var0 == null ? "" : var0.trim();
      int var2 = iconId(var1);
      if (var2 <= 0) {
         return new GuideData.IconDraw(IconDraw.NONE, 0, var1, null, null);
      } else if (var2 >= 1000) {
         ItemIcons.IconSpec var3 = ItemIcons.specOf(var2);
         return (var3.kind == ItemIcons.Kind.MODEL || ItemRegistry.get().category(var2) == ItemRegistry.Category.WEAPON)
            ? new GuideData.IconDraw(IconDraw.WEAPON, var2, var1, null, null)
            : new GuideData.IconDraw(IconDraw.GLYPH, var2, var1, null, null);
      } else {
         ItemIcons.IconSpec var4 = ItemIcons.specOf(var2);
         return var4.kind == ItemIcons.Kind.MODEL
            ? new GuideData.IconDraw(IconDraw.WEAPON, var2, var1, null, null)
            : new GuideData.IconDraw(IconDraw.CUBE, var2, var1, null, null);
      }
   }

   /** Bestiary badge tile: mobs have no textures, so every mob card renders a
    * colored rect + initials instead - amber "B" for bosses, red for elites,
    * green for wildlife, gloom violet for dark-spawners. */
   public static GuideData.IconDraw mobIconDraw(String var0, String var1) {
      String var2 = var1 == null ? "" : var1.toUpperCase();
      String var3;
      String var4;
      if (var2.contains("BOSS")) {
         var3 = "B";
         var4 = "powerArc";
      } else if (var2.contains("ELITE")) {
         var3 = initials(var0);
         var4 = "critJammed";
      } else if (var2.contains("WILDLIFE")) {
         var3 = initials(var0);
         var4 = "runningOk";
      } else if (var2.contains("DARK")) {
         var3 = initials(var0);
         var4 = "gloomViolet";
      } else {
         var3 = initials(var0);
         var4 = "lumenCurrent";
      }

      return new GuideData.IconDraw(IconDraw.BADGE, 0, null, var3, UiTheme.rgba(var4));
   }

   private static String initials(String var0) {
      if (var0 != null && !var0.isEmpty()) {
         String[] var1 = var0.trim().split("[\\s\\-]+");
         if (var1.length >= 2 && !var1[0].isEmpty() && !var1[1].isEmpty()) {
            return "" + Character.toUpperCase(var1[0].charAt(0)) + Character.toUpperCase(var1[1].charAt(0));
         } else {
            return var0.length() >= 2 ? var0.substring(0, 2) : var0;
         }
      } else {
         return "?";
      }
   }

   public static synchronized List<GuideData.Topic> topics() {
      if (cached == null) {
         cached = load();
         if (cached.isEmpty()) {
            cached = new ArrayList<>();
            GuideData.Topic var0 = new GuideData.Topic("start", "GETTING STARTED", new ArrayList<>());
            var0.entries.add(mkHeader("GUIDE CONTENT MISSING"));
            var0.entries.add(mkPara("guide.json COULD NOT BE LOADED - CHECK THE INSTALL."));
            cached.add(var0);
         }
      }

      return cached;
   }

   private static GuideData.Entry mkHeader(String var0) {
      GuideData.Entry var1 = new GuideData.Entry(Entry.HEADER);
      var1.text = var0;
      return var1;
   }

   private static GuideData.Entry mkPara(String var0) {
      GuideData.Entry var1 = new GuideData.Entry(Entry.PARA);
      var1.text = var0;
      return var1;
   }

   private static List<GuideData.Topic> load() {
      String var0 = null;

      try {
         Path var1 = Path.of("guide.json");
         if (Files.exists(var1)) {
            var0 = Files.readString(var1);
         }
      } catch (Exception var14) {
      }

      if (var0 == null) {
         try (InputStream var2 = GuideData.class.getResourceAsStream("/guide.json")) {
            if (var2 != null) {
               var0 = new String(var2.readAllBytes(), StandardCharsets.UTF_8);
            }
         } catch (Exception var13) {
         }
      }

      if (var0 == null) {
         System.err.println("[guide] no guide.json found - guide disabled");
         return new ArrayList<>();
      } else {
         try {
            JsonObject var15 = (JsonObject)new Gson().fromJson(var0, JsonObject.class);
            if (var15 == null || !var15.has("topics")) {
               return new ArrayList<>();
            } else {
               List<GuideData.Topic> var16 = new ArrayList<>();

               for (JsonElement var3 : var15.getAsJsonArray("topics")) {
                  JsonObject var4 = var3.getAsJsonObject();
                  String var5 = str(var4, "id", "topic");
                  String var6 = str(var4, "title", var5.toUpperCase());
                  List<GuideData.Entry> var7 = new ArrayList<>();
                  if (var4.has("entries")) {
                     for (JsonElement var8 : var4.getAsJsonArray("entries")) {
                        JsonObject var9 = var8.getAsJsonObject();
                        GuideData.Entry var10 = parseEntry(var9);
                        if (var10 != null) {
                           var7.add(var10);
                        }
                     }
                  }

                  var16.add(new GuideData.Topic(var5, var6, var7));
               }

               return var16;
            }
         } catch (Exception var12) {
            System.err.println("[guide] guide.json parse failed: " + var12);
            return new ArrayList<>();
         }
      }
   }

   /** Parses one entry object; the optional top-level "icon" field (block
    * key, item key or "none") overrides the per-kind icon on any entry. */
   private static GuideData.Entry parseEntry(JsonObject var0) {
      GuideData.Entry var1 = parseEntryKind(var0);
      if (var1 != null) {
         String var2 = str(var0, "icon", null);
         if (var2 != null) {
            var1.icon = var2.trim();
         }
      }

      return var1;
   }

   private static GuideData.Entry parseEntryKind(JsonObject var0) {
      if (var0.has("h")) {
         return mkHeader(str(var0, "h", ""));
      } else if (var0.has("p")) {
         return mkPara(str(var0, "p", ""));
      } else if (var0.has("keys")) {
         JsonObject var1 = var0.getAsJsonObject("keys");
         GuideData.Entry var5 = new GuideData.Entry(Entry.KEYS);
         var5.label = str(var1, "label", "KEYS");
         JsonArray var6 = var1.has("actions") ? var1.getAsJsonArray("actions") : new JsonArray();

         List<String> var7 = new ArrayList<>();
         for (JsonElement var8 : var6) {
            var7.add(var8.getAsString());
         }
         var5.actions = var7.toArray(new String[0]);
         return var5;
      } else if (var0.has("card")) {
         JsonObject var2 = var0.getAsJsonObject("card");
         GuideData.Entry var9 = new GuideData.Entry(Entry.CARD);
         var9.icon = str(var2, "icon", "");
         var9.title = str(var2, "title", "");
         var9.desc = str(var2, "desc", "");
         JsonArray var10 = var2.has("stats") ? var2.getAsJsonArray("stats") : new JsonArray();

         List<String> var11 = new ArrayList<>();
         for (JsonElement var12 : var10) {
            var11.add(var12.getAsString());
         }
         var9.stats = var11.toArray(new String[0]);
         return var9;
      } else if (var0.has("mob")) {
         JsonObject var3 = var0.getAsJsonObject("mob");
         GuideData.Entry var13 = new GuideData.Entry(Entry.MOB);
         var13.title = str(var3, "name", "");
         var13.tag = str(var3, "tag", "");
         var13.desc = str(var3, "desc", "");
         var13.hp = var3.has("hp") ? var3.get("hp").getAsInt() : 0;
         var13.dmg = var3.has("dmg") ? var3.get("dmg").getAsInt() : 0;
         var13.poise = var3.has("poise") ? var3.get("poise").getAsInt() : 0;
         return var13;
      } else if (var0.has("gap")) {
         GuideData.Entry var4 = new GuideData.Entry(Entry.GAP);
         var4.gap = var0.get("gap").getAsFloat();
         return var4;
      } else {
         return null;
      }
   }

   private static String str(JsonObject var0, String var1, String var2) {
      return var0.has(var1) && var0.get(var1).isJsonPrimitive() ? var0.get(var1).getAsString() : var2;
   }

   private GuideData() {
   }
}
