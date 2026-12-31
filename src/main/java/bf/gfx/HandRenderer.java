package bf.gfx;

import bf.entity.FallingBlockEntity;
import bf.entity.ItemEntity;
import bf.entity.Player;
import bf.game.Blocks;
import bf.game.ItemRegistry;
import bf.game.Tools;
import bf.world.ShapeMesher;
import bf.world.World;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;
import java.util.List;

public final class HandRenderer {
   private final Renderer renderer;
   private final FloatBuffer fb = ByteBuffer.allocateDirect(131072).order(ByteOrder.nativeOrder()).asFloatBuffer();
   public DesignBridge testBridge;
   public long testVerts;
   private double camX;
   private double camY;
   private double camZ;
   private double rx;
   private double ry;
   private double rz;
   private double ux;
   private double uy;
   private double uz;
   private double fx;
   private double fy;
   private double fz;
   private double dbgFx = 0.0;
   private double dbgFy = 0.0;
   private double dbgFz = -1.0;
   /** v5.9.1: min forward distance (m, along the true look vector) of any vertex emitted by the last renderHand call. */
   public double debugMinFwd = Double.MAX_VALUE;
   /** ROUND 10: max forward distance of any vertex emitted by the last
    * renderHand call. debugMaxFwd - debugMinFwd is the on-screen view span of
    * the drawn rig, which locks the held-weapon scale regression below. */
   public double debugMaxFwd = -Double.MAX_VALUE;
   /** ROUND 10 FIX (held-rig size): DesignBridge.parseV1 already converts
    * voxels to METRES (x0.0625, +0.5 m x/z centre shift for non-entity
    * models), so the hand-space display scale multiplies metres by metres.
    * The legacy 0.028/0.052 constants pre-date that conversion and re-scaled
    * the already-metric cuboids a second time: a 13.8-vox rifle (0.86 m
    * authored) rendered at 13.8 x 0.0625 x 0.028 = 0.024 m, i.e. guns looked
    * ~36x too small. WEAPON_VIEW_SCALE = 0.6 renders the authored metres at
    * 60% (0.82 m for the rim caster, 1.07 m for the XL anvil clamp) - the
    * classic first-person viewmodel proportion; 100% would push the stock
    * through the 0.06 m near plane because these tools are authored up to
    * 1.78 m long. */
   public static final double WEAPON_VIEW_SCALE = 0.6;
   public static final double LANTERN_VIEW_SCALE = 1.0;
   public boolean debugEmitted;
   private float skyL = 1.0F;
   private float blkL = 0.0F;
   private DesignBridge.Model bladeModel;
   private DesignBridge.Model guardModel;
   private DesignBridge.Model gripModel;
   private DesignBridge.Model lanternModel;
   /** v5.9.1 PHASE 2: per-weapon head rigs (WeaponLoadout family + mk). */
   private DesignBridge.Model headModel;
   private int headModelFor = -1;
   private int headModelMk = -1;
   /** Set by Main each frame: the mk level of the held weapon stack. */
   public int heldMk = 1;
   /** R25 (R24 W-C/W-E): the micro-refinement temper rank of the held stack
    *  (the +0..+20 calibration ladder folded into the four bands in fives),
    *  set by Main next to heldMk - drives the temper glow + chime pitch. */
   public int heldRefineRank;
   private double tA;
   private double tB;
   private double tC;
   private double nA;
   private double nB;
   private double nC;
   public int heldShape;
   /** v5.9.1: frame-interpolated bob phase (set by Renderer each frame; 0 in headless tests). */
   public float bobPhase;

   public HandRenderer(Renderer var1) {
      this.renderer = var1;
   }

   public void setCamera(
      double var1,
      double var3,
      double var5,
      double var7,
      double var9,
      double var11,
      double var13,
      double var15,
      double var17,
      double var19,
      double var21,
      double var23,
      int var25,
      int var26
   ) {
      this.camX = var1;
      this.camY = var3;
      this.camZ = var5;
      this.rx = var7;
      this.ry = var9;
      this.rz = var11;
      this.ux = var13;
      this.uy = var15;
      this.uz = var17;
      // v5.9.1 HAND FIX: the hand rigs are authored in the OpenGL camera convention
      // (-Z = into the screen). The basis handed in here is +forward, so the stored
      // forward basis is NEGATED to map the authored -Z offsets into true world
      // space in front of the eye. Before this fix every held item / arm was emitted
      // 0.4-0.8 m BEHIND the camera and clipped away every frame.
      this.fx = -var19;
      this.fy = -var21;
      this.fz = -var23;
      this.dbgFx = var19;
      this.dbgFy = var21;
      this.dbgFz = var23;
      this.skyL = Math.min(1.0F, (float)var25 / 15.0F + 0.08F);
      this.blkL = Math.min(1.0F, (float)var26 / 15.0F);
   }

   private double bx(double var1, double var3, double var5) {
      return this.camX + this.rx * var1 + this.ux * var3 + this.fx * var5;
   }

   private double by(double var1, double var3, double var5) {
      return this.camY + this.ry * var1 + this.uy * var3 + this.fy * var5;
   }

   private double bz(double var1, double var3, double var5) {
      return this.camZ + this.rz * var1 + this.uz * var3 + this.fz * var5;
   }

   private void vertB(double var1, double var3, double var5, float var7, float var8, float var9, double var10, double var12, double var14, float var16) {
      double var17 = this.bx(var1, var3, var5);
      double var18 = this.by(var1, var3, var5);
      double var20 = this.bz(var1, var3, var5);
      if (this.debugEmitted) {
         double var22 = (var17 - this.camX) * this.dbgFx + (var18 - this.camY) * this.dbgFy + (var20 - this.camZ) * this.dbgFz;
         if (var22 < this.debugMinFwd) {
            this.debugMinFwd = var22;
         }

         if (var22 > this.debugMaxFwd) {
            this.debugMaxFwd = var22;
         }
      }

      this.fb.put((float)var17).put((float)var18).put((float)var20);
      this.fb.put(var7).put(var8).put(var9);
      this.fb.put((float)(this.rx * var10 + this.ux * var12 + this.fx * var14));
      this.fb.put((float)(this.ry * var10 + this.uy * var12 + this.fy * var14));
      this.fb.put((float)(this.rz * var10 + this.uz * var12 + this.fz * var14));
      this.fb.put(this.skyL).put(this.blkL).put(1.0F).put(var16);
   }

   private void quadB(
      int var1,
      double var2,
      double var4,
      double var6,
      double var8,
      double var10,
      double var12,
      double var14,
      double var16,
      double var18,
      double var20,
      double var22,
      double var24,
      double var26,
      double var28,
      double var30,
      float var32
   ) {
      float[] var33 = new float[]{0.0F, 1.0F, 1.0F, 0.0F};
      float[] var34 = new float[]{0.0F, 0.0F, 1.0F, 1.0F};
      double[][] var35 = new double[][]{{var2, var4, var6}, {var8, var10, var12}, {var14, var16, var18}, {var20, var22, var24}};
      int[] var36 = new int[]{0, 1, 2, 0, 2, 3};

      for (int var40 : var36) {
         this.vertB(var35[var40][0], var35[var40][1], var35[var40][2], var33[var40], var34[var40], (float)var1, var26, var28, var30, var32);
      }
   }

   private int cubeB(double var1, double var3, double var5, double var7, double var9, double var11, int var13, int var14, int var15, float var16) {
      double var17 = var1 - var7;
      double var19 = var1 + var7;
      double var21 = var3 - var9;
      double var23 = var3 + var9;
      double var25 = var5 - var11;
      double var27 = var5 + var11;
      this.quadB(var13, var17, var23, var25, var19, var23, var25, var19, var23, var27, var17, var23, var27, 0.0, 1.0, 0.0, var16);
      this.quadB(var15, var17, var21, var27, var19, var21, var27, var19, var21, var25, var17, var21, var25, 0.0, -1.0, 0.0, var16);
      this.quadB(var14, var19, var21, var25, var17, var21, var25, var17, var23, var25, var19, var23, var25, 0.0, 0.0, -1.0, var16);
      this.quadB(var14, var17, var21, var27, var19, var21, var27, var19, var23, var27, var17, var23, var27, 0.0, 0.0, 1.0, var16);
      this.quadB(var14, var17, var21, var25, var17, var21, var27, var17, var23, var27, var17, var23, var25, -1.0, 0.0, 0.0, var16);
      this.quadB(var14, var19, var21, var27, var19, var21, var25, var19, var23, var25, var19, var23, var27, 1.0, 0.0, 0.0, var16);
      return 36;
   }

   private void spriteB(int var1, double var2, double var4, double var6, double var8) {
      this.quadB(
         var1,
         var2 - var8,
         var4 - var8,
         var6,
         var2 + var8,
         var4 - var8,
         var6,
         var2 + var8,
         var4 + var8,
         var6,
         var2 - var8,
         var4 + var8,
         var6,
         0.0,
         0.0,
         1.0,
         0.0F
      );
   }

   private void vertW(
      double var1,
      double var3,
      double var5,
      float var7,
      float var8,
      float var9,
      double var10,
      double var12,
      double var14,
      float var16,
      float var17,
      float var18
   ) {
      this.fb.put((float)var1).put((float)var3).put((float)var5);
      this.fb.put(var7).put(var8).put(var9);
      this.fb.put((float)var10).put((float)var12).put((float)var14);
      this.fb.put(var17).put(var18).put(1.0F).put(var16);
   }

   private void cubeW(double var1, double var3, double var5, double var7, int var9, int var10, int var11, float var12, float var13, float var14, double var15) {
      double var17 = Math.sin(var15);
      double var19 = Math.cos(var15);
      double var25 = -var17;
      double var29 = -var7;
      double var33 = -var7;
      double var37 = -var7;
      this.quadW(
         var9,
         var1 + var19 * var29 + var25 * var37,
         var3 + var7,
         var5 + var17 * var29 + var19 * var37,
         var1 + var19 * var7 + var25 * var37,
         var3 + var7,
         var5 + var17 * var7 + var19 * var37,
         var1 + var19 * var7 + var25 * var7,
         var3 + var7,
         var5 + var17 * var7 + var19 * var7,
         var1 + var19 * var29 + var25 * var7,
         var3 + var7,
         var5 + var17 * var29 + var19 * var7,
         0.0,
         1.0,
         0.0,
         var12,
         var13,
         var14
      );
      this.quadW(
         var11,
         var1 + var19 * var29 + var25 * var7,
         var3 + var33,
         var5 + var17 * var29 + var19 * var7,
         var1 + var19 * var7 + var25 * var7,
         var3 + var33,
         var5 + var17 * var7 + var19 * var7,
         var1 + var19 * var7 + var25 * var37,
         var3 + var33,
         var5 + var17 * var7 + var19 * var37,
         var1 + var19 * var29 + var25 * var37,
         var3 + var33,
         var5 + var17 * var29 + var19 * var37,
         0.0,
         -1.0,
         0.0,
         var12,
         var13,
         var14
      );
      this.quadW(
         var10,
         var1 + var19 * var7 + var25 * var37,
         var3 + var33,
         var5 + var17 * var7 + var19 * var37,
         var1 + var19 * var29 + var25 * var37,
         var3 + var33,
         var5 + var17 * var29 + var19 * var37,
         var1 + var19 * var29 + var25 * var37,
         var3 + var7,
         var5 + var17 * var29 + var19 * var37,
         var1 + var19 * var7 + var25 * var37,
         var3 + var7,
         var5 + var17 * var7 + var19 * var37,
         var17,
         0.0,
         -var17,
         var12,
         var13,
         var14
      );
      this.quadW(
         var10,
         var1 + var19 * var29 + var25 * var7,
         var3 + var33,
         var5 + var17 * var29 + var19 * var7,
         var1 + var19 * var7 + var25 * var7,
         var3 + var33,
         var5 + var17 * var7 + var19 * var7,
         var1 + var19 * var7 + var25 * var7,
         var3 + var7,
         var5 + var17 * var7 + var19 * var7,
         var1 + var19 * var29 + var25 * var7,
         var3 + var7,
         var5 + var17 * var29 + var19 * var7,
         -var17,
         0.0,
         var17,
         var12,
         var13,
         var14
      );
      this.quadW(
         var10,
         var1 + var19 * var29 + var25 * var37,
         var3 + var33,
         var5 + var17 * var29 + var19 * var37,
         var1 + var19 * var29 + var25 * var7,
         var3 + var33,
         var5 + var17 * var29 + var19 * var7,
         var1 + var19 * var29 + var25 * var7,
         var3 + var7,
         var5 + var17 * var29 + var19 * var7,
         var1 + var19 * var29 + var25 * var37,
         var3 + var7,
         var5 + var17 * var29 + var19 * var37,
         -var19,
         0.0,
         -var17,
         var12,
         var13,
         var14
      );
      this.quadW(
         var10,
         var1 + var19 * var7 + var25 * var7,
         var3 + var33,
         var5 + var17 * var7 + var19 * var7,
         var1 + var19 * var7 + var25 * var37,
         var3 + var33,
         var5 + var17 * var7 + var19 * var37,
         var1 + var19 * var7 + var25 * var37,
         var3 + var7,
         var5 + var17 * var7 + var19 * var37,
         var1 + var19 * var7 + var25 * var7,
         var3 + var7,
         var5 + var17 * var7 + var19 * var7,
         var19,
         0.0,
         var17,
         var12,
         var13,
         var14
      );
   }

   private void quadW(
      int var1,
      double var2,
      double var4,
      double var6,
      double var8,
      double var10,
      double var12,
      double var14,
      double var16,
      double var18,
      double var20,
      double var22,
      double var24,
      double var26,
      double var28,
      double var30,
      float var32,
      float var33,
      float var34
   ) {
      float[] var35 = new float[]{0.0F, 1.0F, 1.0F, 0.0F};
      float[] var36 = new float[]{0.0F, 0.0F, 1.0F, 1.0F};
      double[][] var37 = new double[][]{{var2, var4, var6}, {var8, var10, var12}, {var14, var16, var18}, {var20, var22, var24}};
      int[] var38 = new int[]{0, 1, 2, 0, 2, 3};

      for (int var42 : var38) {
         this.vertW(var37[var42][0], var37[var42][1], var37[var42][2], var35[var42], var36[var42], (float)var1, var26, var28, var30, var32, var33, var34);
      }
   }

   private void spriteW(int var1, double var2, double var4, double var6, double var8, double var10, float var12, float var13) {
      double var14 = Math.cos(var10);
      double var16 = Math.sin(var10);
      double var18 = var14 * var8;
      double var20 = var16 * var8;
      this.quadW(
         var1,
         var2 - var18,
         var4 - var8,
         var6 - var20,
         var2 + var18,
         var4 - var8,
         var6 + var20,
         var2 + var18,
         var4 + var8,
         var6 + var20,
         var2 - var18,
         var4 + var8,
         var6 - var20,
         -var14,
         0.0,
         -var16,
         0.0F,
         var12,
         var13
      );
   }

   /** v5.9.1 PHASE 2: the held weapon's OWN head rig - the canon 1.0 heads
    * (Cutter/Pike/Maul) load their family's mk1-mk3 boxmodels from disk; any
    * other weapon keeps the modular cleaver fallback.
    * R43: a weapon OUTSIDE the canon head table now falls back to the arsenal
    * naming law (ItemIcons.weaponModelFor: model key = "wpn_" + the
    * weapons.json item key) BEFORE the cleaver - the full studio arsenal
    * renders its authored boxmodel in first person, never the generic
    * cleaver placeholder. */
   private DesignBridge.Model headRigFor(int var1) {
      if (var1 == this.headModelFor && this.heldMk == this.headModelMk) {
         return this.headModel;
      } else {
         this.headModelFor = var1;
         this.headModelMk = this.heldMk;
         this.headModel = null;
         if (var1 > 0) {
            String var2 = bf.item.WeaponLoadout.headModelFor(var1, this.heldMk);
            if (var2 == null) {
               // R43 arsenal fallback: the canon head table knows only
               // Cutter/Pike/Maul; every catalog weapon carries its own
               // wpn_*.json and binds by item key.
               var2 = ItemIcons.weaponModelFor(bf.game.ItemRegistry.get().key(var1));
            }
            if (var2 != null) {
               DesignBridge var3 = this.renderer != null ? this.renderer.designBridge : this.testBridge;
               if (var3 != null) {
                  DesignBridge.Model var4 = var3.modelAny(var2);
                  if (var4 != null && !var4.cuboids.isEmpty()) {
                     this.headModel = var4;
                     System.out.println("[hand] head rig " + var2 + " (" + var4.cuboids.size() + " cuboids)");
                  }
               }
            }
         }

         return this.headModel;
      }
   }

   private void ensureProps() {
      if (this.bladeModel == null) {
         DesignBridge var1 = this.renderer != null ? this.renderer.designBridge : this.testBridge;
         if (var1 == null) {
            return;
         }

         this.bladeModel = var1.model("blade_foundry_cleaver");
         this.guardModel = var1.model("guard_ribbed_collar");
         this.gripModel = var1.model("handle_copper_capacitor");
         this.lanternModel = var1.model("lantern");
      }
   }

   private void rotBasis(double var1, double var3, double var5, double var7, double var9, double var11, double var13, double var15) {
      double var17 = Math.toRadians(var13);
      double var19 = Math.toRadians(var15);
      double var21 = Math.cos(var17);
      double var23 = Math.sin(var17);
      double var25 = var1 - var7;
      double var27 = var5 - var11;
      double var29 = var7 + var25 * var21 - var27 * var23;
      double var31 = var11 + var25 * var23 + var27 * var21;
      double var33 = Math.cos(var19);
      double var35 = Math.sin(var19);
      double var37 = var3 - var9;
      // ROUND 10 FIX: the pitch step used the ABSOLUTE yawed z (var31) as the
      // lever arm instead of z - pz, so any non-zero-pitch draw rotated the
      // geometry around (py, 0) and re-added pz afterwards - a pivot of
      // pz = -0.95 translated the whole gun a metre forward (measured minFwd
      // 1.09 for a rig anchored 0.17 m in front of the eye). Masked until now
      // because the 0.028 double-scale made every held rig 24 px large.
      double var39 = var31 - var11;
      this.tA = var29;
      this.tB = var9 + var37 * var33 - var39 * var35;
      this.tC = var11 + var37 * var35 + var39 * var33;
   }

   private void rotDir(double var1, double var3, double var5, double var7, double var9) {
      double var11 = Math.toRadians(var7);
      double var13 = Math.toRadians(var9);
      double var15 = Math.cos(var11);
      double var17 = Math.sin(var11);
      double var19 = var1 * var15 - var5 * var17;
      double var21 = var1 * var17 + var5 * var15;
      double var23 = Math.cos(var13);
      double var25 = Math.sin(var13);
      this.nA = var19;
      this.nB = var3 * var23 - var21 * var25;
      this.nC = var3 * var25 + var21 * var23;
   }

   /** ROUND 10: sword-style emitter (model +Y -> forward). var2/var4/var6
    * are the ANCHOR slots in hand space (x, forward-slot fed by model Z,
    * vertical-slot fed by negated model Y); var5/var7/var9 style centre
    * params (cx, cy, cz) re-base the rig's union bbox centre onto the
    * anchor so rotation happens around the anchor, not around the folded
    * pivot. */
   private int emitCuboidForward(DesignBridge.Cuboid var1, double var2, double var4, double var6, double var8, double var5, double var7, double var9, double var10, double var12, float var14) {
      double[] var15 = var1.from;
      double[] var16 = var1.to;
      int var17 = var1.layerTop;
      int var18 = var1.layerSide;
      int var19 = var1.layerBottom;
      float var20 = var1.emissive ? Math.min(6.0F, var14) : 0.0F;
      byte var21 = 0;

      for (int var22 = 0; var22 < 6; var22++) {
         int var23 = var22 == 2 ? var17 : (var22 == 3 ? var19 : var18);
         if (var23 < 0) {
            var23 = var18;
         }

         double var24 = var22 == 0 ? 1.0 : (var22 == 1 ? -1.0 : 0.0);
         double var26 = var22 == 2 ? 1.0 : (var22 == 3 ? -1.0 : 0.0);
         double var28 = var22 == 4 ? 1.0 : (var22 == 5 ? -1.0 : 0.0);
         double var30 = var15[0] - var5;
         double var32 = var16[0] - var5;
         double var34 = var15[1] - var7;
         double var36 = var16[1] - var7;
         double var38 = var15[2] - var9;
         double var40 = var16[2] - var9;

         double[][] var42 = switch (var22) {
            case 0 -> new double[][]{{var32, var34, var40}, {var32, var34, var38}, {var32, var36, var38}, {var32, var36, var40}};
            case 1 -> new double[][]{{var30, var34, var38}, {var30, var34, var40}, {var30, var36, var40}, {var30, var36, var38}};
            case 2 -> new double[][]{{var30, var36, var40}, {var32, var36, var40}, {var32, var36, var38}, {var30, var36, var38}};
            case 3 -> new double[][]{{var30, var34, var38}, {var32, var34, var38}, {var32, var34, var40}, {var30, var34, var40}};
            case 4 -> new double[][]{{var30, var34, var40}, {var32, var34, var40}, {var32, var36, var40}, {var30, var36, var40}};
            default -> new double[][]{{var32, var34, var38}, {var30, var34, var38}, {var30, var36, var38}, {var32, var36, var38}};
         };
         this.rotDir(var24, var28, -var26, var10, var12);
         float var43 = (float)this.nA;
         float var44 = (float)this.nB;
         float var45 = (float)this.nC;
         // ROUND 8 FIX (COMMIT 1): full-tile UVs (0..1 on every face
         // regardless of its size) made held weapons render at 52x-1639x the
         // engine's 16-texels-per-metre block convention (ROUND7B audit).
         // Replaced with the shared dominant-axis planar projection
         // (DesignBridge.planarFaceUVs, ported from DesignBridge Studio
         // ui/js/07-slot-textures.js generatePlanarUVsInto), computed from
         // these pivot-relative model-space corners and the UN-rotated face
         // normal so UVs are pose-independent. The machine/kit mesher uses
         // the same shared implementation.
         float[] var46 = new float[4];
         float[] var47 = new float[4];
         DesignBridge.planarFaceUVs(var42, new double[]{var24, var26, var28}, 16, var46, var47);
         int[] var48 = new int[]{0, 1, 2, 0, 2, 3};

         for (int var52 : var48) {
            double var53 = var2 + var42[var52][0] * var8;
            double var55 = var4 + var42[var52][2] * var8;
            double var57 = var6 - var42[var52][1] * var8;
            this.rotBasis(var53, var55, var57, var2, var4, var6, var10, var12);
            this.vertB(this.tA, this.tB, this.tC, var46[var52], var47[var52], (float)var23, (double)var43, (double)var44, (double)var45, var20);
         }

         var21 += 6;
      }

      return var21;
   }

   private int emitCuboidUpright(DesignBridge.Cuboid var1, double var2, double var4, double var6, double var8, double var5, double var7, double var9, double var10, float var12) {
      double[] var13 = var1.from;
      double[] var14 = var1.to;
      int var15 = var1.layerTop;
      int var16 = var1.layerSide;
      int var17 = var1.layerBottom;
      float var18 = var1.emissive ? Math.min(6.0F, var12) : 0.0F;
      byte var19 = 0;

      for (int var20 = 0; var20 < 6; var20++) {
         int var21 = var20 == 2 ? var15 : (var20 == 3 ? var17 : var16);
         if (var21 < 0) {
            var21 = var16;
         }

         double var22 = var20 == 0 ? 1.0 : (var20 == 1 ? -1.0 : 0.0);
         double var24 = var20 == 2 ? 1.0 : (var20 == 3 ? -1.0 : 0.0);
         double var26 = var20 == 4 ? 1.0 : (var20 == 5 ? -1.0 : 0.0);
         double var28 = var13[0] - var5;
         double var30 = var14[0] - var5;
         double var32 = var13[1] - var7;
         double var34 = var14[1] - var7;
         double var36 = var13[2] - var9;
         double var38 = var14[2] - var9;

         double[][] var40 = switch (var20) {
            case 0 -> new double[][]{{var30, var32, var38}, {var30, var32, var36}, {var30, var34, var36}, {var30, var34, var38}};
            case 1 -> new double[][]{{var28, var32, var36}, {var28, var32, var38}, {var28, var34, var38}, {var28, var34, var36}};
            case 2 -> new double[][]{{var28, var34, var38}, {var30, var34, var38}, {var30, var34, var36}, {var28, var34, var36}};
            case 3 -> new double[][]{{var28, var32, var36}, {var30, var32, var36}, {var30, var32, var38}, {var28, var32, var38}};
            case 4 -> new double[][]{{var28, var32, var38}, {var30, var32, var38}, {var30, var34, var38}, {var28, var34, var38}};
            default -> new double[][]{{var30, var32, var36}, {var28, var32, var36}, {var28, var34, var36}, {var30, var34, var36}};
         };
         this.rotDir(var22, var24, var26, var10, 0.0);
         float var41 = (float)this.nA;
         float var42 = (float)this.nB;
         float var43 = (float)this.nC;
         // ROUND 8 FIX (COMMIT 1): same shared planar UV synthesis for the
         // upright held-item path (see emitCuboidForward note above) so held
         // blocks/items and held weapons cannot diverge.
         float[] var44 = new float[4];
         float[] var45 = new float[4];
         DesignBridge.planarFaceUVs(var40, new double[]{var22, var24, var26}, 16, var44, var45);
         int[] var46 = new int[]{0, 1, 2, 0, 2, 3};

         for (int var50 : var46) {
            double var51 = var2 + var40[var50][0] * var8;
            double var53 = var4 + var40[var50][1] * var8;
            double var55 = var6 + var40[var50][2] * var8;
            this.rotBasis(var51, var53, var55, var2, var4, var6, var10, 0.0);
            this.vertB(this.tA, this.tB, this.tC, var44[var50], var45[var50], (float)var21, (double)var41, (double)var42, (double)var43, var18);
         }

         var19 += 6;
      }

      return var19;
   }

   private int renderWeaponRig(Player var1, int var0itemId) {
      // v5.9.1 PHASE 2: canon heads render their own rig; everything else
      // falls through to the modular cleaver (or the procedural fallback).
      DesignBridge.Model varHead = this.headRigFor(var0itemId);
      if (varHead != null) {
         double varHb = Math.sin((double)this.bobPhase * 1.35) * 0.022;
         float varHs = (float)var1.swing;
         double varH7 = varHs > 0.0F ? Math.sin((1.0 - (double)varHs) * Math.PI) : 0.0;
         double varH9 = 0.34;
         double varH11 = -0.33 + varHb;
         double varH15 = 18.0 - varH7 * 52.0;
         double varH17 = -10.0 - varH7 * 30.0;
         int varH19 = 0;
         // ROUND 10 FIX (held-rig size AND orientation):
         // (a) scale 0.6 on already-metric cuboids (see WEAPON_VIEW_SCALE).
         // (b) re-base the rig's union bbox centre onto the hand anchor so
         //     the +0.5 m parseV1 x/z shift and any authored off-centre build
         //     cannot push the gun off the hand.
         // (c) rear-bias along Z: the canon heads are authored muzzle at -Z
         //     (vfx_rim_sparks z=-12, vfx_muzzle_air z=-12, vfx_jaw_clamp
         //     z=-15) with grips/stock at +Z, so the REAR (+Z) is anchored at
         //     the hand and the muzzle points forward - a stock-through-camera
         //     is impossible no matter how long the authored tool is.
         // (d) identity axes: model -Z stays hand -Z (forward), model +Y
         //     stays +Y (up). The old emitCuboidForward swaps Y/Z (its
         //     model-Z->hand-Y mapping is correct for the sword-like modular
         //     cleaver, but stands rifles muzzle-UP; at 0.024 m that was
         //     invisible, at viewmodel size it would be a held flagpole).
         double[] varHc = rigCentre(varHead);
         double[] varHz = rigExtent(varHead);
         double varHrearHalf = varHz[2] / 2.0;
         double varH13 = -0.22 - varHrearHalf * WEAPON_VIEW_SCALE;

         for (DesignBridge.Cuboid varH21 : varHead.cuboids) {
            varH19 += this.emitCuboidRifle(varH21, varH9, varH11, varH13, WEAPON_VIEW_SCALE, varHc[0], varHc[1], varHc[2], varH15, varH17, 0.55F + (float)varH7 * 3.2F);
         }

         return varH19;
      } else {
         return this.renderWeaponRigLegacy(var1);
      }
   }

   /** ROUND 10: union bounding-box centre of the given models, in parsed
    * model-space metres (the same from/to the mesher uses). */
   public static double[] rigCentre(DesignBridge.Model... var0) {
      double[] varExtent = rigExtent(var0);
      double[] varMin = rigMin(var0);
      return new double[]{(varMin[0] + varExtent[0]) / 2.0, (varMin[1] + varExtent[1]) / 2.0, (varMin[2] + varExtent[2]) / 2.0};
   }

   /** ROUND 10: union bounding-box EXTENTS (max-min per axis), parsed model
    * space metres. */
   public static double[] rigExtent(DesignBridge.Model... var0) {
      double[] varMin = rigMin(var0);
      double[] varMax = rigMax(var0);
      return new double[]{varMax[0] - varMin[0], varMax[1] - varMin[1], varMax[2] - varMin[2]};
   }

   private static double[] rigMin(DesignBridge.Model... var0) {
      double var2 = Double.MAX_VALUE;
      double var4 = Double.MAX_VALUE;
      double var6 = Double.MAX_VALUE;

      for (DesignBridge.Model var14 : var0) {
         if (var14 != null) {
            for (DesignBridge.Cuboid var16 : var14.cuboids) {
               var2 = Math.min(var2, var16.from[0]);
               var4 = Math.min(var4, var16.from[1]);
               var6 = Math.min(var6, var16.from[2]);
            }
         }
      }

      return new double[]{var2, var4, var6};
   }

   private static double[] rigMax(DesignBridge.Model... var0) {
      double var2 = -Double.MAX_VALUE;
      double var4 = -Double.MAX_VALUE;
      double var6 = -Double.MAX_VALUE;

      for (DesignBridge.Model var14 : var0) {
         if (var14 != null) {
            for (DesignBridge.Cuboid var16 : var14.cuboids) {
               var2 = Math.max(var2, var16.to[0]);
               var4 = Math.max(var4, var16.to[1]);
               var6 = Math.max(var6, var16.to[2]);
            }
         }
      }

      return new double[]{var2, var4, var6};
   }

   /** ROUND 10: the canon weapon heads' own emitter. Identity model->hand
    * axes (muzzle -Z forward, +Y up), yaw around the vertical anchor and
    * pitch in the vertical plane - the standard first-person viewmodel
    * transform, matching the authored muzzle-at--Z convention of every
    * wpn_* head rig (see renderWeaponRig note). var5/var7/var9 (cx, cy, cz)
    * re-base the rig's union bbox centre onto the anchor so rotation
    * happens around the hand. UVs keep the shared R8 planar projection so
    * held weapons and the kit mesher cannot diverge. */
   private int emitCuboidRifle(DesignBridge.Cuboid var1, double var2, double var4, double var6, double var8, double var5, double var7, double var9, double var10, double var12, float var14) {
      double[] var15 = var1.from;
      double[] var16 = var1.to;
      int var17 = var1.layerTop;
      int var18 = var1.layerSide;
      int var19 = var1.layerBottom;
      float var20 = var1.emissive ? Math.min(6.0F, var14) : 0.0F;
      byte var21 = 0;

      for (int var22 = 0; var22 < 6; var22++) {
         int var23 = var22 == 2 ? var17 : (var22 == 3 ? var19 : var18);
         if (var23 < 0) {
            var23 = var18;
         }

         double var24 = var22 == 0 ? 1.0 : (var22 == 1 ? -1.0 : 0.0);
         double var26 = var22 == 2 ? 1.0 : (var22 == 3 ? -1.0 : 0.0);
         double var28 = var22 == 4 ? 1.0 : (var22 == 5 ? -1.0 : 0.0);
         double var30 = var15[0] - var5;
         double var32 = var16[0] - var5;
         double var34 = var15[1] - var7;
         double var36 = var16[1] - var7;
         double var38 = var15[2] - var9;
         double var40 = var16[2] - var9;

         double[][] var42 = switch (var22) {
            case 0 -> new double[][]{{var32, var34, var40}, {var32, var34, var38}, {var32, var36, var38}, {var32, var36, var40}};
            case 1 -> new double[][]{{var30, var34, var38}, {var30, var34, var40}, {var30, var36, var40}, {var30, var36, var38}};
            case 2 -> new double[][]{{var30, var36, var40}, {var32, var36, var40}, {var32, var36, var38}, {var30, var36, var38}};
            case 3 -> new double[][]{{var30, var34, var38}, {var32, var34, var38}, {var32, var34, var40}, {var30, var34, var40}};
            case 4 -> new double[][]{{var30, var34, var40}, {var32, var34, var40}, {var32, var36, var40}, {var30, var36, var40}};
            default -> new double[][]{{var32, var34, var38}, {var30, var34, var38}, {var30, var36, var38}, {var32, var36, var38}};
         };
         this.rotDir(var24, var26, var28, var10, var12);
         float var43 = (float)this.nA;
         float var44 = (float)this.nB;
         float var45 = (float)this.nC;
         float[] var46 = new float[4];
         float[] var47 = new float[4];
         DesignBridge.planarFaceUVs(var42, new double[]{var24, var26, var28}, 16, var46, var47);
         int[] var48 = new int[]{0, 1, 2, 0, 2, 3};

         for (int var52 : var48) {
            double var53 = var2 + var42[var52][0] * var8;
            double var55 = var4 + var42[var52][1] * var8;
            double var57 = var6 + var42[var52][2] * var8;
            this.rotBasis(var53, var55, var57, var2, var4, var6, var10, var12);
            this.vertB(this.tA, this.tB, this.tC, var46[var52], var47[var52], (float)var23, (double)var43, (double)var44, (double)var45, var20);
         }

         var21 += 6;
      }

      return var21;
   }

   private int renderWeaponRigLegacy(Player var1) {
      this.ensureProps();
      if (this.bladeModel != null && this.guardModel != null && this.gripModel != null) {
         double var2 = Math.sin((double)this.bobPhase * 1.35) * 0.022;
         double var4 = Math.cos((double)this.bobPhase * 0.675) * 0.014;
         float var6 = (float)var1.swing;
         double var7 = var6 > 0.0F ? Math.sin((1.0 - (double)var6) * Math.PI) : 0.0;
         double var9 = 0.4 + var4;
         double var11 = -0.36 + var2 - var7 * 0.06;
         double var13 = -0.46;
         double var15 = 16.0 - var7 * 52.0 + Math.sin((double)this.bobPhase * 0.675) * 1.5;
         double var17 = -8.0 - var7 * 34.0 + Math.cos((double)this.bobPhase * 1.35) * 1.2;
         double var19 = WEAPON_VIEW_SCALE;
         float var21 = 0.55F + (float)var7 * 3.2F;
         int var22 = 0;
         // ROUND 10 FIX: same metre-scale + centre re-base as the canon head
         // rig above; the three modular parts keep their authored positions
         // relative to each other (one shared union centre, not per-model).
         double[] varRigC = rigCentre(this.bladeModel, this.guardModel, this.gripModel);

         for (DesignBridge.Cuboid var24 : this.bladeModel.cuboids) {
            var22 += this.emitCuboidForward(var24, var9, var11, var13, var19, varRigC[0], varRigC[1], varRigC[2], var15, var17, var21);
         }

         for (DesignBridge.Cuboid var27 : this.guardModel.cuboids) {
            var22 += this.emitCuboidForward(var27, var9, var11, var13, var19, varRigC[0], varRigC[1], varRigC[2], var15, var17, var21);
         }

         for (DesignBridge.Cuboid var28 : this.gripModel.cuboids) {
            var22 += this.emitCuboidForward(var28, var9, var11, var13, var19, varRigC[0], varRigC[1], varRigC[2], var15, var17, var21);
         }

         return var22;
      } else {
         // v5.9.1: never render nothing for a weapon - procedural cleaver fallback
         // so the hand is always visible even if the rig JSONs are missing on disk.
         double var29 = Math.sin((double)this.bobPhase * 1.35) * 0.022;
         float var30 = (float)var1.swing;
         double var31 = var30 > 0.0F ? Math.sin((1.0 - (double)var30) * Math.PI) : 0.0;
         double var33 = 0.4;
         double var35 = -0.34 + var29;
         double var37 = -0.30;
         int[] var39 = Blocks.tiles(45);
         this.cubeB(var33, var35, var37 - 0.40, 0.028, 0.34, 0.022, var39[0], var39[2], var39[1], 0.2F);
         this.cubeB(var33, var35, var37, 0.035, 0.05, 0.035, var39[2], var39[2], var39[1], 0.0F);
         this.cubeB(var33, var35 - 0.16, var37 + 0.05, 0.03, 0.14, 0.03, var39[1], var39[1], var39[0], 0.0F);
         return 108;
      }
   }

   private int renderLanternRig(Player var1, double var2) {
      this.ensureProps();
      if (this.lanternModel == null) {
         return 0;
      } else {
         double var4 = Math.sin((double)this.bobPhase * 1.35) * 0.018;
         double var6 = -0.44;
         double var8 = -0.36 + var4;
         double var10 = -0.52;
         double var12 = Math.sin((double)this.bobPhase * 0.675) * 4.0;
         double var14 = LANTERN_VIEW_SCALE;
         float var16 = 1.15F + 0.35F * (float)Math.sin(var2 * 2.1);
         int var17 = 0;
         // ROUND 10 FIX: 0.052 was the same legacy double-scale bug as the
         // weapons (parseV1 already returns metres); render the lantern at
         // its authored size, centred on the off-hand anchor.
         double[] varLanC = rigCentre(this.lanternModel);

         for (DesignBridge.Cuboid var19 : this.lanternModel.cuboids) {
            var17 += this.emitCuboidUpright(var19, var6, var8, var10, var14, varLanC[0], varLanC[1], varLanC[2], var12, var16);
         }

         return var17;
      }
   }

   public void renderHand(World var1, Player var2, int var3) {
      this.renderHand(var1, var2, var3, this.heldShape);
   }

   public void renderHand(World var1, Player var2, int var3, int var4) {
      // v5.9.1: per-call debug envelope for HeadlessTest - min forward distance
      // of any emitted vertex, so "hand invisible / behind camera" can never regress.
      this.debugMinFwd = Double.MAX_VALUE;
      this.debugMaxFwd = -Double.MAX_VALUE;
      this.debugEmitted = true;
      double var5 = Math.sin((double)this.bobPhase * 1.35) * 0.022;
      double var7 = Math.cos((double)this.bobPhase * 0.675) * 0.014;
      float var9 = (float)var2.swing;
      double var10 = var9 > 0.0F ? Math.sin((1.0 - (double)var9) * Math.PI) : 0.0;
      double var12 = 0.36 + var7;
      double var14 = -0.4 + var5 - var10 * 0.17;
      double var16 = -0.64 - var10 * 0.1;
      boolean var18 = false;
      if (var3 >= 1100) {
         var18 = ItemRegistry.get().category(var3) == ItemRegistry.Category.WEAPON;
      }

      if (var18) {
         int var19 = this.renderWeaponRig(var2, var3);
         if (var19 > 0) {
            this.flush(var19);
         }
      } else if (var3 > 0 && var3 < 1000 && var4 != 0) {
         int var25 = this.renderHeldShape(var3, var4, var12, var14, var16, var10);
         if (var25 > 0) {
            this.flush(var25);
         }
      } else if (var3 > 0 && var3 < 1000) {
         int[] var24 = Blocks.tiles(var3);
         this.cubeB(var12, var14, var16, 0.14, 0.14, 0.14, var24[0], var24[2], var24[1], Blocks.emissive(var3) ? 0.85F : 0.0F);
         this.flush(36);
      } else if (var3 >= 1000) {
         // v5.9.1: tools first, then any other registered item (potions, capacitors,
         // materials...) - the old `var3 > 0` tail branch was dead code because every
         // id > 0 was already claimed by the block/tool branches above.
         Tools.Def var22 = Tools.def(var3);
         int var27 = var22 != null ? var22.layer : -1;
         if (var27 < 0) {
            ItemRegistry.ItemDef var23 = ItemRegistry.get().def(var3);
            var27 = var23 != null ? var23.layer : -1;
         }

         if (var27 >= 0) {
            if (var22 != null) {
               double var20 = var14 + 0.06 - var10 * 0.1;
               this.spriteB(var27, var12, var20, var16 + 0.08 - var10 * 0.12, 0.23);
            } else {
               this.spriteB(var27, var12 + 0.02, var14 + 0.02 - var10 * 0.06, var16, 0.21);
            }

            this.flush(6);
         }
      } else {
         this.renderEmptyHand(var2, var12, var14, var16, var10);
      }

      if (var2.lanternOn) {
         int var26 = this.renderLanternRig(var2, var1 != null ? (double)((float)var1.dayTime * 60.0F + (float)System.nanoTime() * 1.0E-9F) : 0.0);
         if (var26 > 0) {
            this.flush(var26);
         }
      }

      this.debugEmitted = false;
   }

   private void renderEmptyHand(Player var1, double var2, double var4, double var6, double var8) {
      int var10 = this.renderer != null ? this.renderer.atlas.handLayer() : 0;
      int var11 = var10 >= 0 ? var10 : 0;
      double var12 = Math.sin((double)this.bobPhase * 0.675) * 0.008;
      double var14 = var2 + 0.02 + var12;
      double var16 = var4 - 0.02 - var8 * 0.08;
      this.cubeBAt(var14 + 0.1, var16 - 0.05, var6 + 0.18, 0.075, 0.075, 0.28, var11, var11, var11, 0.0F);
      this.cubeBAt(var14, var16, var6, 0.085, 0.085, 0.1, var11, var11, var11, 0.0F);
      this.cubeBAt(var14, var16 + 0.01, var6 - 0.09, 0.095, 0.075, 0.095, var11, var11, var11, 0.0F);
      this.cubeBAt(var14 - 0.09, var16 + 0.005, var6 - 0.05, 0.035, 0.045, 0.055, var11, var11, var11, 0.0F);
      this.flush(144);
   }

   private void cubeBAt(double var1, double var3, double var5, double var7, double var9, double var11, int var13, int var14, int var15, float var16) {
      this.cubeB(var1, var3, var5, var7, var9, var11, var14, var13, var15, var16);
   }

   private int renderHeldShape(int var1, int var2, double var3, double var5, double var7, double var9) {
      List<ShapeMesher.Box> var11 = ShapeMesher.boxes(var2);
      int[] var12 = Blocks.tiles(var1);
      int var13 = var12[0];
      int var14 = var12[2];
      int var15 = var12[1];
      float var16 = Blocks.emissive(var1) ? 0.85F : 0.0F;
      double var17 = 0.3;
      double var19 = var3;
      double var21 = var5 + 0.02 - var9 * 0.1;
      double var23 = var7;
      int var25 = 0;

      for (ShapeMesher.Box var27 : var11) {
         var25 += this.emitShapeBoxInHand(var27, var19, var21, var23, var17, var13, var14, var15, var16);
      }

      return var25;
   }

   private int emitShapeBoxInHand(ShapeMesher.Box var1, double var2, double var4, double var6, double var8, int var10, int var11, int var12, float var13) {
      double var14 = var2 + (var1.x0 - 0.5) * var8;
      double var16 = var2 + (var1.x1 - 0.5) * var8;
      double var18 = var4 + (var1.y0 - 0.5) * var8;
      double var20 = var4 + (var1.y1 - 0.5) * var8;
      double var22 = var6 + (var1.z0 - 0.5) * var8;
      double var24 = var6 + (var1.z1 - 0.5) * var8;
      int[] var26 = new int[]{var11, var11, var10, var12, var11, var11};
      double[][] var27 = new double[][]{{1.0, 0.0, 0.0}, {-1.0, 0.0, 0.0}, {0.0, 1.0, 0.0}, {0.0, -1.0, 0.0}, {0.0, 0.0, 1.0}, {0.0, 0.0, -1.0}};
      byte var28 = 0;

      for (int var29 = 0; var29 < 6; var29++) {
         double var30 = var27[var29][0];
         double var32 = var27[var29][1];
         double var34 = var27[var29][2];

         double[][] var36 = switch (var29) {
            case 0 -> new double[][]{{var16, var18, var24}, {var16, var18, var22}, {var16, var20, var22}, {var16, var20, var24}};
            case 1 -> new double[][]{{var14, var18, var22}, {var14, var18, var24}, {var14, var20, var24}, {var14, var20, var22}};
            case 2 -> new double[][]{{var14, var20, var24}, {var16, var20, var24}, {var16, var20, var22}, {var14, var20, var22}};
            case 3 -> new double[][]{{var14, var18, var22}, {var16, var18, var22}, {var16, var18, var24}, {var14, var18, var24}};
            case 4 -> new double[][]{{var14, var18, var24}, {var16, var18, var24}, {var16, var20, var24}, {var14, var20, var24}};
            default -> new double[][]{{var16, var18, var22}, {var14, var18, var22}, {var14, var20, var22}, {var16, var20, var22}};
         };
         this.quadB(
            var26[var29],
            var36[0][0],
            var36[0][1],
            var36[0][2],
            var36[1][0],
            var36[1][1],
            var36[1][2],
            var36[2][0],
            var36[2][1],
            var36[2][2],
            var36[3][0],
            var36[3][1],
            var36[3][2],
            var30,
            var32,
            var34,
            var13
         );
         var28 += 6;
      }

      return var28;
   }

   public void renderDrops(World var1, List<ItemEntity> var2, float var3) {
      if (var2 != null && !var2.isEmpty()) {
         // R14 FIX: this vertex counter was a decompiler-typed BYTE - it wrapped
         // negative past 21 dropped items and handed glDrawArrays a negative
         // count (GL_INVALID_VALUE, and every drop silently stopped rendering).
         int var4 = 0;
         this.fb.clear();

         for (ItemEntity var6 : var2) {
            if (var6.alive) {
               double var7 = var6.px + (var6.x - var6.px) * (double)var3;
               double var9 = var6.py + (var6.y - var6.py) * (double)var3 + 0.22 + var6.bobY();
               double var11 = var6.pz + (var6.z - var6.pz) * (double)var3;
               int var13 = (int)Math.floor(var7);
               int var14 = (int)Math.floor(var9);
               int var15 = (int)Math.floor(var11);
               float var16 = Math.min(1.0F, (float)var1.getSky(var13, var14, var15) / 15.0F + 0.06F);
               float var17 = Math.min(1.0F, (float)var1.getBlk(var13, var14, var15) / 15.0F);
               int var18 = var6.stack.itemId;
               if (var18 > 0 && var18 < 1000) {
                  int[] var22 = Blocks.tiles(var18);
                  this.cubeW(var7, var9, var11, 0.125, var22[0], var22[2], var22[1], Blocks.emissive(var18) ? 0.85F : 0.0F, var16, var17, var6.spin);
                  var4 += 36;
               } else if (var18 >= 1000) {
                  int var19 = -1;
                  Tools.Def var20 = Tools.def(var18);
                  ItemRegistry.ItemDef var21 = ItemRegistry.get().def(var18);
                  if (var20 != null) {
                     var19 = var20.layer;
                  } else if (var21 != null) {
                     var19 = var21.layer;
                  }

                  if (var19 >= 0) {
                     this.spriteW(var19, var7, var9, var11, 0.19, var6.spin, var16, var17);
                     var4 += 6;
                  }
               }
            }
         }

         if (var4 != 0) {
            this.flush(var4);
         }
      }
   }

   public void renderFalling(World var1, List<FallingBlockEntity> var2, float var3) {
      if (var2 != null && !var2.isEmpty()) {
         // R14 FIX: BYTE counter wrapped negative past 3 falling blocks (36
         // verts each) - negative glDrawArrays count = GL_INVALID_VALUE + the
         // whole falling-block pass stopped rendering.
         int var4 = 0;
         this.fb.clear();

         for (FallingBlockEntity var6 : var2) {
            if (var6.alive) {
               double var7 = var6.px + (var6.x - var6.px) * (double)var3;
               double var9 = var6.py + (var6.y - var6.py) * (double)var3;
               double var11 = var6.pz + (var6.z - var6.pz) * (double)var3;
               int var13 = (int)Math.floor(var7);
               int var14 = (int)Math.floor(var9);
               int var15 = (int)Math.floor(var11);
               float var16 = Math.min(1.0F, (float)var1.getSky(var13, var14, var15) / 15.0F + 0.06F);
               float var17 = Math.min(1.0F, (float)var1.getBlk(var13, var14, var15) / 15.0F);
               int[] var18 = Blocks.tiles(var6.blockId);
               this.cubeW(var7, var9 + 0.5, var11, 0.5, var18[0], var18[2], var18[1], Blocks.emissive(var6.blockId) ? 0.85F : 0.0F, var16, var17, 0.0);
               var4 += 36;
               if (var4 >= this.fb.capacity() / 13 - 36) {
                  break;
               }
            }
         }

         if (var4 != 0) {
            this.flush(var4);
         }
      }
   }

   private void flush(int var1) {
      if (this.renderer == null) {
         this.testVerts += (long)var1;
         this.fb.clear();
      } else {
         this.fb.flip();
         this.renderer.drawDynamicChunkMesh(this.fb, var1);
         this.fb.clear();
      }
   }
}
