package bf.gfx;

import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.util.HashMap;
import java.util.Map;

import static org.lwjgl.opengl.GL45C.*;

/**
 * PHASE 1.2: OpenGL PROGRAM BINARY DISK CACHE (GL_ARB_get_program_binary).
 *
 * Why: hybrid-laptop iGPU drivers (Intel Arc especially) recompile every GLSL
 * program at first use - on the loaded STRATA shader set (20 programs, several
 * heavy compute passes) that is seconds of stutter and the classic "boot looks
 * stuck compiling" feel. Once a program has LINKED once, the driver can hand
 * back a pre-baked binary; caching that binary on disk keyed by
 *
 *     sha256( all GLSL sources + GL_RENDERER + GL_VERSION )
 *
 * lets every subsequent boot skip the compile/link entirely. The key includes
 * the renderer + version so a driver swap or GPU switch invalidates the cache
 * automatically. A cache MISS (or an unsupported driver) silently falls back
 * to the normal compile path - the cache can never break a boot.
 */
public final class ShaderCache {
    private static final Path DIR = Path.of("shader_cache");
    private static final Map<String, Boolean> loaded = new HashMap<>();
    /** Telemetry: hits/misses/incompatible-driver boots. */
    public static int hits, misses, restored, incompatible;

    /** True when the context supports GL_ARB_get_program_binary. */
    public static boolean supported() {
        try {
            org.lwjgl.opengl.GLCapabilities caps = org.lwjgl.opengl.GL.getCapabilities();
            return caps != null && caps.GL_ARB_get_program_binary;
        } catch (Exception e) {
            return false;
        }
    }

    /**
     * Stable cache key: hex sha256 over the renderer tag + all sources.
     * Pure - headless tests assert hash stability + renderer sensitivity.
     */
    public static String key(String renderer, String glVersion, String... sources) {
        StringBuilder sb = new StringBuilder();
        if (renderer != null) sb.append(renderer);
        sb.append('|');
        if (glVersion != null) sb.append(glVersion);
        sb.append('|');
        for (String s : sources) {
            if (s != null) sb.append(s.length()).append(':').append(s);
        }
        return sha256(sb.toString());
    }

    private static String sha256(String s) {
        try {
            MessageDigest md = MessageDigest.getInstance("SHA-256");
            byte[] d = md.digest(s.getBytes(StandardCharsets.UTF_8));
            StringBuilder sb = new StringBuilder();
            for (byte b : d) sb.append(String.format("%02x", b));
            return sb.toString();
        } catch (Exception e) {
            return Integer.toHexString(s.hashCode());
        }
    }

    // ------------------------------------------------------------------ binary load/store

    /**
     * Loads a cached program binary for this key and uploads it into a new
     * program object. Returns the linked program id, or 0 when the cache
     * misses / the driver refuses the binary (caller falls back to a normal
     * compile).
     */
    public static int loadBinary(String key) {
        if (key == null) return 0;
        Boolean seen = loaded.get(key);
        if (seen != null) return 0;   // already handled this boot - the program exists
        loaded.put(key, Boolean.TRUE);
        if (!supported()) { incompatible++; return 0; }
        try {
            Path f = DIR.resolve(key + ".bin");
            if (!Files.exists(f)) { misses++; return 0; }
            byte[] metaAndBin = Files.readAllBytes(f);
            if (metaAndBin.length <= 4) { misses++; return 0; }
            // layout: [int format][binary bytes]
            int format = ((metaAndBin[0] & 0xFF) << 24) | ((metaAndBin[1] & 0xFF) << 16)
                    | ((metaAndBin[2] & 0xFF) << 8) | (metaAndBin[3] & 0xFF);
            ByteBuffer bin = ByteBuffer.allocateDirect(metaAndBin.length - 4).order(java.nio.ByteOrder.nativeOrder());
            bin.put(metaAndBin, 4, metaAndBin.length - 4);
            bin.flip();
            int prog = glCreateProgram();
            glProgramParameteri(prog, GL_PROGRAM_BINARY_RETRIEVABLE_HINT, GL_TRUE);
            glProgramBinary(prog, format, bin);
            if (glGetProgrami(prog, GL_LINK_STATUS) == GL_TRUE) {
                restored++;
                return prog;
            }
            glDeleteProgram(prog);
            // stale binary (shader source same key but driver shifted format):
            // fall through to the compile path
        } catch (Exception e) {
            // never let a cache problem break the boot
        }
        misses++;
        return 0;
    }

    /**
     * Persists a freshly linked program's binary for this key. Safe no-op when
     * the driver does not support binary retrieval.
     */
    public static void storeBinary(String key, int program) {
        if (key == null || program == 0 || !supported()) return;
        try {
            glProgramParameteri(program, GL_PROGRAM_BINARY_RETRIEVABLE_HINT, GL_TRUE);
            int len = glGetProgrami(program, GL_PROGRAM_BINARY_LENGTH);
            if (len <= 0) return;
            java.nio.IntBuffer lenOut = ByteBuffer.allocateDirect(4).order(java.nio.ByteOrder.nativeOrder()).asIntBuffer();
            java.nio.IntBuffer fmtOut = ByteBuffer.allocateDirect(4).order(java.nio.ByteOrder.nativeOrder()).asIntBuffer();
            ByteBuffer bin = ByteBuffer.allocateDirect(len).order(java.nio.ByteOrder.nativeOrder());
            glGetProgramBinary(program, lenOut, fmtOut, bin);
            int format = fmtOut.get(0);
            byte[] out = new byte[4 + len];
            out[0] = (byte) (format >>> 24); out[1] = (byte) (format >>> 16);
            out[2] = (byte) (format >>> 8); out[3] = (byte) format;
            bin.get(0, out, 4, len);
            Files.createDirectories(DIR);
            Files.write(DIR.resolve(key + ".bin"), out);
        } catch (Exception ignored) {
            // cache write is best-effort, never fatal
        }
    }

    /** Boot diagnostics line for the console + /gpu info. */
    public static String telemetry() {
        return "shader binary cache: " + restored + " restored, " + misses + " missed"
                + (supported() ? "" : " (GL_ARB_get_program_binary unsupported on this driver)");
    }
}
