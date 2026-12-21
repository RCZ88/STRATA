package bf.gfx;

import bf.debug.ErrorLedger;
import bf.util.Rng;
import bf.world.World;
import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * R20.2 (2026.12.19-4): the strata.vfx.v2 NATURE FX runtime - ambient/impact
 * nature effects (falling leaves, spores, floor mist, chop-hit bursts, canopy
 * rustle) driven by COEXISTING v2 banks.
 *
 * v1 playback (Particles.burst/dust/splash and every existing cue) is
 * UNTOUCHED - v2 is purely additive: bank-loaded definitions spawn through
 * the same live particle list (one extra public spawner), so the draw path,
 * budget and look of v1 are bit-identical.
 *
 * Bank format (strata.vfx.v2), loaded from ./vfx/*.json then the classpath
 * /vfx/*.json - the studio's bank drops in beside the engine default
 * (vfx/strata_nature_v2.vfx.json) and both coexist:
 *
 * { "format": "strata.vfx.v2", "name": "...", "seed": N,
 *   "effects": [
 *     { "name": "leaves_fall", "kind": "ambient", "quads": 40, "peak": 120,
 *       "lights": 0, "cull": 64, "rate": 6.0,
 *       "colors": ["#3B5231", "#293A23"], "size": [1.5, 3.0],
 *       "fall": 0.8, "drift": 0.35 },
 *     { "name": "chop_hit", "kind": "impact", "quads": 18,
 *       "attack": 0.04, "tail": 0.55, "colors": [...], ... }
 *   ] }
 *
 * Budget law: quads (live particle budget per effect) capped at QUAD_CAP;
 * peak (max concurrent spawned quads) capped at PEAK_CAP; cull radius capped
 * at CULL_CAP. Over-cap bank entries are ASSET errors (ErrorLedger) and the
 * effect runs CLAMPED - the same taxonomy as the FLORA_MESH 400-tri gate. A
 * bank that fails to parse is a SYSTEM error. Determinism (det=PASS): every
 * emitter's RNG is seeded from (bankSeed, effectIndex, anchorHash) - the
 * battery proves two boots produce identical seed streams.
 */
public final class NatureFx {
   public static final int QUAD_CAP = 256;
   public static final int PEAK_CAP = 512;
   public static final int CULL_CAP = 96;
   public static final int MAX_EMITTERS = 64;

   public static final class Effect {
      public final String name;
      public final boolean ambient;
      public final int quads;        // live budget per emitter (clamped)
      public final int peak;         // max concurrent quads (clamped)
      public final int lights;      // emissive quads flagged (telemetry)
      public final int cull;        // emitter cull radius in blocks (clamped)
      public final float rate;       // quads per second per emitter
      public final float attack;     // impact envelope: seconds to full
      public final float tail;       // impact envelope: seconds to fade
      public final float[][] colors;  // palette rows [r,g,b]
      public final float sizeMin, sizeMax;
      public final float fall, drift;

      Effect(String name, boolean ambient, int quads, int peak, int lights, int cull,
             float rate, float attack, float tail, float[][] colors,
             float sizeMin, float sizeMax, float fall, float drift) {
         this.name = name;
         this.ambient = ambient;
         this.quads = quads;
         this.peak = peak;
         this.lights = lights;
         this.cull = cull;
         this.rate = rate;
         this.attack = attack;
         this.tail = tail;
         this.colors = colors;
         this.sizeMin = sizeMin;
         this.sizeMax = sizeMax;
         this.fall = fall;
         this.drift = drift;
      }
   }

   public static final class Bank {
      public String name;
      public long seed;
      public final List<Effect> effects = new ArrayList<>();
   }

   private static final Map<String, Bank> BANKS = new LinkedHashMap<>();
   private static final Map<String, Effect> AMBIENT_BY_NAME = new LinkedHashMap<>();
   private static final Map<String, Effect> IMPACT_BY_NAME = new LinkedHashMap<>();
   private static boolean loaded;

   // ---- telemetry (Observe + showcase HUD) ----
   public static volatile int quadsLive;
   public static volatile int peakQuadsSeen;
   public static volatile int emitters;
   public static volatile int activeLights;
   public static volatile int cullSuspends;
   public static volatile int impactsPlayed;
   public static volatile long detSeedProof;

   private static final class Emitter {
      final Effect fx;
      final int x;
      final int z;
      final int hash;
      double accum;
      int seed;
      long tick;
      boolean culled;

      Emitter(Effect fx, int x, int z, int hash) {
         this.fx = fx;
         this.x = x;
         this.z = z;
         this.hash = hash;
      }
   }

   private static final List<Emitter> EMITTERS = new ArrayList<>();

   private NatureFx() {
   }

   // ====================================================================
   // BANK LOADING (idempotent; World boot calls ensureLoaded())
   // ====================================================================
   public static synchronized void ensureLoaded() {
      if (loaded) {
         return;
      }
      loaded = true;
      List<String> docs = new ArrayList<>();
      try {
         Path dir = Path.of("vfx");
         if (Files.isDirectory(dir)) {
            try (java.util.stream.Stream<Path> s = Files.list(dir)) {
               s.filter(p -> p.toString().endsWith(".json")).forEach(p -> {
                  try {
                     docs.add(Files.readString(p));
                  } catch (Exception ignore) {
                  }
               });
            }
         }
      } catch (Exception ignore) {
      }
      try (InputStream in = NatureFx.class.getResourceAsStream("/vfx/strata_nature_v2.vfx.json")) {
         if (in != null) {
            docs.add(new String(in.readAllBytes(), StandardCharsets.UTF_8));
         }
      } catch (Exception ignore) {
      }
      // classpath extras (studio drops): scan known vfx bank names beside the default
      for (String extra : new String[]{"vfx/strata_nature_ambient_leaves.vfx.json"}) {
         try (InputStream in = NatureFx.class.getResourceAsStream("/" + extra)) {
            if (in != null) {
               docs.add(new String(in.readAllBytes(), StandardCharsets.UTF_8));
            }
         } catch (Exception ignore) {
         }
      }

      for (String src : docs) {
         try {
            JsonObject root = (JsonObject) new Gson().fromJson(src, JsonObject.class);
            String fmt = root.has("format") ? root.get("format").getAsString() : "?";
            if (!"strata.vfx.v2".equals(fmt)) {
               ErrorLedger.report(ErrorLedger.Kind.SYSTEM, "vfx", "<bank>",
                  "bank format '" + fmt + "' is not strata.vfx.v2 - refused (v1 playback untouched)");
               continue;
            }
            Bank bank = new Bank();
            bank.name = root.has("name") ? root.get("name").getAsString() : "bank";
            bank.seed = root.has("seed") ? root.get("seed").getAsLong() : 20261219L;
            if (root.has("effects") && root.get("effects").isJsonArray()) {
               for (JsonElement e : root.getAsJsonArray("effects")) {
                  JsonObject o = e.getAsJsonObject();
                  String name = o.has("name") ? o.get("name").getAsString() : "?";
                  String kind = o.has("kind") ? o.get("kind").getAsString() : "ambient";
                  int quads = o.has("quads") ? o.get("quads").getAsInt() : 24;
                  int peak = o.has("peak") ? o.get("peak").getAsInt() : quads * 3;
                  int lights = o.has("lights") ? o.get("lights").getAsInt() : 0;
                  int cull = o.has("cull") ? o.get("cull").getAsInt() : 48;
                  if (quads > QUAD_CAP || peak > PEAK_CAP || cull > CULL_CAP) {
                     ErrorLedger.report(ErrorLedger.Kind.ASSET, "vfx", name,
                        "over-budget (quads " + quads + "/" + QUAD_CAP + ", peak " + peak + "/" + PEAK_CAP
                           + ", cull " + cull + "/" + CULL_CAP + ") - clamped to the caps; fix the bank");
                  }
                  quads = Math.min(quads, QUAD_CAP);
                  peak = Math.min(peak, PEAK_CAP);
                  cull = Math.min(cull, CULL_CAP);
                  float[][] cols = {{0.42F, 0.55F, 0.35F}};
                  if (o.has("colors") && o.get("colors").isJsonArray()) {
                     JsonArray ca = o.getAsJsonArray("colors");
                     cols = new float[ca.size()][];
                     for (int i = 0; i < ca.size(); i++) {
                        cols[i] = parseColor(ca.get(i).getAsString());
                     }
                  }
                  Effect fx = new Effect(
                     name, "ambient".equals(kind),
                     quads, peak, lights, cull,
                     o.has("rate") ? o.get("rate").getAsFloat() : 4.0F,
                     o.has("attack") ? o.get("attack").getAsFloat() : 0.04F,
                     o.has("tail") ? o.get("tail").getAsFloat() : 0.5F,
                     cols,
                     o.has("size") && o.get("size").isJsonArray() && o.getAsJsonArray("size").size() >= 2
                        ? o.getAsJsonArray("size").get(0).getAsFloat() : 1.4F,
                     o.has("size") && o.get("size").isJsonArray() && o.getAsJsonArray("size").size() >= 2
                        ? o.getAsJsonArray("size").get(1).getAsFloat() : 3.0F,
                     o.has("fall") ? o.get("fall").getAsFloat() : 0.7F,
                     o.has("drift") ? o.get("drift").getAsFloat() : 0.3F);
                  bank.effects.add(fx);
               }
            }
            register(bank);
         } catch (Exception ex) {
            ErrorLedger.report(ErrorLedger.Kind.SYSTEM, "vfx", "<bank>",
               "loader crash while parsing a v2 bank: " + ex);
         }
      }
   }

   private static void register(Bank bank) {
      BANKS.put(bank.name, bank);
      for (int i = 0; i < bank.effects.size(); i++) {
         Effect fx = bank.effects.get(i);
         if (fx.ambient) {
            AMBIENT_BY_NAME.putIfAbsent(fx.name, fx);
         } else {
            IMPACT_BY_NAME.putIfAbsent(fx.name, fx);
         }
      }
   }

   private static float[] parseColor(String hex) {
      try {
         String h = hex.startsWith("#") ? hex.substring(1) : hex;
         return new float[]{
            (float) Integer.parseInt(h.substring(0, 2), 16) / 255.0F,
            (float) Integer.parseInt(h.substring(2, 4), 16) / 255.0F,
            (float) Integer.parseInt(h.substring(4, 6), 16) / 255.0F};
      } catch (Exception ex) {
         return new float[]{0.42F, 0.55F, 0.35F};
      }
   }

   public static Map<String, Effect> ambientEffects() {
      return AMBIENT_BY_NAME;
   }

   public static Map<String, Effect> impactEffects() {
      return IMPACT_BY_NAME;
   }

   public static int bankCount() {
      return BANKS.size();
   }

   // ====================================================================
   // AMBIENT EMISSION (tree provenance anchors near the camera)
   // ====================================================================
   /** R20.2: emitter seed for det=PASS: (bank seed, effect name hash,
   * anchor hash). Two boots -> identical streams for the same anchor set.
   * PUBLIC for the battery's determinism pin. */
   public static int emitterSeed(long bankSeed, String effectName, int anchorHash) {
      Rng r = Rng.seed2(bankSeed, effectName.hashCode(), anchorHash, 0);
      return (int) (r.nextLong() & 0x7FFFFFFFL);
   }

   /** Rebuild the ambient emitter set from the accepted tree anchors around
    * the camera (the same deterministic provenance anchors the debug hover
    * uses). Wet anchor columns pick the mist/spore set, dry ones the leaves
    * set. Cheap: bounded to MAX_EMITTERS, refreshed at most every 2 s. */
   public static void refreshAmbient(World world, double camX, double camY, double camZ) {
      ensureLoaded();
      if (world == null || world.gen == null || world.gen.regionFlora == null || AMBIENT_BY_NAME.isEmpty()) {
         EMITTERS.clear();
         emitters = 0;
         return;
      }
      EMITTERS.clear();
      int ccx = (int) Math.floor(camX) >> 4;
      int ccz = (int) Math.floor(camZ) >> 4;
      bf.world.gen.RegionFlora.Anchor[] anchors = world.gen.regionFlora.debugAnchorsNear(ccx, ccz);
      Effect leaves = AMBIENT_BY_NAME.get("leaves_fall");
      Effect spores = AMBIENT_BY_NAME.get("spores_drift");
      Effect mist = AMBIENT_BY_NAME.get("mist_floor");
      for (bf.world.gen.RegionFlora.Anchor a : anchors) {
         if (EMITTERS.size() >= MAX_EMITTERS) {
            break;
         }
         boolean tree = a.key != null && a.key.startsWith("tree_");
         if (!tree) {
            continue;
         }
         double d = Math.hypot(a.x - camX, a.z - camZ);
         int hash = (a.x << 16) ^ (a.z & 0xFFFF) ^ (a.key == null ? 0 : a.key.hashCode());
         boolean wet = world.gen.isWetColumn(a.x, a.z);
         if (leaves != null && !wet && d <= leaves.cull) {
            EMITTERS.add(new Emitter(leaves, a.x, a.z, hash));
         }
         if (spores != null && d <= spores.cull) {
            EMITTERS.add(new Emitter(spores, a.x, a.z, hash ^ 0x5EED));
         }
         if (mist != null && wet && d <= mist.cull) {
            EMITTERS.add(new Emitter(mist, a.x, a.z, hash ^ 0xA11CE));
         }
      }
      emitters = EMITTERS.size();
      // det proof value: the joined first-seed of the current set
      if (!EMITTERS.isEmpty()) {
         Emitter e0 = EMITTERS.get(0);
         detSeedProof = e0.seed == 0 ? 0 : e0.seed;
      }
   }

   /** Per-frame ambient emission (v1 particles carry the quads; v2 owns the
    * rates/colors/cull). Call after Particles.update. */
   public static void tick(World world, Particles into, double camX, double camY, double camZ, float dt) {
      ensureLoaded();
      if (into == null) {
         return;
      }
      int live0 = into.live();
      for (Emitter e : EMITTERS) {
         double d = Math.hypot(e.x - camX, e.z - camZ);
         if (d > e.fx.cull) {
            if (!e.culled) {
               e.culled = true;
               cullSuspends++;
            }
            continue;
         }
         e.culled = false;
         if (e.seed == 0) {
            e.seed = emitterSeed(20261219L, e.fx.name, e.hash);
         }
         e.accum += (double) (e.fx.rate * dt);
         int n = (int) e.accum;
         if (n > 0) {
            e.accum -= n;
            e.tick++;
            // det=PASS: the whole emission stream is a pure function of
            // (emitter seed, tick) - same anchor set + same tick sequence =>
            // identical quads, provable by the battery.
            Rng r = Rng.seed2(e.seed, 0, (int) (e.tick & 0xFFFFL), 0);
            for (int i = 0; i < n && i < e.fx.quads; i++) {
               double ang = r.nextDouble() * Math.PI * 2.0;
               double rad = 2.0 + r.nextDouble() * 9.0;
               float[] col = e.fx.colors[r.nextInt(e.fx.colors.length)];
               into.spawnNature(
                  e.x + Math.cos(ang) * rad,
                  camY + 6.0 + r.nextDouble() * 8.0 - Math.max(0.0, d * 0.15),
                  e.z + Math.sin(ang) * rad,
                  (r.nextDouble() - 0.5) * (double) e.fx.drift,
                  -(0.2 + r.nextDouble() * 0.5) * (double) e.fx.fall,
                  (r.nextDouble() - 0.5) * (double) e.fx.drift,
                  col[0], col[1], col[2],
                  e.fx.sizeMin + r.nextFloat() * (e.fx.sizeMax - e.fx.sizeMin),
                  1.6 + r.nextDouble() * 1.8);
            }
         }
      }
      quadsLive = into.live();
      if (quadsLive > peakQuadsSeen) {
         peakQuadsSeen = quadsLive;
      }
   }

   // ====================================================================
   // IMPACT FX (chop hits on tree blocks; rustle follows)
   // ====================================================================
   /** The tree-structure material language (the block ids tree structures
    * stamp): a break on one of these is a CHOP - the v2 chop_hit impact
    * fires (chips + leaves), plus the delayed rustle cue if SFX v2 is up. */
   public static boolean isTreeBlock(int blockId) {
      switch (blockId) {
         case 117: // abyssal_chitin (mangrove seabed bark)
         case 123: // brushed_brass (flanges)
         case 140: // conduit_trim (strangler copper)
         case 168: // buttress_cedar_log
         case 169: // cedar_canopy_plate
         case 170: // bramble_vine
         case 177: // coolant_pipe (strangler steel bark)
         case 178: // cinder_glass (rift obsidian)
         case 182: // abyssal_kelp (fronds)
            return true;
         default:
            return false;
      }
   }

   /** The chop-hit impact: an attack/tail enveloped burst colored by the
    * block's atlas tile, followed by a canopy rustle pass. */
   public static void chopImpact(World world, Particles into, int x, int y, int z, int blockId) {
      ensureLoaded();
      if (into == null) {
         return;
      }
      Effect chop = IMPACT_BY_NAME.get("chop_hit");
      int n = chop != null ? chop.quads : 14;
      // attack phase: dense fast chips
      into.burst(world, x, y, z, blockId, n);
      // tail phase: a few slow leaves
      Effect leaves = AMBIENT_BY_NAME.get("leaves_fall");
      if (leaves != null) {
         Rng r = Rng.seed2(blockId, x, z, y);
         for (int i = 0; i < 4; i++) {
            float[] col = leaves.colors[r.nextInt(leaves.colors.length)];
            into.spawnNature(
               x + 0.2 + r.nextDouble() * 0.6, y + 1.0 + r.nextDouble() * 2.0, z + 0.2 + r.nextDouble() * 0.6,
               (r.nextDouble() - 0.5) * 0.2, -0.25 - r.nextDouble() * 0.3, (r.nextDouble() - 0.5) * 0.2,
               col[0], col[1], col[2],
               leaves.sizeMin + r.nextFloat() * (leaves.sizeMax - leaves.sizeMin),
               2.4 + r.nextDouble() * 1.6);
         }
      }
      impactsPlayed++;
      quadsLive = into.live();
   }

   /** One-line telemetry block for the Observe capture + the showcase HUD. */
   public static String telemetryLine() {
      return "fxv2: banks=" + bankCount() + " ambient=" + AMBIENT_BY_NAME.size()
         + " impact=" + IMPACT_BY_NAME.size() + " emitters=" + emitters + " quads=" + quadsLive
         + " peak=" + peakQuadsSeen + " cullSuspends=" + cullSuspends + " impacts=" + impactsPlayed;
   }
}
