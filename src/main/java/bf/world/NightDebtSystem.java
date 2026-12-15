package bf.world;

import bf.entity.GloomLurker;
import bf.entity.Mob;
import bf.entity.MobManager;
import bf.game.Blocks;
import bf.game.RegionSectorState;
import bf.util.Rng;
import bf.world.gen.StrataLayout;
import bf.world.save.WorldStateLedger;
import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.function.Consumer;

public final class NightDebtSystem {
   public float referenceWattage = 1140.0F;
   public float philosophyPre = 1.0F;
   public float philosophyRekindle = 0.6F;
   public float philosophyHarvest = 1.5F;
   public float[] tierMaxScore = new float[]{1.0F, 2.0F, 3.5F, 5.5F, Float.MAX_VALUE};
   public float frontierSpawnWeightPerTier = 1.5F;
   public int tideWarningTicks = 1200;
   public int tideWaveTicks = 2400;
   public int tideWaveCap = 8;
   public int residueBlockId = 160;
   public boolean configLoaded;
   public float nightDebtScore;
   public int tier;
   /** v5.9.1 PHASE 1: single-fire hysteresis Night Debt warnings - bit N set
    * once the debt score crosses {0.5, 1.0, 2.0, 4.0} x W_ref; a bit re-arms
    * only after the score falls back under half its threshold. */
   public int warnedMask;
   public int warnCount;
   private static final float[] WARN_THRESHOLDS = new float[]{0.5F, 1.0F, 2.0F, 4.0F};
   public String philosophy = "neutral";
   public int tidePhase;
   public int tideRemaining;
   public int tideTier;
   private final List<Mob> tideMobs = new ArrayList<>();
   private final World world;
   private RegionSectorState sectors;
   private StrataLayout layout;
   private WorldStateLedger ledger;
   private MobManager mobs;
   private Rng rng = new Rng(29150L);
   public Consumer<double[]> residueDrop;
   public Consumer<String> tideToast;
   public static final String KEY_TIER = "night.debt.tier";
   public static final String KEY_PHILOSOPHY = "night.philosophy";
   public static final String KEY_TIDE_PHASE = "night.tide.phase";
   public static final String KEY_TIDE_REMAINING = "night.tide.remaining";
   public static final String KEY_TIDE_TIER = "night.tide.tier";
   public int[] defaultReservoirStages = new int[]{62, 50, 39, 28};

   public NightDebtSystem(World var1) {
      this.world = var1;
   }

   public static String sectorEventKey(String var0, String var1) {
      return "sector." + var0 + ".event." + var1;
   }

   public void configure(RegionSectorState var1, StrataLayout var2, WorldStateLedger var3, MobManager var4) {
      this.sectors = var1;
      this.layout = var2;
      this.ledger = var3;
      this.mobs = var4;
      this.loadConfig();
      if (var3 != null) {
         this.tier = Math.clamp((long)var3.getInt("night.debt.tier", 0), 0, 4);
         this.philosophy = var3.getString("night.philosophy", "neutral");
         this.tidePhase = Math.clamp((long)var3.getInt("night.tide.phase", 0), 0, 2);
         this.tideRemaining = var3.getInt("night.tide.remaining", 0);
         this.tideTier = Math.clamp((long)var3.getInt("night.tide.tier", 0), 0, 4);
      }
   }

   public void loadConfig() {
      this.configLoaded = false;

      try (InputStream var1 = NightDebtSystem.class.getResourceAsStream("/worldgen/night_debt.json")) {
         if (var1 == null) {
            throw new IllegalStateException("night_debt.json missing from classpath");
         }

         JsonObject var2 = (JsonObject)new Gson().fromJson(new String(var1.readAllBytes(), StandardCharsets.UTF_8), JsonObject.class);
         JsonObject var3 = var2.getAsJsonObject("reference");
         this.referenceWattage = var3.get("referenceWattage").getAsFloat();
         JsonObject var4 = var2.getAsJsonObject("philosophy");
         this.philosophyPre = var4.get("pre_ending").getAsFloat();
         this.philosophyRekindle = var4.get("rekindle").getAsFloat();
         this.philosophyHarvest = var4.get("harvest").getAsFloat();
         ArrayList var5 = new ArrayList();

         for (JsonElement var7 : var2.getAsJsonArray("tiers")) {
            var5.add(
               var7.getAsJsonObject().has("maxScore") && !var7.getAsJsonObject().get("maxScore").isJsonNull()
                  ? var7.getAsJsonObject().get("maxScore").getAsFloat()
                  : Float.MAX_VALUE
            );
         }

         this.tierMaxScore = new float[var5.size()];

         for (int var13 = 0; var13 < var5.size(); var13++) {
            this.tierMaxScore[var13] = (Float)var5.get(var13);
         }

         this.frontierSpawnWeightPerTier = var2.get("frontierSpawnWeightPerTier").getAsFloat();
         JsonObject var14 = var2.getAsJsonObject("tide");
         this.tideWarningTicks = var14.get("warningSeconds").getAsInt() * 20;
         this.residueBlockId = Blocks.idOf(var14.has("residueMaterial") ? var14.get("residueMaterial").getAsString() : "gloom_vein_stone");
         JsonObject var15 = var2.getAsJsonObject("reservoir");
         if (var15 != null && var15.has("stageHeights")) {
            int[] var8 = new int[var15.getAsJsonArray("stageHeights").size()];

            for (int var9 = 0; var9 < var8.length; var9++) {
               var8[var9] = var15.getAsJsonArray("stageHeights").get(var9).getAsInt();
            }

            this.defaultReservoirStages = var8;
         }

         this.configLoaded = true;
      } catch (Exception var12) {
         System.err.println("[night-debt] config load failed: " + var12);
      }
   }

   public float philosophyMultiplier() {
      if (this.ledger != null) {
         this.philosophy = this.ledger.getString("night.philosophy", "neutral");
      }

      String var1 = this.philosophy;

      return switch (var1) {
         case "rekindle" -> this.philosophyRekindle;
         case "harvest" -> this.philosophyHarvest;
         default -> this.philosophyPre;
      };
   }

   public float score() {
      float var1 = this.world.electrical != null ? this.world.electrical.totalDelivered : 0.0F;
      return this.referenceWattage <= 0.0F ? 0.0F : var1 / this.referenceWattage * this.philosophyMultiplier();
   }

   public int tierFor(float var1) {
      for (int var2 = 0; var2 < this.tierMaxScore.length; var2++) {
         if (var1 < this.tierMaxScore[var2]) {
            return var2;
         }
      }

      return this.tierMaxScore.length - 1;
   }

   public float residual() {
      return this.nightDebtScore;
   }

   public float residualNormalized() {
      float var1 = this.tierMaxScore.length > 0 ? this.tierMaxScore[this.tierMaxScore.length - 2 >= 0 ? this.tierMaxScore.length - 1 : 0] : 5.5F;
      var1 = Math.max(0.001F, Math.min(var1, 5.5F));
      return Math.clamp(this.nightDebtScore / var1, 0.0F, 1.0F);
   }

   public float spawnWeightAt(int var1, int var2) {
      if (this.layout != null && this.ledger != null && this.sectors != null) {
         RegionSectorState.Sector var3 = this.sectors.sectorAt(this.layout, var1, var2);
         if (var3 != null && "secured".equals(this.ledger.getString("sector." + var3.id + ".tier", ""))) {
            return 1.0F;
         }
      }

      return (float)Math.pow((double)this.frontierSpawnWeightPerTier, (double)this.tier);
   }

   public boolean tideTelegraph() {
      return this.tidePhase == 1;
   }

   public boolean tideActive() {
      return this.tidePhase == 2;
   }

   public void tick(double var1, double var3) {
      this.nightDebtScore = this.score();
      this.tickDebtWarnings();
      int var5 = this.tierFor(this.nightDebtScore);
      if (var5 != this.tier) {
         boolean var6 = var5 > this.tier;
         this.tier = var5;
         if (this.ledger != null) {
            this.ledger.setInt("night.debt.tier", this.tier);
         }

         if (var6 && this.tidePhase == 0) {
            this.startTelegraph(var5);
         }
      }

      switch (this.tidePhase) {
         case 1:
            if (--this.tideRemaining <= 0) {
               this.breakTide(var1, var3);
            } else {
               this.persistTide();
            }
            break;
         case 2:
            boolean var7 = !this.tideMobs.isEmpty() && this.tideMobs.stream().allMatch(var0 -> var0.dead);
            this.harvestResidue();
            if (!var7 && --this.tideRemaining > 0) {
               this.persistTide();
            } else {
               this.endTide(var7);
            }
      }
   }

   /** v5.9.1 PHASE 1: single-fire hysteresis warnings at 0.5/1/2/4 x W_ref.
    * Each threshold fires exactly once per crossing; it re-arms only when the
    * score drops under half the threshold (hysteresis - no flapping toasts). */
   private void tickDebtWarnings() {
      int var1 = this.warnedMask;

      for (int var2 = 0; var2 < WARN_THRESHOLDS.length; var2++) {
         int var3 = 1 << var2;
         float var4 = WARN_THRESHOLDS[var2];
         if (this.nightDebtScore >= var4) {
            if ((var1 & var3) == 0) {
               var1 |= var3;
               this.warnCount++;
               if (this.tideToast != null) {
                  this.tideToast
                     .accept(
                        "NIGHT DEBT WARNING - GRID DRAW AT "
                           + (var4 == (float)((int)var4) ? String.valueOf((int)var4) : String.valueOf(var4))
                           + "X REFERENCE ("
                           + (int)this.nightDebtScore
                           + ")"
                     );
               }
            }
         } else if (this.nightDebtScore < var4 * 0.5F && (var1 & var3) != 0) {
            var1 &= ~var3;
         }
      }

      this.warnedMask = var1;
   }

   private void startTelegraph(int var1) {
      this.tidePhase = 1;
      this.tideRemaining = this.tideWarningTicks;
      this.tideTier = Math.min(var1, 4);
      this.tideMobs.clear();
      if (this.ledger != null) {
         this.ledger.setInt("night.tide.phase", this.tidePhase);
         this.ledger.setInt("night.tide.remaining", this.tideRemaining);
         this.ledger.setInt("night.tide.tier", this.tideTier);

         for (RegionSectorState.Sector var3 : this.sectors.all()) {
            if (!this.isSecured(var3.id)) {
               this.ledger.setBool(sectorEventKey(var3.id, "tide_telegraph"), true);
            }
         }
      }

      if (this.tideToast != null) {
         this.tideToast.accept("NIGHT DEBT TIER " + this.tideTier + " - THE GLOOM STIRS. A TIDE GATHERS (" + this.tideWarningTicks / 20 + " S)");
      }
   }

   private void breakTide(double var1, double var3) {
      this.tidePhase = 2;
      this.tideRemaining = this.tideWaveTicks;
      if (this.ledger != null) {
         for (RegionSectorState.Sector var6 : this.sectors.all()) {
            if (!this.isSecured(var6.id)) {
               this.ledger.setBool(sectorEventKey(var6.id, "tide_telegraph"), false);
               this.ledger.setBool(sectorEventKey(var6.id, "gloom_tide"), true);
            }
         }

         this.ledger.setInt("night.tide.phase", this.tidePhase);
         this.ledger.setInt("night.tide.remaining", this.tideRemaining);
      }

      this.spawnWave(var1, var3);
      if (this.tideToast != null) {
         this.tideToast.accept("A GLOOM TIDE BREAKS OVER THE FRONTIER (" + this.tideMobs.size() + " LURKERS)");
      }
   }

   private void spawnWave(double var1, double var3) {
      if (this.mobs != null) {
         int var5 = Math.min(this.tideWaveCap, 3 + this.tideTier);

         for (int var6 = 0; var6 < var5 * 3 && this.tideMobs.size() < var5; var6++) {
            double[] var7 = this.findFrontierSpot(var1, var3);
            if (var7 != null) {
               GloomLurker var8 = new GloomLurker(var7[0], var7[1], var7[2], this.rng);
               var8.tideSpawned = true;
               this.mobs.mobs.add(var8);
               this.tideMobs.add(var8);
            }
         }
      }
   }

   private double[] findFrontierSpot(double var1, double var3) {
      for (int var5 = 0; var5 < 10; var5++) {
         double var6 = this.rng.nextDouble() * Math.PI * 2.0;
         int var8 = 16 + this.rng.nextInt(24);
         int var9 = (int)Math.floor(var1 + Math.cos(var6) * (double)var8);
         int var10 = (int)Math.floor(var3 + Math.sin(var6) * (double)var8);
         if (this.world.isLoaded(var9, var10)) {
            RegionSectorState.Sector var11 = this.sectors.sectorAt(this.layout, var9, var10);
            if (var11 == null || !this.isSecured(var11.id)) {
               for (int var12 = 150; var12 >= 8; var12--) {
                  int var13 = this.world.getBlock(var9, var12, var10);
                  if (var13 == -1) {
                     return null;
                  }

                  if (var13 > 0 && Blocks.solid(var13)) {
                     if (this.world.getBlock(var9, var12 + 1, var10) == 0
                        && this.world.getBlock(var9, var12 + 2, var10) == 0
                        && this.world.getBlk(var9, var12 + 1, var10) <= 7
                        && this.world.getSky(var9, var12 + 1, var10) < 8) {
                        return new double[]{(double)var9 + 0.5, (double)var12 + 1.02, (double)var10 + 0.5};
                     }
                     break;
                  }
               }
            }
         }
      }

      return null;
   }

   private void harvestResidue() {
      Iterator var1 = this.tideMobs.iterator();

      while (var1.hasNext()) {
         Mob var2 = (Mob)var1.next();
         if (var2.dead) {
            var1.remove();
            if (this.residueDrop != null && this.residueBlockId > 0) {
               this.residueDrop.accept(new double[]{var2.x, var2.y + 0.5, var2.z});
            }
         }
      }
   }

   private void endTide(boolean var1) {
      this.tidePhase = 0;
      this.tideRemaining = 0;
      this.tideMobs.clear();
      if (this.ledger != null) {
         for (RegionSectorState.Sector var3 : this.sectors.all()) {
            this.ledger.setBool(sectorEventKey(var3.id, "gloom_tide"), false);
            this.ledger.setBool(sectorEventKey(var3.id, "tide_telegraph"), false);
         }

         this.ledger.setInt("night.tide.phase", 0);
         this.ledger.setInt("night.tide.remaining", 0);
      }

      if (this.tideToast != null) {
         this.tideToast.accept(var1 ? "THE TIDE RECEDES - GLOOM TENDRIL RESIDUE LEFT BEHIND" : "THE TIDE RECEDES");
      }
   }

   private void persistTide() {
      if (this.ledger != null) {
         this.ledger.setInt("night.tide.remaining", this.tideRemaining);
      }
   }

   private boolean isSecured(String var1) {
      return this.ledger != null && "secured".equals(this.ledger.getString("sector." + var1 + ".tier", ""));
   }

   public List<Mob> tideWave() {
      return this.tideMobs;
   }

   public String telemetry() {
      return String.format(
         "night debt %.2f (%.0fW / %.0fW x %.1f)  tier %d  %s",
         this.nightDebtScore,
         this.world.electrical != null ? this.world.electrical.totalDelivered : 0.0F,
         this.referenceWattage,
         this.philosophyMultiplier(),
         this.tier,
         this.tidePhase == 1 ? "TIDE WARNING " + this.tideRemaining / 20 + "s" : (this.tidePhase == 2 ? "GLOOM TIDE " + this.tideRemaining / 20 + "s" : "calm")
      );
   }

   public void restoreTideFromLedger() {
      if (this.ledger != null) {
         this.tidePhase = Math.clamp((long)this.ledger.getInt("night.tide.phase", 0), 0, 2);
         this.tideRemaining = this.ledger.getInt("night.tide.remaining", 0);
         this.tideTier = Math.clamp((long)this.ledger.getInt("night.tide.tier", 0), 0, 4);
         this.tier = Math.clamp((long)this.ledger.getInt("night.debt.tier", 0), 0, 4);
      }
   }
}
