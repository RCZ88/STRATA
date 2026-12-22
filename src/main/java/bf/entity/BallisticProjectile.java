package bf.entity;

import bf.phys.Aabb;
import bf.phys.Physics;
import bf.util.Rng;
import bf.world.World;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.function.Supplier;

public final class BallisticProjectile extends Projectile {
   public static Supplier<List<Mob>> MOB_SOURCE;
   public ProjectileSpec spec;
   public Entity owner;
   public int ricochetsLeft;
   public int piercesLeft;
   public float damageCur;
   private final Set<Mob> hitList = new HashSet<>();
   public boolean stuck;
   private World world;
   static final BallisticProjectile.Pool POOL = new BallisticProjectile.Pool();

   public BallisticProjectile() {
      super(0.0, 0.0, 0.0, 0.0, 0.0, 0.0);
   }

   public void arm(ProjectileSpec var1, Entity var2, World var3, double var4, double var6, double var8, double var10, double var12, double var14) {
      this.spec = var1;
      this.owner = var2;
      this.x = this.px = var4;
      this.y = this.py = var6;
      this.z = this.pz = var8;
      this.vx = var10;
      this.vy = var12;
      this.vz = var14;
      this.life = (double)var1.lifeTicks;
      this.alive = true;
      this.stuck = false;
      this.age = 0L;
      this.world = var3;
      this.ricochetsLeft = var1.ricochetCount;
      this.piercesLeft = var1.pierceCount;
      this.damageCur = var1.damage;
      this.hitList.clear();
   }

   @Override
   public Aabb aabb() {
      double var1 = this.spec != null ? (double)this.spec.radius : 0.12;
      return new Aabb(this.x - var1, this.y - var1, this.z - var1, this.x + var1, this.y + var1, this.z + var1);
   }

   @Override
   protected World world() {
      return this.world;
   }

   @Override
   public void tick() {
      this.age++;
      if (--this.life <= 0.0) {
         this.alive = false;
      } else if (!this.stuck) {
         this.px = this.x;
         this.py = this.y;
         this.pz = this.z;
         World var1 = this.world;
         this.vy = Math.max(this.vy - 0.08 * (double)(this.spec != null ? this.spec.gravityScale : 0.35F), -1.6);
         double var2 = this.spec != null ? (double)this.spec.drag : 0.99;
         this.vx *= var2;
         this.vy *= var2;
         this.vz *= var2;
         double var4 = Math.sqrt(this.vx * this.vx + this.vy * this.vy + this.vz * this.vz);
         int var6 = Math.max(1, Math.min(4, (int)Math.ceil(var4 / 0.45)));
         double var7 = this.vx / (double)var6;
         double var9 = this.vy / (double)var6;
         double var11 = this.vz / (double)var6;

         for (int var13 = 0; var13 < var6 && this.alive; var13++) {
            boolean var14 = this.stepSegment(var1, var7, var9, var11);
            if (var14) {
               break;
            }

            this.scanEntities();
         }
      }
   }

   private boolean stepSegment(World var1, double var2, double var4, double var6) {
      double var8 = this.x;
      double var10 = this.y;
      double var12 = this.z;
      double var14 = this.spec != null ? (double)this.spec.radius : 0.12;
      Physics.MoveResult var16 = Physics.move(var1, this.aabb(), var2, var4, var6, false, false);
      this.x = var16.x;
      this.z = var16.z;
      this.y = var16.y + var14;
      if (!var16.hitX && !var16.hitY && !var16.hitZ) {
         return false;
      } else {
         this.x = var8;
         this.y = var10;
         this.z = var12;
         double var17 = (double)Math.max(0.15F, this.spec.restitution);
         boolean var19 = false;
         if (this.ricochetsLeft > 0) {
            if (var16.hitX) {
               if (Math.abs(this.vx) > 0.08) {
                  this.vx = -this.vx * var17;
                  var19 = true;
               } else {
                  this.vx = 0.0;
               }
            }

            if (var16.hitY) {
               if (Math.abs(this.vy) > 0.08) {
                  this.vy = -this.vy * var17;
                  var19 = true;
               } else {
                  this.vy = 0.0;
               }
            }

            if (var16.hitZ) {
               if (Math.abs(this.vz) > 0.08) {
                  this.vz = -this.vz * var17;
                  var19 = true;
               } else {
                  this.vz = 0.0;
               }
            }

            if (var19) {
               this.ricochetsLeft--;
               if (this.damageCur > 0.5F) {
                  this.damageCur = Math.max(1.5F, this.damageCur * 0.8F);
               }
            }
         }

         if (var19) {
            this.x = this.x + Math.signum(this.vx) * 0.01;
            this.y = this.y + Math.signum(this.vy) * 0.01;
            this.z = this.z + Math.signum(this.vz) * 0.01;
            return true;
         } else {
            if (this.spec.stickToSurface && this.ricochetsLeft <= 0) {
               this.stuck = true;
            } else if (Math.abs(this.vx) + Math.abs(this.vy) + Math.abs(this.vz) < 0.05) {
               this.alive = false;
            }

            return true;
         }
      }
   }

   private void scanEntities() {
      List<Mob> var1 = MOB_SOURCE != null ? MOB_SOURCE.get() : null;
      if (var1 != null && !var1.isEmpty()) {
         for (Mob var3 : var1) {
            if (var3.alive
               && !var3.dead
               && !this.hitList.contains(var3)
               && var3.aabb().grow((double)this.spec.radius, (double)this.spec.radius, (double)this.spec.radius).intersects(this.aabb())) {
               this.hitList.add(var3);
               double var4 = var3.x - this.x;
               double var6 = var3.z - this.z;
               double var8 = Math.max(0.01, Math.sqrt(var4 * var4 + var6 * var6));
               double var10 = this.spec.knockback >= 0.0F ? 1.0 : -1.0;
               double var12 = (double)Math.abs(this.spec.knockback) * var10;
               var3.hurt((double)this.damageCur, this.x - var4 / var8 * var12, this.z - var6 / var8 * var12, (double)this.spec.poiseDamage);
               var3.vx += var4 / var8 * var12;
               var3.vz += var6 / var8 * var12;
               if (this.spec.aoeRadius > 0.0F) {
                  this.aoeBlast();
               }

               if (this.piercesLeft <= 0) {
                  this.alive = false;
                  return;
               }

               this.piercesLeft--;
            }
         }
      }
   }

   private void aoeBlast() {
      List<Mob> var1 = MOB_SOURCE != null ? MOB_SOURCE.get() : null;
      if (var1 != null) {
         double var2 = (double)(this.spec.aoeRadius * this.spec.aoeRadius);

         for (Mob var5 : var1) {
            if (var5.alive && !var5.dead && !this.hitList.contains(var5)) {
               double var6 = var5.x - this.x;
               double var8 = var5.y + 0.9 - this.y;
               double var10 = var5.z - this.z;
               double var12 = var6 * var6 + var8 * var8 + var10 * var10;
               if (!(var12 > var2)) {
                  double var14 = 1.0 - Math.sqrt(var12) / (double)this.spec.aoeRadius;
                  var5.hurt((double)(this.damageCur * 0.8F * (float)var14), this.x, this.z, (double)(this.spec.poiseDamage / 2));
                  double var16 = Math.max(0.3, Math.sqrt(var12));
                  var5.vx = var5.vx + var6 / var16 * (double)this.spec.knockback * var14;
                  var5.vy += 0.12 * var14;
                  var5.vz = var5.vz + var10 / var16 * (double)this.spec.knockback * var14;
               }
            }
         }
      }
   }

   public static BallisticProjectile spawn(
      ProjectileSpec var0, Entity var1, World var2, double var3, double var5, double var7, double var9, double var11, double var13
   ) {
      return POOL.spawn(var0, var1, var2, var3, var5, var7, var9, var11, var13);
   }

   static final class Pool {
      private final List<BallisticProjectile> free = new ArrayList<>();
      private final Rng rng = new Rng(331501L);

      BallisticProjectile spawn(ProjectileSpec var1, Entity var2, World var3, double var4, double var6, double var8, double var10, double var12, double var14) {
         BallisticProjectile var16 = this.free.isEmpty() ? new BallisticProjectile() : this.free.remove(this.free.size() - 1);
         double var17 = 0.012;
         double var19 = (this.rng.nextDouble() - 0.5) * var17;
         double var21 = (this.rng.nextDouble() - 0.5) * var17;
         double var23 = (this.rng.nextDouble() - 0.5) * var17;
         double var25 = Math.max(1.0E-4, Math.sqrt(var10 * var10 + var12 * var12 + var14 * var14));
         var16.arm(
            var1,
            var2,
            var3,
            var4,
            var6,
            var8,
            var10 / var25 * (double)var1.speed + var19,
            var12 / var25 * (double)var1.speed + var21,
            var14 / var25 * (double)var1.speed + var23
         );
         return var16;
      }

      void recycle(BallisticProjectile var1) {
         if (this.free.size() < 64) {
            this.free.add(var1);
         }
      }
   }
}
