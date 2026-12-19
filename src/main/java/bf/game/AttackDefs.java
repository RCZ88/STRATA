package bf.game;

import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonParser;
import java.io.InputStream;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collections;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;

/**
 * R15 STRATA COMBAT ENGINEERING (directive S3): the authoritative,
 * data-driven attack-definition registry.
 *
 * Source of truth: /attacks.json, format "strata.attacks.v1". Every
 * attack carries the full contract the S3 directive requires: unique id,
 * actor, required action state, startup/active/recovery (milliseconds,
 * NEVER rounded to whole ticks - the sim consumes them through
 * CombatClock.ticksOf and the fractional paths keep the ms values),
 * damage/poise scales against the weapon's weapons.json base, element,
 * statuses, reach, hitbox shape + dimensions, swept trajectory flag,
 * movement behavior, telegraph definition, animation reference + blend,
 * event schedule, audio cues, cooldown, cancel windows, counterplay
 * flags and the recovery punish window.
 *
 * AOE PARITY LAW (directive S3/S9): when an attack declares a telegraph
 * AND an area hitbox, the telegraph MUST reuse the identical shape family
 * and dimensions as the hitbox - a circular decal can never hide a larger
 * cone or box. Validation rejects any attack where the two disagree.
 *
 * Load order: ItemRegistry.load() MUST run first (actor references to
 * "weapon:<key>" are validated against the live weapon table). The
 * registry is immutable after load and safe to read from any thread.
 * Validation is total: every schema violation fails the load loudly
 * (the game refuses to boot on a broken attacks.json; it never silently
 * ignores fields - the R9 DesignBridge lint taught that lesson).
 */
public final class AttackDefs {
   public static final String FORMAT = "strata.attacks.v1";

   /** Canonical hitbox / danger-volume geometry. The SAME enum drives
    * melee hitboxes, AOE volumes and telegraph decals - parity by
    * construction, verified by the schema rule below. */
   public enum Shape {
      /** ball at the weapon tip - Cutter arcs, contact bursts */
      SPHERE("radius"),
      /** capsule along the facing axis - Pike thrusts, lunge lines */
      CAPSULE("radius", "length"),
      /** axis-aligned box centered ahead - Maul arcs, hazard patches */
      BOX("width", "height", "depth"),
      /** ground disc - slams, radial pulses */
      CIRCLE("radius"),
      /** ground sector opening from the attacker - melee sweeps, breaths */
      CONE("radius", "angleDeg"),
      /** a line from origin to origin+dir*length - beams, dash strikes */
      LINE("radius", "length"),
      /** annulus on the ground - expanding shockwaves */
      RING("innerRadius", "outerRadius"),
      /** ground sector like CONE but with an inner cut - donut wedges */
      SECTOR("innerRadius", "outerRadius", "angleDeg");

      public final List<String> requiredDims;

      Shape(String... var0) {
         this.requiredDims = List.of(var0);
      }
   }

   public enum MovementType {
      NONE,
      /** forward dash during the active window (Cutter/Pike aggression) */
      LUNGE,
      /** small backward hop on startup (backstep follow-ups) */
      HOP_BACK,
      /** wide lateral step (Pike positioning sweep) */
      SIDE_STEP
   }

   /** One entry of the event schedule attached to an attack (beyond the
    * animation clip's own events). t is milliseconds from action start. */
   public static final class Event {
      public final double tMs;
      public final String type;   // canon grammar: hit, window, telegraph, fx, sfx, camera, footstep, projectile, message
      public final String name;

      Event(double var0, String var2, String var3) {
         this.tMs = var0;
         this.type = var2;
         this.name = var3;
      }
   }

   /** A named gameplay window opened by the schedule (cancel, invuln...). */
   public record Window(String name, double startMs, double endMs) {}

   public static final class Def {
      public final String id;
      /** "player", "weapon:<weapons.json key>", "family:<NAME>" or "mob:<Mob.Kind name>" */
      public final String actor;
      /** when actor is family:X, the family this moveset belongs to */
      public final String family;
      /** the family's reference reach: per-weapon hitbox dims scale by
       * weapon.reach / referenceReach so every weapon keeps its own reach
       * identity inside the shared family moveset. */
      public final double referenceReach;
      public final String requiredState;
      public final double startupMs;
      public final double activeMs;
      public final double recoveryMs;
      public final float damageScale;
      public final float poiseScale;
      public final String element;      // null = attacker's element
      public final Map<String, Integer> statuses; // name -> duration ticks
      public final double reach;
      public final Shape shape;
      public final Map<String, Double> dims;
      public final boolean sweep;       // swept collision between sim samples
      /** WO2 (SEAM-W): the hit capsule is VALIDATED against the exported
       * held-rig geometry every time it is measured (measured blade extent
       * + lateral through the parsed DesignBridge document) - the code
       * contains no reach constant; reach lives in items.json/attacks.json
       * data and is cross-checked against the rig the player sees. */
      public final boolean sweepFromHeldRig;
      public final MovementType movement;
      public final double moveDistance; // meters
      public final double moveDuringMs;
      /** identical geometry shown before the hit (null for player melee) */
      public final Shape telegraphShape;
      public final Map<String, Double> telegraphDims;
      public final double telegraphMs;
      public final String animClip;     // DesignBridge clip reference
      public final double animBlendMs;
      public final List<Event> events;
      public final String swingCue;     // audio bank name on activation
      public final String hitCue;       // audio bank name on connect
      public final double cooldownMs;
      public final double cancelAfterMs;
      public final List<String> cancelInto; // ActionState names
      public final boolean parryable;
      public final boolean dodgeable;
      public final double recoveryPunishMs;
      public final String chainNext;
      public final double chainWindowMs;
      /** secondary area component (maul charged impact splash), may be null */
      public final Shape areaShape;
      public final Map<String, Double> areaDims;
      public final float areaDamageScale;

      Def(JsonObject var1) {
         this.id = var1.get("id").getAsString();
         this.actor = var1.get("actor").getAsString();
         this.family = var1.has("family") ? var1.get("family").getAsString() : null;
         this.referenceReach = var1.has("referenceReach") ? var1.get("referenceReach").getAsDouble() : 0.0;
         this.requiredState = var1.has("requiredState") ? var1.get("requiredState").getAsString() : "ANY";
         this.startupMs = var1.get("startupMs").getAsDouble();
         this.activeMs = var1.get("activeMs").getAsDouble();
         this.recoveryMs = var1.get("recoveryMs").getAsDouble();
         this.damageScale = (float)(var1.has("damageScale") ? var1.get("damageScale").getAsDouble() : 1.0);
         this.poiseScale = (float)(var1.has("poiseScale") ? var1.get("poiseScale").getAsDouble() : 1.0);
         this.element = var1.has("element") && !var1.get("element").isJsonNull() ? var1.get("element").getAsString() : null;
         this.statuses = new LinkedHashMap<>();
         if (var1.has("statuses")) {
            for (Map.Entry<String, JsonElement> var2 : var1.getAsJsonObject("statuses").entrySet()) {
               this.statuses.put(var2.getKey().toUpperCase(Locale.ROOT), var2.getValue().getAsInt());
            }
         }

         this.reach = var1.get("reach").getAsDouble();
         JsonObject var3 = var1.getAsJsonObject("hitbox");
         this.shape = Shape.valueOf(var3.get("shape").getAsString());
         this.dims = new LinkedHashMap<>();
         for (String var4 : this.shape.requiredDims) {
            this.dims.put(var4, var3.getAsJsonObject("dims").get(var4).getAsDouble());
         }
         this.sweep = !var1.has("sweep") || var1.get("sweep").getAsBoolean();
         this.sweepFromHeldRig = var1.has("sweepFromHeldRig") && var1.get("sweepFromHeldRig").getAsBoolean();
         this.movement = var1.has("movement") ? MovementType.valueOf(var1.getAsJsonObject("movement").get("type").getAsString()) : MovementType.NONE;
         this.moveDistance = var1.has("movement") ? var1.getAsJsonObject("movement").has("distance") ? var1.getAsJsonObject("movement").get("distance").getAsDouble() : 0.0 : 0.0;
         this.moveDuringMs = var1.has("movement") && var1.getAsJsonObject("movement").has("duringMs") ? var1.getAsJsonObject("movement").get("duringMs").getAsDouble() : 0.0;
         if (var1.has("telegraph") && !var1.get("telegraph").isJsonNull()) {
            JsonObject var5 = var1.getAsJsonObject("telegraph");
            this.telegraphShape = Shape.valueOf(var5.get("shape").getAsString());
            this.telegraphDims = new LinkedHashMap<>();
            for (String var6 : this.telegraphShape.requiredDims) {
               this.telegraphDims.put(var6, var5.getAsJsonObject("dims").get(var6).getAsDouble());
            }
            this.telegraphMs = var5.get("durationMs").getAsDouble();
         } else {
            this.telegraphShape = null;
            this.telegraphDims = null;
            this.telegraphMs = 0.0;
         }

         this.animClip = var1.has("anim") && !var1.get("anim").isJsonNull() && var1.getAsJsonObject("anim").has("clip") && !var1.getAsJsonObject("anim").get("clip").isJsonNull() ? var1.getAsJsonObject("anim").get("clip").getAsString() : null;
         this.animBlendMs = var1.has("anim") && var1.getAsJsonObject("anim").has("blendMs") ? var1.getAsJsonObject("anim").get("blendMs").getAsDouble() : 0.0;
         this.events = new ArrayList<>();
         if (var1.has("events")) {
            for (JsonElement var7 : var1.getAsJsonArray("events")) {
               JsonObject var8 = var7.getAsJsonObject();
               this.events.add(new Event(var8.get("t").getAsDouble(), var8.get("type").getAsString(), var8.get("name").getAsString()));
            }
         }

         this.swingCue = var1.has("audio") && var1.getAsJsonObject("audio").has("swing") ? var1.getAsJsonObject("audio").get("swing").getAsString() : null;
         this.hitCue = var1.has("audio") && var1.getAsJsonObject("audio").has("hit") ? var1.getAsJsonObject("audio").get("hit").getAsString() : null;
         this.cooldownMs = var1.has("cooldownMs") ? var1.get("cooldownMs").getAsDouble() : 0.0;
         this.cancelAfterMs = var1.has("cancelAfterMs") ? var1.get("cancelAfterMs").getAsDouble() : 0.0;
         this.cancelInto = new ArrayList<>();
         if (var1.has("cancelInto")) {
            for (JsonElement var9 : var1.getAsJsonArray("cancelInto")) {
               this.cancelInto.add(var9.getAsString());
            }
         }

         this.parryable = !var1.has("parryable") || var1.get("parryable").getAsBoolean();
         this.dodgeable = !var1.has("dodgeable") || var1.get("dodgeable").getAsBoolean();
         this.recoveryPunishMs = var1.has("recoveryPunishMs") ? var1.get("recoveryPunishMs").getAsDouble() : 0.0;
         this.chainNext = var1.has("chain") && var1.getAsJsonObject("chain").has("next") ? var1.getAsJsonObject("chain").get("next").getAsString() : null;
         this.chainWindowMs = var1.has("chain") && var1.getAsJsonObject("chain").has("windowMs") ? var1.getAsJsonObject("chain").get("windowMs").getAsDouble() : 0.0;
         if (var1.has("area") && !var1.get("area").isJsonNull()) {
            JsonObject var10 = var1.getAsJsonObject("area");
            this.areaShape = Shape.valueOf(var10.get("shape").getAsString());
            this.areaDims = new LinkedHashMap<>();
            for (String var11 : this.areaShape.requiredDims) {
               this.areaDims.put(var11, var10.getAsJsonObject("dims").get(var11).getAsDouble());
            }
            this.areaDamageScale = (float)(var10.has("damageScale") ? var10.get("damageScale").getAsDouble() : 1.0);
         } else {
            this.areaShape = null;
            this.areaDims = null;
            this.areaDamageScale = 1.0F;
         }
      }

      public double totalMs() {
         return this.startupMs + this.activeMs + this.recoveryMs;
      }

      public double dim(String var1) {
         return this.dims.getOrDefault(var1, 0.0);
      }

      public int startupTicks() {
         return bf.CombatClock.ticksOf(this.startupMs);
      }

      public int activeTicks() {
         return bf.CombatClock.ticksOf(this.activeMs);
      }

      public int recoveryTicks() {
         return bf.CombatClock.ticksOf(this.recoveryMs);
      }
   }

   private static final Map<String, Def> BY_ID = new LinkedHashMap<>();
   private static final Map<String, List<Def>> BY_WEAPON = new HashMap<>();
   private static final Map<String, List<Def>> BY_MOB = new HashMap<>();
   private static final Map<String, List<Def>> BY_FAMILY = new HashMap<>();
   /** weapons.json key -> family name (the moveset implementation map) */
   private static final Map<String, String> WEAPON_FAMILY = new LinkedHashMap<>();
   private static final List<Def> PLAYER = new ArrayList<>();
   private static volatile boolean loaded;
   /** validation errors from the last load attempt (kept for the report) */
   public static final List<String> lastLoadErrors = new ArrayList<>();

   private AttackDefs() {
   }

   public static boolean loaded() {
      return loaded;
   }

   public static int count() {
      return BY_ID.size();
   }

   public static Def byId(String var0) {
      return BY_ID.get(var0);
   }

   public static List<Def> all() {
      return List.copyOf(BY_ID.values());
   }

   /** The complete moveset for one shipped weapon: its explicit entries
    * first, then its FAMILY entries (the family geometry scaled by the
    * weapon's own reach). Empty for ranged-only weapons. */
   public static List<Def> forWeapon(String var0) {
      List<Def> var1 = new ArrayList<>(BY_WEAPON.getOrDefault(var0, Collections.emptyList()));
      String var2 = WEAPON_FAMILY.get(var0);
      if (var2 != null) {
         var1.addAll(BY_FAMILY.getOrDefault(var2, Collections.emptyList()));
      }

      return var1;
   }

   /** the family a weapon maps to, or null (ranged weapons have no family) */
   public static String familyOf(String var0) {
      return WEAPON_FAMILY.get(var0);
   }

   /** the family roster (the moveset implementation map, ordered) */
   public static Map<String, String> weaponFamilies() {
      return Collections.unmodifiableMap(WEAPON_FAMILY);
   }

   /** family attacks define geometry at their referenceReach; a specific
    * weapon's hitbox dims scale by weapon.reach / referenceReach so each
    * weapon keeps its own reach identity. */
   public static double reachScale(Def var0, String var1) {
      if (var0 == null || var1 == null || var0.referenceReach <= 0.0) {
         return 1.0;
      } else {
         ItemRegistry.Weapon var2 = ItemRegistry.weapon(ItemRegistry.get().resolve(var1));
         return var2 == null ? 1.0 : Math.max(0.35, Math.min(2.0, (double)var2.reach / var0.referenceReach));
      }
   }

   /** attacks whose actor is "mob:<Kind>" (data-driven enemy moves) */
   public static List<Def> forMob(String var0) {
      return BY_MOB.getOrDefault(var0, Collections.emptyList());
   }

   /** attacks whose actor is "player" (relic / contextless actions) */
   public static List<Def> playerAttacks() {
      return PLAYER;
   }

   public static void load() {
      if (loaded) {
         return;
      }
      synchronized (AttackDefs.class) {
         if (loaded) {
            return;
         }
         JsonObject var0 = null;
         try {
            InputStream var1 = AttackDefs.class.getResourceAsStream("/attacks.json");
            if (var1 != null) {
               var0 = JsonParser.parseReader(new InputStreamReader(var1, StandardCharsets.UTF_8)).getAsJsonObject();
            } else {
               var0 = JsonParser.parseReader(Files.newBufferedReader(Path.of("attacks.json"))).getAsJsonObject();
            }
         } catch (Exception var10) {
            throw new IllegalStateException("[attacks] failed to read attacks.json: " + var10, var10);
         }

         if (!FORMAT.equals(var0.get("format").getAsString())) {
            throw new IllegalStateException("[attacks] wrong format '" + var0.get("format") + "' - expected " + FORMAT);
         }
         lastLoadErrors.clear();
         Set<String> var2 = new HashSet<>();
         Map<String, Def> var3 = new LinkedHashMap<>();
         Map<String, String> var12 = new LinkedHashMap<>();
         if (var0.has("families")) {
            for (Map.Entry<String, JsonElement> var13 : var0.getAsJsonObject("families").entrySet()) {
               String var14 = var13.getKey();
               for (JsonElement var15 : var13.getValue().getAsJsonArray()) {
                  String var16 = var15.getAsString();
                  if (var12.put(var16, var14) != null) {
                     lastLoadErrors.add("families: weapon '" + var16 + "' is claimed by more than one family");
                  }

                  if (ItemRegistry.weapon(ItemRegistry.get().resolve(var16)) == null) {
                     lastLoadErrors.add("families: weapon '" + var16 + "' does not resolve in weapons.json");
                  }
               }
            }
         }

         JsonArray var4 = var0.getAsJsonArray("attacks");

         for (int var5 = 0; var5 < var4.size(); var5++) {
            Def var6;
            try {
               var6 = new Def(var4.get(var5).getAsJsonObject());
            } catch (Exception var11) {
               lastLoadErrors.add("entry #" + var5 + ": " + var11);
               continue;
            }

            if (!var2.add(var6.id)) {
               lastLoadErrors.add(var6.id + ": duplicate id");
            } else {
               var3.put(var6.id, var6);
            }
         }

         // families must be visible to the validation pass below
         WEAPON_FAMILY.clear();
         WEAPON_FAMILY.putAll(var12);

         // pass 2: cross-references + schema laws across entries
         for (Def var7 : var3.values()) {
            validate(var7, var3);
         }

         if (!lastLoadErrors.isEmpty()) {
            String var8 = String.join("\n  ", lastLoadErrors);
            throw new IllegalStateException("[attacks] " + lastLoadErrors.size() + " schema violation(s) in attacks.json:\n  " + var8);
         }
         BY_ID.clear();
         BY_ID.putAll(var3);
         BY_WEAPON.clear();
         BY_MOB.clear();
         BY_FAMILY.clear();
         WEAPON_FAMILY.clear();
         WEAPON_FAMILY.putAll(var12);
         PLAYER.clear();

         for (Def var9 : BY_ID.values()) {
            if (var9.actor.startsWith("weapon:")) {
               BY_WEAPON.computeIfAbsent(var9.actor.substring(7), k -> new ArrayList<>()).add(var9);
            } else if (var9.actor.startsWith("mob:")) {
               BY_MOB.computeIfAbsent(var9.actor.substring(4), k -> new ArrayList<>()).add(var9);
            } else if (var9.actor.startsWith("family:")) {
               BY_FAMILY.computeIfAbsent(var9.actor.substring(7), k -> new ArrayList<>()).add(var9);
            } else if (var9.actor.equals("player")) {
               PLAYER.add(var9);
            }
         }

         loaded = true;
      }
   }

   /** The S3 schema laws. Each violation is fatal (collected, then thrown). */
   private static void validate(Def var0, Map<String, Def> var1) {
      String var2 = var0.id;
      // units, finiteness, nonnegativity
      double[] var3 = {var0.startupMs, var0.activeMs, var0.recoveryMs, var0.reach, var0.cooldownMs, var0.cancelAfterMs, var0.moveDistance, var0.moveDuringMs, var0.telegraphMs, var0.chainWindowMs, var0.animBlendMs};
      for (int var4 = 0; var4 < var3.length; var4++) {
         if (Double.isNaN(var3[var4]) || Double.isInfinite(var3[var4]) || var3[var4] < 0.0) {
            lastLoadErrors.add(var2 + ": duration/distance values must be finite and nonnegative (slot " + var4 + " = " + var3[var4] + ")");
         }
      }

      if (var0.activeMs <= 0.0) {
         lastLoadErrors.add(var2 + ": activeMs must be > 0 - an attack needs a live window");
      }
      if (var0.reach <= 0.0) {
         lastLoadErrors.add(var2 + ": reach must be > 0");
      }
      for (Map.Entry<String, Double> var5 : var0.dims.entrySet()) {
         if (!(var5.getValue() > 0.0)) {
            lastLoadErrors.add(var2 + ": hitbox dim '" + var5.getKey() + "' must be > 0");
         }
      }
      if (var0.cancelAfterMs > var0.totalMs()) {
         lastLoadErrors.add(var2 + ": cancelAfterMs " + var0.cancelAfterMs + " exceeds the action's total window " + var0.totalMs());
      }
      // valid references
      if (var0.actor.startsWith("weapon:")) {
         String var6 = var0.actor.substring(7);
         if (ItemRegistry.weapon(ItemRegistry.get().resolve(var6)) == null) {
            lastLoadErrors.add(var2 + ": actor weapon '" + var6 + "' does not resolve in weapons.json");
         }
      } else if (var0.actor.startsWith("family:")) {
         String var13 = var0.actor.substring(7);
         boolean var14 = false;
         for (String var15 : WEAPON_FAMILY.values()) {
            if (var15.equals(var13)) {
               var14 = true;
               break;
            }
         }

         if (!var14) {
            lastLoadErrors.add(var2 + ": actor family '" + var13 + "' has no roster in the families map");
         }
         if (var0.referenceReach <= 0.0) {
            lastLoadErrors.add(var2 + ": family attacks MUST declare referenceReach > 0 (the reach-scaling anchor)");
         }
      } else if (var0.actor.startsWith("mob:")) {
         if (!mobKindExists(var0.actor.substring(4))) {
            lastLoadErrors.add(var2 + ": actor mob kind '" + var0.actor.substring(4) + "' is not a Mob.Kind");
         }
      } else if (!var0.actor.equals("player")) {
         lastLoadErrors.add(var2 + ": actor must be 'player', 'weapon:<key>', 'family:<NAME>' or 'mob:<KIND>', got '" + var0.actor + "'");
      }
      if (var0.chainNext != null && !var1.containsKey(var0.chainNext)) {
         lastLoadErrors.add(var2 + ": chain.next '" + var0.chainNext + "' does not exist");
      }
      for (String var7 : var0.statuses.keySet()) {
         if (!var7.equals("WET") && !var7.equals("BURNING") && !var7.equals("SHOCKED") && !var7.equals("STAGGERED") && !var7.equals("GLOOMED") && !var7.equals("DIMMED")) {
            lastLoadErrors.add(var2 + ": status '" + var7 + "' is not one of the six canon statuses");
         }
      }

      if (var0.element != null) {
         try {
            bf.entity.Combat.Element.valueOf(var0.element);
         } catch (IllegalArgumentException var9) {
            lastLoadErrors.add(var2 + ": element '" + var0.element + "' is not a canon element");
         }
      }

      // event schedule: canon types only, t inside the action, windows legal
      for (Event var8 : var0.events) {
         if (!var8.type.equals("hit") && !var8.type.equals("window") && !var8.type.equals("telegraph") && !var8.type.equals("fx") && !var8.type.equals("sfx") && !var8.type.equals("camera") && !var8.type.equals("footstep") && !var8.type.equals("projectile") && !var8.type.equals("message")) {
            lastLoadErrors.add(var2 + ": event type '" + var8.type + "' is not in the canon grammar");
         }
         if (var8.tMs < 0.0 || var8.tMs > var0.totalMs()) {
            lastLoadErrors.add(var2 + ": event '" + var8.name + "' fires at t=" + var8.tMs + "ms, outside the 0.." + var0.totalMs() + "ms action");
         }
      }

      // THE AOE PARITY LAW: telegraph geometry == attack geometry
      if (var0.telegraphShape != null) {
         if (var0.telegraphShape != var0.shape && var0.telegraphShape != var0.areaShape) {
            lastLoadErrors.add(var2 + ": PARITY VIOLATION - telegraph shape " + var0.telegraphShape + " differs from hitbox shape " + var0.shape + "; a decal may not hide different geometry");
         }
         if (var0.telegraphMs <= 0.0) {
            lastLoadErrors.add(var2 + ": a telegraphed attack MUST warn before activation (telegraph durationMs > 0)");
         }
         for (Map.Entry<String, Double> var10 : var0.telegraphDims.entrySet()) {
            Double var11 = var0.dims.containsKey(var10.getKey()) ? var0.dims.get(var10.getKey()) : var0.areaDims != null ? var0.areaDims.get(var10.getKey()) : null;
            if (var11 == null || Math.abs(var11 - var10.getValue()) > 1.0E-9) {
               lastLoadErrors.add(var2 + ": PARITY VIOLATION - telegraph dim '" + var10.getKey() + "' (" + var10.getValue() + ") must equal the attack dim (" + var11 + ")");
            }
         }
      }

      if (var0.areaShape != null) {
         for (Map.Entry<String, Double> var12 : var0.areaDims.entrySet()) {
            if (!(var12.getValue() > 0.0)) {
               lastLoadErrors.add(var2 + ": area dim '" + var12.getKey() + "' must be > 0");
            }
         }
      }
   }

   private static boolean mobKindExists(String var0) {
      for (bf.entity.Mob.Kind var4 : bf.entity.Mob.Kind.values()) {
         if (var4.name().equals(var0)) {
            return true;
         }
      }

      return false;
   }
}
