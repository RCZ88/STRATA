package bf.gfx;

import org.lwjgl.opengl.GL;
import org.lwjgl.opengl.GL45C;
import org.lwjgl.opengl.GLDebugMessageCallback;

/**
 * R32 instrumentation (PERFORMANCE doc §7) - the GL DEBUG CALLBACK HOOK.
 *
 * Opt-in (--gl-debug style) KHR_debug registration that logs exactly the two
 * message classes the performance work cares about:
 *
 *   GL_DEBUG_TYPE_PERFORMANCE with severity MEDIUM or HIGH, and
 *   GL_DEBUG_TYPE_ERROR (any severity)
 *
 * as "[gl-debug] sev=%s src=%s id=%d msg=%s" on stderr. Everything else the
 * driver mumbles is dropped - the perf round wants signal, not a firehose.
 *
 * THE STRONG-REFERENCE LAW (the classic LWJGL leak/crash pitfall): the GL
 * context stores the RAW FUNCTION POINTER of our callback. LWJGL bridges it
 * through a native trampoline that keeps the JAVA callback object alive via
 * a global reference - if that Java object ever became unreachable, a GC
 * could free the trampoline while GL still points at it, and the NEXT debug
 * message would call into freed memory: a native crash in the middle of a
 * frame. That is why CALLBACK is a STATIC field with an explicit strong
 * reference, and why detach() frees it in the OPPOSITE order (unregister
 * from GL first, only then free the LWJGL callback). Never let the only
 * reference be a local variable.
 *
 * ONE-CALLBACK LAW (GL semantics): glDebugMessageCallback REPLACES whatever
 * callback was registered before - there is no list. Main.java registers
 * its own boot callback (the GLGate error counter, Main.java ~1119-1128);
 * attaching this hook replaces it for the rest of the process. That is the
 * intended bench-mode behaviour (the --gl-debug flag exists precisely to
 * swap in the perf-focused filter), but it means Main's GLGate.MainGlErrors
 * accounting stops while this hook is attached. Never call this from the
 * normal boot path - bench/opt-in only.
 *
 * SEVERITY-CONSTANT TRAP: the GL severity enums are NOT numerically ordered
 * (HIGH = 0x9146 = 37190 < MEDIUM = 0x9147 = 37191 < LOW = 0x9148 = 37192,
 * while NOTIFICATION = 0x826B = 33387 sits numerically BELOW all of them),
 * so "severity >= GL_DEBUG_SEVERITY_MEDIUM" is WRONG - it would drop HIGH
 * and admit nothing else sane. The filter below compares by exact enum.
 *
 * Headless-safe: with no GL context (or pre-4.3 context) attach() is a
 * no-op and attached() stays false. The callback itself never throws, never
 * calls System.exit - a logging hook must not be able to kill the frame.
 */
public final class GlDebugHook {

   /** THE strong reference (see the strong-reference law above). Static so
    *  it outlives any stack frame between attach() and detach(). */
   private static volatile GLDebugMessageCallback CALLBACK;
   private static volatile boolean attachedFlag;
   private static volatile boolean syncFlag;

   private GlDebugHook() {
   }

   /** attach(true, sync) registers the callback; attach(false, ...) detaches
    *  (passing a null callback to GL, then freeing the LWJGL object - in
    *  that order). If already attached, the old callback is detached first
    *  and the new one re-attached. No context / no GL 4.3 -> no-op + flag
    *  stays false. Never throws. synchronous=true enables
    *  GL_DEBUG_OUTPUT_SYNCHRONOUS so messages arrive inside the GL call
    *  that caused them (bench use; costs driver-side overhead). */
   public static void attach(boolean enable, boolean synchronous) {
      if (!enable) {
         detach();
         return;
      }
      if (!gl43Available()) {
         return; // no context / no KHR_debug support: no-op, flag stays false
      }
      try {
         if (attachedFlag) {
            detach(); // one-callback law: unregister the old one first
         }
         // The strong reference is assigned BEFORE the GL call so the
         // callback is reachable the instant GL may invoke it.
         CALLBACK = GLDebugMessageCallback.create(
            (source, type, id, severity, length, message, userParam) -> {
               try {
                  // performance msgs: MEDIUM/HIGH only (see severity-constant
                  // trap in the header); error msgs: always.
                  boolean perf = type == GL45C.GL_DEBUG_TYPE_PERFORMANCE
                     && (severity == GL45C.GL_DEBUG_SEVERITY_HIGH
                        || severity == GL45C.GL_DEBUG_SEVERITY_MEDIUM);
                  boolean err = type == GL45C.GL_DEBUG_TYPE_ERROR;
                  if (perf || err) {
                     String msg = GLDebugMessageCallback.getMessage(length, message);
                     System.err.println("[gl-debug] sev=" + sevName(severity)
                        + " src=" + srcName(source) + " id=" + id + " msg=" + msg);
                  }
               } catch (Throwable t) {
                  // a logging callback must never throw into the driver
               }
            });
         GL45C.glDebugMessageCallback(CALLBACK, 0L);
         GL45C.glEnable(GL45C.GL_DEBUG_OUTPUT);
         if (synchronous) {
            GL45C.glEnable(GL45C.GL_DEBUG_OUTPUT_SYNCHRONOUS);
         } else {
            GL45C.glDisable(GL45C.GL_DEBUG_OUTPUT_SYNCHRONOUS);
         }
         syncFlag = synchronous;
         attachedFlag = true;
      } catch (Throwable t) {
         // partial attach (callback set but GL call failed): tear it down
         detach();
      }
   }

   /** Unregisters the callback from GL (null callback), THEN frees the LWJGL
    *  object (opposite order of attach - GL must not hold a freed pointer).
    *  Idempotent; never throws; safe without a context. */
   public static void detach() {
      GLDebugMessageCallback cb = CALLBACK;
      CALLBACK = null;
      attachedFlag = false;
      syncFlag = false;
      if (cb != null) {
         try {
            GL45C.glDebugMessageCallback(null, 0L);
         } catch (Throwable t) {
            // context gone: nothing left to unregister from
         }
         try {
            cb.free();
         } catch (Throwable t) {
         }
      }
   }

   /** True while the perf callback is registered. */
   public static boolean attached() {
      return attachedFlag;
   }

   /** Whether the last attach asked for synchronous delivery. */
   public static boolean synchronous() {
      return syncFlag;
   }

   // ------------------------------------------------------------------

   /** GL 4.3 + context probe that never throws (headless battery safety). */
   private static boolean gl43Available() {
      try {
         return GL.getCapabilities() != null && GL.getCapabilities().OpenGL43;
      } catch (Throwable t) {
         return false;
      }
   }

   private static String sevName(int severity) {
      if (severity == GL45C.GL_DEBUG_SEVERITY_HIGH) {
         return "HIGH";
      }
      if (severity == GL45C.GL_DEBUG_SEVERITY_MEDIUM) {
         return "MEDIUM";
      }
      if (severity == GL45C.GL_DEBUG_SEVERITY_LOW) {
         return "LOW";
      }
      if (severity == GL45C.GL_DEBUG_SEVERITY_NOTIFICATION) {
         return "NOTIFICATION";
      }
      return Integer.toString(severity);
   }

   private static String srcName(int source) {
      if (source == GL45C.GL_DEBUG_SOURCE_API) {
         return "API";
      }
      if (source == GL45C.GL_DEBUG_SOURCE_WINDOW_SYSTEM) {
         return "WINDOW_SYSTEM";
      }
      if (source == GL45C.GL_DEBUG_SOURCE_SHADER_COMPILER) {
         return "SHADER_COMPILER";
      }
      if (source == GL45C.GL_DEBUG_SOURCE_THIRD_PARTY) {
         return "THIRD_PARTY";
      }
      if (source == GL45C.GL_DEBUG_SOURCE_APPLICATION) {
         return "APPLICATION";
      }
      if (source == GL45C.GL_DEBUG_SOURCE_OTHER) {
         return "OTHER";
      }
      return Integer.toString(source);
   }
}
