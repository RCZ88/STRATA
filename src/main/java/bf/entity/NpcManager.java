package bf.entity;

import bf.game.GameState;
import bf.gfx.DesignBridge;
import bf.util.Rng;
import bf.world.World;
import bf.world.save.WorldStateLedger;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/** STRATA 1.0 Phase 5 NPC director. Loads story/npcs.json + story/dialogue.json,
 * materializes NPCs lazily when their home chunk generates, migrates UNIT-07 to
 * the hub after the Bramble Sentinel falls, unseals Okafor after the Leviathan
 * and the Sol Remnant after Solis-Zero, and plays dialogue through the radio
 * subtitle channel. The Remnant's final interaction writes the endgame
 * philosophy choice into the ledger (night.philosophy), which the night-debt
 * system already reads live. */
public final class NpcManager {
   public static volatile NpcManager ACTIVE;
   private final Map<String, NpcDef> defs = new HashMap<>();
   private final Map<String, List<String>> dialogue = new HashMap<>();
   private final List<NpcEntity> npcs = new ArrayList<>();
   private final Map<String, Integer> lineIndex = new HashMap<>();
   private final Rng rng = new Rng(917325113L);
   public String choicePrompt;
   public String choiceRekindle;
   public String choiceHarvest;
   public String choiceAlready;
   private World world;
   private WorldStateLedger ledger;
   private double hubX;
   private double hubZ;
   private int ensureCd;
   public boolean loaded;

   public static final class NpcDef {
      public final String id;
      public final String name;
      public final String model;
      public final String fallback;
      public final float scale;
      public final String home;
      public final int[] offset;
      public final int yaw;
      public final String gate;
      public final String migrateGate;
      public final String migrateHome;
      public final int[] migrateOffset;
      public final boolean offersChoice;

      NpcDef(String id, String name, String model, String fallback, float scale, String home, int[] offset, int yaw,
             String gate, String migrateGate, String migrateHome, int[] migrateOffset, boolean offersChoice) {
         this.id = id;
         this.name = name;
         this.model = model;
         this.fallback = fallback;
         this.scale = scale;
         this.home = home;
         this.offset = offset;
         this.yaw = yaw;
         this.gate = gate;
         this.migrateGate = migrateGate;
         this.migrateHome = migrateHome;
         this.migrateOffset = migrateOffset;
         this.offersChoice = offersChoice;
      }
   }

   public NpcManager() {
      try {
         java.io.Reader var1 = open("/story/npcs.json");
         if (var1 != null) {
            JsonObject var2 = JsonParser.parseReader(var1).getAsJsonObject();
            var1.close();
            JsonArray var3 = var2.getAsJsonArray("npcs");

            for (int var4 = 0; var4 < var3.size(); var4++) {
               JsonObject var5 = var3.get(var4).getAsJsonObject();
               this.defs.put(
                  var5.get("id").getAsString(),
                  new NpcDef(
                     var5.get("id").getAsString(),
                     var5.get("name").getAsString(),
                     var5.get("model").getAsString(),
                     var5.get("fallback").getAsString(),
                     var5.has("scale") ? var5.get("scale").getAsFloat() : 1.0F,
                     var5.get("home").getAsString(),
                     ints(var5, "offset"),
                     var5.has("yaw") ? var5.get("yaw").getAsInt() : 0,
                     var5.has("gate") && !var5.get("gate").isJsonNull() ? var5.get("gate").getAsString() : null,
                     var5.has("migrateGate") ? var5.get("migrateGate").getAsString() : null,
                     var5.has("migrateHome") ? var5.get("migrateHome").getAsString() : null,
                     var5.has("migrateOffset") ? ints(var5, "migrateOffset") : new int[]{0, 0},
                     var5.has("offersChoice")
                  )
               );
            }

            this.loaded = true;
         }

         java.io.Reader var6 = open("/story/dialogue.json");
         if (var6 != null) {
            JsonObject var7 = JsonParser.parseReader(var6).getAsJsonObject();
            var6.close();

            for (Map.Entry<String, JsonElement> var8 : var7.getAsJsonObject("npcs").entrySet()) {
               List<String> var9 = new ArrayList<>();

               for (JsonElement var10 : var8.getValue().getAsJsonArray()) {
                  var9.add(var10.getAsString());
               }

               this.dialogue.put(var8.getKey(), var9);
            }

            if (var7.has("choice")) {
               JsonObject var11 = var7.getAsJsonObject("choice");
               this.choicePrompt = var11.has("prompt") ? var11.get("prompt").getAsString() : null;
               this.choiceRekindle = var11.has("rekindle") ? var11.get("rekindle").getAsString() : null;
               this.choiceHarvest = var11.has("harvest") ? var11.get("harvest").getAsString() : null;
               this.choiceAlready = var11.has("already") ? var11.get("already").getAsString() : null;
            }
         }
      } catch (Exception var12) {
         System.err.println("[npc] failed to load story JSONs: " + var12);
      }
   }

   private static int[] ints(JsonObject var0, String var1) {
      JsonArray var2 = var0.getAsJsonArray(var1);
      return new int[]{var2.get(0).getAsInt(), var2.get(1).getAsInt()};
   }

   private static java.io.Reader open(String var0) throws Exception {
      Path var1 = Path.of("src", "main", "resources", var0.substring(1));
      if (Files.exists(var1)) {
         return Files.newBufferedReader(var1, StandardCharsets.UTF_8);
      } else {
         var1 = Path.of("resources", var0.substring(1));
         if (Files.exists(var1)) {
            return Files.newBufferedReader(var1, StandardCharsets.UTF_8);
         }
      }

      InputStream var2 = NpcManager.class.getResourceAsStream(var0);
      return var2 == null ? null : new InputStreamReader(var2, StandardCharsets.UTF_8);
   }

   public void attach(World world, WorldStateLedger ledger, double hubX, double hubZ) {
      this.world = world;
      this.ledger = ledger;
      this.hubX = hubX;
      this.hubZ = hubZ;
      this.npcs.clear();
      this.lineIndex.clear();
      ACTIVE = this;
   }

   public List<NpcEntity> npcs() {
      return this.npcs;
   }

   public NpcDef def(String var1) {
      return this.defs.get(var1);
   }

   public Map<String, NpcDef> defs() {
      return this.defs;
   }

   public List<String> lines(String var1) {
      return this.dialogue.get(var1);
   }

   /** the concrete rig (own key if shipped, fallback otherwise) */
   public String modelFor(DesignBridge var1, NpcDef var2) {
      if (var1 != null && var1.model(var2.model) != null) {
         return var2.model;
      } else {
         return var2.fallback;
      }
   }

   private double[] anchor(String var1) {
      if ("hub".equals(var1)) {
         return new double[]{this.hubX, this.hubZ};
      } else {
         double[] var2 = bf.world.PropPlacer.siteAnchor(var1);
         return var2 != null ? var2 : new double[]{this.hubX, this.hubZ};
      }
   }

   private boolean gateOpen(String var1) {
      return var1 == null || this.ledger != null && this.ledger.getBool(var1);
   }

   /** per-second: materialize NPCs whose home chunk exists, apply migrations and gates. */
   public void ensureSpawned(DesignBridge var1) {
      if (this.world == null) {
         return;
      }

      for (NpcDef var2 : this.defs.values()) {
         boolean var3 = this.gateOpen(var2.gate);
         String var4 = var2.home;
         int[] var5 = var2.offset;
         int var6 = var2.yaw;
         if (var2.migrateGate != null && this.ledger != null && this.ledger.getBool(var2.migrateGate)) {
            var4 = var2.migrateHome;
            var5 = var2.migrateOffset;
         }

         NpcEntity var7 = this.find(var2.id);
         if (var7 != null && !var3) {
            this.npcs.remove(var7);
            continue;
         }

         if (!var3) {
            continue;
         }

         if (var7 != null && var4.equals(var2.home)) {
            continue;
         }

         if (var7 != null) {
            // migration: re-home to the new anchor
            double[] var8 = this.anchor(var4);
            double var9 = var8[0] + var5[0];
            double var11 = var8[1] + var5[1];
            if (this.world.chunkAt((int)Math.floor(var9), (int)Math.floor(var11)) == null) {
               continue;
            }

            var7.x = var7.px = var9 + 0.5;
            var7.z = var7.pz = var11 + 0.5;
            var7.y = var7.py = this.surfaceAt(var9, var11) + 1.0;
            var7.homeX = var7.x;
            var7.homeY = var7.y;
            var7.homeZ = var7.z;
            continue;
         }

         double[] var13 = this.anchor(var4);
         double var14 = var13[0] + var5[0];
         double var16 = var13[1] + var5[1];
         if (this.world.chunkAt((int)Math.floor(var14), (int)Math.floor(var16)) == null) {
            continue;
         }

         double var18 = this.surfaceAt(var14, var16);
         if (var18 < 4.0) {
            continue;
         }

         this.npcs.add(
            new NpcEntity(var2.id, var2.name, this.modelFor(var1, var2), var2.scale, var14 + 0.5, var18 + 1.0, var16 + 0.5, var6, this.rng)
         );
      }
   }

   private double surfaceAt(double var1, double var3) {
      int var5 = (int)Math.floor(var1);
      int var6 = (int)Math.floor(var3);

      for (int var7 = 200; var7 > 4; var7--) {
         if (this.world.getBlock(var5, var7, var6) != 0) {
            return var7;
         }
      }

      return -1.0;
   }

   public NpcEntity find(String var1) {
      for (NpcEntity var3 : this.npcs) {
         if (var3.npcId.equals(var1)) {
            return var3;
         }
      }

      return null;
   }

   public void tick(World var1, Player var2) {
      for (int var3 = 0; var3 < this.npcs.size(); var3++) {
         NpcEntity var4 = this.npcs.get(var3);
         double var5 = var2.x - var4.x;
         double var7 = var2.z - var4.z;
         if (var5 * var5 + var7 * var7 <= 144.0) {
            var4.seePlayer(var2.x, var2.y, var2.z);
         } else {
            var4.playerSeen = false;
         }

         var4.mobTick(var1, var2.x, var2.y, var2.z, false);
      }

      if (--this.ensureCd <= 0) {
         this.ensureCd = 20;
         this.ensureSpawned(null);
      }
   }

   /** nearest NPC within reach of the player (interaction target) */
   public NpcEntity nearest(Player var1, double var2) {
      NpcEntity var4 = null;
      double var5 = var2 * var2;

      for (NpcEntity var7 : this.npcs) {
         double var8 = var1.x - var7.x;
         double var10 = var1.z - var7.z;
         double var12 = var8 * var8 + var10 * var10;
         if (var12 < var5) {
            var5 = var12;
            var4 = var7;
         }
      }

      return var4;
   }

   /** E-key on an NPC: play the next line; the Sol Remnant ends in the philosophy choice. */
   public void interact(NpcEntity var1, Player var2, GameState var3) {
      var1.markTalked();
      List<String> var4 = this.dialogue.get(var1.npcId);
      if (var4 == null || var4.isEmpty()) {
         bf.game.Barks.pushRadio(var1.displayName, "...", 3.0);
         return;
      }

      Integer var5 = this.lineIndex.get(var1.npcId);
      int var6 = var5 == null ? 0 : var5;
      if (var6 >= var4.size()) {
         var6 = 0;
      }

      String var7 = var4.get(var6);
      this.lineIndex.put(var1.npcId, var6 + 1);
      bf.game.Barks.pushRadio(var1.displayName, var7, 5.0);
      NpcDef var8 = this.defs.get(var1.npcId);
      if (var8 != null && var8.offersChoice && this.ledger != null) {
         String var9 = this.ledger.getString("night.philosophy", "neutral");
         if (!"neutral".equals(var9)) {
            if (var6 == var4.size() - 1) {
               bf.game.Barks.pushRadio(var1.displayName, this.choiceAlready != null ? this.choiceAlready : "THE CHOICE IS WRITTEN.", 4.0);
            }

            return;
         }

         if (var6 == var4.size() - 1) {
            if (var2.sneak) {
               this.ledger.setString("night.philosophy", "harvest");
               if (var3 != null) {
                  var3.toast("PHILOSOPHY CHOSEN: HARVEST - DEEP NIGHT, RICH SALVAGE");
               }

               bf.game.Barks.pushRadio(var1.displayName, this.choiceHarvest, 6.0);
            } else {
               this.ledger.setString("night.philosophy", "rekindle");
               if (var3 != null) {
                  var3.toast("PHILOSOPHY CHOSEN: REKINDLE - DAWN COMES SOONER");
               }

               bf.game.Barks.pushRadio(var1.displayName, this.choiceRekindle, 6.0);
            }
         }
      }
   }
}
