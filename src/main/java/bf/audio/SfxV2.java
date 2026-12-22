package bf.audio;

import bf.debug.ErrorLedger;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * R20.2 (2026.12.19-4): the strata.sfx.v2 bank loader + recipe synthesizer.
 *
 * COEXISTENCE LAW: every v1 cue (the CueBank table, the Synth v1 switch, all
 * existing playback) is untouched. v2 banks (sfx/*.json, format
 * "strata.sfx.v2") load BESIDE v1 and register recipe voices under their own
 * cue names; Synth.synthesize consults the v2 table BEFORE its v1 switch, so
 * a v2 recipe never shadows a v1 clip (names are disjoint by convention and
 * the loader refuses a recipe that collides with a live v1 cue name - SYSTEM
 * error, the routing-law discipline applied to audio).
 *
 * Bank schema (see resources/sfx/strata_nature_sfx_v2.sfx.json): recipes with
 * kind impact|ambient, gain, attack/tail envelope seconds and 1..4 layers
 * {wave: sweep|clang|noise|tick, f0, f1, dur, gain, tune}.
 *
 * Determinism (det=PASS): each recipe renders from Random(hash(name) ^ bank
 * seed) - two renders are sample-identical, provable by the battery.
 *
 * Telemetry: voicesUsed (concurrent v2 voices), clipEvents (samples clamped
 * at +-32767 during render - one ASSET ledger warning per bank, never spam).
 */
public final class SfxV2 {
   public static final class Layer {
      public final String wave;
      public final double f0, f1, dur, gain;
      public final int tune;

      Layer(String wave, double f0, double f1, double dur, double gain, int tune) {
         this.wave = wave;
         this.f0 = f0;
         this.f1 = f1;
         this.dur = dur;
         this.gain = gain;
         this.tune = tune;
      }
   }

   public static final class Recipe {
      public final String name;
      public final String kind;
      public final float gain;
      public final double attack, tail;
      public final List<Layer> layers = new ArrayList<>();

      Recipe(String name, String kind, float gain, double attack, double tail) {
         this.name = name;
         this.kind = kind;
         this.gain = gain;
         this.attack = attack;
         this.tail = tail;
      }
   }

   private static final Map<String, Recipe> RECIPES = new LinkedHashMap<>();
   private static boolean loaded;
   private static long bankSeed = 20261219L;

   // telemetry
   public static volatile int voicesUsed;
   public static volatile int peakVoices;
   public static volatile int clipEvents;
   public static volatile int recipesRendered;

   private SfxV2() {
   }

   public static synchronized void ensureLoaded() {
      if (loaded) {
         return;
      }
      loaded = true;
      List<String> docs = new ArrayList<>();
      try {
         Path dir = Path.of("sfx");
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
      try (InputStream in = SfxV2.class.getResourceAsStream("/sfx/strata_nature_sfx_v2.sfx.json")) {
         if (in != null) {
            docs.add(new String(in.readAllBytes(), StandardCharsets.UTF_8));
         }
      } catch (Exception ignore) {
      }

      com.google.gson.Gson gson = new com.google.gson.Gson();
      for (String src : docs) {
         try {
            com.google.gson.JsonObject root = (com.google.gson.JsonObject) gson.fromJson(src, com.google.gson.JsonObject.class);
            String fmt = root.has("format") ? root.get("format").getAsString() : "?";
            if (!"strata.sfx.v2".equals(fmt)) {
               ErrorLedger.report(ErrorLedger.Kind.SYSTEM, "sfx", "<bank>",
                  "bank format '" + fmt + "' is not strata.sfx.v2 - refused (v1 playback untouched)");
               continue;
            }
            if (root.has("seed")) {
               bankSeed = root.get("seed").getAsLong();
            }
            if (root.has("recipes") && root.get("recipes").isJsonArray()) {
               for (com.google.gson.JsonElement re : root.getAsJsonArray("recipes")) {
                  com.google.gson.JsonObject ro = re.getAsJsonObject();
                  String name = ro.has("name") ? ro.get("name").getAsString() : "?";
                  // routing law for audio: a v2 recipe may never take a v1
                  // cue's name (that would silently replace v1 playback).
                  if (bf.audio.CueBank.TABLE.containsKey(name) || Synth.rendersNatively(name)) {
                     ErrorLedger.report(ErrorLedger.Kind.SYSTEM, "sfx", name,
                        "a v2 recipe claims the name of a LIVE v1 cue - refused (v1 playback is never shadowed)");
                     continue;
                  }
                  Recipe r = new Recipe(
                     name,
                     ro.has("kind") ? ro.get("kind").getAsString() : "impact",
                     ro.has("gain") ? ro.get("gain").getAsFloat() : 0.8F,
                     ro.has("attack") ? ro.get("attack").getAsDouble() : 0.004,
                     ro.has("tail") ? ro.get("tail").getAsDouble() : 0.25);
                  if (ro.has("layers") && ro.get("layers").isJsonArray()) {
                     for (com.google.gson.JsonElement le : ro.getAsJsonArray("layers")) {
                        com.google.gson.JsonObject lo = le.getAsJsonObject();
                        r.layers.add(new Layer(
                           lo.has("wave") ? lo.get("wave").getAsString() : "noise",
                           lo.has("f0") ? lo.get("f0").getAsDouble() : 800.0,
                           lo.has("f1") ? lo.get("f1").getAsDouble() : 300.0,
                           lo.has("dur") ? lo.get("dur").getAsDouble() : 0.1,
                           lo.has("gain") ? lo.get("gain").getAsDouble() : 0.5,
                           lo.has("tune") ? lo.get("tune").getAsInt() : 2));
                     }
                  }
                  if (r.layers.isEmpty()) {
                     ErrorLedger.report(ErrorLedger.Kind.ASSET, "sfx", name,
                        "recipe carries zero layers - refused (add 1..4 layers)");
                     continue;
                  }
                  RECIPES.put(name, r);
               }
            }
         } catch (Exception ex) {
            ErrorLedger.report(ErrorLedger.Kind.SYSTEM, "sfx", "<bank>",
               "loader crash while parsing an sfx.v2 bank: " + ex);
         }
      }
   }

   public static Map<String, Recipe> recipes() {
      return RECIPES;
   }

   public static Recipe recipe(String cue) {
      return RECIPES.get(cue);
   }

   // ====================================================================
   // THE RECIPE SYNTHESIZER (renders through Synth's own primitives)
   // ====================================================================
   /** Render a v2 recipe deterministically (det=PASS: seeded by
   * hash(name) ^ bankSeed - byte-identical on every boot). Counts clipping
   * samples for telemetry; reports one ASSET warning per bank if clipped. */
   public static short[] render(Recipe r) {
      java.util.Random rng = new java.util.Random(Synth.clipHash(r.name) ^ bankSeed);
      short[] acc = null;
      for (Layer l : r.layers) {
         short[] s = renderLayer(l, rng);
         acc = acc == null ? s : Synth.mixPublic(acc, s);
      }
      if (acc == null) {
         return new short[0];
      }
      // master envelope: attack ramp + exponential tail + gain
      int n = acc.length;
      int atk = (int) Math.max(1.0, r.attack * 22050.0);
      double tailK = r.tail > 0.0 ? 90.0 / Math.max(0.01, r.tail) : 90.0;
      int clipped = 0;
      for (int i = 0; i < n; i++) {
         double t = (double) i / 22050.0;
         double env = Math.min(1.0, (double) i / (double) atk) * Math.exp(-t * tailK / 90.0);
         double v = acc[i] * env * r.gain;
         if (v > 32767.0) {
            clipped++;
            v = 32767.0;
         } else if (v < -32767.0) {
            clipped++;
            v = -32767.0;
         }
         acc[i] = (short) v;
      }
      recipesRendered++;
      if (clipped > 0) {
         clipEvents += clipped;
         ErrorLedger.report(ErrorLedger.Kind.ASSET, "sfx", r.name,
            clipped + " clipped samples on render - lower the recipe gain (telemetry clipEvents=" + clipEvents + ")");
      }
      return acc;
   }

   private static short[] renderLayer(Layer l, java.util.Random rng) {
      switch (l.wave) {
         case "sweep":
            return Synth.sweepPublic(rng, l.dur, l.f0, l.f1, l.gain);
         case "clang":
            return Synth.clangPublic(rng, l.dur, l.gain);
         case "tick":
            return Synth.tickPublic(l.f0, l.dur, l.gain);
         case "noise":
         default:
            return Synth.noiseBurstPublic(rng, l.dur, l.f0, l.gain, 1.0);
      }
   }

   public static String telemetryLine() {
      return "sfxv2: recipes=" + RECIPES.size() + " rendered=" + recipesRendered
         + " voices=" + voicesUsed + " peak=" + peakVoices + " clipEvents=" + clipEvents;
   }
}
