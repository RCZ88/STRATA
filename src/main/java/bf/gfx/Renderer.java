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
import org.lwjgl.opengl.GL;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;
import java.nio.IntBuffer;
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
    public boolean softwareGL = false;   // llvmpipe/softpipe: degrade RT pipeline
    /** Phase 3A: structural stress visor (0 = normal, 2 = stress heatmap). */
    public int visorLensMode = 0;
    /** Phase 9: POM parallax toggle (Settings presets + /pom). */
    public boolean pom = true;
    /** G1.2 (playtest lockdown): draw the structural stress hairline veins +
     *  strain darkening? OPT-IN with the structural hazard system - Main sets
     *  this false when autoCollapse is off so stamped buildings never wear
     *  the dark "corruption" veins that read as black seepage. */
    public boolean stressVeins = true;

    /** Phase 9 telemetry: GPU pass times (GL_TIME_ELAPSED ring, last-but-one). */
    public double gpuTerrainMs, gpuWaterMs, gpuPostMs, gpuTotalMs;
    /** Phase 9 telemetry: draw-call counter (reset per frame). */
    public int drawCalls;
    /** G2.3: dynamic-mesh draw calls (first-person hand, dropped items,
     *  falling blocks) - the GLBootTest asserts non-zero hand draws. */
    public int dynamicDraws;
    /** Phase 9 telemetry: VRAM via GL_NVX_gpu_memory_info / GL_ATI_meminfo, or -1. */
    public int vramUsedMb = -1, vramTotalMb = -1;
    public String gpuName = "";
    /** PART 1: GL vendor + version strings for the perf log header. */
    public String glVendor = "", glVersion = "";

    // ---- Phase 9: zero-allocation frame paths ----
    /** Reused visible-mesh list (cleared + refilled every frame). */
    private final List<Mesh> visibleList = new ArrayList<>(256);
    /** True when at least one frustum-visible chunk carries glass / liquid
     *  geometry this frame (gates the two copyFbo blits). */
    private boolean anyVisibleGlass, anyVisibleLiquid;
    /** Far-to-near comparator reused across frames (no lambda allocation). */
    private static final java.util.Comparator<Mesh> FAR_FIRST = java.util.Comparator.comparingDouble(
            (Mesh m) -> m.sortDist).reversed();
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
        public boolean shadows = true;   // Phase 7: 3-cascade CSM shadow maps
        public int gi = 0;               // 0 off, 1 low (1 ray), 2 high (2 rays) - voxel RT GI (optional)
        public boolean ssr = true;
        public boolean bloom = true;
        public boolean fog = true;
        public boolean vignette = true;
        public boolean denoise = true;   // A-Trous spatial denoiser on the RT output
        public boolean sharpen = true;   // linear-HDR contrast-adaptive sharpening
        public boolean taa = true;       // Phase 7: temporal anti-aliasing
        public boolean eyeAdapt = true; // Phase 7: GPU luminance-histogram eye adaptation
        public boolean gtao = true;      // Phase 7: ground-truth ambient occlusion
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
            prepassShader, boxPrepassShader, easuShader, rcasShader,
            shadowProg, gtaoProg, gtaoBlurProg, taaProg, histProg, adaptProg;

    // chunk GPU meshes
    private static final class Mesh {
        int vaoO, vboO, iboO, countO;
        int vaoC, vboC, iboC, countC;
        int vaoT, vboT, iboT, countT;
        int vaoL, vboL, iboL, countL;
        float minY = 0, maxY = 255;
        float minX, maxX, minZ, maxZ;
        /** Phase 9: cached distance² to the camera (water sort key, no lambda). */
        double sortDist;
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
    private int sharpFbo, sharpColor;                 // Phase 7: linear-HDR RCAS target (native res)
    private int postVao;
    private int fboW, fboH;
    // resolution the scene pass actually renders at (window * render scale)
    private int sceneW, sceneH;
    private int rtW, rtH;
    private int bloomW, bloomH;
    private int gtaoW, gtaoH;                        // Phase 7: GTAO resolution
    private boolean useRtA = false; // rtTexA = newest

    // ---- Phase 7: lighting overhaul resources ----
    /** Socket-anchored dynamic light list (floodlights, braziers, machine glow). */
    public final DynamicLights dynamicLights = new DynamicLights();

    /** Phase 9: live dynamic-light count for the F3 overlay. */
    public int dynamicLightsCount() { return dynamicLights.count; }
    private final TimeOfDayPresets.Sample todSample = new TimeOfDayPresets.Sample();
    private final Vector3f groundBounce = new Vector3f(0.24f, 0.21f, 0.17f);
    private final CascadeShadowSystem csm = new CascadeShadowSystem();
    private static final int CSM_CASCADES = 3;
    private int shadowFbo, shadowTexArray, shadowSize;
    private final Matrix4f[] csmMatrices = {new Matrix4f(), new Matrix4f(), new Matrix4f()};
    private final float[] csmTexelWorld = new float[CSM_CASCADES];
    // GTAO (half res, quarter on software renderers)
    private int aoRawTex, aoTempTex, aoBlurTex;
    // TAA ping-pong + opaque depth snapshot for the resolve
    private final int[] taaFbo = new int[2];
    private final int[] taaColor = new int[2];
    private int taaIndex = 0;
    private int taaDepthFbo, taaDepthTex;
    private boolean taaHistoryValid = false;
    private long frameIndex = 0;
    private final Matrix4f prevUnjitteredVP = new Matrix4f();
    private final Matrix4f curUnjitteredVP = new Matrix4f();
    private final Matrix4f jitterProj = new Matrix4f();
    private final Matrix4f invProjJitter = new Matrix4f();
    // GPU eye adaptation: 64-bin histogram SSBO + persistent 1x1 exposure
    private int histSSBO;
    private int expoSSBO;
    private int exposureTex;
    /** Telemetry mirror of the live eye-adaptation exposure. */
    public float eyeExposure = 1.0f;
    // per-frame dynamic meshes built once, drawn 3x (CSM + prepass + scene)
    private int machineVao, machineVbo, machineVerts;
    private int entityVao, entityVbo, entityVerts;
    private FloatBuffer machineAccumBuf;

    private static float halton(int index, int base) {
        float f = 1f, r = 0f;
        while (index > 0) {
            f /= base;
            r += f * (index % base);
            index /= base;
        }
        return r;
    }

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
    private final Matrix4f particleVp = new Matrix4f();   // Phase 9: reused particle projection
    /** Phase 9: dedicated 68-degree VIEWMODEL projection (the hand pass); when
     *  set, drawDynamicChunkMesh uses this instead of the world VP so the
     *  viewmodel never distorts with the gameplay FOV. */
    private final Matrix4f handVp = new Matrix4f();
    private boolean handVpActive;
    private final Matrix4f invVp = new Matrix4f();
    private final Matrix4f prevVp = new Matrix4f();
    private final float[][] frustum = new float[6][4];

    public Renderer() {
        particles = new Particles(atlas);
    }

    // ------------------------------------------------------------------ init

    /** PHASE 1.2: boot-progress-aware init - the old no-arg path. */
    public void init() { init(null); }

    /**
     * PHASE 1.2: staged init. Every heavy stage reports through
     * {@code progress} (the BootOverlay draws a live frame per step), so the
     * window is never a stale "still compiling" plate - the indicator
     * advances monotonically and is closed by the caller's finish().
     */
    public void init(BootProgress progress) {
        step(progress, "BLOCK ATLAS BAKE", 24);
        atlas.bake(bf.game.BlockRegistry.get());
        atlas.upload();

        chunkShader = new Shader("chunk"); step(progress, "SHADERS 1/20 - CHUNK", 24);
        waterShader = new Shader("water"); step(progress, "SHADERS 2/20 - WATER", 24);
        skyShader = new Shader("sky"); step(progress, "SHADERS 3/20 - SKY", 24);
        postShader = new Shader("post"); step(progress, "SHADERS 4/20 - POST", 24);
        brightShader = new Shader("bright"); step(progress, "SHADERS 5/20 - BRIGHT", 24);
        blurShader = new Shader("blur"); step(progress, "SHADERS 6/20 - BLUR", 24);
        hudShader = new Shader("hud"); step(progress, "SHADERS 7/20 - HUD", 24);
        particleShader = new Shader("particle"); step(progress, "SHADERS 8/20 - PARTICLE", 24);
        lineShader = new Shader("line"); step(progress, "SHADERS 9/20 - LINE", 24);
        rtShader = new Shader("rt", 'c'); step(progress, "SHADERS 10/20 - RT (COMPUTE)", 24);
        denoiseShader = new Shader("rt_denoise", 'c'); step(progress, "SHADERS 11/20 - DENOISE", 24);
        prepassShader = new Shader("prepass"); step(progress, "SHADERS 12/20 - PREPASS", 24);
        boxPrepassShader = new Shader("boxprepass"); step(progress, "SHADERS 13/20 - BOXPREPASS", 24);
        easuShader = new Shader("easu"); step(progress, "SHADERS 14/20 - EASU", 24);
        rcasShader = new Shader("rcas"); step(progress, "SHADERS 15/20 - RCAS", 24);
        shadowProg = new Shader("shadow"); step(progress, "SHADERS 16/20 - SHADOW", 24);
        gtaoProg = new Shader("gtao", 'c'); step(progress, "SHADERS 17/20 - GTAO", 24);
        gtaoBlurProg = new Shader("gtao_blur", 'c'); step(progress, "SHADERS 18/20 - GTAO BLUR", 24);
        taaProg = new Shader("taa"); step(progress, "SHADERS 19/20 - TAA", 24);
        histProg = new Shader("eye_histogram", 'c'); step(progress, "SHADERS 20/20 - HISTOGRAM", 24);
        adaptProg = new Shader("eye_adapt", 'c'); step(progress, "EYE ADAPTATION", 24);

        step(progress, "FULLSCREEN QUAD + REGION TEXTURES", 24);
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
        // Phase 7 CRITICAL FIX: integer textures (GL_RG8UI) CANNOT be filtered -
        // GL_LINEAR made the texture incomplete. GL_RG8 normalizes the raw
        // 0..15 light bytes to [0, 15/255] and trilinear filtering gives the RT
        // tracer smooth light lookups (shaders scale by 17.0 = 255/15).
        glTexImage3D(GL_TEXTURE_3D, 0, GL_RG8, REGION_XZ, REGION_Y, REGION_XZ, 0, GL_RG, GL_UNSIGNED_BYTE, (ByteBuffer) null);
        glTexParameteri(GL_TEXTURE_3D, GL_TEXTURE_MIN_FILTER, GL_LINEAR);
        glTexParameteri(GL_TEXTURE_3D, GL_TEXTURE_MAG_FILTER, GL_LINEAR);
        glTexParameteri(GL_TEXTURE_3D, GL_TEXTURE_WRAP_S, GL_CLAMP_TO_EDGE);
        glTexParameteri(GL_TEXTURE_3D, GL_TEXTURE_WRAP_T, GL_CLAMP_TO_EDGE);
        glTexParameteri(GL_TEXTURE_3D, GL_TEXTURE_WRAP_R, GL_CLAMP_TO_EDGE);
        colTex = glGenTextures();
        glBindTexture(GL_TEXTURE_3D, colTex);
        glTexImage3D(GL_TEXTURE_3D, 0, GL_RGBA8, REGION_XZ, REGION_Y, REGION_XZ, 0, GL_RGBA, GL_UNSIGNED_BYTE, (ByteBuffer) null);
        glTexParameteri(GL_TEXTURE_3D, GL_TEXTURE_MIN_FILTER, GL_NEAREST);
        glTexParameteri(GL_TEXTURE_3D, GL_TEXTURE_MAG_FILTER, GL_NEAREST);
        glBindTexture(GL_TEXTURE_3D, 0);

        step(progress, "CRACK MESHES + PARTICLES", 24);
        buildCrackMeshes();
        particles.init();
        step(progress, "PHASE 7 GPU RESOURCES (CSM/GTAO/TAA)", 24);
        initPhase7();
        step(progress, "GPU TELEMETRY QUERIES", 24);

        // ---- Phase 9: performance telemetry ----
        // GPU name + VRAM via GL_NVX_gpu_memory_info (NVIDIA) / GL_ATI_meminfo
        // (AMD); gracefully "N/A" when the driver exposes neither (llvmpipe).
        // NOTE: capabilities flags only - glGetString(GL_EXTENSIONS) raises
        // GL_INVALID_ENUM in a core-profile context.
        String glr = glGetString(GL_RENDERER);
        gpuName = glr == null ? "?" : glr;
        String glv = glGetString(GL_VENDOR);
        glVendor = glv == null ? "?" : glv;
        String glvv = glGetString(GL_VERSION);
        glVersion = glvv == null ? "?" : glvv;
        try {
            org.lwjgl.opengl.GLCapabilities caps = GL.getCapabilities();
            if (caps.GL_NVX_gpu_memory_info) {
                IntBuffer nv = ByteBuffer.allocateDirect(16).order(ByteOrder.nativeOrder()).asIntBuffer();
                glGetIntegerv(GL_GPU_MEMORY_INFO_DEDICATED_VRAM_NVX, nv);
                vramTotalMb = nv.get(0) >> 20;
                nv.clear();
                glGetIntegerv(GL_GPU_MEMORY_INFO_CURRENT_AVAILABLE_VRAM_NVX, nv);
                vramUsedMb = Math.max(0, vramTotalMb - (nv.get(0) >> 20));
            } else if (caps.GL_ATI_meminfo) {
                // driver reports free-only VRAM; approximate used from the free pool
                IntBuffer ati = ByteBuffer.allocateDirect(16).order(ByteOrder.nativeOrder()).asIntBuffer();
                glGetIntegerv(GL_TEXTURE_FREE_MEMORY_ATI, ati);
                vramUsedMb = -1; vramTotalMb = -1;   // shown as N/A in the overlay
            }
        } catch (Exception ignored) { }
        // GL_TIME_ELAPSED query ring: 3 double-buffered queries per tracked pass
        // (terrain / water / post); results are read one frame late (non-blocking).
        gpuQueries = new int[12];
        glGenQueries(gpuQueries);
    }

    /** PHASE 1.2: null-safe boot-progress reporter. */
    private static void step(BootProgress p, String label, int total) {
        if (p != null) p.bootStep(label, total);
    }

    /** Phase 9: GL_GPU_MEMORY_INFO query constants (keep local - LWJGL's GL45C
     *  core profile does not expose vendor extensions). */
    private static final int GL_GPU_MEMORY_INFO_DEDICATED_VRAM_NVX = 0x9047;
    private static final int GL_GPU_MEMORY_INFO_CURRENT_AVAILABLE_VRAM_NVX = 0x9049;
    private static final int GL_TEXTURE_FREE_MEMORY_ATI = 0x3FC0;
    private int[] gpuQueries;
    private int gpuQueryRing;
    /** True once a ring slot has been begun+ended at least once (reading a
     *  never-begun query object raises GL_INVALID_OPERATION on some drivers). */
    private final boolean[] gpuQStarted = new boolean[12];
    /** Cached query-result buffers (zero per-frame allocation). */
    private final IntBuffer gpuQReady = ByteBuffer.allocateDirect(4).order(ByteOrder.nativeOrder()).asIntBuffer();
    private final IntBuffer gpuQValue = ByteBuffer.allocateDirect(4).order(ByteOrder.nativeOrder()).asIntBuffer();

    /** Phase 9: begins the GPU timing of a tracked pass (reads the
     *  last-but-one ring result first - non-blocking). idx 0=terrain 1=water 2=post. */
    private void gpuTimeBegin(int idx) {
        if (gpuQueries == null || gpuQueries.length < 12) return;
        int slot = idx * 3 + gpuQueryRing;
        int prev = idx * 3 + (gpuQueryRing + 2) % 3;
        if (gpuQStarted[prev]) {
            try {
                gpuQReady.clear();
                glGetQueryObjectiv(gpuQueries[prev], GL_QUERY_RESULT_AVAILABLE, gpuQReady);
                if (gpuQReady.get(0) != 0) {
                    gpuQValue.clear();
                    glGetQueryObjectiv(gpuQueries[prev], GL_QUERY_RESULT, gpuQValue);
                    double ms = gpuQValue.get(0) / 1e6;
                    if (idx == 0) gpuTerrainMs = ms;
                    else if (idx == 1) gpuWaterMs = ms;
                    else gpuPostMs = ms;
                }
            } catch (Exception ignored) { }
        }
        gpuQStarted[slot] = true;
        glBeginQuery(GL_TIME_ELAPSED, gpuQueries[slot]);
    }

    private void gpuTimeEnd() {
        glEndQuery(GL_TIME_ELAPSED);
    }

    /** Rotates the query ring at the end of the frame. */
    private void gpuRingNext() {
        gpuQueryRing = (gpuQueryRing + 1) % 3;
    }

    /** Phase 7 boot resources: CSM shadow atlas, GTAO/TAA/eye-adaptation state.
     *  Created ONCE (fixed sizes - the shadow atlas never depends on window size). */
    private void initPhase7() {
        // ---- CSM: 3-layer depth texture array, hardware compare ----
        shadowSize = softwareGL ? 1024 : 2048;
        shadowFbo = glGenFramebuffers();
        shadowTexArray = glGenTextures();
        glBindTexture(GL_TEXTURE_2D_ARRAY, shadowTexArray);
        glTexStorage3D(GL_TEXTURE_2D_ARRAY, 1, GL_DEPTH_COMPONENT24, shadowSize, shadowSize, CSM_CASCADES);
        glTexParameteri(GL_TEXTURE_2D_ARRAY, GL_TEXTURE_MIN_FILTER, GL_LINEAR);
        glTexParameteri(GL_TEXTURE_2D_ARRAY, GL_TEXTURE_MAG_FILTER, GL_LINEAR);
        glTexParameteri(GL_TEXTURE_2D_ARRAY, GL_TEXTURE_COMPARE_MODE, GL_COMPARE_REF_TO_TEXTURE);
        glTexParameteri(GL_TEXTURE_2D_ARRAY, GL_TEXTURE_COMPARE_FUNC, GL_LEQUAL);
        glTexParameteri(GL_TEXTURE_2D_ARRAY, GL_TEXTURE_WRAP_S, GL_CLAMP_TO_BORDER);
        glTexParameteri(GL_TEXTURE_2D_ARRAY, GL_TEXTURE_WRAP_T, GL_CLAMP_TO_BORDER);
        glTexParameterfv(GL_TEXTURE_2D_ARRAY, GL_TEXTURE_BORDER_COLOR, new float[]{1f, 1f, 1f, 1f});
        glBindFramebuffer(GL_FRAMEBUFFER, shadowFbo);
        // attach layer 0 NOW so the FBO is complete from the very first draw
        glFramebufferTextureLayer(GL_FRAMEBUFFER, GL_DEPTH_ATTACHMENT, shadowTexArray, 0, 0);
        glDrawBuffer(GL_NONE);
        glReadBuffer(GL_NONE);
        glBindFramebuffer(GL_FRAMEBUFFER, 0);

        // ---- eye adaptation: histogram SSBO + exposure mirror SSBO ----
        expoSSBO = glGenBuffers();
        glBindBuffer(GL_SHADER_STORAGE_BUFFER, expoSSBO);
        glBufferData(GL_SHADER_STORAGE_BUFFER, (long) 4, GL_DYNAMIC_COPY);
        ByteBuffer expoZero = ByteBuffer.allocateDirect(4).order(ByteOrder.nativeOrder());
        glBufferSubData(GL_SHADER_STORAGE_BUFFER, 0, expoZero);
        glBindBuffer(GL_SHADER_STORAGE_BUFFER, 0);
        histSSBO = glGenBuffers();
        glBindBuffer(GL_SHADER_STORAGE_BUFFER, histSSBO);
        glBufferData(GL_SHADER_STORAGE_BUFFER, (long) (64 * 4), GL_DYNAMIC_COPY);
        // zero-initialize the histogram bins
        ByteBuffer zero = ByteBuffer.allocateDirect(64 * 4).order(ByteOrder.nativeOrder());
        glBufferSubData(GL_SHADER_STORAGE_BUFFER, 0, zero);
        glBindBuffer(GL_SHADER_STORAGE_BUFFER, 0);
        // exposure starts at 1.0 (R32F: llvmpipe-safe image format)
        exposureTex = glGenTextures();
        glBindTexture(GL_TEXTURE_2D, exposureTex);
        ByteBuffer one = ByteBuffer.allocateDirect(4).order(ByteOrder.nativeOrder());
        one.putFloat(1.0f).flip();
        glTexImage2D(GL_TEXTURE_2D, 0, GL_R32F, 1, 1, 0, GL_RED, GL_FLOAT, one);
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, GL_NEAREST);
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, GL_NEAREST);
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_S, GL_CLAMP_TO_EDGE);
        glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_WRAP_T, GL_CLAMP_TO_EDGE);
        glBindTexture(GL_TEXTURE_2D, 0);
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
            IntBuffer ib = ByteBuffer.allocateDirect(36 * 4).order(ByteOrder.nativeOrder()).asIntBuffer();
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

    /** PART 1: scans the chunk for renderType-3 cells (the kit family + every
     *  Design Bridge blockmodel block: coolant_pipe, grid_lamp, mirror_panel,
     *  mag_rail_plate, ...). Runs only on remesh (piggybacks on the existing
     *  dirty upload path - zero extra per-frame cost) and replaces the
     *  previous cached list, so edits refresh it automatically. Cells carry
     *  the per-cell ORIENTATION bits (yaw quarter) for the rotatable thin
     *  blocks (mirror_panel_upright). */
    private void collectKitCells(Chunk c) {
        List<int[]> cells = null;
        byte[] blocks = c.blocks;
        int bx = c.cx * 16, bz = c.cz * 16;
        for (int i = 0, n = blocks.length; i < n; i++) {
            int id = blocks[i] & 0xFF;
            if (id == 0) continue;
            // Stage A: the orbital loot pod rides the kit path too (cell-anchored
            // prop, NOT a grid machine - it renders through appendKit)
            if ((id < Blocks.RUBBLE_SKIRT || id > Blocks.EMBEDDED_FRAGMENT) && id != Blocks.ORBITAL_LOOT_POD) {
                // PART 1: the generic renderType-3 rule (every Design Bridge
                // blockmodel block)
                bf.game.BlockRegistry.Def def = bf.game.BlockRegistry.get().def(id);
                if (def == null || def.renderType != 3) continue;
            }
            int lx = i & 15, lz = (i >> 4) & 15, y = i >> 8;
            if (cells == null) cells = new ArrayList<>();
            int orient = (c.getShape(lx, y, lz) >> 6) & 0x3F;   // yaw quarter + flags
            cells.add(new int[]{bx + lx, y, bz + lz, id, orient});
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
        c.stage = Chunk.Stage.MESHED;
        // (moved from the deleted sync uploadChunk) keep the Phase 6 ruin-kit
        // cell collection alive on the one surviving upload path
        collectKitCells(c);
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
        IntBuffer ib = ByteBuffer.allocateDirect(b.in * 4).order(ByteOrder.nativeOrder()).asIntBuffer();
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
    /** PHASE 1.2: amortized region rebuild backlog (chunk keys still to copy). */
    private final java.util.ArrayDeque<Long> rebuildBacklog = new java.util.ArrayDeque<>();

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
        // PHASE 1.2 (fracture/edits freeze fix): the region copy is AMORTIZED -
        // the old path recopied up to 81 chunks + uploaded 12.6 MB of 3D
        // textures in ONE frame when the player crossed a chunk boundary (and
        // block edits never refreshed the region at all - world.voxelDirty was
        // write-only dead state). Now: <=16 chunks copied per frame + a single
        // batched upload, and edited chunks stream in through the same pipe.
        int copies = 16;
        boolean touched = false;
        while (copies-- > 0 && !rebuildBacklog.isEmpty()) {
            Long k = rebuildBacklog.poll();
            Chunk c = w.map.get(k);
            if (c != null) { copyChunkInto(c); regionAll.add(k); touched = true; }
        }
        // live block edits: the (previously dead) world.voxelDirty set feeds
        // the RT region so GI/voxel lighting follows edits (bounded per frame)
        if (!w.voxelDirty.isEmpty()) {
            java.util.Iterator<Long> it = w.voxelDirty.iterator();
            while (copies-- > 0 && it.hasNext()) {
                Long k = it.next();
                it.remove();
                if (rebuildBacklog.contains(k)) continue;
                Chunk c = w.map.get(k);
                if (c != null && regionContains(c.cx, c.cz)) { copyChunkInto(c); touched = true; }
            }
        }
        if (touched) { uploadVox(); regionTouched = true; }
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

    /** True when the chunk intersects the live RT region box. */
    private boolean regionContains(int cx, int cz) {
        return !(cx * 16 + 16 <= regionMinX || cx * 16 >= regionMinX + REGION_XZ
                || cz * 16 + 16 <= regionMinZ || cz * 16 >= regionMinZ + REGION_XZ);
    }

    public void markRegionDirty(long chunkKey) { regionDirty.add(chunkKey); }

    private void rebuildRegion(World w) {
        // PHASE 1.2: amortized - enqueue every in-range chunk, then copy
        // <=16/frame from updateRegion (the 12.6 MB upload no longer lands in
        // a single frame when the player crosses a chunk boundary).
        rebuildBacklog.clear();
        int bx = regionMinX, bz = regionMinZ;
        int cx0 = Math.floorDiv(bx, 16), cz0 = Math.floorDiv(bz, 16);
        for (int cz = cz0; cz < cz0 + REGION_XZ / 16 + 1; cz++)
            for (int cx = cx0; cx < cx0 + REGION_XZ / 16 + 1; cx++) {
                Chunk c = w.chunk(cx, cz);
                if (c == null) continue;
                rebuildBacklog.add(Chunk.key(cx, cz));
            }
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

    /** Stage C2: GLOOM ambient clarity - 0 = clean air, 1 = full gloom. Set
     *  per frame by Main from the player's sector state (unreclaimed deep
     *  strata haze; reclaiming a sector raises the clarity). Applied only to
     *  the fog color + density here, so the AgX day/night luminance bands and
     *  every bounded-energy PBR contract stay untouched. */
    public float gloom;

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

        // ---- Phase 7: authored 8-keyframe time-of-day table ----
        // (replaces the ad-hoc lerp: physically calibrated sun/sky/ground/fog
        //  values + eye-adaptation clamps per keyframe; smoothstep-blended)
        TimeOfDayPresets.sample(timeOfDay, todSample);
        sunColor.set(todSample.sunColor);
        skyAmbient.set(todSample.skyAmbient);
        groundBounce.set(todSample.groundBounce);
        fogColor.set(todSample.fogColor);
        if (!rtx.fog) fogColor.set(skyAmbient);
        if (under && underType == 1) {
            fogColor.set(0.035f, 0.13f, 0.18f);
        } else if (under && underType == 2) {
            fogColor.set(0.42f, 0.1f, 0.02f);
        }
        // Stage C2: the gloom haze - unreclaimed strata read as a cold
        // low-contrast murk (dark blue-grey tint + raised fog density);
        // reclaimed sectors keep the clean authored TOD air.
        if (gloom > 0.001f && !under) {
            fogColor.x += (0.048f - fogColor.x) * 0.72f * gloom;
            fogColor.y += (0.062f - fogColor.y) * 0.72f * gloom;
            fogColor.z += (0.075f - fogColor.z) * 0.72f * gloom;
            skyAmbient.mul(1f - 0.28f * gloom);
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

    /** Phase 4 eye-adaptation multiplier (night 1.75x -> noon 1.0x).
     *  Phase 7: RETIRED - the GPU eye-adaptation system with authored
     *  TimeOfDayPresets clamps supersedes the CPU curve (kept only as a
     *  compatibility field; nothing reads it). */
    @Deprecated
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

    private static final boolean GLPROBE = Boolean.getBoolean("strata.glprobe");
    private static final boolean TRACE = Boolean.getBoolean("strata.trace");
    private static void trace(String t) { if (TRACE) System.err.println("[trace] " + t); }
    /** Debug probe: first GL error after a pass boundary (opt-in). */
    private void probe(String tag) {
        if (!GLPROBE) return;
        int e = glGetError();
        if (e != 0) System.err.println("[probe] " + tag + " -> GL error 0x" + Integer.toHexString(e));
    }

    public void render(World world, Player player, float alpha, double dayTime,
                       int width, int height, Raycast.Hit hit, int rd, int heldId, boolean hudVisible,
                       MobRenderer mobRenderer, List<Mob> mobs, bf.game.CombatFx fx,
                       List<bf.entity.ItemEntity> itemDrops, HandRenderer handRenderer) {
        frame++;
        trace("F0-render-start");
        profT0 = System.nanoTime();
        boolean under = player.headUnder();
        int underType = player.headInLava() ? 2 : under ? 1 : 0;

        computeSky(dayTime, under, underType);

        double cx = player.px + (player.x - player.px) * alpha;
        double cy = player.py + (player.y - player.py) * alpha + player.eyeH()
                + player.eyeOffsetY;   // Wave 3: smoothed step-up/down camera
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
        // ---- Phase 7: Halton(2,3) sub-pixel jitter (TAA). The prepass AND the
        // scene pass use the SAME jittered VP so the GL_EQUAL depth contract
        // holds exactly; CSM cascades are fitted from the UNJITTERED camera
        // (shadow maps do not care about sub-pixel jitter). ----
        curUnjitteredVP.set(proj).mul(view);
        frameIndex++;
        float jitterX = 0f, jitterY = 0f;
        if (rtx.taa) {
            int hIdx = (int) ((frameIndex % 16) + 1);
            jitterX = (halton(hIdx, 2) - 0.5f) * (2.0f / Math.max(1, sceneW));
            jitterY = (halton(hIdx, 3) - 0.5f) * (2.0f / Math.max(1, sceneH));
        }
        jitterProj.set(proj);
        if (jitterX != 0f) jitterProj.m20(jitterProj.m20() + jitterX);
        if (jitterY != 0f) jitterProj.m21(jitterProj.m21() + jitterY);
        vp.set(jitterProj).mul(view);
        invVp.set(vp).invert();
        invProjJitter.set(jitterProj).invert();
        updateFrustum(vp);
        // camera teleport (or first frames) invalidates the TAA history
        if (Math.abs(cx - lastTaaX) + Math.abs(cy - lastTaaY) + Math.abs(cz - lastTaaZ) > 4.0) taaHistoryValid = false;
        lastTaaX = cx; lastTaaY = cy; lastTaaZ = cz;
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

        // Stage C2: the gloom recession reads as reach - up to ~9x surface
        // fog density at full gloom (visibility collapses in unreclaimed deep
        // strata; reclaimed sectors keep the authored clear air)
        float fogDensity = rtx.fog ? (under ? 0.016f : 2.6e-5f * (1f + 9f * gloom)) : 0.0f;
        curFogDensity = fogDensity;

        // ---- Phase 7: fit the CSM cascades from the UNJITTERED camera ----
        if (rtx.shadows) {
            csm.updateCascades(view, (float) Math.toRadians(fovDeg), (float) width / (float) height, 0.06f,
                    sunDir, shadowSize, csmMatrices, csmTexelWorld);
        }
        // Phase 9: quality settings poll (presets apply instantly + persist)
        Settings.get().poll(this);

        // the voxel upload feeds ONLY the RT compute pass - skip it entirely
        // (4-12 MB of texture traffic per frame) when GI is off. Phase 7: sun
        // shadows moved to CSM, so the region upload rides on /gi only.
        boolean rtOn = rtx.gi > 0;
        if (rtOn) updateRegion(world, player);

        // shared GameplayStateUBO: one upload feeds chunk/box/water/rt.comp/post
        ubo.time = frame * 0.016f;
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

        // ---- Phase 7: per-frame dynamic meshes + socket-anchored lights ----
        // Machines + kit build FIRST (clips advance, poses land in machineAnims),
        // then entity boxmodels (Valkor + Wave-2 mobs) build through the same
        // path, then the floodlight/brazier sockets are read out of the fresh
        // poses to push live lights into the binding-1 UBO.
        trace("A-buildmachines");
        buildMachineMesh(world, machines);
        probe("A-machines-built");
        trace("B-buildentities");
        if (mobRenderer != null && mobs != null && !mobs.isEmpty())
            mobRenderer.buildEntityMeshes(mobs, world, this, alpha);   // Sprint 1: interpolated pose
        probe("B-entities-built");
        probe("C-before-lights");
        collectDynamicLights(world, player);
        // ---- Phase 7 gameplay-lighting coupling: gloom stalkers read the live
        // dynamic light list every frame - stepping into a lit floodlight cone
        // (or bright open sky) arms light_flinch + a retreat.
        if (mobs != null) {
            float dayFactor = (float) Math.clamp((Math.sin(dayTime * Math.PI * 2.0) + 0.18) / 0.36, 0.0, 1.0);
            for (Mob mob : mobs) {
                if (mob instanceof bf.entity.GloomStalker gs && !mob.dead) {
                    float ill = dynamicLights.illuminationAt((float) gs.x, (float) (gs.y + 0.8), (float) gs.z);
                    int sky = world.getSky((int) Math.floor(gs.x), (int) Math.floor(gs.y + 1), (int) Math.floor(gs.z));
                    float skyTerm = (sky / 15f) * dayFactor;
                    float[] strong = dynamicLights.strongestLightAt((float) gs.x, (float) (gs.y + 0.8), (float) gs.z);
                    gs.updateLightExposure(ill + skyTerm, strong[0], strong[1]);
                }
                // Sprint 2A: the GloomLurker reads the same live light list -
                // crossing a lit cone (or bright open sky) flinches it (spec
                // threshold 10 on the illumination level).
                if (mob instanceof bf.entity.GloomLurker gl2 && !mob.dead) {
                    float ill = dynamicLights.illuminationAt((float) gl2.x, (float) (gl2.y + 0.8), (float) gl2.z);
                    int sky = world.getSky((int) Math.floor(gl2.x), (int) Math.floor(gl2.y + 1), (int) Math.floor(gl2.z));
                    float skyLevel = (sky / 15f) * dayFactor * 15f;
                    float[] strong = dynamicLights.strongestLightAt((float) gl2.x, (float) (gl2.y + 0.8), (float) gl2.z);
                    gl2.updateLightExposure(Math.max(ill, skyLevel), strong[0], strong[1]);
                }
            }
        }
        ubo.activePointLights = dynamicLights.count;
        ubo.update();
        ubo.updateLights(dynamicLights);
        probe("D-ubo-done");

        // gather visible chunks ONCE - the prepass, shadow and scene passes walk this list
        // Phase 9: REUSED list + static comparator (zero per-frame allocation);
        // glass/water visibility flags gate the expensive copyFbo blits.
        List<Mesh> visible = visibleList;
        visible.clear();
        anyVisibleGlass = false;
        anyVisibleLiquid = false;
        lastTriCount = 0;
        drawChunkCount = 0;
        drawCalls = 0;
        int meshed = 0, nonEmpty = 0;
        for (Chunk c : world.map.values()) {
            if (c.stage.ordinal() < Chunk.Stage.MESHED.ordinal()) continue;
            meshed++;
            Mesh m = meshes.get(Chunk.key(c.cx, c.cz));
            if (m == null || (m.countO == 0 && m.countC == 0 && m.countT == 0 && m.countL == 0)) continue;
            nonEmpty++;
            if (!chunkVisible(m)) continue;
            visible.add(m);
            if (m.countT != 0) anyVisibleGlass = true;
            if (m.countL != 0) anyVisibleLiquid = true;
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

        trace("C-vislist");
        // ============ (0.5) CSM SHADOW PASS (3 cascades, texel-snapped) ============
        // Terrain + machines + entity boxmodels + mob limbs + cutout foliage all
        // render into the depth atlas. Opaque draws carry no alpha test; the
        // foliage pass tests the atlas alpha so leaf shadows follow the canopy.
        if (rtx.shadows) {
            glBindFramebuffer(GL_FRAMEBUFFER, shadowFbo);
            glViewport(0, 0, shadowSize, shadowSize);
            glEnable(GL_DEPTH_TEST);           // the pass WRITES depth (no color)
            glDepthFunc(GL_LEQUAL);
            glColorMask(false, false, false, false);
            glDepthMask(true);
            glDepthFunc(GL_LEQUAL);
            glEnable(GL_DEPTH_CLAMP);           // tall cliffs behind the light near plane still cast
            glEnable(GL_POLYGON_OFFSET_FILL);
            glPolygonOffset(1.5f, 2.0f);
            glDisable(GL_CULL_FACE);
            shadowProg.bind();
            glActiveTexture(GL_TEXTURE0);
            glBindTexture(GL_TEXTURE_2D_ARRAY, atlas.albedoTexture());
            shadowProg.set("uAtlas", 0);
            shadowProg.set("uOffset", 0f, 0f, 0f);
            shadowProg.set("uAlphaTest", 0);
            for (int c = 0; c < CSM_CASCADES; c++) {
                glFramebufferTextureLayer(GL_FRAMEBUFFER, GL_DEPTH_ATTACHMENT, shadowTexArray, 0, c);
                glClear(GL_DEPTH_BUFFER_BIT);
                probe("csm-c" + c + "-clear");
                shadowProg.set("uLightVP", csmMatrices[c]);
                probe("csm-c" + c + "-uniform");
                int drawn = 0;
                for (Mesh m : visible) {
                    if (m.countO != 0) {
                        glBindVertexArray(m.vaoO);
                        glBindBuffer(GL_ELEMENT_ARRAY_BUFFER, m.iboO);
                        glDrawElements(GL_TRIANGLES, m.countO, GL_UNSIGNED_INT, 0);
                        drawn++;
                        if (drawn == 1) probe("csm-c" + c + "-firstdraw");
                    }
                }
                probe("csm-c" + c + "-terrain");
                // posed machines + entity boxmodels (chunk 13-float layout)
                if (machineVerts > 0) {
                    glBindVertexArray(machineVao);
                    glDrawArrays(GL_TRIANGLES, 0, machineVerts);
                }
                if (entityVerts > 0) {
                    glBindVertexArray(entityVao);
                    glDrawArrays(GL_TRIANGLES, 0, entityVerts);
                }
                probe("csm-c" + c + "-accum");
                // mob cube limbs (10-float layout, aPos at location 0)
                if (mobRenderer != null && mobs != null && !mobs.isEmpty())
                    mobRenderer.renderShadow(mobs, csmMatrices[c], shadowProg, alpha);
                probe("csm-c" + c + "-mobs");
                // cutout foliage (alpha-tested)
                shadowProg.set("uAlphaTest", 1);
                for (Mesh m : visible) {
                    if (m.countC != 0) {
                        glBindVertexArray(m.vaoC);
                        glBindBuffer(GL_ELEMENT_ARRAY_BUFFER, m.iboC);
                        glDrawElements(GL_TRIANGLES, m.countC, GL_UNSIGNED_INT, 0);
                    }
                }
                shadowProg.set("uAlphaTest", 0);
            }
            glBindVertexArray(0);
            glColorMask(true, true, true, true);
            glDisable(GL_POLYGON_OFFSET_FILL);
            glDisable(GL_DEPTH_CLAMP);
            glEnable(GL_DEPTH_TEST);
            if (cullEnabled) glEnable(GL_CULL_FACE);
        }
        probe("csm-pass");

        trace("D-csm-done");
        // ============ (1) OPAQUE DEPTH + WORLD-NORMAL PRE-PASS (render res) ============
        // Phase 7: ALWAYS runs - the GTAO compute and the TAA resolve read it
        // even with the voxel RT GI off. Depth stays shared with the scene pass
        // (GL_EQUAL re-draw contract).
        {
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
            // cutout: the scene pass discards on the same per-UV albedo
            // alpha, so depth matches exactly (GL_EQUAL re-draw).
            {
                glDisable(GL_CULL_FACE);
                for (Mesh m : visible) {
                    if (m.countC == 0) continue;
                    glBindVertexArray(m.vaoC);
                    glBindBuffer(GL_ELEMENT_ARRAY_BUFFER, m.iboC);
                    glDrawElements(GL_TRIANGLES, m.countC, GL_UNSIGNED_INT, 0);
                }
                if (cullEnabled) glEnable(GL_CULL_FACE);
            }
            // Phase 7: machines + entity boxmodels write depth + world normals
            // too (GTAO grounds them; the RT tracer sees them when GI is on)
            glDisable(GL_CULL_FACE);
            if (machineVerts > 0) {
                glBindVertexArray(machineVao);
                glDrawArrays(GL_TRIANGLES, 0, machineVerts);
            }
            if (entityVerts > 0) {
                glBindVertexArray(entityVao);
                glDrawArrays(GL_TRIANGLES, 0, entityVerts);
            }
            if (cullEnabled) glEnable(GL_CULL_FACE);

            // mobs write depth + normals too (rt.comp then shades them like terrain)
            if (mobRenderer != null && mobs != null && !mobs.isEmpty()) {
                mobRenderer.renderPrepass(mobs, vp, alpha);
            }

            // snapshot THIS frame's opaque depth for the TAA resolve (BEFORE
            // water/particles/hand write their own depth into the attachment)
            glBindFramebuffer(GL_READ_FRAMEBUFFER, gbufferFbo);
            glBindFramebuffer(GL_DRAW_FRAMEBUFFER, taaDepthFbo);
            glBlitFramebuffer(0, 0, sceneW, sceneH, 0, 0, sceneW, sceneH, GL_DEPTH_BUFFER_BIT, GL_NEAREST);
            if (rtOn) {
                // RT history validation depth for NEXT frame
                glBindFramebuffer(GL_READ_FRAMEBUFFER, gbufferFbo);
                glBindFramebuffer(GL_DRAW_FRAMEBUFFER, prevDepthFbo);
                glBlitFramebuffer(0, 0, sceneW, sceneH, 0, 0, sceneW, sceneH, GL_DEPTH_BUFFER_BIT, GL_NEAREST);
            }
        }

        trace("E-prepass-done");
        // ============ (1.5) GTAO COMPUTE + BILATERAL BLUR (half res / quarter on software) ============
        if (rtx.gtao) {
            glDisable(GL_DEPTH_TEST);
            gtaoProg.bind();
            glBindImageTexture(0, aoRawTex, 0, false, 0, GL_WRITE_ONLY, GL_R8);
            glActiveTexture(GL_TEXTURE0); glBindTexture(GL_TEXTURE_2D, sceneDepth);
            glActiveTexture(GL_TEXTURE1); glBindTexture(GL_TEXTURE_2D, sceneNormal);
            gtaoProg.set("uDepth", 0);
            gtaoProg.set("uNormal", 1);
            gtaoProg.set("uInvProj", invProjJitter);
            gtaoProg.set("uView", view);
            gtaoProg.set("uFullSize", (float) sceneW, (float) sceneH);
            gtaoProg.set("uFrameIndex", (int) (frame % 65536));
            gtaoProg.set("uSlices", softwareGL ? 1 : 2);
            gtaoProg.set("uSteps", softwareGL ? 2 : 4);
            glDispatchCompute((gtaoW + 7) / 8, (gtaoH + 7) / 8, 1);
            glMemoryBarrier(GL_SHADER_IMAGE_ACCESS_BARRIER_BIT | GL_TEXTURE_FETCH_BARRIER_BIT);
            // separable bilateral blur: horizontal then vertical
            for (int pass = 0; pass < 2; pass++) {
                gtaoBlurProg.bind();
                int dst = pass == 0 ? aoTempTex : aoBlurTex;
                int src = pass == 0 ? aoRawTex : aoTempTex;
                glBindImageTexture(0, dst, 0, false, 0, GL_WRITE_ONLY, GL_R8);
                glActiveTexture(GL_TEXTURE0); glBindTexture(GL_TEXTURE_2D, src);
                glActiveTexture(GL_TEXTURE1); glBindTexture(GL_TEXTURE_2D, sceneDepth);
                gtaoBlurProg.set("uInAO", 0);
                gtaoBlurProg.set("uDepth", 1);
                gtaoBlurProg.set("uDir", pass == 0 ? 1 : 0, pass == 0 ? 0 : 1);
                glDispatchCompute((gtaoW + 7) / 8, (gtaoH + 7) / 8, 1);
                glMemoryBarrier(GL_SHADER_IMAGE_ACCESS_BARRIER_BIT | GL_TEXTURE_FETCH_BARRIER_BIT);
            }
        }

        probe("prepass-gtao");
        trace("F-gtao-done");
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
        if (!rtOn) rtFinal = blackTex();   // no voxel GI: black RT = zero additive GI

        probe("rt-denoise");
        trace("G-rt-done");
        // ============ (4) SCENE SHADING PASS (render res) ============
        profFrameMark = System.nanoTime(); profSky = profFrameMark - profT0;
        glBindFramebuffer(GL_FRAMEBUFFER, sceneFbo);
        glViewport(0, 0, sceneW, sceneH);
        glClearColor(fogColor.x, fogColor.y, fogColor.z, 1);
        // Phase 7: the prepass ALWAYS writes this frame's terrain depth, so the
        // scene pass always keeps it (GL_EQUAL re-draw over the sky)
        glClear(GL_COLOR_BUFFER_BIT);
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
        gpuTimeBegin(0);   // Phase 9: GPU terrain pass timing
        // terrain re-draw with depthFunc GL_EQUAL: the g-buffer depth IS this frame's
        // terrain depth, so only the exact same fragments survive -> correct compositing
        // over the sky at zero extra depth cost
        // G1.2: LEQUAL is the DEFAULT now. GL_EQUAL's "zero overdraw" trick
        // vanishes whole terrain fragments whenever the prepass and scene
        // depths differ by a single ULP (driver rasterization differences,
        // multi-GPU, driver updates) - the hole shows the sky at day / pure
        // black at night and reads as "black renders bleeding across the
        // world". LEQUAL admits the exact-equal re-draw (which is the intent)
        // and survives any depth divergence; strict GL_EQUAL stays available
        // behind -Dstrata.lequal=false for QA.
        glDepthFunc(Boolean.getBoolean("strata.equal") ? GL_EQUAL : GL_LEQUAL);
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
        chunkShader.set("uFogDensity", curFogDensity);
        chunkShader.set("uDebug", debugChannel);
        chunkShader.set("uCheap", softwareGL ? 1 : 0);
        chunkShader.set("uGI", rtx.gi > 0 ? 0.5f : 0.0f);
        chunkShader.set("uShadow", rtx.gi > 0 ? 1.0f : 0.0f);   // legacy voxel shadows (CSM off + GI on)
        // ---- Phase 7: ground bounce + CSM + GTAO uniforms on the chunk shader ----
        chunkShader.set("uGroundBounce", groundBounce);
        bindChunkPhase7Textures(chunkShader, 4, 5);
        chunkShader.set("uUnder", underType);
        chunkShader.set("uUnderDepth", under ? 6.0f : 0.0f);
        chunkShader.set("uStressVis", stressVeins ? 1 : 0);   // G1.2: veins opt-in with the structural hazard
        for (Mesh m : visible) {
            if (m.countO == 0) continue;
            glBindVertexArray(m.vaoO);
            glBindBuffer(GL_ELEMENT_ARRAY_BUFFER, m.iboO);
            glDrawElements(GL_TRIANGLES, m.countO, GL_UNSIGNED_INT, 0);
        }

        // cutout (no cull for cross quads)
        glDisable(GL_CULL_FACE);
        for (Mesh m : visible) {
            if (m.countC == 0) continue;
            glBindVertexArray(m.vaoC);
            glBindBuffer(GL_ELEMENT_ARRAY_BUFFER, m.iboC);
            glDrawElements(GL_TRIANGLES, m.countC, GL_UNSIGNED_INT, 0);
        }
        if (cullEnabled) glEnable(GL_CULL_FACE);

        // translucent cubes (glass/ice) - SAME 13-float vertex vertex layout and chunk
        // shader as opaque, drawn with blending over the resolved scene
        glDepthFunc(GL_LEQUAL);
        if (cullEnabled) glEnable(GL_CULL_FACE);
        glDisable(GL_CULL_FACE);
        glEnable(GL_BLEND);
        glBlendFunc(GL_SRC_ALPHA, GL_ONE_MINUS_SRC_ALPHA);
        glDepthMask(false);
        // Phase 8 REALISTIC GLASS + Phase 9 FRUSTUM GATE: snapshot the OPAQUE
        // scene into copyFbo so the glass pass can refract it (uSceneTex) - but
        // ONLY when at least one frustum-visible chunk actually carries glass.
        // The unconditional full-screen blit was a pure per-frame cost with no
        // glass in view (a major Phase 8 FPS regression).
        if (anyVisibleGlass) {
            glBindFramebuffer(GL_READ_FRAMEBUFFER, sceneFbo);
            glBindFramebuffer(GL_DRAW_FRAMEBUFFER, copyFbo);
            glBlitFramebuffer(0, 0, sceneW, sceneH, 0, 0, sceneW, sceneH,
                    GL_COLOR_BUFFER_BIT, GL_NEAREST);
            glBindFramebuffer(GL_FRAMEBUFFER, sceneFbo);
            glViewport(0, 0, sceneW, sceneH);
        }
        chunkShader.bind();   // still the active program for this pass
        glActiveTexture(GL_TEXTURE7);
        glBindTexture(GL_TEXTURE_2D, copyColor);
        chunkShader.set("uSceneTex", 7);
        chunkShader.set("uGlass", 1.0f);
        for (Mesh m : visible) {
            if (m.countT == 0) continue;
            glBindVertexArray(m.vaoT);
            glBindBuffer(GL_ELEMENT_ARRAY_BUFFER, m.iboT);
            glDrawElements(GL_TRIANGLES, m.countT, GL_UNSIGNED_INT, 0);
        }
        chunkShader.set("uGlass", 0.0f);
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

        // ---- Phase 4/7: machine boxmodels (renderType 3 cells render ONLY this).
        // Built once per frame (buildMachineMesh) - drawn here with the full
        // PBR + CSM + GTAO + dynamic-light stack through the chunk shader. ----
        drawAccum(machineVao, machineVerts);

        // ---- Phase 3A: blueprint reconstruction ghosts (translucent cyan shells) ----
        if (ghostList != null && !ghostList.isEmpty()) drawGhostPass();

        // ---- G5.3: the live BUILD GHOST (Fortnite-style placement preview) ----
        // the exact ShapeMesher geometry of the armed form + orientation + height
        // offset at the aimed cell: cyan when it lands clean, crimson when the
        // cell is obstructed, amber when the material locks to cube. Corner
        // stitching resolves the SAME word the placement will write.
        drawBuildGhost();

        // mobs INSIDE the scene pass, depth-equal against their prepass depth:
        // correct depth vs terrain, fog, sun lighting, CSM shadows + GI and water
        // refraction see them (the old draw-after-post path hit the default
        // framebuffer's never-cleared depth buffer -> mobs were invisible)
        if (mobRenderer != null && mobs != null && !mobs.isEmpty()) {
            mobRenderer.setSoftwareTaps(softwareGL);
            glActiveTexture(GL_TEXTURE3); glBindTexture(GL_TEXTURE_2D, rtFinal);
            glActiveTexture(GL_TEXTURE4); glBindTexture(GL_TEXTURE_2D, rtx.gtao ? aoBlurTex : whiteTex());
            glActiveTexture(GL_TEXTURE5); glBindTexture(GL_TEXTURE_2D_ARRAY, shadowTexArray);
            mobRenderer.render(mobs, vp, sunColor, skyAmbient, fogColor, fogDensity,
                    cx, cy, cz, rtFinal, sceneW, sceneH, rtx.gi > 0 ? 1.0f : 0.0f, rtx.gi > 0 ? 1.0f : 0.0f,
                    csmMatrices, csmTexelWorld, rtx.shadows ? 1.0f : 0.0f, rtx.gtao ? 1.0f : 0.0f, alpha);
        }

        // ---- Phase 7: posed entity boxmodels (Valkor + Wave-2 mobs) through the
        // SAME chunk-shader path as the machines: full PBR + CSM shadow + GTAO ----
        drawAccum(entityVao, entityVerts);

        probe("scene-terrain");
        probe("Z0-pre-particles");
        // particles
        glDisable(GL_CULL_FACE);
        Matrix4f pvp = particleVp;   // Phase 9: reused (was: new Matrix4f(vp) per frame)
        pvp.set(vp);
        particleShader.bind();
        particleShader.set("uVP", pvp);
        // point size scales with the viewport the particles rasterize into
        // (scene res, not window res, so sizes stay correct under render scaling)
        particleShader.set("uRes", (float) sceneW, (float) sceneH);
        particleShader.set("uCamPos", (float) cx, (float) cy, (float) cz);
        particles.render(pvp, sceneW, sceneH, cx, cy, cz);
        probe("Z1-post-particles");

        // selection outline
        if (hit != null && hudVisible) drawSelection(hit);
        // PHASE 4.2: the live structure-blueprint GHOST - translucent
        // wireframe bounding box + facing arrow on the targeted terrain
        // (the held blueprint/template egg arms it; R rotates, RMB stamps).
        if (hit != null && hudVisible) drawTemplateGhost(hit);
        // G4.3: the 3D WORLD-SPACE boss compass arrow - inside the 96 m
        // envelope a floating amber arrow hangs in the player's frontal arc,
        // rotating in 3D to point at the boss's true position (with
        // elevation), so "where is he" never needs a 2D widget.
        if (hudVisible) drawBossCompassArrow(player, mobs, cx, cy + bobY, cz, fwdX, fwdY, fwdZ, rgtX, rgtY, rgtZ);
        if (cullEnabled) glEnable(GL_CULL_FACE);
        // water + liquid (sorted far -> near)
        profTerrain += System.nanoTime() - profFrameMark; profFrameMark = System.nanoTime();
        gpuTimeEnd();     // Phase 9: close the terrain GPU timing
        // First copy the opaque scene to a separate FBO: the water shader samples
        // scene color + depth, and reading the attachments of the framebuffer we
        // are still drawing into is a feedback loop (undefined + driver stall).
        // Phase 9 FRUSTUM GATE: the blit runs ONLY when at least one frustum-visible
        // chunk carries liquid geometry - dry views (desert, caves, interiors)
        // skip the full-screen color+depth copy entirely.
        if (anyVisibleLiquid) {
            glBindFramebuffer(GL_READ_FRAMEBUFFER, sceneFbo);
            glBindFramebuffer(GL_DRAW_FRAMEBUFFER, copyFbo);
            glBlitFramebuffer(0, 0, sceneW, sceneH, 0, 0, sceneW, sceneH,
                    GL_COLOR_BUFFER_BIT | GL_DEPTH_BUFFER_BIT, GL_NEAREST);
            glBindFramebuffer(GL_FRAMEBUFFER, sceneFbo);
            glViewport(0, 0, sceneW, sceneH);
        }
        gpuTimeBegin(1);   // Phase 9: GPU water pass timing (ALWAYS paired below)
        if (anyVisibleLiquid) {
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
        waterShader.set("uShadow", rtx.gi > 0 ? 1.0f : 0.0f);   // legacy voxel-RT shadow term
        waterShader.set("uCheap", softwareGL ? 1 : 0);
        // ---- Phase 7: CSM shadow sampling on water ----
        glActiveTexture(GL_TEXTURE5); glBindTexture(GL_TEXTURE_2D_ARRAY, shadowTexArray);
        waterShader.set("uShadowMap", 5);
        for (int c = 0; c < CSM_CASCADES; c++) waterShader.set("uLightVP[" + c + "]", csmMatrices[c]);
        waterShader.set("uCascadeSplits[" + 0 + "]", CascadeShadowSystem.SPLITS[0]);
        waterShader.set("uCascadeSplits[" + 1 + "]", CascadeShadowSystem.SPLITS[1]);
        waterShader.set("uCascadeSplits[" + 2 + "]", CascadeShadowSystem.SPLITS[2]);
        waterShader.set("uCascadeTexel[" + 0 + "]", csmTexelWorld[0]);
        waterShader.set("uCascadeTexel[" + 1 + "]", csmTexelWorld[1]);
        waterShader.set("uCascadeTexel[" + 2 + "]", csmTexelWorld[2]);
        waterShader.set("uShadowTaps", softwareGL ? 8 : 16);
        waterShader.set("uCSM", rtx.shadows ? 1.0f : 0.0f);
        probe("Z2-post-blit");
        final double scx = cx, scz = cz;
        // Phase 9: cached sort key + reused comparator (was: allocating lambda per frame)
        for (Mesh m : visible) m.sortDist = dist2(m, scx, scz);
        visible.sort(FAR_FIRST);
        // liquid surfaces (water/lava, 6-float water layout)
        glDepthMask(true);
        for (Mesh m : visible) {
            if (m.countL != 0) {
                glBindVertexArray(m.vaoL);
                glBindBuffer(GL_ELEMENT_ARRAY_BUFFER, m.iboL);
                glDrawElements(GL_TRIANGLES, m.countL, GL_UNSIGNED_INT, 0);
                drawCalls++;
            }
        }
        glDepthMask(true);
        glDisable(GL_BLEND);
        if (cullEnabled) glEnable(GL_CULL_FACE);
        glDepthFunc(GL_LEQUAL);
        }   // end anyVisibleLiquid water pass
        gpuTimeEnd();   // Phase 9: always paired begin/end (see note above)

        trace("H-water-done");
        // ---- Phase 2A: first-person viewmodel pass (depth-cleared overlay) ----
        if (handRenderer != null) {
            glClear(GL_DEPTH_BUFFER_BIT);
            glEnable(GL_DEPTH_TEST);
            glDepthFunc(GL_LEQUAL);
            glDisable(GL_CULL_FACE);
            glEnable(GL_BLEND);
            glBlendFunc(GL_SRC_ALPHA, GL_ONE_MINUS_SRC_ALPHA);
            // Phase 9: dedicated 68deg viewmodel projection + its own cleared
            // depth range: the hand NEVER clips into blocks and keeps a stable
            // viewmodel FOV regardless of the gameplay FOV setting.
            handVp.identity().perspective((float) Math.toRadians(68.0f),
                    (float) width / (float) height, 0.06f, 8.0f).mul(view);
            handVpActive = true;
            int ex = (int) Math.floor(player.x), ey = (int) Math.floor(player.y + player.eyeH()), ez = (int) Math.floor(player.z);
            // The viewmodel is authored in a basis where NEGATIVE C is in front
            // (see HandRenderer: az = -0.64, "in front of the camera"). Pass the
            // camera's BACKWARD vector so that convention maps to the real look
            // direction. Passing fwd here put the whole hand/weapon/lantern
            // behind the near plane, which is why nothing rendered in first person.
            handRenderer.setCamera(cx, cy + bobY, cz, rgtX, rgtY, rgtZ, upX, upY, upZ,
                    -fwdX, -fwdY, -fwdZ, world.getSky(ex, ey, ez), world.getBlk(ex, ey, ez));
            handRenderer.renderHand(world, player, heldId);
            handVpActive = false;
            glDisable(GL_BLEND);
            if (cullEnabled) glEnable(GL_CULL_FACE);
        }

        probe("scene-late");
        // ============ (5) TAA RESOLVE -> EASU UPSCALE -> LINEAR RCAS -> EYE ADAPT
        //                -> BLOOM -> AGX POST (default framebuffer) ============
        profWater = System.nanoTime() - profFrameMark; profFrameMark = System.nanoTime();
        gpuTimeBegin(2);   // Phase 9: GPU post chain timing
        glDisable(GL_DEPTH_TEST);
        glDisable(GL_BLEND);
        trace("I-hand-done");
        // ---- TAA: 3x3 closest-depth reprojection + YCoCg variance clamp ----
        int taaOut = sceneColor;
        if (rtx.taa) {
            int cur = taaColor[taaIndex], prev = taaColor[taaIndex ^ 1];
            glBindFramebuffer(GL_FRAMEBUFFER, taaFbo[taaIndex]);
            glViewport(0, 0, sceneW, sceneH);
            taaProg.bind();
            glActiveTexture(GL_TEXTURE0); glBindTexture(GL_TEXTURE_2D, sceneColor);
            glActiveTexture(GL_TEXTURE1); glBindTexture(GL_TEXTURE_2D, prev);
            glActiveTexture(GL_TEXTURE2); glBindTexture(GL_TEXTURE_2D, taaDepthTex);
            taaProg.set("uCurrentColor", 0);
            taaProg.set("uHistoryColor", 1);
            taaProg.set("uCurrentDepth", 2);
            taaProg.set("uInvCurVP", invVp);              // exact inverse of THIS frame's jittered VP
            taaProg.set("uPrevVP", prevUnjitteredVP);     // unjittered previous frame
            taaProg.set("uHistoryValid", taaHistoryValid ? 1 : 0);
            glBindVertexArray(fsVao);
            glDrawArrays(GL_TRIANGLES, 0, 3);
            taaOut = cur;
            taaIndex ^= 1;
            taaHistoryValid = true;
        }

        trace("J-taa-done");
        // ---- FSR1 EASU upscale (render res -> native) when scaling ----
        boolean upscale = sceneW < fboW || sceneH < fboH;
        int sharpenInput = taaOut;
        if (upscale) {
            glBindFramebuffer(GL_FRAMEBUFFER, upFbo);
            glViewport(0, 0, fboW, fboH);
            easuShader.bind();
            glActiveTexture(GL_TEXTURE0); glBindTexture(GL_TEXTURE_2D, taaOut);
            easuShader.set("uTex", 0);
            easuShader.set("uSrcSize", (float) sceneW, (float) sceneH);
            easuShader.set("uDstSize", (float) fboW, (float) fboH);
            glBindVertexArray(fsVao);
            glDrawArrays(GL_TRIANGLES, 0, 3);
            sharpenInput = upColor;
        }
        trace("K-easu-done");
        // ---- linear-HDR RCAS sharpening BEFORE the tone mapper (clamped weights) ----
        int postInput = sharpenInput;
        if (rtx.sharpen) {
            glBindFramebuffer(GL_FRAMEBUFFER, sharpFbo);
            glViewport(0, 0, fboW, fboH);
            rcasShader.bind();
            glActiveTexture(GL_TEXTURE0); glBindTexture(GL_TEXTURE_2D, sharpenInput);
            rcasShader.set("uTex", 0);
            rcasShader.set("uSharpness", upscale ? 0.30f : 0.12f);
            glBindVertexArray(fsVao);
            glDrawArrays(GL_TRIANGLES, 0, 3);
            postInput = sharpColor;
        }
        trace("L-rcas-done");
        // ---- GPU eye adaptation: luminance histogram + asymmetric response ----
        if (rtx.eyeAdapt) runEyeAdaptation(postInput);
        trace("M-adapt-done");
        // ---- bloom over the TAA-stabilized HDR image ----
        if (rtx.bloom) doBloom(postInput);
        trace("N-bloom-done");
        // ---- final post (AgX filmic default) straight to the default framebuffer ----
        glBindFramebuffer(GL_FRAMEBUFFER, 0);
        glViewport(0, 0, fboW, fboH);
        postShader.bind();
        glActiveTexture(GL_TEXTURE0); glBindTexture(GL_TEXTURE_2D, postInput);
        glActiveTexture(GL_TEXTURE1); glBindTexture(GL_TEXTURE_2D, rtx.bloom ? bloomTexA : blackTex());
        glActiveTexture(GL_TEXTURE2); glBindTexture(GL_TEXTURE_2D, exposureTex);
        postShader.set("uScene", 0);
        postShader.set("uBloom", 1);
        postShader.set("uExposureTex", 2);
        postShader.set("uManualEV", rtx.exposure);
        postShader.set("uToneMode", toneMode);
        postShader.set("uUnder", underType);
        postShader.set("uBloomAmt", rtx.bloom ? 0.10f : 0.0f);
        postShader.set("uVignette", rtx.vignette ? 1.0f : 0.0f);
        postShader.set("uAdaptOn", rtx.eyeAdapt ? 1 : 0);
        setPostFxUniforms(fx, player);
        glBindVertexArray(fsVao);
        glDrawArrays(GL_TRIANGLES, 0, 3);
        glEnable(GL_DEPTH_TEST);
        probe("post");
        // remember this frame's matrices for next frame's reprojections
        prevVp.set(vp);
        prevUnjitteredVP.set(curUnjitteredVP);
        gpuTimeEnd();
        gpuRingNext();
        profPost = System.nanoTime() - profFrameMark;
        if (frame == 120) System.out.println(String.format(
                "[prof] ms sky=%.0f terrain=%.0f water=%.0f post=%.0f total=%.0f (scene %dx%d scale=%d%% rt %dx%d exposure=%.2f)",
                profSky / 1e6, profTerrain / 1e6, profWater / 1e6, profPost / 1e6,
                (System.nanoTime() - profT0) / 1e6, sceneW, sceneH, effectiveScale(), rtW, rtH, eyeExposure));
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
    private double lastTaaX = Double.NaN, lastTaaY, lastTaaZ;
    /** Phase 7: this frame's fog density (drawAccum reads it). */
    private float curFogDensity = 2.6e-5f;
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
        dynamicDraws++;   // G2.3: hand/drop/falling draw telemetry (GLBootTest gate)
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
        chunkShader.set("uVP", handVpActive ? handVp : vp);   // Phase 9: dedicated viewmodel FOV when active
        chunkShader.set("uCamPos", (float) lastCamX, (float) lastCamY, (float) lastCamZ);
        chunkShader.set("uSunColor", sunColor);
        chunkShader.set("uSkyAmbient", skyAmbient);
        chunkShader.set("uFogColor", fogColor);
        chunkShader.set("uFogDensity", 0.0f);
        chunkShader.set("uDebug", 0);
        chunkShader.set("uCheap", softwareGL ? 1 : 0);
        chunkShader.set("uGI", 0.0f);
        chunkShader.set("uShadow", rtx.shadows ? 1.0f : 0.0f);
        chunkShader.set("uUnder", 0);
        chunkShader.set("uUnderDepth", 0.0f);
        chunkShader.set("uGhost", ghost);           // uniforms persist per program: ALWAYS set
        chunkShader.set("uOffset", 0f, 0f, 0f);
        chunkShader.set("uGroundBounce", groundBounce);
        chunkShader.set("uStressVis", stressVeins ? 1 : 0);   // G1.2: stress veins are opt-in with the structural hazard
        bindChunkPhase7Textures(chunkShader, 4, 5);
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
    // ---- G5.3: the live BUILD GHOST state (armed by Main each frame) ----
    public int ghostForm, ghostOrient, ghostHeightSteps, ghostHeldId;
    public Raycast.Hit ghostHit;
    public boolean ghostUiActive;
    /** The world the ghost validity probe reads (set by Main every frame). */
    public World ghostWorld;

    /** Arms the build ghost with the live selection + aim (Main, per frame). */
    public void armBuildGhost(World w, int form, int orient, int heightSteps, int heldId,
                              Raycast.Hit hit, boolean uiActive) {
        ghostWorld = w; ghostForm = form; ghostOrient = orient; ghostHeightSteps = heightSteps;
        ghostHeldId = heldId; ghostHit = hit; ghostUiActive = uiActive;
    }

    /** G5.3: translucent 3D placement preview at the aimed cell. */
    private void drawBuildGhost() {
        if (ghostHit == null || ghostForm == 0 || ghostHeldId <= 0 || !ghostUiActive || ghostWorld == null) return;
        if (!grabbedLike()) return;   // only while playing (not in menus)
        int tx = ghostHit.x() + (int) Math.signum(ghostHit.nx());
        int ty = ghostHit.y() + (int) Math.signum(ghostHit.ny());
        int tz = ghostHit.z() + (int) Math.signum(ghostHit.nz());
        int cur = ghostWorld.getBlock(tx, ty, tz);
        boolean fits = cur == 0 || Blocks.replaceable(cur);
        boolean materialOk = Blocks.canShape(ghostHeldId);
        // the resolved corner-stitched word (the exact word the RMB will write)
        int shapeWord = bf.world.ShapeStitcher.resolveCornerWord(ghostWorld, tx, ty, tz,
                ghostForm, ghostOrient, ghostHeightSteps * 2);
        List<bf.world.ShapeMesher.Box> boxes = bf.world.ShapeMesher.renderBoxes(shapeWord & 0x3F, (shapeWord >> 6) & 0x3F);
        if (boxes.isEmpty()) return;
        float yo = ghostHeightSteps * 0.25f;   // armed height offset rides the preview
        // validity colors: cyan = lands clean; crimson = obstructed; amber = FORM LOCKED
        int ghostKind = !materialOk ? 3 : (fits ? 1 : 2);
        FloatBuffer fb = ByteBuffer.allocateDirect(boxes.size() * 6 * 6 * VertexFormat.CHUNK_FLOATS * 4)
                .order(ByteOrder.nativeOrder()).asFloatBuffer();
        int verts = 0;
        for (bf.world.ShapeMesher.Box b : boxes) {
            for (int f = 0; f < 6; f++) {
                int[] n = bf.world.Mesher.FACE_N[f];
                float[] fv = bf.world.Mesher.FACE_V[f];
                int[] order = {0, 1, 2, 0, 2, 3};
                for (int k : order) {
                    // lerp the face corner inside the box (fv values are 0/1 unit-cube corners)
                    fb.put(tx + (float) (b.x0 + fv[k * 3] * (b.x1 - b.x0)))
                      .put(ty + yo + (float) (b.y0 + fv[k * 3 + 1] * (b.y1 - b.y0)))
                      .put(tz + (float) (b.z0 + fv[k * 3 + 2] * (b.z1 - b.z0)));
                    fb.put(0).put(0);   // uv
                    fb.put(0);           // layer
                    fb.put(n[0]).put(n[1]).put(n[2]);
                    fb.put(1f).put(0.6f).put(1f).put(0f);
                    verts++;
                }
            }
        }
        if (verts == 0) return;
        fb.flip();
        glDepthMask(false);
        glDisable(GL_CULL_FACE);
        drawDynamicChunkMesh(fb, verts, ghostKind);
        glDepthMask(true);
        if (cullEnabled) glEnable(GL_CULL_FACE);
    }

    /** True while gameplay input is grabbed (menus closed). */
    private boolean grabbedLike() { return ghostUiActive; }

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
     * Phase 7: BUILDS every visible machine's boxmodel AND the ruin transition
     * kit pieces into ONE 13-float dynamic mesh (single buffer upload, drawn
     * three times: CSM shadow pass + prepass + scene pass; pooled buffer,
     * zero per-frame allocation). Power band rides the ao slot (8..23) exactly
     * like the structural stress visor - zero new vertex floats.
     *
     * Phase 6 live simulation drive (unchanged) + Phase 7 wave:
     *  - hydro_turbine: rotor_wheel spins with the live water head (0 when
     *    dry); voltage emissive scales with wattage and STUTTERS on brownout;
     *  - relay_pylon: voltage beacon emissive scales with the live grid load
     *    and flickers on brownout;
     *  - thermal_smelter: smelt_cycle (bellows + flue damper) while smelting,
     *    thermal hearth emissive pulses, playback throttles under brownout;
     *  - ore_crusher: crush_cycle (opposing jaws) scaled by the power ratio;
     *  - floodlight_tower: sweep_scan pans the lamp housing (speed by power
     *    ratio, stall at 0 W, flicker on brownout) - the light_origin /
     *    light_target SOCKETS drive the live dynamic beam;
     *  - arc_brazier: ember_pulse + warm thermal local light;
     *  - conveyor_belt: belt_drive scaled by power ratio;
     *  - capacitor_bank: charge_pulse + per-bar charge_bar_1..4 emissive
     *    modulation against the live grid charge ratio;
     *  - blast_furnace: smelt_pump while smelting + hearth thermal pulse;
     *  - dynamo_core: optic ring emissive by power;
     *  - waterwheel_gen: spin_loop + procedural axle spin by water head;
     *  - transition kit: deterministic 90-degree yaw variants.
     */
    private void buildMachineMesh(World world, List<int[]> cells) {
        machineVerts = 0;
        machineMeshBuf = ensureBuffer(machineMeshBuf, 1 << 19);   // PART 1: + the 15 Design Bridge blockmodels
        FloatBuffer fb = machineMeshBuf;
        fb.clear();
        boolean brownout = world.electrical != null && world.electrical.brownout;
        int verts = 0;
        Map<String, float[]> poses = null;
        Map<String, Float> boneEmis = null;
        if (cells == null || cells.isEmpty()) {
            verts = appendKit(world, fb, verts);
            fb.flip();
            machineVerts = fb.remaining() / 13;
            uploadAccum(true, fb, machineVerts);
            return;
        }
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
            poses = null;
            boneEmis = null;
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
                    boolean smelting = machineActive(world, x, y, z);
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
                case Blocks.FLOODLIGHT_TOWER -> {
                    // sweep_scan pans the lamp housing; speed scales with the power
                    // ratio, stalls at 0 W, flickers under brownout
                    if (band > 0.01f) {
                        anim.clipTime = (anim.clipTime + (0.25f + band * 1.75f) * FRAME_DT) % 4.0f;
                        poses = designBridge.evaluatePose(key, "sweep_scan", anim.clipTime, anim.pose);
                        emisMult = 0.8f + band * 1.8f;
                        if (brownout) emisMult *= 0.5f + 0.5f * Math.abs((float) Math.sin(frame * 2.3f));
                    } else {
                        anim.clipTime = 0f;                 // stall unpowered
                        poses = null;
                        emisMult = 0.15f;                    // dark lens
                    }
                }
                case Blocks.ARC_BRAZIER -> {
                    // ember_pulse breathing of the fire basket + ember core
                    anim.clipTime = (anim.clipTime + FRAME_DT) % 1.6f;
                    poses = designBridge.evaluatePose(key, "ember_pulse", anim.clipTime, anim.pose);
                    emisMult = 1.3f + 0.8f * (0.5f + 0.5f * (float) Math.sin(anim.clipTime * (float) Math.PI / 0.8f));
                    if (brownout) emisMult *= 0.8f;
                }
                case Blocks.CONVEYOR_BELT -> {
                    // belt_drive: rollers + slats crawl, scaled by the power ratio
                    if (band > 0.01f) {
                        anim.clipTime = (anim.clipTime + (0.2f + band * 2.3f) * FRAME_DT) % 1.0f;
                        poses = designBridge.evaluatePose(key, "belt_drive", anim.clipTime, anim.pose);
                        emisMult = 0.7f + band * 1.1f;
                    } else {
                        anim.clipTime = 0f;
                        poses = null;
                        emisMult = 0.25f;
                    }
                    if (brownout) emisMult *= 0.7f;
                }
                case Blocks.CAPACITOR_BANK -> {
                    // charge_pulse playback + per-bar emissive ladder against the
                    // live grid charge/load ratio (bar N lights at ratio > N/4)
                    anim.clipTime = (anim.clipTime + (0.3f + band * 0.9f) * FRAME_DT) % 2.0f;
                    poses = designBridge.evaluatePose(key, "charge_pulse", anim.clipTime, anim.pose);
                    float charge = gridChargeRatio(world);
                    boneEmis = new HashMap<>();
                    for (int bar = 1; bar <= 4; bar++) {
                        float lit = Math.max(0f, Math.min(1f, (charge * 4f) - (bar - 1)));
                        float flick = 1f;
                        if (brownout && frame % 13 < 2) flick = 0.35f;
                        boneEmis.put("charge_bar_" + bar, 0.25f + lit * 2.4f * flick);
                    }
                    emisMult = 0.5f + band * 1.2f;
                }
                case Blocks.BLAST_FURNACE -> {
                    boolean smelting = machineActive(world, x, y, z);
                    if (smelting) {
                        anim.clipTime = (anim.clipTime + (0.3f + band * 1.2f) * FRAME_DT) % 1.5f;
                        poses = designBridge.evaluatePose(key, "smelt_pump", anim.clipTime, anim.pose);
                        emisMult = 1.4f + band * 1.6f;
                    } else {
                        anim.clipTime = 0f;
                        poses = null;
                        emisMult = 0.55f;                   // banked coals
                    }
                    if (brownout) emisMult *= 0.75f;
                }
                case Blocks.DYNAMO_CORE -> {
                    // optic ring emissive tracks the live power
                    emisMult = 0.35f + band * 1.9f;
                    if (brownout) emisMult *= 0.5f + 0.5f * Math.abs((float) Math.sin(frame * 3.1f));
                }
                case Blocks.WATERWHEEL_GEN -> {
                    // procedural axle spin by water head (like the turbine rotor)
                    int head = world.fluid.getHeadPressure(x, y + 1, z);
                    float spin = (frame * (0.7f + Math.min(5f, head * 0.4f))) % 360f;
                    float[] axle = anim.pose.computeIfAbsent("axle_wheel", b -> new float[6]);
                    axle[0] = axle[1] = axle[2] = axle[3] = axle[4] = axle[5] = 0f;
                    axle[2] = -spin;                       // wheel plane: XY, roll about Z
                    poses = anim.pose;
                    emisMult = head > 0 ? 1.2f + Math.min(1.4f, head / 24f) : 0.4f;
                    if (brownout) emisMult *= 0.8f;
                }
                case Blocks.WATERWHEEL_GENERATOR -> {
                    // Phase 8: the 2-bone landmark waterwheel_generator - the
                    // shipped clips idle_dry / spin_generate drive rotor_wheel;
                    // head pressure scales the spin rate (0 head = idle_dry)
                    int head = world.fluid.getHeadPressure(x, y + 1, z);
                    if (head > 0) {
                        anim.clipTime += (0.02f + Math.min(0.10f, head * 0.004f));
                        poses = designBridge.evaluatePose("waterwheel_generator", "spin_generate", anim.clipTime, anim.pose);
                    } else {
                        poses = designBridge.evaluatePose("waterwheel_generator", "idle_dry", 0f, anim.pose);
                    }
                    emisMult = head > 0 ? 1.2f + Math.min(1.4f, head / 24f) : 0.4f;
                    if (brownout) emisMult *= 0.8f;
                }
                default -> { }                              // kit pieces below handle their own yaw
            }
            // ---- Stage A (Sprint 2A): the v5 static-layout machines + fixtures ----
            switch (id) {
                case Blocks.FIELD_TETHER_STAKE -> {
                    // powered tether hum: capacitor glow breathes with the live band
                    emisMult = band > 0.01f ? 1.0f + band * 1.3f : 0.25f;
                    if (brownout) emisMult *= 0.7f;
                }
                case Blocks.CATENARY_POWER_PYLON -> {
                    // load_indicator emissive rides the grid band
                    emisMult = band > 0.01f ? 0.5f + band * 2.0f : 0.2f;
                    if (brownout) emisMult *= 0.6f;
                }
                case Blocks.OSCILLOSCOPE_FIELD_CONSOLE -> {
                    // screen glow: live while powered, flickers under brownout
                    emisMult = band > 0.01f ? 1.4f : 0.3f;
                    if (brownout) emisMult *= 0.55f + 0.45f * Math.abs((float) Math.sin(frame * 2.4));
                    // Stage D1: the UNLABELLED RESIDUAL waveform - from minute 1
                    // the amber screen strip pulses with the live Night Debt score
                    // (amplitude + frequency both grow with the debt; the signal
                    // is live even unpowered, it only dims). Okafor names it in
                    // Act III. It was never noise.
                    if (world.nightDebt != null) {
                        float res = world.nightDebt.residualNormalized();
                        float freq = 0.9f + res * 4.2f;                       // the trace accelerates with debt
                        float phase = (frame * freq * 0.02f) % (float) (Math.PI * 2);
                        float wave = 0.55f + 0.45f * (float) Math.sin(phase);  // the sawtooth pulse
                        float amp = (0.5f + 2.6f * res) * (band > 0.01f ? 1f : 0.45f);
                        boneEmis = new HashMap<>();
                        boneEmis.put("oscilloscope", Math.max(0.12f, amp * wave));
                    }
                }
                case Blocks.CAMP_SENTRY_TURRET -> {
                    // idle_scan pans the turret head while powered; stalls dark
                    if (band > 0.01f) {
                        anim.clipTime = (anim.clipTime + (0.25f + band * 0.9f) * FRAME_DT) % 4.0f;
                        poses = designBridge.evaluatePose(key, "idle_scan", anim.clipTime, anim.pose);
                        emisMult = 0.9f + band * 1.5f;
                    } else {
                        anim.clipTime = 0f;
                        poses = designBridge.evaluatePose(key, "disabled_powered_down", 0f, anim.pose);
                        emisMult = 0.25f;
                    }
                }
                case Blocks.CAMP_TRANSFORMER_BOX -> {
                    // idle_hum while energized; damaged_spark on brownout
                    if (brownout && (frame % 90) < 20) {
                        poses = designBridge.evaluatePose(key, "damaged_spark",
                                (anim.clipTime = (anim.clipTime + FRAME_DT) % 1.2f), anim.pose);
                        emisMult = 2.6f;
                    } else if (band > 0.01f) {
                        anim.clipTime = (anim.clipTime + FRAME_DT) % 3.0f;
                        poses = designBridge.evaluatePose(key, "idle_hum", anim.clipTime, anim.pose);
                        emisMult = 0.8f + band * 1.2f;
                    } else {
                        poses = designBridge.evaluatePose(key, "destroyed_collapsed", 0f, anim.pose);
                        emisMult = 0.2f;
                    }
                }
                default -> { }
            }
            if (verts * 13 + modelFloatNeed(key) > fb.capacity()) break;   // hard buffer bound
            int v = designBridge.appendModel(fb, key, x, y, z, aoSlot, sky, blk, 0f, poses, emisMult, boneEmis);
            verts += v;
        }
        // ---- Phase 6: ruin transition kit (rubble skirt family) ----
        verts = appendKit(world, fb, verts);
        fb.flip();
        machineVerts = fb.remaining() / 13;
        uploadAccum(true, fb, machineVerts);
    }

    /** Kit pieces appended into the shared machine mesh. Returns the new vertex count. */
    private int appendKit(World world, FloatBuffer fb, int verts) {
        if (kitByChunk.isEmpty()) return verts;
        kitByChunk.keySet().retainAll(world.map.keySet());  // drop unloaded chunks
        for (List<int[]> list : kitByChunk.values()) {
            for (int[] k : list) {
                String modelKey = kitModelKey(k[3]);
                if (verts * 13 + modelFloatNeed(modelKey) > fb.capacity()) break;
                int x = k[0], y = k[1], z = k[2], id = k[3];
                if (world.getBlock(x, y, z) != id) continue; // stale until remesh
                float sky = Math.min(1f, world.getSky(x, y + 1, z) / 15f + 0.06f);
                float blk = Math.min(1f, world.getBlk(x, y + 1, z) / 15f);
                float yaw = kitYaw(world, x, y, z, id, k.length > 4 ? k[4] : 0);
                verts += designBridge.appendModel(fb, modelKey, x, y, z, 1.0f, sky, blk, yaw, null, 1f);
            }
        }
        return verts;
    }

    /** PART 1: block key -> boxmodel stem (mirror_panel renders the
     *  mirror_panel_floor export; every other renderType-3 block shares its
     *  block key with its model stem). */
    private static String kitModelKey(int id) {
        String key = Blocks.key(id);
        String mapped = DesignBridge.BLOCKMODEL_KEYS.get(key);
        return mapped != null ? mapped : key;
    }

    /** Live grid charge ratio (0..1): how close the delivered supply is to demand. */
    private static float gridChargeRatio(World world) {
        if (world.electrical == null) return 0f;
        float s = world.electrical.totalSupply, d = world.electrical.totalDemand;
        if (d <= 1e-3f) return s > 1e-3f ? 1f : 0f;
        return Math.max(0f, Math.min(1f, s / d));
    }

    /** True when the machine cell at (x,y,z) holds an actively processing buffer. */
    private static boolean machineActive(World world, int x, int y, int z) {
        if (world.electrical == null) return false;
        bf.world.ElectricalSystem.MachineState st =
                world.electrical.machineState.get(bf.world.ElectricalSystem.key(x, y, z));
        return st != null && (st.active != null || !st.inKey.isEmpty());
    }

    /** Uploads a finished dynamic chunk-layout mesh into a dedicated VAO/VBO pair. */
    private void uploadAccum(boolean machine, FloatBuffer fb, int verts) {
        if (verts == 0) return;
        if (machine) {
            if (machineVao == 0) { machineVao = glGenVertexArrays(); machineVbo = glGenBuffers(); }
            glBindVertexArray(machineVao);
            glBindBuffer(GL_ARRAY_BUFFER, machineVbo);
        } else {
            if (entityVao == 0) { entityVao = glGenVertexArrays(); entityVbo = glGenBuffers(); }
            glBindVertexArray(entityVao);
            glBindBuffer(GL_ARRAY_BUFFER, entityVbo);
        }
        VertexFormat.applyChunkLayout();
        glBufferData(GL_ARRAY_BUFFER, fb, GL_STREAM_DRAW);
        glBindBuffer(GL_ARRAY_BUFFER, 0);
        glBindVertexArray(0);
    }

    // ------------------------------------------------------------------ Phase 7: dynamic socket lights

    /**
     * Collects the live dynamic light list from machine/fixture cells:
     *  - floodlight_tower: light_origin + light_target SOCKETS (rotating with
     *    the live sweep_scan pose) push a SPOT light, intensity by power ratio,
     *    flicker on brownout, off when unpowered;
     *  - arc_brazier: warm thermal light at light_origin (ember_pulse modulated);
     *  - capacitor_bank: intermittent vfx_arc spark light;
     *  - blast_furnace / thermal_smelter: warm thermal hearth glow when active;
     *  - dynamo_core: optic cyan glow; turbines/pylons: small voltage glows.
     * Bounded at 16 lights (the machine list is already distance-sorted by
     * visibleMachines, so nearest lights claim the budget first).
     */
    void collectDynamicLights(World world, Player player) {
        // Sprint 2B: staging frame begins with the player EYE position - the
        // eviction sort key for the 16-light Binding-1 budget.
        float eyeX = player != null ? (float) player.x : 0f;
        float eyeY = player != null ? (float) (player.y + (player.eyeH() != 0 ? player.eyeH() : 1.62)) : 0f;
        float eyeZ = player != null ? (float) player.z : 0f;
        dynamicLights.beginFrame(eyeX, eyeY, eyeZ);
        // Phase 8 / Sprint 2B: the player lantern claims SLOT 0 unconditionally
        // (priority over every machine light) - a warm point light with window
        // falloff at the held position, feeding chunk.frag / box.frag /
        // water.frag AND DynamicLights.illuminationAt for the mob flinch coupling
        if (player != null && player.lanternOn) {
            float flick = 0.92f + 0.08f * (float) Math.sin(frame * 2.3);
            // PHASE 10: the lantern draws from the rig - Dimmed halves its
            // reach for 6 s, and an empty rig drops it to the canon light-4
            // dying glow until the grid refills you
            float lanternRadius = 11f;
            if (player.dimmedTicks > 0) lanternRadius *= 0.5f;
            if (player.rig <= 0) lanternRadius = 4f;
            dynamicLights.addLantern((float) player.x, (float) player.y + 1.15f, (float) player.z,
                    1.0f, 0.72f, 0.42f,   // warm lantern glow
                    1.7f * flick, lanternRadius);
        }
        List<int[]> cells = machines;
        boolean brownout = world.electrical != null && world.electrical.brownout;
        if (cells != null) {
            for (int[] m : cells) {
                int x = m[0], y = m[1], z = m[2];
                int id = world.getBlock(x, y, z);
                if (id <= 0) continue;
                float band = world.powerAt(x, y, z);
                MachineAnim anim = machineAnims.get(animKey(x, y, z));
                Map<String, float[]> poses = anim != null ? anim.pose : null;
                switch (id) {
                    // Sprint 2B: a POWERED field tether stake activates its
                    // light_origin socket point light (warm voltage glow).
                    case Blocks.FIELD_TETHER_STAKE -> {
                        if (band <= 0.01f) continue;          // unpowered: dark
                        double[] org = designBridge.socketWorld("field_tether_stake", "light_origin",
                                x, y, z, 0f, poses, 1f);
                        if (org == null) org = new double[]{x + 0.5, y + 1.8, z + 0.5};
                        dynamicLights.add((float) org[0], (float) org[1], (float) org[2],
                                DynamicLights.VOLTAGE[0], DynamicLights.VOLTAGE[1], DynamicLights.VOLTAGE[2],
                                0.9f + band * 1.1f, DynamicLights.RADIUS_MACHINE * 1.2f, 0, 0, 0, -1f);
                    }
                    // Sprint 2B: turret muzzle flash on the muzzle socket (flash
                    // frames driven by Main's live turret state, approximated here
                    // by the power band pulse).
                    case Blocks.CAMP_SENTRY_TURRET -> {
                        if (band <= 0.01f) continue;
                        boolean firing = (frame % 40) < 3;
                        if (!firing) continue;
                        double[] org = designBridge.socketWorld("camp_sentry_turret", "muzzle",
                                x, y, z, 0f, poses, 1f);
                        if (org == null) org = new double[]{x + 0.5, y + 1.1, z + 0.5};
                        dynamicLights.add((float) org[0], (float) org[1], (float) org[2],
                                DynamicLights.VOLTAGE[0], DynamicLights.VOLTAGE[1], DynamicLights.VOLTAGE[2],
                                3.2f, DynamicLights.RADIUS_MACHINE * 0.9f, 0, 0, 0, -1f);
                    }
                    case Blocks.FLOODLIGHT_TOWER -> {
                        if (band <= 0.01f) continue;          // unpowered: dark
                        double[] org = designBridge.socketWorld("floodlight_tower", "light_origin",
                                x, y, z, 0f, poses, 1f);
                        double[] tgt = designBridge.socketWorld("floodlight_tower", "light_target",
                                x, y, z, 0f, poses, 1f);
                        if (org == null || tgt == null) continue;
                        double dx = tgt[0] - org[0], dy = tgt[1] - org[1], dz = tgt[2] - org[2];
                        double len = Math.sqrt(dx * dx + dy * dy + dz * dz);
                        if (len < 1e-3) continue;
                        float flick = 1f;
                        if (brownout) flick = 0.45f + 0.55f * Math.abs((float) Math.sin(frame * 2.1f));
                        dynamicLights.add((float) org[0], (float) org[1], (float) org[2],
                                1.00f, 0.97f, 0.90f,                        // warm white beam
                                (1.3f + band * 1.9f) * flick, DynamicLights.RADIUS_FLOODLIGHT,
                                (float) (dx / len), (float) (dy / len), (float) (dz / len),
                                0.88f);                                       // ~28 deg half-angle
                    }
                    case Blocks.ARC_BRAZIER -> {
                        double[] org = designBridge.socketWorld("arc_brazier", "light_origin",
                                x, y, z, 0f, poses, 1f);
                        if (org == null) org = new double[]{x + 0.5, y + 1.6, z + 0.5};
                        float pulse = 1.0f + 0.25f * (0.5f + 0.5f * (float) Math.sin(frame * 0.062f));
                        float dim = Math.max(0.25f, band * 2.2f);
                        dynamicLights.add((float) org[0], (float) org[1], (float) org[2],
                                DynamicLights.THERMAL[0], DynamicLights.THERMAL[1], DynamicLights.THERMAL[2],
                                1.5f * dim * pulse, DynamicLights.RADIUS_BRAZIER, 0, 0, 0, -1f);
                    }
                    case Blocks.CAPACITOR_BANK -> {
                        double[] org = designBridge.socketWorld("capacitor_bank", "vfx_arc",
                                x, y, z, 0f, poses, 1f);
                        if (org == null) org = new double[]{x + 0.5, y + 1.9, z + 0.5};
                        // intermittent arc flicker: sharp spikes every few seconds
                        boolean arcing = (frame % 160) < 14 && band > 0.02f;
                        if (arcing) dynamicLights.add((float) org[0], (float) org[1], (float) org[2],
                                DynamicLights.VOLTAGE[0], DynamicLights.VOLTAGE[1], DynamicLights.VOLTAGE[2],
                                2.6f, DynamicLights.RADIUS_MACHINE, 0, 0, 0, -1f);
                    }
                    case Blocks.BLAST_FURNACE, Blocks.THERMAL_SMELTER -> {
                        if (!machineActive(world, x, y, z)) continue;
                        double h = id == Blocks.BLAST_FURNACE ? 1.8 : 1.0;
                        dynamicLights.add(x + 0.5f, y + (float) h, z + 0.5f,
                                DynamicLights.THERMAL[0], DynamicLights.THERMAL[1], DynamicLights.THERMAL[2],
                                1.4f + band, DynamicLights.RADIUS_MACHINE * 1.4f, 0, 0, 0, -1f);
                    }
                    case Blocks.DYNAMO_CORE -> {
                        if (band <= 0.01f) continue;
                        dynamicLights.add(x + 0.5f, y + 0.45f, z + 0.5f,
                                DynamicLights.OPTIC[0], DynamicLights.OPTIC[1], DynamicLights.OPTIC[2],
                                0.5f + band * 1.2f, DynamicLights.RADIUS_MACHINE, 0, 0, 0, -1f);
                    }
                    case Blocks.HYDRO_TURBINE, Blocks.WATERWHEEL_GEN, Blocks.WATERWHEEL_GENERATOR -> {
                        if (band <= 0.01f) continue;
                        dynamicLights.add(x + 0.5f, y + 0.9f, z + 0.5f,
                                DynamicLights.VOLTAGE[0], DynamicLights.VOLTAGE[1], DynamicLights.VOLTAGE[2],
                                0.4f + band * 0.9f, DynamicLights.RADIUS_MACHINE, 0, 0, 0, -1f);
                    }
                    case Blocks.RELAY_PYLON -> {
                        if (band <= 0.01f) continue;
                        float flick = brownout ? 0.5f + 0.5f * Math.abs((float) Math.sin(frame * 1.7f)) : 1f;
                        dynamicLights.add(x + 0.5f, y + 2.3f, z + 0.5f,
                                DynamicLights.VOLTAGE[0], DynamicLights.VOLTAGE[1], DynamicLights.VOLTAGE[2],
                                (0.3f + band * 1.6f) * flick, DynamicLights.RADIUS_MACHINE * 0.8f, 0, 0, 0, -1f);
                    }
                    default -> { }
                }
            }
        }
        // Sprint 2B: commit the 16-light budget - slot 0 lantern, slots 1..15
        // nearest staged emitters by squared distance to the player eye.
        dynamicLights.commitBudget();
    }

    /** Render-frame time step the machine clips advance by (matches the render
     *  loop cadence; animation-only, gameplay keeps its own tick clocks). */
    private static final float FRAME_DT = 1f / 60f;

    /** Worst-case float need for one model instance (all faces emitted). */
    private int modelFloatNeed(String key) {
        DesignBridge.Model mdl = designBridge.model(key);
        return mdl == null ? 0 : mdl.cuboids.size() * 36 * 13;
    }

    /** PART 1: kit yaw - the PLACED orientation quarter wins (the thin
     *  rotatable blocks: mirror_panel_upright); broken_edge keeps its
     *  contextual face logic; everyone else deterministic. */
    private float kitYaw(World w, int x, int y, int z, int id, int orient) {
        if (orient > 0) return (orient & 0x3) * 90f;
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

    /** Grows a pooled direct FloatBuffer (rare - only when the scene
     *  overflows). Accumulated content [0..position) is PRESERVED - the
     *  entity accumulator grows mid-frame when a big model lands. */
    private FloatBuffer ensureBuffer(FloatBuffer buf, int minFloats) {
        if (buf != null && buf.capacity() >= minFloats) return buf;
        int cap = Math.max(minFloats, buf == null ? 0 : buf.capacity() * 2);
        FloatBuffer nb = ByteBuffer.allocateDirect(cap * 4).order(ByteOrder.nativeOrder()).asFloatBuffer();
        if (buf != null) {
            int keep = buf.position();
            for (int i = 0; i < keep; i++) nb.put(i, buf.get(i));
            nb.position(keep);
        }
        return nb;
    }

    /** Phase 5/6: renders one posed boxmodel ENTITY (Valkor) through the same
     *  dynamic 13-float mesh path as machines - full PBR, sun + fog + visor
     *  heatmaps, live bone pose + dynamic emissive multiplier each frame.
     *  Called by MobRenderer inside the scene pass (depth-tested, LEQUAL).
     *  Phase 6: pooled buffer (no per-frame allocation). */
    /** Phase 5/6/7: builds one posed boxmodel ENTITY (Valkor + Wave-2 mobs)
     *  into the pooled ENTITY ACCUMULATION buffer - the buffer is built once
     *  per frame (before the shadow pass) and drawn three times (CSM shadow +
     *  prepass + scene) through the chunk shader path: full PBR, CSM sun
     *  shadows, GTAO, dynamic lights, fog + visor heatmaps, live bone pose +
     *  dynamic emissive multiplier each frame. Called by MobRenderer during
     *  buildEntityMeshes. Zero per-frame allocation (pooled buffer). */
    public void renderBoxmodelEntity(World world, String modelKey, double x, double y, double z,
                                     float yawDeg, Map<String, float[]> poses,
                                     float emisMult, float scale) {
        DesignBridge.Model model = designBridge.model(modelKey);
        if (model == null) return;
        // worst case: every face emitted (posed models never cull interior
        // faces); capacity check includes the ALREADY appended entities
        entityMeshBuf = ensureBuffer(entityMeshBuf, entityMeshBuf.position() + model.cuboids.size() * 36 * 13);
        FloatBuffer fb = entityMeshBuf;
        int ex = (int) Math.floor(x), ey = (int) Math.floor(y + 1.5), ez = (int) Math.floor(z);
        float sky = Math.min(1f, world.getSky(ex, ey, ez) / 15f + 0.06f);
        float blk = Math.min(1f, world.getBlk(ex, ey, ez) / 15f);
        // scale: bosses author their model in block units; scale < 1 shrinks
        // the pose around the entity's anchor (feet at x,y,z)
        float fx = (float) x, fy = (float) y, fz = (float) z;
        int base = fb.position();
        int verts = designBridge.appendModel(fb, modelKey, fx, fy, fz, 0f, sky, blk, yawDeg, poses, emisMult);
        if (verts == 0) return;
        if (Math.abs(scale - 1f) > 1e-3) {
            // uniform scale around the anchor: rewrite positions (stride 13 floats)
            for (int i = base; i < fb.position(); i += 13) {
                fb.put(i, fx + (fb.get(i) - fx) * scale);
                fb.put(i + 1, fy + (fb.get(i + 1) - fy) * scale);
                fb.put(i + 2, fz + (fb.get(i + 2) - fz) * scale);
            }
        }
    }

    /** Phase 7: clears the entity accumulation buffer (start of frame). */
    public void beginEntityMesh() {
        entityMeshBuf = ensureBuffer(entityMeshBuf, 1 << 17);
        entityMeshBuf.clear();
    }

    /** Phase 7: uploads the finished entity accumulation buffer (end of build). */
    public void endEntityMesh() {
        entityMeshBuf.flip();
        entityVerts = entityMeshBuf.remaining() / 13;
        uploadAccum(false, entityMeshBuf, entityVerts);
    }

    // ---- Phase 7: chunk-shader draw of a pre-built accumulation mesh ----

    /** Binds the Phase 7 lighting textures (GTAO + CSM shadow atlas) onto the
     *  given texture units and sets all cascade/tap uniforms on the CURRENTLY
     *  BOUND chunk-family program. Shared by the terrain path, the accumulation
     *  draws and the dynamic hand/item path. */
    private void bindChunkPhase7Textures(Shader prog, int gtaoUnit, int shadowUnit) {
        glActiveTexture(GL_TEXTURE0 + gtaoUnit); glBindTexture(GL_TEXTURE_2D, rtx.gtao ? aoBlurTex : whiteTex());
        glActiveTexture(GL_TEXTURE0 + shadowUnit); glBindTexture(GL_TEXTURE_2D_ARRAY, shadowTexArray);
        prog.set("uGTAO", gtaoUnit);
        prog.set("uShadowMap", shadowUnit);
        // Phase 8: relief/height atlas (POM source) on the next free unit, and
        // the glass-refraction scene sampler pinned to unit 7 with a plain 2D
        // placeholder - an UNSET sampler would default to unit 0 where the
        // 2D-ARRAY albedo atlas lives, and the type mismatch raises
        // GL_INVALID_OPERATION on every chunk draw (llvmpipe enforces it).
        glActiveTexture(GL_TEXTURE0 + 6); glBindTexture(GL_TEXTURE_2D_ARRAY, atlas.heightTexture());
        prog.set("uHeight", 6);
        prog.set("uPom", pom ? 1.0f : 0.0f);   // Phase 9: Settings presets toggle POM
        glActiveTexture(GL_TEXTURE0 + 7); glBindTexture(GL_TEXTURE_2D, whiteTex());
        prog.set("uSceneTex", 7);
        for (int c = 0; c < CSM_CASCADES; c++) prog.set("uLightVP[" + c + "]", csmMatrices[c]);
        prog.set("uCascadeSplits[" + 0 + "]", CascadeShadowSystem.SPLITS[0]);
        prog.set("uCascadeSplits[" + 1 + "]", CascadeShadowSystem.SPLITS[1]);
        prog.set("uCascadeSplits[" + 2 + "]", CascadeShadowSystem.SPLITS[2]);
        prog.set("uCascadeTexel[" + 0 + "]", csmTexelWorld[0]);
        prog.set("uCascadeTexel[" + 1 + "]", csmTexelWorld[1]);
        prog.set("uCascadeTexel[" + 2 + "]", csmTexelWorld[2]);
        prog.set("uShadowTaps", softwareGL ? 8 : 16);
        prog.set("uCSM", rtx.shadows ? 1.0f : 0.0f);
    }

    /** Draws one uploaded accumulation mesh (machines or posed entities)
     *  through the chunk shader with the full Phase 7 lighting stack. */
    private void drawAccum(int vao, int verts) {
        if (verts == 0 || vao == 0) return;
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
        chunkShader.set("uGroundBounce", groundBounce);
        chunkShader.set("uFogColor", fogColor);
        chunkShader.set("uFogDensity", curFogDensity);
        chunkShader.set("uDebug", 0);
        chunkShader.set("uCheap", softwareGL ? 1 : 0);
        chunkShader.set("uGI", 0.0f);
        chunkShader.set("uShadow", 0.0f);
        chunkShader.set("uUnder", 0);
        chunkShader.set("uUnderDepth", 0.0f);
        chunkShader.set("uGhost", 0);
        chunkShader.set("uOffset", 0f, 0f, 0f);
        bindChunkPhase7Textures(chunkShader, 4, 5);
        glDisable(GL_CULL_FACE);
        glBindVertexArray(vao);
        glDrawArrays(GL_TRIANGLES, 0, verts);
        glBindVertexArray(0);
        if (cullEnabled) glEnable(GL_CULL_FACE);
    }

    private int whiteTex = 0;
    /** 1x1 white texture (neutral AO when GTAO is toggled off). */
    private int whiteTex() {
        if (whiteTex == 0) {
            whiteTex = glGenTextures();
            glBindTexture(GL_TEXTURE_2D, whiteTex);
            ByteBuffer w = ByteBuffer.allocateDirect(4).order(ByteOrder.nativeOrder());
            w.put((byte) 255).put((byte) 255).put((byte) 255).put((byte) 255).flip();
            glTexImage2D(GL_TEXTURE_2D, 0, GL_RGBA8, 1, 1, 0, GL_RGBA, GL_UNSIGNED_BYTE, w);
            glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MIN_FILTER, GL_NEAREST);
            glTexParameteri(GL_TEXTURE_2D, GL_TEXTURE_MAG_FILTER, GL_NEAREST);
        }
        return whiteTex;
    }

    // ---- Phase 7: GPU eye adaptation ----

    /** Histogram + asymmetric adaptation over the final HDR image.
     *  uDt is the FIXED render cadence (1/60) so the adaptation is
     *  framerate-independent AND deterministic for the boot gates. */
    private void runEyeAdaptation(int srcTex) {
        // stage 1: 64-bin log-luminance histogram (every 2nd pixel)
        if (Boolean.getBoolean("strata.nohist")) return;
        histProg.bind();
        glBindBufferBase(GL_SHADER_STORAGE_BUFFER, 0, histSSBO);
        glActiveTexture(GL_TEXTURE0); glBindTexture(GL_TEXTURE_2D, srcTex);
        histProg.set("uHDR", 0);
        int w = fboW, h = fboH;
        glDispatchCompute((w / 2 + 15) / 16, (h / 2 + 15) / 16, 1);
        glMemoryBarrier(GL_SHADER_STORAGE_BARRIER_BIT);
        // stage 2: trimmed mean + asymmetric response + bin reset
        if (Boolean.getBoolean("strata.noadapt2")) return;
        adaptProg.bind();
        glBindBufferBase(GL_SHADER_STORAGE_BUFFER, 1, expoSSBO);
        glBindImageTexture(0, exposureTex, 0, false, 0, GL_READ_WRITE, GL_R32F);
        adaptProg.set("uDt", Math.max(0.001f, Math.min(0.1f, FRAME_DT)));
        adaptProg.set("uMinExposure", todSample.minExposure);
        adaptProg.set("uMaxExposure", todSample.maxExposure);
        adaptProg.set("uKeyValue", 0.26f);
        glDispatchCompute(1, 1, 1);
        glMemoryBarrier(GL_TEXTURE_FETCH_BARRIER_BIT | GL_SHADER_IMAGE_ACCESS_BARRIER_BIT
                | GL_SHADER_STORAGE_BARRIER_BIT);
        // CPU telemetry mirror through the SSBO side channel (glGetTexImage on a
        // compute-written R32F texture corrupts Mesa's staging heap)
        ByteBuffer b = ByteBuffer.allocateDirect(4).order(ByteOrder.nativeOrder());
        glBindBuffer(GL_SHADER_STORAGE_BUFFER, expoSSBO);
        glGetBufferSubData(GL_SHADER_STORAGE_BUFFER, 0, b);
        glBindBuffer(GL_SHADER_STORAGE_BUFFER, 0);
        eyeExposure = b.getFloat(0);
    }

    private void doBloom(int srcTex) {
        // bright pass at half of the render resolution, reading the
        // TAA-stabilized + sharpened HDR image (zero specular shimmer in bloom)
        glBindFramebuffer(GL_FRAMEBUFFER, bloomFboA);
        glViewport(0, 0, bloomW, bloomH);
        glDisable(GL_DEPTH_TEST);
        brightShader.bind();
        glActiveTexture(GL_TEXTURE0); glBindTexture(GL_TEXTURE_2D, srcTex);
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

    /**
     * PHASE 4.2: the armed structure ghost. When a template (or blueprint egg)
     * is selected, a translucent WIREFRAME BOUNDING BOX + a FACING ARROW track
     * the aimed block so footprint/ground alignment reads before the stamp.
     */
    private void drawTemplateGhost(Raycast.Hit hit) {
        bf.world.TemplateManager tm = bf.world.TemplateManager.get();
        var t = tm.selected;
        if (t == null) return;
        int rot = tm.ghostRot & 3;
        // rotated AABB of the template at the aim anchor
        int x0 = Integer.MAX_VALUE, z0 = Integer.MAX_VALUE, x1 = Integer.MIN_VALUE, z1 = Integer.MIN_VALUE;
        for (int[] c : t.cells) {
            int rx = c[0], rz = c[2];
            for (int q = 0; q < rot; q++) { int nx = rz, nz = t.w - 1 - rx; rx = nx; rz = nz; }
            x0 = Math.min(x0, rx); x1 = Math.max(x1, rx);
            z0 = Math.min(z0, rz); z1 = Math.max(z1, rz);
        }
        if (x0 == Integer.MAX_VALUE) { x0 = 0; x1 = Math.max(0, t.w - 1); z0 = 0; z1 = Math.max(0, t.d - 1); }
        float ax = hit.x() + 1, ay = hit.y() + 1 + tm.ghostYOffset, az = hit.z() + 1;
        float e = 0.004f;
        float gx1 = ax + x0 - e, gy1 = ay - e, gz1 = az + z0 - e;
        float gx2 = ax + x1 + 1 + e, gy2 = gy1 + t.h + 1 + e, gz2 = az + z1 + 1 + e;
        // 12 box edges + facing arrow (3 segments at the front-face center,
        // rotated by the template yaw quarter)
        float cxA = (gx1 + gx2) * 0.5f, czA = (gz1 + gz2) * 0.5f;
        float dx = (rot & 1) == 0 ? (rot == 0 ? 0 : -1) : (rot == 1 ? 1 : 0);
        float dz = (rot & 1) == 0 ? (rot == 0 ? 1 : 0) : (rot == 1 ? 0 : -1);
        float[][] edges = {
                {gx1, gy1, gz1, gx2, gy1, gz1}, {gx2, gy1, gz1, gx2, gy1, gz2}, {gx2, gy1, gz2, gx1, gy1, gz2}, {gx1, gy1, gz2, gx1, gy1, gz1},
                {gx1, gy2, gz1, gx2, gy2, gz1}, {gx2, gy2, gz1, gx2, gy2, gz2}, {gx2, gy2, gz2, gx1, gy2, gz2}, {gx1, gy2, gz2, gx1, gy2, gz1},
                {gx1, gy1, gz1, gx1, gy2, gz1}, {gx2, gy1, gz1, gx2, gy2, gz1}, {gx2, gy1, gz2, gx2, gy2, gz2}, {gx1, gy1, gz2, gx1, gy2, gz2},
                // facing arrow: tail -> tip + two barbs (voltage amber)
                {cxA, ay + 0.1f, czA, cxA + dx * 1.2f, ay + 0.1f, czA + dz * 1.2f},
                {cxA + dx * 1.2f, ay + 0.1f, czA + dz * 1.2f, cxA + dx * 0.7f - dz * 0.35f, ay + 0.45f, czA + dz * 0.7f + dx * 0.35f},
                {cxA + dx * 1.2f, ay + 0.1f, czA + dz * 1.2f, cxA + dx * 0.7f - dz * 0.35f, ay - 0.25f, czA + dz * 0.7f + dx * 0.35f}};
        FloatBuffer fb = ByteBuffer.allocateDirect(edges.length * 2 * VertexFormat.LINE_FLOATS * 4).order(ByteOrder.nativeOrder()).asFloatBuffer();
        for (int i = 0; i < edges.length; i++) {
            float r = i < 12 ? 0.36f : 1f, g = i < 12 ? 0.78f : 0.72f, b = i < 12 ? 0.90f : 0.29f;
            float[] ed = edges[i];
            fb.put(ed[0]).put(ed[1]).put(ed[2]).put(0f).put(0f).put(0f).put(1f);
            fb.put(ed[3]).put(ed[4]).put(ed[5]).put(r).put(g).put(b).put(1f);
        }
        fb.flip();
        lineShader.bind();
        lineShader.set("uVP", lastVp());
        int vao = selVao(), vbo = selVbo();
        glBindVertexArray(vao);
        glBindBuffer(GL_ARRAY_BUFFER, vbo);
        glBufferData(GL_ARRAY_BUFFER, fb, GL_STREAM_DRAW);
        glEnable(GL_BLEND);
        glBlendFunc(GL_SRC_ALPHA, GL_ONE_MINUS_SRC_ALPHA);
        glLineWidth(1f);
        glDrawArrays(GL_LINES, 0, edges.length * 2);
        glDisable(GL_BLEND);
        glBindBuffer(GL_ARRAY_BUFFER, 0);
        glBindVertexArray(0);
    }

    // ---- G4.3: the 3D world-space boss compass arrow ----

    /** Segment count emitted by the last drawBossCompassArrow (GLBootTest +
     *  headless gate: > 0 means the arrow path really drew this frame). */
    public int bossArrowSegs;

    /**
     * A floating voltage-amber arrow in the player's frontal arc (about 2.4 m
     * ahead, slightly below eye height) that rotates IN 3D to point at the
     * live boss's true position - including elevation. Only inside the same
     * 96 m envelope the HUD boss bar uses; dead or distant bosses draw nothing.
     */
    private void drawBossCompassArrow(Player player, List<Mob> mobs,
                                      double camX, double camY, double camZ,
                                      double fwdX, double fwdY, double fwdZ,
                                      double rgtX, double rgtY, double rgtZ) {
        bossArrowSegs = 0;
        if (player == null || mobs == null) return;
        Mob boss = null;
        double best = Double.MAX_VALUE;
        for (Mob m : mobs) {
            if (m == null || m.dead || !m.boss) continue;
            double dx = m.x - player.x, dy = m.y - player.y, dz = m.z - player.z;
            double d2 = dx * dx + dy * dy + dz * dz;
            if (d2 < best) { best = d2; boss = m; }
        }
        if (boss == null) return;
        double dist = Math.sqrt(best);
        if (dist > Hud.BOSS_HUD_RANGE * boss.worldScale()) return;   // G5.2b: gate scales with the anchor boss

        // arrow anchor: in front of the camera, a little below the eye line
        double ax = camX + fwdX * 2.4, ay = camY + fwdY * 2.4 - 0.55, az = camZ + fwdZ * 2.4;
        // true direction to the boss (world space, elevation included)
        double tx = boss.x - ax, ty = (boss.y + 1.6) - ay, tz = boss.z - az;
        double len = Math.sqrt(tx * tx + ty * ty + tz * tz);
        if (len < 1e-4) return;
        tx /= len; ty /= len; tz /= len;
        // orthonormal in-plane axes for the arrow head barbs
        double ux0 = -tz, uy0 = 0, uz0 = tx;                 // horizontal perp
        double ulen = Math.sqrt(ux0 * ux0 + uy0 * uy0 + uz0 * uz0);
        if (ulen < 1e-6) { ux0 = 1; uz0 = 0; ulen = 1; }
        ux0 /= ulen; uz0 /= ulen;
        double px0 = uy0 * tz - uz0 * ty, py0 = uz0 * tx - ux0 * tz, pz0 = ux0 * ty - uy0 * tx;   // perp x dir

        float shaft = 0.9f, head = 0.34f;
        float[][] segs = {
                // shaft
                {(float) ax, (float) ay, (float) az, (float) (ax + tx * shaft), (float) (ay + ty * shaft), (float) (az + tz * shaft)},
                // head barbs
                {(float) (ax + tx * shaft), (float) (ay + ty * shaft), (float) (az + tz * shaft),
                        (float) (ax + tx * (shaft - head) + ux0 * head * 0.5f), (float) (ay + ty * (shaft - head) + py0 * head * 0.5f), (float) (az + tz * (shaft - head) + pz0 * head * 0.5f)},
                {(float) (ax + tx * shaft), (float) (ay + ty * shaft), (float) (az + tz * shaft),
                        (float) (ax + tx * (shaft - head) - ux0 * head * 0.5f), (float) (ay + ty * (shaft - head) - py0 * head * 0.5f), (float) (az + tz * (shaft - head) - pz0 * head * 0.5f)}};
        FloatBuffer fb = ByteBuffer.allocateDirect(segs.length * 2 * VertexFormat.LINE_FLOATS * 4).order(ByteOrder.nativeOrder()).asFloatBuffer();
        for (float[] s : segs) {
            fb.put(s[0]).put(s[1]).put(s[2]).put(1f).put(0.72f).put(0.29f).put(0.95f);
            fb.put(s[3]).put(s[4]).put(s[5]).put(1f).put(0.85f).put(0.4f).put(0.95f);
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
        glDepthMask(false);
        glDrawArrays(GL_LINES, 0, segs.length * 2);
        glDepthMask(true);
        glDisable(GL_BLEND);
        glBindBuffer(GL_ARRAY_BUFFER, 0);
        glBindVertexArray(0);
        bossArrowSegs = segs.length;
    }

    private void drawSelection(Raycast.Hit hit) {
        float e = 0.003f;
        float x1 = hit.x() - e, y1 = hit.y() - e, z1 = hit.z() - e;
        float x2 = hit.x() + 1 + e, y2 = hit.y() + 1 + e, z2 = hit.z() + 1 + e;
        float[][] edges = {
                {x1, y1, z1, x2, y1, z1}, {x2, y1, z1, x2, y1, z2}, {x2, y1, z2, x1, y1, z2}, {x1, y1, z2, x1, y1, z1},
                {x1, y2, z1, x2, y2, z1}, {x2, y2, z1, x2, y2, z2}, {x2, y2, z2, x1, y2, z2}, {x1, y2, z2, x1, y2, z1},
                {x1, y1, z1, x1, y2, z1}, {x2, y1, z1, x2, y2, z1}, {x2, y1, z2, x2, y2, z2}, {x1, y1, z2, x1, y2, z2}};
        // G1.2: the outline is a TRANSLUCENT cool outline, never opaque
        // black - the old 0,0,0,alpha=1 lines fully replaced the pixels they
        // touched, which read as "black renders seeping through the world"
        // wherever the wireframe crossed geometry.
        FloatBuffer fb = ByteBuffer.allocateDirect(edges.length * 2 * VertexFormat.LINE_FLOATS * 4).order(ByteOrder.nativeOrder()).asFloatBuffer();
        for (float[] ed : edges) {
            fb.put(ed[0]).put(ed[1]).put(ed[2]).put(0.05f).put(0.07f).put(0.11f).put(0.62f);
            fb.put(ed[3]).put(ed[4]).put(ed[5]).put(0.05f).put(0.07f).put(0.11f).put(0.62f);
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
        trace("R0-enter");
        if (w == fboW && h == fboH) return;
        fboW = w; fboH = h;
        taaHistoryValid = false;   // history does not survive a resolution change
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
        // Phase 7: GTAO at half res (quarter on software renderers)
        int gtaoDiv = softwareGL ? 4 : 2;
        gtaoW = Math.max(1, sceneW / gtaoDiv);
        gtaoH = Math.max(1, sceneH / gtaoDiv);
        if (sceneFbo == 0) {
            sceneFbo = glGenFramebuffers();
            gbufferFbo = glGenFramebuffers();
            prevDepthFbo = glGenFramebuffers();
            rtFboA = glGenFramebuffers(); rtFboB = glGenFramebuffers();
            bloomFboA = glGenFramebuffers(); bloomFboB = glGenFramebuffers();
            copyFbo = glGenFramebuffers();
            upFbo = glGenFramebuffers();
            sharpFbo = glGenFramebuffers();
            taaFbo[0] = glGenFramebuffers(); taaFbo[1] = glGenFramebuffers();
            taaDepthFbo = glGenFramebuffers();
        }
        for (int tex : new int[]{sceneColor, sceneDepth, sceneNormal, prevDepthTex, copyColor, copyDepth,
                rtTexA, rtTexB, denoiseTexA, denoiseTexB, bloomTexA, bloomTexB, upColor, sharpColor,
                taaColor[0], taaColor[1], taaDepthTex, aoRawTex, aoTempTex, aoBlurTex})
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
        sharpColor = newTex(fboW, fboH, GL_RGBA16F, GL_RGBA, GL_HALF_FLOAT, GL_LINEAR);
        // Phase 7: TAA ping-pong (render res) + opaque depth snapshot
        taaColor[0] = newTex(sceneW, sceneH, GL_RGBA16F, GL_RGBA, GL_HALF_FLOAT, GL_NEAREST);
        taaColor[1] = newTex(sceneW, sceneH, GL_RGBA16F, GL_RGBA, GL_HALF_FLOAT, GL_NEAREST);
        taaDepthTex = newTexDepth(sceneW, sceneH);
        // Phase 7: GTAO raw/temp/blur (R8)
        aoRawTex = newTex(gtaoW, gtaoH, GL_R8, GL_RED, GL_UNSIGNED_BYTE, GL_LINEAR);
        aoTempTex = newTex(gtaoW, gtaoH, GL_R8, GL_RED, GL_UNSIGNED_BYTE, GL_LINEAR);
        aoBlurTex = newTex(gtaoW, gtaoH, GL_R8, GL_RED, GL_UNSIGNED_BYTE, GL_LINEAR);
        trace("R1-tex-created");
        // neutral white AO (toggling GTAO off must never darken the world)
        probe("R1a-tex");
        clearR8ToOne(aoBlurTex);
        probe("R1b-clear");
        trace("R2-clear-done");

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
        glBindFramebuffer(GL_FRAMEBUFFER, taaDepthFbo);
        glFramebufferTexture2D(GL_FRAMEBUFFER, GL_DEPTH_ATTACHMENT, GL_TEXTURE_2D, taaDepthTex, 0);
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
        glBindFramebuffer(GL_FRAMEBUFFER, sharpFbo);
        glFramebufferTexture2D(GL_FRAMEBUFFER, GL_COLOR_ATTACHMENT0, GL_TEXTURE_2D, sharpColor, 0);
        glBindFramebuffer(GL_FRAMEBUFFER, taaFbo[0]);
        glFramebufferTexture2D(GL_FRAMEBUFFER, GL_COLOR_ATTACHMENT0, GL_TEXTURE_2D, taaColor[0], 0);
        glBindFramebuffer(GL_FRAMEBUFFER, taaFbo[1]);
        glFramebufferTexture2D(GL_FRAMEBUFFER, GL_COLOR_ATTACHMENT0, GL_TEXTURE_2D, taaColor[1], 0);
        // clear RT history + prev depth (depth clear default is 1.0 = open sky)
        for (int f : new int[]{rtFboA, rtFboB, taaFbo[0], taaFbo[1]}) {
            glBindFramebuffer(GL_FRAMEBUFFER, f);
            glClearColor(0, 0, 0, 0);
            glClear(GL_COLOR_BUFFER_BIT);
        }
        glBindFramebuffer(GL_FRAMEBUFFER, prevDepthFbo);
        glClear(GL_DEPTH_BUFFER_BIT);
        glBindFramebuffer(GL_FRAMEBUFFER, 0);
        probe("R2b-fbos");
        // post VAO reuses fsVao
        trace("R3-fbos-attached");
        postVao = fsVao;
    }

    /** Fills an R8 texture with 1.0 (neutral AO / unused-light sentinel). */
    private void clearR8ToOne(int tex) {
        ByteBuffer one = ByteBuffer.allocateDirect(1).order(ByteOrder.nativeOrder());
        one.put((byte) 255).flip();
        glClearTexImage(tex, 0, GL_RED, GL_UNSIGNED_BYTE, one);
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
    /** PART 1: CPU-side pre-terrain interval of the frame (the [prof] "sky"
     *  number) - supplied to the perf trace as the sky-pass approximation. */
    public float gpuSkyMs() { return profSky / 1e6f; }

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
