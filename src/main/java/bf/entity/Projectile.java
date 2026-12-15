package bf.entity;

import bf.phys.Aabb;
import bf.phys.Physics;
import bf.world.World;

public abstract class Projectile extends Entity {
   public double life = 200.0;
   public Entity owner;

   public Projectile(double var1, double var3, double var5, double var7, double var9, double var11) {
      this.x = this.px = var1;
      this.y = this.py = var3;
      this.z = this.pz = var5;
      this.vx = var7;
      this.vy = var9;
      this.vz = var11;
   }

   @Override
   public Aabb aabb() {
      return new Aabb(this.x - 0.08, this.y - 0.08, this.z - 0.08, this.x + 0.08, this.y + 0.08, this.z + 0.08);
   }

   @Override
   public void tick() {
      this.age++;
      this.px = this.x;
      this.py = this.y;
      this.pz = this.z;
      if (--this.life <= 0.0) {
         this.alive = false;
      } else {
         this.vy = Math.max(this.vy - 0.08, -0.6);
         World var1 = this.world();
         Physics.MoveResult var2 = Physics.move(var1, this.aabb(), this.vx, this.vy, this.vz, false, false);
         this.x = var2.x;
         this.y = var2.y;
         this.z = var2.z;
         if (!var2.hitX && !var2.hitZ && !var2.hitY) {
            this.hitTick();
         } else {
            this.hitBlock((int)Math.floor(this.x), (int)Math.floor(this.y), (int)Math.floor(this.z));
            this.alive = false;
         }
      }
   }

   protected abstract World world();

   protected void hitTick() {
   }

   protected void hitBlock(int var1, int var2, int var3) {
   }
}
