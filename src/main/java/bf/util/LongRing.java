package bf.util;

/** Minimal unboxed FIFO ring of longs. Grows x2 when full (amortized zero
 * steady-state allocation; capacity is retained between uses). Not thread-safe. */
public final class LongRing {
   private long[] a = new long[64];
   private int head;
   private int size;

   private void grow() {
      long[] var1 = new long[this.a.length * 2];
      for (int var2 = 0; var2 < this.size; var2++) {
         var1[var2] = this.a[this.head + var2 & this.a.length - 1];
      }

      this.a = var1;
      this.head = 0;
   }

   public void add(long var1) {
      if (this.size == this.a.length) {
         this.grow();
      }

      this.a[this.head + this.size & this.a.length - 1] = var1;
      this.size++;
   }

   public long pollLong() {
      long var1 = this.a[this.head];
      this.head = this.head + 1 & this.a.length - 1;
      this.size--;
      return var1;
   }

   public long peekLong() {
      return this.a[this.head];
   }

   public boolean isEmpty() {
      return this.size == 0;
   }

   public int size() {
      return this.size;
   }

   public void clear() {
      this.head = 0;
      this.size = 0;
   }
}
