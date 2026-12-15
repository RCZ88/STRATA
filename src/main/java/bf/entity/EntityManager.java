package bf.entity;

import bf.game.GameState;
import bf.game.ItemStack;
import bf.game.PlayerInventory;
import bf.util.Rng;
import bf.world.World;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;

public final class EntityManager {
   public final List<ItemEntity> items = new ArrayList<>();
   public final List<Projectile> projectiles = new ArrayList<>();
   public final List<FallingBlockEntity> falling = new ArrayList<>();
   private final Rng rng;
   private final World world;

   public EntityManager(World var1, long var2) {
      this.world = var1;
      this.rng = new Rng(var2 ^ 4801869L);
   }

   public int itemCount() {
      return this.items.size();
   }

   public FallingBlockEntity spawnFalling(int var1, int var2, int var3, int var4, boolean var5, FallingBlockEntity.ImpactHandler var6) {
      FallingBlockEntity var7 = new FallingBlockEntity(this.world, var4, (double)var1 + 0.5, (double)var2, (double)var3 + 0.5, var6);
      var7.placedByPlayer = var5;
      this.falling.add(var7);
      return var7;
   }

   public ItemEntity spawnItem(double var1, double var3, double var5, ItemStack var7) {
      if (var7 != null && !var7.isEmpty()) {
         double var8 = (this.rng.nextDouble() - 0.5) * 0.1;
         double var10 = (this.rng.nextDouble() - 0.5) * 0.1;
         double var12 = 0.12 + this.rng.nextDouble() * 0.08;
         ItemEntity var14 = new ItemEntity(var7, var1, var3, var5, var8, var12, var10, this.rng);
         this.items.add(var14);
         return var14;
      } else {
         return null;
      }
   }

   public void spawnDrop(double var1, double var3, double var5, int var7, int var8) {
      if (var8 > 0) {
         ItemStack var9 = new ItemStack(var7, var8);
         this.spawnItem(var1, var3, var5, var9);
      }
   }

   public ItemEntity spawnDropLore(double var1, double var3, double var5, int var7, int var8, String var9) {
      if (var8 > 0 && var7 > 0) {
         ItemStack var10 = new ItemStack(var7, var8);
         ItemEntity var11 = this.spawnItem(var1, var3, var5, var10);
         if (var11 != null) {
            var11.loreTag = var9;
         }

         return var11;
      } else {
         return null;
      }
   }

   public void update(Player var1, PlayerInventory var2, GameState var3) {
      Iterator var4 = this.items.iterator();

      while (var4.hasNext()) {
         ItemEntity var5 = (ItemEntity)var4.next();
         var5.world = this.world;
         var5.magnetTo = var1;
         var5.tick();
         if (!var5.alive) {
            var4.remove();
         } else if (var1 != null && var2 != null && var1.aabb().grow(0.55, 0.35, 0.55).intersects(var5.aabb()) && var5.tryPickup(var2)) {
            if (var5.loreTag != null && var3 != null) {
               var3.lastTabletLore = var5.loreTag;
            }

            var4.remove();
         }
      }

      for (int var17 = 0; var17 < this.items.size(); var17++) {
         ItemEntity var20 = this.items.get(var17);
         if (var20.alive && var20.pickupDelay <= 0) {
            for (int var6 = var17 + 1; var6 < this.items.size(); var6++) {
               ItemEntity var7 = this.items.get(var6);
               if (var7.alive && var7.pickupDelay <= 0 && var7.stack.sameItem(var20.stack)) {
                  double var8 = var20.x - var7.x;
                  double var10 = var20.y - var7.y;
                  double var12 = var20.z - var7.z;
                  if (!(var8 * var8 + var10 * var10 + var12 * var12 > 1.5)) {
                     int var14 = var7.stack.maxStack();
                     int var15 = var14 - var7.stack.count;
                     if (var15 > 0) {
                        int var16 = Math.min(var15, var20.stack.count);
                        var7.stack.count += var16;
                        var20.stack.count -= var16;
                        if (var20.stack.count <= 0) {
                           var20.alive = false;
                           break;
                        }
                     }
                  }
               }
            }
         }
      }

      this.items.removeIf(var0 -> !var0.alive);
      var4 = this.projectiles.iterator();

      while (var4.hasNext()) {
         Projectile var21 = (Projectile)var4.next();
         var21.tick();
         if (!var21.alive) {
            var4.remove();
            if (var21 instanceof BallisticProjectile var23) {
               bp_pool(var23);
            }
         }
      }

      var4 = this.falling.iterator();

      while (var4.hasNext()) {
         FallingBlockEntity var22 = (FallingBlockEntity)var4.next();
         var22.tick();
         if (!var22.alive) {
            var4.remove();
         }
      }
   }

   public void clear() {
      this.items.clear();
      this.projectiles.clear();
      this.falling.clear();
   }

   public BallisticProjectile spawnBallistic(String var1, Entity var2, double var3, double var5, double var7, double var9, double var11, double var13) {
      ProjectileSpec var15 = ProjectileSpec.get(var1);
      if (var15 == null) {
         return null;
      } else {
         BallisticProjectile var16 = BallisticProjectile.spawn(var15, var2, this.world, var3, var5, var7, var9, var11, var13);
         this.projectiles.add(var16);
         return var16;
      }
   }

   private static void bp_pool(BallisticProjectile var0) {
      BallisticProjectile.POOL.recycle(var0);
   }
}
