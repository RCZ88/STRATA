package bf.entity;

import bf.gfx.DesignBridge;
import bf.util.Rng;
import bf.world.World;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.Reader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/** STRATA 1.0 spawn tables (worldgen/spawns.json). Every stratum's base mob,
 * wildlife and dark-spawn roster is data-driven; rigs resolve through
 * DesignBridge.mobModel() so an unfinished rig falls back to its canon parent
 * (swapping in the finished boxmodel later needs zero code change). Mobs whose
 * entry carries release:deferred are catalog-only (Rule 1: never block on art). */
public final class SpawnTables {
   public static final String FORMAT = "strata.spawns.v1";
   private static volatile SpawnTables instance;
   private final Map<String, Def> defs = new HashMap<>();
   private final Map<Integer, List<String>> strataBase = new HashMap<>();
   private final Map<Integer, List<String>> strataWildlife = new HashMap<>();
   private final Map<Integer, List<String>> strataDark = new HashMap<>();
   private final Map<Integer, List<String>> strataSpecial = new HashMap<>();
   public int capBasePerKind = 3;
   public int capWildlife = 5;
   public int capScuttler = 2;
   public int capWeldHoundPack = 2;
   public boolean loaded;

   public static final class Def {
      public final String id;
      public final Mob.Kind kind;
      public final String model;
      public final String fallback;
      public final float hp;
      public final float poise;
      public final int damage;
      public final float speed;
      public final boolean hostile;
      public final String role;
      public final String release;
      public final int lightEmit;
      public final Set<String> flags;

      Def(String id, Mob.Kind kind, String model, String fallback, float hp, float poise, int damage, float speed,
          boolean hostile, String role, String release, int lightEmit, Set<String> flags) {
         this.id = id;
         this.kind = kind;
         this.model = model;
         this.fallback = fallback;
         this.hp = hp;
         this.poise = poise;
         this.damage = damage;
         this.speed = speed;
         this.hostile = hostile;
         this.role = role;
         this.release = release;
         this.lightEmit = lightEmit;
         this.flags = flags;
      }

      public boolean flag(String var1) {
         return this.flags.contains(var1);
      }

      public boolean released() {
         return "1.0".equals(this.release);
      }
   }

   private SpawnTables() {
      try {
         Reader var1 = open();
         if (var1 != null) {
            this.parse(JsonParser.parseReader(var1).getAsJsonObject());
            var1.close();
         }
      } catch (Exception var2) {
         System.err.println("[spawns] failed to load spawns.json: " + var2);
      }
   }

   private static Reader open() throws Exception {
      Path var0 = Path.of("worldgen", "spawns.json");
      if (Files.exists(var0)) {
         return Files.newBufferedReader(var0, StandardCharsets.UTF_8);
      } else {
         var0 = Path.of("src", "main", "resources", "worldgen", "spawns.json");
         if (Files.exists(var0)) {
            return Files.newBufferedReader(var0, StandardCharsets.UTF_8);
         } else {
            var0 = Path.of("resources", "worldgen", "spawns.json");
            if (Files.exists(var0)) {
               return Files.newBufferedReader(var0, StandardCharsets.UTF_8);
            }
         }
      }

      java.io.InputStream var1 = SpawnTables.class.getResourceAsStream("/worldgen/spawns.json");
      return var1 == null ? null : new java.io.InputStreamReader(var1, StandardCharsets.UTF_8);
   }

   private void parse(JsonObject var1) {
      JsonArray var2 = var1.getAsJsonArray("mobs");

      for (int var3 = 0; var3 < var2.size(); var3++) {
         JsonObject var4 = var2.get(var3).getAsJsonObject();
         String var5 = var4.get("id").getAsString();
         Mob.Kind var6 = Mob.Kind.valueOf(var4.get("kind").getAsString());
         Set<String> var7 = new HashSet<>();
         if (var4.has("flags")) {
            for (JsonElement var8 : var4.getAsJsonArray("flags")) {
               var7.add(var8.getAsString());
            }
         }

         Def var9 = new Def(
            var5,
            var6,
            var4.get("model").getAsString(),
            var4.get("fallback").getAsString(),
            var4.has("hp") ? var4.get("hp").getAsFloat() : 20.0F,
            var4.has("poise") ? var4.get("poise").getAsFloat() : 20.0F,
            var4.has("damage") ? var4.get("damage").getAsInt() : 2,
            var4.has("speed") ? var4.get("speed").getAsFloat() : 0.15F,
            !var4.has("hostile") || var4.get("hostile").getAsBoolean(),
            var4.has("role") ? var4.get("role").getAsString() : "base",
            var4.has("release") ? var4.get("release").getAsString() : "1.0",
            var4.has("lightEmit") ? var4.get("lightEmit").getAsInt() : 0,
            var7
         );
         this.defs.put(var5, var9);
      }

      JsonObject var10 = var1.getAsJsonObject("strata");

      for (Map.Entry<String, JsonElement> var11 : var10.entrySet()) {
         int var12 = Integer.parseInt(var11.getKey());
         JsonObject var13 = var11.getValue().getAsJsonObject();
         this.strataBase.put(var12, strings(var13, "base"));
         this.strataWildlife.put(var12, strings(var13, "wildlife"));
         this.strataDark.put(var12, strings(var13, "dark"));
         this.strataSpecial.put(var12, strings(var13, "special"));
      }

      if (var1.has("caps")) {
         JsonObject var14 = var1.getAsJsonObject("caps");
         this.capBasePerKind = var14.has("basePerKind") ? var14.get("basePerKind").getAsInt() : 3;
         this.capWildlife = var14.has("wildlife") ? var14.get("wildlife").getAsInt() : 5;
         this.capScuttler = var14.has("scuttler") ? var14.get("scuttler").getAsInt() : 2;
         this.capWeldHoundPack = var14.has("weldHoundPack") ? var14.get("weldHoundPack").getAsInt() : 2;
      }

      this.loaded = true;
   }

   private static List<String> strings(JsonObject var0, String var1) {
      List<String> var2 = new ArrayList<>();
      if (var0.has(var1)) {
         for (JsonElement var4 : var0.getAsJsonArray(var1)) {
            var2.add(var4.getAsString());
         }
      }

      return var2;
   }

   public static SpawnTables get() {
      SpawnTables var0 = instance;
      if (var0 == null) {
         synchronized (SpawnTables.class) {
            if (instance == null) {
               instance = new SpawnTables();
            }

            var0 = instance;
         }
      }

      return var0;
   }

   public static void reload() {
      instance = new SpawnTables();
   }

   public Def def(String var1) {
      return this.defs.get(var1);
   }

   public Map<String, Def> defs() {
      return this.defs;
   }

   public List<String> base(int var1) {
      return this.released(this.strataBase.getOrDefault(var1, List.of()));
   }

   public List<String> wildlife(int var1) {
      return this.released(this.strataWildlife.getOrDefault(var1, List.of()));
   }

   public List<String> dark(int var1) {
      return this.released(this.strataDark.getOrDefault(var1, List.of()));
   }

   public List<String> special(int var1) {
      return this.released(this.strataSpecial.getOrDefault(var1, List.of()));
   }

   private List<String> released(List<String> var1) {
      List<String> var2 = new ArrayList<>();

         for (String var4 : var1) {
            Def var5 = this.defs.get(var4);
            if (var5 == null) {
               System.err.println("[spawns] unknown mob id in table: " + var4);
            } else if (var5.released()) {
               var2.add(var4);
            }
         }

      return var2;
   }

   /** Rig resolution: own key if the artist shipped it, else the canon fallback. */
   public String modelFor(DesignBridge var1, String var2) {
      Def var3 = this.defs.get(var2);
      if (var3 != null) {
         if (var1 == null) {
            return var3.fallback;
         }

         if (var1.model(var3.model) != null) {
            return var3.model;
         }

         return var3.fallback;
      } else {
         return var2;
      }
   }

   /** true when the mob id is 1.0-released (deferred/post-1.0 entries never spawn) */
   public boolean spawnable(String var1) {
      Def var2 = this.defs.get(var1);
      return var2 != null && var2.released();
   }

   public List<String> deferredIds() {
      List<String> var1 = new ArrayList<>();

      for (Def var3 : this.defs.values()) {
         if (!var3.released()) {
            var1.add(var3.id);
         }
      }

      return var1;
   }

   /** Factory: class-backed mobs keep their bespoke AI; the rest ride StrataMob. */
   public Mob create(String var1, double var2, double var4, double var6, Rng var8) {
      Def var9 = this.defs.get(var1);
      if (var9 == null) {
         return null;
      } else {
         return switch (var1) {
            case "moss_stalker" -> new MossStalker(var2, var4, var6, var8);
            case "slag_hound" -> new SlagHound(var2, var4, var6, var8);
            case "gloom_lurker" -> new GloomLurker(var2, var4, var6, var8);
            case "wildlife_cinder_beetle" -> new Wildlife(var2, var4, var6, var8);
            case "weld_hound" -> new WeldHound(var2, var4, var6, var8);
            default -> new StrataMob(var9, var2, var4, var6, var8);
         };
      }
   }

   /** How many of this id are live (for cap checks). */
   public int count(List<Mob> var1, String var2) {
      int var3 = 0;

      for (Mob var5 : var1) {
         if (var5 instanceof StrataMob var6 && var6.spawnId.equals(var2)) {
            var3++;
         } else if (var5 instanceof WeldHound && var2.equals("weld_hound")) {
            var3++;
         } else if (var5 instanceof MossStalker && var2.equals("moss_stalker")) {
            var3++;
         } else if (var5 instanceof SlagHound && !(var5 instanceof WeldHound) && var2.equals("slag_hound")) {
            var3++;
         } else if (var5 instanceof GloomLurker && var2.equals("gloom_lurker")) {
            var3++;
         } else if (var5 instanceof Wildlife && var2.equals("wildlife_cinder_beetle")) {
            var3++;
         }
      }

      return var3;
   }

   public static Mob.Kind kindOf(String var0) {
      SpawnTables.Def var1 = get().def(var0);
      return var1 == null ? null : var1.kind;
   }
}
