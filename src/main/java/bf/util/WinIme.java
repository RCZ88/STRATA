package bf.util;

import org.lwjgl.glfw.GLFWNativeWin32;
import org.lwjgl.system.JNI;
import org.lwjgl.system.Library;
import org.lwjgl.system.SharedLibrary;

public final class WinIme {
   private static boolean tried = false;
   private static boolean done = false;

   public static void detach(long var0) {
      if (!done && !tried) {
         tried = true;
         String var2 = System.getProperty("os.name", "").toLowerCase();
         if (var2.contains("win")) {
            try {
               long var3 = GLFWNativeWin32.glfwGetWin32Window(var0);
               if (var3 == 0L) {
                  System.out.println("[ime] no Win32 HWND - IME detach skipped");
                  return;
               }

               SharedLibrary var5 = Library.loadNative("imm32", "imm32.dll");
               long var6 = var5.getFunctionAddress("ImmAssociateContext");
               if (var6 == 0L) {
                  System.out.println("[ime] ImmAssociateContext not found - IME detach skipped");
                  return;
               }

               JNI.invokePPV(var6, var3, 0L);
               done = true;
               System.out.println("[ime] Windows IME detached from the game window - OS hotkeys like Ctrl+Space no longer fire in-game");
            } catch (Throwable var8) {
               System.out
                  .println("[ime] IME detach skipped: " + var8.getClass().getSimpleName() + (var8.getMessage() != null ? " (" + var8.getMessage() + ")" : ""));
            }
         }
      }
   }

   private WinIme() {
   }
}
