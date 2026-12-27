package bf.gfx;

import bf.game.ArmorRegistry;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.HashMap;
import java.util.Map;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL45C;

/**
 * v5.9.1 PHASE 3 - PAPER DOLL RENDERER.
 *
 * STRATA-1.0.1 UI FIX (TRUE 3D SUB-VIEWPORT PAPERDOLL): the old 2D renderer
 * projected every model through ItemIcons' icon-normalization path - each
 * armor piece was scaled to ITS OWN bounding box, so the mannequin drew as a
 * pile of floating mis-sized shards instead of a fitted rig.
 *
 * The new renderer draws the base rig + the four equipped pieces in the
 * SHARED body coordinate system (boxmodel space: parsed x0.0625 so 16 vox =
 * 1 m, ground Y=0, face -Z) inside a true 3D sub-viewport of the armor
 * screen's dollArea element:
 *
 *   - the element rect converts to GL bottom-left coordinates, glViewport +
 *     glScissor isolate the doll from the rest of the UI;
 *   - only the DEPTH buffer is cleared inside the viewport (the recessed
 *     tray panel painted by KitApp stays as the backdrop);
 *   - GL_DEPTH_TEST(GL_LESS) + GL_CULL_FACE(GL_BACK) with verified CCW
 *     face winding - the doll self-occludes like an in-world entity;
 *   - a fixed 3/4 hero-angle camera (yaw ~22 deg, pitch ~8 deg down,
 *     30 deg vertical FOV) frames the ~1.9 m figure;
 *   - the EXISTING "line" shader program draws it (aPos3 + aColor4 + uVP -
 *     zero new GL programs, the R13 architecture law); per-face lambert
 *     shading against a fixed studio key light is BAKED into the cached
 *     vertex colors at equipment-change time, not recomputed per frame;
 *   - ZERO per-frame allocation: the equipment -> Model resolution uses a
 *     fixed 4-slot cache (replacing the per-frame attachmentsFor HashMap on
 *     the doll path) and the whole assembly lives in ONE cached vertex
 *     buffer rebuilt only when a slot actually changes.
 *
 * The GL draw path reuses the shared mesh contract; the slot->model
 * resolution here is pure and unit-testable headlessly. Broken pieces never
 * attach (they cannot be equipped in the first place).
 */
public final class PaperDollRenderer {
   /** The base mannequin rig shipped on disk. */
   public static final String BASE_RIG = "char_lineman";

   /** W1 (vanguard batch 2026-12-17): the studio's second-generation player
    * base rig - 14 bones (body/chest/head, arm|forearm|hand x L/R, leg|shin
    * x L/R), 14 clips (idle/walk/run/dodge/parry/4 weapon attacks/shoot_
    * seam/quickdraw_swap/hit_react/stagger/death) with canon clip events,
    * and authored sockets grip_r/grip_l (hand bones), muzzle_r, cam_fp/cam_tp.
    * Arms/legs locomotion directions are studio-authored, so the TP body
    * swings them correctly by construction.
    * PREFERRED for the third-person body; BASE_RIG remains the fallback. */
   public static final String PLAYER_TP_RIG = "vanguard_base_rig";
   /** char_lineman's frame is 28 vox tall; the vanguard rig is 34 vox.
    * Rendering the vanguard at 28/34 keeps (a) the player silhouette at the
    * authored 1.75 m frame and (b) the 12+ armor attachment overlays - all
    * authored in the 28-vox frame - aligned with the body. */
   public static final float PLAYER_TP_RIG_SCALE = 28.0F / 34.0F;

   /** Canonical attach anchors on the base rig per equipment slot. */
   public static final Map<String, String> SLOT_ANCHORS = Map.of(
      "head", "head", "chest", "chest", "legs", "pelvis", "boots", "foot_l"
   );

   /** Resolves the armor boxmodel key for an equipment slot's item id
    * (null when empty / unknown / broken). */
   public static String armorModelFor(int var0) {
      if (var0 <= 0) {
         return null;
      } else {
         ArmorRegistry.Piece var1 = ArmorRegistry.pieceFor(var0);
         return var1 != null && !var1.broken ? var1.key : null;
      }
   }

   /** The attach spec for one equipment slot: {modelKey, anchorBone}. */
   public static final class Attach {
      public final String modelKey;
      public final String anchorBone;

      Attach(String var1, String var2) {
         this.modelKey = var1;
         this.anchorBone = var2;
      }
   }

   /** Full attachment set for an Equipment: 4 slots -> model + anchor.
    * (Headless regression + the third-person body path keep this API; the
    * doll viewport itself uses the zero-alloc 4-slot cache below.) */
   public static Map<Integer, Attach> attachmentsFor(bf.item.Equipment var0) {
      Map<Integer, Attach> var1 = new HashMap<>();

      for (int var2 = 0; var2 < bf.item.Equipment.SLOTS; var2++) {
         int var3 = var0.slot(var2);
         if (var3 != 0) {
            String var4 = armorModelFor(var3);
            if (var4 != null) {
               ArmorRegistry.Piece var5 = ArmorRegistry.pieceFor(var3);
               String var6 = SLOT_ANCHORS.get(var5.slot);
               var1.put(var2, new Attach(var4, var6 != null ? var6 : "chest"));
            }
         }
      }

      return var1;
   }

   /** LEGACY 2D paper-doll path (--legacy-ui comparison harness, bf.ui.Inventory).
    *  STRATA-1.0.1: kept for the legacy fallback contract ONLY - it projects
    *  every model through ItemIcons' per-piece icon normalization (each piece
    *  scaled to its own bounding box), which is exactly the defect the true
    *  3D sub-viewport renderer below replaces for the production armor screen. */
   public static int render(DesignBridge var0, Ui2D var1, float var2, float var3, float var4, bf.item.Equipment var5) {
      int var6 = 0;
      DesignBridge.Model var7 = var0.modelAny(BASE_RIG);
      if (var7 != null) {
         var6 += ItemIcons.drawModelFlat(var1, var2, var3, var4, var7);
      }

      for (Attach var9 : attachmentsFor(var5).values()) {
         DesignBridge.Model var10 = var0.modelAny(var9.modelKey);
         if (var10 != null) {
            var6 += ItemIcons.drawModelFlat(var1, var2, var3, var4, var10);
         }
      }

      return var6;
   }

   // =========================================================================
   // TRUE 3D SUB-VIEWPORT RENDERER (GL path; headless tests cover resolution)
   // =========================================================================
   /** pos3 + color4 per vertex, tightly packed (the "line" shader layout). */
   private static final int STRIDE_FLOATS = 7;
   private static final int STRIDE_BYTES = STRIDE_FLOATS * 4;
   /** GL_TRIANGLES: two triangles (6 verts) per quad face. */
   private static final int VERTS_PER_FACE = 6;

   /** lazily created GL objects + program (first render, GL thread). */
   private static Shader dollShader;
   private static int dollVao = -1;
   private static int dollVbo = -1;

   /** the whole doll assembly, rebuilt ONLY when a slot changes. */
   private static ByteBuffer dollMesh;
   private static int dollVerts;

   /** fixed 4-slot equipment -> Model cache (zero-alloc steady state). */
   private static final int[] cachedSlotIds = new int[]{-1, -1, -1, -1};
   private static final DesignBridge.Model[] cachedPieceModels = new DesignBridge.Model[4];
   private static DesignBridge.Model cachedRig;
   /** R38 (Issue 1): the rig key the cache was built for + the doll-side
    * frame-law scale (the doll always showed the hardcoded char_lineman
    * BASE_RIG whatever the selection, at raw vox - two divergences from
    * the third-person body this round closes). */
   private static String cachedRigKey;
   private static float dollScale = 1.0F;

   /** reused MVP + camera constants (mutated in place; single render thread). */
   private static final Matrix4f VP = new Matrix4f();

   // 3/4 hero angle: yaw 22 deg right, pitch 8 deg down, framed at chest
   // height. The rig faces -Z (the helmet porthole/chest plate face -Z), so
   // the camera stands in the -Z half-space, slightly to +X, looking down.
   private static final float CAM_TARGET_Y = 1.00F;
   private static final float CAM_DIST = 3.90F;
   private static final float CAM_FOV_DEG = 30.0F;
   private static final float CAM_NEAR = 0.05F;
   private static final float CAM_FAR = 16.0F;
   private static final float CAM_EYE_X;
   private static final float CAM_EYE_Y;
   private static final float CAM_EYE_Z;

   static {
      float yawR = (float)Math.toRadians(22.0F);
      float pitchR = (float)Math.toRadians(8.0F);
      float cp = (float)Math.cos(pitchR);
      CAM_EYE_X = (float)Math.sin(yawR) * cp * CAM_DIST;
      CAM_EYE_Y = CAM_TARGET_Y + (float)Math.sin(pitchR) * CAM_DIST;
      CAM_EYE_Z = -(float)Math.cos(yawR) * cp * CAM_DIST;
   }

   /** studio key light for the baked per-face lambert: upper-front-right in
    * rig space (the rig faces -Z, so the light carries a -Z component). */
   private static final float LIGHT_X = 0.32F;
   private static final float LIGHT_Y = 0.72F;
   private static final float LIGHT_Z = -0.62F;
   private static final float LIGHT_LEN = (float)Math.sqrt(
      LIGHT_X * LIGHT_X + LIGHT_Y * LIGHT_Y + LIGHT_Z * LIGHT_Z);
   private static final float LX = LIGHT_X / LIGHT_LEN;
   private static final float LY = LIGHT_Y / LIGHT_LEN;
   private static final float LZ = LIGHT_Z / LIGHT_LEN;
   /** ambient floor matches the in-world entity floor (v5.6.1: never black). */
   private static final float AMBIENT = 0.34F;

   /** neutral fallback when a cuboid carries no authored hex color. */
   private static final float[] FALLBACK_RGB = {0.60F, 0.64F, 0.68F};

   /** CCW (from outside) quad corner indices per +X,-X,+Y,-Y,+Z,-Z face;
    * a corner index packs bit0 = x1, bit1 = y1, bit2 = z1 (matches the
    * fill order of the corner scratch loop below). Windings verified by
    * cross-product normal == face normal for every entry. */
   private static final byte[] FACE_CORNERS = {
      5, 1, 3, 7, // +X: (x1,y0,z1)(x1,y0,z0)(x1,y1,z0)(x1,y1,z1)
      0, 4, 6, 2, // -X
      2, 6, 7, 3, // +Y
      0, 1, 5, 4, // -Y
      4, 5, 7, 6, // +Z
      1, 0, 2, 3, // -Z
   };
   private static final float[][] FACE_NORMALS = {
      {1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1},
   };

   /**
    * Renders the live paper doll into a UI element rect. (x, y) is the
    * TOP-LEFT of the rect in UI framebuffer coordinates (y down); (resW,
    * resH) the framebuffer size - the method converts to GL bottom-left
    * space, isolates a sub-viewport + scissor, clears depth only, draws the
    * depth-tested + back-face-culled assembly, and restores the viewport +
    * scissor + depth + cull state before returning (KitDraw's batch state is
    * re-asserted by resumeAfterExternalDraw()).
    */
   public static void renderViewport(DesignBridge bridge, float x, float y, float w, float h,
                                     int resW, int resH, bf.item.Equipment eq) {
      if (bridge == null || eq == null || w < 8.0F || h < 8.0F || resW <= 0 || resH <= 0) {
         return;
      }
      if (!refreshCache(bridge, eq) || dollVerts <= 0) {
         return;
      }
      if (dollShader == null) {
         try {
            dollShader = new Shader("line");
         } catch (Throwable t) {
            dollShader = null;
            return;
         }
      }
      if (dollVao < 0) {
         dollVao = GL45C.glGenVertexArrays();
         dollVbo = GL45C.glGenBuffers();
         GL45C.glBindVertexArray(dollVao);
         GL45C.glBindBuffer(34962, dollVbo);
         GL45C.glEnableVertexAttribArray(0);
         GL45C.glVertexAttribPointer(0, 3, 5126, false, STRIDE_BYTES, 0L);
         GL45C.glEnableVertexAttribArray(1);
         GL45C.glVertexAttribPointer(1, 4, 5126, false, STRIDE_BYTES, 12L);
         GL45C.glBindBuffer(34962, 0);
         GL45C.glBindVertexArray(0);
      }

      // UI rect (top-left, y down) -> GL viewport rect (bottom-left, y up),
      // inset 1px so the doll never stomps the tray border seam.
      int vx = Math.round(x) + 1;
      int vw = Math.round(w) - 2;
      int vh = Math.round(h) - 2;
      int vyTop = Math.round(y) + 1;
      int vyBottom = resH - (vyTop + vh);
      if (vw <= 0 || vh <= 0) {
         return;
      }
      vx = Math.max(0, Math.min(vx, resW - 1));
      vyBottom = Math.max(0, Math.min(vyBottom, resH - 1));
      vw = Math.min(vw, resW - vx);
      vh = Math.min(vh, resH - vyBottom);

      // hero-angle camera (reused MVP instance, mutated in place).
      VP.setPerspective((float)Math.toRadians(CAM_FOV_DEG), (float)vw / (float)Math.max(1, vh),
         CAM_NEAR, CAM_FAR)
         .lookAt(CAM_EYE_X, CAM_EYE_Y, CAM_EYE_Z,
            0.0F, CAM_TARGET_Y, 0.0F,
            0.0F, 1.0F, 0.0F);

      try {
         GL45C.glViewport(vx, vyBottom, vw, vh);
         GL11.glEnable(3089); // GL_SCISSOR_TEST - isolate the doll viewport
         GL11.glScissor(vx, vyBottom, vw, vh);
         GL45C.glClear(256);   // GL_DEPTH_BUFFER_BIT only - tray panel stays
         GL45C.glDisable(3042);      // opaque assembly: no blending
         GL45C.glEnable(2929);       // GL_DEPTH_TEST
         GL45C.glDepthFunc(GL11.GL_LESS);
         GL45C.glDepthMask(true);
         GL45C.glEnable(GL11.GL_CULL_FACE); // back-face culling (CCW fronts)
         GL45C.glCullFace(GL11.GL_BACK);

         dollShader.bind();
         dollShader.set("uVP", VP);
         GL45C.glBindVertexArray(dollVao);
         GL45C.glBindBuffer(34962, dollVbo);
         GL45C.glBufferData(34962, dollMesh, 35040);
         GL45C.glDrawArrays(4, 0, dollVerts); // GL_TRIANGLES
         bf.debug.Observe.countDraw();
         GL45C.glBindBuffer(34962, 0);
         GL45C.glBindVertexArray(0);
      } finally {
         // state restore: the UI batch expects no depth/cull/scissor and the
         // FULL framebuffer viewport; blend is re-asserted by
         // KitDraw.resumeAfterExternalDraw() after this returns.
         GL45C.glDisable(GL11.GL_CULL_FACE);
         GL45C.glDisable(2929);
         GL45C.glDisable(3089);
         GL45C.glViewport(0, 0, resW, resH);
      }
   }

   // ---- equipment -> model cache (fixed 4 slots; rebuild on change) -------

   /** true when the cache is current AND something can draw.
    * R38 (Issue 1): the doll follows the SELECTED rig through
    * CharacterRigs.selectedKey (was: hardcoded modelAny(BASE_RIG) - the
    * armor screen always showed char_lineman, whatever the selection),
    * normalized to the same 28-vox frame law as the third-person body,
    * and armor pieces only bake on rigs whose registry row allows armor
    * anchors (the same law Renderer.renderThirdPersonBody applies). */
   private static boolean refreshCache(DesignBridge bridge, bf.item.Equipment eq) {
      String rigKey = CharacterRigs.selectedKey(bridge);
      boolean changed = cachedRig == null || !rigKey.equals(cachedRigKey);
      for (int i = 0; i < 4; i++) {
         if (eq.slot(i) != cachedSlotIds[i]) {
            changed = true;
         }
      }
      if (!changed) {
         return true;
      }
      for (int i = 0; i < 4; i++) {
         cachedSlotIds[i] = eq.slot(i);
      }
      cachedRigKey = rigKey;
      dollScale = CharacterRigs.scaleFor(rigKey);
      cachedRig = bridge.modelAny(rigKey);
      boolean armorOn = CharacterRigs.armorAnchorsOn(rigKey);
      for (int i = 0; i < 4; i++) {
         String key = armorModelFor(cachedSlotIds[i]);
         cachedPieceModels[i] = armorOn && key != null ? bridge.modelAny(key) : null;
      }
      buildMesh();
      return cachedRig != null && dollVerts > 0;
   }

   /** rebuilds the single cached assembly buffer: base rig first, then the
    * equipped pieces in slot order - all in the SAME shared body space
    * (armor_*.json meshes are authored pre-fitted onto the lineman). */
   private static void buildMesh() {
      dollVerts = 0;
      if (dollMesh == null) {
         dollMesh = ByteBuffer.allocateDirect(1 << 18).order(ByteOrder.nativeOrder());
      }
      dollMesh.clear();
      appendModel(cachedRig);
      for (int i = 0; i < 4; i++) {
         appendModel(cachedPieceModels[i]);
      }
      dollMesh.flip();
   }

   /** appends one model's baked, lambert-shaded triangles to the cache. */
   private static void appendModel(DesignBridge.Model m) {
      if (m == null) {
         return;
      }
      for (DesignBridge.Cuboid c : m.cuboids) {
         appendCuboid(c);
      }
   }

   /** scratch for the 8 rotated corners (rebuilt per cuboid at CACHE time
    * only - never touched on the per-frame path). */
   private static final float[] CX = new float[8];
   private static final float[] CY = new float[8];
   private static final float[] CZ = new float[8];

   private static void appendCuboid(DesignBridge.Cuboid c) {
      // R38 (Issue 2): every doll model bakes at the SAME 28-vox frame-law
      // scale as the third-person body (CharacterRigs.scaleFor) - the doll's
      // fixed camera framing no longer depends on which rig is selected.
      float x0 = (float)c.from[0] * dollScale, x1 = (float)c.to[0] * dollScale;
      float y0 = (float)c.from[1] * dollScale, y1 = (float)c.to[1] * dollScale;
      float z0 = (float)c.from[2] * dollScale, z1 = (float)c.to[2] * dollScale;
      boolean rotated = c.rot != null && (c.rot[0] != 0.0 || c.rot[1] != 0.0 || c.rot[2] != 0.0);
      float pivX = 0, pivY = 0, pivZ = 0;
      if (rotated) {
         pivX = c.pivot != null ? (float)c.pivot[0] * dollScale : (x0 + x1) * 0.5F;
         pivY = c.pivot != null ? (float)c.pivot[1] * dollScale : (y0 + y1) * 0.5F;
         pivZ = c.pivot != null ? (float)c.pivot[2] * dollScale : (z0 + z1) * 0.5F;
      }
      int ci = 0;
      // fill order MUST match the corner packing: bit0 = x1, bit1 = y1,
      // bit2 = z1 (z outer, y middle, x inner).
      for (byte zb = 0; zb <= 1; zb++) {
         for (byte yb = 0; yb <= 1; yb++) {
            for (byte xb = 0; xb <= 1; xb++) {
               float vx = xb == 0 ? x0 : x1;
               float vy = yb == 0 ? y0 : y1;
               float vz = zb == 0 ? z0 : z1;
               if (rotated) {
                  float[] p = rotatePoint(vx, vy, vz, pivX, pivY, pivZ,
                     (float)c.rot[0], (float)c.rot[1], (float)c.rot[2]);
                  vx = p[0]; vy = p[1]; vz = p[2];
               }
               CX[ci] = vx; CY[ci] = vy; CZ[ci] = vz;
               ci++;
            }
         }
      }
      // corner index bit layout: bit0 = x, bit1 = y, bit2 = z
      float[] rgb = colorOf(c);
      for (int f = 0; f < 6; f++) {
         float[] n = FACE_NORMALS[f];
         if (rotated) {
            n = rotateDir(n[0], n[1], n[2],
               (float)c.rot[0], (float)c.rot[1], (float)c.rot[2]);
         }
         float diff = Math.max(0.0F, n[0] * LX + n[1] * LY + n[2] * LZ);
         float shade = AMBIENT + (1.0F - AMBIENT) * diff;
         float r, g, b;
         if (c.emissive) {
            // emissive plates read as lit hardware (visor strips, lamps)
            r = Math.min(1.0F, rgb[0] * 1.9F + 0.12F);
            g = Math.min(1.0F, rgb[1] * 1.9F + 0.12F);
            b = Math.min(1.0F, rgb[2] * 1.9F + 0.12F);
         } else {
            r = rgb[0] * shade;
            g = rgb[1] * shade;
            b = rgb[2] * shade;
         }
         // CCW quad (viewed from outside) -> two CCW triangles
         int base = f * 4;
         int q0 = FACE_CORNERS[base], q1 = FACE_CORNERS[base + 1];
         int q2 = FACE_CORNERS[base + 2], q3 = FACE_CORNERS[base + 3];
         emitFace(CX[q0], CY[q0], CZ[q0], r, g, b,
                  CX[q1], CY[q1], CZ[q1], r, g, b,
                  CX[q2], CY[q2], CZ[q2], r, g, b);
         emitFace(CX[q0], CY[q0], CZ[q0], r, g, b,
                  CX[q2], CY[q2], CZ[q2], r, g, b,
                  CX[q3], CY[q3], CZ[q3], r, g, b);
      }
   }

   /** rotation scratch (cache-time only). */
   private static final float[] ROT_P = new float[3];

   /** DesignBridge editor-matching Euler order (three.js 'XYZ': apply Z,
    * then Y, then X) around an explicit pivot, in degrees. */
   private static float[] rotatePoint(float px, float py, float pz,
                                      float ax, float ay, float az,
                                      float rx, float ry, float rz) {
      float x = px - ax, y = py - ay, z = pz - az;
      if (rz != 0.0F) {
         double ra = Math.toRadians(rz);
         float s = (float)Math.sin(ra), c = (float)Math.cos(ra);
         float nx = x * c - y * s;
         y = x * s + y * c;
         x = nx;
      }
      if (ry != 0.0F) {
         double ra = Math.toRadians(ry);
         float s = (float)Math.sin(ra), c = (float)Math.cos(ra);
         float nx = x * c + z * s;
         z = -x * s + z * c;
         x = nx;
      }
      if (rx != 0.0F) {
         double ra = Math.toRadians(rx);
         float s = (float)Math.sin(ra), c = (float)Math.cos(ra);
         float ny = y * c - z * s;
         z = y * s + z * c;
         y = ny;
      }
      ROT_P[0] = x + ax;
      ROT_P[1] = y + ay;
      ROT_P[2] = z + az;
      return ROT_P;
   }

   private static final float[] ROT_D = new float[3];

   /** same Euler chain for a direction vector (no pivot translation). */
   private static float[] rotateDir(float px, float py, float pz,
                                    float rx, float ry, float rz) {
      float x = px, y = py, z = pz;
      if (rz != 0.0F) {
         double ra = Math.toRadians(rz);
         float s = (float)Math.sin(ra), c = (float)Math.cos(ra);
         float nx = x * c - y * s;
         y = x * s + y * c;
         x = nx;
      }
      if (ry != 0.0F) {
         double ra = Math.toRadians(ry);
         float s = (float)Math.sin(ra), c = (float)Math.cos(ra);
         float nx = x * c + z * s;
         z = -x * s + z * c;
         x = nx;
      }
      if (rx != 0.0F) {
         double ra = Math.toRadians(rx);
         float s = (float)Math.sin(ra), c = (float)Math.cos(ra);
         float ny = y * c - z * s;
         z = y * s + z * c;
         y = ny;
      }
      ROT_D[0] = x;
      ROT_D[1] = y;
      ROT_D[2] = z;
      return ROT_D;
   }

   private static final float[] CUBE_RGB = new float[3];

   /** authored hex color of a cuboid (hexColor is stored sans '#'), or the
    * neutral fallback. Cache-time only. */
   private static float[] colorOf(DesignBridge.Cuboid c) {
      String hex = c.hexColor;
      if (hex != null && hex.length() == 6) {
         try {
            int rgb = Integer.parseInt(hex, 16);
            CUBE_RGB[0] = ((rgb >> 16) & 255) / 255.0F;
            CUBE_RGB[1] = ((rgb >> 8) & 255) / 255.0F;
            CUBE_RGB[2] = (rgb & 255) / 255.0F;
            return CUBE_RGB;
         } catch (NumberFormatException ignore) {
            // malformed authored color: neutral fallback, never a crash
         }
      }
      return FALLBACK_RGB;
   }

   /** grows the cached buffer on demand (cache-time only) and emits one
    * triangle (3 pos3+color4 vertices). */
   private static void emitFace(float ax, float ay, float az, float ar, float ag, float ab,
                                float bx, float by, float bz, float br, float bg, float bb,
                                float cx, float cy, float cz, float cr, float cg, float cb) {
      if (dollMesh.remaining() < 3 * STRIDE_BYTES) {
         int newCap = Math.max(dollMesh.capacity() * 2, dollMesh.capacity() + 3 * STRIDE_BYTES * 4096);
         ByteBuffer bigger = ByteBuffer.allocateDirect(newCap).order(ByteOrder.nativeOrder());
         dollMesh.flip();
         bigger.put(dollMesh);
         dollMesh = bigger;
      }
      dollMesh.putFloat(ax).putFloat(ay).putFloat(az).putFloat(ar).putFloat(ag).putFloat(ab).putFloat(1.0F);
      dollMesh.putFloat(bx).putFloat(by).putFloat(bz).putFloat(br).putFloat(bg).putFloat(bb).putFloat(1.0F);
      dollMesh.putFloat(cx).putFloat(cy).putFloat(cz).putFloat(cr).putFloat(cg).putFloat(cb).putFloat(1.0F);
      dollVerts += 3;
   }

   private PaperDollRenderer() {
   }
}
