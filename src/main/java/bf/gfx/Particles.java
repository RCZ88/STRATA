package bf.gfx;

import bf.game.Tools;
import bf.world.World;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.List;
import org.joml.Matrix4f;
import org.lwjgl.opengl.GL45C;

public final class Particles {
   private static final int MAX = 2048;
   private static final int FLOATS = 8;
   private final List<Particles.P> live = new ArrayList<>();
   private final Atlas atlas;
   private int vao;
   private int vbo;
   private final ByteBuffer buf = ByteBuffer.allocateDirect(65536).order(ByteOrder.nativeOrder());
   private int count;

   public Particles(Atlas var1) {
      this.atlas = var1;
   }

   public void init() {
      this.vao = GL45C.glGenVertexArrays();
      this.vbo = GL45C.glGenBuffers();
      GL45C.glBindVertexArray(this.vao);
      GL45C.glBindBuffer(34962, this.vbo);
      GL45C.glBufferData(34962, 65536L, 35040);
      GL45C.glEnableVertexAttribArray(0);
      GL45C.glVertexAttribPointer(0, 3, 5126, false, 32, 0L);
      GL45C.glEnableVertexAttribArray(1);
      GL45C.glVertexAttribPointer(1, 3, 5126, false, 32, 12L);
      GL45C.glEnableVertexAttribArray(2);
      GL45C.glVertexAttribPointer(2, 1, 5126, false, 32, 24L);
      GL45C.glBindBuffer(34962, 0);
      GL45C.glBindVertexArray(0);
   }

   private float[] tileColor(int var1) {
      int var2;
      if (Tools.isTool(var1)) {
         Tools.Def var3 = Tools.def(var1);
         var2 = var3 != null ? var3.layer : -1;
      } else if (var1 >= 1000) {
         // W2 FIX (the FSM-sweep connect bug, found by the attack_connect
         // capture): ITEM ids (weapons, materials) are NOT block ids - the
         // old else routed them into Atlas.sideLayer -> BlockRegistry.def,
         // which threw IndexOutOfBounds (item 1112 vs a 242-entry block
         // registry) and ABORTED applyMeleeHit mid-hit: damage landed but
         // hit-stop, combo toast, crit audio and durability never ran, with
         // only a frame-crash line in the log. Dormant in 1.0 (no release
         // weapon carries a melee family) - the probe scene woke it. Items
         // now route through their icon layer, the same resolution
         // HandRenderer/appendHeldItemCube use.
         bf.game.ItemRegistry.ItemDef var3i = bf.game.ItemRegistry.get().def(var1);
         var2 = var3i != null ? var3i.layer : -1;
      } else {
         var2 = Atlas.sideLayer(var1);
      }

      if (var2 < 0) {
         return new float[]{0.6F, 0.6F, 0.6F};
      } else {
         int var4 = this.atlas.avgColor(var2);
         return new float[]{(float)(var4 >> 16 & 0xFF) / 255.0F, (float)(var4 >> 8 & 0xFF) / 255.0F, (float)(var4 & 0xFF) / 255.0F};
      }
   }

   public void burst(World var1, int var2, int var3, int var4, int var5, int var6) {
      float[] var7 = this.tileColor(var5);

      for (int var8 = 0; var8 < var6 && this.live.size() < 2048; var8++) {
         Particles.P var9 = new Particles.P();
         var9.x = (double)var2 + 0.15 + Math.random() * 0.7;
         var9.y = (double)var3 + 0.15 + Math.random() * 0.7;
         var9.z = (double)var4 + 0.15 + Math.random() * 0.7;
         var9.vx = (Math.random() - 0.5) * 0.14;
         var9.vy = 0.06 + Math.random() * 0.12;
         var9.vz = (Math.random() - 0.5) * 0.14;
         float var10 = 0.85F + (float)Math.random() * 0.3F;
         var9.r = var7[0] * var10;
         var9.g = var7[1] * var10;
         var9.b = var7[2] * var10;
         var9.size = 2.2F + (float)Math.random() * 2.4F;
         var9.maxLife = 0.7 + Math.random() * 0.5;
         var9.life = var9.maxLife;
         this.live.add(var9);
      }
   }

   /** R27 (KING TIDE §1.3 - the linger beat): directional voxel chips.
   *  The linger must encode DIRECTION + MATERIAL or be cut (the spec's own
   *  ruling) - this emitter launches material-coloured chips AWAY FROM THE
   *  IMPACT NORMAL (weight 0.70 along the normal + 0.30 isotropic jitter,
   *  the same split the camera trauma translation bias uses), and heavy
   *  connects give them a BOUNCING floor contact (restitution 0.42, one or
   *  two visible hops) so a heavy read lingers >= 600 ms with readable
   *  motion instead of a static dust cloud. */
   public void chips(World world, double x, double y, double z, int materialId,
                     double nx, double ny, double nz, int count, boolean heavy) {
      float[] col = this.tileColor(materialId);
      double dirW = heavy ? 0.70 : 0.60;
      double speed = heavy ? 2.6 : 1.6;
      for (int i = 0; i < count && this.live.size() < MAX; i++) {
         P p = new P();
         p.x = x + (Math.random() - 0.5) * 0.3;
         p.y = y + (Math.random() - 0.5) * 0.3;
         p.z = z + (Math.random() - 0.5) * 0.3;
         // isotropic unit jitter (rejection-free approx on a cube, normalised)
         double jx = Math.random() - 0.5, jy = Math.random() - 0.5, jz = Math.random() - 0.5;
         double jl = Math.sqrt(jx * jx + jy * jy + jz * jz) + 1e-9;
         jx /= jl; jy /= jl; jz /= jl;
         double sp = speed * (0.55 + Math.random() * 0.9);
         p.vx = (nx * dirW + jx * (1.0 - dirW)) * sp;
         p.vy = (ny * dirW + jy * (1.0 - dirW)) * sp + (heavy ? 1.1 : 0.45);
         p.vz = (nz * dirW + jz * (1.0 - dirW)) * sp;
         float shade = 0.85F + (float) Math.random() * 0.3F;
         p.r = col[0] * shade;
         p.g = col[1] * shade;
         p.b = col[2] * shade;
         p.size = (heavy ? 2.6F : 2.0F) + (float) Math.random() * 1.8F;
         p.maxLife = heavy ? 0.85 + Math.random() * 0.45 : 0.5 + Math.random() * 0.3;
         p.life = p.maxLife;
         p.bounce = heavy;
         this.live.add(p);
      }
   }

   public void dust(World var1, double var2, double var4, double var6, int var8) {
      float[] var9 = this.tileColor(var8 > 0 ? var8 : 2);

      for (int var10 = 0; var10 < 2 && this.live.size() < 2048; var10++) {
         Particles.P var11 = new Particles.P();
         var11.x = var2 + (Math.random() - 0.5) * 0.7;
         var11.y = var4 + 0.03;
         var11.z = var6 + (Math.random() - 0.5) * 0.7;
         var11.vx = (Math.random() - 0.5) * 0.02;
         var11.vy = 0.02 + Math.random() * 0.03;
         var11.vz = (Math.random() - 0.5) * 0.02;
         var11.r = var9[0];
         var11.g = var9[1];
         var11.b = var9[2];
         var11.size = 1.6F + (float)Math.random() * 1.4F;
         var11.maxLife = 0.45 + Math.random() * 0.25;
         var11.life = var11.maxLife;
         this.live.add(var11);
      }
   }

   public void splash(World var1, double var2, double var4, double var6, int var8) {
      for (int var9 = 0; var9 < var8 && this.live.size() < 2048; var9++) {
         Particles.P var10 = new Particles.P();
         var10.x = var2 + (Math.random() - 0.5) * 0.8;
         var10.y = var4 + 0.05;
         var10.z = var6 + (Math.random() - 0.5) * 0.8;
         var10.vx = (Math.random() - 0.5) * 0.08;
         var10.vy = 0.1 + Math.random() * 0.14;
         var10.vz = (Math.random() - 0.5) * 0.08;
         var10.r = 0.45F;
         var10.g = 0.62F;
         var10.b = 0.85F;
         var10.size = 1.6F + (float)Math.random() * 1.2F;
         var10.maxLife = 0.5 + Math.random() * 0.3;
         var10.life = var10.maxLife;
         this.live.add(var10);
      }
   }

   public void update(World var1, float var2) {
      for (int var3 = this.live.size() - 1; var3 >= 0; var3--) {
         Particles.P var4 = this.live.get(var3);
         var4.life -= (double)var2;
         if (var4.life <= 0.0) {
            this.live.remove(var3);
         } else {
            var4.vy -= 0.35 * (double)var2;
            double var5 = var4.x + var4.vx * (double)var2;
            double var7 = var4.y + var4.vy * (double)var2;
            double var9 = var4.z + var4.vz * (double)var2;
            if (var1.isSolidAt((int)Math.floor(var5), (int)Math.floor(var4.y), (int)Math.floor(var4.z))) {
               var4.vx = 0.0;
               var5 = var4.x;
            }

            if (var1.isSolidAt((int)Math.floor(var4.x), (int)Math.floor(var7), (int)Math.floor(var4.z))) {
               if (var4.bounce && var4.vy < -0.35) {
                  // R27 §1.3: a heavy-connect chip HOPS off the floor
                  // (restitution 0.42) - the bouncing directional debris the
                  // spec's linger beat requires; non-bounce keeps the rest.
                  var4.vy = -var4.vy * 0.42;
                  var4.vx *= 0.72;
                  var4.vz *= 0.72;
                  var7 = var4.y; // park on the surface this tick, fly next
               } else {
                  var4.vy = 0.0;
                  var4.vx *= 0.6;
                  var4.vz *= 0.6;
                  var7 = var4.y;
               }
            }

            if (var1.isSolidAt((int)Math.floor(var4.x), (int)Math.floor(var4.y), (int)Math.floor(var9))) {
               var4.vz = 0.0;
               var9 = var4.z;
            }

            var4.x = var5;
            var4.y = var7;
            var4.z = var9;
         }
      }
   }

   public void render(Matrix4f var1, float var2, float var3, double var4, double var6, double var8) {
      this.count = Math.min(this.live.size(), 2048);
      if (this.count != 0) {
         this.buf.clear();

         for (int var10 = 0; var10 < this.count; var10++) {
            Particles.P var11 = this.live.get(var10);
            this.buf.putFloat((float)var11.x).putFloat((float)var11.y).putFloat((float)var11.z);
            this.buf.putFloat(var11.r).putFloat(var11.g).putFloat(var11.b);
            this.buf.putFloat(var11.size).putFloat((float)(var11.life / var11.maxLife));
         }

         this.buf.flip();
         GL45C.glBindVertexArray(this.vao);
         GL45C.glBindBuffer(34962, this.vbo);
         GL45C.glBufferSubData(34962, 0L, this.buf);
         GL45C.glDepthMask(false);
         GL45C.glEnable(3042);
         GL45C.glBlendFunc(770, 771);
         GL45C.glDrawArrays(0, 0, this.count);
         bf.debug.Observe.countDraw();
         GL45C.glDisable(3042);
         GL45C.glDepthMask(true);
         GL45C.glBindBuffer(34962, 0);
         GL45C.glBindVertexArray(0);
      }
   }

   public int live() {
      return this.live.size();
   }

   /** R20.2 (strata.vfx.v2): the NATURE FX spawner - the only additive entry
    * point the v2 runtime uses. Identical particle record to the v1 spawners
    * (position/velocity/color/size/life), so the v1 draw path, budget caps
    * (2048) and look are untouched; v2 owns rates, palettes, envelopes. */
   public void spawnNature(double var1, double var3, double var5, double var7, double var9, double var11, float var13, float var14, float var15, float var16, double var17) {
      if (this.live.size() < 2048) {
         Particles.P var19 = new Particles.P();
         var19.x = var1;
         var19.y = var3;
         var19.z = var5;
         var19.vx = var7;
         var19.vy = var9;
         var19.vz = var11;
         var19.r = var13;
         var19.g = var14;
         var19.b = var15;
         var19.size = var16;
         var19.maxLife = var17;
         var19.life = var17;
         this.live.add(var19);
      }
   }

   public void shutdown() {
      if (this.vbo != 0) {
         GL45C.glDeleteBuffers(this.vbo);
      }

      if (this.vao != 0) {
         GL45C.glDeleteVertexArrays(this.vao);
      }
   }

   private static final class P {
      double x;
      double y;
      double z;
      double vx;
      double vy;
      double vz;
      float r;
      float g;
      float b;
      float size;
      double life;
      double maxLife;
      /** R27 §1.3: heavy-connect chips bounce off the floor (see update()). */
      boolean bounce;
   }
}
