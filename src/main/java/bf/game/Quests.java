package bf.game;

import java.util.HashSet;
import java.util.Set;

public final class Quests {
   public int mined;
   public int placed;
   public int kills;
   public int bossSlain;
   public final Set<String> biomes = new HashSet<>();
   public double deepestY = 999.0;
   private int index = 0;
   private int killsAtStageStart;
   private final Quests.Hooks hooks;
   private int checkCd;
   private static final Quests.Q[] CHAIN = new Quests.Q[]{
      new Quests.Q("BREAK GROUND", "MINE 10 BLOCKS", 25),
      new Quests.Q("SETTLER", "PLACE 20 BLOCKS", 25),
      new Quests.Q("FIRST BLOOD", "SLAY 3 STRATA CREATURES", 60),
      new Quests.Q("EXPLORER", "DISCOVER 3 BIOMES", 60),
      new Quests.Q("DEEP DELVER", "DESCEND BELOW Y=30", 40),
      new Quests.Q("MONSTER SLAYER", "SLAY 10 STRATA CREATURES", 120),
      new Quests.Q("CROWN BREAKER", "FELL THE BRAMBLE SENTINEL", 300),
      new Quests.Q("WORLD WANDERER", "DISCOVER 8 BIOMES", 200)
   };
   private static final int BOSS_STAGE = 6;

   public Quests(Quests.Hooks var1) {
      this.hooks = var1;
   }

   public String title() {
      if (this.index < CHAIN.length) {
         return CHAIN[this.index].title();
      } else {
         int var1 = this.index - CHAIN.length + 1;
         return "GLOOM PURGE " + var1;
      }
   }

   public String goal() {
      return this.index < CHAIN.length ? CHAIN[this.index].goal() : "SLAY 8 MORE CREATURES";
   }

   public int reward() {
      return this.index < CHAIN.length ? CHAIN[this.index].reward() : 80 + (this.index - CHAIN.length) * 15;
   }

   public String progress() {
      int var1 = 0;
      byte var2 = 1;
      switch (this.index) {
         case 0:
            var1 = this.mined;
            var2 = 10;
            break;
         case 1:
            var1 = this.placed;
            var2 = 20;
            break;
         case 2:
            var1 = this.kills;
            var2 = 3;
            break;
         case 3:
            var1 = this.biomes.size();
            var2 = 3;
            break;
         case 4:
            var1 = (int)Math.max(0.0, 120.0 - this.deepestY);
            var2 = 90;
            break;
         case 5:
            var1 = this.kills;
            var2 = 10;
            break;
         case 6:
            var1 = Math.min(1, this.bossSlain);
            var2 = 1;
            break;
         case 7:
            var1 = this.biomes.size();
            var2 = 8;
            break;
         default:
            var1 = this.kills - this.killsAtStageStart;
            var2 = 8;
      }

      return Math.min(var1, var2) + "/" + var2;
   }

   public boolean bossStageActive() {
      return this.index == 6;
   }

   public void advance() {
      this.hooks.grantXp(this.reward());
      this.hooks.toast("QUEST COMPLETE: " + this.title() + "  (+" + this.reward() + " XP)");
      if (this.index >= CHAIN.length) {
         this.killsAtStageStart = this.kills;
      }

      this.index++;
   }

   public void tick() {
      if (--this.checkCd <= 0) {
         this.checkCd = 10;
         boolean var1 = false;
         if (this.index < CHAIN.length) {
            var1 = switch (this.index) {
               case 0 -> this.mined >= 10;
               case 1 -> this.placed >= 20;
               case 2 -> this.kills >= 3;
               case 3 -> this.biomes.size() >= 3;
               case 4 -> this.deepestY < 30.0;
               case 5 -> this.kills >= 10;
               case 6 -> this.bossSlain >= 1;
               case 7 -> this.biomes.size() >= 8;
               default -> false;
            };
         } else {
            var1 = this.kills - this.killsAtStageStart >= 8;
         }

         if (var1) {
            this.advance();
         }
      }
   }

   public void explore(String var1, double var2) {
      this.biomes.add(var1);
      this.deepestY = Math.min(this.deepestY, var2);
   }

   public int questsDone() {
      return this.index;
   }

   public interface Hooks {
      void grantXp(int var1);

      void toast(String var1);

      String biomeName();

      double playerY();
   }

   private static record Q(String title, String goal, int reward) {
   }
}
