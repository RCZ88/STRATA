package bf.gfx;

import bf.entity.Player;
import bf.game.Blocks;
import bf.game.Journal;
import bf.phys.Physics;
import bf.world.World;
import java.awt.*;
import java.awt.image.BufferedImage;
import static org.lwjgl.opengl.GL45.*;

public final class Hud {
    private final Renderer renderer;
    public Shader shader;
    public int fontTex;
    private int vao, vbo;
    private final Buf flat = new Buf(), icons = new Buf(), text = new Buf();
    public boolean showControls;

    public Hud(Renderer r) { this.renderer = r; }

    public void init() {
        shader = new Shader(Shader.HUD_VS, Shader.HUD_FS);
        shader.require("uFont", GL_SAMPLER_2D);
        shader.require("uAtlas", GL_SAMPLER_2D_ARRAY);
        BufferedImage img = new BufferedImage(256, 256, BufferedImage.TYPE_INT_ARGB);
        Graphics2D g = img.createGraphics();
        g.setRenderingHint(RenderingHints.KEY_TEXT_ANTIALIASING, RenderingHints.VALUE_TEXT_ANTIALIAS_ON);
        g.setFont(new Font(Font.MONOSPACED, Font.BOLD, 14));
        g.setColor(Color.WHITE);
        for (int ch = 32; ch < 127; ch++) {
            int cell = ch - 32;
            g.drawString(String.valueOf((char) ch), (cell % 16) * 16 + 1, (cell / 16) * 16 + 13);
        }
        g.dispose();
        int[] argb = img.getRGB(0, 0, 256, 256, null, 0, 256);
        int[] rgba = new int[argb.length];
        for (int i = 0; i < argb.length; i++) {
            int p = argb[i];
            rgba[i] = ((p >> 16) & 255) | (((p >> 8) & 255) << 8) | ((p & 255) << 16) | ((p >>> 24) << 24);
        }
        fontTex = glGenTextures();
        glBindTexture(GL_TEXTURE_2D, fontTex);
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, GL_LINEAR);
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, GL_LINEAR);
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_S, GL_CLAMP_TO_EDGE);
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_T, GL_CLAMP_TO_EDGE);
        glTexImage2D(GL_TEXTURE_2D, 0, GL_RGBA8, 256, 256, 0, GL_RGBA, GL_UNSIGNED_BYTE, rgba);
        vao = glGenVertexArrays(); vbo = glGenBuffers();
        glBindVertexArray(vao);
        glBindBuffer(GL_ARRAY_BUFFER, vbo);
        glBufferData(GL_ARRAY_BUFFER, 1 << 20, GL_DYNAMIC_DRAW);
        glEnableVertexAttribArray(0); glVertexAttribPointer(0, 2, GL_FLOAT, false, 36, 0);
        glEnableVertexAttribArray(1); glVertexAttribPointer(1, 2, GL_FLOAT, false, 36, 8);
        glEnableVertexAttribArray(2); glVertexAttribPointer(2, 4, GL_FLOAT, false, 36, 16);
        glEnableVertexAttribArray(3); glVertexAttribPointer(3, 1, GL_FLOAT, false, 36, 32);
        glBindVertexArray(0);
    }

    private static void v(Buf b, float x, float y, float u, float vv, float r, float g, float bl, float a, float L) {
        b.add(x); b.add(y); b.add(u); b.add(vv); b.add(r); b.add(g); b.add(bl); b.add(a); b.add(L);
    }
    private static void rect(Buf b, float x, float y, float w, float h, float r, float g, float bl, float a) {
        v(b,x,y,0,0,r,g,bl,a,0); v(b,x+w,y,0,0,r,g,bl,a,0); v(b,x+w,y+h,0,0,r,g,bl,a,0);
        v(b,x,y,0,0,r,g,bl,a,0); v(b,x+w,y+h,0,0,r,g,bl,a,0); v(b,x,y+h,0,0,r,g,bl,a,0);
    }
    private static void tex(Buf b, float x, float y, float w, float h, float u0, float v0, float u1, float v1,
                            float r, float g, float bl, float a, float L) {
        v(b,x,y,u0,v0,r,g,bl,a,L); v(b,x+w,y,u1,v0,r,g,bl,a,L); v(b,x+w,y+h,u1,v1,r,g,bl,a,L);
        v(b,x,y,u0,v0,r,g,bl,a,L); v(b,x+w,y+h,u1,v1,r,g,bl,a,L); v(b,x,y+h,u0,v1,r,g,bl,a,L);
    }
    private void glyph(char ch, float x, float y, float r, float g, float bl, float a) {
        if (ch < 32 || ch > 126) ch = '?';
        int cell = ch - 32;
        float u0 = (cell % 16) * 16 / 256f, v0 = (cell / 16) * 16 / 256f;
        tex(text, x, y, 16, 16, u0, v0, u0 + 16 / 256f, v0 + 16 / 256f, r, g, bl, a, 0);
    }
    private void str(String s, float x, float y, float r, float g, float bl) {
        for (int i = 0; i < s.length(); i++) glyph(s.charAt(i), x + i * 8 + 1, y + 1, 0.04f, 0.05f, 0.07f, 0.85f);
        for (int i = 0; i < s.length(); i++) glyph(s.charAt(i), x + i * 8, y, r, g, bl, 1);
    }
    private void flush(Buf b, int mode) {
        if (b.n == 0) return;
        shader.set1i("uMode", mode);
        glBindBuffer(GL_ARRAY_BUFFER, vbo);
        glBufferSubData(GL_ARRAY_BUFFER, 0, b.trim());
        glDrawArrays(GL_TRIANGLES, 0, b.n / 9);
    }

    private void drawHudBuffers(int w, int h) {
        glDisable(GL_DEPTH_TEST); glDisable(GL_CULL_FACE);
        glEnable(GL_BLEND); glBlendFunc(GL_SRC_ALPHA, GL_ONE_MINUS_SRC_ALPHA);
        shader.use();
        shader.set2f("uScreen", w, h);
        shader.set1i("uFont", 0); shader.set1i("uAtlas", 1);
        glActiveTexture(GL_TEXTURE0); glBindTexture(GL_TEXTURE_2D, fontTex);
        glActiveTexture(GL_TEXTURE1); glBindTexture(GL_TEXTURE_2D_ARRAY, renderer.atlas);
        glBindVertexArray(vao);
        flush(flat, 0); flush(icons, 2); flush(text, 1);
        glBindVertexArray(0);
        glDisable(GL_BLEND);
        glActiveTexture(GL_TEXTURE0);
    }

    public void render(int w, int h, Player p, float alpha, int fps, boolean debug, boolean grabbed,
                       World world, int[] hotbar, int slot, Journal journal, boolean rewinding,
                       double rewindFrac, int particles, String toast) {
        flat.reset(); icons.reset(); text.reset();
        if (p.headUnder()) rect(flat, 0, 0, w, h, 0.08f, 0.24f, 0.62f, 0.28f);
        rect(flat, w / 2f - 8, h / 2f - 1, 16, 2, 1, 1, 1, 0.85f);
        rect(flat, w / 2f - 1, h / 2f - 8, 2, 16, 1, 1, 1, 0.85f);
        if (p.breaking && p.breakProgress > 0) {
            float bw = 44;
            rect(flat, w / 2f - bw / 2, h / 2f + 14, bw, 4, 0, 0, 0, 0.5f);
            rect(flat, w / 2f - bw / 2, h / 2f + 14, bw * (float) p.breakProgress, 4, 0.45f, 0.95f, 0.6f, 1f);
        }
        float barX = (w - 220) / 2f, barY = h - 32;
        rect(flat, barX - 2, barY - 2, 224, 32, 0.04f, 0.05f, 0.08f, 0.75f);
        for (int i = 0; i < 9; i++) {
            float ix = barX + 2 + i * 24, iy = barY + 2;
            rect(flat, ix, iy, 24, 24, 0.11f, 0.14f, 0.19f, 0.95f);
            tex(icons, ix + 2, iy + 2, 20, 20, 0, 0, 1, 1, 1, 1, 1, 1, Blocks.tiles(hotbar[i])[2]);
            if (i == slot) {
                rect(flat, ix - 1, iy - 1, 26, 2, 0.45f, 0.95f, 0.65f, 1f);
                rect(flat, ix - 1, iy + 23, 26, 2, 0.45f, 0.95f, 0.65f, 1f);
                rect(flat, ix - 1, iy + 1, 2, 22, 0.45f, 0.95f, 0.65f, 1f);
                rect(flat, ix + 23, iy + 1, 2, 22, 0.45f, 0.95f, 0.65f, 1f);
            }
        }
        str(Blocks.label(hotbar[slot]), barX, barY - 18, 0.9f, 1f, 0.85f);
        float jx = 14, jy = h - 74;
        rect(flat, jx, jy, 168, 40, 0.05f, 0.07f, 0.11f, 0.8f);
        rect(flat, jx, jy, 3, 40, 0.55f, 0.45f, 0.95f, 1f);
        str("CHRONOSHARD", jx + 10, jy + 4, 0.72f, 0.62f, 1f);
        double span = journal.spanSeconds();
        rect(flat, jx + 10, jy + 22, 148, 6, 0.12f, 0.14f, 0.2f, 1f);
        rect(flat, jx + 10, jy + 22, (float) (148 * Math.min(1, span / 60.0)), 6, 0.42f, 0.34f, 0.85f, 1f);
        str(String.format("%.1fs  %d edits  [hold Z]", span, journal.size()), jx + 10, jy + 30, 0.5f, 0.55f, 0.7f);
        if (rewinding) {
            rect(flat, 0, 0, w, h, 0.18f, 0.10f, 0.32f, 0.30f);
            float tw = Math.min(720, w - 120), tx = (w - tw) / 2, ty = h / 2f + 90;
            rect(flat, tx, ty, tw, 10, 0.08f, 0.06f, 0.14f, 0.95f);
            rect(flat, tx, ty, (float) (tw * rewindFrac), 10, 0.62f, 0.42f, 1f, 1f);
            rect(flat, (float) (tx + tw * rewindFrac) - 2, ty - 6, 4, 22, 0.95f, 0.85f, 1f, 1f);
            String s = "REWIND  " + String.format("%.1f", (1 - rewindFrac) * journal.spanSeconds()) + "s back  -  release Z to commit";
            str(s, (w - s.length() * 8) / 2f, ty - 26, 0.95f, 0.85f, 1f);
        }
        if (debug) {
            double rx = p.px + (p.x - p.px) * alpha, ry = p.py + (p.y - p.py) * alpha, rz = p.pz + (p.z - p.pz) * alpha;
            int bx = (int) Math.floor(rx), by = (int) Math.floor(ry), bz = (int) Math.floor(rz);
            float yawDeg = ((p.yaw * 180f / (float) Math.PI) % 360 + 360) % 360;
            String facing = yawDeg < 45 || yawDeg >= 315 ? "north -Z" : yawDeg < 135 ? "east +X"
                    : yawDeg < 225 ? "south +Z" : "west -X";
            int meshed = 0; for (var c : world.map.values()) if (c.meshed) meshed++;
            Runtime rt = Runtime.getRuntime();
            double support = Physics.supportTop(world, p.aabb());
            String[] lines = {
                    "Blockforge M2  |  " + fps + " fps  |  particles " + particles,
                    String.format("XYZ %.3f / %.3f / %.3f", rx, ry, rz),
                    String.format("vel %.4f %.4f %.4f   substeps %d", p.vx, p.vy, p.vz, p.diagBoxes),
                    "GROUND: " + (p.onGround ? "YES" : "no") + "   supportTop=" + (Double.isNaN(support) ? "none" : String.format("%.3f", support)),
                    "under feet: " + p.diagUnder,
                    "facing " + facing + String.format("  yaw %.1f pitch %.1f", yawDeg, p.pitch * 180f / (float) Math.PI),
                    "biome " + world.gen.biomeName(bx, bz) + "   light sky " + world.getSky(bx, by, bz) + " blk " + world.getBlk(bx, by, bz),
                    "chunks " + world.map.size() + " / meshed " + meshed + "   mem " + ((rt.totalMemory() - rt.freeMemory()) >> 20) + "MB",
                    "registry " + bf.game.BlockRegistry.get().count() + " blocks  src=" + bf.game.BlockRegistry.get().source(),
                    "step-assist " + (p.stepAssist ? "ON" : "off") + "   " + (p.flying ? "FLYING" : p.onGround ? "grounded" : "airborne"),
            };
            for (int i = 0; i < lines.length; i++) {
                rect(flat, 3, 3 + i * 14, lines[i].length() * 8 + 6, 14, 0.02f, 0.03f, 0.05f, 0.55f);
                str(lines[i], 6, 4 + i * 14, 0.85f, 0.95f, 1f);
            }
        }
        if (toast != null && !toast.isEmpty()) {
            float tw2 = toast.length() * 8 + 20;
            rect(flat, (w - tw2) / 2, 64, tw2, 24, 0.06f, 0.09f, 0.13f, 0.92f);
            rect(flat, (w - tw2) / 2, 64, 3, 24, 0.45f, 0.95f, 0.6f, 1f);
            str(toast, (w - tw2) / 2 + 12, 70, 0.9f, 1f, 0.88f);
        }
        if (!grabbed) {
            String s = "click to capture mouse  -  Esc releases";
            str(s, (w - s.length() * 8) / 2f, h / 2f + 30, 1f, 0.95f, 0.6f);
        }
        drawHudBuffers(w, h);
    }

    public void renderConsole(bf.ui.Console cons, int w, int h) {
        if (!cons.open) return;
        flat.reset(); text.reset(); icons.reset();
        rect(flat, 0, 0, w, h, 0.01f, 0.02f, 0.04f, 0.62f);
        float bx = 20, bw = w - 40f;
        int n = Math.max(1, cons.messages.size());
        float boxH = 40 + n * 16;
        float by = h - 46 - boxH;
        rect(flat, bx, by, bw, boxH, 0.05f, 0.07f, 0.11f, 0.96f);
        rect(flat, bx, by, bw, 3, 0.42f, 0.88f, 0.58f, 1f);
        int i = 0;
        for (String m : cons.messages) { str(m, bx + 10, by + 10 + i * 16, 0.74f, 0.86f, 0.96f); i++; }
        rect(flat, bx + 8, by + boxH - 26, bw - 16, 20, 0.10f, 0.13f, 0.18f, 1f);
        str("> " + cons.text + "_", bx + 12, by + boxH - 23, 0.92f, 1f, 0.86f);
        str("/help  /time  /seed  /tp  /fly  /mode  /give   |   Enter run, Esc close", bx + 10, by + boxH + 8, 0.45f, 0.56f, 0.70f);
        drawHudBuffers(w, h);
    }

    public void renderControls(int w, int h, World world, Player p) {
        flat.reset(); text.reset(); icons.reset();
        rect(flat, 0, 0, w, h, 0.01f, 0.02f, 0.04f, 0.66f);
        float pw = 460, ph = 400, px = (w - pw) / 2, py = (h - ph) / 2;
        rect(flat, px, py, pw, ph, 0.06f, 0.08f, 0.12f, 0.97f);
        rect(flat, px, py, pw, 3, 0.42f, 0.88f, 0.58f, 1f);
        str("CONTROLS  &  SETTINGS   (C to close)", px + 16, py + 12, 0.95f, 1f, 0.85f);
        String[] lines = {
                "WASD move        SPACE jump       F fly",
                "CTRL sprint      SHIFT sneak      G step-assist",
                "LMB mine         RMB place        MMB pick block",
                "1-9 / wheel      select hotbar    E inventory",
                "T or /           command console  C this panel",
                "F3 debug HUD     F4 debug view    F5 backface cull",
                "F6 reload json   F7 save json     F10 smooth/block",
                "HOLD Z           Chronoshard rewind",
                "",
                "CONSOLE COMMANDS",
                "/time day|night|noon|dawn|dusk|<0..1>",
                "/seed            show seed     /seed <n> new world",
                "/tp <x> <y> <z>  teleport      /fly on|off",
                "/mode block|smooth             /give <block_key>",
                "",
                "STATE   seed=" + world.seed + "   time=" + String.format("%.2f", world.dayTime)
                        + "   mode=" + (world.smooth ? "smooth" : "block")
                        + (p.flying ? "   FLYING" : ""),
        };
        for (int i = 0; i < lines.length; i++)
            str(lines[i], px + 16, py + 40 + i * 18, 0.75f, 0.86f, 0.96f);
        drawHudBuffers(w, h);
    }
}
