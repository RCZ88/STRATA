package bf.gfx;

import bf.entity.BoxmodelMob;
import bf.entity.Critter45a1;
import bf.entity.FeralAutomaton;
import bf.entity.GloomLurker;
import bf.entity.GloomStalker;
import bf.entity.IronColossus;
import bf.entity.KilnWarden;
import bf.entity.Mob;
import bf.entity.MossStalker;
import bf.entity.SlagHound;
import bf.entity.Valkor;
import bf.world.World;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.List;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.lwjgl.opengl.GL45C;

public final class MobRenderer {
   // STRATA 1.0 perf: cached uniform names (was a String concat per cascade
   // per mob batch per frame).
   private static final String[] U_LIGHT_VP = new String[]{"uLightVP[0]", "uLightVP[1]", "uLightVP[2]"};
   // STRATA 1.0 perf: the legacy quad-rig palette, hoisted out of the per-mob
   // draw methods (was a fresh float[3] per color per legacy mob per frame;
   // boxAt/face only READ these).
   private static final float[] HUSK_HOOF = {0.25F, 0.24F, 0.38F};
   private static final float[] HUSK_TORSO = {0.18F, 0.3F, 0.42F};
   private static final float[] HUSK_HEAD = {0.38F, 0.5F, 0.34F};
   private static final float[] HUSK_EYES = {0.05F, 0.02F, 0.02F};
   private static final float[] KING_CROWN = {0.32F, 0.33F, 0.38F};
   private static final float[] KING_CROWN_GLOW = {1.0F, 0.35F, 0.05F};
   private static final float[] KING_CREST = {0.95F, 0.78F, 0.15F};
   private static final float[] KING_SPIKE = {1.0F, 0.85F, 0.25F};
   private static final float[] CINDER_HIDE = {0.3F, 0.13F, 0.08F};
   private static final float[] CINDER_BACK = {0.22F, 0.1F, 0.06F};
   private static final float[] CINDER_MAW = {1.0F, 0.45F, 0.08F};
   private static final float[] CINDER_EYES = {1.0F, 0.55F, 0.1F};
   private static final float[] STALKER_HIDE = {0.12F, 0.11F, 0.17F};
   private static final float[] STALKER_EYES = {0.25F, 0.9F, 1.0F};
   private static final float[] GRAZER_HIDE = {0.62F, 0.47F, 0.36F};
   private static final float[] GRAZER_HEAD = {0.72F, 0.58F, 0.46F};
   private static final float[] GRAZER_LEG = {0.5F, 0.38F, 0.28F};
   private final Shader shader;
   private final Shader prepassShader;
   private final int vao;
   private final int vbo;
   private final ByteBuffer buf = ByteBuffer.allocateDirect(131072).order(ByteOrder.nativeOrder());
   /** STRATA 1.0 perf: boxAt corner scratch (was a double[8][3] per box per
    * legacy mob per frame); sequential fill+read on the single render thread. */
   private final double[][] boxCorners = new double[8][3];
   private int quads;
   private Renderer owner;
   private World world;
   private boolean scenePass;
   private boolean softwareTaps = false;

   public MobRenderer() {
      this.shader = new Shader("box");
      this.prepassShader = new Shader("boxprepass");
      this.vao = GL45C.glGenVertexArrays();
      this.vbo = GL45C.glGenBuffers();
      GL45C.glBindVertexArray(this.vao);
      GL45C.glBindBuffer(34962, this.vbo);
      VertexFormat.applyMobLayout();
      GL45C.glBindBuffer(34962, 0);
      GL45C.glBindVertexArray(0);
   }

   public void setBossPath(Renderer var1, World var2) {
      this.owner = var1;
      this.world = var2;
   }

   public void buildEntityMeshes(List<Mob> var1, World var2, Renderer var3, float var4) {
      var3.beginEntityMesh();

      for (Mob var6 : var1) {
         if (var6 instanceof BoxmodelMob) {
            // STRATA 1.0 PHASE 4: bind the RESOLVED rig (own key if shipped,
            // canon fallback otherwise) so fallback mobs animate too.
            BoxmodelMob.ensureBound(var3.designBridge, var3.designBridge.mobModelKey(((BoxmodelMob)var6).modelKey()));
         }
      }

      // v5.8 FLAT MOB COLORS: mobs/bosses render as pure COLOR (their boxmodel
      // hex palette), never tiled block textures. Machines/props are built on
      // a different path and keep their textures.
      boolean var21flat = var3.designBridge.flatColors;
      var3.designBridge.flatColors = true;

      for (Mob var19 : var1) {
         if (!var19.dead) {
            double var7 = var19.ix(var4);
            double var9 = var19.iy(var4);
            double var11 = var19.iz(var4);
            float var13 = var19.yawAt(var4);
            if (var19 instanceof Valkor var14) {
               var3.renderBoxmodelEntity(
                  var2, "valkor", var7, var9, var11, (float)Math.toDegrees((double)(-var13)), var14.pose(bf.gfx.PresentClock.poseDt()), var14.emisMult(), 0.5F
               );
            } else if (var19 instanceof GloomStalker var20) {
               var3.renderBoxmodelEntity(
                  var2, "gloom_stalker", var7, var9, var11, (float)Math.toDegrees((double)(-var13)), var20.pose(bf.gfx.PresentClock.poseDt()), var20.emisMult(), 1.0F
               );
            } else if (var19 instanceof IronColossus var21) {
               var3.renderBoxmodelEntity(
                  var2, "iron_colossus", var7, var9, var11, (float)Math.toDegrees((double)(-var13)), var21.pose(bf.gfx.PresentClock.poseDt()), var21.emisMult(), 0.32F
               );
            } else if (var19 instanceof FeralAutomaton var22) {
               var3.renderBoxmodelEntity(
                  var2, "feral_automaton", var7, var9, var11, (float)Math.toDegrees((double)(-var13)), var22.pose(bf.gfx.PresentClock.poseDt()), var22.emisMult(), 1.0F
               );
            } else if (var19 instanceof Critter45a1 var23) {
               var3.renderBoxmodelEntity(
                  var2, "untitled_45a1", var7, var9, var11, (float)Math.toDegrees((double)(-var13)), var23.pose(bf.gfx.PresentClock.poseDt()), var23.emisMult(), 1.0F
               );
            } else if (var19 instanceof MossStalker var24) {
               var3.renderBoxmodelEntity(
                  var2, "moss_stalker", var7, var9, var11, (float)Math.toDegrees((double)(-var13)), var24.pose(bf.gfx.PresentClock.poseDt()), var24.emisMult(), 1.0F
               );
            } else if (var19 instanceof GloomLurker var25) {
               var3.renderBoxmodelEntity(
                  var2, "gloom_lurker", var7, var9, var11, (float)Math.toDegrees((double)(-var13)), var25.pose(bf.gfx.PresentClock.poseDt()), var25.emisMult(), 0.85F
               );
            } else if (var19 instanceof SlagHound var26) {
               var3.renderBoxmodelEntity(
                  var2, "slag_hound", var7, var9, var11, (float)Math.toDegrees((double)(-var13)), var26.pose(bf.gfx.PresentClock.poseDt()), var26.emisMult(), 1.0F
               );
            } else if (var19 instanceof KilnWarden var27) {
               var3.renderBoxmodelEntity(
                  var2, "kiln_warden", var7, var9, var11, (float)Math.toDegrees((double)(-var13)), var27.pose(bf.gfx.PresentClock.poseDt()), var27.emisMult(), 0.9F
               );
            } else if (var19 instanceof BoxmodelMob var28) {
               String var15 = var3.designBridge.mobModelKey(var28.modelKey());
               // v5.8 SIZE FIX: the render scale used to be renderScale() *
               // worldScale(), but worldScale ALREADY inflates the collision
               // AABB to spec size - applying it again at render time made
               // Bramble 57 m tall, Ophir 68 m long. Visuals now use
               // renderScale() only (per-boss tuned so native model x scale
               // = the authored spec size).
               float var16 = var28.renderScale();
               float var17 = var19.hurtFlash > 0 ? Math.min(1.0F, (float)var19.hurtFlash / 8.0F) : 0.0F;
               var3.renderBoxmodelEntity(
                  var2,
                  var15,
                  var7,
                  var9,
                  var11,
                  (float)Math.toDegrees((double)(-var13)),
                  var28.pose(bf.gfx.PresentClock.poseDt()),
                  var28.emisMult() * (1.0F + 2.5F * var17),
                  var16
               );
            }
         }
      }

      var3.endEntityMesh();
      var3.designBridge.flatColors = var21flat;
   }

   public void renderShadow(List<Mob> var1, Matrix4f var2, Shader var3, float var4) {
      this.buf.clear();
      this.quads = 0;
      this.scenePass = false;

      for (Mob var6 : var1) {
         this.drawMobShadow(var6, var4);
      }

      if (this.quads != 0) {
         this.buf.flip();
         var3.set("uLightVP", var2);
         GL45C.glBindVertexArray(this.vao);
         GL45C.glBindBuffer(34962, this.vbo);
         GL45C.glBufferData(34962, this.buf, 35040);
         GL45C.glDisable(2884);
         GL45C.glDrawArrays(4, 0, this.quads);
         bf.debug.Observe.countDraw();
         GL45C.glBindBuffer(34962, 0);
         GL45C.glBindVertexArray(0);
      }
   }

   private void drawMobShadow(Mob var1, float var2) {
      switch (var1.kind) {
         default:
            this.drawMob(var1, var2);
         case VALKOR:
         case GLOOM_STALKER:
         case IRON_COLOSSUS:
         case FERAL_AUTOMATON:
         case CRITTER_45A1:
         case MOSS_STALKER:
         case GLOOM_LURKER:
         case SLAG_HOUND:
         case KILN_WARDEN:
      }
   }

   public void renderPrepass(List<Mob> var1, Matrix4f var2, float var3) {
      this.scenePass = false;
      this.buf.clear();
      this.quads = 0;

      for (Mob var5 : var1) {
         this.drawMob(var5, var3);
      }

      if (this.quads != 0) {
         this.buf.flip();
         this.prepassShader.bind();
         this.prepassShader.set("uVP", var2);
         GL45C.glBindVertexArray(this.vao);
         GL45C.glBindBuffer(34962, this.vbo);
         GL45C.glBufferData(34962, this.buf, 35040);
         GL45C.glDisable(2884);
         GL45C.glDrawArrays(4, 0, this.quads);
         bf.debug.Observe.countDraw();
         GL45C.glBindBuffer(34962, 0);
         GL45C.glBindVertexArray(0);
      }
   }

   public void render(
      List<Mob> var1,
      Matrix4f var2,
      Vector3f var3,
      Vector3f var4,
      Vector3f var5,
      float var6,
      double var7,
      double var9,
      double var11,
      int var13,
      int var14,
      int var15,
      float var16,
      float var17,
      Matrix4f[] var18,
      float[] var19,
      float var20,
      float var21,
      float var22
   ) {
      if (!var1.isEmpty()) {
         this.scenePass = true;
         this.buf.clear();
         this.quads = 0;

         for (Mob var24 : var1) {
            this.drawMob(var24, var22);
         }

         if (this.quads != 0) {
            this.buf.flip();
            this.shader.bind();
            this.shader.set("uVP", var2);
            this.shader.set("uRT", 3);
            this.shader.set("uSceneRes", (float)Math.max(var14, 1), (float)Math.max(var15, 1));
            this.shader.set("uSunColor", var3);
            this.shader.set("uSkyAmbient", var4);
            this.shader.set("uFogColor", var5);
            this.shader.set("uFogDensity", var6);
            this.shader.set("uCamPos", (float)var7, (float)var9, (float)var11);
            this.shader.set("uShadow", var16);
            this.shader.set("uGI", var17);
            this.shader.set("uShadowMap", 5);
            this.shader.set("uGTAO", 4);
            this.shader.set("uCSM", var20);

            for (int var25 = 0; var25 < 3; var25++) {
               this.shader.set(U_LIGHT_VP[var25], var18[var25]);
            }

            this.shader.set("uCascadeSplits[0]", CascadeShadowSystem.SPLITS[0]);
            this.shader.set("uCascadeSplits[1]", CascadeShadowSystem.SPLITS[1]);
            this.shader.set("uCascadeSplits[2]", CascadeShadowSystem.SPLITS[2]);
            this.shader.set("uCascadeTexel[0]", var19[0]);
            this.shader.set("uCascadeTexel[1]", var19[1]);
            this.shader.set("uCascadeTexel[2]", var19[2]);
            this.shader.set("uShadowTaps", this.softwareTaps ? 8 : 16);
            GL45C.glBindVertexArray(this.vao);
            GL45C.glBindBuffer(34962, this.vbo);
            GL45C.glBufferData(34962, this.buf, 35040);
            GL45C.glDisable(2884);
            GL45C.glDrawArrays(4, 0, this.quads);
            bf.debug.Observe.countDraw();
            GL45C.glBindBuffer(34962, 0);
            GL45C.glBindVertexArray(0);
            this.scenePass = false;
         }
      }
   }

   public void setSoftwareTaps(boolean var1) {
      this.softwareTaps = var1;
   }

   private void drawMob(Mob var1, float var2) {
      float var3 = var1.hurtFlash > 0 ? Math.min(1.0F, (float)var1.hurtFlash / 8.0F) : 0.0F;
      switch (var1.kind) {
         case HUSK:
            this.drawHusk(var1, var3, 1.0F, var2);
            break;
         case GRAZER:
            this.drawGrazer(var1, var3, var2);
            break;
         case CINDER:
            this.drawCinder(var1, var3, var2);
            break;
         case STALKER:
            this.drawStalker(var1, var3, var2);
            break;
         case HUSK_KING:
            this.drawHuskKing(var1, var3, var2);
      }
   }

   private void drawHusk(Mob var1, float var2, float var3, float var4) {
      float var5 = (float)Math.sin(var1.walkAnim) * 0.55F;
      float[] var6 = HUSK_HEAD;
      float[] var7 = HUSK_TORSO;
      float[] var8 = HUSK_HOOF;
      double var9 = var1.ix(var4);
      double var11 = var1.iy(var4);
      double var13 = var1.iz(var4);
      float var15 = var1.yawAt(var4);
      this.limb(var9, var11, var13, -0.12 * (double)var3, 0.75 * (double)var3, 0.24 * (double)var3, 0.0, var5, var8, var2, var15, 0.75 * (double)var3);
      this.limb(var9, var11, var13, 0.12 * (double)var3, 0.75 * (double)var3, 0.24 * (double)var3, 0.0, -var5, var8, var2, var15, 0.75 * (double)var3);
      this.boxAt(var9, var11 + 0.75 * (double)var3, var13, 0.56 * (double)var3, 0.6 * (double)var3, 0.3 * (double)var3, var7, 0.0F, var2, var15);
      this.limb(
         var9,
         var11 + 1.3 * (double)var3,
         var13,
         -0.36 * (double)var3,
         0.55 * (double)var3,
         0.2 * (double)var3,
         0.0,
         0.9F + var5 * 0.15F,
         var6,
         var2,
         var15,
         0.55 * (double)var3
      );
      this.limb(
         var9,
         var11 + 1.3 * (double)var3,
         var13,
         0.36 * (double)var3,
         0.55 * (double)var3,
         0.2 * (double)var3,
         0.0,
         0.9F - var5 * 0.15F,
         var6,
         var2,
         var15,
         0.55 * (double)var3
      );
      this.boxAt(var9, var11 + 1.35 * (double)var3, var13, 0.5 * (double)var3, 0.5 * (double)var3, 0.5 * (double)var3, var6, 0.0F, var2, var15);
      this.boxAt(
         var9,
         var11 + 1.55 * (double)var3,
         var13,
         0.52 * (double)var3,
         0.08 * (double)var3,
         0.52 * (double)var3,
         HUSK_EYES,
         0.0F,
         var2,
         var15
      );
   }

   private void drawHuskKing(Mob var1, float var2, float var3) {
      float var4 = 1.8F;
      this.drawHusk(var1, var2, var4, var3);
      double var5 = var1.ix(var3);
      double var7 = var1.iy(var3);
      double var9 = var1.iz(var3);
      float var11 = var1.yawAt(var3);
      this.boxAt(
         var5,
         var7 + 1.28 * (double)var4,
         var9,
         0.86 * (double)var4,
         0.22 * (double)var4,
         0.42 * (double)var4,
         KING_CROWN,
         0.0F,
         var2,
         var11
      );
      this.boxAt(
         var5,
         var7 + 1.48 * (double)var4,
         var9,
         0.55 * (double)var4,
         0.09 * (double)var4,
         0.55 * (double)var4,
         KING_CROWN_GLOW,
         1.0F,
         var2,
         var11
      );
      this.boxAt(
         var5,
         var7 + 1.62 * (double)var4,
         var9,
         0.4 * (double)var4,
         0.14 * (double)var4,
         0.4 * (double)var4,
         KING_CREST,
         0.5F,
         var2,
         var11
      );

      for (int var12 = 0; var12 < 4; var12++) {
         double var13 = (double)var11 + (Math.PI / 2) * (double)var12;
         this.boxAt(
            var5 + Math.cos(var13) * 0.26 * (double)var4,
            var7 + 1.72 * (double)var4,
            var9 - Math.sin(var13) * 0.26 * (double)var4,
            0.09 * (double)var4,
            0.16 * (double)var4,
            0.09 * (double)var4,
            KING_SPIKE,
            0.8F,
            var2,
            var11
         );
      }
   }

   private void drawCinder(Mob var1, float var2, float var3) {
      float var4 = (float)Math.sin(var1.walkAnim * 1.8F) * 0.7F;
      float[] var5 = CINDER_HIDE;
      float[] var6 = CINDER_BACK;
      float[] var7 = CINDER_MAW;
      double var8 = var1.ix(var3);
      double var10 = var1.iy(var3);
      double var12 = var1.iz(var3);
      float var14 = var1.yawAt(var3);
      this.limb(var8, var10, var12, -0.1, 0.3, 0.16, 0.0, var4, var5, var2, var14, 0.3);
      this.limb(var8, var10, var12, 0.1, 0.3, 0.16, 0.0, -var4, var5, var2, var14, 0.3);
      this.boxAt(var8, var10 + 0.3, var12, 0.46, 0.42, 0.34, var5, 0.25F, var2, var14);
      this.boxAt(var8, var10 + 0.44, var12, 0.2, 0.16, 0.36, var7, 0.9F, var2, var14);
      this.boxAt(var8, var10 + 0.72, var12, 0.38, 0.33, 0.38, var6, 0.0F, var2, var14);
      this.boxAt(var8, var10 + 0.86, var12, 0.4, 0.08, 0.4, CINDER_EYES, 1.0F, var2, var14);
      this.boxAt(var8, var10 + 0.98, var12, 0.34, 0.1, 0.34, var7, 0.4F, var2, var14);
      this.limb(var8, var10 + 0.62, var12, -0.26, 0.24, 0.12, 0.0, -var4 * 0.8F, var5, var2, var14, 0.24);
      this.limb(var8, var10 + 0.62, var12, 0.26, 0.24, 0.12, 0.0, var4 * 0.8F, var5, var2, var14, 0.24);
   }

   private void drawStalker(Mob var1, float var2, float var3) {
      float var4 = (float)Math.sin(var1.walkAnim * 1.15F) * 0.35F;
      float[] var5 = STALKER_HIDE;
      float[] var6 = STALKER_EYES;
      double var7 = var1.ix(var3);
      double var9 = var1.iy(var3);
      double var11 = var1.iz(var3);
      float var13 = var1.yawAt(var3);
      this.limb(var7, var9, var11, -0.1, 1.05, 0.13, 0.0, var4, var5, var2, var13, 1.05);
      this.limb(var7, var9, var11, 0.1, 1.05, 0.13, 0.0, -var4, var5, var2, var13, 1.05);
      this.boxAt(var7, var9 + 1.05, var11, 0.34, 0.9, 0.22, var5, 0.0F, var2, var13);
      this.limb(var7, var9 + 1.85, var11, -0.26, 0.95, 0.11, 0.0, -var4 * 0.4F + 0.12F, var5, var2, var13, 0.95);
      this.limb(var7, var9 + 1.85, var11, 0.26, 0.95, 0.11, 0.0, var4 * 0.4F - 0.12F, var5, var2, var13, 0.95);
      this.boxAt(var7, var9 + 1.95, var11, 0.3, 0.28, 0.3, var5, 0.0F, var2, var13);
      this.boxAt(var7, var9 + 2.06, var11, 0.32, 0.06, 0.32, var6, 1.0F, var2, var13);
   }

   private void drawGrazer(Mob var1, float var2, float var3) {
      float var4 = (float)Math.sin(var1.walkAnim) * 0.5F;
      float[] var5 = GRAZER_HIDE;
      float[] var6 = GRAZER_HEAD;
      float[] var7 = GRAZER_LEG;
      double var8 = var1.ix(var3);
      double var10 = var1.iy(var3);
      double var12 = var1.iz(var3);
      float var14 = var1.yawAt(var3);
      this.limb(var8, var10, var12, -0.26, 0.55, 0.18, -0.32, var4, var7, var2, var14, 0.55);
      this.limb(var8, var10, var12, 0.26, 0.55, 0.18, -0.32, -var4, var7, var2, var14, 0.55);
      this.limb(var8, var10, var12, -0.26, 0.55, 0.18, 0.32, -var4, var7, var2, var14, 0.55);
      this.limb(var8, var10, var12, 0.26, 0.55, 0.18, 0.32, var4, var7, var2, var14, 0.55);
      this.boxAt(var8, var10 + 0.55, var12, 0.78, 0.5, 1.05, var5, 0.0F, var2, var14);
      this.boxAt(var8, var10 + 0.85, var12, 0.46, 0.42, 0.42, var6, 0.0F, var2, var14);
   }

   private void limb(
      double var1,
      double var3,
      double var5,
      double var7,
      double var9,
      double var11,
      double var13,
      float var15,
      float[] var16,
      float var17,
      float var18,
      double var19
   ) {
      double var21 = var1 + var7;
      double var23 = var3 + var9;
      double var25 = var5 + var13;
      float var27 = (float)Math.cos((double)var15);
      float var28 = (float)Math.sin((double)var15);
      double var29 = (double)(-var27);
      double var31 = (double)var28;
      double var33 = Math.sin((double)var18);
      double var35 = Math.cos((double)var18);
      double var37 = var31 * var33;
      double var39 = -var31 * var35;
      double var41 = var21 + var37 * var19 * 0.5;
      double var43 = var25 + var39 * var19 * 0.5;
      double var45 = var23 + var29 * var19 * 0.5;
      this.boxAt(var41, var45, var43, var11, var19, var11, var16, 0.0F, var17, var18);
   }

   private void boxAt(double var1, double var3, double var5, double var7, double var9, double var11, float[] var13, float var14, float var15, float var16) {
      double var17 = Math.cos((double)var16);
      double var19 = Math.sin((double)var16);
      // STRATA 1.0 perf: reused corner scratch, fully overwritten per box
      // (was: a double[8][3] per box per legacy mob per frame).
      double[][] var21 = this.boxCorners;
      int var22 = 0;

      for (byte var23 = -1; var23 <= 1; var23 += 2) {
         for (byte var24 = -1; var24 <= 1; var24 += 2) {
            for (byte var25 = -1; var25 <= 1; var25 += 2) {
               double var26 = (double)var25 * var7 * 0.5;
               double var28 = (double)var23 * var9 * 0.5;
               double var30 = (double)var24 * var11 * 0.5;
               var21[var22][0] = var1 + var26 * var17 + var30 * var19;
               var21[var22][1] = var3 + var28;
               var21[var22][2] = var5 + -var26 * var19 + var30 * var17;
               var22++;
            }
         }
      }

      this.face(var13, var14, var15, var21[0], var21[1], var21[5], var21[4], 0.78F, 0, 0, -1);
      this.face(var13, var14, var15, var21[2], var21[3], var21[7], var21[6], 0.78F, 0, 0, 1);
      this.face(var13, var14, var15, var21[0], var21[1], var21[3], var21[2], 0.55F, 0, -1, 0);
      this.face(var13, var14, var15, var21[4], var21[5], var21[7], var21[6], 1.0F, 0, 1, 0);
      this.face(var13, var14, var15, var21[0], var21[2], var21[6], var21[4], 0.66F, -1, 0, 0);
      this.face(var13, var14, var15, var21[1], var21[3], var21[7], var21[5], 0.66F, 1, 0, 0);
   }

   private void face(
      float[] var1, float var2, float var3, double[] var4, double[] var5, double[] var6, double[] var7, float var8, int var9, int var10, int var11
   ) {
      float var12 = Math.min(1.0F, var1[0] * var8 + var3 * 0.7F);
      float var13 = Math.max(0.0F, var1[1] * var8 * (1.0F - var3 * 0.75F));
      float var14 = Math.max(0.0F, var1[2] * var8 * (1.0F - var3 * 0.75F));
      this.vert(var4, var12, var13, var14, var2, var9, var10, var11);
      this.vert(var5, var12, var13, var14, var2, var9, var10, var11);
      this.vert(var6, var12, var13, var14, var2, var9, var10, var11);
      this.vert(var4, var12, var13, var14, var2, var9, var10, var11);
      this.vert(var6, var12, var13, var14, var2, var9, var10, var11);
      this.vert(var7, var12, var13, var14, var2, var9, var10, var11);
   }

   private void vert(double[] var1, float var2, float var3, float var4, float var5, int var6, int var7, int var8) {
      if (this.buf.remaining() >= 40) {
         this.buf.putFloat((float)var1[0]).putFloat((float)var1[1]).putFloat((float)var1[2]);
         this.buf.putFloat((float)var6).putFloat((float)var7).putFloat((float)var8);
         this.buf.putFloat(var2).putFloat(var3).putFloat(var4).putFloat(var5);
         this.quads++;
      }
   }
}
