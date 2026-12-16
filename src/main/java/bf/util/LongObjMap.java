package bf.util;

/** STRATA 1.0 perf: minimal primitive long->object map (open addressing,
 * linear probing, tombstone removal, grows x2 from 64). Companion of
 * LongIntMap for the one per-tick map whose values are REFERENCES
 * (Main.turretTarget: Long -> Mob) - kills the boxed-Long churn of the old
 * HashMap<Long,Mob> while preserving its exact lookup semantics: get returns
 * null for "no entry", put stores the given value (null allowed, matching
 * HashMap), remove returns the previous value or null. Iterate allocation-
 * free via capacity()/hasSlot(i)/keyAt(i)/valueAt(i). Not thread-safe
 * (single sim thread, like the maps it replaces). */
public final class LongObjMap<V> {
   private long[] keys;
   private Object[] vals;
   private boolean[] used;
   private boolean[] dead;
   private int cap;
   private int size;
   private int tombs;

   public LongObjMap() {
      this(64);
   }

   public LongObjMap(int var1) {
      this.cap = 64;

      while (this.cap < var1) {
         this.cap <<= 1;
      }

      this.keys = new long[this.cap];
      this.vals = new Object[this.cap];
      this.used = new boolean[this.cap];
      this.dead = new boolean[this.cap];
   }

   private static int hash(long var0) {
      long var2 = var0 * -7046029254386353131L;
      var2 ^= var2 >>> 32;
      return (int)(var2 & 2147483647L);
   }

   private int find(long var1) {
      if (this.size == 0 && this.tombs == 0) {
         return -1;
      } else {
         int var3 = hash(var1) % this.cap;
         int var4 = 0;

         while (this.used[var3]) {
            if (!this.dead[var3] && this.keys[var3] == var1) {
               return var3;
            }

            var3 = var3 + 1 == this.cap ? 0 : var3 + 1;
            if (++var4 >= this.cap) {
               return -1;
            }
         }

         return -1;
      }
   }

   public int size() {
      return this.size;
   }

   public boolean contains(long var1) {
      return this.find(var1) >= 0;
   }

   public V get(long var1) {
      int var3 = this.find(var1);
      return var3 < 0 ? null : (V)this.vals[var3];
   }

   public V put(long var1, V var3) {
      int var5 = this.find(var1);
      if (var5 >= 0) {
         Object var6 = this.vals[var5];
         this.vals[var5] = var3;
         return (V)var6;
      } else {
         if ((this.size + this.tombs) * 2 >= this.cap) {
            this.rehash(this.cap * 2);
         }

         int var7 = hash(var1) % this.cap;

         while (this.used[var7] && !this.dead[var7]) {
            var7 = var7 + 1 == this.cap ? 0 : var7 + 1;
         }

         if (this.used[var7]) {
            this.tombs--;
         }

         this.used[var7] = true;
         this.dead[var7] = false;
         this.keys[var7] = var1;
         this.vals[var7] = var3;
         this.size++;
         return null;
      }
   }

   public V remove(long var1) {
      int var3 = this.find(var1);
      if (var3 < 0) {
         return null;
      } else {
         Object var4 = this.vals[var3];
         this.vals[var3] = null;
         this.dead[var3] = true;
         this.size--;
         this.tombs++;
         if (this.tombs * 4 >= this.cap) {
            this.rehash(this.cap);
         } else if (this.size * 8 <= this.cap && this.cap > 64) {
            this.rehash(Math.max(64, this.cap / 2));
         }

         return (V)var4;
      }
   }

   public void clear() {
      java.util.Arrays.fill(this.used, false);
      java.util.Arrays.fill(this.dead, false);
      java.util.Arrays.fill(this.vals, null);
      this.size = 0;
      this.tombs = 0;
   }

   private void rehash(int var1) {
      long[] var5x = this.keys;
      Object[] var6 = this.vals;
      boolean[] var7 = this.used;
      boolean[] var8 = this.dead;
      this.cap = var1;
      this.keys = new long[var1];
      this.vals = new Object[var1];
      this.used = new boolean[var1];
      this.dead = new boolean[var1];
      this.size = 0;
      this.tombs = 0;

      for (int var9 = 0; var9 < var7.length; var9++) {
         if (var7[var9] && !var8[var9]) {
            this.put(var5x[var9], (V)var6[var9]);
         }
      }
   }

   /** iteration API (allocation-free): for (int i = 0; i < m.capacity(); i++) if (m.hasSlot(i)) ... */
   public int capacity() {
      return this.cap;
   }

   public boolean hasSlot(int var1) {
      return var1 >= 0 && var1 < this.cap && this.used[var1] && !this.dead[var1];
   }

   public long keyAt(int var1) {
      return this.keys[var1];
   }

   public V valueAt(int var1) {
      return (V)this.vals[var1];
   }
}
