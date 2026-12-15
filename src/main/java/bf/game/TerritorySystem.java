package bf.game;

import bf.world.ElectricalSystem;
import bf.world.World;
import bf.world.save.WorldStateLedger;
import java.util.HashMap;
import java.util.Map;

public final class TerritorySystem {
   public static final int BLACKOUT_GRACE_TICKS = 1800;
   private final World world;
   private RegionSectorState sectors;
   private WorldStateLedger ledger;
   private final Map<String, Boolean> powered = new HashMap<>();
   private final Map<String, Boolean> hadPower = new HashMap<>();

   public TerritorySystem(World var1) {
      this.world = var1;
   }

   public void configure(RegionSectorState var1, WorldStateLedger var2) {
      this.sectors = var1;
      this.ledger = var2;
      if (var2 != null) {
         var2.addListener((var1x, var2x, var3, var5x) -> {
            if (var1x.startsWith("sector.") && var1x.endsWith(".reclaimed") && var3 != 0.0) {
               String var6 = var1x.substring("sector.".length(), var1x.length() - ".reclaimed".length());
               this.writeTier(var6, "secured");
            }
         });

         for (RegionSectorState.Sector var4 : var1.all()) {
            String var5 = this.tierOf(var4.id);
            if (var5 == null && var1.reclaimed(var2, var4.id)) {
               this.writeTier(var4.id, "secured");
            }
         }
      }
   }

   public String tierOf(String var1) {
      return this.ledger == null ? null : this.ledger.getString("sector." + var1 + ".tier", null);
   }

   public String tierAt(int var1, int var2) {
      if (this.sectors != null && this.ledger != null) {
         RegionSectorState.Sector var3 = this.sectors.sectorAt(this.world.gen.strata, var1, var2);
         if (var3 == null) {
            return "wild";
         } else {
            String var4 = this.tierOf(var3.id);
            if (var4 != null) {
               return var4;
            } else {
               return this.sectors.reclaimed(this.ledger, var3.id) ? "secured" : "wild";
            }
         }
      } else {
         return "wild";
      }
   }

   private void writeTier(String var1, String var2) {
      this.ledger.setString("sector." + var1 + ".tier", var2);
   }

   public boolean graceActiveAt(int var1, int var2) {
      if (this.sectors != null && this.ledger != null) {
         RegionSectorState.Sector var3 = this.sectors.sectorAt(this.world.gen.strata, var1, var2);
         return var3 == null ? false : this.ledger.getInt(blackoutKey(var3.id), 0) > 0;
      } else {
         return false;
      }
   }

   private static String blackoutKey(String var0) {
      return "sector." + var0 + ".blackout_remaining";
   }

   public static String blackoutEventKey(String var0) {
      return "sector." + var0 + ".event.blackout";
   }

   public void tick() {
      if (this.sectors != null && this.ledger != null) {
         this.powered.clear();
         ElectricalSystem var1 = this.world.electrical;

         for (int[] var3 : var1.knownCells.values()) {
            if (var1.isCellEnergized(var3[0], var3[1], var3[2])) {
               RegionSectorState.Sector var4 = this.sectors.sectorAt(this.world.gen.strata, var3[0], var3[2]);
               if (var4 != null) {
                  this.powered.put(var4.id, true);
               }
            }
         }

         for (RegionSectorState.Sector var8 : this.sectors.all()) {
            boolean var10 = Boolean.TRUE.equals(this.powered.get(var8.id));
            boolean var5 = Boolean.TRUE.equals(this.hadPower.get(var8.id));
            if (this.sectors.reclaimed(this.ledger, var8.id)) {
               this.writeTier(var8.id, "secured");
               this.hadPower.put(var8.id, false);
               if (this.ledger.getInt(blackoutKey(var8.id), 0) > 0) {
                  this.ledger.setInt(blackoutKey(var8.id), 0);
                  this.ledger.setBool(blackoutEventKey(var8.id), false);
               }
            } else if (var10) {
               if (!"frontier".equals(this.tierOf(var8.id))) {
                  this.writeTier(var8.id, "frontier");
               }

               if (this.ledger.getInt(blackoutKey(var8.id), 0) > 0) {
                  this.ledger.setInt(blackoutKey(var8.id), 0);
                  this.ledger.setBool(blackoutEventKey(var8.id), false);
               }

               this.hadPower.put(var8.id, true);
            } else if (var5) {
               if (this.ledger.getInt(blackoutKey(var8.id), 0) <= 0) {
                  this.ledger.setInt(blackoutKey(var8.id), 1800);
                  this.ledger.setBool(blackoutEventKey(var8.id), true);
               }

               this.hadPower.put(var8.id, false);
            }
         }

         for (RegionSectorState.Sector var9 : this.sectors.all()) {
            int var11 = this.ledger.getInt(blackoutKey(var9.id), 0);
            if (var11 > 0) {
               this.ledger.setInt(blackoutKey(var9.id), var11 - 1);
               if (var11 - 1 == 0) {
                  this.ledger.setBool(blackoutEventKey(var9.id), false);
               }
            }
         }
      }
   }

   public boolean anyGraceActive() {
      for (RegionSectorState.Sector var2 : this.sectors.all()) {
         if (this.ledger.getInt(blackoutKey(var2.id), 0) > 0) {
            return true;
         }
      }

      return false;
   }

   public String telemetry() {
      int var1 = 0;
      int var2 = 0;
      int var3 = 0;

      for (RegionSectorState.Sector var5 : this.sectors.all()) {
         String var6 = this.tierOf(var5.id);
         if ("secured".equals(var6)) {
            var1++;
         } else if ("frontier".equals(var6)) {
            var2++;
         }

         if (this.ledger.getInt(blackoutKey(var5.id), 0) > 0) {
            var3++;
         }
      }

      return "territory " + var1 + " secured / " + var2 + " frontier" + (var3 > 0 ? " / " + var3 + " BLACKOUT GRACE" : "");
   }
}
