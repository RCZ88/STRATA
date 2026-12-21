package bf.game;

import bf.audio.AudioBus;
import bf.gfx.DamageNumbers;
import bf.world.save.WorldStateLedger;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import org.lwjgl.glfw.GLFW;

public final class GameState {
   // R14B FIX (P0.1): normal play must be unobstructed - the debug overlay
   // (F3) was ON by default, so every fresh boot drew diagnostics over the
   // world. F3 remains a one-press toggle when wanted.
   public boolean debug = false;
   /** STRATA 1.0 F3+G: toggles the compact frame/tick sparkline while the
    * F3 overlay is up (toggled by the SHAPE key G with debug on). */
   public boolean debugGraph = false;
   public boolean hudOn = true;
   public int slot = 0;
   public final PlayerInventory inventory = new PlayerInventory();
   public final CombatFx fx = new CombatFx();
   /** R2-a/T1 (A3 camera): the channel-math half of the feel stack.
    * GameState.fx remains the single trauma AUTHORITY - fx.addTrauma
    * forwards into this instance; the Renderer consumes its out[9] on
    * the render clock. ONE trauma accumulator, no second owner. */
   public final bf.gfx.CameraFeedback camera = new bf.gfx.CameraFeedback();
   /** R19 W3: the A1 water place-layer runtime (regions / currents /
    * pressure / O2 projection / C1 traversal caps). Bound as the active
    * WaterRuntime by Main at boot; Player/HUD/Observe read it. */
   public final bf.water.WaterRuntime water = new bf.water.WaterRuntime();
   /** R19 W3: the A7 L0 water HUD controller (O2 arc, depth, current
    * compass, pressure bezel, immersion effects). Single instance; the
    * audio-duck request it raises is consumed by the AudioBus (single
    * owner, A7 ruling). */
   public final bf.ui.a7.HudA7Controller hudA7 = new bf.ui.a7.HudA7Controller();
   public double victoryUntil = -1.0;
   public int visorMode;
   public final DamageNumbers damageNumbers = new DamageNumbers();
   public String toast = "";
   public double toastUntil;
   public volatile String lastTabletLore;
   public static int difficulty = 1;
   public static final String[] DIFFICULTY_NAMES = new String[]{"CALM", "STANDARD", "HARSH"};
   public static final Set<Long> defeatedFoundries = ConcurrentHashMap.newKeySet();
   public static final Set<Long> defeatedForges = ConcurrentHashMap.newKeySet();
   public final AudioBus audio = new AudioBus();
   public final WorldStateLedger ledger = new WorldStateLedger();
   public boolean rewinding;
   public double rewindFrac = 1.0;
   public long rewindTarget;
   public int breakCd;
   public int placeCd;
   public boolean rmbHeld;
   public boolean lmbHeld;
   public int lmbHeldTicks;
   public int comboTicks;
   public int comboHits;
   public int hitstopTicks;
   public int lastPx = Integer.MIN_VALUE;
   public int lastPy;
   public int lastPz;
   public int heldShapeForm;
   public int heldHeightSteps;
   public int heldShapeOrient;
   public final List<Integer> equippedArmor = new ArrayList<>();
   public String formLockWarn = "";
   public int formLockWarnTicks;
   public boolean latheOpen;
   public int latheX;
   public int latheY;
   public int latheZ;
   public ItemStack latheBefore;
   public boolean latheSurge;
   public boolean machineOpen;
   public int machineX;
   public int machineY;
   public int machineZ;
   public final Random rng = new Random();
   public boolean bossRisen;
   public boolean invertY;
   public double spawnX;
   public double spawnY;
   public double spawnZ;
   public double respawnAt = -1.0;
   public double uiOpenedAt = -10.0;
   public int autosaveSec = 60;
   public double lastSaveAt;
   /** R14B P0: boot-time GPU-mode verification verdict ("" = nothing to
    *  report). Toasted once when the player first gains control. */
   public String gpuVerifyNote = "";
   public int fps;
   public double frameTimeMs;
   public double tps;
   public double tickMs;
   public int ramUsedMb;
   public int ramMaxMb;

   public void giveCreativeDefaults() {
      this.inventory.setHotbar(0, 3, 64);
      this.inventory.setHotbar(1, 4, 64);
      this.inventory.setHotbar(2, 8, 64);
      this.inventory.setHotbar(3, 6, 64);
      this.inventory.setHotbar(4, 10, 64);
      this.inventory.setHotbar(5, 9, 64);
      this.inventory.setHotbar(6, 22, 64);
      this.inventory.setHotbar(7, 23, 64);
      this.inventory.setHotbar(8, 1004, 1);
   }

   public String toast(String var1) {
      this.toast = var1;
      this.toastUntil = GLFW.glfwGetTime() + 2.6;
      return var1;
   }

   public void tickToast(double var1) {
      if (var1 > this.toastUntil) {
         this.toast = "";
      }
   }
}
