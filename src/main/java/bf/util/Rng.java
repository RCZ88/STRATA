package bf.util;

public final class Rng {
   private long s;

   public Rng(long var1) {
      this.s = var1;
   }

   public static Rng seed2(long var0, int var2, int var3, int var4) {
      long var5 = var0 ^ (long)var3 * -7046029254386353131L;
      var5 ^= (long)var4 * -4417276706812531889L;
      var5 ^= (long)var2 * 1609587929392839161L;
      var5 ^= var5 >>> 33;
      var5 *= -49064778989728563L;
      var5 ^= var5 >>> 33;
      return new Rng(var5);
   }

   public long nextLong() {
      this.s += -7046029254386353131L;
      long var1 = this.s;
      var1 = (var1 ^ var1 >>> 30) * -4658895280553007687L;
      var1 = (var1 ^ var1 >>> 27) * -7723592293110705685L;
      return var1 ^ var1 >>> 31;
   }

   public int nextInt() {
      return (int)(this.nextLong() >>> 32);
   }

   public int nextInt(int var1) {
      return var1 <= 0 ? 0 : Math.floorMod(this.nextLong(), var1);
   }

   public double nextDouble() {
      return (double)(this.nextLong() >>> 11) * 1.110223E-16F;
   }

   public float nextFloat() {
      return (float)this.nextDouble();
   }

   public boolean chance(double var1) {
      return this.nextDouble() < var1;
   }
}
