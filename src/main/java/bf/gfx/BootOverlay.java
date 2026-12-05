package bf.gfx;

import org.lwjgl.glfw.GLFW;
import org.lwjgl.opengl.GL45C;

public final class BootOverlay implements BootProgress {
   private final Ui2D ui;
   private final long window;
   private int w;
   private int h;
   private final String headline;
   private final String subline;
   private int stepsDone;
   private int stepsTotal;
   private String current = "starting";
   private boolean closed;

   public BootOverlay(long var1, int var3, int var4, String var5, String var6) {
      this.window = var1;
      this.w = var3;
      this.h = var4;
      this.headline = var5;
      this.subline = var6;
      this.ui = new Ui2D(new Shader("hud"));
      int[] var7 = new int[128];
      int var8 = Hud.buildFont(var7);
      this.ui.setFont(var8, var7);
      this.ui.setAtlas(var8);
      this.ui.setTextScale(2.0F);
   }

   public void frame() {
      if (!this.closed) {
         GL45C.glClearColor(0.012F, 0.016F, 0.026F, 1.0F);
         GL45C.glClear(16640);
         this.ui.begin(this.w, this.h);
         float var1 = Math.max(1.4F, (float)this.h / 540.0F);
         this.ui.textC((float)this.w / 2.0F, (float)this.h * 0.42F, this.headline, 1.0F, 0.72F, 0.29F, 1.0F, var1 * 1.9F);
         if (this.subline != null && !this.subline.isEmpty()) {
            this.ui.textC((float)this.w / 2.0F, (float)this.h * 0.42F + 26.0F * var1, this.subline, 0.55F, 0.62F, 0.74F, 0.95F, var1 * 0.9F);
         }

         float var2 = Math.min((float)this.w * 0.5F, 520.0F * var1);
         float var3 = (float)this.w / 2.0F - var2 / 2.0F;
         float var4 = (float)this.h * 0.56F;
         float var5 = this.stepsTotal <= 0 ? 0.0F : Math.clamp((float)this.stepsDone / (float)this.stepsTotal, 0.0F, 1.0F);
         this.ui.rect(var3, var4, var2, 8.0F * var1, 0.07F, 0.08F, 0.11F, 1.0F);
         this.ui.rect(var3, var4, var2 * var5, 8.0F * var1, 1.0F, 0.72F, 0.29F, 1.0F);
         String var6 = "BOOTING STRATA  " + this.stepsDone + "/" + Math.max(this.stepsTotal, this.stepsDone) + "  -  " + this.current.toUpperCase();
         this.ui.textC((float)this.w / 2.0F, var4 + 16.0F * var1, var6, 0.75F, 0.82F, 0.94F, 1.0F, var1 * 0.85F);
         this.ui.end();
         GLFW.glfwPollEvents();
         GLFW.glfwSwapBuffers(this.window);
      }
   }

   @Override
   public void bootStep(String var1, int var2) {
      this.stepsDone++;
      if (var2 > this.stepsTotal) {
         this.stepsTotal = var2;
      }

      this.current = var1;
      this.frame();
   }

   public void finish() {
      this.stepsDone = this.stepsTotal;
      this.current = "ready";
      this.frame();
      this.closed = true;
      GL45C.glClearColor(0.0F, 0.0F, 0.0F, 0.0F);
      GL45C.glClear(16384);
   }

   public boolean isClosed() {
      return this.closed;
   }

   public int stepsDone() {
      return this.stepsDone;
   }

   public int stepsTotal() {
      return this.stepsTotal;
   }

   public String current() {
      return this.current;
   }

   public void resize(int var1, int var2) {
      this.w = Math.max(1, var1);
      this.h = Math.max(1, var2);
   }
}
