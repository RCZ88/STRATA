package bf.debug;

import com.google.gson.Gson;
import com.google.gson.JsonObject;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * W1 DETERMINISTIC SCENE RUNNER (A5's hook D; --observe-scene=&lt;path&gt;).
 *
 * Contract: run ONE scene under the real renderer with a FIXED seed, force a
 * known clip on a known boxmodel entity, advance exactly N sim ticks, then
 * capture one frame through the observe hooks and exit(0).
 *
 * The scene document (gson JSON, all keys optional):
 *   {
 *     "name":      "kiln_bash",            // capture dir name
 *     "seed":      1337,                   // fixed world seed
 *     "ticks":     120,                    // sim ticks to advance (20 TPS)
 *     "frames":    900,                    // hard frame cap (safety stop)
 *     "entity":    "kiln_warden",          // boxmodel entity to spawn
 *     "clip":      "shield_bash",          // clip forced on that entity
 *     "thirdPerson": false,                // render the TP body path
 *     "spawn":     [x, y, z]                // absolute spawn (default: 5m south of player)
 *   }
 *
 * Determinism chain: the seed is forced BEFORE the world is created (Main
 * consults seed() after parsing args), the entity is spawned at a fixed
 * coordinate, the forced clip resets the entity's clip cursor (BoxmodelMob
 * honors Observe.ENABLED + observeForcedClip - one branch), and the capture
 * happens at the FIRST frame boundary after the tick target. The clip-event
 * record then proves the dispatcher is wired: the forced clip (kiln_warden
 * shield_bash) carries a KNOWN schedule of 4 events, so an EMPTY record can
 * only mean "unwired", never "no events authored".
 *
 * Law 7: everything below runs off the hot path except onSimTick(), which is
 * one predictable branch per sim tick, and the runner only exists while
 * ENABLED is true (set right here, in onBoot).
 */
public final class ObserveScene {
   private static boolean active;
   private static long seedOverride = 1337L;
   private static int targetTicks = 120;
   private static int frameCap = 900;
   private static String entityKey;
   private static String forcedClip;
   private static boolean thirdPerson;
   /** G1 pin: the held item for this capture - an int id (block < 1000 /
    * tool-item >= 1000) or an item KEY string resolved at boot. -1 = no pin
    * (the runner then reports whatever the save/kit actually holds). */
   private static int heldPinId = -1;
   private static String heldPinKey;
   private static double[] spawnAt;
   private static double[] spawnPlayerRel;
   private static String sceneName = "scene";
   private static String scenePath;
   private static int ticksDone;
   private static boolean captured;
   private static boolean finished;
   private static int eventsAuthored = -1;
   private static int entityId;
   // ---- W2 (SEAM-5 / A2 / A5-T4 scene controls) ----
   /** "dodge" | "light_attack" | "heavy_attack" | "guard" - fired through
    * the REAL PlayerActions/Player APIs at playerActionAtTick (never a
    * synthetic state write), so the capture exercises the live action
    * pipeline: CombatClock dodge (400 ms, i-frames 100-300), the FSM
    * attack, the guard state. */
   private static String playerAction;
   private static int playerActionAtTick = 2;
   /** the weapon key for FSM attack actions (the live engine requires a
    * family weapon for tryStartLight/tryStartCharged; cutter_blade is a
    * canon HEAD that attacks through the legacy swing - the runner fires
    * the FSM only when this key has a family). */
   private static String playerWeaponKey = "crucible_vacuum_forge";
   /** probe-only PLAYER clip forcing (the same deterministic discipline as
    * the mob forced clip): forces the TP body + the AnimRuntime player lane
    * onto one rig clip regardless of action state. "attack" resolves via
    * TP_CLIP_ALIASES exactly like a live attack. */
   private static String forcedPlayerClip;
   /** stage blocks placed at boot (deterministic staging cells for water /
    * kit captures): [{"block": "<key>", "at": [x,y,z]}, ...]. */
   private static String[] stageBlockKeys;
   private static int[][] stageBlockAt;
   private static boolean[] stageBlockRel;
   private static String playerActionResult = "none";
   private static bf.entity.Player lastPlayer;

   private ObserveScene() {
   }

   public static void configure(String[] var0) {
      for (int var1 = 0; var1 < var0.length; var1++) {
         String var2 = var0[var1];
         if (var2.startsWith("--observe-scene=")) {
            scenePath = var2.substring("--observe-scene=".length());
            active = true;
         } else if (var2.startsWith("--observe-out=")) {
            outRoot = var2.substring("--observe-out=".length());
         }
      }

      if (active && scenePath != null) {
         try {
            String var3 = Files.readString(Path.of(scenePath));
            JsonObject var4 = new Gson().fromJson(var3, JsonObject.class);
            if (var4.has("name")) {
               sceneName = var4.get("name").getAsString();
            }

            if (var4.has("seed")) {
               seedOverride = var4.get("seed").getAsLong();
            }

            if (var4.has("ticks")) {
               targetTicks = Math.max(1, var4.get("ticks").getAsInt());
            }

            if (var4.has("frames")) {
               frameCap = Math.max(10, var4.get("frames").getAsInt());
            }

            if (var4.has("entity")) {
               entityKey = var4.get("entity").getAsString();
            }

            if (var4.has("clip")) {
               forcedClip = var4.get("clip").getAsString();
            }

            if (var4.has("thirdPerson")) {
               thirdPerson = var4.get("thirdPerson").getAsBoolean();
            }

            if (var4.has("playerAction")) {
               playerAction = var4.get("playerAction").getAsString();
            }

            if (var4.has("playerActionAtTick")) {
               playerActionAtTick = Math.max(1, var4.get("playerActionAtTick").getAsInt());
            }

            if (var4.has("playerWeapon")) {
               playerWeaponKey = var4.get("playerWeapon").getAsString();
            }

            if (var4.has("playerClip")) {
               forcedPlayerClip = var4.get("playerClip").getAsString();
            }

            if (var4.has("stage") && var4.get("stage").isJsonArray()) {
               com.google.gson.JsonArray st = var4.getAsJsonArray("stage");
               stageBlockKeys = new String[st.size()];
               stageBlockAt = new int[st.size()][];
               stageBlockRel = new boolean[st.size()];

               for (int si = 0; si < st.size(); si++) {
                  com.google.gson.JsonObject so = st.get(si).getAsJsonObject();
                  stageBlockKeys[si] = so.has("block") ? so.get("block").getAsString() : null;
                  if (so.has("atPlayer") && so.get("atPlayer").isJsonArray() && so.get("atPlayer").getAsJsonArray().size() == 3) {
                     // player-relative staging: x/z offset from the live spawn,
                     // y offset from the SURFACE (spawn terrain is
                     // seed-dependent - an absolute Y would be a guess).
                     stageBlockRel[si] = true;
                     stageBlockAt[si] = new int[]{
                        so.get("atPlayer").getAsJsonArray().get(0).getAsInt(),
                        so.get("atPlayer").getAsJsonArray().get(1).getAsInt(),
                        so.get("atPlayer").getAsJsonArray().get(2).getAsInt()
                     };
                  } else if (so.has("at") && so.get("at").isJsonArray() && so.get("at").getAsJsonArray().size() == 3) {
                     stageBlockAt[si] = new int[]{
                        so.get("at").getAsJsonArray().get(0).getAsInt(),
                        so.get("at").getAsJsonArray().get(1).getAsInt(),
                        so.get("at").getAsJsonArray().get(2).getAsInt()
                     };
                  }
               }
            }

            if (var4.has("held")) {
               // number = raw id (block < 1000 / item >= 1000); string = item key
               if (var4.get("held").isJsonPrimitive() && var4.get("held").getAsJsonPrimitive().isNumber()) {
                  heldPinId = var4.get("held").getAsInt();
               } else if (var4.get("held").isJsonPrimitive() && var4.get("held").getAsJsonPrimitive().isString()) {
                  heldPinKey = var4.get("held").getAsString();
               }
            }

            if (var4.has("spawn") && var4.get("spawn").isJsonArray()
               && var4.get("spawn").getAsJsonArray().size() == 3) {
               spawnAt = new double[]{
                  var4.get("spawn").getAsJsonArray().get(0).getAsDouble(),
                  var4.get("spawn").getAsJsonArray().get(1).getAsDouble(),
                  var4.get("spawn").getAsJsonArray().get(2).getAsDouble()
               };
            }

            // W2: PLAYER-RELATIVE entity spawn (dx, dy, dz from the live
            // spawn point) - the deterministic spawn coordinate is
            // seed-dependent, and connect gates need exact distances.
            if (var4.has("spawnPlayer") && var4.get("spawnPlayer").isJsonArray()
               && var4.get("spawnPlayer").getAsJsonArray().size() == 3) {
               spawnPlayerRel = new double[]{
                  var4.get("spawnPlayer").getAsJsonArray().get(0).getAsDouble(),
                  var4.get("spawnPlayer").getAsJsonArray().get(1).getAsDouble(),
                  var4.get("spawnPlayer").getAsJsonArray().get(2).getAsDouble()
               };
            }
         } catch (Throwable var5) {
            System.err.println("[observe-scene] FAILED to load scene spec '" + scenePath + "': " + var5
               + " - fix the scene document and retry (the runner will not invent a scene).");
            System.exit(2);
         }

         System.out.println("[observe-scene] spec=" + scenePath + " name=" + sceneName + " seed=" + seedOverride
            + " ticks=" + targetTicks + " entity=" + entityKey + " clip=" + forcedClip + " tp=" + thirdPerson);
      }
   }

   public static boolean active() {
      return active;
   }

   public static long seed() {
      return seedOverride;
   }

   private static String outRoot = "observe_captures";

   /** called from Main after the world/player/renderer/mobs exist, right
    * before the first frame of the main loop. */
   public static void onBoot(
      bf.world.World var0, bf.entity.MobManager var1, bf.entity.Player var2,
      bf.gfx.Renderer var3, bf.game.GameState var4
   ) {
      Observe.ENABLED = true;
      // D0.5: the boundary reads the camera feel channels (trauma/fovKick/
      // roll) + hit-stop straight off the live GameState (primitive reads).
      Observe.bindState(var4);
      // W2 (SEAM-5 gate): the boundary also reads the player action channels
      // (iframes/dodgeTicks) - the dodge capture proves i-frames are live
      // ONLY 100-300 ms of the 400 ms dodge.
      Observe.bindPlayer(var2);
      lastPlayer = var2;
      var3.thirdPerson = thirdPerson;
      // W2 capture hermeticity: all captures share the world DB, and a
      // previous run's combat can leave the player mid-air/afar in the save
      // (measured: a re-run booted falling from y=78 to 53). Pin EVERY
      // capture boot to the canonical fresh-spawn position and zero the
      // autosave at its re-arm SOURCE (SimSettings re-arms state.autosaveSec
      // in the tick loop, so setting only the state field leaks saves).
      if (var4 != null && var2 != null) {
         var2.px = var2.x = var4.spawnX;
         var2.py = var2.y = var4.spawnY;
         var2.pz = var2.z = var4.spawnZ;
         var2.vx = 0.0;
         var2.vy = 0.0;
         var2.vz = 0.0;
         bf.game.SimSettings.autosaveSec = 0;
         var4.autosaveSec = 0;
      }
      // W2: probe-only player clip forcing (null = live action state drives).
      var3.forcePlayerClipForProbe(forcedPlayerClip);
      // W2 capture hygiene: a deterministic capture run never writes a save
      // (the staged cells + pinned hotbar are probe state, not player state).
      if (var4 != null) {
         var4.autosaveSec = 0;
      }

      // W2: deterministic staging cells (water pools, kit carriers, ...) -
      // placed at boot through the SAME setBlock the game uses, so the
      // mesh/fluid dirty path runs live. atPlayer entries resolve against
      // the live spawn + the surface (seed-dependent terrain).
      if (stageBlockKeys != null && var0 != null) {
         for (int si = 0; si < stageBlockKeys.length; si++) {
            if (stageBlockKeys[si] == null || stageBlockAt[si] == null) {
               continue;
            }

            int sx;
            int sy;
            int sz;
            if (si < stageBlockRel.length && stageBlockRel[si]) {
               sx = (int) Math.floor(var2.x) + stageBlockAt[si][0];
               sz = (int) Math.floor(var2.z) + stageBlockAt[si][2];
               int surf = surfaceYOf(var0, sx, sz);
               sy = (surf >= 0 ? surf : (int) Math.floor(var2.y)) + 1 + stageBlockAt[si][1];
            } else {
               sx = stageBlockAt[si][0];
               sy = stageBlockAt[si][1];
               sz = stageBlockAt[si][2];
            }

            int sbId = bf.game.Blocks.idOf(stageBlockKeys[si]);
            if (sbId > 0) {
               var0.setBlock(sx, sy, sz, sbId, true);
               System.out.println("[observe-scene] staged '" + stageBlockKeys[si] + "' (id " + sbId + ") at (" + sx + "," + sy + "," + sz + ")");
            } else {
               System.err.println("[observe-scene] stage block '" + stageBlockKeys[si] + "' does not resolve - skipped");
            }
         }
      }

      // G1: pin the held item so the capture is save-state-independent. The
      // pin is LOSSLESS (Zero-loss inventory law): select the hotbar slot
      // that already holds it, else the first EMPTY slot; never overwrite a
      // stack. Main publishes player.heldItemId from the selected slot each
      // tick, so the pin needs no direct player mutation.
      if (heldPinId > 0 || heldPinKey != null) {
         int varPin = heldPinId;
         if (heldPinKey != null) {
            int varKey = var4 != null ? bf.game.ItemRegistry.get().resolve(heldPinKey) : 0;
            if (varKey > 0) {
               varPin = varKey;
            } else {
               System.err.println("[observe-scene] held key '" + heldPinKey + "' does not resolve - the capture runs with whatever the save holds");
            }
         }

         if (varPin > 0 && var4 != null) {
            int varSlot = -1;
            int varEmpty = -1;

            for (int varI = 0; varI < bf.game.PlayerInventory.HOTBAR; varI++) {
               int varAt = var4.inventory.heldId(varI);
               if (varAt == varPin) {
                  varSlot = varI;
                  break;
               }

               if (varEmpty < 0 && varAt == 0) {
                  varEmpty = varI;
               }
            }

            if (varSlot >= 0) {
               var4.slot = varSlot;
            } else if (varEmpty >= 0) {
               var4.inventory.setHotbar(varEmpty, varPin, 1);
               var4.slot = varEmpty;
            } else {
               System.err.println("[observe-scene] hotbar full and does not hold id " + varPin + " - refusing the lossless pin (no overwrite)");
            }

            if (var2 != null) {
               var2.heldItemId = var4.inventory.heldId(var4.slot);
            }
         }
      }

      // spawn the scene entity at a fixed spot: 5 m IN FRONT of the
      // deterministic player spawn (player yaw 0 faces -Z, Player.java:199)
      // or the spec's absolute coordinate
      double var5;
      double var7;
      double var9;
      if (spawnAt != null) {
         var5 = spawnAt[0];
         var7 = spawnAt[1];
         var9 = spawnAt[2];
      } else if (spawnPlayerRel != null) {
         var5 = var2.x + spawnPlayerRel[0];
         var7 = var2.y + spawnPlayerRel[1];
         var9 = var2.z + spawnPlayerRel[2];
      } else {
         var5 = var2.x + 0.5;
         var7 = var2.y + 1.0;
         var9 = var2.z - 5.0;
      }

      bf.entity.Mob var13 = null;
      if (entityKey != null && !entityKey.isEmpty()) {
         var13 = var1.spawnMobById(entityKey, var0, var5, var7, var9);
         if (!(var13 instanceof bf.entity.BoxmodelMob)) {
            System.err.println("[observe-scene] entity '" + entityKey + "' is not a spawnable BoxmodelMob - "
               + "fix the scene document's \"entity\" key (known good: kiln_warden).");
            System.exit(2);
         }

         bf.entity.BoxmodelMob var11 = (bf.entity.BoxmodelMob)var13;
         if (forcedClip != null && !forcedClip.isEmpty()) {
            var11.observeForcedClip = forcedClip;
         }

         entityId = System.identityHashCode(var11);

         // honest ground truth for the "unwired vs no-events" distinction: the
         // number of events the forced clip AUTHORS (read from the parsed rig).
         bf.gfx.DesignBridge.Model var12 = var3.designBridge.mobModel(var11.modelKey());
         if (forcedClip != null && var12 != null && var12.clips.containsKey(forcedClip)) {
            eventsAuthored = var12.clips.get(forcedClip).events.size();
         }
      }

      System.out.println("[observe-scene] booted: entity=" + entityKey + (var13 != null ? " (id " + entityId + ")" : "")
         + " at (" + var5 + ", " + var7 + ", " + var9 + ")"
         + (forcedClip != null ? " forcedClip=" + forcedClip : "")
         + " eventsAuthored=" + eventsAuthored
         + (playerAction != null ? " playerAction=" + playerAction + "@tick" + playerActionAtTick : "")
         + (forcedPlayerClip != null ? " forcedPlayerClip=" + forcedPlayerClip : "")
         + " -> run " + targetTicks + " ticks, capture, exit 0");
   }

   private static int surfaceYOf(bf.world.World w, int x, int z) {
      for (int y = 255; y > 0; y--) {
         int b = w.getBlock(x, y, z);
         if (b > 0 && bf.game.Blocks.solid(b)) {
            return y;
         }
      }

      return -1;
   }

   /** one predictable branch per sim tick (Main's 20 TPS accumulator). */
   public static void onSimTick() {
      if (!finished) {
         ticksDone++;
         // W2: fire the scene's player action ONCE at its tick, through the
         // REAL action APIs (never a synthetic state write). The branch is
         // one predictable test; ticksDone only crosses the target once.
         if (playerAction != null && ticksDone == playerActionAtTick) {
            playerActionResult = firePlayerAction();
            System.out.println("[observe-scene] playerAction '" + playerAction + "' at tick " + ticksDone
               + " -> " + playerActionResult);
         }
      }
   }

   private static String firePlayerAction() {
      bf.entity.Player p = lastPlayer;
      if (p == null) {
         return "no-player";
      } else {
         switch (playerAction) {
            case "dodge":
               // forward roll (player faces -Z at yaw 0) - the full live path:
               // Player.dodge -> CombatClock (400 ms, i-frames 100-300 ms)
               return p.actions.tryDodge(p, 0.0, -1.0) ? "roll" : "rejected";
            case "backstep":
               return p.actions.tryDodge(p, 0.0, 0.0) ? "backstep" : "rejected";
            case "water_lunge":
               // R19 W3 (C1): the fifth movement verb — a dive-capable rig
               // (bathysphere 4pc / O2 cell) promotes the water dodge into
               // the 3D WATER LUNGE; a bare rig keeps the dash-stroke.
               return p.actions.tryWaterLunge(p, 0.0, -1.0) ? "water_lunge" : "rejected";
            case "light_attack":
               bf.game.AttackDefs.Def d = p.actions.tryStartLight(p, playerWeaponKey, false, false);
               return d != null ? "light(" + d.id + ")" : "rejected(" + playerWeaponKey + " has no family chain)";
            case "heavy_attack":
               bf.game.AttackDefs.Def d2 = p.actions.tryStartCharged(p, playerWeaponKey, 30);
               return d2 != null ? "charged(" + d2.id + ")" : "rejected(" + playerWeaponKey + ")";
            case "guard":
               return p.actions.tryGuard(p, 1.0) ? "guard" : "rejected";
            case "swing":
               // the legacy swing path (the only attack a held canon HEAD
               // like cutter_blade can fire in the live engine)
               p.startSwing();
               return "swing(legacy)";
            default:
               return "unknown-action";
         }
      }
   }

   /** called at the END of every observe frame boundary: arms the capture on
    * the frame after the tick target, then flushes and exits on the NEXT
    * boundary (capture first, exit second - exit 0). */
   static void onBoundaryEnd(bf.gfx.Renderer var0) {
      if (finished || !captured && ticksDone < targetTicks) {
         if (Observe.framesObserved() < frameCap) {
            return;
         }
      }

      if (!captured) {
         // tick target (or frame cap) reached: arm the readback for THIS
         // boundary's frame - it already rendered, the framebuffer is final.
         Observe.armCapture();
         captured = true;
         return;
      }

      // the capture tile is in the ring: flush + exit 0
      finished = true;
      Path var1 = Path.of(outRoot, sceneName);
      Observe.flush(var1, "deterministic scene '" + sceneName + "' (seed " + seedOverride + ", "
         + ticksDone + " ticks, forced clip '" + forcedClip + "' on " + entityKey
         + " id " + entityId + ", eventsAuthored=" + eventsAuthored
         + (playerAction != null ? ", playerAction='" + playerAction + "'->" + playerActionResult : "")
         + (forcedPlayerClip != null ? ", forcedPlayerClip='" + forcedPlayerClip + "'" : "")
         + ")");
      System.out.println("[observe-scene] capture written to " + var1.toAbsolutePath()
         + " (frames=" + Observe.framesObserved() + ", clipEvents=" + eventsRecorded()
         + ", eventsAuthored=" + eventsAuthored + ") - exiting 0");
      System.exit(0);
   }

   static long eventsRecorded() {
      // visible to the log line without exposing the ring internals
      return clipEventCount();
   }

   static long clipEventCount() {
      return Observe.evCount;
   }
}
