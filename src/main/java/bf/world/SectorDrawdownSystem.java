package bf.world;

import bf.game.RegionSectorState;
import bf.world.gen.StrataLayout;
import bf.world.save.WorldStateLedger;
import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Map.Entry;

public final class SectorDrawdownSystem {
   private final List<SectorDrawdownSystem.Reservoir> reservoirs = new ArrayList<>();
   private final Map<String, int[]> reservoirDrains = new HashMap<>();
   private final Map<String, Integer> reservoirStage = new HashMap<>();
   public int maxBlockEditsPerTick = 4096;
   public int editsThisTick;
   private final Map<String, int[]> draining = new HashMap<>();
   private final Map<String, Integer> current = new HashMap<>();
   private final World world;
   private RegionSectorState sectors;
   private StrataLayout layout;
   private WorldStateLedger ledger;
   public int maxChunksPerTick = 16;
   public long removedCells;

   public SectorDrawdownSystem(World var1) {
      this.world = var1;
   }

   public void configure(RegionSectorState var1, StrataLayout var2, WorldStateLedger var3) {
      this.sectors = var1;
      this.layout = var2;
      this.ledger = var3;
      this.loadReservoirs();
      if (var3 != null) {
         for (RegionSectorState.Sector var5 : var1.all()) {
            Integer var6 = var1.waterLevelOverride(var3, var5.id);
            this.current.put(var5.id, var6 != null ? var6 : var5.waterLevelDefault);
            if (var6 != null && var6 < var5.waterLevelDefault) {
               this.draining.put(var5.id, new int[]{var6, var6});
            }
         }

         var3.addListener((var2x, var3x, var4, var6x) -> {
            if (var2x.startsWith("sector.") && var2x.endsWith(".waterLevel")) {
               String var11 = var2x.substring("sector.".length(), var2x.length() - ".waterLevel".length());
               int var12 = (int)var4;
               RegionSectorState.Sector var13 = var1.sector(var11);
               if (var13 == null) {
                  return;
               }

               int var10 = this.current.getOrDefault(var11, var13.waterLevelDefault);
               if (var12 != var10) {
                  this.draining.put(var11, new int[]{var10, var12});
               }
            } else if (var2x.startsWith("reservoir.") && var2x.endsWith(".stage")) {
               String var7 = var2x.substring("reservoir.".length(), var2x.length() - ".stage".length());
               int var8 = (int)var4;
               SectorDrawdownSystem.Reservoir var9 = this.reservoir(var7);
               if (var9 != null) {
                  this.enqueueReservoirStage(var9, var8);
               }
            }
         });
         this.reconcileReservoirs();
      }
   }

   public SectorDrawdownSystem.Reservoir reservoir(String var1) {
      for (SectorDrawdownSystem.Reservoir var3 : this.reservoirs) {
         if (var3.id.equals(var1)) {
            return var3;
         }
      }

      return null;
   }

   public List<SectorDrawdownSystem.Reservoir> reservoirs() {
      return this.reservoirs;
   }

   public void addReservoir(SectorDrawdownSystem.Reservoir var1) {
      if (this.reservoir(var1.id) == null) {
         this.reservoirs.add(var1);
      }
   }

   private void loadReservoirs() {
      try {
         try (InputStream var1 = SectorDrawdownSystem.class.getResourceAsStream("/worldgen/reservoirs.json")) {
            if (var1 != null) {
               JsonObject var2 = (JsonObject)new Gson().fromJson(new String(var1.readAllBytes(), StandardCharsets.UTF_8), JsonObject.class);
               if (!var2.has("reservoirs")) {
                  return;
               }

               for (JsonElement var4 : var2.getAsJsonArray("reservoirs")) {
                  JsonObject var5 = var4.getAsJsonObject();
                  SectorDrawdownSystem.Reservoir var6 = new SectorDrawdownSystem.Reservoir();
                  var6.id = var5.get("id").getAsString();
                  if (var5.has("sector")) {
                     var6.sector = var5.get("sector").getAsString();
                  }

                  JsonObject var7 = var5.getAsJsonObject("footprint");
                  var6.minX = var7.get("minX").getAsInt();
                  var6.maxX = var7.get("maxX").getAsInt();
                  var6.minZ = var7.get("minZ").getAsInt();
                  var6.maxZ = var7.get("maxZ").getAsInt();
                  if (var5.has("stageHeights")) {
                     JsonArray var8 = var5.getAsJsonArray("stageHeights");
                     var6.stageHeights = new int[var8.size()];

                     for (int var9 = 0; var9 < var8.size(); var9++) {
                        var6.stageHeights[var9] = var8.get(var9).getAsInt();
                     }
                  }

                  this.addReservoir(var6);
               }

               System.out.println("[reservoir] " + this.reservoirs.size() + " named reservoir(s) loaded");
               return;
            }
         }
      } catch (Exception var12) {
         System.err.println("[reservoir] reservoirs.json failed: " + var12);
      }
   }

   public static String stageKey(SectorDrawdownSystem.Reservoir var0) {
      return "reservoir." + var0.id + ".stage";
   }

   public int reservoirStage(SectorDrawdownSystem.Reservoir var1) {
      return this.reservoirStage.getOrDefault(var1.id, this.ledger != null ? this.ledger.getInt(stageKey(var1), 0) : 0);
   }

   public boolean caSuppressed(int var1, int var2) {
      for (SectorDrawdownSystem.Reservoir var4 : this.reservoirs) {
         if (var4.draining && var4.contains(var1, var2)) {
            return true;
         }
      }

      return false;
   }

   public int effectiveWaterPlane(RegionSectorState var1, StrataLayout var2, WorldStateLedger var3, int var4, int var5) {
      for (SectorDrawdownSystem.Reservoir var7 : this.reservoirs) {
         if (var7.contains(var4, var5)) {
            int var8 = this.reservoirStage(var7);
            if (var8 > 0) {
               int var9 = var7.stageHeight(var8);
               if (var9 > 0) {
                  return var9;
               }
            }
         }
      }

      return var1.waterLevelAt(var2, var3, var4, var5);
   }

   public boolean enqueueReservoirStage(SectorDrawdownSystem.Reservoir var1, int var2) {
      if (var1 != null && var2 >= 0 && var2 < var1.stageCount()) {
         this.reservoirStage.put(var1.id, var2);
         int var3 = var1.stageHeight(var2);
         int var4 = this.liveWaterSurface(var1);
         if (var4 <= var3) {
            return false;
         } else {
            this.reservoirDrains.put(var1.id, new int[]{var4, var3});
            var1.draining = true;
            return true;
         }
      } else {
         return false;
      }
   }

   public int liveWaterSurface(SectorDrawdownSystem.Reservoir var1) {
      int var2 = 0;

      for (Chunk var4 : this.world.map.values()) {
         if (var4.stage != Chunk.Stage.EMPTY) {
            int var5 = Math.max(var4.cx * 16, var1.minX);
            int var6 = Math.min(var4.cx * 16 + 15, var1.maxX);
            int var7 = Math.max(var4.cz * 16, var1.minZ);
            int var8 = Math.min(var4.cz * 16 + 15, var1.maxZ);
            if (var5 <= var6 && var7 <= var8) {
               for (int var9 = var5; var9 <= var6; var9 += 2) {
                  for (int var10 = var7; var10 <= var8; var10 += 2) {
                     for (int var11 = 255; var11 > 0; var11--) {
                        if (var4.getBlock(var9 & 15, var11, var10 & 15) == 9) {
                           var2 = Math.max(var2, var11);
                           var11 = 0;
                        }
                     }
                  }
               }
            }
         }
      }

      return var2;
   }

   private void reconcileReservoirs() {
      for (SectorDrawdownSystem.Reservoir var2 : this.reservoirs) {
         int var3 = this.ledger.getInt(stageKey(var2), 0);
         this.reservoirStage.put(var2.id, var3);
         if (var3 > 0) {
            int var4 = var2.stageHeight(var3);
            int var5 = this.liveWaterSurface(var2);
            if (var5 > var4) {
               this.reservoirDrains.put(var2.id, new int[]{var5, var4});
               var2.draining = true;
               System.out.println("[reservoir] " + var2.id + " resuming drain " + var5 + " -> " + var4);
            }
         }
      }
   }

   public int currentLevel(String var1, RegionSectorState.Sector var2) {
      int[] var3 = this.draining.get(var1);
      if (var3 != null) {
         return var3[0];
      } else {
         Integer var4 = this.ledger == null ? null : this.sectors.waterLevelOverride(this.ledger, var1);
         return var4 != null ? var4 : var2.waterLevelDefault;
      }
   }

   public boolean isDraining(String var1) {
      int[] var2 = this.draining.get(var1);
      return var2 != null && var2[0] > var2[1];
   }

   public boolean anyReservoirDraining() {
      return !this.reservoirDrains.isEmpty();
   }

   public boolean isReservoirDraining(String var1) {
      int[] var2 = this.reservoirDrains.get(var1);
      return var2 != null && var2[0] > var2[1];
   }

   public void tick() {
      this.editsThisTick = 0;
      if (this.sectors != null && this.layout != null) {
         if (!this.draining.isEmpty() || !this.reservoirDrains.isEmpty()) {
            Iterator var1 = this.draining.entrySet().iterator();

            while (var1.hasNext()) {
               Entry var2 = (Entry)var1.next();
               int[] var3 = (int[])var2.getValue();
               if (var3[0] <= var3[1]) {
                  var1.remove();
               } else {
                  int var4 = 0;
                  int var5 = 0;
                  int var6 = 0;

                  for (Chunk var8 : this.world.map.values()) {
                     if (var8.stage != Chunk.Stage.EMPTY) {
                        int var9 = var8.cx * 16;
                        int var10 = var8.cz * 16;
                        if (((String)var2.getKey()).equals(this.idAt(var9 + 8, var10 + 8))) {
                           var5++;
                           if (var6 < this.maxChunksPerTick) {
                              var6++;

                              for (int var11 = 0; var11 < 16; var11++) {
                                 for (int var12 = 0; var12 < 16; var12++) {
                                    for (int var13 = var3[0]; var13 > var3[1]; var13--) {
                                       if (var8.getBlock(var11, var13, var12) == 9) {
                                          if (this.editsThisTick >= this.maxBlockEditsPerTick) {
                                             return;
                                          }

                                          this.world.setBlock(var9 + var11, var13, var10 + var12, 0, true);
                                          this.removedCells++;
                                          var4++;
                                          this.editsThisTick++;
                                          break;
                                       }
                                    }
                                 }
                              }
                           }
                        }
                     }
                  }

                  if (var3[0] > var3[1]) {
                     this.current.put((String)var2.getKey(), var3[0] - 1);
                  }

                  if (var4 == 0 && var5 > 0 && var5 <= var6) {
                     var1.remove();
                  }
               }
            }

            this.reservoirTick();
         }
      } else {
         this.reservoirTick();
      }
   }

   private void reservoirTick() {
      Iterator var1 = this.reservoirDrains.entrySet().iterator();

      while (var1.hasNext()) {
         Entry var2 = (Entry)var1.next();
         SectorDrawdownSystem.Reservoir var3 = this.reservoir((String)var2.getKey());
         int[] var4 = (int[])var2.getValue();
         if (var3 != null && var4[0] > var4[1]) {
            int var5 = 0;
            boolean var6 = false;

            label84:
            for (Chunk var8 : this.world.map.values()) {
               if (var8.stage != Chunk.Stage.EMPTY) {
                  int var9 = var8.cx * 16;
                  int var10 = var8.cz * 16;
                  int var11 = Math.max(var9, var3.minX);
                  int var12 = Math.min(var9 + 15, var3.maxX);
                  int var13 = Math.max(var10, var3.minZ);
                  int var14 = Math.min(var10 + 15, var3.maxZ);
                  if (var11 <= var12 && var13 <= var14) {
                     for (int var15 = var11; var15 <= var12; var15++) {
                        for (int var16 = var13; var16 <= var14; var16++) {
                           for (int var17 = var4[0]; var17 > var4[1]; var17--) {
                              if (var8.getBlock(var15 & 15, var17, var16 & 15) == 9) {
                                 if (this.editsThisTick >= this.maxBlockEditsPerTick) {
                                    var6 = true;
                                    break label84;
                                 }

                                 this.world.setBlock(var15, var17, var16, 0, true);
                                 this.removedCells++;
                                 var5++;
                                 this.editsThisTick++;
                                 break;
                              }
                           }
                        }
                     }
                  }
               }
            }

            if (!var6 && var4[0] > var4[1]) {
               var4[0]--;
            }

            if (var4[0] <= var4[1] || this.liveWaterSurface(var3) <= var4[1]) {
               this.finishReservoir(var3);
               var1.remove();
            }
         } else {
            this.finishReservoir(var3);
            var1.remove();
         }
      }
   }

   private void finishReservoir(SectorDrawdownSystem.Reservoir var1) {
      if (var1 != null) {
         var1.draining = false;
      }
   }

   private String idAt(int var1, int var2) {
      RegionSectorState.Sector var3 = this.sectors.sectorAt(this.layout, var1, var2);
      return var3 == null ? "" : var3.id;
   }

   public static final class Reservoir {
      public String id = "";
      public String sector = "";
      public int minX;
      public int maxX;
      public int minZ;
      public int maxZ;
      public int[] stageHeights = new int[]{62, 50, 39, 28};
      boolean draining;

      public boolean contains(int var1, int var2) {
         return var1 >= this.minX && var1 <= this.maxX && var2 >= this.minZ && var2 <= this.maxZ;
      }

      public int stageCount() {
         return this.stageHeights.length;
      }

      public int stageHeight(int var1) {
         return var1 >= 0 && var1 < this.stageHeights.length ? this.stageHeights[var1] : -1;
      }

      @Override
      public String toString() {
         return this.id + " [" + this.minX + ".." + this.maxX + " x " + this.minZ + ".." + this.maxZ + "]";
      }
   }
}
