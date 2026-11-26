package bf.gfx;

import bf.game.BlockRegistry;
import bf.game.Blocks;
import org.joml.Matrix4f;

import static org.lwjgl.opengl.GL45.*;

/** First-person held block / arm with swing + bob, and the block-break crack overlay. */
public final class HandRenderer {
    private static final int FLOATS = 9;
    private Shader chunkShader;
    private int vao, vbo, count, cachedId = -1;
    private int crackVao, crackVbo, crackCount;
    private final Buf buf = new Buf();
    private final Matrix4f model = new Matrix4f(), mvp = new Matrix4f();

    public void init(Shader chunkShader) {
        this.chunkShader = chunkShader;
        vao = glGenVertexArrays(); vbo = glGenBuffers();
        crackVao = glGenVertexArrays(); crackVbo = glGenBuffers();
        for (int v : new int[]{vao, crackVao}) {
            glBindVertexArray(v);
            glBindBuffer(GL_ARRAY_BUFFER, v == vao ? vbo : crackVbo);
            glBufferData(GL_ARRAY_BUFFER, 1 << 16, GL_DYNAMIC_DRAW);
            attribs();
        }
        glBindVertexArray(0);
    }

    private static void attribs() {
        glEnableVertexAttribArray(0); glVertexAttribPointer(0, 3, GL_FLOAT, false, 36, 0);
        glEnableVertexAttribArray(1); glVertexAttribPointer(1, 2, GL_FLOAT, false, 36, 12);
        glEnableVertexAttribArray(2); glVertexAttribPointer(2, 1, GL_FLOAT, false, 36, 20);
        glEnableVertexAttribArray(3); glVertexAttribPointer(3, 1, GL_FLOAT, false, 36, 24);
        glEnableVertexAttribArray(4); glVertexAttribPointer(4, 1, GL_FLOAT, false, 36, 28);
        glEnableVertexAttribArray(5); glVertexAttribPointer(5, 1, GL_FLOAT, false, 36, 32);
    }

    private static final int[][][] C = {
            {{0,0,0},{1,0,0},{1,0,1},{0,0,1}}, {{0,1,0},{0,1,1},{1,1,1},{1,1,0}},
            {{1,0,0},{0,0,0},{0,1,0},{1,1,0}}, {{0,0,1},{1,0,1},{1,1,1},{0,1,1}},
            {{0,0,0},{0,0,1},{0,1,1},{0,1,0}}, {{1,0,1},{1,0,0},{1,1,0},{1,1,1}}};
    private static final int[][][] UV = {
            {{0,0},{1,0},{1,1},{0,1}}, {{0,0},{0,1},{1,1},{1,0}},
            {{0,1},{1,1},{1,0},{0,0}}, {{0,1},{1,1},{1,0},{0,0}},
            {{0,1},{1,1},{1,0},{0,0}}, {{0,1},{1,1},{1,0},{0,0}}};
    private static final float[] SH = {0.5f, 1.0f, 0.8f, 0.8f, 0.6f, 0.6f};

    private void buildCube(Buf b, int[] layers, float scale, boolean crack, int crackLayer) {
        b.reset();
        for (int f = 0; f < 6; f++) {
            for (int k = 0; k < 6; k++) {
                int v = (k < 3) ? k : (k == 3 ? 0 : k == 4 ? 2 : 3);
                int[] c = C[f][v], uv = UV[f][v];
                b.add((c[0] - 0.5f) * scale); b.add((c[1] - 0.5f) * scale); b.add((c[2] - 0.5f) * scale);
                b.add(uv[0]); b.add(uv[1]);
                b.add(crack ? crackLayer : layers[f]);
                b.add(crack ? 1f : SH[f]); b.add(1f); b.add(crack ? 0f : 0.25f);
            }
        }
    }

    public void renderHeld(int heldId, double swing, float bob, int w, int h, float dayLight, boolean underwater) {
        float aspect = (float) w / h;
        Matrix4f proj = new Matrix4f().perspective((float) Math.toRadians(70), aspect, 0.01f, 10f);
        double sw = Math.sin(swing * Math.PI);
        float bobX = (float) Math.sin(bob) * 0.012f, bobY = (float) Math.abs(Math.cos(bob)) * 0.012f;

        model.identity()
                .translate(0.42f + bobX - (float) sw * 0.16f, -0.40f - bobY - (float) sw * 0.20f, -0.72f + (float) sw * 0.12f)
                .rotateY(-0.55f + (float) sw * 0.5f)
                .rotateX(0.18f + (float) sw * 0.9f)
                .rotateZ(0.10f);
        proj.mul(model, mvp);

        boolean arm = heldId == Blocks.AIR;
        if (cachedId != heldId) {
            cachedId = heldId;
            if (arm) {
                buf.reset();
                int skin = 0, sleeve = 0;
                // arm uses two flat layers appended by Atlas? use existing block layers for a stylised gauntlet
                int[] L = Blocks.tiles(Blocks.PLANKS);
                buildCube(buf, L, 0.30f, false, 0);
            } else {
                buildCube(buf, Blocks.tiles(heldId), 0.34f, false, 0);
            }
            count = buf.n / FLOATS;
            glBindVertexArray(vao);
            glBindBuffer(GL_ARRAY_BUFFER, vbo);
            glBufferSubData(GL_ARRAY_BUFFER, 0, buf.trim());
            glBindVertexArray(0);
        }

        glClear(GL_DEPTH_BUFFER_BIT);
        glEnable(GL_DEPTH_TEST);
        glEnable(GL_CULL_FACE);
        chunkShader.use();
        chunkShader.set1i("uDebug", 0);
        chunkShader.setMat4("uVP", mvp);
        chunkShader.set3f("uChunk", 0, 0, 0);
        chunkShader.set3f("uCam", 0, 0, 0);
        chunkShader.set1f("uDay", Math.max(0.35f, dayLight));
        chunkShader.set3f("uFog", 0, 0, 0);
        chunkShader.set1f("uFogStart", 900f);
        chunkShader.set1f("uFogEnd", 1000f);
        chunkShader.set1i("uAlphaTest", arm ? 0 : 1);
        glBindVertexArray(vao);
        glDrawArrays(GL_TRIANGLES, 0, count);
        glBindVertexArray(0);
    }

    public void renderCrack(int bx, int by, int bz, double progress, Matrix4f vp) {
        if (progress <= 0.001) return;
        int stage = Math.min(BlockRegistry.CRACK_STAGES - 1, (int) (progress * BlockRegistry.CRACK_STAGES));
        int layerIdx = BlockRegistry.get().crackBase() + stage;
        Buf b = new Buf();
        float e = 0.003f;
        for (int f = 0; f < 6; f++) {
            for (int k = 0; k < 6; k++) {
                int v = (k < 3) ? k : (k == 3 ? 0 : k == 4 ? 2 : 3);
                int[] c = C[f][v], uv = UV[f][v];
                b.add(bx + c[0] + (c[0] == 0 ? -e : e));
                b.add(by + c[1] + (c[1] == 0 ? -e : e));
                b.add(bz + c[2] + (c[2] == 0 ? -e : e));
                b.add(uv[0]); b.add(uv[1]); b.add(layerIdx);
                b.add(1f); b.add(1f); b.add(0f);
            }
        }
        chunkShader.use();
        chunkShader.setMat4("uVP", vp);
        chunkShader.set3f("uChunk", 0, 0, 0);
        chunkShader.set1f("uFogStart", 900f);
        chunkShader.set1f("uFogEnd", 1000f);
        chunkShader.set1i("uAlphaTest", 1);
        glEnable(GL_BLEND);
        glBlendFunc(GL_SRC_ALPHA, GL_ONE_MINUS_SRC_ALPHA);
        glDepthMask(false);
        glBindVertexArray(crackVao);
        glBindBuffer(GL_ARRAY_BUFFER, crackVbo);
        glBufferSubData(GL_ARRAY_BUFFER, 0, b.trim());
        glDrawArrays(GL_TRIANGLES, 0, b.n / FLOATS);
        glBindVertexArray(0);
        glDepthMask(true);
        glDisable(GL_BLEND);
    }
}