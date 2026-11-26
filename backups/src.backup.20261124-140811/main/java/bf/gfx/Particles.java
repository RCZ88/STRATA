package bf.gfx;

import bf.game.Blocks;
import bf.world.World;
import org.joml.Matrix4f;

import java.util.Random;

import static org.lwjgl.opengl.GL45.*;

/** Billboarded block-shard particles with gravity, bounce and lifetime. Fixed pool, zero allocation per frame. */
public final class Particles {
    private static final int MAX = 700;
    private static final int FLOATS = 7; // pos3 uv2 layer1 light1

    private final float[] px = new float[MAX], py = new float[MAX], pz = new float[MAX];
    private final float[] vx = new float[MAX], vy = new float[MAX], vz = new float[MAX];
    private final float[] life = new float[MAX], max = new float[MAX], size = new float[MAX];
    private final float[] uo = new float[MAX], vo = new float[MAX];
    private final int[] layer = new int[MAX];
    private int count;

    private final Buf buf = new Buf();
    private final Random rnd = new Random(9182);
    public Shader shader;
    private int vao, vbo;

    public void init() {
        shader = new Shader(Shader.PART_VS, Shader.PART_FS);
        shader.require("uTex", GL_SAMPLER_2D_ARRAY);
        vao = glGenVertexArrays(); vbo = glGenBuffers();
        glBindVertexArray(vao);
        glBindBuffer(GL_ARRAY_BUFFER, vbo);
        glBufferData(GL_ARRAY_BUFFER, (long) MAX * 6 * FLOATS * 4, GL_DYNAMIC_DRAW);
        glEnableVertexAttribArray(0); glVertexAttribPointer(0, 3, GL_FLOAT, false, 28, 0);
        glEnableVertexAttribArray(1); glVertexAttribPointer(1, 2, GL_FLOAT, false, 28, 12);
        glEnableVertexAttribArray(2); glVertexAttribPointer(2, 1, GL_FLOAT, false, 28, 20);
        glEnableVertexAttribArray(3); glVertexAttribPointer(3, 1, GL_FLOAT, false, 28, 24);
        glBindVertexArray(0);
    }

    public void burst(World w, int bx, int by, int bz, int id, int n) {
        int L = Blocks.tiles(id)[1];
        for (int i = 0; i < n; i++) {
            int k = count < MAX ? count++ : rnd.nextInt(MAX);
            px[k] = bx + 0.15f + rnd.nextFloat() * 0.7f;
            py[k] = by + 0.15f + rnd.nextFloat() * 0.7f;
            pz[k] = bz + 0.15f + rnd.nextFloat() * 0.7f;
            vx[k] = (rnd.nextFloat() - 0.5f) * 3.4f;
            vy[k] = rnd.nextFloat() * 3.6f + 1.0f;
            vz[k] = (rnd.nextFloat() - 0.5f) * 3.4f;
            max[k] = life[k] = 0.55f + rnd.nextFloat() * 0.65f;
            size[k] = 0.055f + rnd.nextFloat() * 0.075f;
            uo[k] = rnd.nextInt(12) / 16f; vo[k] = rnd.nextInt(12) / 16f;
            layer[k] = L;
        }
    }

    public void dust(World w, double x, double y, double z, int id) {
        if (id <= 0 || Blocks.cross(id)) return;
        int k = count < MAX ? count++ : rnd.nextInt(MAX);
        px[k] = (float) x + (rnd.nextFloat() - 0.5f) * 0.4f;
        py[k] = (float) y + 0.04f;
        pz[k] = (float) z + (rnd.nextFloat() - 0.5f) * 0.4f;
        vx[k] = (rnd.nextFloat() - 0.5f) * 0.7f; vy[k] = 0.7f + rnd.nextFloat();
        vz[k] = (rnd.nextFloat() - 0.5f) * 0.7f;
        max[k] = life[k] = 0.3f + rnd.nextFloat() * 0.25f;
        size[k] = 0.04f;
        uo[k] = rnd.nextInt(12) / 16f; vo[k] = rnd.nextInt(12) / 16f;
        layer[k] = Blocks.tiles(id)[1];
    }

    public void update(World w, float dt) {
        for (int i = 0; i < count; i++) {
            if (life[i] <= 0) continue;
            life[i] -= dt;
            vy[i] -= 16f * dt;
            float nx = px[i] + vx[i] * dt, ny = py[i] + vy[i] * dt, nz = pz[i] + vz[i] * dt;
            if (w.isSolid((int) Math.floor(nx), (int) Math.floor(py[i]), (int) Math.floor(pz[i]))) { vx[i] *= -0.3f; nx = px[i]; }
            if (w.isSolid((int) Math.floor(px[i]), (int) Math.floor(ny), (int) Math.floor(pz[i]))) {
                if (vy[i] < 0) { vy[i] = 0; vx[i] *= 0.6f; vz[i] *= 0.6f; } else vy[i] = 0;
                ny = py[i];
            }
            if (w.isSolid((int) Math.floor(px[i]), (int) Math.floor(py[i]), (int) Math.floor(nz))) { vz[i] *= -0.3f; nz = pz[i]; }
            px[i] = nx; py[i] = ny; pz[i] = nz;
        }
        int w2 = 0;
        for (int i = 0; i < count; i++) if (life[i] > 0) { if (w2 != i) copy(i, w2); w2++; }
        count = w2;
    }

    private void copy(int from, int to) {
        px[to]=px[from]; py[to]=py[from]; pz[to]=pz[from];
        vx[to]=vx[from]; vy[to]=vy[from]; vz[to]=vz[from];
        life[to]=life[from]; max[to]=max[from]; size[to]=size[from];
        uo[to]=uo[from]; vo[to]=vo[from]; layer[to]=layer[from];
    }

    public int live() { return count; }

    public void render(Matrix4f vp, float camX, float camY, float camZ,
                       float rightX, float rightY, float rightZ, float upX, float upY, float upZ,
                       int atlas, World w, float dayLight) {
        if (count == 0) return;
        buf.reset();
        for (int i = 0; i < count; i++) {
            float s = size[i] * Math.min(1f, life[i] / max[i] * 2.2f);
            float cx = px[i], cy = py[i], cz = pz[i];
            int sky = w.getSky((int) Math.floor(cx), (int) Math.floor(cy), (int) Math.floor(cz));
            int blk = w.getBlk((int) Math.floor(cx), (int) Math.floor(cy), (int) Math.floor(cz));
            float L = Math.max(0.08f, Math.max(sky / 15f * dayLight, blk / 15f));
            float rx = rightX * s, ry = rightY * s, rz = rightZ * s;
            float ux = upX * s, uy = upY * s, uz = upZ * s;
            float u0 = uo[i], v0 = vo[i], u1 = u0 + 4 / 16f, v1 = v0 + 4 / 16f;
            float[][] q = {
                    {cx - rx - ux, cy - ry - uy, cz - rz - uz, u0, v1},
                    {cx + rx - ux, cy + ry - uy, cz + rz - uz, u1, v1},
                    {cx + rx + ux, cy + ry + uy, cz + rz + uz, u1, v0},
                    {cx - rx - ux, cy - ry - uy, cz - rz - uz, u0, v1},
                    {cx + rx + ux, cy + ry + uy, cz + rz + uz, u1, v0},
                    {cx - rx + ux, cy - ry + uy, cz - rz + uz, u0, v0}};
            for (float[] v : q) {
                buf.add(v[0]); buf.add(v[1]); buf.add(v[2]);
                buf.add(v[3]); buf.add(v[4]); buf.add(layer[i]); buf.add(L);
            }
        }
        shader.use();
        shader.setMat4("uVP", vp);
        shader.set1i("uTex", 0);
        glActiveTexture(GL_TEXTURE0);
        glBindTexture(GL_TEXTURE_2D_ARRAY, atlas);
        glBindVertexArray(vao);
        glBindBuffer(GL_ARRAY_BUFFER, vbo);
        glBufferSubData(GL_ARRAY_BUFFER, 0, buf.trim());
        glDrawArrays(GL_TRIANGLES, 0, buf.n / FLOATS);
        glBindVertexArray(0);
    }
}