package bf.game;

import java.util.HashSet;
import java.util.Set;
import java.util.function.Consumer;

/**
 * Progressive quest chain in the spirit of free-roam exploration games:
 * mine, build, fight, explore biomes, delve deep, then summon and fell the
 * Husk King. Rewards XP; endless final loop keeps night hunting meaningful.
 */
public final class Quests {
    public interface Hooks {
        void grantXp(int amount);
        void toast(String message);
        String biomeName();       // biome at the player position
        double playerY();
    }

    // progress counters (fed from Main)
    public int mined, placed, kills, bossSlain;
    public final Set<String> biomes = new HashSet<>();
    public double deepestY = 999;

    private int index = 0;          // current quest
    private int killsAtStageStart;  // for repeating purge quests
    private final Hooks hooks;
    private int checkCd;

    public Quests(Hooks hooks) { this.hooks = hooks; }

    private static final record Q(String title, String goal, int reward) { }

    private static final Q[] CHAIN = {
            new Q("BREAK GROUND", "MINE 10 BLOCKS", 25),
            new Q("SETTLER", "PLACE 20 BLOCKS", 25),
            new Q("FIRST BLOOD", "SLAY 3 HUSKS", 60),
            new Q("EXPLORER", "DISCOVER 3 BIOMES", 60),
            new Q("DEEP DELVER", "DESCEND BELOW Y=30", 40),
            new Q("MONSTER SLAYER", "SLAY 10 HUSKS", 120),
            new Q("CROWN BREAKER", "FELL THE HUSK KING", 300),
            new Q("WORLD WANDERER", "DISCOVER 8 BIOMES", 200),
    };

    private static final int BOSS_STAGE = 6;   // CROWN BREAKER index

    public String title() {
        if (index < CHAIN.length) return CHAIN[index].title();
        int round = index - CHAIN.length + 1;
        return "HUSK PURGE " + round;
    }

    public String goal() {
        if (index < CHAIN.length) return CHAIN[index].goal();
        return "SLAY 8 MORE HUSKS";
    }

    public int reward() {
        if (index < CHAIN.length) return CHAIN[index].reward();
        return 80 + (index - CHAIN.length) * 15;
    }

    /** "12/25" style progress for the HUD. */
    public String progress() {
        int cur = 0, max = 1;
        switch (index) {
            case 0 -> { cur = mined; max = 10; }
            case 1 -> { cur = placed; max = 20; }
            case 2 -> { cur = kills; max = 3; }
            case 3 -> { cur = biomes.size(); max = 3; }
            case 4 -> { cur = (int) Math.max(0, 120 - deepestY); max = 90; }
            case 5 -> { cur = kills; max = 10; }
            case 6 -> { cur = Math.min(1, bossSlain); max = 1; }
            case 7 -> { cur = biomes.size(); max = 8; }
            default -> { cur = kills - killsAtStageStart; max = 8; }
        }
        return Math.min(cur, max) + "/" + max;
    }

    /** True while the boss quest is the active one (Main summons the king then). */
    public boolean bossStageActive() { return index == BOSS_STAGE; }

    public void advance() {
        hooks.grantXp(reward());
        hooks.toast("QUEST COMPLETE: " + title() + "  (+" + reward() + " XP)");
        if (index >= CHAIN.length) killsAtStageStart = kills;
        index++;
    }

    /** Called every ~20 ticks: completes the current quest when its goal is met. */
    public void tick() {
        if (--checkCd > 0) return;
        checkCd = 10;
        boolean done = false;
        if (index < CHAIN.length) {
            done = switch (index) {
                case 0 -> mined >= 10;
                case 1 -> placed >= 20;
                case 2 -> kills >= 3;
                case 3 -> biomes.size() >= 3;
                case 4 -> deepestY < 30;
                case 5 -> kills >= 10;
                case 6 -> bossSlain >= 1;
                case 7 -> biomes.size() >= 8;
                default -> false;
            };
        } else {
            done = kills - killsAtStageStart >= 8;
        }
        if (done) advance();
    }

    /** Track biome + depth progress. */
    public void explore(String biome, double y) {
        biomes.add(biome);
        deepestY = Math.min(deepestY, y);
    }

    public int questsDone() { return index; }
}
