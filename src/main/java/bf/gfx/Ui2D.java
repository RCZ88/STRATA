package bf.gfx;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import org.lwjgl.opengl.GL45C;

public final class Ui2D {
   public static final int LAYER_SOLID = -1;
   public static final int LAYER_FONT = 100000;
   private final Shader shader;
   private final int vao;
   private final int vbo;
   private final ByteBuffer buf = ByteBuffer.allocateDirect(1048576).order(ByteOrder.nativeOrder());
   private int quads;
   private int fontTex;
   private int atlasTex;
   private final int[] fontCells = new int[128];
   private int resW;
   private int resH;
   private float scale = 2.0F;
   public static final float[] SOOT = new float[]{0.055F, 0.06F, 0.075F};
   public static final float[] CONCRETE = new float[]{0.3F, 0.31F, 0.33F};
   public static final float[] BRASS = new float[]{0.78F, 0.6F, 0.29F};
   public static final float[] VOLTAGE = new float[]{1.0F, 0.72F, 0.29F};
   public static final float[] HAZARD = new float[]{0.91F, 0.63F, 0.13F};
   public static final float[] CERAMIC = new float[]{0.92F, 0.9F, 0.87F};
   public static final float[] CYAN = new float[]{0.2F, 0.9F, 1.0F};
   // ---- v5.6 "Tactile Industrial Sci-Fi (Diegetic Telemetry)" design tokens ----
   // Surfaces: layered gunmetal panels (never flat black)
   public static final float[] LAYER0 = new float[]{0.055F, 0.071F, 0.09F};
   public static final float[] LAYER1 = new float[]{0.086F, 0.11F, 0.141F};
   public static final float[] LAYER2 = new float[]{0.118F, 0.149F, 0.192F};
   public static final float[] BORDER_SUBTLE = new float[]{0.173F, 0.216F, 0.275F};
   public static final float[] BORDER_STRONG = new float[]{0.278F, 0.345F, 0.431F};
   public static final float[] BORDER_FOCUS = new float[]{0.22F, 0.741F, 0.973F};
   public static final float[] TEXT_PRIMARY = new float[]{0.933F, 0.949F, 0.969F};
   public static final float[] TEXT_SECONDARY = new float[]{0.639F, 0.694F, 0.761F};
   public static final float[] TEXT_MUTED = new float[]{0.404F, 0.467F, 0.541F};
   // Semantic telemetry
   public static final float[] SEM_POWER = new float[]{0.22F, 0.741F, 0.973F};
   public static final float[] SEM_THERMAL = new float[]{0.976F, 0.451F, 0.086F};
   public static final float[] SEM_CRIT = new float[]{0.937F, 0.267F, 0.267F};
   public static final float[] SEM_CRYO = new float[]{0.024F, 0.714F, 0.831F};
   public static final float[] SEM_SUCCESS = new float[]{0.133F, 0.773F, 0.369F};
   public static final float[] SEM_WARN = new float[]{0.961F, 0.604F, 0.043F};
   public static final float[] SEM_POISE = new float[]{0.918F, 0.69F, 0.031F};

   public Ui2D(Shader var1) {
      this.shader = var1;
      this.vao = GL45C.glGenVertexArrays();
      this.vbo = GL45C.glGenBuffers();
      GL45C.glBindVertexArray(this.vao);
      GL45C.glBindBuffer(34962, this.vbo);
      GL45C.glEnableVertexAttribArray(0);
      GL45C.glVertexAttribPointer(0, 2, 5126, false, 36, 0L);
      GL45C.glEnableVertexAttribArray(1);
      GL45C.glVertexAttribPointer(1, 2, 5126, false, 36, 8L);
      GL45C.glEnableVertexAttribArray(2);
      GL45C.glVertexAttribPointer(2, 1, 5126, false, 36, 16L);
      GL45C.glEnableVertexAttribArray(3);
      GL45C.glVertexAttribPointer(3, 4, 5126, false, 36, 20L);
      GL45C.glBindBuffer(34962, 0);
      GL45C.glBindVertexArray(0);
   }

   public void setFont(int var1, int[] var2) {
      this.fontTex = var1;
      this.fontCells(var2);
   }

   private void fontCells(int[] var1) {
      System.arraycopy(var1, 0, this.fontCells, 0, Math.min(var1.length, this.fontCells.length));
   }

   public void setAtlas(int var1) {
      this.atlasTex = var1;
   }

   public int fontTexture() {
      return this.fontTex;
   }

   public float textScale() {
      return this.scale;
   }

   public void setTextScale(float var1) {
      this.scale = var1;
   }

   public void begin(int var1, int var2) {
      this.resW = var1;
      this.resH = var2;
      this.quads = 0;
      this.buf.clear();
      this.shader.bind();
      this.shader.set("uRes", (float)var1, (float)var2);
      GL45C.glActiveTexture(33984);
      GL45C.glBindTexture(3553, this.fontTex);
      GL45C.glActiveTexture(33985);
      GL45C.glBindTexture(35866, this.atlasTex);
      this.shader.set("uFont", 0);
      this.shader.set("uAtlas", 1);
      GL45C.glDisable(2929);
      GL45C.glEnable(3042);
      GL45C.glBlendFunc(770, 771);
      GL45C.glDisable(2884);
      GL45C.glBindVertexArray(this.vao);
   }

   private void vert(float var1, float var2, float var3, float var4, float var5, float var6, float var7, float var8, float var9) {
      this.buf.putFloat(var1).putFloat(var2).putFloat(var3).putFloat(var4).putFloat(var5).putFloat(var6).putFloat(var7).putFloat(var8).putFloat(var9);
   }

   public void quadRaw(
      float var1,
      float var2,
      float var3,
      float var4,
      float var5,
      float var6,
      float var7,
      float var8,
      int var9,
      float var10,
      float var11,
      float var12,
      float var13
   ) {
      if (this.quads * 36 + 36 > this.buf.capacity()) {
         this.flush();
      }

      this.vert(var1, var2, var5, var6, (float)var9, var10, var11, var12, var13);
      this.vert(var3, var2, var7, var6, (float)var9, var10, var11, var12, var13);
      this.vert(var3, var4, var7, var8, (float)var9, var10, var11, var12, var13);
      this.vert(var1, var2, var5, var6, (float)var9, var10, var11, var12, var13);
      this.vert(var3, var4, var7, var8, (float)var9, var10, var11, var12, var13);
      this.vert(var1, var4, var5, var8, (float)var9, var10, var11, var12, var13);
      this.quads += 6;
   }

   public void rect(float var1, float var2, float var3, float var4, float var5, float var6, float var7, float var8) {
      this.quadRaw(var1, var2, var1 + var3, var2 + var4, 0.0F, 0.0F, 1.0F, 1.0F, -1, var5, var6, var7, var8);
   }

   public void panel(float var1, float var2, float var3, float var4, float var5, float var6, float var7, float var8) {
      this.rect(var1, var2, var3, var4, var5, var6, var7, var8);
      this.rect(var1, var2, var3, 1.0F, var5 * 1.6F, var6 * 1.6F, var7 * 1.6F, 0.9F);
      this.rect(var1, var2 + var4 - 1.0F, var3, 1.0F, var5 * 0.5F, var6 * 0.5F, var7 * 0.5F, 0.9F);
      this.rect(var1, var2, 1.0F, var4, var5 * 1.4F, var6 * 1.4F, var7 * 1.4F, 0.9F);
      this.rect(var1 + var3 - 1.0F, var2, 1.0F, var4, var5 * 0.5F, var6 * 0.5F, var7 * 0.5F, 0.9F);
   }

   public int textWidth(String var1, float var2) {
      return (int)((float)(var1.length() * 6) * var2);
   }

   public void text(float var1, float var2, String var3, float var4, float var5, float var6, float var7) {
      this.text(var1, var2, var3, var4, var5, var6, var7, this.scale);
   }

   public void text(float var1, float var2, String var3, float var4, float var5, float var6, float var7, float var8) {
      float var9 = var1;

      for (int var10 = 0; var10 < var3.length(); var10++) {
         char var11 = Character.toUpperCase(var3.charAt(var10));
         if (var11 >= 128) {
            var11 = '?';
         }

         int var12 = this.fontCells[var11];
         float var13 = (float)(var12 & 65535) / 96.0F;
         float var14 = (float)(var12 >> 16 & 65535) / 32.0F;
         this.quadRaw(var9, var2, var9 + 5.0F * var8, var2 + 7.0F * var8, var13, var14, var13 + 0.052083332F, var14 + 0.21875F, 100000, var4, var5, var6, var7);
         var9 += 6.0F * var8;
      }
   }

   public void textC(float var1, float var2, String var3, float var4, float var5, float var6, float var7) {
      this.text(var1 - (float)this.textWidth(var3, this.scale) * 0.5F, var2, var3, var4, var5, var6, var7);
   }

   public void textC(float var1, float var2, String var3, float var4, float var5, float var6, float var7, float var8) {
      this.text(var1 - (float)this.textWidth(var3, var8) * 0.5F, var2, var3, var4, var5, var6, var7, var8);
   }

   public void triangle(float var1, float var2, float var3, float var4, float var5, float var6, float var7, float var8, float var9, float var10) {
      if (this.quads * 36 + 36 > this.buf.capacity()) {
         this.flush();
      }

      this.vert(var1, var2, 0.0F, 0.0F, -1.0F, var7, var8, var9, var10);
      this.vert(var3, var4, 0.0F, 0.0F, -1.0F, var7, var8, var9, var10);
      this.vert(var5, var6, 0.0F, 0.0F, -1.0F, var7, var8, var9, var10);
      this.quads += 3;
   }

   public void quadCorners(float[] var1, float[] var2, int var3, float var4, float var5, float var6, float var7) {
      int[] var8 = new int[]{0, 1, 2, 0, 2, 3};

      for (int var12 : var8) {
         this.vert(var1[var12 * 2], var1[var12 * 2 + 1], var2[var12 * 2], var2[var12 * 2 + 1], (float)var3, var4, var5, var6, var7);
      }

      this.quads += 6;
   }

   public void icon(float var1, float var2, float var3, int var4, int var5) {
      int var6 = var5 >= 0 ? var5 : var4;
      int var7 = var4 >= 0 ? var4 : var6;
      if (var6 >= 0 && var7 >= 0) {
         float var8 = var3 * 0.5F;
         float var9 = var3 * 0.25F;
         float var10 = var3 * 0.5F;
         this.quadCorners(
            new float[]{var1 + var8, var2, var1 + var3, var2 + var9, var1 + var8, var2 + var9 * 2.0F, var1, var2 + var9},
            new float[]{0.5F, 0.5F, 1.0F, 0.0F, 0.5F, 0.5F, 0.0F, 0.0F},
            var7,
            1.05F,
            1.05F,
            1.05F,
            1.0F
         );
         this.quadCorners(
            new float[]{var1, var2 + var9, var1 + var8, var2 + var9 * 2.0F, var1 + var8, var2 + var9 * 2.0F + var10, var1, var2 + var9 + var10},
            new float[]{0.0F, 0.0F, 0.0F, 1.0F, 1.0F, 1.0F, 1.0F, 0.0F},
            var6,
            0.74F,
            0.74F,
            0.74F,
            1.0F
         );
         this.quadCorners(
            new float[]{var1 + var8, var2 + var9 * 2.0F, var1 + var3, var2 + var9, var1 + var3, var2 + var9 + var10, var1 + var8, var2 + var9 * 2.0F + var10},
            new float[]{0.0F, 1.0F, 0.0F, 0.0F, 1.0F, 0.0F, 1.0F, 1.0F},
            var6,
            0.52F,
            0.52F,
            0.52F,
            1.0F
         );
      } else {
         this.rect(var1, var2, var3, var3, 0.8F, 0.2F, 0.2F, 1.0F);
      }
   }

   public void iconFlat(float var1, float var2, float var3, int var4) {
      if (var4 < 0) {
         this.rect(var1, var2, var3, var3, 0.8F, 0.2F, 0.2F, 1.0F);
      } else {
         this.quadRaw(var1, var2, var1 + var3, var2 + var3, 0.0F, 0.0F, 1.0F, 1.0F, var4, 1.0F, 1.0F, 1.0F, 1.0F);
      }
   }

   public void plate(float var1, float var2, float var3, float var4, float var5) {
      float[] var6 = SOOT;
      float var7 = 0.94F;
      this.rect(var1 + var5, var2, var3 - var5 * 2.0F, var4, var6[0], var6[1], var6[2], var7);
      this.rect(var1, var2 + var5, var5, var4 - var5 * 2.0F, var6[0], var6[1], var6[2], var7);
      this.rect(var1 + var3 - var5, var2 + var5, var5, var4 - var5 * 2.0F, var6[0], var6[1], var6[2], var7);
      this.triangle(var1, var2 + var5, var1 + var5, var2, var1 + var5, var2 + var5, var6[0], var6[1], var6[2], var7);
      this.triangle(var1 + var3 - var5, var2, var1 + var3, var2 + var5, var1 + var3 - var5, var2 + var5, var6[0], var6[1], var6[2], var7);
      this.triangle(var1, var2 + var4 - var5, var1 + var5, var2 + var4 - var5, var1 + var5, var2 + var4, var6[0], var6[1], var6[2], var7);
      this.triangle(var1 + var3 - var5, var2 + var4 - var5, var1 + var3, var2 + var4 - var5, var1 + var3 - var5, var2 + var4, var6[0], var6[1], var6[2], var7);
      this.rect(var1 + var5, var2, var3 - var5 * 2.0F, 1.0F, var6[0] * 3.2F + 0.12F, var6[1] * 3.2F + 0.12F, var6[2] * 3.2F + 0.13F, 0.85F);
      this.rect(var1, var2 + var5, 1.0F, var4 - var5 * 2.0F, var6[0] * 2.4F + 0.08F, var6[1] * 2.4F + 0.08F, var6[2] * 2.4F + 0.09F, 0.8F);
      this.rect(var1 + var5, var2 + var4 - 1.0F, var3 - var5 * 2.0F, 1.0F, 0.0F, 0.0F, 0.0F, 0.6F);
      this.rect(var1 + var3 - 1.0F, var2 + var5, 1.0F, var4 - var5 * 2.0F, 0.0F, 0.0F, 0.0F, 0.5F);
   }

   public void screenPanel(float var1, float var2, float var3, float var4) {
      this.rect(var1, var2, var3, var4, 0.012F, 0.02F, 0.032F, 0.93F);

      for (float var5 = var2 + 3.0F; var5 < var2 + var4 - 2.0F; var5 += 4.0F) {
         this.rect(var1 + 2.0F, var5, var3 - 4.0F, 1.0F, 0.06F, 0.1F, 0.13F, 0.55F);
      }

      this.rect(var1, var2, var3, 1.0F, BRASS[0] * 0.5F, BRASS[1] * 0.5F, BRASS[2] * 0.5F, 0.8F);
      this.rect(var1, var2 + var4 - 1.0F, var3, 1.0F, BRASS[0] * 0.3F, BRASS[1] * 0.3F, BRASS[2] * 0.3F, 0.7F);
      this.rect(var1, var2, 1.0F, var4, BRASS[0] * 0.4F, BRASS[1] * 0.4F, BRASS[2] * 0.4F, 0.75F);
      this.rect(var1 + var3 - 1.0F, var2, 1.0F, var4, BRASS[0] * 0.3F, BRASS[1] * 0.3F, BRASS[2] * 0.3F, 0.7F);
   }

   public void voltageRail(float var1, float var2, float var3) {
      this.rect(var1, var2, 3.0F, var3, VOLTAGE[0], VOLTAGE[1], VOLTAGE[2], 0.95F);
      this.rect(var1 + 3.0F, var2, 1.0F, var3, VOLTAGE[0] * 0.5F, VOLTAGE[1] * 0.5F, VOLTAGE[2] * 0.5F, 0.55F);
   }

   public void hazardStripes(float var1, float var2, float var3, float var4) {
      this.rect(var1, var2, var3, var4, 0.09F, 0.08F, 0.06F, 0.95F);

      for (float var5 = var1 - var4; var5 < var1 + var3; var5 += var4 * 2.4F) {
         float var6 = Math.max(var5, var1);
         float var7 = Math.min(Math.max(var5 + var4, var1), var1 + var3);
         float var8 = Math.min(var5 + 2.0F * var4, var1 + var3);
         float var9 = Math.max(Math.min(var5 + var4, var1 + var3), var1);
         if (!(var8 <= var6)) {
            float var10 = HAZARD[0];
            float var11 = HAZARD[1];
            float var12 = HAZARD[2];
            this.triangle(var6, var2 + var4, var9, var2 + var4, Math.max(var6, Math.min(var9, (var6 + var9) / 2.0F)), var2, var10, var11, var12, 0.85F);
            this.triangle(var7, var2, var8, var2, Math.max(var7, Math.min(var8, (var7 + var8) / 2.0F)), var2 + var4, var10, var11, var12, 0.85F);
         }
      }
   }

   public void toggleSwitch(float var1, float var2, float var3, float var4, boolean var5) {
      this.rect(var1, var2, var3, var4, 0.1F, 0.11F, 0.13F, 0.95F);
      this.rect(var1, var2, var3, 1.0F, 0.22F, 0.23F, 0.26F, 0.9F);
      this.rect(var1, var2 + var4 - 1.0F, var3, 1.0F, 0.0F, 0.0F, 0.0F, 0.6F);
      float var6 = var3 * 0.52F;
      this.rect(var1 + 2.0F, var2 + 2.0F, var3 - 4.0F, var4 - 4.0F, 0.045F, 0.05F, 0.065F, 1.0F);
      if (var5) {
         this.rect(var1 + 2.0F, var2 + 2.0F, var3 - 4.0F, var4 - 4.0F, VOLTAGE[0] * 0.16F, VOLTAGE[1] * 0.16F, VOLTAGE[2] * 0.16F, 0.75F);
         this.rect(var1 + var3 - var6 - 2.0F, var2 + 2.0F, var6, var4 - 4.0F, VOLTAGE[0], VOLTAGE[1], VOLTAGE[2], 0.95F);
         this.rect(var1 + var3 - var6 - 2.0F, var2 + 2.0F, var6, 1.0F, 1.0F, 0.85F, 0.5F, 1.0F);
      } else {
         this.rect(var1 + 2.0F, var2 + 2.0F, var6, var4 - 4.0F, 0.34F, 0.35F, 0.38F, 0.9F);
      }
   }

   public void meter(float var1, float var2, float var3, float var4, float var5, float[] var6) {
      this.rect(var1, var2, var3, var4, 0.07F, 0.075F, 0.09F, 0.95F);
      this.rect(var1, var2, var3, 1.0F, 0.16F, 0.17F, 0.19F, 0.85F);
      float var7 = Math.max(0.0F, Math.min(1.0F, var5)) * (var3 - 2.0F);
      if (var7 > 0.0F) {
         this.rect(var1 + 1.0F, var2 + 1.0F, var7, var4 - 2.0F, var6[0], var6[1], var6[2], 0.92F);
      }

      this.rect(var1, var2, 1.0F, var4, BRASS[0] * 0.5F, BRASS[1] * 0.5F, BRASS[2] * 0.5F, 0.8F);
      this.rect(var1 + var3 - 1.0F, var2, 1.0F, var4, BRASS[0] * 0.5F, BRASS[1] * 0.5F, BRASS[2] * 0.5F, 0.8F);
   }

   public void hazardTicks(float var1, float var2, float var3, float var4, int var5, float[] var6, int var7) {
      float var8 = (var3 - (float)((var5 - 1) * 2)) / (float)var5;

      for (int var9 = 0; var9 < var5; var9++) {
         float var10 = var1 + (float)var9 * (var8 + 2.0F);
         boolean var11 = var9 < var7;
         this.rect(var10, var2, var8, var4, var11 ? var6[0] : 0.13F, var11 ? var6[1] : 0.13F, var11 ? var6[2] : 0.14F, var11 ? 0.95F : 0.8F);
      }
   }

   /** v5.6 status pill: color + glyph + text (never color alone). */
   public void statusPill(float var1, float var2, String var3, String var4, float[] var5, float var6) {
      float var7 = this.textWidth(var4, var6) + 22.0F;
      this.rect(var1, var2, var7, 14.0F * var6, var5[0] * 0.14F, var5[1] * 0.14F, var5[2] * 0.14F, 0.92F);
      this.rect(var1, var2, var7, 1.0F, var5[0], var5[1], var5[2], 0.9F);
      this.rect(var1, var2 + 14.0F * var6 - 1.0F, var7, 1.0F, var5[0] * 0.7F, var5[1] * 0.7F, var5[2] * 0.7F, 0.9F);
      this.rect(var1 + 5.0F * var6, var2 + 4.0F * var6, 3.0F, 3.0F, var5[0], var5[1], var5[2], 1.0F);
      this.text(var1 + 13.0F * var6, var2 + 3.5F * var6, var4, var5[0], var5[1], var5[2], 1.0F, var6);
   }

   /** v5.6 chamfered SDF-style panel (1px border, corner cuts - the spec's tactile panels). */
   public void chamferPanel(float var1, float var2, float var3, float var4, float var5, boolean var6) {
      float[] var7 = var6 ? BORDER_FOCUS : BORDER_STRONG;
      this.rect(var1, var2, var3, var4, LAYER1[0], LAYER1[1], LAYER1[2], 0.96F);
      this.rect(var1, var2, var3, 1.0F, var7[0], var7[1], var7[2], 0.9F);
      this.rect(var1, var2 + var4 - 1.0F, var3, 1.0F, var7[0] * 0.7F, var7[1] * 0.7F, var7[2] * 0.7F, 0.85F);
      this.rect(var1, var2, 1.0F, var4, var7[0] * 0.85F, var7[1] * 0.85F, var7[2] * 0.85F, 0.9F);
      this.rect(var1 + var3 - 1.0F, var2, 1.0F, var4, var7[0] * 0.7F, var7[1] * 0.7F, var7[2] * 0.7F, 0.85F);
      // corner cut accents (top-left + bottom-right)
      float var8 = Math.min(6.0F * var5, Math.min(var3, var4) * 0.3F);
      this.rect(var1, var2, var8, 1.0F, SEM_POWER[0], SEM_POWER[1], SEM_POWER[2], 0.55F);
      this.rect(var1 + var3 - var8, var2 + var4 - 1.0F, var8, 1.0F, SEM_POWER[0], SEM_POWER[1], SEM_POWER[2], 0.55F);
   }

   /** v5.6 world-interaction prompt: [KEY] ACTION chip shown center-lower (crosshair area). */
   public void keyPrompt(float var1, float var2, String var3, String var4, float var5) {
      float var6 = this.textWidth(var3, var5);
      float var7 = this.textWidth(var4, var5 * 0.8F);
      float var8 = var6 + var7 + 26.0F * var5;
      float var9 = var1 - var8 / 2.0F;
      this.rect(var9, var2, var8, 16.0F * var5, 0.03F, 0.035F, 0.045F, 0.78F);
      this.rect(var9, var2, var8, 1.0F, BORDER_SUBTLE[0], BORDER_SUBTLE[1], BORDER_SUBTLE[2], 0.9F);
      this.rect(var9, var2 + 16.0F * var5 - 1.0F, var8, 1.0F, BORDER_SUBTLE[0], BORDER_SUBTLE[1], BORDER_SUBTLE[2], 0.9F);
      // key chip
      this.rect(var9 + 4.0F * var5, var2 + 3.0F * var5, var6 + 10.0F * var5, 10.0F * var5, LAYER2[0], LAYER2[1], LAYER2[2], 1.0F);
      this.rect(var9 + 4.0F * var5, var2 + 3.0F * var5, var6 + 10.0F * var5, 1.0F, BORDER_STRONG[0], BORDER_STRONG[1], BORDER_STRONG[2], 0.9F);
      this.textC(var9 + 4.0F * var5 + (var6 + 10.0F * var5) / 2.0F, var2 + 4.2F * var5, var3, TEXT_PRIMARY[0], TEXT_PRIMARY[1], TEXT_PRIMARY[2], 1.0F, var5);
      this.text(var9 + var6 + 18.0F * var5, var2 + 4.0F * var5, var4, TEXT_SECONDARY[0], TEXT_SECONDARY[1], TEXT_SECONDARY[2], 0.95F, var5 * 0.8F);
   }

   public void flush() {
      if (this.quads != 0) {
         this.buf.flip();
         GL45C.glBindBuffer(34962, this.vbo);
         GL45C.glBufferData(34962, this.buf, 35040);
         GL45C.glDrawArrays(4, 0, this.quads);
         bf.debug.Observe.countDraw();
         GL45C.glBindBuffer(34962, 0);
         this.quads = 0;
         this.buf.clear();
      }
   }

   public void end() {
      this.flush();
      GL45C.glBindVertexArray(0);
      GL45C.glDisable(3042);
      GL45C.glEnable(2929);
      GL45C.glEnable(2884);
   }
}
