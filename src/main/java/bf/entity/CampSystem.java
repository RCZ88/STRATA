package bf.entity;

import bf.game.Blocks;
import bf.game.RegionSectorState;
import bf.util.Rng;
import bf.world.World;
import bf.world.gen.StrataLayout;
import bf.world.save.WorldStateLedger;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Map.Entry;
import java.util.function.BiConsumer;
import java.util.function.Consumer;

public final class CampSystem {
   public static final double ENGAGE_R = 48.0;
   public static final double TURRET_R = 22.0;
   public static final int TURRET_CD = 50;
   public static final int TURRET_DMG = 4;
   public int turretShots;
   public boolean anyTurretArmed;
   private final World world;
   private final MobManager mobs;
   private RegionSectorState sectors;
   private StrataLayout layout;
   private WorldStateLedger ledger;
   private final Map<String, List<Mob>> guards = new HashMap<>();
   private final Map<String, Integer> spawnCd = new HashMap<>();
   public Consumer<String> toast;
   public List<Projectile> projectiles;
   public Player playerRef;
   public BiConsumer<Integer, String> hitPlayer;
   public Runnable shotFx;
   private int fireCd;

   public CampSystem(World var1, MobManager var2) {
      this.world = var1;
      this.mobs = var2;
   }

   public void configure(RegionSectorState var1, StrataLayout var2, WorldStateLedger var3) {
      this.sectors = var1;
      this.layout = var2;
      this.ledger = var3;
      if (var3 != null) {
         var3.addListener((var1x, var2x, var3x, var5) -> {
            if (var1x.startsWith("sector.") && var1x.endsWith(".reclaimed") && var3x != 0.0) {
               this.dropReclaimedGuards();
            }
         });
      }
   }

   public static String key(int var0, int var1) {
      return "poi.cleared.camp_" + var0 + "_" + var1;
   }

   public boolean cleared(int var1, int var2) {
      return this.ledger != null && this.ledger.getBool(key(var1, var2));
   }

   public boolean reclaimedCamp(int var1, int var2) {
      if (this.sectors != null && this.layout != null && this.ledger != null) {
         RegionSectorState.Sector var3 = this.sectors.sectorAt(this.layout, var1, var2);
         return var3 != null && this.sectors.reclaimed(this.ledger, var3.id);
      } else {
         return false;
      }
   }

   private void dropReclaimedGuards() {
      for (List<Mob> var2 : this.guards.values()) {
         for (Mob var4 : new ArrayList<>(var2)) {
            if (this.reclaimedCamp((int)var4.x, (int)var4.z)) {
               var4.dead = true;
            }
         }
      }
   }

   public void tick(double var1, double var3, double var5) {
      this.tickSentryTurrets(var1, var3, var5);
      if (this.ledger != null) {
         for (int[] var8 : this.world.campCenters) {
            int var9 = var8[3];
            int var10 = var8[4];
            String var11 = key(var9, var10);
            double var12 = var1 - (double)var8[0];
            double var14 = var5 - (double)var8[2];
            double var16 = Math.hypot(var12, var14);
            if (!this.cleared(var9, var10) && !this.reclaimedCamp(var8[0], var8[2]) && !(var16 > 48.0)) {
               List<Mob> var18 = this.guards.computeIfAbsent(var11, var0 -> new ArrayList<>());
               boolean var19 = !var18.isEmpty() && var18.stream().allMatch(var0 -> var0.dead);
               var18.removeIf(var1x -> var1x.dead || !this.mobs.mobs.contains(var1x));
               if (var19 && var16 < 72.0) {
                  this.ledger.setBool(var11, true);
                  this.ledger.increment("poi.camps_cleared");
                  this.guards.remove(var11);
                  if (this.toast != null) {
                     this.toast.accept("RAIDER CAMP CLEARED (" + this.ledger.getInt("poi.camps_cleared", 1) + ")");
                  }
               } else if (var18.isEmpty() && this.spawnCd.getOrDefault(var11, 0) <= 0 && var16 < 43.2) {
                  this.spawnCd.put(var11, 120);
                  Rng var20 = Rng.seed2(this.world.seed, 50336, var9, var10);

                  for (int var21 = 0; var21 < 3; var21++) {
                     double var22 = var20.nextDouble() * Math.PI * 2.0;
                     double var24 = 6.0 + var20.nextDouble() * 6.0;
                     double var26 = (double)var8[0] + Math.cos(var22) * var24;
                     double var28 = (double)var8[2] + Math.sin(var22) * var24;
                     int var30 = this.surfaceAt(var26, var28);
                     if (var30 > 0) {
                        Mob var31;
                        if (var9 == 1) {
                           var31 = var21 == 0
                              ? new SlagHound(var26, (double)var30 + 1.02, var28, var20)
                              : new MossStalker(var26, (double)var30 + 1.02, var28, var20);
                        } else {
                           var31 = var21 == 0
                              ? new FeralAutomaton(var26, (double)var30 + 1.02, var28, var20)
                              : new SlagHound(var26, (double)var30 + 1.02, var28, var20);
                        }

                        this.mobs.mobs.add(var31);
                        var18.add(var31);
                     }
                  }

                  if (this.toast != null) {
                     this.toast.accept("RAIDER CAMP GUARDS ALERTED");
                  }
               }
            }
         }

         for (Entry var33 : this.spawnCd.entrySet()) {
            if ((Integer)var33.getValue() > 0) {
               var33.setValue((Integer)var33.getValue() - 1);
            }
         }
      }
   }

   private void tickSentryTurrets(double var1, double var3, double var5) {
      this.anyTurretArmed = false;

      for (int[] var8 : this.world.campTurrets) {
         int var9 = var8[0];
         int var10 = var8[1];
         int var11 = var8[2];
         if (this.world.getBlock(var9, var10, var11) == 167) {
            boolean var12 = this.world.electrical.isCellEnergized(var9, var10, var11);
            if (var12) {
               this.anyTurretArmed = true;
            }

            if (var12 && this.fireCd <= 0) {
               double var13 = var1 - ((double)var9 + 0.5);
               double var15 = var3 - ((double)var10 + 0.6);
               double var17 = var5 - ((double)var11 + 0.5);
               double var19 = var13 * var13 + var15 * var15 + var17 * var17;
               if (!(var19 > 484.0) && !(var19 < 2.0)) {
                  double var21 = Math.sqrt(var19);
                  double var23 = var13 / var21 * 0.85;
                  double var25 = var15 / var21 * 0.85 + 0.04;
                  double var27 = var17 / var21 * 0.85;
                  SentryBolt var29 = new SentryBolt(
                     (double)var9 + 0.5, (double)var10 + 0.6, (double)var11 + 0.5, var23, var25, var27, this.playerRef, 4, "Shot down by a camp sentry turret"
                  );
                  var29.onPlayerHit = this.hitPlayer;
                  var29.onImpact = this.shotFx;
                  if (this.projectiles != null) {
                     this.projectiles.add(var29);
                     this.turretShots++;
                     this.fireCd = 50;
                     if (this.shotFx != null) {
                        this.shotFx.run();
                     }
                  }
               }
            }
         }
      }

      if (this.fireCd > 0) {
         this.fireCd--;
      }
   }

   private int surfaceAt(double var1, double var3) {
      int var5 = (int)Math.floor(var1);
      int var6 = (int)Math.floor(var3);

      for (int var7 = 200; var7 >= 1; var7--) {
         int var8 = this.world.getBlock(var5, var7, var6);
         if (var8 == -1) {
            return -1;
         }

         if (var8 > 0 && Blocks.solid(var8) && !Blocks.liquid(var8)) {
            return var7;
         }
      }

      return -1;
   }

   public Map<String, List<Mob>> liveGuards() {
      return this.guards;
   }
}
