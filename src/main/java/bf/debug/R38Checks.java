package bf.debug;

import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map;
import bf.ui.prod.Screens;
import bf.world.Chunk;
import bf.world.ChunkManager;
import bf.world.FluidSystem;
import bf.world.World;

/**
 * R38 battery - the full-repair-handoff defect ledger (2026-12-26).
 *
 * The R38 handoff's issues, each pinned headlessly where the engine allows
 * and source-pinned where the fix is a live-GL law (the established
 * R33BChecks/R36Checks pattern):
 *
 *   A. RELIGHT LOCK CONTENTION + BATCHED PRODUCTION (Issue 8, steps 1-2) -
 *      the R38 perf log's dominant stall family: main BLOCKED on lightLock
 *      held by a gen worker inside enqueueRelight (4096 acquisitions per
 *      initLight border pass) and the tick thread stalling in
 *      relightQueueSize; the overflow guard dumped 250 000 entries in one
 *      lock hold; FluidSystem.setFluid took the lock per cell. Laws: the
 *      lock split (lightLock = queue only, initLightLock = the bake),
 *      batched enqueue (identical coalescing semantics), lock-free size
 *      mirror, drain-outside-lock processing, bounded shed, and the fluid
 *      tick's single flush.
 *   B. (same file family) GI REGION UPLOAD BUDGET (Issue 8, step 4) - the
 *      region-move rebuild re-shipped the full 28 MB volume every frame it
 *      drained 16 chunks. The slot sweep ships bounded slabs (loaded+LIT =
 *      fresh data, absent = ZERO slab, later-LIT = markRegionDirty entry).
 *   C. EYE-ADAPTATION READBACK (Issue 8, step 3) - glGetBufferSubData was a
 *      full synchronous GPU sync (150-480 ms measured). Now a persistent
 *      coherent map read; the value the post pass applies is GPU-side in
 *      exposureTex and was never the readback's business.
 *   D. RIG CACHE (Issue 1) - tpRigModelCache was initialized once and never
 *      invalidated: after a switch the body rendered the new model while
 *      pose/clip/AnimRuntime kept the old rig's document. Keyed cache +
 *      atomic pose-state reset + the live switch trace.
 *   E. FRAME TRUTH + ANCHORING (Issue 2) - core_knight/horizon_vane
 *      frameVox under-declared vs the authored JSON extents (34.2/33.6),
 *      and the three hero rigs were missing from DesignBridge's
 *      ENTITY_ANCHORED set (+0.5-block X/Z displacement, floating armor);
 *      the paper doll ignored the selection entirely; fx anchors used a
 *      vanguard-only second scale table.
 *   F. CAMERA SHAKE (Issue 3) - the ACTUAL active source: AnimRuntime
 *      re-arms FINISHED one-shot clips while the action state persists and
 *      re-fired their camera trauma every clip duration (death = ~0.28
 *      trauma every 0.3 s for the whole 2.5 s wait). Camera is a one-shot
 *      impact channel on auto re-arms (the R37 mob law, player lane) + the
 *      idle numerical-stability regression.
 *   G. HOLES (Issue 4) - two confirmed stages: (1) stale GI volume texels
 *      (chunks lit after a region move were never uploaded; absent slots
 *      shipped the previous anchor's shifted bytes); (2) the circular
 *      generation spiral's outermost ring could never mesh (its
 *      out-of-spiral neighbors stayed TERRAIN, so neighborsLit failed
 *      forever) - a permanent see-through band at the load boundary.
 *   H. TEXTURE QUALITY AUTHORITY (Issue 5) - the CRISP tier never reset
 *      the aniso filter applyMipmapSampling left at 8, so the tier did not
 *      own the whole sampler state; the proof line now reports aniso too.
 *   I. UI (Issues 6/7) - the creative catalog was a declared one-row
 *      nowrap strip with no bound (ran ~5,750 dp off the framebuffer); the
 *      catalog sentinel -1 collided with invSelected -1 and selected ALL
 *      90 rows at once; nUpdate ran every gameplay frame with nothing
 *      RmlUi-owned visible (150-190 ms native stalls).
 */
public final class R38Checks {
   private static void check(String name, boolean ok, String detail) {
      HeadlessTest.check(name, ok, detail);
   }

   private static String src(String rel) {
      try {
         return Files.readString(Path.of(rel));
      } catch (Throwable t) {
         return "";
      }
   }

   public static void run() {
      System.out.println("\n=== R38Checks (full-repair handoff) ===");

      // =========================================================================
      // A. RELIGHT LOCK SPLIT + BATCHED PRODUCTION (Issue 8 steps 1-2)
      // =========================================================================
      String world = src("src/main/java/bf/world/World.java");
      String chunkMgr = src("src/main/java/bf/world/ChunkManager.java");
      String fluid = src("src/main/java/bf/world/FluidSystem.java");
      check("r38 a1 locks: lightLock guards ONLY the queue structures and a "
          + "separate initLightLock owns the initLight<->relightCell exclusion "
          + "(the R38 log's main-thread BLOCKED stalls in enqueueRelight/"
          + "relightQueueSize were this exact contention)",
          world.contains("public final Object initLightLock = new Object();")
              && world.contains("synchronized (this.lightLock) {\n         var3 = this.relightQ.size();")
              && chunkMgr.contains("synchronized (this.world.initLightLock) {\n                        this.world.initLight(var4x);")
              && chunkMgr.contains("synchronized (this.world.initLightLock) {\n                        this.world.initLight(var4);"),
          "");
      check("r38 a2 batch: enqueueRelightBatch shares the membership-coalesced "
          + "add (relightAddLocked) with the per-cell path and the overflow "
          + "shed is bounded to 4096/section (was: a 250 000-entry dump in "
          + "one lock hold)",
          world.contains("public void enqueueRelightBatch(LongRing var0)")
              && world.contains("this.relightAddLocked(var0.pollLong());")
              && world.contains("Math.min(4096, this.relightQ.size() / 2)"),
          "");
      check("r38 a3 drain: processRelights drains under lightLock and runs the "
          + "cell work OUTSIDE it (under initLightLock), with the unprocessed "
          + "tail re-injected; relightQueueSize is a lock-free volatile mirror",
          world.contains("private volatile int relightCount;")
              && world.contains("return this.relightCount;")
              && world.contains("LongRing var2d = var2s.drainRelights;")
              && world.contains("synchronized (this.initLightLock) {\n         int var7done = 0;"),
          "");

      try {
         // live semantics: an all-air chunk's initLight border pass ships
         // through the batch (queue non-zero), drains clean, and the per-cell
         // API still coalesces duplicates exactly as before (R33 law).
         World w = new World(4242L);
         Chunk c = new Chunk(0, 0);
         c.stage = Chunk.Stage.TERRAIN;
         w.map.put(Chunk.key(0, 0), c);
         w.initLight(c);
         int afterInit = w.relightQueueSize();
         check("r38 a4 live: initLight's border revisit hints arrive through the "
             + "BATCHED path (queue non-empty after a fresh chunk light)",
             afterInit > 0, "queued=" + afterInit);
         for (int i = 0; i < 200 && w.relightQueueSize() > 0; i++) {
            w.processRelights(256);
         }
         check("r38 a5 live: the batched queue drains to exactly zero through "
             + "the out-of-lock processing loop",
             w.relightQueueSize() == 0, "left=" + w.relightQueueSize());
         int base = w.relightQueueSize();
         w.enqueueRelight(0, 64, 0);
         w.enqueueRelight(0, 64, 0);
         check("r38 a6 live: per-cell enqueueRelight coalesces duplicates exactly "
             + "as before the batching (the R33 membership law is unchanged)",
             w.relightQueueSize() - base == 1, "delta=" + (w.relightQueueSize() - base));
         bf.util.LongRing ring = new bf.util.LongRing();
         ring.add(World.pack(1, 64, 0));
         ring.add(World.pack(1, 64, 0));
         ring.add(World.pack(1, 65, 0));
         w.enqueueRelightBatch(ring);
         check("r38 a7 live: enqueueRelightBatch coalesces within the batch and "
             + "against the live queue (3 packed cells incl. 1 dupe -> +2)",
             w.relightQueueSize() - base == 3, "delta=" + (w.relightQueueSize() - base));
         for (int i = 0; i < 200 && w.relightQueueSize() > 0; i++) {
            w.processRelights(256);
         }
      } catch (Throwable t) {
         check("r38 a4-a7 live: relight batch battery threw: " + t, false, "");
      }

      try {
         // live fluid batch: setFluid defers to the tick's ONE flushed batch
         World w2 = new World(77L);
         Chunk c2 = new Chunk(0, 0);
         c2.stage = Chunk.Stage.TERRAIN;
         w2.map.put(Chunk.key(0, 0), c2);
         w2.initLight(c2);
         for (int i = 0; i < 200 && w2.relightQueueSize() > 0; i++) {
            w2.processRelights(256);
         }
         Method setFluid = FluidSystem.class.getDeclaredMethod(
            "setFluid", int.class, int.class, int.class, int.class, int.class);
         setFluid.setAccessible(true);
         setFluid.invoke(w2.fluid, 4, 40, 4, 9, 8);
         int beforeTick = w2.relightQueueSize();
         boolean dirtyBefore = w2.voxelDirty.contains(Chunk.key(0, 0));
         w2.fluid.tick();
         check("r38 a8 live: the fluid tick defers every touched cell to ONE "
             + "batched flush (nothing queued before tick(), the cell + its "
             + "chunk's voxelDirty mark arrive together after it)",
             beforeTick == 0 && !dirtyBefore
                 && w2.relightQueueSize() == 1
                 && w2.voxelDirty.contains(Chunk.key(0, 0)),
             "before=" + beforeTick + " after=" + w2.relightQueueSize());
         check("r38 a9 fluid: setFluid/removeFluid/setLevel collect lock-free "
             + "(queueRelight/voxelBatch) and tick() flushes once through "
             + "enqueueRelightBatch/addAllVoxelDirty - no per-cell lock takes",
             fluid.contains("this.queueRelight(var1, var2, var3);")
                 && fluid.contains("this.voxelBatch.add(Chunk.key(var6.cx, var6.cz));")
                 && fluid.contains("this.world.enqueueRelightBatch(this.relightBatch);")
                 && fluid.contains("this.world.addAllVoxelDirty(this.voxelBatch);"),
             "");
      } catch (Throwable t) {
         check("r38 a8-a9 live: fluid batch battery threw: " + t, false, "");
      }

      // =========================================================================
      // B. GI REGION UPLOAD BUDGET (Issue 8 step 4) + G. HOLES stage #4
      // =========================================================================
      String renderer = src("src/main/java/bf/gfx/Renderer.java");
      check("r38 b1 gi budget: the region-move rebuild sweeps the 8x8 slots "
          + "through the SAME bounded GiUploadPlanner grant (no full-volume "
          + "uploadVox on the default path; absent slots ship ZERO slabs; "
          + "FULL_UPLOAD_FORCED keeps the legacy A/B path)",
          renderer.contains("private final bf.util.LongOpenHashSet regionSlotsDone")
              && renderer.contains("private void uploadZeroRegionSlot(int var1, int var2)")
              && renderer.contains("this.uploadZeroRegionSlot(varCx, varCz);")
              && renderer.contains("this.copyAndUploadSubregion(var10);\n               this.regionSlotsDone.add(varCk);")
              && renderer.contains("this.giFullUploads++;"),
          "");
      check("r38 b2 gi late-lit: every LIT transition marks regionDirty from the "
          + "async workers AND the sync path (a chunk lit after a region move "
          + "was never GI-uploaded - the chunk-aligned gray/black patch class)",
          chunkMgr.contains("this.renderer.markRegionDirty(var2);")
              && chunkMgr.contains("this.renderer.markRegionDirty(Chunk.key(var37, var16));"),
          "");
      check("r38 b3 gi dead bookkeeping: the never-read regionAll set (and its "
          + "boxing keySet copy on every border crossing) is gone",
          !renderer.contains("regionAll.add") && !renderer.contains("regionAll.clear"), "");

      // =========================================================================
      // C. EYE-ADAPTATION READBACK (Issue 8 step 3)
      // =========================================================================
      check("r38 c1 eye adapt: expoSSBO is persistent-coherent mapped "
          + "(glBufferStorage) and runEyeAdaptation contains NO synchronous "
          + "glGetBufferSubData CALL (the 150-480 ms/frame stall in the R38 "
          + "log); the inter-dispatch barrier now carries the SHADER_STORAGE bit",
          renderer.contains("GL45C.glBufferStorage(37074, 4L, 0x0100 | 0x0001 | 0x0040 | 0x0080);")
              && renderer.contains("this.expoMap = GL45C.glMapBufferRange(37074, 0L, 4L, 0x0001 | 0x0040 | 0x0080);")
              && renderer.contains("GL45C.glMemoryBarrier(8192 | 2048);")
              && !renderer.contains("glGetBufferSubData("),
          "");

      // =========================================================================
      // D. RIG CACHE (Issue 1) + E. FRAME TRUTH / ANCHORING (Issue 2)
      // =========================================================================
      String rigs = src("src/main/java/bf/gfx/CharacterRigs.java");
      String doll = src("src/main/java/bf/gfx/PaperDollRenderer.java");
      String anim = src("src/main/java/bf/gfx/AnimRuntime.java");
      check("r38 d1 rig cache: tpRigModel is KEYED by the resolved rig key and "
          + "the switch resets the cross-rig pose state (active clip, clip "
          + "time, bone-keyed smoothing buffers) - no stale first-rig model",
          renderer.contains("private String tpRigModelKey;")
              && renderer.contains("!this.tpRigModelKey.equals(var1)")
              && renderer.contains("this.onTpRigChanged(var1);")
              && renderer.contains("this.tpClipLive.clear();"),
          "");
      try {
         bf.gfx.DesignBridge db = new bf.gfx.DesignBridge();
         db.loadAll();
         int restore = bf.gfx.CharacterRigs.selected();
         int okRigs = 0;
         StringBuilder trace = new StringBuilder();
         for (int i = 0; i < bf.gfx.CharacterRigs.count(); i++) {
            bf.gfx.CharacterRigs.Entry e = bf.gfx.CharacterRigs.selectable().get(i);
            bf.gfx.CharacterRigs.select(i);
            String key = bf.gfx.CharacterRigs.selectedKey(db);
            bf.gfx.DesignBridge.Model m = db.modelAny(key);
            boolean ok = key.equals(e.key()) && m != null
                && m.clips.size() >= 11
                && (m.sockets.containsKey(bf.gfx.CharacterRigs.gripSocketFor(key))
                    || m.socketBones.containsKey(bf.gfx.CharacterRigs.gripSocketFor(key)))
                && m.entityAnchored;
            okRigs += ok ? 1 : 0;
            trace.append(e.key()).append('=').append(ok ? "ok" : "FAIL").append(' ');
         }
         check("r38 d2 rig switch matrix: EVERY selectable rig resolves "
             + "selectedKey -> loadable model -> clip vocabulary -> grip "
             + "socket -> entityAnchored (no silent fallback anywhere in the "
             + "chain; lineman keeps its 11-clip vocabulary, the rest 27)",
             okRigs == bf.gfx.CharacterRigs.count(),
             trace.toString().trim() + " [" + okRigs + "/" + bf.gfx.CharacterRigs.count() + "]");
         // the authored-extent dump (Issue 2 evidence): the registry frameVox
         // must equal the parsed max cube Y of each model's JSON (the parsed
         // Model stores METRES - units vox / voxPerMetre 16 - so the dump
         // reads the extent back in vox as maxY * 16).
         int framesOk = 0;
         StringBuilder frameTrace = new StringBuilder();
         for (bf.gfx.CharacterRigs.Entry e : bf.gfx.CharacterRigs.selectable()) {
            bf.gfx.DesignBridge.Model m = db.modelAny(e.key());
            float maxY = 0.0F;
            if (m != null) {
               for (bf.gfx.DesignBridge.Cuboid q : m.cuboids) {
                  maxY = Math.max(maxY, (float) q.to[1]);
               }
            }
            float maxYVox = maxY * 16.0F;
            boolean ok = m != null && Math.abs(maxYVox - e.frameVox()) < 0.15F;
            framesOk += ok ? 1 : 0;
            frameTrace.append(e.key()).append(":json=").append(String.format(java.util.Locale.ROOT, "%.1f", maxYVox))
               .append("/registry=").append(e.frameVox()).append(ok ? " ok " : " MISMATCH ");
         }
         check("r38 e1 frame truth: the registry frameVox of every rig equals "
             + "the AUTHORED max cube extent of its boxmodel JSON (core_knight "
             + "34.2 / horizon_vane 33.6 - both under-declared before R38, "
             + "over-scaling the body and floating its armor overlays)",
             framesOk == bf.gfx.CharacterRigs.count(),
             frameTrace.toString().trim());
         bf.gfx.CharacterRigs.select(restore);
      } catch (Throwable t) {
         check("r38 d2/e1 live: rig matrix battery threw: " + t, false, "");
      }
      check("r38 e2 anchoring: core_knight, horizon_vane and vein_walker_v9 are "
          + "in DesignBridge.ENTITY_ANCHORED (they were missing - parseV1 "
          + "shifted their whole body +0.5 blocks in X/Z while the "
          + "entity-anchored armor overlays stayed at the origin)",
          src("src/main/java/bf/gfx/DesignBridge.java").contains("\"core_knight\",\n     \"horizon_vane\",\n     \"vein_walker_v9\","),
          "");
      check("r38 e3 paper doll: the armor-screen doll follows the SELECTED rig "
          + "(selectedKey, was hardcoded char_lineman), bakes at the same "
          + "28-vox frame-law scale, and gates armor pieces by the registry's "
          + "anchor law",
          doll.contains("String rigKey = bf.gfx.CharacterRigs.selectedKey(bridge);")
              && doll.contains("dollScale = bf.gfx.CharacterRigs.scaleFor(rigKey);")
              && doll.contains("boolean armorOn = bf.gfx.CharacterRigs.armorAnchorsOn(rigKey);")
              && doll.contains("* dollScale"),
          "");
      check("r38 e4 fx anchors: w4ScaleFor delegates to the registry frame law "
          + "(was: 28/34 for vanguard only, 1.0 for every other rig - wrong fx "
          + "spawn scale on six rigs)",
          anim.contains("float var1 = bf.gfx.CharacterRigs.scaleFor(var0);"),
          "");
      check("r38 e5 no silent fallback: a NEW selection re-latches the fallback "
          + "warn and prints the live one-line switch trace (requested key, "
          + "frame, scale, socket, armor policy) the handoff's rig-switch test "
          + "demands",
          rigs.contains("warnedFallback = false;")
              && rigs.contains("[r38] rig select -> idx=")
              && renderer.contains("[r38] TP rig switched -> key="),
          "");

      // =========================================================================
      // F. CAMERA SHAKE (Issue 3) - the actual active source
      // =========================================================================
      check("r38 f1 shake law: a cosmetic camera event does NOT re-fire on an "
          + "AUTO re-arm of a finished one-shot clip whose action state "
          + "persists (the persistent shake source: death re-fed ~0.28 trauma "
          + "every 0.3 s for the whole 2.5 s wait; stagger/knockdown the same)",
          anim.contains("if (this.autoRearmed && \"camera\".equals(var4.type)) {")
              && anim.contains("cameraAutoRearmsSuppressed++;")
              && anim.contains("this.autoRearmed = true;"),
          "");
      try {
         bf.gfx.DesignBridge db = new bf.gfx.DesignBridge();
         db.loadAll();
         // persistent hit_react (the STAGGER/HIT_REACTION window): exactly ONE
         // camera event, all later auto re-arms suppressed.
         bf.gfx.AnimRuntime.Player p = new bf.gfx.AnimRuntime.Player("vanguard_base_rig", db);
         int[] cams = {0};
         p.sink((evt, owner, clip, id) -> {
            if ("camera".equals(evt.type)) {
               cams[0]++;
            }
         });
         for (int tick = 0; tick < 120; tick++) {
            p.play("hit_react", 1.0F);
            p.advancePres(0.05);
         }
         check("r38 f2 live: 6 s of a persistent hit_react state fires exactly "
             + "ONE camera event (was: one every ~0.35 s re-arm - the "
             + "continuous melee/stagger/death shake)",
             cams[0] == 1 && bf.gfx.AnimRuntime.Player.cameraAutoRearmsSuppressed >= 1,
             "cameras=" + cams[0] + " suppressed=" + bf.gfx.AnimRuntime.Player.cameraAutoRearmsSuppressed);
         // a genuinely NEW action still fires its camera once (the law must
         // not eat real impacts)
         long before = bf.gfx.AnimRuntime.Player.cameraAutoRearmsSuppressed;
         p.play("parry", 1.0F);
         p.advancePres(0.2F);
         check("r38 f3 live: a NEW action (parry after hit_react) still fires "
             + "its camera event - only AUTO re-arms are suppressed",
             cams[0] == 2 && bf.gfx.AnimRuntime.Player.cameraAutoRearmsSuppressed == before,
             "cameras=" + cams[0]);
         // idle stability: 10 s, no input, no combat events - numerically zero
         bf.gfx.CameraFeedback cam = new bf.gfx.CameraFeedback();
         float[] out = new float[bf.gfx.CameraFeedback.O_LEN];
         boolean stable = true;
         for (int i = 0; i < 600; i++) {
            cam.integrate(1.0F / 60.0F, 0.0F, 0.0F, 0.0F, true, false, out);
            if (cam.trauma() != 0.0F || out[bf.gfx.CameraFeedback.O_SHAKE_X] != 0.0F
                || out[bf.gfx.CameraFeedback.O_SHAKE_Y] != 0.0F
                || out[bf.gfx.CameraFeedback.O_ROLL] != 0.0F) {
               stable = false;
            }
         }
         check("r38 f4 live: the idle camera is numerically stable for 10 s "
             + "(600 frames, no input, no trauma additions - the handoff's "
             + "idle regression)",
             stable, "trauma=" + cam.trauma());
      } catch (Throwable t) {
         check("r38 f2-f4 live: shake battery threw: " + t, false, "");
      }

      // =========================================================================
      // G. HOLES (Issue 4) - the never-meshed rim ring
      // =========================================================================
      check("r38 g1 rim law: the generation spiral extends ONE ring past the "
          + "load radius (radius+1) so the outermost VISIBLE ring's neighbors "
          + "can decorate+light and neighborsLit passes - the old spiral left "
          + "a permanent unmeshed see-through band at the load boundary",
          chunkMgr.contains("int r38r = this.radius + 1;"),
          "");
      try {
         World w = new World(1337L);
         ChunkManager cm = new ChunkManager(w, 2);
         for (int i = 0; i < 400; i++) {
            cm.update(0.5, 0.5);
         }
         // every chunk of the OLD radius (d^2 <= r^2+r) must now be LIT (their
         // +1 ring neighbors entered the spiral and lit too)
         int lit = 0;
         int oldSpiral = 0;
         for (Chunk ch : w.map.values()) {
            int dx = ch.cx;
            int dz = ch.cz;
            if (dx * dx + dz * dz <= 2 * 2 + 2) {
               oldSpiral++;
               if (ch.stage.ordinal() >= Chunk.Stage.LIT.ordinal()) {
                  lit++;
               }
            }
         }
         check("r38 g2 live: after streaming at radius 2 the whole old spiral "
             + "(d^2 <= r^2+r) reaches LIT - the rim ring meshes instead of "
             + "staying a see-through void band",
             oldSpiral > 0 && lit == oldSpiral,
             "lit=" + lit + "/" + oldSpiral);
      } catch (Throwable t) {
         check("r38 g2 live: rim battery threw: " + t, false, "");
      }

      // =========================================================================
      // H. TEXTURE QUALITY AUTHORITY (Issue 5)
      // =========================================================================
      String atlas = src("src/main/java/bf/gfx/Atlas.java");
      check("r38 h1 crisp owns the whole sampler: the CRISP tier resets the "
          + "anisotropy filter to 1.0 (applyMipmapSampling leaves aniso 8 on "
          + "all three arrays - the tier never fully owned the state before) "
          + "and the boot sampler-proof line reports aniso alongside mag/min",
          atlas.contains("GL45C.glTexParameterf(35866, 34046, 1.0F);")
              && atlas.contains("\" aniso=\" + aniso"),
          "");
      check("r38 h2 tier authority: applyTextureQualityLive re-applies the tier "
          + "to ALL THREE atlas arrays (terrain albedo + height + material), "
          + "which every atlas-sampling path inherits (item icons, HUD, "
          + "DesignBridge player/armor/mobs, held items)",
          atlas.contains("applyTextureQuality(a.albedoTex);")
              && atlas.contains("applyTextureQuality(a.heightTex);")
              && atlas.contains("applyTextureQuality(a.matTex);"),
          "");

      // =========================================================================
      // I. UI (Issues 6/7)
      // =========================================================================
      String invRml = src("src/main/resources/rmlui_prod/inventory.rml");
      String setRml = src("src/main/resources/rmlui_prod/settings.rml");
      String rmlUi = src("src/main/java/bf/ui/rml/RmlUi.java");
      String screens = src("src/main/java/bf/ui/prod/Screens.java");
      check("r38 i1 catalog grid: the creative catalog is a bounded multi-column "
          + "WRAP grid inside a 128dp scroll viewport with min-width:0 (was: "
          + "flex-wrap:nowrap, no bound, no clip - one ~5,750dp row running "
          + "off the framebuffer)",
          invRml.contains("height: 128dp; display: flex; flex-wrap: wrap; column-gap: 8dp; row-gap: 8dp; overflow-x: hidden; overflow-y: auto;")
              && invRml.contains("min-width: 0dp;")
              && !invRml.contains("flex-wrap: nowrap"),
          "");
      try {
         Method slotMap = Screens.class.getDeclaredMethod("slotMap", bf.game.ItemStack.class, int.class);
         slotMap.setAccessible(true);
         bf.game.ItemStack st = new bf.game.ItemStack(3, 1);
         Map<String, Object> catalogRow = (Map<String, Object>) slotMap.invoke(null, st, -1);
         Field selField = Screens.class.getDeclaredField("invSelected");
         selField.setAccessible(true);
         int restoreSel = selField.getInt(null);
         selField.setInt(null, 5);
         Map<String, Object> selRow = (Map<String, Object>) slotMap.invoke(null, st, 5);
         Map<String, Object> otherRow = (Map<String, Object>) slotMap.invoke(null, st, 4);
         boolean law = !((Boolean) catalogRow.get("sel"))
             && (Boolean) selRow.get("sel")
             && !((Boolean) otherRow.get("sel"));
         selField.setInt(null, restoreSel);
         check("r38 i2 live: the catalog sentinel (-1) can never read as "
             + "selected while nothing is selected (invSelected is -1 too - "
             + "all 90 catalog rows were 'selected' at once, the flashing "
             + "full-strip highlight), and a real selection is bounded to "
             + "exactly ONE slot",
             law, "catalog=" + catalogRow.get("sel") + " sel5=" + selRow.get("sel"));
      } catch (Throwable t) {
         check("r38 i2 live: slotMap battery threw: " + t, false, "");
      }
      check("r38 i3 settings bounds: the settings shell stays a bounded flex "
          + "column (max-width/max-height 100%) with the middle row owning the "
          + "clip (overflow:hidden) and the rows scrolling in the .st-scroll "
          + "viewport",
          setRml.contains("max-width: 100%") && setRml.contains("max-height: 100%")
              && setRml.contains("overflow: hidden") && setRml.contains("overflow-y: auto"),
          "");
      check("r38 i4 nUpdate bound: the native RmlUi update is gated on the SAME "
          + "law as render() (nothing RmlUi-owned visible -> skip; 150-190 ms "
          + "native stalls during pure gameplay in the R38 log) with a "
          + "one-frame grace and an evidence counter",
          rmlUi.contains("if (!stack.isEmpty() || consoleShown) {\n            uiIdleFrames = 0;\n            nUpdate(dt);")
              && rmlUi.contains("public long nUpdateSkipCount()"),
          "");
      check("r38 i5 overflow scan source: the RmlUi host exposes the scroll "
          + "diagnostics the settings/inventory overflow scans use "
          + "(debugScrollInfo + elementBox)",
          rmlUi.contains("debugScrollInfo") && rmlUi.contains("elementBox"),
          "");

      System.out.println("=== R38Checks complete ===");
   }
}
