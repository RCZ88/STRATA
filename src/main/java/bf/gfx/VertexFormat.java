package bf.gfx;

import org.lwjgl.opengl.GL45C;

public final class VertexFormat {
   public static final int CHUNK_FLOATS = 13;
   public static final int CHUNK_STRIDE = 52;
   public static final int CHUNK_ATTRS = 8;
   public static final int[] CHUNK_SIZES = new int[]{3, 2, 1, 3, 1, 1, 1, 1};
   public static final int[] CHUNK_OFFSETS = new int[]{0, 12, 20, 24, 36, 40, 44, 48};
   public static final int CHUNK_POS = 0;
   public static final int CHUNK_UV = 1;
   public static final int CHUNK_LAYER = 2;
   public static final int CHUNK_NORMAL = 3;
   public static final int CHUNK_SKY = 4;
   public static final int CHUNK_BLK = 5;
   public static final int CHUNK_AO = 6;
   public static final int CHUNK_EMIS = 7;
   public static final int LIQUID_FLOATS = 11;
   public static final int LIQUID_STRIDE = 44;
   public static final int MOB_FLOATS = 10;
   public static final int MOB_STRIDE = 40;
   public static final int LINE_FLOATS = 7;
   public static final int LINE_STRIDE = 28;

   private VertexFormat() {
   }

   public static void applyChunkLayout() {
      for (int var0 = 0; var0 < 8; var0++) {
         GL45C.glEnableVertexAttribArray(var0);
         GL45C.glVertexAttribPointer(var0, CHUNK_SIZES[var0], 5126, false, 52, (long)CHUNK_OFFSETS[var0]);
      }
   }

   public static void applyLiquidLayout() {
      GL45C.glEnableVertexAttribArray(0);
      GL45C.glVertexAttribPointer(0, 3, 5126, false, 44, 0L);
      GL45C.glEnableVertexAttribArray(1);
      GL45C.glVertexAttribPointer(1, 1, 5126, false, 44, 12L);
      GL45C.glEnableVertexAttribArray(2);
      GL45C.glVertexAttribPointer(2, 1, 5126, false, 44, 16L);
      GL45C.glEnableVertexAttribArray(3);
      GL45C.glVertexAttribPointer(3, 1, 5126, false, 44, 20L);
      GL45C.glEnableVertexAttribArray(4);
      GL45C.glVertexAttribPointer(4, 1, 5126, false, 44, 24L);
      GL45C.glEnableVertexAttribArray(5);
      GL45C.glVertexAttribPointer(5, 1, 5126, false, 44, 28L);
      GL45C.glEnableVertexAttribArray(6);
      GL45C.glVertexAttribPointer(6, 1, 5126, false, 44, 32L);
      // R32 (water-body eligibility): per-corner geometric weight + the
      // 5-state body classification (FLAT/RIPPLING/FLOWING/SWELL/BREAKING).
      GL45C.glEnableVertexAttribArray(7);
      GL45C.glVertexAttribPointer(7, 1, 5126, false, 44, 36L);
      GL45C.glEnableVertexAttribArray(8);
      GL45C.glVertexAttribPointer(8, 1, 5126, false, 44, 40L);
   }

   public static void applyPosLightLayout() {
      GL45C.glEnableVertexAttribArray(0);
      GL45C.glVertexAttribPointer(0, 3, 5126, false, 16, 0L);
      GL45C.glEnableVertexAttribArray(1);
      GL45C.glVertexAttribPointer(1, 1, 5126, false, 16, 12L);
      GL45C.glEnableVertexAttribArray(2);
      GL45C.glVertexAttribPointer(2, 1, 5126, false, 16, 16L);
      GL45C.glEnableVertexAttribArray(3);
      GL45C.glVertexAttribPointer(3, 1, 5126, false, 16, 20L);
   }

   public static void applyMobLayout() {
      GL45C.glEnableVertexAttribArray(0);
      GL45C.glVertexAttribPointer(0, 3, 5126, false, 40, 0L);
      GL45C.glEnableVertexAttribArray(1);
      GL45C.glVertexAttribPointer(1, 3, 5126, false, 40, 12L);
      GL45C.glEnableVertexAttribArray(2);
      GL45C.glVertexAttribPointer(2, 4, 5126, false, 40, 24L);
   }

   public static void applyLineLayout() {
      GL45C.glEnableVertexAttribArray(0);
      GL45C.glVertexAttribPointer(0, 3, 5126, false, 28, 0L);
      GL45C.glEnableVertexAttribArray(1);
      GL45C.glVertexAttribPointer(1, 4, 5126, false, 28, 12L);
   }
}
