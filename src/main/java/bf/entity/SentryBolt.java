package bf.entity;

import bf.phys.Aabb;
import bf.world.World;
import java.util.function.BiConsumer;

public final class SentryBolt extends Projectile {
   public BiConsumer<Integer, String> onPlayerHit;
   public Runnable onImpact;
   private final Player target;
   private final int damage;
   private final String cause;

   public SentryBolt(double var1, double var3, double var5, double var7, double var9, double var11, Player var13, int var14, String var15) {
      super(var1, var3, var5, var7, var9, var11);
      this.target = var13;
      this.damage = var14;
      this.cause = var15;
      this.life = 60.0;
      this.owner = null;
   }

   @Override
   protected World world() {
      return this.target != null ? this.target.world() : null;
   }

   public void hitTickForTest() {
      this.hitTick();
   }

   @Override
   protected void hitTick() {
      if (this.target != null && this.onPlayerHit != null) {
         Aabb var1 = this.aabb();
         Aabb var2 = this.target.aabb();
         if (var1.intersects(var2)) {
            this.onPlayerHit.accept(this.damage, this.cause);
            this.alive = false;
            if (this.onImpact != null) {
               this.onImpact.run();
            }
         }
      }
   }

   @Override
   protected void hitBlock(int var1, int var2, int var3) {
      if (this.onImpact != null) {
         this.onImpact.run();
      }
   }
}
