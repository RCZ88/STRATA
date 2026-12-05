package bf.phys;

public final class Aabb {
   public final double x1;
   public final double y1;
   public final double z1;
   public final double x2;
   public final double y2;
   public final double z2;

   public Aabb(double var1, double var3, double var5, double var7, double var9, double var11) {
      this.x1 = Math.min(var1, var7);
      this.y1 = Math.min(var3, var9);
      this.z1 = Math.min(var5, var11);
      this.x2 = Math.max(var1, var7);
      this.y2 = Math.max(var3, var9);
      this.z2 = Math.max(var5, var11);
   }

   public static Aabb block(int var0, int var1, int var2) {
      return new Aabb((double)var0, (double)var1, (double)var2, (double)(var0 + 1), (double)(var1 + 1), (double)(var2 + 1));
   }

   public Aabb offset(double var1, double var3, double var5) {
      return new Aabb(this.x1 + var1, this.y1 + var3, this.z1 + var5, this.x2 + var1, this.y2 + var3, this.z2 + var5);
   }

   public Aabb grow(double var1, double var3, double var5) {
      return new Aabb(this.x1 - var1, this.y1 - var3, this.z1 - var5, this.x2 + var1, this.y2 + var3, this.z2 + var5);
   }

   public boolean intersects(Aabb var1) {
      return this.x1 < var1.x2 && this.x2 > var1.x1 && this.y1 < var1.y2 && this.y2 > var1.y1 && this.z1 < var1.z2 && this.z2 > var1.z1;
   }

   public double centerX() {
      return (this.x1 + this.x2) * 0.5;
   }

   public double centerY() {
      return (this.y1 + this.y2) * 0.5;
   }

   public double centerZ() {
      return (this.z1 + this.z2) * 0.5;
   }
}
