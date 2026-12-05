package bf.entity;

import bf.game.ItemStack;
import bf.game.PlayerInventory;
import bf.phys.Aabb;
import bf.phys.Physics;
import bf.util.Rng;
import bf.world.World;

public final class ItemEntity extends Entity {
   public ItemStack stack;
   public double spin;
   public double bobPhase;
   public int pickupDelay = 12;
   public int despawnTicks = 6000;
   public String loreTag;
   private final Rng rng;
   World world;
   Player magnetTo;

   public ItemEntity(ItemStack var1, double var2, double var4, double var6, double var8, double var10, double var12, Rng var14) {
      this.stack = var1;
      this.x = this.px = var2;
      this.y = this.py = var4;
      this.z = this.pz = var6;
      this.vx = var8;
      this.vy = var10;
      this.vz = var12;
      this.rng = var14;
      this.bobPhase = var14.nextDouble() * Math.PI * 2.0;
      this.spin = var14.nextDouble() * Math.PI * 2.0;
   }

   @Override
   public Aabb aabb() {
      return new Aabb(this.x - 0.14, this.y, this.z - 0.14, this.x + 0.14, this.y + 0.28, this.z + 0.14);
   }

   @Override
   public void tick() {
      this.age++;
      this.px = this.x;
      this.py = this.y;
      this.pz = this.z;
      if (this.pickupDelay > 0) {
         this.pickupDelay--;
      }

      if (--this.despawnTicks <= 0) {
         this.alive = false;
      } else {
         boolean var1 = this.world != null && this.world.getBlock((int)Math.floor(this.x), (int)Math.floor(this.y + 0.1), (int)Math.floor(this.z)) == 9;
         if (var1) {
            this.vy = Math.min(this.vy + 0.055, 0.09);
            this.vx *= 0.86;
            this.vz *= 0.86;
         } else {
            this.vy = Math.max(this.vy - 0.07200000000000001, -0.24);
         }

         if (this.pickupDelay <= 0 && this.magnetTo != null) {
            double var2 = this.magnetTo.x - this.x;
            double var4 = this.magnetTo.y + 0.8 - this.y;
            double var6 = this.magnetTo.z - this.z;
            double var8 = Math.sqrt(var2 * var2 + var4 * var4 + var6 * var6);
            if (var8 < 2.4 && var8 > 1.0E-4) {
               double var10 = 0.085 * (1.0 - var8 / 2.4);
               this.vx += var2 / var8 * var10;
               this.vy += var4 / var8 * var10 + 0.01;
               this.vz += var6 / var8 * var10;
            }
         }

         Physics.MoveResult var12 = Physics.move(this.world, this.aabb(), this.vx, this.vy, this.vz, false, false);
         this.x = var12.x;
         this.y = var12.y;
         this.z = var12.z;
         if (var12.hitX) {
            this.vx = 0.0;
         }

         if (var12.hitZ) {
            this.vz = 0.0;
         }

         if (var12.hitY) {
            if (this.vy < 0.0) {
               this.vy = 0.0;
            }

            this.vx *= 0.72;
            this.vz *= 0.72;
            if (Math.abs(this.vx) < 0.005) {
               this.vx = 0.0;
            }

            if (Math.abs(this.vz) < 0.005) {
               this.vz = 0.0;
            }
         }

         this.spin += 0.06;
         this.bobPhase += 0.09;
      }
   }

   public double bobY() {
      return Math.sin(this.bobPhase) * 0.045;
   }

   public boolean isFlatItem() {
      return this.stack.itemId >= 1000;
   }

   public boolean tryPickup(PlayerInventory var1) {
      if (!this.stack.isEmpty() && this.pickupDelay <= 0) {
         int var2 = var1.add(this.stack.itemId, this.stack.count);
         if (var2 <= 0) {
            return true;
         } else {
            this.stack.count = var2;
            return false;
         }
      } else {
         return false;
      }
   }
}
