package bf.entity;

import bf.phys.Aabb;

public abstract class Entity {
   public double x;
   public double y;
   public double z;
   public double px;
   public double py;
   public double pz;
   public double vx;
   public double vy;
   public double vz;
   public boolean onGround;
   public boolean alive = true;
   public long age;

   public abstract void tick();

   public abstract Aabb aabb();

   public double midY() {
      return this.y + 0.5;
   }
}
