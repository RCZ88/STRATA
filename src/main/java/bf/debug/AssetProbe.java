package bf.debug;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import java.lang.reflect.Method;
import java.nio.ByteBuffer;
import java.nio.FloatBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * W2 (A5/T1) - THE ASSET PROBE. "Nothing game-side is provable without it."
 *
 * The DesignBridge tool side proved it can EXPORT (05: 33/33). This probe is
 * the game-side IMPORT proof: for every asset it reports FOUR levels,
 * SEPARATELY, each measured against the live engine - not the tool bundle:
 *
 *   L1 LOAD     the file parses and the schema is valid (DesignBridge parse,
 *               StructureLoader parse, atlas bake)
 *   L2 RESOLVE  the RUNTIME consumer returns non-null (kitModelKey species
 *               resolution / BLOCKMODEL_KEYS / BlockRegistry def / rig socket
 *               resolve / baked material layer index)
 *   L3 SUBMIT   geometry actually reaches a draw: the asset is STAGED INTO
 *               THE LIVE WORLD (world.setBlock / landmarks.spawnAt) and the
 *               machine+kit accumulate the drawAccum path uploads is measured
 *               frame-to-frame (Renderer.machineVerts delta, Observe.countDraw
 *               live in the same frames)
 *   L4 ANIMATE  pose/vertex changes when a driver is active (clip evaluation
 *               between two times through the SAME evalClip the render lane
 *               calls)
 *
 * VERDICT (one per asset):
 *   APPLIED                all applicable levels pass
 *   MISSING                the file/asset does not exist or fails to parse
 *   LOADED_ONLY            parses, but no runtime consumer resolves it
 *                          (the orphaned-texture class)
 *   UNRESOLVED             resolves to nothing at the consumer level
 *   RESOLVED_NOT_DRAWN      resolves, stages, and NO geometry reaches the
 *                          accum - the EXACT failure class that produced the
 *                          invisible-plant band 48..63. Must never be silent
 *                          again: this probe is the alarm.
 *   DRAWN_NOT_ANIMATED     geometry draws but a driver exists and the pose
 *                          never moves
 *
 * RUNNER (Main wires the args; the probe drives at the observe boundary):
 *   java -cp build/classes:src/main/resources:lib/* bf.Main \
 *        --asset-probe=<spec.json> --observe-out=<dir> [--rd 2]
 *
 * The capture contract: run at a SMALL radius (--rd 2). The kit accumulate
 * is 524,288 floats (40,329 verts) and a real forest load oversubscribes it
 * 57.8x (NATURE_ROOT_CAUSE) - a saturated buffer would make every staged
 * delta read 0 and lie. The report header records the saturation state so a
 * bad invocation is self-evidencing.
 *
 * Law 7: everything here runs OFF the hot path (boot + one branch per frame
 * boundary while the probe is active); the probe never exists in a normal
 * game session.
 */
public final class AssetProbe {
   private static boolean active;
   private static long seedOverride = 1337L;
   private static String probeName = "asset_probe";
   private static int settleFrames = 6;
   private static String outRoot = "observe_captures";
   private static int frameCap = 2400;

   private AssetProbe() {
   }

   // ------------------------------------------------------------------
   // the measured asset record
   // ------------------------------------------------------------------
   static final class Asset {
      String kind;      // flora_variant | block | structure | boxmodel | texture | machine_block
      String key;        // model/structure/block/texture key
      String clip;       // optional: the clip an L4 pose delta is measured on
      String socket;     // optional: the socket an L2 resolve is measured on
      int variant;       // flora_variant: the 6-bit carrier variant
      String label;
      // measured
      boolean l1Load;
      boolean l2Resolve;
      boolean l3Submit;
      boolean l4Animate;
      boolean l4Applicable;   // false = no driver is expected (static flora/blocks)
      boolean l3Applicable;   // false = L3 measured at boot (appendModel contract / shader binding)
      boolean needsStaging;   // world staging required for L3
      String resolvedKey;
      String fallbackNote;    // e.g. "generic flora_prop fallback (band 48..63)"
      int vertsDelta;
      String detail = "";
      String verdict = "UNPROBED";
      // W2: staging evidence (replacement-aware L3): the staged cell's world
      // position + the block id we expect to find there after the wait
      // window, so a 0/negative verts delta is attributed honestly - "the
      // block IS in the world but no geometry reached the draw" vs "the
      // stamp never landed".
      int stagedX = Integer.MIN_VALUE, stagedY, stagedZ;
      int stagedExpectId;
      boolean stagedOk;
   }

   private static Asset[] assets;
   private static bf.world.World world;
   private static bf.entity.Player player;
   private static bf.gfx.Renderer renderer;
   private static bf.game.GameState state;
   private static int stageIdx = -1;   // index into the staging queue
   private static List<Asset> stageQueue;
   private static int phase;           // 0 = settle, 1 = placed-wait, 2 = boot warmup
   private static int warmupFrames = 120;
   private static int phaseFrames;
   private static int baselineVerts;
   private static int baselineStable;
   private static int framesSeen;
   private static boolean finished;
   private static int lastMapSize = -1;
   private static int stableFrames;
   /** W2: the staging roster - offsets from the player, all within the
    * always-remeshing neighborhood (a cursor that walked to x=36+ staged
    * into edge chunks that never remesh inside the wait window - measured:
    * cedar + structure read 0 deltas at the edge, +36/+7,722 near spawn). */
   private static final int[][] STAGE_ROSTER = {
      {2, 2}, {4, 2}, {6, 2}, {8, 2}, {10, 2},
      {2, 5}, {4, 5}, {6, 5}, {8, 5}, {10, 5},
      {2, -3}, {4, -3}, {6, -3}, {8, -3}, {10, -3},
      {2, 8}, {4, 8}, {6, 8}, {8, 8}, {10, 8}
   };
   private static final boolean[] rosterUsed = new boolean[STAGE_ROSTER.length];
   private static Method kitModelKeyM;
   private static Method modelFloatNeedM;

   // ------------------------------------------------------------------
   // configure (Main arg parse; before the world is created)
   // ------------------------------------------------------------------
   public static void configure(String[] args) {
      for (int i = 0; i < args.length; i++) {
         if (args[i].startsWith("--asset-probe=")) {
            String specPath = args[i].substring("--asset-probe=".length());
            try {
               String txt = Files.readString(Path.of(specPath));
               JsonObject spec = new Gson().fromJson(txt, JsonObject.class);
               if (spec.has("name")) {
                  probeName = spec.get("name").getAsString();
               }
               if (spec.has("seed")) {
                  seedOverride = spec.get("seed").getAsLong();
               }
               if (spec.has("settleFrames")) {
                  settleFrames = Math.max(2, spec.get("settleFrames").getAsInt());
               }
               if (spec.has("frames")) {
                  frameCap = Math.max(60, spec.get("frames").getAsInt());
               }
               if (spec.has("warmupFrames")) {
                  warmupFrames = Math.max(0, spec.get("warmupFrames").getAsInt());
               }
               if (spec.has("assets") && spec.get("assets").isJsonArray()) {
                  List<Asset> list = new ArrayList<>();
                  for (com.google.gson.JsonElement el : spec.getAsJsonArray("assets")) {
                     JsonObject a = el.getAsJsonObject();
                     Asset as = new Asset();
                     as.kind = a.has("kind") ? a.get("kind").getAsString() : "boxmodel";
                     as.key = a.has("key") ? a.get("key").getAsString() : null;
                     as.clip = a.has("clip") ? a.get("clip").getAsString() : null;
                     as.socket = a.has("socket") ? a.get("socket").getAsString() : null;
                     as.variant = a.has("variant") ? a.get("variant").getAsInt() : -1;
                     as.label = a.has("label") ? a.get("label").getAsString() : null;
                     list.add(as);
                  }
                  assets = list.toArray(new Asset[0]);
               } else {
                  System.err.println("[asset-probe] spec '" + specPath + "' has no assets array - nothing to probe");
                  System.exit(2);
               }
            } catch (Throwable t) {
               System.err.println("[asset-probe] FAILED to load spec '" + specPath + "': " + t
                  + " - the probe will not invent a scene (fix the spec document and retry).");
               System.exit(2);
            }
            active = true;
         } else if (args[i].startsWith("--observe-out=")) {
            outRoot = args[i].substring("--observe-out=".length());
         }
      }

      if (active) {
         System.out.println("[asset-probe] spec loaded: name=" + probeName + " seed=" + seedOverride
            + " assets=" + (assets != null ? assets.length : 0));
      }
   }

   public static boolean active() {
      return active;
   }

   public static long seed() {
      return seedOverride;
   }

   // ------------------------------------------------------------------
   // boot (Main, right before the first frame)
   // ------------------------------------------------------------------
   public static void onBoot(
      bf.world.World w, bf.entity.MobManager mobs, bf.entity.Player p,
      bf.gfx.Renderer r, bf.game.GameState s
   ) {
      if (!active) {
         return;
      }
      world = w;
      player = p;
      renderer = r;
      state = s;
      Observe.ENABLED = true;
      Observe.bindState(s);
      Observe.bindPlayer(p);
      // capture hygiene: the probe mutates the world for measurement; it
      // must never write a save (SimSettings.autosaveSec is the re-arm
      // source Main reads each tick - zero BOTH), and it pins the player
      // to the canonical spawn (the same hermeticity contract as the
      // scene runner - see ObserveScene.onBoot).
      if (s != null) {
         bf.game.SimSettings.autosaveSec = 0;
         s.autosaveSec = 0;
         if (p != null) {
            p.px = p.x = s.spawnX;
            p.py = p.y = s.spawnY;
            p.pz = p.z = s.spawnZ;
            p.vx = 0.0;
            p.vy = 0.0;
            p.vz = 0.0;
         }
      }
      try {
         kitModelKeyM = bf.gfx.Renderer.class.getDeclaredMethod("kitModelKey", Integer.TYPE, Integer.TYPE);
         kitModelKeyM.setAccessible(true);
         modelFloatNeedM = bf.gfx.Renderer.class.getDeclaredMethod("modelFloatNeed", String.class);
         modelFloatNeedM.setAccessible(true);
      } catch (ReflectiveOperationException e) {
         System.err.println("[asset-probe] reflection on Renderer.kitModelKey/modelFloatNeed failed: " + e);
         System.exit(2);
      }

      // ---- boot-time levels: L1 LOAD / L2 RESOLVE / L4 ANIMATE (+ the
      // boot-measured L3s). Staged L3s run at the frame boundary; an asset
      // that fails L1 (MISSING) is never staged - staging it would only
      // measure the void.
      stageQueue = new ArrayList<>();
      for (Asset a : assets) {
         probeBootLevels(a);
         if (a.needsStaging) {
            stageQueue.add(a);
         }
      }

      // W2: the AMBIENT KIT CLEAR is deferred to the readiness gate (see
      // onBoundary phase 2) - on a FRESH world DB the chunks are still
      // generating/decorating at boot, and a clear or a staging that lands
      // in a mid-worldgen chunk gets overwritten by the decoration pass
      // (measured: 3 of 4 staged flora carriers vanished on the fresh DB).
      // The probe world stays disposable (autosave zeroed at the source).

      System.out.println("[asset-probe] booted: " + assets.length + " assets, "
         + stageQueue.size() + " staged for L3 (warmup<= " + warmupFrames + " or worldgen-ready, settle=" + settleFrames + " frames each)");
      if (!stageQueue.isEmpty()) {
         stageIdx = 0;
         phase = 2;
         phaseFrames = 0;
         lastMapSize = -1;
         stableFrames = 0;
      } else {
         finishAndExit();
      }
   }

   // ------------------------------------------------------------------
   // per-asset boot-time measurement (L1/L2/L4 + boot-L3)
   // ------------------------------------------------------------------
   private static void probeBootLevels(Asset a) {
      switch (a.kind) {
         case "flora_variant" -> {
            // L2: the EXACT runtime resolution (Renderer.kitModelKey via
            // reflection - the same method appendKit calls, never a replica).
            a.resolvedKey = kitModelKey(bf.game.Blocks.FLORA_PROP, a.variant);
            boolean genericFallback = "flora_prop".equals(a.resolvedKey);
            if (genericFallback) {
               a.fallbackNote = "generic flora_prop fallback - variant " + a.variant
                  + " resolves NO species (boxmodel table 0..43, mesh band 44..47; 48..63 is head-room)";
            }
            // L1: the CARRIER system loads (block 241 + the 6-bit species
            // band parse). The carrier is what stages; a variant outside the
            // 6-bit band cannot even be encoded -> MISSING.
            a.l1Load = a.variant >= 0 && a.variant <= 63;
            // L2 per the probe contract: the runtime consumer returns
            // NON-NULL (a variant key). The generic fallback counts as a
            // resolution - it stages and draws NOTHING, which is exactly
            // what L3 must expose (never silent again).
            a.l2Resolve = a.resolvedKey != null;
            a.l3Applicable = true;
            a.needsStaging = a.l1Load;
            a.l4Applicable = false; // static flora: no driver is authored today (the SEAM-3 gap, reported honestly)
            a.l4Animate = false;
         }
         case "block" -> {
            int id = bf.game.Blocks.idOf(a.key);
            a.l1Load = id > 0 && bf.game.BlockRegistry.get().def(id) != null;
            if (id > 0) {
               a.resolvedKey = kitModelKey(id, 0);
               a.l2Resolve = floatNeed(a.resolvedKey) > 0;
               a.detail = "block id " + id + " renderType " + (bf.game.BlockRegistry.get().def(id) != null
                  ? bf.game.BlockRegistry.get().def(id).renderType : -1);
            }
            a.l3Applicable = true;
            a.needsStaging = true;
            a.l4Applicable = false;
         }
         case "machine_block" -> {
            int id = bf.game.Blocks.idOf(a.key);
            a.l1Load = id > 0 && bf.game.BlockRegistry.get().def(id) != null;
            if (id > 0) {
               a.resolvedKey = kitModelKey(id, 0);
               a.l2Resolve = floatNeed(a.resolvedKey) > 0;
               a.detail = "machine block id " + id;
            } else {
               a.detail = "key '" + a.key + "' resolves to no block id";
            }
            a.l3Applicable = true;
            a.needsStaging = true;
            a.l4Applicable = false;
         }
         case "structure" -> {
            // L1: the structure file parses and its materials resolve (R6)
            bf.world.gen.StructureLoader.Landmark lm =
               world != null && world.gen != null && world.gen.landmarks != null
                  ? world.gen.landmarks.get(a.key) : null;
            boolean fileExists = Files.exists(Path.of("src/main/resources/structures", a.key + ".json"));
            a.l1Load = lm != null;
            if (lm != null) {
               int mats = 0;
               for (int m = 0; m < lm.matBlocks.length; m++) {
                  if (lm.matBlocks[m] != 0) {
                     mats++;
                  }
               }
               a.l2Resolve = mats > 0;
               a.detail = mats + " materials resolved (R6), " + fileExists;
               a.resolvedKey = a.key;
            } else {
               a.detail = (fileExists ? "file exists but StructureLoader did not load it"
                  : "no structure asset on disk (the A4 export/backlog class)");
            }
            a.l3Applicable = true;
            a.needsStaging = true;
            a.l4Applicable = false;
         }
         case "boxmodel" -> {
            bf.gfx.DesignBridge.Model m = renderer.designBridge.modelForRender(a.key);
            a.l1Load = m != null;
            if (m != null) {
               a.resolvedKey = m.key;
               // L2: a rig resolves when it carries geometry (+ the socket,
               // when the spec asks for one)
               a.l2Resolve = !m.cuboids.isEmpty();
               if (a.socket != null) {
                  a.l2Resolve = a.l2Resolve && renderer.designBridge.socketResolves(m.key, a.socket);
                  a.detail = "socket '" + a.socket + "' resolves=" + renderer.designBridge.socketResolves(m.key, a.socket);
               }
               // L3 (boot-measured): the appendModel contract - the same
               // emitter the machine/kit/mob draw path uses writes > 0 verts
               // into an accum-format buffer.
               int need = m.cuboids.size() * 36 * 13;
               if (need > 0) {
                  FloatBuffer scratch = ByteBuffer.allocateDirect((need + 64) * 4)
                     .order(ByteOrder.nativeOrder()).asFloatBuffer();
                  int written = renderer.designBridge.appendModel(scratch, m.key, 0.0F, 0.0F, 0.0F, 0.0F, 1.0F, 1.0F);
                  a.l3Submit = written > 0 && scratch.position() == written * 13;
                  a.detail = (a.detail.isEmpty() ? "" : a.detail + "; ") + "appendModel wrote " + written + " verts";
               }
               // L4: the clip's pose evaluation MOVES between two times -
               // through the same evalClip the render lane calls.
               if (a.clip != null) {
                  bf.gfx.DesignBridge.Clip clip = m.clips.get(a.clip);
                  if (clip == null) {
                     a.l4Applicable = true;
                     a.detail = (a.detail.isEmpty() ? "" : a.detail + "; ") + "clip '" + a.clip + "' NOT on the rig";
                  } else {
                     a.l4Applicable = true;
                     Map<String, float[]> p0 = new HashMap<>();
                     Map<String, float[]> p1 = new HashMap<>();
                     bf.gfx.DesignBridge.evalClip(clip, Math.min(0.05F, clip.duration), p0);
                     bf.gfx.DesignBridge.evalClip(clip, clip.duration * 0.6F, p1);
                     float delta = 0.0F;
                     for (Map.Entry<String, float[]> e : p1.entrySet()) {
                        float[] q = p0.get(e.getKey());
                        if (q != null) {
                           for (int i = 0; i < 6; i++) {
                              delta += Math.abs(e.getValue()[i] - q[i]);
                           }
                        } else {
                           delta += 1.0F;
                        }
                     }
                     a.l4Animate = delta > 1.0E-4F;
                     a.detail = (a.detail.isEmpty() ? "" : a.detail + "; ") + "clip '" + a.clip + "' pose delta " + delta;
                  }
               }
            }
            a.l3Applicable = true; // measured at boot
            a.needsStaging = false;
         }
         case "texture" -> {
            // L1/L2: baked into the atlas as a material layer
            int layer = bf.gfx.Atlas.materialLayer(a.key);
            a.l1Load = layer >= 0;
            a.l2Resolve = layer >= 0;
            a.resolvedKey = "atlas layer " + layer;
            // L3: sampled by a LIVE pass. The spillway three are bound in the
            // water pass (Renderer.waterTexLayersProbe); block-paint textures
            // sample through the chunk shader via BlockRegistry defs.
            boolean spillway = a.key.startsWith("spillway_water_");
            if (spillway) {
               int[] wl = renderer.waterTexLayersProbe();
               a.l3Submit = wl[3] == 1;
               a.detail = "water pass binding: surface=" + wl[0] + " sheet=" + wl[1] + " fall=" + wl[2]
                  + " uWaterTex=" + wl[3] + (wl[3] == 0 ? " (LOADED_ONLY - baked, sampled by NOTHING)" : "");
            } else {
               // a material/texture referenced by a block def or a boxmodel
               // sidecar counts as consumed; orphaned material PNGs do not.
               boolean consumed = referencedByAnyBlock(a.key);
               a.l3Submit = consumed;
               a.detail = consumed ? "referenced by a block texture binding" : "baked, referenced by NO document/pass";
            }
            a.l4Applicable = false;
            a.needsStaging = false;
         }
         default -> {
            a.verdict = "MISSING";
            a.detail = "unknown kind '" + a.kind + "'";
         }
      }
   }

   /** a texture stem is consumed when some block def's paint references it */
   private static boolean referencedByAnyBlock(String stem) {
      for (int id = 1; id < bf.game.Blocks.COUNT; id++) {
         bf.game.BlockRegistry.Def d = bf.game.BlockRegistry.get().def(id);
         if (d != null && texReferences(d.top, stem)) {
            return true;
         }
         if (d != null && texReferences(d.bottom, stem)) {
            return true;
         }
         if (d != null && texReferences(d.side, stem)) {
            return true;
         }
      }
      return false;
   }

   private static boolean texReferences(bf.game.BlockRegistry.Tex t, String stem) {
      return t != null && t.png != null && t.png.equals(stem);
   }

   private static boolean modelParses(String key) {
      if (renderer.designBridge.isFloraMesh(key)) {
         return true;
      }
      bf.gfx.DesignBridge.Model m = renderer.designBridge.modelForRender(key);
      return m != null && !m.cuboids.isEmpty();
   }

   private static String kitModelKey(int id, int variant) {
      try {
         return (String) kitModelKeyM.invoke(null, id, variant);
      } catch (ReflectiveOperationException e) {
         return null;
      }
   }

   private static int floatNeed(String key) {
      try {
         return (Integer) modelFloatNeedM.invoke(renderer, key);
      } catch (ReflectiveOperationException e) {
         return -1;
      }
   }

   // ------------------------------------------------------------------
   // the staging state machine (one branch per observe frame boundary)
   // ------------------------------------------------------------------
   static void onBoundary(bf.gfx.Renderer r) {
      if (!active || finished || stageQueue == null || stageIdx < 0 || stageIdx >= stageQueue.size()) {
         return;
      }
      framesSeen++;
      if (framesSeen > frameCap) {
         System.err.println("[asset-probe] frame cap " + frameCap + " hit - writing the partial report");
         finishAndExit();
         return;
      }

      Asset a = stageQueue.get(stageIdx);
      phaseFrames++;

      if (phase == 2) {
         // BOOT WARMUP = a READINESS gate, not a fixed sleep: the spawn
         // chunks must reach MESHED (decorated - nothing overwrites a
         // staged cell afterwards) AND the loaded set must be stable.
         // warmupFrames is only the safety cap.
         int mapSize = world.map.size();
         if (mapSize != lastMapSize) {
            lastMapSize = mapSize;
            stableFrames = 0;
         } else {
            stableFrames++;
         }

         boolean allMeshed = true;
         int meshedOrd = bf.world.Chunk.Stage.MESHED.ordinal();
         // LOCAL readiness: the player's 3x3 chunk neighborhood must be
         // MESHED (the staging cells all land within it). Edge chunks of
         // the loaded set are never meshed at small radii - a whole-map
         // gate can never fire (measured: cap hit at 600 frames).
         int pcx = Math.floorDiv((int)Math.floor(player.x), 16);
         int pcz = Math.floorDiv((int)Math.floor(player.z), 16);
         for (int dx = -1; dx <= 1 && allMeshed; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
               bf.world.Chunk c = world.chunk(pcx + dx, pcz + dz);
               if (c == null || c.stage.ordinal() < meshedOrd) {
                  allMeshed = false;
                  break;
               }
            }
         }

         boolean ready = phaseFrames >= 30 && allMeshed && stableFrames >= 40;
         if (ready || phaseFrames >= warmupFrames) {
            if (!ready) {
               System.out.println("[asset-probe] WARMUP CAP hit before full readiness ("
                  + phaseFrames + " frames, map " + mapSize + ") - staging anyway, deltas may be noisy");
            }

            // NOW the ambient kit clear (measurement headroom): the loaded
            // set is final, decoration is done, and the clear cannot be
            // undone by worldgen. The buffer oversubscription story lives in
            // the header (kitAccumSaturatedAtExit records the state).
            int cleared = clearAmbientKitCells();
            System.out.println("[asset-probe] ambient kit cells cleared for staging headroom: " + cleared
               + " (disposable probe world - the live buffer was saturated by the world's own forest;"
               + " staged cells still travel the LIVE draw path)");
            phase = 0;
            phaseFrames = 0;
         }
         return;
      }

      if (phase == 0) {
         // SETTLE: let the chunk the staging cell lives in reach a stable
         // mesh (a moving baseline would fake the delta).
         int verts = renderer.machineVerts();
         if (phaseFrames >= 2 && verts == baselineVerts) {
            baselineStable = 1;
         } else if (phaseFrames >= 2) {
            baselineStable = 0;
         }
         baselineVerts = verts;
         if (phaseFrames >= settleFrames) {
            // PER-ASSET target-chunk gate: never stage into a chunk that is
            // not MESHED - worldgen regenerates/decorates un-meshed chunks
            // and overwrites the staged cell (measured: 3 of 4 staged flora
            // carriers vanished into still-generating chunks). Wait, up to
            // the same warmup cap, for the target chunk to finish.
            int ox = (int) Math.floor(player.x) + 2 + stageIdx * 2;
            int oz = (int) Math.floor(player.z) + 2;
            bf.world.Chunk target = world.chunk(Math.floorDiv(ox, 16), Math.floorDiv(oz, 16));
            boolean targetMeshed = target != null
               && target.stage.ordinal() >= bf.world.Chunk.Stage.MESHED.ordinal();
            if (!targetMeshed && phaseFrames < settleFrames + warmupFrames) {
               return; // still waiting on the target chunk's worldgen
            }

            if (!targetMeshed) {
               System.out.println("[asset-probe] target chunk (" + Math.floorDiv(ox, 16) + ","
                  + Math.floorDiv(oz, 16) + ") never reached MESHED - staging anyway (noisy)");
            }

            stageAsset(a);
            phase = 1;
            phaseFrames = 0;
         }
      } else {
         // PLACED-WAIT: the remesh lands within a frame or two; measure when
         // the settle window closes.
         if (phaseFrames >= settleFrames) {
            int after = renderer.machineVerts();
            a.vertsDelta = after - baselineVerts;
            a.l3Submit = a.vertsDelta > 0;
            // replacement-aware evidence: is the staged cell ACTUALLY in the
            // world? A structure stamp over existing kit cells can produce a
            // 0/negative net delta even when the stamp landed - attribute
            // honestly instead of guessing.
            if (a.stagedX != Integer.MIN_VALUE) {
               a.stagedOk = world.getBlock(a.stagedX, a.stagedY, a.stagedZ) == a.stagedExpectId;
               if (!a.l3Submit && a.stagedOk) {
                  a.detail = (a.detail.isEmpty() ? "" : a.detail + "; ")
                     + "staged cell IS in the world (id " + a.stagedExpectId + " at " + a.stagedX + "," + a.stagedY + "," + a.stagedZ
                     + ") with full buffer headroom, and still NO geometry reached the draw - the resolved key '"
                     + (a.resolvedKey != null ? a.resolvedKey : "?") + "' carries no cuboids";
               } else if (!a.stagedOk) {
                  a.detail = (a.detail.isEmpty() ? "" : a.detail + "; ")
                     + "staged cell NOT found in the world after the wait window";
               }
            }

            if (baselineStable == 0) {
               a.detail = (a.detail.isEmpty() ? "" : a.detail + "; ") + "WARNING baseline unstable - kit buffer likely saturated, run at --rd 1";
            }
            System.out.println("[asset-probe] " + a.kind + " '" + a.key + "' staged verts delta=" + a.vertsDelta
               + " (baseline " + baselineVerts + " -> " + after + ")");
            stageIdx++;
            phase = 0;
            phaseFrames = 0;
            if (stageIdx >= stageQueue.size()) {
               finishAndExit();
            }
         }
      }
   }

   /** stage the asset into the live world at the next deterministic cell */
   private static void stageAsset(Asset a) {
      // W2 (measured findings): (1) the spawn terrace hides an active WATER
      // channel - a staged flora carrier placed into a flow cell was
      // RECLAIMED by the fluid sim within the wait window (fluid enters
      // replaceable cells; flora_prop is replaceable). (2) Assets must not
      // share a column (they overwrite each other's deltas) and must stay
      // inside the always-remeshing neighborhood. So: a bounded roster of
      // slots near the player - each asset takes the first slot that is
      // dry and unused.
      int ox = 0;
      int oz = 0;
      int surface = -1;
      boolean found = false;
      for (int slot = 0; slot < STAGE_ROSTER.length && !found; slot++) {
         if (rosterUsed[slot]) {
            continue;
         }

         int cx = (int) Math.floor(player.x) + STAGE_ROSTER[slot][0];
         int cz = (int) Math.floor(player.z) + STAGE_ROSTER[slot][1];
         int cs = surfaceY(cx, cz);
         if (cs < 0 || isWetColumn(cx, cs, cz)) {
            continue;
         }

         ox = cx;
         oz = cz;
         surface = cs;
         rosterUsed[slot] = true;
         found = true;
      }

      if (!found) {
         a.detail = (a.detail.isEmpty() ? "" : a.detail + "; ") + "no dry staging slot left - L3 not measurable";
         a.l3Submit = false;
         return;
      }
      int y = surface + 1;
      switch (a.kind) {
         case "flora_variant" -> {
            world.setBlock(ox, y, oz, bf.game.Blocks.FLORA_PROP, true);
            world.setShape(ox, y, oz, a.variant << 6);
            a.stagedX = ox; a.stagedY = y; a.stagedZ = oz; a.stagedExpectId = bf.game.Blocks.FLORA_PROP;
            if (a.key == null) {
               a.key = "variant " + a.variant;
            }
            System.out.println("[asset-probe] staged flora_prop variant " + a.variant + " at (" + ox + "," + y + "," + oz + ")");
         }
         case "block", "machine_block" -> {
            int id = bf.game.Blocks.idOf(a.key);
            if (id > 0) {
               world.setBlock(ox, y, oz, id, true);
               a.stagedX = ox; a.stagedY = y; a.stagedZ = oz; a.stagedExpectId = id;
               System.out.println("[asset-probe] staged block '" + a.key + "' (id " + id + ") at (" + ox + "," + y + "," + oz + ")");
            }
         }
         case "structure" -> {
            String res = world.gen.landmarks.spawnAt(a.key, ox, surface, oz);
            a.stagedOk = res != null && res.startsWith("stamped");
            a.detail = (a.detail.isEmpty() ? "" : a.detail + "; ") + "spawnAt: " + res;
            System.out.println("[asset-probe] staged structure '" + a.key + "' at (" + ox + "," + surface + "," + oz + "): " + res);
         }
         default -> {
         }
      }
   }

   private static int surfaceY(int x, int z) {
      for (int y = 255; y > 0; y--) {
         int b = world.getBlock(x, y, z);
         if (b > 0 && bf.game.Blocks.solid(b)) {
            return y;
         }
      }
      return -1;
   }

   /** W2: a dry staging column - the target cell and the two cells around
    * the support are not liquid (an active flow channel reclaims staged
    * replaceable cells; measured on the spawn terrace sluice). */
   private static boolean isWetColumn(int x, int surfaceY, int z) {
      for (int dy = -1; dy <= 1; dy++) {
         int b = world.getBlock(x, surfaceY + dy, z);
         if (b > 0 && bf.game.Blocks.liquid(b)) {
            return true;
         }
      }

      for (int[] d : new int[][]{{1, 0}, {-1, 0}, {0, 1}, {0, -1}}) {
         int b = world.getBlock(x + d[0], surfaceY + 1, z + d[1]);
         if (b > 0 && bf.game.Blocks.liquid(b)) {
            return true;
         }
      }

      return false;
   }

   /** W2: strip the ambient renderType-3 (kit) population from every loaded
    * chunk so the staging deltas are measurable. setBlockRaw + markDirty -
    * the probe world is never saved and the staged cells are placed AFTER
    * this sweep through the normal world.setBlock. */
   private static int clearAmbientKitCells() {
      int cleared = 0;
      for (bf.world.Chunk c : world.map.values()) {
         byte[] blocks = c.blocks;
         boolean dirty = false;

         for (int i = 0; i < blocks.length; i++) {
            int id = blocks[i] & 255;
            if (id == 0) {
               continue;
            }

            boolean kit;
            if ((id >= 126 && id <= 129) || id == 229) {
               kit = true;
            } else {
               bf.game.BlockRegistry.Def d = bf.game.BlockRegistry.get().def(id);
               kit = d != null && d.renderType == 3;
            }

            if (kit) {
               c.setBlockRaw(i & 15, i >> 8, i >> 4 & 15, 0);
               dirty = true;
               cleared++;
            }
         }

         if (dirty) {
            c.markDirty();
         }
      }

      return cleared;
   }

   // ------------------------------------------------------------------
   // verdicts + the report
   // ------------------------------------------------------------------
   private static String verdictFor(Asset a) {
      if (!a.l1Load) {
         return "MISSING";
      }
      if (!a.l2Resolve) {
         // the flora band-48 carrier DOES "resolve" (the block exists) but
         // resolves NO species - the dispatch names this the
         // RESOLVED_NOT_DRAWN class: staged, resolves-to-fallback, and no
         // geometry reaches the draw. The fallback note carries the nuance.
         return "UNRESOLVED";
      }
      if (!a.l3Submit) {
         return "RESOLVED_NOT_DRAWN";
      }
      if (a.l4Applicable && !a.l4Animate) {
         return "DRAWN_NOT_ANIMATED";
      }
      return "APPLIED";
   }

   private static void finishAndExit() {
      finished = true;
      // saturation evidence in the header
      boolean saturated = renderer.machineVerts() >= 40329;
      StringBuilder sb = new StringBuilder(1 << 16);
      sb.append("{\n");
      sb.append("  \"probe\": \"").append(AssetProbe.probeName).append("\",\n");
      sb.append("  \"seed\": ").append(seedOverride).append(",\n");
      sb.append("  \"kitAccumSaturatedAtExit\": ").append(saturated).append(",\n");
      sb.append("  \"machineVertsAtExit\": ").append(renderer.machineVerts()).append(",\n");
      sb.append("  \"framesObserved\": ").append(framesSeen).append(",\n");
      sb.append("  \"verdicts\": [");
      int applied = 0;
      int nonApplied = 0;
      java.util.Map<String, Integer> counts = new java.util.TreeMap<>();
      for (int i = 0; i < assets.length; i++) {
         Asset a = assets[i];
         a.verdict = verdictFor(a);
         counts.merge(a.verdict, 1, Integer::sum);
         if ("APPLIED".equals(a.verdict)) {
            applied++;
         } else {
            nonApplied++;
         }
         sb.append(i == 0 ? "\n" : ",\n");
         sb.append("    {\"kind\": \"").append(a.kind)
            .append("\", \"key\": ").append(Observe.q(a.key))
            .append(", \"label\": ").append(Observe.q(a.label))
            .append(", \"L1_load\": ").append(a.l1Load)
            .append(", \"L2_resolve\": ").append(a.l2Resolve)
            .append(", \"L3_submit\": ").append(a.l3Submit)
            .append(", \"L4_animate\": ").append(a.l4Applicable ? Boolean.toString(a.l4Animate) : "\"n/a (no driver expected)\"")
            .append(", \"resolvedKey\": ").append(Observe.q(a.resolvedKey))
            .append(", \"vertsDelta\": ").append(a.vertsDelta)
            .append(", \"fallback\": ").append(Observe.q(a.fallbackNote))
            .append(", \"detail\": ").append(Observe.q(a.detail))
            .append(", \"verdict\": \"").append(a.verdict).append("\"}");
      }
      sb.append(assets.length == 0 ? "]" : "\n  ],\n");

      // ENG-T2: per-material channel precedence, observable. For every model
      // with a strata.materials.v1 sidecar (the only models where the two
      // channels can disagree), one row per cuboid: which channel won
      // (sidecar | blockBinding | fallbackBlock3), both channels' stems and
      // atlas layers, and the resolved texture name. NEVER silently prefer
      // either - the report IS the proof of what the engine preferred.
      sb.append("  \"materialPrecedence\": [");
      java.util.List<String> manifestKeys = renderer.designBridge.materialManifestKeys();
      int mRows = 0;
      int sidecarWins = 0, blockWins = 0, fallbacks = 0;
      for (String mk : manifestKeys) {
         for (bf.gfx.DesignBridge.MaterialPrecedence mp : renderer.designBridge.materialPrecedenceReport(mk)) {
            sb.append(mRows == 0 ? "\n" : ",\n");
            sb.append("    {\"model\": ").append(Observe.q(mp.modelKey))
               .append(", \"cuboid\": ").append(mp.cuboidIndex)
               .append(", \"hex\": ").append(Observe.q(mp.hexColor))
               .append(", \"materialStem\": ").append(Observe.q(mp.materialStem))
               .append(", \"sidecar\": {\"texture\": ").append(Observe.q(mp.sidecarTexture))
               .append(", \"layer\": ").append(mp.sidecarLayer).append("}")
               .append(", \"blockBinding\": {\"key\": ").append(Observe.q(mp.blockBindingKey))
               .append(", \"id\": ").append(mp.blockBindingId)
               .append(", \"texture\": ").append(Observe.q(mp.blockBindingTexture))
               .append(", \"layer\": ").append(mp.blockBindingLayer).append("}")
               .append(", \"won\": \"").append(mp.wonChannel).append("\"")
               .append(", \"resolvedTexture\": ").append(Observe.q(mp.resolvedTexture))
               .append('}');
            mRows++;
            if ("sidecar".equals(mp.wonChannel)) sidecarWins++;
            else if ("blockBinding".equals(mp.wonChannel)) blockWins++;
            else fallbacks++;
         }
      }
      sb.append(mRows == 0 ? "]" : "\n  ],\n");
      sb.append("  \"materialPrecedenceSummary\": {\"models\": ").append(manifestKeys.size())
         .append(", \"rows\": ").append(mRows)
         .append(", \"sidecarWins\": ").append(sidecarWins)
         .append(", \"blockBindingWins\": ").append(blockWins)
         .append(", \"fallbackBlock3\": ").append(fallbacks).append("},\n");

      sb.append("  \"summary\": {\"applied\": ").append(applied)
         .append(", \"nonApplied\": ").append(nonApplied);
      for (Map.Entry<String, Integer> e : counts.entrySet()) {
         sb.append(", \"").append(e.getKey()).append("\": ").append(e.getValue());
      }
      sb.append("}\n}\n");

      // ENG-T2 console summary: the canopy rows are the gate evidence, so the
      // winning channel + texture per tree-canopy material is on stdout too.
      System.out.println("[asset-probe] materialPrecedence: " + mRows + " rows over "
         + manifestKeys.size() + " sidecar models (sidecarWins=" + sidecarWins
         + " blockBindingWins=" + blockWins + " fallback=" + fallbacks + ")");
      for (String canopy : new String[]{"cedar_canopy_plate", "bramble_vine", "cloud_moss", "abyssal_kelp", "mag_rail_plate", "cooled_ingot"}) {
         for (bf.gfx.DesignBridge.MaterialPrecedence mp : renderer.designBridge.materialPrecedenceReport(canopy)) {
            System.out.printf("[asset-probe]   %-18s hex=%-8s won=%-13s resolved=%s (sidecar=%s/%d blockBinding=%s/%d)%n",
               mp.modelKey, mp.hexColor, mp.wonChannel, mp.resolvedTexture,
               mp.sidecarTexture, mp.sidecarLayer, mp.blockBindingTexture, mp.blockBindingLayer);
         }
      }

      try {
         Path dir = Path.of(outRoot, probeName);
         Files.createDirectories(dir);
         Files.writeString(dir.resolve("probe.json"), sb.toString());
         System.out.println("[asset-probe] report written to " + dir.toAbsolutePath()
            + " (applied=" + applied + " nonApplied=" + nonApplied + ") - exiting 0");
      } catch (Throwable t) {
         System.err.println("[asset-probe] report write failed: " + t);
      }
      System.exit(0);
   }
}
