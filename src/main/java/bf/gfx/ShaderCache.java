package bf.gfx;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.IntBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.HashMap;
import java.util.Map;
import org.lwjgl.opengl.GL;
import org.lwjgl.opengl.GL45C;
import org.lwjgl.opengl.GLCapabilities;

public final class ShaderCache {
   private static final Path DIR = Path.of("shader_cache");
   private static final Map<String, Boolean> loaded = new HashMap<>();
   public static int hits;
   public static int misses;
   public static int restored;
   public static int incompatible;

   public static boolean supported() {
      try {
         GLCapabilities var0 = GL.getCapabilities();
         return var0 != null && var0.GL_ARB_get_program_binary;
      } catch (Exception var1) {
         return false;
      }
   }

   public static String key(String var0, String var1, String... var2) {
      StringBuilder var3 = new StringBuilder();
      if (var0 != null) {
         var3.append(var0);
      }

      var3.append('|');
      if (var1 != null) {
         var3.append(var1);
      }

      var3.append('|');

      for (String var7 : var2) {
         if (var7 != null) {
            var3.append(var7.length()).append(':').append(var7);
         }
      }

      return sha256(var3.toString());
   }

   private static String sha256(String var0) {
      try {
         MessageDigest var1 = MessageDigest.getInstance("SHA-256");
         byte[] var2 = var1.digest(var0.getBytes(StandardCharsets.UTF_8));
         StringBuilder var3 = new StringBuilder();

         for (byte var7 : var2) {
            var3.append(String.format("%02x", var7));
         }

         return var3.toString();
      } catch (Exception var8) {
         return Integer.toHexString(var0.hashCode());
      }
   }

   public static int loadBinary(String var0) {
      if (var0 == null) {
         return 0;
      } else {
         Boolean var1 = loaded.get(var0);
         if (var1 != null) {
            return 0;
         } else {
            loaded.put(var0, Boolean.TRUE);
            if (!supported()) {
               incompatible++;
               return 0;
            } else {
               try {
                  Path var2 = DIR.resolve(var0 + ".bin");
                  if (!Files.exists(var2)) {
                     misses++;
                     return 0;
                  }

                  byte[] var3 = Files.readAllBytes(var2);
                  if (var3.length <= 4) {
                     misses++;
                     return 0;
                  }

                  int var4 = (var3[0] & 255) << 24 | (var3[1] & 255) << 16 | (var3[2] & 255) << 8 | var3[3] & 255;
                  ByteBuffer var5 = ByteBuffer.allocateDirect(var3.length - 4).order(ByteOrder.nativeOrder());
                  var5.put(var3, 4, var3.length - 4);
                  var5.flip();
                  int var6 = GL45C.glCreateProgram();
                  GL45C.glProgramParameteri(var6, 33367, 1);
                  GL45C.glProgramBinary(var6, var4, var5);
                  if (GL45C.glGetProgrami(var6, 35714) == 1) {
                     restored++;
                     return var6;
                  }

                  GL45C.glDeleteProgram(var6);
               } catch (Exception var7) {
               }

               misses++;
               return 0;
            }
         }
      }
   }

   public static void storeBinary(String var0, int var1) {
      if (var0 != null && var1 != 0 && supported()) {
         try {
            GL45C.glProgramParameteri(var1, 33367, 1);
            int var2 = GL45C.glGetProgrami(var1, 34625);
            if (var2 <= 0) {
               return;
            }

            IntBuffer var3 = ByteBuffer.allocateDirect(4).order(ByteOrder.nativeOrder()).asIntBuffer();
            IntBuffer var4 = ByteBuffer.allocateDirect(4).order(ByteOrder.nativeOrder()).asIntBuffer();
            ByteBuffer var5 = ByteBuffer.allocateDirect(var2).order(ByteOrder.nativeOrder());
            GL45C.glGetProgramBinary(var1, var3, var4, var5);
            int var6 = var4.get(0);
            byte[] var7 = new byte[4 + var2];
            var7[0] = (byte)(var6 >>> 24);
            var7[1] = (byte)(var6 >>> 16);
            var7[2] = (byte)(var6 >>> 8);
            var7[3] = (byte)var6;
            var5.get(0, var7, 4, var2);
            Files.createDirectories(DIR);
            Files.write(DIR.resolve(var0 + ".bin"), var7);
         } catch (Exception var8) {
         }
      }
   }

   public static String telemetry() {
      return "shader binary cache: "
         + restored
         + " restored, "
         + misses
         + " missed"
         + (supported() ? "" : " (GL_ARB_get_program_binary unsupported on this driver)");
   }
}
