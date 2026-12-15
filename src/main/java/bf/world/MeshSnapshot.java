package bf.world;

import java.util.Arrays;

public final class MeshSnapshot implements BlockView {
   private static final int SY = 256;
   public long worldSeed;
   public int centerX;
   public int centerZ;
   private int minX;
   private int minZ;
   private final byte[][] blocks = new byte[9][];
   private final byte[][] flow = new byte[9][];
   private final byte[][] sky = new byte[9][];
   private final byte[][] blk = new byte[9][];
   private final byte[][] stress = new byte[9][];
   private final short[][] shapes = new short[9][];
   private final byte[][] fracs = new byte[9][];

   private MeshSnapshot(long var1, int var3, int var4) {
      this.worldSeed = var1;
      this.centerX = var3;
      this.centerZ = var4;
      this.minX = var3 * 16 - 16;
      this.minZ = var4 * 16 - 16;
   }

   public static MeshSnapshot of(World var0, Chunk var1) {
      MeshSnapshot var2 = new MeshSnapshot(var1.worldSeed != 0L ? var1.worldSeed : var0.seed, var1.cx, var1.cz);
      var2.copy(var0, var1);
      return var2;
   }

   public MeshSnapshot refill(World var1, Chunk var2) {
      this.worldSeed = var2.worldSeed != 0L ? var2.worldSeed : var1.seed;
      this.centerX = var2.cx;
      this.centerZ = var2.cz;
      this.minX = this.centerX * 16 - 16;
      this.minZ = this.centerZ * 16 - 16;
      this.copy(var1, var2);
      return this;
   }

   private void copy(World var1, Chunk var2) {
      int var3 = 0;

      for (int var4 = -1; var4 <= 1; var4++) {
         for (int var5 = -1; var5 <= 1; var5++) {
            Chunk var6 = var1.chunk(var2.cx + var5, var2.cz + var4);
            s_copy(this.blocks, var3, var6 != null ? var6.blocks : null);
            s_copy(this.flow, var3, var6 != null ? var6.flow : null);
            s_copy(this.sky, var3, var6 != null ? var6.skyLight : null);
            s_copy(this.blk, var3, var6 != null ? var6.blockLight : null);
            s_copy(this.stress, var3, var6 != null ? var6.stress : null);
            s_copyShort(this.shapes, var3, var6 != null ? var6.shapeData : null);
            s_copyByte(this.fracs, var3, var6 != null ? var6.fracHeight : null);
            var3++;
         }
      }
   }

   private static void s_copy(byte[][] var0, int var1, byte[] var2) {
      if (var0[var1] == null) {
         var0[var1] = new byte[65536];
      }

      if (var2 != null) {
         System.arraycopy(var2, 0, var0[var1], 0, Math.min(var2.length, 65536));
      } else {
         Arrays.fill(var0[var1], (byte)0);
      }
   }

   private static void s_copyShort(short[][] var0, int var1, short[] var2) {
      if (var2 == null) {
         var0[var1] = null;
      } else {
         if (var0[var1] == null || var0[var1].length != var2.length) {
            var0[var1] = new short[var2.length];
         }

         System.arraycopy(var2, 0, var0[var1], 0, var2.length);
      }
   }

   private static void s_copyByte(byte[][] var0, int var1, byte[] var2) {
      if (var2 == null) {
         var0[var1] = null;
      } else {
         if (var0[var1] == null || var0[var1].length != var2.length) {
            var0[var1] = new byte[var2.length];
         }

         System.arraycopy(var2, 0, var0[var1], 0, var2.length);
      }
   }

   private int slot(int var1, int var2) {
      return (var2 - this.centerZ + 1) * 3 + var1 - this.centerX + 1;
   }

   @Override
   public int getBlock(int var1, int var2, int var3) {
      if (var2 < 0) {
         return 11;
      } else if (var2 >= 256) {
         return 0;
      } else {
         int var4 = Math.floorDiv(var1, 16);
         int var5 = Math.floorDiv(var3, 16);
         if (Math.abs(var4 - this.centerX) <= 1 && Math.abs(var5 - this.centerZ) <= 1) {
            byte[] var6 = this.blocks[this.slot(var4, var5)];
            return var6 == null ? 0 : var6[Chunk.idx(var1 & 15, var2, var3 & 15)] & 0xFF;
         } else {
            return 0;
         }
      }
   }

   @Override
   public int getSky(int var1, int var2, int var3) {
      if (var2 < 0) {
         return 0;
      } else if (var2 >= 256) {
         return 15;
      } else {
         int var4 = Math.floorDiv(var1, 16);
         int var5 = Math.floorDiv(var3, 16);
         if (Math.abs(var4 - this.centerX) <= 1 && Math.abs(var5 - this.centerZ) <= 1) {
            byte[] var6 = this.sky[this.slot(var4, var5)];
            return var6 == null ? 15 : var6[Chunk.idx(var1 & 15, var2, var3 & 15)] & 0xFF;
         } else {
            return 15;
         }
      }
   }

   @Override
   public int getBlk(int var1, int var2, int var3) {
      if (var2 >= 0 && var2 < 256) {
         int var4 = Math.floorDiv(var1, 16);
         int var5 = Math.floorDiv(var3, 16);
         if (Math.abs(var4 - this.centerX) <= 1 && Math.abs(var5 - this.centerZ) <= 1) {
            byte[] var6 = this.blk[this.slot(var4, var5)];
            return var6 == null ? 0 : var6[Chunk.idx(var1 & 15, var2, var3 & 15)] & 0xFF;
         } else {
            return 0;
         }
      } else {
         return 0;
      }
   }

   @Override
   public int getFlowAt(int var1, int var2, int var3) {
      if (var2 >= 0 && var2 < 256) {
         int var4 = Math.floorDiv(var1, 16);
         int var5 = Math.floorDiv(var3, 16);
         if (Math.abs(var4 - this.centerX) <= 1 && Math.abs(var5 - this.centerZ) <= 1) {
            byte[] var6 = this.flow[this.slot(var4, var5)];
            return var6 == null ? 0 : var6[Chunk.idx(var1 & 15, var2, var3 & 15)] & 0xFF;
         } else {
            return 0;
         }
      } else {
         return 0;
      }
   }

   @Override
   public float stressAt(int var1, int var2, int var3) {
      if (var2 >= 0 && var2 < 256) {
         int var4 = Math.floorDiv(var1, 16);
         int var5 = Math.floorDiv(var3, 16);
         if (Math.abs(var4 - this.centerX) <= 1 && Math.abs(var5 - this.centerZ) <= 1) {
            byte[] var6 = this.stress[this.slot(var4, var5)];
            return var6 == null ? 0.0F : (float)(var6[Chunk.idx(var1 & 15, var2, var3 & 15)] & 255) / 255.0F;
         } else {
            return 0.0F;
         }
      } else {
         return 0.0F;
      }
   }

   @Override
   public int shapeAt(int var1, int var2, int var3) {
      if (var2 >= 0 && var2 < 256) {
         int var4 = Math.floorDiv(var1, 16);
         int var5 = Math.floorDiv(var3, 16);
         if (Math.abs(var4 - this.centerX) <= 1 && Math.abs(var5 - this.centerZ) <= 1) {
            short[] var6 = this.shapes[this.slot(var4, var5)];
            return var6 == null ? 0 : var6[Chunk.idx(var1 & 15, var2, var3 & 15)] & 65535;
         } else {
            return 0;
         }
      } else {
         return 0;
      }
   }

   @Override
   public int fracStepsAt(int var1, int var2, int var3) {
      if (var2 >= 0 && var2 < 256) {
         int var4 = Math.floorDiv(var1, 16);
         int var5 = Math.floorDiv(var3, 16);
         if (Math.abs(var4 - this.centerX) <= 1 && Math.abs(var5 - this.centerZ) <= 1) {
            byte[] var6 = this.fracs[this.slot(var4, var5)];
            if (var6 == null) {
               return 8;
            } else {
               int var7 = var6[Chunk.idx(var1 & 15, var2, var3 & 15)] & 15;
               return var7 == 0 ? 8 : Math.min(var7, 8);
            }
         } else {
            return 8;
         }
      } else {
         return 8;
      }
   }

   public byte fracRawAt(int var1, int var2, int var3) {
      if (var2 >= 0 && var2 < 256) {
         int var4 = Math.floorDiv(var1, 16);
         int var5 = Math.floorDiv(var3, 16);
         if (Math.abs(var4 - this.centerX) <= 1 && Math.abs(var5 - this.centerZ) <= 1) {
            byte[] var6 = this.fracs[this.slot(var4, var5)];
            return var6 == null ? 0 : var6[Chunk.idx(var1 & 15, var2, var3 & 15)];
         } else {
            return 0;
         }
      } else {
         return 0;
      }
   }

   public Chunk centerChunk() {
      Chunk var1 = new Chunk(this.centerX, this.centerZ);
      System.arraycopy(this.blocks[4], 0, var1.blocks, 0, 65536);
      System.arraycopy(this.flow[4], 0, var1.flow, 0, 65536);
      System.arraycopy(this.sky[4], 0, var1.skyLight, 0, 65536);
      System.arraycopy(this.blk[4], 0, var1.blockLight, 0, 65536);
      System.arraycopy(this.stress[4], 0, var1.stress, 0, 65536);
      if (this.shapes[4] != null) {
         var1.shapeData = new short[65536];
         System.arraycopy(this.shapes[4], 0, var1.shapeData, 0, 65536);
      }

      if (this.fracs[4] != null) {
         var1.fracHeight = new byte[65536];
         System.arraycopy(this.fracs[4], 0, var1.fracHeight, 0, 65536);
      }

      var1.worldSeed = this.worldSeed;
      var1.stage = Chunk.Stage.LIT;
      return var1;
   }

   public long bytes() {
      long var1 = 2949120L;

      for (int var3 = 0; var3 < 9; var3++) {
         if (this.shapes[var3] != null) {
            var1 += (long)this.shapes[var3].length;
         }

         if (this.fracs[var3] != null) {
            var1 += (long)this.fracs[var3].length;
         }
      }

      return var1;
   }
}
