package bf.debug;

import bf.game.BlockRegistry;
import bf.gfx.Hud;
import bf.gfx.Renderer;
import bf.gfx.Shader;
import bf.ui.Inventory;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.File;
import java.io.IOException;
import java.io.PrintWriter;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.Paths;
import java.util.ArrayList;
import java.util.List;

import static org.lwjgl.opengl.GL45.*;

/** Dumps real GPU state + texture contents to bf-debug/. Evidence, not guesses. */
public final class SelfTest {
    private static final List<String> LOG = new ArrayList<>();

    private static void say(String s) { System.out.println(s); LOG.add(s); }

    private static int argb(int p) {
        return (((p >> 24) & 255) << 24) | ((p & 255) << 16) | (((p >> 8) & 255) << 8) | ((p >> 16) & 255);
    }

    private static void check(Shader s, String label, String uniform, int expected) {
        if (s == null) { say("  " + label + ": SHADER NULL"); return; }
        int got = s.typeOf(uniform);
        boolean ok = got == expected;
        say(String.format("  %-22s %-8s = %-18s expected %-18s %s",
                label, uniform, Shader.typeName(got), Shader.typeName(expected), ok ? "PASS" : "*** FAIL ***"));
    }

    public static void run(Renderer r, Hud hud, Inventory inv, int w, int h) {
        Path dir = Paths.get("bf-debug");
        try { Files.createDirectories(dir); } catch (IOException e) { throw new RuntimeException(e); }
        LOG.clear();
        say("================ BLOCKFORGE SELF-TEST ================");
        say("GL_VENDOR   : " + glGetString(GL_VENDOR));
        say("GL_RENDERER : " + glGetString(GL_RENDERER));
        say("GL_VERSION  : " + glGetString(GL_VERSION));
        say("GLSL        : " + glGetString(GL_SHADING_LANGUAGE_VERSION));
        say("framebuffer : " + w + "x" + h);
        say("registry    : " + BlockRegistry.get().count() + " blocks, "
                + BlockRegistry.get().layers().size() + " layers, src=" + BlockRegistry.get().source());

        say("");
        say("--- SAMPLER TYPE AUDIT (this is the decisive test) ---");
        check(r.chunkShader, "chunk", "uTex", GL_SAMPLER_2D_ARRAY);
        check(hud.shader, "hud", "uFont", GL_SAMPLER_2D);
        check(hud.shader, "hud", "uAtlas", GL_SAMPLER_2D_ARRAY);
        check(inv.shader, "inventory", "uFont", GL_SAMPLER_2D);
        check(inv.shader, "inventory", "uAtlas", GL_SAMPLER_2D_ARRAY);
        check(r.particles.shader, "particles", "uTex", GL_SAMPLER_2D_ARRAY);

        say("");
        say("--- ACTIVE UNIFORMS PER PROGRAM ---");
        dump("chunk", r.chunkShader);
        dump("line", r.lineShader);
        dump("hud", hud.shader);
        dump("inventory", inv.shader);
        dump("particles", r.particles.shader);

        say("");
        say("--- TEXTURE UNIT BINDINGS ---");
        say("renderer.atlas (texture array) = " + r.atlas + "   hud.fontTex (2D) = " + hud.fontTex);
        for (int u = 0; u < 4; u++) {
            glActiveTexture(GL_TEXTURE0 + u);
            say("  unit " + u + ": TEXTURE_2D=" + glGetInteger(GL_TEXTURE_BINDING_2D)
                    + "  TEXTURE_2D_ARRAY=" + glGetInteger(GL_TEXTURE_BINDING_2D_ARRAY));
        }
        glActiveTexture(GL_TEXTURE0);

        say("");
        say("--- TEXTURE ARRAY READBACK ---");
        int layers = BlockRegistry.get().layers().size();
        int T = BlockRegistry.TILE;
        try {
            glBindTexture(GL_TEXTURE_2D_ARRAY, r.atlas);
            int[] all = new int[T * T * layers];
            glGetTexImage(GL_TEXTURE_2D_ARRAY, 0, GL_RGBA, GL_UNSIGNED_BYTE, all);
            int nonZero = 0, opaque = 0;
            for (int p : all) { if (p != 0) nonZero++; if (((p >> 24) & 255) > 0) opaque++; }
            say("  pixels=" + all.length + "  nonZero=" + nonZero + "  withAlpha=" + opaque);
            if (nonZero == 0) say("  *** TEXTURE ARRAY IS ENTIRELY EMPTY — upload failed ***");

            int cols = 8, cell = 64, rows = (layers + cols - 1) / cols;
            BufferedImage sheet = new BufferedImage(cols * cell, rows * cell, BufferedImage.TYPE_INT_ARGB);
            for (int L = 0; L < layers; L++) {
                int ox = (L % cols) * cell, oy = (L / cols) * cell;
                for (int y = 0; y < T; y++) for (int x = 0; x < T; x++) {
                    int c = argb(all[L * T * T + y * T + x]);
                    for (int dy = 0; dy < 4; dy++) for (int dx = 0; dx < 4; dx++)
                        sheet.setRGB(ox + x * 4 + dx, oy + y * 4 + dy, c);
                }
            }
            ImageIO.write(sheet, "png", dir.resolve("atlas_sheet.png").toFile());
            say("  wrote bf-debug/atlas_sheet.png (" + cols + " cols, row-major layer order)");
        } catch (Exception e) { say("  readback FAILED: " + e); }

        say("");
        say("--- FONT TEXTURE READBACK ---");
        try {
            glBindTexture(GL_TEXTURE_2D, hud.fontTex);
            int[] f = new int[256 * 256];
            glGetTexImage(GL_TEXTURE_2D, 0, GL_RGBA, GL_UNSIGNED_BYTE, f);
            int ink = 0; for (int p : f) if (((p >> 24) & 255) > 8) ink++;
            say("  glyph pixels with alpha>8 : " + ink);
            if (ink < 500) say("  *** FONT IS BLANK — install fontconfig + dejavu fonts ***");
            BufferedImage fi = new BufferedImage(256, 256, BufferedImage.TYPE_INT_ARGB);
            for (int y = 0; y < 256; y++) for (int x = 0; x < 256; x++) fi.setRGB(x, y, argb(f[y * 256 + x]));
            ImageIO.write(fi, "png", dir.resolve("font.png").toFile());
            say("  wrote bf-debug/font.png");
        } catch (Exception e) { say("  font readback FAILED: " + e); }

        say("");
        say("--- FRAMEBUFFER CAPTURE ---");
        try {
            int[] fb = new int[w * h];
            glReadBuffer(GL_BACK);
            glReadPixels(0, 0, w, h, GL_RGBA, GL_UNSIGNED_BYTE, fb);
            BufferedImage bi = new BufferedImage(w, h, BufferedImage.TYPE_INT_ARGB);
            for (int y = 0; y < h; y++) for (int x = 0; x < w; x++)
                bi.setRGB(x, y, argb(fb[(h - 1 - y) * w + x]));
            ImageIO.write(bi, "png", dir.resolve("frame.png").toFile());
            say("  wrote bf-debug/frame.png");
        } catch (Exception e) { say("  capture FAILED: " + e); }

        say("");
        say("--- GL ERROR SWEEP ---");
        int err, count = 0;
        while ((err = glGetError()) != GL_NO_ERROR && count++ < 16)
            say("  GL_ERROR 0x" + Integer.toHexString(err));
        if (count == 0) say("  none");

        say("");
        say("--- VERDICT ---");
        boolean chunkOk = r.chunkShader != null && r.chunkShader.typeOf("uTex") == GL_SAMPLER_2D_ARRAY;
        boolean hudOk = hud.shader != null && hud.shader.typeOf("uAtlas") == GL_SAMPLER_2D_ARRAY;
        if (chunkOk && hudOk) say("  samplers CORRECT — if visuals are still wrong, send atlas_sheet.png + frame.png");
        else say("  STALE Shader.java CONFIRMED — replace bf/gfx/Shader.java wholesale, then rebuild");
        say("=====================================================");

        try (PrintWriter pw = new PrintWriter(dir.resolve("report.txt").toFile())) {
            for (String s : LOG) pw.println(s);
        } catch (IOException e) { System.err.println("cannot write report: " + e); }
    }

    private static void dump(String label, Shader s) {
        if (s == null) { say("  " + label + ": NULL"); return; }
        say("  [" + label + " program " + s.id + "]");
        for (String u : s.activeUniforms()) say("      " + u);
    }
    /** U1 gate: determinism + terrain coherence (vegetation excluded) + zero-warp baseline. */
    public static void fieldChecks(bf.world.World world) {
        LOG.clear();
        say("=============== FIELD CHECKS (U1 / M3.1) ===============");

        float probe = 1.2345f;
        float rt = Float.float16ToFloat(Float.floatToFloat16(probe));
        say(String.format("half-float roundtrip : %.6f -> %.6f  (err %.6f)", probe, rt, Math.abs(rt - probe)));
        say("lattice              : " + bf.field.DensityField.LX + "x" + bf.field.DensityField.LY
                + "x" + bf.field.DensityField.LZ + " = " + bf.field.DensityField.SAMPLES
                + " samples, " + (bf.field.DensityField.SAMPLES * 2 / 1024) + " KiB/chunk");

        long t0 = System.nanoTime();
        bf.field.DensityField a = bf.field.DensityField.generate(world.gen, 0, 0);
        long t1 = System.nanoTime();
        bf.field.DensityField b = bf.field.DensityField.generate(world.gen, 0, 0);
        long t2 = System.nanoTime();
        say(String.format("field gen            : %.1f ms then %.1f ms", (t1 - t0) / 1e6, (t2 - t1) / 1e6));
        say("hash A               : 0x" + Long.toHexString(a.hash()));
        say("hash B               : 0x" + Long.toHexString(b.hash()));
        say(a.hash() == b.hash() ? "DETERMINISM          : PASS" : "DETERMINISM          : *** FAIL ***");

        float savedWarp = bf.world.WorldGen.WARP_AMP;
        double[] warped = coherence(a, world);
        say(String.format("coherence (warp %.2f) : n=%d mean %.3f max %.3f  >1.0: %d",
                savedWarp, (int) warped[3], warped[0], warped[1], (int) warped[2]));

        bf.world.WorldGen.WARP_AMP = 0f;
        bf.field.DensityField base = bf.field.DensityField.generate(world.gen, 0, 0);
        double[] flat = coherence(base, world);
        bf.world.WorldGen.WARP_AMP = savedWarp;
        say(String.format("coherence (warp 0.00): n=%d mean %.3f max %.3f  >1.0: %d",
                (int) flat[3], flat[0], flat[1], (int) flat[2]));

        boolean gate = flat[0] < 0.20 && flat[1] < 1.0;
        say(gate ? "GEOMETRY GATE        : PASS (zero-warp field matches block terrain)"
                : "GEOMETRY GATE        : *** FAIL *** (pipeline error, not warp)");
        say(warped[2] <= 0 ? "COHERENCE            : PASS"
                : "COHERENCE            : INFO - " + (int) warped[2]
                + " columns deviate >1 block from intentional warp");

        float[] g = new float[3];
        a.gradient(8.5, 70.0, 8.5, g);
        say(String.format("gradient probe @70   : (%.3f, %.3f, %.3f)", g[0], g[1], g[2]));
        say("edits                : " + a.countEdits() + " (U1 expects 0)");
        say("========================================================");

        try {
            java.nio.file.Path dir = java.nio.file.Paths.get("bf-debug");
            java.nio.file.Files.createDirectories(dir);
            try (PrintWriter pw = new PrintWriter(dir.resolve("field-report.txt").toFile())) {
                for (String s : LOG) pw.println(s);
            }
        } catch (IOException e) { System.err.println("cannot write field-report: " + e); }
    }

    /** Terrain-only coherence: ignores LOG/LEAVES (tree CSG is a U3 feature-graph job). */
    private static double[] coherence(bf.field.DensityField f, bf.world.World world) {
        int over = 0, n = 0;
        double maxDev = 0, sum = 0;
        for (int lx = 0; lx < 16; lx++) for (int lz = 0; lz < 16; lz++) {
            int top = -1;
            for (int y = 255; y >= 0; y--) {
                int id = world.getBlock(lx, y, lz);
                if (id == -1) break;
                if (id == bf.game.Blocks.LOG || id == bf.game.Blocks.LEAVES) continue;
                if (bf.game.Blocks.solid(id) && !bf.game.Blocks.cross(id)) { top = y; break; }
            }
            if (top < 0) continue;
            double blockSurf = top + 1.0;

            double fieldSurf = Double.NaN;
            float prev = f.sampleTrilin(lx + 0.5, 256, lz + 0.5);
            for (int y = 255; y >= 0; y--) {
                float cur = f.sampleTrilin(lx + 0.5, y, lz + 0.5);
                if (prev > 0f && cur <= 0f) { fieldSurf = y + cur / (cur - prev); break; }
                prev = cur;
            }
            if (Double.isNaN(fieldSurf)) continue;

            double dev = Math.abs(fieldSurf - blockSurf);
            sum += dev; n++;
            if (dev > maxDev) maxDev = dev;
            if (dev > 1.0) over++;
        }
        return new double[]{ n > 0 ? sum / n : 0.0, maxDev, over, n };
    }
    /** U2 gate: index validity + cross-chunk seam stitch. */
    public static void smoothChecks(bf.world.World world) {
        LOG.clear();
        say("=========== SMOOTH MESH CHECKS (U2 / M3.2) ===========");
        bf.world.Chunk a = world.chunkAt(0, 0), b = world.chunkAt(1, 0);
        if (a == null || b == null || !a.hasData || !b.hasData) { say("chunks not ready"); return; }
        if (a.field == null) a.field = bf.field.DensityField.generate(world.gen, 0, 0);
        if (b.field == null) b.field = bf.field.DensityField.generate(world.gen, 1, 0);

        long t0 = System.nanoTime();
        bf.world.SurfaceNets.Result ra = bf.world.SurfaceNets.mesh(world.gen, a, a.field);
        long t1 = System.nanoTime();
        bf.world.SurfaceNets.Result rb = bf.world.SurfaceNets.mesh(world.gen, b, b.field);

        int va = ra.verts().length / 9, vb = rb.verts().length / 9;
        say(String.format("chunk(0,0): %d verts, %d tris  (%.1f ms)", va, ra.indices().length / 3, (t1 - t0) / 1e6));
        say(String.format("chunk(1,0): %d verts, %d tris", vb, rb.indices().length / 3));

        int bad = 0, degen = 0;
        for (int i = 0; i < ra.indices().length; i += 3) {
            int i0 = ra.indices()[i], i1 = ra.indices()[i + 1], i2 = ra.indices()[i + 2];
            if (i0 < 0 || i1 < 0 || i2 < 0 || i0 >= va || i1 >= va || i2 >= va) { bad++; continue; }
            if (i0 == i1 || i1 == i2 || i0 == i2) degen++;
        }
        say("index range errors   : " + bad + (bad == 0 ? "  PASS" : "  *** FAIL ***"));
        say("degenerate triangles : " + degen + (degen == 0 ? "  PASS" : "  *** FAIL ***"));

        java.util.HashSet<Long> seam = new java.util.HashSet<>();
        float[] vbb = rb.verts();
        for (int i = 0; i < vb; i++) {
            float x = vbb[i * 9];
            if (x <= 1.0f) seam.add(qkey(x, vbb[i * 9 + 1], vbb[i * 9 + 2]));
        }
        int border = 0, matched = 0;
        float[] vaa = ra.verts();
        for (int i = 0; i < va; i++) {
            float x = vaa[i * 9];
            if (x >= 16.0f) {
                border++;
                if (seam.contains(qkey(x - 16f, vaa[i * 9 + 1], vaa[i * 9 + 2]))) matched++;
            }
        }
        say(String.format("seam stitch          : %d/%d border verts match neighbour", matched, border));
        say(border > 0 && matched == border ? "WATERTIGHT           : PASS"
                : "WATERTIGHT           : *** FAIL *** (cracks at chunk border)");
        say("=====================================================");
        try {
            java.nio.file.Path dir = java.nio.file.Paths.get("bf-debug");
            java.nio.file.Files.createDirectories(dir);
            try (PrintWriter pw = new PrintWriter(dir.resolve("smooth-report.txt").toFile())) {
                for (String s : LOG) pw.println(s);
            }
        } catch (IOException e) { System.err.println("cannot write smooth-report: " + e); }
    }

    private static long qkey(float x, float y, float z) {
        long qx = Math.round(x * 1024f), qy = Math.round(y * 1024f), qz = Math.round(z * 1024f);
        return (qx * 73856093L) ^ (qy * 19349663L) ^ (qz * 83492791L);
    }
    private SelfTest() {}
}