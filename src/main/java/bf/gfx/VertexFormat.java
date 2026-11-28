package bf.gfx;

import static org.lwjgl.opengl.GL45C.*;

/**
 * Single source of truth for vertex attribute layouts. Mesher, Renderer,
 * MobRenderer and the shaders used to each carry their own private copy of
 * these numbers and drifted apart (the classic "attribute 0 has size 1"
 * collapse). Every GPU-facing vertex layout in the engine is declared here
 * once; Java writers (mesher, crack cubes, mobs, lines) and the VAO setup
 * code all read the same constants.
 */
public final class VertexFormat {

    // ---------------- 13-float terrain layout (opaque / cutout / translucent) ----------------
    // pos3 | uv2 | layer1 | normal3 | sky1 | blk1 | ao1 | emis1
    public static final int CHUNK_FLOATS = 13;
    public static final int CHUNK_STRIDE = CHUNK_FLOATS * 4;   // 52 bytes
    public static final int CHUNK_ATTRS = 8;
    public static final int[] CHUNK_SIZES = {3, 2, 1, 3, 1, 1, 1, 1};
    public static final int[] CHUNK_OFFSETS = {0, 12, 20, 24, 36, 40, 44, 48};
    /** Attribute index slots of the 13-float layout (documentation for shaders). */
    public static final int CHUNK_POS = 0, CHUNK_UV = 1, CHUNK_LAYER = 2, CHUNK_NORMAL = 3,
            CHUNK_SKY = 4, CHUNK_BLK = 5, CHUNK_AO = 6, CHUNK_EMIS = 7;

    // ---------------- 9-float liquid layout ----------------
    // pos3 | sky1 | blk1 | emis1 | flowLevel1 | flowX1 | flowZ1
    // flowX/flowZ: Phase 8 dominant outflow direction (-1..1) from the live
    // CA level gradient - drives the dual-scroll water normal maps.
    public static final int LIQUID_FLOATS = 9;
    public static final int LIQUID_STRIDE = LIQUID_FLOATS * 4; // 36 bytes

    // ---------------- 10-float mob layout ----------------
    // pos3 | normal3 | rgba4 (a = emissive glow)
    public static final int MOB_FLOATS = 10;
    public static final int MOB_STRIDE = MOB_FLOATS * 4;       // 40 bytes

    // ---------------- 7-float line layout (selection outline) ----------------
    // pos3 | rgba4
    public static final int LINE_FLOATS = 7;
    public static final int LINE_STRIDE = LINE_FLOATS * 4;     // 28 bytes

    private VertexFormat() { }

    /** Binds the 8 attributes of the 13-float terrain layout on the CURRENTLY bound VAO. */
    public static void applyChunkLayout() {
        for (int i = 0; i < CHUNK_ATTRS; i++) {
            glEnableVertexAttribArray(i);
            glVertexAttribPointer(i, CHUNK_SIZES[i], GL_FLOAT, false, CHUNK_STRIDE, CHUNK_OFFSETS[i]);
        }
    }

    /** Binds the liquid (9-float) layout on the CURRENTLY bound VAO. */
    public static void applyLiquidLayout() {
        glEnableVertexAttribArray(0);
        glVertexAttribPointer(0, 3, GL_FLOAT, false, LIQUID_STRIDE, 0);
        glEnableVertexAttribArray(1);
        glVertexAttribPointer(1, 1, GL_FLOAT, false, LIQUID_STRIDE, 12);
        glEnableVertexAttribArray(2);
        glVertexAttribPointer(2, 1, GL_FLOAT, false, LIQUID_STRIDE, 16);
        glEnableVertexAttribArray(3);
        glVertexAttribPointer(3, 1, GL_FLOAT, false, LIQUID_STRIDE, 20);
        glEnableVertexAttribArray(4);
        glVertexAttribPointer(4, 1, GL_FLOAT, false, LIQUID_STRIDE, 24);
        glEnableVertexAttribArray(5);
        glVertexAttribPointer(5, 1, GL_FLOAT, false, LIQUID_STRIDE, 28);
        glEnableVertexAttribArray(6);
        glVertexAttribPointer(6, 1, GL_FLOAT, false, LIQUID_STRIDE, 32);
    }

    /** Binds the 4-attribute generic layout (sky/blk/emis + one extra float), used by
     *  the legacy 6-float and misc small buffers. */
    public static void applyPosLightLayout() {
        glEnableVertexAttribArray(0);
        glVertexAttribPointer(0, 3, GL_FLOAT, false, 4 * 4, 0);
        glEnableVertexAttribArray(1);
        glVertexAttribPointer(1, 1, GL_FLOAT, false, 4 * 4, 12);
        glEnableVertexAttribArray(2);
        glVertexAttribPointer(2, 1, GL_FLOAT, false, 4 * 4, 16);
        glEnableVertexAttribArray(3);
        glVertexAttribPointer(3, 1, GL_FLOAT, false, 4 * 4, 20);
    }

    /** Binds the mob layout (10 floats) on the CURRENTLY bound VAO. */
    public static void applyMobLayout() {
        glEnableVertexAttribArray(0);
        glVertexAttribPointer(0, 3, GL_FLOAT, false, MOB_STRIDE, 0);
        glEnableVertexAttribArray(1);
        glVertexAttribPointer(1, 3, GL_FLOAT, false, MOB_STRIDE, 12);
        glEnableVertexAttribArray(2);
        glVertexAttribPointer(2, 4, GL_FLOAT, false, MOB_STRIDE, 24);
    }

    /** Binds the line layout (7 floats) on the CURRENTLY bound VAO. */
    public static void applyLineLayout() {
        glEnableVertexAttribArray(0);
        glVertexAttribPointer(0, 3, GL_FLOAT, false, LINE_STRIDE, 0);
        glEnableVertexAttribArray(1);
        glVertexAttribPointer(1, 4, GL_FLOAT, false, LINE_STRIDE, 12);
    }
}
