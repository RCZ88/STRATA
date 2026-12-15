package bf.gfx;

import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector4f;

public final class CascadeShadowSystem {
   public static final int CASCADES = 3;
   public static final float[] SPLITS = new float[]{18.0F, 52.0F, 150.0F};
   private final Matrix4f invViewProj = new Matrix4f();
   private final Matrix4f lightView = new Matrix4f();
   private final Matrix4f lightProj = new Matrix4f();
   private final Vector3f[] corners = new Vector3f[8];
   private final Vector3f center = new Vector3f();
   private final Vector3f up = new Vector3f();
   private final Vector3f eye = new Vector3f();
   private final Vector4f tmp = new Vector4f();

   public CascadeShadowSystem() {
      for (int var1 = 0; var1 < 8; var1++) {
         this.corners[var1] = new Vector3f();
      }
   }

   public void updateCascades(Matrix4f var1, float var2, float var3, float var4, Vector3f var5, int var6, Matrix4f[] var7, float[] var8) {
      float var9 = Math.max(var4, 0.05F);

      for (int var10 = 0; var10 < 3; var10++) {
         float var11 = SPLITS[var10];
         new Matrix4f().perspective(var2, var3, var9, var11).mul(var1, this.invViewProj).invert();
         this.center.zero();
         int var12 = 0;

         for (int var13 = 0; var13 < 2; var13++) {
            for (int var14 = 0; var14 < 2; var14++) {
               for (int var15 = 0; var15 < 2; var15++) {
                  this.tmp.set((float)var13 * 2.0F - 1.0F, (float)var14 * 2.0F - 1.0F, (float)var15 * 2.0F - 1.0F, 1.0F).mul(this.invViewProj);
                  this.corners[var12].set(this.tmp.x / this.tmp.w, this.tmp.y / this.tmp.w, this.tmp.z / this.tmp.w);
                  this.center.add(this.corners[var12]);
                  var12++;
               }
            }
         }

         this.center.div(8.0F);
         float var20 = 0.0F;

         for (int var22 = 0; var22 < 8; var22++) {
            var20 = Math.max(var20, this.corners[var22].distance(this.center));
         }

         var20 = (float)(Math.ceil((double)var20 * 16.0) / 16.0);
         if (Math.abs(var5.y) > 0.98F) {
            this.up.set(0.0F, 0.0F, 1.0F);
         } else {
            this.up.set(0.0F, 1.0F, 0.0F);
         }

         float var23 = var20 + 96.0F;
         this.eye.set(this.center).fma(var23, var5);
         this.lightView.setLookAt(this.eye, this.center, this.up);
         float var24 = var20 * 2.0F / (float)var6;
         var8[var10] = var24;
         this.tmp.set(this.center.x, this.center.y, this.center.z, 1.0F).mul(this.lightView);
         float var16 = (float)Math.floor((double)(this.tmp.x / var24)) * var24;
         float var17 = (float)Math.floor((double)(this.tmp.y / var24)) * var24;
         float var18 = this.tmp.x - var16;
         float var19 = this.tmp.y - var17;
         this.lightProj.setOrtho(-var20 - var18, var20 - var18, -var20 - var19, var20 - var19, 0.5F, var23 + var20 + 64.0F);
         this.lightProj.mul(this.lightView, var7[var10]);
         var9 = var11;
      }
   }
}
