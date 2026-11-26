package bf.game;

import bf.game.Blocks;

import static org.lwjgl.glfw.GLFW.glfwGetTime;

/**
 * STRATA Phase 1B: session state extracted from the old Main god-class.
 * Pure data + tiny helpers - no GLFW window ownership, no rendering, no world
 * logic. Main orchestrates, InputController drives it, CommandDispatcher
 * mutates it through commands.
 *
 * Phase 2 upgrades: the int[] hotbar became a full 36-slot PlayerInventory
 * (ItemStacks with durability), and CombatFx carries the decaying sensory
 * post-FX state (damage/stun/blind/gloom) that feeds the GameplayStateUBO.
 */
public final class GameState {

    // ---- HUD / diagnostics ----
    public boolean debug = true;
    public boolean hudOn = true;

    // ---- hotbar / inventory ----
    public int slot = 0;
    public final PlayerInventory inventory = new PlayerInventory();

    /** Creative-mode default hotbar (used for NEW creative sessions; survival
     *  starts empty - you punch trees, you earn your tools). */
    public void giveCreativeDefaults() {
        inventory.setHotbar(0, Blocks.STONE, 64);
        inventory.setHotbar(1, Blocks.COBBLESTONE, 64);
        inventory.setHotbar(2, Blocks.PLANKS, 64);
        inventory.setHotbar(3, Blocks.LOG, 64);
        inventory.setHotbar(4, Blocks.GLASS, 64);
        inventory.setHotbar(5, Blocks.WATER, 64);
        inventory.setHotbar(6, Blocks.GLOWSTONE, 64);
        inventory.setHotbar(7, Blocks.BRICK, 64);
        inventory.setHotbar(8, Tools.BASE + 4, 1);   // stone_pickaxe
    }

    // ---- Phase 2A: sensory combat + gloom post-FX ----
    public final CombatFx fx = new CombatFx();

    // ---- Phase 2B: boss victory banner (non-pausing) ----
    public double victoryUntil = -1;

    // ---- Phase 4: visor lens mode (V key): 0 = off, 1 = CURRENT/electrical, 2 = STRUCTURAL ----
    public int visorMode;

    // ---- Phase 4: diegetic melee damage readout (world-anchored numerals) ----
    public final bf.gfx.DamageNumbers damageNumbers = new bf.gfx.DamageNumbers();

    // ---- toast ----
    public String toast = "";
    public double toastUntil;

    // ---- chronoshard rewind ----
    public boolean rewinding;
    public double rewindFrac = 1.0;
    public long rewindTarget;

    // ---- interaction cooldowns / placement dedup ----
    public int breakCd, placeCd;
    public boolean rmbHeld;
    public int lastPx = Integer.MIN_VALUE, lastPy, lastPz;

    // ---- quest hooks ----
    public boolean bossRisen;

    // ---- spawn / respawn ----
    public double spawnX, spawnY, spawnZ;
    public double respawnAt = -1;

    // ---- text-UI leak guard: timestamp of the keypress that opened a text UI ----
    public double uiOpenedAt = -10;

    // ---- save system ----
    public int autosaveSec = 60;       // 0 = autosave off
    public double lastSaveAt;

    /** Sets the toast text shown above the hotbar for ~2.6 s. */
    public String toast(String s) {
        toast = s;
        toastUntil = glfwGetTime() + 2.6;
        return s;
    }

    /** Clears the toast once its time is up. Call once per frame. */
    public void tickToast(double now) {
        if (now > toastUntil) toast = "";
    }
}
