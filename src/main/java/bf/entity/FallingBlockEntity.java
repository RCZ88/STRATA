package bf.entity;

import bf.game.Blocks;
import bf.phys.Aabb;
import bf.world.Chunk;
import bf.world.World;

public final class FallingBlockEntity extends Entity {
   public static final double IMPACT_DMG_PER_BLOCK = 1.6;
   public static final double SHATTER_FALL_BLOCKS = 9.0;
   public final int blockId;
   private final World world;
   private FallingBlockEntity.ImpactHandler impactHandler;
   private double startY;
   private int settleTicks;
   private boolean landed;
   public boolean placedByPlayer;

   public FallingBlockEntity(World var1, int var2, double var3, double var5, double var7, FallingBlockEntity.ImpactHandler var9) {
      this.world = var1;
      this.blockId = var2;
      this.x = this.px = var3;
      this.y = this.py = var5;
      this.z = this.pz = var7;
      this.startY = var5;
      this.impactHandler = var9;
      this.vx = 0.0;
      this.vy = -0.02;
      this.vz = 0.0;
   }

   public double fallBlocks() {
      return Math.max(0.0, this.startY - this.y);
   }

   public boolean hasLanded() {
      return this.landed;
   }

   @Override
   public Aabb aabb() {
      return new Aabb(this.x, this.y, this.z, this.x + 1.0, this.y + 1.0, this.z + 1.0);
   }

   @Override
   public void tick() {
      this.px = this.x;
      this.py = this.y;
      this.pz = this.z;
      this.age++;
      if (!this.landed) {
         if (!(this.y < -4.0) && this.age <= 400L) {
            this.vy = Math.max(this.vy - 0.08, -3.6);
            double var1 = this.y + this.vy;
            int var3 = (int)Math.floor(this.x + 0.5);
            int var4 = (int)Math.floor(this.z + 0.5);
            if (this.vy < 0.0) {
               int var5 = (int)Math.floor(var1);
               boolean var6 = this.world.isSolidAt(var3, var5, var4);
               boolean var7 = Blocks.liquid(this.world.getBlock(var3, var5, var4));
               if (var6 || var7 && this.age > 4L) {
                  this.land(var3, var5 + 1, var4);
                  return;
               }
            } else {
               int var8 = (int)Math.floor(var1 + 1.0);
               if (this.world.isSolidAt(var3, var8, var4)) {
                  this.vy = 0.0;
                  var1 = this.y;
               }
            }

            this.y = var1;
            if (this.settleTicks > 0 && --this.settleTicks == 0) {
               this.alive = false;
            }
         } else {
            this.alive = false;
         }
      }
   }

   private void land(int var1, int var2, int var3) {
      this.landed = true;
      double var4 = this.fallBlocks();
      int var6 = this.world.getBlock(var1, var2, var3);
      if (var6 != 0 && !Blocks.replaceable(var6) && !Blocks.liquid(var6)) {
         int var7 = this.world.getBlock(var1, var2 + 1, var3);
         if (var7 != 0 && !Blocks.replaceable(var7) && !Blocks.liquid(var7)) {
            this.alive = false;
            return;
         }

         var2++;
      }

      boolean var10 = var4 > 9.0 && Blocks.hardness(this.blockId) >= 0.0F;
      int var8 = var10 ? 110 : this.blockId;
      this.world.setBlock(var1, var2, var3, var8, true);
      Chunk var9 = this.world.chunkAt(var1, var3);
      if (var9 != null) {
         var9.setPlayerPlaced(var1 & 15, var2, var3 & 15, this.placedByPlayer);
      }

      this.alive = false;
      if (this.impactHandler != null) {
         this.impactHandler.onImpact(this, var1, var2, var3, var4);
      }
   }

   public interface ImpactHandler {
      void onImpact(FallingBlockEntity var1, int var2, int var3, int var4, double var5);
   }
}
