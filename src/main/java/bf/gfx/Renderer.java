package bf.gfx;

import bf.game.Blocks;
import bf.entity.Mob;
import bf.entity.Player;
import bf.phys.Raycast;
import bf.world.Chunk;
import bf.world.World;
import bf.world.WorldGen;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

import static org.lwjgl.opengl.GL45C.*;

/**
 * STRATA Phase 1A pipeline (locked pass order):
 *  (1) Opaque Depth + World-Normal Pre-Pass (render res: terrain + mobs)
 *  (2) rt.comp RT compute (half res: current-frame depth/normals, prevVP
 *      motion-vector reprojection, 3x3 history variance clamp)
 *  (3) rt_denoise.comp (half res: 2-iteration edge-aware A-Trous filter)
 *  (4) Scene shading (render res: sky -> terrain/cutout/mobs with depthFunc
 *      GL_EQUAL -> translucent, dynamic crack overlay, particles, selection
 *      outline -> copy FBO -> water)
 *  (5) Bloom -> FSR1 EASU upscale (when render scale < 100%) -> ACES post
 *      -> FSR1 RCAS sharpening
 *  (6) Native-resolution UI pass (HUD/inventory/menu draw on the default FBO
 *      after render() returns - zero upscaling blur on the UI).
 *
 * The RT pass now unprojects CURRENT-frame geometry: the old pipeline executed
 * rt.comp BEFORE the scene pass and fed it the previous frame's depth with the
 * current inverse view-projection, which smeared shadows/GI one frame behind
 * the camera. Prepass + prevVp reprojection + history validation remove that.
 */
public final class Renderer {
    public final Atlas atlas = new Atlas();
    public final Particles particles;
    public final ShaderUniformManager ubo = new ShaderUniformManager();
    public int debugChannel = 0;
    public boolean cullEnabled = true;
    public boolean smoothMode = false;
    public boolean softwareGL = false;   // llvmpipe/softpipe: degrade RT pipeline
    /** Phase 3A: structural stress visor (0 = normal, 2 = stress heatmap). */
    public int visorLensMode = 0;
    /** Phase 4: 0 = PBR Neutral (hue-preserving), 1 = ACES. */
    public int toneMode = 0;
    /** Phase 4: DesignBridge boxmodels (machines) + live machine cell list. */
    public final DesignBridge designBridge = new DesignBridge();
    public List<int[]> machines;
    /** Phase 6: ruin transition kit renderType-3 cells (rubble skirt family),
     *  collected per chunk at mesh upload time - refreshed on every remesh. */
    private final Map<Long, List<int[]>> kitByChunk = new HashMap<>();
    /** Phase 6: per-machine keyframe playback state (packed cell key). */
    private final Map<Long, MachineAnim> machineAnims = new HashMap<>();
    /** Phase 6: per-machine clip playback (clip time + reusable pose map). */
    private static final class MachineAnim {
        float clipTime;
        final Map<String, float[]> pose = new HashMap<>();
    }
    /** Phase 6: pooled 13-float dynamic mesh buffers (zero per-frame allocation). */
    private FloatBuffer machineMeshBuf, entityMeshBuf;

    /** Packs a world cell key for the machine anim cache. */
    private static long animKey(int x, int y, int z) {
        return ((long) (x & 0x3FFFFF) << 42) | ((long) (y & 0xFF) << 34) | (long) (z & 0x3FFFFF) & 0xFFFFFFFFL;
    }

    /** Phase 6 boot-gate telemetry: transition kit cells currently collected. */
    public int kitCellCount() {
        int n = 0;
        for (List<int[]> l : kitByChunk.values()) n += l.size();
        return n;
    }
    /** Phase 3A: reconstruction ghosts to draw this frame (world {x,y,z,blockId}). */
    public List<int[]> ghostList = List.of();
    /** Phase 3A: falling structural blocks to render this frame. */
    public List<bf.entity.FallingBlockEntity> fallingBlocks = List.of();

    /** RTX settings - driven by the in-game settings menu + console. */
    public static final class Rtx {
        public boolean shadows = true;   // ray-traced soft shadows
        public int gi = 1;               // 0 off, 1 low (1 ray), 2 high (2 rays)
        public boolean ssr = true;
        public boolean bloom = true;
        public boolean fog = true;
        public boolean vignette = true;
        public boolean denoise = true;   // A-Trous spatial denoiser on the RT output
        public boolean sharpen = true;   // FSR1 RCAS contrast-adaptive sharpening
        public float exposure = 1.0f;
        public int fov = 85;
        public float sensMult = 1.0f;
        public int renderScale = 100;    // internal render scale: 50 / 67 / 77 / 100 %
        public boolean darkOut = false;  // accessibility: blind flash = dark dimming instead of white
    }
    public final Rtx rtx = new Rtx();

    // programs
    private Shader chunkShader, waterShader, skyShader, postShader, brightShader, blurShader,
            hudShader, particleShader, lineShader, rtShader, denoiseShader,
            prepassShader, boxPrepassShader, easuShader, rcasShader;

    // chunk GPU meshes
    private static final class Mesh {
        int vaoO, vboO, iboO, countO;
        int vaoC, vboC, iboC, countC;
        int vaoT, vboT, iboT, countT;
        int vaoL, vboL, iboL, countL;
        float minY = 0, maxY = 255;
        float minX, maxX, minZ, maxZ;
    }
    private final Map<Long, Mesh> meshes = new HashMap<>();

    // fullscreen quad
    private int fsVao;
    // scene FBO
    private int sceneFbo, sceneColor, sceneDepth;
    // g-buffer: world normals + shared scene depth (prepass -> rt.comp -> scene pass)
    private int gbufferFbo, sceneNormal;
    // previous-frame depth (RT history validation)
    private int prevDepthFbo, prevDepthTex;
    // copies of the opaque scene (water samples these - sampling the live
    // attachments of the FBO being rendered to is a feedback loop and stalls)
    private int copyFbo, copyColor, copyDepth;
    private int rtFboA, rtTexA, rtFboB, rtTexB;      // RT temporal accumulation ping-pong
    private int denoiseTexA, denoiseTexB;            // A-Trous denoiser ping-pong
    private int bloomFboA, bloomTexA, bloomFboB, bloomTexB;
    private int upFbo, upColor;                      // EASU upscale target (native res)
    private int postFbo, postColor;                  // ACES post target (native res)
    private int postVao;
    private int fboW, fboH;
    // resolution the scene pass actually renders at (window * render scale)
    private int sceneW, sceneH;
    private int rtW, rtH;
    private int bloomW, bloomH;
    private boolean useRtA = false; // rtTexA = newest

    // break-progress crack overlay: 10 prebuilt unit cubes, one per crack stage
    private final int[] crackVao = new int[16];
    private final int[] crackIbo = new int[16];
    private int crackIndexCount = 0;

    // per-cell average albedo for COLORED one-bounce GI in the RT pass
    private int colTex;
    private final ByteBuffer colData = ByteBuffer.allocateDirect(REGION_XZ * REGION_Y * REGION_XZ * 4).order(ByteOrder.nativeOrder());

    // voxel region for RT
    private static final int REGION_XZ = 128, REGION_Y = 256;
    private int voxTex, litTex;
    private int regionMinX = 0, regionMinZ = 0;
    private final ByteBuffer voxData = ByteBuffer.allocateDirect(REGION_XZ * REGION_Y * REGION_XZ).order(ByteOrder.nativeOrder());
    private final ByteBuffer litData = ByteBuffer.allocateDirect(REGION_XZ * REGION_Y * REGION_XZ * 2).order(ByteOrder.nativeOrder());
    private long lastRegionCenter = Long.MIN_VALUE;
    private long frame = 0;
    public double lastCamX = 0, lastCamY = 0, lastCamZ = 0;
    private float timeOfDay = 0.25f;
    private final Vector3f sunDir = new Vector3f(0.4f, 0.8f, 0.2f);
    private final Vector3f sunColor = new Vector3f(1.0f, 0.95f, 0.85f);
    private final Vector3f skyAmbient = new Vector3f(0.42f, 0.55f, 0.75f);
    private final Vector3f fogColor = new Vector3f(0.62f, 0.74f, 0.88f);
    private final Vector3f warmLight = new Vector3f(1.0f, 0.62f, 0.30f);
    public int lastTriCount;
    private int drawChunkCount;

    private final Matrix4f proj = new Matrix4f();
    private final Matrix4f view = new Matrix4f();
    private final Matrix4f vp = new Matrix4f();
    private final Matrix4f invVp = new Matrix4f();
    private final Matrix4f prevVp = new Matrix4f();
    private final float[][] frustum = new float[6][4];

    public Renderer() {
        particles = new Particles(atlas);
    }

    // ------------------------------------------------------------------ init

    public void init() {
        atlas.bake(bf.game.BlockRegistry.get());
        atlas.upload();

        chunkShader = new Shader("chunk");
        waterShader = new Shader("water");
        skyShader = new Shader("sky");
        postShader = new Shader("post");
        brightShader = new Shader("bright");
        blurShader = new Shader("blur");
        hudShader = new Shader("hud");
        particleShader = new Shader("particle");
        lineShader = new Shader("line");
        rtShader = new Shader("rt", 'c');
        denoiseShader = new Shader("rt_denoise", 'c');
        prepassShader = new Shader("prepass");
        boxPrepassShader = new Shader("boxprepass");
        easuShader = new Shader("easu");
        rcasShader = new Shader("rcas");

        // fullscreen quad
        fsVao = glGenVertexArrays();
        int vbo = glGenBuffers();
        glBindVertexArray(fsVao);
        glBindBuffer(GL_ARRAY_BUFFER, vbo);
        FloatBuffer fb = ByteBuffer.allocateDirect(24).order(ByteOrder.nativeOrder()).asFloatBuffer();
        fb.put(new float[]{-1, -1, 3, -1, -1, 3}).flip();
        glBufferData(GL_ARRAY_BUFFER, fb, GL_STATIC_DRAW);
        glEnableVertexAttribArray(0);
        glVertexAttribPointer(0, 2, GL_FLOAT, false, 8, 0);
        glBindBuffer(GL_ARRAY_BUFFER, 0);
        glBindVertexArray(0);

        // RT region textures
        voxTex = glGenTextures();
        glBindTexture(GL_TEXTURE_3D, voxTex);
        glTexImage3D(GL_TEXTURE_3D, 0, GL_R8UI, REGION_XZ, REGION_Y, REGION_XZ, 0, GL_RED_INTEGER, GL_UNSIGNED_BYTE, (ByteBuffer) null);
        glTexParameteri(GL_TEXTURE_3D, GL_TEXTURE_MIN_FILTER, GL_NEAREST);
        glTexParameteri(GL_TEXTURE_3D, GL_TEXTURE_MAG_FILTER, GL_NEAREST);
        litTex = glGenTextures();
        glBindTexture(GL_TEXTURE_3D, litTex);
        glTexImage3D(GL_TEXTURE_3D, 0, GL_RG8UI, REGION_XZ, REGION_Y, REGION_XZ, 0, GL_RG_INTEGER, GL_UNSIGNED_BYTE, (ByteBuffer) null);
        glTexParameteri(GL_TEXTURE_3D, GL_TEXTURE_MIN_FILTER, GL_NEAREST);
        glTexParameteri(GL_TEXTURE_3D, GL_TEXTURE_MAG_FILTER, GL_NEAREST);
        colTex = glGenTextures();
        glBindTexture(GL_TEXTURE_3D, colTex);
        glTexImage3D(GL_TEXTURE_3D, 0, GL_RGBA8, REGION_XZ, REGION_Y, REGION_XZ, 0, GL_RGBA, GL_UNSIGNED_BYTE, (ByteBuffer) null);
        glTexParameteri(GL_TEXTURE_3D, GL_TEXTURE_MIN_FILTER, GL_NEAREST);
        glTexParameteri(GL_TEXTURE_3D, GL_TEXTURE_MAG_FILTER, GL_NEAREST);
        glBindTexture(GL_TEXTURE_3D, 0);

        buildCrackMeshes();
        particles.init();
    }

    /** Prebuilds one slightly-INFLATED unit cube per crack stage (13-float chunk layout,
     *  layer = crack atlas tile). Inflation (not offset) keeps every face of the crack
     *  cube just outside the block surface so all six faces survive the depth test. */
    private void buildCrackMeshes() {
        int base = bf.game.BlockRegistry.crackBase();
        if (base < 0) return;
        final float INFLATE = 0.002f;
        // +Y, -Y, -Z, +Z, -X, +X (same convention as the mesher)
        float[][] FV = {
                {0, 1, 0, 0, 1, 1, 1, 1, 1, 1, 1, 0},
                {0, 0, 0, 1, 0, 0, 1, 0, 1, 0, 0, 1},
                {1, 0, 0, 0, 0, 0, 0, 1, 0, 1, 1, 0},
                {0, 0, 1, 1, 0, 1, 1, 1, 1, 0, 1, 1},
                {0, 0, 0, 0, 0, 1, 0, 1, 1, 0, 1, 0},
                {1, 0, 1, 1, 0, 0, 1, 1, 0, 1, 1, 1}};
        float[][] UV = {
                {0, 0, 0, 1, 1, 1, 1, 0},
                {0, 0, 1, 0, 1, 1, 0, 1},
                {0, 0, 1, 0, 1, 1, 0, 1},
                {0, 0, 1, 0, 1, 1, 0, 1},
                {0, 0, 1, 0, 1, 1, 0, 1},
                {0, 0, 1, 0, 1, 1, 0, 1}};
        float[][] FN = {{0, 1, 0}, {0, -1, 0}, {0, 0, -1}, {0, 0, 1}, {-1, 0, 0}, {1, 0, 0}};
        crackIndexCount = 36;
        for (int stage = 0; stage < bf.game.BlockRegistry.CRACK_STAGES; stage++) {
            float[] v = new float[13 * 24];
            int vn = 0;
            for (int f = 0; f < 6; f++) {
                for (int k = 0; k < 4; k++) {
                    float ox = FV[f][k * 3] * (1 + 2 * INFLATE) - INFLATE;
                    float oy = FV[f][k * 3 + 1] * (1 + 2 * INFLATE) - INFLATE;
                    float oz = FV[f][k * 3 + 2] * (1 + 2 * INFLATE) - INFLATE;
                    v[vn++] = ox; v[vn++] = oy; v[vn++] = oz;
                    v[vn++] = UV[f][k * 2]; v[vn++] = UV[f][k * 2 + 1];
                    v[vn++] = base + stage;
                    v[vn++] = FN[f][0]; v[vn++] = FN[f][1]; v[vn++] = FN[f][2];
                    v[vn++] = 1f; v[vn++] = 0f; v[vn++] = 1f; v[vn++] = 0f;
                }
            }
            int[] idx = new int[36];
            for (int f = 0; f < 6; f++) {
                int vi = f * 4;
                idx[f * 6] = vi; idx[f * 6 + 1] = vi + 1; idx[f * 6 + 2] = vi + 2;
                idx[f * 6 + 3] = vi; idx[f * 6 + 4] = vi + 2; idx[f * 6 + 5] = vi + 3;
            }
            int vao = glGenVertexArrays();
            int vbo = glGenBuffers();
            glBindVertexArray(vao);
            glBindBuffer(GL_ARRAY_BUFFER, vbo);
            FloatBuffer fb = ByteBuffer.allocateDirect(vn * 4).order(ByteOrder.nativeOrder()).asFloatBuffer();
            fb.put(v, 0, vn).flip();
            glBufferData(GL_ARRAY_BUFFER, fb, GL_STATIC_DRAW);
            VertexFormat.applyChunkLayout();
            int ibo = glGenBuffers();
            glBindBuffer(GL_ELEMENT_ARRAY_BUFFER, ibo);
            java.nio.IntBuffer ib = ByteBuffer.allocateDirect(36 * 4).order(ByteOrder.nativeOrder()).asIntBuffer();
            ib.put(idx).flip();
            glBufferData(GL_ELEMENT_ARRAY_BUFFER, ib, GL_STATIC_DRAW);
            glBindVertexArray(0);
            glBindBuffer(GL_ARRAY_BUFFER, 0);
            glBindBuffer(GL_ELEMENT_ARRAY_BUFFER, 0);
            vboByVao.put(vao, vbo);
            crackVao[stage] = vao;
            crackIbo[stage] = ibo;
        }
    }

    // ------------------------------------------------------------------ chunk meshes

    /** Sync path: CPU build + GPU upload on the calling thread (spawn area,
     *  tests). The async path calls {@link #uploadBuffers} directly. */
    public void uploadChunk(Chunk c, World w) {
        bf.world.Mesher.Buf[] b = w.smooth
                ? bf.world.SurfaceNets.build(w, c)
                : bf.world.Mesher.buildBlock(w, c);
        uploadBuffers(Chunk.key(c.cx, c.cz), c, b);
        collectKitCells(c);
    }

    /** Phase 6: scans the chunk for ruin transition kit cells (renderType 3,
     *  ids 126..129). Runs only on remesh (piggybacks on the existing dirty
     *  upload path - zero extra per-frame cost) and replaces the previous
     *  cached list, so edits refresh it automatically. */
    private void collectKitCells(Chunk c) {
        List<int[]> cells = null;
        byte[] blocks = c.blocks;
        int bx = c.cx * 16, bz = c.cz * 16;
        for (int i = 0, n = blocks.length; i < n; i++) {
            int id = blocks[i] & 0xFF;
            if (id < Blocks.RUBBLE_SKIRT || id > Blocks.EMBEDDED_FRAGMENT) continue;
            int lx = i & 15, lz = (i >> 4) & 15, y = i >> 8;
            if (cells == null) cells = new ArrayList<>();
            cells.add(new int[]{bx + lx, y, bz + lz, id});
        }
        if (cells == null) kitByChunk.remove(Chunk.key(c.cx, c.cz));
        else kitByChunk.put(Chunk.key(c.cx, c.cz), cells);
    }

    /** GPU half of meshing: takes finished CPU buffers (produced on this thread
     *  or drained from the async pool) and builds/updates the chunk's VAOs. */
    public void uploadBuffers(long key, Chunk c, bf.world.Mesher.Buf[] b) {
        Mesh m = meshes.computeIfAbsent(key, k -> new Mesh());
        deleteMeshParts(m);
        m.minX = c.cx * 16; m.maxX = m.minX + 16;
        m.minZ = c.cz * 16; m.maxZ = m.minZ + 16;
        m.vaoO = makeVao(b[0], VertexFormat.CHUNK_FLOATS, m, 0); m.iboO = makeIbo(b[0]); m.countO = b[0].in;
        m.vaoC = makeVao(b[1], VertexFormat.CHUNK_FLOATS, m, 1); m.iboC = makeIbo(b[1]); m.countC = b[1].in;
        m.vaoT = makeVao(b[2], VertexFormat.CHUNK_FLOATS, m, 2); m.iboT = makeIbo(b[2]); m.countT = b[2].in;
        m.vaoL = makeVao(b[3], VertexFormat.LIQUID_FLOATS, m, 3);  m.iboL = makeIbo(b[3]); m.countL = b[3].in;
        // bounds for culling
        float minY = 255, maxY = 0;
        for (int i = 0; i < b[0].vn; i += VertexFormat.CHUNK_FLOATS) { float y = b[0].v[i + 1]; minY = Math.min(minY, y); maxY = Math.max(maxY, y); }
        if (b[0].vn == 0) { minY = 0; maxY = 0; }
        m.minY = minY - 1; m.maxY = maxY + 1;
        c.triCount = (b[0].in + b[1].in + b[2].in + b[3].in) / 3;
        c.meshDirty = false;
        c.smoothDirty = false;
        c.stage = Chunk.Stage.MESHED;
    }

    private int makeVao(bf.world.Mesher.Buf b, int floats, Mesh m, int which) {
        if (b.in == 0) { return 0; }
        int vao = glGenVertexArrays();
        int vbo = glGenBuffers();
        glBindVertexArray(vao);
        glBindBuffer(GL_ARRAY_BUFFER, vbo);
        FloatBuffer fb = ByteBuffer.allocateDirect(b.vn * 4).order(ByteOrder.nativeOrder()).asFloatBuffer();
        fb.put(b.v, 0, b.vn).flip();
        glBufferData(GL_ARRAY_BUFFER, fb, GL_STATIC_DRAW);
        // attribute layouts live in ONE place now (VertexFormat); the historic
        // drift bug (attribute 0 declared with size 1 -> invisible world) cannot recur
        if (floats == VertexFormat.CHUNK_FLOATS) {
            VertexFormat.applyChunkLayout();
        } else if (floats == VertexFormat.LIQUID_FLOATS) {
            VertexFormat.applyLiquidLayout();
        } else {
            VertexFormat.applyPosLightLayout();
        }
        glBindBuffer(GL_ARRAY_BUFFER, 0);
        glBindVertexArray(0);
        // stash vbo for cleanup
        vboByVao.put(vao, vbo);
        return vao;
    }

    private final Map<Integer, Integer> vboByVao = new HashMap<>();

    private int makeIbo(bf.world.Mesher.Buf b) {
        if (b.in == 0) return 0;
        int ibo = glGenBuffers();
        glBindBuffer(GL_ELEMENT_ARRAY_BUFFER, ibo);
        java.nio.IntBuffer ib = ByteBuffer.allocateDirect(b.in * 4).order(ByteOrder.nativeOrder()).asIntBuffer();
        ib.put(b.i, 0, b.in).flip();
        glBufferData(GL_ELEMENT_ARRAY_BUFFER, ib, GL_STATIC_DRAW);
        glBindBuffer(GL_ELEMENT_ARRAY_BUFFER, 0);
        return ibo;
    }

    private void deleteMeshParts(Mesh m) {
        for (int[] parts : new int[][]{{m.vaoO, m.vboO, m.iboO}, {m.vaoC, m.vboC, m.iboC},
                {m.vaoT, m.vboT, m.iboT}, {m.vaoL, m.vboL, m.iboL}}) {
            if (parts[0] != 0) {
                glDeleteVertexArrays(parts[0]);
                Integer v = vboByVao.remove(parts[0]);
                if (v != null) glDeleteBuffers(v);
            }
            if (parts[2] != 0) glDeleteBuffers(parts[2]);
        }
        m.vaoO = m.vboO = m.iboO = m.countO = 0;
        m.vaoC = m.vboC = m.iboC = m.countC = 0;
        m.vaoT = m.vboT = m.iboT = m.countT = 0;
        m.vaoL = m.vboL = m.iboL = m.countL = 0;
    }

    public void deleteChunk(Chunk c) {
        Mesh m = meshes.remove(Chunk.key(c.cx, c.cz));
        if (m != null) deleteMeshParts(m);
        regionDirty.add(Chunk.key(c.cx, c.cz));
    }

    // ------------------------------------------------------------------ voxel region

    private final java.util.Set<Long> regionDirty = new java.util.HashSet<>();
    private final java.util.Set<Long> regionAll = new java.util.HashSet<>();

    private void updateRegion(World w, Player p) {
        int pcx = Math.floorDiv((int) Math.floor(p.x), 16);
        int pcz = Math.floorDiv((int) Math.floor(p.z), 16);
        long center = ((long) pcx << 32) ^ (pcz & 0xFFFFFFFFL);
        if (center != lastRegionCenter) {
            lastRegionCenter = center;
            regionTouched = true;
            regionMinX = pcx * 16 - REGION_XZ / 2;
            regionMinZ = pcz * 16 - REGION_XZ / 2;
            regionAll.clear();
            for (Long k : w.map.keySet()) regionAll.add(k);
            rebuildRegion(w);
        }
        int updated = 0;
        for (Long k : regionDirty) {
            if (updated >= 6) break;
            Chunk c = w.map.get(k);
            if (c != null) updateChunkRegion(w, c);
            regionAll.add(k);
            updated++;
        }
        if (updated > 0) { regionDirty.clear(); regionTouched = true; }
    }

    public void markRegionDirty(long chunkKey) { regionDirty.add(chunkKey); }

    private void rebuildRegion(World w) {
        voxData.clear();
        litData.clear();
        int bx = regionMinX, bz = regionMinZ;
        int cx0 = Math.floorDiv(bx, 16), cz0 = Math.floorDiv(bz, 16);
        for (int cz = cz0; cz < cz0 + REGION_XZ / 16 + 1; cz++)
            for (int cx = cx0; cx < cx0 + REGION_XZ / 16 + 1; cx++) {
                Chunk c = w.chunk(cx, cz);
                if (c == null) continue;
                copyChunkInto(c);
            }
        uploadVox();
    }

    private void updateChunkRegion(World w, Chunk c) {
        if (c.cx * 16 + 16 <= regionMinX || c.cx * 16 >= regionMinX + REGION_XZ
                || c.cz * 16 + 16 <= regionMinZ || c.cz * 16 >= regionMinZ + REGION_XZ) return;
        copyChunkInto(c);
        uploadVox();
    }

    private void copyChunkInto(Chunk c) {
        int baseVoxX = c.cx * 16 - regionMinX, baseVoxZ = c.cz * 16 - regionMinZ;
        if (baseVoxX < -16 || baseVoxX >= REGION_XZ || baseVoxZ < -16 || baseVoxZ >= REGION_XZ) return;
        for (int y = 0; y < Chunk.SY; y++) {
            int rowVox = y * REGION_XZ;
            for (int lz = 0; lz < 16; lz++) {
                int vz = baseVoxZ + lz;
                if (vz < 0 || vz >= REGION_XZ) continue;
                int cell = (rowVox + vz) * REGION_XZ + baseVoxX;
                int chunkRow = y * 16 + lz;
                for (int lx = 0; lx < 16; lx++) {
                    int vx = baseVoxX + lx;
                    if (vx < 0 || vx >= REGION_XZ) continue;
                    int id = c.blocks[(chunkRow << 4) | lx] & 0xFF;
                    byte v = 0;
                    if (id != 0) {
                        if (Blocks.liquid(id)) v = 3;
                        else if (Blocks.cutout(id)) v = 2;
                        else if (Blocks.opaque(id)) v = 1;
                        else v = 2;
                    }
                    voxData.put(cell + lx, v);
                    int i2 = (cell + lx) * 2;
                    litData.put(i2, (byte) c.skyLight[(chunkRow << 4) | lx]);
                    litData.put(i2 + 1, (byte) c.blockLight[(chunkRow << 4) | lx]);
                    int ic4 = (cell + lx) * 4;
                    if (id == 0) {
                        colData.put(ic4, (byte) 0).put(ic4 + 1, (byte) 0).put(ic4 + 2, (byte) 0).put(ic4 + 3, (byte) 0);
                    } else {
                        int avgc = atlas.avgColor(Blocks.tiles(id)[2]);
                        colData.put(ic4, (byte) ((avgc >> 16) & 255)).put(ic4 + 1, (byte) ((avgc >> 8) & 255))
                                .put(ic4 + 2, (byte) (avgc & 255)).put(ic4 + 3, (byte) 255);
                    }
                }
            }
        }
    }

    private void uploadVox() {
        voxData.clear();
        glBindTexture(GL_TEXTURE_3D, voxTex);
        glTexSubImage3D(GL_TEXTURE_3D, 0, 0, 0, 0, REGION_XZ, REGION_Y, REGION_XZ, GL_RED_INTEGER, GL_UNSIGNED_BYTE, voxData);
        litData.clear();
        glBindTexture(GL_TEXTURE_3D, litTex);
        glTexSubImage3D(GL_TEXTURE_3D, 0, 0, 0, 0, REGION_XZ, REGION_Y, REGION_XZ, GL_RG_INTEGER, GL_UNSIGNED_BYTE, litData);
        colData.clear();
        glBindTexture(GL_TEXTURE_3D, colTex);
        glTexSubImage3D(GL_TEXTURE_3D, 0, 0, 0, 0, REGION_XZ, REGION_Y, REGION_XZ, GL_RGBA, GL_UNSIGNED_BYTE, colData);
        glBindTexture(GL_TEXTURE_3D, 0);
    }

    // ------------------------------------------------------------------ sky/lighting state

    private static float lerp(float a, float b, float t) { return a + (b - a) * t; }

    private void computeSky(double dayTime, boolean under, int underType) {
        timeOfDay = (float) dayTime;
        // dayTime: 0 dawn, 0.25 noon, 0.5 dusk, 0.75 midnight
        double ang = dayTime * Math.PI * 2.0;
        double elev = Math.sin(ang);          // 0.25 (noon) -> +1 zenith
        float sy = (float) elev;
        float sx = (float) Math.cos(ang);
        sunDir.set(sx * 0.7f, sy, 0.35f);
        sunDir.normalize();
        boolean night = sy < -0.06;
        if (night) sunDir.set(-sunDir.x, -sunDir.y, -sunDir.z);

        float day = Math.clamp((sy + 0.18f) / 0.36f, 0.0f, 1.0f);
        float dusk = Math.clamp(1.0f - Math.abs(sy) / 0.22f, 0.0f, 1.0f);
        // Round 4 calibrated LINEAR pipeline (albedo atlas is GL_SRGB8_ALPHA8:
        // texels decode to linear, so light values below are true linear):
        // noon sun ~2.5 -> lit grass albedo (~0.13 linear) lands ~0.30 linear
        // -> ~0.58 display through PBR Neutral: textured daylight, no whiteout.
        sunColor.set(
                lerp(0.045f, 2.60f, day) + dusk * 0.55f,
                lerp(0.055f, 2.40f, day) + dusk * 0.20f,
                lerp(0.085f, 1.98f, day) - dusk * 0.10f);
        skyAmbient.set(
                lerp(0.024f, 0.60f, day) + dusk * 0.05f,
                lerp(0.030f, 0.66f, day) + dusk * 0.02f,
                lerp(0.055f, 0.80f, day) - dusk * 0.01f);
        fogColor.set(
                lerp(0.010f, 0.38f, day) + dusk * 0.12f,
                lerp(0.016f, 0.52f, day) + dusk * 0.03f,
                lerp(0.035f, 0.76f, day) - dusk * 0.06f);
        // eye-adaptation day curve: night ~1.75x (pupils open), noon 1.0x.
        // Round 5: was 2.4x - combined with a floor on the manual exposure
        // clamp, nights read as blasted-bright no matter what the user set.
        // 1.75x keeps nights readable without fighting the player's own EV.
        exposureCurve = lerp(1.75f, 1.0f, day);
        if (under && underType == 1) {
            fogColor.set(0.035f, 0.13f, 0.18f);
        } else if (under && underType == 2) {
            fogColor.set(0.42f, 0.1f, 0.02f);
        }
    }

    // ------------------------------------------------------------------ frustum

    private void updateFrustum(Matrix4f m) {
        FloatBuffer fb = ByteBuffer.allocateDirect(64).order(ByteOrder.nativeOrder()).asFloatBuffer();
        m.get(fb); // JOML fills indices 0..15 via absolute puts; do NOT flip (position stays 0)
        float[] e = new float[16];
        for (int i = 0; i < 16; i++) e[i] = fb.get(i);
        // rows: r0=(e0,e4,e8,e12) etc (column-major -> transpose)
        float[][] rows = new float[4][4];
        for (int r = 0; r < 4; r++)
            for (int c = 0; c < 4; c++) rows[r][c] = e[c * 4 + r];
        int[][] planes = {{0, 1}, {0, -1}, {1, 1}, {1, -1}, {2, 1}, {2, -1}};
        for (int i = 0; i < 6; i++) {
            int r = planes[i][0], s = planes[i][1];
            frustum[i][0] = rows[3][0] + s * rows[r][0];
            frustum[i][1] = rows[3][1] + s * rows[r][1];
            frustum[i][2] = rows[3][2] + s * rows[r][2];
            frustum[i][3] = rows[3][3] + s * rows[r][3];
            float len = (float) Math.sqrt(frustum[i][0] * frustum[i][0] + frustum[i][1] * frustum[i][1] + frustum[i][2] * frustum[i][2]);
            if (len > 1e-6) { frustum[i][0] /= len; frustum[i][1] /= len; frustum[i][2] /= len; frustum[i][3] /= len; }
        }
    }

    private boolean chunkVisible(Mesh m) {
        for (int i = 0; i < 6; i++) {
            float[] pl = frustum[i];
            float px = pl[0] > 0 ? m.maxX : m.minX;
            float py = pl[1] > 0 ? m.maxY : m.minY;
            float pz = pl[2] > 0 ? m.maxZ : m.minZ;
            if (pl[0] * px + pl[1] * py + pl[2] * pz + pl[3] < 0) return false;
        }
        return true;
    }

    // ------------------------------------------------------------------ render

    /** Phase 4 eye-adaptation multiplier (night 1.75x -> noon 1.0x). */
    private float exposureCurve = 1.0f;

    /** Phase 5: live shockwave origin + start time (seconds), fed by Main from
     *  the boss state machine; copies into the reserved UBO vec4 each frame. */
    public final float[] shockwaveOriginTime = new float[4];

    /** Phase 5: arm the radial ground shockwave at a world position. Uses the
     *  same clock the shaders see (ubo.time = frame * 0.016) so chunk.vert's
     *  ring age math is exact. The ring self-expires after 1.1 s in-shader. */
    public void triggerShockwave(float x, float y, float z) {
        shockwaveOriginTime[0] = x;
        shockwaveOriginTime[1] = y;
        shockwaveOriginTime[2] = z;
        shockwaveOriginTime[3] = frame * 0.016f + 0.066f;
    }

    /** Phase 6: Valkor's slam now originates from his transformed vfx_slam_origin
     *  SOCKET (bone hierarchy + entity yaw + render scale) instead of the mob
     *  center - the shockwave ring breaks exactly where the plow hits the ground.
     *  Called by Main on the slamSeq edge. */
    public void triggerValkorShockwave(bf.entity.Valkor v) {
        if (v == null) return;
        double[] o = designBridge.socketWorld("valkor", "vfx_slam_origin",
                v.x, v.y, v.z, (float) Math.toDegrees(-v.yaw), v.livePose, bf.entity.Valkor.RENDER_SCALE);
        if (o == null) {                       // model unbound: mob-center fallback
            triggerShockwave((float) v.x, (float) v.y, (float) v.z);
            return;
        }
        triggerShockwave((float) o[0], (float) o[1], (float) o[2]);
    }

    // lightweight frame profiler (prints a few lines then stops - safe to keep)
    private long profT0, profSky, profTerrain, profWater, profPost, profFrameMark;

    public void render(World world, Player player, float alpha, double dayTime,
                       int width, int height, Raycast.Hit hit, int rd, int heldId, boolean hudVisible,
                       MobRenderer mobRenderer, List<Mob> mobs, bf.game.CombatFx fx,
                       List<bf.entity.ItemEntity> itemDrops, HandRenderer handRenderer) {
        frame++;
        profT0 = System.nanoTime();
        boolean under = player.headUnder();
        int underType = player.headInLava() ? 2 : under ? 1 : 0;

        computeSky(dayTime, under, underType);

        double cx = player.px + (player.x - player.px) * alpha;
        double cy = player.py + (player.y - player.py) * alpha + player.eyeH();
        double cz = player.pz + (player.z - player.pz) * alpha;
        // camera bob
        float bobAmt = (float) Math.sin(player.bob * 1.35) * 0.045f;
        float bobSide = (float) Math.cos(player.bob * 0.675) * 0.03f;
        double bobY = player.onGround ? bobAmt : 0;

        // Phase 2A sensory FX: damped recoil kick + stun sway on top of the look angles
        float recoil = fx != null ? fx.recoilPitch : 0f;
        float swayYaw = fx != null ? fx.swayYaw : 0f;
        float swayPitch = fx != null ? fx.swayPitch : 0f;
        float viewYaw = player.yaw + swayYaw;
        float viewPitch = (float) Math.clamp(player.pitch + recoil + swayPitch, -1.55, 1.55);

        float fovDeg = rtx.fov + (player.sprinting() ? 5.0f : 0.0f);
        double cp = Math.cos(viewPitch);
        double fx2 = Math.sin(viewYaw) * cp, fy = -Math.sin(viewPitch), fz = -Math.cos(viewYaw) * cp;

        // NOTE: resize before matrices so aspect matches the current framebuffer
        resize(width, height);

        proj.identity().perspective((float) Math.toRadians(fovDeg), (float) width / (float) height, 0.06f, 640f);
        // CRITICAL: setLookAt RESETS the matrix. Plain lookAt() POST-MULTIPLIES (this = this * L),
        // so on this reused field the camera transform accumulated every frame: after N frames
        // the view translation was N * camera position -> frustum planes far from the camera ->
        // every chunk culled -> white screen with no terrain.
        view.setLookAt((float) cx, (float) (cy + bobY), (float) cz,
                (float) (cx + fx2), (float) (cy + bobY + fy), (float) (cz + fz),
                0, 1, 0);
        vp.set(proj).mul(view);
        invVp.set(vp).invert();
        updateFrustum(vp);
        lastCamX = cx; lastCamY = cy; lastCamZ = cz;

        // camera basis for the first-person viewmodel (same basis as the view matrix)
        double fwdX = fx2, fwdY = fy, fwdZ = fz;
        double rgtX = Math.cos(viewYaw), rgtY = 0, rgtZ = Math.sin(viewYaw);
        double upX = rgtY * fwdZ - rgtZ * fwdY, upY = rgtZ * fwdX - rgtX * fwdZ, upZ = rgtX * fwdY - rgtY * fwdX;
        double upLen = Math.sqrt(upX * upX + upY * upY + upZ * upZ);
        if (upLen > 1e-6) { upX /= upLen; upY /= upLen; upZ /= upLen; }

        // ---- Phase 2A: gloom target from the player's local light (smoothed) ----
        if (fx != null) {
            int lx = (int) Math.floor(player.x), ly = (int) Math.floor(player.y + player.eyeH()), lz = (int) Math.floor(player.z);
            int skyL = world.getSky(lx, ly, lz), blkL = world.getBlk(lx, ly, lz);
            float dayF = (float) Math.clamp((Math.sin(dayTime * Math.PI * 2.0) + 0.18) / 0.36, 0.14, 1.0);
            float lux = Math.max((skyL / 15f) * dayF, blkL / 15f);
            float gloomTarget = Math.clamp(1f - lux * 1.5f, 0f, 1f);
            fx.gloom += (gloomTarget - fx.gloom) * 0.055f;
        }

        // shared GameplayStateUBO: one upload feeds chunk/box/water/rt.comp/post
        ubo.time = frame * 0.016f;
        ubo.sunDir.set(sunDir);
        ubo.worldGravity = (float) bf.phys.Physics.GRAVITY;
        if (fx != null) {
            ubo.gloomDensity = fx.gloom;
            ubo.combatFeedback[0] = fx.damage;
            ubo.combatFeedback[1] = fx.stun;
            ubo.combatFeedback[2] = fx.blind;
            ubo.combatFeedback[3] = fx.damageAngle;
        } else {
            ubo.gloomDensity = 0f;
            java.util.Arrays.fill(ubo.combatFeedback, 0f);
        }
        java.util.Arrays.fill(ubo.shockwaveOriginTime, 0f);
        // Phase 5: Valkor's heavy slams drive the radial floor shockwave
        // through the reserved u_shockwaveOriginTime UBO slot (x,y,z,time);
        // Main copies the live boss value in here every frame.
        if (shockwaveOriginTime[3] > 0f) {
            System.arraycopy(shockwaveOriginTime, 0, ubo.shockwaveOriginTime, 0, 4);
        }
        ubo.visorLensMode = visorLensMode;   // Phase 3A: V-key stress visor
        ubo.activePointLights = 0;
        ubo.update();

        float fogDensity = rtx.fog ? (under ? 0.016f : 2.6e-5f) : 0.0f;
        if (!rtx.fog) fogColor.set(skyAmbient);

        // the voxel upload feeds ONLY the RT compute pass - skip it entirely
        // (4-12 MB of texture traffic per frame) when RTX is off
        boolean rtOn = rtx.shadows || rtx.gi > 0;
        if (rtOn) updateRegion(world, player);

        // gather visible chunks ONCE - both the prepass and the scene pass walk this list
        List<Mesh> visible = new ArrayList<>();
        lastTriCount = 0;
        drawChunkCount = 0;
        int meshed = 0, nonEmpty = 0;
        for (Chunk c : world.map.values()) {
            if (c.stage.ordinal() < Chunk.Stage.MESHED.ordinal()) continue;
            meshed++;
            Mesh m = meshes.get(Chunk.key(c.cx, c.cz));
            if (m == null || (m.countO == 0 && m.countC == 0 && m.countT == 0 && m.countL == 0)) continue;
            nonEmpty++;
            if (!chunkVisible(m)) continue;
            visible.add(m);
            lastTriCount += c.triCount;
            drawChunkCount++;
        }
        diagMeshed = meshed;
        diagNonEmpty = nonEmpty;
        diagVisible = visible.size();
        if (frame == 10) {
            System.out.println("[diag] meshed=" + meshed + " nonEmpty=" + nonEmpty
                    + " visible=" + visible.size() + " tris=" + lastTriCount);
        }

        // ============ (1) OPAQUE DEPTH + WORLD-NORMAL PRE-PASS (render res) ============
        if (rtOn) {
            glBindFramebuffer(GL_FRAMEBUFFER, gbufferFbo);
            glViewport(0, 0, sceneW, sceneH);
            glClearColor(0f, 0f, 0f, 1f);
            glClear(GL_COLOR_BUFFER_BIT | GL_DEPTH_BUFFER_BIT);
            glEnable(GL_DEPTH_TEST);
            glDepthFunc(GL_LEQUAL);
            glDepthMask(true);
            if (cullEnabled) glEnable(GL_CULL_FACE); else glDisable(GL_CULL_FACE);
            glCullFace(GL_BACK);

            prepassShader.bind();
            glActiveTexture(GL_TEXTURE0);
            glBindTexture(GL_TEXTURE_2D_ARRAY, atlas.albedoTexture());
            prepassShader.set("uAlbedo", 0);
            prepassShader.set("uVP", vp);
            for (Mesh m : visible) {
                if (m.countO == 0) continue;
                glBindVertexArray(m.vaoO);
                glBindBuffer(GL_ELEMENT_ARRAY_BUFFER, m.iboO);
                glDrawElements(GL_TRIANGLES, m.countO, GL_UNSIGNED_INT, 0);
            }
            // cutout only in BLOCK mode: block mode's scene pass discards on the same
            // per-UV albedo alpha, so depth matches exactly (GL_EQUAL re-draw). Smooth
            // mode samples triplanar in the scene pass; keep its cutout at GL_LEQUAL.
            if (!smoothMode) {
                glDisable(GL_CULL_FACE);
                for (Mesh m : visible) {
                    if (m.countC == 0) continue;
                    glBindVertexArray(m.vaoC);
                    glBindBuffer(GL_ELEMENT_ARRAY_BUFFER, m.iboC);
                    glDrawElements(GL_TRIANGLES, m.countC, GL_UNSIGNED_INT, 0);
                }
                if (cullEnabled) glEnable(GL_CULL_FACE);
            }

            // mobs write depth + normals too (rt.comp then shades them like terrain)
            if (mobRenderer != null && mobs != null && !mobs.isEmpty()) {
                mobRenderer.renderPrepass(mobs, vp);
            }

            // snapshot depth for NEXT frame's history validation BEFORE water/particles
            // write their own depth into the shared attachment
            glBindFramebuffer(GL_READ_FRAMEBUFFER, gbufferFbo);
            glBindFramebuffer(GL_DRAW_FRAMEBUFFER, prevDepthFbo);
            glBlitFramebuffer(0, 0, sceneW, sceneH, 0, 0, sceneW, sceneH, GL_DEPTH_BUFFER_BIT, GL_NEAREST);
        }

        // ============ (2) RT COMPUTE (half res, same-frame depth) ============
        // Round 5: static-scene blend 0.22 -> 0.14 - deeper temporal
        // accumulation when converged (reprojection + variance clamp keeps
        // motion valid at 0.35); the 1-ray/pixel estimate converges ~2x
        // faster and the grain complaint goes with it.
        float blend = 0.14f;
        double camMove = Math.abs(cx - lastRtCamX) + Math.abs(cy - lastRtCamY) + Math.abs(cz - lastRtCamZ);
        lastRtCamX = (float) cx; lastRtCamY = (float) cy; lastRtCamZ = (float) cz;
        if (camMove > 0.01) blend = 0.35f;   // reprojection keeps history valid while moving
        // skip the expensive dispatch when camera, scene and sun are basically static:
        // reuse the accumulated history texture instead (refresh at least every 20 frames).
        boolean rtStatic = camMove <= 0.002
                && Math.abs(viewYaw - lastRtYaw) < 1e-3 && Math.abs(viewPitch - lastRtPitch) < 1e-3
                && !regionTouched && frame - lastRtFrame < 20;
        regionTouched = false;
        int accumNew = useRtA ? rtTexA : rtTexB;
        if (rtOn && !rtStatic) {
            lastRtFrame = (int) frame; lastRtYaw = viewYaw; lastRtPitch = viewPitch;
            glDisable(GL_DEPTH_TEST);
            int src = useRtA ? rtTexA : rtTexB;
            int dst = useRtA ? rtTexB : rtTexA;
            rtShader.bind();
            glBindImageTexture(0, dst, 0, false, 0, GL_WRITE_ONLY, GL_RGBA16F);
            glActiveTexture(GL_TEXTURE0); glBindTexture(GL_TEXTURE_2D, sceneDepth);
            glActiveTexture(GL_TEXTURE1); glBindTexture(GL_TEXTURE_2D, src);
            glActiveTexture(GL_TEXTURE2); glBindTexture(GL_TEXTURE_3D, voxTex);
            glActiveTexture(GL_TEXTURE3); glBindTexture(GL_TEXTURE_3D, litTex);
            glActiveTexture(GL_TEXTURE5); glBindTexture(GL_TEXTURE_3D, colTex);
            glActiveTexture(GL_TEXTURE6); glBindTexture(GL_TEXTURE_2D, sceneNormal);
            glActiveTexture(GL_TEXTURE7); glBindTexture(GL_TEXTURE_2D, prevDepthTex);
            rtShader.set("uDepth", 0);
            rtShader.set("uHistory", 1);
            rtShader.set("uVox", 2);
            rtShader.set("uLit", 3);
            rtShader.set("uCol", 5);
            rtShader.set("uNormal", 6);
            rtShader.set("uPrevDepth", 7);
            rtShader.set("uRegionMin", regionMinX, 0, regionMinZ);
            rtShader.set("uRegionXZ", REGION_XZ);
            rtShader.set("uRegionY", REGION_Y);
            rtShader.set("uInvVP", invVp);
            rtShader.set("uPrevVP", prevVp);
            rtShader.set("uCam", (float) cx, (float) cy, (float) cz);
            rtShader.set("uSunColor", sunColor);
            rtShader.set("uSkyAmbient", skyAmbient);
            rtShader.set("uFogColor", fogColor);
            rtShader.set("uWarmLight", warmLight);
            rtShader.set("uDim", rtW, rtH);
            rtShader.set("uFrame", (int) (frame % 65536));
            rtShader.set("uShadowOn", rtx.shadows ? 1f : 0f);
            rtShader.set("uGIOn", rtx.gi > 0 ? 1f : 0f);
            rtShader.set("uBlend", blend);
            rtShader.set("uQuality", (float) rtx.gi);
            glDispatchCompute((rtW + 7) / 8, (rtH + 7) / 8, 1);
            glMemoryBarrier(GL_TEXTURE_FETCH_BARRIER_BIT | GL_SHADER_IMAGE_ACCESS_BARRIER_BIT);
            useRtA = !useRtA;
            accumNew = dst;
        }

        // ============ (3) A-TROUS SPATIAL DENOISER (half res, 3 iterations) ============
        // Round 5: 2 -> 3 iterations (steps 1/2/4 -> effective 16-tap reach):
        // the old 5-pixel reach left 1-ray GI noise visible as sparkle on
        // large flat walls. Ping-pong A/B/A across the two scratch textures.
        int rtFinal = accumNew;        if (rtOn && rtx.denoise && !rtStatic) {
            glDisable(GL_DEPTH_TEST);
            denoiseShader.bind();
            int[] step = {1, 2, 4};
            float[] sigmaZ = {0.006f, 0.012f, 0.02f};
            int srcTex = accumNew;
            for (int it = 0; it < 3; it++) {
                int dstTex = (it % 2 == 0) ? denoiseTexA : denoiseTexB;
                glBindImageTexture(0, dstTex, 0, false, 0, GL_WRITE_ONLY, GL_RGBA16F);
                glActiveTexture(GL_TEXTURE0); glBindTexture(GL_TEXTURE_2D, srcTex);
                glActiveTexture(GL_TEXTURE1); glBindTexture(GL_TEXTURE_2D, sceneNormal);
                glActiveTexture(GL_TEXTURE2); glBindTexture(GL_TEXTURE_2D, sceneDepth);
                denoiseShader.set("uIn", 0);
                denoiseShader.set("uNormal", 1);
                denoiseShader.set("uDepth", 2);
                denoiseShader.set("uDim", rtW, rtH);
                denoiseShader.set("uStep", step[it]);
                denoiseShader.set("uSigmaZ", sigmaZ[it]);
                denoiseShader.set("uSigmaN", 32.0f);
                glDispatchCompute((rtW + 7) / 8, (rtH + 7) / 8, 1);
                glMemoryBarrier(GL_TEXTURE_FETCH_BARRIER_BIT | GL_SHADER_IMAGE_ACCESS_BARRIER_BIT);
                srcTex = dstTex;
            }
            rtFinal = denoiseTexA;   // iteration 2 (even) wrote into A
        } else if (rtOn && rtx.denoise && rtStatic) {
            rtFinal = denoiseTexA;   // reuse the last denoised frame while static
        }

        // ============ (4) SCENE SHADING PASS (render res) ============
        profFrameMark = System.nanoTime(); profSky = profFrameMark - profT0;
        glBindFramebuffer(GL_FRAMEBUFFER, sceneFbo);
        glViewport(0, 0, sceneW, sceneH);
        glClearColor(fogColor.x, fogColor.y, fogColor.z, 1);
        if (rtOn) {
            // depth comes from the prepass (current frame, exact); keep it
            glClear(GL_COLOR_BUFFER_BIT);
        } else {
            glClear(GL_COLOR_BUFFER_BIT | GL_DEPTH_BUFFER_BIT);
        }
        glEnable(GL_DEPTH_TEST);
        glDepthFunc(GL_LEQUAL);
        glDepthMask(true);
        if (cullEnabled) glEnable(GL_CULL_FACE); else glDisable(GL_CULL_FACE);
        glCullFace(GL_BACK);

        // sky
        glDisable(GL_DEPTH_TEST);
        glDepthMask(false);   // the fullscreen sky quad must NOT write depth (z=0.5 would occlude all terrain)
        skyShader.bind();
        glActiveTexture(GL_TEXTURE0);
        skyShader.set("uCamPos", (float) cx, (float) (cy + bobY), (float) cz);
        skyShader.set("uInvVP", invVp);
        skyShader.set("uSunDir", sunDir);
        skyShader.set("uSunColor", sunColor);
        skyShader.set("uSkyAmbient", skyAmbient);
        skyShader.set("uFogColor", fogColor);
        skyShader.set("uTime", (float) (frame * 0.016));
        skyShader.set("uNight", Math.clamp(-sunDir.y * 6.0f + 0.4f, 0.0f, 1.0f));
        skyShader.set("uUnder", underType);
        glBindVertexArray(fsVao);
        glDrawArrays(GL_TRIANGLES, 0, 3);
        glEnable(GL_DEPTH_TEST);
        glDepthMask(true);

        profTerrain = System.nanoTime() - profFrameMark; profFrameMark = System.nanoTime();

        // terrain re-draw with depthFunc GL_EQUAL: the g-buffer depth IS this frame's
        // terrain depth, so only the exact same fragments survive -> correct compositing
        // over the sky at zero extra depth cost
        glDepthFunc(GL_EQUAL);
        chunkShader.bind();
        glActiveTexture(GL_TEXTURE0); glBindTexture(GL_TEXTURE_2D_ARRAY, atlas.albedoTexture());
        glActiveTexture(GL_TEXTURE1); glBindTexture(GL_TEXTURE_2D_ARRAY, atlas.matTexture());
        glActiveTexture(GL_TEXTURE2); glBindTexture(GL_TEXTURE_2D, rtFinal);
        chunkShader.set("uAlbedo", 0);
        chunkShader.set("uMat", 1);
        chunkShader.set("uRT", 2);
        chunkShader.set("uSceneRes", (float) Math.max(sceneW, 1), (float) Math.max(sceneH, 1));
        chunkShader.set("uVP", vp);
        chunkShader.set("uCamPos", (float) cx, (float) cy, (float) cz);
        chunkShader.set("uSunColor", sunColor);
        chunkShader.set("uSkyAmbient", skyAmbient);
        chunkShader.set("uFogColor", fogColor);
        chunkShader.set("uFogDensity", fogDensity);
        chunkShader.set("uSmoothMode", smoothMode ? 1 : 0);
        chunkShader.set("uDebug", debugChannel);
        chunkShader.set("uCheap", softwareGL ? 1 : 0);
        chunkShader.set("uGI", rtx.gi > 0 ? 0.5f : 0.0f);
        chunkShader.set("uShadow", rtx.shadows ? 1.0f : 0.0f);
        chunkShader.set("uUnder", underType);
        chunkShader.set("uUnderDepth", under ? 6.0f : 0.0f);
        for (Mesh m : visible) {
            if (m.countO == 0) continue;
            glBindVertexArray(m.vaoO);
            glBindBuffer(GL_ELEMENT_ARRAY_BUFFER, m.iboO);
            glDrawElements(GL_TRIANGLES, m.countO, GL_UNSIGNED_INT, 0);
        }

        // cutout (no cull for cross quads); smooth mode keeps GL_LEQUAL (see prepass note)
        glDisable(GL_CULL_FACE);
        if (smoothMode) glDepthFunc(GL_LEQUAL);
        for (Mesh m : visible) {
            if (m.countC == 0) continue;
            glBindVertexArray(m.vaoC);
            glBindBuffer(GL_ELEMENT_ARRAY_BUFFER, m.iboC);
            glDrawElements(GL_TRIANGLES, m.countC, GL_UNSIGNED_INT, 0);
        }
        if (cullEnabled) glEnable(GL_CULL_FACE);

        // translucent cubes (glass/ice) - SAME 13-float vertex layout and chunk
        // shader as opaque, drawn with blending over the resolved scene
        glDepthFunc(GL_LEQUAL);
        if (cullEnabled) glEnable(GL_CULL_FACE);
        glDisable(GL_CULL_FACE);
        glEnable(GL_BLEND);
        glBlendFunc(GL_SRC_ALPHA, GL_ONE_MINUS_SRC_ALPHA);
        glDepthMask(false);
        for (Mesh m : visible) {
            if (m.countT == 0) continue;
            glBindVertexArray(m.vaoT);
            glBindBuffer(GL_ELEMENT_ARRAY_BUFFER, m.iboT);
            glDrawElements(GL_TRIANGLES, m.countT, GL_UNSIGNED_INT, 0);
        }
        glDepthMask(true);
        glDisable(GL_BLEND);
        if (cullEnabled) glEnable(GL_CULL_FACE);

        // break-progress crack overlay: chunk shader is still bound here, with
        // uAlbedo/uMat/uRT on units 0/1/2 - draw the staged crack cube over the block
        drawBreakOverlay(player);

        // Phase 2B: physically dropped item entities (mini cubes + sprite items)
        if (itemDrops != null && !itemDrops.isEmpty() && handRenderer != null) {
            glDisable(GL_CULL_FACE);
            glEnable(GL_BLEND);
            glBlendFunc(GL_SRC_ALPHA, GL_ONE_MINUS_SRC_ALPHA);
            glDepthMask(false);
            handRenderer.renderDrops(world, itemDrops, alpha);
            glDepthMask(true);
            glDisable(GL_BLEND);
            if (cullEnabled) glEnable(GL_CULL_FACE);
        }

        // ---- Phase 3A: falling structural blocks (full-size world cubes) ----
        if (fallingBlocks != null && !fallingBlocks.isEmpty() && handRenderer != null) {
            glDisable(GL_CULL_FACE);
            glEnable(GL_BLEND);
            glBlendFunc(GL_SRC_ALPHA, GL_ONE_MINUS_SRC_ALPHA);
            handRenderer.renderFalling(world, fallingBlocks, alpha);
            glDisable(GL_BLEND);
            if (cullEnabled) glEnable(GL_CULL_FACE);
        }

        // ---- Phase 4: machine boxmodels (renderType 3 cells render ONLY this) ----
        if (machines != null && !machines.isEmpty()) renderMachines(world, machines);

        // ---- Phase 3A: blueprint reconstruction ghosts (translucent cyan shells) ----
        if (ghostList != null && !ghostList.isEmpty()) drawGhostPass();

        // mobs INSIDE the scene pass, depth-equal against their prepass depth:
        // correct depth vs terrain, fog, sun lighting, RT shadows/GI and water
        // refraction see them (the old draw-after-post path hit the default
        // framebuffer's never-cleared depth buffer -> mobs were invisible)
        if (mobRenderer != null && mobs != null && !mobs.isEmpty()) {
            glActiveTexture(GL_TEXTURE3); glBindTexture(GL_TEXTURE_2D, rtFinal);
            mobRenderer.render(mobs, vp, sunColor, skyAmbient, fogColor, fogDensity,
                    cx, cy, cz, rtFinal, sceneW, sceneH, rtx.shadows ? 1.0f : 0.0f, rtx.gi > 0 ? 1.0f : 0.0f);
        }

        // particles
        glDisable(GL_CULL_FACE);
        Matrix4f pvp = new Matrix4f(vp);
        particleShader.bind();
        particleShader.set("uVP", pvp);
        // point size scales with the viewport the particles rasterize into
        // (scene res, not window res, so sizes stay correct under render scaling)
        particleShader.set("uRes", (float) sceneW, (float) sceneH);
        particleShader.set("uCamPos", (float) cx, (float) cy, (float) cz);
        particles.render(pvp, sceneW, sceneH, cx, cy, cz);

        // selection outline
        if (hit != null && hudVisible) drawSelection(hit);
        if (cullEnabled) glEnable(GL_CULL_FACE);
        // water + liquid (sorted far -> near)
        profTerrain += System.nanoTime() - profFrameMark; profFrameMark = System.nanoTime();
        // First copy the opaque scene to a separate FBO: the water shader samples
        // scene color + depth, and reading the attachments of the framebuffer we
        // are still drawing into is a feedback loop (undefined + driver stall).
        glBindFramebuffer(GL_READ_FRAMEBUFFER, sceneFbo);
        glBindFramebuffer(GL_DRAW_FRAMEBUFFER, copyFbo);
        glBlitFramebuffer(0, 0, sceneW, sceneH, 0, 0, sceneW, sceneH,
                GL_COLOR_BUFFER_BIT | GL_DEPTH_BUFFER_BIT, GL_NEAREST);
        glBindFramebuffer(GL_FRAMEBUFFER, sceneFbo);
        glViewport(0, 0, sceneW, sceneH);
        glDisable(GL_CULL_FACE);
        glEnable(GL_BLEND);
        glBlendFunc(GL_SRC_ALPHA, GL_ONE_MINUS_SRC_ALPHA);
        waterShader.bind();
        glActiveTexture(GL_TEXTURE0); glBindTexture(GL_TEXTURE_2D, copyColor);
        glActiveTexture(GL_TEXTURE1); glBindTexture(GL_TEXTURE_2D, copyDepth);
        glActiveTexture(GL_TEXTURE2); glBindTexture(GL_TEXTURE_2D, rtFinal);
        waterShader.set("uScene", 0);
        waterShader.set("uDepth", 1);
        waterShader.set("uRT", 2);
        // uRT is sampled with NORMALIZED uv (gl_FragCoord/uRes), so it works at
        // any RT resolution - no uRTres uniform needed (was set-but-unused)
        waterShader.set("uRes", (float) Math.max(sceneW, 1), (float) Math.max(sceneH, 1));
        waterShader.set("uVP", vp);
        waterShader.set("uInvVP", invVp);
        waterShader.set("uCamPos", (float) cx, (float) (cy + bobY), (float) cz);
        waterShader.set("uSunColor", sunColor);
        waterShader.set("uSkyAmbient", skyAmbient);
        waterShader.set("uFogColor", fogColor);
        waterShader.set("uFogDensity", fogDensity);
        waterShader.set("uSSR", rtx.ssr ? 1 : 0);
        waterShader.set("uShadow", rtx.shadows ? 1.0f : 0.0f);
        waterShader.set("uCheap", softwareGL ? 1 : 0);
        final double scx = cx, scz = cz;
        visible.sort((a, b) -> Float.compare(dist2(b, scx, scz), dist2(a, scx, scz)));
        // liquid surfaces (water/lava, 6-float water layout)
        glDepthMask(true);
        for (Mesh m : visible) {
            if (m.countL != 0) {
                glBindVertexArray(m.vaoL);
                glBindBuffer(GL_ELEMENT_ARRAY_BUFFER, m.iboL);
                glDrawElements(GL_TRIANGLES, m.countL, GL_UNSIGNED_INT, 0);
            }
        }
        glDepthMask(true);
        glDisable(GL_BLEND);
        if (cullEnabled) glEnable(GL_CULL_FACE);
        glDepthFunc(GL_LEQUAL);

        // ---- Phase 2A: first-person viewmodel pass (depth-cleared overlay) ----
        if (handRenderer != null) {
            glClear(GL_DEPTH_BUFFER_BIT);
            glEnable(GL_DEPTH_TEST);
            glDepthFunc(GL_LEQUAL);
            glDisable(GL_CULL_FACE);
            glEnable(GL_BLEND);
            glBlendFunc(GL_SRC_ALPHA, GL_ONE_MINUS_SRC_ALPHA);
            int ex = (int) Math.floor(player.x), ey = (int) Math.floor(player.y + player.eyeH()), ez = (int) Math.floor(player.z);
            handRenderer.setCamera(cx, cy + bobY, cz, rgtX, rgtY, rgtZ, upX, upY, upZ,
                    fwdX, fwdY, fwdZ, world.getSky(ex, ey, ez), world.getBlk(ex, ey, ez));
            handRenderer.renderHand(world, player, heldId);
            glDisable(GL_BLEND);
            if (cullEnabled) glEnable(GL_CULL_FACE);
        }

        // ============ (5) BLOOM -> EASU UPSCALE -> ACES POST -> RCAS ============
        profWater = System.nanoTime() - profFrameMark; profFrameMark = System.nanoTime();
        if (rtx.bloom) doBloom();
        glDisable(GL_DEPTH_TEST);
        glDisable(GL_BLEND);
        boolean upscale = sceneW < fboW || sceneH < fboH;
        int postInput = sceneColor;
        if (upscale) {
            // FSR1 EASU: render res -> native window res
            glBindFramebuffer(GL_FRAMEBUFFER, upFbo);
            glViewport(0, 0, fboW, fboH);
            easuShader.bind();
            glActiveTexture(GL_TEXTURE0); glBindTexture(GL_TEXTURE_2D, sceneColor);
            easuShader.set("uTex", 0);
            easuShader.set("uSrcSize", (float) sceneW, (float) sceneH);
            easuShader.set("uDstSize", (float) fboW, (float) fboH);
            glBindVertexArray(fsVao);
            glDrawArrays(GL_TRIANGLES, 0, 3);
            postInput = upColor;
        }
        if (rtx.sharpen) {
            // ACES post at native res into an intermediate, then RCAS to the screen
            glBindFramebuffer(GL_FRAMEBUFFER, postFbo);
            glViewport(0, 0, fboW, fboH);
            postShader.bind();
            glActiveTexture(GL_TEXTURE0); glBindTexture(GL_TEXTURE_2D, postInput);
            glActiveTexture(GL_TEXTURE1); glBindTexture(GL_TEXTURE_2D, rtx.bloom ? bloomTexA : blackTex());
            postShader.set("uScene", 0);
            postShader.set("uBloom", 1);
            postShader.set("uExposure", rtx.exposure * exposureCurve);
            postShader.set("uToneMode", toneMode);
            postShader.set("uUnder", underType);
            postShader.set("uBloomAmt", rtx.bloom ? 0.16f : 0.0f);
            postShader.set("uVignette", rtx.vignette ? 1.0f : 0.0f);
            setPostFxUniforms(fx, player);
            glBindVertexArray(fsVao);
            glDrawArrays(GL_TRIANGLES, 0, 3);
            glBindFramebuffer(GL_FRAMEBUFFER, 0);
            glViewport(0, 0, fboW, fboH);
            rcasShader.bind();
            glActiveTexture(GL_TEXTURE0); glBindTexture(GL_TEXTURE_2D, postColor);
            rcasShader.set("uTex", 0);
            rcasShader.set("uSharpness", 0.35f);
            glDrawArrays(GL_TRIANGLES, 0, 3);
        } else {
            // no sharpening: post writes straight to the default framebuffer
            glBindFramebuffer(GL_FRAMEBUFFER, 0);
            glViewport(0, 0, fboW, fboH);
            postShader.bind();
            glActiveTexture(GL_TEXTURE0); glBindTexture(GL_TEXTURE_2D, postInput);
            glActiveTexture(GL_TEXTURE1); glBindTexture(GL_TEXTURE_2D, rtx.bloom ? bloomTexA : blackTex());
            postShader.set("uScene", 0);
            postShader.set("uBloom", 1);
            postShader.set("uExposure", rtx.exposure * exposureCurve);
            postShader.set("uToneMode", toneMode);
            postShader.set("uUnder", underType);
            postShader.set("uBloomAmt", rtx.bloom ? 0.16f : 0.0f);
            postShader.set("uVignette", rtx.vignette ? 1.0f : 0.0f);
            setPostFxUniforms(fx, player);
            glBindVertexArray(fsVao);
            glDrawArrays(GL_TRIANGLES, 0, 3);
        }
        glEnable(GL_DEPTH_TEST);
        // remember this frame's matrices for next frame's RT reprojection
        prevVp.set(vp);
        profPost = System.nanoTime() - profFrameMark;
        if (frame == 120) System.out.println(String.format(
                "[prof] ms sky=%.0f terrain=%.0f water=%.0f post=%.0f total=%.0f (scene %dx%d scale=%d%% rt %dx%d)",
                profSky / 1e6, profTerrain / 1e6, profWater / 1e6, profPost / 1e6,
                (System.nanoTime() - profT0) / 1e6, sceneW, sceneH, effectiveScale(), rtW, rtH));
    }

    /** Effective internal render scale percent (software renderers are pinned to 50). */
    public int effectiveScale() { return softwareGL ? 50 : Math.max(25, Math.min(100, rtx.renderScale)); }

    /** Phase 2A sensory uniforms (post.frag): damage pulse, dark-out toggle, view yaw. */
    private void setPostFxUniforms(bf.game.CombatFx fx, Player player) {
        postShader.set("uAberrPulse", fx != null ? fx.aberrPulse() : 0f);
        postShader.set("uDarkOut", rtx.darkOut ? 1 : 0);
        postShader.set("uPlayerYaw", player.yaw);
        postShader.set("uStunBlur", fx != null ? fx.stun : 0f);
        postShader.set("uBlind", fx != null ? fx.blind : 0f);
    }

    /** Forces the FBO set to rebuild on the next frame (render scale changed via
     *  the settings menu or /scale). resize() normally only runs when the window
     *  size changes, so a scale change must invalidate the cached dimensions. */
    public void requestResize() { fboW = 0; }

    private int blackTex = 0;
    private int blackTex() {
        if (blackTex == 0) {
            blackTex = glGenTextures();
            glBindTexture(GL_TEXTURE_2D, blackTex);
            ByteBuffer one = ByteBuffer.allocateDirect(4).order(ByteOrder.nativeOrder());
            one.put((byte) 0).put((byte) 0).put((byte) 0).put((byte) 255).flip();
            glTexImage2D(GL_TEXTURE_2D, 0, GL_RGBA8, 1, 1, 0, GL_RGBA, GL_UNSIGNED_BYTE, one);
            glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, GL_NEAREST);
            glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, GL_NEAREST);
        }
        return blackTex;
    }

    private float lastRtCamX = Float.NaN, lastRtCamY, lastRtCamZ;
    private int lastRtFrame = -100;
    private float lastRtYaw = Float.NaN, lastRtPitch;
    private boolean regionTouched;
    public int diagMeshed, diagNonEmpty, diagVisible;
    private float dist2(Mesh m, double cx, double cz) {
        float dx = (float) (m.minX + 8 - cx), dz = (float) (m.minZ + 8 - cz);
        return dx * dx + dz * dz;
    }

    // ------------------------------------------------------------------ dynamic 13-float mesh (hand + item drops)

    private int dynVao, dynVbo;

    /** Draws a transient 13-float terrain-layout mesh (world space) with the
     *  chunk shader: first-person viewmodel + dropped item entities. */
    public void drawDynamicChunkMesh(FloatBuffer fb, int vertexCount) {
        drawDynamicChunkMesh(fb, vertexCount, 0);
    }

    /** Variant with the Phase 3 ghost overlay flag (uGhost in chunk.frag). */
    public void drawDynamicChunkMesh(FloatBuffer fb, int vertexCount, int ghost) {
        if (dynVao == 0) {
            dynVao = glGenVertexArrays();
            dynVbo = glGenBuffers();
            glBindVertexArray(dynVao);
            glBindBuffer(GL_ARRAY_BUFFER, dynVbo);
            VertexFormat.applyChunkLayout();
            glBindVertexArray(0);
            glBindBuffer(GL_ARRAY_BUFFER, 0);
            vboByVao.put(dynVao, dynVbo);
        }
        chunkShader.bind();
        glActiveTexture(GL_TEXTURE0); glBindTexture(GL_TEXTURE_2D_ARRAY, atlas.albedoTexture());
        glActiveTexture(GL_TEXTURE1); glBindTexture(GL_TEXTURE_2D_ARRAY, atlas.matTexture());
        glActiveTexture(GL_TEXTURE2); glBindTexture(GL_TEXTURE_2D, blackTex());   // no GI on dynamic props
        chunkShader.set("uAlbedo", 0);
        chunkShader.set("uMat", 1);
        chunkShader.set("uRT", 2);
        chunkShader.set("uSceneRes", (float) Math.max(sceneW, 1), (float) Math.max(sceneH, 1));
        chunkShader.set("uVP", vp);
        chunkShader.set("uCamPos", (float) lastCamX, (float) lastCamY, (float) lastCamZ);
        chunkShader.set("uSunColor", sunColor);
        chunkShader.set("uSkyAmbient", skyAmbient);
        chunkShader.set("uFogColor", fogColor);
        chunkShader.set("uFogDensity", 0.0f);
        chunkShader.set("uSmoothMode", 0);
        chunkShader.set("uDebug", 0);
        chunkShader.set("uCheap", softwareGL ? 1 : 0);
        chunkShader.set("uGI", 0.0f);
        chunkShader.set("uShadow", rtx.shadows ? 1.0f : 0.0f);
        chunkShader.set("uUnder", 0);
        chunkShader.set("uUnderDepth", 0.0f);
        chunkShader.set("uGhost", ghost);           // uniforms persist per program: ALWAYS set
        chunkShader.set("uOffset", 0f, 0f, 0f);
        glBindVertexArray(dynVao);
        glBindBuffer(GL_ARRAY_BUFFER, dynVbo);
        glBufferData(GL_ARRAY_BUFFER, fb, GL_STREAM_DRAW);
        glDrawArrays(GL_TRIANGLES, 0, vertexCount);
        glBindBuffer(GL_ARRAY_BUFFER, 0);
        glBindVertexArray(0);
        chunkShader.set("uGhost", 0);               // never leak the ghost mode into terrain
    }

    /** Phase 3A: translucent cyan blueprint shells at every active reconstruction
     *  ghost. Full cubes, depth-tested against the (deeper) terrain behind the
     *  empty cell, no depth writes, capped at 96 nearest ghosts. */
    private void drawGhostPass() {
        double px = lastCamX, pz = lastCamZ;
        List<int[]> g = ghostList;
        if (g.size() > 96) g = g.subList(0, 96);
        FloatBuffer fb = ByteBuffer.allocateDirect(96 * 36 * VertexFormat.CHUNK_FLOATS * 4).order(ByteOrder.nativeOrder()).asFloatBuffer();
        int verts = 0;
        for (int[] e : g) {
            if (e.length < 4) continue;
            int id = e[3];
            if (id <= 0 || id >= Blocks.COUNT) continue;
            int[] tiles = Blocks.tiles(id);
            float x = e[0], y = e[1], z = e[2];
            for (int f = 0; f < 6 && verts + 6 <= 96 * 36; f++) {
                int[] n = bf.world.Mesher.FACE_N[f];
                float[] v = bf.world.Mesher.FACE_V[f];
                float[] uv = bf.world.Mesher.FACE_UV[f];
                int layer = f == 0 ? tiles[0] : f == 1 ? tiles[1] : tiles[2];
                // two triangles directly (glDrawArrays, no index buffer)
                int[] order = {0, 1, 2, 0, 2, 3};
                for (int k : order) {
                    fb.put(x + v[k * 3]).put(y + v[k * 3 + 1]).put(z + v[k * 3 + 2]);
                    fb.put(uv[k * 2]).put(uv[k * 2 + 1]).put(layer);
                    fb.put(n[0]).put(n[1]).put(n[2]);
                    fb.put(1f).put(0.6f).put(1f).put(0f);
                }
                verts += 6;
            }
        }
        if (verts == 0) return;
        fb.flip();
        glDepthMask(false);
        glDisable(GL_CULL_FACE);
        drawDynamicChunkMesh(fb, verts, 1);
        glDepthMask(true);
        if (cullEnabled) glEnable(GL_CULL_FACE);
    }

    // ------------------------------------------------------------------ Phase 4/6 machines + transition kit

    /**
     * Builds every visible machine's boxmodel AND the ruin transition kit
     * pieces into ONE 13-float dynamic mesh (single draw call, pooled buffer,
     * zero per-frame allocation) and draws it through the chunk shader (full
     * PBR + sun/RT/fog + visor bands). Power band rides the ao slot (8..23)
     * exactly like the structural stress visor - zero new vertex floats.
     *
     * Phase 6 live simulation drive:
     *  - hydro_turbine: rotor_wheel spins with the live water head (0 when
     *    dry); voltage emissive scales with wattage and STUTTERS on brownout;
     *  - relay_pylon: voltage beacon emissive scales with the live grid load
     *    and flickers on brownout;
     *  - thermal_smelter: plays smelt_cycle (bellows + flue damper) while
     *    actively smelting, pulses the thermal hearth emissive, throttles the
     *    playback speed under brownout;
     *  - ore_crusher: plays crush_cycle (opposing jaws) scaled by the live
     *    power ratio while powered;
     *  - transition kit pieces: deterministic 90-degree yaw variants; the
     *    broken_edge_block aligns to the neighboring ruin wall normal.
     */
    private void renderMachines(World world, List<int[]> cells) {
        machineMeshBuf = ensureBuffer(machineMeshBuf, 1 << 18);
        FloatBuffer fb = machineMeshBuf;
        fb.clear();
        boolean brownout = world.electrical != null && world.electrical.brownout;
        int verts = 0;
        Map<String, float[]> poses = null;
        for (int[] m : cells) {
            int x = m[0], y = m[1], z = m[2];
            int id = world.getBlock(x, y, z);
            if (id <= 0) continue;
            String key = Blocks.key(id);
            float band = world.powerAt(x, y, z);           // 0..1 electrical load
            float aoSlot = band > 0f ? 8f + Math.round(band * 15f) : 1.0f;
            float sky = Math.min(1f, world.getSky(x, y + 1, z) / 15f + 0.06f);
            float blk = Math.min(1f, world.getBlk(x, y + 1, z) / 15f);
            float emisMult = 1f;
            MachineAnim anim = machineAnims.computeIfAbsent(animKey(x, y, z), k -> new MachineAnim());
            anim.pose.clear();
            switch (id) {
                case Blocks.HYDRO_TURBINE -> {
                    // procedural override: rotor spin proportional to live head
                    int head = world.fluid.getHeadPressure(x, y + 1, z);
                    float spin = (frame * (0.9f + Math.min(7f, head * 0.5f))) % 360f;
                    float[] rotor = anim.pose.computeIfAbsent("rotor_wheel", b -> new float[6]);
                    rotor[0] = rotor[1] = rotor[2] = rotor[3] = rotor[4] = rotor[5] = 0f;
                    rotor[0] = -spin;                       // spin_generate axis: X
                    poses = anim.pose;
                    // voltage emissive: wattage-scaled, brownout stutter
                    emisMult = head > 0 ? 1.5f + Math.min(1.5f, head / 20f) : 0.5f;
                    if (brownout) emisMult *= 0.55f + 0.45f * (0.5f + 0.5f * (float) Math.sin(frame * 1.9));
                }
                case Blocks.RELAY_PYLON -> {
                    // voltage beacon: scales with the live grid load, flickers on brownout
                    emisMult = 0.4f + band * 2.2f;
                    if (brownout) emisMult *= 0.45f + 0.55f * Math.abs((float) Math.sin(frame * 1.3));
                }
                case Blocks.ORE_CRUSHER -> {
                    if (band > 0.02f) {
                        // crush_cycle: opposing jaws, playback scaled by power ratio
                        anim.clipTime = (anim.clipTime + (0.3f + band * 1.4f) * FRAME_DT) % 1.0f;
                        poses = designBridge.evaluatePose(key, "crush_cycle", anim.clipTime, anim.pose);
                    } else {
                        anim.clipTime = 0f;                 // idle_off (static)
                        poses = null;
                    }
                    emisMult = 0.6f + band * 1.6f;
                    if (brownout) emisMult *= 0.7f;
                }
                case Blocks.THERMAL_SMELTER -> {
                    // actively smelting? (live buffer with an armed recipe)
                    boolean smelting = false;
                    if (world.electrical != null) {
                        bf.world.ElectricalSystem.MachineState st =
                                world.electrical.machineState.get(bf.world.ElectricalSystem.key(x, y, z));
                        smelting = st != null && (st.active != null || !st.inKey.isEmpty());
                    }
                    if (smelting) {
                        // smelt_cycle playback; brownout throttles the speed
                        anim.clipTime = (anim.clipTime + (0.35f + band * 1.15f) * FRAME_DT) % 2.0f;
                        poses = designBridge.evaluatePose(key, "smelt_cycle", anim.clipTime, anim.pose);
                        // thermal hearth pulses with the cycle
                        emisMult = 0.9f + band * 1.7f + 0.35f * (0.5f + 0.5f * (float) Math.sin(anim.clipTime * (float) Math.PI));
                    } else {
                        anim.clipTime = 0f;                 // idle_cold (static)
                        poses = null;
                        emisMult = 0.45f;
                    }
                }
                default -> { }                              // kit pieces below handle their own yaw
            }
            if (verts * 13 + modelFloatNeed(key) > fb.capacity()) break;   // hard buffer bound
            int v = designBridge.appendModel(fb, key, x, y, z, aoSlot, sky, blk, 0f, poses, emisMult);
            verts += v;
        }
        // ---- Phase 6: ruin transition kit (rubble skirt family) ----
        if (!kitByChunk.isEmpty()) {
            kitByChunk.keySet().retainAll(world.map.keySet());  // drop unloaded chunks
            for (List<int[]> list : kitByChunk.values()) {
                for (int[] k : list) {
                    if (verts * 13 + modelFloatNeed(Blocks.key(k[3])) > fb.capacity()) break;
                    int x = k[0], y = k[1], z = k[2], id = k[3];
                    if (world.getBlock(x, y, z) != id) continue; // stale until remesh
                    float sky = Math.min(1f, world.getSky(x, y + 1, z) / 15f + 0.06f);
                    float blk = Math.min(1f, world.getBlk(x, y + 1, z) / 15f);
                    float yaw = kitYaw(world, x, y, z, id);
                    verts += designBridge.appendModel(fb, Blocks.key(id), x, y, z, 1.0f, sky, blk, yaw, null, 1f);
                }
            }
        }
        if (verts == 0) return;
        fb.flip();
        glDisable(GL_CULL_FACE);
        drawDynamicChunkMesh(fb, verts);
        if (cullEnabled) glEnable(GL_CULL_FACE);
    }

    /** Render-frame time step the machine clips advance by (matches the render
     *  loop cadence; animation-only, gameplay keeps its own tick clocks). */
    private static final float FRAME_DT = 1f / 60f;

    /** Worst-case float need for one model instance (all faces emitted). */
    private int modelFloatNeed(String key) {
        DesignBridge.Model mdl = designBridge.model(key);
        return mdl == null ? 0 : mdl.cuboids.size() * 36 * 13;
    }

    /** Deterministic 90-degree yaw for the transition kit. The broken_edge
     *  block aligns its intact face toward the neighboring ruin wall when one
     *  is present (wall normal); the rest get a stable position-hash rotation. */
    private float kitYaw(World w, int x, int y, int z, int id) {
        if (id == Blocks.BROKEN_EDGE_BLOCK) {
            if (isMasonry(w.getBlock(x - 1, y, z))) return 0f;      // wall -X: intact side faces it
            if (isMasonry(w.getBlock(x + 1, y, z))) return 180f;
            if (isMasonry(w.getBlock(x, y, z - 1))) return 270f;
            if (isMasonry(w.getBlock(x, y, z + 1))) return 90f;
        }
        long h = (x * 0x9E3779B97F4A7C15L) ^ (z * 0xC2B2AE3D27D4EB4FL);
        h ^= h >>> 33;
        return (Math.floorMod(h, 4)) * 90f;
    }

    private static boolean isMasonry(int id) {
        return id == Blocks.STONE_BRICKS || id == Blocks.MOSSY_STONE_BRICKS
                || id == Blocks.CRACKED_STONE_BRICKS || id == Blocks.MONOLITH_PLATING;
    }

    /** Grows a pooled direct FloatBuffer (rare - only when the scene overflows). */
    private FloatBuffer ensureBuffer(FloatBuffer buf, int minFloats) {
        if (buf != null && buf.capacity() >= minFloats) return buf;
        int cap = Math.max(minFloats, buf == null ? 0 : buf.capacity() * 2);
        return ByteBuffer.allocateDirect(cap * 4).order(ByteOrder.nativeOrder()).asFloatBuffer();
    }

    /** Phase 5/6: renders one posed boxmodel ENTITY (Valkor) through the same
     *  dynamic 13-float mesh path as machines - full PBR, sun + fog + visor
     *  heatmaps, live bone pose + dynamic emissive multiplier each frame.
     *  Called by MobRenderer inside the scene pass (depth-tested, LEQUAL).
     *  Phase 6: pooled buffer (no per-frame allocation). */
    public void renderBoxmodelEntity(World world, String modelKey, double x, double y, double z,
                                     float yawDeg, Map<String, float[]> poses,
                                     float emisMult, float scale) {
        DesignBridge.Model model = designBridge.model(modelKey);
        if (model == null) return;
        // worst case: every face emitted (posed models never cull interior faces)
        entityMeshBuf = ensureBuffer(entityMeshBuf, model.cuboids.size() * 36 * 13);
        FloatBuffer fb = entityMeshBuf;
        fb.clear();
        int ex = (int) Math.floor(x), ey = (int) Math.floor(y + 1.5), ez = (int) Math.floor(z);
        float sky = Math.min(1f, world.getSky(ex, ey, ez) / 15f + 0.06f);
        float blk = Math.min(1f, world.getBlk(ex, ey, ez) / 15f);
        // scale: bosses author their model in block units; scale < 1 shrinks
        // the pose around the entity's anchor (feet at x,y,z)
        float fx = (float) x, fy = (float) y, fz = (float) z;
        int verts = designBridge.appendModel(fb, modelKey, fx, fy, fz, 0f, sky, blk, yawDeg, poses, emisMult);
        if (verts == 0) return;
        if (Math.abs(scale - 1f) > 1e-3) {
            // uniform scale around the anchor: rewrite positions (stride 13 floats)
            for (int i = 0; i < fb.position(); i += 13) {
                fb.put(i, fx + (fb.get(i) - fx) * scale);
                fb.put(i + 1, fy + (fb.get(i + 1) - fy) * scale);
                fb.put(i + 2, fz + (fb.get(i + 2) - fz) * scale);
            }
        }
        fb.flip();
        glDisable(GL_CULL_FACE);
        drawDynamicChunkMesh(fb, verts);
        if (cullEnabled) glEnable(GL_CULL_FACE);
    }

    private void doBloom() {
        // bright pass at half of the render resolution
        glBindFramebuffer(GL_FRAMEBUFFER, bloomFboA);
        glViewport(0, 0, bloomW, bloomH);
        glDisable(GL_DEPTH_TEST);
        brightShader.bind();
        glActiveTexture(GL_TEXTURE0); glBindTexture(GL_TEXTURE_2D, sceneColor);
        brightShader.set("uScene", 0);
        // Round 5: bloom threshold 1.35 -> 1.6 and amount 0.22 -> 0.16 -
        // only true HDR emitters ride the halo now; the threshold at 1.35
        // wrapped every hot specular into a screen-wide "SO BRIGHT" wash
        brightShader.set("uThreshold", 1.6f);
        glBindVertexArray(fsVao);
        glDrawArrays(GL_TRIANGLES, 0, 3);
        // blur H+V twice
        blurShader.bind();
        for (int i = 0; i < 2; i++) {
            glBindFramebuffer(GL_FRAMEBUFFER, bloomFboB);
            glActiveTexture(GL_TEXTURE0); glBindTexture(GL_TEXTURE_2D, bloomTexA);
            blurShader.set("uTex", 0);
            blurShader.set("uDir", 1.0f / bloomW, 0.0f);
            glDrawArrays(GL_TRIANGLES, 0, 3);
            glBindFramebuffer(GL_FRAMEBUFFER, bloomFboA);
            glActiveTexture(GL_TEXTURE0); glBindTexture(GL_TEXTURE_2D, bloomTexB);
            blurShader.set("uTex", 0);
            blurShader.set("uDir", 0.0f, 1.0f / bloomH);
            glDrawArrays(GL_TRIANGLES, 0, 3);
        }
    }

    private void drawSelection(Raycast.Hit hit) {
        float e = 0.003f;
        float x1 = hit.x() - e, y1 = hit.y() - e, z1 = hit.z() - e;
        float x2 = hit.x() + 1 + e, y2 = hit.y() + 1 + e, z2 = hit.z() + 1 + e;
        float[][] edges = {
                {x1, y1, z1, x2, y1, z1}, {x2, y1, z1, x2, y1, z2}, {x2, y1, z2, x1, y1, z2}, {x1, y1, z2, x1, y1, z1},
                {x1, y2, z1, x2, y2, z1}, {x2, y2, z1, x2, y2, z2}, {x2, y2, z2, x1, y2, z2}, {x1, y2, z2, x1, y2, z1},
                {x1, y1, z1, x1, y2, z1}, {x2, y1, z1, x2, y2, z1}, {x2, y1, z2, x2, y2, z2}, {x1, y1, z2, x1, y2, z2}};
        FloatBuffer fb = ByteBuffer.allocateDirect(edges.length * 2 * VertexFormat.LINE_FLOATS * 4).order(ByteOrder.nativeOrder()).asFloatBuffer();
        for (float[] ed : edges) {
            fb.put(ed[0]).put(ed[1]).put(ed[2]).put(0f).put(0f).put(0f).put(1f);
            fb.put(ed[3]).put(ed[4]).put(ed[5]).put(0f).put(0f).put(0f).put(1f);
        }
        fb.flip();
        lineShader.bind();
        lineShader.set("uVP", vp);
        int vao = selVao(), vbo = selVbo();
        glBindVertexArray(vao);
        glBindBuffer(GL_ARRAY_BUFFER, vbo);
        glBufferData(GL_ARRAY_BUFFER, fb, GL_STREAM_DRAW);
        glEnable(GL_BLEND);
        glBlendFunc(GL_SRC_ALPHA, GL_ONE_MINUS_SRC_ALPHA);
        // core/forward-compat profiles only allow width 1.0 (anything else raises
        // GL_INVALID_VALUE every frame); the outline stays visible via alpha
        glDrawArrays(GL_LINES, 0, edges.length * 2);
        glDisable(GL_BLEND);
        glBindBuffer(GL_ARRAY_BUFFER, 0);
        glBindVertexArray(0);
    }

    private int selVao, selVbo;

    /** Staged crack overlay over the block being mined (drives the "breaking
     *  animation": the block visibly cracks stage by stage as you hold LMB). */
    private void drawBreakOverlay(Player player) {
        if (!player.breaking || player.breakProgress <= 0.0) return;
        int stage = (int) Math.clamp(player.breakProgress * bf.game.BlockRegistry.CRACK_STAGES,
                0, bf.game.BlockRegistry.CRACK_STAGES - 1);
        if (crackVao[stage] == 0) return;
        chunkShader.set("uOffset", player.breakX, player.breakY, player.breakZ);
        glDisable(GL_CULL_FACE);
        glEnable(GL_BLEND);
        glBlendFunc(GL_SRC_ALPHA, GL_ONE_MINUS_SRC_ALPHA);
        glDepthMask(false);
        glBindVertexArray(crackVao[stage]);
        glBindBuffer(GL_ELEMENT_ARRAY_BUFFER, crackIbo[stage]);
        glDrawElements(GL_TRIANGLES, crackIndexCount, GL_UNSIGNED_INT, 0);
        glBindVertexArray(0);
        glDepthMask(true);
        glDisable(GL_BLEND);
        if (cullEnabled) glEnable(GL_CULL_FACE);
        chunkShader.set("uOffset", 0f, 0f, 0f);
    }
    private int selVao() {
        if (selVao == 0) {
            selVao = glGenVertexArrays();
            selVbo = glGenBuffers();
            glBindVertexArray(selVao);
            glBindBuffer(GL_ARRAY_BUFFER, selVbo);
            VertexFormat.applyLineLayout();
            glBindBuffer(GL_ARRAY_BUFFER, 0);
            glBindVertexArray(0);
        }
        return selVao;
    }
    private int selVbo() { selVao(); return selVbo; }

    // ------------------------------------------------------------------ FBOs

    private void resize(int w, int h) {
        if (w == fboW && h == fboH) return;
        fboW = w; fboH = h;
        // internal render scale (FSR1 EASU upscales back to native below);
        // software renderers are pinned to 50% for playability
        int scalePct = effectiveScale();
        sceneW = Math.max(1, Math.round(w * scalePct / 100.0f));
        sceneH = Math.max(1, Math.round(h * scalePct / 100.0f));
        int rtDiv = softwareGL ? 4 : 2;
        rtW = Math.max(1, sceneW / rtDiv);
        rtH = Math.max(1, sceneH / rtDiv);
        bloomW = Math.max(1, sceneW / 2);
        bloomH = Math.max(1, sceneH / 2);
        if (sceneFbo == 0) {
            sceneFbo = glGenFramebuffers();
            gbufferFbo = glGenFramebuffers();
            prevDepthFbo = glGenFramebuffers();
            rtFboA = glGenFramebuffers(); rtFboB = glGenFramebuffers();
            bloomFboA = glGenFramebuffers(); bloomFboB = glGenFramebuffers();
            copyFbo = glGenFramebuffers();
            upFbo = glGenFramebuffers();
            postFbo = glGenFramebuffers();
        }
        for (int tex : new int[]{sceneColor, sceneDepth, sceneNormal, prevDepthTex, copyColor, copyDepth,
                rtTexA, rtTexB, denoiseTexA, denoiseTexB, bloomTexA, bloomTexB, upColor, postColor})
            if (tex != 0) glDeleteTextures(tex);

        sceneColor = newTex(sceneW, sceneH, GL_RGBA16F, GL_RGBA, GL_HALF_FLOAT, GL_LINEAR);
        sceneDepth = newTexDepth(sceneW, sceneH);
        sceneNormal = newTex(sceneW, sceneH, GL_RGB16F, GL_RGB, GL_HALF_FLOAT, GL_NEAREST);
        prevDepthTex = newTexDepth(sceneW, sceneH);
        copyColor = newTex(sceneW, sceneH, GL_RGBA16F, GL_RGBA, GL_HALF_FLOAT, GL_LINEAR);
        copyDepth = newTexDepth(sceneW, sceneH);
        rtTexA = newTex(rtW, rtH, GL_RGBA16F, GL_RGBA, GL_HALF_FLOAT, GL_LINEAR);
        rtTexB = newTex(rtW, rtH, GL_RGBA16F, GL_RGBA, GL_HALF_FLOAT, GL_LINEAR);
        denoiseTexA = newTex(rtW, rtH, GL_RGBA16F, GL_RGBA, GL_HALF_FLOAT, GL_LINEAR);
        denoiseTexB = newTex(rtW, rtH, GL_RGBA16F, GL_RGBA, GL_HALF_FLOAT, GL_LINEAR);
        bloomTexA = newTex(bloomW, bloomH, GL_RGBA16F, GL_RGBA, GL_HALF_FLOAT, GL_LINEAR);
        bloomTexB = newTex(bloomW, bloomH, GL_RGBA16F, GL_RGBA, GL_HALF_FLOAT, GL_LINEAR);
        upColor = newTex(fboW, fboH, GL_RGBA16F, GL_RGBA, GL_HALF_FLOAT, GL_LINEAR);
        postColor = newTex(fboW, fboH, GL_RGBA8, GL_RGBA, GL_UNSIGNED_BYTE, GL_LINEAR);

        glBindFramebuffer(GL_FRAMEBUFFER, sceneFbo);
        glFramebufferTexture2D(GL_FRAMEBUFFER, GL_COLOR_ATTACHMENT0, GL_TEXTURE_2D, sceneColor, 0);
        glFramebufferTexture2D(GL_FRAMEBUFFER, GL_DEPTH_ATTACHMENT, GL_TEXTURE_2D, sceneDepth, 0);
        // g-buffer shares the scene depth: prepass writes it, rt.comp reads it,
        // the scene pass re-draws against it with depthFunc GL_EQUAL
        glBindFramebuffer(GL_FRAMEBUFFER, gbufferFbo);
        glFramebufferTexture2D(GL_FRAMEBUFFER, GL_COLOR_ATTACHMENT0, GL_TEXTURE_2D, sceneNormal, 0);
        glFramebufferTexture2D(GL_FRAMEBUFFER, GL_DEPTH_ATTACHMENT, GL_TEXTURE_2D, sceneDepth, 0);
        glBindFramebuffer(GL_FRAMEBUFFER, prevDepthFbo);
        glFramebufferTexture2D(GL_FRAMEBUFFER, GL_DEPTH_ATTACHMENT, GL_TEXTURE_2D, prevDepthTex, 0);
        glBindFramebuffer(GL_FRAMEBUFFER, copyFbo);
        glFramebufferTexture2D(GL_FRAMEBUFFER, GL_COLOR_ATTACHMENT0, GL_TEXTURE_2D, copyColor, 0);
        glFramebufferTexture2D(GL_FRAMEBUFFER, GL_DEPTH_ATTACHMENT, GL_TEXTURE_2D, copyDepth, 0);
        glBindFramebuffer(GL_FRAMEBUFFER, rtFboA);
        glFramebufferTexture2D(GL_FRAMEBUFFER, GL_COLOR_ATTACHMENT0, GL_TEXTURE_2D, rtTexA, 0);
        glBindFramebuffer(GL_FRAMEBUFFER, rtFboB);
        glFramebufferTexture2D(GL_FRAMEBUFFER, GL_COLOR_ATTACHMENT0, GL_TEXTURE_2D, rtTexB, 0);
        glBindFramebuffer(GL_FRAMEBUFFER, bloomFboA);
        glFramebufferTexture2D(GL_FRAMEBUFFER, GL_COLOR_ATTACHMENT0, GL_TEXTURE_2D, bloomTexA, 0);
        glBindFramebuffer(GL_FRAMEBUFFER, bloomFboB);
        glFramebufferTexture2D(GL_FRAMEBUFFER, GL_COLOR_ATTACHMENT0, GL_TEXTURE_2D, bloomTexB, 0);
        glBindFramebuffer(GL_FRAMEBUFFER, upFbo);
        glFramebufferTexture2D(GL_FRAMEBUFFER, GL_COLOR_ATTACHMENT0, GL_TEXTURE_2D, upColor, 0);
        glBindFramebuffer(GL_FRAMEBUFFER, postFbo);
        glFramebufferTexture2D(GL_FRAMEBUFFER, GL_COLOR_ATTACHMENT0, GL_TEXTURE_2D, postColor, 0);
        // clear RT history + prev depth (depth clear default is 1.0 = open sky)
        for (int f : new int[]{rtFboA, rtFboB}) {
            glBindFramebuffer(GL_FRAMEBUFFER, f);
            glClearColor(0, 0, 0, 0);
            glClear(GL_COLOR_BUFFER_BIT);
        }
        glBindFramebuffer(GL_FRAMEBUFFER, prevDepthFbo);
        glClear(GL_DEPTH_BUFFER_BIT);
        glBindFramebuffer(GL_FRAMEBUFFER, 0);
        // post VAO reuses fsVao
        postVao = fsVao;
    }

    private int newTex(int w, int h, int internal, int format, int type, int filter) {
        int t = glGenTextures();
        glBindTexture(GL_TEXTURE_2D, t);
        glTexImage2D(GL_TEXTURE_2D, 0, internal, w, h, 0, format, type, (ByteBuffer) null);
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, filter);
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, filter);
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_S, GL_CLAMP_TO_EDGE);
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_T, GL_CLAMP_TO_EDGE);
        return t;
    }

    private int newTexDepth(int w, int h) {
        int t = glGenTextures();
        glBindTexture(GL_TEXTURE_2D, t);
        glTexImage2D(GL_TEXTURE_2D, 0, GL_DEPTH_COMPONENT24, w, h, 0, GL_DEPTH_COMPONENT, GL_FLOAT, (ByteBuffer) null);
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, GL_NEAREST);
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, GL_NEAREST);
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_S, GL_CLAMP_TO_EDGE);
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_T, GL_CLAMP_TO_EDGE);
        return t;
    }

    public int sceneWidth() { return fboW; }
    public int sceneHeight() { return fboH; }
    public int sceneColorTex() { return sceneColor; }
    public int chunksDrawn() { return drawChunkCount; }

    /** Current view-projection (for mob rendering after the scene pass). */
    public Matrix4f lastVp() { return vp; }

    /** Debug: dump the scene color FBO to a PNG (called from Main screenshot). */
    public void dumpScene(String path) {
        glBindFramebuffer(GL_FRAMEBUFFER, sceneFbo);
        ByteBuffer buf = ByteBuffer.allocateDirect(sceneW * sceneH * 4).order(ByteOrder.nativeOrder());
        glReadPixels(0, 0, sceneW, sceneH, GL_RGBA, GL_UNSIGNED_BYTE, buf);
        glBindFramebuffer(GL_FRAMEBUFFER, 0);
        try {
            java.awt.image.BufferedImage img = new java.awt.image.BufferedImage(sceneW, sceneH, java.awt.image.BufferedImage.TYPE_INT_RGB);
            for (int y = 0; y < sceneH; y++) {
                for (int x = 0; x < sceneW; x++) {
                    int i = ((sceneH - 1 - y) * sceneW + x) * 4;
                    int ri = buf.get(i) & 255, gi = buf.get(i + 1) & 255, bi = buf.get(i + 2) & 255;
                    img.setRGB(x, y, (ri << 16) | (gi << 8) | bi);
                }
            }
            javax.imageio.ImageIO.write(img, "png", new java.io.File(path));
        } catch (Exception e) { System.err.println("dumpScene failed: " + e); }
    }

    public void shutdown() {
        for (Mesh m : meshes.values()) deleteMeshParts(m);
        meshes.clear();
        ubo.shutdown();
    }
}
