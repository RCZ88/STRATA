package bf.gfx;

import bf.debug.PerfTrace;
import bf.debug.StallWatchdog;
import bf.entity.Mob;
import bf.entity.MobManager;
import bf.entity.Player;
import bf.game.Barks;
import bf.game.BlockRegistry;
import bf.game.Blocks;
import bf.game.Combat;
import bf.game.Enhancement;
import bf.game.GameState;
import bf.game.ItemRegistry;
import bf.game.ItemStack;
import bf.game.Journal;
import bf.game.Keybinds;
import bf.game.Quests;
import bf.game.Tools;
import bf.game.WeaponMk;
import bf.phys.Raycast;
import bf.ui.Console;
import bf.util.Bearing;
import bf.world.Chunk;
import bf.world.ElectricalSystem;
import bf.world.World;
import bf.world.WorldGen;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import org.joml.Matrix4f;
import org.lwjgl.glfw.GLFW;
import org.lwjgl.opengl.GL45C;

public final class Hud {
   public boolean showControls = false;
   public boolean trackerCollapsed = false;
   /** R2/T3 (A4): the stamina-refusal flash (Main bumps it on every verb
    * refusal; the render pass consumes it ~45 frames - the visible
    * exhaustion tick). */
   public int staminaRefusalTicks;
   public String stratumBadge = "";
   public StallWatchdog watchdog;
   public final ProfilerOverlay profiler = new ProfilerOverlay();
   /** R14B (P0.6): the visible save-status chip text, set by Main each frame
    *  ("" hides it). Drawn top-right, clear of the F3 corner and the graphs. */
   public String saveStatus = "";
   public final Ui2D ui;
   // R34 MONOLITH RIG v6.0 (upload stitch_strata_main_menu_interface):
   // the combat HUD palette - HP oxide crimson, stamina brushed brass,
   // suit/poise abyssal cyan (cyan = live current, the strict reservation),
   // boss crimson with the ceramic white damage trail, basalt panel,
   // ceramic ink, muted meta. (Hex spells live in the v6 token source +
   // ElementLUT only - the W-E single-source law.)
   private static final float[] PANEL_BG = new float[]{0.067F, 0.078F, 0.094F};
   private static final float PANEL_A = 0.72F;
   private static final float[] AMBER = new float[]{0.831F, 0.651F, 0.337F};
   private static final float[] CYAN = new float[]{0.11F, 0.91F, 1.0F};
   private static final float[] RED = new float[]{0.851F, 0.282F, 0.231F};
   private static final float[] WHITE = new float[]{1.0F, 1.0F, 1.0F};
   private static final float[] NEUTRAL = new float[]{0.604F, 0.631F, 0.659F};
   private static final float[] BAR_LIGHT = new float[]{0.918F, 0.902F, 0.875F};
   private static final float[] HEALTH = new float[]{0.851F, 0.282F, 0.231F};
   private static final float[] STAMINA = new float[]{0.831F, 0.651F, 0.337F};
   private static final float[] ARMOR = new float[]{0.11F, 0.91F, 1.0F};
   private static final float[] BOSS = new float[]{0.851F, 0.282F, 0.231F};
   private final Renderer rendererRef;
   /** R19 W3: the A7 water-HUD ring consumer - rasterizes the zero-alloc
    *  command ring Main's HUD lane builds each frame (see render, just
    *  before the final ui.end()). */
   private final bf.ui.a7.HudRingUi2D a7Ring = bf.ui.a7.HudRingUi2D.INSTANCE;
   private static final String[] LETTERS = new String[]{
      ".XXX.|X...X|X...X|XXXXX|X...X|X...X|X...X",
      "XXXX.|X...X|X...X|XXXX.|X...X|X...X|XXXX.",
      ".XXXX|X....|X....|X....|X....|X....|.XXXX",
      "XXXX.|X...X|X...X|X...X|X...X|X...X|XXXX.",
      "XXXXX|X....|X....|XXXX.|X....|X....|XXXXX",
      "XXXXX|X....|X....|XXXX.|X....|X....|X....",
      ".XXXX|X....|X....|X..XX|X...X|X...X|.XXXX",
      "X...X|X...X|X...X|XXXXX|X...X|X...X|X...X",
      "XXXXX|..X..|..X..|..X..|..X..|..X..|XXXXX",
      "..XXX|...X.|...X.|...X.|...X.|X..X.|.XX..",
      "X...X|X..X.|X.X..|XX...|X.X..|X..X.|X...X",
      "X....|X....|X....|X....|X....|X....|XXXXX",
      "X...X|XX.XX|X.X.X|X.X.X|X...X|X...X|X...X",
      "X...X|XX..X|X.X.X|X..XX|X...X|X...X|X...X",
      ".XXX.|X...X|X...X|X...X|X...X|X...X|.XXX.",
      "XXXX.|X...X|X...X|XXXX.|X....|X....|X....",
      ".XXX.|X...X|X...X|X...X|X.X.X|X..X.|.XX.X",
      "XXXX.|X...X|X...X|XXXX.|X.X..|X..X.|X...X",
      ".XXXX|X....|X....|.XXX.|....X|....X|XXXX.",
      "XXXXX|..X..|..X..|..X..|..X..|..X..|..X..",
      "X...X|X...X|X...X|X...X|X...X|X...X|.XXX.",
      "X...X|X...X|X...X|X...X|X...X|.X.X.|..X..",
      "X...X|X...X|X...X|X.X.X|X.X.X|XX.XX|X...X",
      "X...X|X...X|.X.X.|..X..|.X.X.|X...X|X...X",
      "X...X|X...X|.X.X.|..X..|..X..|..X..|..X..",
      "XXXXX|....X|...X.|..X..|.X...|X....|XXXXX",
      ".XXX.|X...X|X..XX|X.X.X|XX..X|X...X|.XXX.",
      "..X..|.XX..|..X..|..X..|..X..|..X..|XXXXX",
      ".XXX.|X...X|....X|...X.|..X..|.X...|XXXXX",
      "XXXX.|....X|....X|.XXX.|....X|....X|XXXX.",
      "...X.|..XX.|.X.X.|X..X.|XXXXX|...X.|...X.",
      "XXXXX|X....|X....|XXXX.|....X|....X|XXXX.",
      ".XXX.|X....|X....|XXXX.|X...X|X...X|.XXX.",
      "XXXXX|....X|...X.|..X..|..X..|..X..|..X..",
      ".XXX.|X...X|X...X|.XXX.|X...X|X...X|.XXX.",
      ".XXX.|X...X|X...X|.XXXX|....X|....X|.XXX.",
      ".....|.....|.....|.....|.....|.....|.....",
      ".....|.....|.....|.....|.....|.XX..|.XX..",
      ".....|.....|.....|.....|.XX..|.X...|X....",
      ".....|.XX..|.XX..|.....|.XX..|.XX..|.....",
      "..X..|..X..|..X..|..X..|..X..|.....|..X..",
      ".XXX.|X...X|....X|..XX.|..X..|.....|..X..",
      ".....|..X..|..X..|XXXXX|..X..|..X..|.....",
      ".....|.....|.....|XXXXX|.....|.....|.....",
      "....X|...X.|..X..|..X..|.X...|X....|.....",
      "XX..X|XX..X|...X.|..X..|.X...|X..XX|X..XX",
      "..X..|..X..|.....|.....|.....|.....|.....",
      "...X.|..X..|..X..|..X..|..X..|..X..|...X.",
      ".X...|..X..|..X..|..X..|..X..|..X..|.X...",
      "..XX.|..X..|..X..|..X..|..X..|..X..|..XX.",
      ".XX..|..X..|..X..|..X..|..X..|..X..|.XX..",
      "...X.|..X..|.X...|X....|.X...|..X..|...X.",
      ".X...|..X..|...X.|....X|...X.|..X..|.X...",
      ".....|.....|XXXXX|.....|XXXXX|.....|.....",
      "..X..|..X..|..X..|..X..|..X..|..X..|..X..",
      ".X.X.|.X.X.|.....|.....|.....|.....|.....",
      ".X.X.|XXXXX|.X.X.|.X.X.|XXXXX|.X.X.|.....",
      ".....|X.X.X|.XXX.|XXXXX|.XXX.|X.X.X|.....",
      ".XXX.|X...X|X.XXX|X.X.X|X.XX.|X....|.XXXX",
      ".....|.....|.....|.....|.....|.....|XXXXX",
      "..X..|.X.X.|X...X|.....|.....|.....|....."
   };
   private int fontTex;
   private final int[] cells = new int[128];
   private float dispHealth = 20.0F;
   private float trailHealth = 20.0F;
   private double trailAt = -10.0;
   private double lastFrameT = -1.0;
   private double fullSince = -1.0;
   private double combatSince = -1.0;
   private int lastSlot = -1;
   private double slotChangedAt = -10.0;
   public String gridTelemetry = "";
   public String machineStatus = "";
   /** v5.7: reusable machine-GUI bind struct (zero alloc per frame). */
   private final bf.ui.MachineScreenLayout.MachineBinds machineBinds = new bf.ui.MachineScreenLayout.MachineBinds();
   public String machineAimName = "";
   /** STRATA 1.0 DEBUG-LABEL LAW: hover names for every JSON-model thing. */
   public String aimModelName = "";
   public String aimEntityName = "";
   public static final double BOSS_HUD_RANGE = 96.0;
   private boolean managerAsync = true;
   private int dropsLive;
   private int lastTris;
   private int lastChunks;
   private Renderer rtRef;
   /** STRATA 1.0 F3: reused PerfTrace snapshot scratch (last frame only,
   * zero-alloc per draw). */
   private final ArrayList<PerfTrace.Stats> f3Trace = new ArrayList<>(4);
   // STRATA 1.0 F3: the entity census lives on the (private, Main-wired)
   // MobManager instance - Hud has no injected bridge and Main is frozen, so
   // the one static field is resolved reflectively ONCE per JVM (GcMonitor
   // already uses this idiom for the GC notification beans). Headless runs
   // resolve null and the overlay falls back to the passed-in live count.
   private static java.lang.reflect.Field F3_MOBS_FIELD;
   private static boolean F3_MOBS_TRIED;

   public Hud(Renderer var1) {
      this.ui = new Ui2D(new Shader("hud"));
      this.ui.setAtlas(var1.atlas.albedoTexture());
      this.rendererRef = var1;
   }

   /** ROUND 10: the live DesignBridge of the running renderer, so UI panels
    * (the inventory paper doll) resolve models through the SAME loaded set
    * the world renders with - no second bridge instance. */
   public DesignBridge designBridge() {
      return this.rendererRef != null ? this.rendererRef.designBridge : null;
   }

   public void init() {
      this.buildFont();
      this.ui.setFont(this.fontTex, this.cells);
      this.ui.setAtlas(this.rendererRef.atlas.albedoTexture());
   }

   private void buildFont() {
      this.fontTex = buildFont(this.cells);
   }

   public static int buildFont(int[] var0) {
      Arrays.fill(var0, 0);
      ByteBuffer var1 = ByteBuffer.allocateDirect(3072).order(ByteOrder.nativeOrder());

      for (int var2 = 0; var2 < 3072; var2++) {
         var1.put((byte)0);
      }

      for (int var11 = 0; var11 < LETTERS.length && var11 < 96; var11++) {
         int var3 = var11 % 16;
         int var4 = var11 / 16;
         int var5 = var3 * 6;
         int var6 = var4 * 8;
         String[] var7 = LETTERS[var11].split("\\|");

         for (int var8 = 0; var8 < 7 && var8 < var7.length; var8++) {
            String var9 = var7[var8];

            for (int var10 = 0; var10 < 5; var10++) {
               if (var9.charAt(var10) == 'X') {
                  var1.put((var6 + var8) * 96 + var5 + var10, (byte)-1);
               }
            }
         }

         int var13;
         if (var11 < 26) {
            var13 = 65 + var11;
         } else if (var11 < 36) {
            var13 = 48 + (var11 - 26);
         } else if (var11 == 36) {
            var13 = 32;
         } else if (var11 == 37) {
            var13 = 46;
         } else if (var11 == 38) {
            var13 = 44;
         } else if (var11 == 39) {
            var13 = 58;
         } else if (var11 == 40) {
            var13 = 33;
         } else if (var11 == 41) {
            var13 = 63;
         } else if (var11 == 42) {
            var13 = 43;
         } else if (var11 == 43) {
            var13 = 45;
         } else if (var11 == 44) {
            var13 = 47;
         } else if (var11 == 45) {
            var13 = 37;
         } else if (var11 == 46) {
            var13 = 39;
         } else if (var11 == 47) {
            var13 = 40;
         } else if (var11 == 48) {
            var13 = 41;
         } else if (var11 == 49) {
            var13 = 91;
         } else if (var11 == 50) {
            var13 = 93;
         } else if (var11 == 51) {
            var13 = 60;
         } else if (var11 == 52) {
            var13 = 62;
         } else if (var11 == 53) {
            var13 = 61;
         } else if (var11 == 54) {
            var13 = 124;
         } else if (var11 == 55) {
            var13 = 34;
         } else if (var11 == 56) {
            var13 = 35;
         } else if (var11 == 57) {
            var13 = 42;
         } else if (var11 == 58) {
            var13 = 64;
         } else if (var11 == 59) {
            var13 = 95;
         } else {
            if (var11 != 60) {
               continue;
            }

            var13 = 94;
         }

         var0[var13] = var6 << 16 | var5;
      }

      var1.rewind();
      int var12 = GL45C.glGenTextures();
      GL45C.glBindTexture(3553, var12);
      GL45C.glTexImage2D(3553, 0, 33321, 96, 32, 0, 6403, 5121, var1);
      GL45C.glTexParameteri(3553, 10241, 9729);
      GL45C.glTexParameteri(3553, 10240, 9729);
      GL45C.glBindTexture(3553, 0);
      return var12;
   }

   public static int[] buildFontTexture() {
      int[] var0 = new int[128];
      int var1 = buildFont(var0);
      return new int[]{var1};
   }

   private void panelTac(float var1, float var2, float var3, float var4, float[] var5, float var6) {
      this.ui.rect(var1, var2, var3, var4, PANEL_BG[0], PANEL_BG[1], PANEL_BG[2], var6);
      this.ui.rect(var1, var2, var3, 1.0F, var5[0], var5[1], var5[2], 0.85F);
      this.ui.rect(var1, var2 + var4 - 1.0F, var3, 1.0F, var5[0] * 0.45F, var5[1] * 0.45F, var5[2] * 0.45F, 0.7F);
      this.ui.rect(var1, var2, 1.0F, var4, var5[0] * 0.7F, var5[1] * 0.7F, var5[2] * 0.7F, 0.6F);
      this.ui.rect(var1 + var3 - 1.0F, var2, 1.0F, var4, var5[0] * 0.7F, var5[1] * 0.7F, var5[2] * 0.7F, 0.6F);
   }

   private void statBar(float var1, float var2, float var3, float var4, float var5, float[] var6, float[] var7, float var8) {
      var5 = Math.clamp(var5, 0.0F, 1.0F);
      this.ui.rect(var1, var2, var3, var4, 0.05F, 0.07F, 0.11F, 0.85F * var8);
      this.ui.rect(var1 + 1.0F, var2 + 1.0F, (var3 - 2.0F) * var5, var4 - 2.0F, var6[0], var6[1], var6[2], var8);
      if (var5 > 0.01F && var5 < 1.0F) {
         this.ui
            .rect(
               var1 + 1.0F + (var3 - 2.0F) * var5 - 1.0F,
               var2 + 1.0F,
               1.0F,
               var4 - 2.0F,
               Math.min(1.0F, var6[0] + 0.35F),
               Math.min(1.0F, var6[1] + 0.35F),
               Math.min(1.0F, var6[2] + 0.35F),
               var8
            );
      }

      this.ui.rect(var1, var2, var3, 1.0F, var7[0], var7[1], var7[2], 0.55F * var8);
      this.ui.rect(var1, var2 + var4 - 1.0F, var3, 1.0F, var7[0], var7[1], var7[2], 0.55F * var8);
   }

   public void renderDamageNumbers(GameState var1, Matrix4f var2, int var3, int var4) {
      if (var1 != null && !var1.damageNumbers.isEmpty()) {
         float var5 = Math.max(1.6F, (float)var4 / 480.0F);
         this.ui.begin(var3, var4);
         var1.damageNumbers.render(this.ui, var2, var3, var4, var5);
         this.ui.end();
      }
   }

   /** STRATA 1.0: floating name tags. NPCs and narrative props always carry
    * their label; with the debug overlay on, every boxmodel mob and prop in
    * range is tagged (model key + spawn id) so artists can identify any
    * JSON-model spawn from a glance. */
   public void renderNameTags(
      GameState var1, Matrix4f var2, int var3, int var4, Player var5, java.util.List<Mob> var6, boolean var7, bf.entity.NpcManager var8, bf.world.PropPlacer var9
   ) {
      if (var5 == null) {
         return;
      }

      float var10 = Math.max(1.4F, (float)var4 / 620.0F);
      this.ui.begin(var3, var4);
      org.joml.Vector4f var11 = new org.joml.Vector4f();
      if (var6 != null) {
         for (Mob var13 : var6) {
            if (var13.dead || !(var13 instanceof bf.entity.BoxmodelMob var14)) {
               continue;
            }

            boolean var15 = var13 instanceof bf.entity.NpcEntity || var13 instanceof bf.world.PropPlacer.PropEntity;
            if (!var15 && !var7) {
               continue;
            }

            double var16 = var13.x - var5.x;
            double var18 = var13.z - var5.z;
            double var20 = var13.y - var5.y;
            double var22 = var16 * var16 + var18 * var18 + var20 * var20;
            double var24 = var15 ? 144.0 : 1024.0;
            if (var22 > var24) {
               continue;
            }

            String var26;
            int var27;
            if (var13 instanceof bf.entity.NpcEntity var28) {
               var26 = var28.displayName;
               var27 = 0xffe9b04d;
            } else if (var13 instanceof bf.world.PropPlacer.PropEntity var29) {
               var26 = var29.note != null && !var29.note.isEmpty() ? var29.propModel + " - " + var29.note : var29.propModel;
               var27 = 0xff9fc6c8;
            } else {
               String var30 = var14.modelKey();
               var26 = var13 instanceof bf.entity.StrataMob var31 ? var31.spawnId + " (" + var30 + ")" : var30;
               var27 = 0xffa4b8d4;
            }

            double var32 = var13 instanceof bf.entity.NpcEntity var33 ? 2.1 : 1.6;
            var11.set((float)var13.x, (float)(var13.y + var32), (float)var13.z, 1.0F).mul(var2);
            if (var11.w > 0.001F) {
               float var34 = (var11.x / var11.w * 0.5F + 0.5F) * (float)var3;
               float var35 = (1.0F - (var11.y / var11.w * 0.5F + 0.5F)) * (float)var4;
               float var36 = Math.max(0.35F, 1.0F - (float)(var22 / var24) * 0.75F);
               this.ui.textC(var34, var35, var26, (var27 >> 16 & 0xFF) / 255.0F, (var27 >> 8 & 0xFF) / 255.0F, (var27 & 0xFF) / 255.0F, var36, var10);
            }
         }
      }

      this.ui.end();
   }

   public static boolean bossHudGate(Player var0, Mob var1) {
      if (var0 != null && var1 != null && !var1.dead) {
         double var2 = var1.x - var0.x;
         double var4 = var1.y - var0.y;
         double var6 = var1.z - var0.z;
         double var8 = 96.0 * (double)var1.worldScale();
         return var2 * var2 + var4 * var4 + var6 * var6 <= var8 * var8;
      } else {
         return false;
      }
   }

   /** THE hotbar layout law, extracted from render for the responsive
    *  fixture proofs (handoff section 6): slot size scales with height
    *  (30px at the 540p reference) but the 9-slot bar (+16px trim) must
    *  fit 96% of the window WIDTH with a 16px slot floor, centered on X,
    *  8px above the bottom edge. Returns {slotSize, barWidth, x, y}. */
   public static float[] hotbarLayout(float viewW, float viewH) {
      float slot = 30.0F * Math.max(1.0F, viewH / 540.0F);
      float slotMax = (viewW * 0.96F - 28.0F) / 9.0F;
      if (slot > slotMax) {
         slot = Math.max(16.0F, slotMax);
      }
      float barW = slot * 9.0F + 16.0F;
      float x = viewW / 2.0F - barW / 2.0F;
      float y = viewH - slot - 8.0F;
      return new float[]{ slot, barW, x, y };
   }

   /** R21 HUD OVERLAP FIX - THE BOSS BAND LAW. Measured from the hotbar
    * panel it must never touch: the direction chip's panel bottom gets 6px
    * of clearance above the hotbar panel top (hotbarLayout().y - 6), the
    * health/poise banner sits 6px above the chip, and the banner's internal
    * geometry is unchanged (panel spans anchor-14 .. anchor+16).
    * Returns {bannerAnchorY, chipPanelTopY, bandTopY} where bandTopY is the
    * top of the whole reserved cluster (the form-lock warning and any other
    * transient banner stacks ABOVE it, never through it). */
   public static float[] bossBandLayout(float viewW, float viewH) {
      float[] hb = hotbarLayout(viewW, viewH);
      float hotbarPanelTop = hb[3] - 6.0F;            // panelTac(hotbar) top edge
      float chipPanelTop = hotbarPanelTop - 6.0F - 26.0F;
      float bannerAnchor = chipPanelTop - 6.0F - 16.0F;
      float bandTop = bannerAnchor - 14.0F;
      return new float[]{ bannerAnchor, chipPanelTop, bandTop };
   }

   public void render(
      int var1,
      int var2,
      Player var3,
      float var4,
      int var5,
      boolean var6,
      boolean var7,
      World var8,
      GameState var9,
      Journal var10,
      boolean var11,
      float var12,
      int var13,
      String var14,
      Quests var15,
      int var16,
      Mob var17
   ) {
      this.ui.begin(var1, var2);
      float var18 = Math.max(1.6F, (float)var2 / 480.0F);
      double var19 = GLFW.glfwGetTime();
      float var21 = this.lastFrameT < 0.0 ? 0.016F : (float)Math.min(0.1, var19 - this.lastFrameT);
      this.lastFrameT = var19;
      if (var3.hurtFlash > 0) {
         float var22 = Math.min(0.45F, (float)var3.hurtFlash / 14.0F * 0.45F);
         this.ui.rect(0.0F, 0.0F, (float)var1, (float)var2, 0.55F, 0.02F, 0.02F, var22);
      }

      if (var3.deathTick >= 0) {
         this.ui.rect(0.0F, 0.0F, (float)var1, (float)var2, 0.25F, 0.0F, 0.0F, 0.45F);
         this.ui.textC((float)var1 / 2.0F, (float)var2 / 2.0F - 20.0F, "YOU DIED", 1.0F, 0.15F, 0.1F, 1.0F, var18 * 2.4F);
         this.ui.textC((float)var1 / 2.0F, (float)var2 / 2.0F + 16.0F, var3.lastDamageCause.toUpperCase(), 1.0F, 0.8F, 0.75F, 0.9F, var18);
         this.ui.textC((float)var1 / 2.0F, (float)var2 / 2.0F + 16.0F + 12.0F * var18, "RESPAWNING...", 0.9F, 0.9F, 0.9F, 0.9F, var18);
         this.ui.end();
      } else {
         if (var7) {
            float var75 = (float)var1 / 2.0F;
            float var23 = (float)var2 / 2.0F;
            this.ui.rect(var75 - 8.0F * var18 * 0.5F, var23 - 0.5F, 8.0F * var18, 1.2F, 1.0F, 1.0F, 1.0F, 0.85F);
            this.ui.rect(var75 - 0.6F, var23 - 8.0F * var18 * 0.5F, 1.2F, 8.0F * var18, 1.0F, 1.0F, 1.0F, 0.85F);

            try {
               Raycast.Hit var24 = Raycast.cast(
                  var8,
                  var3.x,
                  var3.y + var3.eyeH(),
                  var3.z,
                  Math.sin((double)var3.yaw) * (double)((float)Math.cos((double)var3.pitch)),
                  -Math.sin((double)var3.pitch),
                  -Math.cos((double)var3.yaw) * (double)((float)Math.cos((double)var3.pitch)),
                  6.0
               );
               if (var24 != null) {
                  int var25 = var8.getBlock(var24.x(), var24.y(), var24.z());
                  if (var25 > 0 && var8.electrical != null && var8.electrical.isGridBlock(var25)) {
                     String var26 = Blocks.name(var25).toUpperCase() + "  -  CLICK TO OPERATE";
                     this.ui.textC(var75, var23 + 18.0F * var18, var26, Ui2D.VOLTAGE[0], Ui2D.VOLTAGE[1], Ui2D.VOLTAGE[2], 0.92F, var18 * 0.7F);
                  }

                  // v5.9.1 DEBUG HOVER TAG: every generated thing from a JSON
                  // model names itself at the crosshair (trees, litho, flora
                  // props, landmarks, macro sites) so spawn bugs are identifiable
                  // in the field. Plain blocks fall back to their block key.
                  if (var25 != 0) {
                     try {
                        String varProv = bf.world.gen.GenProvenance.tagAt(var8, var24.x(), var24.y(), var24.z());
                        if (varProv != null) {
                           String varTag = "[JSON] " + varProv.toUpperCase() + "  [" + var24.x() + "," + var24.y() + "," + var24.z() + "]";
                           this.ui.textC(var75, var23 + 30.0F * var18, varTag, CYAN[0], CYAN[1], CYAN[2], 0.9F, var18 * 0.62F);
                        }
                     } catch (Exception varProvEx) {
                     }
                  }
               }

               // v5.9.1 PROXIMITY DEBUG LINE: the nearest generated JSON-model
               // feature shows its name + distance even when not aimed at.
               try {
                  String varNear = bf.world.gen.GenProvenance.nearestFeature(var8, var3.x, var3.z, 28);
                  if (varNear != null) {
                     this.ui.textC(
                        var75, var23 + 42.0F * var18, "NEARBY: " + varNear.toUpperCase(), NEUTRAL[0], NEUTRAL[1], NEUTRAL[2], 0.72F, var18 * 0.55F
                     );
                  }
               } catch (Exception varNearEx) {
               }
            } catch (Exception var74) {
            }
         }

         float[] var76arr = hotbarLayout((float) var1, (float) var2);
         float var76 = var76arr[0];
         float var77 = var76arr[1];
         float var78 = var76arr[2];
         float var79 = var76arr[3];
         if (var9.slot != this.lastSlot) {
            this.lastSlot = var9.slot;
            this.slotChangedAt = var19;
         }

         this.panelTac(var78 - 6.0F, var79 - 6.0F, var77 + 12.0F, var76 + 12.0F, NEUTRAL, 0.72F);
         BlockRegistry var80 = BlockRegistry.get();

         for (int var27 = 0; var27 < 9; var27++) {
            float var28 = var78 + (float)var27 * (var76 + 2.0F);
            boolean var29 = var27 == var9.slot;
            if (var29) {
               this.ui.rect(var28 - 2.0F, var79 - 2.0F, var76 + 4.0F, var76 + 4.0F, WHITE[0], WHITE[1], WHITE[2], 0.9F);
            }

            this.ui.rect(var28, var79, var76, var76, 0.1F, 0.11F, 0.14F, 0.85F);
            ItemStack var30 = var9.inventory.get(var27);
            if (!var30.isEmpty()) {
               int var31 = var30.itemId;
               if (var31 >= 1000) {
                  ItemIcons.draw(
                     this.ui,
                     var28 + 3.0F,
                     var79 + 2.0F,
                     var76 - 6.0F,
                     var31,
                     -1,
                     -1,
                     Tools.def(var31) != null ? Tools.def(var31).layer : (ItemRegistry.get().def(var31) != null ? ItemRegistry.get().def(var31).layer : -1)
                  );
               } else if (var31 > 0) {
                  BlockRegistry.Def var32 = var80.def(var31);
                  ItemIcons.draw(this.ui, var28 + 3.0F, var79 + 2.0F, var76 - 6.0F, var31, var32.layerTop, var32.layerSide, -1);
               }

               if (var31 >= 1000 && var30.enhLevel > 0) {
                  this.ui
                     .textC(var28 + var76 - 8.0F, var79 + 4.0F, "+" + var30.enhLevel, Ui2D.VOLTAGE[0], Ui2D.VOLTAGE[1], Ui2D.VOLTAGE[2], 0.95F, var18 * 0.8F);
               }

               if (var30.count > 1) {
                  this.ui.textC(var28 + var76 - 8.0F, var79 + var76 - 9.0F, String.valueOf(var30.count), 1.0F, 1.0F, 1.0F, 0.95F, var18 * 0.8F);
               }

               if (var30.maxDurability > 0 && var30.durability < var30.maxDurability) {
                  float var88 = (float)var30.durability / (float)var30.maxDurability;
                  float var33 = (var76 - 6.0F) * var88;
                  float var34 = 1.0F - var88;
                  float var35 = 0.25F + var88 * 0.7F;
                  this.ui.rect(var28 + 3.0F, var79 + var76 - 4.0F, var76 - 6.0F, 2.0F, 0.1F, 0.1F, 0.1F, 0.9F);
                  this.ui.rect(var28 + 3.0F, var79 + var76 - 4.0F, var33, 2.0F, var34, var35, 0.1F, 0.95F);
               }
            }
         }

         float var81 = (float)Math.clamp(1.0 - (var19 - this.slotChangedAt - 0.9) / 0.7, 0.0, 1.0);
         if (var81 > 0.01F) {
            ItemStack var82 = var9.inventory.held(var9.slot);
            String var84 = var82.isEmpty() ? "EMPTY HAND" : ItemRegistry.get().name(var82.itemId);
            this.ui.textC((float)var1 / 2.0F, var79 - 14.0F * var18, var84, 1.0F, 1.0F, 0.92F, 0.95F * var81, var18);
         }

         float var83 = 168.0F * Math.max(1.0F, (float)var2 / 620.0F);
         float var85 = 10.0F;
         float var86 = 106.0F * Math.max(1.0F, (float)var2 / 620.0F);
         float var87 = (float)var2 - var76 - 18.0F - var86;
         float var89 = (float)var3.health;
         this.dispHealth = this.dispHealth + (var89 - this.dispHealth) * Math.min(1.0F, var21 * 12.0F);
         if (var89 < this.trailHealth) {
            if (var19 - this.trailAt > 0.35) {
               this.trailHealth = this.trailHealth + (var89 - this.trailHealth) * Math.min(1.0F, var21 * 5.0F);
            }
         } else {
            this.trailHealth = var89;
         }

         if (var89 < this.trailHealth && var89 < this.dispHealth && this.trailAt < var19 - 0.9) {
            this.trailAt = var19;
         }

         if (var9.fx.damage > 0.02F) {
            this.combatSince = var19;
         }

         boolean var90 = var3.stamina >= 99.5F && var3.poise >= 99.5F;
         if (var90) {
            if (this.fullSince < 0.0) {
               this.fullSince = var19;
            }
         } else {
            this.fullSince = -1.0;
         }

         float var91 = 1.0F;
         if (var90 && this.fullSince > 0.0 && var19 - this.fullSince > 4.0) {
            var91 = Math.max(0.3F, 1.0F - (float)((var19 - this.fullSince - 4.0) / 1.2));
         }

         float[] var92 = (double)var89 < 6.0 ? RED : HEALTH;
         this.panelTac(var85, var87, var83, var86, NEUTRAL, 0.72F);
         float var36 = var83 - 20.0F;
         float var37 = var85 + 10.0F;
         float var38 = var87 + 8.0F;
         float var39 = Math.max(6.0F, 7.0F * Math.max(1.0F, (float)var2 / 720.0F));
         this.statBar(var37, var38, var36, var39, this.trailHealth / 20.0F, BAR_LIGHT, NEUTRAL, 1.0F);
         this.statBar(var37, var38, var36, var39, this.dispHealth / 20.0F, (double)var89 < 6.0 ? RED : HEALTH, NEUTRAL, 1.0F);
         this.ui.text(var37 + 2.0F, var38 + var39 + 2.0F, "VITALS", 0.55F, 0.62F, 0.75F, 0.9F, var18 * 0.62F);
         this.ui.text(var37 + var36 - 34.0F, var38 + var39 + 2.0F, var89 + "/20", 1.0F, 0.9F, 0.9F, 0.95F, var18 * 0.62F);
         var38 += var39 + 11.0F * var18 * 0.62F + 4.0F;
         // R2/T3 (A4): the EXHAUSTION state - the bar goes urgent while a
         // refusal flash is live or stamina is fully spent, and the label
         // says so (a visible state, never a silent refusal).
         if (this.staminaRefusalTicks > 0) {
            this.staminaRefusalTicks--;
         }

         boolean r2Exhausted = this.staminaRefusalTicks > 0 || var3.exhausted();
         this.statBar(var37, var38, var36, var39, var3.stamina / 100.0F, r2Exhausted ? RED : STAMINA, NEUTRAL, var91);
         this.ui.text(var37 + 2.0F, var38 + var39 + 2.0F, r2Exhausted ? "EXHAUSTED" : "STAMINA", r2Exhausted ? 1.0F : 0.55F, r2Exhausted ? 0.55F : 0.62F, r2Exhausted ? 0.15F : 0.75F, 0.9F * var91, var18 * 0.62F);
         var38 += var39 + 11.0F * var18 * 0.62F + 4.0F;
         this.statBar(var37, var38, var36, var39, var3.poise / 100.0F, ARMOR, NEUTRAL, var91);
         this.ui.text(var37 + 2.0F, var38 + var39 + 2.0F, "POISE", 0.55F, 0.62F, 0.75F, 0.9F * var91, var18 * 0.62F);
         if (var3.staggered()) {
            this.ui.text(var37 + var36 - 60.0F, var38 + var39 + 2.0F, "STAGGERED", 1.0F, 0.55F, 0.15F, 0.95F, var18 * 0.62F);
         }

         var38 += var39 + 11.0F * var18 * 0.62F + 4.0F;
         // R18 W5: the O2 BREATH bar — appears only while diving (submerged
         // or refilling), red under 30% so the surface decision reads.
         if (var3.headUnder() || var3.air < 200) {
            this.statBar(var37, var38, var36, var39, var3.air / 200.0F,
               var3.air < 60 ? RED : Ui2D.CYAN, NEUTRAL, 1.0F);
            this.ui.text(var37 + 2.0F, var38 + var39 + 2.0F, "O2 BREATH", 0.55F, 0.62F, 0.75F, 0.9F, var18 * 0.62F);
            if (var3.air <= 0) {
               this.ui.text(var37 + var36 - 66.0F, var38 + var39 + 2.0F, "DROWNING", 1.0F, 0.55F, 0.15F, 0.95F, var18 * 0.62F);
            }

            var38 += var39 + 11.0F * var18 * 0.62F + 4.0F;
         }
         this.statBar(var37, var38, var36, var39, var3.rig / Math.max(1.0F, var3.rigMax), Ui2D.CYAN, NEUTRAL, var91);
         this.ui.text(var37 + 2.0F, var38 + var39 + 2.0F, "RIG CHARGE", 0.55F, 0.62F, 0.75F, 0.9F * var91, var18 * 0.62F);
         if (var3.healChannelTicks > 0) {
            this.ui.text(var37 + var36 - 62.0F, var38 + var39 + 2.0F, "HEALING", 0.4F, 0.95F, 0.45F, 0.95F, var18 * 0.62F);
         }

         var38 += var39 + 11.0F * var18 * 0.62F + 4.0F;

         for (int var40 = 0; var40 < 3; var40++) {
            boolean var41 = var40 < var3.healCharges;
            this.ui.rect(var37 + (float)(var40 * 10), var38 + 1.0F, 7.0F, 7.0F, var41 ? 0.4F : 0.12F, var41 ? 0.95F : 0.12F, var41 ? 0.45F : 0.14F, 0.9F);
         }

         int var97 = (int)var37 + 36;
         if (var3.dimmedTicks > 0) {
            this.ui.text((float)var97, var38, "DIMMED", 0.75F, 0.45F, 0.95F, 0.95F, var18 * 0.62F);
            var97 += 44;
         }

         if (var3.blocking) {
            this.ui.text((float)var97, var38, "GUARD", 0.9F, 0.9F, 0.95F, 0.95F, var18 * 0.62F);
            var97 += 42;
         }

         if (var3.capacitorId > 0) {
            ItemRegistry.Capacitor var98 = ItemRegistry.capacitor(var3.capacitorId);
            if (var98 != null) {
               float[] var42 = Combat.color(var98.element);
               this.ui.text((float)var97, var38, var98.element.toString(), var42[0], var42[1], var42[2], 0.95F, var18 * 0.62F);
               var97 += 52;
            }
         }

         if (var3.relicId > 0 && var3.relicArcCharges > 0) {
            this.ui.text((float)var97, var38, "ARC x" + var3.relicArcCharges, Ui2D.CYAN[0], Ui2D.CYAN[1], Ui2D.CYAN[2], 0.95F, var18 * 0.62F);
         }

         float var99 = 1.0F - Math.clamp(var9.fx.gloom, 0.0F, 1.0F);
         float var100 = var87 + var86 - var39 - 6.0F;
         this.statBar(var37, var100, var36, 4.0F, var99, BAR_LIGHT, NEUTRAL, 0.9F);
         this.ui.text(var37 + 2.0F, var100 - 9.0F * var18 * 0.6F, "SUIT LUX / GLOOM", 0.5F, 0.58F, 0.72F, 0.85F, var18 * 0.55F);
         this.drawCompass(var1, var2, var18, var8, var3, var17);
         if (var9.visorMode != 0) {
            float var43 = 10.0F * Math.max(1.0F, (float)var2 / 720.0F);
            float var44 = 22.0F * Math.max(1.0F, (float)var2 / 720.0F);
            float var45 = 0.3F + 0.1F * (float)Math.sin(var19 * 2.2);
            float[][] var46 = new float[][]{
               {var43, var43},
               {(float)var1 - var43 - 4.0F, var43},
               {var43, (float)var2 - var43 - 4.0F},
               {(float)var1 - var43 - 4.0F, (float)var2 - var43 - 4.0F}
            };

            for (float[] var50 : var46) {
               this.ui.rect(var50[0], var50[1], var44, 1.0F, 1.0F, 1.0F, 1.0F, var45);
               this.ui.rect(var50[0], var50[1], 1.0F, var44, 1.0F, 1.0F, 1.0F, var45);
            }
         }

         this.drawMachineStatusIcon(var1, var2, this.machineStatus, var18);
         if (var15 != null) {
            String var101 = (this.trackerCollapsed ? "QUEST (J): " : "QUEST: ") + var15.title();
            String var105 = var15.goal() + "   " + var15.progress();
            float var115 = (float)(Math.max(this.ui.textWidth(var101, var18), this.trackerCollapsed ? 0 : this.ui.textWidth(var105, var18)) + 20);
            float var124 = this.trackerCollapsed ? 18.0F : 40.0F;
            this.panelTac((float)var1 - var115 - 10.0F, 40.0F, var115, var124, NEUTRAL, 0.72F);
            this.ui.text((float)var1 - var115, 46.0F, var101, 1.0F, 1.0F, 1.0F, 1.0F, var18);
            if (!this.trackerCollapsed) {
               this.ui.text((float)var1 - var115, 46.0F + 11.0F * var18, var105, 0.85F, 0.92F, 1.0F, 0.9F, var18);
            }
         }

         if (!this.stratumBadge.isEmpty()) {
            float var102 = (float)(this.ui.textWidth(this.stratumBadge, var18 * 0.78F) + 14);
            this.panelTac((float)var1 - var102 - 10.0F, 22.0F, var102, 16.0F, NEUTRAL, 0.62F);
            this.ui.textC((float)var1 - var102 / 2.0F - 10.0F, 26.0F, this.stratumBadge, 0.72F, 0.92F, 0.78F, 0.92F, var18 * 0.78F);
         }

         if (var9.heldShapeForm != 0) {
            String[] var103 = new String[]{
               "HALF SLAB", "QUARTER PLATE", "STAIR", "SLOPE 45", "SLOPE CORNER", "CHAMFER", "COLUMN", "GIRDER", "CORBEL ARCH", "CHANNEL", "TRIM EDGE"
            };
            String[] var106 = new String[var103.length + 1];
            var106[0] = "CUBE";
            System.arraycopy(var103, 0, var106, 1, var103.length);
            String[] var116 = new String[]{"CUBE", "SLAB", "PLATE", "STAIR", "SLOPE", "CORNER", "CHAM", "COL", "GIRDER", "ARCH", "CHAN", "TRIM"};
            float var125 = 34.0F * var18 * 0.72F + 6.0F;
            float var134 = (float)var116.length * var125 + 8.0F;
            float var140 = var79 - 34.0F * Math.max(1.0F, (float)var2 / 540.0F);
            float var145 = (float)var1 / 2.0F - var134 / 2.0F;
            this.panelTac(var145, var140, var134, 15.0F, NEUTRAL, 0.648F);

            for (int var150 = 0; var150 < var116.length; var150++) {
               boolean var51 = var150 == var9.heldShapeForm;
               float var52 = var145 + 4.0F + (float)var150 * var125 + var125 / 2.0F - 3.0F;
               this.ui
                  .textC(
                     var52,
                     var140 + 4.0F,
                     var116[var150],
                     var51 ? 0.31F : 0.62F,
                     var51 ? 0.92F : 0.62F,
                     var51 ? 0.98F : 0.55F,
                     var51 ? 0.95F : 0.7F,
                     var18 * 0.62F
                  );
            }

            String var151 = "FORM: "
               + var103[Math.max(0, var9.heldShapeForm - 1)]
               + "  ·  ORIENT "
               + var9.heldShapeOrient
               + String.format("  ·  HEIGHT +%.2f", (double)var9.heldHeightSteps * 0.25)
               + "  ·  V CYCLES · R ROTATES · Y/T HEIGHT · X/ESC EXIT";
            float var157 = (float)(this.ui.textWidth(var151, var18 * 0.72F) + 16);
            float var161 = (float)var1 / 2.0F - var157 / 2.0F;
            float var53 = var140 - 16.0F * Math.max(1.0F, (float)var2 / 540.0F);
            this.panelTac(var161, var53, var157, 14.0F, NEUTRAL, 0.648F);
            this.ui.textC((float)var1 / 2.0F, var53 + 3.0F, var151, 1.0F, 0.9F, 0.55F, 0.95F, var18 * 0.72F);
         }

         Barks.Line var104 = Barks.poll(var19);
         if (var104 != null) {
            String var107 = var104.radio ? "[RADIO] " : "";
            ArrayList var117 = new ArrayList();

            for (String var146 : (var107 + var104.speaker + ": " + var104.text).split(" ")) {
               String var152 = var117.isEmpty() ? var146 : (String)var117.get(var117.size() - 1) + " " + var146;
               if (!var117.isEmpty() && (float)this.ui.textWidth(var152, var18 * 0.85F) > (float)var1 * 0.62F) {
                  var117.add(var146);
               } else if (var117.isEmpty()) {
                  var117.add(var146);
               } else {
                  var117.set(var117.size() - 1, var152);
               }
            }

            float var127 = 15.0F * var18 * 0.85F;
            float var136 = (float)var117.size() * var127 + 14.0F;
            float var142 = (float)var2 - var76 - 34.0F - var136;
            this.panelTac((float)var1 / 2.0F - (float)var1 * 0.32F, var142, (float)var1 * 0.64F, var136, NEUTRAL, 0.61200005F);
            float var147 = var142 + 7.0F;

            for (int var153 = 0; var153 < var117.size(); var153++) {
               String var158 = (String)var117.get(var153);
               float var162 = (float)var1 / 2.0F - (float)(this.ui.textWidth(var158, var18 * 0.85F) / 2);
               boolean var164 = var153 == 0;
               this.ui.text(var162, var147, var158, var164 ? 1.0F : 0.94F, var164 ? 0.85F : 0.94F, var164 ? 0.45F : 0.94F, 0.96F, var18 * 0.85F);
               var147 += var127;
            }
         }

         if (var9.visorMode == 2) {
            String var108 = "VISOR: STRUCTURAL STRESS";
            float var118 = (float)(this.ui.textWidth(var108, var18 * 0.8F) + 14);
            float var128 = 0.75F + 0.25F * (float)Math.sin(var19 * 4.0);
            this.panelTac((float)var1 - var118 - 10.0F, 88.0F, var118, 16.0F, NEUTRAL, 0.62F);
            this.ui.textC((float)var1 - var118 / 2.0F - 10.0F, 92.0F, var108, 0.35F, 1.0F, 0.55F, var128, var18 * 0.8F);
         } else if (var9.visorMode == 1) {
            String var109 = "VISOR: CURRENT";
            float var119 = (float)(this.ui.textWidth(var109, var18 * 0.8F) + 14);
            float var129 = 0.75F + 0.25F * (float)Math.sin(var19 * 4.6);
            this.panelTac((float)var1 - var119 - 10.0F, 88.0F, var119, 16.0F, NEUTRAL, 0.62F);
            this.ui.textC((float)var1 - var119 / 2.0F - 10.0F, 92.0F, var109, 1.0F, 0.78F, 0.28F, var129, var18 * 0.8F);
            if (this.gridTelemetry != null && !this.gridTelemetry.isEmpty()) {
               this.ui.text((float)var1 - var119 - 10.0F, 106.0F, this.gridTelemetry, 0.85F, 0.8F, 0.62F, 0.8F, var18 * 0.72F);
            }
         }

         // STRATA-1.0.1 UI FIX (overlay occlusion): the boss health banner is
         // HUD telemetry - while a production KitApp screen is up it sits UNDER
         // the dim veil and bleeds through the modal (same law as the save
         // status chip below: hidden while bf.ui.kit.KitApp.active()).
         // R21: the whole cluster now lives in the MEASURED boss band
         // (bossBandLayout) - the direction chip used to overlap the hotbar
         // panel top at 1080p, covering the inventory trim.
         if (var17 != null && !var17.dead && bossHudGate(var3, var17)
             && !bf.ui.kit.KitApp.active()) {
            float var110 = (float)var1 * 0.46F;
            float var120 = (float)var1 / 2.0F - var110 / 2.0F;
            float[] varBand = bossBandLayout((float)var1, (float)var2);
            float var130 = varBand[0];
            float var58 = varBand[1] + 10.0F;   // chip panel top (+ the original internal offsets)
            String var137 = var17.kind.name();

            String var143 = switch (var137) {
               case "VALKOR" -> "VALKOR, THE COLD FORGE";
               case "IRON_COLOSSUS" -> "IRON COLOSSUS";
               case "KILN_WARDEN" -> "THE KILN WARDEN";
               case "VALKOR_IRON_COLOSSUS" -> "VALKOR, THE IRON COLOSSUS";
               case "OPHIR_LEVIATHAN" -> "OPHIR, THE ABYSSAL LEVIATHAN";
               case "SOLIS_ZERO" -> "SOLIS ZERO, THE BROKEN RELAY";
               case "BRAMBLE_SENTINEL" -> "THE BRAMBLE SENTINEL";
               case "FURNACE_FOREMAN_K9" -> "FURNACE FOREMAN K9";
               case "BATHYSPHERE_WARDEN" -> "THE BATHYSPHERE WARDEN";
               case "TWIN_RELAY_WARDEN" -> "THE TWIN RELAY WARDENS";
               default -> var137.replace('_', ' ');
            };
            this.panelTac(var120 - 8.0F, var130 - 14.0F, var110 + 16.0F, 30.0F, NEUTRAL, 0.72F);
            this.ui.textC((float)var1 / 2.0F, var130 - 10.0F, var143, 1.0F, 1.0F, 1.0F, 1.0F, var18);
            float var148 = Math.clamp(var17.health / var17.maxHealth, 0.0F, 1.0F);
            this.statBar(var120, var130 + 4.0F, var110, 7.0F, var148, BOSS, NEUTRAL, 1.0F);
            float var155 = Math.clamp(var17.poise / var17.maxPoise, 0.0F, 1.0F);
            this.statBar(var120, var130 + 13.0F, var110, 4.0F, var155, NEUTRAL, NEUTRAL, 0.9F);
            double var159 = var17.x - var3.x;
            double var165 = var17.z - var3.z;
            int var55 = (int)Math.round(Math.sqrt(var159 * var159 + var165 * var165));
            float var56 = Bearing.relative((double)var3.yaw, var159, var165);
            float var57 = (float)var1 / 2.0F;
            this.panelTac(var57 - 64.0F * var18 * 0.8F, var58 - 10.0F, 128.0F * var18 * 0.8F, 26.0F, NEUTRAL, 0.57600003F);
            float var59 = 0.72F + 0.28F * (float)Math.sin(var19 * 4.2);
            float var60 = 10.0F * var18 * 0.9F;
            double var61 = Math.toRadians((double)var56);
            float var63 = var57 - 44.0F * var18 * 0.8F + (float)Math.sin(var61) * var60;
            float var64 = var58 - 1.0F + (float)(-Math.cos(var61)) * var60;
            float var65 = var57 - 44.0F * var18 * 0.8F - (float)Math.sin(var61) * var60 * 0.55F;
            float var66 = var58 - 1.0F + (float)Math.cos(var61) * var60 * 0.55F;
            float var67 = 4.4F * var18 * 0.9F;
            float var68 = (float)Math.cos(var61);
            float var69 = (float)Math.sin(var61);
            this.ui
               .triangle(var63, var64, var65 + var68 * var67, var66 + var69 * var67, var65 - var68 * var67, var66 - var69 * var67, 1.0F, 0.92F, 0.55F, var59);
            double var70 = var17.y - var3.y;
            String var72 = var70 > 2.0 ? "^" : (var70 < -2.0 ? "v" : "-");
            String var73 = Math.abs(var56) > 100.0F ? "  BEHIND YOU" : "";
            this.ui.text(var57 - 24.0F * var18 * 0.8F, var58 - 6.0F, "BOSS " + var55 + "M " + var72 + var73, 1.0F, 0.95F, 0.6F, 0.95F, var18 * 0.8F);
         }

         if (var9.victoryUntil > var19) {
            float var111 = (float)Math.clamp((var9.victoryUntil - var19) / 1.2, 0.0, 1.0);
            float var121 = 480.0F * Math.max(1.0F, (float)var2 / 620.0F);
            float var131 = (float)var1 / 2.0F - var121 / 2.0F;
            float var138 = 78.0F;
            this.ui.rect(var131, var138, var121, 46.0F, 0.02F, 0.04F, 0.08F, 0.62F * var111);
            this.ui.rect(var131, var138, var121, 1.0F, WHITE[0], WHITE[1], WHITE[2], 0.9F * var111);
            this.ui.rect(var131, var138 + 45.0F, var121, 1.0F, WHITE[0], WHITE[1], WHITE[2], 0.9F * var111);
            this.ui.textC((float)var1 / 2.0F, var138 + 8.0F, "BOSS NEUTRALIZED", 1.0F, 1.0F, 1.0F, var111, var18 * 1.35F);
            this.ui.textC((float)var1 / 2.0F, var138 + 27.0F, "STRATA CORE ACQUIRED", 0.75F, 0.85F, 0.95F, var111 * 0.95F, var18);
         }

         if (var14 != null && !var14.isEmpty()) {
            this.ui.textC((float)var1 / 2.0F, 20.0F, var14, 1.0F, 1.0F, 0.85F, 1.0F, var18);
         }

         // v5.9.1 PHASE 3: NIGHT DEBT TIDE BANNER - persistent during the
         // telegraph and the tide itself (the single-fire toasts scroll away).
         try {
            if (var8.nightDebt != null && var8.nightDebt.tidePhase > 0) {
               boolean varTelegraph = var8.nightDebt.tidePhase == 1;
               int varRemain = var8.nightDebt.tideRemaining / 20;
               String varTideMsg = varTelegraph
                  ? "NIGHT DEBT TIER " + var8.nightDebt.tideTier + " - A GLOOM TIDE GATHERS (" + varRemain + " S) - LIGHT YOUR GRID"
                  : "GLOOM TIDE - TIER " + var8.nightDebt.tideTier + " (" + varRemain + " S) - STAND IN LIGHT 12+";
               float varPulse = 0.75F + 0.25F * (float)Math.sin((double)System.nanoTime() * 1.0E-9 * 6.0);
               this.ui.hazardStripes((float)var1 / 2.0F - 220.0F * var18, 40.0F * var18, 440.0F * var18, 10.0F * var18);
               this.ui.textC(
                  (float)var1 / 2.0F,
                  56.0F * var18,
                  varTideMsg,
                  Ui2D.HAZARD[0],
                  Ui2D.HAZARD[1],
                  Ui2D.HAZARD[2],
                  varPulse,
                  var18 * 0.85F
               );
            }
         } catch (Exception varTideEx) {
         }

         if (var9.formLockWarnTicks > 0) {
            var9.formLockWarnTicks--;
            float var112 = Math.min(1.0F, (float)var9.formLockWarnTicks / 20.0F);
            // R21: the transient form-lock warning stacks ABOVE the reserved
            // boss band (bandTop) - it used to sit between the boss banner and
            // the hotbar, colliding with both at 1080p.
            float[] varBand2 = bossBandLayout((float)var1, (float)var2);
            float varLockY = varBand2[2] - 12.0F * var18 - 12.0F;
            this.ui.hazardStripes((float)var1 / 2.0F - 160.0F * var18, varLockY, 320.0F * var18, 12.0F * var18);
            this.ui
               .textC(
                  (float)var1 / 2.0F,
                  varLockY + 14.0F,
                  var9.formLockWarn,
                  Ui2D.HAZARD[0],
                  Ui2D.HAZARD[1],
                  Ui2D.HAZARD[2],
                  var112,
                  var18 * 0.8F
               );
         }

         if (var9.latheOpen) {
            this.drawLatheOverlay(var1, var2, var9, var3, var18);
         }

         if (var9.machineOpen && !bf.ui.Ui.rml()) {
            // R22: the RmlUi production host owns the machine workspace;
            // the legacy JSON panel draws only in --legacy-kit rollback
            this.drawMachinePanel(var1, var2, var9, var8, var18);
         }

         if (var11) {
            float var113 = (float)var1 * 0.4F;
            float var122 = (float)var1 / 2.0F - var113 / 2.0F;
            float var132 = (float)var2 - var76 - 30.0F;
            this.ui.rect(var122, var132, var113, 6.0F, 0.1F, 0.1F, 0.12F, 0.8F);
            this.ui.rect(var122, var132, var113 * Math.clamp(var12, 0.0F, 1.0F), 6.0F, 0.9F, 0.35F, 0.15F, 1.0F);
            this.ui.textC((float)var1 / 2.0F, var132 - 14.0F * var18, "CHRONOSHARD REWIND", 1.0F, 0.6F, 0.3F, 1.0F, var18);
         }

         // STRATA 1.0: F3 is the COMPACT corner readout - the ten-line spec
         // set plus a bottom-left night-debt/grid/aura strip - panel width
         // always measured from the widest line (R14B: the old fixed 348px
         // background let the scaled text overflow it at every modern res).
         // The full 18-line diagnostics set stays on the F4 STATS page and
         // when the expanded profiler owns the corner, F3 stands down (no
         // stacked duplicate overlays, no HUD collision).
         boolean var158 = var6 && this.profiler.page == ProfilerOverlay.PAGE_OFF;
         boolean var168 = this.profiler.page == ProfilerOverlay.PAGE_STATS;
         // R20.2: the NATURE SHOWCASE telemetry panel - always visible while
         // the showcase is active (mode, targets, draw/VFX/SFX telemetry).
         if (bf.debug.NatureShowcase.active()) {
            java.util.List<String> r20lines = bf.debug.NatureShowcase.hudLines();
            float r20w = 0.0F;
            for (String r20l : r20lines) {
               r20w = Math.max(r20w, (float)this.ui.textWidth(r20l, var18));
            }
            float r20panelH = (float)(r20lines.size() * 9 + 2) * var18 + 10.0F;
            this.panelTac(4.0F, (float)var2 - r20panelH - 4.0F, r20w + 12.0F, r20panelH, NEUTRAL, 0.66F);
            float r20ty = (float)var2 - r20panelH + 4.0F;
            for (String r20l : r20lines) {
               this.ui.text(10.0F, r20ty, r20l, 0.9F, 0.97F, 0.85F, 1.0F, var18);
               r20ty += 9.0F * var18;
            }
         }
         if (var158) {
            int var114 = (int)Math.floor(var3.x);
            int var123 = (int)Math.floor(var3.y);
            int var133 = (int)Math.floor(var3.z);
            Chunk var139 = var8.chunkAt(var114, var133);
            int var144 = var139 != null ? var139.biomeAt(Math.floorMod(var114, 16), Math.floorMod(var133, 16)) : -1;
            FrameStats var169 = bf.Main.perfStats();
            // last PerfTrace frame: the pending chunk-remesh backlog
            // (upload queue + dirty chunks) the mesher still owes.
            this.f3Trace.clear();
            PerfTrace.I.snapshot(1, this.f3Trace);
            PerfTrace.Stats var170 = this.f3Trace.isEmpty() ? null : this.f3Trace.get(0);
            int var171 = var170 != null ? var170.uploadQ + var170.dirtyChunks : 0;
            MobManager var172 = liveMobs();
            int var173 = var8.getSky(var114, var123, var133);
            int var174 = var8.getBlk(var114, var123, var133);
            int var175 = var8.gen != null ? var8.gen.getStratumAt(var114, var133) : 0;
            int var176 = 0;
            if (var8.gen != null && var8.gen.strata != null) {
               bf.world.gen.StrataLayout.Stratum var177 = var8.gen.strata.stratum(var175 - 1);
               if (var177 != null) {
                  // Y-Zone: the stratum's designed elevation band midpoint
                  // (strata_layout.json yMin..yMax - no finer vertical zoning
                  // exists in the worldgen; see the F3 report).
                  var176 = (var177.yMin + var177.yMax) / 2;
               }
            }

            // underfoot block id: the exact lookup Player.diagUnder runs
            int var178 = var8.getBlock(var114, (int)Math.floor(var3.y - 0.2), var133);
            double var179 = GcMonitor.allocMbPerSec();
            String var180 = String.format(
               "%d ms / %d collections window", bf.Main.gcPauseWindowMs(), GcMonitor.lastWindowCollections()
            );
            int var181 = var9.fps;
            int var182 = var9.fps;
            int var183 = var9.fps;
            if (var169.primed()) {
               // FPS avg/min/max from the FrameStats ring: min fps =
               // 1000/worstMs, max fps = 1000/minMs (until the ring primes,
               // the 0.5 s window counter stands in for all three).
               var181 = Math.round(var169.avgFps());
               var182 = Math.round(var169.minFps());
               var183 = Math.round(var169.maxFps());
            }

            float var149 = 8.0F;
            String[] var160 = new String[]{
               "STRATA v1.0.0-PROD | bf.engine.v2",
               String.format(
                  "FPS: %d (min: %d, max: %d) | TPS: %d (tick: %.2f ms)",
                  var181,
                  var182,
                  var183,
                  (int)Math.round(var9.tps),
                  var9.tickMs
               ),
               String.format(
                  "RENDER: %d draw calls, %d tris, %d VBOs | Chunk updates: %d",
                  this.rtRef.drawCalls,
                  this.rtRef.lastTriCount,
                  this.rtRef.vboCount(),
                  var171
               ),
               String.format(
                  "MEMORY: %d MB / %d MB free (Max: %d MB) | Off-Heap: %d MB",
                  GcMonitor.heapUsedMb(),
                  GcMonitor.heapFreeMb(),
                  GcMonitor.heapMaxMb(),
                  GcMonitor.directMb()
               ),
               String.format(
                  "GC: %s (%d ms total) | Alloc Rate: %s",
                  var180,
                  GcMonitor.totalPauseMs(),
                  var179 >= 0.0 ? String.format("%.1f MB/s", var179) : "n/a"
               ),
               String.format(
                  "XYZ: %.3f / %.3f / %.3f | Chunk: [%d, %d, %d]",
                  var3.x,
                  var3.y,
                  var3.z,
                  Math.floorDiv(var114, 16),
                  Math.floorDiv(var123, 16),
                  Math.floorDiv(var133, 16)
               ),
               String.format(
                  "STRATUM: %d (%s) | Y-Zone: %d | Light: %d (Sun: %d, Block: %d)",
                  var175,
                  WorldGen.stratumLabel(var175),
                  var176,
                  Math.max(var173, var174),
                  var173,
                  var174
               ),
               "Biome: " + (var144 >= 0 ? WorldGen.name(var144) : "-")
                  + " | Block underfoot: " + var178 + " (" + var3.diagUnder + ")",
               String.format(
                  "ENTITIES: %d total (%d active, %d suspended, %d wildlife, %d mobs, %d bosses)",
                  var172 != null ? var172.entTotal : var16,
                  var172 != null ? var172.entActive : 0,
                  var172 != null ? var172.entSuspended : 0,
                  var172 != null ? var172.entWildlife : 0,
                  var172 != null ? var172.entHostileMobs : 0,
                  var172 != null ? var172.entBosses : 0
               ),
               String.format(
                  "AI pathing load: %.2f ms / tick | Stuck counts: %d now/%d total",
                  var172 != null ? (double)var172.pathingMsLast : 0.0,
                  var172 != null ? var172.stuckNow : 0,
                  var172 != null ? var172.stuckTotal : 0
               ),
               // KING TIDE §1.7 (R26): the combat/water tuning readout - the
               // live feel state (hit-stop ticks, camera trauma, poise,
               // stamina, i-frame lane) plus the Gerstner wave height under
               // the player. This is the row the tuning worksheet reads first.
               String.format(
                  "KT: hitstop %dt | trauma %.2f | poise %.0f | stam %.0f | %s | wave %+.2f m",
                  bf.Main.liveState() != null ? bf.Main.liveState().hitstopTicks : 0,
                  bf.Main.liveState() != null ? bf.Main.liveState().camera.trauma() : 0.0F,
                  var3.poise,
                  var3.stamina,
                  var3.rollIframesActive() ? "IFRAME:ROLL"
                      : var3.dodgeIframesActive() ? "IFRAME:DASH"
                      : var3.iframes > 0 ? "IFRAME:HURT" : "iframe:--",
                  bf.water.WaveField.active() != null
                      ? bf.water.WaveField.active().heightAt(var3.x, var3.z, var8.dayTime * 86400.0)
                      : 0.0
               )
            };
            float var157 = 0.0F;

            for (String var167 : var160) {
               var157 = Math.max(var157, (float)this.ui.textWidth(var167, var18));
            }

            this.panelTac(4.0F, 4.0F, var157 + 12.0F, (float)(var160.length * 9) * var18 + 10.0F, NEUTRAL, 0.62F);

            for (String var167 : var160) {
               this.ui.text(10.0F, var149, var167, 0.95F, 0.97F, 1.0F, 1.0F, var18);
               var149 += 9.0F * var18;
            }

            // ---- STRATA 1.0 F3 bottom strip: night debt / grid / aura. The
            // electrical grid reports W; the strip shows rounded kW.
            String var185 = String.format(
               "NIGHT DEBT: %.2f (%d, tide %s %ds) | GRID: %d kW / %d kW | TETHER AURA: %d",
               var8.nightDebt.nightDebtScore,
               var8.nightDebt.tier,
               var8.nightDebt.tidePhase == 1 ? "warning" : (var8.nightDebt.tidePhase == 2 ? "tide" : "calm"),
               var8.nightDebt.tideRemaining / 20,
               var8.electrical != null ? Math.round(var8.electrical.totalSupply / 1000.0F) : 0,
               var8.electrical != null ? Math.round(var8.electrical.totalDemand / 1000.0F) : 0,
               bf.Main.tetherAuraCount
            );
            float var186 = var18 * 0.62F;
            float var187 = (float)this.ui.textWidth(var185, var186) + 12.0F;
            float var188 = (float)var2 - (9.0F * var186 + 10.0F) - 4.0F;
            this.panelTac(4.0F, var188, var187, 9.0F * var186 + 10.0F, NEUTRAL, 0.62F);
            this.ui.text(10.0F, var188 + 4.0F, var185, 0.95F, 0.9F, 0.75F, 1.0F, var186);

            // ---- STRATA 1.0 F3+G: the compact frame/tick sparkline above
            // the night-debt strip (720p-baseline scale, like the graphs).
            if (var9.debugGraph) {
               float var189 = Math.max(1.0F, (float)var2 / 720.0F);
               this.profiler.drawSparkline(this.ui, 4.0F * var189, var188 - 6.0F * var189, var189);
            }
         } else if (var168) {
            // the F4 STATS page: the complete historical diagnostics set,
            // placed BELOW the R14 metrics panel (8+118+8 px * the same 720p
            // baseline scale the metrics panel uses)
            float varStats = Math.max(1.0F, (float)var2 / 720.0F);
            int var114 = (int)Math.floor(var3.x);
            int var123 = (int)Math.floor(var3.y);
            int var133 = (int)Math.floor(var3.z);
            Chunk var139 = var8.chunkAt(var114, var133);
            int var144 = var139 != null ? var139.biomeAt(Math.floorMod(var114, 16), Math.floorMod(var133, 16)) : -1;
            float var149 = 134.0F * varStats;
            String var156 = this.rtRef.vramTotalMb > 0 ? this.rtRef.vramUsedMb + "/" + this.rtRef.vramTotalMb + " MB" : "N/A";
            String[] var160 = new String[]{
               String.format("TPS %.1f  (%.2f MS/TICK)", var9.tps, var9.tickMs),
               String.format("RAM JVM %d / %d MB   VRAM %s", var9.ramUsedMb, var9.ramMaxMb, var156),
               "GPU " + (this.rtRef.gpuName.isEmpty() ? "?" : this.rtRef.gpuName),
               String.format("GPU PASSES  TERRAIN %.1f MS   WATER %.1f MS   POST %.1f MS", this.rtRef.gpuTerrainMs, this.rtRef.gpuWaterMs, this.rtRef.gpuPostMs),
               String.format("XYZ %.2f / %.2f / %.2f", var3.x, var3.y, var3.z),
               "BLOCK " + var114 + " " + var123 + " " + var133 + "  CHUNK " + (var139 == null ? "-" : var139.cx + " " + var139.cz),
               "BIOME " + (var144 >= 0 ? WorldGen.name(var144) : "-"),
               "WEATHER "
                  + var8.weather.name().toUpperCase()
                  + " "
                  + (int)(var8.weather.intensity * 100.0F)
                  + "%"
                  + (var8.weather.ticksLeft >= 0 ? String.format("  (%.1f MIN)", var8.weather.minutesLeft()) : "")
                  + "  TIME "
                  + (int)Math.round(var8.dayTime * 24000.0)
                  + (var8.timeFrozen ? " [FROZEN]" : "")
                  + (Math.abs(var8.timeScale - 1.0F) > 0.01F ? String.format(" [%.1fx]", var8.timeScale) : ""),
               "LIGHT SKY " + var8.getSky(var114, var123, var133) + " BLK " + var8.getBlk(var114, var123, var133) + "  UNDER " + var3.diagUnder,
               "MESHER "
                  + (this.managerAsync() ? "ASYNC" : "SYNC")
                  + "  PRESET "
                  + Settings.get().presetName.toUpperCase()
                  + "  POM "
                  + (this.rtRef.pom ? "ON" : "OFF"),
               "TRIS "
                  + this.lastTris
                  + "  CHUNKS DRAWN "
                  + this.lastChunks
                  + "  MESHED "
                  + this.rtRef.diagMeshed
                  + "/"
                  + this.rtRef.diagNonEmpty
                  + "  VIS "
                  + this.rtRef.diagVisible
                  + "  DRAWS "
                  + this.rtRef.drawCalls
                  + "  FLUID Q "
                  + var8.fluid.queueSize(),
               "ENTITIES  MOBS " + var16 + "  DROPS " + this.dropsLive + "  PARTICLES " + var13 + "  DYN LIGHTS " + this.rtRef.dynamicLightsCount(),
               "HP "
                  + var3.health
                  + "/20  STA "
                  + (int)var3.stamina
                  + "  POISE "
                  + (int)var3.poise
                  + "  AIR "
                  + var3.air / 20
                  + "S  XP "
                  + var3.xp
                  + "/"
                  + var3.xpToNext(),
               "FX DMG "
                  + String.format("%.2f", var9.fx.damage)
                  + "  STUN "
                  + String.format("%.2f", var9.fx.stun)
                  + "  BLIND "
                  + String.format("%.2f", var9.fx.blind)
                  + "  GLOOM "
                  + String.format("%.2f", var9.fx.gloom),
               "RT SHADOWS "
                  + (this.rtRef.rtx.shadows ? "ON" : "OFF")
                  + "  GI "
                  + (this.rtRef.rtx.gi == 0 ? "OFF" : (this.rtRef.rtx.gi == 1 ? "LOW" : "HIGH"))
                  + "  SSR "
                  + (this.rtRef.rtx.ssr ? "ON" : "OFF")
                  + "  BLOOM "
                  + (this.rtRef.rtx.bloom ? "ON" : "OFF")
                  + "  DARKOUT "
                  + (this.rtRef.rtx.darkOut ? "ON" : "OFF"),
               "JOURNAL TICK " + var10.tick + " (" + var10.recordedTicks() + " recorded)"
            };
            float var157 = 0.0F;

            for (String var167 : var160) {
               var157 = Math.max(var157, (float)this.ui.textWidth(var167, var18));
            }

            this.panelTac(4.0F * varStats, var149 - 4.0F * varStats, var157 + 12.0F, (float)(var160.length * 9) * var18 + 10.0F, NEUTRAL, 0.62F);
            var149 += 6.0F;

            for (String var167 : var160) {
               this.ui.text(4.0F * varStats + 6.0F, var149, var167, 0.95F, 0.97F, 1.0F, 1.0F, var18);
               var149 += 9.0F * var18;
            }
         }

         this.profiler.watchdog = this.watchdog;
         this.profiler.draw(this.ui, var1, var2, this.rendererRef);

         // R14B (P0.6): the visible save status - a quiet top-right chip so
         // the player can see persistence state without opening anything.
         // Stands down while the expanded profiler owns the corner (no HUD
         // collision) and while a production screen is up (under the veil).
         if (this.saveStatus != null && !this.saveStatus.isEmpty()
             && this.profiler.page == ProfilerOverlay.PAGE_OFF
             && !bf.ui.kit.KitApp.active()) {
            float varSS = this.ui.textWidth(this.saveStatus, 0.7F * var18);
            this.ui.text((float)var1 - varSS - 8.0F, 8.0F, this.saveStatus, 0.62F, 0.68F, 0.72F, 0.85F, 0.7F * var18);
         }
         // R19 W3: the A7 water HUD cluster — consume the command ring the
         // Main HUD lane built this frame (zero-alloc Ui2D consumer; the
         // ring carries the O2 arc, depth tabular, current compass, pressure
         // bezel, immersion effects, status glyphs and the light indicator).
         if (var9.hudA7 != null && var9.hudA7.commandRing.count > 0) {
            this.a7Ring.render(this.ui, var9.hudA7.commandRing, var1, var2);
         }
         this.ui.end();
      }
   }

   private void drawMachineStatusIcon(int var1, int var2, String var3, float var4) {
      // v5.6: [E] OPERATE prompt + status pill under the crosshair when aiming at a machine
      float var33 = Math.max(1.0F, (float)var2 / 720.0F);
      // STRATA 1.0 DEBUG-LABEL LAW: the aimed entity outranks block prompts (it
      // is always nearer than whatever block face sits behind it).
      float varPromptY = (float)var2 / 2.0F + 30.0F * var33;
      if (this.aimEntityName != null && !this.aimEntityName.isEmpty()) {
         this.ui.textC(
            (float)var1 / 2.0F,
            varPromptY,
            this.aimEntityName,
            0.79F,
            0.86F,
            0.94F,
            0.95F,
            var33 * 0.75F
         );
      }

      if (this.aimEntityName == null || this.aimEntityName.isEmpty()) {
         if (this.machineAimName != null && !this.machineAimName.isEmpty()) {
            this.ui.keyPrompt((float)var1 / 2.0F, varPromptY, "E", "OPEN " + this.machineAimName + "  -  RIGHT-CLICK TO OPERATE", var33 * 0.75F);
         }
      }

      // Kit block / flora species / drop pod: the exact boxmodel key under the
      // crosshair so JSON-generated content always names itself on hover.
      if (this.aimModelName != null && !this.aimModelName.isEmpty()) {
         this.ui.textC(
            (float)var1 / 2.0F,
            varPromptY + 14.0F * var33,
            this.aimModelName,
            0.62F,
            0.78F,
            0.78F,
            0.9F,
            var33 * 0.7F
         );
      }

      if (var3 != null && !var3.isEmpty()) {
         float var5 = 13.0F * Math.max(1.0F, (float)var2 / 720.0F);
         float var6 = (float)var1 / 2.0F + 26.0F * Math.max(1.0F, (float)var2 / 720.0F);
         float var7 = (float)var2 / 2.0F - var5 / 2.0F;
         float var8 = 0.95F;
         float[] var9 = new float[]{var8, var8, var8};
         String var10 = "";
         switch (var3) {
            case "CLOG":
               var10 = "OUTPUT FULL";
               this.ui.rect(var6, var7, var5, var5, var9[0], var9[1], var9[2], 0.28F);
               float var13 = var5 * 0.42F;
               this.ui.rect(var6 + (var5 - var13) / 2.0F, var7 + (var5 - var13) / 2.0F, var13, var13, var9[0], var9[1], var9[2], 0.95F);
               this.ui.rect(var6, var7, var5, 1.0F, var9[0], var9[1], var9[2], 0.9F);
               this.ui.rect(var6, var7 + var5 - 1.0F, var5, 1.0F, var9[0], var9[1], var9[2], 0.9F);
               this.ui.rect(var6, var7, 1.0F, var5, var9[0], var9[1], var9[2], 0.9F);
               this.ui.rect(var6 + var5 - 1.0F, var7, 1.0F, var5, var9[0], var9[1], var9[2], 0.9F);
               break;
            case "BROWNOUT":
               var10 = "LOW VOLTAGE";
               float var14 = var5 / 5.0F;

               for (int var26 = 0; var26 < 5; var26++) {
                  float var27 = var26 < 3 ? (float)var26 * var14 * 0.55F : (float)(4 - var26) * var14 * 0.55F;
                  this.ui.rect(var6 + (float)var26 * var14, var7 + var5 * 0.3F + var27, Math.max(1.5F, var14 - 1.0F), 2.2F, var9[0], var9[1], var9[2], 0.95F);
               }
               break;
            case "MISSING_INPUT":
               var10 = "FEED EMPTY";
               float var15 = var5 / 3.0F;
               float[][] var16 = new float[][]{{0.0F, 0.0F}, {var5 - var15, 0.0F}, {0.0F, var5 - var15}, {var5 - var15, var5 - var15}};

               for (float[] var20 : var16) {
                  this.ui.rect(var6 + var20[0], var7 + var20[1], var15, 1.0F, var9[0], var9[1], var9[2], 0.95F);
                  this.ui.rect(var6 + var20[0], var7 + var20[1], 1.0F, var15, var9[0], var9[1], var9[2], 0.95F);
               }
               break;
            case "OVERHEAT":
               var10 = "OVERHEAT";
               var9 = RED;
               float var17 = var5 / 2.0F;
               this.ui.rect(var6 + var17 - 2.5F, var7 + var17 - 2.5F, 5.0F, 5.0F, var9[0], var9[1], var9[2], 0.95F);

               for (int var29 = 0; var29 < 8; var29++) {
                  double var19 = (double)var29 * Math.PI / 4.0;
                  float var21 = (float)Math.cos(var19);
                  float var22 = (float)Math.sin(var19);
                  float var23 = 4.5F;
                  float var24 = var5 / 2.0F + 1.5F;
                  this.ui
                     .rect(
                        var6 + var17 + var21 * var23 - 0.5F,
                        var7 + var17 + var22 * var23 - 0.5F,
                        Math.max(1.0F, Math.abs(var21) * (var24 - var23)),
                        Math.max(1.0F, Math.abs(var22) * (var24 - var23)),
                        var9[0],
                        var9[1],
                        var9[2],
                        0.9F
                     );
               }
               break;
            case "OK":
               var10 = "CLICK TO OPERATE";
               var9 = Ui2D.VOLTAGE;
               this.ui.rect(var6 + 1.0F, var7 + 1.0F, var5 - 2.0F, var5 - 2.0F, 0.1F, 0.12F, 0.14F, 0.85F);
               this.ui.rect(var6 + 1.0F, var7 + 1.0F, var5 - 2.0F, 1.0F, var9[0], var9[1], var9[2], 0.95F);
               this.ui.rect(var6 + 1.0F, var7 + var5 - 2.0F, var5 - 2.0F, 1.0F, var9[0], var9[1], var9[2], 0.95F);
               float var18 = var5 * 0.32F;
               this.ui.rect(var6 + var5 / 2.0F - var18 / 2.0F, var7 + var5 / 2.0F - var18 / 6.0F, var18, var18 / 3.0F, var9[0], var9[1], var9[2], 0.95F);
               this.ui.rect(var6 + var5 / 2.0F - var18 / 6.0F, var7 + var5 / 2.0F - var18 / 2.0F, var18 / 3.0F, var18, var9[0], var9[1], var9[2], 0.95F);
               break;
            default:
               return;
         }

         this.ui.textC(var6 + var5 / 2.0F, var7 + var5 + 4.0F, var10, var9[0], var9[1], var9[2], 0.85F, var4 * 0.62F);
      }
   }


   /**
    * v5.7 (spec 6.4): the JSON-authored modular machine GUI. Lays the parsed
    * machine_<key>.ui.json out on its canonical 1440x780 canvas, resolves the
    * live machine binds, then executes the typed draw list through Ui2D
    * primitives with theme tokens. Returns false when no screen is authored
    * (caller falls back to the legacy panel).
    */
   private boolean drawMachineScreenJson(int var1, int var2, float var3, ElectricalSystem.MachineDef var4, ElectricalSystem var5, int var6, int var7, int var8) {
      bf.ui.MachineScreenLayout var9 = bf.ui.MachineScreenLayout.forMachine(var4.key);
      if (var9 == null) {
         return false;
      } else {
         var9.layout(1440.0F, 780.0F);
         ElectricalSystem.MachineState var10 = var5.machineState.get(ElectricalSystem.key(var6, var7, var8));
         boolean var11 = var5.isCellEnergized(var6, var7, var8);
         boolean var12 = var10 != null && var10.active != null;
         bf.ui.MachineScreenLayout.MachineBinds var13 = this.machineBinds;
         var13.powerOn = var11;
         var13.setStatusCode(var11, var12, var11 && var5.powerAt(var6, var7, var8) > 0.01F && !var12);
         var13.customName = Blocks.name(var4.blockId).toUpperCase();
         var13.activeRecipeId = var12 ? itemName(var10.active.outKey).toUpperCase() : "";
         var13.cycleProgress = var12 ? Math.clamp((float)var10.progress / (float)Math.max(1, var10.active.ticks), 0.0F, 1.0F) : 0.0F;
         var13.inKey = var10 != null && var10.inCount > 0 ? itemName(var10.inKey) : "";
         var13.inCount = var10 != null ? var10.inCount : 0;
         var13.outKey = var10 != null && var10.outCount > 0 ? itemName(var10.outKey) : "";
         var13.outCount = var10 != null ? var10.outCount : 0;
         var13.watts = var4.watts;
         var13.gridRatio = Math.min(1.0F, var5.gridSupply());
         var13.fluidInRatio = 0.0F;
         var13.fluidOutRatio = 0.0F;
         var13.tempRatio = 0.0F;
         var13.flowRateLs = 0.0F;
         var13.pressureBar = 0.0F;
         var13.nightDebtDeltaKw = (float)var4.watts / 1000.0F;
         bf.ui.MachineScreenLayout.DrawList var14 = var9.buildDrawList(var13);
         float var15 = Math.min((float)var1 * 0.92F / 1440.0F, (float)var2 * 0.88F / 780.0F);
         float var16 = ((float)var1 - 1440.0F * var15) / 2.0F;
         float var17 = ((float)var2 - 780.0F * var15) / 2.0F;
         this.ui.plate(var16 - 8.0F, var17 - 8.0F, 1440.0F * var15 + 16.0F, 780.0F * var15 + 16.0F, 10.0F);
         this.ui.hazardStripes(var16, var17 - 4.0F, 1440.0F * var15, 6.0F);

         float var23 = Math.max(0.55F, var3 * 0.8F);

         for (int var18 = 0; var18 < var14.count; var18++) {
            float var19 = var16 + var14.x[var18] * var15;
            float var20 = var17 + var14.y[var18] * var15;
            float var21 = var14.w[var18] * var15;
            float var22 = var14.h[var18] * var15;
            switch (var14.cmd[var18]) {
               case bf.ui.MachineScreenLayout.D_PANEL: {
                  float[] var24 = bf.ui.UiTheme.rgba(var14.s1[var18] != null ? var14.s1[var18] : "layer1Panel");
                  this.ui.chamferPanel(var19, var20, var21, var22, var15, false);
                  if (var24[3] < 1.0F) {
                     this.ui.rect(var19 + 2.0F, var20 + 2.0F, var21 - 4.0F, var22 - 4.0F, var24[0], var24[1], var24[2], var24[3]);
                  }
                  break;
               }
               case bf.ui.MachineScreenLayout.D_TEXT:
                  if (var14.s0[var18] != null) {
                     float[] var25 = bf.ui.UiTheme.rgba(var14.s1[var18] != null ? var14.s1[var18] : "lumenCurrent");
                     this.ui.text(var19, var20, var14.s0[var18], var25[0], var25[1], var25[2], 1.0F, var23);
                  }
                  break;
               case bf.ui.MachineScreenLayout.D_TANK: {
                  float[] var26 = bf.ui.UiTheme.rgba(var14.s0[var18] != null ? var14.s0[var18] : "abyssalCryo");
                  this.ui.screenPanel(var19, var20, var21, var22);
                  float var27 = Math.max(0.0F, Math.min(1.0F, var14.f0[var18]));
                  if (var27 > 0.0F) {
                     float var28 = (var22 - 4.0F) * var27;
                     this.ui.rect(var19 + 2.0F, var20 + var22 - 2.0F - var28, var21 - 4.0F, var28, var26[0], var26[1], var26[2], 0.85F);
                  }
                  break;
               }
               case bf.ui.MachineScreenLayout.D_BAR: {
                  float[] var29 = bf.ui.UiTheme.rgba(var14.s0[var18] != null ? var14.s0[var18] : "powerArc");
                  this.ui.meter(var19, var20, var21, Math.max(6.0F, var22), var14.f0[var18], var29);
                  if (var14.s0[var18] != null && !var14.s0[var18].startsWith("#")) {
                     this.ui.text(var19, var20 - 12.0F * var23, var14.s0[var18], var29[0], var29[1], var29[2], 1.0F, var23 * 0.8F);
                  }
                  break;
               }
               case bf.ui.MachineScreenLayout.D_ARROW: {
                  float[] var30 = bf.ui.UiTheme.rgba(var14.s0[var18] != null ? var14.s0[var18] : "abyssalCryo");
                  this.ui.meter(var19, var20 + var22 / 2.0F - 3.5F, var21, 7.0F, var14.f0[var18], var30);
                  this.ui.text(var19 + var21 - 40.0F * var23, var20 + 4.0F, Math.round(var14.f0[var18] * 100.0F) + "%", var30[0], var30[1], var30[2], 1.0F, var23 * 0.7F);
                  break;
               }
               case bf.ui.MachineScreenLayout.D_SLOT: {
                  float[] var31 = bf.ui.UiTheme.rgba("layer3Slot");
                  this.ui.chamferPanel(var19, var20, var21, var22, 1.0F, false);
                  this.ui.rect(var19 + 1.0F, var20 + 1.0F, var21 - 2.0F, var22 - 2.0F, var31[0], var31[1], var31[2], 1.0F);
                  if (var14.s0[var18] != null && !var14.s0[var18].isEmpty()) {
                     this.ui.text(var19 + 4.0F, var20 + var22 - 12.0F * var23, var14.s0[var18], 0.8F, 0.82F, 0.85F, 1.0F, var23 * 0.7F);
                     if (var14.f1[var18] > 0.0F) {
                        this.ui.textC(var19 + var21 - 10.0F, var20 + 4.0F, "x" + (int)var14.f1[var18], Ui2D.CERAMIC[0], Ui2D.CERAMIC[1], Ui2D.CERAMIC[2], 1.0F, var23 * 0.7F);
                     }
                  }
                  break;
               }
               case bf.ui.MachineScreenLayout.D_PILL: {
                  float[] var32 = bf.ui.UiTheme.rgba(var14.s1[var18] != null ? var14.s1[var18] : "runningOk");
                  this.ui.statusPill(var19, var20, var14.s0[var18], var14.s0[var18] != null ? var14.s0[var18] : "", var32, var23);
                  break;
               }
               case bf.ui.MachineScreenLayout.D_METRIC: {
                  float[] var33 = bf.ui.UiTheme.rgba("lumenCurrent");
                  float[] var34 = bf.ui.UiTheme.rgba("borderSubtle");
                  this.ui.text(var19, var20, var14.s1[var18] != null ? var14.s1[var18] : "", var34[0], var34[1], var34[2], 1.0F, var23 * 0.75F);
                  this.ui.text(var19, var20 + 11.0F * var23, var14.s0[var18] != null ? var14.s0[var18] : "", var33[0], var33[1], var33[2], 1.0F, var23 * 0.85F);
                  break;
               }
               case bf.ui.MachineScreenLayout.D_TOGGLE: {
                  boolean var35 = var14.f0[var18] > 0.5F;
                  this.ui.toggleSwitch(var19, var20, var21, Math.max(6.0F, var22), var35);
                  break;
               }
               case bf.ui.MachineScreenLayout.D_BORDER: {
                  float[] var36 = bf.ui.UiTheme.rgba("borderStrong");
                  this.ui.chamferPanel(var19, var20, var21, var22, 1.0F, false);
                  this.ui.text(var19 + 8.0F, var20 + 6.0F, var14.s0[var18] != null ? var14.s0[var18] : "", var36[0], var36[1], var36[2], 1.0F, var23 * 0.75F);
               }
            }
         }

         this.ui.textC(var16 + 720.0F * var15, var17 + 770.0F * var15, "[E] CLOSE", Ui2D.BORDER_STRONG[0], Ui2D.BORDER_STRONG[1], Ui2D.BORDER_STRONG[2], 1.0F, var23 * 0.75F);
         return true;
      }
   }

   private void drawMachinePanel(int var1, int var2, GameState var3, World var4, float var5) {
      int var6 = var3.machineX;
      int var7 = var3.machineY;
      int var8 = var3.machineZ;
      int var9 = var4.getBlock(var6, var7, var8);
      ElectricalSystem var10 = var4.electrical;
      if (var9 > 0 && var10 != null && var10.isGridBlock(var9)) {
         ElectricalSystem.MachineDef var11 = var10.machineDef(var9);
         // v5.7 (spec 6.4): render the JSON-authored modular machine screen when
         // one exists; fall back to the legacy hardcoded panel otherwise.
         if (var11 != null && this.drawMachineScreenJson(var1, var2, var5, var11, var10, var6, var7, var8)) {
            return;
         }
         ElectricalSystem.MachineState var12 = var10.machineState.get(ElectricalSystem.key(var6, var7, var8));
         float var13 = Math.min((float)var1 - 60.0F, 560.0F * var5);
         float var14 = 226.0F * var5;
         float var15 = (float)var1 / 2.0F - var13 / 2.0F;
         float var16 = (float)var2 / 2.0F - var14 / 2.0F;
         this.ui.plate(var15, var16, var13, var14, 10.0F * var5);
         this.ui.hazardStripes(var15 + 10.0F * var5, var16 + 6.0F * var5, var13 - 20.0F * var5, 8.0F * var5);
         this.ui
            .textC(
               (float)var1 / 2.0F, var16 + 26.0F * var5, Blocks.name(var9).toUpperCase(), Ui2D.VOLTAGE[0], Ui2D.VOLTAGE[1], Ui2D.VOLTAGE[2], 1.0F, var5 * 1.05F
            );
         boolean var17 = var10.isCellEnergized(var6, var7, var8);
         float var18 = var4.powerAt(var6, var7, var8);
         String var19 = (var17 ? "ONLINE" : "DARK - NO POWER")
            + (var18 > 0.01F ? String.format("  |  LOAD %.2f", var18) : "")
            + (var11 != null && var11.watts > 0 ? "  |  DRAW " + var11.watts + " W" : "");
         this.ui
            .text(
               var15 + 14.0F * var5,
               var16 + 44.0F * var5,
               var19,
               var17 ? Ui2D.CYAN[0] : Ui2D.HAZARD[0],
               var17 ? Ui2D.CYAN[1] : Ui2D.HAZARD[1],
               var17 ? Ui2D.CYAN[2] : Ui2D.HAZARD[2],
               1.0F,
               var5 * 0.75F
            );
         float var20 = var16 + 62.0F * var5;
         this.ui.screenPanel(var15 + 12.0F * var5, var20, var13 * 0.5F - 16.0F * var5, 92.0F * var5);
         String var21 = var12 != null && var12.inCount > 0 ? itemName(var12.inKey) + " x" + var12.inCount : "INPUT: EMPTY";
         String var22 = var12 != null && var12.outCount > 0 ? itemName(var12.outKey) + " x" + var12.outCount : "OUTPUT: EMPTY";
         this.ui.text(var15 + 20.0F * var5, var20 + 10.0F * var5, var21, 0.85F, 0.87F, 0.9F, 1.0F, var5 * 0.7F);
         this.ui.text(var15 + 20.0F * var5, var20 + 30.0F * var5, var22, 0.85F, 0.87F, 0.9F, 1.0F, var5 * 0.7F);
         if (var12 != null && var12.active != null) {
            float var23 = Math.clamp((float)var12.progress / (float)Math.max(1, var12.active.ticks), 0.0F, 1.0F);
            this.ui.meter(var15 + 20.0F * var5, var20 + 52.0F * var5, var13 * 0.5F - 36.0F * var5, 7.0F * var5, var23, Ui2D.VOLTAGE);
            this.ui
               .text(
                  var15 + 20.0F * var5,
                  var20 + 66.0F * var5,
                  "PROCESSING " + itemName(var12.active.outKey).toUpperCase() + "  " + Math.round(var23 * 100.0F) + "%",
                  Ui2D.VOLTAGE[0],
                  Ui2D.VOLTAGE[1],
                  Ui2D.VOLTAGE[2],
                  1.0F,
                  var5 * 0.62F
               );
         } else {
            this.ui.text(var15 + 20.0F * var5, var20 + 56.0F * var5, "IDLE - no active recipe", 0.5F, 0.52F, 0.56F, 1.0F, var5 * 0.62F);
         }

         float var28 = var15 + var13 * 0.5F + 4.0F * var5;
         float var24 = var13 * 0.5F - 16.0F * var5;
         this.ui.screenPanel(var28, var20, var24, 92.0F * var5);
         this.ui.text(var28 + 8.0F * var5, var20 + 8.0F * var5, "HOW TO OPERATE", Ui2D.CYAN[0], Ui2D.CYAN[1], Ui2D.CYAN[2], 1.0F, var5 * 0.62F);
         String var25 = var11 != null && !var11.hint.isEmpty() ? var11.hint : "Wire this machine into a powered grid, then load inputs.";
         int var26 = Math.max(24, (int)(var24 / (5.2F * var5 * 0.6F)));
         int var27 = var25.length() > var26 && var26 > 0 ? var25.lastIndexOf(32, var26) : -1;
         this.ui.text(var28 + 8.0F * var5, var20 + 26.0F * var5, var27 > 0 ? var25.substring(0, var27) : var25, 0.78F, 0.8F, 0.84F, 1.0F, var5 * 0.6F);
         if (var27 > 0) {
            this.ui
               .text(
                  var28 + 8.0F * var5,
                  var20 + 42.0F * var5,
                  var25.substring(var27 + 1).length() > var26 ? var25.substring(var27 + 1, var27 + 1 + var26) : var25.substring(var27 + 1),
                  0.78F,
                  0.8F,
                  0.84F,
                  1.0F,
                  var5 * 0.6F
               );
         }

         this.ui
            .text(
               var15 + 14.0F * var5,
               var16 + var14 - 40.0F * var5,
               "1 LOAD HELD ITEM     2 EXTRACT OUTPUT     E / ESC CLOSE",
               Ui2D.CERAMIC[0],
               Ui2D.CERAMIC[1],
               Ui2D.CERAMIC[2],
               0.95F,
               var5 * 0.62F
            );
         this.ui.text(var15 + 14.0F * var5, var16 + var14 - 24.0F * var5, var10.telemetry(), 0.5F, 0.55F, 0.62F, 1.0F, var5 * 0.55F);
      } else {
         var3.machineOpen = false;
      }
   }

   private static String itemName(String var0) {
      if (var0 != null && !var0.isEmpty()) {
         int var1 = ItemRegistry.get().resolve(var0);
         return var1 > 0 ? ItemRegistry.get().name(var1) : var0.replace('_', ' ');
      } else {
         return "?";
      }
   }

   private void drawLatheOverlay(int var1, int var2, GameState var3, Player var4, float var5) {
      float var6 = Math.min((float)(var1 - 40), 780.0F * var5);
      float var7 = 300.0F * var5;
      float var8 = (float)var1 / 2.0F - var6 / 2.0F;
      float var9 = (float)var2 / 2.0F - var7 / 2.0F;
      this.ui.plate(var8, var9, var6, var7, 10.0F * var5);
      this.ui.hazardStripes(var8 + 10.0F * var5, var9 + 6.0F * var5, var6 - 20.0F * var5, 8.0F * var5);
      this.ui.textC((float)var1 / 2.0F, var9 + 26.0F * var5, "ARC CALIBRATION LATHE", Ui2D.VOLTAGE[0], Ui2D.VOLTAGE[1], Ui2D.VOLTAGE[2], 1.0F, var5 * 1.1F);
      ItemStack var10 = null;
      int var11 = var3.inventory.heldId(var3.slot);
      if (var11 >= 1000) {
         var10 = var3.inventory.held(var3.slot);
      }

      float var12 = var8 + 14.0F * var5;
      float var13 = var9 + 46.0F * var5;
      float var14 = var6 * 0.3F;
      this.ui.screenPanel(var12, var13, var14, var7 - 70.0F * var5);
      if (var10 != null && !var10.isEmpty()) {
         ItemIcons.draw(this.ui, var12 + var14 / 2.0F - 22.0F * var5, var13 + 12.0F * var5, 44.0F * var5, var11, -1, -1, -1);
         String var15 = ItemRegistry.get().name(var11);
         this.ui.textC(var12 + var14 / 2.0F, var13 + 62.0F * var5, var15, Ui2D.CERAMIC[0], Ui2D.CERAMIC[1], Ui2D.CERAMIC[2], 1.0F, var5 * 0.8F);
         this.ui
            .textC(
               var12 + var14 / 2.0F,
               var13 + 76.0F * var5,
               "CALIBRATION +" + var10.enhLevel + " / +20",
               Ui2D.VOLTAGE[0],
               Ui2D.VOLTAGE[1],
               Ui2D.VOLTAGE[2],
               1.0F,
               var5 * 0.9F
            );
         this.ui
            .textC(
               var12 + var14 / 2.0F,
               var13 + 88.0F * var5,
               WeaponMk.MK_LABELS[Math.clamp((long)var10.mk, 0, 3)],
               Ui2D.BRASS[0],
               Ui2D.BRASS[1],
               Ui2D.BRASS[2],
               1.0F,
               var5 * 0.72F
            );
         this.ui.meter(var12 + 10.0F * var5, var13 + 96.0F * var5, var14 - 20.0F * var5, 8.0F * var5, (float)var10.pity / 10.0F, Ui2D.CYAN);
         this.ui
            .textC(
               var12 + var14 / 2.0F,
               var13 + 110.0F * var5,
               "CALIBRATION CHARGE " + var10.pity + "/10",
               Ui2D.CYAN[0],
               Ui2D.CYAN[1],
               Ui2D.CYAN[2],
               0.9F,
               var5 * 0.7F
            );
      } else {
         this.ui.textC(var12 + var14 / 2.0F, var13 + 40.0F * var5, "HOLD A WEAPON", Ui2D.HAZARD[0], Ui2D.HAZARD[1], Ui2D.HAZARD[2], 1.0F, var5 * 0.8F);
         this.ui.textC(var12 + var14 / 2.0F, var13 + 56.0F * var5, "IN THE HOTBAR", Ui2D.HAZARD[0], Ui2D.HAZARD[1], Ui2D.HAZARD[2], 1.0F, var5 * 0.8F);
      }

      float var25 = var8 + var6 * 0.33F;
      float var16 = var6 * 0.34F;
      this.ui.screenPanel(var25, var13, var16, var7 - 70.0F * var5);
      this.ui.text(var25 + 8.0F * var5, var13 + 8.0F * var5, "SUBSTAT MATRIX", Ui2D.CYAN[0], Ui2D.CYAN[1], Ui2D.CYAN[2], 1.0F, var5 * 0.8F);
      if (var10 != null) {
         int var17 = Enhancement.slotsAt(var10.enhLevel);

         for (int var18 = 0; var18 < 4; var18++) {
            float var19 = var13 + 26.0F * var5 + (float)(var18 * 34) * var5;
            if (var18 >= var17) {
               this.ui
                  .text(
                     var25 + 10.0F * var5,
                     var19 + 6.0F * var5,
                     "SLOT " + (var18 + 1) + " LOCKED (+" + 4 * (var18 + 1) + ")",
                     0.5F,
                     0.52F,
                     0.56F,
                     0.8F,
                     var5 * 0.66F
                  );
            } else {
               int var20 = var10.subKind[var18];
               if (var20 == 0) {
                  this.ui.text(var25 + 10.0F * var5, var19 + 6.0F * var5, "SLOT " + (var18 + 1) + " UNROLLED", 0.5F, 0.52F, 0.56F, 0.8F, var5 * 0.66F);
               } else {
                  Enhancement.Stat var21 = Enhancement.Stat.values()[var20 - 1];
                  float var22 = (var10.subVal[var18] - var21.min) / (var21.max - var21.min);
                  float[] var23 = var22 >= 0.999F
                     ? new float[]{1.0F, 0.84F, 0.35F}
                     : (var22 >= 0.85F ? Ui2D.VOLTAGE : (var22 >= 0.72F ? Ui2D.CYAN : new float[]{0.55F, 0.57F, 0.6F}));
                  this.ui.text(var25 + 10.0F * var5, var19, var21.label, var23[0], var23[1], var23[2], 1.0F, var5 * 0.7F);
                  String var24 = var21 != Enhancement.Stat.CRIT_RATE && var21 != Enhancement.Stat.CRIT_DMG
                     ? String.format("+%.1f%%", var10.subVal[var18] * 100.0F)
                     : String.format("+%.1f%%", var10.subVal[var18] * 100.0F);
                  this.ui.text(var25 + var16 - 62.0F * var5, var19, var24, var23[0], var23[1], var23[2], 1.0F, var5 * 0.7F);
                  this.ui.meter(var25 + 10.0F * var5, var19 + 9.0F * var5, var16 - 20.0F * var5, 6.0F * var5, Math.clamp(var22, 0.0F, 1.0F), var23);
                  if (Enhancement.pinned(var10, var18)) {
                     this.ui.text(var25 + var16 - 14.0F * var5, var19 - 2.0F * var5, "PIN", Ui2D.BRASS[0], Ui2D.BRASS[1], Ui2D.BRASS[2], 1.0F, var5 * 0.62F);
                  }

                  if (var3.latheBefore != null && var3.latheBefore.subKind[var18] != 0 && var3.latheBefore.subKind[var18] != var20) {
                     this.ui.text(var25 + var16 / 2.0F, var19 + 9.0F * var5, "->", 1.0F, 1.0F, 1.0F, 0.9F, var5 * 0.7F);
                  }
               }
            }
         }
      }

      float var26 = var8 + var6 * 0.69F;
      float var27 = var6 * 0.29F;
      this.ui.screenPanel(var26, var13, var27, var7 - 70.0F * var5);
      String[] var28 = new String[]{
         "E  ENHANCE +1", "R  REFORGE", "K  KEEP NEW", "V  REVERT OLD", "P  MAGNETIC PIN", "O  OVERCLOCK SURGE", "B  BREAKER RESET", "X  CLOSE"
      };
      this.ui.text(var26 + 8.0F * var5, var13 + 8.0F * var5, "CONTROLS", Ui2D.CYAN[0], Ui2D.CYAN[1], Ui2D.CYAN[2], 1.0F, var5 * 0.8F);

      for (int var29 = 0; var29 < var28.length; var29++) {
         this.ui.text(var26 + 8.0F * var5, var13 + 22.0F * var5 + (float)(var29 * 14) * var5, var28[var29], 0.85F, 0.86F, 0.9F, 0.95F, var5 * 0.66F);
      }

      if (var3.latheSurge) {
         this.ui.toggleSwitch(var26 + var27 - 44.0F * var5, var13 + var7 - 108.0F * var5, 34.0F * var5, 14.0F * var5, true);
         this.ui
            .text(var26 + 8.0F * var5, var13 + var7 - 100.0F * var5, "SURGE ARMED 2.5x", Ui2D.HAZARD[0], Ui2D.HAZARD[1], Ui2D.HAZARD[2], 1.0F, var5 * 0.66F);
      }

      if (var3.latheBefore != null) {
         this.ui
            .text(var26 + 8.0F * var5, var13 + var7 - 84.0F * var5, "PENDING ROLL: K/V", Ui2D.VOLTAGE[0], Ui2D.VOLTAGE[1], Ui2D.VOLTAGE[2], 1.0F, var5 * 0.66F);
      }
   }

   private void drawCompass(int var1, int var2, float var3, World var4, Player var5, Mob var6) {
      float var7 = 300.0F * Math.max(1.0F, (float)var2 / 620.0F);
      float var8 = (float)var1 / 2.0F - var7 / 2.0F;
      float var9 = 8.0F;
      this.panelTac(var8, var9, var7, 18.0F, CYAN, 0.62F);
      float var10 = Bearing.heading((double)var5.yaw);
      float var11 = var7 / 120.0F;

      for (int var12 = 0; var12 < 360; var12 += 15) {
         float var13 = wrapDeg((float)var12 - var10);
         if (!(Math.abs(var13) > 60.0F)) {
            float var14 = (float)var1 / 2.0F + var13 * var11;
            boolean var15 = var12 % 90 == 0;
            this.ui.rect(var14, var9 + (float)(var15 ? 3 : 6), 1.0F, var15 ? 8.0F : 5.0F, 1.0F, 1.0F, 1.0F, var15 ? 0.95F : 0.5F);
            if (var15) {
               String var16 = var12 == 0 ? "N" : (var12 == 90 ? "E" : (var12 == 180 ? "S" : "W"));
               this.ui.textC(var14, var9 + 11.0F, var16, CYAN[0], CYAN[1], CYAN[2], 1.0F, var3 * 0.62F);
            }
         }
      }

      this.ui.rect((float)var1 / 2.0F - 0.5F, var9 + 2.0F, 1.0F, 6.0F, 1.0F, 0.95F, 0.6F, 0.9F);
      boolean var32 = GameState.difficulty < 2;
      double var33 = 0.0;
      double var34 = 0.0;
      String var17 = null;
      if (var6 != null && !var6.dead) {
         boolean var18 = var6.stealthyBoss() && GameState.difficulty >= 2;
         if (!var18) {
            var33 = var6.x;
            var34 = var6.z;
            var17 = "BOSS";
         }
      }

      if (var17 == null && var4 != null) {
         double var35 = Double.MAX_VALUE;

         for (int[] var21 : var4.getFoundryCenters()) {
            if (!GameState.defeatedFoundries.contains(packArena(var21))) {
               double var22 = ((double)var21[0] - var5.x) * ((double)var21[0] - var5.x) + ((double)var21[2] - var5.z) * ((double)var21[2] - var5.z);
               if (var22 < var35) {
                  var35 = var22;
                  var33 = (double)var21[0];
                  var34 = (double)var21[2];
                  var17 = "FORGE";
               }
            }
         }

         for (int[] var38 : var4.getForgeCenters()) {
            if (!GameState.defeatedForges.contains(packArena(var38))) {
               double var40 = ((double)var38[0] - var5.x) * ((double)var38[0] - var5.x) + ((double)var38[2] - var5.z) * ((double)var38[2] - var5.z);
               if (var40 < var35) {
                  var35 = var40;
                  var33 = (double)var38[0];
                  var34 = (double)var38[2];
                  var17 = "HALL";
               }
            }
         }
      }

      boolean var36 = var32 && var17 != null;
      double var19 = var36 ? var33 - var5.x : -var5.x;
      double var39 = var36 ? var34 - var5.z : -var5.z;
      float var23 = Bearing.worldBearing(var19, var39);
      float var24 = wrapDeg(var23 - var10);
      float var25 = (float)var1 / 2.0F + Math.clamp(var24, -60.0F, 60.0F) * var11;
      float[] var26 = var36 ? WHITE : CYAN;
      this.ui.rect(var25 - 1.5F, var9 + 13.0F, 3.0F, 3.0F, var26[0], var26[1], var26[2], 0.95F);
      if (Math.abs(var24) > 60.0F) {
         this.ui.rect(var25 - 1.0F, var9 + 15.5F, 2.0F, 2.0F, var26[0], var26[1], var26[2], 0.7F);
      }

      if (var36) {
         double var27 = Math.sqrt(var19 * var19 + var39 * var39);
         double var29 = var17 == null || !var17.equals("FORGE") && !var17.equals("HALL")
            ? (var6 != null ? var6.y - var5.y : 0.0)
            : arenaY(var4, var33, var34) - var5.y;
         String var31 = var29 > 2.0 ? "^" : (var29 < -2.0 ? "v" : "-");
         this.ui.textC((float)var1 / 2.0F, var9 + 22.0F, var17 + " " + (int)var27 + "M " + var31, 1.0F, 0.95F, 0.6F, 0.95F, var3 * 0.62F);
      }
   }

   private static long packArena(int[] var0) {
      return (long)var0[0] << 32 ^ (long)var0[2] & 4294967295L;
   }

   private static double arenaY(World var0, double var1, double var3) {
      if (var0 == null) {
         return 0.0;
      } else {
         for (int[] var6 : var0.getFoundryCenters()) {
            if (var6[0] == (int)var1 && var6[2] == (int)var3) {
               return (double)var6[1];
            }
         }

         for (int[] var8 : var0.getForgeCenters()) {
            if (var8[0] == (int)var1 && var8[2] == (int)var3) {
               return (double)var8[1];
            }
         }

         return 0.0;
      }
   }

   private static float wrapDeg(float var0) {
      return ((var0 + 180.0F) % 360.0F + 360.0F) % 360.0F - 180.0F;
   }

   public void setManagerAsync(boolean var1) {
      this.managerAsync = var1;
   }

   private boolean managerAsync() {
      return this.managerAsync;
   }

   public void setDropsLive(int var1) {
      this.dropsLive = var1;
   }

   private static MobManager liveMobs() {
      try {
         if (!F3_MOBS_TRIED) {
            F3_MOBS_TRIED = true;
            F3_MOBS_FIELD = bf.Main.class.getDeclaredField("mobs");
            F3_MOBS_FIELD.setAccessible(true);
         }

         if (F3_MOBS_FIELD != null) {
            return (MobManager)F3_MOBS_FIELD.get(null);
         }
      } catch (Throwable var1) {
         F3_MOBS_FIELD = null;
      }

      return null;
   }

   public void setStats(Renderer var1) {
      this.rtRef = var1;
      this.lastTris = var1.lastTriCount;
      this.lastChunks = var1.chunksDrawn();
   }

   /** v5.8 GUIDE PANEL: the old controls panel was a bare all-caps text list
    * ("the guide UI only has text on them"). It is now a structured two-column
    * guide: section headers with accent bars, an ICON on every row (atlas tool /
    * block tiles), and real key chips - the same visual language as the rest of
    * the HUD. */
   public void renderControls(int var1, int var2, World var3, Player var4) {
      this.ui.begin(var1, var2);
      float var5 = Math.max(1.4F, (float)var2 / 560.0F);
      float var6 = 560.0F;
      // v5.9.1: 296 -> 348 - two extra rows (ALT frees mouse, CODEX pointer)
      // overflowed the old panel at 1080p+ UI scales.
      float var7 = 348.0F;
      float var8 = (float)var1 - var6 - 12.0F;
      float var9 = 12.0F;
      this.panelTac(var8, var9, var6, var7, NEUTRAL, 0.82F);
      this.ui.text(var8 + 12.0F, var9 + 8.0F, "FIELD GUIDE", AMBER[0], AMBER[1], AMBER[2], 1.0F, var5);
      this.ui.rect(var8 + 12.0F, var9 + 21.0F, 120.0F, 1.0F, CYAN[0], CYAN[1], CYAN[2], 0.8F);
      this.ui.text(var8 + var6 - 12.0F - this.ui.textWidth("C / H / ESC - CLOSE", var5 * 0.7F), var9 + 9.0F, "C / H / ESC - CLOSE", 0.55F, 0.58F, 0.64F, 0.9F, var5 * 0.7F);
      int var10 = this.iconLayerSword();
      int var11 = this.iconLayerPick();
      int var12 = bf.game.BlockRegistry.get().def(103).layerSide;
      int var13 = bf.game.BlockRegistry.get().def(22).layerTop;
      int var14 = bf.game.BlockRegistry.get().def(168).layerSide;
      float var15 = var9 + 30.0F;
      float var16 = var8 + 12.0F;
      float var17 = var6 / 2.0F - 20.0F;
      // v5.9.1: key chips read the LIVE bind table (rebinding updates them).
      String varKbMove = (Keybinds.keyName(Keybinds.key(Keybinds.InputAction.FORWARD)) + Keybinds.keyName(Keybinds.key(Keybinds.InputAction.LEFT)) + Keybinds.keyName(Keybinds.key(Keybinds.InputAction.BACK)) + Keybinds.keyName(Keybinds.key(Keybinds.InputAction.RIGHT)));
      if (varKbMove.length() > 12) {
         varKbMove = varKbMove.substring(0, 12);
      }

      var15 = this.guideSection(var16, var15, var17, "MOVEMENT", var5);
      var15 = this.guideRow(var16, var15, var17, var14, "MOVE", varKbMove, var5);
      var15 = this.guideRow(var16, var15, var17, var14, "JUMP / SWIM UP", Keybinds.keyName(Keybinds.key(Keybinds.InputAction.JUMP)), var5);
      var15 = this.guideRow(var16, var15, var17, var14, "SPRINT", Keybinds.keyName(Keybinds.key(Keybinds.InputAction.SPRINT)), var5);
      var15 = this.guideRow(var16, var15, var17, var14, "SNEAK", Keybinds.keyName(Keybinds.key(Keybinds.InputAction.SNEAK)), var5);
      var15 = this.guideRow(var16, var15, var17, var14, "STEP ASSIST", Keybinds.keyName(Keybinds.key(Keybinds.InputAction.STEP_ASSIST)), var5);
      var15 = this.guideRow(var16, var15, var17, var14, "FLY (CREATIVE)", Keybinds.keyName(Keybinds.key(Keybinds.InputAction.FLY)), var5);
      var15 = this.guideRow(var16, var15, var17, var14, "ALT FREES MOUSE", "ALT", var5);
      float var18 = var9 + 30.0F;
      float var19 = var8 + var6 / 2.0F + 8.0F;
      var18 = this.guideSection(var19, var18, var17, "COMBAT", var5);
      var18 = this.guideRow(var19, var18, var17, var10, "ATTACK / MINE", "LMB", var5);
      var18 = this.guideRow(var19, var18, var17, var10, "DODGE (I-FRAMES)", Keybinds.keyName(Keybinds.key(Keybinds.InputAction.DODGE)), var5);
      var18 = this.guideRow(var19, var18, var17, var10, "HOTBAR SLOT", "1-9 / WHEEL", var5);
      var18 = this.guideSection(var19, var18, var17, "BUILD", var5);
      var18 = this.guideRow(var19, var18, var17, var11, "PLACE BLOCK", "RMB", var5);
      var18 = this.guideRow(var19, var18, var17, var11, "PICK BLOCK", "MMB", var5);
      var18 = this.guideRow(var19, var18, var17, var11, "BLOCK SHAPES", Keybinds.keyName(Keybinds.key(Keybinds.InputAction.SHAPE)), var5);
      var18 = this.guideSection(var19, var18, var17, "SURVIVE", var5);
      var18 = this.guideRow(var19, var18, var17, var12, "HELD TORCH LIGHTS THE DARK", "HOLD IT", var5);
      var18 = this.guideRow(var19, var18, var17, var13, "INVENTORY + CRAFTING", Keybinds.keyName(Keybinds.key(Keybinds.InputAction.INVENTORY)), var5);
      var18 = this.guideRow(var19, var18, var17, var13, "CONSOLE", Keybinds.keyName(Keybinds.key(Keybinds.InputAction.CONSOLE)), var5);
      var18 = this.guideRow(var19, var18, var17, var13, "REWIND TIME (HOLD)", Keybinds.keyName(Keybinds.key(Keybinds.InputAction.REWIND)), var5);
      var18 = this.guideRow(var19, var18, var17, var13, "MENU / SETTINGS", "ESC", var5);
      float var20 = Math.max(var15, var18);
      this.ui.rect(var8 + 12.0F, var20 + 2.0F, var6 - 24.0F, 1.0F, AMBER[0] * 0.5F, AMBER[1] * 0.5F, AMBER[2] * 0.5F, 0.7F);
      this.ui.text(var8 + 12.0F, var20 + 8.0F, "POISE BREAKS STAGGER - DODGE PAYS OFF", 1.0F, 0.85F, 0.6F, 0.95F, var5 * 0.8F);
      this.ui.text(var8 + 12.0F, var20 + 20.0F, "ESC MENU > GUIDE / CODEX = FULL MANUAL + IMAGES", 0.55F, 0.72F, 0.78F, 0.95F, var5 * 0.8F);
      this.ui.text(var8 + 12.0F, var20 + 32.0F, "F1 HUD   F3 DEBUG   F4 VIEWS   F2 SHOT   F11 FULL", 0.55F, 0.58F, 0.64F, 0.9F, var5 * 0.8F);
      this.ui.end();
   }

   private int iconLayerSword() {
      for (bf.game.Tools.Def var1 : bf.game.Tools.all()) {
         if (var1.kind == bf.game.Tools.Kind.SWORD) {
            return var1.layer;
         }
      }

      return -1;
   }

   private int iconLayerPick() {
      for (bf.game.Tools.Def var1 : bf.game.Tools.all()) {
         if (var1.kind == bf.game.Tools.Kind.PICKAXE) {
            return var1.layer;
         }
      }

      return -1;
   }

   private float guideSection(float var1, float var2, float var3, String var4, float var5) {
      this.ui.rect(var1, var2 + 2.0F, 3.0F, 9.0F * var5, CYAN[0], CYAN[1], CYAN[2], 0.9F);
      this.ui.text(var1 + 8.0F, var2, var4, AMBER[0], AMBER[1], AMBER[2], 1.0F, var5 * 0.9F);
      this.ui.rect(var1, var2 + 11.0F * var5, var3, 1.0F, 0.2F, 0.22F, 0.26F, 0.8F);
      return var2 + 17.0F * var5;
   }

   private float guideRow(float var1, float var2, float var3, int var4, String var5, String var6, float var7) {
      if (var4 >= 0) {
         this.ui.iconFlat(var1 + 1.0F, var2, 11.0F * var7, var4);
      } else {
         this.ui.rect(var1 + 1.0F, var2, 11.0F * var7, 11.0F * var7, 0.16F, 0.17F, 0.2F, 0.9F);
      }

      this.ui.text(var1 + 16.0F * var7, var2 + 1.0F * var7, var5, 0.82F, 0.86F, 0.92F, 0.95F, var7 * 0.85F);
      float var8 = this.ui.textWidth(var6, var7 * 0.8F);
      float var9 = var1 + var3 - var8 - 10.0F * var7;
      this.ui.rect(var9, var2 - 1.0F, var8 + 8.0F * var7, 12.0F * var7, 0.1F, 0.11F, 0.13F, 0.95F);
      this.ui.rect(var9, var2 - 1.0F, var8 + 8.0F * var7, 1.0F, 0.35F, 0.38F, 0.44F, 0.9F);
      this.ui.textC(var9 + var8 / 2.0F + 4.0F * var7, var2 + 0.5F * var7, var6, 0.95F, 0.97F, 1.0F, 0.95F, var7 * 0.8F);
      return var2 + 15.0F * var7;
   }

   public void renderConsole(Console var1, int var2, int var3) {
      if (var1.open || !var1.messages.isEmpty()) {
         this.ui.begin(var2, var3);
         float var4 = Math.max(1.4F, (float)var3 / 560.0F);
         float var5 = (float)Math.min(620, var2 - 24);
         int var6 = var1.open ? 10 : 4;
         float var7 = 9.0F * var4;
         List var8 = var1.open ? var1.suggestionView(8) : List.of();
         int var9 = var1.suggestionViewSel(8);
         int var10 = Math.min(8, var8.size());
         boolean var11 = var1.suggestionWindow().size() > 8;
         float var12 = var10 > 0 ? (float)var10 * var7 + 14.0F : 0.0F;
         float var13 = var7 * (float)(var6 + (var1.open ? 2 : 1)) + 12.0F;
         float var14 = 10.0F;
         float var15 = (float)var3 - var13 - 10.0F - var12;
         if (var10 > 0) {
            this.ui.screenPanel(var14, var15, var5, var12);
            float var16 = var15 + 7.0F;

            for (int var17 = 0; var17 < var10; var17++) {
               boolean var18 = var17 == var9;
               if (var18) {
                  this.ui.rect(var14 + 2.0F, var16 - 2.0F, var5 - 4.0F, var7, 0.16F, 0.42F, 0.3F, 0.85F);
               }

               this.ui
                  .text(var14 + 10.0F, var16, (String)var8.get(var17), var18 ? 1.0F : 0.62F, var18 ? 1.0F : 0.78F, var18 ? 0.7F : 0.92F, 0.95F, var4 * 0.9F);
               var16 += var7;
            }

            String var26 = var11
               ? "ARROWS/PAGE NAVIGATE - ENTER RUNS (" + (var9 >= 0 ? var9 + 1 : 1) + "/" + var1.suggestionWindow().size() + ")"
               : "ARROWS NAVIGATE - ENTER RUNS";
            this.ui.text(var14 + var5 - 150.0F * var4, var15 + 7.0F, var26, 0.5F, 0.6F, 0.75F, 0.9F, var4 * 0.55F);
            var15 += var12;
         }

         this.ui.screenPanel(var14, var15, var5, var13);
         this.ui.voltageRail(var14, var15 + 2.0F, var13 - 4.0F);
         int var25 = var1.messages.size();
         int var27 = var1.open ? Math.clamp((long)var1.viewOffset(), 0, Math.max(0, var25 - var6)) : 0;
         float var28 = var15 + 6.0F;

         for (int var19 = Math.max(0, var25 - var6 - var27); var19 < var25 - var27; var19++) {
            String var20 = var1.messages.get(var19);
            if (var20.length() > 92) {
               var20 = var20.substring(0, 92);
            }

            this.ui.text(var14 + 8.0F, var28, var20, Ui2D.CYAN[0] * 0.8F, Ui2D.CYAN[1] * 0.8F, Ui2D.CYAN[2] * 0.8F, 0.95F, var4);
            var28 += var7;
         }

         if (var27 > 0) {
            this.ui.text(var14 + var5 - 84.0F * var4, var15 + 6.0F, "+" + var27 + " OLDER", 0.45F, 0.62F, 0.72F, 0.9F, var4 * 0.55F);
         }

         if (var1.open) {
            boolean var29 = var1.inputValid();
            boolean var30 = !var1.inputText().isEmpty();
            float var21 = var30 ? (var29 ? 0.5F : 0.85F) : Ui2D.CERAMIC[0];
            float var22 = var30 ? (var29 ? 1.0F : 0.35F) : Ui2D.CERAMIC[1];
            float var23 = var30 ? (var29 ? 0.55F : 0.35F) : Ui2D.CERAMIC[2];
            this.ui.text(var14 + 8.0F, var28 + 2.0F, ">", Ui2D.VOLTAGE[0], Ui2D.VOLTAGE[1], Ui2D.VOLTAGE[2], 1.0F, var4);
            String var24 = var1.inputText();
            if (var24.length() > 74) {
               var24 = var24.substring(0, 74);
            }

            // R14 C2: the caret renders AT the edit position (mid-string),
            // blinking like the legacy trailing underscore
            int caret = Math.min(var1.caretIndex(), var24.length());
            boolean blink = System.currentTimeMillis() / 500L % 2L == 0L;
            String caretText = blink
               ? var24.substring(0, caret) + "|" + var24.substring(caret)
               : var24;
            this.ui
               .text(
                  var14 + 8.0F + 36.0F * var4, var28 + 2.0F, caretText, var21, var22, var23, 1.0F, var4
               );
         }

         this.ui.end();
      }
   }
}
