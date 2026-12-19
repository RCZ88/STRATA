package bf.game;

import bf.world.save.WorldStateLedger;
import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map.Entry;

public final class CampaignStateMachine {
   private final List<CampaignStateMachine.Milestone> milestones = new ArrayList<>();

   private CampaignStateMachine() {
   }

   public static CampaignStateMachine load() {
      CampaignStateMachine var0 = new CampaignStateMachine();

      try (InputStream var1 = CampaignStateMachine.class.getResourceAsStream("/worldgen/campaign_milestones.json")) {
         if (var1 == null) {
            throw new IllegalStateException("campaign_milestones.json missing from classpath");
         }

         JsonObject var2 = (JsonObject)new Gson().fromJson(new String(var1.readAllBytes(), StandardCharsets.UTF_8), JsonObject.class);

         for (JsonElement var4 : var2.getAsJsonArray("milestones")) {
            JsonObject var5 = var4.getAsJsonObject();
            CampaignStateMachine.Milestone var6 = new CampaignStateMachine.Milestone();
            var6.id = var5.get("id").getAsString();
            var6.name = var5.has("name") ? var5.get("name").getAsString() : var6.id;
            var6.act = var5.has("act") ? var5.get("act").getAsInt() : 1;
            var6.flavor = var5.has("flavor") ? var5.get("flavor").getAsString() : "";
            JsonObject var7 = var5.getAsJsonObject("trigger");
            var6.triggerKind = var7.has("kind") ? var7.get("kind").getAsString() : "ledger_bool";
            var6.triggerKey = var7.has("key") ? var7.get("key").getAsString() : "";
            var6.triggerValue = var7.has("value") ? var7.get("value").getAsInt() : 1;
            if (var5.has("sets")) {
               for (Entry var9 : var5.getAsJsonObject("sets").entrySet()) {
                  var6.sets.add(new String[]{(String)var9.getKey(), ((JsonElement)var9.getValue()).getAsString()});
               }
            }

            if (var5.has("unlocks")) {
               for (JsonElement var14 : var5.getAsJsonArray("unlocks")) {
                  var6.unlocks.add(var14.getAsString());
               }
            }

            var0.milestones.add(var6);
         }
      } catch (Exception var12) {
         System.err.println("[campaign] milestone JSON failed: " + var12);
      }

      return var0;
   }

   public int size() {
      return this.milestones.size();
   }

   public List<CampaignStateMachine.Milestone> all() {
      return this.milestones;
   }

   public CampaignStateMachine.Milestone milestone(String var1) {
      for (CampaignStateMachine.Milestone var3 : this.milestones) {
         if (var3.id.equals(var1)) {
            return var3;
         }
      }

      return null;
   }

   public CampaignStateMachine.Milestone milestone(int var1) {
      return this.milestones.get(Math.clamp((long)var1, 0, this.milestones.size() - 1));
   }

   public static String completionKey(CampaignStateMachine.Milestone var0) {
      return "campaign.milestone." + var0.id;
   }

   public boolean fired(CampaignStateMachine.Milestone var1, WorldStateLedger var2) {
      return var2.getBool(completionKey(var1));
   }

   public boolean triggerSatisfied(CampaignStateMachine.Milestone var1, WorldStateLedger var2) {
      String var3 = var1.triggerKind;
      switch (var3) {
         case "ledger_bool":
            return var2.getBool(var1.triggerKey);
         case "int_at_least":
            return var2.getInt(var1.triggerKey, 0) >= var1.triggerValue;
         default:
            return false;
      }
   }

   public int evaluate(WorldStateLedger var1) {
      int var2 = 0;

      for (CampaignStateMachine.Milestone var4 : this.milestones) {
         if (!this.fired(var4, var1) && this.triggerSatisfied(var4, var1)) {
            this.fire(var4, var1);
            var2++;
         }
      }

      return var2;
   }

   public void fire(CampaignStateMachine.Milestone var1, WorldStateLedger var2) {
      if (!this.fired(var1, var2)) {
         for (String[] var4 : var1.sets) {
            String var5 = var4[0];
            String var6 = var4[1];
            if (var6.startsWith("int:")) {
               var2.setInt(var5, Integer.parseInt(var6.substring(4)));
            } else if (var6.startsWith("str:")) {
               var2.setString(var5, var6.substring(4));
            } else {
               var2.setBool(var5, true);
            }
         }

         for (String var8 : var1.unlocks) {
            var2.setBool(var8, true);
         }

         var2.setBool(completionKey(var1), true);
         Crafting.refreshEra(var2);
      }
   }

   public static final class Milestone {
      public String id = "";
      public String name = "";
      public String flavor = "";
      public int act = 1;
      public String triggerKind = "ledger_bool";
      public String triggerKey = "";
      public int triggerValue = 1;
      public final List<String[]> sets = new ArrayList<>();
      public final List<String> unlocks = new ArrayList<>();
   }
}
