package bf.world.save;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;

public final class WorldStateLedger {
   public static final String PREFIX_CLEARANCE = "clearance.tier";
   public static final String PREFIX_POI = "poi.cleared.";
   public static final String PREFIX_BOSS = "boss.defeated.";
   public static final String PREFIX_RECIPE = "recipe.unlocked.";
   public static final String PREFIX_BLUEPRINT = "blueprint.unlocked.";
   public static final String PREFIX_POI_LOOT = "poi.loot.";
   public static final String KEY_FOUNDRY_DEFEAT = "boss.defeated.foundry.";
   public static final String KEY_FORGE_DEFEAT = "boss.defeated.forge.";
   private final Map<String, WorldStateLedger.Entry> map = new HashMap<>();
   private final List<WorldStateLedger.Listener> listeners = new CopyOnWriteArrayList<>();

   public void addListener(WorldStateLedger.Listener var1) {
      if (var1 != null && !this.listeners.contains(var1)) {
         this.listeners.add(var1);
      }
   }

   public void removeListener(WorldStateLedger.Listener var1) {
      this.listeners.remove(var1);
   }

   private void fire(String var1, WorldStateLedger.Entry var2) {
      for (WorldStateLedger.Listener var4 : this.listeners) {
         try {
            var4.onLedgerChange(var1, var2.type, var2.vNum, var2.vStr);
         } catch (Throwable var6) {
         }
      }
   }

   public int getInt(String var1, int var2) {
      WorldStateLedger.Entry var3 = this.map.get(var1);
      return var3 == null ? var2 : (int)var3.vNum;
   }

   public void setInt(String var1, int var2) {
      WorldStateLedger.Entry var3 = new WorldStateLedger.Entry("int", (double)var2, null);
      this.map.put(var1, var3);
      this.fire(var1, var3);
   }

   public boolean getBool(String var1) {
      WorldStateLedger.Entry var2 = this.map.get(var1);
      return var2 != null && var2.vNum != 0.0;
   }

   public void setBool(String var1, boolean var2) {
      WorldStateLedger.Entry var3 = new WorldStateLedger.Entry("bool", var2 ? 1.0 : 0.0, null);
      this.map.put(var1, var3);
      this.fire(var1, var3);
   }

   public String getString(String var1, String var2) {
      WorldStateLedger.Entry var3 = this.map.get(var1);
      return var3 == null ? var2 : var3.vStr;
   }

   public void setString(String var1, String var2) {
      WorldStateLedger.Entry var3 = new WorldStateLedger.Entry("str", 0.0, var2);
      this.map.put(var1, var3);
      this.fire(var1, var3);
   }

   public int increment(String var1) {
      int var2 = this.getInt(var1, 0) + 1;
      this.setInt(var1, var2);
      return var2;
   }

   public int size() {
      return this.map.size();
   }

   public boolean has(String var1) {
      return this.map.containsKey(var1);
   }

   public void remove(String var1) {
      this.map.remove(var1);
   }

   public void reset() {
      this.map.clear();
   }

   public void captureDefeats(Set<Long> var1, Set<Long> var2) {
      this.map.keySet().removeIf(var0 -> var0.startsWith("boss.defeated.foundry.") || var0.startsWith("boss.defeated.forge."));

      for (Long var4 : var1) {
         this.setQuiet("boss.defeated.foundry." + var4, "int", 1.0, null);
      }

      for (Long var6 : var2) {
         this.setQuiet("boss.defeated.forge." + var6, "int", 1.0, null);
      }
   }

   public void applyDefeats(Set<Long> var1, Set<Long> var2) {
      for (Map.Entry var4 : this.map.entrySet()) {
         if (((WorldStateLedger.Entry)var4.getValue()).type.equals("int") && ((WorldStateLedger.Entry)var4.getValue()).vNum != 0.0) {
            try {
               if (((String)var4.getKey()).startsWith("boss.defeated.foundry.")) {
                  var1.add(Long.parseLong(((String)var4.getKey()).substring("boss.defeated.foundry.".length())));
               } else if (((String)var4.getKey()).startsWith("boss.defeated.forge.")) {
                  var2.add(Long.parseLong(((String)var4.getKey()).substring("boss.defeated.forge.".length())));
               }
            } catch (NumberFormatException var6) {
            }
         }
      }
   }

   private void setQuiet(String var1, String var2, double var3, String var5) {
      this.map.put(var1, new WorldStateLedger.Entry(var2, var3, var5));
   }

   public void loadFrom(SaveManager var1, long var2) {
      this.map.clear();
      if (var1.available()) {
         try {
            for (String[] var6 : var1.readLedger(var2)) {
               String var7 = var6[0];
               String var8 = var6[1];
               Double var9 = var6[2] == null ? null : Double.parseDouble(var6[2]);
               String var10 = var6[3];
               switch (var8) {
                  case "int":
                  case "bool":
                     this.map.put(var7, new WorldStateLedger.Entry(var8, var9 == null ? 0.0 : var9, null));
                     break;
                  case "str":
                     this.map.put(var7, new WorldStateLedger.Entry(var8, 0.0, var10));
               }
            }
         } catch (Exception var13) {
            System.err.println("[ledger] load failed: " + var13);
         }
      }
   }

   void write(Connection var1, long var2) throws Exception {
      try (PreparedStatement var4 = var1.prepareStatement("DELETE FROM ledger WHERE seed = ?")) {
         var4.setLong(1, var2);
         var4.executeUpdate();
      }

      if (!this.map.isEmpty()) {
         try (PreparedStatement var12 = var1.prepareStatement("INSERT INTO ledger(seed, k, type, v_num, v_str) VALUES(?, ?, ?, ?, ?)")) {
            for (Map.Entry var6 : this.map.entrySet()) {
               var12.setLong(1, var2);
               var12.setString(2, (String)var6.getKey());
               var12.setString(3, ((WorldStateLedger.Entry)var6.getValue()).type);
               WorldStateLedger.Entry var7 = (WorldStateLedger.Entry)var6.getValue();
               if (var7.type.equals("str")) {
                  var12.setNull(4, 7);
                  var12.setString(5, var7.vStr);
               } else {
                  var12.setDouble(4, var7.vNum);
                  var12.setNull(5, 12);
               }

               var12.addBatch();
            }

            var12.executeBatch();
         }
      }
   }

   public Map<String, String[]> snapshotCopy() {
      synchronized (this.map) {
         LinkedHashMap var2 = new LinkedHashMap(this.map.size());

         for (Map.Entry var4 : this.map.entrySet()) {
            var2.put(
               (String)var4.getKey(),
               new String[]{
                  ((WorldStateLedger.Entry)var4.getValue()).type,
                  Double.toString(((WorldStateLedger.Entry)var4.getValue()).vNum),
                  ((WorldStateLedger.Entry)var4.getValue()).vStr
               }
            );
         }

         return var2;
      }
   }

   static void writeSnapshot(Connection var0, long var1, Map<String, String[]> var3) throws Exception {
      try (PreparedStatement var4 = var0.prepareStatement("DELETE FROM ledger WHERE seed = ?")) {
         var4.setLong(1, var1);
         var4.executeUpdate();
      }

      if (var3 != null && !var3.isEmpty()) {
         try (PreparedStatement var12 = var0.prepareStatement("INSERT INTO ledger(seed, k, type, v_num, v_str) VALUES(?, ?, ?, ?, ?)")) {
            for (Map.Entry var6 : var3.entrySet()) {
               String[] var7 = (String[])var6.getValue();
               var12.setLong(1, var1);
               var12.setString(2, (String)var6.getKey());
               var12.setString(3, var7[0]);
               if (var7[0].equals("str")) {
                  var12.setNull(4, 7);
                  var12.setString(5, var7[2]);
               } else {
                  var12.setDouble(4, Double.parseDouble(var7[1]));
                  var12.setNull(5, 12);
               }

               var12.addBatch();
            }

            var12.executeBatch();
         }
      }
   }

   private static final class Entry {
      final String type;
      final double vNum;
      final String vStr;

      Entry(String var1, double var2, String var4) {
         this.type = var1;
         this.vNum = var2;
         this.vStr = var4;
      }
   }

   public interface Listener {
      void onLedgerChange(String var1, String var2, double var3, String var5);
   }
}
