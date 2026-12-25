package bf.world;

import java.util.ArrayList;
import java.util.BitSet;
import java.util.Iterator;

public final class Chunk {
   public static final int SX = 16;
   public static final int SY = 256;
   public static final int SZ = 16;
   public static final int SIZE = 65536;
   public final int cx;
   public final int cz;
   public long worldSeed;
   public volatile boolean modified;
   public volatile long editVersion;
   /** v5.7 P0.5: set by ChunkManager on eviction; World's per-thread chunk memo checks this so a stale memo entry can never be served. */
   public volatile boolean unloaded;
   public final byte[] blocks = new byte[65536];
   public final byte[] flow = new byte[65536];
   public final byte[] skyLight = new byte[65536];
   public final byte[] blockLight = new byte[65536];
   public final byte[] stress = new byte[65536];
   /** v6.0 RAM: lazily allocated (256 KB per chunk) - only structural-stress
    * activity materializes it; untouched chunks never pay the cost. */
   public int[] stressLoad;

   public int[] ensureStressLoad() {
      int[] var1 = this.stressLoad;
      if (var1 == null) {
         synchronized (this) {
            var1 = this.stressLoad;
            if (var1 == null) {
               var1 = new int[65536];
               this.stressLoad = var1;
            }
         }
      }

      return var1;
   }
   public final byte[] power = new byte[65536];
   public final BitSet playerPlaced = new BitSet(65536);
   public final ArrayList<int[]> ghosts = new ArrayList<>();
   public short[] shapeData;
   public byte[] fracHeight;
   public final int[] height = new int[256];

   // R33C (design doc section 3.1): the rain-wetness column store, filled by
   // bf.world.WetnessSystem (20 TPS, WeatherSystem-driven) and read by the
   // Renderer's region-anchored uWetTex (R = surface wetness, G = puddle
   // depth). Per-column (x | z<<4), 0..255. Zero heap churn: fixed arrays.
   // wetF is the FLOAT authority: the byte is only the published quantized
   // view (a byte round-trip per tick would truncate sub-byte rates - the
   // drying law measured 1 byte/tick before wetF existed).
   public final byte[] wet = new byte[256];
   public final byte[] puddle = new byte[256];
   public final float[] wetF = new float[256];
   public final byte[] biome = new byte[256];
   public final boolean[] noFeature = new boolean[256];
   public Chunk.Stage stage = Chunk.Stage.EMPTY;
   public volatile boolean meshDirty = true;
   public boolean lightDirty = true;
   public long lastTouch;
   public Object gpu;
   public int triCount;
   public static final byte FLAG_PINNED_FULL = 16;

   public Chunk(int var1, int var2) {
      this.cx = var1;
      this.cz = var2;
   }

   public static long key(int var0, int var1) {
      return (long)var0 << 32 ^ (long)var1 & 4294967295L;
   }

   public static int idx(int var0, int var1, int var2) {
      return var1 << 8 | var2 << 4 | var0;
   }

   public int getBlock(int var1, int var2, int var3) {
      return var2 >= 0 && var2 < 256 ? this.blocks[idx(var1, var2, var3)] & 0xFF : 0;
   }

   public void setBlockRaw(int var1, int var2, int var3, int var4) {
      if (var2 >= 0 && var2 < 256) {
         this.blocks[idx(var1, var2, var3)] = (byte)var4;
         this.modified = true;
         this.editVersion++;
      }
   }

   public int getFlow(int var1, int var2, int var3) {
      return var2 >= 0 && var2 < 256 ? this.flow[idx(var1, var2, var3)] & 0xFF : 0;
   }

   public int getShape(int var1, int var2, int var3) {
      return var2 >= 0 && var2 < 256 && this.shapeData != null ? this.shapeData[idx(var1, var2, var3)] & 65535 : 0;
   }

   public void setShape(int var1, int var2, int var3, int var4) {
      if (var2 >= 0 && var2 < 256) {
         if (var4 == 0) {
            if (this.shapeData != null) {
               this.shapeData[idx(var1, var2, var3)] = 0;
            }
         } else {
            if (this.shapeData == null) {
               this.shapeData = new short[65536];
            }

            this.shapeData[idx(var1, var2, var3)] = (short)(var4 & 65535);
            this.modified = true;
            this.editVersion++;
         }
      }
   }

   public boolean hasShapes() {
      return this.shapeData != null;
   }

   public byte getFracRaw(int var1, int var2, int var3) {
      return var2 >= 0 && var2 < 256 && this.fracHeight != null ? this.fracHeight[idx(var1, var2, var3)] : 0;
   }

   public int getFracSteps(int var1, int var2, int var3) {
      if (var2 >= 0 && var2 < 256 && this.fracHeight != null) {
         int var4 = this.fracHeight[idx(var1, var2, var3)] & 15;
         return var4 == 0 ? 8 : Math.min(var4, 8);
      } else {
         return 8;
      }
   }

   public float getHeightFloat(int var1, int var2, int var3) {
      return (float)this.getFracSteps(var1, var2, var3) / 8.0F;
   }

   public boolean isPinnedFull(int var1, int var2, int var3) {
      return (this.getFracRaw(var1, var2, var3) & 16) != 0;
   }

   public void setFracRaw(int var1, int var2, int var3, byte var4) {
      if (var2 >= 0 && var2 < 256) {
         if (var4 == 0) {
            if (this.fracHeight != null) {
               this.fracHeight[idx(var1, var2, var3)] = 0;
               this.modified = true;
               this.editVersion++;
            }
         } else {
            if (this.fracHeight == null) {
               this.fracHeight = new byte[65536];
            }

            this.fracHeight[idx(var1, var2, var3)] = var4;
            this.modified = true;
            this.editVersion++;
         }
      }
   }

   public void setFracSteps(int var1, int var2, int var3, int var4, boolean var5) {
      int var6 = Math.max(1, Math.min(8, var4));
      int var7 = (var6 == 8 ? 0 : var6) | (var5 ? 16 : 0);
      this.setFracRaw(var1, var2, var3, (byte)var7);
   }

   public boolean hasFracHeights() {
      if (this.fracHeight == null) {
         return false;
      } else {
         for (byte var4 : this.fracHeight) {
            if (var4 != 0) {
               return true;
            }
         }

         return false;
      }
   }

   public void setFlow(int var1, int var2, int var3, int var4) {
      if (var2 >= 0 && var2 < 256) {
         this.flow[idx(var1, var2, var3)] = (byte)var4;
      }
   }

   public int getSky(int var1, int var2, int var3) {
      if (var2 < 0) {
         return 0;
      } else {
         return var2 >= 256 ? 15 : this.skyLight[idx(var1, var2, var3)] & 0xFF;
      }
   }

   public void setSky(int var1, int var2, int var3, int var4) {
      if (var2 >= 0 && var2 < 256) {
         this.skyLight[idx(var1, var2, var3)] = (byte)var4;
      }
   }

   public int getBlk(int var1, int var2, int var3) {
      return var2 >= 0 && var2 < 256 ? this.blockLight[idx(var1, var2, var3)] & 0xFF : 0;
   }

   public void setBlk(int var1, int var2, int var3, int var4) {
      if (var2 >= 0 && var2 < 256) {
         this.blockLight[idx(var1, var2, var3)] = (byte)var4;
      }
   }

   public int biomeAt(int var1, int var2) {
      return this.biome[var2 << 4 | var1] & 0xFF;
   }

   public void setBiome(int var1, int var2, int var3) {
      this.biome[var2 << 4 | var1] = (byte)var3;
   }

   public int computeHeight(int var1, int var2) {
      for (int var3 = 255; var3 >= 0; var3--) {
         if (this.blocks[idx(var1, var3, var2)] != 0) {
            this.height[var2 << 4 | var1] = var3 + 1;
            return var3 + 1;
         }
      }

      this.height[var2 << 4 | var1] = 0;
      return 0;
   }

   public int heightAt(int var1, int var2) {
      return this.height[var2 << 4 | var1];
   }

   public boolean noFeatureAt(int var1, int var2) {
      return this.noFeature[var2 << 4 | var1];
   }

   public void markNoFeature(int var1, int var2) {
      this.noFeature[var2 << 4 | var1] = true;
   }

   public void markDirty() {
      this.meshDirty = true;
   }

   public void setPlayerPlaced(int var1, int var2, int var3, boolean var4) {
      if (var2 >= 0 && var2 < 256) {
         int var5 = idx(var1, var2, var3);
         if (var4) {
            this.playerPlaced.set(var5);
         } else {
            this.playerPlaced.clear(var5);
         }
      }
   }

   public boolean isPlayerPlaced(int var1, int var2, int var3) {
      return var2 >= 0 && var2 < 256 ? this.playerPlaced.get(idx(var1, var2, var3)) : false;
   }

   public boolean addGhost(int var1, int var2, int var3, int var4) {
      for (int[] var6 : this.ghosts) {
         if (var6[0] == var1 && var6[1] == var2 && var6[2] == var3) {
            return false;
         }
      }

      this.ghosts.add(new int[]{var1, var2, var3, var4});
      return true;
   }

   public int takeGhost(int var1, int var2, int var3) {
      Iterator var4 = this.ghosts.iterator();

      while (var4.hasNext()) {
         int[] var5 = (int[])var4.next();
         if (var5[0] == var1 && var5[1] == var2 && var5[2] == var3) {
            var4.remove();
            return var5[3];
         }
      }

      return -1;
   }

   public int ghostAt(int var1, int var2, int var3) {
      for (int[] var5 : this.ghosts) {
         if (var5[0] == var1 && var5[1] == var2 && var5[2] == var3) {
            return var5[3];
         }
      }

      return -1;
   }

   public int powerLevel(int var1, int var2, int var3) {
      return var2 >= 0 && var2 < 256 ? this.power[idx(var1, var2, var3)] & 15 : 0;
   }

   public void setPowerLevel(int var1, int var2, int var3, int var4) {
      if (var2 >= 0 && var2 < 256) {
         this.power[idx(var1, var2, var3)] = (byte)(Math.min(15, Math.max(0, var4)) & 15);
      }
   }

   public static enum Stage {
      EMPTY,
      TERRAIN,
      DECORATED,
      LIT,
      MESHED;
   }
}
