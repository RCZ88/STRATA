package bf.debug;

import java.nio.file.Files;
import java.nio.file.Path;

/**
 * STAGE-2 (ENGINEERING HYGIENE) battery - the HeadlessTest SIGSEGV fix.
 *
 * The defect: HeadlessTest (and any headless probe: BootProbe, Observe,
 * the asset/bench harnesses) could reach the RmlUi production host boot
 * path. In a headless JVM there is NO OpenGL context, so
 * native/rmlui_bridge.cpp could only half-initialize: Rml::Initialise()
 * succeeded, the GL program build failed, Rml::Shutdown() ran - and the
 * bridge kept its cached g_context / g_docs / data-model handles. Every
 * later native tick (nUpdate / nMouseLeave / nHideAll ...) then walked
 * freed RmlUi elements -> SIGSEGV inside libstrata_rml.so, typically
 * reported by the JVM in Rml::Element::GetAddress (it walks element
 * parent chains during context updates on a dead context). The hs_err
 * logs pruned with the recycle showed exactly that frame ~9s into boot.
 *
 * The fix (three layers, this battery pins each one):
 *   1. HEADLESS GATE (bf.ui.rml.RmlUi / RmlHost): the native host refuses
 *      to boot unless a live GL context is current on the thread
 *      (GL.getCapabilities()) - the .so never even loads in a headless
 *      process. Windowed gameplay (context current since Main line ~362)
 *      is unaffected.
 *   2. SINGLETON HONESTY: a refused/failed boot leaves RmlUi.get()==null
 *      (no half-initialized host can be handed to GLGate or retry paths).
 *   3. NATIVE TICK GUARDS: every instance method that touches the JNI
 *      bridge early-returns unless booted==true, so a failed host can
 *      never tick a dead context.
 *
 * The native half of the fix (rml_bridge_release_state() dropping every
 * cached pointer on teardown paths + the nHideAll context guard) is
 * verified by the GLGate STRATA_GLGATE_MODE=rmlui windowed run; it cannot
 * be exercised in a process without GL by definition.
 */
public final class R22Checks {
   private static void check(String name, boolean ok) {
      HeadlessTest.check(name, ok);
   }

   private static void check(String name, boolean ok, String detail) {
      HeadlessTest.check(name + " [" + detail + "]", ok);
   }

   public static void run() {
      // ---- 1. the headless gate: the production host must refuse to boot
      //         with no GL context, BEFORE the .so is ever loaded ---------
      bf.ui.rml.RmlUi ui = bf.ui.rml.RmlUi.boot(1280, 720, 1.0f);
      boolean refused = ui != null && !ui.booted();
      check("r22/headless: the RmlUi production host refuses to boot with no GL context", refused);
      check("r22/headless: the refusal carries the headless-guard reason",
            refused && ui.failure() != null && ui.failure().contains("headless guard"),
            String.valueOf(ui.failure()));

      // ---- 2. singleton honesty: a failed boot must not poison the host
      //         (get() stays null, the facade never selects it) ------------
      check("r22/headless: a refused boot leaves no published host (get()==null)",
            bf.ui.rml.RmlUi.get() == null);
      check("r22/headless: the Ui facade stays inert (rml()==false, booted()==false, active()==false)",
            !bf.ui.Ui.rml() && !bf.ui.Ui.booted() && !bf.ui.Ui.active());

      // ---- 3. the refusal is idempotent: a second attempt is refused
      //         cleanly, never throws, never half-initializes -------------
      boolean secondClean = false;
      try {
         bf.ui.rml.RmlUi ui2 = bf.ui.rml.RmlUi.boot(1280, 720, 1.0f);
         secondClean = ui2 != null && !ui2.booted() && bf.ui.rml.RmlUi.get() == null;
      } catch (Throwable t) {
         secondClean = false;
      }
      check("r22/headless: a second boot attempt is refused cleanly (no throw, no host)", secondClean);

      // ---- 4. the direct proof: the native library never entered this JVM -
      //         before the fix this exact sequence loaded libstrata_rml.so
      //         and left a dangling context behind --------------------------
      boolean mapped = false;
      boolean mapsReadable = true;
      try {
         mapped = Files.readString(Path.of("/proc/self/maps")).contains("libstrata_rml");
      } catch (Exception e) {
         mapsReadable = false;
      }
      check("r22/headless: libstrata_rml.so is NOT mapped into the headless JVM (pre-fix it was)",
            mapsReadable && !mapped,
            mapsReadable ? "maps readable, libstrata_rml " + (mapped ? "PRESENT (BAD)" : "absent (GOOD)")
                         : "/proc/self/maps unreadable");

      // ---- 5. the native tick guards: every tick surface on the failed
      //         host is a guarded no-op - the pre-fix crash mechanism ------
      boolean ticksSafe = true;
      try {
         ui.clearTransientPointer();
         ui.resize(1920, 1080);
         ui.setDpiRatio(1.5f);
         ui.mouseMove(640.0f, 360.0f);
         ui.mouseDown(0, 0);
         ui.mouseUp(0);
         ui.key(256, 0);
         ui.text('x');
         ui.scroll(1);
         ui.update(0.016f);
         ui.render();
         ui.renderVeil();
         ui.forceRelayout();
         ui.gamepadFocus(263);
         ui.gamepadActivate();
         ui.gamepadCancel();
         ui.gamepadTab(true);
         ui.gamepadTabGroup(-1);
         ui.gamepadScroll(1.0f);
         ui.elementBox("pause", "btn-continue");
         ui.show("pause");
         ui.push("settings");
         ui.pop();
         ui.close();
         ui.escape();
      } catch (Throwable t) {
         ticksSafe = false;
      }
      check("r22/headless: every native tick surface on the refused host is a guarded no-op (no throw, no SIGSEGV)", ticksSafe);

      // ---- 6. the R13 prototype host carries the same gate ---------------
      boolean protoRefused = false;
      try {
         bf.ui.prototype.RmlHost.boot(1280, 720, 1.0f);
         protoRefused = !bf.ui.prototype.RmlHost.booted()
            && bf.ui.prototype.RmlHost.failed();
      } catch (Throwable t) {
         protoRefused = false;
      }
      check("r22/headless: the R13 prototype host (same .so) is gated off too", protoRefused);
   }
}
