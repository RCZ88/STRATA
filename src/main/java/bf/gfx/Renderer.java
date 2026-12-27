package bf.gfx;

import bf.entity.FallingBlockEntity;
import bf.entity.GloomLurker;
import bf.entity.GloomStalker;
import bf.entity.ItemEntity;
import bf.entity.Mob;
import bf.entity.Player;
import bf.entity.Valkor;
import bf.game.BlockRegistry;
import bf.game.Blocks;
import bf.game.CombatFx;
import bf.phys.Raycast;
import bf.world.Chunk;
import bf.world.ElectricalSystem;
import bf.world.Mesher;
import bf.world.ShapeMesher;
import bf.world.ShapeStitcher;
import bf.world.TemplateManager;
import bf.world.World;
import java.awt.image.BufferedImage;
import java.io.File;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;
import java.nio.IntBuffer;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Comparator;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Map;
import java.util.Set;
import javax.imageio.ImageIO;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.lwjgl.opengl.GL;
import org.lwjgl.opengl.GL45C;
import org.lwjgl.opengl.GLCapabilities;

public final class Renderer {
   public final Atlas atlas = new Atlas();
   public final Particles particles;
   public final ShaderUniformManager ubo = new ShaderUniformManager();
   public int debugChannel = 0;
   public boolean cullEnabled = true;
   /** ROUND 10: third-person camera (F5). When true the view pulls back over
    * the shoulder (raycast-clamped), the first-person hand pass is skipped
    * and the player body + equipped armor render through the mob entity
    * path (char_lineman + the PaperDoll attachment models, which are
    * authored in the same body space). */
   public boolean thirdPerson;
   /** R2/T1 (A3): caller-owned CameraFeedback result + sphere-sweep
    * scratch - allocated once, written every frame (Law 7). */
   private final float[] camOut = new float[CameraFeedback.O_LEN];
   private final float[] boomSweep = new float[Raycast.SWEEP_LEN];
   private double camPrevTime = -1.0;
   private double camPrevVx;
   private double camPrevVz;
   /** R39-F: previous-frame INTERPOLATED eye anchor - the render velocity is
    * derived from this per frame instead of the 20 TPS sim velocity (the FOV
    * accel channel and the TP look-ahead used to step at tick rate: an
    * 8-12 m/s^2 spike on exactly one frame per tick, 0 on the rest - a 20 Hz
    * FOV/anchor sawtooth that read as "the world shakes while moving"). */
   private double camEyePrevX;
   private double camEyePrevZ;
   private boolean camEyePrevValid;
   /** R39-F: TAA history must reset on ANY camera cut, not just >4 m
    * teleports - rotation snaps, the TP<->FP toggle (boom <= 5 m can stay
    * under 4), FOV and renderScale changes all left a stale prevJitteredVP
    * -> one frame of wrong reprojection + ghost edges. */
   private float lastTaaYaw;
   private float lastTaaPitch;
   private float lastTaaFov = -1.0F;
   private boolean lastTaaThird;
   /** R2/T1: the camera flash channel (post pass consumes as uCamFlash). */
   private float camFlash;
   /** R18 W4: the smoothed TP boom distance (eases at 12/s toward the
    * camera.tpDistance target, tightens 25% in combat). */
   // R28 W5: 5.0 default + the smoothed collision arm (see the whisker block).
   public double tpBoomDist = 5.0;
   /** R28 W5: the SPRUNG collision arm - eases toward the whisker-safe distance
    * (retract fast, extend slow) so a wall no longer teleports the camera in
    * one frame and doorways no longer pop. Never below ARM_MIN_M. */
   public double tpArmDist = 5.0;
   /** R28 W1: change-gated boot/apply log of the internal render resolution. */
   private int lastLoggedSceneW = -1, lastLoggedSceneH = -1, lastLoggedFboW = -1, lastLoggedFboH = -1;
   /** R27 BRIEF E: the third-person free-orbit + zoom + body-facing state.
    * ALL of it is PRESENTATION-ONLY - the 20 TPS sim never reads a field here
    * (player.yaw stays the aim/attack authority; the battery pins the seam).
    * The orbit offset is written by the mouse callback while RMB is held,
    * the zoom delta by the scroll wheel, and the body yaw is stepped in
    * renderThirdPersonBody on the presentation clock. */
   public float tpOrbitYaw;
   public float tpOrbitPitch;
   public boolean tpOrbitHeld;
   public float tpZoomDeltaM;
   public float tpBodyYaw;
   public boolean tpBodyYawInit;
   /** R27 BRIEF E: the caller-owned whisker-probe scratch (Law 7 - one array
    * for the camera's ground right axis, allocated once). */
   private final float[] tpWhiskerRight = new float[2];
   public boolean softwareGL = false;
   public int visorLensMode = 0;
   public boolean pom = true;
   public boolean stressVeins = true;
   public double gpuTerrainMs;
   public double gpuWaterMs;
   public double gpuPostMs;
   public double gpuTotalMs;
   public int drawCalls;
   public int dynamicDraws;
   public int vramUsedMb = -1;
   public int vramTotalMb = -1;
   public String gpuName = "";
   public String glVendor = "";
   public String glVersion = "";
   private final List<Mesh> visibleList = new ArrayList<>(256);
   private boolean anyVisibleGlass;
   private boolean anyVisibleLiquid;
   private static final Comparator<Mesh> FAR_FIRST = Comparator.<Mesh>comparingDouble(var0 -> var0.sortDist).reversed();
   /** R14 E3: opaque passes draw NEAR chunks first so hardware early-Z
    *  rejects occluded fragments (the water pass re-sorts far-first for
    *  correct blending - that path is unchanged). */
   private static final Comparator<Mesh> NEAR_FIRST = Comparator.comparingDouble(var0 -> var0.sortDist);
   public int toneMode = 0;
   public final DesignBridge designBridge = new DesignBridge();
   public List<int[]> machines;
   /** ENG-T1: the kit-bake scratch buffer (growable, reused across chunk
    * rebuilds; glBufferData copies so reuse is safe - same contract as
    * vaoUploadBuf). NEVER grows toward the per-frame machine accum: the
    * 524,288-float cap stays untouched, statics leave that buffer entirely. */
   private FloatBuffer kitBakeBuf;
   /** ENG-T1 observe counters, noted into Observe each frame from the two
    * draw lanes (static bake pass + dynamic appendKit remainder). */
   public int kitStaticsDrawn;
   public int kitDynamicsDrawn;
   public int kitDroppedCells;
   /** ENG-T4: sway-marked static cells drawn this frame (observe evidence). */
   public int kitSwayCellsDrawn;
   /** ENG-T1: baked static kit verts currently resident (for VRAM/tri
    * accounting in the trees gate evidence; maintained by bake/free). */
   public long kitStaticVertsLive;
   /** ENG-T4 (SWAY): the Environmental Shear Vector - the authored per-stratum
    * wind direction from strata_layout.json (landforms.hexBenches.windDir,
    * normalized), of the CAMERA's stratum - plus the deterministic wind
    * clock phase. The baked kit sway markers displace along this vector in
    * chunk.vert/shadow.vert; floraSwayAmplitude/driver + structureWindPhase
    * are noted from the static kit pass every frame.
    * Sway marker law: AO slot in (1.5, 6.0) -> amt = (AO - 1.5) * 0.55;
    * wind-axis amplitude = 0.055 * amt blocks. */
   static final float KIT_SWAY_AO_MARKER = 2.4F;
   static final float KIT_SWAY_AMT = (KIT_SWAY_AO_MARKER - 1.5F) * 0.55F;
   static final float KIT_SWAY_WIND_AXIS_AMPLITUDE = 0.055F * KIT_SWAY_AMT;
   private float windDirX = 0.83F;
   private float windDirZ = 0.56F;
   private float windPhase;
   private String windDriverName = "strata_wind:s1";
   private final Map<Long, List<int[]>> kitByChunk = new HashMap<>();
   private final Map<Long, MachineAnim> machineAnims = new HashMap<>();
   private FloatBuffer machineMeshBuf;
   private FloatBuffer entityMeshBuf;
   public List<int[]> ghostList = List.of();
   public List<FallingBlockEntity> fallingBlocks = List.of();
   public final Rtx rtx = new Rtx();
   private Shader chunkShader;
   private Shader waterShader;
   private Shader skyShader;
   private Shader postShader;
   private Shader brightShader;
   private Shader blurShader;
   private Shader hudShader;
   private Shader particleShader;
   private Shader rainShader;
   private int rainVao;
   private float rainClock;
   /** R21 WET SCREEN: accumulated lens wetness 0..1 (rises outdoors in rain,
   * dries out over ~25 s after; read by the post pass as uRainWet). */
   private float rainWetness;
   private float weatherFogMul = 1.0F;
   private final Vector3f rainCamRight = new Vector3f();
   private Shader lineShader;
   private Shader rtShader;
   private Shader denoiseShader;
   private Shader prepassShader;
   private Shader boxPrepassShader;
   private Shader easuShader;
   private Shader rcasShader;
   private Shader shadowProg;
   private Shader gtaoProg;
   private Shader gtaoBlurProg;
   private Shader taaProg;
   private Shader histProg;
   private Shader adaptProg;
   private final Map<Long, Mesh> meshes = new HashMap<>();
   private int fsVao;
   private int sceneFbo;
   private int sceneColor;
   private int sceneDepth;
   private int gbufferFbo;
   private int sceneNormal;
   private int prevDepthFbo;
   private int prevDepthTex;
   private int copyFbo;
   private int copyColor;
   private int copyDepth;
   private int rtFboA;
   private int rtTexA;
   private int rtFboB;
   private int rtTexB;
   private int denoiseTexA;
   private int denoiseTexB;
   private int bloomFboA;
   private int bloomTexA;
   private int bloomFboB;
   private int bloomTexB;
   private int upFbo;
   private int upColor;
   private int sharpFbo;
   private int sharpColor;
   private int postVao;
   private int fboW;
   private int fboH;
   private int sceneW;
   private int sceneH;
   private int rtW;
   private int rtH;
   private int bloomW;
   private int bloomH;
   private int gtaoW;
   private int gtaoH;
   private boolean useRtA = false;
   public final DynamicLights dynamicLights = new DynamicLights();
   private final TimeOfDayPresets.Sample todSample = new TimeOfDayPresets.Sample();
   private final Vector3f groundBounce = new Vector3f(0.24F, 0.21F, 0.17F);
   private final CascadeShadowSystem csm = new CascadeShadowSystem();
   private static final int CSM_CASCADES = 3;
   private int shadowFbo;
   private int shadowTexArray;
   private int shadowSize;
   private final Matrix4f[] csmMatrices = new Matrix4f[]{new Matrix4f(), new Matrix4f(), new Matrix4f()};
   private final float[] csmTexelWorld = new float[3];
   private int aoRawTex;
   private int aoTempTex;
   private int aoBlurTex;
   private final int[] taaFbo = new int[2];
   private final int[] taaColor = new int[2];
   private int taaIndex = 0;
   private int taaDepthFbo;
   private int taaDepthTex;
   private boolean taaHistoryValid = false;
   private long frameIndex = 0L;
   private final Matrix4f prevUnjitteredVP = new Matrix4f();
   private final Matrix4f curUnjitteredVP = new Matrix4f();
   /** v5.9.1 TAA SHAKE FIX: previous frame's JITTERED VP. The resolve must
    * reproject current-jittered-pixels to previous-jittered-pixels; mixing
    * jittered/unjittered spaces leaves a per-frame Halton-varying error of up
    * to half a texel, which reads as continuous edge swimming / "the screen
    * shakes while moving". The v5.8 note below fixed a constant offset but
    * left this varying one. */
   private final Matrix4f prevJitteredVP = new Matrix4f();
   /** v5.8 TAA FIX: inverse of the UNJITTERED current VP. The resolve used to be
    * fed the JITTERED inverse, so every history lookup was off by up to a full
    * pixel - the whole frame wobbled ~1px every frame ("everything keeps
    * shaking"). The TAA shader documents uInvCurVP as the unjittered inverse. */
   private final Matrix4f invUnjitteredVP = new Matrix4f();
   /** v5.8: effective shading direction (sun by day / moon by night), see computeSky. */
   private final Vector3f shadeDir = new Vector3f(0.4F, 0.8F, 0.2F);
   private final Matrix4f jitterProj = new Matrix4f();
   private final Matrix4f invProjJitter = new Matrix4f();
   private int histSSBO;
   private int expoSSBO;
   private int exposureTex;
   /** R38: the PERSISTENT COHERENT read map of expoSSBO's 4-byte telemetry
    * mirror (glBufferStorage + GL_MAP_PERSISTENT|COHERENT). Replaces the
    * per-frame glGetBufferSubData - a full synchronous GPU->CPU pipeline
    * sync that measured 150-480 ms/frame under streaming load on the
    * operator's Intel Arc (the R38 perf log's runEyeAdaptation hitches). */
   private ByteBuffer expoMap;
   public float eyeExposure = 1.0F;
   private int machineVao;
   private int machineVbo;
   private int machineVerts;
   private int entityVao;
   private int entityVbo;
   private int entityVerts;
   private FloatBuffer machineAccumBuf;
   private final int[] crackVao = new int[16];
   private final int[] crackIbo = new int[16];
   private int crackIndexCount = 0;
   private int colTex;
   private final ByteBuffer colData = ByteBuffer.allocateDirect(16777216).order(ByteOrder.nativeOrder());
   private static final int REGION_XZ = 128;
   private static final int REGION_Y = 256;
   private int voxTex;
   private int litTex;
   private int regionMinX = 0;
   private int regionMinZ = 0;
   private final ByteBuffer voxData = ByteBuffer.allocateDirect(4194304).order(ByteOrder.nativeOrder());
   private final ByteBuffer litData = ByteBuffer.allocateDirect(8388608).order(ByteOrder.nativeOrder());
   private long lastRegionCenter = Long.MIN_VALUE;
   private long frame = 0L;
   public double lastCamX = 0.0;
   public double lastCamY = 0.0;
   public double lastCamZ = 0.0;
   private float timeOfDay = 0.25F;
   private final Vector3f sunDir = new Vector3f(0.4F, 0.8F, 0.2F);
   private final Vector3f sunColor = new Vector3f(1.0F, 0.95F, 0.85F);
   private final Vector3f skyAmbient = new Vector3f(0.42F, 0.55F, 0.75F);
   private final Vector3f fogColor = new Vector3f(0.62F, 0.74F, 0.88F);

   /** STAGE-3B gate accessor: the live fog color (caller-owned, no alloc). */
   public void stage3aFogColor(float[] out) {
      out[0] = this.fogColor.x;
      out[1] = this.fogColor.y;
      out[2] = this.fogColor.z;
   }
   private final Vector3f warmLight = new Vector3f(1.0F, 0.62F, 0.3F);
   public int lastTriCount;
   private int drawChunkCount;
   private final Matrix4f proj = new Matrix4f();
   private final Matrix4f view = new Matrix4f();
   private final Matrix4f vp = new Matrix4f();
   private final Matrix4f particleVp = new Matrix4f();
   private final Matrix4f handVp = new Matrix4f();
   private boolean handVpActive;
   private final Matrix4f invVp = new Matrix4f();
   private final Matrix4f prevVp = new Matrix4f();
   private final float[][] frustum = new float[6][4];
   private static final int GL_GPU_MEMORY_INFO_DEDICATED_VRAM_NVX = 36935;
   private static final int GL_GPU_MEMORY_INFO_CURRENT_AVAILABLE_VRAM_NVX = 36937;
   private static final int GL_TEXTURE_FREE_MEMORY_ATI = 16320;
   private int[] gpuQueries;
   private int gpuQueryRing;
   private final boolean[] gpuQStarted = new boolean[12];
   private final IntBuffer gpuQReady = ByteBuffer.allocateDirect(4).order(ByteOrder.nativeOrder()).asIntBuffer();
   private final IntBuffer gpuQValue = ByteBuffer.allocateDirect(4).order(ByteOrder.nativeOrder()).asIntBuffer();
   private final Map<Integer, Integer> vboByVao = new HashMap<>();
   // R39 CME FIX: regionDirty is added-to from the ASYNC gen/light workers
   // (ChunkManager.submitDecorateTask / submitLightTask mark every LIT
   // transition on strata-gen-*) while the render thread iterates + removes
   // in updateRegion. A plain HashSet under concurrent add throws
   // ConcurrentModificationException at HashMap$HashIterator.remove - the
   // crash.log "[frame-crash]" storm, each one aborting Ui.update/render +
   // glfwSwapBuffers (the console never paints, gates never capture, the
   // world freezes for a frame). Same primitive World's GI dirty set already
   // uses (World.voxelDirty): lock-free add from workers, weakly-consistent
   // iteration + Iterator.remove on the main thread. No other Renderer field
   // is touched cross-thread (audited R39-B).
   private final Set<Long> regionDirty = java.util.concurrent.ConcurrentHashMap.newKeySet();
   private final ArrayDeque<Long> rebuildBacklog = new ArrayDeque<>();
   // R38 GI REGION UPLOAD BUDGET (the R38 log's large synchronous
   // glTexSubImage3D stalls): the region-move rebuild used to re-ship the
   // FULL 128x256x128 volume (~28 MB across vox/lit/col/wet) EVERY frame the
   // backlog drained 16 chunks - 4+ consecutive 28 MB synchronous uploads
   // per border crossing. The rebuild now sweeps the 8x8 region slots once
   // each through the SAME bounded 16x256x16 slab path the dirty marks use,
   // sharing the GiUploadPlanner per-frame grant: a loaded+LIT chunk ships
   // its slab fresh from the chunk, an absent chunk ships a ZERO slab (never
   // the previous anchor's 16-block-shifted bytes), and a chunk that lights
   // later enters through markRegionDirty (ChunkManager marks every LIT
   // transition since R38). The sweep cursor survives across frames; a new
   // region anchor resets the done-set and restarts the sweep.
   private final bf.util.LongOpenHashSet regionSlotsDone = new bf.util.LongOpenHashSet();
   private int regionSweepCursor;
   /** R39 (void-patch F2): frames remaining in the post-anchor-move sweep
    * burst (player-adjacent slots re-ship at up to 16 slabs/frame for the
    * first ~5 frames after a region border crossing). */
   private int regionSweepBurstFrames;
   /** R39 (void-patch F2): the 64 GI region slots in CENTER-OUT spiral order
    * (slot 0 = the player's own chunk (4,4), then ring 1, ring 2, ...). Built
    * once at class init; indexed by regionSweepCursor. */
   private static final int[] REGION_SWEEP_ORDER = buildRegionSweepOrder();

   private static int[] buildRegionSweepOrder() {
      int[] order = new int[64];
      int w = 0;
      for (int ring = 0; ring <= 4; ring++) {
         for (int dz = -ring; dz <= ring; dz++) {
            for (int dx = -ring; dx <= ring; dx++) {
               if (Math.max(Math.abs(dx), Math.abs(dz)) == ring) {
                  int sx = 4 + dx;
                  int sz = 4 + dz;
                  if (sx >= 0 && sx < 8 && sz >= 0 && sz < 8) {
                     order[w++] = sz * 8 + sx;
                  }
               }
            }
         }
      }

      // fill any tail defensively (must total 64 unique slots)
      boolean[] seen = new boolean[64];
      for (int i = 0; i < w; i++) {
         seen[order[i]] = true;
      }

      for (int slot = 0; slot < 64 && w < 64; slot++) {
         if (!seen[slot]) {
            order[w++] = slot;
         }
      }

      return order;
   }
   /** R38: slabs shipped by the region sweep + slots zeroed (evidence
    * counters for the perf report / R33BChecks). */
   private long giSweepSlabs;
   private long giSweepZeroSlabs;

   // =====================================================================
   // R33B Ticket 5: dirty-subregion GI uploads (GiUploadPlanner). One
   // 16x256x16 slab per chunk uploads at ~458 KB instead of re-shipping
   // the whole 28 MB volume per dirty chunk; budget 4 chunks/frame;
   // leftovers stay queued, NEVER dropped. BF_GI_FULLUPLOAD=1 reverts.
   // =====================================================================
   private final ByteBuffer subVox = ByteBuffer.allocateDirect(GiUploadPlanner.CHUNK * GiUploadPlanner.HEIGHT * GiUploadPlanner.CHUNK).order(ByteOrder.nativeOrder());
   private final ByteBuffer subLit = ByteBuffer.allocateDirect(GiUploadPlanner.CHUNK * GiUploadPlanner.HEIGHT * GiUploadPlanner.CHUNK * 2).order(ByteOrder.nativeOrder());
   private final ByteBuffer subCol = ByteBuffer.allocateDirect(GiUploadPlanner.CHUNK * GiUploadPlanner.HEIGHT * GiUploadPlanner.CHUNK * 4).order(ByteOrder.nativeOrder());

   // R33C: the wetness region store (RG8, 128x128 = 32 KB) + the 16x16
   // subregion slab (512 B) that rides the SAME Ticket-5 grant.
   private int wetTex;
   private final ByteBuffer wetData = ByteBuffer.allocateDirect(128 * 128 * 2).order(ByteOrder.nativeOrder());
   private final ByteBuffer subWet = ByteBuffer.allocateDirect(16 * 16 * 2).order(ByteOrder.nativeOrder());
   /** R33C: the live weather rain 0..1, latched once per frame where the
    * lens-wetness block reads it, consumed by the chunk + water passes. */
   private float weatherRain;
   private long giSubBytesTotal;
   private long giSubChunksTotal;
   private long giFullUploads;
   public long giSubBytesShipped() { return this.giSubBytesTotal; }
   public long giSubChunksShipped() { return this.giSubChunksTotal; }
   public long giFullUploadCount() { return this.giFullUploads; }
   public float gloom;
   /** R25 (R24 W-E, §5 Axis 2): the held weapon's temper glow 0.00..1.00
   *  (rank x {0, .33, .66, 1.00}), set by Main each frame next to
   *  HandRenderer.heldMk; consumed ONLY by the handVp viewmodel draw. */
   public float heldRefinementGlow;
   // ----------------------------------------------------------------------
   // STAGE-3A: per-stratum atmosphere (UBO binding 2) + the region water curl.
   // The surface fog palette per stratum id [r, g, b, densityMult]:
   //   S1 Overgrown Shelf    #A9C2B8 (mossy shelf haze),  density 1.0
   //   S2 Ashen Foundry      #2E2421 (ash + slag murk),   density 1.6
   //   S3 Abyssal Trench air #46525C (muted overcast slate - the DRAINED /
   //                          above-water trench case; the flooded underwater
   //                          #061626 @ region mult 2.2 branch is UNCHANGED),
   //                          density 2.2
   //   S4 Fractured Spire    #D8E2EE (high thin spire air), density 0.6
   //   S5 Rift Strata        neutral (POST-1.0 stratum; stock look preserved)
   // Under-Shelf (camera Y < 55): #2A343C damp subterranean shadow tint,
   //                          density 1.5 - blended smoothly over Y 55..47.
   private static final float[][] BIOME_FOG_PALETTE = {
      {1.0F, 1.0F, 1.0F, 1.0F},                       // 0: unused
      {0.663F, 0.761F, 0.722F, 1.0F},                // S1
      {0.180F, 0.141F, 0.129F, 1.6F},                // S2
      {0.275F, 0.322F, 0.361F, 2.2F},                // S3 air
      {0.847F, 0.886F, 0.933F, 0.6F},                // S4
      {1.0F, 1.0F, 1.0F, 1.0F},                       // S5 neutral
   };
   private static final float[] UNDER_SHELF_FOG = {0.165F, 0.204F, 0.235F, 1.5F};
   /** The CPU mirror of the shader composite (palette x tod luma) - pushed to
    * the sky shader so the horizon band matches the per-stratum ground fog. */
   private final Vector3f biomeSkyFog = new Vector3f(1.0F, 1.0F, 1.0F);
   /** The resolved region water curl (WaterRegionRegistry curlAmpMs /
    * curlWaveLenM / curlFreqHz at the camera) driving water.frag. */
   private float waterCurlAmp = 0.05F;
   private float waterCurlWaveLen = 48.0F;
   private float waterCurlFreq = 0.06F;

   // ---- STAGE-3A gate probes (windowed GLGate reads these; headless-safe) ----
   /** The live region water curl the water pass renders from (metres). */
   public float liveWaterCurlAmp() {
      return this.waterCurlAmp;
   }

   /** The live region curl wavelength (metres). */
   public float liveWaterCurlWaveLen() {
      return this.waterCurlWaveLen;
   }

   /** The live region curl temporal frequency (Hz). */
   public float liveWaterCurlFreq() {
      return this.waterCurlFreq;
   }

   /** true when the water program resolved every STAGE-3A curl/camera uniform
    * (uCurlAmp / uCurlWaveLen / uCurlFreq / uCamUnder) - i.e. the shader
    * really declares and consumes the region curl wiring. */
   public boolean stage3aWaterCurlWired() {
      return this.waterShader != null
         && this.waterShader.loc("uCurlAmp") != -1
         && this.waterShader.loc("uCurlWaveLen") != -1
         && this.waterShader.loc("uCurlFreq") != -1
         && this.waterShader.loc("uCamUnder") != -1;
   }

   /** true when both fog-bearing programs declare the u_glassAndChamfer
    * channel (.w = the Gloom-ZONE density carrier). */
   public boolean stage3aGlassChamferWired() {
      return this.chunkShader != null && this.chunkShader.loc("u_glassAndChamfer") != -1
         && this.waterShader != null && this.waterShader.loc("u_glassAndChamfer") != -1;
   }

   /** The GL name of the binding-2 biome atmosphere UBO (read-back probe). */
   public int stage3aBiomeUbo() {
      return this.ubo.biomeUboId();
   }

   /** Push the STAGE-3A material scalars vec4: x = the glass-pass flag
    * (mirrors uGlass at the same call sites), y/z = reserved for the
    * post-3A glass/chamfer material channel (pushed as 0 - not yet
    * authored), w = the Gloom-ZONE density (Main.gloomAt: the per-stratum
    * zone exposure 0..1 that drives the fog tint lerp in chunk.frag /
    * water.frag WITHOUT touching UBO bindings 0/1). */
   private void pushGlassChamfer(Shader s, float glass) {
      s.set("u_glassAndChamfer", glass, 0.0F, 0.0F, this.gloom);
   }
   @Deprecated
   private float exposureCurve = 1.0F;
   public final float[] shockwaveOriginTime = new float[4];
   private long profT0;
   private long profSky;
   private long profTerrain;
   private long profWater;
   private long profPost;
   private long profFrameMark;
   private static final boolean GLPROBE = Boolean.getBoolean("strata.glprobe");
   private static final boolean TRACE = Boolean.getBoolean("strata.trace");
   private int blackTex = 0;
   private float lastRtCamX = Float.NaN;
   private float lastRtCamY;
   private float lastRtCamZ;
   private double lastTaaX = Double.NaN;
   private double lastTaaY;
   private double lastTaaZ;
   private float curFogDensity = 2.6E-5F;
   private int lastRtFrame = -100;
   private float lastRtYaw = Float.NaN;
   private float lastRtPitch;
   private boolean regionTouched;
   public int diagMeshed;
   public int diagNonEmpty;
   public int diagVisible;
   private int dynVao;
   private int dynVbo;
   public int ghostForm;
   public int ghostOrient;
   public int ghostHeightSteps;
   public int ghostHeldId;
   public Raycast.Hit ghostHit;
   public boolean ghostUiActive;
   public World ghostWorld;
   private static final float FRAME_DT = 0.016666668F;
   private int whiteTex = 0;
   public int bossArrowSegs;
   private int selVao;
   private int selVbo;

   private static long animKey(int var0, int var1, int var2) {
      return (long)(var0 & 4194303) << 42 | (long)(var1 & 0xFF) << 34 | (long)(var2 & 4194303) & 4294967295L;
   }

   // ---- STRATA 1.0 perf: per-frame scratch, allocated once and refilled ----
   // (was: a native direct-malloc + float[][] per frame in every one of these paths)
   private final FloatBuffer frustumMatBuf = ByteBuffer.allocateDirect(64).order(ByteOrder.nativeOrder()).asFloatBuffer();
   private final float[] frustumMat = new float[16];
   private final float[][] frustumTranspose = new float[4][4];
   private static final int[][] FRUSTUM_PLANES = new int[][]{{0, 1}, {0, -1}, {1, 1}, {1, -1}, {2, 1}, {2, -1}};
   private static final int[] QUAD_ORDER = new int[]{0, 1, 2, 0, 2, 3};
   private FloatBuffer ghostMeshBuf;
   private FloatBuffer buildGhostBuf;
   private final float[][] selectionEdges = new float[12][6];
   private final FloatBuffer selectionBuf = ByteBuffer.allocateDirect(672).order(ByteOrder.nativeOrder()).asFloatBuffer();
   private final float[][] templateSegs = new float[15][6];
   private final FloatBuffer templateBuf = ByteBuffer.allocateDirect(15 * 2 * 7 * 4).order(ByteOrder.nativeOrder()).asFloatBuffer();
   private final float[][] bossArrowLines = new float[3][6];
   private final FloatBuffer bossArrowBuf = ByteBuffer.allocateDirect(168).order(ByteOrder.nativeOrder()).asFloatBuffer();
   private static final int[] RT_DENOISE_STEPS = new int[]{1, 2, 4};
   private static final float[] RT_DENOISE_SIGMA = new float[]{0.006F, 0.012F, 0.02F};
   private static final String[] U_LIGHT_VP = new String[]{"uLightVP[0]", "uLightVP[1]", "uLightVP[2]"};
   private static final String[] CHARGE_BAR_KEYS = new String[]{"charge_bar_1", "charge_bar_2", "charge_bar_3", "charge_bar_4"};
   private final HashMap<String, Float> machineExtraScratch = new HashMap<>();
   private static final Map<String, float[]> THIRD_PERSON_POSE = new HashMap<>();
   private final float[] gloomLightScratch = new float[3];
   private final double[] socketScratchA = new double[3];
   private final double[] socketScratchB = new double[3];
   private final int[][] meshPartsScratch = new int[4][3];
   private FloatBuffer vaoUploadBuf;
   private IntBuffer iboUploadBuf;
   /** STRATA 1.0 metrics: live GL BUFFER objects (VBO+IBO) owned by chunk
    * meshes - makeVao/makeIbo increment, every delete path decrements. */
   public int vboCountLive;
   /** STRATA 1.0 metrics: live GL vertex ARRAY objects - every glGenVertexArrays
    * site increments, every glDeleteVertexArrays path decrements (all sites in
    * this file are wired; none outside it touches VAO creation). */
   public int vaoCountLive;
   /** STRATA 1.0 metrics: live GL TEXTURE objects created by Renderer (region
    * volumes, shadow array, post targets, white/black fillers). The Atlas /
    * Particles / Shader-owned textures live in their own classes and are
    * intentionally NOT counted here (kept trivially separable). */
   public int texCountLive;

   /** STRATA 1.0 metrics: F3 overlay hook - live chunk-mesh GL buffer count. */
   public int vboCount() {
      return this.vboCountLive;
   }

   /** STRATA 1.0 metrics: live GL vertex-array-object count (see vaoCountLive). */
   public int vaoCount() {
      return this.vaoCountLive;
   }

   /** STRATA 1.0 metrics: live Renderer-owned GL texture count (see texCountLive). */
   public int texCount() {
      return this.texCountLive;
   }

   public int kitCellCount() {
      int var1 = 0;

      for (List var3 : this.kitByChunk.values()) {
         var1 += var3.size();
      }

      return var1;
   }

   public int dynamicLightsCount() {
      return this.dynamicLights.count;
   }

   private static float halton(int var0, int var1) {
      float var2 = 1.0F;
      float var3 = 0.0F;

      while (var0 > 0) {
         var2 /= (float)var1;
         var3 += var2 * (float)(var0 % var1);
         var0 /= var1;
      }

      return var3;
   }

   public Renderer() {
      this.particles = new Particles(this.atlas);
   }

   public void init() {
      this.init(null);
   }

   public void init(BootProgress var1) {
      step(var1, "BLOCK ATLAS BAKE", 24);
      this.atlas.bake(BlockRegistry.get());
      this.atlas.upload();
      this.chunkShader = new Shader("chunk");
      step(var1, "SHADERS 1/20 - CHUNK", 24);
      this.waterShader = new Shader("water");
      step(var1, "SHADERS 2/20 - WATER", 24);
      this.skyShader = new Shader("sky");
      step(var1, "SHADERS 3/20 - SKY", 24);
      this.postShader = new Shader("post");
      step(var1, "SHADERS 4/20 - POST", 24);
      this.brightShader = new Shader("bright");
      step(var1, "SHADERS 5/20 - BRIGHT", 24);
      this.blurShader = new Shader("blur");
      step(var1, "SHADERS 6/20 - BLUR", 24);
      this.hudShader = new Shader("hud");
      step(var1, "SHADERS 7/20 - HUD", 24);
      this.particleShader = new Shader("particle");
      this.rainShader = new Shader("rain");
      this.rainVao = GL45C.glGenVertexArrays();
      this.vaoCountLive++;
      step(var1, "SHADERS 8/20 - PARTICLE", 24);
      this.lineShader = new Shader("line");
      step(var1, "SHADERS 9/20 - LINE", 24);
      this.rtShader = new Shader("rt", 'c');
      step(var1, "SHADERS 10/20 - RT (COMPUTE)", 24);
      this.denoiseShader = new Shader("rt_denoise", 'c');
      step(var1, "SHADERS 11/20 - DENOISE", 24);
      this.prepassShader = new Shader("prepass");
      step(var1, "SHADERS 12/20 - PREPASS", 24);
      this.boxPrepassShader = new Shader("boxprepass");
      step(var1, "SHADERS 13/20 - BOXPREPASS", 24);
      this.easuShader = new Shader("easu");
      step(var1, "SHADERS 14/20 - EASU", 24);
      this.rcasShader = new Shader("rcas");
      step(var1, "SHADERS 15/20 - RCAS", 24);
      this.shadowProg = new Shader("shadow");
      step(var1, "SHADERS 16/20 - SHADOW", 24);
      this.gtaoProg = new Shader("gtao", 'c');
      step(var1, "SHADERS 17/20 - GTAO", 24);
      this.gtaoBlurProg = new Shader("gtao_blur", 'c');
      step(var1, "SHADERS 18/20 - GTAO BLUR", 24);
      this.taaProg = new Shader("taa");
      step(var1, "SHADERS 19/20 - TAA", 24);
      this.histProg = new Shader("eye_histogram", 'c');
      step(var1, "SHADERS 20/20 - HISTOGRAM", 24);
      this.adaptProg = new Shader("eye_adapt", 'c');
      step(var1, "EYE ADAPTATION", 24);
      step(var1, "FULLSCREEN QUAD + REGION TEXTURES", 24);
      this.fsVao = GL45C.glGenVertexArrays();
      this.vaoCountLive++;
      int var2 = GL45C.glGenBuffers();
      this.vboCountLive++;
      GL45C.glBindVertexArray(this.fsVao);
      GL45C.glBindBuffer(34962, var2);
      FloatBuffer var3 = ByteBuffer.allocateDirect(24).order(ByteOrder.nativeOrder()).asFloatBuffer();
      var3.put(new float[]{-1.0F, -1.0F, 3.0F, -1.0F, -1.0F, 3.0F}).flip();
      GL45C.glBufferData(34962, var3, 35044);
      GL45C.glEnableVertexAttribArray(0);
      GL45C.glVertexAttribPointer(0, 2, 5126, false, 8, 0L);
      GL45C.glBindBuffer(34962, 0);
      GL45C.glBindVertexArray(0);
      this.voxTex = GL45C.glGenTextures();
      this.texCountLive++;
      GL45C.glBindTexture(32879, this.voxTex);
      GL45C.glTexImage3D(32879, 0, 33330, 128, 256, 128, 0, 36244, 5121, (ByteBuffer)null);
      GL45C.glTexParameteri(32879, 10241, 9728);
      GL45C.glTexParameteri(32879, 10240, 9728);
      this.litTex = GL45C.glGenTextures();
      this.texCountLive++;
      GL45C.glBindTexture(32879, this.litTex);
      GL45C.glTexImage3D(32879, 0, 33323, 128, 256, 128, 0, 33319, 5121, (ByteBuffer)null);
      GL45C.glTexParameteri(32879, 10241, 9729);
      GL45C.glTexParameteri(32879, 10240, 9729);
      GL45C.glTexParameteri(32879, 10242, 33071);
      GL45C.glTexParameteri(32879, 10243, 33071);
      GL45C.glTexParameteri(32879, 32882, 33071);
      this.colTex = GL45C.glGenTextures();
      this.texCountLive++;
      GL45C.glBindTexture(32879, this.colTex);
      GL45C.glTexImage3D(32879, 0, 32856, 128, 256, 128, 0, 6408, 5121, (ByteBuffer)null);
      GL45C.glTexParameteri(32879, 10241, 9728);
      GL45C.glTexParameteri(32879, 10240, 9728);
      // R33C: the rain-wetness region texture (R = column wetness,
      // G = puddle depth; 128x128, region-anchored like the GI volumes).
      this.wetTex = GL45C.glGenTextures();
      this.texCountLive++;
      GL45C.glBindTexture(3553, this.wetTex);
      GL45C.glTexImage2D(3553, 0, 33323, 128, 128, 0, 33319, 5121, (ByteBuffer)null);
      GL45C.glTexParameteri(3553, 10241, 9728);
      GL45C.glTexParameteri(3553, 10240, 9728);
      GL45C.glTexParameteri(3553, 10242, 33071);
      GL45C.glTexParameteri(3553, 10243, 33071);
      GL45C.glBindTexture(32879, 0);
      step(var1, "CRACK MESHES + PARTICLES", 24);
      this.buildCrackMeshes();
      this.particles.init();
      step(var1, "PHASE 7 GPU RESOURCES (CSM/GTAO/TAA)", 24);
      this.initPhase7();
      step(var1, "GPU TELEMETRY QUERIES", 24);
      String var4 = GL45C.glGetString(7937);
      this.gpuName = var4 == null ? "?" : var4;
      String var5 = GL45C.glGetString(7936);
      this.glVendor = var5 == null ? "?" : var5;
      String var6 = GL45C.glGetString(7938);
      this.glVersion = var6 == null ? "?" : var6;

      try {
         GLCapabilities var7 = GL.getCapabilities();
         if (var7.GL_NVX_gpu_memory_info) {
            IntBuffer var8 = ByteBuffer.allocateDirect(16).order(ByteOrder.nativeOrder()).asIntBuffer();
            GL45C.glGetIntegerv(36935, var8);
            this.vramTotalMb = var8.get(0) >> 20;
            var8.clear();
            GL45C.glGetIntegerv(36937, var8);
            this.vramUsedMb = Math.max(0, this.vramTotalMb - (var8.get(0) >> 20));
         }
         // STAGE-3A: the ATI_meminfo branch previously issued
         // glGetIntegerv(GL_TEXTURE_FREE_MEMORY_ATI) and then threw the
         // answer away (both fields were overwritten with -1 below). On
         // Mesa/llvmpipe that stray query raised the ONE GL debug error that
         // flipped every gate run to RESULT: FAIL. A query whose result is
         // discarded is deleted, not guarded - the fields keep their honest
         // "unknown" values either way.
      } catch (Exception var9) {
      }

      this.gpuQueries = new int[12];
      GL45C.glGenQueries(this.gpuQueries);
   }

   private static void step(BootProgress var0, String var1, int var2) {
      if (var0 != null) {
         var0.bootStep(var1, var2);
      }
   }

   private void gpuTimeBegin(int var1) {
      if (this.gpuQueries != null && this.gpuQueries.length >= 12) {
         int var2 = var1 * 3 + this.gpuQueryRing;
         int var3 = var1 * 3 + (this.gpuQueryRing + 2) % 3;
         if (this.gpuQStarted[var3]) {
            try {
               this.gpuQReady.clear();
               GL45C.glGetQueryObjectiv(this.gpuQueries[var3], 34919, this.gpuQReady);
               if (this.gpuQReady.get(0) != 0) {
                  this.gpuQValue.clear();
                  GL45C.glGetQueryObjectiv(this.gpuQueries[var3], 34918, this.gpuQValue);
                  double var4 = (double)this.gpuQValue.get(0) / 1000000.0;
                  if (var1 == 0) {
                     this.gpuTerrainMs = var4;
                  } else if (var1 == 1) {
                     this.gpuWaterMs = var4;
                  } else {
                     this.gpuPostMs = var4;
                  }
               }
            } catch (Exception var6) {
            }
         }

         this.gpuQStarted[var2] = true;
         GL45C.glBeginQuery(35007, this.gpuQueries[var2]);
      }
   }

   private void gpuTimeEnd() {
      GL45C.glEndQuery(35007);
   }

   /** STRATA-1.0.1 SHADOW QUALITY (real tier): reallocates the 3-layer CSM
    * texture array. LOW=1024, HIGH=2048 (engine default), ULTRA=4096. Software
    * GL (llvmpipe) is clamped to 1024. No-op when the size is unchanged, so
    * the every-apply() Settings path never causes churn.
    * PRE-INIT GUARD (the black-screen bug this fixed): Settings.apply() runs
    * at Main-boot BEFORE renderer.init() -> shadowFbo is still 0 there, and
    * binding framebuffer 0 + glDrawBuffer(GL_NONE) poisoned the DEFAULT
    * framebuffer so every final draw went to the void (GLGate uiprod caught
    * it: 100% black captures on a tree whose logic checks all passed, while
    * the shipped build captured 59k colors under the same harness). Before
    * init the tier is only REMEMBERED; initPhase7 materializes it. */
   private int pendingShadowSize;

   public void setShadowSize(int size) {
      int s = Math.max(512, size);
      if (this.softwareGL) {
         s = Math.min(s, 1024);
      }

      if (this.shadowFbo == 0) {
         // renderer.init() has not built the GL state yet - stash the tier
         this.pendingShadowSize = s;
         return;
      }

      if (s == this.shadowSize && this.shadowTexArray != 0) {
         return;
      }

      if (this.shadowTexArray != 0) {
         GL45C.glDeleteTextures(this.shadowTexArray);
         this.texCountLive--;
      }

      this.shadowSize = s;
      this.shadowTexArray = GL45C.glGenTextures();
      this.texCountLive++;
      GL45C.glBindTexture(35866, this.shadowTexArray);
      GL45C.glTexStorage3D(35866, 1, 33190, s, s, 3);
      GL45C.glTexParameteri(35866, 10241, 9729);
      GL45C.glTexParameteri(35866, 10240, 9729);
      GL45C.glTexParameteri(35866, 34892, 34894);
      GL45C.glTexParameteri(35866, 34893, 515);
      GL45C.glTexParameteri(35866, 10242, 33069);
      GL45C.glTexParameteri(35866, 10243, 33069);
      GL45C.glTexParameterfv(35866, 4100, new float[]{1.0F, 1.0F, 1.0F, 1.0F});
      GL45C.glBindFramebuffer(36160, this.shadowFbo);
      GL45C.glFramebufferTextureLayer(36160, 36096, this.shadowTexArray, 0, 0);
      GL45C.glDrawBuffer(0);
      GL45C.glReadBuffer(0);
      GL45C.glBindFramebuffer(36160, 0);
   }

   /** current shadow resolution (F3/DIAG + tests read it). */
   public int shadowSize() {
      return this.shadowSize;
   }

   private void gpuRingNext() {
      this.gpuQueryRing = (this.gpuQueryRing + 1) % 3;
   }

   private void initPhase7() {
      // STRATA-1.0.1: honor the tier Settings.apply() staged BEFORE init (the
      // pre-init setShadowSize guard stashed it); 0 = the engine default.
      this.shadowSize = this.pendingShadowSize > 0
         ? this.pendingShadowSize
         : (this.softwareGL ? 1024 : 2048);
      this.shadowFbo = GL45C.glGenFramebuffers();
      this.shadowTexArray = GL45C.glGenTextures();
      this.texCountLive++;
      GL45C.glBindTexture(35866, this.shadowTexArray);
      GL45C.glTexStorage3D(35866, 1, 33190, this.shadowSize, this.shadowSize, 3);
      GL45C.glTexParameteri(35866, 10241, 9729);
      GL45C.glTexParameteri(35866, 10240, 9729);
      GL45C.glTexParameteri(35866, 34892, 34894);
      GL45C.glTexParameteri(35866, 34893, 515);
      GL45C.glTexParameteri(35866, 10242, 33069);
      GL45C.glTexParameteri(35866, 10243, 33069);
      GL45C.glTexParameterfv(35866, 4100, new float[]{1.0F, 1.0F, 1.0F, 1.0F});
      GL45C.glBindFramebuffer(36160, this.shadowFbo);
      GL45C.glFramebufferTextureLayer(36160, 36096, this.shadowTexArray, 0, 0);
      GL45C.glDrawBuffer(0);
      GL45C.glReadBuffer(0);
      GL45C.glBindFramebuffer(36160, 0);
      this.expoSSBO = GL45C.glGenBuffers();
      this.vboCountLive++;
      GL45C.glBindBuffer(37074, this.expoSSBO);
      // R38: immutable storage + PERSISTENT COHERENT read map. glBufferStorage
      // flags: 0x0100 DYNAMIC_STORAGE (allows the SubData zero-fill) | 0x0001
      // MAP_READ | 0x0040 MAP_PERSISTENT | 0x0080 MAP_COHERENT. The buffer
      // keeps its SSBO binding-1 semantics for eye_adapt.comp's expoOut
      // write; the CPU reads the telemetry mirror as plain memory after the
      // dispatch tail's GL_CLIENT_MAPPED_BARRIER_BIT. Replaces glBufferData+
      // a per-frame glGetBufferSubData - that readback was a full synchronous
      // GPU->CPU pipeline sync measuring 150-480 ms under streaming load
      // (the R38 perf log's runEyeAdaptation hitches).
      GL45C.glBufferStorage(37074, 4L, 0x0100 | 0x0001 | 0x0040 | 0x0080);
      ByteBuffer var1 = ByteBuffer.allocateDirect(4).order(ByteOrder.nativeOrder());
      GL45C.glBufferSubData(37074, 0L, var1);
      this.expoMap = GL45C.glMapBufferRange(37074, 0L, 4L, 0x0001 | 0x0040 | 0x0080);
      if (this.expoMap == null) {
         // NO fallback to a synchronous readback: the mirror is telemetry
         // only (the post pass reads the exposure from exposureTex
         // GPU-side), so a refused map just holds the last known value.
         System.err.println("[r38] expoSSBO persistent map refused - eye telemetry disabled (rendering unaffected)");
      }
      GL45C.glBindBuffer(37074, 0);
      this.histSSBO = GL45C.glGenBuffers();
      this.vboCountLive++;
      GL45C.glBindBuffer(37074, this.histSSBO);
      GL45C.glBufferData(37074, 256L, 35050);
      ByteBuffer var2 = ByteBuffer.allocateDirect(256).order(ByteOrder.nativeOrder());
      GL45C.glBufferSubData(37074, 0L, var2);
      GL45C.glBindBuffer(37074, 0);
      this.exposureTex = GL45C.glGenTextures();
      this.texCountLive++;
      GL45C.glBindTexture(3553, this.exposureTex);
      ByteBuffer var3 = ByteBuffer.allocateDirect(4).order(ByteOrder.nativeOrder());
      var3.putFloat(1.0F).flip();
      GL45C.glTexImage2D(3553, 0, 33326, 1, 1, 0, 6403, 5126, var3);
      GL45C.glTexParameteri(3553, 10241, 9728);
      GL45C.glTexParameteri(3553, 10240, 9728);
      GL45C.glTexParameteri(3553, 10242, 33071);
      GL45C.glTexParameteri(3553, 10243, 33071);
      GL45C.glBindTexture(3553, 0);
   }

   private void buildCrackMeshes() {
      int var1 = BlockRegistry.crackBase();
      if (var1 >= 0) {
         float[][] var2 = new float[][]{
            {0.0F, 1.0F, 0.0F, 0.0F, 1.0F, 1.0F, 1.0F, 1.0F, 1.0F, 1.0F, 1.0F, 0.0F},
            {0.0F, 0.0F, 0.0F, 1.0F, 0.0F, 0.0F, 1.0F, 0.0F, 1.0F, 0.0F, 0.0F, 1.0F},
            {1.0F, 0.0F, 0.0F, 0.0F, 0.0F, 0.0F, 0.0F, 1.0F, 0.0F, 1.0F, 1.0F, 0.0F},
            {0.0F, 0.0F, 1.0F, 1.0F, 0.0F, 1.0F, 1.0F, 1.0F, 1.0F, 0.0F, 1.0F, 1.0F},
            {0.0F, 0.0F, 0.0F, 0.0F, 0.0F, 1.0F, 0.0F, 1.0F, 1.0F, 0.0F, 1.0F, 0.0F},
            {1.0F, 0.0F, 1.0F, 1.0F, 0.0F, 0.0F, 1.0F, 1.0F, 0.0F, 1.0F, 1.0F, 1.0F}
         };
         float[][] var3 = new float[][]{
            {0.0F, 0.0F, 0.0F, 1.0F, 1.0F, 1.0F, 1.0F, 0.0F},
            {0.0F, 0.0F, 1.0F, 0.0F, 1.0F, 1.0F, 0.0F, 1.0F},
            {0.0F, 0.0F, 1.0F, 0.0F, 1.0F, 1.0F, 0.0F, 1.0F},
            {0.0F, 0.0F, 1.0F, 0.0F, 1.0F, 1.0F, 0.0F, 1.0F},
            {0.0F, 0.0F, 1.0F, 0.0F, 1.0F, 1.0F, 0.0F, 1.0F},
            {0.0F, 0.0F, 1.0F, 0.0F, 1.0F, 1.0F, 0.0F, 1.0F}
         };
         float[][] var4 = new float[][]{
            {0.0F, 1.0F, 0.0F}, {0.0F, -1.0F, 0.0F}, {0.0F, 0.0F, -1.0F}, {0.0F, 0.0F, 1.0F}, {-1.0F, 0.0F, 0.0F}, {1.0F, 0.0F, 0.0F}
         };
         this.crackIndexCount = 36;

         for (int var5 = 0; var5 < 10; var5++) {
            float[] var6 = new float[312];
            int var7 = 0;

            for (int var8 = 0; var8 < 6; var8++) {
               for (int var9 = 0; var9 < 4; var9++) {
                  float var10 = var2[var8][var9 * 3] * 1.004F - 0.002F;
                  float var11 = var2[var8][var9 * 3 + 1] * 1.004F - 0.002F;
                  float var12 = var2[var8][var9 * 3 + 2] * 1.004F - 0.002F;
                  var6[var7++] = var10;
                  var6[var7++] = var11;
                  var6[var7++] = var12;
                  var6[var7++] = var3[var8][var9 * 2];
                  var6[var7++] = var3[var8][var9 * 2 + 1];
                  var6[var7++] = (float)(var1 + var5);
                  var6[var7++] = var4[var8][0];
                  var6[var7++] = var4[var8][1];
                  var6[var7++] = var4[var8][2];
                  var6[var7++] = 1.0F;
                  var6[var7++] = 0.0F;
                  var6[var7++] = 1.0F;
                  var6[var7++] = 0.0F;
               }
            }

            int[] var26 = new int[36];

            for (int var27 = 0; var27 < 6; var27++) {
               int var29 = var27 * 4;
               var26[var27 * 6] = var29;
               var26[var27 * 6 + 1] = var29 + 1;
               var26[var27 * 6 + 2] = var29 + 2;
               var26[var27 * 6 + 3] = var29;
               var26[var27 * 6 + 4] = var29 + 2;
               var26[var27 * 6 + 5] = var29 + 3;
            }

            int var28 = GL45C.glGenVertexArrays();
            this.vaoCountLive++;
            int var30 = GL45C.glGenBuffers();
            this.vboCountLive++;
            GL45C.glBindVertexArray(var28);
            GL45C.glBindBuffer(34962, var30);
            FloatBuffer var31 = ByteBuffer.allocateDirect(var7 * 4).order(ByteOrder.nativeOrder()).asFloatBuffer();
            var31.put(var6, 0, var7).flip();
            GL45C.glBufferData(34962, var31, 35044);
            VertexFormat.applyChunkLayout();
            int var32 = GL45C.glGenBuffers();
            this.vboCountLive++;
            GL45C.glBindBuffer(34963, var32);
            IntBuffer var13 = ByteBuffer.allocateDirect(144).order(ByteOrder.nativeOrder()).asIntBuffer();
            var13.put(var26).flip();
            GL45C.glBufferData(34963, var13, 35044);
            GL45C.glBindVertexArray(0);
            GL45C.glBindBuffer(34962, 0);
            GL45C.glBindBuffer(34963, 0);
            this.vboByVao.put(var28, var30);
            this.crackVao[var5] = var28;
            this.crackIbo[var5] = var32;
         }
      }
   }

   private void collectKitCells(Chunk var1) {
      ArrayList var2 = null;
      byte[] var3 = var1.blocks;
      int var4 = var1.cx * 16;
      int var5 = var1.cz * 16;
      int var6 = 0;

      for (int var7 = var3.length; var6 < var7; var6++) {
         int var8 = var3[var6] & 255;
         if (var8 != 0) {
            if ((var8 < 126 || var8 > 129) && var8 != 229) {
               BlockRegistry.Def var9 = BlockRegistry.get().def(var8);
               if (var9 == null || var9.renderType != 3) {
                  continue;
               }
            }

            int var13 = var6 & 15;
            int var10 = var6 >> 4 & 15;
            int var11 = var6 >> 8;
            if (var2 == null) {
               var2 = new ArrayList();
            }

            int var12 = var1.getShape(var13, var11, var10) >> 6 & 63;
            var2.add(new int[]{var4 + var13, var11, var5 + var10, var8, var12});
         }
      }

      if (var2 == null) {
         this.kitByChunk.remove(Chunk.key(var1.cx, var1.cz));
      } else {
         this.kitByChunk.put(Chunk.key(var1.cx, var1.cz), var2);
      }
   }

   // =====================================================================
   // ENG-T1 (KIT OPTION A): STATIC KIT BAKE
   //
   // Measured BEFORE (KitBudgetProbe, seed 1337 r8, 4 probe runs): the
   // per-frame accum holds 524,288 floats; the loaded world's kit population
   // needs 30,322,266 (57.8x); the append loops BREAK at capacity silently,
   // machines first, nature last -> 389/16,200 cells drawn (2.4%), 15,868
   // canopy/flora cells dropped EVERY FRAME (98%), and kitByChunk is a
   // HashMap iterated whole with no frustum or distance cull, so the
   // "winning subset" reshuffles as the player moves and canopies pop in
   // and out. NO STYLE FIX IS VISIBLE UNTIL THIS IS FIXED - a perfectly
   // authored block tree still loses 98% of its canopy.
   //
   // THE FIX (Option A, the R15 diagnostic's own recommendation): bake each
   // chunk's STATIC kit geometry ONCE at chunk-mesh rebuild into its own
   // persistent VBO - same 13-float vertex format, same accum/chunk shader,
   // frustum/distance culled like chunk geometry (it rides the SAME
   // visibleList walk). The per-frame accum keeps ONLY animated machines.
   // The 524,288-float cap is NOT grown (option B was the P0.3 symptom
   // class). Frustum+distance priority is inherent to the visible list.
   // =====================================================================

   /** Does this kit cell animate PER FRAME and therefore stay on the dynamic
    * accum? Everything else bakes. Measured against the LIVE render paths
    * (a model HAVING a looping clip is not enough - the clip must actually
    * RUN):
    *  (a) machines.json machines (machineDef != null): the per-frame machine
    *      pass plays their clips, power glow, brownout flicker and visualScale
    *      (visibleMachinesInto(160m) spans the whole loaded radius);
    *  (b) grid blocks the machine pass drives WHEN WIRED into an electrical
    *      network: hydro_turbine's rotor (118, head-pressure speed) and
    *      relay_pylon's glow (119, delivered power) - both animate only as
    *      knownCells members. Unwired ones have been STATIC in the live
    *      render since R1 (the switch cases never ran for them; the old
    *      appendKit drew them at constant glow 1.0), so they bake.
    * NOT dynamic: the flora prop models with authored looping clips
    * (tree_sluice_cedar_s wind_rustle, reed_sway, ...) - the kit lane never
    * evaluates clips (appendKit/appendModel pass pose=null), so baking them
    * is bit-exact with what the dynamic lane drew; their sway ships via the
    * ENG-T4 shader time term instead. */
   private boolean kitCellDynamic(World var1, int var2, int var3, int var4x, int var5y, int var6z) {
      if (var1 != null && var1.electrical != null) {
         if (var1.electrical.machineDef(var2) != null) {
            return true;
         }

         if ((var2 == 118 || var2 == 119)
            && var1.electrical.knownCells.containsKey(ElectricalSystem.key(var4x, var5y, var6z))) {
            return true;
         }
      }

      return false;
   }

   /** ENG-T1: how many world-Y blocks a kit model can extend above its cell
   * origin - bounds the chunk mesh so frustum culling never clips a crown
   * the opaque mesher never saw. Flora meshes declare h in px (16 px = 1 m);
   * boxmodels report their tallest cuboid top (rotated bounds included).
   * Over-extension is safe (only culling generosity), under is not. */
   private final HashMap<String, Float> kitYExtentCache = new HashMap<>();

   private float kitModelYExtent(String var1) {
      Float var2 = this.kitYExtentCache.get(var1);
      if (var2 != null) {
         return var2;
      } else {
         float var3 = 1.0F;
         FloraMesh var4 = this.designBridge.floraMesh(var1);
         if (var4 != null) {
            var3 = Math.max(1.0F, (float)Math.ceil((double)((float)var4.h / 16.0F)));
         } else {
            DesignBridge.Model var5 = this.designBridge.modelForRender(var1);
            float var6 = 0.0F;
            if (var5 != null) {
               for (DesignBridge.Cuboid var8 : var5.cuboids) {
                  DesignBridge.ensureBoundsPublic(var8);
                  var6 = (float)Math.max((double)var6, Math.max(var8.to[1], var8.rTo != null ? var8.rTo[1] : var8.to[1]));
               }
            }

            var3 = Math.max(1.0F, (float)Math.ceil((double)(var6 / 16.0)));
         }

         this.kitYExtentCache.put(var1, var3);
         return var3;
      }
   }

   /** ENG-T1 (KIT OPTION A): bake this chunk's static kit cells into the
    * chunk's persistent kit VBO. Runs ONCE per chunk-mesh rebuild (same
    * lifecycle as the chunk mesher: block edits mark the chunk dirty, the
    * rebuild re-bakes). Mirrors appendKit's exact resolution/emission
    * (kitModelKey, pod hull selection, flora-mesh lane, kit yaw, chunk light
    * sampling) so the baked geometry is byte-identical to what the dynamic
    * lane wrote for the same cells - the only change is WHERE it lives. */
   private void bakeKitMesh(World var1, Chunk var2) {
      long var3 = Chunk.key(var2.cx, var2.cz);
      Mesh var5 = this.meshes.get(var3);
      List<int[]> var6 = this.kitByChunk.get(var3);
      if (var5 == null) {
         return;
      }

      // no statics (or no kit cells at all): free any previous bake, done
      int var7 = 0;
      if (var6 != null) {
         for (int[] var9 : var6) {
            if (!this.kitCellDynamic(var1, var9[3], var9.length > 4 ? var9[4] : 0, var9[0], var9[1], var9[2])) {
               var7 += this.modelFloatNeed(kitModelKey(var9[3], var9.length > 4 ? var9[4] : 0));
            }
         }
      }

      if (var7 == 0) {
         this.freeKitMeshParts(var5);
         return;
      }

      try {
         this.kitBakeBuf = this.ensureBuffer(this.kitBakeBuf, var7);
         FloatBuffer var10 = this.kitBakeBuf;
         var10.clear();
         int var11 = 0;
         int var11cells = 0;
         int var11sway = 0;
         int var12minY = Integer.MAX_VALUE;
         int var13maxY = Integer.MIN_VALUE;

         for (int[] var14 : var6) {
            int var15 = var14[0];
            int var16 = var14[1];
            int var17 = var14[2];
            int var18 = var14[3];
            int var19 = var14.length > 4 ? var14[4] : 0;
            if (this.kitCellDynamic(var1, var18, var19, var15, var16, var17)) {
               continue;
            }

            // appendKit's resolution, verbatim
            String var20 = kitModelKey(var18, var19);
            if (var18 == Blocks.ORBITAL_LOOT_POD) {
               int var21p = var19 >= 1 && var19 <= 10 ? var19 : bf.world.DropPodBlockEntity.podIdFor(var1 != null ? var1.seed : 1337L, var15, var16, var17);
               var20 = bf.world.DropPodBlockEntity.modelFor(var21p);
            }

            if (var20 == null) {
               continue;
            }

            int var22lx = var15 - var2.cx * 16;
            int var23lz = var17 - var2.cz * 16;
            if (var22lx < 0 || var22lx > 15 || var23lz < 0 || var23lz > 15) {
               continue;
            }

            // liveness is by construction here (the cells came from this
            // chunk's own blocks array); light sampled from the chunk's own
            // arrays - the same values world.getSky/getBlk return for the
            // same column while this chunk owns it
            float var24 = Math.min(1.0F, (float)(var16 + 1 < 256 ? var2.getSky(var22lx, var16 + 1, var23lz) : 15) / 15.0F + 0.06F);
            float var25 = Math.min(1.0F, (float)(var16 + 1 < 256 ? var2.getBlk(var22lx, var16 + 1, var23lz) : 0) / 15.0F);
            float var26 = var1 != null
               ? this.kitYaw(var1, var15, var16, var17, var18, var19)
               : (var19 > 0 ? (float)(var19 & 3) * 90.0F : kitYawNoWorld(var15, var17));
            int var27;
            int varCellStart = var11;
            if (this.designBridge.isFloraMesh(var20)) {
               var27 = this.designBridge.appendFloraMesh(var10, var20, (float)var15, (float)var16, (float)var17, var24, var25, var26);
            } else {
               var27 = this.designBridge.appendModel(var10, var20, (float)var15, (float)var16, (float)var17, 1.0F, var24, var25, var26, null, 1.0F);
            }

            if (var27 > 0) {
               // ENG-T4 (SWAY): canopy bends, trunks stay rigid. Sway-eligible
               // cells (flora meshes, flora_prop carriers, and kit blocks whose
               // structure provenance IS a tree) get the AO-slot sway marker;
               // the shader time term (driven by the Environmental Shear
               // Vector) does the actual bending. Non-tree kit (industrial
               // plates, rubble, mag-rail on buildings) stays rigid.
               if (this.kitCellSways(var1, var18, var19, var20, var15, var16, var17)) {
                  for (int varV = varCellStart * 13 + 10; varV < var11 * 13 + 10 + var27 * 13; varV += 13) {
                     var10.put(varV, KIT_SWAY_AO_MARKER);
                  }
                  var11sway++;
               }
               var11 += var27;
               var11cells++;
               var12minY = Math.min(var12minY, var16);
               var13maxY = Math.max(var13maxY, var16 + (int)this.kitModelYExtent(var20));
            }
         }

         if (var11 == 0) {
            this.freeKitMeshParts(var5);
            return;
         }

         var10.flip();
         // build-new-then-swap (the v5.6.1 upload contract)
         int var28 = GL45C.glGenVertexArrays();
         this.vaoCountLive++;
         int var29 = GL45C.glGenBuffers();
         this.vboCountLive++;
         GL45C.glBindVertexArray(var28);
         GL45C.glBindBuffer(34962, var29);
         GL45C.glBufferData(34962, var10, 35044);
         VertexFormat.applyChunkLayout();
         GL45C.glBindBuffer(34962, 0);
         GL45C.glBindVertexArray(0);
         this.freeKitMeshParts(var5);
         var5.kitVao = var28;
         var5.kitVbo = var29;
         var5.kitVerts = var11;
         var5.kitCells = var11cells;
         this.kitStaticVertsLive += (long)var11;
         this.vboByVao.put(var28, var29);
         // the frustum box must contain geometry the opaque mesher never
         // saw (chunkVisible tests minY/maxY per plane)
         var5.minY = Math.min(var5.minY, (float)var12minY - 0.5F);
         var5.maxY = Math.max(var5.maxY, (float)var13maxY + 0.5F);
      } catch (Throwable var30) {
         System.err.println("[render] kit bake failed for chunk " + var2.cx + "," + var2.cz + " - statics retry next rebuild: " + var30);
         var30.printStackTrace();
         this.freeKitMeshParts(var5);
      }
   }

   /** ENG-T4: does this baked kit cell SWAY? Three measured classes:
    *  (a) organic flora MESH species (strata.flora.v1 - ferns/shrubs);
    *  (b) flora_prop carriers (241 - the boxmodel ground flora band);
    *  (c) kit blocks STAMPED BY A TREE: RegionFlora.provenanceAt answers
    *      which JSON model placed this cell (memoized, bake-time only);
    *      provenance starting "tree_" = crown -> sway. Industrial usage of
    *      the same blocks (mag-rail on machines, rubble on ruins) has no
    *      tree provenance -> rigid, exactly the canopy-vs-structure split.
    * Trunks never reach this path at all (renderType 0 -> chunk mesher),
    * so "canopy bends; trunks stay rigid" holds by construction. */
   private boolean kitCellSways(World var1, int var2, int var3, String var4key, int var5x, int var6y, int var7z) {
      if (var2 == Blocks.FLORA_PROP) {
         return true;
      }

      if (this.designBridge.isFloraMesh(var4key)) {
         return true;
      }

      if (var2 == Blocks.MAG_RAIL_PLATE) {
         return false;
      }

      if (var1 != null && var1.gen != null && var1.gen.regionFlora != null) {
         String var8 = var1.gen.regionFlora.provenanceAt(var5x, var6y, var7z);
         return var8 != null && var8.startsWith("tree_");
      }

      return false;
   }

   /** ENG-T1: worldless kit-yaw fallback (position hash only - the masonry
    * peek on id 128 needs a World; callers without one keep the hash lane,
    * which is what appendKit produced for every non-128 id anyway). */
   private static float kitYawNoWorld(int var0, int var1) {
      long var2 = (long)var0 * -7046029254386353131L ^ (long)var1 * -4417276706812531889L;
      var2 ^= var2 >>> 33;
      return (float)Math.floorMod(var2, 4L) * 90.0F;
   }

   /** ENG-T1: free a mesh's kit VAO/VBO (rebuild-replace and deleteChunk
    * both land here; GL-object bookkeeping mirrors deleteMeshParts). */
   private void freeKitMeshParts(Mesh var1) {
      if (var1.kitVao != 0) {
         GL45C.glDeleteVertexArrays(var1.kitVao);
         this.vaoCountLive--;
         Integer var2 = this.vboByVao.remove(var1.kitVao);
         if (var2 != null) {
            GL45C.glDeleteBuffers(var2);
            this.vboCountLive--;
         }

         this.kitStaticVertsLive -= (long)var1.kitVerts;
         var1.kitVao = 0;
         var1.kitVbo = 0;
         var1.kitVerts = 0;
      }
   }

   public void uploadBuffers(long var1, Chunk var3, Mesher.Buf[] var4) {
      this.uploadBuffers(var1, var3, var4, null);
   }

   /** ENG-T1 (KIT OPTION A): uploadBuffers now carries the World so the kit
    * bake can resolve yaw (masonry facing on id 128), chunk light and the
    * electrical machine registry exactly like the per-frame lane did. */
   public void uploadBuffers(long var1, Chunk var3, Mesher.Buf[] var4, World world) {
      // v5.6.1: build the NEW GL objects first, swap, THEN delete the old ones.
      // The old order (delete -> create) meant any exception between the two left
      // the chunk with deleted VAOs and zero counts = permanently invisible chunk
      // after a block break (reported on real hardware). Now a failure keeps the
      // previous mesh on screen and the chunk stays queued for retry.
      Mesh var5 = this.meshes.computeIfAbsent(var1, var0 -> new Mesh());
      int nVaoO = 0;
      int nIboO = 0;
      int nVaoC = 0;
      int nIboC = 0;
      int nVaoT = 0;
      int nIboT = 0;
      int nVaoL = 0;
      int nIboL = 0;
      try {
         nVaoO = this.makeVao(var4[0], 13, var5, 0);
         nIboO = this.makeIbo(var4[0]);
         nVaoC = this.makeVao(var4[1], 13, var5, 1);
         nIboC = this.makeIbo(var4[1]);
         nVaoT = this.makeVao(var4[2], 13, var5, 2);
         nIboT = this.makeIbo(var4[2]);
         nVaoL = this.makeVao(var4[3], 11, var5, 3);
         nIboL = this.makeIbo(var4[3]);
      } catch (Throwable var9) {
         System.err.println("[render] mesh upload failed for chunk " + var3.cx + "," + var3.cz
            + " - keeping previous mesh: " + var9);
         var9.printStackTrace();
         // release whatever partial objects were created before the failure
         int[][] var10 = {{nVaoO, nIboO}, {nVaoC, nIboC}, {nVaoT, nIboT}, {nVaoL, nIboL}};
         for (int[] var12 : var10) {
            if (var12[0] != 0) {
               GL45C.glDeleteVertexArrays(var12[0]);
               this.vaoCountLive--;
               Integer var13 = this.vboByVao.remove(var12[0]);
               if (var13 != null) {
                  GL45C.glDeleteBuffers(var13);
                  this.vboCountLive--;
               }
            }
            if (var12[1] != 0) {
               GL45C.glDeleteBuffers(var12[1]);
               this.vboCountLive--;
            }
         }
         var3.meshDirty = true; // retry next frame with the previous mesh still on screen
         return;
      }

      this.deleteMeshParts(var5);
      var5.vaoO = nVaoO;
      var5.iboO = nIboO;
      var5.countO = var4[0].in;
      var5.vaoC = nVaoC;
      var5.iboC = nIboC;
      var5.countC = var4[1].in;
      var5.vaoT = nVaoT;
      var5.iboT = nIboT;
      var5.countT = var4[2].in;
      var5.vaoL = nVaoL;
      var5.iboL = nIboL;
      var5.countL = var4[3].in;
      var5.chunk = var3;
      var5.minX = (float)(var3.cx * 16);
      var5.maxX = var5.minX + 16.0F;
      var5.minZ = (float)(var3.cz * 16);
      var5.maxZ = var5.minZ + 16.0F;
      // R28 W2 (water-hole root cause): the frustum AABB must bound EVERY
      // drawn buffer, not the opaque one alone. The old opaque-only walk
      // gave open-water chunks (no opaque geometry) a degenerate [-1,+1] box
      // and ocean chunks a box that ended at the seabed - the water surface
      // above it was frustum-culled while on screen (the "hole in the
      // world"), and if every water chunk got culled the whole water pass
      // was skipped (water vanished). Buffers: 0/1/2 = 13-float layout,
      // 3 = the 11-float liquid layout (R32: + eligibility pair); Y is offset +1 in both.
      float var6 = 255.0F;
      float var7 = 0.0F;
      for (int var8b = 0; var8b < 4; var8b++) {
         int r28Stride = var8b == 3 ? 11 : 13;
         for (int var8 = 0; var8 < var4[var8b].vn; var8 += r28Stride) {
            float var9 = var4[var8b].v[var8 + 1];
            var6 = Math.min(var6, var9);
            var7 = Math.max(var7, var9);
         }
      }

      if (var4[0].vn == 0 && var4[1].vn == 0 && var4[2].vn == 0 && var4[3].vn == 0) {
         var6 = 0.0F;
         var7 = 0.0F;
      }

      var5.minY = var6 - 1.0F;
      var5.maxY = var7 + 1.0F;
      var3.triCount = (var4[0].in + var4[1].in + var4[2].in + var4[3].in) / 3;
      // STRATA 1.0 perf: mirror the chunk's triCount on the mesh - the visible
      // pass walks the mesh map directly (no boxed Long key lookup per chunk).
      var5.triCount = var3.triCount;
      var3.meshDirty = false;
      var3.stage = Chunk.Stage.MESHED;
      this.collectKitCells(var3);
      // ENG-T1 (KIT OPTION A): bake this chunk's STATIC kit geometry ONCE,
      // here at mesh rebuild, into its own persistent VBO - the per-frame
      // accum keeps only animated machines. The old draw walked every kit
      // cell every frame into a 524,288-float buffer and silently dropped
      // 98% of the loaded world's canopy (measured seed 1337 r8: 16,200 kit
      // cells, 30.3M floats needed, 389 drawn). Statics no longer compete
      // for that buffer at all.
      this.bakeKitMesh(world, var3);
   }

   private int makeVao(Mesher.Buf var1, int var2, Mesh var3, int var4) {
      if (var1.in == 0) {
         return 0;
      } else {
         int var5 = GL45C.glGenVertexArrays();
         this.vaoCountLive++;
         int var6 = GL45C.glGenBuffers();
         this.vboCountLive++;
         GL45C.glBindVertexArray(var5);
         GL45C.glBindBuffer(34962, var6);
         // STRATA 1.0 perf: pooled growable upload scratch (glBufferData copies
         // the data, so reuse is safe) - was a direct malloc per chunk rebuild.
         this.vaoUploadBuf = this.ensureBuffer(this.vaoUploadBuf, var1.vn);
         FloatBuffer var7 = this.vaoUploadBuf;
         var7.clear();
         var7.put(var1.v, 0, var1.vn).flip();
         GL45C.glBufferData(34962, var7, 35044);
         if (var2 == 13) {
            VertexFormat.applyChunkLayout();
         } else if (var2 == 11) {
            VertexFormat.applyLiquidLayout();
         } else {
            VertexFormat.applyPosLightLayout();
         }

         GL45C.glBindBuffer(34962, 0);
         GL45C.glBindVertexArray(0);
         this.vboByVao.put(var5, var6);
         return var5;
      }
   }

   private int makeIbo(Mesher.Buf var1) {
      if (var1.in == 0) {
         return 0;
      } else {
         int var2 = GL45C.glGenBuffers();
         this.vboCountLive++;
         GL45C.glBindBuffer(34963, var2);
         // STRATA 1.0 perf: pooled growable upload scratch, same as makeVao.
         this.iboUploadBuf = this.ensureIntBuffer(this.iboUploadBuf, var1.in);
         IntBuffer var3 = this.iboUploadBuf;
         var3.clear();
         var3.put(var1.i, 0, var1.in).flip();
         GL45C.glBufferData(34963, var3, 35044);
         GL45C.glBindBuffer(34963, 0);
         return var2;
      }
   }

   private IntBuffer ensureIntBuffer(IntBuffer var1, int var2) {
      if (var1 != null && var1.capacity() >= var2) {
         return var1;
      } else {
         int var3 = Math.max(var2, var1 == null ? 0 : var1.capacity() * 2);
         return ByteBuffer.allocateDirect(var3 * 4).order(ByteOrder.nativeOrder()).asIntBuffer();
      }
   }

   private void deleteMeshParts(Mesh var1) {
      // ENG-T1: the chunk's static kit VBO is a mesh part too - unload and
      // rebuild both land here, same GL-object bookkeeping.
      this.freeKitMeshParts(var1);
      int[][] var2 = this.meshPartsScratch;
      var2[0][0] = var1.vaoO;
      var2[0][1] = var1.vboO;
      var2[0][2] = var1.iboO;
      var2[1][0] = var1.vaoC;
      var2[1][1] = var1.vboC;
      var2[1][2] = var1.iboC;
      var2[2][0] = var1.vaoT;
      var2[2][1] = var1.vboT;
      var2[2][2] = var1.iboT;
      var2[3][0] = var1.vaoL;
      var2[3][1] = var1.vboL;
      var2[3][2] = var1.iboL;

      for (int[] var5 : var2) {
         if (var5[0] != 0) {
            GL45C.glDeleteVertexArrays(var5[0]);
            this.vaoCountLive--;
            Integer var6 = this.vboByVao.remove(var5[0]);
            if (var6 != null) {
               GL45C.glDeleteBuffers(var6);
               this.vboCountLive--;
            }
         }

         if (var5[2] != 0) {
            GL45C.glDeleteBuffers(var5[2]);
            this.vboCountLive--;
         }
      }

      var1.vaoO = var1.vboO = var1.iboO = var1.countO = 0;
      var1.vaoC = var1.vboC = var1.iboC = var1.countC = 0;
      var1.vaoT = var1.vboT = var1.iboT = var1.countT = 0;
      var1.vaoL = var1.vboL = var1.iboL = var1.countL = 0;
   }

   public void deleteChunk(Chunk var1) {
      Mesh var2 = this.meshes.remove(Chunk.key(var1.cx, var1.cz));
      if (var2 != null) {
         this.deleteMeshParts(var2);
      }

      // STRATA 1.0 perf: also evict this chunk's machine animation state so
      // machineAnims can never grow with every machine position ever rendered
      // (animKey packs the world position - decode x/z back and drop the
      // matching entries; positions are |< 4M blocks so the 22-bit mask decode
      // is exact for every reachable chunk). A wholesale cap backstop exists at
      // the insert site.
      if (!this.machineAnims.isEmpty()) {
         int var3 = var1.cx * 16 & 4194303;
         int var4 = var1.cz * 16 & 4194303;
         Iterator<Map.Entry<Long, MachineAnim>> var5 = this.machineAnims.entrySet().iterator();

         while (var5.hasNext()) {
            long var6 = var5.next().getKey();
            int var7 = (int)(var6 >>> 42) & 4194303;
            int var8 = (int)(var6 & 4194303L);
            if (var7 - var3 >= 0 && var7 - var3 < 16 && var8 - var4 >= 0 && var8 - var4 < 16) {
               var5.remove();
            }
         }
      }

      this.regionDirty.add(Chunk.key(var1.cx, var1.cz));
   }

   private void updateRegion(World var1, Player var2) {
      int var3 = Math.floorDiv((int)Math.floor(var2.x), 16);
      int var4 = Math.floorDiv((int)Math.floor(var2.z), 16);
      long var5 = (long)var3 << 32 ^ (long)var4 & 4294967295L;
      if (var5 != this.lastRegionCenter) {
         this.lastRegionCenter = var5;
         this.regionTouched = true;
         this.regionMinX = var3 * 16 - 64;
         this.regionMinZ = var4 * 16 - 64;
         // R38: the dead regionAll bookkeeping (written, never read - and its
         // keySet copy boxed every chunk key on every border crossing) is
         // gone; regionSlotsDone is the authoritative "what shipped" record.
         this.regionSlotsDone.clear();
         this.regionSweepCursor = 0;
         // R39 (void-patch F2): every 16-block crossing invalidates ALL 64
         // slots; a corner-first <=4-slab/frame sweep left ~16 frames of
         // 16-block-shifted GI (phantom occluders = the gray/black squares)
         // after EVERY crossing. The burst widens the first frames' budget so
         // the player-adjacent slots (visited first now, center-out) re-ship
         // within 1-2 frames of the crossing instead of 9-16.
         this.regionSweepBurstFrames = 5;
         this.rebuildRegion(var1);
      }

      // R38 SLOT SWEEP (default path): bounded 16x256x16 slabs replace the
      // per-frame FULL-volume uploadVox() during the region rebuild. The
      // sweep draws from the same per-frame GiUploadPlanner grant as the
      // voxelDirty/regionDirty loops below, so the worst-case GI transfer
      // stays <= MAX_CHUNKS_PER_FRAME slabs (~1.8 MB) per frame, region move
      // or not; a loaded+LIT chunk ships its slab fresh from the chunk, an
      // absent chunk ships a ZERO slab (never the previous anchor's
      // 16-block-shifted bytes), and a chunk that lights later enters through
      // markRegionDirty (ChunkManager marks every LIT transition since R38).
      // FULL_UPLOAD_FORCED keeps the legacy 16-chunks/frame + full-volume
      // behavior for A/B comparison.
      int giGrant = GiUploadPlanner.FULL_UPLOAD_FORCED
          ? Integer.MAX_VALUE : GiUploadPlanner.MAX_CHUNKS_PER_FRAME;
      boolean giSubTouched = false;
      boolean var14 = false;

      if (GiUploadPlanner.FULL_UPLOAD_FORCED) {
         int var13 = 16;

         while (var13-- > 0 && !this.rebuildBacklog.isEmpty()) {
            Long var9 = this.rebuildBacklog.poll();
            Chunk var10 = var1.map.get(var9);
            if (var10 != null) {
               this.copyChunkInto(var10);
               var14 = true;
            }
         }

         if (var14) {
            this.uploadVox();
            this.regionTouched = true;
         }
      } else {
         int var13s = 0;
         // R39 (void-patch F2): CENTER-OUT slot order. The player's chunk sits
         // at slot (4,4); the old raster order refreshed the NW corner first
         // and the player's own slot on frame ~9-16 - the worst possible order
         // for the stale-shift window the user sees as square voids. The
         // precomputed spiral starts at (4,4) and walks outward.
         int r39SweepBudget = this.regionSweepBurstFrames > 0 ? 16 : GiUploadPlanner.MAX_CHUNKS_PER_FRAME;
         int r39SlotVisits = this.regionSweepBurstFrames > 0 ? 16 : 8;

         while (r39SweepBudget > 0 && this.regionSweepCursor < 64) {
            int varSlot = REGION_SWEEP_ORDER[this.regionSweepCursor++];
            int varSx = varSlot & 7;
            int varSz = varSlot >> 3;
            int varCx = Math.floorDiv(this.regionMinX, 16) + varSx;
            int varCz = Math.floorDiv(this.regionMinZ, 16) + varSz;
            long varCk = Chunk.key(varCx, varCz);
            if (this.regionSlotsDone.contains(varCk)) {
               continue;
            }

            Chunk var10 = var1.chunk(varCx, varCz);
            if (var10 != null && var10.stage.ordinal() >= Chunk.Stage.LIT.ordinal()) {
               // fresh slab straight from the chunk's final light data
               this.copyAndUploadSubregion(var10);
               this.regionSlotsDone.add(varCk);
               this.giSweepSlabs++;
               r39SweepBudget--;
               giSubTouched = true;
            } else if (var10 != null) {
               // loaded but not LIT yet: done for the sweep; the LIT
               // transition's markRegionDirty ships it later
               this.regionSlotsDone.add(varCk);
            } else {
               this.uploadZeroRegionSlot(varCx, varCz);
               this.regionSlotsDone.add(varCk);
               this.giSweepZeroSlabs++;
               r39SweepBudget--;
               giSubTouched = true;
            }

            if (++var13s >= r39SlotVisits) {
               break; // spread slot visits across frames (zero-cost slots too)
            }
         }

         if (this.regionSweepBurstFrames > 0) {
            this.regionSweepBurstFrames--;
         }
      }

      if (!var1.voxelDirty.isEmpty()) {
         Iterator var15 = var1.voxelDirty.iterator();

         while (var15.hasNext()) {
            Long var17 = (Long)var15.next();
            // budget BEFORE remove: an unprocessed dirty chunk stays queued
            if (giGrant <= 0) {
               break;
            }
            var15.remove();
            if (!this.rebuildBacklog.contains(var17)) {
               Chunk var11 = var1.map.get(var17);
               if (var11 != null && this.regionContains(var11.cx, var11.cz)) {
                  giGrant--;
                  if (GiUploadPlanner.FULL_UPLOAD_FORCED) {
                     this.copyChunkInto(var11);
                     var14 = true;
                  } else {
                     this.copyAndUploadSubregion(var11);
                     giSubTouched = true;
                  }
               }
            }
         }
      }

      if (giSubTouched) {
         this.regionTouched = true;
      }

      int var16 = 0;

      // R33B correctness fix: the old loop cleared the WHOLE regionDirty set
      // even when it broke at the 6-chunk cap, silently dropping every mark
      // past the cap. Iterator + per-entry remove: leftovers stay queued.
      Iterator var18 = this.regionDirty.iterator();

      while (var18.hasNext() && var16 < 6) {
         Long var19 = (Long)var18.next();
         Chunk var12 = var1.map.get(var19);
         boolean processed;
         if (var12 != null && this.regionContains(var12.cx, var12.cz)) {
            if (giGrant > 0) {
               giGrant--;
               this.updateChunkRegion(var1, var12);
               processed = true;
            } else {
               processed = false;
            }
         } else {
            processed = true; // chunk gone / outside the window: nothing to ship
         }

         if (processed) {
            var18.remove();
            var16++;
         } else {
            break; // grant spent: the mark stays for the next frame
         }
      }

      if (var16 > 0) {
         this.regionTouched = true;
      }
   }

   private boolean regionContains(int var1, int var2) {
      return var1 * 16 + 16 > this.regionMinX && var1 * 16 < this.regionMinX + 128 && var2 * 16 + 16 > this.regionMinZ && var2 * 16 < this.regionMinZ + 128;
   }

   public void markRegionDirty(long var1) {
      this.regionDirty.add(var1);
   }

   private void rebuildRegion(World var1) {
      this.rebuildBacklog.clear();
      int var2 = this.regionMinX;
      int var3 = this.regionMinZ;
      int var4 = Math.floorDiv(var2, 16);
      int var5 = Math.floorDiv(var3, 16);

      for (int var6 = var5; var6 < var5 + 8 + 1; var6++) {
         for (int var7 = var4; var7 < var4 + 8 + 1; var7++) {
            Chunk var8 = var1.chunk(var7, var6);
            if (var8 != null) {
               this.rebuildBacklog.add(Chunk.key(var7, var6));
            }
         }
      }
   }

   private void updateChunkRegion(World var1, Chunk var2) {
      if (var2.cx * 16 + 16 > this.regionMinX
         && var2.cx * 16 < this.regionMinX + 128
         && var2.cz * 16 + 16 > this.regionMinZ
         && var2.cz * 16 < this.regionMinZ + 128) {
         if (GiUploadPlanner.FULL_UPLOAD_FORCED) {
            this.copyChunkInto(var2);
            this.uploadVox();
         } else {
            // R33B Ticket 5: one clamped 16x256x16 slab (~458 KB) instead of
            // a 28 MB full-volume re-upload per dirty chunk.
            this.copyAndUploadSubregion(var2);
         }
      }
   }

   /** R33B Ticket 5: copy ONE chunk's overlap with the region window into
    *  the persistent 16x256x16 slab (tight w x d layout) and ship it as
    *  three glTexSubImage3D subregion uploads. The per-cell math is
    *  byte-identical to copyChunkInto (vox class byte, RG8 light pair,
    *  RGBA8 atlas average color) - only the destination layout differs. */
   private void copyAndUploadSubregion(Chunk var1) {
      GiUploadPlanner.Rect var2 = GiUploadPlanner.rectFor(var1.cx, var1.cz, this.regionMinX, this.regionMinZ);
      if (var2.empty()) {
         return;
      }

      this.subVox.clear();
      this.subLit.clear();
      this.subCol.clear();

      for (int var3 = 0; var3 < 256; var3++) {
         for (int var4 = 0; var4 < var2.d; var4++) {
            int var5 = var3 * 16 + var2.zSkip + var4;

            for (int var6 = 0; var6 < var2.w; var6++) {
               int var7 = var5 << 4 | var2.xSkip + var6;
               int var8 = (var3 * var2.d + var4) * var2.w + var6;
               int var9 = var1.blocks[var7] & 255;
               byte var10 = 0;
               if (var9 != 0) {
                  if (Blocks.liquid(var9)) {
                     var10 = 3;
                  } else if (Blocks.cutout(var9)) {
                     var10 = 2;
                  } else if (Blocks.opaque(var9)) {
                     var10 = 1;
                  } else {
                     var10 = 2;
                  }
               }

               this.subVox.put(var8, var10);
               int var11 = var8 * 2;
               this.subLit.put(var11, var1.skyLight[var7]);
               this.subLit.put(var11 + 1, var1.blockLight[var7]);
               int var12 = var8 * 4;
               if (var9 == 0) {
                  this.subCol.put(var12, (byte)0).put(var12 + 1, (byte)0).put(var12 + 2, (byte)0).put(var12 + 3, (byte)0);
               } else {
                  int var13 = this.atlas.avgColor(Blocks.tiles(var9)[2]);
                  this.subCol
                     .put(var12, (byte)(var13 >> 16 & 0xFF))
                     .put(var12 + 1, (byte)(var13 >> 8 & 0xFF))
                     .put(var12 + 2, (byte)(var13 & 0xFF))
                     .put(var12 + 3, (byte)-1);
               }
            }
         }
      }

      GL45C.glBindTexture(32879, this.voxTex);
      GL45C.glTexSubImage3D(32879, 0, var2.xOff, 0, var2.zOff, var2.w, 256, var2.d, 36244, 5121, this.subVox);
      GL45C.glBindTexture(32879, this.litTex);
      GL45C.glTexSubImage3D(32879, 0, var2.xOff, 0, var2.zOff, var2.w, 256, var2.d, 33319, 5121, this.subLit);
      GL45C.glBindTexture(32879, this.colTex);
      GL45C.glTexSubImage3D(32879, 0, var2.xOff, 0, var2.zOff, var2.w, 256, var2.d, 6408, 5121, this.subCol);
      GL45C.glBindTexture(32879, 0);
      // R33C: the wetness slab (16x16 RG = 512 B) rides the SAME grant -
      // a storm front over 81 chunks costs ~41 KB/frame, not 28 MB.
      this.subWet.clear();
      for (int varWz = 0; varWz < var2.d; varWz++) {
         for (int varWx = 0; varWx < var2.w; varWx++) {
            int varCi = (var2.zSkip + varWz) << 4 | (var2.xSkip + varWx);
            int varWi = (varWz * var2.w + varWx) * 2;
            this.subWet.put(varWi, var1.wet[varCi]);
            this.subWet.put(varWi + 1, var1.puddle[varCi]);
         }
      }
      GL45C.glBindTexture(3553, this.wetTex);
      GL45C.glTexSubImage2D(3553, 0, var2.xOff, var2.zOff, var2.w, var2.d, 33319, 5121, this.subWet);
      GL45C.glBindTexture(3553, 0);
      this.giSubBytesTotal += var2.bytes();
      this.giSubChunksTotal++;
      bf.perf.PerfEvents.giUpload(1, var2.bytes(), 0);
   }

   /** R38: ship ONE zeroed 16x256x16 slab for a region slot whose chunk is
    * not loaded. The old full-volume rebuild shipped the PREVIOUS anchor's
    * bytes for every absent chunk (16-block-shifted voxels the GI ray
    * marcher read as phantom geometry - the chunk-aligned gray/black patch
    * class on otherwise-lit terrain). The zero slab is deterministic: air,
    * zero light, transparent color - exactly what an absent chunk means to
    * the GI. Zeroes the slot's wetness columns too. */
   private void uploadZeroRegionSlot(int var1, int var2) {
      GiUploadPlanner.Rect var3 = GiUploadPlanner.rectFor(var1, var2, this.regionMinX, this.regionMinZ);
      if (var3.empty()) {
         return;
      }

      int var4 = var3.w * 256 * var3.d;
      this.subVox.clear();
      this.subLit.clear();
      this.subCol.clear();
      for (int var5 = 0; var5 < var4; var5++) {
         this.subVox.put((byte)0);
         this.subLit.put((byte)0).put((byte)0);
         this.subCol.put((byte)0).put((byte)0).put((byte)0).put((byte)0);
      }

      GL45C.glBindTexture(32879, this.voxTex);
      GL45C.glTexSubImage3D(32879, 0, var3.xOff, 0, var3.zOff, var3.w, 256, var3.d, 36244, 5121, this.subVox);
      GL45C.glBindTexture(32879, this.litTex);
      GL45C.glTexSubImage3D(32879, 0, var3.xOff, 0, var3.zOff, var3.w, 256, var3.d, 33319, 5121, this.subLit);
      GL45C.glBindTexture(32879, this.colTex);
      GL45C.glTexSubImage3D(32879, 0, var3.xOff, 0, var3.zOff, var3.w, 256, var3.d, 6408, 5121, this.subCol);
      GL45C.glBindTexture(32879, 0);
      this.subWet.clear();
      for (int var6 = 0; var6 < var3.w * var3.d; var6++) {
         this.subWet.put((byte)0).put((byte)0);
      }

      GL45C.glBindTexture(3553, this.wetTex);
      GL45C.glTexSubImage2D(3553, 0, var3.xOff, var3.zOff, var3.w, var3.d, 33319, 5121, this.subWet);
      GL45C.glBindTexture(3553, 0);
      this.giSubBytesTotal += var3.bytes();
      this.giSubChunksTotal++;
      bf.perf.PerfEvents.giUpload(1, var3.bytes(), 0);
   }

   private void copyChunkInto(Chunk var1) {
      int var2 = var1.cx * 16 - this.regionMinX;
      int var3 = var1.cz * 16 - this.regionMinZ;
      if (var2 >= -16 && var2 < 128 && var3 >= -16 && var3 < 128) {
         for (int var4 = 0; var4 < 256; var4++) {
            int var5 = var4 * 128;

            for (int var6 = 0; var6 < 16; var6++) {
               int var7 = var3 + var6;
               if (var7 >= 0 && var7 < 128) {
                  int var8 = (var5 + var7) * 128 + var2;
                  int var9 = var4 * 16 + var6;

                  for (int var10 = 0; var10 < 16; var10++) {
                     int var11 = var2 + var10;
                     if (var11 >= 0 && var11 < 128) {
                        int var12 = var1.blocks[var9 << 4 | var10] & 255;
                        byte var13 = 0;
                        if (var12 != 0) {
                           if (Blocks.liquid(var12)) {
                              var13 = 3;
                           } else if (Blocks.cutout(var12)) {
                              var13 = 2;
                           } else if (Blocks.opaque(var12)) {
                              var13 = 1;
                           } else {
                              var13 = 2;
                           }
                        }

                        this.voxData.put(var8 + var10, var13);
                        int var14 = (var8 + var10) * 2;
                        this.litData.put(var14, var1.skyLight[var9 << 4 | var10]);
                        this.litData.put(var14 + 1, var1.blockLight[var9 << 4 | var10]);
                        int var15 = (var8 + var10) * 4;
                        if (var12 == 0) {
                           this.colData.put(var15, (byte)0).put(var15 + 1, (byte)0).put(var15 + 2, (byte)0).put(var15 + 3, (byte)0);
                        } else {
                           int var16 = this.atlas.avgColor(Blocks.tiles(var12)[2]);
                           this.colData
                              .put(var15, (byte)(var16 >> 16 & 0xFF))
                              .put(var15 + 1, (byte)(var16 >> 8 & 0xFF))
                              .put(var15 + 2, (byte)(var16 & 0xFF))
                              .put(var15 + 3, (byte)-1);
                        }
                     }
                  }
               }
            }
         }
      }

      // R33C: the wetness columns for this chunk land in the region store
      // (R = wet, G = puddle) at the clamped region offsets - the same
      // per-column clamps as the voxel loops above.
      for (int varWz = 0; varWz < 16; varWz++) {
         int varRz = var3 + varWz;
         if (varRz < 0 || varRz >= 128) {
            continue;
         }

         for (int varWx = 0; varWx < 16; varWx++) {
            int varRx = var2 + varWx;
            if (varRx < 0 || varRx >= 128) {
               continue;
            }

            int varCi = varWz << 4 | varWx;
            int varWi = (varRz << 7 | varRx) * 2;
            this.wetData.put(varWi, var1.wet[varCi]);
            this.wetData.put(varWi + 1, var1.puddle[varCi]);
         }
      }
   }

   private void uploadVox() {
      this.giFullUploads++;
      this.voxData.clear();
      GL45C.glBindTexture(32879, this.voxTex);
      GL45C.glTexSubImage3D(32879, 0, 0, 0, 0, 128, 256, 128, 36244, 5121, this.voxData);
      this.litData.clear();
      GL45C.glBindTexture(32879, this.litTex);
      // FIX(quality): litTex is GL_RG8 (normalized float sampler, rt.comp sampler3D uLit).
      // The old transfer format 33320 (GL_RG_INTEGER) against a normalized internal
      // format raises GL_INVALID_OPERATION on every upload - the driver rejected ALL
      // light-data subimages, leaving the light volume undefined (garbage lighting).
      GL45C.glTexSubImage3D(32879, 0, 0, 0, 0, 128, 256, 128, 33319, 5121, this.litData);
      this.colData.clear();
      GL45C.glBindTexture(32879, this.colTex);
      GL45C.glTexSubImage3D(32879, 0, 0, 0, 0, 128, 256, 128, 6408, 5121, this.colData);
      GL45C.glBindTexture(32879, 0);
      // R33C: the wetness region ships with the full volume (region moves).
      this.wetData.clear();
      GL45C.glBindTexture(3553, this.wetTex);
      GL45C.glTexSubImage2D(3553, 0, 0, 0, 128, 128, 33319, 5121, this.wetData);
      GL45C.glBindTexture(3553, 0);
   }

   /**
    * STAGE-3A: resolve the camera's PER-STRATUM atmosphere and upload UBO
    * binding 2 (u_biomeFogColorDensity: rgb = the blended stratum fog palette
    * color, a = the density multiplier). The blend mirrors the terrain
    * shape() contract exactly, so fog and ground agree on where one stratum
    * ends and the next begins:
    *   1. the containing ring's palette,
    *   2. smoothstep-blended with the neighbor palettes across ringBlend
    *      blocks either side of each ring boundary,
    *   3. the S3 trench sector override blended by the public trenchMask
    *      (the smooth angular sector weight, sectorBlendDeg authored),
    *   4. the Under-Shelf damp shadow tint blended over camera Y 55..47.
    * The underwater branch is NOT touched here: flooded trench dives keep
    * the authored #061626 @ region-mult 2.2 identity (the shader gates the
    * biome composite to the AIR branch).
    *
    * Also mirrors the shader composite once (palette x tod luma) into
    * {@link #biomeSkyFog} so the sky dome's horizon band matches the
    * per-stratum ground fog (pushed at the sky pass below).
    */
   private void updateBiomeAtmosphere(World world, double camX, double camY, double camZ, boolean underwater) {
      // R33C: latch the live rain once per frame (early - the chunk + water
      // passes + the rain lens all read the same value this frame).
      this.weatherRain = world != null ? world.weather.rainAmount() : 0.0F;
      float[] out = this.ubo.biomeFogColorDensity;
      biomeFogFor(world != null ? world.gen : null, camX, camY, camZ,
         this.fogColor.x, this.fogColor.y, this.fogColor.z, this.gloom, underwater, out);
      this.ubo.updateBiome();
      // the CPU mirror for the sky pass: the EXACT composite chunk.frag
      // applies to the air fog (palette x tod-luma, then the Gloom-ZONE
      // density lerp toward the gloom tint through u_glassAndChamfer.w) so
      // horizon + ground agree at every ring boundary.
      if (underwater) {
         this.biomeSkyFog.set(this.fogColor);
      } else {
         float scale = Math.clamp((this.fogColor.x * 0.299F + this.fogColor.y * 0.587F + this.fogColor.z * 0.114F) * 2.2F, 0.12F, 1.3F);
         float gk = 0.72F * this.gloom;
         this.biomeSkyFog.set(
            out[0] * scale + (0.048F - out[0] * scale) * gk,
            out[1] * scale + (0.062F - out[1] * scale) * gk,
            out[2] * scale + (0.075F - out[2] * scale) * gk);
      }
   }

   /**
    * STAGE-3A: resolve the camera's PER-STRATUM atmosphere into the UBO
    * binding-2 payload (u_biomeFogColorDensity: rgb = the blended stratum
    * fog palette color, a = the density multiplier) - PURE and GL-free so
    * the headless battery can pin the exact law. The blend mirrors the
    * terrain shape() contract exactly, so fog and ground agree on where
    * one stratum ends and the next begins:
    *   1. the containing ring's palette,
    *   2. smoothstep-blended with the neighbor palettes across ringBlend
    *      blocks either side of each ring boundary,
    *   3. the S3 trench sector override blended by the public trenchMask
    *      (the smooth angular sector weight, sectorBlendDeg authored),
    *   4. the Under-Shelf damp shadow tint blended over camera Y 55..47.
    * The underwater branch is NOT touched here: flooded trench dives keep
    * the authored #061626 @ region-mult 2.2 identity (the shader gates the
    * biome composite to the AIR branch).
    *
    * NEUTRAL (post-1.0) strata: when no authored palette applied, the
    * payload is fogColor with BOTH shader transforms undone (the tod-luma
    * scale AND the Gloom-zone tint lerp computeSky baked in), so the
    * in-shader composite palette x tod-luma, then Gloom lerp - reproduces
    * the STOCK fog color bit-exactly. The lerp is exactly invertible
    * (0.72 x gloom < 1 always: gloom <= 0.88), and the inversion is gated
    * on the same conditions computeSky applies its shift (gloom > 0.001
    * and not underwater), so the two never double-apply.
    */
   public static float[] biomeFogFor(bf.world.WorldGen gen, double camX, double camY, double camZ,
                                     float fogR, float fogG, float fogB, float gloom, boolean underwater, float[] out) {
      out[0] = 1.0F;
      out[1] = 1.0F;
      out[2] = 1.0F;
      out[3] = 1.0F;
      bf.world.gen.StrataLayout lay = gen != null ? gen.strata : null;
      if (lay != null && lay.size() > 0) {
         double d = Math.hypot(camX, camZ);
         int ringId = lay.ringStratum(d);
         float[] pal = BIOME_FOG_PALETTE[Math.clamp(ringId, 1, BIOME_FOG_PALETTE.length - 1)];
         out[0] = pal[0];
         out[1] = pal[1];
         out[2] = pal[2];
         out[3] = pal[3];
         // (2) ring-boundary smoothstep blends - the EXACT shape() contract:
         //     the containing ring, blended with the RING-SEQUENCE neighbors
         //     (non-trench rings, sorted by rInner) across ringBlend blocks
         //     either side of each boundary. NOTE: StrataLayout.stratum(int)
         //     indexes the LIST (id 1 lives at index 0), so the id-based
         //     record must be resolved from all() - the same records
         //     ringIndex/ringRecord pair shape() with.
         double blend = Math.max(1.0, lay.ringBlend());
         List<bf.world.gen.StrataLayout.Stratum> rings = lay.all();
         int curIdx = -1;
         bf.world.gen.StrataLayout.Stratum cur = null;

         for (int varR = 0; varR < rings.size(); varR++) {
            bf.world.gen.StrataLayout.Stratum varS = rings.get(varR);
            if (!varS.trenchOnly && varS.id == ringId) {
               curIdx = varR;
               cur = varS;
               break;
            }
         }

         if (cur != null) {
            bf.world.gen.StrataLayout.Stratum nxt = null;
            bf.world.gen.StrataLayout.Stratum prv = null;

            for (int varR = curIdx + 1; varR < rings.size() && nxt == null; varR++) {
               if (!rings.get(varR).trenchOnly) {
                  nxt = rings.get(varR);
               }
            }

            for (int varR = curIdx - 1; varR >= 0 && prv == null; varR--) {
               if (!rings.get(varR).trenchOnly) {
                  prv = rings.get(varR);
               }
            }

            if (nxt != null && d > cur.rOuter - blend) {
               // approaching the boundary with the NEXT ring outward
               float w = smoothStep01(cur.rOuter - blend, cur.rOuter + blend, d);
               blendPalette(out, BIOME_FOG_PALETTE[Math.clamp(nxt.id, 1, BIOME_FOG_PALETTE.length - 1)], w);
            }

            if (prv != null && d < prv.rOuter + blend) {
               // approaching the boundary with the PREVIOUS ring inward
               float w = 1.0F - smoothStep01(prv.rOuter - blend, prv.rOuter + blend, d);
               blendPalette(out, BIOME_FOG_PALETTE[Math.clamp(prv.id, 1, BIOME_FOG_PALETTE.length - 1)], w);
            }

            // (3) S3 trench sector override - the smooth public angular mask
            double trench = lay.trenchMask((int)Math.floor(camX), (int)Math.floor(camZ), d);
            if (trench > 0.0) {
               blendPalette(out, BIOME_FOG_PALETTE[3], (float)trench);
            }
         }
      }
      // (4) Under-Shelf: damp subterranean shadow tint below Y 55
      // (the S1 shelf underside + the lower S2 basin works), smooth over Y 55..47
      float underW = 1.0F - smoothStep01(47.0, 55.0, camY);
      if (underW > 0.0F) {
         blendPalette(out, UNDER_SHELF_FOG, underW);
      }
      // (5) the neutral case: reproduce the STOCK fog bit-exactly through the
      // shader composite (see the method javadoc for the inversion proof).
      if (out[0] == 1.0F && out[1] == 1.0F && out[2] == 1.0F && out[3] == 1.0F) {
         float scale = Math.clamp((fogR * 0.299F + fogG * 0.587F + fogB * 0.114F) * 2.2F, 0.12F, 1.3F);
         float r = fogR;
         float g = fogG;
         float b = fogB;
         float gk = 0.72F * gloom;
         if (!underwater && gloom > 0.001F && gk < 0.999F) {
            r = (fogR - 0.048F * gk) / (1.0F - gk);
            g = (fogG - 0.062F * gk) / (1.0F - gk);
            b = (fogB - 0.075F * gk) / (1.0F - gk);
         }

         out[0] = r / scale;
         out[1] = g / scale;
         out[2] = b / scale;
         out[3] = 1.0F;
      }
      return out;
   }

   private static void blendPalette(float[] out, float[] pal, float w) {
      if (w <= 0.0F) return;
      out[0] += (pal[0] - out[0]) * w;
      out[1] += (pal[1] - out[1]) * w;
      out[2] += (pal[2] - out[2]) * w;
      out[3] += (pal[3] - out[3]) * w;
   }

   private static float smoothStep01(double a, double b, double x) {
      float t = (float)Math.clamp((x - a) / Math.max(b - a, 1.0E-6), 0.0, 1.0);
      return t * t * (3.0F - 2.0F * t);
   }

   private void computeSky(World var0, double var1, boolean var3, int var4) {
      this.timeOfDay = (float)var1;
      double var5 = var1 * Math.PI * 2.0;
      double var7 = Math.sin(var5);
      float var9 = (float)var7;
      float var10 = (float)Math.cos(var5);
      // v5.8 SUN FIX: SIGNED elevation. The old Math.abs() kept the light above
      // the horizon all night - the sun "set" and then instantly teleported back
      // toward the zenith, uNight never engaged (no moon, no stars) and midnight
      // shadows were noon-short. Now the sun genuinely rises and sets.
      float var11 = var9;
      this.sunDir.set(var10 * 0.7F, var11, 0.35F);
      this.sunDir.normalize();
      // v5.8 SHADING DIRECTION: every shader's u_sunDir used to be a FIXED
      // (0.4, 0.8, 0.2) vector that never moved - the #1 reason "shadows don't
      // track the sun". The UBO now follows the real sun by day and the moon
      // (anti-sun) by night, with a graze clamp so the terminator doesn't go
      // pitch black. CSM also shades from this vector so shadow + N.L agree.
      this.shadeDir.set(this.sunDir);
      if (this.shadeDir.y < 0.0F) {
         this.shadeDir.mul(-1.0F, -1.0F, -1.0F);
      }

      if (this.shadeDir.y < 0.18F) {
         this.shadeDir.y = 0.18F;
         this.shadeDir.normalize();
      }

      this.ubo.sunDir.set(this.shadeDir);
      boolean var12 = (double)var9 < -0.06;
      TimeOfDayPresets.sample(this.timeOfDay, this.todSample);
      this.sunColor.set(this.todSample.sunColor);
      this.skyAmbient.set(this.todSample.skyAmbient);
      this.groundBounce.set(this.todSample.groundBounce);
      this.fogColor.set(this.todSample.fogColor);
      if (!this.rtx.fog) {
         this.fogColor.set(this.skyAmbient);
      }

      if (var3 && var4 == 1) {
         this.fogColor.set(0.035F, 0.13F, 0.18F);
      } else if (var3 && var4 == 2) {
         this.fogColor.set(0.42F, 0.1F, 0.02F);
      }

      if (this.gloom > 0.001F && !var3) {
         this.fogColor.x = this.fogColor.x + (0.048F - this.fogColor.x) * 0.72F * this.gloom;
         this.fogColor.y = this.fogColor.y + (0.062F - this.fogColor.y) * 0.72F * this.gloom;
         this.fogColor.z = this.fogColor.z + (0.075F - this.fogColor.z) * 0.72F * this.gloom;
         this.skyAmbient.mul(1.0F - 0.2F * this.gloom);
      }

      // v5.6.2 weather: rain dims the sun/sky, storms more so, and the fog
      // drifts toward a flat grey; lightning flashes push everything to white.
      float var13w = var0.weather.darken();
      this.weatherFogMul = 1.0F + var0.weather.fogBoost() * 2.5F;
      if (var13w > 0.001F && !var3) {
         this.sunColor.mul(1.0F - 0.55F * var13w);
         this.skyAmbient.mul(1.0F - 0.38F * var13w);
         this.groundBounce.mul(1.0F - 0.3F * var13w);
         float var14w = 0.5F * var13w;
         this.fogColor.x += (0.33F - this.fogColor.x) * var14w;
         this.fogColor.y += (0.36F - this.fogColor.y) * var14w;
         this.fogColor.z += (0.41F - this.fogColor.z) * var14w;
      }

      float var15w = var0.weather.flash();
      if (var15w > 0.001F) {
         this.sunColor.add(2.2F * var15w, 2.2F * var15w, 2.6F * var15w);
         this.skyAmbient.add(1.5F * var15w, 1.5F * var15w, 1.8F * var15w);
         this.groundBounce.add(1.2F * var15w, 1.2F * var15w, 1.4F * var15w);
         this.fogColor.x += (1.0F - this.fogColor.x) * var15w * 0.85F;
         this.fogColor.y += (1.0F - this.fogColor.y) * var15w * 0.85F;
         this.fogColor.z += (1.0F - this.fogColor.z) * var15w * 0.85F;
      }
   }

   /**
    * v5.6.2 weather: procedural rain-streak pass. 800 drops fully derived in
    * the vertex shader from gl_VertexID (empty VAO, zero per-frame allocation).
    * Skipped entirely while clear; alpha fades to near-zero when the camera
    * stands under cover (skylight gate) so it never rains indoors.
    */
   private void drawRain(World var1, Player var2, Matrix4f var3, double var4, double var6, double var8) {
      float var10 = var1.weather.rainAmount();
      if (this.rainShader == null || var10 <= 0.01F) {
         return;
      }

      int var11 = (int)Math.floor(var4);
      int var12 = (int)Math.floor(var6);
      int var13 = (int)Math.floor(var8);
      int var14 = var1.getSky(var11, var12, var13);
      float var15 = var14 >= 14 ? 0.0F : (float)(14 - Math.min(14, var14)) / 14.0F * 0.85F;
      this.rainCamRight.set(this.view.m00(), this.view.m10(), this.view.m20()).normalize();
      this.rainShader.bind();
      this.rainShader.set("uVP", var3);
      this.rainShader.set("uCamPos", (float)var4, (float)var6, (float)var8);
      this.rainShader.set("uCamRight", this.rainCamRight);
      this.rainShader.set("uTime", this.rainClock);
      this.rainShader.set("uAmount", var10);
      this.rainShader.set("uStorm", var1.weather.weather == 2 ? var1.weather.intensity : 0.0F);
      this.rainShader.set("uIndoor", var15);
      this.rainShader.set("uTint", 0.62F, 0.7F, 0.82F);
      GL45C.glBindVertexArray(this.rainVao);
      GL45C.glEnable(3042);
      GL45C.glBlendFunc(770, 771);
      GL45C.glDepthMask(false);
      GL45C.glDrawArrays(4, 0, 4800);
      bf.debug.Observe.countDraw();
      GL45C.glDepthMask(true);
      GL45C.glDisable(3042);
      GL45C.glBindVertexArray(0);
   }

   private void updateFrustum(Matrix4f var1) {
      // STRATA 1.0 perf: all four scratch objects are instance/static finals -
      // the direct buffer is clear()ed before refill, nothing is malloc'd per frame.
      FloatBuffer var2 = this.frustumMatBuf;
      var2.clear();
      var1.get(var2);
      float[] var3 = this.frustumMat;

      for (int var4 = 0; var4 < 16; var4++) {
         var3[var4] = var2.get(var4);
      }

      float[][] var10 = this.frustumTranspose;

      for (int var5 = 0; var5 < 4; var5++) {
         for (int var6 = 0; var6 < 4; var6++) {
            var10[var5][var6] = var3[var6 * 4 + var5];
         }
      }

      int[][] var11 = FRUSTUM_PLANES;

      for (int var12 = 0; var12 < 6; var12++) {
         int var7 = var11[var12][0];
         int var8 = var11[var12][1];
         this.frustum[var12][0] = var10[3][0] + (float)var8 * var10[var7][0];
         this.frustum[var12][1] = var10[3][1] + (float)var8 * var10[var7][1];
         this.frustum[var12][2] = var10[3][2] + (float)var8 * var10[var7][2];
         this.frustum[var12][3] = var10[3][3] + (float)var8 * var10[var7][3];
         float var9 = (float)Math.sqrt(
            (double)(
               this.frustum[var12][0] * this.frustum[var12][0]
                  + this.frustum[var12][1] * this.frustum[var12][1]
                  + this.frustum[var12][2] * this.frustum[var12][2]
            )
         );
         if ((double)var9 > 1.0E-6) {
            this.frustum[var12][0] = this.frustum[var12][0] / var9;
            this.frustum[var12][1] = this.frustum[var12][1] / var9;
            this.frustum[var12][2] = this.frustum[var12][2] / var9;
            this.frustum[var12][3] = this.frustum[var12][3] / var9;
         }
      }
   }

   private boolean chunkVisible(Mesh var1) {
      for (int var2 = 0; var2 < 6; var2++) {
         float[] var3 = this.frustum[var2];
         float var4 = var3[0] > 0.0F ? var1.maxX : var1.minX;
         float var5 = var3[1] > 0.0F ? var1.maxY : var1.minY;
         float var6 = var3[2] > 0.0F ? var1.maxZ : var1.minZ;
         if (var3[0] * var4 + var3[1] * var5 + var3[2] * var6 + var3[3] < 0.0F) {
            return false;
         }
      }

      return true;
   }

   public void triggerShockwave(float var1, float var2, float var3) {
      this.shockwaveOriginTime[0] = var1;
      this.shockwaveOriginTime[1] = var2;
      this.shockwaveOriginTime[2] = var3;
      this.shockwaveOriginTime[3] = (float)this.frame * 0.016F + 0.066F;
   }

   public void triggerValkorShockwave(Valkor var1) {
      if (var1 != null) {
         double[] var2 = this.designBridge
            .socketWorld("valkor", "vfx_slam_origin", var1.x, var1.y, var1.z, (float)Math.toDegrees((double)(-var1.yaw)), var1.livePose, 0.5F);
         if (var2 == null) {
            this.triggerShockwave((float)var1.x, (float)var1.y, (float)var1.z);
         } else {
            this.triggerShockwave((float)var2[0], (float)var2[1], (float)var2[2]);
         }
      }
   }

   private static void trace(String var0) {
      if (TRACE) {
         System.err.println("[trace] " + var0);
      }
   }

   private void probe(String var1) {
      if (GLPROBE) {
         int var2 = GL45C.glGetError();
         if (var2 != 0) {
            System.err.println("[probe] " + var1 + " -> GL error 0x" + Integer.toHexString(var2));
         }
      }
   }

   public void render(
      World var1,
      Player var2,
      float var3,
      double var4,
      int var6,
      int var7,
      Raycast.Hit var8,
      int var9,
      int var10,
      boolean var11,
      MobRenderer var12,
      List<Mob> var13,
      CombatFx var14,
      List<ItemEntity> var15,
      HandRenderer var16
   ) {
      this.frame++;
      this.rainClock += var3;
      // R21 WET SCREEN: lens wetness accumulation. The skylight gate is the
      // same one the rain-streak pass uses (sky 15 = under a roof -> no wet).
      // Wets in ~2 s of steady rain, dries in ~25 s after it stops.
      if (var1.weather != null) {
         float rWetRain = var1.weather.rainAmount();
         int rSkyX = (int)Math.floor(var2.x);
         int rSkyY = (int)Math.floor(var2.y + 1.6);
         int rSkyZ = (int)Math.floor(var2.z);
         int rSky = var1.getSky(rSkyX, rSkyY, rSkyZ);
         float rOutdoor = rSky >= 14 ? 0.0F : (float)(14 - Math.min(14, rSky)) / 14.0F;
         float rTarget = rWetRain * rOutdoor;
         if (rTarget > this.rainWetness) {
            this.rainWetness += (rTarget - this.rainWetness) * Math.min(1.0F, var3 * 0.5F);
         } else {
            this.rainWetness -= this.rainWetness * Math.min(1.0F, var3 * 0.04F);
         }

         if (this.rainWetness < 0.0015F) {
            this.rainWetness = 0.0F;
         }

         this.rainWetness = Math.clamp(this.rainWetness, 0.0F, 1.0F);
      }
      trace("F0-render-start");
      this.profT0 = System.nanoTime();
      boolean var17 = var2.headUnder();
      int var18 = var2.headInLava() ? 2 : (var17 ? 1 : 0);
      // W1 (Stratum-3 water visibility): the dive lamp - rig lantern ON or a
      // held torch/lantern/glowstone (the same ids collectDynamicLights lights
      // the world with). Underwater, carried light is the authored
      // counterplay: fog thins + brightens; an unlit dive keeps the murk.
      boolean rDiveLamp = var2.lanternOn
         || var2.heldItemId == Blocks.GLOWSTONE
         || var2.heldItemId == Blocks.LANTERN
         || var2.heldItemId == Blocks.TORCH;
      // R19 W3 (region fog): resolve the live water region ONCE per frame.
      // Index 0 is the default_shallows fallback, so any OTHER in-bounds
      // index is an authored region with its own fog identity; varWrFogMul
      // stays 1.0F outside authored regions (identical stock behavior).
      bf.water.WaterRuntime varWr = bf.water.WaterRuntime.active();
      bf.water.WaterRegionRegistry varWrReg = null;
      int varWrIdx = -1;
      float varWrFogMul = 1.0F;
      if (varWr != null) {
         varWrReg = varWr.registry();
         if (varWr.regionIdx > 0
             && varWr.regionIdx < varWrReg.getRegionCount()) {
            varWrIdx = varWr.regionIdx;
            varWrFogMul = varWrReg.fogDensityMult[varWrIdx];
            // STAGE-3A (region water identity): carry the authored region curl
            // (curlAmpMs / curlWaveLenM / curlFreqHz - already loaded by the
            // registry) for the water pass; outside authored regions the
            // default_shallows values keep the stock wave.
            this.waterCurlAmp = varWrReg.curlAmpMs[varWrIdx];
            this.waterCurlWaveLen = Math.max(4.0F, varWrReg.curlWaveLenM[varWrIdx]);
            this.waterCurlFreq = Math.max(0.005F, varWrReg.curlFreqHz[varWrIdx]);
         } else {
            // default_shallows (idx 0) carries the authored shelf curl too
            this.waterCurlAmp = varWrReg.curlAmpMs[0];
            this.waterCurlWaveLen = Math.max(4.0F, varWrReg.curlWaveLenM[0]);
            this.waterCurlFreq = Math.max(0.005F, varWrReg.curlFreqHz[0]);
         }
      }
      this.computeSky(var1, var4, var17, var18);
      if (var17 && var18 == 1 && rDiveLamp) {
         // lamp-lifted underwater fog color: the teal fog itself brightens
         // ~2x so the lit reach reads through the whole fog channel
         // (chunk.frag under-branch samples uFogColor directly)
         this.fogColor.set(0.075F, 0.22F, 0.27F);
      }
      if (varWrIdx >= 0 && var17 && var18 == 1) {
         // R19 W3 (region fog): while the head is under inside an authored
         // (non-default-shallows) region, the region's fogRgb replaces the
         // stock teal; the dive lamp keeps its ~2x brightening lift on top
         // so lit dives still read through. The matching fogDensityMult is
         // applied at the var85 Beer-Lambert computation below.
         int varWrRgb = varWrReg.fogRgb[varWrIdx];
         float varWrLift = rDiveLamp ? 2.0F : 1.0F;
         this.fogColor.set(
            (float)((varWrRgb >> 16) & 0xFF) * (1.0F / 255.0F) * varWrLift,
            (float)((varWrRgb >> 8) & 0xFF) * (1.0F / 255.0F) * varWrLift,
            (float)(varWrRgb & 0xFF) * (1.0F / 255.0F) * varWrLift);
      }
      double var19 = var2.px + (var2.x - var2.px) * (double)var3;
      double var21 = var2.py + (var2.y - var2.py) * (double)var3 + var2.eyeH() + (double)var2.eyeOffsetY;
      double var23 = var2.pz + (var2.z - var2.pz) * (double)var3;
      // stun/recoil/sway stay on CombatFx (no camera math owns them)
      float var29 = var14 != null ? var14.recoilPitch : 0.0F;
      float var30 = var14 != null ? var14.swayYaw : 0.0F;
      float var31 = var14 != null ? var14.swayPitch : 0.0F;
      // ---- R2/T1 (A3): CameraFeedback.integrate ONCE per frame on the
      // RENDER clock; every trauma/shake/kick/bob/land/roll/fov/flash
      // channel is consumed from its caller-owned out[9]. The old v5.9.1
      // 20 Hz view-bob sample is retired - the camera owns the bob now
      // (bobPhase advances on render dt at real m/s speed, so the walk
      // cycle is smooth at 30/60/144 fps by construction).
      CameraFeedback cam = var14 != null ? var14.camera() : null;
      float[] cf = this.camOut;
      double camSpeedMs = 0.0;
      double camVelX = 0.0;
      double camVelZ = 0.0;
      if (cam != null) {
         // R2-a: FeelSettings exposes the six accessibility clamps + the
         // master intensity; copied into the camera instance per frame
         // (seven field stores, zero allocation).
         cam.masterIntensity = FeelSettings.masterIntensity;
         cam.shakeIntensity = FeelSettings.shakeScale;
         cam.rollIntensity = FeelSettings.rollScale;
         cam.fovKickIntensity = FeelSettings.fovKickScale;
         cam.bobIntensity = FeelSettings.bobScale;
         cam.hitStopScale = FeelSettings.hitstopScale;
         cam.photosensitivityClamp = FeelSettings.flashClamp;
         double camNow = org.lwjgl.glfw.GLFW.glfwGetTime();
         float camDt = this.camPrevTime < 0.0
            ? 0.0166667F
            : (float)Math.min(0.1D, Math.max(0.0D, camNow - this.camPrevTime));
         this.camPrevTime = camNow;
         // R39-F SHAKE FIX: per-frame RENDER velocity from the INTERPOLATED
         // eye anchor. The old var2.vx*20 read the 20 TPS sim velocity, so the
         // FOV accel channel (-> CameraFeedback 105-106) and the TP look-ahead
         // (2578-2579) stepped at tick rate: an 8-12 m/s^2 spike on ONE frame
         // per tick, 0 on the rest -> a 20 Hz FOV/anchor sawtooth that read
         // as world shake while moving. One channel, four consumers (FOV,
         // look-ahead, boom velocity-lag, bob speed), zero allocation.
         if (camDt > 1.0E-4D && this.camEyePrevValid) {
            camVelX = (var19 - this.camEyePrevX) / (double)camDt;
            camVelZ = (var23 - this.camEyePrevZ) / (double)camDt;
            // a respawn/teleport must not spike the derivative
            if (Math.abs(var19 - this.camEyePrevX) > 4.0D || Math.abs(var23 - this.camEyePrevZ) > 4.0D) {
               camVelX = var2.vx * 20.0D;
               camVelZ = var2.vz * 20.0D;
            }
         } else {
            camVelX = var2.vx * 20.0D;
            camVelZ = var2.vz * 20.0D;
         }
         this.camEyePrevX = var19;
         this.camEyePrevZ = var23;
         this.camEyePrevValid = true;
         camSpeedMs = Math.sqrt(camVelX * camVelX + camVelZ * camVelZ);
         double accelX = camDt > 1.0E-4D ? (camVelX - this.camPrevVx) / (double)camDt : 0.0D;
         double accelZ = camDt > 1.0E-4D ? (camVelZ - this.camPrevVz) / (double)camDt : 0.0D;
         double fwdX = Math.sin((double)var2.yaw);
         double fwdZ = -Math.cos((double)var2.yaw);
         float accelFwd = (float)Math.clamp(accelX * fwdX + accelZ * fwdZ, -30.0D, 30.0D);
         this.camPrevVx = camVelX;
         this.camPrevVz = camVelZ;
         float strafeIn = (var2.right ? 1.0F : 0.0F) - (var2.left ? 1.0F : 0.0F);
         cam.integrate(camDt, (float)camSpeedMs, accelFwd, strafeIn, var2.onGround, !this.thirdPerson, cf);
         // B3: the camera hit-stop is PRESENTATION-ONLY - the scale rides
         // the presentation clock; the 20 TPS sim never sees it.
         PresentClock.publishScale(cam.inHitStop() ? cf[CameraFeedback.O_TIME_SCALE] : 0.0F);
         this.camFlash = cf[CameraFeedback.O_FLASH];
      } else {
         this.camFlash = 0.0F;
      }

      // R27 BRIEF E: the free-orbit offset re-centers (exp decay) on REAL
      // frame time whenever the orbit key is not held - the same real-time
      // law every other camera channel already follows (a camera hit-stop
      // window never freezes the orbit re-center).
      if (!this.tpOrbitHeld) {
         float r27OrbitDt = PresentClock.frameDt();
         this.tpOrbitYaw = ThirdPersonFeel.orbitRecenter(this.tpOrbitYaw, r27OrbitDt);
         this.tpOrbitPitch = ThirdPersonFeel.orbitRecenter(this.tpOrbitPitch, r27OrbitDt);
      }
      float var34 = var2.yaw + var30 + this.tpOrbitYaw;
      float var35 = (float)Math.clamp(
         (double)(var2.pitch + this.tpOrbitPitch + var29 + var31
            + (cam != null ? cf[CameraFeedback.O_KICK] + (float)Math.toRadians(cf[CameraFeedback.O_TILT_X]) : 0.0F)),
         -1.55, 1.55);
      // R2/T1: the FOV channel (kick + accel read) rides the projection
      float var36 = (float)this.rtx.fov + (var2.sprinting() ? 5.0F : 0.0F)
         + (cam != null ? cf[CameraFeedback.O_FOV] : 0.0F);
      double var37 = Math.cos((double)var35);
      double var39 = Math.sin((double)var34) * var37;
      double var41 = -Math.sin((double)var35);
      double var43 = -Math.cos((double)var34) * var37;
      // R2/T1 (A3.5): positional shake - the camera's METRES channels ride
      // the eye anchor along the live right axis (X) and world up (Y) so both
      // camera modes share ONE offset before the boom orbits it.
      if (cam != null) {
         double shRx = Math.cos((double)var34);
         double shRz = Math.sin((double)var34);
         var19 += shRx * (double)cf[CameraFeedback.O_SHAKE_X];
         var23 += shRz * (double)cf[CameraFeedback.O_SHAKE_X];
         var21 += (double)cf[CameraFeedback.O_SHAKE_Y];
      }
      // ROUND 10 + R2/T1: the third-person camera - the boom length now
      // (a) follows the camera.tpDistance setting, (b) tightens 25% while the
      // player is mid-attack (combat zoom, readable arcs), (c) eases toward
      // its target at 12/s (no snap on view changes), (d) pulls to the
      // right-shoulder offset so the crosshair owns the screen, (e) leads
      // the anchor by 0.22 s of REAL velocity (look-ahead, capped 1.2 m)
      // and eases the boom back with speed (velocity-lag boom spring), and
      // (f) collides as a 0.28 m SPHERE (Raycast.sphereSweep) so corners and
      // partial slabs can no longer clip the near plane.
      if (this.thirdPerson) {
         double varDistTarget = (double) FeelSettings.tpDistance + (double)this.tpZoomDeltaM;
         // R27 BRIEF E: the wheel zoom law (defense in depth - the input side
         // already clamps; the camera clamps again before anything reads it).
         varDistTarget = (double) ThirdPersonFeel.zoomClampMeters((float)varDistTarget);
         if (FeelSettings.tpCombatZoom && var2.actions != null && var2.actions.inOwnedAttackState()) {
            varDistTarget *= (double) ThirdPersonFeel.COMBAT_ZOOM_MULT;
         }
         // velocity-lag: the boom target eases back up to +30% with speed
         varDistTarget *= 1.0D + Math.min(0.30D, camSpeedMs * 0.012D);

         // R27 BRIEF E: retract FAST (a wall behind the player can never clip
         // the near plane), extend SLOW (the ease-out read stays). The alpha
         // timebase is the legacy one (kept - the battery pins the rates).
         double r27BoomRate = varDistTarget < this.tpBoomDist
            ? (double) ThirdPersonFeel.BOOM_RETRACT_RATE
            : (double) ThirdPersonFeel.BOOM_EXTEND_RATE;
         // R28 W5: the easing timebase is REAL frame dt now - the legacy
         // tick-partial made the alpha saturate (min(1, .016*12+partial*12))
         // at every frame rate <= ~240 fps, so every zoom/combat/speed-lag
         // transition was a 1-frame snap despite the authored rates.
         double r27FrameDt = (double) PresentClock.frameDt();
         this.tpBoomDist += (varDistTarget - this.tpBoomDist) * Math.min(1.0D, r27FrameDt * r27BoomRate);
         double varDist = this.tpBoomDist;
         // look-ahead: the anchor leads real velocity (cap 1.2 m per axis)
         if (cam != null) {
            var19 += Math.max(-1.2D, Math.min(1.2D, camVelX * 0.22D));
            var23 += Math.max(-1.2D, Math.min(1.2D, camVelZ * 0.22D));
         }

         // G-A3.4 + R27 BRIEF E: the swept-sphere boom collision now probes
         // THREE parallel rays - the center axis plus two lateral whiskers at
         // +-WHISKER_LATERAL_M along the camera's ground right axis - and the
         // arm takes the SHORTEST safe distance, so the 0.28 m camera sphere
         // can no longer clip a wall it slides past SIDEWAYS. Caller-owned
         // scratch, zero alloc (the one boomSweep array serves all three).
         ThirdPersonFeel.cameraRightXZ(var34, this.tpWhiskerRight);
         double varSafeDist = varDist;
         for (int r27w = 0; r27w < 3; r27w++) {
            float r27Off = r27w == 0 ? 0.0F
               : (r27w == 1 ? ThirdPersonFeel.WHISKER_LATERAL_M : -ThirdPersonFeel.WHISKER_LATERAL_M);
            Raycast.sphereSweep(var1,
               var19 + (double)(this.tpWhiskerRight[0] * r27Off), var21,
               var23 + (double)(this.tpWhiskerRight[1] * r27Off),
               -var39, -var41, -var43, varSafeDist, 0.28D, this.boomSweep);
            if (this.boomSweep[Raycast.SWEEP_BLOCKED] > 0.5F) {
               varSafeDist = Math.min(varSafeDist,
                  Math.max((double) ThirdPersonFeel.ARM_MIN_M, (double)this.boomSweep[Raycast.SWEEP_DIST]));
            }
         }
         // R28 W5: the collision pull-in is SPRUNG now (retract fast so a
         // wall can never clip the near plane, extend slow so the release
         // reads as an ease) instead of the one-frame teleport.
         double r28ArmRate = varSafeDist < this.tpArmDist
            ? (double) ThirdPersonFeel.BOOM_RETRACT_RATE
            : (double) ThirdPersonFeel.BOOM_EXTEND_RATE;
         this.tpArmDist += (varSafeDist - this.tpArmDist) * Math.min(1.0D, r27FrameDt * r28ArmRate);
         varDist = this.tpArmDist;

         // right-shoulder offset: slide the eye along the camera's local
         // right axis, then re-sweep so the offset itself can not clip walls
         double varSh = (double) FeelSettings.tpShoulder;
         if (varSh > 0.001D) {
            double varRightX = Math.cos((double)var34);
            double varRightZ = Math.sin((double)var34);
            Raycast.sphereSweep(var1, var19, var21, var23, varRightX, 0.0D, varRightZ, varSh + 0.1D, 0.28D, this.boomSweep);
            if (this.boomSweep[Raycast.SWEEP_BLOCKED] > 0.5F) {
               varSh *= 0.35;
            }

            var19 += varRightX * varSh;
            var23 += varRightZ * varSh;
         }

         var19 -= var39 * varDist;
         var21 -= var41 * varDist;
         var23 -= var43 * varDist;
      }
      this.resize(var6, var7);
      // R28 W2: the underwater presentation now follows the RENDER CAMERA as
      // well as the player's head - a spectator/free camera (or the TP boom)
      // that dips below the surface gets the same dive fog, sky darkening and
      // post tint instead of a bright "hole". Presentation-only (a render-
      // side world sample; the 20 TPS sim and Player.air stay authoritative).
      if (var1 != null) {
         int r28CamBlk = var1.getBlock((int)Math.floor(var19), (int)Math.floor(var21), (int)Math.floor(var23));
         if (r28CamBlk == Blocks.WATER && var18 == 0) {
            var18 = 1;
         } else if (r28CamBlk == Blocks.LAVA && var18 == 0) {
            var18 = 2;
         }
      }
      // R20.2 Nature Showcase mode 1: ORTHOGRAPHIC SILHOUETTE - the studio
      // 6 px/cell check (view height = screenH/6 blocks), flat albedo debug
      // channel, ortho projection instead of the game perspective. Mode 2
      // rides the per-block layer channel (block ids / emissives read-out).
      // The channel is ONLY touched while the showcase is active - the F3
      // debug-view keybind keeps full control otherwise.
      if (bf.debug.NatureShowcase.active()) {
         int r20scMode = bf.debug.NatureShowcase.mode();
         if (r20scMode == 1) {
            float r20vh = (float)var7 / 6.0F;
            float r20vw = r20vh * (float)var6 / (float)var7;
            this.proj.identity().ortho(-r20vw, r20vw, -r20vh, r20vh, -400.0F, 400.0F);
            this.debugChannel = 1; // flat unlit albedo (the silhouette channel)
         } else {
            this.proj.identity().perspective((float)Math.toRadians((double)var36), (float)var6 / (float)var7, 0.06F, 640.0F);
            this.debugChannel = r20scMode == 2 ? 7 : 0;
         }
      } else {
         this.proj.identity().perspective((float)Math.toRadians((double)var36), (float)var6 / (float)var7, 0.06F, 640.0F);
      }
      this.view
         .setLookAt(
            (float)var19,
            (float)var21,
            (float)var23,
            (float)(var19 + var39),
            (float)(var21 + var41),
            (float)(var23 + var43),
            0.0F,
            1.0F,
            0.0F
         );
      // R2/T1 (A3): the ROLL channel (trauma roll + noise roll, both already
      // roll-gain + photosensitivity scaled by the camera) + the strafe
      // tilt, as one local-Z rotation of the view (a camera-space roll about
      // the view axis; first-person halves it inside the camera math).
      if (cam != null) {
         float rollDeg = cf[CameraFeedback.O_ROLL] + cf[CameraFeedback.O_TILT_Y];
         if (rollDeg != 0.0F) {
            this.view.rotateLocalZ((float)Math.toRadians((double)rollDeg));
         }
      }
      this.curUnjitteredVP.set(this.proj).mul(this.view);
      this.invUnjitteredVP.set(this.curUnjitteredVP).invert();
      this.frameIndex++;
      float var45 = 0.0F;
      float var46 = 0.0F;
      if (this.rtx.taa) {
         int var47 = (int)(this.frameIndex % 16L + 1L);
         var45 = (halton(var47, 2) - 0.5F) * (2.0F / (float)Math.max(1, this.sceneW));
         var46 = (halton(var47, 3) - 0.5F) * (2.0F / (float)Math.max(1, this.sceneH));
      }

      this.jitterProj.set(this.proj);
      if (var45 != 0.0F) {
         this.jitterProj.m20(this.jitterProj.m20() + var45);
      }

      if (var46 != 0.0F) {
         this.jitterProj.m21(this.jitterProj.m21() + var46);
      }

      this.vp.set(this.jitterProj).mul(this.view);
      this.invVp.set(this.vp).invert();
      this.invProjJitter.set(this.jitterProj).invert();
      // v5.9.1: cull with the UNJITTERED frustum - the sub-pixel TAA jitter must
      // never decide visibility or chunks pop at the screen edges.
      this.updateFrustum(this.curUnjitteredVP);
      // R39-F: reset TAA history on ANY camera cut, not just >4 m teleports:
      // rotation snaps (V-key / scripted turns), the TP<->FP toggle (the boom
      // distance stays under the old 4 m threshold), FOV changes from a
      // settings APPLY and renderScale changes all left one frame of stale
      // prevJitteredVP -> wrong reprojection + ghost edges. The halton jitter
      // walk itself NEVER resets on velocity (it must stay continuous; the
      // history clamp owns motion) - only CUTS invalidate history.
      boolean r39Cut = Math.abs(var19 - this.lastTaaX) + Math.abs(var21 - this.lastTaaY) + Math.abs(var23 - this.lastTaaZ) > 4.0
         || Math.abs(var34 - this.lastTaaYaw) > 0.35F
         || Math.abs(var35 - this.lastTaaPitch) > 0.25F
         || (this.lastTaaFov > 0.0F && Math.abs(var36 - this.lastTaaFov) > 0.5F)
         || this.lastTaaThird != this.thirdPerson;
      if (r39Cut) {
         this.taaHistoryValid = false;
      }
      this.lastTaaYaw = var34;
      this.lastTaaPitch = var35;
      this.lastTaaFov = var36;
      this.lastTaaThird = this.thirdPerson;

      this.lastTaaX = var19;
      this.lastTaaY = var21;
      this.lastTaaZ = var23;
      this.lastCamX = var19;
      this.lastCamY = var21;
      this.lastCamZ = var23;
      double var53 = Math.cos((double)var34);
      double var55 = 0.0;
      double var57 = Math.sin((double)var34);
      double var59 = var55 * var43 - var57 * var41;
      double var61 = var57 * var39 - var53 * var43;
      double var63 = var53 * var41 - var55 * var39;
      double var65 = Math.sqrt(var59 * var59 + var61 * var61 + var63 * var63);
      if (var65 > 1.0E-6) {
         var59 /= var65;
         var61 /= var65;
         var63 /= var65;
      }

      if (var14 != null) {
         int var67 = (int)Math.floor(var2.x);
         int var68 = (int)Math.floor(var2.y + var2.eyeH());
         int var69 = (int)Math.floor(var2.z);
         int var70 = var1.getSky(var67, var68, var69);
         int var71 = var1.getBlk(var67, var68, var69);
         float var72 = (float)Math.clamp((Math.sin(var4 * Math.PI * 2.0) + 0.18) / 0.36, 0.14, 1.0);
         float var73 = Math.max((float)var70 / 15.0F * var72, (float)var71 / 15.0F);
         float var74 = Math.clamp(1.0F - var73 * 1.5F, 0.0F, 1.0F);
         var14.gloom = var14.gloom + (var74 - var14.gloom) * 0.055F;
      }

      // W1 (Stratum-3 water visibility): the dive-lamp fog thinning. With
      // a carried light the underwater Beer-Lambert density halves
      // (0.016 -> 0.0075: ~8 m unlit murk -> ~16 m lit reach); unlit dives
      // keep the authored pressure. fogColor lift happens at computeSky.
      // R19 W3 (region fog): the authored region's fogDensityMult scales the
      // underwater branch only (varWrFogMul is 1.0F in default shallows and
      // when no WaterRuntime is bound), so surface/air fog is untouched.
      float var85 = this.rtx.fog
         ? (var17 ? (rDiveLamp ? 0.0075F : 0.016F) * varWrFogMul : 2.6E-5F * (1.0F + 9.0F * this.gloom) * this.weatherFogMul)
         : 0.0F;
      this.curFogDensity = var85;
      if (this.rtx.shadows) {
         this.csm
            .updateCascades(
               this.view,
               (float)Math.toRadians((double)var36),
               (float)var6 / (float)var7,
               0.06F,
               this.shadeDir,
               this.shadowSize,
               this.csmMatrices,
               this.csmTexelWorld
            );
      }

      Settings.get().poll(this);
      boolean var86 = this.rtx.gi > 0;
      if (var86) {
         this.updateRegion(var1, var2);
      }

      this.ubo.time = (float)this.frame * 0.016F;
      // ENG-T4 (SWAY): resolve the Environmental Shear Vector once per frame -
      // the CAMERA stratum's authored wind direction (strata_layout.json
      // landforms.hexBenches.windDir, normalized at load) - plus the
      // deterministic wind clock phase. The baked kit sway markers displace
      // along this vector in chunk.vert/shadow.vert.
      if (var1.gen != null && var1.gen.strata != null) {
         int varWSt = var1.gen.getStratumAt((int)Math.floor(this.lastCamX), (int)Math.floor(this.lastCamZ));
         bf.world.gen.StrataLayout.Stratum varWStr = var1.gen.strata.stratum(varWSt);
         if (varWStr != null) {
            this.windDirX = (float)varWStr.windX;
            this.windDirZ = (float)varWStr.windZ;
            String varWName = varWStr.name == null ? "" : varWStr.name.trim().toLowerCase().replace(' ', '_');
            this.windDriverName = "environmental_shear:strata_layout.windDir[s" + varWSt + ":" + varWName + "]";
         }
      }
      this.windPhase = (float)((double)this.frame * 0.016 * 0.125 * Math.PI * 2.0);
      // STAGE-3A: resolve the camera's blended per-stratum atmosphere and
      // upload UBO binding 2 (u_biomeFogColorDensity) BEFORE any pass that
      // reads it renders (chunk / water passes + the sky tint below).
      this.updateBiomeAtmosphere(var1, var19, var21, var23, var17);
      this.ubo.worldGravity = 0.08F;
      if (var14 != null) {
         this.ubo.gloomDensity = var14.gloom;
         this.ubo.combatFeedback[0] = var14.damage;
         this.ubo.combatFeedback[1] = var14.stun;
         this.ubo.combatFeedback[2] = var14.blind;
         this.ubo.combatFeedback[3] = var14.damageAngle;
      } else {
         this.ubo.gloomDensity = 0.0F;
         Arrays.fill(this.ubo.combatFeedback, 0.0F);
      }

      Arrays.fill(this.ubo.shockwaveOriginTime, 0.0F);
      if (this.shockwaveOriginTime[3] > 0.0F) {
         System.arraycopy(this.shockwaveOriginTime, 0, this.ubo.shockwaveOriginTime, 0, 4);
      }

      this.ubo.visorLensMode = this.visorLensMode;
      trace("A-buildmachines");
      this.buildMachineMesh(var1, this.machines);
      this.probe("A-machines-built");
      trace("B-buildentities");
      if (var12 != null && var13 != null && !var13.isEmpty()) {
         var12.buildEntityMeshes(var13, var1, this, var3);
      }

      this.probe("B-entities-built");
      this.probe("C-before-lights");
      this.collectDynamicLights(var1, var2);
      if (var13 != null) {
         float var87 = (float)Math.clamp((Math.sin(var4 * Math.PI * 2.0) + 0.18) / 0.36, 0.0, 1.0);

         for (Mob var91 : var13) {
            if (var91 instanceof GloomStalker var93 && !var91.dead) {
               float var101 = this.dynamicLights.illuminationAt((float)var93.x, (float)(var93.y + 0.8), (float)var93.z);
               int var109 = var1.getSky((int)Math.floor(var93.x), (int)Math.floor(var93.y + 1.0), (int)Math.floor(var93.z));
               float var75 = (float)var109 / 15.0F * var87;
               // STRATA 1.0 perf: fill-into variant - no float[3] per gloom mob per frame
               this.dynamicLights.strongestLightAtInto((float)var93.x, (float)(var93.y + 0.8), (float)var93.z, this.gloomLightScratch);
               var93.updateLightExposure(var101 + var75, (double)this.gloomLightScratch[0], (double)this.gloomLightScratch[1]);
            }

            if (var91 instanceof GloomLurker var94 && !var91.dead) {
               float var102 = this.dynamicLights.illuminationAt((float)var94.x, (float)(var94.y + 0.8), (float)var94.z);
               int var110 = var1.getSky((int)Math.floor(var94.x), (int)Math.floor(var94.y + 1.0), (int)Math.floor(var94.z));
               float var115 = (float)var110 / 15.0F * var87 * 15.0F;
               this.dynamicLights.strongestLightAtInto((float)var94.x, (float)(var94.y + 0.8), (float)var94.z, this.gloomLightScratch);
               var94.updateLightExposure(Math.max(var102, var115), (double)this.gloomLightScratch[0], (double)this.gloomLightScratch[1]);
            }
         }
      }

      this.ubo.activePointLights = this.dynamicLights.count;
      this.ubo.update();
      this.ubo.updateLights(this.dynamicLights);
      this.probe("D-ubo-done");
      List<Mesh> var88 = this.visibleList;
      var88.clear();
      this.anyVisibleGlass = false;
      this.anyVisibleLiquid = false;
      this.lastTriCount = 0;
      this.drawChunkCount = 0;
      this.drawCalls = 0;
      int var90 = 0;
      int var92 = 0;

      for (Chunk var103 : var1.map.values()) {
         if (var103.stage.ordinal() >= Chunk.Stage.MESHED.ordinal()) {
            var90++;
         }
      }

      // STRATA 1.0 perf: the visible pass walks the mesh map through the
      // cached chunk backref - the old meshes.get(Chunk.key(..)) boxed a Long
      // per meshed chunk PER FRAME (~1k boxes/frame).
      for (Mesh var111 : this.meshes.values()) {
         Chunk var103c = var111.chunk;
         if (var103c != null
            && var103c.stage.ordinal() >= Chunk.Stage.MESHED.ordinal()
            && (var111.countO != 0 || var111.countC != 0 || var111.countT != 0 || var111.countL != 0 || var111.kitVerts != 0)) {
            var92++;
            if (this.chunkVisible(var111)) {
               var88.add(var111);
               if (var111.countT != 0) {
                  this.anyVisibleGlass = true;
               }

               if (var111.countL != 0) {
                  this.anyVisibleLiquid = true;
               }

               this.lastTriCount = this.lastTriCount + var111.triCount;
               this.drawChunkCount++;
            }
         }
      }

      this.diagMeshed = var90;
      this.diagNonEmpty = var92;
      this.diagVisible = var88.size();
      if (this.frame == 10L) {
         System.out.println("[diag] meshed=" + var90 + " nonEmpty=" + var92 + " visible=" + var88.size() + " tris=" + this.lastTriCount);
      }

      trace("C-vislist");
      // R14 E3: front-to-back opaque ordering (measured in bench_empty vs the
      // unordered baseline; the win is hardware early-Z - llvmpipe shows the
      // sort itself is free at 30..300 visible chunks)
      if (!var88.isEmpty()) {
         for (Mesh vm : var88) {
            vm.sortDist = this.dist2(vm, this.lastCamX, this.lastCamZ);
         }
         var88.sort(NEAR_FIRST);
      }
      if (this.rtx.shadows) {
         GL45C.glBindFramebuffer(36160, this.shadowFbo);
         GL45C.glViewport(0, 0, this.shadowSize, this.shadowSize);
         GL45C.glEnable(2929);
         GL45C.glDepthFunc(515);
         GL45C.glColorMask(false, false, false, false);
         GL45C.glDepthMask(true);
         GL45C.glDepthFunc(515);
         GL45C.glEnable(34383);
         GL45C.glEnable(32823);
         GL45C.glPolygonOffset(1.5F, 2.0F);
         GL45C.glDisable(2884);
         this.shadowProg.bind();
         GL45C.glActiveTexture(33984);
         GL45C.glBindTexture(35866, this.atlas.albedoTexture());
         this.shadowProg.set("uAtlas", 0);
         this.shadowProg.set("uOffset", 0.0F, 0.0F, 0.0F);
         this.shadowProg.set("uAlphaTest", 0);
         // ENG-T4: the shadow sway matches chunk.vert (leaf shadows follow the
         // bending canopy)
         this.shadowProg.set("uWindDir", this.windDirX, this.windDirZ);
         this.shadowProg.set("uWindPhase", this.windPhase);

         for (int var96 = 0; var96 < 3; var96++) {
            GL45C.glFramebufferTextureLayer(36160, 36096, this.shadowTexArray, 0, var96);
            GL45C.glClear(256);
            this.probe("csm-c" + var96 + "-clear");
            this.shadowProg.set("uLightVP", this.csmMatrices[var96]);
            this.probe("csm-c" + var96 + "-uniform");
            int var104 = 0;

            for (Mesh var116 : var88) {
               if (var116.countO != 0) {
                  GL45C.glBindVertexArray(var116.vaoO);
                  GL45C.glBindBuffer(34963, var116.iboO);
                  GL45C.glDrawElements(4, var116.countO, 5125, 0L);
                  bf.debug.Observe.countDraw();
                  if (++var104 == 1) {
                     this.probe("csm-c" + var96 + "-firstdraw");
                  }
               }
            }

            this.probe("csm-c" + var96 + "-terrain");
            if (this.machineVerts > 0) {
               GL45C.glBindVertexArray(this.machineVao);
               GL45C.glDrawArrays(4, 0, this.machineVerts);
               bf.debug.Observe.countDraw();
            }

            // ENG-T1 (KIT OPTION A): the per-chunk static kit VBOs join the
            // cascade shadow pass through the SAME visibleList the terrain
            // shadows draw from - canopy finally casts shadows too (it is
            // real geometry now, not a capacity lottery).
            this.drawStaticKitShadow(var88);

            if (this.entityVerts > 0) {
               GL45C.glBindVertexArray(this.entityVao);
               GL45C.glDrawArrays(4, 0, this.entityVerts);
               bf.debug.Observe.countDraw();
            }

            this.probe("csm-c" + var96 + "-accum");
            if (var12 != null && var13 != null && !var13.isEmpty()) {
               var12.renderShadow(var13, this.csmMatrices[var96], this.shadowProg, var3);
            }

            this.probe("csm-c" + var96 + "-mobs");
            this.shadowProg.set("uAlphaTest", 1);

            for (Mesh var117 : var88) {
               if (var117.countC != 0) {
                  GL45C.glBindVertexArray(var117.vaoC);
                  GL45C.glBindBuffer(34963, var117.iboC);
                  GL45C.glDrawElements(4, var117.countC, 5125, 0L);
                  bf.debug.Observe.countDraw();
               }
            }

            this.shadowProg.set("uAlphaTest", 0);
         }

         GL45C.glBindVertexArray(0);
         GL45C.glColorMask(true, true, true, true);
         GL45C.glDisable(32823);
         GL45C.glDisable(34383);
         GL45C.glEnable(2929);
         if (this.cullEnabled) {
            GL45C.glEnable(2884);
         }
      }

      this.probe("csm-pass");
      trace("D-csm-done");
      GL45C.glBindFramebuffer(36160, this.gbufferFbo);
      GL45C.glViewport(0, 0, this.sceneW, this.sceneH);
      GL45C.glClearColor(0.0F, 0.0F, 0.0F, 1.0F);
      GL45C.glClear(16640);
      GL45C.glEnable(2929);
      GL45C.glDepthFunc(515);
      GL45C.glDepthMask(true);
      if (this.cullEnabled) {
         GL45C.glEnable(2884);
      } else {
         GL45C.glDisable(2884);
      }

      GL45C.glCullFace(1029);
      this.prepassShader.bind();
      GL45C.glActiveTexture(33984);
      GL45C.glBindTexture(35866, this.atlas.albedoTexture());
      this.prepassShader.set("uAlbedo", 0);
      this.prepassShader.set("uVP", this.vp);
      // R28 (texture-glitch RC#3): the prepass sways by the SAME wind clock +
      // axis as the color pass - see the prepass.vert note. Without these the
      // GTAO/GI/SSR depth read a differently-swayed surface every frame.
      this.prepassShader.set("uWindDir", this.windDirX, this.windDirZ);
      this.prepassShader.set("uWindPhase", this.windPhase);

      for (Mesh var105 : var88) {
         if (var105.countO != 0) {
            GL45C.glBindVertexArray(var105.vaoO);
            GL45C.glBindBuffer(34963, var105.iboO);
            GL45C.glDrawElements(4, var105.countO, 5125, 0L);
            bf.debug.Observe.countDraw();
         }
      }

      GL45C.glDisable(2884);

      for (Mesh var106 : var88) {
         if (var106.countC != 0) {
            GL45C.glBindVertexArray(var106.vaoC);
            GL45C.glBindBuffer(34963, var106.iboC);
            GL45C.glDrawElements(4, var106.countC, 5125, 0L);
            bf.debug.Observe.countDraw();
         }
      }

      if (this.cullEnabled) {
         GL45C.glEnable(2884);
      }

      GL45C.glDisable(2884);
      if (this.machineVerts > 0) {
         GL45C.glBindVertexArray(this.machineVao);
         GL45C.glDrawArrays(4, 0, this.machineVerts);
         bf.debug.Observe.countDraw();
      }

      if (this.entityVerts > 0) {
         GL45C.glBindVertexArray(this.entityVao);
         GL45C.glDrawArrays(4, 0, this.entityVerts);
         bf.debug.Observe.countDraw();
      }

      if (this.cullEnabled) {
         GL45C.glEnable(2884);
      }

      if (var12 != null && var13 != null && !var13.isEmpty()) {
         var12.renderPrepass(var13, this.vp, var3);
      }

      // R28 (texture-glitch RC#3b): the KIT lane (baked tree canopies,
      // machine props) finally contributes depth + normals to the prepass -
      // mirrors drawStaticKitShadow. Without it GTAO/GI/SSR treated every
      // canopy cell as absent, so their shading detached from the scene
      // (dark seams that flickered against the swaying crown).
      GL45C.glDisable(2884);
      for (Mesh var105k : var88) {
         if (var105k.kitVerts > 0) {
            GL45C.glBindVertexArray(var105k.kitVao);
            GL45C.glDrawArrays(4, 0, var105k.kitVerts);
            bf.debug.Observe.countDraw();
         }
      }
      if (this.cullEnabled) {
         GL45C.glEnable(2884);
      }

      GL45C.glBindFramebuffer(36008, this.gbufferFbo);
      GL45C.glBindFramebuffer(36009, this.taaDepthFbo);
      GL45C.glBlitFramebuffer(0, 0, this.sceneW, this.sceneH, 0, 0, this.sceneW, this.sceneH, 256, 9728);
      if (var86) {
         GL45C.glBindFramebuffer(36008, this.gbufferFbo);
         GL45C.glBindFramebuffer(36009, this.prevDepthFbo);
         GL45C.glBlitFramebuffer(0, 0, this.sceneW, this.sceneH, 0, 0, this.sceneW, this.sceneH, 256, 9728);
      }

      trace("E-prepass-done");
      if (this.rtx.gtao) {
         GL45C.glDisable(2929);
         this.gtaoProg.bind();
         GL45C.glBindImageTexture(0, this.aoRawTex, 0, false, 0, 35001, 33321);
         GL45C.glActiveTexture(33984);
         GL45C.glBindTexture(3553, this.sceneDepth);
         GL45C.glActiveTexture(33985);
         GL45C.glBindTexture(3553, this.sceneNormal);
         this.gtaoProg.set("uDepth", 0);
         this.gtaoProg.set("uNormal", 1);
         this.gtaoProg.set("uInvProj", this.invProjJitter);
         this.gtaoProg.set("uView", this.view);
         this.gtaoProg.set("uFullSize", (float)this.sceneW, (float)this.sceneH);
         this.gtaoProg.set("uFrameIndex", (int)(this.frame % 65536L));
         this.gtaoProg.set("uSlices", this.softwareGL ? 1 : 2);
         this.gtaoProg.set("uSteps", this.softwareGL ? 2 : 4);
         GL45C.glDispatchCompute((this.gtaoW + 7) / 8, (this.gtaoH + 7) / 8, 1);
         GL45C.glMemoryBarrier(40);

         for (int var99 = 0; var99 < 2; var99++) {
            this.gtaoBlurProg.bind();
            int var107 = var99 == 0 ? this.aoTempTex : this.aoBlurTex;
            int var114 = var99 == 0 ? this.aoRawTex : this.aoTempTex;
            GL45C.glBindImageTexture(0, var107, 0, false, 0, 35001, 33321);
            GL45C.glActiveTexture(33984);
            GL45C.glBindTexture(3553, var114);
            GL45C.glActiveTexture(33985);
            GL45C.glBindTexture(3553, this.sceneDepth);
            this.gtaoBlurProg.set("uInAO", 0);
            this.gtaoBlurProg.set("uDepth", 1);
            this.gtaoBlurProg.set("uDir", var99 == 0 ? 1 : 0, var99 == 0 ? 0 : 1);
            GL45C.glDispatchCompute((this.gtaoW + 7) / 8, (this.gtaoH + 7) / 8, 1);
            GL45C.glMemoryBarrier(40);
         }
      }

      this.probe("prepass-gtao");
      trace("F-gtao-done");
      float var100 = 0.14F;
      double var108 = Math.abs(var19 - (double)this.lastRtCamX) + Math.abs(var21 - (double)this.lastRtCamY) + Math.abs(var23 - (double)this.lastRtCamZ);
      this.lastRtCamX = (float)var19;
      this.lastRtCamY = (float)var21;
      this.lastRtCamZ = (float)var23;
      if (var108 > 0.01) {
         var100 = 0.35F;
      }

      boolean var118 = var108 <= 0.002
         && (double)Math.abs(var34 - this.lastRtYaw) < 0.001
         && (double)Math.abs(var35 - this.lastRtPitch) < 0.001
         && !this.regionTouched
         && this.frame - (long)this.lastRtFrame < 20L;
      this.regionTouched = false;
      int var120 = this.useRtA ? this.rtTexA : this.rtTexB;
      if (var86 && !var118) {
         this.lastRtFrame = (int)this.frame;
         this.lastRtYaw = var34;
         this.lastRtPitch = var35;
         GL45C.glDisable(2929);
         int var77 = this.useRtA ? this.rtTexA : this.rtTexB;
         int var78 = this.useRtA ? this.rtTexB : this.rtTexA;
         this.rtShader.bind();
         GL45C.glBindImageTexture(0, var78, 0, false, 0, 35001, 34842);
         GL45C.glActiveTexture(33984);
         GL45C.glBindTexture(3553, this.sceneDepth);
         GL45C.glActiveTexture(33985);
         GL45C.glBindTexture(3553, var77);
         GL45C.glActiveTexture(33986);
         GL45C.glBindTexture(32879, this.voxTex);
         GL45C.glActiveTexture(33987);
         GL45C.glBindTexture(32879, this.litTex);
         GL45C.glActiveTexture(33989);
         GL45C.glBindTexture(32879, this.colTex);
         GL45C.glActiveTexture(33990);
         GL45C.glBindTexture(3553, this.sceneNormal);
         GL45C.glActiveTexture(33991);
         GL45C.glBindTexture(3553, this.prevDepthTex);
         this.rtShader.set("uDepth", 0);
         this.rtShader.set("uHistory", 1);
         this.rtShader.set("uVox", 2);
         this.rtShader.set("uLit", 3);
         this.rtShader.set("uCol", 5);
         this.rtShader.set("uNormal", 6);
         this.rtShader.set("uPrevDepth", 7);
         this.rtShader.set("uRegionMin", this.regionMinX, 0, this.regionMinZ);
         this.rtShader.set("uRegionXZ", 128);
         this.rtShader.set("uRegionY", 256);
         this.rtShader.set("uInvVP", this.invVp);
         this.rtShader.set("uPrevVP", this.prevVp);
         this.rtShader.set("uCam", (float)var19, (float)var21, (float)var23);
         this.rtShader.set("uSunColor", this.sunColor);
         this.rtShader.set("uSkyAmbient", this.skyAmbient);
         this.rtShader.set("uFogColor", this.fogColor);
         this.rtShader.set("uWarmLight", this.warmLight);
         this.rtShader.set("uDim", this.rtW, this.rtH);
         this.rtShader.set("uFrame", (int)(this.frame % 65536L));
         this.rtShader.set("uShadowOn", this.rtx.shadows ? 1.0F : 0.0F);
         this.rtShader.set("uGIOn", this.rtx.gi > 0 ? 1.0F : 0.0F);
         this.rtShader.set("uBlend", var100);
         this.rtShader.set("uQuality", (float)this.rtx.gi);
         GL45C.glDispatchCompute((this.rtW + 7) / 8, (this.rtH + 7) / 8, 1);
         GL45C.glMemoryBarrier(40);
         this.useRtA = !this.useRtA;
         var120 = var78;
      }

      int var121 = var120;
      if (var86 && this.rtx.denoise && !var118) {
         GL45C.glDisable(2929);
         this.denoiseShader.bind();
         int[] var122 = RT_DENOISE_STEPS;
         float[] var79 = RT_DENOISE_SIGMA;
         int var80 = var120;

         for (int var81 = 0; var81 < 3; var81++) {
            int var82 = var81 % 2 == 0 ? this.denoiseTexA : this.denoiseTexB;
            GL45C.glBindImageTexture(0, var82, 0, false, 0, 35001, 34842);
            GL45C.glActiveTexture(33984);
            GL45C.glBindTexture(3553, var80);
            GL45C.glActiveTexture(33985);
            GL45C.glBindTexture(3553, this.sceneNormal);
            GL45C.glActiveTexture(33986);
            GL45C.glBindTexture(3553, this.sceneDepth);
            this.denoiseShader.set("uIn", 0);
            this.denoiseShader.set("uNormal", 1);
            this.denoiseShader.set("uDepth", 2);
            this.denoiseShader.set("uDim", this.rtW, this.rtH);
            this.denoiseShader.set("uStep", var122[var81]);
            this.denoiseShader.set("uSigmaZ", var79[var81]);
            this.denoiseShader.set("uSigmaN", 32.0F);
            GL45C.glDispatchCompute((this.rtW + 7) / 8, (this.rtH + 7) / 8, 1);
            GL45C.glMemoryBarrier(40);
            var80 = var82;
         }

         var121 = this.denoiseTexA;
      } else if (var86 && this.rtx.denoise && var118) {
         var121 = this.denoiseTexA;
      }

      if (!var86) {
         var121 = this.blackTex();
      }

      this.probe("rt-denoise");
      trace("G-rt-done");
      this.profFrameMark = System.nanoTime();
      this.profSky = this.profFrameMark - this.profT0;
      GL45C.glBindFramebuffer(36160, this.sceneFbo);
      GL45C.glViewport(0, 0, this.sceneW, this.sceneH);
      GL45C.glClearColor(this.fogColor.x, this.fogColor.y, this.fogColor.z, 1.0F);
      GL45C.glClear(16384);
      GL45C.glEnable(2929);
      GL45C.glDepthFunc(515);
      GL45C.glDepthMask(true);
      if (this.cullEnabled) {
         GL45C.glEnable(2884);
      } else {
         GL45C.glDisable(2884);
      }

      GL45C.glCullFace(1029);
      GL45C.glDisable(2929);
      GL45C.glDepthMask(false);
      this.skyShader.bind();
      GL45C.glActiveTexture(33984);
      this.skyShader.set("uCamPos", (float)var19, (float)(var21), (float)var23);
      this.skyShader.set("uInvVP", this.invVp);
      this.skyShader.set("uSunDir", this.sunDir);
      this.skyShader.set("uSunColor", this.sunColor);
      this.skyShader.set("uSkyAmbient", this.skyAmbient);
      // STAGE-3A: the sky's horizon fog band carries the same per-stratum
      // biome composite the ground fog renders (biomeSkyFog is the CPU
      // mirror of chunk.frag's palette x tod-luma composite), so the horizon
      // never fights the ground fog across ring boundaries.
      this.skyShader.set("uFogColor", var17 ? this.fogColor : this.biomeSkyFog);
      this.skyShader.set("uTime", (float)((double)this.frame * 0.016));
      this.skyShader.set("uNight", Math.clamp(-this.sunDir.y * 6.0F + 0.4F, 0.0F, 1.0F));
      this.skyShader.set("uUnder", var18);
      GL45C.glBindVertexArray(this.fsVao);
      GL45C.glDrawArrays(4, 0, 3);
      bf.debug.Observe.countDraw();
      GL45C.glEnable(2929);
      GL45C.glDepthMask(true);
      this.profTerrain = System.nanoTime() - this.profFrameMark;
      this.profFrameMark = System.nanoTime();
      this.gpuTimeBegin(0);
      GL45C.glDepthFunc(Boolean.getBoolean("strata.equal") ? 514 : 515);
      this.chunkShader.bind();
      GL45C.glActiveTexture(33984);
      GL45C.glBindTexture(35866, this.atlas.albedoTexture());
      GL45C.glActiveTexture(33985);
      GL45C.glBindTexture(35866, this.atlas.matTexture());
      GL45C.glActiveTexture(33986);
      GL45C.glBindTexture(3553, var121);
      this.chunkShader.set("uAlbedo", 0);
      this.chunkShader.set("uMat", 1);
      this.chunkShader.set("uRT", 2);
      // R33C: the rain-wetness read (unit 8; albedo 0 / mat 1 / RT 2 /
      // shadow / GTAO / height / sceneTex 7 all stay put). Pushed on every
      // chunk-pass variant so opaque + cutout + ghost passes agree.
      GL45C.glBindTextureUnit(8, this.wetTex);
      this.chunkShader.set("uWetTex", 8);
      this.chunkShader.set("uWetRegion", (float) this.regionMinX, (float) this.regionMinZ);
      this.chunkShader.set("uWetOn", !bf.world.WetnessSystem.DISABLED
          && Settings.get().bool("rainWetness", true) ? 1.0F : 0.0F);
      this.chunkShader.set("uRain", this.weatherRain);
      this.chunkShader.set("uSceneRes", (float)Math.max(this.sceneW, 1), (float)Math.max(this.sceneH, 1));
      this.chunkShader.set("uVP", this.vp);
      this.chunkShader.set("uCamPos", (float)var19, (float)var21, (float)var23);
      this.chunkShader.set("uSunColor", this.sunColor);
      this.chunkShader.set("uSkyAmbient", this.skyAmbient);
      this.chunkShader.set("uFogColor", this.fogColor);
      this.chunkShader.set("uFogDensity", this.curFogDensity);
      this.chunkShader.set("uDebug", this.debugChannel);
      this.chunkShader.set("uCheap", this.softwareGL ? 1 : 0);
      this.chunkShader.set("uGI", this.rtx.gi > 0 ? 0.5F : 0.0F);
      this.chunkShader.set("uShadow", this.rtx.gi > 0 ? 1.0F : 0.0F);
      this.chunkShader.set("uGroundBounce", this.groundBounce);
      this.bindChunkPhase7Textures(this.chunkShader, 4, 5);
      this.chunkShader.set("uUnder", var18);
      this.chunkShader.set("uUnderDepth", var17 ? 6.0F : 0.0F);
      this.chunkShader.set("uStressVis", this.stressVeins ? 1 : 0);
      // STAGE-3A: the Gloom-ZONE density rides the material scalars vec4
      // (.w) into the biome air-fog composite - never through UBO 0/1.
      this.pushGlassChamfer(this.chunkShader, 0.0F);

      for (Mesh var127 : var88) {
         if (var127.countO != 0) {
            GL45C.glBindVertexArray(var127.vaoO);
            GL45C.glBindBuffer(34963, var127.iboO);
            GL45C.glDrawElements(4, var127.countO, 5125, 0L);
            bf.debug.Observe.countDraw();
         }
      }

      GL45C.glDisable(2884);

      for (Mesh var128 : var88) {
         if (var128.countC != 0) {
            GL45C.glBindVertexArray(var128.vaoC);
            GL45C.glBindBuffer(34963, var128.iboC);
            GL45C.glDrawElements(4, var128.countC, 5125, 0L);
            bf.debug.Observe.countDraw();
         }
      }

      if (this.cullEnabled) {
         GL45C.glEnable(2884);
      }

      GL45C.glDepthFunc(515);
      if (this.cullEnabled) {
         GL45C.glEnable(2884);
      }

      GL45C.glDisable(2884);
      GL45C.glEnable(3042);
      GL45C.glBlendFunc(770, 771);
      GL45C.glDepthMask(false);
      if (this.anyVisibleGlass) {
         GL45C.glBindFramebuffer(36008, this.sceneFbo);
         GL45C.glBindFramebuffer(36009, this.copyFbo);
         GL45C.glBlitFramebuffer(0, 0, this.sceneW, this.sceneH, 0, 0, this.sceneW, this.sceneH, 16384, 9728);
         GL45C.glBindFramebuffer(36160, this.sceneFbo);
         GL45C.glViewport(0, 0, this.sceneW, this.sceneH);
      }

      this.chunkShader.bind();
      GL45C.glActiveTexture(33991);
      GL45C.glBindTexture(3553, this.copyColor);
      this.chunkShader.set("uSceneTex", 7);
      this.chunkShader.set("uGlass", 1.0F);
      this.pushGlassChamfer(this.chunkShader, 1.0F);

      for (Mesh var129 : var88) {
         if (var129.countT != 0) {
            GL45C.glBindVertexArray(var129.vaoT);
            GL45C.glBindBuffer(34963, var129.iboT);
            GL45C.glDrawElements(4, var129.countT, 5125, 0L);
            bf.debug.Observe.countDraw();
         }
      }

      this.chunkShader.set("uGlass", 0.0F);
      this.pushGlassChamfer(this.chunkShader, 0.0F);
      GL45C.glDepthMask(true);
      GL45C.glDisable(3042);
      if (this.cullEnabled) {
         GL45C.glEnable(2884);
      }

      this.drawBreakOverlay(var2);
      if (var15 != null && !var15.isEmpty() && var16 != null) {
         GL45C.glDisable(2884);
         GL45C.glEnable(3042);
         GL45C.glBlendFunc(770, 771);
         GL45C.glDepthMask(false);
         var16.renderDrops(var1, var15, var3);
         GL45C.glDepthMask(true);
         GL45C.glDisable(3042);
         if (this.cullEnabled) {
            GL45C.glEnable(2884);
         }
      }

      if (this.fallingBlocks != null && !this.fallingBlocks.isEmpty() && var16 != null) {
         GL45C.glDisable(2884);
         GL45C.glEnable(3042);
         GL45C.glBlendFunc(770, 771);
         var16.renderFalling(var1, this.fallingBlocks, var3);
         GL45C.glDisable(3042);
         if (this.cullEnabled) {
            GL45C.glEnable(2884);
         }
      }

      this.drawAccum(this.machineVao, this.machineVerts);
      // ENG-T1 (KIT OPTION A): the baked static kit population - canopy
      // plates, flora carriers, flora meshes, props - drawn per visible
      // chunk through the same accum/chunk shader the machines use.
      this.drawStaticKitPass(var88);
      if (this.ghostList != null && !this.ghostList.isEmpty()) {
         this.drawGhostPass();
      }

      this.drawBuildGhost();
      if (var12 != null && var13 != null && !var13.isEmpty()) {
         var12.setSoftwareTaps(this.softwareGL);
         GL45C.glActiveTexture(33987);
         GL45C.glBindTexture(3553, var121);
         GL45C.glActiveTexture(33988);
         GL45C.glBindTexture(3553, this.rtx.gtao ? this.aoBlurTex : this.whiteTex());
         GL45C.glActiveTexture(33989);
         GL45C.glBindTexture(35866, this.shadowTexArray);
         var12.render(
            var13,
            this.vp,
            this.sunColor,
            this.skyAmbient,
            this.fogColor,
            var85,
            var19,
            var21,
            var23,
            var121,
            this.sceneW,
            this.sceneH,
            this.rtx.gi > 0 ? 1.0F : 0.0F,
            this.rtx.gi > 0 ? 1.0F : 0.0F,
            this.csmMatrices,
            this.csmTexelWorld,
            this.rtx.shadows ? 1.0F : 0.0F,
            this.rtx.gtao ? 1.0F : 0.0F,
            var3
         );
      }

      this.drawAccum(this.entityVao, this.entityVerts);
      // ROUND 10: the third-person player body + equipped armor (after the
      // mob entity batch, through the same accumulate-upload-draw path the
      // machines and mobs already use).
      if (this.thirdPerson) {
         this.beginEntityMesh();
         this.renderThirdPersonBody(var1, var2, var3);
         this.endEntityMesh();
         this.drawAccum(this.entityVao, this.entityVerts);
         // W1 OBSERVE HOOK C: flip AFTER the real GL draw (drawAccum issued
         // its glDrawArrays above). var10 = equipped item id.
         bf.debug.Observe.noteRigSubmitted(var10);
      }

      this.probe("scene-terrain");
      this.probe("Z0-pre-particles");
      GL45C.glDisable(2884);
      Matrix4f var126 = this.particleVp;
      var126.set(this.vp);
      this.particleShader.bind();
      this.particleShader.set("uVP", var126);
      this.particleShader.set("uRes", (float)this.sceneW, (float)this.sceneH);
      this.particleShader.set("uCamPos", (float)var19, (float)var21, (float)var23);
      this.particles.render(var126, (float)this.sceneW, (float)this.sceneH, var19, var21, var23);
      this.drawRain(var1, var2, var126, var19, var21, var23);
      this.probe("Z1-post-particles");
      if (bf.debug.NatureShowcase.active()) {
         this.drawNatureShowcaseLines(this.lastVp());
      }
      if (var8 != null && var11) {
         this.drawSelection(var8);
      }

      if (var8 != null && var11) {
         this.drawTemplateGhost(var8);
      }

      if (var11) {
         this.drawBossCompassArrow(var2, var13, var19, var21, var23, var39, var41, var43, var53, var55, var57);
      }

      if (this.cullEnabled) {
         GL45C.glEnable(2884);
      }

      this.profTerrain = this.profTerrain + (System.nanoTime() - this.profFrameMark);
      this.profFrameMark = System.nanoTime();
      this.gpuTimeEnd();
      if (this.anyVisibleLiquid) {
         GL45C.glBindFramebuffer(36008, this.sceneFbo);
         GL45C.glBindFramebuffer(36009, this.copyFbo);
         GL45C.glBlitFramebuffer(0, 0, this.sceneW, this.sceneH, 0, 0, this.sceneW, this.sceneH, 16640, 9728);
         GL45C.glBindFramebuffer(36160, this.sceneFbo);
         GL45C.glViewport(0, 0, this.sceneW, this.sceneH);
      }

      this.gpuTimeBegin(1);
      if (this.anyVisibleLiquid) {
         GL45C.glDisable(2884);
         GL45C.glEnable(3042);
         GL45C.glBlendFunc(770, 771);
         this.waterShader.bind();
         GL45C.glActiveTexture(33984);
         GL45C.glBindTexture(3553, this.copyColor);
         GL45C.glActiveTexture(33985);
         GL45C.glBindTexture(3553, this.copyDepth);
         GL45C.glActiveTexture(33986);
         GL45C.glBindTexture(3553, var121);
         this.waterShader.set("uScene", 0);
         this.waterShader.set("uDepth", 1);
         this.waterShader.set("uRT", 2);
         this.waterShader.set("uRes", (float)Math.max(this.sceneW, 1), (float)Math.max(this.sceneH, 1));
         this.waterShader.set("uRain", this.weatherRain);
         this.waterShader.set("uVP", this.vp);
         this.waterShader.set("uInvVP", this.invVp);
         this.waterShader.set("uCamPos", (float)var19, (float)(var21), (float)var23);
         this.waterShader.set("uSunColor", this.sunColor);
         this.waterShader.set("uSkyAmbient", this.skyAmbient);
         this.waterShader.set("uFogColor", this.fogColor);
         this.waterShader.set("uFogDensity", var85);
         this.waterShader.set("uSSR", this.rtx.ssr ? 1 : 0);
         this.waterShader.set("uShadow", this.rtx.gi > 0 ? 1.0F : 0.0F);
         this.waterShader.set("uCheap", this.softwareGL ? 1 : 0);
         GL45C.glActiveTexture(33989);
         GL45C.glBindTexture(35866, this.shadowTexArray);
         this.waterShader.set("uShadowMap", 5);

         for (int var130 = 0; var130 < 3; var130++) {
            this.waterShader.set(U_LIGHT_VP[var130], this.csmMatrices[var130]);
         }

         this.waterShader.set("uCascadeSplits[0]", CascadeShadowSystem.SPLITS[0]);
         this.waterShader.set("uCascadeSplits[1]", CascadeShadowSystem.SPLITS[1]);
         this.waterShader.set("uCascadeSplits[2]", CascadeShadowSystem.SPLITS[2]);
         this.waterShader.set("uCascadeTexel[0]", this.csmTexelWorld[0]);
         this.waterShader.set("uCascadeTexel[1]", this.csmTexelWorld[1]);
         this.waterShader.set("uCascadeTexel[2]", this.csmTexelWorld[2]);
         this.waterShader.set("uShadowTaps", this.softwareGL ? 8 : 16);
         this.waterShader.set("uCSM", this.rtx.shadows ? 1.0F : 0.0F);
         // W2 (A3/T2, the real remaining texture work): bind the three
         // spillway material layers into the WATER pass. D0.4 proved they are
         // baked into the atlas (MATERIAL_LAYERS) but referenced by NO
         // document and sampled by NO pass - water rendered procedurally.
         // This is a SHADER binding, not a blocks.json entry: the frag samples
         // the layer keyed off the live fluid state (static pool / spreading
         // sheet / advective current -> surface+horizontal layers; draining
         // fall / vertical face -> vertical layer) with the SAME face-plane
         // scrolled basis the wave noise uses, and the Fresnel + Beer-Lambert
         // composites below it are untouched. uWaterTex = 0 degrades to the
         // pure procedural look when a layer is missing.
         int wSurfaceL = Atlas.materialLayer("spillway_water_surface");
         int wSheetL = Atlas.materialLayer("spillway_water_horizontal");
         int wFallL = Atlas.materialLayer("spillway_water_vertical");
         boolean waterTexLive = wSurfaceL >= 0 && wSheetL >= 0 && wFallL >= 0
            // W2 probe kill-switch: the A3 gate requires a measured before/after
            // pixel diff of the SAME build; BF_WATER_TEX_OFF=1 forces the
            // uWaterTex=0 degradation (the exact pre-binding look) without a
            // second binary. Probe-only; one branch.
            && !"1".equals(System.getenv("BF_WATER_TEX_OFF"));
         GL45C.glActiveTexture(33990);
         GL45C.glBindTexture(35866, this.atlas.albedoTexture());
         this.waterShader.set("uWaterAtlas", 6);
         this.waterShader.set("uWaterLayerSurface", waterTexLive ? wSurfaceL : 0);
         this.waterShader.set("uWaterLayerSheet", waterTexLive ? wSheetL : 0);
         this.waterShader.set("uWaterLayerFall", waterTexLive ? wFallL : 0);
         this.waterShader.set("uWaterTex", waterTexLive ? 1 : 0);
         // R21 WAVES: the master amplitude of the three-octave surface swell.
         // Default ON (the still-water defect fix); BF_WATER_WAVES_OFF=1 is
         // the probe kill-switch that restores the exact legacy flat surface,
         // and the graphics.waterWaves settings row persists the same choice.
         this.waterShader.set("uWaveAmp", (!"1".equals(System.getenv("BF_WATER_WAVES_OFF"))
               && Settings.get().bool("waterWaves")) ? 1.0F : 0.0F);
         // R27 (THE WAVEFIELD PORT - the single-evaluation law): upload the
         // world-seeded Gerstner field per frame. publishPhases runs in
         // float64 ONCE per instant (the CPU prewrap contract), the set is
         // transcribed to float32 into the REUSED UploadSet (Law 7: zero
         // per-frame heap), and water.vert evaluates the SAME 8-wave sum
         // with the SAME shared Taylor trig - so the visible surface, the
         // CPU buoyancy authority and the F3 overlay read ONE field. Time
         // base: the render's fractional dayTime * 86400 (identical to the
         // Hud overlay's). uWfMaster stays 0 (the shader's flat default)
         // when no field is installed (headless/probe paths).
         bf.water.WaveField r27wf = bf.water.WaveField.active();
         if (r27wf != null) {
            bf.water.WaveField.UploadSet r27us = r27wf.uploadSet(var4 * 86400.0);
            this.waterShader.set("uWfMaster", 1.0F);
            this.waterShader.set2fv("uWfDir", r27us.dirXZ);
            this.waterShader.set1fv("uWfK", r27us.k);
            this.waterShader.set1fv("uWfAmp", r27us.amp);
            this.waterShader.set1fv("uWfPhase", r27us.phase);
         } else {
            this.waterShader.set("uWfMaster", 0.0F);
         }
         // STAGE-3A (region water identity): the authored region curl
         // (WaterRegionRegistry curlAmpMs / curlWaveLenM / curlFreqHz at the
         // camera, resolved once per frame above) drives the water swell -
         // the SAME three uniforms feed the vertex displacement (the
         // three-octave swell) and the fragment normal fold, replacing the
         // single hardcoded R21 storm-chop. Outside authored regions the
         // default_shallows curl keeps the shelf ripple identity.
         this.waterShader.set("uCurlAmp", this.waterCurlAmp);
         this.waterShader.set("uCurlWaveLen", this.waterCurlWaveLen);
         this.waterShader.set("uCurlFreq", this.waterCurlFreq);
         // STAGE-3A: gate the biome air-fog composite off while the camera is
         // UNDERWATER so the authored dive fog identity (#061626 @ the region
         // density mult) is EXACTLY preserved below the surface; above water
         // the surface fog takes the per-stratum palette like chunk.frag's
         // air branch.
         this.waterShader.set("uCamUnder", var17 ? 1 : 0);
         this.pushGlassChamfer(this.waterShader, 0.0F);
         this.probe("Z2-post-blit");
         double var131 = var19;
         double var137 = var23;

         for (Mesh var84 : var88) {
            var84.sortDist = (double)this.dist2(var84, var131, var137);
         }

         var88.sort(FAR_FIRST);
         GL45C.glDepthMask(true);

         for (Mesh var143 : var88) {
            if (var143.countL != 0) {
               GL45C.glBindVertexArray(var143.vaoL);
               GL45C.glBindBuffer(34963, var143.iboL);
               GL45C.glDrawElements(4, var143.countL, 5125, 0L);
               bf.debug.Observe.countDraw();
               this.drawCalls++;
            }
         }

         GL45C.glDepthMask(true);
         GL45C.glDisable(3042);
         if (this.cullEnabled) {
            GL45C.glEnable(2884);
         }

         GL45C.glDepthFunc(515);
      }

      this.gpuTimeEnd();
      trace("H-water-done");
      // ROUND 10: the first-person hand pass is skipped in third-person
      // (the body itself renders through the entity path instead).
      if (var16 != null && !this.thirdPerson) {
         GL45C.glClear(256);
         GL45C.glEnable(2929);
         GL45C.glDepthFunc(515);
         GL45C.glDisable(2884);
         GL45C.glEnable(3042);
         GL45C.glBlendFunc(770, 771);
         this.handVp.identity().perspective((float)Math.toRadians(68.0), (float)var6 / (float)var7, 0.06F, 8.0F).mul(this.view);
         this.handVpActive = true;
         var16.bobPhase = var2.bobAt(var3);
         int var132 = (int)Math.floor(var2.x);
         int var134 = (int)Math.floor(var2.y + var2.eyeH());
         int var138 = (int)Math.floor(var2.z);
         var16.setCamera(
            var19,
            var21,
            var23,
            var53,
            var55,
            var57,
            var59,
            var61,
            var63,
            var39,
            var41,
            var43,
            var1.getSky(var132, var134, var138),
            var1.getBlk(var132, var134, var138)
         );
         var16.renderHand(var1, var2, var10);
         // W1 OBSERVE HOOK C: flip AFTER the real GL draw (the hand + held
         // item viewmodel just submitted). handSocket = the FP hand-space
         // anchor (HandRenderer); the TP rig binds through its live hand socket.
         bf.debug.Observe.noteHandSubmitted(var10, true);
         // D0.5: the FP anchor is the hand-space anchor-slot convention
         // (HandRenderer emitCuboidForward) - a named constant, not a rig socket.
         bf.debug.Observe.noteHandSocket("hand_space");
         // W2 (A5/T2 - the FP blind-spot close): the FP viewmodel has no rig
         // clip - HandRenderer drives it from player.swing (1.0 -> 0.0 at
         // 0.12/tick) plus the bob phase. Note the honest motion state so
         // EVERY FP frame is measurable: "fp_swing" while the swing decays
         // (time = ms since startSwing, from the same decay constant), else
         // "fp_idle". Constant String refs; instrumentation only - the FP
         // rendering path itself is untouched.
         if (var2.swing > 0.0) {
            bf.debug.Observe.noteFpClip("fp_swing", (float)((1.0 - var2.swing) / 0.12 * 50.0));
         } else {
            bf.debug.Observe.noteFpClip("fp_idle", 0.0F);
         }
         this.handVpActive = false;
         GL45C.glDisable(3042);
         if (this.cullEnabled) {
            GL45C.glEnable(2884);
         }
      }

      this.probe("scene-late");
      this.profWater = System.nanoTime() - this.profFrameMark;
      this.profFrameMark = System.nanoTime();
      this.gpuTimeBegin(2);
      GL45C.glDisable(2929);
      GL45C.glDisable(3042);
      trace("I-hand-done");
      int var133 = this.sceneColor;
      if (this.rtx.taa) {
         int var135 = this.taaColor[this.taaIndex];
         int var139 = this.taaColor[this.taaIndex ^ 1];
         GL45C.glBindFramebuffer(36160, this.taaFbo[this.taaIndex]);
         GL45C.glViewport(0, 0, this.sceneW, this.sceneH);
         this.taaProg.bind();
         GL45C.glActiveTexture(33984);
         GL45C.glBindTexture(3553, this.sceneColor);
         GL45C.glActiveTexture(33985);
         GL45C.glBindTexture(3553, var139);
         GL45C.glActiveTexture(33986);
         GL45C.glBindTexture(3553, this.taaDepthTex);
         this.taaProg.set("uCurrentColor", 0);
         this.taaProg.set("uHistoryColor", 1);
         this.taaProg.set("uCurrentDepth", 2);
         // v5.9.1 SHAKE FIX: the depth buffer was rendered with the JITTERED VP,
         // so it must be unprojected with the JITTERED inverse and reprojected
         // with the previous JITTERED VP (the history was jittered too). Any
         // other pairing leaves a Halton-varying half-texel error = the wobble.
         this.taaProg.set("uInvCurVP", this.invVp);
         this.taaProg.set("uPrevVP", this.prevJitteredVP);
         this.taaProg.set("uHistoryValid", this.taaHistoryValid ? 1 : 0);
         GL45C.glBindVertexArray(this.fsVao);
         GL45C.glDrawArrays(4, 0, 3);
         bf.debug.Observe.countDraw();
         var133 = var135;
         this.taaIndex ^= 1;
         this.taaHistoryValid = true;
      }

      trace("J-taa-done");
      boolean var136 = this.sceneW < this.fboW || this.sceneH < this.fboH;
      int var140 = var133;
      if (var136) {
         GL45C.glBindFramebuffer(36160, this.upFbo);
         GL45C.glViewport(0, 0, this.fboW, this.fboH);
         this.easuShader.bind();
         GL45C.glActiveTexture(33984);
         GL45C.glBindTexture(3553, var133);
         this.easuShader.set("uTex", 0);
         this.easuShader.set("uSrcSize", (float)this.sceneW, (float)this.sceneH);
         this.easuShader.set("uDstSize", (float)this.fboW, (float)this.fboH);
         GL45C.glBindVertexArray(this.fsVao);
         GL45C.glDrawArrays(4, 0, 3);
         bf.debug.Observe.countDraw();
         var140 = this.upColor;
      }

      trace("K-easu-done");
      int var141 = var140;
      if (this.rtx.sharpen) {
         GL45C.glBindFramebuffer(36160, this.sharpFbo);
         GL45C.glViewport(0, 0, this.fboW, this.fboH);
         this.rcasShader.bind();
         GL45C.glActiveTexture(33984);
         GL45C.glBindTexture(3553, var140);
         this.rcasShader.set("uTex", 0);
         this.rcasShader.set("uSharpness", (var136 ? 0.3F : 0.12F) * Math.max(0.0F, this.rtx.sharpenStrength));
         GL45C.glBindVertexArray(this.fsVao);
         GL45C.glDrawArrays(4, 0, 3);
         bf.debug.Observe.countDraw();
         var141 = this.sharpColor;
      }

      trace("L-rcas-done");
      if (this.rtx.eyeAdapt) {
         this.runEyeAdaptation(var141);
      }

      trace("M-adapt-done");
      if (this.rtx.bloom) {
         this.doBloom(var141);
      }

      trace("N-bloom-done");
      GL45C.glBindFramebuffer(36160, 0);
      GL45C.glViewport(0, 0, this.fboW, this.fboH);
      this.postShader.bind();
      GL45C.glActiveTexture(33984);
      GL45C.glBindTexture(3553, var141);
      GL45C.glActiveTexture(33985);
      GL45C.glBindTexture(3553, this.rtx.bloom ? this.bloomTexA : this.blackTex());
      GL45C.glActiveTexture(33986);
      GL45C.glBindTexture(3553, this.exposureTex);
      this.postShader.set("uScene", 0);
      this.postShader.set("uBloom", 1);
      this.postShader.set("uExposureTex", 2);
      this.postShader.set("uManualEV", this.rtx.exposure);
      this.postShader.set("uToneMode", this.toneMode);
      this.postShader.set("uUnder", var18);
      // v5.6.1: bloom now has LOW (0.06) and HIGH (0.14) levels instead of a fixed 0.1
      // STRATA-1.0.1: the user's BLOOM INTENSITY slider scales the tier base amount.
      this.postShader.set("uBloomAmt", this.rtx.bloom
         ? (this.rtx.bloomHigh ? 0.14F : 0.06F) * Math.max(0.0F, this.rtx.bloomIntensity)
         : 0.0F);
      this.postShader.set("uVignette", this.rtx.vignette ? 1.0F : 0.0F);
      this.postShader.set("uAdaptOn", this.rtx.eyeAdapt ? 1 : 0);
      // R21 WET SCREEN: the accumulated lens wetness (0 while underwater).
      this.postShader.set("uRainWet", var18 == 0 ? this.rainWetness : 0.0F);
      // R28 W3: the droplet field runs on the WALL-CLOCK rain clock, not the
      // frame-counted ubo time (one ubo tick per frame made drops effectively
      // frozen: one full slide per ~50-170 s at 60 fps).
      this.postShader.set("uRainTime", this.rainClock);
      this.setPostFxUniforms(var14, var2);
      GL45C.glBindVertexArray(this.fsVao);
      GL45C.glDrawArrays(4, 0, 3);
      bf.debug.Observe.countDraw();
      GL45C.glEnable(2929);
      this.probe("post");
      this.prevVp.set(this.vp);
      this.prevUnjitteredVP.set(this.curUnjitteredVP);
      this.prevJitteredVP.set(this.vp);
      this.gpuTimeEnd();
      this.gpuRingNext();
      this.profPost = System.nanoTime() - this.profFrameMark;
      if (this.frame == 120L) {
         System.out
            .println(
               String.format(
                  "[prof] ms sky=%.0f terrain=%.0f water=%.0f post=%.0f total=%.0f (scene %dx%d scale=%d%% rt %dx%d exposure=%.2f)",
                  (double)this.profSky / 1000000.0,
                  (double)this.profTerrain / 1000000.0,
                  (double)this.profWater / 1000000.0,
                  (double)this.profPost / 1000000.0,
                  (double)(System.nanoTime() - this.profT0) / 1000000.0,
                  this.sceneW,
                  this.sceneH,
                  this.effectiveScale(),
                  this.rtW,
                  this.rtH,
                  this.eyeExposure
               )
            );
      }
   }

   public int effectiveScale() {
      // v5.9.1: honor the user's RENDER SCALE on software GL too - the old
      // hard 50% lock under llvmpipe silently ignored every settings change.
      return Math.max(25, Math.min(100, this.rtx.renderScale));
   }

   private void setPostFxUniforms(CombatFx var1, Player var2) {
      this.postShader.set("uAberrPulse", var1 != null ? var1.aberrPulse() : 0.0F);
      this.postShader.set("uDarkOut", this.rtx.darkOut ? 1 : 0);
      this.postShader.set("uPlayerYaw", var2.yaw);
      // R2/T1 (A3): the camera flash channel (parry/poise-break moments,
      // already photosensitivity-clamped and 0.25-capped by the camera)
      this.postShader.set("uCamFlash", this.camFlash);
      this.postShader.set("uStunBlur", var1 != null ? var1.stun : 0.0F);
      this.postShader.set("uBlind", var1 != null ? var1.blind : 0.0F);
   }

   public void requestResize() {
      this.fboW = 0;
   }

   private int blackTex() {
      if (this.blackTex == 0) {
         this.blackTex = GL45C.glGenTextures();
         this.texCountLive++;
         GL45C.glBindTexture(3553, this.blackTex);
         ByteBuffer var1 = ByteBuffer.allocateDirect(4).order(ByteOrder.nativeOrder());
         var1.put((byte)0).put((byte)0).put((byte)0).put((byte)-1).flip();
         GL45C.glTexImage2D(3553, 0, 32856, 1, 1, 0, 6408, 5121, var1);
         GL45C.glTexParameteri(3553, 10241, 9728);
         GL45C.glTexParameteri(3553, 10240, 9728);
      }

      return this.blackTex;
   }

   private float dist2(Mesh var1, double var2, double var4) {
      float var6 = (float)((double)(var1.minX + 8.0F) - var2);
      float var7 = (float)((double)(var1.minZ + 8.0F) - var4);
      return var6 * var6 + var7 * var7;
   }

   public void drawDynamicChunkMesh(FloatBuffer var1, int var2) {
      this.drawDynamicChunkMesh(var1, var2, 0);
   }

   public void drawDynamicChunkMesh(FloatBuffer var1, int var2, int var3) {
      this.dynamicDraws++;
      if (this.dynVao == 0) {
         this.dynVao = GL45C.glGenVertexArrays();
         this.vaoCountLive++;
         this.dynVbo = GL45C.glGenBuffers();
         this.vboCountLive++;
         GL45C.glBindVertexArray(this.dynVao);
         GL45C.glBindBuffer(34962, this.dynVbo);
         VertexFormat.applyChunkLayout();
         GL45C.glBindVertexArray(0);
         GL45C.glBindBuffer(34962, 0);
         this.vboByVao.put(this.dynVao, this.dynVbo);
      }

      this.chunkShader.bind();
      GL45C.glActiveTexture(33984);
      GL45C.glBindTexture(35866, this.atlas.albedoTexture());
      GL45C.glActiveTexture(33985);
      GL45C.glBindTexture(35866, this.atlas.matTexture());
      GL45C.glActiveTexture(33986);
      GL45C.glBindTexture(3553, this.blackTex());
      this.chunkShader.set("uAlbedo", 0);
      this.chunkShader.set("uMat", 1);
      this.chunkShader.set("uRT", 2);
      // R33C: the rain-wetness read (unit 8; albedo 0 / mat 1 / RT 2 /
      // shadow / GTAO / height / sceneTex 7 all stay put). Pushed on every
      // chunk-pass variant so opaque + cutout + ghost passes agree.
      GL45C.glBindTextureUnit(8, this.wetTex);
      this.chunkShader.set("uWetTex", 8);
      this.chunkShader.set("uWetRegion", (float) this.regionMinX, (float) this.regionMinZ);
      this.chunkShader.set("uWetOn", !bf.world.WetnessSystem.DISABLED
          && Settings.get().bool("rainWetness", true) ? 1.0F : 0.0F);
      this.chunkShader.set("uRain", this.weatherRain);
      this.chunkShader.set("uSceneRes", (float)Math.max(this.sceneW, 1), (float)Math.max(this.sceneH, 1));
      this.chunkShader.set("uVP", this.handVpActive ? this.handVp : this.vp);
      this.chunkShader.set("uCamPos", (float)this.lastCamX, (float)this.lastCamY, (float)this.lastCamZ);
      this.chunkShader.set("uSunColor", this.sunColor);
      this.chunkShader.set("uSkyAmbient", this.skyAmbient);
      this.chunkShader.set("uFogColor", this.fogColor);
      this.chunkShader.set("uFogDensity", 0.0F);
      this.chunkShader.set("uDebug", 0);
      this.chunkShader.set("uCheap", this.softwareGL ? 1 : 0);
      this.chunkShader.set("uGI", 0.0F);
      this.chunkShader.set("uShadow", this.rtx.shadows ? 1.0F : 0.0F);
      this.chunkShader.set("uUnder", 0);
      this.chunkShader.set("uUnderDepth", 0.0F);
      this.chunkShader.set("uGhost", var3);
      this.chunkShader.set("uOffset", 0.0F, 0.0F, 0.0F);
      this.chunkShader.set("uGroundBounce", this.groundBounce);
      this.chunkShader.set("uStressVis", this.stressVeins ? 1 : 0);
      // R25 (R24 W-E): the refinement temper glow lives ONLY on the held
      // weapon viewmodel draw (handVpActive) - every other dynamic draw
      // (mob parts, ghosts) carries 0.0 and is visually untouched.
      this.chunkShader.set("u_refinementGlow",
          this.handVpActive ? this.heldRefinementGlow : 0.0F);
      this.pushGlassChamfer(this.chunkShader, 0.0F);
      this.bindChunkPhase7Textures(this.chunkShader, 4, 5);
      GL45C.glBindVertexArray(this.dynVao);
      GL45C.glBindBuffer(34962, this.dynVbo);
      GL45C.glBufferData(34962, var1, 35040);
      GL45C.glDrawArrays(4, 0, var2);
      bf.debug.Observe.countDraw();
      GL45C.glBindBuffer(34962, 0);
      GL45C.glBindVertexArray(0);
      this.chunkShader.set("uGhost", 0);
   }

   public void armBuildGhost(World var1, int var2, int var3, int var4, int var5, Raycast.Hit var6, boolean var7) {
      this.ghostWorld = var1;
      this.ghostForm = var2;
      this.ghostOrient = var3;
      this.ghostHeightSteps = var4;
      this.ghostHeldId = var5;
      this.ghostHit = var6;
      this.ghostUiActive = var7;
   }

   private void drawBuildGhost() {
      if (this.ghostHit != null && this.ghostForm != 0 && this.ghostHeldId > 0 && this.ghostUiActive && this.ghostWorld != null) {
         if (this.grabbedLike()) {
            int var1 = this.ghostHit.x() + (int)Math.signum((float)this.ghostHit.nx());
            int var2 = this.ghostHit.y() + (int)Math.signum((float)this.ghostHit.ny());
            int var3 = this.ghostHit.z() + (int)Math.signum((float)this.ghostHit.nz());
            int var4 = this.ghostWorld.getBlock(var1, var2, var3);
            boolean var5 = var4 == 0 || Blocks.replaceable(var4);
            boolean var6 = Blocks.canShape(this.ghostHeldId);
            int var7 = ShapeStitcher.resolveCornerWord(this.ghostWorld, var1, var2, var3, this.ghostForm, this.ghostOrient, this.ghostHeightSteps * 2);
            List<ShapeMesher.Box> var8 = ShapeMesher.renderBoxes(var7 & 63, var7 >> 6 & 63);
            if (!var8.isEmpty()) {
               float var9 = (float)this.ghostHeightSteps * 0.25F;
               int var10 = !var6 ? 3 : (var5 ? 1 : 2);
               // STRATA 1.0 perf: pooled growable scratch (glBufferData copies
               // the data) + static quad order - was a direct malloc per frame.
               int var11need = var8.size() * 6 * 6 * 13;
               this.buildGhostBuf = this.ensureBuffer(this.buildGhostBuf, var11need);
               FloatBuffer var11 = this.buildGhostBuf;
               var11.clear();
               int var12 = 0;

               for (ShapeMesher.Box var14 : var8) {
                  for (int var15 = 0; var15 < 6; var15++) {
                     int[] var16 = Mesher.FACE_N[var15];
                     float[] var17 = Mesher.FACE_V[var15];
                     int[] var18 = QUAD_ORDER;

                     for (int var22 : var18) {
                        var11.put((float)var1 + (float)(var14.x0 + (double)var17[var22 * 3] * (var14.x1 - var14.x0)))
                           .put((float)var2 + var9 + (float)(var14.y0 + (double)var17[var22 * 3 + 1] * (var14.y1 - var14.y0)))
                           .put((float)var3 + (float)(var14.z0 + (double)var17[var22 * 3 + 2] * (var14.z1 - var14.z0)));
                        var11.put(0.0F).put(0.0F);
                        var11.put(0.0F);
                        var11.put((float)var16[0]).put((float)var16[1]).put((float)var16[2]);
                        var11.put(1.0F).put(0.6F).put(1.0F).put(0.0F);
                        var12++;
                     }
                  }
               }

               if (var12 != 0) {
                  var11.flip();
                  GL45C.glDepthMask(false);
                  GL45C.glDisable(2884);
                  this.drawDynamicChunkMesh(var11, var12, var10);
                  GL45C.glDepthMask(true);
                  if (this.cullEnabled) {
                     GL45C.glEnable(2884);
                  }
               }
            }
         }
      }
   }

   private boolean grabbedLike() {
      return this.ghostUiActive;
   }

   private void drawGhostPass() {
      double var1 = this.lastCamX;
      double var3 = this.lastCamZ;
      List<int[]> var5 = this.ghostList;
      int var5lim = Math.min(var5.size(), 96);
      if (this.ghostMeshBuf == null) {
         // 179712 bytes = 96 ghosts x 6 faces x 6 verts x 13 floats x 4 - the
         // old path malloc'd this EVERY FRAME a blueprint ghost was nearby.
         this.ghostMeshBuf = ByteBuffer.allocateDirect(179712).order(ByteOrder.nativeOrder()).asFloatBuffer();
      }

      FloatBuffer var6 = this.ghostMeshBuf;
      var6.clear();
      byte var7 = 0;

      for (int var8i = 0; var8i < var5lim; var8i++) {
         int[] var9 = var5.get(var8i);
         if (var9.length >= 4) {
            int var10 = var9[3];
            if (var10 > 0 && var10 < Blocks.COUNT) {
               int[] var11 = Blocks.tiles(var10);
               float var12 = (float)var9[0];
               float var13 = (float)var9[1];
               float var14 = (float)var9[2];

               for (int var15 = 0; var15 < 6 && var7 + 6 <= 3456; var15++) {
                  int[] var16 = Mesher.FACE_N[var15];
                  float[] var17 = Mesher.FACE_V[var15];
                  float[] var18 = Mesher.FACE_UV[var15];
                  int var19 = var15 == 0 ? var11[0] : (var15 == 1 ? var11[1] : var11[2]);
                  int[] var20 = QUAD_ORDER;

                  for (int var24 : var20) {
                     var6.put(var12 + var17[var24 * 3]).put(var13 + var17[var24 * 3 + 1]).put(var14 + var17[var24 * 3 + 2]);
                     var6.put(var18[var24 * 2]).put(var18[var24 * 2 + 1]).put((float)var19);
                     var6.put((float)var16[0]).put((float)var16[1]).put((float)var16[2]);
                     var6.put(1.0F).put(0.6F).put(1.0F).put(0.0F);
                  }

                  var7 += 6;
               }
            }
         }
      }

      if (var7 != 0) {
         var6.flip();
         GL45C.glDepthMask(false);
         GL45C.glDisable(2884);
         this.drawDynamicChunkMesh(var6, var7, 1);
         GL45C.glDepthMask(true);
         if (this.cullEnabled) {
            GL45C.glEnable(2884);
         }
      }
   }

   private void buildMachineMesh(World var1, List<int[]> var2) {
      this.machineVerts = 0;
      this.machineMeshBuf = this.ensureBuffer(this.machineMeshBuf, 524288);
      FloatBuffer var3 = this.machineMeshBuf;
      var3.clear();
      boolean var4 = var1.electrical != null && var1.electrical.brownout;
      int var5 = 0;
      Object var6 = null;
      Map var7 = null;
      if (var2 != null && !var2.isEmpty()) {
         for (int[] var9 : var2) {
            int var10 = var9[0];
            int var11 = var9[1];
            int var12 = var9[2];
            int var13 = var1.getBlock(var10, var11, var12);
            if (var13 > 0) {
               String var14 = Blocks.key(var13);
               boolean varIsMachine = false;
               if (var1.electrical != null) {
                  ElectricalSystem.MachineDef var15 = var1.electrical.machineDef(var13);
                  if (var15 != null) {
                     varIsMachine = true;
                     this.designBridge.applyInstanceScale(var14, var15.visualScale);
                  }
               }

               float var30 = var1.powerAt(var10, var11, var12);
               float var16 = var30 > 0.0F ? 8.0F + (float)Math.round(var30 * 15.0F) : 1.0F;
               // v5.6.1: machine ambient floor raised 0.06 -> 0.34 (darkness parity with mobs)
               float var17 = Math.min(1.0F, (float)var1.getSky(var10, var11 + 1, var12) / 15.0F + 0.34F);
               float var18 = Math.max(0.18F, Math.min(1.0F, (float)var1.getBlk(var10, var11 + 1, var12) / 15.0F));
               float var19 = 1.0F;
               var6 = null;
               var7 = null;
               // STRATA 1.0 perf: memo cap (same wholesale policy the codebase
               // uses for other per-position caches) - deleteChunk also decodes
               // and removes matching entries, so the map tracks live machines.
               if (this.machineAnims.size() > 4096) {
                  this.machineAnims.clear();
               }

               MachineAnim var20 = this.machineAnims.computeIfAbsent(animKey(var10, var11, var12), var0 -> new MachineAnim());
               var20.pose.clear();
               switch (var13) {
                  case 118:
                     int var35 = var1.fluid.getHeadPressure(var10, var11 + 1, var12);
                     float var39 = (float)this.frame * (0.9F + Math.min(7.0F, (float)var35 * 0.5F)) % 360.0F;
                     // STRATA 1.0 perf: cached wheel-pose array, re-put into the
                     // pose map after clear() - was a fresh float[6] per frame.
                     float[] var42 = var20.wheelPose;
                     var42[0] = var42[1] = var42[2] = var42[3] = var42[4] = var42[5] = 0.0F;
                     var42[0] = -var39;
                     var20.pose.put("rotor_wheel", var42);
                     var6 = var20.pose;
                     var19 = var35 > 0 ? 1.5F + Math.min(1.5F, (float)var35 / 20.0F) : 0.5F;
                     if (var4) {
                        var19 *= 0.55F + 0.45F * (0.5F + 0.5F * (float)Math.sin((double)this.frame * 1.9));
                     }
                     break;
                  case 119:
                     var19 = 0.4F + var30 * 2.2F;
                     if (var4) {
                        var19 *= 0.45F + 0.55F * Math.abs((float)Math.sin((double)this.frame * 1.3));
                     }
                     break;
                  case 120:
                     if (var30 > 0.02F) {
                        var20.clipTime = (var20.clipTime + (0.3F + var30 * 1.4F) * 0.016666668F) % 1.0F;
                        var6 = this.designBridge.evaluatePose(var14, "crush_cycle", var20.clipTime, var20.pose);
                     } else {
                        var20.clipTime = 0.0F;
                        var6 = null;
                     }

                     var19 = 0.6F + var30 * 1.6F;
                     if (var4) {
                        var19 *= 0.7F;
                     }
                     break;
                  case 121:
                     boolean var34 = machineActive(var1, var10, var11, var12);
                     if (var34) {
                        var20.clipTime = (var20.clipTime + (0.35F + var30 * 1.15F) * 0.016666668F) % 2.0F;
                        var6 = this.designBridge.evaluatePose(var14, "smelt_cycle", var20.clipTime, var20.pose);
                        var19 = 0.9F + var30 * 1.7F + 0.35F * (0.5F + 0.5F * (float)Math.sin((double)(var20.clipTime * (float) Math.PI)));
                     } else {
                        var20.clipTime = 0.0F;
                        var6 = null;
                        var19 = 0.45F;
                     }
                  case 122:
                  case 123:
                  case 124:
                  case 125:
                  case 126:
                  case 127:
                  case 128:
                  case 129:
                  case 130:
                  case 138:
                  case 139:
                  case 140:
                  case 141:
                  case 142:
                  case 143:
                  case 144:
                  case 145:
                  case 146:
                  case 147:
                  case 148:
                  case 149:
                  default:
                     break;
                  case 131:
                     if (var30 > 0.01F) {
                        var20.clipTime = (var20.clipTime + (0.25F + var30 * 1.75F) * 0.016666668F) % 4.0F;
                        var6 = this.designBridge.evaluatePose(var14, "sweep_scan", var20.clipTime, var20.pose);
                        var19 = 0.8F + var30 * 1.8F;
                        if (var4) {
                           var19 *= 0.5F + 0.5F * Math.abs((float)Math.sin((double)((float)this.frame * 2.3F)));
                        }
                     } else {
                        var20.clipTime = 0.0F;
                        var6 = null;
                        var19 = 0.15F;
                     }
                     break;
                  case 132:
                     var20.clipTime = (var20.clipTime + 0.016666668F) % 1.6F;
                     var6 = this.designBridge.evaluatePose(var14, "ember_pulse", var20.clipTime, var20.pose);
                     var19 = 1.3F + 0.8F * (0.5F + 0.5F * (float)Math.sin((double)(var20.clipTime * (float) Math.PI / 0.8F)));
                     if (var4) {
                        var19 *= 0.8F;
                     }
                     break;
                  case 133:
                     if (var30 > 0.01F) {
                        var20.clipTime = (var20.clipTime + (0.2F + var30 * 2.3F) * 0.016666668F) % 1.0F;
                        var6 = this.designBridge.evaluatePose(var14, "belt_drive", var20.clipTime, var20.pose);
                        var19 = 0.7F + var30 * 1.1F;
                     } else {
                        var20.clipTime = 0.0F;
                        var6 = null;
                        var19 = 0.25F;
                     }

                     if (var4) {
                        var19 *= 0.7F;
                     }
                     break;
                  case 134:
                     var20.clipTime = (var20.clipTime + (0.3F + var30 * 0.9F) * 0.016666668F) % 2.0F;
                     var6 = this.designBridge.evaluatePose(var14, "charge_pulse", var20.clipTime, var20.pose);
                     float var33 = gridChargeRatio(var1);
                     // STRATA 1.0 perf: reused uniform scratch (cleared per
                     // machine) + cached keys - was a HashMap + 4 concats per
                     // capacitor bank per frame.
                     var7 = this.machineExtraScratch;
                     var7.clear();

                     for (int var38 = 1; var38 <= 4; var38++) {
                        float var41 = Math.max(0.0F, Math.min(1.0F, var33 * 4.0F - (float)(var38 - 1)));
                        float var24 = 1.0F;
                        if (var4 && this.frame % 13L < 2L) {
                           var24 = 0.35F;
                        }

                        var7.put(CHARGE_BAR_KEYS[var38 - 1], 0.25F + var41 * 2.4F * var24);
                     }

                     var19 = 0.5F + var30 * 1.2F;
                     break;
                  case 135:
                     boolean var32 = machineActive(var1, var10, var11, var12);
                     if (var32) {
                        var20.clipTime = (var20.clipTime + (0.3F + var30 * 1.2F) * 0.016666668F) % 1.5F;
                        var6 = this.designBridge.evaluatePose(var14, "smelt_pump", var20.clipTime, var20.pose);
                        var19 = 1.4F + var30 * 1.6F;
                     } else {
                        var20.clipTime = 0.0F;
                        var6 = null;
                        var19 = 0.55F;
                     }

                     if (var4) {
                        var19 *= 0.75F;
                     }
                     break;
                  case 136:
                     var19 = 0.35F + var30 * 1.9F;
                     if (var4) {
                        var19 *= 0.5F + 0.5F * Math.abs((float)Math.sin((double)((float)this.frame * 3.1F)));
                     }
                     break;
                  case 137:
                     int var31 = var1.fluid.getHeadPressure(var10, var11 + 1, var12);
                     float var22 = (float)this.frame * (0.7F + Math.min(5.0F, (float)var31 * 0.4F)) % 360.0F;
                     // STRATA 1.0 perf: cached wheel-pose array (see case 118).
                     float[] var23 = var20.wheelPose;
                     var23[0] = var23[1] = var23[2] = var23[3] = var23[4] = var23[5] = 0.0F;
                     var23[2] = -var22;
                     var20.pose.put("axle_wheel", var23);
                     var6 = var20.pose;
                     var19 = var31 > 0 ? 1.2F + Math.min(1.4F, (float)var31 / 24.0F) : 0.4F;
                     if (var4) {
                        var19 *= 0.8F;
                     }
                     break;
                  case 150:
                     int var21 = var1.fluid.getHeadPressure(var10, var11 + 1, var12);
                     if (var21 > 0) {
                        var20.clipTime = var20.clipTime + 0.02F + Math.min(0.1F, (float)var21 * 0.004F);
                        var6 = this.designBridge.evaluatePose("waterwheel_generator", "spin_generate", var20.clipTime, var20.pose);
                     } else {
                        var6 = this.designBridge.evaluatePose("waterwheel_generator", "idle_dry", 0.0F, var20.pose);
                     }

                     var19 = var21 > 0 ? 1.2F + Math.min(1.4F, (float)var21 / 24.0F) : 0.4F;
                     if (var4) {
                        var19 *= 0.8F;
                     }
               }

               switch (var13) {
                  case 224:
                     var19 = var30 > 0.01F ? 1.0F + var30 * 1.3F : 0.25F;
                     if (var4) {
                        var19 *= 0.7F;
                     }
                     break;
                  case 225:
                     var19 = var30 > 0.01F ? 0.5F + var30 * 2.0F : 0.2F;
                     if (var4) {
                        var19 *= 0.6F;
                     }
                     break;
                  case 226:
                     var19 = var30 > 0.01F ? 1.4F : 0.3F;
                     if (var4) {
                        var19 *= 0.55F + 0.45F * Math.abs((float)Math.sin((double)this.frame * 2.4));
                     }

                     if (var1.nightDebt != null) {
                        float var36 = var1.nightDebt.residualNormalized();
                        float var40 = 0.9F + var36 * 4.2F;
                        float var43 = (float)this.frame * var40 * 0.02F % (float) (Math.PI * 2);
                        float var44 = 0.55F + 0.45F * (float)Math.sin((double)var43);
                        float var25 = (0.5F + 2.6F * var36) * (var30 > 0.01F ? 1.0F : 0.45F);
                        // STRATA 1.0 perf: reused uniform scratch (see case 134).
                        var7 = this.machineExtraScratch;
                        var7.clear();
                        var7.put("oscilloscope", Math.max(0.12F, var25 * var44));
                     }
                     break;
                  case 227:
                     if (var30 > 0.01F) {
                        var20.clipTime = (var20.clipTime + (0.25F + var30 * 0.9F) * 0.016666668F) % 4.0F;
                        var6 = this.designBridge.evaluatePose(var14, "idle_scan", var20.clipTime, var20.pose);
                        var19 = 0.9F + var30 * 1.5F;
                     } else {
                        var20.clipTime = 0.0F;
                        var6 = this.designBridge.evaluatePose(var14, "disabled_powered_down", 0.0F, var20.pose);
                        var19 = 0.25F;
                     }
                     break;
                  case 228:
                     if (var4 && this.frame % 90L < 20L) {
                        var6 = this.designBridge.evaluatePose(var14, "damaged_spark", var20.clipTime = (var20.clipTime + 0.016666668F) % 1.2F, var20.pose);
                        var19 = 2.6F;
                     } else if (var30 > 0.01F) {
                        var20.clipTime = (var20.clipTime + 0.016666668F) % 3.0F;
                        var6 = this.designBridge.evaluatePose(var14, "idle_hum", var20.clipTime, var20.pose);
                        var19 = 0.8F + var30 * 1.2F;
                     } else {
                        var6 = this.designBridge.evaluatePose(var14, "destroyed_collapsed", 0.0F, var20.pose);
                        var19 = 0.2F;
                     }
               }

               // v5.6.1: data-driven animation fallback. Machines whose boxmodel
               // ships a looping clip but whose block id has no hardcoded case
               // (floodlight_tower sweep_scan, arc_brazier ember_pulse,
               // conveyor_belt belt_drive, ...) were rendering frozen. Now every
               // powered machine plays its authored loop; unpowered ones idle it.
               if (var6 == null && varIsMachine) {
                  String varLoopClip = this.designBridge.firstLoopingClip(var14);
                  if (varLoopClip != null) {
                     float varAnimSpeed = var30 > 0.01F ? 0.4F + var30 * 0.9F : 0.12F;
                     var20.clipTime = (var20.clipTime + varAnimSpeed * 0.016666668F) % 64.0F;
                     var6 = this.designBridge.evaluatePose(var14, varLoopClip, var20.clipTime, var20.pose);
                  }
               }

               if (var5 * 13 + this.modelFloatNeed(var14) > var3.capacity()) {
                  break;
               }

               int var37 = this.designBridge
                  .appendModel(var3, var14, (float)var10, (float)var11, (float)var12, var16, var17, var18, 0.0F, (Map<String, float[]>)var6, var19, var7);
               var5 += var37;
            }
         }

         var5 = this.appendKit(var1, var3, var5);
         var3.flip();
         this.machineVerts = var3.remaining() / 13;
         this.uploadAccum(true, var3, this.machineVerts);
      } else {
         var5 = this.appendKit(var1, var3, var5);
         var3.flip();
         this.machineVerts = var3.remaining() / 13;
         this.uploadAccum(true, var3, this.machineVerts);
      }
   }

   private int appendKit(World var1, FloatBuffer var2, int var3) {
      if (this.kitByChunk.isEmpty()) {
         return var3;
      } else {
         // W2 (A5/T3 + SEAM-3 gate fields): the kit flora lane runs this frame -
         // note its sway state. Measured truth today: the kit draw has NO time
         // term (NATURE_ROOT_CAUSE Link 5), so amplitude = 0 / driver = "none";
         // the day the canopy wind binding lands these become non-zero and the
         // captures prove it. Constant String ref; one branch, off by default.
         bf.debug.Observe.noteFloraSway(0.0F, "none");
         bf.debug.Observe.noteStructureWindPhase(0.0F);
         this.kitByChunk.keySet().retainAll(var1.map.keySet());

         // ENG-T1 (KIT OPTION A): this lane now carries ONLY the dynamic
         // remainder (animated machines, wired grid animators, looping-clip
         // models). Every static kit cell - canopy plates, flora carriers,
         // flora meshes, props, pods - is baked once per chunk rebuild into
         // its own persistent VBO and drawn by drawStaticKitPass; it no longer
         // competes for the per-frame accum. The capacity break below still
         // protects the buffer, but the population it walks is now small.
         this.kitDroppedCells = 0;
         this.kitDynamicsDrawn = 0;
         for (List<int[]> var5 : this.kitByChunk.values()) {
            for (int var6i = 0; var6i < var5.size(); var6i++) {
               int[] var7 = var5.get(var6i);
               if (!this.kitCellDynamic(var1, var7[3], var7.length > 4 ? var7[4] : 0, var7[0], var7[1], var7[2])) {
                  continue; // ENG-T1: baked into this chunk's static kit VBO
               }

               String var8 = kitModelKey(var7[3], var7.length > 4 ? var7[4] : 0);
               // W5d (A3/T1): the dead flora band 48..63 resolves null in BOTH
               // species tables and falls through to the generic "flora_prop"
               // key - an INVISIBLE PLANT, silently (NATURE-D0.3). The range
               // checks stay (no AIOOBE); resolution semantics unchanged (the
               // HeadlessTest:605 pins and kitModelKey contract hold); this
               // LATCH-3 WARN makes the fallback never silent again - the same
               // loud-once discipline as MOB_MODEL_WARNED/StructureLoader:343.
               if (var7[3] == Blocks.FLORA_PROP && "flora_prop".equals(var8) && KIT_FLORA_FALLBACK_WARNED < 3) {
                  KIT_FLORA_FALLBACK_WARNED++;
                  System.err.println("[kit] WARN (" + KIT_FLORA_FALLBACK_WARNED + "/3) flora_prop carrier at ("
                     + var7[0] + "," + var7[1] + "," + var7[2] + ") has variant " + (var7.length > 4 ? var7[4] : 0)
                     + " - BOTH species tables resolve null (band 48..63 is reserved head-room, boxmodel table is 0..43,"
                     + " mesh band 44..47) - resolved fallback key 'flora_prop' has NO geometry = INVISIBLE PLANT."
                     + " Fix the spawner/save data, or author the variant. This is never silent again.");
               }

               if (var3 * 13 + this.modelFloatNeed(var8) > var2.capacity()) {
                  // ENG-T1: the remaining dynamic cells of THIS chunk cannot
                  // fit - they are DROPPED this frame (the old silent break is
                  // now a counted, observable drop). Statics are unaffected.
                  for (int varDi = var6i; varDi < var5.size(); varDi++) {
                     int[] varDrop = var5.get(varDi);
                     if (this.kitCellDynamic(var1, varDrop[3], varDrop.length > 4 ? varDrop[4] : 0, varDrop[0], varDrop[1], varDrop[2])) {
                        this.kitDroppedCells++;
                     }
                  }
                  break;
               }

               int var9 = var7[0];
               int var10 = var7[1];
               int var11 = var7[2];
               int var12 = var7[3];
               if (var12 == Blocks.ORBITAL_LOOT_POD) {
                  // STRATA 1.0 PHASE 4: stamped pod variant wins, else the
                  // deterministic position-derived pod id selects the hull.
                  int var14p = var7.length > 4 ? var7[4] : 0;
                  int var15p = var14p >= 1 && var14p <= 10 ? var14p : bf.world.DropPodBlockEntity.podIdFor(var1.seed, var9, var10, var11);
                  var8 = bf.world.DropPodBlockEntity.modelFor(var15p);
               }

               // ROUND 11: a flora MESH species key routes to the
               // strata.flora.v1 consumer - same 13-float buffer, same kit
               // sky/blk sampling and yaw law as boxmodel props; the
               // geometry/materials/scale are the authored organic ones.
               if (this.designBridge.isFloraMesh(var8)) {
                  if (var1.getBlock(var9, var10, var11) == var12) {
                     float var13f = Math.min(1.0F, (float)var1.getSky(var9, var10 + 1, var11) / 15.0F + 0.06F);
                     float var14f = Math.min(1.0F, (float)var1.getBlk(var9, var10 + 1, var11) / 15.0F);
                     float var15f = this.kitYaw(var1, var9, var10, var11, var12, var7.length > 4 ? var7[4] : 0);
                     var3 += this.designBridge.appendFloraMesh(var2, var8, (float)var9, (float)var10, (float)var11, var13f, var14f, var15f);
                  }
                  continue;
               }

               if (var1.getBlock(var9, var10, var11) == var12) {
                  float var13 = Math.min(1.0F, (float)var1.getSky(var9, var10 + 1, var11) / 15.0F + 0.06F);
                  float var14 = Math.min(1.0F, (float)var1.getBlk(var9, var10 + 1, var11) / 15.0F);
                  float var15 = this.kitYaw(var1, var9, var10, var11, var12, var7.length > 4 ? var7[4] : 0);
                  int varWrote = this.designBridge.appendModel(var2, var8, (float)var9, (float)var10, (float)var11, 1.0F, var13, var14, var15, null, 1.0F);
                  var3 += varWrote;
                  if (varWrote > 0) {
                     this.kitDynamicsDrawn++;
                  }
               }
            }
         }

         return var3;
      }
   }

   private static String kitModelKey(int var0) {
      return kitModelKey(var0, 0);
   }

   /** W5d latch counter (see appendKit): loud for the FIRST THREE fallback
    * hits, quiet after (the pattern is a diagnosis, not a spam channel). */
   private static int KIT_FLORA_FALLBACK_WARNED = 0;

   /** V5.9: kit model key for a block id. The generic flora_prop carrier (241)
    * resolves its region-species boxmodel through the 6-bit shape variant;
    * ROUND 11 extends the SAME carrier to the organic mesh band (variants
    * 44..63 -> strata.flora.v1 assets). STRATA 1.0 PHASE 4: the orbital loot
    * pod (229) resolves its hull through the deterministic pod id. */
   private static String kitModelKey(int var0, int var1) {
      if (var0 == Blocks.ORBITAL_LOOT_POD) {
         int varpod = var1 >= 1 && var1 <= 10 ? var1 : 0;
         return bf.world.DropPodBlockEntity.modelFor(varpod == 0 ? 1 : varpod);
      } else if (var0 == Blocks.FLORA_PROP) {
         // ROUND 11: the mesh band first (44+ is outside the boxmodel table
         // by construction, so boxmodel resolution below is unchanged).
         String var3m = DesignBridge.floraMeshKeyForVariant(var1);
         if (var3m != null) {
            return var3m;
         }

         String var2x = var1 >= 0 && var1 < DesignBridge.FLORA_PROP_MODELS.length
            ? DesignBridge.FLORA_PROP_MODELS[var1]
            : null;
         if (var2x != null) {
            return var2x;
         }
      }

      String var1x = Blocks.key(var0);
      String var2 = DesignBridge.BLOCKMODEL_KEYS.get(var1x);
      return var2 != null ? var2 : var1x;
   }

   private static float gridChargeRatio(World var0) {
      if (var0.electrical == null) {
         return 0.0F;
      } else {
         float var1 = var0.electrical.totalSupply;
         float var2 = var0.electrical.totalDemand;
         if (var2 <= 0.001F) {
            return var1 > 0.001F ? 1.0F : 0.0F;
         } else {
            return Math.max(0.0F, Math.min(1.0F, var1 / var2));
         }
      }
   }

   private static boolean machineActive(World var0, int var1, int var2, int var3) {
      if (var0.electrical == null) {
         return false;
      } else {
         ElectricalSystem.MachineState var4 = var0.electrical.machineState.get(ElectricalSystem.key(var1, var2, var3));
         return var4 != null && (var4.active != null || !var4.inKey.isEmpty());
      }
   }

   private void uploadAccum(boolean var1, FloatBuffer var2, int var3) {
      if (var3 != 0) {
         if (var1) {
            if (this.machineVao == 0) {
               this.machineVao = GL45C.glGenVertexArrays();
               this.vaoCountLive++;
               this.machineVbo = GL45C.glGenBuffers();
               this.vboCountLive++;
            }

            GL45C.glBindVertexArray(this.machineVao);
            GL45C.glBindBuffer(34962, this.machineVbo);
         } else {
            if (this.entityVao == 0) {
               this.entityVao = GL45C.glGenVertexArrays();
               this.vaoCountLive++;
               this.entityVbo = GL45C.glGenBuffers();
               this.vboCountLive++;
            }

            GL45C.glBindVertexArray(this.entityVao);
            GL45C.glBindBuffer(34962, this.entityVbo);
         }

         VertexFormat.applyChunkLayout();
         GL45C.glBufferData(34962, var2, 35040);
         GL45C.glBindBuffer(34962, 0);
         GL45C.glBindVertexArray(0);
      }
   }

   void collectDynamicLights(World var1, Player var2) {
      float var3 = var2 != null ? (float)var2.x : 0.0F;
      float var4 = var2 != null ? (float)(var2.y + (var2.eyeH() != 0.0 ? var2.eyeH() : 1.62)) : 0.0F;
      float var5 = var2 != null ? (float)var2.z : 0.0F;
      this.dynamicLights.beginFrame(var3, var4, var5);
      if (var2 != null && var2.lanternOn) {
         float var6 = 0.92F + 0.08F * (float)Math.sin((double)this.frame * 2.3);
         float var7 = 11.0F;
         if (var2.dimmedTicks > 0) {
            var7 *= 0.5F;
         }

         if (var2.rig <= 0.0F) {
            var7 = 4.0F;
         }

         this.dynamicLights.addLantern((float)var2.x, (float)var2.y + 1.15F, (float)var2.z, 1.0F, 0.72F, 0.42F, 1.7F * var6, var7);
      }

      // v5.8 HELD-TORCH LIGHT: carrying a torch / lantern / lumenstone in the
      // hotbar now actually lights the world around the player. Previously the
      // ONLY mobile light was the rig lantern - "there's nothing better than a
      // torch to light things" was literally true in the dark.
      if (var2 != null && !var2.lanternOn) {
         int var44ht = var2.heldItemId;
         if (var44ht == 103 || var44ht == 36 || var44ht == 22) {
            float var45ht = 0.92F + 0.08F * (float)Math.sin((double)this.frame * 3.1 + 0.7);
            float var46ht = var44ht == 103 ? 8.5F : (var44ht == 36 ? 10.0F : 9.0F);
            float var47ht = var44ht == 103 ? 1.5F : 1.65F;
            this.dynamicLights
               .add((float)var2.x, (float)var2.y + 1.45F, (float)var2.z, 1.0F, 0.68F, 0.38F, var47ht * var45ht, var46ht, 0.0F, -1.0F, 0.0F, -1.0F);
         }
      }

      List<int[]> var28 = this.machines;
      boolean var29 = var1.electrical != null && var1.electrical.brownout;
      if (var28 != null) {
         for (int[] var9 : var28) {
            int var10 = var9[0];
            int var11 = var9[1];
            int var12 = var9[2];
            // R39 PERF: the 160 m machine list fed a per-machine getBlock +
            // powerAt EVERY frame (each does a chunkAt -> ThreadLocal lookup;
            // the 150 ms renderSubmit hitch in latest_perf.log). (a) skip
            // machines beyond every machine light radius (26 m floodlight max
            // + margin -> 48 m) - lights beyond that are invisible to the
            // shader's attenuation window anyway; (b) cache block id + power
            // on the per-machine MachineAnim with a 10-frame refresh.
            double r39Dx = (double)var10 - (double)var3;
            double r39Dz = (double)var12 - (double)var5;
            if (r39Dx * r39Dx + r39Dz * r39Dz > 2304.0D) {
               continue;
            }

            MachineAnim var15 = this.machineAnims.get(animKey(var10, var11, var12));
            boolean r39HadAnim = var15 != null;
            if (var15 == null) {
               var15 = new MachineAnim();
               this.machineAnims.put(animKey(var10, var11, var12), var15);
            }

            int var13;
            float var14;
            if (var15.blockId < 0 || this.frame - var15.cacheFrame >= 10L) {
               var13 = var1.getBlock(var10, var11, var12);
               var14 = var1.powerAt(var10, var11, var12);
               var15.blockId = var13;
               var15.power = var14;
               var15.cacheFrame = this.frame;
            } else {
               var13 = var15.blockId;
               var14 = var15.power;
            }

            if (var13 > 0) {
               Map var16 = r39HadAnim ? var15.pose : null;
               switch (var13) {
                  case 118:
                  case 137:
                  case 150:
                     if (!(var14 <= 0.01F)) {
                        this.dynamicLights
                           .add(
                              (float)var10 + 0.5F,
                              (float)var11 + 0.9F,
                              (float)var12 + 0.5F,
                              DynamicLights.VOLTAGE[0],
                              DynamicLights.VOLTAGE[1],
                              DynamicLights.VOLTAGE[2],
                              0.4F + var14 * 0.9F,
                              5.0F,
                              0.0F,
                              0.0F,
                              0.0F,
                              -1.0F
                           );
                     }
                     break;
                  case 119:
                     if (!(var14 <= 0.01F)) {
                        float var35 = var29 ? 0.5F + 0.5F * Math.abs((float)Math.sin((double)((float)this.frame * 1.7F))) : 1.0F;
                        this.dynamicLights
                           .add(
                              (float)var10 + 0.5F,
                              (float)var11 + 2.3F,
                              (float)var12 + 0.5F,
                              DynamicLights.VOLTAGE[0],
                              DynamicLights.VOLTAGE[1],
                              DynamicLights.VOLTAGE[2],
                              (0.3F + var14 * 1.6F) * var35,
                              4.0F,
                              0.0F,
                              0.0F,
                              0.0F,
                              -1.0F
                           );
                     }
                  case 120:
                  case 122:
                  case 123:
                  case 124:
                  case 125:
                  case 126:
                  case 127:
                  case 128:
                  case 129:
                  case 130:
                  case 133:
                  case 138:
                  case 139:
                  case 140:
                  case 141:
                  case 142:
                  case 143:
                  case 144:
                  case 145:
                  case 146:
                  case 147:
                  case 148:
                  case 149:
                  case 151:
                  case 152:
                  case 153:
                  case 154:
                  case 155:
                  case 156:
                  case 157:
                  case 158:
                  case 159:
                  case 160:
                  case 161:
                  case 162:
                  case 163:
                  case 225:
                  case 226:
                  default:
                     break;
                  case 121:
                  case 135:
                     if (machineActive(var1, var10, var11, var12)) {
                        double var34 = var13 == 135 ? 1.8 : 1.0;
                        this.dynamicLights
                           .add(
                              (float)var10 + 0.5F,
                              (float)var11 + (float)var34,
                              (float)var12 + 0.5F,
                              DynamicLights.THERMAL[0],
                              DynamicLights.THERMAL[1],
                              DynamicLights.THERMAL[2],
                              1.4F + var14,
                              7.0F,
                              0.0F,
                              0.0F,
                              0.0F,
                              -1.0F
                           );
                     }
                     break;
                  case 131:
                     if (!(var14 <= 0.01F)) {
                        // STRATA 1.0 perf: fill-into socket lookups on reused scratch
                        // arrays - was two fresh double[3] per floodlight per frame.
                        double[] var33 = this.designBridge
                           .socketWorldInto("floodlight_tower", "light_origin", (double)var10, (double)var11, (double)var12, 0.0F, var16, 1.0F, this.socketScratchA);
                        double[] var38 = this.designBridge
                           .socketWorldInto("floodlight_tower", "light_target", (double)var10, (double)var11, (double)var12, 0.0F, var16, 1.0F, this.socketScratchB);
                        if (var33 != null && var38 != null) {
                           double var39 = var38[0] - var33[0];
                           double var21 = var38[1] - var33[1];
                           double var23 = var38[2] - var33[2];
                           double var25 = Math.sqrt(var39 * var39 + var21 * var21 + var23 * var23);
                           if (!(var25 < 0.001)) {
                              float var27 = 1.0F;
                              if (var29) {
                                 var27 = 0.45F + 0.55F * Math.abs((float)Math.sin((double)((float)this.frame * 2.1F)));
                              }

                              this.dynamicLights
                                 .add(
                                    (float)var33[0],
                                    (float)var33[1],
                                    (float)var33[2],
                                    1.0F,
                                    0.97F,
                                    0.9F,
                                    (1.3F + var14 * 1.9F) * var27,
                                    26.0F,
                                    (float)(var39 / var25),
                                    (float)(var21 / var25),
                                    (float)(var23 / var25),
                                    0.88F
                                 );
                           }
                        }
                     }
                     break;
                  case 132:
                     double[] var32 = this.designBridge
                        .socketWorldInto("arc_brazier", "light_origin", (double)var10, (double)var11, (double)var12, 0.0F, var16, 1.0F, this.socketScratchA);
                     if (var32 == null) {
                        var32 = this.socketScratchA;
                        var32[0] = (double)var10 + 0.5;
                        var32[1] = (double)var11 + 1.6;
                        var32[2] = (double)var12 + 0.5;
                     }

                     float var37 = 1.0F + 0.25F * (0.5F + 0.5F * (float)Math.sin((double)((float)this.frame * 0.062F)));
                     float var19 = Math.max(0.25F, var14 * 2.2F);
                     this.dynamicLights
                        .add(
                           (float)var32[0],
                           (float)var32[1],
                           (float)var32[2],
                           DynamicLights.THERMAL[0],
                           DynamicLights.THERMAL[1],
                           DynamicLights.THERMAL[2],
                           1.5F * var19 * var37,
                           9.0F,
                           0.0F,
                           0.0F,
                           0.0F,
                           -1.0F
                        );
                     break;
                  case 134:
                     double[] var31 = this.designBridge
                        .socketWorldInto("capacitor_bank", "vfx_arc", (double)var10, (double)var11, (double)var12, 0.0F, var16, 1.0F, this.socketScratchA);
                     if (var31 == null) {
                        var31 = this.socketScratchA;
                        var31[0] = (double)var10 + 0.5;
                        var31[1] = (double)var11 + 1.9;
                        var31[2] = (double)var12 + 0.5;
                     }

                     boolean var36 = this.frame % 160L < 14L && var14 > 0.02F;
                     if (var36) {
                        this.dynamicLights
                           .add(
                              (float)var31[0],
                              (float)var31[1],
                              (float)var31[2],
                              DynamicLights.VOLTAGE[0],
                              DynamicLights.VOLTAGE[1],
                              DynamicLights.VOLTAGE[2],
                              2.6F,
                              5.0F,
                              0.0F,
                              0.0F,
                              0.0F,
                              -1.0F
                           );
                     }
                     break;
                  case 136:
                     if (!(var14 <= 0.01F)) {
                        this.dynamicLights
                           .add(
                              (float)var10 + 0.5F,
                              (float)var11 + 0.45F,
                              (float)var12 + 0.5F,
                              DynamicLights.OPTIC[0],
                              DynamicLights.OPTIC[1],
                              DynamicLights.OPTIC[2],
                              0.5F + var14 * 1.2F,
                              5.0F,
                              0.0F,
                              0.0F,
                              0.0F,
                              -1.0F
                           );
                     }
                     break;
                  case 224:
                     if (!(var14 <= 0.01F)) {
                        double[] var30 = this.designBridge
                           .socketWorldInto("field_tether_stake", "light_origin", (double)var10, (double)var11, (double)var12, 0.0F, var16, 1.0F, this.socketScratchA);
                        if (var30 == null) {
                           var30 = this.socketScratchA;
                           var30[0] = (double)var10 + 0.5;
                           var30[1] = (double)var11 + 1.8;
                           var30[2] = (double)var12 + 0.5;
                        }

                        this.dynamicLights
                           .add(
                              (float)var30[0],
                              (float)var30[1],
                              (float)var30[2],
                              DynamicLights.VOLTAGE[0],
                              DynamicLights.VOLTAGE[1],
                              DynamicLights.VOLTAGE[2],
                              0.9F + var14 * 1.1F,
                              6.0F,
                              0.0F,
                              0.0F,
                              0.0F,
                              -1.0F
                           );
                     }
                     break;
                  case 227:
                     if (!(var14 <= 0.01F)) {
                        boolean var17 = this.frame % 40L < 3L;
                        if (var17) {
                           double[] var18 = this.designBridge
                              .socketWorldInto("camp_sentry_turret", "muzzle", (double)var10, (double)var11, (double)var12, 0.0F, var16, 1.0F, this.socketScratchA);
                           if (var18 == null) {
                              var18 = this.socketScratchA;
                              var18[0] = (double)var10 + 0.5;
                              var18[1] = (double)var11 + 1.1;
                              var18[2] = (double)var12 + 0.5;
                           }

                           this.dynamicLights
                              .add(
                                 (float)var18[0],
                                 (float)var18[1],
                                 (float)var18[2],
                                 DynamicLights.VOLTAGE[0],
                                 DynamicLights.VOLTAGE[1],
                                 DynamicLights.VOLTAGE[2],
                                 3.2F,
                                 4.5F,
                                 0.0F,
                                 0.0F,
                                 0.0F,
                                 -1.0F
                              );
                        }
                     }
               }
            }
         }
      }

      this.dynamicLights.commitBudget();
   }

   private int modelFloatNeed(String var1) {
      // ROUND 4 FIX 1: capacity accounting must match what appendModel will
      // actually write, so both resolve through modelForRender (exact key,
      // then MODEL_ALIASES). Previously an aliased model passed the pre-check
      // with need=0 and appendModel (post-fix) could have overflowed.
      // ROUND 11: flora MESH keys report their real triangle need through
      // the same contract.
      if (this.designBridge.isFloraMesh(var1)) {
         return this.designBridge.floraMeshFloatNeed(var1);
      } else {
         DesignBridge.Model var2 = this.designBridge.modelForRender(var1);
         return var2 == null ? 0 : var2.cuboids.size() * 36 * 13;
      }
   }

   private float kitYaw(World var1, int var2, int var3, int var4, int var5, int var6) {
      if (var6 > 0) {
         return (float)(var6 & 3) * 90.0F;
      } else {
         if (var5 == 128) {
            if (isMasonry(var1.getBlock(var2 - 1, var3, var4))) {
               return 0.0F;
            }

            if (isMasonry(var1.getBlock(var2 + 1, var3, var4))) {
               return 180.0F;
            }

            if (isMasonry(var1.getBlock(var2, var3, var4 - 1))) {
               return 270.0F;
            }

            if (isMasonry(var1.getBlock(var2, var3, var4 + 1))) {
               return 90.0F;
            }
         }

         long var7 = (long)var2 * -7046029254386353131L ^ (long)var4 * -4417276706812531889L;
         var7 ^= var7 >>> 33;
         return (float)Math.floorMod(var7, 4) * 90.0F;
      }
   }

   private static boolean isMasonry(int var0) {
      return var0 == 35 || var0 == 106 || var0 == 107 || var0 == 109;
   }

   private FloatBuffer ensureBuffer(FloatBuffer var1, int var2) {
      if (var1 != null && var1.capacity() >= var2) {
         return var1;
      } else {
         int var3 = Math.max(var2, var1 == null ? 0 : var1.capacity() * 2);
         FloatBuffer var4 = ByteBuffer.allocateDirect(var3 * 4).order(ByteOrder.nativeOrder()).asFloatBuffer();
         if (var1 != null) {
            int var5 = var1.position();

            for (int var6 = 0; var6 < var5; var6++) {
               var4.put(var6, var1.get(var6));
            }

            var4.position(var5);
         }

         return var4;
      }
   }

   /** ROUND 10: third-person body. The base rig is the same mannequin the
    * paper doll uses (char_lineman); every equipped armor piece renders at
    * the same transform because the armor boxmodels are authored in the
    * same body space (torso y 12..24 vox on both rigs - verified by the
    * parity dump). Yaw sign follows the mob convention (degrees of -yaw).
    * v1 ships a static pose; limb swing needs the armor bone contract
    * first (see the ROUND 10 report limitations). */
   private String tpActiveClip = "";
   private float tpClipTime;
   private final Map<String, float[]> tpClipLive = new HashMap<>();
   private final Map<String, float[]> tpPoseScratch = new HashMap<>();
   /** R27 BRIEF F: the procedural alive-layer state - pooled offset/sum
    * arrays + the feel clocks/springs (all presentation-only, Law 7:
    * zero steady-state alloc - computeIfAbsent pools each bone's arrays
    * on first sight only). */
   private final Map<String, float[]> tpProcOffsets = new HashMap<>();
   private final Map<String, float[]> tpSumPose = new HashMap<>();
   private final float[] tpProcZero = new float[6];
   private float tpFeelTime;
   private float tpPrevCamYaw;
   private float tpPrevCamPitch;
   private final float[] tpSwayState = new float[4];
   private final float[] tpSwayOut = new float[2];
   private final float[] tpHeadOut = new float[2];

   // =====================================================================
   // W1 (vanguard batch): the third-person player rig + clip grammar
   // =====================================================================
   /** tpClipFor keeps the LEGACY char_lineman clip vocabulary (attack,
    * attack_2, roll, backstep, guard, parry, hurt, jump, walk, run, idle).
    * The vanguard rig ships its own clip set; this DECLARED alias chain
    * (not a silent default) translates the legacy action names onto it.
    * Exact clip name always wins; a state with neither exact clip nor
    * alias degrades to no-pose with a one-time loud warn (Rule 19). */
   private static final Map<String, String> TP_CLIP_ALIASES = Map.of(
      "attack", "attack_cutter_light",
      "attack_2", "attack_cutter_heavy",
      "roll", "dodge",
      "backstep", "dodge",
      "guard", "parry",
      "hurt", "hit_react",
      // the vanguard rig ships no jump clip; the dodge tuck is the closest
      // authored airborne pose (legs drawn up, arms in)
      "jump", "dodge"
   );
   private static final Set<String> tpWarnedClips = java.util.Collections.synchronizedSet(new HashSet<>());

   /** the ACTIVE third-person body rig: the R35 CharacterRigs selection
    * (vanguard / vein_walker / runeblade / lineman - the character-select
    * UI and the debug C-key both write that registry) with the declared
    * fallback chain: the selected rig when it parses, else vanguard, else
    * char_lineman (one loud warn on the fallback - never a silent swap).
    * Cached per frame from the design bridge. */
   private String tpRigKey() {
      if (this.designBridge != null) {
         return CharacterRigs.selectedKey(this.designBridge);
      }
      if (tpWarnedClips.add("#tp-rig-fallback")) {
         System.err.println("[tp-rig] no design bridge - the third-person "
            + "body stays on the char_lineman fallback");
      }
      return PaperDollRenderer.BASE_RIG;
   }

   /** resolve the legacy action clip name against the ACTIVE rig's clips:
    * exact -> declared alias -> null (static pose) with a one-time warn. */
   private String tpResolveClip(String legacyName, DesignBridge.Model rig) {
      if (rig == null || legacyName == null) {
         return legacyName;
      }
      if (rig.clips.containsKey(legacyName)) {
         return legacyName;
      }
      String aliased = TP_CLIP_ALIASES.get(legacyName);
      if (aliased != null && rig.clips.containsKey(aliased)) {
         return aliased;
      }
      if (tpWarnedClips.add(rig.key + ":" + legacyName)) {
         System.err.println("[tp-rig] rig '" + rig.key + "' has no clip named '" + legacyName
            + "' and no TP_CLIP_ALIASES entry - that action state renders a static "
            + "pose. FIX: author the clip or extend Renderer.TP_CLIP_ALIASES.");
      }
      return null;
   }

   /** W1: the active TP body rig model (vanguard_base_rig preferred,
    * char_lineman fallback). R38 FIX (Issue 1): the cache was initialized
    * ONCE and never invalidated, so after a rig switch the body rendered the
    * NEW model while the pose map, clip resolution, the AnimRuntime clip
    * feed (Main.playerClipFor) and the grip sockets kept being driven by the
    * OLD rig's bone/clip document for the rest of the session. The cache is
    * now KEYED BY the resolved rig key - every drift (character-select card,
    * C-key cycle, settings load) refreshes it atomically together with the
    * cross-rig pose state (active clip, clip time, per-bone smoothing
    * buffers keyed by the previous rig's bone names). */
   private DesignBridge.Model tpRigModelCache;
   private String tpRigModelKey;

   private DesignBridge.Model tpRigModel() {
      String var1 = this.tpRigKey();
      if (this.tpRigModelCache == null || this.tpRigModelKey == null
         || !this.tpRigModelKey.equals(var1)) {
         this.tpRigModelKey = var1;
         this.tpRigModelCache = this.designBridge != null
            ? this.designBridge.modelAny(var1) : null;
         this.onTpRigChanged(var1);
      }
      return this.tpRigModelCache;
   }

   /** R38: the atomic rig switch - NO state keyed by the previous rig's
    * document may survive a key change (bone-name-keyed smoothing buffers
    * would otherwise smear the new rig's pose with old-rig channels). The
    * one-line switch trace is the live evidence the R38 handoff demands
    * (requested key -> resolved model -> clip/bone counts -> scale/socket). */
   private void onTpRigChanged(String var1) {
      this.tpActiveClip = "";
      this.tpClipTime = 0.0F;
      this.tpClipLive.clear();
      if (tpWarnedClips.add("#r38-rig-switch:" + var1)) {
         System.out.println("[r38] TP rig switched -> key=" + var1
            + " model=" + (this.tpRigModelCache != null ? this.tpRigModelCache.key : "null")
            + " clips=" + (this.tpRigModelCache != null ? this.tpRigModelCache.clips.size() : 0)
            + " bones=" + (this.tpRigModelCache != null ? this.tpRigModelCache.boneOrder.size() : 0)
            + " scale=" + CharacterRigs.scaleFor(var1)
            + " gripSocket=" + CharacterRigs.gripSocketFor(var1));
      }
   }

   /** the authoritative clip for the player's live action state */
   private String tpClipFor(Player var0) {
      bf.entity.PlayerActions.State var1 = var0.actions.state();
      switch (var1) {
         case LIGHT_ATTACK:
         case CHARGED_ATTACK:
         case ATTACK_FOLLOWUP:
            // WO2 (SEAM-W / CLIP-ALIAS): a live FSM swing plays the DATA's
            // clip - the family def's anim.clip (authored per head family:
            // attack_cutter_light, attack_pike_thrust, attack_maul_heavy,
            // smash...) wins over the generic legacy alias; the alias stays
            // the declared fallback for family-less paths and lineman.
            bf.game.AttackDefs.Def var2 = var0.actions.currentAttack();
            if (var2 != null && var2.animClip != null) {
               return var2.animClip;
            }
            return (var0.actions.chainStep() & 1) == 1 ? "attack_2" : "attack";
         case ROLL:
            return "roll";
         case BACKSTEP:
            return "backstep";
         case GUARD:
            return "guard";
         case PARRY:
            return "parry";
         case STAGGER:
         case KNOCKDOWN:
         case HIT_REACTION:
         case DEATH:
            return "hurt";
         case SPRINT:
            return "run";
         // R28 W6: the three authored action clips + creative flight.
         case PLACE:
            // the authored reach-and-press place pose (0.55 s one-shot,
            // contact event at 0.30 - the audio/FX ride the existing place
            // gameplay path; this is the visible body).
            return "item_place";
         case GLIDE:
            return "glide";
         case CLIMB:
            // the authored 1.0 s alternating reach loop (grip SFX events).
            return "climb";
         case FLY:
            return "fly";
         case JUMP:
         case FALLING:
         case LANDING:
            return "jump";
         case LOCOMOTION:
            return "walk";
         default:
            return var0.onGround ? "idle" : "jump";
      }
   }

   /** R18 W4: evaluate the animated TP body pose (mirrors the verified
    * BoxmodelMob clip pipeline: evalClip + exp(-dt*12) per-bone smoothing).
    * Looping locomotion clips wrap; one-shot combat clips clamp. */
   private Map<String, float[]> thirdPersonPose(Player var0) {
      String var1 = this.tpForcedClipProbe != null
         ? this.tpResolveClip(this.tpForcedClipProbe, this.tpRigModel())
         : this.tpResolveClip(this.tpClipFor(var0), this.tpRigModel());
      if (var1 == null) {
         var1 = "";
      }
      if (!var1.equals(this.tpActiveClip)) {
         this.tpActiveClip = var1;
         this.tpClipTime = 0.0F;
      }

      DesignBridge.Model var2 = this.tpRigModel();
      DesignBridge.Clip var3 = var2 != null ? var2.clips.get(this.tpActiveClip) : null;
      float var4 = PresentClock.poseDt();
      if (var3 != null) {
         float var5 = var0.sprinting() && this.tpActiveClip.equals("walk") ? 1.35F : 1.0F;
         this.tpClipTime += var4 * var5;
      }

      this.tpPoseScratch.clear();
      if (var3 != null) {
         DesignBridge.evalClip(var3, this.tpClipTime, this.tpPoseScratch);
      }

      THIRD_PERSON_POSE.clear();
      float var6 = 1.0F - (float)Math.exp((double)(-var4 * 12.0D));
      if (var2 != null) {
         for (DesignBridge.Bone var8b : var2.boneOrder) {
            String var8 = var8b.name;
            float[] var9 = this.tpPoseScratch.get(var8);
            float[] var10 = this.tpClipLive.computeIfAbsent(var8, var0x -> new float[6]);
            for (int var11 = 0; var11 < 6; var11++) {
               float var12 = var9 == null ? 0.0F : var9[var11];
               var10[var11] += (var12 - var10[var11]) * var6;
            }

            if (var10[0] != 0.0F || var10[1] != 0.0F || var10[2] != 0.0F || var10[3] != 0.0F || var10[4] != 0.0F || var10[5] != 0.0F) {
               THIRD_PERSON_POSE.put(var8, var10);
            }
         }
      }

      // ---- R27 BRIEF F: the procedural alive layer (additive on TOP of the
      // clip pose, presentation-only, stepped on poseDt so a hit-stop freezes
      // it exactly like the clip). Four channels from bf.gfx.PlayerFeel:
      //   breath  - the chest pitch + phase-shifted counter-roll (never a
      //             frozen mannequin, even in the stock idle clip);
      //   head    - look-at toward the camera aim inside the mob neck limits
      //             (the head tracks the free-orbit camera while the body
      //             holds its own facing);
      //   lean    - the chest/hips carry the camera-body yaw error + the
      //             strafe side-step (weight shift);
      //   sway    - the hand chain LAGS view rotation through a critically
      //             damped spring (secondary motion on forearm/hand).
      // The offsets write into POOLED per-bone arrays (zero steady-state
      // alloc, Law 7), and the pose map receives clip+proc SUMS so the
      // persistent clip-live buffers never accumulate the layer.
      if (var2 != null) {
         this.tpFeelTime += var4;
         float r27CamYaw = var0.yaw + this.tpOrbitYaw;
         float r27YawErr = ThirdPersonFeel.wrapPi(r27CamYaw - this.tpBodyYaw);
         float r27Strafe = (var0.right ? 1.0F : 0.0F) - (var0.left ? 1.0F : 0.0F);
         // the view angular velocity feeding the weapon-sway spring
         float r27YawVel = var4 > 1.0E-4F
            ? ThirdPersonFeel.wrapPi(r27CamYaw - this.tpPrevCamYaw) / var4 : 0.0F;
         float r27PitVel = var4 > 1.0E-4F ? (var0.pitch - this.tpPrevCamPitch) / var4 : 0.0F;
         this.tpPrevCamYaw = r27CamYaw;
         this.tpPrevCamPitch = var0.pitch;
         PlayerFeel.swayStep(r27YawVel, r27PitVel, var4,
            this.tpSwayState, this.tpSwayOut);

         // fresh per-frame offsets (overwritten, never accumulated)
         float[] r27Chest = this.tpProcOffsets.computeIfAbsent("chest", var0x -> new float[6]);
         Arrays.fill(r27Chest, 0.0F);
         float[] r27Head = this.tpProcOffsets.computeIfAbsent("head", var0x -> new float[6]);
         Arrays.fill(r27Head, 0.0F);
         float[] r27Body = this.tpProcOffsets.computeIfAbsent("body", var0x -> new float[6]);
         Arrays.fill(r27Body, 0.0F);
         float[] r27FArm = this.tpProcOffsets.computeIfAbsent("forearm_r", var0x -> new float[6]);
         Arrays.fill(r27FArm, 0.0F);
         float[] r27Hand = this.tpProcOffsets.computeIfAbsent("hand_r", var0x -> new float[6]);
         Arrays.fill(r27Hand, 0.0F);

         // 1. the breath (chest pitch [0] + counter-roll [2])
         r27Chest[0] += PlayerFeel.breathPitchDeg(this.tpFeelTime);
         r27Chest[2] += PlayerFeel.breathRollDeg(this.tpFeelTime);
         // 2. head look-at toward the camera aim ([0] pitch, [1] yaw - the
         //    BoxmodelMob.applyLookAt channel/sign law)
         PlayerFeel.headLookDeg(r27YawErr, var0.pitch, this.tpHeadOut);
         r27Head[0] += this.tpHeadOut[0];
         r27Head[1] += this.tpHeadOut[1];
         // 3. the weight shift (chest [2] + body [2] at half - the hips carry)
         float r27Lean = PlayerFeel.weightLeanDeg(r27YawErr, r27Strafe);
         r27Chest[2] += r27Lean;
         r27Body[2] += r27Lean * 0.5F;
         // 4. the weapon sway (hand chain lags the view; the hand adds half)
         r27FArm[1] += this.tpSwayOut[0];
         r27FArm[0] += this.tpSwayOut[1];
         r27Hand[1] += this.tpSwayOut[0] * 0.5F;
         r27Hand[0] += this.tpSwayOut[1] * 0.5F;

         // clip+proc sums into the pose map (pooled sum arrays - the
         // persistent clip-live buffers above are never touched by the layer)
         this.tpApplyProc("chest", r27Chest);
         this.tpApplyProc("head", r27Head);
         this.tpApplyProc("body", r27Body);
         this.tpApplyProc("forearm_r", r27FArm);
         this.tpApplyProc("hand_r", r27Hand);
      }

      return THIRD_PERSON_POSE;
   }

   /** R27 BRIEF F: fold a procedural offset array into the pose map as
    *  clip+proc SUMS (pooled per-bone sum arrays; zero steady-state alloc).
 *      Bones the rig does not carry are ignored (the char_lineman fallback
 *      simply reads no layer - never a warn, never a silent pose change). */
   private void tpApplyProc(String var1, float[] var2) {
      float[] var3 = this.tpClipLive.get(var1);
      if (var3 == null) {
         var3 = this.tpProcZero;
      }

      float[] var4 = this.tpSumPose.computeIfAbsent(var1, var0x -> new float[6]);
      for (int var5 = 0; var5 < 6; var5++) {
         var4[var5] = var3[var5] + var2[var5];
      }

      if (var4[0] != 0.0F || var4[1] != 0.0F || var4[2] != 0.0F || var4[3] != 0.0F || var4[4] != 0.0F || var4[5] != 0.0F) {
         THIRD_PERSON_POSE.put(var1, var4);
      }
   }

   private void renderThirdPersonBody(World var1, Player var2, float var3) {
      double var4 = var2.px + (var2.x - var2.px) * (double)var3;
      double var6 = var2.py + (var2.y - var2.py) * (double)var3;
      double var8 = var2.pz + (var2.z - var2.pz) * (double)var3;
      // R27 BRIEF E: BODY-YAW AUTONOMY. The TP body faces its VELOCITY (the
      // camera-relative movement read: WASD goes where the camera points, the
      // character walks where it is GOING), anchors to the camera yaw while
      // attacking/blocking (readable attack arcs where the player aims), and
      // holds its facing while idle (orbiting the camera never spins an
      // idle body). Presentation-only state stepped on the PRESENTATION
      // clock (frozen through a hit-stop, exactly like the clip pose); the
      // sim's player.yaw stays the aim/attack authority.
      if (!this.tpBodyYawInit) {
         this.tpBodyYaw = var2.yaw;
         this.tpBodyYawInit = true;
      }
      this.tpBodyYaw = ThirdPersonFeel.bodyYawStep(this.tpBodyYaw,
         var2.actions != null && var2.actions.inOwnedAttackState(),
         var2.blocking,
         var2.vx, var2.vz,
         var2.yaw,
         PresentClock.poseDt());
      float var10 = (float)Math.toDegrees(-(double)this.tpBodyYaw);
      // R18 W4: the TP body is ANIMATED now (it rendered with an EMPTY pose
      // map before this round — a frozen mannequin). The clip comes from
      // the authoritative PlayerActions state; the pose evaluates on the
      // presentation clock (hit-stop-safe by PresentClock law).
      Map<String, float[]> var11 = this.thirdPersonPose(var2);
      // D0.5 OBSERVE: the authoritative TP player clip + cursor (String ref +
      // primitive; proves the W2 lane from any capture).
      bf.debug.Observe.notePlayerClip(this.tpActiveClip, this.tpClipTime * 1000.0F);
      // W1 (vanguard batch): the body renders at the per-rig frame scale
      // (R35 CharacterRigs.scaleFor: 28/frameHeight vox, the authored
      // 1.75 m silhouette law - vanguard 28/34, vein_walker 28/36,
      // runeblade 28/34, lineman 1.0), so the silhouette stays at the
      // authored frame AND the armor overlays (authored in the
      // char_lineman 28-vox frame, scale 1.0) stay aligned with the body.
      String rRigKey = this.tpRigKey();
      float rBodyScale = CharacterRigs.scaleFor(rRigKey);
      this.renderBoxmodelEntity(var1, rRigKey, var4, var6, var8, var10, var11, 1.0F, rBodyScale);

      // W1 FIX (D0.1 Fork A): the held item binds to the LIVE hand socket of
      // the ACTIVE rig and rides the same pose map the body just evaluated.
      // vanguard_base_rig authors the "grip_r" socket; the char_lineman
      // fallback carries the dedicated cube-free "weapon_hand_r" anchor bone,
      // which the PRODUCTION resolver treats as a socket natively
      // (socketWorldInto's bone-name fallback, DesignBridge.java:1409-1420 ->
      // boneTransformPoint walks weapon_hand_r -> hand_r -> arm_r_forearm ->
      // ... applying the animated pose). No second resolver, no hardcoded
      // offset: the anchor position inherits every clip that animates the arm
      // chain (attack/attack_2/walk/... rotate arm_r_upper/forearm/hand_r).
      // Held-kind dispatch mirrors the FP contract (HandRenderer.renderHand):
      // canon/registered weapon head -> its weapon rig; block -> textured
      // block cube; tool/item -> its icon layer, all through the SAME
      // drawAccum path as the body.
      int rHeld = var2.heldItemId;
      // R35: the grip socket is a per-rig registry decision (vanguard and
      // the imports author grip_r; the lineman fallback keeps its dedicated
      // weapon_hand_r anchor bone, which the production resolver treats as
      // a socket natively).
      String rSocketName = CharacterRigs.gripSocketFor(rRigKey);
      double[] rGrip = null;
      float[] rMat = null;
      if (rHeld > 0) {
         rGrip = this.designBridge.socketWorldInto(
            rRigKey, rSocketName, var4, var6, var8, var10, var11, rBodyScale, this.tpHandScratch);
         // W2 (A2 dispatch, SEAM-2 lease): the held item now follows the FULL
         // arm chain ORIENTATION, not just body yaw. boneMatrixInto (beside
         // socketWorldInto, DesignBridge) composes rotation through
         // weapon_hand_r -> hand_r -> arm_r_forearm -> arm_r_upper -> torso ->
         // pelvis -> root (depth cap 8) with the SAME Euler grammar, and its
         // translation IS the socketWorldInto position - so the grip
         // position is unchanged from W1 (socketWorldInto stays untouched)
         // while the orientation now swings with the attack keyframes.
         // ADDITIVE: rMat == null (no bones in pose) degrades to the exact
         // legacy body-yaw path below.
         if (rGrip != null) {
            rMat = this.designBridge.boneMatrixInto(
               rRigKey, rSocketName, var4, var6, var8, var10, var11, rBodyScale, this.tpHandMatrix);
         }
      }

      boolean rHandDrawn = false;
      if (rGrip != null) {
         if (rHeld >= 1100 && bf.game.ItemRegistry.get().category(rHeld) == bf.game.ItemRegistry.Category.WEAPON) {
            // WO2 (SEAM-W side 2): canon HEADS draw their head rig (existing
            // headModelFor path); a held FSM FAMILY weapon draws ITS boxmodel
            // document at the same hand socket through the same boneMatrixInto
            // lane - never a floating cube. Exact on-disk rig names, mk1 for
            // now (the TP lane has no inventory sightline - see the contract).
            String rWpnKey = bf.item.WeaponLoadout.headModelFor(rHeld, 1);
            if (rWpnKey == null) {
               rWpnKey = bf.item.WeaponLoadout.familyWeaponModel(
                  bf.game.ItemRegistry.get().key(rHeld), 1);
            }
            // R39-D: the STRATA catalog's item->model bindings (the icon
            // lane's WEAPON_MODEL_PREFIX - wpn_rim_caster etc.) were never
            // consulted by either hand lane, so every catalog weapon fell to
            // the icon cube. Consult it after the canon head/family lookups.
            if (rWpnKey == null) {
               rWpnKey = bf.gfx.ItemIcons.weaponModelFor(bf.game.ItemRegistry.get().key(rHeld));
            }
            if (rWpnKey != null && this.designBridge.modelAny(rWpnKey) != null) {
               if (rMat != null) {
                  this.renderHeldWeaponMatrix(var1, rWpnKey, rMat);
               } else {
                  this.renderBoxmodelEntity(var1, rWpnKey, rGrip[0], rGrip[1], rGrip[2], var10, null, 1.0F, 1.0F);
               }
               rHandDrawn = true;
            } else {
               // R36 (the TP held-item report): NEVER render nothing for a held
               // weapon - the FP lane has had a guaranteed fallback since
               // v5.9.1 (HandRenderer's 'never render nothing' law) but the TP
               // dispatch silently skipped weapons whose head/family boxmodel
               // failed to resolve. Same fallback lane as tools/items: the
               // icon cube at the live grip socket, through drawAccum.
               rHandDrawn = rMat != null
                  ? this.appendHeldItemCube(var1, rHeld, rMat)
                  : this.appendHeldItemCube(var1, rHeld, rGrip[0], rGrip[1], rGrip[2], var10);
            }
         } else if (rHeld < 1000) {
            // a held BLOCK: textured cube at the hand socket, per-face layers
            // from BlockRegistry (no Blocks.tiles - that allocates per call)
            rHandDrawn = rMat != null
               ? this.appendHeldBlockCube(var1, rHeld, rMat)
               : this.appendHeldBlockCube(var1, rHeld, rGrip[0], rGrip[1], rGrip[2], var10);
         } else {
            rHandDrawn = rMat != null
               ? this.appendHeldItemCube(var1, rHeld, rMat)
               : this.appendHeldItemCube(var1, rHeld, rGrip[0], rGrip[1], rGrip[2], var10);
         }
      }

      // R36: a socket resolve failure previously drew NOTHING with no
      // diagnostic anywhere (the operator's third-person report). Latch a
      // one-line warn per (rig,held) pair so the evidence lands in the log.
      if (rHeld > 0 && rGrip == null) {
         tpHeldWarnLatch(rRigKey, rHeld);
      }

      // W1 GATE WIRING (hook C): flip ONLY when the held item actually
      // submitted geometry into the entity accumulate that drawAccum draws
      // this frame - never on an empty hand or a failed socket resolve (an
      // unflagged draw would be a false pass; the boundary samples at frame
      // end, after that draw).
      if (rHandDrawn) {
         bf.debug.Observe.noteHandSubmitted(var2.heldItemId, rGrip != null);
         bf.debug.Observe.noteHandSocket(rGrip != null ? rSocketName : null);
         // W2 (A5/T3): WHICH orientation transform drove the held item -
         // the W1 limitation-fix gate field. "bone_matrix" = the arm-chain
         // composite; "body_yaw" = the legacy fallback (no live pose).
         bf.debug.Observe.noteHeldOrientation(rMat != null ? "bone_matrix" : "body_yaw");
         // W2: the held TIP ray - socket-forward (-Z weapon-local, the
         // shipped muzzle convention) traced 0.45 m. Over t=0/171/270/450 ms
         // of an attack it must trace an ARC once orientation follows the
         // arm chain (with body_yaw it traces the grip path only).
         if (rMat != null) {
            bf.debug.Observe.noteHeldTip(
               rMat[8] * -0.45F + rMat[12],
               rMat[9] * -0.45F + rMat[13],
               rMat[10] * -0.45F + rMat[14]);
         } else {
            double rr = Math.toRadians((double)var10);
            bf.debug.Observe.noteHeldTip(
               (float)(rGrip[0] - Math.sin(rr) * 0.45),
               (float)rGrip[1],
               (float)(rGrip[2] - Math.cos(rr) * 0.45));
         }
      }

      // R35: armor overlays anchor only on rigs that carry the vanguard
      // anchor bones (head/chest/pelvis/foot_l) - the two native imports
      // (vein_walker, runeblade) skip the overlays rather than float them
      // (their frames differ; armor is authored for the vanguard silhouette).
      if (CharacterRigs.armorAnchorsOn(rRigKey)) {
         for (PaperDollRenderer.Attach var13 : PaperDollRenderer.attachmentsFor(var2.equipment).values()) {
            this.renderBoxmodelEntity(var1, var13.modelKey, var4, var6, var8, var10, var11, 1.0F, 1.0F);
         }
      }

   }

   /** W1: caller-owned scratch for socketWorldInto (Law 7: no per-frame
    * allocation on the TP hand pass; render thread only). */
   private final double[] tpHandScratch = new double[3];

   /** W2: caller-owned scratch for boneMatrixInto (Law 7; render thread
    * only - the TP hand pass is the sole writer). */
   private final float[] tpHandMatrix = new float[16];

   /** W1: precomputed held-cube geometry - unit half-extent-1 corner table in
    * DesignBridge.faceCorners winding (:2081-2088) per face, the face normals,
    * the {0,1,2,0,2,3} index pattern, and full-tile planar UVs per corner.
    * ALL STATIC: the hot path only scales/rotates/translates (Law 7). */
   private static final int[] HELD_FACE_IDX = new int[]{0, 1, 2, 0, 2, 3};
   private static final float[][] HELD_UVS = new float[6][8];
   private static final float[][][] HELD_CORNERS = new float[6][4][3];
   private static final float[] HELD_NX = new float[6];
   private static final float[] HELD_NY = new float[6];
   private static final float[] HELD_NZ = new float[6];

   static {
      float[][][] fc = new float[][][]{ // faceCorners winding on [from=-1, to=1]
         {{1.0F, -1.0F, 1.0F}, {1.0F, -1.0F, -1.0F}, {1.0F, 1.0F, -1.0F}, {1.0F, 1.0F, 1.0F}}, // +X
         {{-1.0F, -1.0F, -1.0F}, {-1.0F, -1.0F, 1.0F}, {-1.0F, 1.0F, 1.0F}, {-1.0F, 1.0F, -1.0F}}, // -X
         {{-1.0F, 1.0F, 1.0F}, {1.0F, 1.0F, 1.0F}, {1.0F, 1.0F, -1.0F}, {-1.0F, 1.0F, -1.0F}}, // +Y
         {{-1.0F, -1.0F, -1.0F}, {1.0F, -1.0F, -1.0F}, {1.0F, -1.0F, 1.0F}, {-1.0F, -1.0F, 1.0F}}, // -Y
         {{-1.0F, -1.0F, 1.0F}, {1.0F, -1.0F, 1.0F}, {1.0F, 1.0F, 1.0F}, {-1.0F, 1.0F, 1.0F}}, // +Z
         {{1.0F, -1.0F, -1.0F}, {-1.0F, -1.0F, -1.0F}, {-1.0F, 1.0F, -1.0F}, {1.0F, 1.0F, -1.0F}} // -Z
      };
      float[][] n = new float[][]{{1, 0, 0}, {-1, 0, 0}, {0, 1, 0}, {0, -1, 0}, {0, 0, 1}, {0, 0, -1}};

      for (int f = 0; f < 6; f++) {
         HELD_CORNERS[f] = fc[f];
         HELD_NX[f] = n[f][0];
         HELD_NY[f] = n[f][1];
         HELD_NZ[f] = n[f][2];

         for (int c = 0; c < 4; c++) {
            float u;
            float v;
            switch (f) {
               case 2:
               case 3: // Y faces: u from x, v from z
                  u = (fc[f][c][0] + 1.0F) * 0.5F;
                  v = (fc[f][c][2] + 1.0F) * 0.5F;
                  break;
               case 0:
               case 1: // X faces: u from z, v from y
                  u = (fc[f][c][2] + 1.0F) * 0.5F;
                  v = (fc[f][c][1] + 1.0F) * 0.5F;
                  break;
               default: // Z faces: u from x, v from y
                  u = (fc[f][c][0] + 1.0F) * 0.5F;
                  v = (fc[f][c][1] + 1.0F) * 0.5F;
            }

            HELD_UVS[f][c * 2] = u;
            HELD_UVS[f][c * 2 + 1] = v;
         }
      }
   }

   /** W1: emit a held BLOCK as a textured cube into the entity accumulate
    * (drawAccum path). Per-face atlas layers mirror Blocks.tiles' selection
    * (top/bottom/side) read straight off BlockRegistry.Def - zero allocation
    * (Blocks.tiles allocates a fresh int[3] per call; hot path must not). */
   private boolean appendHeldBlockCube(World var1, int var2, double var3, double var5, double var7, float var9) {
      BlockRegistry.Def var10def = BlockRegistry.get().def(var2);
      if (var10def == null) {
         return false;
      } else {
         int var11top = var10def.layerTop >= 0 ? var10def.layerTop : var10def.layerSide;
         int var12bot = var10def.layerBottom >= 0 ? var10def.layerBottom : var11top;
         int var13side = var10def.layerSide >= 0 ? var10def.layerSide : var10def.layerTop;
         float var14em = Blocks.emissive(var2) ? 0.85F : 0.0F;
         return this.appendHeldCube(var1, var3, var5, var7, 0.15F, var9, var11top, var12bot, var13side, var14em);
      }
   }

   /** W1: emit a held TOOL/ITEM (id >= 1000) as its icon-layer cube - the
    * same layer HandRenderer sprites in FP (Tools.def, else ItemRegistry). */
   private boolean appendHeldItemCube(World var1, int var2, double var3, double var5, double var7, float var9) {
      bf.game.Tools.Def var10t = bf.game.Tools.def(var2);
      int var11layer = var10t != null ? var10t.layer : -1;
      if (var11layer < 0) {
         bf.game.ItemRegistry.ItemDef var12d = bf.game.ItemRegistry.get().def(var2);
         if (var12d != null) {
            var11layer = var12d.layer;
         }
      }

      if (var11layer < 0) {
         return false;
      } else {
         return this.appendHeldCube(var1, var3, var5, var7, 0.13F, var9, var11layer, var11layer, var11layer, 0.0F);
      }
   }

   // ---- W2 matrix-orientation overloads (m16 = boneMatrixInto output). The
   // yaw-only variants above stay as the fallback; these keep the SAME
   // HELD_CORNERS/HELD_UVS/HELD_N* static tables, the same BlockRegistry.Def
   // face layers, the same drawAccum - only the corner/normal transform
   // changes (rotY+translate -> full matrix). No Blocks.tiles in any of them.

   private boolean appendHeldBlockCube(World var1, int var2, float[] m16) {
      BlockRegistry.Def var10def = BlockRegistry.get().def(var2);
      if (var10def == null) {
         return false;
      } else {
         int var11top = var10def.layerTop >= 0 ? var10def.layerTop : var10def.layerSide;
         int var12bot = var10def.layerBottom >= 0 ? var10def.layerBottom : var11top;
         int var13side = var10def.layerSide >= 0 ? var10def.layerSide : var10def.layerTop;
         float var14em = Blocks.emissive(var2) ? 0.85F : 0.0F;
         return this.appendHeldCubeMatrix(var1, 0.15F, var11top, var12bot, var13side, var14em, m16);
      }
   }

   private boolean appendHeldItemCube(World var1, int var2, float[] m16) {
      bf.game.Tools.Def var10t = bf.game.Tools.def(var2);
      int var11layer = var10t != null ? var10t.layer : -1;
      if (var11layer < 0) {
         bf.game.ItemRegistry.ItemDef var12d = bf.game.ItemRegistry.get().def(var2);
         if (var12d != null) {
            var11layer = var12d.layer;
         }
      }

      if (var11layer < 0) {
         return false;
      } else {
         return this.appendHeldCubeMatrix(var1, 0.13F, var11layer, var11layer, var11layer, 0.0F, m16);
      }
   }

   /** W2: the matrix variant of appendHeldCube - identical emission contract
    * (36 verts x 13 floats from the static tables, zero allocation), with
    * corners world-transformed by m16 and normals rotated by its 3x3. */
   private boolean appendHeldCubeMatrix(
      World var1, float var8h, int var10top, int var11bot, int var12side, float var13em, float[] m16
   ) {
      FloatBuffer var14buf = this.entityMeshBuf;
      if (var14buf == null) {
         return false;
      } else {
         var14buf = this.ensureBuffer(var14buf, var14buf.position() + 468);
         this.entityMeshBuf = var14buf;
         int var15cx = (int)Math.floor((double)m16[12]);
         int var16cy = (int)Math.floor((double)m16[13] + 1.5);
         int var17cz = (int)Math.floor((double)m16[14]);
         float var18sky = Math.min(1.0F, (float)var1.getSky(var15cx, var16cy, var17cz) / 15.0F + 0.34F);
         float var19blk = Math.max(0.18F, Math.min(1.0F, (float)var1.getBlk(var15cx, var16cy, var17cz) / 15.0F));

         for (int var26face = 0; var26face < 6; var26face++) {
            float var27layer = var26face == 2 ? (float)var10top : (var26face == 3 ? (float)var11bot : (float)var12side);
            float[] var28corners = HELD_CORNERS[var26face][0];
            float[] var29corners1 = HELD_CORNERS[var26face][1];
            float[] var30corners2 = HELD_CORNERS[var26face][2];
            float[] var31corners3 = HELD_CORNERS[var26face][3];
            float[] var32uvs = HELD_UVS[var26face];
            // normal rotated by the matrix 3x3 (column-major: m[r][c]=m16[c*4+r])
            float var33nx = m16[0] * HELD_NX[var26face] + m16[4] * HELD_NY[var26face] + m16[8] * HELD_NZ[var26face];
            float var34ny = m16[1] * HELD_NX[var26face] + m16[5] * HELD_NY[var26face] + m16[9] * HELD_NZ[var26face];
            float var35nz = m16[2] * HELD_NX[var26face] + m16[6] * HELD_NY[var26face] + m16[10] * HELD_NZ[var26face];

            for (int var36i = 0; var36i < 6; var36i++) {
               float[] var37c;
               switch (HELD_FACE_IDX[var36i]) {
                  case 1:
                     var37c = var29corners1;
                     break;
                  case 2:
                     var37c = var30corners2;
                     break;
                  default:
                     var37c = var31corners3;
                     break;
                  case 0:
                     var37c = var28corners;
               }

               float var38lx = var37c[0] * var8h;
               float var39ly = var37c[1] * var8h;
               float var40lz = var37c[2] * var8h;
               float var41wx = m16[0] * var38lx + m16[4] * var39ly + m16[8] * var40lz + m16[12];
               float var42wy = m16[1] * var38lx + m16[5] * var39ly + m16[9] * var40lz + m16[13];
               float var43wz = m16[2] * var38lx + m16[6] * var39ly + m16[10] * var40lz + m16[14];
               int var44ci = HELD_FACE_IDX[var36i] * 2;
               var14buf.put(var41wx).put(var42wy).put(var43wz);
               var14buf.put(var32uvs[var44ci]).put(var32uvs[var44ci + 1]).put(var27layer);
               var14buf.put(var33nx).put(var34ny).put(var35nz);
               var14buf.put(var18sky).put(var19blk).put(1.0F).put(var13em);
            }
         }

         return true;
      }
   }

   /** W1: the shared held-cube emitter - 36 verts x 13 floats into
    * entityMeshBuf from the STATIC corner/normal/UV tables (zero allocation),
    * yawed around the socket with the DesignBridge.rotY convention, ambient-
    * lifted light exactly like renderBoxmodelEntity, wear 1. */
   private boolean appendHeldCube(
      World var1, double var2x, double var4y, double var6z, float var8h, float var9yaw, int var10top, int var11bot, int var12side, float var13em
   ) {
      FloatBuffer var14buf = this.entityMeshBuf;
      if (var14buf == null) {
         return false;
      } else {
         var14buf = this.ensureBuffer(var14buf, var14buf.position() + 468);
         this.entityMeshBuf = var14buf;
         int var15cx = (int)Math.floor(var2x);
         int var16cy = (int)Math.floor(var4y + 1.5);
         int var17cz = (int)Math.floor(var6z);
         float var18sky = Math.min(1.0F, (float)var1.getSky(var15cx, var16cy, var17cz) / 15.0F + 0.34F);
         float var19blk = Math.max(0.18F, Math.min(1.0F, (float)var1.getBlk(var15cx, var16cy, var17cz) / 15.0F));
         double var20rad = (double)var9yaw * Math.PI / 180.0;
         double var22sin = Math.sin(var20rad);
         double var24cos = Math.cos(var20rad);

         for (int var26face = 0; var26face < 6; var26face++) {
            float var27layer = var26face == 2 ? (float)var10top : (var26face == 3 ? (float)var11bot : (float)var12side);
            float[] var28corners = HELD_CORNERS[var26face][0];
            float[] var29corners1 = HELD_CORNERS[var26face][1];
            float[] var30corners2 = HELD_CORNERS[var26face][2];
            float[] var31corners3 = HELD_CORNERS[var26face][3];
            float[] var32uvs = HELD_UVS[var26face];
            float var33nx = HELD_NX[var26face];
            float var34ny = HELD_NY[var26face];
            float var35nz = HELD_NZ[var26face];

            for (int var36i = 0; var36i < 6; var36i++) {
               float[] var37c;
               switch (HELD_FACE_IDX[var36i]) {
                  case 1:
                     var37c = var29corners1;
                     break;
                  case 2:
                     var37c = var30corners2;
                     break;
                  default:
                     var37c = var31corners3;
                     break;
                  case 0:
                     var37c = var28corners;
               }

               float var38lx = var37c[0];
               float var39ly = var37c[1];
               float var40lz = var37c[2];
               double var41wx = var2x + (double)(var38lx * var8h) * var24cos + (double)(var40lz * var8h) * var22sin;
               double var42wy = var4y + (double)(var39ly * var8h);
               double var43wz = var6z + (-(double)(var38lx * var8h) * var22sin + (double)(var40lz * var8h) * var24cos);
               int var44ci = HELD_FACE_IDX[var36i] * 2;
               var14buf.put((float)var41wx).put((float)var42wy).put((float)var43wz);
               var14buf.put(var32uvs[var44ci]).put(var32uvs[var44ci + 1]).put(var27layer);
               var14buf.put(var33nx).put(var34ny).put(var35nz);
               var14buf.put(var18sky).put(var19blk).put(1.0F).put(var13em);
            }
         }

         return true;
      }
   }

   public void renderBoxmodelEntity(
      World var1, String var2, double var3, double var5, double var7, float var9, Map<String, float[]> var10, float var11, float var12
   ) {
      // STRATA 1.0 PHASE 4: mobs resolve through the fallback chain so a
      // missing rig degrades to its canon parent instead of vanishing.
      DesignBridge.Model var13 = this.designBridge.mobModel(var2);
      String var14key;
      if (var13 != null) {
         var14key = var13.key;
      } else {
         // STRATA 1.0 GFX FALLBACK: NEVER an invisible entity. mobModel() already
         // logged the key once (warn latch); render the cached warning rig at
         // the same transform. If even the warning rig cannot parse, mobModel
         // already logged it - log + skip is the final guard (no recursion).
         var13 = this.designBridge.warningRig();
         var14key = var13 != null ? var13.key : null;
      }

      if (var13 != null) {
         this.entityMeshBuf = this.ensureBuffer(this.entityMeshBuf, this.entityMeshBuf.position() + var13.cuboids.size() * 36 * 13);
         FloatBuffer var14 = this.entityMeshBuf;
         int var15 = (int)Math.floor(var3);
         int var16 = (int)Math.floor(var5 + 1.5);
         int var17 = (int)Math.floor(var7);
         // v5.6.1: entity ambient floor raised 0.06 -> 0.34 - bosses/mobs in shade,
         // caves or at night were rendering essentially black ("invisible boss")
         float var18 = Math.min(1.0F, (float)var1.getSky(var15, var16, var17) / 15.0F + 0.34F);
         float var19 = Math.max(0.18F, Math.min(1.0F, (float)var1.getBlk(var15, var16, var17) / 15.0F));
         float var20 = (float)var3;
         float var21 = (float)var5;
         float var22 = (float)var7;
         int var23 = var14.position();
         int var24 = this.designBridge.appendModel(var14, var14key, var20, var21, var22, 0.0F, var18, var19, var9, var10, var11);
         if (var24 != 0) {
            if ((double)Math.abs(var12 - 1.0F) > 0.001) {
               for (int var25 = var23; var25 < var14.position(); var25 += 13) {
                  var14.put(var25, var20 + (var14.get(var25) - var20) * var12);
                  var14.put(var25 + 1, var21 + (var14.get(var25 + 1) - var21) * var12);
                  var14.put(var25 + 2, var22 + (var14.get(var25 + 2) - var22) * var12);
               }
            }
         }
      }
   }

   public int entityVerts() {
      return this.entityVerts;
   }

   /** R39-D: a held weapon draws through the GENERIC registry (modelForRender:
    * exact + MODEL_ALIASES + the one-shot unresolved warn) - never the MOB
    * fallback chain, never the warning rig. The old TP held-weapon lane gated
    * on modelAny (generic - passed) but drew through renderBoxmodelEntityMatrix
    * -> mobModel (MOB-ONLY) -> null for every wpn_* key -> the magenta warning
    * rig ("the held weapon looks like a cube"). Mob/armor lanes keep
    * mobModel - their fallback chain is correct for mobs. */
   private void renderHeldWeaponMatrix(World var1, String var2, float[] m16) {
      DesignBridge.Model var13 = this.designBridge.modelForRender(var2);
      String var14key;
      if (var13 != null) {
         var14key = var13.key;
      } else {
         // a weapon model that still fails to resolve falls to the warning rig
         // (visible, loud, honest) - but this should no longer happen for any
         // wpn_* key loaded from boxmodels/.
         var13 = this.designBridge.warningRig();
         var14key = var13 != null ? var13.key : null;
      }

      if (var13 != null && var14key != null) {
         this.entityMeshBuf = this.ensureBuffer(this.entityMeshBuf, this.entityMeshBuf.position() + var13.cuboids.size() * 36 * 13);
         FloatBuffer var14 = this.entityMeshBuf;
         int var15cx = (int)Math.floor((double)m16[12]);
         int var16cy = (int)Math.floor((double)m16[13] + 1.5);
         int var17cz = (int)Math.floor((double)m16[14]);
         float var18 = Math.min(1.0F, (float)var1.getSky(var15cx, var16cy, var17cz) / 15.0F + 0.34F);
         float var19 = Math.max(0.18F, Math.min(1.0F, (float)var1.getBlk(var15cx, var16cy, var17cz) / 15.0F));
         this.designBridge.appendModelMatrix(var14, var14key, 0.0F, var18, var19, m16, null);
      }
   }

   /** W2 (A2 dispatch): the held-weapon variant of renderBoxmodelEntity -
    * identical mobModel resolution (fallback chain + warning rig, NEVER an
    * invisible entity), identical ensureBuffer/light sampling contract, but
    * the model appends through appendModelMatrix with the boneMatrixInto
    * local->world matrix instead of yaw+translate. Used ONLY by the TP held
    * item pass (renderThirdPersonEntityBody); the yaw-only path above stays
    * for mobs, armor attachments and the fallback. R39-D: the HELD-WEAPON
    * call site moved to renderHeldWeaponMatrix (generic registry); this
    * stays for every other matrix-mode entity. */
   private void renderBoxmodelEntityMatrix(World var1, String var2, float[] m16) {
      DesignBridge.Model var13 = this.designBridge.mobModel(var2);
      String var14key;
      if (var13 != null) {
         var14key = var13.key;
      } else {
         var13 = this.designBridge.warningRig();
         var14key = var13 != null ? var13.key : null;
      }
      if (var13 != null && var14key != null) {
         this.entityMeshBuf = this.ensureBuffer(this.entityMeshBuf, this.entityMeshBuf.position() + var13.cuboids.size() * 36 * 13);
         FloatBuffer var14 = this.entityMeshBuf;
         int var15cx = (int)Math.floor((double)m16[12]);
         int var16cy = (int)Math.floor((double)m16[13] + 1.5);
         int var17cz = (int)Math.floor((double)m16[14]);
         float var18 = Math.min(1.0F, (float)var1.getSky(var15cx, var16cy, var17cz) / 15.0F + 0.34F);
         float var19 = Math.max(0.18F, Math.min(1.0F, (float)var1.getBlk(var15cx, var16cy, var17cz) / 15.0F));
         this.designBridge.appendModelMatrix(var14, var14key, 0.0F, var18, var19, m16, null);
      }
   }

   /** W2 (SEAM-5): the authoritative PLAYER clip for the live action state,
   * resolved against the ACTIVE TP rig (exact clip -> TP_CLIP_ALIASES ->
   * null), camera-independent. Main drives AnimRuntime.Player with this so
   * the event lane fires in BOTH camera modes (thirdPersonPose only runs in
   * TP; the AnimRuntime lane must run in FP too). Package contract only -
   * null means "render a static pose, fire no events this state". */
   public String playerClipFor(Player var0) {
      return this.tpForcedClipProbe != null
         ? this.tpResolveClip(this.tpForcedClipProbe, this.tpRigModel())
         : this.tpResolveClip(this.tpClipFor(var0), this.tpRigModel());
   }

   /** W2: probe-only PLAYER clip forcing - the same deterministic discipline
    * as the mob observeForcedClip. NULL in every live-game path (only the
    * ObserveScene runner sets it); the render lane and the AnimRuntime event
    * lane both resolve through playerClipFor, so a forced capture drives body
    * pose and clip events from ONE clip name. */
   private String tpForcedClipProbe;

   public void forcePlayerClipForProbe(String clip) {
      this.tpForcedClipProbe = clip != null && clip.isEmpty() ? null : clip;
   }

   /** W2 (SEAM-5): the ACTIVE player rig key (vanguard_base_rig preferred,
    * char_lineman fallback) - the AnimRuntime.Player owner key must match
    * the rig the body renders on, or the event lane would read a different
    * document than the visible pose. */
   public String playerRigKey() {
      return this.tpRigKey();
   }

   public int machineVerts() {
      return this.machineVerts;
   }

   /** W2 (A5/T1): the water-pass texture binding state, for the asset
    * probe's L3 ("sampled by a consumer") evidence: {surfaceLayer,
    * sheetLayer, fallLayer, enabled} - enabled = uWaterTex==1 this frame.
    * Allocation is fine here (probe-only, once per report). */
   public int[] waterTexLayersProbe() {
      int s = Atlas.materialLayer("spillway_water_surface");
      int h = Atlas.materialLayer("spillway_water_horizontal");
      int v = Atlas.materialLayer("spillway_water_vertical");
      boolean live = s >= 0 && h >= 0 && v >= 0 && !"1".equals(System.getenv("BF_WATER_TEX_OFF"));
      return new int[]{s, h, v, live ? 1 : 0};
   }

   public int lastFrameWidth() {
      return Math.max(1, this.sceneW);
   }

   public int lastFrameHeight() {
      return Math.max(1, this.sceneH);
   }

   /** World-space height (blocks) a machine model renders at, including its machines.json visualScale. */
   public float machineWorldHeight(World world, String modelKey) {
      DesignBridge.Model m = this.designBridge.model(modelKey);
      if (m == null || m.cuboids.isEmpty()) {
         return -1.0F;
      }
      float scale = 1.0F;
      if (world != null && world.electrical != null) {
         int blockId = BlockRegistry.get().id(modelKey);
         ElectricalSystem.MachineDef def = blockId > 0 ? world.electrical.machineDef(blockId) : null;
         if (def != null) {
            scale = def.visualScale;
         }
      }
      double minY = Double.MAX_VALUE;
      double maxY = -Double.MAX_VALUE;
      for (DesignBridge.Cuboid c : m.cuboids) {
        if (c.rFrom == null || c.rTo == null) continue;
        for (DesignBridge.Cuboid cc : new DesignBridge.Cuboid[]{c}) {
           minY = Math.min(minY, Math.min(cc.rFrom[1], cc.rTo[1]));
           maxY = Math.max(maxY, Math.max(cc.rFrom[1], cc.rTo[1]));
        }
      }
      if (minY > maxY) {
         return -1.0F;
      }
      return (float)((maxY - minY) * (double)scale);
   }

   public void beginEntityMesh() {
      this.entityMeshBuf = this.ensureBuffer(this.entityMeshBuf, 131072);
      this.entityMeshBuf.clear();
   }

   public void endEntityMesh() {
      this.entityMeshBuf.flip();
      this.entityVerts = this.entityMeshBuf.remaining() / 13;
      this.uploadAccum(false, this.entityMeshBuf, this.entityVerts);
   }

   private void bindChunkPhase7Textures(Shader var1, int var2, int var3) {
      GL45C.glActiveTexture(33984 + var2);
      GL45C.glBindTexture(3553, this.rtx.gtao ? this.aoBlurTex : this.whiteTex());
      GL45C.glActiveTexture(33984 + var3);
      GL45C.glBindTexture(35866, this.shadowTexArray);
      var1.set("uGTAO", var2);
      var1.set("uShadowMap", var3);
      GL45C.glActiveTexture(33990);
      GL45C.glBindTexture(35866, this.atlas.heightTexture());
      var1.set("uHeight", 6);
      var1.set("uPom", this.pom ? 1.0F : 0.0F);
      GL45C.glActiveTexture(33991);
      GL45C.glBindTexture(3553, this.whiteTex());
      var1.set("uSceneTex", 7);

      for (int var4 = 0; var4 < 3; var4++) {
         var1.set(U_LIGHT_VP[var4], this.csmMatrices[var4]);
      }

      var1.set("uCascadeSplits[0]", CascadeShadowSystem.SPLITS[0]);
      var1.set("uCascadeSplits[1]", CascadeShadowSystem.SPLITS[1]);
      var1.set("uCascadeSplits[2]", CascadeShadowSystem.SPLITS[2]);
      var1.set("uCascadeTexel[0]", this.csmTexelWorld[0]);
      var1.set("uCascadeTexel[1]", this.csmTexelWorld[1]);
      var1.set("uCascadeTexel[2]", this.csmTexelWorld[2]);
      var1.set("uShadowTaps", this.softwareGL ? 8 : 16);
      var1.set("uCSM", this.rtx.shadows ? 1.0F : 0.0F);
   }

   private void drawAccum(int var1, int var2) {
      if (var2 != 0 && var1 != 0) {
         this.chunkShader.bind();
         GL45C.glActiveTexture(33984);
         GL45C.glBindTexture(35866, this.atlas.albedoTexture());
         GL45C.glActiveTexture(33985);
         GL45C.glBindTexture(35866, this.atlas.matTexture());
         GL45C.glActiveTexture(33986);
         GL45C.glBindTexture(3553, this.blackTex());
         this.chunkShader.set("uAlbedo", 0);
         this.chunkShader.set("uMat", 1);
         this.chunkShader.set("uRT", 2);
      // R33C: the rain-wetness read (unit 8; albedo 0 / mat 1 / RT 2 /
      // shadow / GTAO / height / sceneTex 7 all stay put). Pushed on every
      // chunk-pass variant so opaque + cutout + ghost passes agree.
      GL45C.glBindTextureUnit(8, this.wetTex);
      this.chunkShader.set("uWetTex", 8);
      this.chunkShader.set("uWetRegion", (float) this.regionMinX, (float) this.regionMinZ);
      this.chunkShader.set("uWetOn", !bf.world.WetnessSystem.DISABLED
          && Settings.get().bool("rainWetness", true) ? 1.0F : 0.0F);
      this.chunkShader.set("uRain", this.weatherRain);
         this.chunkShader.set("uSceneRes", (float)Math.max(this.sceneW, 1), (float)Math.max(this.sceneH, 1));
         this.chunkShader.set("uVP", this.vp);
         this.chunkShader.set("uCamPos", (float)this.lastCamX, (float)this.lastCamY, (float)this.lastCamZ);
         this.chunkShader.set("uSunColor", this.sunColor);
         this.chunkShader.set("uSkyAmbient", this.skyAmbient);
         this.chunkShader.set("uGroundBounce", this.groundBounce);
         this.chunkShader.set("uFogColor", this.fogColor);
         this.chunkShader.set("uFogDensity", this.curFogDensity);
         this.chunkShader.set("uDebug", 0);
         this.chunkShader.set("uCheap", this.softwareGL ? 1 : 0);
         this.chunkShader.set("uGI", 0.0F);
         this.chunkShader.set("uShadow", 0.0F);
         this.chunkShader.set("uUnder", 0);
         this.chunkShader.set("uUnderDepth", 0.0F);
         this.chunkShader.set("uGhost", 0);
         this.chunkShader.set("uOffset", 0.0F, 0.0F, 0.0F);
         this.pushGlassChamfer(this.chunkShader, 0.0F);
         this.bindChunkPhase7Textures(this.chunkShader, 4, 5);
         GL45C.glDisable(2884);
         GL45C.glBindVertexArray(var1);
         GL45C.glDrawArrays(4, 0, var2);
         bf.debug.Observe.countDraw();
         GL45C.glBindVertexArray(0);
         if (this.cullEnabled) {
            GL45C.glEnable(2884);
         }
      }
   }

   /** ENG-T1 (KIT OPTION A): bind the accum state ONCE for the whole static
    * kit pass (the same uniform block drawAccum sets per call), then draw
    * every visible chunk's baked kit VBO. Frustum + distance priority are
    * inherited from the visibleList walk (chunkVisible + NEAR_FIRST sort).
    * Counts into the observe kitStaticsDrawn field every frame. */
   private void drawStaticKitPass(List<Mesh> var1) {
      int var2 = 0;

      for (Mesh var4 : var1) {
         if (var4.kitVerts > 0) {
            var2++;
         }
      }

      this.kitStaticsDrawn = 0;
      if (var2 != 0) {
         this.chunkShader.bind();
         GL45C.glActiveTexture(33984);
         GL45C.glBindTexture(35866, this.atlas.albedoTexture());
         GL45C.glActiveTexture(33985);
         GL45C.glBindTexture(35866, this.atlas.matTexture());
         GL45C.glActiveTexture(33986);
         GL45C.glBindTexture(3553, this.blackTex());
         this.chunkShader.set("uAlbedo", 0);
         this.chunkShader.set("uMat", 1);
         this.chunkShader.set("uRT", 2);
      // R33C: the rain-wetness read (unit 8; albedo 0 / mat 1 / RT 2 /
      // shadow / GTAO / height / sceneTex 7 all stay put). Pushed on every
      // chunk-pass variant so opaque + cutout + ghost passes agree.
      GL45C.glBindTextureUnit(8, this.wetTex);
      this.chunkShader.set("uWetTex", 8);
      this.chunkShader.set("uWetRegion", (float) this.regionMinX, (float) this.regionMinZ);
      this.chunkShader.set("uWetOn", !bf.world.WetnessSystem.DISABLED
          && Settings.get().bool("rainWetness", true) ? 1.0F : 0.0F);
      this.chunkShader.set("uRain", this.weatherRain);
         this.chunkShader.set("uSceneRes", (float)Math.max(this.sceneW, 1), (float)Math.max(this.sceneH, 1));
         this.chunkShader.set("uVP", this.vp);
         this.chunkShader.set("uCamPos", (float)this.lastCamX, (float)this.lastCamY, (float)this.lastCamZ);
         this.chunkShader.set("uSunColor", this.sunColor);
         this.chunkShader.set("uSkyAmbient", this.skyAmbient);
         this.chunkShader.set("uGroundBounce", this.groundBounce);
         this.chunkShader.set("uFogColor", this.fogColor);
         this.chunkShader.set("uFogDensity", this.curFogDensity);
         this.chunkShader.set("uDebug", 0);
         this.chunkShader.set("uCheap", this.softwareGL ? 1 : 0);
         this.chunkShader.set("uGI", 0.0F);
         this.chunkShader.set("uShadow", 0.0F);
         this.chunkShader.set("uUnder", 0);
         this.chunkShader.set("uUnderDepth", 0.0F);
         this.chunkShader.set("uGhost", 0);
         this.chunkShader.set("uOffset", 0.0F, 0.0F, 0.0F);
         this.pushGlassChamfer(this.chunkShader, 0.0F);
         // ENG-T4: the Environmental Shear Vector + wind clock for the sway band
         this.chunkShader.set("uWindDir", this.windDirX, this.windDirZ);
         this.chunkShader.set("uWindPhase", this.windPhase);
         this.bindChunkPhase7Textures(this.chunkShader, 4, 5);
         GL45C.glDisable(2884);

         for (Mesh var5 : var1) {
            if (var5.kitVerts > 0) {
               GL45C.glBindVertexArray(var5.kitVao);
               GL45C.glDrawArrays(4, 0, var5.kitVerts);
               bf.debug.Observe.countDraw();
               this.kitStaticsDrawn += var5.kitCells;
               this.kitSwayCellsDrawn += var5.kitSwayCells;
            }
         }

         GL45C.glBindVertexArray(0);
         if (this.cullEnabled) {
            GL45C.glEnable(2884);
         }

         bf.debug.Observe.noteKit(this.kitStaticsDrawn, this.kitDynamicsDrawn, this.kitDroppedCells);
         // ENG-T4: the sway lane's honest state, noted AFTER the real GL draw -
         // amplitude > 0 with the named Environmental Shear driver + the wind
         // clock phase (supersedes the appendKit placeholder zero above).
         bf.debug.Observe.noteFloraSway(KIT_SWAY_WIND_AXIS_AMPLITUDE, this.windDriverName);
         bf.debug.Observe.noteStructureWindPhase(this.windPhase);
      }
   }

   /** ENG-T1: the static kit VBOs inside the cascade shadow pass - one bind
    * of shadowProg is already active at the call site; each visible chunk's
    * baked kit geometry draws as arrays in the same 13-float layout. */
   private void drawStaticKitShadow(List<Mesh> var1) {
      for (Mesh var3 : var1) {
         if (var3.kitVerts > 0) {
            GL45C.glBindVertexArray(var3.kitVao);
            GL45C.glDrawArrays(4, 0, var3.kitVerts);
            bf.debug.Observe.countDraw();
         }
      }

      GL45C.glBindVertexArray(0);
   }

   private int whiteTex() {
      if (this.whiteTex == 0) {
         this.whiteTex = GL45C.glGenTextures();
         this.texCountLive++;
         GL45C.glBindTexture(3553, this.whiteTex);
         ByteBuffer var1 = ByteBuffer.allocateDirect(4).order(ByteOrder.nativeOrder());
         var1.put((byte)-1).put((byte)-1).put((byte)-1).put((byte)-1).flip();
         GL45C.glTexImage2D(3553, 0, 32856, 1, 1, 0, 6408, 5121, var1);
         GL45C.glTexParameteri(3553, 10241, 9728);
         GL45C.glTexParameteri(3553, 10240, 9728);
      }

      return this.whiteTex;
   }

   private void runEyeAdaptation(int var1) {
      if (!Boolean.getBoolean("strata.nohist")) {
         this.histProg.bind();
         GL45C.glBindBufferBase(37074, 0, this.histSSBO);
         GL45C.glActiveTexture(33984);
         GL45C.glBindTexture(3553, var1);
         this.histProg.set("uHDR", 0);
         int var2 = this.fboW;
         int var3 = this.fboH;
         GL45C.glDispatchCompute((var2 / 2 + 15) / 16, (var3 / 2 + 15) / 16, 1);
         // R38: 8192 = GL_CLIENT_MAPPED_BARRIER_BIT (kept) | 2048 =
         // GL_SHADER_STORAGE_BARRIER_BIT (added: strict inter-dispatch
         // visibility of the histogram SSBO for the adapt pass).
         GL45C.glMemoryBarrier(8192 | 2048);
         if (!Boolean.getBoolean("strata.noadapt2")) {
            this.adaptProg.bind();
            GL45C.glBindBufferBase(37074, 1, this.expoSSBO);
            GL45C.glBindImageTexture(0, this.exposureTex, 0, false, 0, 35002, 33326);
            this.adaptProg.set("uDt", Math.max(0.001F, Math.min(0.1F, 0.016666668F)));
            this.adaptProg.set("uMinExposure", this.todSample.minExposure);
            this.adaptProg.set("uMaxExposure", this.todSample.maxExposure);
            this.adaptProg.set("uKeyValue", 0.26F);
            GL45C.glDispatchCompute(1, 1, 1);
            // 8232 includes GL_CLIENT_MAPPED_BARRIER_BIT (0x2000) - the bit
            // that licenses the persistent-map telemetry read below.
            GL45C.glMemoryBarrier(8232);
            // R38: NO glGetBufferSubData. The old 4-byte readback was a full
            // synchronous GPU->CPU pipeline sync (150-480 ms under streaming
            // load on the operator's Intel Arc - the R38 perf log). The
            // telemetry mirror is read from the persistent coherent map as
            // plain memory; the exposure the post pass APPLIES comes from
            // exposureTex GPU-side, so even a refused map cannot affect the
            // rendered image.
            if (this.expoMap != null) {
               this.eyeExposure = this.expoMap.getFloat(0);
            }
         }
      }
   }

   private final HashSet<Long> tpHeldWarned = new HashSet<>();

   /** R36: one-time-per-(rig,held) warn when the TP grip socket fails to
    *  resolve - the previously-SILENT no-draw path the operator reported. */
   private void tpHeldWarnLatch(String rig, int held) {
      long key = held * 1000003L + (long)(rig == null ? 0 : rig.hashCode());
      if (this.tpHeldWarned.add(key)) {
         System.err.println("[r36] TP held item: grip socket resolve FAILED rig=" + rig + " held=" + held
            + " - item hidden in third person (see docs/R36 report, W1 diagnostics)");
      }
   }

   // =========================================================================
   // R36 UI GLASS: a REAL backdrop blur for modal screens (pause glass).
   //
   // THE REPORT: pause painted a flat BLACK background. Root causes: the
   // pause document's own OPAQUE .v6-draft #111418 backdrop + the 0.84-alpha
   // veil (both fixed elsewhere) - and "glass" had been redefined as
   // alpha-only tint because the bridge has no backdrop-filter. This pass
   // closes that gap the honest way: the finished frame is copied to a
   // texture, blurred with the shipped separable blur.frag at quarter
   // resolution (2 iterations), and drawn back over the framebuffer BEFORE
   // the tinted veil and the RmlUi pass - so every modal shows the live
   // world through real frosted glass.
   //
   // Cost: 1 fullscreen copy + 5 quarter-res passes (downsample, H+V x2,
   // upscale) - negligible on discrete GPUs, verified under llvmpipe too.
   // Toggle: /glass on|off persists "uiGlassBlur" (default on).
   // =========================================================================
   private int glassSrcTex;
   private int glassFboA, glassTexA, glassFboB, glassTexB;
   private int glassW, glassH;
   private boolean glassFailed;

   /** Called by Main when a production UI screen is active (before the veil). */
   public void drawUiGlass() {
      if (glassFailed) return;
      if (!Settings.get().bool("uiGlassBlur", true)) return;
      try {
         int w = this.fboW, h = this.fboH;
         if (w < 8 || h < 8) return;
         int qw = Math.max(4, w / 4), qh = Math.max(4, h / 4);
         if (this.glassSrcTex == 0) {
            this.glassSrcTex = GL45C.glGenTextures();
            GL45C.glBindTexture(GL45C.GL_TEXTURE_2D, this.glassSrcTex);
            GL45C.glTexParameteri(GL45C.GL_TEXTURE_2D, GL45C.GL_TEXTURE_MIN_FILTER, GL45C.GL_LINEAR);
            GL45C.glTexParameteri(GL45C.GL_TEXTURE_2D, GL45C.GL_TEXTURE_MAG_FILTER, GL45C.GL_LINEAR);
            GL45C.glTexParameteri(GL45C.GL_TEXTURE_2D, GL45C.GL_TEXTURE_WRAP_S, GL45C.GL_CLAMP_TO_EDGE);
            GL45C.glTexParameteri(GL45C.GL_TEXTURE_2D, GL45C.GL_TEXTURE_WRAP_T, GL45C.GL_CLAMP_TO_EDGE);
            GL45C.glTexImage2D(GL45C.GL_TEXTURE_2D, 0, GL45C.GL_RGBA8, w, h, 0, GL45C.GL_RGBA, GL45C.GL_UNSIGNED_BYTE, (ByteBuffer)null);
            this.glassFboA = GL45C.glGenFramebuffers();
            this.glassTexA = GL45C.glGenTextures();
            this.glassFboB = GL45C.glGenFramebuffers();
            this.glassTexB = GL45C.glGenTextures();
            for (int[] pair : new int[][]{{this.glassTexA, this.glassFboA}, {this.glassTexB, this.glassFboB}}) {
               GL45C.glBindTexture(GL45C.GL_TEXTURE_2D, pair[0]);
               GL45C.glTexParameteri(GL45C.GL_TEXTURE_2D, GL45C.GL_TEXTURE_MIN_FILTER, GL45C.GL_LINEAR);
               GL45C.glTexParameteri(GL45C.GL_TEXTURE_2D, GL45C.GL_TEXTURE_MAG_FILTER, GL45C.GL_LINEAR);
               GL45C.glTexParameteri(GL45C.GL_TEXTURE_2D, GL45C.GL_TEXTURE_WRAP_S, GL45C.GL_CLAMP_TO_EDGE);
               GL45C.glTexParameteri(GL45C.GL_TEXTURE_2D, GL45C.GL_TEXTURE_WRAP_T, GL45C.GL_CLAMP_TO_EDGE);
               GL45C.glTexImage2D(GL45C.GL_TEXTURE_2D, 0, GL45C.GL_RGBA8, qw, qh, 0, GL45C.GL_RGBA, GL45C.GL_UNSIGNED_BYTE, (ByteBuffer)null);
               GL45C.glBindFramebuffer(GL45C.GL_FRAMEBUFFER, pair[1]);
               GL45C.glFramebufferTexture2D(GL45C.GL_FRAMEBUFFER, GL45C.GL_COLOR_ATTACHMENT0, GL45C.GL_TEXTURE_2D, pair[0], 0);
            }
            GL45C.glBindFramebuffer(GL45C.GL_FRAMEBUFFER, 0);
         } else if (w != this.glassW || h != this.glassH) {
            GL45C.glBindTexture(GL45C.GL_TEXTURE_2D, this.glassSrcTex);
            GL45C.glTexImage2D(GL45C.GL_TEXTURE_2D, 0, GL45C.GL_RGBA8, w, h, 0, GL45C.GL_RGBA, GL45C.GL_UNSIGNED_BYTE, (ByteBuffer)null);
         }
         this.glassW = w;
         this.glassH = h;
         // 1) copy the finished frame (the live world) into glassSrcTex
         GL45C.glBindTexture(GL45C.GL_TEXTURE_2D, this.glassSrcTex);
         GL45C.glCopyTexSubImage2D(GL45C.GL_TEXTURE_2D, 0, 0, 0, 0, 0, w, h);
         GL45C.glDisable(GL45C.GL_DEPTH_TEST);
         GL45C.glDisable(GL45C.GL_BLEND);
         this.blurShader.bind();
         GL45C.glActiveTexture(GL45C.GL_TEXTURE0);
         GL45C.glBindVertexArray(this.fsVao);
         // 2) downsample full -> quarter (uDir 0 = the shader's own weights
         //    sum to ~1.0, a legal passthrough tap pattern)
         GL45C.glBindFramebuffer(GL45C.GL_FRAMEBUFFER, this.glassFboA);
         GL45C.glViewport(0, 0, qw, qh);
         GL45C.glBindTexture(GL45C.GL_TEXTURE_2D, this.glassSrcTex);
         this.blurShader.set("uTex", 0);
         this.blurShader.set("uDir", 0.0F, 0.0F);
         GL45C.glDrawArrays(GL45C.GL_TRIANGLE_STRIP, 0, 3);
         bf.debug.Observe.countDraw();
         // 3) two separable blur iterations at quarter res
         for (int i = 0; i < 2; i++) {
            GL45C.glBindFramebuffer(GL45C.GL_FRAMEBUFFER, this.glassFboB);
            GL45C.glBindTexture(GL45C.GL_TEXTURE_2D, this.glassTexA);
            this.blurShader.set("uDir", 1.0F / (float)qw, 0.0F);
            GL45C.glDrawArrays(GL45C.GL_TRIANGLE_STRIP, 0, 3);
            bf.debug.Observe.countDraw();
            GL45C.glBindFramebuffer(GL45C.GL_FRAMEBUFFER, this.glassFboA);
            GL45C.glBindTexture(GL45C.GL_TEXTURE_2D, this.glassTexB);
            this.blurShader.set("uDir", 0.0F, 1.0F / (float)qh);
            GL45C.glDrawArrays(GL45C.GL_TRIANGLE_STRIP, 0, 3);
            bf.debug.Observe.countDraw();
         }
         // 4) draw the blurred world back over the framebuffer (the veil tints
         //    it, the RmlUi pass paints the menu on top of the glass)
         GL45C.glBindFramebuffer(GL45C.GL_FRAMEBUFFER, 0);
         GL45C.glViewport(0, 0, w, h);
         GL45C.glBindTexture(GL45C.GL_TEXTURE_2D, this.glassTexA);
         this.blurShader.set("uDir", 0.0F, 0.0F);
         GL45C.glDrawArrays(GL45C.GL_TRIANGLE_STRIP, 0, 3);
         bf.debug.Observe.countDraw();
         GL45C.glBindVertexArray(0);
      } catch (Throwable t) {
         // a driver without the needed capability degrades to the plain
         // translucent veil - glass alpha still shows the world, never black.
         glassFailed = true;
         System.err.println("[r36] glass blur disabled (GL path failed: " + t + ")");
      }
   }

   /** the R36 glass state for probes/captures (the evidence lane). */
   public boolean glassActive() {
      return !glassFailed && Settings.get().bool("uiGlassBlur", true);
   }

   private void doBloom(int var1) {
      GL45C.glBindFramebuffer(36160, this.bloomFboA);
      GL45C.glViewport(0, 0, this.bloomW, this.bloomH);
      GL45C.glDisable(2929);
      this.brightShader.bind();
      GL45C.glActiveTexture(33984);
      GL45C.glBindTexture(3553, var1);
      this.brightShader.set("uScene", 0);
      this.brightShader.set("uThreshold", 1.6F);
      GL45C.glBindVertexArray(this.fsVao);
      GL45C.glDrawArrays(4, 0, 3);
      bf.debug.Observe.countDraw();
      this.blurShader.bind();

      for (int var2 = 0; var2 < 2; var2++) {
         GL45C.glBindFramebuffer(36160, this.bloomFboB);
         GL45C.glActiveTexture(33984);
         GL45C.glBindTexture(3553, this.bloomTexA);
         this.blurShader.set("uTex", 0);
         this.blurShader.set("uDir", 1.0F / (float)this.bloomW, 0.0F);
         GL45C.glDrawArrays(4, 0, 3);
         bf.debug.Observe.countDraw();
         GL45C.glBindFramebuffer(36160, this.bloomFboA);
         GL45C.glActiveTexture(33984);
         GL45C.glBindTexture(3553, this.bloomTexB);
         this.blurShader.set("uTex", 0);
         this.blurShader.set("uDir", 0.0F, 1.0F / (float)this.bloomH);
         GL45C.glDrawArrays(4, 0, 3);
         bf.debug.Observe.countDraw();
      }
   }

   private void drawTemplateGhost(Raycast.Hit var1) {
      TemplateManager var2 = TemplateManager.get();
      TemplateManager.Template var3 = var2.selected;
      if (var3 != null) {
         int var4 = var2.ghostRot & 3;
         int var5 = Integer.MAX_VALUE;
         int var6 = Integer.MAX_VALUE;
         int var7 = Integer.MIN_VALUE;
         int var8 = Integer.MIN_VALUE;

         for (int[] var10 : var3.cells) {
            int var11 = var10[0];
            int var12 = var10[2];

            for (int var13 = 0; var13 < var4; var13++) {
               int var15 = var3.w - 1 - var11;
               var11 = var12;
               var12 = var15;
            }

            var5 = Math.min(var5, var11);
            var7 = Math.max(var7, var11);
            var6 = Math.min(var6, var12);
            var8 = Math.max(var8, var12);
         }

         if (var5 == Integer.MAX_VALUE) {
            var5 = 0;
            var7 = Math.max(0, var3.w - 1);
            var6 = 0;
            var8 = Math.max(0, var3.d - 1);
         }

         float var30 = (float)(var1.x() + 1);
         float var31 = (float)(var1.y() + 1 + var2.ghostYOffset);
         float var32 = (float)(var1.z() + 1);
         float var33 = 0.004F;
         float var34 = var30 + (float)var5 - var33;
         float var14 = var31 - var33;
         float var35 = var32 + (float)var6 - var33;
         float var16 = var30 + (float)var7 + 1.0F + var33;
         float var17 = var14 + (float)var3.h + 1.0F + var33;
         float var18 = var32 + (float)var8 + 1.0F + var33;
         float var19 = (var34 + var16) * 0.5F;
         float var20 = (var35 + var18) * 0.5F;
         float var21 = (var4 & 1) == 0 ? (float)(var4 == 0 ? 0 : -1) : (float)(var4 == 1 ? 1 : 0);
         float var22 = (var4 & 1) == 0 ? (float)(var4 == 0 ? 1 : 0) : (float)(var4 == 1 ? 0 : -1);
         // STRATA 1.0 perf: preallocated 15-row scratch + direct buffer, refilled
         // per frame (was: new float[15][] + a direct malloc per frame).
         float[][] var23 = this.templateSegs;
         var23[0][0] = var34;
         var23[0][1] = var14;
         var23[0][2] = var35;
         var23[0][3] = var16;
         var23[0][4] = var14;
         var23[0][5] = var35;
         var23[1][0] = var16;
         var23[1][1] = var14;
         var23[1][2] = var35;
         var23[1][3] = var16;
         var23[1][4] = var14;
         var23[1][5] = var18;
         var23[2][0] = var16;
         var23[2][1] = var14;
         var23[2][2] = var18;
         var23[2][3] = var34;
         var23[2][4] = var14;
         var23[2][5] = var18;
         var23[3][0] = var34;
         var23[3][1] = var14;
         var23[3][2] = var18;
         var23[3][3] = var34;
         var23[3][4] = var14;
         var23[3][5] = var35;
         var23[4][0] = var34;
         var23[4][1] = var17;
         var23[4][2] = var35;
         var23[4][3] = var16;
         var23[4][4] = var17;
         var23[4][5] = var35;
         var23[5][0] = var16;
         var23[5][1] = var17;
         var23[5][2] = var35;
         var23[5][3] = var16;
         var23[5][4] = var17;
         var23[5][5] = var18;
         var23[6][0] = var16;
         var23[6][1] = var17;
         var23[6][2] = var18;
         var23[6][3] = var34;
         var23[6][4] = var17;
         var23[6][5] = var18;
         var23[7][0] = var34;
         var23[7][1] = var17;
         var23[7][2] = var18;
         var23[7][3] = var34;
         var23[7][4] = var17;
         var23[7][5] = var35;
         var23[8][0] = var34;
         var23[8][1] = var14;
         var23[8][2] = var35;
         var23[8][3] = var34;
         var23[8][4] = var17;
         var23[8][5] = var35;
         var23[9][0] = var16;
         var23[9][1] = var14;
         var23[9][2] = var35;
         var23[9][3] = var16;
         var23[9][4] = var17;
         var23[9][5] = var35;
         var23[10][0] = var16;
         var23[10][1] = var14;
         var23[10][2] = var18;
         var23[10][3] = var16;
         var23[10][4] = var17;
         var23[10][5] = var18;
         var23[11][0] = var34;
         var23[11][1] = var14;
         var23[11][2] = var18;
         var23[11][3] = var34;
         var23[11][4] = var17;
         var23[11][5] = var18;
         var23[12][0] = var19;
         var23[12][1] = var31 + 0.1F;
         var23[12][2] = var20;
         var23[12][3] = var19 + var21 * 1.2F;
         var23[12][4] = var31 + 0.1F;
         var23[12][5] = var20 + var22 * 1.2F;
         var23[13][0] = var19 + var21 * 1.2F;
         var23[13][1] = var31 + 0.1F;
         var23[13][2] = var20 + var22 * 1.2F;
         var23[13][3] = var19 + var21 * 0.7F - var22 * 0.35F;
         var23[13][4] = var31 + 0.45F;
         var23[13][5] = var20 + var22 * 0.7F + var21 * 0.35F;
         var23[14][0] = var19 + var21 * 1.2F;
         var23[14][1] = var31 + 0.1F;
         var23[14][2] = var20 + var22 * 1.2F;
         var23[14][3] = var19 + var21 * 0.7F - var22 * 0.35F;
         var23[14][4] = var31 - 0.25F;
         var23[14][5] = var20 + var22 * 0.7F + var21 * 0.35F;
         FloatBuffer var24 = this.templateBuf;
         var24.clear();

         for (int var25 = 0; var25 < var23.length; var25++) {
            float var26 = var25 < 12 ? 0.36F : 1.0F;
            float var27 = var25 < 12 ? 0.78F : 0.72F;
            float var28 = var25 < 12 ? 0.9F : 0.29F;
            float[] var29 = var23[var25];
            var24.put(var29[0]).put(var29[1]).put(var29[2]).put(0.0F).put(0.0F).put(0.0F).put(1.0F);
            var24.put(var29[3]).put(var29[4]).put(var29[5]).put(var26).put(var27).put(var28).put(1.0F);
         }

         var24.flip();
         this.lineShader.bind();
         this.lineShader.set("uVP", this.lastVp());
         int var36 = this.selVao();
         int var37 = this.selVbo();
         GL45C.glBindVertexArray(var36);
         GL45C.glBindBuffer(34962, var37);
         GL45C.glBufferData(34962, var24, 35040);
         GL45C.glEnable(3042);
         GL45C.glBlendFunc(770, 771);
         GL45C.glLineWidth(1.0F);
         GL45C.glDrawArrays(1, 0, var23.length * 2);
         bf.debug.Observe.countDraw();
         GL45C.glDisable(3042);
         GL45C.glBindBuffer(34962, 0);
         GL45C.glBindVertexArray(0);
      }
   }

   private void drawBossCompassArrow(
      Player var1, List<Mob> var2, double var3, double var5, double var7, double var9, double var11, double var13, double var15, double var17, double var19
   ) {
      this.bossArrowSegs = 0;
      if (var1 != null && var2 != null) {
         Mob var21 = null;
         double var22 = Double.MAX_VALUE;

         for (Mob var25 : var2) {
            if (var25 != null && !var25.dead && var25.boss) {
               double var26 = var25.x - var1.x;
               double var28 = var25.y - var1.y;
               double var30 = var25.z - var1.z;
               double var32 = var26 * var26 + var28 * var28 + var30 * var30;
               if (var32 < var22) {
                  var22 = var32;
                  var21 = var25;
               }
            }
         }

         if (var21 != null) {
            // v5.8: was 96 * worldScale - Bramble's 9.47x scale made the boss
            // compass try to point from 900 m away. Gate on the boss's real
            // footprint now, capped at 160 m.
            double var62 = Math.sqrt(var22);
            if (!(var62 > Math.min(160.0, 96.0 + 6.0 * (var21.aabb().y2 - var21.aabb().y1)))) {
               double var63 = var3 + var9 * 2.4;
               double var64 = var5 + var11 * 2.4 - 0.55;
               double var65 = var7 + var13 * 2.4;
               double var66 = var21.x - var63;
               double var34 = var21.y + 1.6 - var64;
               double var36 = var21.z - var65;
               double var38 = Math.sqrt(var66 * var66 + var34 * var34 + var36 * var36);
               if (!(var38 < 1.0E-4)) {
                  var66 /= var38;
                  var34 /= var38;
                  var36 /= var38;
                  double var40 = -var36;
                  double var42 = 0.0;
                  double var44 = var66;
                  double var46 = Math.sqrt(var40 * var40 + var42 * var42 + var66 * var66);
                  if (var46 < 1.0E-6) {
                     var40 = 1.0;
                     var44 = 0.0;
                     var46 = 1.0;
                  }

                  var40 /= var46;
                  var44 /= var46;
                  double var48 = var42 * var36 - var44 * var34;
                  double var50 = var44 * var66 - var40 * var36;
                  double var52 = var40 * var34 - var42 * var66;
                  float var54 = 0.9F;
                  float var55 = 0.34F;
                  // STRATA 1.0 perf: preallocated 3-row scratch + direct buffer,
                  // refilled per frame (was: new float[3][] + a malloc per frame).
                  float[][] var56 = this.bossArrowLines;
                  var56[0][0] = (float)var63;
                  var56[0][1] = (float)var64;
                  var56[0][2] = (float)var65;
                  var56[0][3] = (float)(var63 + var66 * (double)var54);
                  var56[0][4] = (float)(var64 + var34 * (double)var54);
                  var56[0][5] = (float)(var65 + var36 * (double)var54);
                  var56[1][0] = (float)(var63 + var66 * (double)var54);
                  var56[1][1] = (float)(var64 + var34 * (double)var54);
                  var56[1][2] = (float)(var65 + var36 * (double)var54);
                  var56[1][3] = (float)(var63 + var66 * (double)(var54 - var55) + var40 * (double)var55 * 0.5);
                  var56[1][4] = (float)(var64 + var34 * (double)(var54 - var55) + var50 * (double)var55 * 0.5);
                  var56[1][5] = (float)(var65 + var36 * (double)(var54 - var55) + var52 * (double)var55 * 0.5);
                  var56[2][0] = (float)(var63 + var66 * (double)var54);
                  var56[2][1] = (float)(var64 + var34 * (double)var54);
                  var56[2][2] = (float)(var65 + var36 * (double)var54);
                  var56[2][3] = (float)(var63 + var66 * (double)(var54 - var55) - var40 * (double)var55 * 0.5);
                  var56[2][4] = (float)(var64 + var34 * (double)(var54 - var55) - var50 * (double)var55 * 0.5);
                  var56[2][5] = (float)(var65 + var36 * (double)(var54 - var55) - var52 * (double)var55 * 0.5);
                  FloatBuffer var57 = this.bossArrowBuf;
                  var57.clear();

                  for (float[] var61 : var56) {
                     var57.put(var61[0]).put(var61[1]).put(var61[2]).put(1.0F).put(0.72F).put(0.29F).put(0.95F);
                     var57.put(var61[3]).put(var61[4]).put(var61[5]).put(1.0F).put(0.85F).put(0.4F).put(0.95F);
                  }

                  var57.flip();
                  this.lineShader.bind();
                  this.lineShader.set("uVP", this.vp);
                  int var72 = this.selVao();
                  int var73 = this.selVbo();
                  GL45C.glBindVertexArray(var72);
                  GL45C.glBindBuffer(34962, var73);
                  GL45C.glBufferData(34962, var57, 35040);
                  GL45C.glEnable(3042);
                  GL45C.glBlendFunc(770, 771);
                  GL45C.glDepthMask(false);
                  GL45C.glDrawArrays(1, 0, var56.length * 2);
                  bf.debug.Observe.countDraw();
                  GL45C.glDepthMask(true);
                  GL45C.glDisable(3042);
                  GL45C.glBindBuffer(34962, 0);
                  GL45C.glBindVertexArray(0);
                  this.bossArrowSegs = var56.length;
               }
            }
         }
      }
   }

   /** R20.2 Nature Showcase wireframes: mode 2 draws each titan's collider
    * bounds (12 edges/box), mode 3 draws the FX cull-radius ground rings
    * (32 segments each) through the same line path the selection box uses. */
   private final FloatBuffer showcaseLineBuf = ByteBuffer.allocateDirect(8192 * 7 * 4).order(ByteOrder.nativeOrder()).asFloatBuffer();

   private void drawNatureShowcaseLines(Matrix4f var1) {
      int r20mode = bf.debug.NatureShowcase.mode();
      List<float[]> shapes = r20mode == 2
         ? bf.debug.NatureShowcase.colliderBoxes()
         : (r20mode == 3 ? bf.debug.NatureShowcase.cullRings() : List.of());
      if (shapes.isEmpty()) {
         return;
      }
      FloatBuffer buf = this.showcaseLineBuf;
      buf.clear();
      float[] col = r20mode == 2 ? new float[]{0.95F, 0.75F, 0.25F, 0.9F} : new float[]{0.3F, 0.85F, 0.55F, 0.9F};
      for (float[] s : shapes) {
         if (s.length == 6) {
            // collider box edges
            float x0 = s[0], y0 = s[1], z0 = s[2], x1 = s[3], y1 = s[4], z1 = s[5];
            float[][] corners = {
               {x0, y0, z0}, {x1, y0, z0}, {x1, y0, z1}, {x0, y0, z1},
               {x0, y1, z0}, {x1, y1, z0}, {x1, y1, z1}, {x0, y1, z1}};
            int[][] edges = {{0, 1}, {1, 2}, {2, 3}, {3, 0}, {4, 5}, {5, 6}, {6, 7}, {7, 4}, {0, 4}, {1, 5}, {2, 6}, {3, 7}};
            for (int[] e : edges) {
               putLine(buf, corners[e[0]], corners[e[1]], col);
            }
         } else if (s.length == 4) {
            // cull radius: a shallow WIRE BOX (the flat ring projects nearly
            // edge-on at grazing camera angles and reads invisible - the box
            // form keeps the radius legible from any angle)
            float cx = s[0], cy = s[1], cz = s[2], rr = s[3];
            float[] cb = {cx - rr, cy, cz - rr, cx + rr, cy + 2.0F, cz + rr};
            float[][] corners2 = {
               {cb[0], cb[1], cb[2]}, {cb[3], cb[1], cb[2]}, {cb[3], cb[1], cb[5]}, {cb[0], cb[1], cb[5]},
               {cb[0], cb[4], cb[2]}, {cb[3], cb[4], cb[2]}, {cb[3], cb[4], cb[5]}, {cb[0], cb[4], cb[5]}};
            int[][] edges2 = {{0, 1}, {1, 2}, {2, 3}, {3, 0}, {4, 5}, {5, 6}, {6, 7}, {7, 4}, {0, 4}, {1, 5}, {2, 6}, {3, 7}};
            for (int[] e : edges2) {
               putLine(buf, corners2[e[0]], corners2[e[1]], col);
            }
         }
         if (buf.remaining() < 7 * 2 * 64) {
            break; // hard vertex budget - never overflow the buffer
         }
      }
      int verts = buf.position() / 7;
      if (verts == 0) {
         return;
      }
      buf.flip();
      this.lineShader.bind();
      this.lineShader.set("uVP", var1);
      int vao = this.selVao();
      int vbo = this.selVbo();
      GL45C.glBindVertexArray(vao);
      GL45C.glBindBuffer(34962, vbo);
      GL45C.glBufferData(34962, buf, 35040);
      GL45C.glEnable(3042);
      GL45C.glBlendFunc(770, 771);
      GL45C.glLineWidth(2.0F);
      GL45C.glDrawArrays(1, 0, verts);
      bf.debug.Observe.countDraw();
      GL45C.glDisable(3042);
      GL45C.glBindBuffer(34962, 0);
      GL45C.glBindVertexArray(0);
   }

   private void putLine(FloatBuffer buf, float[] a, float[] b, float[] col) {
      buf.put(a[0]).put(a[1]).put(a[2]).put(col[0]).put(col[1]).put(col[2]).put(col[3]);
      buf.put(b[0]).put(b[1]).put(b[2]).put(col[0]).put(col[1]).put(col[2]).put(col[3]);
   }

   private void drawSelection(Raycast.Hit var1) {
      float var2 = 0.003F;
      float var3 = (float)var1.x() - var2;
      float var4 = (float)var1.y() - var2;
      float var5 = (float)var1.z() - var2;
      float var6 = (float)(var1.x() + 1) + var2;
      float var7 = (float)(var1.y() + 1) + var2;
      float var8 = (float)(var1.z() + 1) + var2;
      // STRATA 1.0 perf: preallocated 12-row scratch + direct buffer, refilled
      // per frame (was: new float[12][] + a 672-byte direct malloc per frame).
      float[][] var9 = this.selectionEdges;
      var9[0][0] = var3;
      var9[0][1] = var4;
      var9[0][2] = var5;
      var9[0][3] = var6;
      var9[0][4] = var4;
      var9[0][5] = var5;
      var9[1][0] = var6;
      var9[1][1] = var4;
      var9[1][2] = var5;
      var9[1][3] = var6;
      var9[1][4] = var4;
      var9[1][5] = var8;
      var9[2][0] = var6;
      var9[2][1] = var4;
      var9[2][2] = var8;
      var9[2][3] = var3;
      var9[2][4] = var4;
      var9[2][5] = var8;
      var9[3][0] = var3;
      var9[3][1] = var4;
      var9[3][2] = var8;
      var9[3][3] = var3;
      var9[3][4] = var4;
      var9[3][5] = var5;
      var9[4][0] = var3;
      var9[4][1] = var7;
      var9[4][2] = var5;
      var9[4][3] = var6;
      var9[4][4] = var7;
      var9[4][5] = var5;
      var9[5][0] = var6;
      var9[5][1] = var7;
      var9[5][2] = var5;
      var9[5][3] = var6;
      var9[5][4] = var7;
      var9[5][5] = var8;
      var9[6][0] = var6;
      var9[6][1] = var7;
      var9[6][2] = var8;
      var9[6][3] = var3;
      var9[6][4] = var7;
      var9[6][5] = var8;
      var9[7][0] = var3;
      var9[7][1] = var7;
      var9[7][2] = var8;
      var9[7][3] = var3;
      var9[7][4] = var7;
      var9[7][5] = var5;
      var9[8][0] = var3;
      var9[8][1] = var4;
      var9[8][2] = var5;
      var9[8][3] = var3;
      var9[8][4] = var7;
      var9[8][5] = var5;
      var9[9][0] = var6;
      var9[9][1] = var4;
      var9[9][2] = var5;
      var9[9][3] = var6;
      var9[9][4] = var7;
      var9[9][5] = var5;
      var9[10][0] = var6;
      var9[10][1] = var4;
      var9[10][2] = var8;
      var9[10][3] = var6;
      var9[10][4] = var7;
      var9[10][5] = var8;
      var9[11][0] = var3;
      var9[11][1] = var4;
      var9[11][2] = var8;
      var9[11][3] = var3;
      var9[11][4] = var7;
      var9[11][5] = var5;
      FloatBuffer var10 = this.selectionBuf;
      var10.clear();

      for (float[] var14 : var9) {
         var10.put(var14[0]).put(var14[1]).put(var14[2]).put(0.05F).put(0.07F).put(0.11F).put(0.62F);
         var10.put(var14[3]).put(var14[4]).put(var14[5]).put(0.05F).put(0.07F).put(0.11F).put(0.62F);
      }

      var10.flip();
      this.lineShader.bind();
      this.lineShader.set("uVP", this.vp);
      int var15 = this.selVao();
      int var16 = this.selVbo();
      GL45C.glBindVertexArray(var15);
      GL45C.glBindBuffer(34962, var16);
      GL45C.glBufferData(34962, var10, 35040);
      GL45C.glEnable(3042);
      GL45C.glBlendFunc(770, 771);
      GL45C.glDrawArrays(1, 0, var9.length * 2);
      bf.debug.Observe.countDraw();
      GL45C.glDisable(3042);
      GL45C.glBindBuffer(34962, 0);
      GL45C.glBindVertexArray(0);
   }

   private void drawBreakOverlay(Player var1) {
      if (var1.breaking && !(var1.breakProgress <= 0.0)) {
         int var2 = (int)Math.clamp(var1.breakProgress * 10.0, 0.0, 9.0);
         if (this.crackVao[var2] != 0) {
            this.chunkShader.set("uOffset", var1.breakX, var1.breakY, var1.breakZ);
            // R28 (texture-glitch RC#6): the crack overlay must not POM-shift
            // its UVs against the block it reads - the crack lines were
            // shimmering off the wobbling face while mining.
            this.chunkShader.set("uPom", 0.0F);
            GL45C.glDisable(2884);
            GL45C.glEnable(3042);
            GL45C.glBlendFunc(770, 771);
            GL45C.glDepthMask(false);
            GL45C.glBindVertexArray(this.crackVao[var2]);
            GL45C.glBindBuffer(34963, this.crackIbo[var2]);
            GL45C.glDrawElements(4, this.crackIndexCount, 5125, 0L);
            bf.debug.Observe.countDraw();
            GL45C.glBindVertexArray(0);
            GL45C.glDepthMask(true);
            GL45C.glDisable(3042);
            if (this.cullEnabled) {
               GL45C.glEnable(2884);
            }

            this.chunkShader.set("uOffset", 0.0F, 0.0F, 0.0F);
         }
      }
   }

   private int selVao() {
      if (this.selVao == 0) {
         this.selVao = GL45C.glGenVertexArrays();
         this.vaoCountLive++;
         this.selVbo = GL45C.glGenBuffers();
         this.vboCountLive++;
         GL45C.glBindVertexArray(this.selVao);
         GL45C.glBindBuffer(34962, this.selVbo);
         VertexFormat.applyLineLayout();
         GL45C.glBindBuffer(34962, 0);
         GL45C.glBindVertexArray(0);
      }

      return this.selVao;
   }

   private int selVbo() {
      this.selVao();
      return this.selVbo;
   }

   // R39 RESIZE COALESCE: a window drag fires framebuffer-size events
   // faster than the frame loop; the old path rebuilt all 20 render targets
   // once per drag frame (mutable glTexImage2D realloc; measured 421 ms in
   // renderSubmit, latest_perf.log). A new size must survive TWO consecutive
   // frames before the rebuild runs - except the forced path (fboW == 0 from
   // boot or requestResize()) which stays immediate.
   private int resizePendingW = -1;
   private int resizePendingH = -1;
   private int resizePendingSeen = 0;

   private void resize(int var1, int var2) {
      trace("R0-enter");
      if (var1 != this.fboW || var2 != this.fboH) {
         if (this.fboW != 0) {
            // a live-size change: only rebuild once the size settled
            if (var1 != this.resizePendingW || var2 != this.resizePendingH) {
               this.resizePendingW = var1;
               this.resizePendingH = var2;
               this.resizePendingSeen = 1;
               return; // first sighting - wait for the drag to settle one frame
            }

            if (++this.resizePendingSeen < 2) {
               return; // still settling
            }
         }

         this.resizePendingSeen = 0;
         this.fboW = var1;
         this.fboH = var2;
         this.taaHistoryValid = false;
         this.lastRtFrame = -100; // R39: never early-out onto the cleared RT history after a rebuild
         int var3 = this.effectiveScale();
         this.sceneW = Math.max(1, Math.round((float)(var1 * var3) / 100.0F));
         this.sceneH = Math.max(1, Math.round((float)(var2 * var3) / 100.0F));
         // R28 W1: boot/apply resolution truth, change-gated (never per-frame).
         if (this.sceneW != this.lastLoggedSceneW || this.sceneH != this.lastLoggedSceneH
            || this.fboW != this.lastLoggedFboW || this.fboH != this.lastLoggedFboH) {
            this.lastLoggedSceneW = this.sceneW;
            this.lastLoggedSceneH = this.sceneH;
            this.lastLoggedFboW = this.fboW;
            this.lastLoggedFboH = this.fboH;
            System.out.println("[gfx] internal render " + this.sceneW + "x" + this.sceneH
               + " (scale " + var3 + "%) -> window " + this.fboW + "x" + this.fboH
               + (this.sceneW < this.fboW ? " [FSR1 EASU+RCAS upscale]" : " [native 1:1]"));
         }
         int var4 = this.softwareGL ? 4 : 2;
         this.rtW = Math.max(1, this.sceneW / var4);
         this.rtH = Math.max(1, this.sceneH / var4);
         this.bloomW = Math.max(1, this.sceneW / 2);
         this.bloomH = Math.max(1, this.sceneH / 2);
         int var5 = this.softwareGL ? 4 : 2;
         this.gtaoW = Math.max(1, this.sceneW / var5);
         this.gtaoH = Math.max(1, this.sceneH / var5);
         if (this.sceneFbo == 0) {
            this.sceneFbo = GL45C.glGenFramebuffers();
            this.gbufferFbo = GL45C.glGenFramebuffers();
            this.prevDepthFbo = GL45C.glGenFramebuffers();
            this.rtFboA = GL45C.glGenFramebuffers();
            this.rtFboB = GL45C.glGenFramebuffers();
            this.bloomFboA = GL45C.glGenFramebuffers();
            this.bloomFboB = GL45C.glGenFramebuffers();
            this.copyFbo = GL45C.glGenFramebuffers();
            this.upFbo = GL45C.glGenFramebuffers();
            this.sharpFbo = GL45C.glGenFramebuffers();
            this.taaFbo[0] = GL45C.glGenFramebuffers();
            this.taaFbo[1] = GL45C.glGenFramebuffers();
            this.taaDepthFbo = GL45C.glGenFramebuffers();
         }

         for (int var9 : new int[]{
            this.sceneColor,
            this.sceneDepth,
            this.sceneNormal,
            this.prevDepthTex,
            this.copyColor,
            this.copyDepth,
            this.rtTexA,
            this.rtTexB,
            this.denoiseTexA,
            this.denoiseTexB,
            this.bloomTexA,
            this.bloomTexB,
            this.upColor,
            this.sharpColor,
            this.taaColor[0],
            this.taaColor[1],
            this.taaDepthTex,
            this.aoRawTex,
            this.aoTempTex,
            this.aoBlurTex
         }) {
            if (var9 != 0) {
               GL45C.glDeleteTextures(var9);
               this.texCountLive--;
            }
         }

         this.sceneColor = this.newTex(this.sceneW, this.sceneH, 34842, 6408, 5131, 9729);
         this.sceneDepth = this.newTexDepth(this.sceneW, this.sceneH);
         this.sceneNormal = this.newTex(this.sceneW, this.sceneH, 34843, 6407, 5131, 9728);
         this.prevDepthTex = this.newTexDepth(this.sceneW, this.sceneH);
         this.copyColor = this.newTex(this.sceneW, this.sceneH, 34842, 6408, 5131, 9729);
         this.copyDepth = this.newTexDepth(this.sceneW, this.sceneH);
         this.rtTexA = this.newTex(this.rtW, this.rtH, 34842, 6408, 5131, 9729);
         this.rtTexB = this.newTex(this.rtW, this.rtH, 34842, 6408, 5131, 9729);
         this.denoiseTexA = this.newTex(this.rtW, this.rtH, 34842, 6408, 5131, 9729);
         this.denoiseTexB = this.newTex(this.rtW, this.rtH, 34842, 6408, 5131, 9729);
         this.bloomTexA = this.newTex(this.bloomW, this.bloomH, 34842, 6408, 5131, 9729);
         this.bloomTexB = this.newTex(this.bloomW, this.bloomH, 34842, 6408, 5131, 9729);
         this.upColor = this.newTex(this.fboW, this.fboH, 34842, 6408, 5131, 9729);
         this.sharpColor = this.newTex(this.fboW, this.fboH, 34842, 6408, 5131, 9729);
         this.taaColor[0] = this.newTex(this.sceneW, this.sceneH, 34842, 6408, 5131, 9728);
         this.taaColor[1] = this.newTex(this.sceneW, this.sceneH, 34842, 6408, 5131, 9728);
         this.taaDepthTex = this.newTexDepth(this.sceneW, this.sceneH);
         this.aoRawTex = this.newTex(this.gtaoW, this.gtaoH, 33321, 6403, 5121, 9729);
         this.aoTempTex = this.newTex(this.gtaoW, this.gtaoH, 33321, 6403, 5121, 9729);
         this.aoBlurTex = this.newTex(this.gtaoW, this.gtaoH, 33321, 6403, 5121, 9729);
         trace("R1-tex-created");
         this.probe("R1a-tex");
         this.clearR8ToOne(this.aoBlurTex);
         this.probe("R1b-clear");
         trace("R2-clear-done");
         GL45C.glBindFramebuffer(36160, this.sceneFbo);
         GL45C.glFramebufferTexture2D(36160, 36064, 3553, this.sceneColor, 0);
         GL45C.glFramebufferTexture2D(36160, 36096, 3553, this.sceneDepth, 0);
         GL45C.glBindFramebuffer(36160, this.gbufferFbo);
         GL45C.glFramebufferTexture2D(36160, 36064, 3553, this.sceneNormal, 0);
         GL45C.glFramebufferTexture2D(36160, 36096, 3553, this.sceneDepth, 0);
         GL45C.glBindFramebuffer(36160, this.prevDepthFbo);
         GL45C.glFramebufferTexture2D(36160, 36096, 3553, this.prevDepthTex, 0);
         GL45C.glBindFramebuffer(36160, this.taaDepthFbo);
         GL45C.glFramebufferTexture2D(36160, 36096, 3553, this.taaDepthTex, 0);
         GL45C.glBindFramebuffer(36160, this.copyFbo);
         GL45C.glFramebufferTexture2D(36160, 36064, 3553, this.copyColor, 0);
         GL45C.glFramebufferTexture2D(36160, 36096, 3553, this.copyDepth, 0);
         GL45C.glBindFramebuffer(36160, this.rtFboA);
         GL45C.glFramebufferTexture2D(36160, 36064, 3553, this.rtTexA, 0);
         GL45C.glBindFramebuffer(36160, this.rtFboB);
         GL45C.glFramebufferTexture2D(36160, 36064, 3553, this.rtTexB, 0);
         GL45C.glBindFramebuffer(36160, this.bloomFboA);
         GL45C.glFramebufferTexture2D(36160, 36064, 3553, this.bloomTexA, 0);
         GL45C.glBindFramebuffer(36160, this.bloomFboB);
         GL45C.glFramebufferTexture2D(36160, 36064, 3553, this.bloomTexB, 0);
         GL45C.glBindFramebuffer(36160, this.upFbo);
         GL45C.glFramebufferTexture2D(36160, 36064, 3553, this.upColor, 0);
         GL45C.glBindFramebuffer(36160, this.sharpFbo);
         GL45C.glFramebufferTexture2D(36160, 36064, 3553, this.sharpColor, 0);
         GL45C.glBindFramebuffer(36160, this.taaFbo[0]);
         GL45C.glFramebufferTexture2D(36160, 36064, 3553, this.taaColor[0], 0);
         GL45C.glBindFramebuffer(36160, this.taaFbo[1]);
         GL45C.glFramebufferTexture2D(36160, 36064, 3553, this.taaColor[1], 0);

         for (int var13 : new int[]{this.rtFboA, this.rtFboB, this.taaFbo[0], this.taaFbo[1]}) {
            GL45C.glBindFramebuffer(36160, var13);
            GL45C.glClearColor(0.0F, 0.0F, 0.0F, 0.0F);
            GL45C.glClear(16384);
         }

         GL45C.glBindFramebuffer(36160, this.prevDepthFbo);
         GL45C.glClear(256);
         GL45C.glBindFramebuffer(36160, 0);
         this.probe("R2b-fbos");
         trace("R3-fbos-attached");
         this.postVao = this.fsVao;
      }
   }

   private void clearR8ToOne(int var1) {
      ByteBuffer var2 = ByteBuffer.allocateDirect(1).order(ByteOrder.nativeOrder());
      var2.put((byte)-1).flip();
      GL45C.glClearTexImage(var1, 0, 6403, 5121, var2);
   }

   private int newTex(int var1, int var2, int var3, int var4, int var5, int var6) {
      int var7 = GL45C.glGenTextures();
      this.texCountLive++;
      GL45C.glBindTexture(3553, var7);
      // R39 PERF: immutable storage allocation (GL4.5 core; the shadow array
      // already uses this). Skips the driver's mutable-format renegotiation
      // that made glTexImage2D(null) the 421 ms resize stall on Mesa/Arc.
      // var3 is already the internal format (34842/34843/33321); var4/var5
      // (format/type) are unused by the storage path and kept for signature
      // compatibility.
      GL45C.glTexStorage2D(3553, 1, var3, var1, var2);
      GL45C.glTexParameteri(3553, 10241, var6);
      GL45C.glTexParameteri(3553, 10240, var6);
      GL45C.glTexParameteri(3553, 10242, 33071);
      GL45C.glTexParameteri(3553, 10243, 33071);
      return var7;
   }

   private int newTexDepth(int var1, int var2) {
      int var3 = GL45C.glGenTextures();
      this.texCountLive++;
      GL45C.glBindTexture(3553, var3);
      // R39 PERF: immutable storage for the depth targets too (same stall).
      GL45C.glTexStorage2D(3553, 1, 33190, var1, var2);
      GL45C.glTexParameteri(3553, 10241, 9728);
      GL45C.glTexParameteri(3553, 10240, 9728);
      GL45C.glTexParameteri(3553, 10242, 33071);
      GL45C.glTexParameteri(3553, 10243, 33071);
      return var3;
   }

   public int sceneWidth() {
      return this.fboW;
   }

   public int sceneHeight() {
      return this.fboH;
   }

   public int sceneColorTex() {
      return this.sceneColor;
   }

   public int chunksDrawn() {
      return this.drawChunkCount;
   }

   public float gpuSkyMs() {
      return (float)this.profSky / 1000000.0F;
   }

   public Matrix4f lastVp() {
      return this.vp;
   }

   public void dumpScene(String var1) {
      GL45C.glBindFramebuffer(36160, this.sceneFbo);
      ByteBuffer var2 = ByteBuffer.allocateDirect(this.sceneW * this.sceneH * 4).order(ByteOrder.nativeOrder());
      GL45C.glReadPixels(0, 0, this.sceneW, this.sceneH, 6408, 5121, var2);
      GL45C.glBindFramebuffer(36160, 0);

      try {
         BufferedImage var3 = new BufferedImage(this.sceneW, this.sceneH, 1);

         for (int var4 = 0; var4 < this.sceneH; var4++) {
            for (int var5 = 0; var5 < this.sceneW; var5++) {
               int var6 = ((this.sceneH - 1 - var4) * this.sceneW + var5) * 4;
               int var7 = var2.get(var6) & 255;
               int var8 = var2.get(var6 + 1) & 255;
               int var9 = var2.get(var6 + 2) & 255;
               var3.setRGB(var5, var4, var7 << 16 | var8 << 8 | var9);
            }
         }

         ImageIO.write(var3, "png", new File(var1));
      } catch (Exception var10) {
         System.err.println("dumpScene failed: " + var10);
      }
   }

   public void shutdown() {
      for (Mesh var2 : this.meshes.values()) {
         this.deleteMeshParts(var2);
      }

      this.meshes.clear();
      this.ubo.shutdown();
      // R39 TEARDOWN: the remaining GL objects (GI volumes, post targets, FBOs,
      // shadow array, SSBOs, queries) freed WHILE THE CONTEXT IS CURRENT so
      // nothing is left for exit-time driver teardown to walk while
      // libstrata_rml.so is still live (the exit SIGSEGV family in the R39
      // evidence). Also unmaps the persistent expoMap buffer.
      try {
         if (this.expoMap != null) {
            GL45C.glBindBuffer(37074, this.expoSSBO);
            GL45C.glUnmapBuffer(37074);
            this.expoMap = null;
         }

         int[] r39Tex = {
            this.voxTex, this.litTex, this.colTex, this.wetTex,
            this.sceneColor, this.sceneDepth, this.sceneNormal, this.prevDepthTex,
            this.copyColor, this.copyDepth, this.rtTexA, this.rtTexB,
            this.denoiseTexA, this.denoiseTexB, this.bloomTexA, this.bloomTexB,
            this.upColor, this.sharpColor, this.taaColor[0], this.taaColor[1],
            this.taaDepthTex, this.aoRawTex, this.aoTempTex, this.aoBlurTex,
            this.shadowTexArray, this.blackTex, this.whiteTex, this.exposureTex
         };

         for (int r39T : r39Tex) {
            if (r39T != 0) {
               GL45C.glDeleteTextures(r39T);
               this.texCountLive--;
            }
         }

         int[] r39Fbo = {
            this.sceneFbo, this.gbufferFbo, this.prevDepthFbo, this.rtFboA, this.rtFboB,
            this.bloomFboA, this.bloomFboB, this.copyFbo, this.upFbo, this.sharpFbo,
            this.taaFbo[0], this.taaFbo[1], this.taaDepthFbo, this.shadowFbo
         };

         for (int r39F : r39Fbo) {
            if (r39F != 0) {
               GL45C.glDeleteFramebuffers(r39F);
            }
         }

         if (this.expoSSBO != 0) {
            GL45C.glDeleteBuffers(this.expoSSBO);
            this.expoSSBO = 0;
         }

         if (this.histSSBO != 0) {
            GL45C.glDeleteBuffers(this.histSSBO);
            this.histSSBO = 0;
         }

         if (this.gpuQueries != null) {
            for (int r39Q : this.gpuQueries) {
               if (r39Q != 0) {
                  GL45C.glDeleteQueries(r39Q);
               }
            }

            this.gpuQueries = null;
         }
      } catch (Throwable r39Teardown) {
         System.err.println("[renderer] shutdown GL free failed: " + r39Teardown);
      }
   }

   private static final class MachineAnim {
      float clipTime;
      final Map<String, float[]> pose = new HashMap<>();
      /** STRATA 1.0 perf: cached rotor/axle wheel pose - re-put into the pose
       * map each frame after pose.clear() instead of allocating float[6]s. */
      final float[] wheelPose = new float[6];
      /** R39 PERF: cached block id + delivered power - collectDynamicLights was
       * a per-machine getBlock+powerAt every frame (two chunkAt ThreadLocal
       * lookups each; the 150 ms renderSubmit hitch in latest_perf.log).
       * blockId < 0 = never cached. */
      int blockId = -1;
      float power = -1.0F;
      long cacheFrame = Long.MIN_VALUE;
   }

   private static final class Mesh {
      int vaoO;
      int vboO;
      int iboO;
      int countO;
      int vaoC;
      int vboC;
      int iboC;
      int countC;
      int vaoT;
      int vboT;
      int iboT;
      int countT;
      int vaoL;
      int vboL;
      int iboL;
      int countL;
      /** ENG-T1 (KIT OPTION A): this chunk's STATIC kit geometry (canopy
       * plates, flora carriers/meshes, props - everything the old per-frame
       * appendKit silently dropped at 98%), baked ONCE at chunk-mesh rebuild
       * into its own persistent VBO in the SAME 13-float accum vertex format
       * the machine accumulate uses, drawn with the same chunk shader and
       * frustum/distance-culled exactly like chunk geometry (the visibleList
       * walk). kitVerts == 0 means nothing was baked for this chunk.
       * deleteMeshParts frees these with the rest of the mesh parts. */
      int kitVao;
      int kitVbo;
      int kitVerts;
      /** ENG-T1: number of kit CELLS baked into kitVao (observe counts draw
       * cells, matching the dynamic lane's kitDynamicsDrawn unit). */
      int kitCells;
      /** ENG-T4: baked cells carrying the sway marker (flora + tree-provenance
       * canopy) - observe evidence for the wind lane. */
      int kitSwayCells;
      float minY = 0.0F;
      float maxY = 255.0F;
      float minX;
      float maxX;
      float minZ;
      float maxZ;
      double sortDist;
      /** STRATA 1.0 perf: chunk backref + triCount mirror, set at upload - the
       * visible pass walks the mesh map directly (no boxed Long lookups). */
      Chunk chunk;
      int triCount;
   }

   public static final class Rtx {
      public boolean shadows = true;
      public int gi = 0;
      public boolean ssr = true;
      public boolean bloom = true;
      public boolean bloomHigh = false; // v5.6.1: bloom LOW/HIGH level
      public boolean fog = true;
      public boolean vignette = true;
      public boolean denoise = true;
      public boolean sharpen = true;
      public boolean taa = true;
      public boolean eyeAdapt = true;
      public boolean gtao = true;
      public float exposure = 1.0F;
      public int fov = 85;
      public float sensMult = 1.0F;
      public int renderScale = 100;
      public boolean darkOut = false;
      // STRATA-1.0.1: user-facing per-effect intensity knobs (settings rows
      // bloomIntensity / sharpenStrength, 0..2 float; 1.0 = engine default).
      public float bloomIntensity = 1.0F;
      public float sharpenStrength = 1.0F;
   }
}
