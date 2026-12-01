package bf.gfx;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;

import static org.lwjgl.opengl.GL45C.*;

/** Compile/link helper with cached uniform locations. GLSL sources load from /shaders/.
 *  Debug safety: a uniform lookup that resolves to -1 (name typo, or the compiler
 *  optimized it out) is reported ONCE per program+uniform instead of silently
 *  rendering with stale/default values. */
public final class Shader {
    public final int id;
    private final HashMap<String, Integer> uniforms = new HashMap<>();
    /** program id -> set of names already reported missing (one warning each). */
    private static final HashMap<Integer, java.util.HashSet<String>> missingWarned = new HashMap<>();
    /** Flip to false to silence the -1-location warnings (e.g. release runs). */
    public static boolean debugWarnings = true;

    /** PHASE 1.2: live renderer/version tags (set once by the boot after the
     *  context exists) - they key the program-binary disk cache so a driver or
     *  GPU change invalidates it automatically. */
    public static String rendererTag = "", versionTag = "";

    public Shader(String name) {
        String vs = read(name + ".vert");
        String fs = read(name + ".frag");
        // PHASE 1.2: program-binary disk cache first (subsequent boots skip
        // the driver-side compile entirely); a miss falls through to the
        // normal compile path.
        String cacheKey = ShaderCache.key(rendererTag, versionTag, name, vs, fs);
        int cachedProg = ShaderCache.loadBinary(cacheKey);
        if (cachedProg != 0) {
            id = cachedProg;
            return;
        }
        int v = compile(GL_VERTEX_SHADER, vs, name + ".vert");
        int f = compile(GL_FRAGMENT_SHADER, fs, name + ".frag");
        id = glCreateProgram();
        glAttachShader(id, v);
        glAttachShader(id, f);
        glLinkProgram(id);
        if (glGetProgrami(id, GL_LINK_STATUS) == 0)
            throw new RuntimeException("link " + name + ": " + glGetProgramInfoLog(id));
        glDeleteShader(v);
        glDeleteShader(f);
        ShaderCache.storeBinary(cacheKey, id);
    }

    public Shader(String name, char cs) { // compute
        String cs2 = read(name + ".comp");
        String cacheKey = ShaderCache.key(rendererTag, versionTag, name, cs2);
        int cachedProg = ShaderCache.loadBinary(cacheKey);
        if (cachedProg != 0) {
            id = cachedProg;
            return;
        }
        int c = compile(GL_COMPUTE_SHADER, cs2, name + ".comp");
        id = glCreateProgram();
        glAttachShader(id, c);
        glLinkProgram(id);
        if (glGetProgrami(id, GL_LINK_STATUS) == 0)
            throw new RuntimeException("link " + name + ": " + glGetProgramInfoLog(id));
        glDeleteShader(c);
        ShaderCache.storeBinary(cacheKey, id);
    }

    private static int compile(int type, String src, String name) {
        int s = glCreateShader(type);
        glShaderSource(s, src);
        glCompileShader(s);
        if (glGetShaderi(s, GL_COMPILE_STATUS) == 0)
            throw new RuntimeException(name + ": " + glGetShaderInfoLog(s));
        return s;
    }

    private static String read(String file) {
        try (InputStream in = Shader.class.getResourceAsStream("/shaders/" + file)) {
            if (in == null) throw new RuntimeException("missing shader resource: /shaders/" + file);
            return new String(in.readAllBytes(), StandardCharsets.UTF_8);
        } catch (Exception e) {
            throw new RuntimeException("cannot read shader " + file, e);
        }
    }

    public void bind() { glUseProgram(id); }

    public int loc(String u) {
        Integer i = uniforms.get(u);
        if (i == null) {
            i = glGetUniformLocation(id, u);
            uniforms.put(u, i);
            if (i == -1 && debugWarnings) {
                var seen = missingWarned.computeIfAbsent(id, k -> new java.util.HashSet<>());
                if (seen.add(u))
                    System.err.println("[shader] uniform location -1 (typo or optimized out): \"" + u
                            + "\" in program " + id + "  - further sets are ignored by GL");
            }
        }
        return i;
    }

    public void set(String u, int v) { glUniform1i(loc(u), v); }
    public void set(String u, float v) { glUniform1f(loc(u), v); }
    public void set(String u, float a, float b) { glUniform2f(loc(u), a, b); }
    public void set(String u, float a, float b, float c) { glUniform3f(loc(u), a, b, c); }
    public void set(String u, float a, float b, float c, float d) { glUniform4f(loc(u), a, b, c, d); }
    public void set(String u, int a, int b) { glUniform2i(loc(u), a, b); }
    public void set(String u, int a, int b, int c) { glUniform3i(loc(u), a, b, c); }
    public void set(String u, int a, int b, int c, int d) { glUniform4i(loc(u), a, b, c, d); }
    public void set(String u, boolean v) { glUniform1i(loc(u), v ? 1 : 0); }
    public void set(String u, org.joml.Matrix4f m) { glUniformMatrix4fv(loc(u), false, m.get(new float[16])); }
    public void set(String u, org.joml.Vector3f v) { glUniform3f(loc(u), v.x, v.y, v.z); }

    // ---- compatibility aliases (pre-M3 API used by HandRenderer & friends) ----
    public void use() { bind(); }
    public void set1i(String u, int v) { set(u, v); }
    public void set1f(String u, float v) { set(u, v); }
    public void set2f(String u, float a, float b) { set(u, a, b); }
    public void set3f(String u, float a, float b, float c) { set(u, a, b, c); }
    public void set3f(String u, int a, int b, int c) { set(u, (float) a, (float) b, (float) c); }
    public void set4f(String u, float a, float b, float c, float d) { set(u, a, b, c, d); }
    public void setMat4(String u, org.joml.Matrix4f m) { set(u, m); }
    public void set1i(String u, boolean v) { set(u, v); }
    public void set(String u, org.joml.Vector4f v) { glUniform4f(loc(u), v.x, v.y, v.z, v.w); }
    public void setMat(String u, org.joml.Matrix4f m) { set(u, m); }
}
