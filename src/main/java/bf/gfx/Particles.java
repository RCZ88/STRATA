package bf.gfx;

import bf.game.Blocks;
import bf.world.World;
import org.lwjgl.opengl.GL45C;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.ArrayList;
import java.util.List;

import static org.lwjgl.opengl.GL45C.*;

/** Point-sprite particles: mining bursts, dust, splash. Colors from atlas. */
public final class Particles {
    private static final int MAX = 2048;
    private static final int FLOATS = 8; // x,y,z, r,g,b, size, life01

    private static final class P {
        double x, y, z, vx, vy, vz;
        float r, g, b, size;
        double life, maxLife;
    }

    private final List<P> live = new ArrayList<>();
    private final Atlas atlas;
    private int vao, vbo;
    private final ByteBuffer buf = ByteBuffer.allocateDirect(MAX * FLOATS * 4).order(ByteOrder.nativeOrder());
    private int count;

    public Particles(Atlas atlas) { this.atlas = atlas; }

    public void init() {
        vao = glGenVertexArrays();
        vbo = glGenBuffers();
        glBindVertexArray(vao);
        glBindBuffer(GL_ARRAY_BUFFER, vbo);
        glBufferData(GL_ARRAY_BUFFER, MAX * FLOATS * 4, GL_STREAM_DRAW);
        glEnableVertexAttribArray(0);
        glVertexAttribPointer(0, 3, GL_FLOAT, false, 32, 0);
        glEnableVertexAttribArray(1);
        glVertexAttribPointer(1, 3, GL_FLOAT, false, 32, 12);
        glEnableVertexAttribArray(2);
        glVertexAttribPointer(2, 1, GL_FLOAT, false, 32, 24);
        glBindBuffer(GL_ARRAY_BUFFER, 0);
        glBindVertexArray(0);
    }

    private float[] tileColor(int id) {
        int layer;
        if (bf.game.Tools.isTool(id)) {
            // tools live outside the block registry: use their own atlas sprite
            bf.game.Tools.Def td = bf.game.Tools.def(id);
            layer = td != null ? td.layer : -1;
        } else {
            layer = Atlas.sideLayer(id);
        }
        if (layer < 0) return new float[]{0.6f, 0.6f, 0.6f};
        int c = atlas.avgColor(layer);
        return new float[]{((c >> 16) & 255) / 255f, ((c >> 8) & 255) / 255f, (c & 255) / 255f};
    }

    public void burst(World w, int x, int y, int z, int id, int n) {
        float[] c = tileColor(id);
        for (int i = 0; i < n && live.size() < MAX; i++) {
            P p = new P();
            p.x = x + 0.15 + Math.random() * 0.7;
            p.y = y + 0.15 + Math.random() * 0.7;
            p.z = z + 0.15 + Math.random() * 0.7;
            p.vx = (Math.random() - 0.5) * 0.14;
            p.vy = 0.06 + Math.random() * 0.12;
            p.vz = (Math.random() - 0.5) * 0.14;
            float v = 0.85f + (float) Math.random() * 0.3f;
            p.r = c[0] * v; p.g = c[1] * v; p.b = c[2] * v;
            p.size = 2.2f + (float) Math.random() * 2.4f;
            p.maxLife = 0.7 + Math.random() * 0.5;
            p.life = p.maxLife;
            live.add(p);
        }
    }

    public void dust(World w, double x, double y, double z, int groundId) {
        float[] c = tileColor(groundId > 0 ? groundId : Blocks.DIRT);
        for (int i = 0; i < 2 && live.size() < MAX; i++) {
            P p = new P();
            p.x = x + (Math.random() - 0.5) * 0.7;
            p.y = y + 0.03;
            p.z = z + (Math.random() - 0.5) * 0.7;
            p.vx = (Math.random() - 0.5) * 0.02;
            p.vy = 0.02 + Math.random() * 0.03;
            p.vz = (Math.random() - 0.5) * 0.02;
            p.r = c[0]; p.g = c[1]; p.b = c[2];
            p.size = 1.6f + (float) Math.random() * 1.4f;
            p.maxLife = 0.45 + Math.random() * 0.25;
            p.life = p.maxLife;
            live.add(p);
        }
    }

    public void splash(World w, double x, double y, double z, int n) {
        for (int i = 0; i < n && live.size() < MAX; i++) {
            P p = new P();
            p.x = x + (Math.random() - 0.5) * 0.8;
            p.y = y + 0.05;
            p.z = z + (Math.random() - 0.5) * 0.8;
            p.vx = (Math.random() - 0.5) * 0.08;
            p.vy = 0.10 + Math.random() * 0.14;
            p.vz = (Math.random() - 0.5) * 0.08;
            p.r = 0.45f; p.g = 0.62f; p.b = 0.85f;
            p.size = 1.6f + (float) Math.random() * 1.2f;
            p.maxLife = 0.5 + Math.random() * 0.3;
            p.life = p.maxLife;
            live.add(p);
        }
    }

    public void update(World w, float dt) {
        for (int i = live.size() - 1; i >= 0; i--) {
            P p = live.get(i);
            p.life -= dt;
            if (p.life <= 0) { live.remove(i); continue; }
            p.vy -= 0.35 * dt;
            double nx = p.x + p.vx * dt, ny = p.y + p.vy * dt, nz = p.z + p.vz * dt;
            if (w.isSolidAt((int) Math.floor(nx), (int) Math.floor(p.y), (int) Math.floor(p.z))) { p.vx = 0; nx = p.x; }
            if (w.isSolidAt((int) Math.floor(p.x), (int) Math.floor(ny), (int) Math.floor(p.z))) { p.vy = 0; p.vx *= 0.6; p.vz *= 0.6; ny = p.y; }
            if (w.isSolidAt((int) Math.floor(p.x), (int) Math.floor(p.y), (int) Math.floor(nz))) { p.vz = 0; nz = p.z; }
            p.x = nx; p.y = ny; p.z = nz;
        }
    }

    public void render(org.joml.Matrix4f vp, float width, float height, double camX, double camY, double camZ) {
        count = Math.min(live.size(), MAX);
        if (count == 0) return;
        buf.clear();
        for (int i = 0; i < count; i++) {
            P p = live.get(i);
            buf.putFloat((float) p.x).putFloat((float) p.y).putFloat((float) p.z);
            buf.putFloat(p.r).putFloat(p.g).putFloat(p.b);
            buf.putFloat(p.size).putFloat((float) (p.life / p.maxLife));
        }
        buf.flip();
        glBindVertexArray(vao);
        glBindBuffer(GL_ARRAY_BUFFER, vbo);
        glBufferSubData(GL_ARRAY_BUFFER, 0, buf);
        glDepthMask(false);
        glEnable(GL_BLEND);
        glBlendFunc(GL_SRC_ALPHA, GL_ONE_MINUS_SRC_ALPHA);
        glDrawArrays(GL_POINTS, 0, count);
        glDisable(GL_BLEND);
        glDepthMask(true);
        glBindBuffer(GL_ARRAY_BUFFER, 0);
        glBindVertexArray(0);
    }

    public int live() { return live.size(); }

    public void shutdown() {
        if (vbo != 0) GL45C.glDeleteBuffers(vbo);
        if (vao != 0) GL45C.glDeleteVertexArrays(vao);
    }
}
