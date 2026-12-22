package bf.gfx;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.HashSet;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector4f;
import org.lwjgl.opengl.GL45C;

public final class Shader {
   public final int id;
   private final HashMap<String, Integer> uniforms = new HashMap<>();
   private static final HashMap<Integer, HashSet<String>> missingWarned = new HashMap<>();
   public static boolean debugWarnings = true;
   public static String rendererTag = "";
   public static String versionTag = "";

   public Shader(String var1) {
      String var2 = read(var1 + ".vert");
      String var3 = read(var1 + ".frag");
      String var4 = ShaderCache.key(rendererTag, versionTag, var1, var2, var3);
      int var5 = ShaderCache.loadBinary(var4);
      if (var5 != 0) {
         this.id = var5;
      } else {
         int var6 = compile(35633, var2, var1 + ".vert");
         int var7 = compile(35632, var3, var1 + ".frag");
         this.id = GL45C.glCreateProgram();
         GL45C.glAttachShader(this.id, var6);
         GL45C.glAttachShader(this.id, var7);
         GL45C.glLinkProgram(this.id);
         if (GL45C.glGetProgrami(this.id, 35714) == 0) {
            throw new RuntimeException("link " + var1 + ": " + GL45C.glGetProgramInfoLog(this.id));
         } else {
            GL45C.glDeleteShader(var6);
            GL45C.glDeleteShader(var7);
            ShaderCache.storeBinary(var4, this.id);
         }
      }
   }

   public Shader(String var1, char var2) {
      String var3 = read(var1 + ".comp");
      String var4 = ShaderCache.key(rendererTag, versionTag, var1, var3);
      int var5 = ShaderCache.loadBinary(var4);
      if (var5 != 0) {
         this.id = var5;
      } else {
         int var6 = compile(37305, var3, var1 + ".comp");
         this.id = GL45C.glCreateProgram();
         GL45C.glAttachShader(this.id, var6);
         GL45C.glLinkProgram(this.id);
         if (GL45C.glGetProgrami(this.id, 35714) == 0) {
            throw new RuntimeException("link " + var1 + ": " + GL45C.glGetProgramInfoLog(this.id));
         } else {
            GL45C.glDeleteShader(var6);
            ShaderCache.storeBinary(var4, this.id);
         }
      }
   }

   private static int compile(int var0, String var1, String var2) {
      int var3 = GL45C.glCreateShader(var0);
      GL45C.glShaderSource(var3, var1);
      GL45C.glCompileShader(var3);
      if (GL45C.glGetShaderi(var3, 35713) == 0) {
         throw new RuntimeException(var2 + ": " + GL45C.glGetShaderInfoLog(var3));
      } else {
         return var3;
      }
   }

   private static String read(String var0) {
      try {
         String var2;
         try (InputStream var1 = Shader.class.getResourceAsStream("/shaders/" + var0)) {
            if (var1 == null) {
               throw new RuntimeException("missing shader resource: /shaders/" + var0);
            }

            var2 = new String(var1.readAllBytes(), StandardCharsets.UTF_8);
         }

         return var2;
      } catch (Exception var6) {
         throw new RuntimeException("cannot read shader " + var0, var6);
      }
   }

   public void bind() {
      GL45C.glUseProgram(this.id);
   }

   public int loc(String var1) {
      Integer var2 = this.uniforms.get(var1);
      if (var2 == null) {
         var2 = GL45C.glGetUniformLocation(this.id, var1);
         this.uniforms.put(var1, var2);
         if (var2 == -1 && debugWarnings) {
            HashSet var3 = missingWarned.computeIfAbsent(this.id, var0 -> new HashSet<>());
            if (var3.add(var1)) {
               System.err
                  .println(
                     "[shader] uniform location -1 (typo or optimized out): \"" + var1 + "\" in program " + this.id + "  - further sets are ignored by GL"
                  );
            }
         }
      }

      return var2;
   }

   public void set(String var1, int var2) {
      GL45C.glUniform1i(this.loc(var1), var2);
   }

   public void set(String var1, float var2) {
      GL45C.glUniform1f(this.loc(var1), var2);
   }

   public void set(String var1, float var2, float var3) {
      GL45C.glUniform2f(this.loc(var1), var2, var3);
   }

   public void set(String var1, float var2, float var3, float var4) {
      GL45C.glUniform3f(this.loc(var1), var2, var3, var4);
   }

   public void set(String var1, float var2, float var3, float var4, float var5) {
      GL45C.glUniform4f(this.loc(var1), var2, var3, var4, var5);
   }

   public void set(String var1, int var2, int var3) {
      GL45C.glUniform2i(this.loc(var1), var2, var3);
   }

   public void set(String var1, int var2, int var3, int var4) {
      GL45C.glUniform3i(this.loc(var1), var2, var3, var4);
   }

   public void set(String var1, int var2, int var3, int var4, int var5) {
      GL45C.glUniform4i(this.loc(var1), var2, var3, var4, var5);
   }

   public void set(String var1, boolean var2) {
      GL45C.glUniform1i(this.loc(var1), var2 ? 1 : 0);
   }

   public void set(String var1, Matrix4f var2) {
      GL45C.glUniformMatrix4fv(this.loc(var1), false, var2.get(new float[16]));
   }

   public void set(String var1, Vector3f var2) {
      GL45C.glUniform3f(this.loc(var1), var2.x, var2.y, var2.z);
   }

   /** R27 (water WaveField port): array uniform uploads. The float[] overloads
    *  take the RAW flattened values (the WaveField upload set) - no per-frame
    *  boxing or buffer allocation. loc() is cached, so the per-frame cost is
    *  one glUniform*fv call per array. */
   public void set1fv(String var1, float[] var2) {
      GL45C.glUniform1fv(this.loc(var1), var2);
   }

   public void set2fv(String var1, float[] var2) {
      GL45C.glUniform2fv(this.loc(var1), var2);
   }

   public void use() {
      this.bind();
   }

   public void set1i(String var1, int var2) {
      this.set(var1, var2);
   }

   public void set1f(String var1, float var2) {
      this.set(var1, var2);
   }

   public void set2f(String var1, float var2, float var3) {
      this.set(var1, var2, var3);
   }

   public void set3f(String var1, float var2, float var3, float var4) {
      this.set(var1, var2, var3, var4);
   }

   public void set3f(String var1, int var2, int var3, int var4) {
      this.set(var1, (float)var2, (float)var3, (float)var4);
   }

   public void set4f(String var1, float var2, float var3, float var4, float var5) {
      this.set(var1, var2, var3, var4, var5);
   }

   public void setMat4(String var1, Matrix4f var2) {
      this.set(var1, var2);
   }

   public void set1i(String var1, boolean var2) {
      this.set(var1, var2);
   }

   public void set(String var1, Vector4f var2) {
      GL45C.glUniform4f(this.loc(var1), var2.x, var2.y, var2.z, var2.w);
   }

   public void setMat(String var1, Matrix4f var2) {
      this.set(var1, var2);
   }
}
