package bf.world;

import bf.entity.Player;
import bf.game.GameState;
import bf.game.PlayerInventory;
import bf.world.gen.StructureLoader;
import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Map.Entry;
import java.util.stream.Stream;

public final class TemplateManager {
   private static final TemplateManager INSTANCE = new TemplateManager();
   private final List<TemplateManager.Template> templates = new ArrayList<>();
   public TemplateManager.Template selected;
   public int ghostRot;
   public int ghostYOffset;
   public int[] ghostAt;
   private final ArrayDeque<Object[]> undo = new ArrayDeque<>();
   private int[] sel1;
   private int[] sel2;

   public static TemplateManager get() {
      return INSTANCE;
   }

   private TemplateManager() {
      for (String var4 : new String[]{"hydro_power_station", "foundry_smelter_bay", "perimeter_floodlight_tower", "starter_workshop"}) {
         try (InputStream var5 = TemplateManager.class.getResourceAsStream("/templates/" + var4 + ".json")) {
            if (var5 != null) {
               TemplateManager.Template var6 = this.parse(new String(var5.readAllBytes(), StandardCharsets.UTF_8));
               if (var6 != null) {
                  var6.key = var4;
                  var6.name = var4;
                  var6.builtin = true;
                  this.templates.add(var6);
               }
            }
         } catch (Exception var13) {
            System.err.println("[templates] built-in " + var4 + " failed: " + var13);
         }
      }

      try {
         Path var14 = Path.of("templates");
         if (Files.isDirectory(var14)) {
            try (Stream<Path> var15 = Files.list(var14)) {
               var15.filter(var0 -> var0.toString().endsWith(".json")).forEach(var1 -> {
                  try {
                     TemplateManager.Template var2 = this.parse(Files.readString(var1));
                     if (var2 != null) {
                        this.templates.add(var2);
                     }
                  } catch (Exception var3) {
                  }
               });
            }
         }
      } catch (Exception var11) {
      }

      System.out.println("[templates] " + this.templates.size() + " templates loaded: " + this.keys());
   }

   private String keys() {
      StringBuilder var1 = new StringBuilder();

      for (TemplateManager.Template var3 : this.templates) {
         if (var1.length() > 0) {
            var1.append(", ");
         }

         var1.append(var3.key);
      }

      return var1.toString();
   }

   private TemplateManager.Template parse(String var1) {
      try {
         JsonObject var2 = (JsonObject)new Gson().fromJson(var1, JsonObject.class);
         TemplateManager.Template var3 = new TemplateManager.Template();
         if (var2.has("key")) {
            var3.key = var2.get("key").getAsString();
         }

         if (var2.has("name")) {
            var3.name = var2.get("name").getAsString();
         }

         JsonArray var4 = var2.getAsJsonArray("size");
         var3.w = var4.get(0).getAsInt();
         var3.h = var4.get(1).getAsInt();
         var3.d = var4.get(2).getAsInt();

         for (JsonElement var6 : var2.getAsJsonArray("cells")) {
            JsonArray var7 = var6.getAsJsonArray();
            var3.cells
               .add(
                  new int[]{
                     var7.get(0).getAsInt(),
                     var7.get(1).getAsInt(),
                     var7.get(2).getAsInt(),
                     var7.get(3).getAsInt(),
                     var7.size() > 4 ? var7.get(4).getAsInt() : 0
                  }
               );
         }

         return var3;
      } catch (Exception var8) {
         return null;
      }
   }

   public List<TemplateManager.Template> all() {
      return this.templates;
   }

   public TemplateManager.Template templateByKey(String var1) {
      for (TemplateManager.Template var3 : this.templates) {
         if (var3.key.equals(var1)) {
            return var3;
         }
      }

      return null;
   }

   public static TemplateManager.Template fromLandmark(World var0, String var1) {
      if (var0 != null && var0.gen.landmarks != null) {
         StructureLoader.Landmark var2 = var0.gen.landmarks.get(var1);
         if (var2 == null) {
            return null;
         } else {
            TemplateManager.Template var3 = new TemplateManager.Template();
            var3.key = var2.key;
            var3.name = var2.key;
            var3.w = var2.w;
            var3.h = var2.h;
            var3.d = var2.d;

            for (int var4 = 0; var4 < var2.count; var4++) {
               var3.cells
                  .add(
                     new int[]{
                        var2.cellX[var4],
                        var2.cellY[var4],
                        var2.cellZ[var4],
                        var2.matBlocks[var2.cellMat[var4]] & 0xFF,
                        var2.cellForm[var4] & 63 | (var2.cellOrient[var4] & 63) << 6
                     }
                  );
            }

            return var3;
         }
      } else {
         return null;
      }
   }

   public String command(String[] var1, World var2, Player var3, GameState var4) {
      String var5 = var1.length < 2 ? "list" : var1[1].toLowerCase();
      switch (var5) {
         case "list":
            StringBuilder var28 = new StringBuilder("templates: ");

            for (TemplateManager.Template var34 : this.all()) {
               var28.append(var34.key)
                  .append(var34.builtin ? "*" : "")
                  .append(" (")
                  .append(var34.w)
                  .append("x")
                  .append(var34.h)
                  .append("x")
                  .append(var34.d)
                  .append(")  ");
            }

            return var28 + "| * = built-in  (/template load <name>, pos1/pos2/save <name>)";
         case "pos1":
            int[] var27 = new int[]{(int)Math.floor(var3.x), (int)Math.floor(var3.y), (int)Math.floor(var3.z)};
            this.sel1 = var27;
            return "corner 1 set at " + var27[0] + "," + var27[1] + "," + var27[2];
         case "pos2":
            int[] var26 = new int[]{(int)Math.floor(var3.x), (int)Math.floor(var3.y), (int)Math.floor(var3.z)};
            this.sel2 = var26;
            return "corner 2 set at " + var26[0] + "," + var26[1] + "," + var26[2];
         case "save":
            if (var1.length < 3) {
               return "/template save <name>";
            } else {
               if (this.sel1 != null && this.sel2 != null) {
                  String var25 = var1[2].toLowerCase().replaceAll("[^a-z0-9_]", "");
                  if (var25.isEmpty()) {
                     return "bad name";
                  }

                  TemplateManager.Template var30 = this.capture(this.sel1, this.sel2, var2);
                  if (var30 == null) {
                     return "region capture failed";
                  }

                  var30.key = var25;
                  var30.name = var25;
                  this.templates.removeIf(var1x -> var1x.key.equals(var25));
                  this.templates.add(var30);

                  try {
                     Path var33 = Path.of("templates");
                     Files.createDirectories(var33);
                     Files.writeString(var33.resolve(var25 + ".json"), this.serialize(var30));
                     return "saved '"
                        + var25
                        + "' ("
                        + var30.w
                        + "x"
                        + var30.h
                        + "x"
                        + var30.d
                        + ", "
                        + var30.cells.size()
                        + " cells, shapes+machines included)";
                  } catch (Exception var22) {
                     return "save failed: " + var22;
                  }
               }

               return "set both corners first (/template pos1, /template pos2)";
            }
         case "load":
            if (var1.length < 3) {
               return "/template load <name>";
            } else {
               TemplateManager.Template var24 = null;

               for (TemplateManager.Template var32 : this.all()) {
                  if (var32.key.equals(var1[2].toLowerCase())) {
                     var24 = var32;
                     break;
                  }
               }

               if (var24 == null) {
                  return "unknown template (see /template list)";
               } else {
                  this.selected = var24;
                  this.ghostRot = 0;
                  this.ghostYOffset = 0;
                  return "selected '" + var24.key + "' - RMB (creative) stamps at the cursor; R rotates, Shift+Wheel vertical offset";
               }
            }
         case "delete":
            if (var1.length < 3) {
               return "/template delete <name>";
            } else {
               boolean var23 = this.templates.removeIf(var1x -> var1x.key.equals(var1[2].toLowerCase()));
               if (var23) {
                  try {
                     Files.deleteIfExists(Path.of("templates", var1[2].toLowerCase() + ".json"));
                  } catch (Exception var21) {
                  }

                  return "deleted";
               }

               return "unknown template";
            }
         case "undo":
            if (this.undo.isEmpty()) {
               return "nothing to undo";
            }

            Object[] var8 = this.undo.pop();
            TemplateManager.Template var9 = (TemplateManager.Template)var8[5];
            int var10 = (Integer)var8[3];
            int var11 = (Integer)var8[4];
            int var12 = (Integer)var8[0];
            int var13 = (Integer)var8[1];
            int var14 = (Integer)var8[2];

            for (int var15 = 0; var15 < var9.w; var15++) {
               for (int var16 = 0; var16 < var9.d; var16++) {
                  for (int var17 = 0; var17 < var9.h; var17++) {
                     int var18 = var12 + rotX(var15, var16, var10, var9.w, var9.d);
                     int var19 = var14 + rotZ(var15, var16, var10, var9.w, var9.d);
                     Chunk var20 = var2.chunkAt(var18, var19);
                     if (var20 != null) {
                        var20.setBlockRaw(var18 & 15, var13 + var17 + var11, var19 & 15, 0);
                        var20.setShape(var18 & 15, var13 + var17 + var11, var19 & 15, 0);
                        var20.markDirty();
                     }
                  }
               }
            }

            return "undone (" + this.undo.size() + " undo levels left)";
         case "clear":
            this.selected = null;
            this.ghostAt = null;
            return "selection cleared";
         default:
            return "usage: /template list|pos1|pos2|save|load|delete|undo|clear";
      }
   }

   private TemplateManager.Template capture(int[] var1, int[] var2, World var3) {
      int var4 = Math.min(var1[0], var2[0]);
      int var5 = Math.max(var1[0], var2[0]);
      int var6 = Math.max(1, Math.min(var1[1], var2[1]));
      int var7 = Math.min(254, Math.max(var1[1], var2[1]));
      int var8 = Math.min(var1[2], var2[2]);
      int var9 = Math.max(var1[2], var2[2]);
      if (var5 - var4 <= 48 && var7 - var6 <= 48 && var9 - var8 <= 48) {
         TemplateManager.Template var10 = new TemplateManager.Template();
         var10.w = var5 - var4 + 1;
         var10.h = var7 - var6 + 1;
         var10.d = var9 - var8 + 1;

         for (int var11 = var4; var11 <= var5; var11++) {
            for (int var12 = var6; var12 <= var7; var12++) {
               for (int var13 = var8; var13 <= var9; var13++) {
                  int var14 = var3.getBlock(var11, var12, var13);
                  if (var14 > 0) {
                     int var15 = var3.shapeAt(var11, var12, var13);
                     var10.cells.add(new int[]{var11 - var4, var12 - var6, var13 - var8, var14, var15});
                  }
               }
            }
         }

         return var10;
      } else {
         return null;
      }
   }

   private String serialize(TemplateManager.Template var1) {
      JsonObject var2 = new JsonObject();
      var2.addProperty("key", var1.key);
      var2.addProperty("name", var1.name);
      JsonArray var3 = new JsonArray();
      var3.add(var1.w);
      var3.add(var1.h);
      var3.add(var1.d);
      var2.add("size", var3);
      JsonArray var4 = new JsonArray();

      for (int[] var6 : var1.cells) {
         JsonArray var7 = new JsonArray();
         var7.add(var6[0]);
         var7.add(var6[1]);
         var7.add(var6[2]);
         var7.add(var6[3]);
         var7.add(var6[4]);
         var4.add(var7);
      }

      var2.add("cells", var4);
      return new Gson().toJson(var2);
   }

   private static int rotX(int var0, int var1, int var2, int var3, int var4) {
      return switch (var2 & 3) {
         case 1 -> var1;
         case 2 -> var3 - 1 - var0;
         case 3 -> var4 - 1 - var1;
         default -> var0;
      };
   }

   private static int rotZ(int var0, int var1, int var2, int var3, int var4) {
      return switch (var2 & 3) {
         case 1 -> var3 - 1 - var0;
         case 2 -> var4 - 1 - var1;
         case 3 -> var1;
         default -> var1;
      };
   }

   private static int rotShape(int var0, int var1) {
      if (var0 == 0) {
         return 0;
      } else {
         int var2 = var0 & 63;
         int var3 = var0 >> 6 & 63;
         int var4 = var3 + var1 & 3;
         var3 = var3 & -4 | var4;
         return var2 | var3 << 6;
      }
   }

   public String stampAt(World var1, int var2, int var3, int var4) {
      if (this.selected == null) {
         return "no template selected (/template load <name>)";
      } else {
         TemplateManager.Template var5 = this.selected;
         int var6 = 0;

         for (int[] var8 : var5.cells) {
            int var9 = var2 + rotX(var8[0], var8[2], this.ghostRot, var5.w, var5.d);
            int var10 = var4 + rotZ(var8[0], var8[2], this.ghostRot, var5.w, var5.d);
            int var11 = var3 + var8[1] + this.ghostYOffset;
            Chunk var12 = var1.chunkAt(var9, var10);
            if (var12 != null) {
               int var13 = var9 & 15;
               int var14 = var10 & 15;
               if (var11 > 0 && var11 < 256) {
                  var12.setBlockRaw(var13, var11, var14, var8[3]);
                  var12.setShape(var13, var11, var14, rotShape(var8[4], this.ghostRot));
                  var12.markDirty();
                  var1.voxelDirty.add(Chunk.key(var12.cx, var12.cz));
                  var6++;
               }
            }
         }

         if (var6 <= 0) {
            return "chunk not loaded";
         } else {
            this.undo.push(new Object[]{var2, var3, var4, this.ghostRot, this.ghostYOffset, var5});

            while (this.undo.size() > 5) {
               this.undo.pop();
            }

            return "stamped '" + var5.key + "' (" + var6 + " cells; /template undo)";
         }
      }
   }

   public Map<Integer, int[]> materialsNeeded(TemplateManager.Template var1, PlayerInventory var2) {
      HashMap<Integer, int[]> var3 = new HashMap<>();

      for (int[] var5 : var1.cells) {
         int var6 = var5[3];
         var3.computeIfAbsent(var6, var0 -> new int[]{0})[0]++;
      }

      for (Entry<Integer, int[]> var9 : new ArrayList<>(var3.entrySet())) {
         int var10 = var2.countOf((Integer)var9.getKey());
         int var7 = ((int[])var9.getValue())[0] - var10;
         ((int[])var9.getValue())[0] = Math.max(0, var7);
      }

      return var3;
   }

   public static final class Template {
      public String key = "template";
      public String name = "Template";
      public int w;
      public int h;
      public int d;
      public List<int[]> cells = new ArrayList<>();
      public boolean builtin;
   }
}
