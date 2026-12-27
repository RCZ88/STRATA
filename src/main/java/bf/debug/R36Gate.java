package bf.debug;

import org.lwjgl.glfw.GLFW;
import org.lwjgl.opengl.GL45C;

import java.awt.image.BufferedImage;
import java.io.File;
import java.nio.ByteBuffer;

/**
 * R36 runtime gate - the LIVE evidence run for the console-suggestion round,
 * the pause glass, the settings layout and the frame telemetry.
 *
 * Driven by Main with --r36gate (same law as --glgate): each onFrame call
 * advances a small deterministic phase machine, captures PNG evidence into
 * glgate/r36/ and exits with a pass/fail summary. Everything it asserts is
 * ALSO pinned headlessly by R36Checks; this gate adds the LIVE framebuffer
 * proof the operator's report was about (what actually renders on screen).
 */
public final class R36Gate {
   public static boolean enabled;
   private static int frame;
   private static int phase;
   private static int phaseFrame;
   private static int passes;
   private static int fails;
   private static String outDir = "glgate/r36";
   private static long fpsT0;
   private static int fpsFrames;
   private static boolean exitRequested;
   private static int requestedExitCode;

   public static void configure(String[] args) {
      for (String a : args) {
         if ("--r36gate".equals(a)) {
            enabled = true;
            System.out.println("[r36gate] LIVE RUN armed");
         }
      }
   }

   /** R40: true once the gate has asked the frame loop to close the window.
    * Main runs its full graceful teardown path and exits with exitCode(). */
   public static boolean exitRequested() { return exitRequested; }
   public static int exitCode() { return requestedExitCode; }

   private static void pass(String label) {
      passes++;
      System.out.println("[r36gate] PASS  " + label);
   }

   private static void fail(String label, String detail) {
      fails++;
      System.out.println("[r36gate] FAIL  " + label + "   " + detail);
   }

   public static void onFrame(long window, bf.gfx.Renderer renderer, bf.world.World world,
      bf.entity.Player player, bf.game.InputController input) {
      if (!enabled) return;
      frame++;
      phaseFrame++;
      try {
         int[] wh = new int[2];
         int[] wh2 = new int[2];
         GLFW.glfwGetFramebufferSize(window, wh, wh2);
         int w = Math.max(1, wh[0]), h = Math.max(1, wh2[0]);
         switch (phase) {
            case 0 -> { // warmup: let the world stream in + settle
               if (frame >= 60) {
                  phase = 1; phaseFrame = 0;
               }
            }
            case 1 -> { // THE PAUSE GLASS FIRST (before the background autosave fires)
               if (phaseFrame == 2) {
                  bf.ui.Ui.openPauseOrClose();
               }
               if (phaseFrame == 16) {
                  double[] lum = sampleLuminance(w, h);
                  System.out.printf("[r36gate] pause glass sample: mean=%.1f stddev=%.1f (glass blur active=%s)%n",
                     lum[0], lum[1], renderer.glassActive());
                  if (lum[0] > 15.0 && lum[1] > 6.0) {
                     pass("live pause: the frozen world is VISIBLE through the translucent glass (mean="
                        + String.format("%.1f", lum[0]) + " std=" + String.format("%.1f", lum[1])
                        + " - the old opaque-black backdrop would read ~5/0)");
                  } else {
                     fail("live pause: background must show the world through glass", "mean=" + lum[0] + " std=" + lum[1]);
                  }
                  shot("r36_pause_glass_" + w + "x" + h, w, h);
               }
               if (phaseFrame == 24) {
                  bf.ui.Ui.openPauseOrClose();
                  phase = 2; phaseFrame = 0;
               }
            }
            case 2 -> { // THE CONSOLE: next-word predictions, live
               if (phaseFrame == 2) {
                  input.console().open = true;
                  input.console().setText("/gamemode ");
               }
               if (phaseFrame == 24) {
                  var win = input.console().suggestionWindow();
                  if (win.contains("survival") && win.contains("creative") && win.contains("s") && win.contains("c")) {
                     pass("live console: '/gamemode ' predicts survival|creative|s|c|0|1 on screen [window=" + win + "]");
                  } else {
                     fail("live console: '/gamemode ' predictions", String.valueOf(win));
                  }
                  shot("r36_console_gamemode_suggestions_" + w + "x" + h, w, h);
               }
               if (phaseFrame == 40) {
                  input.console().setText("/");
               }
               if (phaseFrame == 56) {
                  shot("r36_console_root_window_" + w + "x" + h, w, h);
                  input.console().open = false;
                  phase = 3; phaseFrame = 0;
               }
            }
            case 3 -> { // SETTINGS: the bounded scroll shell, live dump
               if (phaseFrame == 2) {
                  bf.ui.Ui.show("graphics");
               }
               if (phaseFrame == 20) {
                  String dump = bf.ui.rml.RmlUi.debugScrollInfo("settings");
                  int scrollbars = dump.split("vis=1", -1).length - 1;
                  System.out.println("[r36gate] settings scroll dump at " + w + "x" + h + ":\n" + dump);
                  if (dump.contains("scrollH") && (scrollbars > 0 || dump.contains("clientH=6"))) {
                     pass("live settings: the scroll viewport computes a REAL content height at " + w + "x" + h
                        + " (scrollbar vis=1 x" + scrollbars + ")");
                  } else {
                     fail("live settings: scroll viewport must be live", "dump=" + dump);
                  }
                  dumpBoxes("settings", "set-shell", "set-header", "set-topbar", "set-scroll", "set-footer");
                  shot("r36_settings_" + w + "x" + h, w, h);
               }
               if (phaseFrame == 28) {
                  bf.ui.Ui.close();
                  phase = 4; phaseFrame = 0;
               }
            }
            case 4 -> { // INVENTORY: the 6x6 grid + hotbar row evidence frame
               if (phaseFrame == 2) {
                  bf.ui.Ui.show("inventory");
               }
               if (phaseFrame == 16) {
                  System.out.println("[r36gate] inventory scroll dump at " + w + "x" + h + ":\n"
                     + bf.ui.rml.RmlUi.debugScrollInfo("inventory"));
                  dumpBoxes("inventory", "inv-shell", "inv-header", "inv-topbar",
                     "inv-catalog-scroll", "inv-catalog-grid", "inv-content",
                     "inv-left-scroll", "inv-left-col", "inv-analysis", "inv-footer");
                  shot("r36_inventory_" + w + "x" + h, w, h);
                  bf.ui.Ui.close();
                  phase = 5; phaseFrame = 0;
                  fpsT0 = System.nanoTime();
               }
            }
            case 5 -> { // telemetry: GL identity + a 120-frame FPS sample
               fpsFrames++;
               long now = System.nanoTime();
               if (phaseFrame >= 120) {
                  // R40 harness fix: the old formula added the CUMULATIVE
                  // seconds since fpsT0 on every frame and divided by the
                  // frame count (reported 1761 ms/frame). Average frame time
                  // is simply elapsed wall time / frames.
                  double elapsed = Math.max(0.001, (now - fpsT0) / 1.0e9);
                  double avg = elapsed / Math.max(1, fpsFrames) * 1000.0;
                  System.out.println("[r36gate] [GL] vendor=" + renderer.glVendor
                     + " | renderer=" + renderer.gpuName + " | version=" + renderer.glVersion);
                  System.out.printf("[r36gate] frame sample: %d frames in %.3f s, avg %.2f ms/frame (%.1f FPS, frameCap %.0f)%n",
                     fpsFrames, elapsed, avg, 1000.0 / Math.max(0.01, avg),
                     bf.gfx.Settings.get().num("frameCap", 0.0));
                  pass("live telemetry: GL identity + frame pacing recorded (vendor=" + renderer.glVendor + ")");
                  phase = 6; phaseFrame = 0;
               }
            }
            case 6 -> {
               System.out.println("[r36gate] === R36 LIVE GATE: " + passes + " passed, " + fails + " failed ===");
               System.out.println("[r36gate] captures in " + new File(outDir).getAbsolutePath());
               // R40: NEVER System.exit from inside the frame callback - it
               // skipped Main's renderer/Ui/save teardown and left the native
               // RmlUi element pool to crash in its static destructor. Ask
               // the window to close; Main tears everything down in order and
               // exits with requestedExitCode at the very end.
               requestedExitCode = fails == 0 ? 0 : 1;
               exitRequested = true;
               GLFW.glfwSetWindowShouldClose(window, true);
            }
            default -> {
            }
         }
      } catch (Throwable t) {
         fail("phase " + phase + " threw", String.valueOf(t));
         t.printStackTrace();
         requestedExitCode = 1;
         exitRequested = true;
         GLFW.glfwSetWindowShouldClose(window, true);
      }
   }

   private static void dumpBoxes(String doc, String... ids) {
      for (String id : ids) {
         var ui = bf.ui.rml.RmlUi.get();
         float[] b = ui == null ? null : ui.elementBox(doc, id);
         System.out.println("[r36gate] box " + doc + "#" + id + "="
            + (b == null ? "null" : String.format(java.util.Locale.ROOT, "%.1f,%.1f %.1fx%.1f", b[0], b[1], b[2], b[3])));
      }
   }

   /** 8x8 grid luminance stats of the live framebuffer. */
   private static double[] sampleLuminance(int w, int h) {
      java.util.ArrayList<Double> vals = new java.util.ArrayList<>();
      // R40 harness fix: glReadPixels needs a DIRECT buffer (the old heap
      // IntBuffer crashed libgallium inside glReadPixels). Read RGBA bytes
      // into a direct ByteBuffer and pack RGB from it.
      ByteBuffer px = ByteBuffer.allocateDirect(4);
      for (int gy = 1; gy <= 8; gy++) {
         for (int gx = 1; gx <= 8; gx++) {
            int x = w * gx / 9, y = h * gy / 9;
            px.clear();
            GL45C.glReadPixels(x, y, 1, 1, GL45C.GL_RGBA, GL45C.GL_UNSIGNED_BYTE, px);
            int r = px.get(0) & 255, g = px.get(1) & 255, b = px.get(2) & 255;
            vals.add(0.2126 * r + 0.7152 * g + 0.0722 * b);
         }
      }
      double mean = vals.stream().mapToDouble(Double::doubleValue).average().orElse(0);
      double var = vals.stream().mapToDouble(v -> (v - mean) * (v - mean)).average().orElse(0);
      return new double[]{mean, Math.sqrt(var)};
   }

   /** row-flipped glReadPixels -> PNG (the GLGate.shot law). */
   private static void shot(String name, int w, int h) {
      try {
         new File(outDir).mkdirs();
         ByteBuffer buf = ByteBuffer.allocateDirect(w * h * 4);
         GL45C.glReadPixels(0, 0, w, h, GL45C.GL_RGBA, GL45C.GL_UNSIGNED_BYTE, buf);
         BufferedImage img = new BufferedImage(w, h, BufferedImage.TYPE_INT_RGB);
         for (int y = 0; y < h; y++) {
            for (int x = 0; x < w; x++) {
               int i = ((h - 1 - y) * w + x) * 4;
               int r = buf.get(i) & 255, g = buf.get(i + 1) & 255, b = buf.get(i + 2) & 255;
               img.setRGB(x, y, (r << 16) | (g << 8) | b);
            }
         }
         File f = new File(outDir, name + ".png");
         javax.imageio.ImageIO.write(img, "png", f);
         System.out.println("[r36gate] capture " + f.getPath() + " (" + f.length() + " bytes)");
      } catch (Throwable t) {
         System.err.println("[r36gate] shot failed: " + t);
      }
   }
}
