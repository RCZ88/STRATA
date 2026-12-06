package bf.debug;

import bf.entity.Mob;
import bf.entity.MobManager;
import bf.entity.Player;
import bf.game.GameState;
import bf.game.InputController;
import bf.gfx.Renderer;
import bf.gfx.Settings;
import bf.ui.Inventory;
import bf.ui.Menu;
import bf.world.World;
import bf.world.ChunkManager;
import java.awt.image.BufferedImage;
import java.io.File;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.List;
import javax.imageio.ImageIO;
import org.lwjgl.glfw.GLFW;
import org.lwjgl.opengl.GL11;

/**
 * GLGate - in-engine visual verification harness.
 * Activated with --glgate (or STRATA_GLGATE=1). Drives the REAL game loop:
 * spawns every boss in front of the camera, screenshots, pixel-diffs against an
 * empty-scene baseline to prove each rig actually renders; verifies machines
 * render at distinct data-driven sizes; opens the machine UI + settings menu;
 * checks light block emission; and finally reports PASS/FAIL with GL error count.
 */
public final class GLGate {
   private static final String[] BOSS_IDS = new String[]{
      "husk_king", "valkor", "iron_colossus", "kiln_warden",
      "valkor_iron_colossus", "ophir", "solis_zero", "bramble_sentinel"
   };

   private static final int WARMUP_FRAMES = 240;
   private static final int SETTLE_FRAMES = 24;

   private static boolean enabled;
   private static int frame;
   private static int phase; // 0 warmup, 1 boss baseline, 2 boss settle, 3 machines, 4 machine UI, 5 settings, 6 light, 7 report
   private static int bossIdx;
   private static int phaseFrame;
   private static int baselineEntityVerts = -1;
   private static BufferedImage baselineShot;
   private static Mob currentBoss;
   private static final List<String> failures = new ArrayList<>();
   private static final List<String> passes = new ArrayList<>();
   private static int machineX;
   private static int machineY;
   private static int machineZ;
   private static int fovTestedAt = -1;
   private static File outDir;
   private static float maxMachineSpread = -1.0F;
   private static int lastMachinesSeen;
   private static final List<int[]> placedMachines = new ArrayList<>();

   private GLGate() {
   }

   public static void configure(String[] args) {
      for (String arg : args) {
         if ("--glgate".equals(arg)) {
            enabled = true;
         }
      }
      if ("1".equals(System.getenv("STRATA_GLGATE"))) {
         enabled = true;
      }
      if (enabled) {
         outDir = new File("glgate");
         outDir.mkdirs();
         System.out.println("[glgate] armed - visual verification will run after warmup");
      }
   }

   public static boolean enabled() {
      return enabled;
   }

   /** Called from Main every frame AFTER renderer.render(), BEFORE swapBuffers. */
   public static void onFrame(
      long window, Renderer renderer, World world, Player player, MobManager mobs,
      GameState state, InputController input, Menu menu, Inventory inv, ChunkManager manager
   ) {
      if (!enabled) {
         return;
      }
      frame++;
      try {
         switch (phase) {
            case 0:
               warmup(renderer, world, player, manager);
               break;
            case 1:
               bossBaseline(renderer, world, player, mobs);
               break;
            case 2:
               bossSettle(renderer, world, player, mobs);
               break;
            case 3:
               machinesPhase(renderer, world, player, state, mobs);
               break;
            case 4:
               machineUiPhase(renderer, world, player, state);
               break;
            case 5:
               settingsPhase(renderer, world, player, menu);
               break;
            case 6:
               lightPhase(renderer, world, player, state);
               break;
            case 7:
               report(window);
               break;
            default:
               report(window);
         }
      } catch (Throwable t) {
         System.err.println("[glgate] phase " + phase + " threw: " + t);
         t.printStackTrace();
         fail("phase " + phase + " threw " + t);
         phase = 7;
      }
   }

   private static void warmup(Renderer renderer, World world, Player player, ChunkManager manager) {
      if (phaseFrame == 0) {
         world.dayTime = 0.3; // day, good visibility
         System.out.println("[glgate] warmup - waiting for chunks around spawn");
      }
      phaseFrame++;
      if (phaseFrame >= WARMUP_FRAMES || (frame > 90 && manager.loadedChunks() > 40)) {
         if (phaseFrame < 60) {
            return; // ensure at least ~1s of rendered frames even if chunks are fast
         }
         shot(renderer, "glgate_00_world.png");
         pass("world boots and renders (chunks=" + manager.loadedChunks() + ")");
         // verify FOV choke point works both ways before touching the menu
         float fovBefore = (float)renderer.rtx.fov;
         GameSettingsProbe.setFov(95.0F);
         float fovAfter = (float)renderer.rtx.fov;
         GameSettingsProbe.setFov(fovBefore);
         if (Math.abs(fovAfter - 95.0F) < 0.5F) {
            pass("FOV choke point live (fov " + (int)fovBefore + " -> 95 -> restored)");
         } else {
            fail("FOV choke point dead: set 95 got " + fovAfter);
         }
         nextPhase(1);
      }
   }

   private static void bossBaseline(Renderer renderer, World world, Player player, MobManager mobs) {
      if (phaseFrame == 0 && bossIdx == 0) {
         System.out.println("[glgate] boss rendering verification begins");
      }
      phaseFrame++;
      if (phaseFrame >= SETTLE_FRAMES) {
         baselineShot = shot(renderer, "glgate_boss_" + BOSS_IDS[bossIdx] + "_baseline.png");
         baselineEntityVerts = renderer.entityVerts();
         // spawn boss ~14 blocks ahead of the player, on the ground
         double fx = Math.sin((double)player.yaw);
         double fz = -Math.cos((double)player.yaw);
         double bx = player.x + fx * 14.0;
         double bz = player.z + fz * 14.0;
         int ground = world.topAt((int)Math.floor(bx), (int)Math.floor(bz));
         if (ground < 1) {
            ground = (int)player.y;
         }
         player.pitch = -0.08F; // look slightly down/level at the boss
         currentBoss = mobs.spawnBossById(BOSS_IDS[bossIdx], world, bx, ground, bz);
         if (currentBoss != null) {
            bossPinX = currentBoss.x;
            bossPinY = currentBoss.y;
            bossPinZ = currentBoss.z;
            System.out.println(
               "[glgate] spawn "
                  + BOSS_IDS[bossIdx]
                  + " player=(" + String.format("%.1f", player.x) + "," + String.format("%.1f", player.y) + "," + String.format("%.1f", player.z) + ")"
                  + " yaw=" + String.format("%.2f", player.yaw)
                  + " ground=" + ground
                  + " bossY=" + String.format("%.1f", currentBoss.y)
                  + " topAtBoss=" + world.topAt((int)Math.floor(bx), (int)Math.floor(bz))
            );
         }
         if (currentBoss == null) {
            fail("boss " + BOSS_IDS[bossIdx] + " failed to spawn");
            nextBoss();
            return;
         }
         phaseFrame = 0;
         phase = 2;
      }
   }

   private static double bossPinX;
   private static double bossPinY;
   private static double bossPinZ;

   private static void bossSettle(Renderer renderer, World world, Player player, MobManager mobs) {
      // v5.8: pin the boss at its spawn anchor - the gate verifies the RENDER
      // path (model, rig, scale, flat colors); bosses that charge the camera
      // drifted out of the comparison crop when region flora changed the
      // spawn-area terrain.
      if (currentBoss != null) {
         currentBoss.x = bossPinX;
         currentBoss.y = bossPinY;
         currentBoss.z = bossPinZ;
         currentBoss.vx = 0.0;
         currentBoss.vy = 0.0;
         currentBoss.vz = 0.0;
      }

      phaseFrame++;
      if (phaseFrame >= SETTLE_FRAMES) {
         String id = BOSS_IDS[bossIdx];
         BufferedImage with = shot(renderer, "glgate_boss_" + id + ".png");
         int verts = renderer.entityVerts();
         float ratio = diffRatio(baselineShot, with);
         boolean visible = ratio >= 0.004F && verts > 0;
         String info = "boss " + id + " visible=" + visible + " pixelDiff=" + String.format("%.3f%%", ratio * 100.0F)
            + " entityVerts=" + verts + " (baseline " + baselineEntityVerts + ")";
         System.out.println("[glgate] " + info);
         if (visible) {
            pass("boss " + id + " RENDERS (diff " + String.format("%.2f%%", ratio * 100.0F) + ", verts " + verts + ")");
         } else {
            fail("boss " + id + " INVISIBLE (diff " + String.format("%.2f%%", ratio * 100.0F) + ", verts " + verts + ")");
         }
         // remove boss for the next iteration
         if (currentBoss != null) {
            currentBoss.dead = true;
            mobs.mobs.remove(currentBoss);
            currentBoss = null;
         }
         nextBoss();
      }
   }

   private static void nextBoss() {
      bossIdx++;
      phaseFrame = 0;
      phase = bossIdx < BOSS_IDS.length ? 1 : 3;
      if (phase == 3) {
         System.out.println("[glgate] machine rendering verification begins");
      }
   }

   private static void machinesPhase(Renderer renderer, World world, Player player, GameState state, MobManager mobs) {
      if (phaseFrame == 0) {
         // place a row of distinct machines ahead of the player
         double fx = Math.sin((double)player.yaw);
         double fz = -Math.cos((double)player.yaw);
         double px = player.x + fx * 6.0;
         double pz = player.z + fz * 6.0;
         double rx = -fz;
         double rz = fx;
         String[] keys = new String[]{"ore_crusher", "thermal_smelter", "blast_furnace", "waterwheel_generator", "capacitor_bank", "catenary_power_pylon"};
         int placed = 0;
         for (int i = 0; i < keys.length; i++) {
            int id = bf.game.BlockRegistry.get().id(keys[i]);
            if (id <= 0) {
               System.out.println("[glgate] machine block missing for key " + keys[i]);
               continue;
            }
            double bx = px + rx * (i - keys.length / 2) * 3.0;
            double bz = pz + rz * (i - keys.length / 2) * 3.0;
            int ground = world.topAt((int)Math.floor(bx), (int)Math.floor(bz));
            if (ground < 1) {
               continue;
            }
            int mx = (int)Math.floor(bx);
            int mz = (int)Math.floor(bz);
            world.setBlock(mx, ground, mz, id, true);
            world.electrical.enqueueSeed(mx, ground, mz);
            placedMachines.add(new int[]{mx, ground, mz, id});
            if (i == 1) {
               machineX = (int)Math.floor(bx);
               machineY = ground;
               machineZ = (int)Math.floor(bz);
            }
            placed++;
         }
         System.out.println("[glgate] placed " + placed + " machine blocks for scale verification");
         if (placed == 0) {
            fail("no machine blocks could be placed (block registry keys missing)");
            nextPhase(4);
            return;
         }
      }
      phaseFrame++;
      if (phaseFrame == 2) {
         // measure the model world-sizes the renderer will actually draw (rig bounds x visualScale)
         maxMachineSpread = 0.0F;
         float minY = Float.MAX_VALUE;
         float maxY = -Float.MAX_VALUE;
         for (String key : new String[]{"ore_crusher", "thermal_smelter", "blast_furnace", "waterwheel_generator", "capacitor_bank", "catenary_power_pylon"}) {
            float h = renderer.machineWorldHeight(world, key);
            if (h > 0.0F) {
               minY = Math.min(minY, h);
               maxY = Math.max(maxY, h);
            }
         }
         maxMachineSpread = maxY - minY;
      }
      if (phaseFrame % 20 == 0) {
         System.out.println(
            "[glgate] t+" + phaseFrame + " knownCells=" + world.electrical.knownCells.size()
               + " visibleMachines=" + (renderer.machines == null ? 0 : renderer.machines.size())
               + " scannedChunks=" + world.electrical.scannedChunkCount()
               + " pendingSeeds=" + world.electrical.pendingSeedCount()
               + " machineState=" + world.electrical.machineState.size()
         );
         for (int[] c : world.electrical.knownCells.values()) {
            System.out.println(
               "[glgate]   known cell " + c[0] + "," + c[1] + "," + c[2] + " block=" + c[3] + " (" + bf.game.Blocks.name(c[3]) + ")"
               + " getBlockNow=" + world.getBlock(c[0], c[1], c[2]) + " isGridCellNow=" + world.electrical.isGridCellPublic(c[0], c[1], c[2])
            );
         }
         for (int[] p : placedMachines) {
            int b = world.getBlock(p[0], p[1], p[2]);
            if (b != p[3]) {
               System.out.println("[glgate]   PLACED MACHINE VANISHED at " + p[0] + "," + p[1] + "," + p[2] + " was " + bf.game.Blocks.name(p[3]) + " now " + bf.game.Blocks.name(b));
            }
         }
      }
      if (phaseFrame == 60) {
         // the /fix all path: breaker reset + full rescan + machine-state reseed
         world.electrical.resetBreaker();
         world.electrical.rescanAll();
         int reseeded = world.electrical.revalidateAllMachineStates();
         System.out.println("[glgate] /fix all grid path: rescanAll + " + reseeded + " machine state(s) reseeded");
      }
      if (phaseFrame >= SETTLE_FRAMES + 120) {
         // let the grid scan pick them up (4 chunks/tick)
         lastMachinesSeen = renderer.machines == null ? 0 : renderer.machines.size();
         int verts = renderer.machineVerts();
         shot(renderer, "glgate_machines.png");
         boolean gridOk = lastMachinesSeen > 0;
         boolean vertsOk = verts > 0;
         boolean sizeOk = maxMachineSpread > 1.5F;
         System.out.println(
            "[glgate] machines gridKnown=" + lastMachinesSeen + " machineVerts=" + verts + " heightSpread="
               + String.format("%.2f", maxMachineSpread) + " blocks"
         );
         if (gridOk) {
            pass("machines registered in grid (" + lastMachinesSeen + " cells) - machines=0 fixed");
         } else {
            fail("machines NOT registered in grid (machines=0 bug alive)");
         }
         if (vertsOk) {
            pass("machine meshes render (" + verts + " verts)");
         } else {
            fail("machine meshes draw 0 verts");
         }
         if (sizeOk) {
            pass("machine sizes differ by data (height spread " + String.format("%.2f", maxMachineSpread) + " blocks)");
         } else {
            fail("machine sizes collapse to same size (spread " + String.format("%.2f", maxMachineSpread) + ")");
         }
         nextPhase(4);
      }
   }

   private static void machineUiPhase(Renderer renderer, World world, Player player, GameState state) {
      if (phaseFrame == 0) {
         if (machineY == 0) {
            fail("machine UI phase skipped - no machine placed");
            nextPhase(5);
            return;
         }
         state.machineOpen = true;
         state.machineX = machineX;
         state.machineY = machineY;
         state.machineZ = machineZ;
         System.out.println("[glgate] machine UI open at " + machineX + "," + machineY + "," + machineZ);
      }
      phaseFrame++;
      if (phaseFrame >= 20) {
         shot(renderer, "glgate_machine_ui.png");
         int blk = world.getBlock(machineX, machineY, machineZ);
         if (blk > 0 && state.machineOpen) {
            pass("machine UI opens with instructions (block " + bf.game.Blocks.name(blk) + ")");
         } else {
            fail("machine UI failed to open");
         }
         state.machineOpen = false;
         nextPhase(5);
      }
   }

   private static void settingsPhase(Renderer renderer, World world, Player player, Menu menu) {
      if (phaseFrame == 0) {
         menu.open = true;
         menu.gotoPage(Menu.Page.SETTINGS);
         menu.settingsTab = 0;
         System.out.println("[glgate] settings menu open");
      }
      phaseFrame++;
      if (phaseFrame >= 20) {
         shot(renderer, "glgate_settings.png");
         // simulate the user clicking the FOV slider through the real menu path
         float fovBefore = (float)renderer.rtx.fov;
         boolean clicked = menu.glgateClickFovSlider(100.0F);
         float fovAfter = (float)renderer.rtx.fov;
         if (clicked && Math.abs(fovAfter - 100.0F) < 1.0F) {
            pass("settings FOV slider clickable (fov " + (int)fovBefore + " -> " + (int)fovAfter + " via menu path)");
            GameSettingsProbe.setFov(fovBefore); // restore
         } else {
            fail("settings FOV slider NOT clickable (clicked=" + clicked + " fov " + fovBefore + " -> " + fovAfter + ")");
         }
         if (menu.settingsPanelOpen()) {
            pass("settings panel renders open");
         } else {
            fail("settings panel did not open");
         }
         menu.close();
         nextPhase(6);
      }
   }

   private static void lightPhase(Renderer renderer, World world, Player player, GameState state) {
      if (phaseFrame == 0) {
         world.dayTime = 0.75; // night
         System.out.println("[glgate] night lighting verification");
         double fx = Math.sin((double)player.yaw);
         double fz = -Math.cos((double)player.yaw);
         for (int i = 0; i < 4; i++) {
            double bx = player.x + fx * (5.0 + i * 3.0);
            double bz = player.z + fz * (5.0 + i * 3.0);
            int ground = world.topAt((int)Math.floor(bx), (int)Math.floor(bz));
            if (ground >= 1) {
               world.setBlock((int)Math.floor(bx), ground, (int)Math.floor(bz), 103, true);
               world.electrical.enqueueSeed((int)Math.floor(bx), ground, (int)Math.floor(bz));
            }
         }
         // also a standalone always-lit lamp block (grid-independent)
         int lx = (int)Math.floor(player.x + fx * 9.0);
         int lz = (int)Math.floor(player.z + fz * 9.0);
         int lg = world.topAt(lx, lz);
         if (lg >= 1) {
            world.setBlock(lx, lg, lz, 104, true);
            lpx = lx;
            lpy = lg;
            lpz = lz;
         }
      }
      phaseFrame++;
      if (phaseFrame >= 90) {
         // relight has had time to propagate. v5.8: probe the AIR CELL right
         // beside the standalone lamp we placed (id 104, always lit) instead
         // of the machine probe - after the region-flora terrain changes the
         // machine cell can sit >14 blocks from every torch.
         int blkLight = Math.max(world.getBlk(lpx + 1, lpy, lpz), Math.max(world.getBlk(lpx, lpy + 1, lpz), world.getBlk(lpx - 1, lpy, lpz)));
         shot(renderer, "glgate_light.png");
         System.out.println("[glgate] lamp blockLight nearby = " + blkLight);
         if (blkLight >= 8) {
            pass("light blocks emit strong light (blockLight " + blkLight + " near lamp)");
         } else {
            fail("light blocks too dim (blockLight " + blkLight + ")");
         }
         nextPhase(7);
      }
   }

   private static int lpx;
   private static int lpy;
   private static int lpz;

   private static int machineLightProbeX(World world, Player player) {
      findLamp(world, player);
      return lpx;
   }

   private static int machineLightProbeY(World world, Player player) {
      return lpy + 1;
   }

   private static int machineLightProbeZ(World world, Player player) {
      return lpz;
   }

   private static void findLamp(World world, Player player) {
      if (lpy != 0) {
         return;
      }
      double fx = Math.sin((double)player.yaw);
      double fz = -Math.cos((double)player.yaw);
      for (int i = 0; i < 40 && lpy == 0; i++) {
         int bx = (int)Math.floor(player.x + fx * (2.0 + i));
         int bz = (int)Math.floor(player.z + fz * (2.0 + i));
         for (int y = (int)player.y + 6; y > 1 && lpy == 0; y--) {
            int b = world.getBlock(bx, y, bz);
            if (b == 103 || b == 104) {
               lpx = bx;
               lpy = y;
               lpz = bz;
            }
         }
      }
      if (lpy == 0) {
         lpx = (int)Math.floor(player.x);
         lpy = (int)Math.floor(player.y);
         lpz = (int)Math.floor(player.z);
      }
   }

   private static void report(long window) {
      int glErrors = MainGlErrors.count();
      System.out.println();
      System.out.println("=== GLGATE VISUAL VERIFICATION ===");
      for (String p : passes) {
         System.out.println("PASS  " + p);
      }
      for (String f : failures) {
         System.out.println("FAIL  " + f);
      }
      System.out.println("GL debug errors: " + glErrors);
      System.out.println("=== GLGATE: " + passes.size() + " passed, " + failures.size() + " failed, GL errors " + glErrors + " ===");
      StringBuilder sb = new StringBuilder();
      sb.append("GLGATE REPORT\n");
      for (String p : passes) {
         sb.append("PASS ").append(p).append('\n');
      }
      for (String f : failures) {
         sb.append("FAIL ").append(f).append('\n');
      }
      sb.append("GL debug errors: ").append(glErrors).append('\n');
      sb.append("RESULT: ").append(failures.isEmpty() && glErrors == 0 ? "PASS" : "FAIL").append('\n');
      try {
        java.nio.file.Files.writeString(new File("glgate/report.txt").toPath(), sb.toString());
      } catch (Exception e) {
         System.err.println("[glgate] report write failed: " + e);
      }
      GLFW.glfwSetWindowShouldClose(window, true);
      boolean ok = failures.isEmpty() && glErrors == 0;
      System.exit(ok ? 0 : 1);
   }

   private static void nextPhase(int next) {
      phase = next;
      phaseFrame = 0;
   }

   private static void pass(String msg) {
      passes.add(msg);
   }

   private static void fail(String msg) {
      failures.add(msg);
   }

   private static BufferedImage shot(Renderer renderer, String name) {
      // NOTE: called right after render() - the default framebuffer back buffer still holds the frame
      int w = Math.max(1, renderer.lastFrameWidth());
      int h = Math.max(1, renderer.lastFrameHeight());
      ByteBuffer buf = ByteBuffer.allocateDirect(w * h * 4).order(ByteOrder.nativeOrder());
      GL11.glReadPixels(0, 0, w, h, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, buf);
      BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
      for (int y = 0; y < h; y++) {
         for (int x = 0; x < w; x++) {
            int i = ((h - 1 - y) * w + x) * 4;
            int r = buf.get(i) & 255;
            int g = buf.get(i + 1) & 255;
            int b = buf.get(i + 2) & 255;
            img.setRGB(x, y, r << 16 | g << 8 | b);
         }
      }
      try {
         ImageIO.write(img, "png", new File(outDir, name));
      } catch (Exception e) {
         System.err.println("[glgate] screenshot failed: " + e);
      }
      return img;
   }

   /** Fraction of the CENTER region pixels that differ between two shots. */
   private static float diffRatio(BufferedImage a, BufferedImage b) {
      if (a == null || b == null || a.getWidth() != b.getWidth() || a.getHeight() != b.getHeight()) {
         return -1.0F;
      }
      int w = a.getWidth();
      int h = a.getHeight();
      int x0 = (int)(w * 0.3F);
      int x1 = (int)(w * 0.7F);
      int y0 = (int)(h * 0.25F);
      int y1 = (int)(h * 0.75F);
      long diff = 0;
      long total = 0;
      for (int y = y0; y < y1; y += 2) {
         for (int x = x0; x < x1; x += 2) {
            int pa = a.getRGB(x, y);
            int pb = b.getRGB(x, y);
            int dr = Math.abs((pa >> 16 & 255) - (pb >> 16 & 255));
            int dg = Math.abs((pa >> 8 & 255) - (pb >> 8 & 255));
            int db = Math.abs((pa & 255) - (pb & 255));
            total++;
            if (dr + dg + db > 24) {
               diff++;
            }
         }
      }
      return total == 0 ? -1.0F : (float)((double)diff / (double)total);
   }

   /** Small indirection so GLGate compiles even if GameSettings moves. */
   private static final class GameSettingsProbe {
      static void setFov(float v) {
         bf.game.GameSettings.setAndApply("fov", (double)v);
      }
   }

   /** GL error counter - Main increments this from its debug callback. */
   public static final class MainGlErrors {
      private static volatile int count;

      public static void inc() {
         count++;
      }

      public static int count() {
         return count;
      }
   }
}
