package bf.util;

import org.lwjgl.system.JNI;
import org.lwjgl.system.Library;
import org.lwjgl.system.SharedLibrary;

/**
 * PHASE 10: WINDOWS IME DETACH.
 *
 * The Windows input-method editor installs global hotkeys over every focused
 * window - Ctrl+Space (toggle Chinese/English), Ctrl+Shift, Alt+Shift - and
 * it eats them BEFORE the game's GLFW key callback ever fires. A voxel game
 * never types prose, so the IME only ever means "my hotkeys got stolen mid
 * fight". The standard fix is to detach the IME context from the game window:
 *
 *     HIMC old = ImmAssociateContext(hwnd, NULL);
 *
 * After that the OS-level IME hotkeys stop applying while STRATA has focus
 * (typing in the console stays ASCII - every /command is English), and the
 * user's Ctrl+Space no longer flips the input method over the game.
 *
 * Zero-dependency implementation: LWJGL ships generic native-call helpers
 * ({@link JNI#invokePPV}) and a loader ({@link Library#loadNative}), so we
 * resolve imm32.dll at runtime instead of adding a JNA jar. Every step is
 * failure-tolerant: on non-Windows, or if the DLL/function is missing, this
 * logs one line and the game runs exactly as before.
 */
public final class WinIme {

    private static boolean tried = false;
    private static boolean done  = false;

    /** Detaches the IME from the given GLFW window (no-op off Windows). */
    public static void detach(long glfwWindow) {
        if (done || tried) return;
        tried = true;
        String os = System.getProperty("os.name", "").toLowerCase();
        if (!os.contains("win")) return;                 // Linux / macOS: no IME hotkey steal
        try {
            long hwnd = org.lwjgl.glfw.GLFWNativeWin32.glfwGetWin32Window(glfwWindow);
            if (hwnd == 0) { System.out.println("[ime] no Win32 HWND - IME detach skipped"); return; }
            SharedLibrary imm32 = Library.loadNative("imm32", "imm32.dll");
            long fn = imm32.getFunctionAddress("ImmAssociateContext");
            if (fn == 0) { System.out.println("[ime] ImmAssociateContext not found - IME detach skipped"); return; }
            JNI.invokePPV(fn, hwnd, 0);                  // void ImmAssociateContext(HWND, HIMC) with HIMC = NULL
            done = true;
            System.out.println("[ime] Windows IME detached from the game window - OS hotkeys like Ctrl+Space no longer fire in-game");
        } catch (Throwable t) {
            System.out.println("[ime] IME detach skipped: " + t.getClass().getSimpleName()
                    + (t.getMessage() != null ? " (" + t.getMessage() + ")" : ""));
        }
    }

    private WinIme() { }
}
