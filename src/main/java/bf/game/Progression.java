package bf.game;

import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * R15 STRATA CANON (directive S10): the unlock infrastructure.
 *
 * LAWS (enforced in code and by the test battery):
 *  1. baseline_always_unlocked (dodge / jump / parry / guard / the attack
 *     fundamentals) can NEVER be gated - they are the canon baseline and
 *     validation refuses any unlock entry claiming them.
 *  2. Prerequisites are DATA-DRIVEN: relic ownership, campaign ledger
 *     milestones, or mastery counters with thresholds. NO invented canon,
 *     NO generic XP economy (the design documents define none).
 *  3. Persistence is additive and old-save compatible: the save meta key
 *     "unlocks" is written when present; ABSENT on old saves ->
 *     Progression re-derives the set from the prerequisites (idempotent).
 *  4. The canon relics keep their LIVE gameplay effects untouched - the
 *     unlock entries formalize them as prerequisite-driven markers and
 *     the mastery slots await the approved progression document.
 */
public final class Progression {
   public static final String FORMAT = "strata.progression.v1";
   public static final String SAVE_KEY = "unlocks";
   /** the canon relic identities (S10 preserve list) */
   public static final String[] CANON_RELICS =
      {"wardens_lamp", "dynamo_core_relic", "mag_boots", "abyssal_lens", "resonance_keystone"};

   public static final class Unlock {
      public final String id;
      public final String tier;       // physical / weapon / relic
      public final String name;
      public final String relic;      // nullable
      public final String milestone;  // nullable (ledger flag)
      public final String mastery;    // nullable (counter name)
      public final int threshold;
      public final String grants;

      Unlock(JsonObject var0) {
         this.id = var0.get("id").getAsString();
         this.tier = var0.get("tier").getAsString();
         this.name = var0.has("name") ? var0.get("name").getAsString() : this.id;
         JsonObject var1 = var0.getAsJsonObject("requires");
         this.relic = var1.has("relic") ? var1.get("relic").getAsString() : null;
         this.milestone = var1.has("milestone") ? var1.get("milestone").getAsString() : null;
         this.mastery = var1.has("mastery") ? var1.get("mastery").getAsString() : null;
         this.threshold = var1.has("threshold") ? var1.get("threshold").getAsInt() : 0;
         this.grants = var0.has("grants") ? var0.get("grants").getAsString() : "";
      }

      /** pure prerequisite test - deterministic, save-independent */
      public boolean satisfied(Set<String> var0, Set<String> var1, Map<String, Integer> var2) {
         if (this.relic != null && !var0.contains(this.relic)) {
            return false;
         } else if (this.milestone != null && !var1.contains(this.milestone)) {
            return false;
         } else {
            return this.mastery == null || var2.getOrDefault(this.mastery, 0) >= this.threshold;
         }
      }
   }

   private static final Map<String, Unlock> UNLOCKS = new LinkedHashMap<>();
   private static List<String> BASELINE = List.of();
   private static volatile boolean loaded;
   public static final List<String> lastLoadErrors = new ArrayList<>();

   private Progression() {
   }

   public static void load() {
      if (loaded) {
         return;
      }
      synchronized (Progression.class) {
         if (loaded) {
            return;
         }
         lastLoadErrors.clear();

         try {
            JsonObject var0;
            InputStream var1 = Progression.class.getResourceAsStream("/progression.json");
            if (var1 != null) {
               var0 = JsonParser.parseReader(new InputStreamReader(var1, StandardCharsets.UTF_8)).getAsJsonObject();
            } else {
               var0 = JsonParser.parseReader(Files.newBufferedReader(Path.of("progression.json"))).getAsJsonObject();
            }

            if (!FORMAT.equals(var0.get("format").getAsString())) {
               throw new IllegalStateException("[progression] wrong format " + var0.get("format"));
            }

            BASELINE = new ArrayList<>();
            for (com.google.gson.JsonElement var3 : var0.getAsJsonArray("baseline_always_unlocked")) {
               BASELINE.add(var3.getAsString());
            }

            UNLOCKS.clear();

            for (com.google.gson.JsonElement var11 : var0.getAsJsonArray("unlocks")) {
               Unlock var4 = new Unlock(var11.getAsJsonObject());
               if (BASELINE.contains(var4.id)) {
                  lastLoadErrors.add(var4.id + ": ILLEGAL - a baseline ability can never be gated (S10 law)");
               } else if (var4.tier.equals("relic") && !Arrays.asList(CANON_RELICS).contains(var4.relic)) {
                  lastLoadErrors.add(var4.id + ": relic '" + var4.relic + "' is not a canon relic");
               } else if (var4.relic == null && var4.milestone == null && var4.mastery == null) {
                  lastLoadErrors.add(var4.id + ": no prerequisite");
               } else {
                  UNLOCKS.put(var4.id, var4);
               }
            }
         } catch (Exception var9) {
            lastLoadErrors.add("failed to load progression.json: " + var9);
         }

         if (!lastLoadErrors.isEmpty()) {
            throw new IllegalStateException("[progression] " + String.join("; ", lastLoadErrors));
         }

         loaded = true;
      }
   }

   public static boolean loaded() {
      return loaded;
   }

   public static int count() {
      return UNLOCKS.size();
   }

   public static Unlock unlock(String var0) {
      return UNLOCKS.get(var0);
   }

   public static List<String> baseline() {
      return BASELINE;
   }

   /** the baseline set every player has regardless of progression */
   public static Set<String> baselineSet() {
      return new LinkedHashSet<>(BASELINE);
   }

   /**
    * THE evaluation: idempotent - derive the unlocked set from live
    * player state. relics: the canon relic ids the player currently has;
    * milestones: ledger flags; mastery: live counters.
    */
   public static Set<String> evaluate(Set<String> var0, Set<String> var1, Map<String, Integer> var2, Set<String> var3) {
      LinkedHashSet<String> var4 = new LinkedHashSet<>(baselineSet());
      var4.addAll(var3);

      for (Unlock var8 : UNLOCKS.values()) {
         if (var8.satisfied(var0, var1, var2)) {
            var4.add(var8.id);
         }
      }

      return var4;
   }

   /** serialize for the save meta (comma-separated; empty -> "-") */
   public static String encode(Set<String> var0) {
      return var0.isEmpty() ? "-" : String.join(",", var0);
   }

   /** parse from the save meta (absent/empty/"-" -> derive-from-zero) */
   public static Set<String> decode(String var0) {
      LinkedHashSet<String> var1 = new LinkedHashSet<>();
      if (var0 != null && !var0.isEmpty() && !var0.equals("-")) {
         for (String var5 : var0.split(",")) {
            if (!var5.isEmpty()) {
               var1.add(var5);
            }
         }
      }

      return var1;
   }
}
