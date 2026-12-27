package bf;

import bf.audio.AudioBus;
import bf.audio.OpenAlBackend;
import bf.audio.Synth;
import bf.debug.PerfLogger;
import bf.debug.PerfTrace;
import bf.debug.PhysicsProbe;
import bf.debug.SelfTest;
import bf.debug.StallWatchdog;
import bf.entity.BallisticProjectile;
import bf.entity.BoxmodelMob;
import bf.entity.CampSystem;
import bf.entity.Critter45a1;
import bf.entity.EntityManager;
import bf.entity.FeralAutomaton;
import bf.entity.GloomLurker;
import bf.entity.GloomStalker;
import bf.entity.IronColossus;
import bf.entity.KilnWarden;
import bf.entity.Mob;
import bf.entity.MobManager;
import bf.entity.MossStalker;
import bf.entity.OphirAbyssalLeviathan;
import bf.entity.Player;
import bf.entity.SlagHound;
import bf.entity.SolisZeroBrokenRelay;
import bf.entity.Valkor;
import bf.entity.ValkorIronColossus;
import bf.game.Barks;
import bf.game.BlockRegistry;
import bf.game.Blocks;
import bf.game.CampaignStateMachine;
import bf.game.Combat;
import bf.game.Crafting;
import bf.game.GameSettings;
import bf.game.GameState;
import bf.game.InputController;
import bf.game.ItemRegistry;
import bf.game.Journal;
import bf.game.Quests;
import bf.game.RegionSectorState;
import bf.game.RelayLogs;
import bf.game.TerritorySystem;
import bf.game.Tools;
import bf.gfx.BootOverlay;
import bf.gfx.GpuPrefs;
import bf.gfx.HandRenderer;
import bf.gfx.Hud;
import bf.gfx.MobRenderer;
import bf.gfx.Renderer;
import bf.gfx.Settings;
import bf.gfx.Shader;
import bf.gfx.ShaderCache;
import bf.phys.Aabb;
import bf.phys.Raycast;
import bf.phys.StructuralSystem;
import bf.ui.CommandDispatcher;
import bf.ui.Console;
import bf.ui.Inventory;
import bf.ui.Menu;
import bf.util.LongIntMap;
import bf.util.LongObjMap;
import bf.util.WinIme;
import bf.world.BlueprintGhostManager;
import bf.world.Chunk;
import bf.world.ChunkManager;
import bf.world.ElectricalSystem;
import bf.world.World;
import bf.world.WorldGen;
import bf.world.gen.StructureLoader;
import bf.world.save.SaveManager;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import org.lwjgl.glfw.Callbacks;
import org.lwjgl.glfw.GLFW;
import org.lwjgl.glfw.GLFWErrorCallback;
import org.lwjgl.glfw.GLFWVidMode;
import org.lwjgl.opengl.GL;
import org.lwjgl.opengl.GL45C;
import org.lwjgl.opengl.GLDebugMessageCallback;

public final class Main {
   private static long window;
   /** R20.2: amortized clock for the strata.vfx.v2 ambient emitter refresh. */
   private static double r20fxClock = 99.0D;

   // R14 E1: frame statistics + GPU timer + GC monitor (F3/bench evidence)
   private static final bf.gfx.FrameStats perfStats = new bf.gfx.FrameStats();
   private static long gcWindowStart = System.nanoTime();
   private static long gcPauseWindowMs;
   private static volatile boolean glInstrumentationReady;
   private static int width = 1280;
   private static long prevSwapNanos;
   private static boolean vsyncApplied;
   private static int height = 720;
   /** R39-A: --win pinned the launch geometry - saved winW/winH must not
    * override an explicit CLI size (the old boot order let user_settings.json
    * stomp --win every launch: "[window] 1280x1080" on a --win 1280x720
    * run, the R39 evidence's resolution mismatch). */
   private static boolean cliWin;
   private static boolean glReady = false;
   private static Renderer renderer;
   private static ChunkManager manager;
   private static World world;
   private static Hud hud;
   private static Inventory inv;
   private static Menu menu;
   private static Journal journal;
   private static MobManager mobs;
   private static EntityManager entities;
   private static HandRenderer hand;
   private static Quests quests;
   private static Player player;
   private static GameState state;

   /** KING TIDE §1.7: the live combat state for the F3 tuning readout. */
   public static GameState liveState() {
      return state;
   }
   /** R19 W3: single-owner audio-duck scratch (A7 raises via consumeAudioDuckRequest; the AudioBus executes). */
   private static final float[] hudDuckScratch = new float[2];
   private static CampaignStateMachine campaign;
   private static RegionSectorState sectors;
   private static boolean campaignBusy;
   private static CampSystem camps;
   private static bf.entity.NpcManager npcs;
   private static bf.world.PropPlacer props;
   private static final bf.world.BossArenaController arenaLock = new bf.world.BossArenaController();
   private static final List<Mob> renderMobs = new ArrayList<>();
   private static TerritorySystem territory;
   private static InputController input;
   private static CommandDispatcher commands;
   private static SaveManager save;
   private static OpenAlBackend audioOut;
   private static double stepAccum;
   private static double lastStepX = Double.NaN;
   private static double lastStepZ;
   private static double strokeAccum;
   private static int worldTickCounter;
   private static PerfLogger perfLog;
   private static StallWatchdog watchdog;
   private static String inputTeleportArg;

   /** W2 (SEAM-5): the PLAYER animation event runtime - the ONE player
    * dispatcher (the mob channel is BoxmodelMob.fireClipCosmeticEvents).
    * Constructed once at boot, owned by Main for its lifetime; the sink is
    * the LIVE consumer set (state.audio / CombatFx.addTrauma / particles),
    * NOT the R15Checks harness stub. Null only before boot completes. */
   private static bf.gfx.AnimRuntime.Player playerAnim;
   /** R39-D: THE loadout instance - Kit screens used to receive a DIFFERENT
    * fresh empty WeaponLoadout on every loadout() call (the inventory/rig/
    * armor/weapon/hotbar state read disconnected). One shared instance bound
    * to the authoritative inventory/equipment state; the hand lanes already
    * read state.inventory.heldId directly, so this is the read-side
    * projection for the screens. */
   private static final bf.item.WeaponLoadout PLAYER_LOADOUT = new bf.item.WeaponLoadout();
   /** W1: --tp-body - boot straight into the third-person body view
    * (debug/evidence CLI; pairs with --shot <frame> to capture the body). */
   private static boolean tpBodyArg;
   private static String[] bootArgs = new String[0];
   private static final Set<Long> defeatedFoundries = GameState.defeatedFoundries;
   private static final Set<Long> defeatedForges = GameState.defeatedForges;
   private static long valkorSlamSeq = -1L;
   // STRATA 1.0 perf: primitive per-tick turret heat/fire maps (was boxed
   // HashMap<Long,Integer> - one Long + Integer per turret per tick).
   private static final LongIntMap turretFireCd = new LongIntMap();
   private static final LongIntMap turretHeat = new LongIntMap();
   // STRATA 1.0 perf: ...and the third turret map. Its values are Mob refs, so
   // it swaps to the primitive-KEY companion (LongObjMap) - same get-null /
   // put / remove semantics as the old HashMap<Long,Mob>, no boxed Longs.
   private static final LongObjMap<Mob> turretTarget = new LongObjMap<>();
   private static int tetherHumCd;
   private static int weakpointToastCd;
   /** STRATA 1.0 F3: live count of structural weakpoints inside the active
    * tether-stake aura (computed by tetherAuraTick each world tick). */
   public static int tetherAuraCount;
   /** v6 SIMULATION settings: last-pushed SimSettings.rev (-1 = push at boot). */
   private static int simSettingsRev = -1;
   private static int fractureWarnedThisTick;
   private static int fractureWarnedTotal;
   private static long lastFractureLogNs;
   private static double perfGuardWarmupAt = -1.0;
   private static double perfGuardNextAt = -1.0;
   private static int perfGuardLowStreak;
   private static boolean perfGuardSteppedDown;
   private static int proxyCd;
   // STRATA 1.0 perf: reused per-frame query lists (visibleMachines /
   // ghostsNear fill-into overloads) - the renderer only reads them during
   // the same frame's render(), so single-threaded reuse is safe.
   private static final List<int[]> machineView = new ArrayList<>();
   private static final List<int[]> ghostView = new ArrayList<>();
   // STRATA 1.0 perf: live-region text rebuild cache (block-column keyed).
   private static int liveRegionX = Integer.MIN_VALUE;
   private static int liveRegionZ = Integer.MIN_VALUE;
   // STRATA 1.0: rate-limited System.gc() safe-transition hints (30 s floor).
   private static long lastGcHintMs;
   private static boolean wasUiOpen;
   /** R39: frame-crash crash.log append rate limit (first 20 per session;
   * the CME storm wrote hundreds and the read-all+rewrite-all was O(n^2) on
   * the render thread). */
   private static int frameCrashLogCount;
   /** R39-A: a window drag-resize never persisted winW/winH (only the
   * settings display row did) - the dragged size was permanently lost on the
   * next boot. The framebuffer callback records the pending size; the frame
   * loop persists it once the size has been stable for >0.5 s. */
   private static double lastResizeEventAt = -1.0;
   private static int pendingWinW = -1;
   private static int pendingWinH = -1;

   private static List<String> launchArguments() {
      try {
         String[] var0 = ProcessHandle.current().info().arguments().orElse(null);
         if (var0 != null && var0.length > 0) {
            return Arrays.asList(var0);
         }
      } catch (Exception var1) {
      }

      ArrayList var2 = new ArrayList();
      var2.add("bf.Main");
      var2.addAll(Arrays.asList(bootArgs));
      return var2;
   }

   public static void main(String[] var0) {
      System.setProperty("java.awt.headless", "true");
      // R13 UI comparison: --ui-prototype=rml|kit mounts a candidate UI
      // inside the real game (see bf.ui.prototype.UiProto).
      bf.ui.prototype.UiProto.parseArgs(var0);
      bf.ui.Ui.parseUiArgs(var0);
      Thread.setDefaultUncaughtExceptionHandler((var0x, var1x) -> {
         String var2 = "[crash] thread=" + var0x.getName() + " " + var1x + "\n";

         for (StackTraceElement var6x : var1x.getStackTrace()) {
            var2 = var2 + "    at " + var6x + "\n";
         }

         System.err.print(var2);

         try {
            Files.writeString(Path.of("crash.log"), Files.exists(Path.of("crash.log")) ? Files.readString(Path.of("crash.log")) + "\n" + var2 : var2);
         } catch (Exception var7x) {
         }
      });

      try {
         BlockRegistry.load();
         ItemRegistry.load();
         // R15 (S3): the authoritative attack registry - validated at boot,
         // refuses to start on a broken attacks.json
         bf.game.AttackDefs.load();
         // R15 (S7): the enemy combat controller - validated at boot
         bf.entity.EnemyBrain.load();
         // R15 (S8): the boss encounter data layer over bosses.json canon
         bf.entity.BossPhases.load(bf.entity.MobManager.bossDefMap());
         // R15 (S10): the unlock registry - validated at boot
         bf.game.Progression.load();
         Crafting.load();
      } catch (Exception var84) {
         throw new RuntimeException("registry", var84);
      }

      long var1 = 1337L;
      // R21: render distance now boots from the persisted settings row
      // (display.renderDistance, default 12 = the LONGER default the owner
      // asked for) instead of the old hardcoded 8 that every boot reset to.
      int var3 = 12;
      try {
         var3 = Math.max(4, Math.min(24, (int) bf.gfx.Settings.get().num("renderDistance", 12.0)));
      } catch (Throwable varRdEx) {
      }
      boolean var4 = false;
      int var5 = -1;
      int var6 = -1;
      double var7 = 0.0;
      bootArgs = var0;
      boolean var9 = false;
      boolean var10 = false;

      for (int var11 = 0; var11 < var0.length; var11++) {
         if ("--seed".equals(var0[var11]) && var11 + 1 < var0.length) {
            var1 = Long.parseLong(var0[++var11]);
            var9 = true;
         } else if ("--rd".equals(var0[var11]) && var11 + 1 < var0.length) {
            var3 = Math.max(2, Math.min(16, Integer.parseInt(var0[++var11])));
         } else if ("--selftest".equals(var0[var11])) {
            var4 = true;
         } else if ("--syncmesh".equals(var0[var11])) {
            var10 = true;
         } else if ("--shot".equals(var0[var11]) && var11 + 1 < var0.length) {
            var5 = Integer.parseInt(var0[++var11]);
         } else if ("--debugview".equals(var0[var11]) && var11 + 1 < var0.length) {
            var6 = Integer.parseInt(var0[++var11]);
         } else if ("--tp".equals(var0[var11]) && var11 + 1 < var0.length) {
            inputTeleportArg = var0[++var11];
         } else if ("--tp-body".equals(var0[var11])) {
            tpBodyArg = true;
         } else if ("--seconds".equals(var0[var11]) && var11 + 1 < var0.length) {
            var7 = Double.parseDouble(var0[++var11]);
         } else if ("--win".equals(var0[var11]) && var11 + 1 < var0.length) {
            // R29: explicit launch window size ("--win 1920x1080") - the fixed
            // 1280x720 default made every GL capture harness read the same
            // geometry regardless of the Xvfb screen behind it.
            // R39-A: a successful parse ALSO pins the size for the whole boot
            // (see the winW/winH block below) - the saved settings row may no
            // longer override an explicit --win.
            try {
               String[] var13 = var0[++var11].toLowerCase().split("x");
               width = Math.max(320, Integer.parseInt(var13[0]));
               height = Math.max(240, Integer.parseInt(var13[1]));
               cliWin = true;
            } catch (Exception var14) {
               System.err.println("[main] bad --win value: " + var14);
            }
         }
      }

      bf.debug.GLGate.configure(var0);
      bf.debug.BenchMode.configure(var0);
      bf.debug.R36Gate.configure(var0);
      // W1 OBSERVE (hook D): the deterministic scene runner (--observe-scene).
      // Parses the scene spec BEFORE the world is created so the fixed seed
      // below can take effect.
      bf.debug.ObserveScene.configure(var0);
      // W2 (A5/T1): the ASSET PROBE runner (--asset-probe). Same pre-world
      // contract: the spec is parsed before the seed decision.
      bf.debug.AssetProbe.configure(var0);

      if ("1".equals(System.getenv("BF_SYNC_MESH"))) {
         var10 = true;
      }

      // W1 OBSERVE (hook D): a scene run pins the world seed - fixed, never
      // restored from the save (deterministic capture contract).
      if (bf.debug.ObserveScene.active()) {
         var1 = bf.debug.ObserveScene.seed();
         var9 = true;
      }

      // W2: a probe run pins its seed the same way.
      if (bf.debug.AssetProbe.active()) {
         var1 = bf.debug.AssetProbe.seed();
         var9 = true;
      }

      GLFWErrorCallback.createPrint(System.err).set();
      if (!GLFW.glfwInit()) {
         throw new IllegalStateException("GLFW init failed");
      } else {
         if ("1".equals(System.getenv("BF_X11"))) {
            try {
               int var87 = GLFW.class.getField("GLFW_PLATFORM").getInt(null);
               int var12 = GLFW.class.getField("GLFW_PLATFORM_X11").getInt(null);
               GLFW.glfwInitHint(var87, var12);
            } catch (ReflectiveOperationException var83) {
            }
         }

         GLFW.glfwWindowHint(139266, 4);
         GLFW.glfwWindowHint(139267, 5);
         GLFW.glfwWindowHint(139272, 204801);
         GLFW.glfwWindowHint(139270, 1);
         GLFW.glfwWindowHint(139271, 1);

         try {
            long varR39Mon = GLFW.glfwGetPrimaryMonitor();
            GLFWVidMode varR39Vid = varR39Mon != 0L ? GLFW.glfwGetVideoMode(varR39Mon) : null;
            int varR39MonW = varR39Vid != null ? varR39Vid.width() : 0;
            int varR39MonH = varR39Vid != null ? varR39Vid.height() : 0;
            int var88 = (int)Settings.get().num("winW", 0.0);
            int var90 = (int)Settings.get().num("winH", 0.0);
            if (!cliWin && var88 >= 640 && var90 >= 480) {
               // R39-A: saved geometry ONLY when --win did not pin a size,
               // clamped to the live monitor (a stale save from a bigger or
               // removed display must never open a window larger than the
               // desktop - the old code applied winW/winH verbatim), and with
               // the acceptance threshold aligned to the write path
               // (applyWindowMode persists >= 640x480; the old >= 800x600 read
               // silently discarded any smaller saved size = "my window size
               // reset every boot").
               width = varR39MonW > 0 ? Math.min(var88, varR39MonW) : var88;
               height = varR39MonH > 0 ? Math.min(var90, varR39MonH) : var90;
            } else if (!cliWin) {
               if (varR39Vid != null) {
                  width = varR39Vid.width();
                  height = varR39Vid.height();
               } else {
                  width = Math.max(width, 1920);
                  height = Math.max(height, 1080);
               }
            } else if (varR39MonW > 0) {
               // --win pinned the size; clamp the CLI value to the desktop
               // too, so a bad CLI number cannot exceed the monitor.
               width = Math.max(320, Math.min(width, varR39MonW));
               height = Math.max(240, Math.min(height, varR39MonH));
            }

            System.out.println("[window] " + width + "x" + height + (cliWin ? " (--win pinned)" : (var88 >= 640 && var90 >= 480 ? " (saved)" : " (fallback)")));
         } catch (Exception var86) {
         }

         window = GLFW.glfwCreateWindow(width, height, "STRATA 1.0 - The Living Grid", 0L, 0L);
         if (window == 0L) {
            throw new IllegalStateException("Window failed (need OpenGL 4.5)");
         } else {
            WinIme.detach(window);
            // R18 W1: the Linux twin — strips Ctrl+Space from the Fedora
            // GNOME/IBus input-source switcher while the game runs (restores
            // on exit; self-heals after a hard kill; never throws).
            bf.util.LinuxIme.guard(window);
            GLFW.glfwMakeContextCurrent(window);
            GLFW.glfwSwapInterval(Settings.get().bool("vsync") ? 1 : 0);
            GL.createCapabilities();
            glReady = true;
            String var89 = GL45C.glGetString(7936);
            String var91 = GL45C.glGetString(7937);
            String var92 = GL45C.glGetString(7938);
            System.out
               .println(
                  "[GL] vendor="
                     + var89
                     + " | renderer="
                     + var91
                     + " | version="
                     + var92
                     + (GpuPrefs.looksIntegrated(var91) ? "  [!] INTEGRATED ADAPTER DETECTED - Settings > Graphics > Preferred GPU switches it" : "")
               );
            GpuPrefs.noteGlAdapter(var89, var91);
            if (GpuPrefs.looksIntegrated(var91)) {
               System.out
                  .println(
                     "[gpu] ACTION: PLAY_WINDOWS.bat now sets the Windows GPU preference for java.exe (GpuPreference=2) - run the game through the .bat (or set Settings > GRAPHICS > PREFERRED GPU + APPLY, then restart) to force the discrete NVIDIA/AMD adapter."
                  );
            }

            // R14B P0: verify the SAVED GPU mode against the REAL vendor of
            // this process's GL context. A preference can only ever take
            // effect through a relaunch, so a mismatch is reported honestly
            // instead of silently pretending the selector worked.
            // Construct GameState before storing the verdict. The old order
            // left state null during the first boot on a hybrid-GPU mismatch,
            // turning a diagnostic into a startup NPE.
            state = new GameState();
            String gpuVerifyNote = null;
            if (!GpuPrefs.isWindows()) {
               GpuPrefs.LinuxGpu varGpu = GpuPrefs.loadLinux();
               String varVendor = String.valueOf(var89 == null ? "" : var89).toLowerCase();
               if (varGpu == GpuPrefs.LinuxGpu.NVIDIA_OFFLOAD
                   && !(varVendor.contains("nvidia") || String.valueOf(var91 == null ? "" : var91).toLowerCase().contains("nvidia"))) {
                  System.out.println("[gpu] VERIFY FAILED: NVIDIA offload was saved but this process runs vendor=" + var89 + " (" + var91 + ") - the restart did not engage the NVIDIA driver");
                  // R39-F: the actionable one-liner. On XWayland/GLX the ONLY
                  // pair that engages the NVIDIA driver is __NV_PRIME_RENDER_OFFLOAD
                  // + __GLX_VENDOR_LIBRARY_NAME (DRI_PRIME is Mesa-to-Mesa only
                  // and does nothing for the NVIDIA GLX driver - almost
                  // certainly why the saved restart landed on Intel).
                  System.out.println("[gpu] MANUAL FIX: __NV_PRIME_RENDER_OFFLOAD=1 __GLX_VENDOR_LIBRARY_NAME=nvidia "
                     + "java -cp \"" + System.getProperty("java.class.path") + "\" bf.Main"
                     + (System.getenv("WAYLAND_DISPLAY") != null ? "   (XWayland/GLX: __GLX_VENDOR_LIBRARY_NAME is REQUIRED; DRI_PRIME does not apply to NVIDIA)" : ""));
                  gpuVerifyNote = "GPU MODE NOT ACTIVE - NVIDIA OFFLOAD REQUESTED BUT RUNNING ON " + (var91 == null ? "?" : var91.toUpperCase()) + " - CHECK YOUR DRIVER SETUP";
               } else if (varGpu == GpuPrefs.LinuxGpu.NVIDIA_OFFLOAD) {
                  System.out.println("[gpu] VERIFY OK: NVIDIA offload active - vendor=" + var89 + " renderer=" + var91);
                  gpuVerifyNote = "GPU MODE ACTIVE: NVIDIA OFFLOAD - " + (var91 == null ? "?" : var91.toUpperCase());
               }
            }

            Shader.rendererTag = var91 == null ? "" : var91;
            Shader.versionTag = var92 == null ? "" : var92;
            if (gpuVerifyNote != null) {
               state.gpuVerifyNote = gpuVerifyNote;
            }
            // R2-a/T1: bind the camera channel owner behind GameState.fx -
            // ONE trauma accumulator (fx.addTrauma forwards into it).
            state.fx.bindCamera(state.camera);
            // R19 W3: bind the water place-layer runtime as the engine-wide
            // active instance (the Observe/CombatClock static-binding pattern)
            // so Player / InputController / HeadlessTest all read ONE runtime.
            bf.water.WaterRuntime.bind(state.water);
            save = SaveManager.open();
            Map var14 = save.hasSave() ? save.readMeta() : Map.of();
            if (!var9 && var14.containsKey("seed")) {
               try {
                  var1 = Long.parseLong((String)var14.get("seed"));
                  System.out.println("[save] restoring saved world (seed " + var1 + ")");
               } catch (NumberFormatException var82) {
               }
            }

            world = new World(var1);
            // KING TIDE §3.1 (R26): install the world-seeded Gerstner wave
            // field (the canonical CPU wave authority - buoyancy queries, the
            // debug overlay's wave height, and the float64 phase upload set
            // for the water shader lane).
            bf.water.WaveField.install(new bf.water.WaveField(world.seed));
            if (var14.containsKey("day_time")) {
               try {
                  world.dayTime = Math.clamp(Double.parseDouble((String)var14.get("day_time")), 0.0, 0.999);
               } catch (NumberFormatException var81) {
               }
            }

            if (var14.containsKey("weather")) {
               try {
                  world.weather.restore(
                     (String)var14.get("weather"),
                     Float.parseFloat((String)var14.getOrDefault("weather_intensity", "0")),
                     Boolean.parseBoolean((String)var14.getOrDefault("weather_auto", "true"))
                  );
               } catch (Exception var79w) {
                  System.out.println("[save] weather meta unreadable, starting clear (" + var79w + ")");
               }
            }

            try {
               if (System.getenv("BF_TIME") != null) {
                  world.dayTime = Math.clamp(Double.parseDouble(System.getenv("BF_TIME")), 0.0, 0.999);
               }
            } catch (NumberFormatException var80) {
            }

            world.savedChunks = save.loadChunks(world.seed);
            if (!world.savedChunks.isEmpty()) {
               System.out.println("[save] " + world.savedChunks.size() + " edited chunk(s) queued for restore");
            }

            world.savedExtras = save.loadExtras(world.seed);
            if (!world.savedExtras.isEmpty()) {
               System.out.println("[save] " + world.savedExtras.size() + " chunk(s) carry placement/ghost records");
            }

            state.ledger.loadFrom(save, world.seed);
            state.ledger.applyDefeats(GameState.defeatedFoundries, GameState.defeatedForges);
            Crafting.refreshEra(state.ledger);
            if (!GameState.defeatedFoundries.isEmpty() || !GameState.defeatedForges.isEmpty()) {
               System.out
                  .println(
                     "[ledger] restored "
                        + (GameState.defeatedFoundries.size() + GameState.defeatedForges.size())
                        + " boss-arena defeat(s) for seed "
                        + world.seed
                  );
            }

            campaign = CampaignStateMachine.load();
            sectors = RegionSectorState.load();
            int var93 = campaign.evaluate(state.ledger);
            state.ledger.addListener((var0x, var1x, var2, var4x) -> {
               if (!campaignBusy) {
                  campaignBusy = true;

                  try {
                     campaign.evaluate(state.ledger);
                  } finally {
                     campaignBusy = false;
                  }
               }
            });
            Barks.load();
            Barks.attach(state.ledger, () -> (double)((float)GLFW.glfwGetTime()));
            RelayLogs.load();
            state.ledger.addListener((var0x, var1x, var2, var4x) -> Barks.evaluate());
            if (!state.ledger.getBool("world.booted")) {
               state.ledger.setBool("world.booted", true);
               Barks.onWorldStart();
            }

            if (var93 > 0) {
               System.out.println("[campaign] restored world completed " + var93 + " milestone(s)");
            }

            System.out.println("[campaign] " + campaign.size() + " milestones armed; " + sectors.count() + " tactical sectors online");
            mobs = new MobManager(var1);
            entities = new EntityManager(world, var1);
            // v5.8 FALLING ANIMATION: chopped/crumbling logs become real
            // falling-block entities (see World.crumbleLog).
            world.fallingSpawner = (var1x, var2x, var3x, var4x) -> entities.spawnFalling(var1x, var2x, var3x, var4x, false, null);
            BallisticProjectile.MOB_SOURCE = () -> mobs.mobs;
            wireStageC();
            wireStageD();
            Console var16 = new Console();
            journal = new Journal(world);
            renderer = new Renderer();
            String var17 = GL45C.glGetString(7937);
            renderer.softwareGL = var17 != null && var17.toLowerCase().matches(".*(llvmpipe|softpipe|swiftshader|software).*");
            if (renderer.softwareGL) {
               renderer.rtx.gi = 0;
               renderer.rtx.ssr = false;
               System.out.println("[Perf] Software renderer detected - RT GI/SSR off for playability (CSM+GTAO+TAA run at degraded sizes)");
            }

            try {
               Settings.get().apply(renderer);
            } catch (Exception var79) {
               System.err.println("[settings] preset apply failed: " + var79);
            }

            try {
               if (Settings.get().freshInstall() && !renderer.softwareGL && GpuPrefs.looksDiscrete(GL45C.glGetString(7937))) {
                  Settings.get().applyPreset("high");
                  Settings.get().apply(renderer);
                  System.out.println("[settings] discrete GPU detected - fresh-install preset HIGH");
               }
            } catch (Exception var78) {
               // R39-A: the old empty catch could hide a preset-clobber failure
               // AND the freshInstall() misdetection path entirely.
               System.err.println("[settings] fresh-install preset check failed: " + var78);
            }

            // R39-A SETTINGS TRUTH LINE: the boot values the engine actually
            // loaded, in one place, so "my settings reset" is diagnosable in
            // a single log line (full authoritative-path + sha256 proof needs
            // the Settings.java sidecar - see the R39 report's non-bundled
            // specs; this line pins the loaded VALUES either way).
            try {
               System.out.println("[settings] " + Settings.get().truthLine());
               System.out.println("[settings] boot truth preset=" + Settings.get().presetName
                  + " freshInstall=" + Settings.get().freshInstall()
                  + " winW=" + (int)Settings.get().num("winW", 0.0)
                  + " winH=" + (int)Settings.get().num("winH", 0.0)
                  + " uiScale=" + Settings.get().num("uiScale", 1.0)
                  + " renderDistance=" + Settings.get().num("renderDistance", 12.0)
                  + " textureQualityIdx=" + (int)Settings.get().num("textureQualityIdx", 0.0)
                  + " playerRigIdx=" + (int)Settings.get().num("playerRigIdx", 0.0)
                  + " taa=" + Settings.get().bool("taa")
                  + " vsync=" + Settings.get().bool("vsync"));
            } catch (Throwable varR39Truth) {
               System.err.println("[settings] boot truth UNREADABLE: " + varR39Truth);
            }

            int[] var18 = new int[1];
            int[] var19 = new int[1];
            GLFW.glfwGetFramebufferSize(window, var18, var19);
            width = var18[0];
            height = var19[0];
            GL45C.glViewport(0, 0, width, height);
            BootOverlay var20 = null;

            try {
               var20 = new BootOverlay(window, width, height, "STRATA", "GPU: " + (var91 == null ? "UNKNOWN" : var91));
               var20.frame();
               BootOverlay var20b = var20;
               Thread var22 = new Thread(() -> {
                  int var1x = -1;
                  long var2 = System.currentTimeMillis();

                  while (!var20b.isClosed()) {
                     try {
                        Thread.sleep(500L);
                     } catch (InterruptedException var5x) {
                        return;
                     }

                     if (var20b.stepsDone() != var1x) {
                        var1x = var20b.stepsDone();
                        var2 = System.currentTimeMillis();
                     } else if (System.currentTimeMillis() - var2 > 5000L) {
                        System.err.println("[boot] step '" + var20b.current() + "' has taken >5s (driver compile?) - continuing");
                        var2 = System.currentTimeMillis();
                     }
                  }
               }, "boot-watchdog");
               var22.setDaemon(true);
               var22.start();
            } catch (Throwable var77) {
               System.err.println("[boot] progress overlay unavailable (continuing headless-style): " + var77);
            }

            renderer.init(var20);
            if (var20 != null) {
               var20.finish();
            }

            System.out.println("[shaders] " + ShaderCache.telemetry());

            try {
               renderer.designBridge.loadAll();
               world.electrical.loadDefs();
            } catch (Exception var76) {
               System.err.println("[grid] Phase 4 data load failed (machines unavailable): " + var76);
            }

            System.out
               .println(
                  "[grid] machines.json: " + world.electrical.machineDefs().size() + " defs, " + renderer.designBridge.models().size() + " boxmodels loaded"
               );
            // STRATA 1.0 gfx: boot asset validation - every silent-failure class
            // the asset wave can hit is linted here (clip/bone cross-refs, machine
            // model/anim targets, paint recipes, entity model coverage) and dumped
            // to asset_report.json. setEntityModelResolver exists in this tree, so
            // Main wires the render-path oracle BEFORE runAll (the boxmodel side:
            // mobModel resolves own key -> canon fallback -> shared alias).
            try {
               bf.gfx.AssetValidator.setEntityModelResolver(varKey -> renderer.designBridge.mobModel(varKey) != null);
               bf.gfx.AssetValidator varValidator = bf.gfx.AssetValidator.runAll(renderer.designBridge, world.electrical);
               varValidator.writeReport(java.nio.file.Path.of("asset_report.json"));
               System.out.println("[assets] validator: " + varValidator.findings().size() + " findings -> asset_report.json");
            } catch (Throwable varAv) {
               System.err.println("[assets] validator failed: " + varAv);
            }
            Valkor.bindModel(renderer.designBridge.model("valkor"));
            GloomStalker.bindModel(renderer.designBridge.model("gloom_stalker"));
            IronColossus.bindModel(renderer.designBridge.model("iron_colossus"));
            FeralAutomaton.bindModel(renderer.designBridge.model("feral_automaton"));
            Critter45a1.bindModel(renderer.designBridge.model("untitled_45a1"));
            MossStalker.bindModel(renderer.designBridge.model("moss_stalker"));
            GloomLurker.bindModel(renderer.designBridge.model("gloom_lurker"));
            SlagHound.bindModel(renderer.designBridge.model("slag_hound"));
            KilnWarden.bindModel(renderer.designBridge.model("kiln_warden"));
            ValkorIronColossus.bindModel(renderer.designBridge.model("valkor_iron_colossus"));
            // STRATA 1.0 gfx: the entity's ACTUAL modelKey is valkor_boss - bind
            // it alongside the canon parent so the boot bind matches the rig the
            // renderer draws (the old bind registered only the parent key).
            ValkorIronColossus.bindModel(renderer.designBridge.model("valkor_boss"));
            OphirAbyssalLeviathan.bindModel(renderer.designBridge.model("ophir_abyssal_leviathan"));
            SolisZeroBrokenRelay.bindModel(renderer.designBridge.model("solis_zero_broken_relay"));
            // STRATA 1.0 PHASE 4: skin rigs (artist finals) + fallback parents.
            BoxmodelMob.bindModel(renderer.designBridge.model("moss_stalker_d7f2"));
            BoxmodelMob.bindModel(renderer.designBridge.model("gloom_lurker_299f"));
            BoxmodelMob.bindModel(renderer.designBridge.model("weld_hound"));
            BoxmodelMob.bindModel(renderer.designBridge.model("wildlife_cinder_beetle"));
            BoxmodelMob.bindModel(renderer.designBridge.mobModel("rusted_scuttler"));
            BoxmodelMob.bindModel(renderer.designBridge.mobModel("conduit_eel"));
            BoxmodelMob.bindModel(renderer.designBridge.mobModel("pressure_crab"));
            BoxmodelMob.bindModel(renderer.designBridge.mobModel("loom_knight"));
            BoxmodelMob.bindModel(renderer.designBridge.mobModel("prism_wraith"));
            BoxmodelMob.bindModel(renderer.designBridge.mobModel("moss_stag"));
            BoxmodelMob.bindModel(renderer.designBridge.mobModel("lantern_ray"));
            BoxmodelMob.bindModel(renderer.designBridge.mobModel("cloud_glider"));
            // STRATA 1.0 PHASE 5: the three shipped NPC rigs + fallback stand-ins.
            BoxmodelMob.bindModel(renderer.designBridge.model("npc_sluice_keeper"));
            BoxmodelMob.bindModel(renderer.designBridge.model("npc_relay_surveyor"));
            BoxmodelMob.bindModel(renderer.designBridge.model("npc_unit_1740"));
            BoxmodelMob.bindModel(renderer.designBridge.mobModel("npc_kaelen"));
            BoxmodelMob.bindModel(renderer.designBridge.mobModel("npc_unit_07"));
            BoxmodelMob.bindModel(renderer.designBridge.mobModel("npc_okafor"));
            BoxmodelMob.bindModel(renderer.designBridge.mobModel("npc_sol_remnant"));
            System.out
               .println(
                  "[part1] apex rigs bound: valkor_iron_colossus="
                     + BoxmodelMob.bindOk("valkor_iron_colossus")
                     + " ophir="
                     + BoxmodelMob.bindOk("ophir_abyssal_leviathan")
                     + " solis_zero="
                     + BoxmodelMob.bindOk("solis_zero_broken_relay")
               );
            System.out
               .println(
                  "[stage-a] v5 mobs bound: "
                     + (BoxmodelMob.bindOk("kiln_warden") ? "4/4 " : "0 ")
                     + " field_tether_stake.light_origin="
                     + (
                        renderer.designBridge.model("field_tether_stake") != null
                           && renderer.designBridge.model("field_tether_stake").sockets.containsKey("light_origin")
                     )
                     + " catenary_pylon.sockets="
                     + (renderer.designBridge.model("catenary_power_pylon") != null ? renderer.designBridge.model("catenary_power_pylon").sockets.size() : 0)
               );
            renderer.toneMode = 2;
            if (var6 >= 0) {
               renderer.debugChannel = var6 % 8;
               System.out.println("[debug] view channel " + renderer.debugChannel);
            }

            hud = new Hud(renderer);
            hud.init();
            perfLog = new PerfLogger();
            perfLog.init(
               renderer.glVendor,
               renderer.gpuName,
               renderer.glVersion,
               Settings.get().presetName,
               renderer.effectiveScale(),
               var3,
               Math.max(1, Math.min(4, Runtime.getRuntime().availableProcessors() / 2 - 1))
            );
            watchdog = new StallWatchdog(perfLog, PerfTrace.I);
            watchdog.setQueueDepths(new StallWatchdog.QueueDepths() {
               @Override
               public int mesher() {
                  return Main.manager.pendingMeshJobs();
               }

               @Override
               public int upload() {
                  return Main.manager.pendingUploads();
               }

               @Override
               public int dirty() {
                  return Main.manager.dirtyMeshCount();
               }
            });
            watchdog.start();
            hud.watchdog = watchdog;
            InputController.perfDump = perfLog;
            save.enableAsyncWriter();
            inv = new Inventory(hud);
            manager = new ChunkManager(world, renderer, var3, save, var10);
            // R21: the display.renderDistance settings row live-applies through
            // this consumer (the same manager the in-game menu row drives).
            bf.gfx.SettingsRegistry.attachChunkRadius(rd -> {
               if (Main.manager != null) {
                  Main.manager.setRadius(rd);
               }
            });
            hand = new HandRenderer(renderer);
            MobRenderer var21 = new MobRenderer();
            var21.setBossPath(renderer, world);
            // R18 W2: the whole cue table lives in CueBank now (the battery
            // proves SFX parity: no cue may degrade to the blip fallback).
            bf.audio.CueBank.registerAll(state.audio);
            audioOut = new OpenAlBackend();
            if (audioOut.init()) {
               state.audio.setBackend(audioOut);
            }

            for (String var25 : new String[]{
               "footstep_stone", "footstep_dirt", "block_place", "block_break", "ui_click", "hotbar_switch", "weapon_swing", "hit_impact", "quest_step"
            }) {
               try {
                  Synth.render(var25);
               } catch (Exception var75) {
               }
            }

            world.electrical.setGridListener(new ElectricalSystem.GridListener() {
               @Override
               public void onBreakerTripped(float var1, float var2) {
                  Main.state.toast("GRID BREAKER TRIPPED - NON-ESSENTIAL LOAD SHED (" + String.format("%.0f", var2) + "W) - /breaker reset");
                  Main.state.audio.play(Main.world, "breaker_trip", Main.player.x, Main.player.y + 1.2, Main.player.z, 1.6F);
               }

               @Override
               public void onBreakerReset() {
                  Main.state.audio.play(Main.world, "breaker_reset", Main.player.x, Main.player.y + 1.2, Main.player.z, 1.2F);
               }
            });
            quests = new Quests(new Quests.Hooks() {
               @Override
               public void grantXp(int var1) {
                  Main.player.grantXp(var1);
               }

               @Override
               public void toast(String var1) {
                  Main.state.toast(var1);
                  Main.state.audio.play(Main.world, "quest", Main.player.x, Main.player.y + 1.5, Main.player.z, 1.0F);
               }

               @Override
               public String biomeName() {
                  int var1 = (int)Math.floor(Main.player.x);
                  int var2 = (int)Math.floor(Main.player.z);
                  return WorldGen.name(Main.world.gen.biomeAt(var1, var2));
               }

               @Override
               public double playerY() {
                  return Main.player.y;
               }
            });
            mobs.valkorDeathHook = var0x -> {
               var0x.dropLoot(entities);
               if (var0x.foundryKey != -1L) {
                  defeatedFoundries.add(var0x.foundryKey);
               }

               state.bossRisen = false;
               state.victoryUntil = GLFW.glfwGetTime() + 6.0;
               quests.bossSlain++;
               state.ledger.setBool("boss.defeated.valkor", true);
               state.toast("THE COLD FORGE GUTTERS OUT  +" + var0x.xpReward + " XP");
            };
            mobs.colossusDeathHook = var0x -> {
               var0x.lootDropped = true;
               entities.spawnDrop(var0x.x + 0.5, var0x.y + 0.5, var0x.z + 0.5, ItemRegistry.get().resolve("strata_core"), 3);
               entities.spawnDropLore(
                  var0x.x + 0.5,
                  var0x.y + 1.5,
                  var0x.z + 0.5,
                  ItemRegistry.get().resolve("archive_tablet"),
                  1,
                  "COLD FORGE BLAST HALL: 'THE OVENS KEPT BURNING LONG AFTER THE KEEPERS LEFT. SOMETHING STILL STOKES THEM.'"
               );
               if (var0x.forgeKey != -1L) {
                  defeatedForges.add(var0x.forgeKey);
               }

               state.bossRisen = false;
               state.victoryUntil = GLFW.glfwGetTime() + 6.0;
               quests.bossSlain++;
               state.ledger.setBool("boss.defeated.valkor", true);
               state.toast("THE IRON COLOSSUS FALLS  +" + var0x.xpReward + " XP");
            

            mobs.kilnWardenDeathHook = var0k -> {
               var0k.lootDropped = true;
               entities.spawnDrop(var0k.x + 0.5, var0k.y + 0.5, var0k.z + 0.5, ItemRegistry.get().resolve("strata_core"), 2);
               if (var0k.forgeKey != -1L) {
                  defeatedForges.add(var0k.forgeKey);
               }

               state.bossRisen = false;
               quests.bossSlain++;
               state.toast("THE KILN WARDEN'S DRUMS FALL SILENT");
            };};
            Combat.fx = (var0x, var1x, var3x, var5x, var7x) -> {
               renderer.particles.burst(var0x, (int)Math.floor(var1x), (int)Math.floor(var3x), (int)Math.floor(var5x), switch (var7x) {
                  case KINETIC -> 3;
                  case ARC -> 155;
                  case THERMAL -> 154;
                  case LUMEN -> 156;
               }, 10);
            };
            mobs.bossDeathHook = var0x -> {
               entities.spawnDrop(var0x.x + 0.5, var0x.y + 0.5, var0x.z + 0.5, ItemRegistry.get().resolve("strata_core"), 4);
               entities.spawnDropLore(var0x.x + 0.5, var0x.y + 1.5, var0x.z + 0.5, ItemRegistry.get().resolve("archive_tablet"), 1, bossLore(var0x.kind));

               String var1x = switch (var0x.kind) {
                  case VALKOR_IRON_COLOSSUS, VALKOR -> "dynamo_core_relic";
                  case OPHIR_LEVIATHAN -> "abyssal_lens";
                  case SOLIS_ZERO -> "resonance_keystone";
                  default -> null;
               };
               if (var1x != null) {
                  entities.spawnDrop(var0x.x + 0.5, var0x.y + 0.5, var0x.z + 0.5, ItemRegistry.get().resolve(var1x), 1);
                  state.toast("THE " + bossToast(var0x.kind) + " DROPS ITS RELIC: " + ItemRegistry.get().name(ItemRegistry.get().resolve(var1x)));
               }

               if (var0x.arenaKey != -1L) {
                  world.defeatedArenas.add(var0x.arenaKey);
               }

               // STRATA 1.0 PHASE 6: the arena ring reopens on the kill
               if (arenaLock.isLocked()) {
                  arenaLock.unlock(world);
               }

               if (var0x instanceof ValkorIronColossus varV && varV.foundryKey != -1L) {
                  defeatedFoundries.add(varV.foundryKey);
               }

               // STRATA 1.0 PHASE 5/6 canon drops: Bramble -> Warden's Lamp +
               // Aqueduct Blueprint; Valkor -> mag boots (unlock mag-rail climb).
               if (var0x.kind == bf.entity.Mob.Kind.BRAMBLE_SENTINEL) {
                  entities.spawnDrop(var0x.x + 0.5, var0x.y + 0.5, var0x.z + 0.5, ItemRegistry.get().resolve("wardens_lamp"), 1);
                  entities.spawnDrop(var0x.x + 0.5, var0x.y + 1.2, var0x.z + 0.5, ItemRegistry.get().resolve("aqueduct_blueprint"), 1);
               }

               if (var0x.kind == bf.entity.Mob.Kind.VALKOR_IRON_COLOSSUS || var0x.kind == bf.entity.Mob.Kind.VALKOR) {
                  entities.spawnDrop(var0x.x + 0.5, var0x.y + 0.5, var0x.z + 0.5, ItemRegistry.get().resolve("mag_boots"), 1);
               }

               state.bossRisen = false;
               state.victoryUntil = GLFW.glfwGetTime() + 6.0;
               quests.bossSlain++;
               switch (var0x.kind) {
                  case VALKOR_IRON_COLOSSUS:
                  case VALKOR:
                     state.ledger.setBool("boss.defeated.valkor", true);
                     break;
                  case OPHIR_LEVIATHAN:
                     state.ledger.setBool("boss.defeated.ophir", true);
                     break;
                  case SOLIS_ZERO:
                     state.ledger.setBool("boss.defeated.solis_zero", true);
                     break;
                  case BRAMBLE_SENTINEL:
                     // STRATA 1.0 PHASE 5: M3 trigger + UNIT-07 migration gate
                     state.ledger.setBool("boss.defeated.bramble_sentinel", true);
               }

               state.toast(bossToast(var0x.kind) + "  +" + var0x.xpReward + " XP");
            };
            input = new InputController(window, state, world, renderer, manager, hud, inv, var16, mobs, journal, quests, entities, new InputController.Host() {
               @Override
               public void regenerate(long var1) {
                  Main.regenerate(var1);
               }

               @Override
               public void quit() {
                  GLFW.glfwSetWindowShouldClose(Main.window, true);
               }
            });
            menu = new Menu(
               hud,
               renderer,
               new Menu.Host() {
                  @Override
                  public int radius() {
                     return Main.manager.radius();
                  }

                  @Override
                  public void setRadius(int var1) {
                     Main.manager.setRadius(var1);
                     Main.state.toast("Render distance " + var1);
                     // R21: the row PERSISTS now (the old code silently reset
                     // to the default at the next boot).
                     try {
                        bf.gfx.Settings.get().setNum("renderDistance", (double)var1);
                     } catch (Throwable varRdEx) {
                     }
                  }

                  @Override
                  public void setTime(double var1) {
                     Main.world.dayTime = var1;
                  }

                  @Override
                  public void regenerate(long var1) {
                     Main.regenerate(var1);
                  }

                  @Override
                  public void quit() {
                     GLFW.glfwSetWindowShouldClose(Main.window, true);
                  }

                  @Override
                  public boolean creativeMode() {
                     return Main.player != null && Main.player.isCreative();
                  }

                  @Override
                  public void setGameMode(boolean var1) {
                     Player.Mode var2 = var1 ? Player.Mode.CREATIVE : Player.Mode.SURVIVAL;
                     Main.player.setMode(var2);
                     Main.state
                        .toast(
                           var2 == Player.Mode.CREATIVE
                              ? "CREATIVE MODE - no hearts, flight (F), instant break"
                              : "SURVIVAL MODE - hearts, timed mining, no flight"
                        );
                  }

                  @Override
                  public void setVsync(boolean var1) {
                     GLFW.glfwSwapInterval(var1 ? 1 : 0);
                     Settings.get().set("vsync", var1);
                  }

                  @Override
                  public boolean invertY() {
                     return Main.state.invertY;
                  }

                  @Override
                  public void setInvertY(boolean var1) {
                     Main.state.invertY = var1;
                  }

                  @Override
                  public boolean stepAssist() {
                     return Main.player.stepAssist;
                  }

                  @Override
                  public void setStepAssist(boolean var1) {
                     Main.player.stepAssist = var1;
                  }

                  @Override
                  public int autosaveSec() {
                     return Main.state.autosaveSec;
                  }

                  @Override
                  public void setAutosaveSec(int var1) {
                     Main.state.autosaveSec = var1;
                     bf.game.SimSettings.setAutosaveSec(var1);
                  }

                  @Override
                  public AudioBus audioBus() {
                     return Main.state.audio;
                  }

                  @Override
                  public void toastMsg(String var1) {
                     Main.state.toast(var1);
                  }

                  @Override
                  public void setGpuPref(GpuPrefs.Pref var1) {
                     GpuPrefs.save(var1);
                     String var2 = GpuPrefs.applyToRegistry(GpuPrefs.currentJavaExe(), var1);
                     System.out.println("[gpu] " + var2);
                     Main.state.toast("GPU PREFERENCE SAVED - " + GpuPrefs.label(var1) + " (RESTART TO APPLY)");
                  }

                  @Override
                  public boolean gpuRestart() {
                     Main.state.toast("SAVING + RESTARTING TO APPLY GPU PREFERENCE");
                     if (Main.save.available()) {
                        Main.save.awaitWriter(5000L);
                        Main.saveSession();
                     }

                     // ROUND 10: on Linux/hybrid the GL driver is picked from
                     // the ENVIRONMENT before the JVM starts, so the selected
                     // mode (DRI_PRIME=1 / NVIDIA PRIME offload) is injected
                     // into the RESTART child - the one moment it takes
                     // effect. Windows keeps the registry path.
                     java.util.Map<String, String> var1 = GpuPrefs.isWindows()
                        ? java.util.Map.of()
                        : GpuPrefs.loadLinux().env();
                     if (GpuPrefs.restartProcess(Main.launchArguments(), var1)) {
                        GLFW.glfwSetWindowShouldClose(Main.window, true);
                        return true;
                     } else {
                        return false;
                     }
                  }

                  @Override
                  public void applyWindowMode(int var1, int var2) {
                     if (var1 < 0 || var2 < 0) {
                        GLFWVidMode var3 = GLFW.glfwGetVideoMode(GLFW.glfwGetPrimaryMonitor());
                        if (var3 != null) {
                           var1 = var3.width();
                           var2 = var3.height();
                        } else {
                           var1 = 1920;
                           var2 = 1080;
                        }
                     }

                     if (var1 >= 640 && var2 >= 480) {
                        if (Main.input.fullscreen()) {
                           Main.input.toggleFullscreen();
                        }

                        GLFW.glfwSetWindowSize(Main.window, var1, var2);
                        Settings.get().setNum("winW", (double)var1);
                        Settings.get().setNum("winH", (double)var2);
                        Main.state.toast("WINDOW: " + var1 + "X" + var2);
                        System.out.println("[window] resized to " + var1 + "x" + var2);
                     } else {
                        Main.state.toast("RESOLUTION TOO SMALL");
                     }
                  }
               },
               () -> {
                  if (!input.grabbed) {
                     input.grab(true);
                  }
               }
            );
            input.attachMenu(menu);
            input.install(() -> width, () -> height);
            GLFW.glfwSetFramebufferSizeCallback(window, (var0x, var2, var3x) -> {
               width = Math.max(1, var2);
               height = Math.max(1, var3x);
               // R39-A: record the drag-resize so the frame loop can persist
               // winW/winH once the size settles (see the autosave block). The
               // callback itself fires dozens of times per drag - never write
               // the settings file here.
               lastResizeEventAt = GLFW.glfwGetTime();
               pendingWinW = Math.max(1, var2);
               pendingWinH = Math.max(1, var3x);
               if (glReady) {
                  GL45C.glViewport(0, 0, width, height);
               }

               bf.ui.prototype.UiProto.resize(Math.max(1, var2), Math.max(1, var3x));
               bf.ui.Ui.resize(Math.max(1, var2), Math.max(1, var3x));
               {
                  // R14 B2: DPI = framebuffer / window size (HiDPI displays)
                  int[] winW = new int[1];
                  int[] winH = new int[1];
                  org.lwjgl.glfw.GLFW.glfwGetWindowSize(window, winW, winH);
                  if (winW[0] > 0 && winH[0] > 0) {
                     bf.ui.Ui.setDpiRatio(Math.max(1.0F, Math.max(
                        (float)var2 / (float)winW[0], (float)var3x / (float)winH[0])));
                  }
               }
            });
            // STRATA 1.0: safe-transition GC hint on window focus loss (the
            // game keeps running but the player is elsewhere)
            GLFW.glfwSetWindowFocusCallback(window, (var0x, var1x) -> {
               if (var0x == window && !var1x) {
                  gcHint();
               }
            });
            // R14 E1: GC listener (measured, not guessed). GPU frame time
            // comes from the renderer's OWN section-query ring (terrain +
            // water + post = the main GPU passes) - a second concurrent
            // GL_TIME_ELAPSED query would be INVALID OPERATION, caught by
            // the gate's GL-debug check in the first build (fixed here).
            bf.gfx.GcMonitor.install();

            if (GL.getCapabilities().OpenGL43) {
               GL45C.glEnable(37600);
               HashSet var95 = new HashSet();
               GL45C.glDebugMessageCallback(GLDebugMessageCallback.create((var1x, var2, var3x, var4x, var5x, var6x, var8) -> {
                  if (var4x != 33387 && var4x != 37192 && var95.add((long)var2 << 32 | (long)var3x & 4294967295L)) {
                     bf.debug.GLGate.MainGlErrors.inc();
                     System.err.println("[GL] " + GLDebugMessageCallback.getMessage(var5x, var6x));
                  }
               }), 0L);
            }

            manager.ensureSpawn();
            manager.enableAsyncGen();
            world.structural
               .setListener(
                  new StructuralSystem.Listener() {
                     @Override
                     public void onStrainWarning(int var1, int var2, int var3, float var4) {
                        Main.state.toast("STRUCTURAL STRAIN DETECTED - " + Blocks.name(Main.world.getBlock(var1, var2, var3)).toUpperCase() + " CREAKS");
                     }

                     @Override
                     public void onBlockCollapsed(int var1, int var2, int var3, int var4) {
                        boolean var5 = Main.world.chunkAt(var1, var3) != null && Main.world.chunkAt(var1, var3).isPlayerPlaced(var1 & 15, var2, var3 & 15);
                        Main.world.setBlock(var1, var2, var3, 0, true);
                        Main.world.ghosts.onBlockDestroyed(var1, var2, var3, var4, BlueprintGhostManager.Cause.COLLAPSE);
                        float var6 = 0.5F * Blocks.mass(var4) * 8.0F;
                        Main.state
                           .audio
                           .play(
                              Main.world,
                              "collapse",
                              (double)var1 + 0.5,
                              (double)var2 + 0.5,
                              (double)var3 + 0.5,
                              (float)Math.min(2.5, 0.4 + Math.log((double)(1.0F + var6)))
                           );
                        Main.entities
                           .spawnFalling(
                              var1,
                              var2,
                              var3,
                              var4,
                              var5,
                              (var0, var1x, var2x, var3x, var4x) -> {
                                 Aabb var6x = Aabb.block(var1x, var2x, var3x).grow(0.2, 0.6, 0.2);
                                 double var7 = Math.min(14.0, 1.0 + var4x * 1.6);
                                 if (Main.player.deathTick < 0 && var6x.intersects(Main.player.aabb())) {
                                    Main.player.damage((int)Math.ceil(var7), "Crushed by falling " + Blocks.name(var0.blockId));
                                 }

                                 for (Mob var10 : Main.mobs.mobs) {
                                    if (!var10.dead && var6x.intersects(var10.aabb())) {
                                       var10.hurt(var7 * 0.8, (double)var1x + 0.5, (double)var3x + 0.5, 6.0);
                                    }
                                 }

                                 float var11 = 0.5F * Blocks.mass(var0.blockId) * (float)(var4x * var4x) * 9.81F;
                                 Main.state
                                    .audio
                                    .play(
                                       Main.world,
                                       "collapse",
                                       (double)var1x + 0.5,
                                       (double)var2x + 0.3,
                                       (double)var3x + 0.5,
                                       (float)Math.min(2.2, 0.3 + Math.log((double)(1.0F + var11)) * 0.45)
                                    );
                                 Main.renderer.particles.burst(Main.world, var1x, var2x, var3x, var0.blockId, 10);
                              }
                           );
                     }

                     @Override
                     public void onFractureWarning(int var1, int var2, int var3) {
                        Main.fractureWarnedThisTick++;
                        Main.fractureWarnedTotal++;
                        if (Main.fractureWarnedThisTick == 1) {
                           Main.state.toast("FRACTURE WARNING - " + Blocks.name(Main.world.getBlock(var1, var2, var3)).toUpperCase() + " HOLDS FOR 3 SECONDS");
                           Main.state.audio.play(Main.world, "creak", (double)var1 + 0.5, (double)var2 + 0.5, (double)var3 + 0.5, 0.6F);
                        }

                        if (Main.fractureWarnedThisTick <= 4) {
                           for (int var4 = 0; var4 < 4; var4++) {
                              Main.renderer
                                 .particles
                                 .dust(Main.world, (double)var1 + 0.5, (double)var2 + 0.5, (double)var3 + 0.5, Main.world.getBlock(var1, var2, var3));
                           }
                        }

                        long var6 = System.nanoTime();
                        if (var6 - Main.lastFractureLogNs > 2000000000L) {
                           Main.lastFractureLogNs = var6;
                           System.out
                              .println(
                                 "[fracture] warning window active ("
                                    + Main.fractureWarnedTotal
                                    + " cells since boot; structural backlog="
                                    + Main.world.structural.backlog()
                                    + ")"
                              );
                        }
                     }

                     @Override
                     public void onFractureCreak(int var1, int var2, int var3, float var4) {
                        Main.state.audio.play(Main.world, "creak", (double)var1 + 0.5, (double)var2 + 0.5, (double)var3 + 0.5, 0.6F + 0.8F * var4);
                        if (var4 > 0.4F) {
                           Main.renderer
                              .particles
                              .dust(Main.world, (double)var1 + 0.5, (double)var2 + 0.6, (double)var3 + 0.5, Main.world.getBlock(var1, var2, var3));
                        }
                     }

                     @Override
                     public void toast(String var1) {
                        Main.state.toast(var1);
                     }
                  }
               );
            world.structural.enableAsyncWorker();
            world.structural.autoCollapse = false;
            renderer.stressVeins = false;
            player = new Player(world);
            GameSettings.bind(new GameSettings.Live() {
               @Override
               public float fov() {
                  return (float)Main.renderer.rtx.fov;
               }

               @Override
               public void fov(float var1) {
                  Main.renderer.rtx.fov = Math.round(var1);
               }

               @Override
               public float exposure() {
                  return Main.renderer.rtx.exposure;
               }

               @Override
               public void exposure(float var1) {
                  Main.renderer.rtx.exposure = var1;
               }

               @Override
               public float sensitivity() {
                  return Main.renderer.rtx.sensMult;
               }

               @Override
               public void sensitivity(float var1) {
                  Main.renderer.rtx.sensMult = var1;
               }

               @Override
               public float masterGain() {
                  return Main.state.audio.masterGain;
               }

               @Override
               public void masterGain(float var1) {
                  Main.state.audio.masterGain = var1;
               }

               @Override
               public int radius() {
                  return Main.manager.radius();
               }

               @Override
               public void radius(int var1) {
                  Main.manager.setRadius(var1);
                  Main.state.toast("Render distance " + var1);
               }

               @Override
               public boolean creative() {
                  return Main.player != null && Main.player.isCreative();
               }

               @Override
               public void creative(boolean var1) {
                  Player.Mode var2 = var1 ? Player.Mode.CREATIVE : Player.Mode.SURVIVAL;
                  Main.player.setMode(var2);
               }

               @Override
               public boolean invertY() {
                  return Main.state.invertY;
               }

               @Override
               public void invertY(boolean var1) {
                  Main.state.invertY = var1;
               }

               @Override
               public boolean stepAssist() {
                  return Main.player.stepAssist;
               }

               @Override
               public void stepAssist(boolean var1) {
                  Main.player.stepAssist = var1;
               }

               @Override
               public int autosaveSec() {
                  return Main.state.autosaveSec;
               }

               @Override
               public void autosaveSec(int var1) {
                  Main.state.autosaveSec = var1;
                  bf.game.SimSettings.setAutosaveSec(var1);
               }

               @Override
               public double timeOfDay() {
                  return Main.world.dayTime;
               }

               @Override
               public void timeOfDay(double var1) {
                  Main.world.dayTime = var1;
               }
            });

            try {
               GameSettings.loadAndApply();
            } catch (Exception var74) {
               System.out.println("[settings] restore skipped: " + var74);
            }

            // R2/T2 (A7 checklist): the EXISTING UiTheme CVD remapper bridges
            // into HudAccessibility.setColorRemapper (no second CVD matrix),
            // and the A7 accessibility settings restore ADDITIVELY from the
            // persisted flat keys - absent keys keep the canon defaults, so
            // 1.0 saves load with zero loss (the additive-safe loader).
            state.hudA7.accessibility.setColorRemapper(bf.ui.a7.HudAccessibility.THEME_CVD_REMAPPER);
            state.hudA7.accessibility.setCvdMode(bf.ui.a7.HudAccessibility.cvdModeOfTheme());
            {
               bf.gfx.Settings r2s = bf.gfx.Settings.get();
               state.hudA7.accessibility.loadAdditive(
                  r2s.hasNum("hudA7EffectFlags"),
                  (long)r2s.num("hudA7EffectFlags", -1.0),
                  r2s.hasBool("hudA7ReduceMotion"),
                  r2s.bool("hudA7ReduceMotion"),
                  r2s.hasNum("hudA7CvdMode"),
                  (int)Math.round(r2s.num("hudA7CvdMode", 0.0)));
            }

            player.onSwing = () -> {
               state.audio.play(world, "swing", player.x, player.y + 1.4, player.z, 0.9F);
               // R2/T1 (A3 connect): every swing start gets the small
               // attack-swing camera moment; side alternates with the
               // accepted action id so chains read left-right-left.
               state.camera.attackSwing((player.actions.actionId() & 1L) == 0L ? 1.0F : -1.0F);
            };
            // WO2 §4 (W3.3 rows: poise break +0.62 trauma / -9.0 FOV / 150 ms
            // hitstop; jump +0.05 trauma): the R18 hook kept only the stun
            // channel - the poise break now lands the full camera moment
            // (150 ms = 3 ticks, engine granularity, R10), and the jump hook
            // binds its small lift through the same Runnable pattern.
            player.onPoiseBreak = () -> {
               state.fx.applyStun(1.0F);
               // R2/T1 (A3 connect): the named poise-break camera moment
               // (trauma 0.62 + FOV -9 + 150 ms hit-stop + flash) replaces
               // the old addTrauma/kickFov pair - same values, one owner.
               state.camera.poiseBreak();
               state.hitstopTicks = Math.max(state.hitstopTicks, 3);
            };
            // WO2 §4 (W3.3 jump row): the small lift moment, forwarded.
            player.onJump = () -> state.camera.jump();
            // WO2 §4 (W3.3 dash/roll rows) + R2/T1: dash/backstep share the
            // dash camera moment (same impulse grammar; T3 splits the verbs'
            // executors but keeps these executor-hook sites).
            player.onDodge = varBackstep -> state.camera.dash();
            // R2/T3 (A4, R2-d): the five-verb camera moments + the refusal
            // lane. Player owns the events, Main binds the consumers.
            player.onRoll = varDir -> state.camera.roll(varDir);
            player.onAirDash = () -> state.camera.airDash();
            player.onLunge = () -> state.camera.waterLunge();
            player.onSlide = varDir -> state.camera.slide(varDir);
            // The EXHAUSTION lane: a distinct deny cue + a HUD tick on EVERY
            // stamina refusal (the visible exhaustion state, never silent).
            player.onVerbRefused = varVerb -> {
               state.audio.play(world, "ui_error", player.x, player.y + 1.2, player.z, 0.55F);
               hud.staminaRefusalTicks = 45;
            };
            double[] var96 = findSpawn(world);
            state.spawnX = var96[0];
            state.spawnY = var96[1];
            state.spawnZ = var96[2];
            player.setPosition(var96[0], var96[1], var96[2]);
            attachStorySystems();
            // R30 (R29 report 7.8): the boot applies the SEED-SCOPED player
            // profile (readPlayerMeta overlays the legacy globals only when
            // they belong to this world's seed), so booting a seed that
            // differs from the last-saved world no longer restores the OTHER
            // world's position/inventory/rig.
            Map<String, String> bootProfile = save.hasSave() ? save.readPlayerMeta(world.seed) : Map.of();
            if (!bootProfile.isEmpty()) {
               applyPlayerMeta(bootProfile);
            } else if (player.isCreative()) {
               state.giveCreativeDefaults();
            }

            if (bootProfile.containsKey("inv_0")) {
               List var97 = save.readInventory(world.seed);
               if (var97 != null) {
                  state.inventory.restore(var97);
                  state.inventory.sanitize();
               }

               state.slot = save.readSelectedSlot(world.seed);
            }

            // STRATA-1.0.1 W2: the worn rig survived restarts now (pieces are
            // NOT in inv_N, so the old boot silently lost every equipped item)
            try {
               int[] varEq = save.readEquipment(world.seed);
               if (varEq != null) {
                  restoreEquipment(varEq);
               }
            } catch (Exception varEqEx) {
               System.out.println("[save] equipment restore skipped: " + varEqEx);
            }

            try {
               if (System.getenv("BF_YAW") != null) {
                  player.yaw = Float.parseFloat(System.getenv("BF_YAW"));
               }

               if (System.getenv("BF_PITCH") != null) {
                  player.pitch = Math.clamp(Float.parseFloat(System.getenv("BF_PITCH")), -1.54F, 1.54F);
               }
            } catch (NumberFormatException var73) {
            }

            if (var4) {
               PhysicsProbe.run(world, var96[0], var96[1], var96[2]);
            }

            input.setPlayer(player);
            input.setTeleportArg(inputTeleportArg);
            if (tpBodyArg) {
               renderer.thirdPerson = true;
               System.out.println("[tp-body] third-person body view forced at boot (rig="
                  + (renderer.designBridge.modelAny(bf.gfx.PaperDollRenderer.PLAYER_TP_RIG) != null
                     ? bf.gfx.PaperDollRenderer.PLAYER_TP_RIG : bf.gfx.PaperDollRenderer.BASE_RIG) + ")");
            }
            commands = new CommandDispatcher(state, world, player, renderer, manager, mobs, var16, new CommandDispatcher.Host() {
               @Override
               public void regenerate(long var1) {
                  Main.regenerate(var1);
               }

               @Override
               public void loadFromSave() {
                  Main.loadFromSave();
               }

               @Override
               public int saveNow() {
                  return Main.saveSession();
               }

               @Override
               public void setVsync(boolean var1) {
                  GLFW.glfwSwapInterval(var1 ? 1 : 0);
               }

               @Override
               public void setGpuPref(GpuPrefs.Pref var1) {
                  GpuPrefs.save(var1);
                  String var2 = GpuPrefs.applyToRegistry(GpuPrefs.currentJavaExe(), var1);
                  System.out.println("[gpu] " + var2);
                  Main.state.toast("GPU PREFERENCE SAVED - " + GpuPrefs.label(var1) + " (RESTART TO APPLY)");
               }
            });
            var16.exec = var0x -> commands.dispatch(var0x);
            // R36: the production console document binds from the live editor.
            bf.ui.prod.Screens.attachConsole(var16);
            input.grab(true);
            // R13 production UI: boot the UiKit screens, wire the real
            // services, and START PLAYING (pause menu appears on ESC).
            // Rollback: --legacy-ui keeps the pre-R13 Menu UI.
            if (bf.ui.prototype.UiProto.enabled()) {
               bf.gfx.SettingsRegistry.attachRenderer(renderer);
               bf.ui.prototype.UiProto.boot(width, height);
               bf.ui.prototype.UiProto.attachHost(new bf.ui.prototype.UiProto.ProdHost() {
                  @Override
                  public void regenerate(long seed) {
                     Main.regenerate(seed);
                  }

                  @Override
                  public void toastMsg(String msg) {
                     Main.state.toast(msg);
                  }
               });
               bf.ui.prototype.UiProto.attachLegacyMenu(new bf.ui.prototype.UiProto.LegacyMenuBridge() {
                  @Override
                  public void open() {
                     menu.open = true;
                  }

                  @Override
                  public void gotoPage(bf.ui.Menu.Page page) {
                     menu.gotoPage(page);
                  }
               });
               if (bf.ui.prototype.UiProto.mode() == bf.ui.prototype.UiProto.Mode.PRODUCTION) {
                  bf.ui.prototype.UiProto.close();
                  input.grab(true);
               } else {
                  input.grab(!bf.ui.prototype.UiProto.active());
               }
               // R14 production UI: KitApp owns every major player-facing
               // screen (pause/inventory/crafting/armor/character/controls/
               // codex/settings/confirm + notifications + tooltips), bound to
               // the REAL game services. UiProto stays as the R13 comparison
               // harness (--ui-prototype=rml|kit); --legacy-ui rolls ALL of
               // this back to the pre-R13 Menu/Inventory UI.
               if (bf.ui.prototype.UiProto.mode() == bf.ui.prototype.UiProto.Mode.PRODUCTION) {
                  bf.gfx.SettingsRegistry.attachAudioBus(state.audio);
                  bf.ui.kit.KitApp.Services kitServices = new bf.ui.kit.KitApp.Services() {
                     @Override
                     public bf.game.GameState state() {
                        return Main.state;
                     }

                     @Override
                     public bf.entity.Player player() {
                        return Main.player;
                     }

                     @Override
                     public bf.game.PlayerInventory inventory() {
                        return Main.state.inventory;
                     }

                     @Override
                     public bf.item.Equipment equipment() {
                        return Main.player.equipment;
                     }

                     @Override
                     public bf.item.WeaponLoadout loadout() {
                        // R39-D: ONE shared instance for the whole session (the
                        // old "return new WeaponLoadout()" handed every Kit
                        // screen a different always-empty object - the concrete
                        // disconnect between inventory/rig/armor/weapon/hotbar
                        // screens). The authoritative state stays
                        // state.inventory + player.equipment; this is the
                        // shared read-side projection.
                        return Main.PLAYER_LOADOUT;
                     }

                     @Override
                     public boolean creativeMode() {
                        return Main.player != null && Main.player.isCreative();
                     }

                     @Override
                     public boolean benchNear() {
                        return Main.workbenchNear();
                     }

                     @Override
                     public void toast(String msg) {
                        Main.state.toast(msg);
                     }

                     @Override
                     public void regenerate(long seed) {
                        Main.regenerate(seed);
                     }

                     @Override
                     public int saveNow() {
                        return Main.saveSession();
                     }

                     @Override
                     public String saveStatus() {
                        return Main.saveStatusLine();
                     }

                     @Override
                     public boolean gpuRestart() {
                        Main.state.toast("SAVING + RESTARTING TO APPLY GPU PREFERENCE");
                        if (Main.save.available()) {
                           Main.save.awaitWriter(5000L);
                           Main.saveSession();
                        }

                        java.util.Map<String, String> env = GpuPrefs.isWindows()
                           ? java.util.Map.of()
                           : GpuPrefs.loadLinux().env();
                        if (GpuPrefs.restartProcess(Main.launchArguments(), env)) {
                           GLFW.glfwSetWindowShouldClose(Main.window, true);
                           return true;
                        } else {
                           return false;
                        }
                     }

                     @Override
                     public boolean openDiagnostics() {
                        // W3: pause-menu route to the F4 STATS graph page
                        if (hud != null && hud.profiler != null) {
                           hud.profiler.page = bf.gfx.ProfilerOverlay.PAGE_STATS;
                           state.toast("DIAGNOSTICS: F4 CYCLES GPU / SYSTEM / ALL / STATS");
                           return true;
                        }
                        return false;
                     }

                     @Override
                     public void quit() {
                        Main.requestQuit();
                     }

                     @Override
                     public void dropStack(bf.game.ItemStack stack) {
                        Main.dropHeldStackIntoWorld(stack);
                     }

                     @Override
                     public boolean equipPiece(int itemId) {
                        return Main.equipArmorPiece(itemId);
                     }

                     @Override
                     public int equipFromPack(int itemId) {
                        return Main.equipArmorFromPack(itemId);
                     }

                     @Override
                     public int unequipPiece(int slotIdx) {
                        return Main.unequipArmorPiece(slotIdx);
                     }

                     @Override
                     public bf.ui.kit.KitApp.DesignBridgeHandle designBridge() {
                        return Main::renderPaperDoll;
                     }

                     @Override
                     public bf.gfx.DesignBridge designBridgeRaw() {
                        // R35: live model/clip/socket stats for the
                        // operative-select screen (null before renderer init).
                        return renderer != null ? renderer.designBridge : null;
                     }

                     @Override
                     public int atlasTexture() {
                        return renderer != null ? renderer.atlas.albedoTexture() : 0;
                     }
                  };
                  bf.ui.prod.Screens.attachServices(kitServices);
                  // R22: the production host is RmlUi (FIELD SURVEY // LIVING
                  // GRID); KitApp is the --legacy-kit rollback. Both share the
                  // same services + Screens controller layer.
                  bf.ui.Ui.boot(kitServices, window, width, height);
                  if (bf.ui.Ui.booted()) {
                     System.out.println("[r22] production UI booted (" + bf.ui.Ui.report() + ")");
                  } else {
                     System.out.println("[r22] UI HOST BOOT FAILED - falling back to the legacy UI: "
                        + bf.ui.Ui.failure());
                     bf.ui.prototype.UiProto.setMode(bf.ui.prototype.UiProto.Mode.OFF);
                  }
               }
            }
            // R28 W4 + W1: the display service under ANY host + the boot
            // re-apply. KitApp was the ONLY host attaching the window to
            // DisplayService, so under the production RmlUi host every
            // display row (window mode / resolution / refresh / monitor)
            // staged a candidate that applied against handle 0 - display
            // settings silently did nothing. Attach regardless of host,
            // then re-apply a persisted NON-WINDOWED mode at boot (it was
            // confirmed when saved; boot used to always drop the window
            // back to windowed winW x winH, quietly lowering the pixel
            // density every launch). Skipped under the GL gate harness.
            try {
               boolean r28GateRun = System.getenv("STRATA_GLGATE_MODE") != null;
               for (String r28arg : var0) {
                  if ("--glgate".equals(r28arg)) r28GateRun = true;
               }
               bf.ui.kit.DisplayService r28ds = bf.ui.kit.DisplayService.get();
               r28ds.attach(window);
               if (!r28GateRun && r28ds.stageFromRegistry() != null
                  && r28ds.candidateMode() != bf.ui.kit.DisplayService.Mode.WINDOWED
                  && r28ds.applyPersistedAtBoot()) {
                  System.out.println("[r28] persisted display mode re-applied at boot: "
                     + r28ds.candidateLabel());
               }
            } catch (Throwable r28t) {
               System.err.println("[r28] boot display re-apply skipped: " + r28t);
            }
            System.out
               .println(
                  "STRATA 1.0 - The Living Grid | seed="
                     + var1
                     + " rd="
                     + var3
                     + " blocks="
                     + BlockRegistry.get().count()
                     + " items="
                     + (Tools.all().size() + ItemRegistry.get().explicitItems().size())
                     + " recipes="
                     + Crafting.count()
                     + " | save db: "
                     + (save.available() ? "ready (" + save.savedChunkCount(var1) + " stored chunks)" : "unavailable")
               );
            System.out.println("WASD | Space jump | Q dodge (i-frames) | LEFT_CTRL sprint (RIGHT_SHIFT too) | LEFT_SHIFT sneak | X step-assist");
            System.out.println("M switch SURVIVAL/CREATIVE | LMB mine/attack | RMB place | MMB pick | E inventory + crafting | ESC menu | T console");
            System.out.println("F2 screenshot | F3 perf overlay + graphs | F4 profiler graphs | F9 perf dump | F10 debug view | Z rewind | H controls");
            System.out.println("R rotate held shape | G cycle shape form | L lantern | /locate /template /preset /perf commands");
            System.out.println("SURVIVAL: hearts + stamina + poise, timed mining (right tool!), block drops, tool durability, E = inventory + field crafting");
            System.out.println("CREATIVE: no hearts, invulnerable, flight (F), instant break, full catalog");
            System.out.println("/save /load /autosave <sec|off> - world persists in the local SQLite database");
            System.out.println("/scale <50|67|77|100> - internal render scale, FSR1 EASU + RCAS upscale to the window");
            System.out.println("/fx <damage|stun|blind|gloom> <0..1> - sensory post-FX QA  |  /darkout on|off - accessibility blind mode");
            System.out.println("the four strata remember: moss stalkers prowl the green, gloom lurkers own true dark, the Gloom Tide rises on the night debt, the BRAMBLE SENTINEL awaits at quest 7");
            System.out.println("CRITS: jump on a mob while falling or strike mid-sprint 1.75x; staggered mobs take 1.5x RIPOSTE damage");
            // v5.9.1: Linux IME hotkey warning - fcitx/ibus grab CTRL+SPACE
            // before GLFW sees it, which silently kills sprint-jump.
            if (bf.game.InputController.imeHotkeyRisk()) {
               System.out.println(
                  "[ime] LINUX IME DETECTED (XMODIFIERS=" + System.getenv("XMODIFIERS") + ")."
                     + " CTRL+SPACE is likely the IME hotkey: sprint-jump will not fire while the IME owns it."
                     + " Fix: fcitx5-configtool / ibus-setup -> change the trigger hotkey, or rebind SPRINT in ESC > CONTROLS."
               );
               state.toast("IME OWNS CTRL+SPACE: SPRINT-JUMP WITH RIGHT-SHIFT+SPACE, OR FREE THE HOTKEY (IBUS-SETUP / FCITX5-CONFIGTOOL)");
            }
            // STRATA 1.0: safe-transition GC hint - the world (spawn area) is
            // generated and the main loop is about to start.
            gcHint();
            // W1 OBSERVE (hook D): boot the deterministic scene runner - spawn
            // the scene entity, force its clip, flip Observe.ENABLED. Runs only
            // under --observe-scene (one predictable branch otherwise).
            if (bf.debug.ObserveScene.active()) {
               bf.debug.ObserveScene.onBoot(world, mobs, player, renderer, state);
            }
            // R20.2: the NATURE SHOWCASE boot (--nature-showcase) - build the
            // 2026.12.19-2 titan scene right after the world/player exist so
            // GL captures and live play can ride it (same as the console
            // /nature command, without needing to type it).
            for (String r20arg : var0) {
               if ("--nature-showcase".equals(r20arg)) {
                  String r20sc = bf.debug.NatureShowcase.enter(world, player);
                  System.out.println("[nature-boot] " + r20sc);
                  // STRATA_NATURE_MODE=N selects the display mode for
                  // headless captures (0 LIT / 1 ORTHO SILHOUETTE /
                  // 2 BLOCK IDS+EMISSIVES+COLLIDERS / 3 FX CULL RADII)
                  String r20mode = System.getenv("STRATA_NATURE_MODE");
                  if (r20mode != null) {
                     System.out.println("[nature-boot] " + bf.debug.NatureShowcase.setMode(Integer.parseInt(r20mode.trim())));
                  }
                  break;
               }
            }
            // W2 (A5/T1): the asset probe boots beside the scene runner
            // (they are mutually exclusive by invocation, never both).
            if (bf.debug.AssetProbe.active()) {
               bf.debug.AssetProbe.onBoot(world, mobs, player, renderer, state);
            }
            // W2 (SEAM-5 CONTRACT - ACK'd both sides, one body): the PLAYER
            // event runtime goes live. Construction: owner = the ACTIVE TP
            // rig key (renderer.playerRigKey), bridge = the live parsed
            // documents; lifetime owner = Main (the process). The DefaultSink
            // is bound to the LIVE consumers - state.audio.play (positional
            // cue), state.fx.addTrauma (CombatFx.java:57), particles.burst -
            // with the player FOOTSTEP AUDIO SUPPRESSED (engine-wins
            // reconciliation: Main's stepAccum lane already owns the player's
            // surface-aware footsteps; a walking player would double-fire
            // otherwise). The sink's `gameplay` listener stays NULL:
            // gameplay-lane events (hit/window) are NOT consumed by the
            // cosmetic lane; MobManager/DangerVolume/PlayerActions keep the
            // damage authority (the R15 separation, BoxmodelMob.java:19-23
            // stays correct).
            bf.gfx.AnimRuntime.DefaultSink playerAnimSink = new bf.gfx.AnimRuntime.DefaultSink(
               state, world, player, renderer.particles, true);
            playerAnim = new bf.gfx.AnimRuntime.Player(renderer.playerRigKey(), renderer.designBridge);
            playerAnim.sink(playerAnimSink);
            long var98 = System.nanoTime();
            double var100 = GLFW.glfwGetTime();
            double var27 = 0.0;
            double var29 = 0.0;
            int var31 = 0;
            int var32 = 0;
            int var33 = 0;
            double var34 = 0.0;
            int var36 = 0;
            double var37 = 0.0;
            double perfPrintAt = -5.0;
            int var39 = 0;
            long var40 = System.nanoTime();
            double var42 = var7 > 0.0 ? GLFW.glfwGetTime() + var7 : -1.0;

            while (!GLFW.glfwWindowShouldClose(window)) {
               if (var42 > 0.0 && GLFW.glfwGetTime() > var42) {
                  GLFW.glfwSetWindowShouldClose(window, true);
               }

               try {
                  PerfTrace.enter(1);
                  GLFW.glfwPollEvents();
                  PerfTrace.exit(1);
                  var98 = System.nanoTime();
                  if (var5 > 0 && ++var33 >= var5) {
                     input.screenshot();
                     System.out.println("[shot] saved after " + var33 + " frames");
                     break;
                  }

                  double var44 = GLFW.glfwGetTime();
                  double var104 = Math.min(var44 - var100, 0.1);
                  var100 = var44;
                  var31++;
                  var29 += var104;
                  if (var29 >= 0.5) {
                     var32 = (int)((double)var31 / var29);
                     double var105 = var29 / (double)var31;
                     state.frameTimeMs = var105 * 1000.0;
                     state.fps = var32;
                     var31 = 0;
                     var29 = 0.0;
                  }

                  var34 += var104;
                  var36++;
                  perfGuard(var44, var32);
                  if (var33 % 60 == 0) {
                     double var106 = (double)(System.nanoTime() - var40) / 1.0E9;
                     state.tps = (double)var39 / Math.max(0.001, var106);
                     state.tickMs = var39 > 0 ? var37 / 1000000.0 / (double)var39 : 0.0;
                     state.ramUsedMb = (int)(Runtime.getRuntime().totalMemory() - Runtime.getRuntime().freeMemory() >> 20);
                     state.ramMaxMb = (int)(Runtime.getRuntime().maxMemory() >> 20);
                     var39 = 0;
                     var37 = 0.0;
                     var40 = System.nanoTime();
                  }

                  state.tickToast(var44);
                  state.fx.update((float)Math.min(var104, 0.1));
                  boolean var107 = input.frameUpdate(var33);
                  var27 += var104;
                  int var108 = 0;
                  PerfTrace.enter(2);

                  while (var27 >= 0.05 && var108 < 3) {
                     long var50 = System.nanoTime();
                     fractureWarnedThisTick = 0;
                     // W1 OBSERVE (hook D): deterministic tick accounting for the
                     // scene runner (single branch, off by default).
                     if (bf.debug.ObserveScene.active()) {
                        bf.debug.ObserveScene.onSimTick();
                     }
                     if (state.hitstopTicks > 0) {
                        // R15 (S5): HITSTOP IS PRESENTATION-ONLY. The
                        // authoritative 20 TPS world sim keeps running
                        // (the old code skipped whole world ticks here,
                        // which corrupted sim timing); PresentClock
                        // freezes pose/particle clocks instead.
                        // R18 W4: the feel hit-stop setting scales the
                        // remaining freeze (0% = off; the sim is untouched).
                        state.hitstopTicks = Math.max(0,
                           (int)Math.ceil((double)state.hitstopTicks * (double)bf.gfx.FeelSettings.hitstopScale) - 1);
                        // W2 (SEAM-5 gate instrumentation): a 100 ms freeze
                        // can start and burn entirely inside ONE frame's tick
                        // batch - the boundary samples hitstopTicks too late
                        // to see it. Note the live value here (one branch).
                        bf.debug.Observe.noteHitstopSeen(state.hitstopTicks);
                        bf.gfx.PresentClock.publish((float)var104, state.hitstopTicks > 0 || bf.gfx.FeelSettings.hitstopScale > 0.0F);
                     } else {
                        bf.gfx.PresentClock.publish((float)var104, false);
                     }
                     // R19 (B3 FIX): HITSTOP IS PRESENTATION-ONLY (R15/S5).
                     // The sim body below now runs on EVERY tick — including
                     // hitstop ticks — so the accumulator (var27) always drains
                     // and the world/player simulation never pauses. Only the
                     // PRESENTATION clock freezes: PresentClock.poseDt()==0
                     // while hitstopTicks>0, freezing mob pose advance, the
                     // animation lanes and particle motion. Before this fix the
                     // whole sim sat in the else branch, DEFERRING ticks while
                     // hitstopTicks>0 (measured: simTicksThisFrame==0 during a
                     // 2-tick hitstop), which contradicted the presentation-
                     // only law the comments and R15Checks:467 already pinned.
                     {
                        // v6 SIMULATION settings: event-driven push. APPLY bumps
                        // SimSettings.rev; /time commands write world.* directly
                        // and stay authoritative until the next settings apply.
                        if (bf.game.SimSettings.rev != Main.simSettingsRev) {
                           Main.simSettingsRev = bf.game.SimSettings.rev;
                           world.timeScale = bf.game.SimSettings.timeScale;
                           world.timeFrozen = bf.game.SimSettings.freezeTime;
                           state.autosaveSec = bf.game.SimSettings.autosaveSec;
                        }
                        if (!world.timeFrozen) {
                           world.dayTime = (world.dayTime + 4.166666666666667E-5 * (double)world.timeScale) % 1.0;
                        }

                        world.weather.tick();
                        String var174w = world.weather.consumeThunder();
                        if (var174w != null) {
                           // storm audio: 0-2.8 s delay after the flash for far strikes
                           state.audio.play(world, var174w, player.x, player.y + 6.0, player.z, var174w.equals("thunder_close") ? 0.9F : 0.55F);
                        }

                        String var175w = world.weather.consumeAnnouncement();
                        if (var175w != null) {
                           state.toast(
                              switch (var175w) {
                                  case "storm" -> "Storm rolling in - sky darkening";
                                  case "rain" -> "Rain moving in";
                                  default -> "Skies clearing";
                              }
                           );
                        }

                        journal.advance();
                        boolean var52 = player.onGround;
                        double var53 = player.vy;
                        // v5.8: publish the held hotbar item so the renderer can
                        // stage a held-torch dynamic light around the player.
                        player.heldItemId = state.inventory.heldId(state.slot);
                        // R19 W3 (§4 C1): the water place-layer tick — regions,
                        // tiers, currents, pressure, O2 projection, traversal
                        // caps. Runs BEFORE player.tick() so the swim branch
                        // reads THIS tick's current; Player.air/rig stay the
                        // authoritative O2 stores (no second damage resolver).
                        state.water.tick(player);
                        bf.debug.Observe.noteWater(
                           state.water.registry().ids[state.water.regionIdx],
                           state.water.tier, state.water.depthM, state.water.caps,
                           state.water.o2.o2SecondsRemaining, state.water.o2.o2DrainPerSec,
                           state.water.current.horizontalSpeedMs,
                           state.water.undertowActive ? 1 : 0,
                           state.water.pressure.helmetStressCue01);
                        // R19 W3: AUDIO DUCK single-owner (A7's ruling) — the HUD
                        // immersion lane raises ONE one-shot surface-cross
                        // request; the audio bus consumes and executes it here.
                        // A7 never calls audio directly: exactly one owner.
                        if (state.hudA7.immersion.hasPendingAudioDuck()
                              && state.hudA7.immersion.consumeAudioDuckRequest(hudDuckScratch)) {
                           state.audio.duck(hudDuckScratch[0], hudDuckScratch[1]);
                        }
                        player.tick();
                        world.tickFluid();
                        world.tickGravity();
                        world.structural.tick();
                        world.electrical.tick();
                        territory.tick();
                        world.nightDebt.tick(player.x, player.z);
                        world.drawdown.tick();
                        camps.playerRef = player;
                        camps.tick(player.x, player.y, player.z);
                        // v5.9.1 PHASE 3: hazards + tether stake auras
                        bf.entity.HazardSystem.tick(world, player, player.equipment);
                        world.hazards.tickStakes(world, player);
                        int var124r = world.relightQueueSize();
                        world.processRelights(var124r > 8000 ? 24 : (var124r > 1000 ? 8 : 3));
                        state.audio.updateListener(world, player.x, player.y + 1.6, player.z);
                        // v5.6.2: looping rain/storm ambience follows the weather state
                        state.audio.setWeatherAmbient(world.weather.rainAmount(), world.weather.weather == 2 ? world.weather.intensity : 0.0F);
                        if (!world.pendingLoot.isEmpty()) {
                           // STRATA 1.0 perf: index loops over the CopyOnWriteArrayLists
                           // (the for-each form allocates a fresh snapshot array per
                           // loop, per tick); COW get() is allocation-free.
                           for (int var56i = 0; var56i < world.pendingLoot.size(); var56i++) {
                              long[] var56 = world.pendingLoot.get(var56i);
                              if (var56[5] == 0L) {
                                 double var57 = (double)var56[0] + 0.5 - player.x;
                                 double var59 = (double)var56[1] + 0.5 - player.y;
                                 double var61 = (double)var56[2] + 0.5 - player.z;
                                 if (var57 * var57 + var59 * var59 + var61 * var61 < 576.0) {
                                    var56[5] = 1L;
                                    String var63 = world.pendingLootLore.get(StructureLoader.posKey(var56[0], var56[1], var56[2]));
                                    entities.spawnDropLore(
                                       (double)var56[0] + 0.5, (double)var56[1] + 0.5, (double)var56[2] + 0.5, (int)var56[3], (int)var56[4], var63
                                    );
                                 }
                              }
                           }
                        }

                        for (int[] var114 : world.drainEvents()) {
                           if (var114[3] == 1) {
                              renderer.particles.burst(world, var114[0], var114[1], var114[2], 7, 4);
                           } else if (var114[3] == 2) {
                              renderer.particles.burst(world, var114[0], var114[1], var114[2], 103, 4);
                           } else if (var114[3] == 3) {
                              renderer.particles.burst(world, var114[0], var114[1], var114[2], 6, 14);
                           } else {
                              renderer.particles
                                 .dust(
                                    world,
                                    (double)var114[0] + 0.5,
                                    (double)var114[1] + 0.4,
                                    (double)var114[2] + 0.5,
                                    world.getBlock(var114[0], var114[1], var114[2])
                                 );
                           }
                        }

                        if (!state.ledger.getBool("poi.cleared.foundry_span")
                           && world.gen.strata.stratumAt((int)Math.floor(player.x), (int)Math.floor(player.z)) == 2) {
                           state.ledger.setBool("poi.cleared.foundry_span", true);
                        }

                        if (!state.ledger.getBool("poi.cleared.valve_station_descent")
                           && player.y < 61.0
                           && world.gen.strata.stratumAt((int)Math.floor(player.x), (int)Math.floor(player.z)) == 3) {
                           state.ledger.setBool("poi.cleared.valve_station_descent", true);
                        }

                        boolean var112 = Math.sin(world.dayTime * Math.PI * 2.0) < -0.06;
                        if (var112 && !state.ledger.getBool("world.first_night")) {
                           state.ledger.setBool("world.first_night", true);
                        }

                        mobs.update(world, player, var112, state);
                        entities.update(player, state.inventory, state);
                        // R2/T2 (A7 checklist): the HUD snapshot publishes
                        // EXACTLY ONCE PER 20 TPS TICK (never per frame, never
                        // skipped) - every sim-sourced field (water tiers,
                        // O2, hp, statuses, caps) is tick-fresh and the
                        // double buffer never sees two writes per tick. The
                        // render-side consumer (updateAndBuildFrame) stays in
                        // the frame section reading this published snapshot.
                        {
                           bf.ui.a7.HudSnapshot varA7Snap = state.hudA7.snapshots.beginWrite();
                           double varA7Yaw = (double)player.yaw;
                           varA7Snap.copyFromA1(
                              state.water.headSubmerged, state.water.feetSubmerged,
                              player.equipment != null && player.equipment.slotIsSet(0, "bathysphere"),
                              state.water.tier, state.water.caps, state.water.depthM,
                              state.water.o2, state.water.current, state.water.pressure);
                           varA7Snap.tickSeq = state.water.simTicks;
                           varA7Snap.simTimeSec = (double)state.water.simTicks * 0.05;
                           varA7Snap.frameDtMs = (float)(var104 * 1000.0);
                           varA7Snap.thirdPerson = renderer.thirdPerson;
                           varA7Snap.playerX = player.x;
                           varA7Snap.playerY = player.y;
                           varA7Snap.playerZ = player.z;
                           varA7Snap.camForwardX = (float)Math.sin(varA7Yaw);
                           varA7Snap.camForwardZ = (float)-Math.cos(varA7Yaw);
                           varA7Snap.camRightX = (float)Math.cos(varA7Yaw);
                           varA7Snap.camRightZ = (float)-Math.sin(varA7Yaw);
                           varA7Snap.hp = (float)player.health;
                           varA7Snap.maxHp = 20.0F;
                           // honest mask: only DIMMED exists on the live player today
                           varA7Snap.statusMask = player.dimmedTicks > 0 ? bf.ui.a7.HudStatusGlyphs.STATUS_DIMMED : 0;
                           varA7Snap.lightLevel = world.getBlk((int)Math.floor(player.x), (int)Math.floor(player.y + 1.6), (int)Math.floor(player.z));
                           varA7Snap.gloomStripProgress01 = 0.0F;
                           varA7Snap.activeTopLayer = bf.ui.a7.HudCommandRing.LAYER_L0_HUD;
                           state.hudA7.snapshots.publish();
                        }
                        if (npcs != null) {
                           npcs.tick(world, player);
                        }

                        if (props != null) {
                           props.tick();
                        }
                        stageATick();
                        if (mobs.boss() == null && !world.foundryCenters.isEmpty()) {
                           for (int var121i = 0; var121i < world.foundryCenters.size(); var121i++) {
                              int[] var121 = world.foundryCenters.get(var121i);
                              long var58 = (long)var121[0] << 32 ^ (long)var121[2] & 4294967295L;
                              if (!defeatedFoundries.contains(var58)) {
                                 double var60 = player.x - (double)var121[0];
                                 double var62 = player.z - (double)var121[2];
                                 if (var60 * var60 + var62 * var62 < 576.0) {
                                    // V5.9 CANON: "valkor" is the consolidated crucible-gantry
                                    // boss (ValkorIronColossus, Act II Ring Crucible) - the legacy
                                    // hand-drawn Valkor quad is retired from spawning.
                                    ValkorIronColossus var64 = mobs.spawnValkorIronColossus(world, (double)var121[0] + 0.5, (double)(var121[1] + 1), (double)var121[2] + 0.5);
                                    var64.foundryKey = var58;
                                    state.bossRisen = true;
                                    state.toast("VALKOR, THE CRUCIBLE GANTRY TAKES THE FOUNDRY FLOOR");
                                    break;
                                 }
                              }
                           }
                        }

                        if (mobs.boss() == null || !(mobs.boss() instanceof KilnWarden)) {
                           for (int var122i = 0; var122i < world.forgeCenters.size(); var122i++) {
                              int[] var122 = world.forgeCenters.get(var122i);
                              long var126 = (long)var122[0] << 32 ^ (long)var122[2] & 4294967295L;
                              if (!defeatedForges.contains(var126)) {
                                 double var131 = player.x - (double)var122[0];
                                 double var135 = player.z - (double)var122[2];
                                 if (var131 * var131 + var135 * var135 < 676.0) {
                                    // V5.9 CANON: the iron_colossus duplicate boss is purged -
                                    // the blast hall is now held by the S2 smelter garrison's
                                    // Kiln Warden (canon base mob, 260 HP / 120 poise).
                                    KilnWarden var138 = mobs.spawnKilnWarden(
                                       world, (double)var122[0] + 0.5, (double)(var122[1] + 1), (double)var122[2] + 0.5
                                    );
                                    var138.forgeKey = var126;
                                    state.bossRisen = true;
                                    state.toast("THE KILN WARDEN WAKES IN THE BLAST HALL");
                                    break;
                                 }
                              }
                           }
                        }

                        if (mobs.boss() == null && !world.bossArenas.isEmpty()) {
                           for (int var123i = 0; var123i < world.bossArenas.size(); var123i++) {
                              int[] var123 = world.bossArenas.get(var123i);
                              long var127 = (long)var123[1] << 32 ^ (long)var123[3] & 4294967295L;
                              if (!world.defeatedArenas.contains(var127)) {
                                 double var132 = player.x - (double)var123[1];
                                 double var136 = player.z - (double)var123[3];
                                 if (var132 * var132 + var136 * var136 < 676.0) {
                                    String var139 = world.bossArenaIds.get(var123[0]);
                                    Mob var65 = mobs.spawnBossById(var139, world, (double)var123[1] + 0.5, (double)(var123[2] + 1), (double)var123[3] + 0.5);
                                    if (var65 != null) {
                                       var65.arenaKey = var127;
                                       state.bossRisen = true;
                                       state.toast(arenaToast(var139));
                                       // STRATA 1.0 PHASE 6: seal the arena ring
                                       bf.world.BossArenaController.ArenaDef var139a = bf.world.BossArenaController.arenas().get(var139);
                                       if (var139a != null && arenaLock.lock(world, var139, var123[1], var123[2] + 1, var123[3]) && var139a.toast != null) {
                                          state.toast(var139a.toast);
                                       }
                                    }
                                    break;
                                 }
                              }
                           }
                        }

                        if (!var52 && player.onGround && var53 < -0.35) {
                           int var118 = world.getBlock((int)Math.floor(player.x), (int)Math.floor(player.y - 0.1), (int)Math.floor(player.z));

                           for (int var124 = 0; var124 < 6; var124++) {
                              renderer.particles.dust(world, player.x, player.y, player.z, var118);
                           }

                           state.audio.play(world, "land", player.x, player.y + 0.2, player.z, (float)Math.min(1.6, 0.5 + Math.abs(var53) * 1.2));
                           // R2/T1 (A3): the landing camera moment is the
                           // CameraFeedback land spring (k=190/d=19, the
                           // -0.32..+0.12 clamp) + its own impact trauma -
                           // the old fx.onLand + separate hard-fall addTrauma
                           // double-fed a spring the camera now owns. Fall
                           // speed converts blocks/tick -> m/s (x20).
                           state.camera.land((float)Math.abs(var53) * 20.0F);
                        }

                        if (player.inWater() && Math.abs(player.vy) > 0.05) {
                           renderer.particles.splash(world, player.x, player.y + 0.9, player.z, 1);
                           state.audio.play(world, "splash", player.x, player.y + 0.9, player.z, 0.8F);
                        }

                        // R18 W5: the O2 cue contract — a double-beep at
                        // 30% breath while submerged, and one gasp when the
                        // diver surfaces from a low-air dive.
                        if (player.headUnder()) {
                           if (player.air < 60 && !player.o2WarnLatch) {
                              player.o2WarnLatch = true;
                              player.o2GaspLatch = true;
                              state.audio.play(world, "o2_warn", player.x, player.y + 1.2, player.z, 0.9F);
                           }
                        } else {
                           if (player.o2GaspLatch) {
                              player.o2GaspLatch = false;
                              state.audio.play(world, "drown_gasp", player.x, player.y + 1.3, player.z, 1.0F);
                           }

                           if (player.air >= 180) {
                              player.o2WarnLatch = false;
                           }
                        }

                        if (player.inWater()) {
                           double var119 = Math.sqrt(player.vx * player.vx + player.vz * player.vz);
                           strokeAccum += var119;
                           if (strokeAccum > 0.35) {
                              strokeAccum = 0.0;
                              String var128 = player.hydroTurbulence > 1.2F ? "bubble_deep" : (player.hydroTurbulence > 0.4F ? "bubble_med" : "bubble_small");
                              state.audio.play(world, "water_stroke", player.x, player.y + 0.9, player.z, 0.7F);
                              if ((worldTickCounter++ & 1) == 0) {
                                 state.audio.play(world, var128, player.x, player.y + 1.1, player.z, 0.5F);
                              }
                           }
                        } else if (strokeAccum > 0.2F) {
                           strokeAccum = 0.0;
                           state.audio.play(world, "bubble_small", player.x, player.y + 1.2, player.z, 0.55F);
                        }

                        double var120 = player.x - (Double.isNaN(lastStepX) ? player.x : lastStepX);
                        double var129 = player.z - lastStepZ;
                        lastStepX = player.x;
                        lastStepZ = player.z;
                        if (player.onGround && !player.flying) {
                           stepAccum = stepAccum + Math.sqrt(var120 * var120 + var129 * var129);
                           double var133 = player.sneak ? 1.4 : (player.sprint ? 2.7 : 2.05);
                           if (stepAccum >= var133 && Math.abs(player.vx) + Math.abs(player.vz) > 0.08) {
                              stepAccum = 0.0;
                              state.audio.play(world, footstepKind(), player.x, player.y + 0.1, player.z, 0.9F);
                           }
                        } else {
                           stepAccum = 0.0;
                        }

                        input.interact(var107);
                        if (player.deathTick >= 0 && state.respawnAt < 0.0) {
                           state.respawnAt = var44 + 2.5;
                           System.out.println("[death] " + player.lastDamageCause + " (xp " + player.xp + ")");
                        }

                        var27 -= 0.05;
                        // W2 (SEAM-5): the player event lane's SIM step. The
                        // clip is selected from the LIVE action state via
                        // renderer.playerClipFor (exact -> TP_CLIP_ALIASES ->
                        // null; camera-independent so FP runs fire too),
                        // idempotent play() then the 50 ms advance. Runs
                        // INSIDE the tick - the gameplay lane advances even
                        // during hitstop (hitstop is presentation-only, R1).
                        if (playerAnim != null) {
                           // R35: the character selection (UI) or the debug
                           // C-key cycle may switch the TP rig at runtime; a
                           // stale AnimRuntime owner would keep firing the
                           // OLD rig's clip events - rebind on drift.
                           if (!playerAnim.ownerKey().equals(renderer.playerRigKey())) {
                              playerAnim = new bf.gfx.AnimRuntime.Player(
                                 renderer.playerRigKey(), renderer.designBridge);
                              playerAnim.sink(playerAnimSink);
                           }
                           String varAnimClip = renderer.playerClipFor(player);
                           if (varAnimClip != null) {
                              float varAnimRate = player.sprinting() && varAnimClip.equals("walk") ? 1.35F : 1.0F;
                              playerAnim.play(varAnimClip, varAnimRate);
                              playerAnim.advanceSim(50.0);
                           } else {
                              playerAnim.stop();
                           }
                        }

                        var108++;
                        var39++;
                        var37 += (double)(System.nanoTime() - var50);
                        if (System.nanoTime() - var98 > 30000000L) {
                           GLFW.glfwPollEvents();
                           var98 = System.nanoTime();
                        }
                     }
                  }

                  // D0.5 OBSERVE: sim ticks executed THIS frame (the accumulator
                  // clamps at 3; the capture must show the ceiling + realtime ratio).
                  bf.debug.Observe.noteSimTicks(var108);

                  if (state.respawnAt > 0.0 && GLFW.glfwGetTime() >= state.respawnAt) {
                     state.respawnAt = -1.0;
                     player.revive(state.spawnX, state.spawnY, state.spawnZ);
                     mobs.clear();
                     manager.ensureSpawn();
                     // STRATA 1.0 PHASE 6: player death resets the arena
                     if (arenaLock.isLocked()) {
                        arenaLock.unlock(world);
                        state.toast("THE ARENA REOPENS - IT WILL RISE AGAIN");
                     }

                     state.toast("Respawned - lost a little XP. The world keeps its scars.");
                  }

                  PerfTrace.exit(2);
                  if (var108 >= 3 && var27 >= 0.05) {
                     var27 = 0.0;
                  }

                  float var109 = (float)(var27 / 0.05);
                  long var51 = System.nanoTime();
                  renderer.particles.update(world, (float)var104);
                  // KING TIDE §1.1 (R26): particles run on REAL time through the
                  // presentation-only hitstop too (the R19 law froze the pose+particle
                  // clocks together; the spec ruling separates them - the world, the
                  // audio, the camera shake and now the particles continue while
                  // only POSE holds). The mob-pose freeze stays owned by
                  // PresentClock.publish below.
                  // R20.2 (strata.vfx.v2): ambient nature FX (leaves, spores,
                  // mist) around the accepted tree anchors near the camera.
                  // Purely additive: spawns through the same live particle
                  // list the v1 spawners own. Emitter refresh is amortized
                  // (every ~2s of sim time); emission runs per frame.
                  if (r20fxClock >= 2.0D) {
                     r20fxClock = 0.0D;
                     bf.gfx.NatureFx.refreshAmbient(world, player.x, player.y, player.z);
                  }
                  r20fxClock += var104;
                  bf.gfx.NatureFx.tick(world, renderer.particles, player.x, player.y, player.z, (float)var104);
                  manager.update(player.x, player.z);
                  long var110 = System.nanoTime();
                  player.eyeOffsetY = player.eyeOffsetY * (float)Math.pow(0.5, var104 / 0.06);
                  double var113 = player.px + (player.x - player.px) * (double)var109;
                  double var125 = player.py + (player.y - player.py) * (double)var109 + player.eyeH() + (double)player.eyeOffsetY;
                  double var130 = player.pz + (player.z - player.pz) * (double)var109;
                  double var134 = Math.cos((double)player.pitch);
                  input.hit = Raycast.cast(
                     world,
                     var113,
                     var125,
                     var130,
                     Math.sin((double)player.yaw) * var134,
                     -Math.sin((double)player.pitch),
                     -Math.cos((double)player.yaw) * var134,
                     6.0
                  );
                  renderer.armBuildGhost(
                     world,
                     state.heldShapeForm,
                     state.heldShapeOrient,
                     state.heldHeightSteps,
                     state.inventory.heldId(state.slot),
                     input.hit,
                     !inv.open && !bf.ui.Ui.active() && input.grabbed
                  );
                  renderer.visorLensMode = state.visorMode;
                  state.damageNumbers.update((float)Math.min(var104, 0.1));
                  // STRATA 1.0 perf: fill-into overloads on reused lists - the
                  // renderer only reads these during THIS frame's render().
                  world.electrical.visibleMachinesInto(player.x, player.z, 160.0, machineView);
                  renderer.machines = machineView;
                  renderer.fallingBlocks = entities.falling;
                  world.ghosts.ghostsNearInto(Math.floorDiv((int)Math.floor(player.x), 16), Math.floorDiv((int)Math.floor(player.z), 16), 1, ghostView);
                  renderer.ghostList = ghostView;
                  Valkor var137 = mobs.valkor();
                  if (var137 != null && var137.slamSeq != valkorSlamSeq) {
                     valkorSlamSeq = var137.slamSeq;
                     renderer.triggerValkorShockwave(var137);
                  }

                  hand.heldShape = state.heldShapeForm != 0 && state.inventory.heldId(state.slot) > 0 && state.inventory.heldId(state.slot) < bf.game.Blocks.COUNT
                     ? state.heldShapeForm | state.heldShapeOrient << 6
                     : 0;
                  // STRATA 1.0 PHASE 5: the entity render list is mobs + NPCs
                  // + narrative props (reused buffer, no per-frame garbage).
                  List<Mob> varEntityList = mobs.mobs;
                  if (npcs != null && !npcs.npcs().isEmpty() || props != null && !props.props().isEmpty()) {
                     renderMobs.clear();
                     renderMobs.addAll(mobs.mobs);
                     if (npcs != null) {
                        renderMobs.addAll(npcs.npcs());
                     }

                     if (props != null) {
                        renderMobs.addAll(props.props());
                     }

                     varEntityList = renderMobs;
                  }
                  // v5.9.1 PHASE 2: the held weapon's mk level drives its head rig
                  bf.game.ItemStack varHeldStack = state.inventory.held(state.slot);
                  hand.heldMk = varHeldStack != null ? Math.max(1, varHeldStack.mk) : 1;
                  // R25 (R24 W-C/W-E): the held stack's temper rank + glow
                  // (the three-axis progression presentation lane: the §5
                  // refinement band folded from the +0..+20 calibration
                  // ladder, and the 0.00/0.33/0.66/1.00 glow uniform drive).
                  int varRefine = bf.combat.WeaponInstance.refineRankOf(varHeldStack);
                  hand.heldRefineRank = varRefine;
                  renderer.heldRefinementGlow = bf.combat.WeaponInstance.refinementGlow(varRefine);
                  renderer.gloom = gloomAt(player.x, player.z);
                  // W2 (SEAM-5): the player event lane's PRESENTATION step -
                  // once per frame on PresentClock.poseDt() (zero during
                  // hitstop: cosmetic events hold through the freeze while
                  // the sim lane keeps ticking - the R1 gate).
                  if (playerAnim != null) {
                     playerAnim.advancePres(bf.gfx.PresentClock.poseDt());
                  }

                  PerfTrace.enter(8);
                  double var140 = (world.dayTime + (double)var109 * 4.166666666666667E-5) % 1.0;
                  renderer.render(
                     world,
                     player,
                     var109,
                     var140,
                     width,
                     height,
                     input.hit,
                     var3,
                     state.inventory.heldId(state.slot),
                     !inv.open,
                     var21,
                     varEntityList,
                     state.fx,
                     entities.items,
                     hand
                  );
                  long var66 = System.nanoTime();
                  if (state.hudOn) {
                     hud.setStats(renderer);
                     hud.setManagerAsync(!manager.syncMeshing);
                     // R14B (P0.6): visible save status on the HUD chip
                     hud.saveStatus = saveStatusLine();
                     hud.setDropsLive(entities.itemCount());
                     hud.gridTelemetry = state.visorMode == 1
                        ? world.electrical.telemetry() + "  |  " + world.nightDebt.telemetry() + "  |  " + (territory != null ? territory.telemetry() : "")
                        : "";
                     hud.machineStatus = aimedMachineStatus(input.hit, world);
                     hud.machineAimName = aimedMachineName(input.hit, world);
                     hud.aimModelName = aimedModelName(input.hit, world, renderer.designBridge);
                     hud.aimEntityName = aimedEntityName(player, mobs);
                     int var68 = (int)Math.floor(player.x);
                     int var69 = (int)Math.floor(player.z);
                     // STRATA 1.0 perf: the region badge/biome/landform text is a
                     // pure function of the block column - rebuild it only when
                     // the column changes (was: a String[][] + ~4 concats +
                     // stratumBadgeAt's own concat EVERY frame the HUD is on).
                     if (var68 != liveRegionX || var69 != liveRegionZ) {
                        liveRegionX = var68;
                        liveRegionZ = var69;
                        int var70 = world.gen.getStratumAt(var68, var69);
                        String var70badge = world.gen.stratumBadgeAt(var68, var69);
                        hud.stratumBadge = var70badge;
                        Menu.liveRegionBody = new String[][]{
                           {"h", "CURRENT REGION + STRATA"},
                           {"p", var70badge + " - BIOME: " + WorldGen.name(world.gen.biomeAt(var68, var69)).toUpperCase()},
                           {
                                 "p",
                                 world.gen.strata.stratum(var70 - 1) != null
                                    ? "LANDFORM: "
                                       + world.gen.strata.stratum(var70 - 1).campaign.toUpperCase()
                                       + "  ·  ELEVATION BAND Y "
                                       + world.gen.strata.stratum(var70 - 1).yMin
                                       + ".."
                                       + world.gen.strata.stratum(var70 - 1).yMax
                                    : "LANDFORM: INTERSTRATA TRANSITION BELT"
                           },
                           {"p", "STRATA BLEND ACROSS WIDE TRANSITION BELTS - NO HARD SEAMS. THE HUD BADGE UPDATES LIVE AS YOU CROSS THEM."}
                        };
                     }
                     // R2/T2 (A7 checklist): the SNAPSHOT PUBLISH moved into
                     // the 20 TPS tick loop (once per tick - see the block
                     // after entities.update). The frame side only BUILDS
                     // the zero-alloc command ring from the last published
                     // snapshot: A7's own dirty masks decide what the ring
                     // carries this frame, and HudRingUi2D drains it on L0
                     // through the existing fast-text path (Hud.java render).
                     // R22 STAGE-3B: the gameplay HUD (hotbar, quest banner,
                     // gloom ring, telemetry chips, name tags, damage
                     // numbers) must NOT draw while a production UI screen
                     // owns the screen: the FIELD SURVEY documents are
                     // deliberately translucent "over the live world", so
                     // every HUD element painted beneath them collides with
                     // the document chrome (the codex topic rail vs the quest
                     // banner, the hotbar under the reader - both observed in
                     // the operator captures and the gate evidence). The
                     // world itself keeps rendering; the HUD resumes the
                     // frame the stack closes.
                     if (!bf.ui.Ui.active()) {
                        state.hudA7.updateAndBuildFrame(false);
                        hud.render(
                           width,
                           height,
                           player,
                           var109,
                           var32,
                           // R14 polish: the F3 profiler suspends while a
                           // production modal owns the screen (VLM-flagged)
                           state.debug,
                           input.grabbed,
                           world,
                           state,
                           journal,
                           state.rewinding,
                           (float)state.rewindFrac,
                           renderer.particles.live(),
                           state.toast,
                           quests,
                           mobs.mobs.size(),
                           mobs.boss()
                        );
                        hud.renderDamageNumbers(state, renderer.lastVp(), width, height);
                        hud.renderNameTags(state, renderer.lastVp(), width, height, player, varEntityList, state.debug, npcs, props);
                     }
                  }

                  // R39 (first-frame visibility): the console document must be
                  // shown BEFORE the host update so the SAME frame binds con.*
                  // data, runs nUpdate (layout) and nRender (paint). The old
                  // position (after Ui.update) let the R38 idle gate skip
                  // nUpdate on the open frame and left the document un-laid-out
                  // for its first paint (plus the prod loader never pre-layouts
                  // documents - see RmlUi.showConsole's nUpdate(0) fix).
                  if (var16.open) {
                     bf.ui.Ui.showConsoleToProd();
                  } else {
                     bf.ui.Ui.hideConsoleInProd();
                  }

                  // R14: the production UI host tick (hover tweens, bindings,
                  // tooltips, notifications, gamepad poll, display countdown) -
                  // the R13 gap (UiProto.update was never wired) is fixed here
                  bf.ui.Ui.update((float)Math.min(var104, 0.1));
                  // STRATA 1.0: safe-transition GC hint when a KitApp screen
                  // opens (the game is paused behind it)
                  boolean varUiOpenNow = bf.ui.Ui.active();
                  if (varUiOpenNow && !wasUiOpen) {
                     gcHint();
                  }

                  wasUiOpen = varUiOpenNow;

                  if (inv.open) {
                     inv.render(width, height, state, player);
                  }

                  if (bf.ui.Ui.active()) {
                     // R14: veil + the full KitApp screen stack over the live world
                     // R36 GLASS: the modal backdrop is a REAL post-process
                     // blur of the live frame (quarter-res separable pass,
                     // the shipped blur.frag) before the tinted veil - the
                     // pause world reads through glass, never a flat black.
                     renderer.drawUiGlass();
                     bf.ui.Ui.renderVeil();
                     bf.ui.Ui.render();
                  } else if (bf.ui.prototype.UiProto.active()) {
                     bf.ui.prototype.UiProto.render();
                  } else if (menu.open) {
                     menu.render(width, height);
                  }

                  if (hud.showControls) {
                     hud.renderControls(width, height, world, player);
                  }

                  // R36: the console renders through the PRODUCTION host when
                  // it is live (console.rml - LAMPWORK v2, next-word panel) and
                  // only falls back to the legacy immediate-mode Hud panel on
                  // the legacy/fallback hosts. Hud.renderConsole stays intact.
                  if (var16.open) {
                     // showConsoleToProd already ran BEFORE Ui.update this
                     // frame (the R39 first-frame-visibility edge); this block
                     // is now the RENDER-ONLY decision.
                     if (!bf.ui.Ui.consoleShownInProd()) {
                        // legacy/fallback host -> the legacy Hud panel renders
                        hud.renderConsole(var16, width, height);
                     } else if (!bf.ui.Ui.active()) {
                        // R37 FIX: with an EMPTY screen stack (gameplay) the
                        // production host's render() is never reached through
                        // the active() block above - call it directly so the
                        // console document actually paints. When a modal IS
                        // open it already rendered once above; never render
                        // the host twice in a frame (double nRender doubles
                        // every translucent element).
                        bf.ui.Ui.render();
                     }
                  }
                  PerfTrace.exit(8);
                  long var141 = System.nanoTime();
                  perfStats.push((float)(var104 * 1000.0));
                  // R14B P0: one-shot GPU-mode verification toast (the boot
                  // check compared the saved mode against the real GL vendor)
                  if (var33 == 120 && player != null && !state.gpuVerifyNote.isEmpty()) {
                     state.toast(state.gpuVerifyNote);
                     state.gpuVerifyNote = "";
                  }
                  if (var33 == 299) {
                     System.out
                        .printf(
                           "[frame] pipeline=%.1fms render=%.1fms hud=%.1fms chunks=%d meshed=%d visible=%d drawn=%d hp=%d pos=%.2f,%.2f,%.2f pitch=%.2f under=%s%n",
                           (double)(var110 - var51) / 1000000.0,
                           (double)(var66 - var110) / 1000000.0,
                           (double)(var141 - var66) / 1000000.0,
                           world.map.size(),
                           renderer.diagMeshed,
                           renderer.diagVisible,
                           renderer.chunksDrawn(),
                           player.health,
                           player.x,
                           player.y,
                           player.z,
                           player.pitch,
                           player.headUnder()
                        );
                  }

                  if (var44 - perfPrintAt > 5.0) {
                     perfPrintAt = var44;
                     System.out
                        .printf(
                           "[perf] fps=%d tps=%.1f tickMs=%.1f frameMs=%.1f preset=%s%s ram=%d/%dMB chunks=%d meshed=%d visible=%d machines=%d structQ=%d collapseQ=%d fluidQ=%d relightQ=%d saved=%d%n",
                           var32,
                           state.tps,
                           state.tickMs,
                           state.frameTimeMs,
                           Settings.get().presetName,
                           renderer.softwareGL ? "(softwareGL)" : "",
                           state.ramUsedMb,
                           state.ramMaxMb,
                           world.map.size(),
                           renderer.diagMeshed,
                           renderer.diagVisible,
                           world.electrical.knownCells.size(),
                           world.structural.dirtySeeds(),
                           world.structural.pendingCollapses(),
                           world.fluid.queueSize(),
                           world.relightQueueSize(),
                           save.savedChunkCount(world.seed)
                        );
                     // R14 E1: the full directive metric set (machine-readable
                     // [perf14] line - the bench harness parses this)
                     long now = System.nanoTime();
                     long gcWindow = now - gcWindowStart;
                     gcWindowStart = now;
                     gcPauseWindowMs = bf.gfx.GcMonitor.pollWindowMs();
                     System.out
                        .printf(
                           "[perf14] fpsAvg=%.1f fps1Low=%.1f frameAvgMs=%.2f frameP99Ms=%.2f frameWorstMs=%.2f gpuMs=%.3f simTickMs=%.2f cpuFrameMs=%.2f draws=%d tris=%d chunksVisible=%d chunksMeshed=%d gcPauseMs=%d gcWindowMs=%d %s %s %s%n",
                           perfStats.avgFps(),
                           perfStats.fps1Low(),
                           perfStats.avgMs(),
                           perfStats.p99Ms(),
                           perfStats.worstMs(),
                           renderer.gpuTerrainMs + renderer.gpuWaterMs + renderer.gpuPostMs,
                           state.tickMs,
                           state.frameTimeMs,
                           renderer.drawCalls,
                           renderer.lastTriCount,
                           renderer.diagVisible,
                           renderer.diagMeshed,
                           gcPauseWindowMs,
                           gcWindow / 1000000L,
                           bf.gfx.GcMonitor.heapLine(),
                           bf.gfx.GcMonitor.directLine(),
                           bf.gfx.GcMonitor.nativeLine()
                        );
                  }

                  if (var33 == 499) {
                     for (Mob var71 : mobs.mobs) {
                        System.out
                           .printf(
                              "  %s pos=(%.1f,%.1f,%.1f) v=(%.2f,%.2f,%.2f) hp=%.0f/%.0f yaw=%.2f ground=%s dead=%s%n",
                              var71.kind,
                              var71.x,
                              var71.y,
                              var71.z,
                              var71.vx,
                              var71.vy,
                              var71.vz,
                              var71.health,
                              var71.maxHealth,
                              var71.yaw,
                              var71.onGround,
                              var71.dead
                           );
                     }
                  }

                  if (var4) {
                     SelfTest.fieldChecks(world);
                     SelfTest.fracChecks(world);
                     SelfTest.run(renderer, hud, inv, width, height);
                     GLFW.glfwSetWindowShouldClose(window, true);
                  }

                  PerfTrace.enter(7);
                  if (save.available() && state.autosaveSec > 0 && var44 - state.lastSaveAt >= (double)state.autosaveSec) {
                     state.lastSaveAt = var44;
                     if (save.asyncWriterLive()) {
                        int var143 = save.submitAutosave(world, player, state.inventory, state.slot, state.ledger);
                        if (var143 > 0) {
                           System.out.println("[save] autosave: " + var143 + " chunk(s) snapshotted (writing in background)");
                        }

                        if (var143 >= 16) {
                           state.lastSaveAt = var44 - (double)state.autosaveSec + 1.0;
                        }
                     } else {
                        // R21 FRAME-DROP FIX: the sync fallback (async writer
                        // unavailable) is now BUDGETED - at most 12 chunk
                        // images per call, retrying in 2 s while edited chunks
                        // remain. The old all-at-once write was the periodic
                        // random freeze (every modified chunk in one frame).
                        state.ledger.captureDefeats(GameState.defeatedFoundries, GameState.defeatedForges);
                        int var144 = save.saveAllBudgeted(world, player, state.inventory, state.slot, state.ledger, 12);
                        if (var144 > 0) {
                           System.out.println("[save] autosaved " + var144 + " chunk(s) (budgeted sync path)");
                        }

                        if (var144 >= 12) {
                           state.lastSaveAt = var44 - (double)state.autosaveSec + 2.0;
                        }
                     }
                  }

                  // R39-A WINDOW-DRAG PERSISTENCE: once a drag-resized window
                  // has been stable for >0.5 s (no new size event), persist
                  // the settled size through the same rows the settings
                  // display row writes - a drag-resized window now survives a
                  // restart instead of snapping back to the stale saved size.
                  // R40 fix: the framebuffer callback also fires for the
                  // programmatic display-mode re-apply at boot (r28 fullscreen
                  // -> callback -> this loop overwrote winW/winH with the
                  // monitor resolution even though the user never dragged).
                  // Persist ONLY when the authoritative display mode is really
                  // WINDOWED (no monitor, not borderless/fullscreen) and a
                  // settle interval passed since the last size event. In any
                  // non-windowed mode just drop the pending size without
                  // touching Settings.
                  if (pendingWinW > 0) {
                     boolean r40Windowed;
                     try {
                        r40Windowed = !cliWin
                           && GLFW.glfwGetWindowMonitor(window) == 0L
                           && !input.fullscreen()
                           && bf.ui.kit.DisplayService.get().mode() == bf.ui.kit.DisplayService.Mode.WINDOWED;
                     } catch (Throwable varR40Mode) {
                        r40Windowed = false;
                     }
                     if (!r40Windowed) {
                        pendingWinW = -1;
                        pendingWinH = -1;
                     } else if (GLFW.glfwGetTime() - lastResizeEventAt > 0.5) {
                        try {
                           int[] varR39Ws = new int[1];
                           int[] varR39Hs = new int[1];
                           GLFW.glfwGetWindowSize(window, varR39Ws, varR39Hs);
                           if (varR39Ws[0] >= 640 && varR39Hs[0] >= 480) {
                              // R40: do not persist an unchanged size (boot /
                              // programmatic setWindowSize may still hit the
                              // callback in windowed mode).
                              int oldW = (int) Settings.get().num("winW", 0.0);
                              int oldH = (int) Settings.get().num("winH", 0.0);
                              if (varR39Ws[0] != oldW || varR39Hs[0] != oldH) {
                                 Settings.get().setNum("winW", (double)varR39Ws[0]);
                                 Settings.get().setNum("winH", (double)varR39Hs[0]);
                                 System.out.println("[window] drag-resize persisted " + varR39Ws[0] + "x" + varR39Hs[0]);
                              }
                           }
                        } catch (Throwable varR39Wp) {
                           System.err.println("[window] drag-resize persist failed: " + varR39Wp);
                        }

                        pendingWinW = -1;
                        pendingWinH = -1;
                     }
                  }

                  PerfTrace.exit(7);
                  PerfTrace.enter(9);
                  bf.debug.GLGate.onFrame(window, renderer, world, player, mobs, state, input, menu, inv, manager);
                  bf.debug.R36Gate.onFrame(window, renderer, world, player, input);
                  if (bf.debug.BenchMode.enabled()) {
                     bf.debug.BenchMode.onFrame(world, new bf.debug.BenchMode.PlayerRef() {
                        @Override public double x() { return player.x; }
                        @Override public double z() { return player.z; }
                        @Override public void set(double px, double py, double pz) {
                           player.flying = true;
                           player.x = px;
                           player.y = py;
                           player.z = pz;
                           player.vx = player.vy = player.vz = 0;
                        }
                        @Override public void lookAt(double tx, double ty, double tz) {
                           double dx = tx - player.x;
                           double dy = ty - player.y;
                           double dz = tz - player.z;
                           double horiz = Math.sqrt(dx * dx + dz * dz);
                           player.yaw = (float) Math.toDegrees(Math.atan2(dx, dz));
                           player.pitch = (float) -Math.toDegrees(Math.atan2(dy, horiz));
                        }
                     }, mobs, manager);
                  }
                  // R13 settings-actually-work consumers: live vsync +
                  // frame-rate cap (the frameCap registry row drives this).
                  if (vsyncApplied != Settings.get().bool("vsync")) {
                     vsyncApplied = Settings.get().bool("vsync");
                     GLFW.glfwSwapInterval(vsyncApplied ? 1 : 0);
                  }
                  if (!vsyncApplied) {
                     double cap = Settings.get().num("frameCap", 0.0);
                     if (cap > 1.0) {
                        long budget = (long)(1.0e9 / cap);
                        long period = System.nanoTime() - prevSwapNanos;
                        if (budget > period && period >= 0) {
                           long remaining = budget - period;
                           // R21 PACER FIX: parkNanos alone overshoots by up to
                           // a scheduler quantum (~0.1-2 ms) -> visible random
                           // frame drops at a capped 120/144/240. Park only up
                           // to 400 us BEFORE the deadline, then spin-wait the
                           // tail - the measured jitter shrinks from ms to us.
                           long park = remaining - 400_000L;
                           if (park > 0) {
                              java.util.concurrent.locks.LockSupport.parkNanos(park);
                           }
                           while (System.nanoTime() - prevSwapNanos < budget) {
                              Thread.onSpinWait();
                           }
                        }
                     }
                  }
                  // W1 OBSERVE HOOK A: the frame boundary - GL_RENDERER cached
                  // once, primitive drawCalls sampled, elapsed ns recorded, and a
                  // center-tile post-render readback when a capture is armed
                  // (into the preallocated buffer; the framebuffer is final
                  // here, one line before the swap). Law 7: one branch, OFF by
                  // default, zero allocation, serialization only on flush.
                  bf.debug.Observe.frameBoundary(renderer, width, height);
                  GLFW.glfwSwapBuffers(window);
                  prevSwapNanos = System.nanoTime();
                  PerfTrace.exit(9);
                  PerfTrace.I
                     .frameEnd(
                        renderer.gpuSkyMs(),
                        (float)renderer.gpuTerrainMs,
                        (float)renderer.gpuWaterMs,
                        (float)renderer.gpuPostMs,
                        (float)renderer.gpuTotalMs,
                        renderer.drawCalls,
                        (long)renderer.lastTriCount,
                        manager.pendingMeshJobs(),
                        manager.pendingUploads(),
                        manager.dirtyMeshCount(),
                        manager.loadedChunks()
                     );
               } catch (Throwable var85) {
                  // R39: a VirtualMachineError (OOM/SOE) must kill the process,
                  // not be swallowed by the never-die frame net.
                  if (var85 instanceof VirtualMachineError) {
                     throw (VirtualMachineError)var85;
                  }

                  String var45 = "[frame-crash] " + var85 + "\n";

                  for (StackTraceElement var49 : var85.getStackTrace()) {
                     var45 = var45 + "    at " + var49 + "\n";
                  }

                  System.err.print(var45);

                  // R39: rate-limit crash.log appends (the old read-all +
                  // rewrite-all was O(n^2) on the render thread during a
                  // crash storm) and use APPEND mode.
                  if (frameCrashLogCount < 20) {
                     frameCrashLogCount++;

                     try {
                        Files.write(Path.of("crash.log"), var45.getBytes(java.nio.charset.StandardCharsets.UTF_8),
                           java.nio.file.StandardOpenOption.CREATE, java.nio.file.StandardOpenOption.APPEND);
                     } catch (Exception var72) {
                     }
                  }

                  state.toast("Recovered from a frame error (see crash.log)");
               }
            }

            if (watchdog != null) {
               watchdog.stop();
            }

            if (save.available()) {
               save.awaitWriter(5000L);
               int var101 = saveSession();
               System.out.println("[save] session saved (" + var101 + " edited chunks)");
            }

            // R39-A SETTINGS EXIT TRUTH: the values the engine exits with,
            // next to the boot line, so any drift between boot and exit is
            // visible in one place. (A full flushOnExit() commit belongs to
            // the Settings.java sidecar - spec'd in the R39 report; a blind
            // save() here could rewrite defaults over user values if the
            // load failed, so only the truth is logged.)
            try {
               Settings.get().flushOnExit();
               System.out.println("[settings] " + Settings.get().truthLine());
               System.out.println("[settings] exit truth preset=" + Settings.get().presetName
                  + " winW=" + (int)Settings.get().num("winW", 0.0)
                  + " winH=" + (int)Settings.get().num("winH", 0.0)
                  + " renderDistance=" + Settings.get().num("renderDistance", 12.0)
                  + " textureQualityIdx=" + (int)Settings.get().num("textureQualityIdx", 0.0)
                  + " playerRigIdx=" + (int)Settings.get().num("playerRigIdx", 0.0)
                  + " taa=" + Settings.get().bool("taa"));
            } catch (Throwable varR39ExitTruth) {
               System.err.println("[settings] exit truth UNREADABLE: " + varR39ExitTruth);
            }

            if (perfLog != null) {
               perfLog.close();
            }

            // R39 TEARDOWN ORDER: (1) stop world/workers + saves, (2) free ALL
            // engine GL while the context is current, (3) drain the native RML
            // pool (no GL use afterwards), (4) destroy window/context, (5)
            // terminate GLFW. Every step is exception-guarded - ONE thrown
            // exception anywhere in the old tail was enough to skip
            // bf.ui.Ui.shutdown() entirely (the 1901-element leak + exit
            // SIGSEGV in run_ui.log / hs_err_pid483149).
            try {
               manager.shutdown();
            } catch (Throwable varR39t1) {
               System.err.println("[shutdown] manager: " + varR39t1);
            }

            try {
               if (audioOut != null) {
                  audioOut.shutdown();
               }
            } catch (Throwable varR39t2) {
               System.err.println("[shutdown] audio: " + varR39t2);
            }

            try {
               renderer.shutdown();
            } catch (Throwable varR39t3) {
               System.err.println("[shutdown] renderer: " + varR39t3);
            }

            // R25 (W-N): the UI hosts' native teardown, on the MAIN (GL) thread
            // while the context is still current. RmlUi.shutdown() closes every
            // RmlUi document and runs Rml::Shutdown(), which releases all ~2200
            // live elements through the live context. Without this call the
            // elements outlived the process and the .so's static element-pool
            // destructor walked their freed parent chains at exit: the
            // [rml-bridge][WARN] address-chain flood (one line per leaked
            // element) followed by the documented exit SIGSEGV.
            try {
               bf.ui.Ui.shutdown();
            } catch (Throwable varR39t4) {
               System.err.println("[shutdown] ui: " + varR39t4);
            }

            try {
               save.close();
            } catch (Throwable varR39t5) {
               System.err.println("[shutdown] save: " + varR39t5);
            }

            try {
               Callbacks.glfwFreeCallbacks(window);
            } catch (Throwable varR39t6) {
               System.err.println("[shutdown] callbacks: " + varR39t6);
            }

            try {
               GLFW.glfwDestroyWindow(window);
            } catch (Throwable varR39t7) {
               System.err.println("[shutdown] window: " + varR39t7);
            }

            GLFW.glfwTerminate();
            GLFWErrorCallback var102 = GLFW.glfwSetErrorCallback(null);
            if (var102 != null) {
               var102.free();
            }
         }
      }
      // R40: gates that close the window gracefully (R36Gate) let the full
      // teardown above run, then return their pass/fail exit code here.
      if (bf.debug.R36Gate.exitRequested()) {
         if (bf.ui.rml.RmlUi.bridgeWasLoaded()) bf.ui.rml.RmlUi.hardExit(bf.debug.R36Gate.exitCode());
         System.exit(bf.debug.R36Gate.exitCode());
      }
   }

   public static bf.gfx.FrameStats perfStats() {
      return perfStats;
   }

   public static long gcPauseWindowMs() {
      return gcPauseWindowMs;
   }

   private static int saveSession() {
      state.ledger.captureDefeats(GameState.defeatedFoundries, GameState.defeatedForges);
      int var0 = save.saveAll(world, player, state.inventory, state.slot, state.ledger);
      if (var0 >= 0) {
         state.lastSaveAt = GLFW.glfwGetTime();
      }

      return var0;
   }

   // ---- R14 KitApp service bridge helpers ------------------------------------
   /** quit request from the production UI (never a hard exit: the loop's own
    *  shutdown path still runs, so saves and GL teardown stay correct). */
   public static void requestQuit() {
      GLFW.glfwSetWindowShouldClose(window, true);
   }

   /** R14B (P0.6): the visible save-status line. Autosave is ON by default
    *  (60s, async batched writer); the HUD chip and the pause row both read
    *  this so the player never has to wonder whether the world persisted. */
   public static String saveStatusLine() {
      if (save == null || !save.available()) {
         return "";
      } else {
         if (save.writerBusy()) {
            return "SAVING...";
         } else {
            if (state.lastSaveAt <= 0.0) {
               return state.autosaveSec > 0
                  ? "AUTOSAVE " + state.autosaveSec + "s - NOT SAVED YET"
                  : "AUTOSAVE OFF - NOT SAVED YET";
            }

            double ago = GLFW.glfwGetTime() - state.lastSaveAt;
            String agoTxt = ago < 3.0 ? "JUST SAVED" : "SAVED " + (int)Math.min(999.0, Math.floor(ago)) + "s AGO";
            return state.autosaveSec > 0
               ? "AUTOSAVE " + state.autosaveSec + "s - " + agoTxt
               : "AUTOSAVE OFF - " + agoTxt;
         }
      }
   }

   // ---- R14 E2 bench helpers --------------------------------------------
   public static double gpuTotalMs() {
      return renderer != null
         ? renderer.gpuTerrainMs + renderer.gpuWaterMs + renderer.gpuPostMs
         : 0.0;
   }

   public static double gpuTerrainMs() {
      return renderer != null ? renderer.gpuTerrainMs : 0.0;
   }

   public static double gpuWaterMs() {
      return renderer != null ? renderer.gpuWaterMs : 0.0;
   }

   public static double gpuPostMs() {
      return renderer != null ? renderer.gpuPostMs : 0.0;
   }

   public static int lastRendererDraws() {
      return renderer != null ? renderer.drawCalls : 0;
   }

   public static int lastRendererTris() {
      return renderer != null ? renderer.lastTriCount : 0;
   }

   public static int lastRendererVisible() {
      return renderer != null ? renderer.diagVisible : 0;
   }

   public static int lastRendererMeshed() {
      return renderer != null ? renderer.diagMeshed : 0;
   }

   public static boolean isSoftwareGL() {
      return renderer != null && renderer.softwareGL;
   }

   /** stamps an authored landmark/structure at (x, surfaceY, z) through the
    *  same TemplateManager path the /template command uses (bench scenarios). */
   public static String stampTemplate(String name, int x, int z) {
      try {
         StructureLoader.Landmark lm = world.gen.landmarks.get(name);
         if (lm == null) {
            return "landmark not found: " + name;
         }
         bf.world.TemplateManager tm = bf.world.TemplateManager.get();
         bf.world.TemplateManager.Template t = new bf.world.TemplateManager.Template();
         t.key = lm.key;
         t.name = lm.key;
         t.w = lm.w;
         t.h = lm.h;
         t.d = lm.d;
         for (int i = 0; i < lm.count; i++) {
            t.cells.add(new int[] {
               lm.cellX[i], lm.cellY[i], lm.cellZ[i],
               lm.matBlocks[lm.cellMat[i]] & 0xFF,
               lm.cellForm[i] & 63 | (lm.cellOrient[i] & 63) << 6
            });
         }
         int y = 0;
         for (int yy = 200; yy > 1; yy--) {
            if (world.getBlock(x, yy, z) > 0) {
               y = yy + 1;
               break;
            }
         }
         tm.selected = t;
         tm.ghostRot = 0;
         String r = tm.stampAt(world, x, y, z);
         tm.selected = null;
         return r;
      } catch (Throwable t) {
         return "stamp failed: " + t;
      }
   }

   /** the legacy Inventory.nearWorkbench contract (block 108 within 4x2x4). */
   public static boolean workbenchNear() {
      if (player == null) {
         return false;
      }
      int px = (int)Math.floor(player.x);
      int py = (int)Math.floor(player.y);
      int pz = (int)Math.floor(player.z);
      for (int dy = -2; dy <= 2; dy++) {
         for (int dz = -4; dz <= 4; dz++) {
            for (int dx = -4; dx <= 4; dx++) {
               if (world.getBlock(px + dx, py + dy, pz + dz) == 108) {
                  return true;
               }
            }
         }
      }
      return false;
   }

   /** authoritative drop: the same EntityManager.spawnDrop path the console
    *  /drop command uses (identity of the cursor stack's count preserved). */
   public static void dropHeldStackIntoWorld(bf.game.ItemStack stack) {
      if (player != null && stack != null && !stack.isEmpty()) {
         entities.spawnDrop(player.x, player.y + 1.0, player.z, stack.itemId, stack.count);
      }
   }

   /** canonical equip for the production UI: the EXACT InputController
    *  semantics (Equipment.equip + the armorDefense/equippedArmor mirror). */
   public static boolean equipArmorPiece(int itemId) {
      if (player == null || itemId <= 0) {
         return false;
      }
      var piece = bf.game.ArmorRegistry.pieceFor(itemId);
      if (piece == null || piece.broken) {
         return false;
      }
      if (!player.equipment.equip(itemId)) {
         return false;
      }
      if (!state.equippedArmor.contains(itemId)) {
         state.equippedArmor.add(itemId);
         player.armorDefense = player.armorDefense + piece.defense;
      }
      return true;
   }

   /** canonical unequip (first production caller): Equipment.unequip + the
    *  mirror removal; the piece returns to the pack. 0 = nothing moved. */
   public static int unequipArmorPiece(int slotIdx) {
      if (player == null) {
         return 0;
      }
      int removed = player.equipment.unequip(slotIdx);
      if (removed <= 0) {
         return 0;
      }
      var piece = bf.game.ArmorRegistry.pieceFor(removed);
      if (state.equippedArmor.contains(removed)) {
         state.equippedArmor.remove(Integer.valueOf(removed));
         if (piece != null) {
            player.armorDefense = Math.max(0, player.armorDefense - piece.defense);
         }
      }
      if (state.inventory.add(removed, 1) > 0) {
         // pack full: put it back on the doll rather than losing the piece
         player.equipment.equip(removed);
         if (piece != null && !state.equippedArmor.contains(removed)) {
            state.equippedArmor.add(removed);
            player.armorDefense = player.armorDefense + piece.defense;
         }
         return 0;
      }
      return removed;
   }

   /** STRATA-1.0.1 W2: the ARMOR-PICKER equip path (operator request: a
    *  visible paper doll alone cannot equip anything). Delegates the
    *  authoritative swap to Equipment.equipFromPack and layers the legacy
    *  equippedArmor/armorDefense mirrors on top. Returns 1 = equipped,
    *  0 = refused, -1 = pack full on the swap-back (state unchanged). */
   public static int equipArmorFromPack(int itemId) {
      if (player == null || itemId <= 0) {
         return 0;
      }
      var piece = bf.game.ArmorRegistry.pieceFor(itemId);
      if (piece == null || piece.broken) {
         return 0;
      }
      int slot = bf.item.Equipment.slotIndexFor(piece.slot);
      if (slot < 0) {
         return 0;
      }
      int prev = player.equipment.slot(slot);
      int rc = player.equipment.equipFromPack(itemId, state.inventory);
      if (rc == 1 && prev > 0 && prev != itemId) {
         // the swapped-out piece's mirror entry goes away with the piece
         var prevPiece = bf.game.ArmorRegistry.pieceFor(prev);
         if (state.equippedArmor.contains(prev)) {
            state.equippedArmor.remove(Integer.valueOf(prev));
            if (prevPiece != null) {
               player.armorDefense = Math.max(0, player.armorDefense - prevPiece.defense);
            }
         }
      }
      if (rc == 1 && !state.equippedArmor.contains(itemId)) {
         state.equippedArmor.add(itemId);
         player.armorDefense = player.armorDefense + piece.defense;
      }
      return rc;
   }

   /** STRATA-1.0.1 W2: restore the worn rig from the saved meta (the pieces
    *  come straight from the "equipped" key; worn items do not live in the
    *  pack, so no pack mutation happens here). */
   private static void restoreEquipment(int[] eq) {
      if (player == null || eq == null) {
         return;
      }
      for (int i = 0; i < bf.item.Equipment.SLOTS && i < eq.length; i++) {
         int id = eq[i];
         if (id <= 0) {
            continue;
         }
         var piece = bf.game.ArmorRegistry.pieceFor(id);
         if (piece == null || piece.broken) {
            continue; // unknown/broken ids are dropped honestly
         }
         if (player.equipment.equip(id) && !state.equippedArmor.contains(id)) {
            state.equippedArmor.add(id);
            player.armorDefense = player.armorDefense + piece.defense;
         }
      }
      if (!state.equippedArmor.isEmpty()) {
         System.out.println("[save] restored equipment: " + state.equippedArmor.size() + " piece(s) worn");
      }
   }

   /** the working paper-doll renderer, integrated into the armor screen.
    *  STRATA-1.0.1 UI FIX: forwards to the TRUE 3D sub-viewport renderer
    *  (shared body space, depth-tested + back-face-culled, 3/4 hero camera);
    *  a broken doll must never take the armor screen down. */
   public static void renderPaperDoll(float x, float y, float w, float h,
                                      int resW, int resH, bf.item.Equipment eq) {
      try {
         bf.gfx.PaperDollRenderer.renderViewport(renderer.designBridge, x, y, w, h, resW, resH, eq);
      } catch (Throwable t) {
         return;
      }
   }


   /** STRATA 1.0: rate-limited System.gc() safe-transition hint (30 s floor).
    * Only ever fired at moments the game is already paused or transitioning
    * (KitApp UI open, window focus loss, world load completion) - never
    * mid-action - to help the heap settle during natural pauses. */
   private static void gcHint() {
      long var0 = System.currentTimeMillis();
      if (var0 - lastGcHintMs >= 30000L) {
         lastGcHintMs = var0;
         System.gc();
         System.err.println("[gc] hint (safe transition)");
      }
   }

   private static void perfGuard(double var0, int var2) {
      // v5.6: the performance guard is OBSERVE-ONLY. It never steps the graphics preset down
      // anymore (the #1 user complaint: "WHY IS THE QUALITY GOING DOWN"). It just reports
      // headroom so the player can decide with /preset or the settings menu.
      if (perfGuardWarmupAt < 0.0) {
         perfGuardWarmupAt = var0 + 15.0;
         perfGuardNextAt = var0 + 20.0;
      } else if (!(var0 < perfGuardNextAt)) {
         perfGuardNextAt = var0 + 10.0;
         if (var2 < 22 && !renderer.softwareGL) {
            System.out
               .println(
                  "[perf] " + var2 + " fps is below 60 - QUALITY UNCHANGED (auto-downgrade removed in v5.6). "
                     + "Raise headroom yourself: /preset, RENDER SCALE, or render distance."
               );
            state.toast("LOW FPS - QUALITY UNCHANGED (auto-downgrade removed)");
         }
      }
   }

   private static String arenaToast(String var0) {
      String var1 = var0 == null ? "" : var0;

      return switch (var1) {
         case "ophir" -> "OPHIR, THE ABYSSAL LEVIATHAN COILS IN THE VAULT";
         case "solis_zero" -> "SOLIS ZERO SPLITS THE DOME LIGHT";
         case "valkor_iron_colossus" -> "VALKOR, THE IRON COLOSSUS TAKES THE KILN FLOOR";
         case "bramble_sentinel" -> "THE BRAMBLE SENTINEL RISES FROM THE SPILLWAY";
         default -> "THE APEX STIRS";
      };
   }

   private static String bossToast(Mob.Kind var0) {
      return switch (var0) {
         case VALKOR_IRON_COLOSSUS -> "VALKOR, THE IRON COLOSSUS FALLS";
         case OPHIR_LEVIATHAN -> "OPHIR, THE ABYSSAL LEVIATHAN SLUMBERS";
         case SOLIS_ZERO -> "SOLIS ZERO'S RELAY GOES DARK";
         default -> "THE APEX FALLS";
      };
   }

   private static String bossLore(Mob.Kind var0) {
      return switch (var0) {
         case VALKOR_IRON_COLOSSUS -> "KILN FOUNDRY: 'THE POUR NEVER STOPPED. THE LADLE KEPT ITS OWN COUNCIL.'";
         case OPHIR_LEVIATHAN -> "GLOOM VAULT: 'WE FLOODED THE CRYPT TO DROWN THE HUMMING. IT LEARNED TO LIKE IT.'";
         case SOLIS_ZERO -> "BATHYAL DOME: 'THE MIRROR HALL SPLIT THE SUN FOR US. IT KEPT ONE SHARE.'";
         default -> "THE STRATA REMEMBER";
      };
   }

   private static String aimedMachineName(Raycast.Hit var0, World var1) {
      if (var0 == null) {
         return "";
      } else {
         int var2 = var0.x();
         int var3 = var0.y();
         int var4 = var0.z();
         int var5 = var1.getBlock(var2, var3, var4);
         return var5 > 0 && var1.electrical.isGridBlock(var5) ? Blocks.name(var5).toUpperCase() : "";
      }
   }

   /** STRATA 1.0 DEBUG-LABEL LAW: every JSON-model-generated thing names
    * itself on hover. Kit blocks (ruins, supports), region flora species
    * (flora_prop 6-bit variant), the orbital drop pod and mirror panels all
    * resolve to the exact boxmodel key they render - so a named rig can be
    * told apart from a fallback at a glance, in game, without the debugger.
    * Grid machines are skipped here: the [E] OPEN prompt already names them. */
   public static String aimedModelName(Raycast.Hit var0, World var1, bf.gfx.DesignBridge var2) {
      if (var0 == null || var2 == null) {
         return "";
      } else {
         int var3 = var0.x();
         int var4 = var0.y();
         int var5 = var0.z();
         int var6 = var1.getBlock(var3, var4, var5);
         if (var6 <= 0) {
            return "";
         } else if (var1.electrical != null && var1.electrical.isGridBlock(var6)) {
            return "";
         } else {
            String var7 = null;
            if (var6 == bf.game.Blocks.FLORA_PROP) {
               int var8 = var1.shapeAt(var3, var4, var5) >> 6 & 63;
               // ROUND 11: the 6-bit band covers BOTH species tables - the
               // boxmodel props (0..43) and the organic mesh band (44..63).
               if (var8 >= 0 && var8 < bf.gfx.DesignBridge.FLORA_PROP_MODELS.length) {
                  var7 = bf.gfx.DesignBridge.FLORA_PROP_MODELS[var8];
               } else {
                  var7 = bf.gfx.DesignBridge.floraMeshKeyForVariant(var8);
               }
            } else if (var6 == bf.game.Blocks.ORBITAL_LOOT_POD) {
               var7 = bf.world.DropPodBlockEntity.modelFor(bf.world.DropPodBlockEntity.podIdFor(var1.seed, var3, var4, var5));
            } else {
               String var9 = Blocks.key(var6);
               var7 = bf.gfx.DesignBridge.BLOCKMODEL_KEYS.getOrDefault(var9, var9);
            }

            if (var7 == null || var7.isEmpty() || var2.model(var7) == null && !var2.isFloraMesh(var7)) {
               return "";
            } else {
               return Blocks.name(var6).toUpperCase() + " - " + var7;
            }
         }
      }
   }

   /** Hover label for the aimed ENTITY (mob / boss / NPC / narrative prop).
    * Proximity tags stay debug-gated for regular mobs; the crosshair-hover
    * line is always on so any JSON rig can be identified without F10. */
   public static String aimedEntityName(Player var0, bf.entity.MobManager var1) {
      if (var0 == null || var1 == null) {
         return "";
      } else {
         double var2 = Math.cos((double)var0.pitch);
         double var4 = Math.sin((double)var0.yaw) * var2;
         double var6 = -Math.sin((double)var0.pitch);
         double var8 = -Math.cos((double)var0.yaw) * var2;
         Mob var10 = var1.raycast(var0.x, var0.y + (double)var0.eyeH(), var0.z, var4, var6, var8, 6.0);
         if (var10 == null) {
            return "";
         } else if (var10 instanceof bf.entity.NpcEntity var11) {
            return var11.displayName;
         } else if (var10 instanceof bf.world.PropPlacer.PropEntity var12) {
            return var12.note != null && !var12.note.isEmpty() ? var12.propModel + " - " + var12.note : var12.propModel;
         } else {
            String var13 = var10 instanceof bf.entity.BoxmodelMob var14 ? var14.modelKey() : "";
            String var15 = var10.kind.name().replace('_', ' ');
            return var15.toUpperCase() + (var13.isEmpty() ? "" : " - " + var13)
               + "  HP " + (int)Math.max(0.0F, var10.health) + "/" + (int)var10.maxHealth;
         }
      }
   }

   private static String aimedMachineStatus(Raycast.Hit var0, World var1) {
      if (var0 == null) {
         return "";
      } else {
         int var2 = var0.x();
         int var3 = var0.y();
         int var4 = var0.z();
         int var5 = var1.getBlock(var2, var3, var4);
         if (var5 > 0 && var1.electrical.isGridBlock(var5)) {
            ElectricalSystem.MachineState var6 = var1.electrical.machineState.get(ElectricalSystem.key(var2, var3, var4));
            if (var5 == var1.electrical.turbineId()) {
               return var1.fluid.getHeadPressure(var2, var3 + 1, var4) > 0 ? "" : "MISSING_INPUT";
            } else if (var6 != null && (!var6.inKey.isEmpty() || var6.active != null)) {
               if (!var6.outKey.isEmpty() && var6.outCount > 0) {
                  return "CLOG";
               } else if (var1.electrical.brownout) {
                  return "BROWNOUT";
               } else {
                  return var6.active != null && (float)var6.progress > (float)var6.active.ticks * 0.75F && var1.powerAt(var2, var3, var4) > 0.85F
                     ? "OVERHEAT"
                     : "";
               }
            } else {
               return "MISSING_INPUT";
            }
         } else {
            return "";
         }
      }
   }

   private static void applyPlayerMeta(Map<String, String> var0) {
      if (var0.containsKey("px")) {
         try {
            // STRATA 1.0 STUCK-SAVE HEAL: a meta position below the world floor
            // (the [8,190] band's bedrock region, e.g. the old poisoned 0,0,0
            // restore) strands the player inside solid rock with no void damage
            // to kill them and no way out. Such a save is treated as corrupt:
            // the player keeps the fresh world-spawn position.
            double varSaveY = Double.parseDouble((String)var0.get("py"));
            if (varSaveY < 4.0) {
               System.out.println(
                  "[save] saved player position is below the world floor (y=" + varSaveY + ") - respawning at the world spawn instead"
               );
               var0.remove("flying");
            } else {
               player.setPosition(
                  Double.parseDouble((String)var0.get("px")), varSaveY, Double.parseDouble((String)var0.get("pz"))
               );
            }

            player.yaw = Float.parseFloat(var0.getOrDefault("yaw", "0"));
            player.pitch = Math.clamp(Float.parseFloat(var0.getOrDefault("pitch", "0")), -1.54F, 1.54F);
            player.health = Math.clamp((long)Integer.parseInt(var0.getOrDefault("health", "20")), 1, 20);
            player.air = Math.clamp((long)Integer.parseInt(var0.getOrDefault("air", "200")), 0, 200);
            player.xp = Math.max(0, Integer.parseInt(var0.getOrDefault("xp", "0")));
            player.level = Math.max(0, Integer.parseInt(var0.getOrDefault("level", "0")));

            try {
               player.stamina = Math.clamp(Float.parseFloat(var0.getOrDefault("stamina", "100")), 0.0F, 100.0F);
            } catch (NumberFormatException var3) {
            }

            try {
               player.poise = Math.clamp(Float.parseFloat(var0.getOrDefault("poise", "100")), 0.0F, 100.0F);
            } catch (NumberFormatException var2) {
            }

            // R15 (S10): unlocks persist additively; OLD SAVES lack the
            // key and re-derive from prerequisites (baseline included)
            player.unlocks.clear();
            player.unlocks.addAll(bf.game.Progression.decode(var0.get(bf.game.Progression.SAVE_KEY)));
            player.unlocks.addAll(bf.game.Progression.baselineSet());

            if ("creative".equals(var0.get("gamemode"))) {
               player.setMode(Player.Mode.CREATIVE);
               if (!var0.containsKey("inv_0") && state.inventory.countOf(0) == 36) {
                  state.giveCreativeDefaults();
               }
            }

            player.flying = Boolean.parseBoolean(var0.getOrDefault("flying", "false")) && player.isCreative();
            player.deathTick = -1;
            System.out.printf("[save] player restored at %.1f,%.1f,%.1f (%s)%n", player.x, player.y, player.z, player.mode);
         } catch (NumberFormatException var4) {
            System.err.println("[save] corrupt player meta, keeping fresh spawn: " + var4);
         }
      }
   }

   private static void stageATick() {
      campaignProxiesTick();
      turretTick();
      tetherAuraTick();
      magBootsTick();
   }

   private static void turretTick() {
      // ROUND 5C FIX (defensive cleanup): a null value in turretTarget means
      // "no lock" (the old target-loss branch below used to store one) - it is
      // meaningless state, so the cleanup drops it instead of dereferencing it.
      // Without this, a single null value made this removeIf throw
      // NullPointerException ("Cannot read field \"dead\" because ... is null")
      // EVERY frame, freezing all turret/tether/mag-boot ticks until restart.
      // STRATA 1.0 perf: the values().removeIf(...) lambda iterated through a
      // Collection view + allocated a snapshot - the primitive-key map walks
      // its slots directly, same predicate, same effect (the repeat pass covers
      // the rare rehash-inside-remove so no matching entry is ever missed).
      boolean var0again = true;

      while (var0again) {
         var0again = false;

         for (int var0slot = 0; var0slot < turretTarget.capacity(); var0slot++) {
            if (turretTarget.hasSlot(var0slot)) {
               Mob var0mob = turretTarget.valueAt(var0slot);
               if (var0mob == null || var0mob.dead) {
                  turretTarget.remove(turretTarget.keyAt(var0slot));
                  var0again = true;
               }
            }
         }
      }

      // STRATA 1.0 perf: fill-into overload on the reused query list (was: a
      // fresh ArrayList per tick).
      world.electrical.visibleMachinesInto(player.x, player.z, 48.0, machineView);
      for (int var1i = 0; var1i < machineView.size(); var1i++) {
         int[] var1 = machineView.get(var1i);
         int var2 = var1[0];
         int var3 = var1[1];
         int var4 = var1[2];
         if (world.getBlock(var2, var3, var4) == 227) {
            float var5 = world.powerAt(var2, var3, var4);
            long var6 = ElectricalSystem.key(var2, var3, var4);
            int var8 = turretHeat.getOrDefault(var6, 0);
            if (var8 > 0) {
               turretHeat.put(var6, Math.max(0, var8 - 1));
            }

            if (var5 <= 0.05F) {
               turretTarget.remove(var6);
            } else {
               Mob var9 = null;
               double var10 = 144.0;

               for (Mob var13 : mobs.mobs) {
                  if (!var13.dead && var13.hostile()) {
                     double var14 = var13.x - ((double)var2 + 0.5);
                     double var16 = var13.z - ((double)var4 + 0.5);
                     double var18 = var13.y - (double)var3;
                     double var20 = var14 * var14 + var16 * var16 + var18 * var18 * 0.25;
                     if (var20 < var10) {
                        var10 = var20;
                        var9 = var13;
                     }
                  }
               }

               if (var9 != turretTarget.get(var6)) {
                  if (var9 != null) {
                     turretTarget.put(var6, var9);
                     state.audio.play(world, "turret_lock", (double)var2 + 0.5, (double)var3 + 1.2, (double)var4 + 0.5, 1.0F);
                     state.toast("SENTRY TURRET: TARGET LOCKED");
                  } else {
                     // ROUND 5C FIX (root cause): the turret lost its target (it
                     // walked out of the 12-block lock radius, or left the mob
                     // list while alive, e.g. the peaceful-difficulty purge).
                     // Drop the entry instead of storing a null value - storing
                     // null is what armed the cleanup crash above. Lock
                     // semantics are unchanged: get(key) returns null for "no
                     // lock" either way, matching the power-loss branch above.
                     turretTarget.remove(var6);
                  }
               }

               if (var9 != null) {
                  int var22 = turretFireCd.getOrDefault(var6, 0);
                  if (var22 > 0) {
                     turretFireCd.put(var6, var22 - 1);
                  } else if (var8 <= 80) {
                     turretHeat.put(var6, var8 + 6);
                     turretFireCd.put(var6, 40);
                     var9.hurt(4.5, (double)var2 + 0.5, (double)var4 + 0.5, 9.0);
                     renderer.particles.burst(world, var2, var3 + 1, var4, 227, 6);
                     state.audio.play(world, "turret_fire", (double)var2 + 0.5, (double)var3 + 1.2, (double)var4 + 0.5, 1.4F);
                  }
               }
            }
         }
      }
   }

   private static void campaignProxiesTick() {
      if (++proxyCd >= 40) {
         proxyCd = 0;
         if (world.electrical != null) {
            if (!state.ledger.getBool("poi.cleared.substation_shrine")) {
               for (int[] var1 : world.electrical.knownCells.values()) {
                  int var2 = world.getBlock(var1[0], var1[1], var1[2]);
                  if ((var2 == 131 || var2 == 132) && world.electrical.isCellEnergized(var1[0], var1[1], var1[2])) {
                     state.ledger.setBool("poi.cleared.substation_shrine", true);
                     state.toast("THE FIRST GRID LIGHT HOLDS - THE SHRINE ANSWERS  (ERA 1 RECIPES UNLOCKED)");
                     break;
                  }
               }
            }

            if (!state.ledger.getBool("poi.cleared.excavator_09") && world.electrical.totalDelivered >= 1000.0F) {
               state.ledger.setBool("poi.cleared.excavator_09", true);
               state.toast("A THOUSAND WATTS ON THE LINE - THE EXCAVATOR WOULD TURN AGAIN  (ERA 2 RECIPES UNLOCKED)");
            }
         }
      }
   }

   private static void tetherAuraTick() {
      if (tetherHumCd > 0) {
         tetherHumCd--;
      }

      boolean var0 = false;
      int var1 = 0;

      // STRATA 1.0 perf: fill-into overload on the reused query list (was: a
      // fresh ArrayList per tick).
      world.electrical.visibleMachinesInto(player.x, player.z, 32.0, machineView);
      for (int var3i = 0; var3i < machineView.size(); var3i++) {
         int[] var3 = machineView.get(var3i);
         int var4 = var3[0];
         int var5 = var3[1];
         int var6 = var3[2];
         if (world.getBlock(var4, var5, var6) == 224 && !(world.powerAt(var4, var5, var6) <= 0.5F)) {
            double var7 = player.x - ((double)var4 + 0.5);
            double var9 = player.y - (double)var5;
            double var11 = player.z - ((double)var6 + 0.5);
            if (!(var7 * var7 + var9 * var9 + var11 * var11 > 36.0)) {
               var0 = true;
               player.stamina = Math.min(100.0F, player.stamina + 0.8F);
               player.poise = Math.min(100.0F, player.poise + 0.3F);

               for (int var13 = var4 - 2; var13 <= var4 + 2; var13++) {
                  for (int var14 = var5 - 2; var14 <= var5 + 2; var14++) {
                     for (int var15 = var6 - 2; var15 <= var6 + 2; var15++) {
                        if (world.structural.stressAt(var13, var14, var15) >= 0.75F) {
                           var1++;
                        }
                     }
                  }
               }
            }
         }
      }

      // STRATA 1.0 F3: publish this tick's aura weakpoint count for the
      // debug overlay (0 when no powered stake / no weakpoints in range).
      tetherAuraCount = var1;

      if (var0) {
         if (tetherHumCd <= 0) {
            tetherHumCd = 40;
            state.audio.play(world, "tether_hum", player.x, player.y + 1.0, player.z, 0.5F);
         }

         if (var1 > 0 && weakpointToastCd-- <= 0) {
            weakpointToastCd = 100;
            state.toast("TETHER AURA: " + var1 + " STRUCTURAL WEAKPOINT(S) IN RANGE");
         }
      }
   }

   private static void magBootsTick() {
      int var0 = state.inventory.heldId(state.slot);
      player.magBoots = var0 > 0 && "mag_boots".equals(ItemRegistry.get().key(var0));
      if (player.magBootStepped) {
         player.magBootStepped = false;
         state.audio.play(world, "magboot_step", player.x, player.y + 0.2, player.z, 0.8F);
      }
   }

   private static void wireStageC() {
      world.drawdown.configure(sectors, world.gen.strata, state.ledger);
      world.gen.setWaterPlane((var0, var1) -> world.drawdown.effectiveWaterPlane(sectors, world.gen.strata, state.ledger, var0, var1));
      mobs.hostileSpawnGate = (var0, var1) -> {
         RegionSectorState.Sector var2 = sectors.sectorAt(world.gen.strata, var0, var1);
         return var2 != null && sectors.reclaimed(state.ledger, var2.id);
      };
      camps = new CampSystem(world, mobs);
      camps.configure(sectors, world.gen.strata, state.ledger);
      camps.toast = var0 -> state.toast(var0);
      camps.projectiles = entities.projectiles;
      camps.playerRef = player;
      camps.hitPlayer = (var0, var1) -> {
         if (player != null) {
            player.damage(var0, var1);
         }
      };
      camps.shotFx = () -> state.audio.play(world, "turret", player.x, player.y + 1.4, player.z, 1.0F);
   }

   private static void wireStageD() {
      territory = new TerritorySystem(world);
      territory.configure(sectors, state.ledger);
      world.nightDebt.configure(sectors, world.gen.strata, state.ledger, mobs);
      world.nightDebt.restoreTideFromLedger();
      world.nightDebt.tideToast = var0 -> {
         state.toast(var0);
         if (var0.contains("GATHERS")) {
            state.audio.play(world, "tether_hum", player.x, player.y + 1.6, player.z, 1.3F);
         } else if (var0.contains("BREAKS")) {
            state.audio.play(world, "breaker_trip", player.x, player.y + 1.6, player.z, 0.9F);
         }
      };
      world.nightDebt.residueDrop = var0 -> {
         if (world.nightDebt.residueBlockId > 0) {
            entities.spawnDrop(var0[0], var0[1], var0[2], world.nightDebt.residueBlockId, 1);
         }
      };
      mobs.hostileSpawnGate = (var0, var1) -> {
         String var2 = territory.tierAt(var0, var1);
         return "secured".equals(var2) ? true : territory.graceActiveAt(var0, var1);
      };
   }

   private static float gloomAt(double var0, double var2) {
      int var4 = world.gen.strata.stratumAt((int)Math.floor(var0), (int)Math.floor(var2));

      float var5 = switch (var4) {
         case 1 -> 0.1F;
         case 2 -> 0.22F;
         case 3 -> 0.42F;
         case 4 -> 0.52F;
         default -> 0.62F;
      };
      RegionSectorState.Sector var6 = sectors.sectorAt(world.gen.strata, (int)Math.floor(var0), (int)Math.floor(var2));
      if (var6 != null && sectors.reclaimed(state.ledger, var6.id)) {
         var5 *= 0.3F;
      }

      if (world.nightDebt.tideActive() || world.nightDebt.tideTelegraph()) {
         String var7 = territory != null ? territory.tierAt((int)Math.floor(var0), (int)Math.floor(var2)) : "wild";
         if (!"secured".equals(var7)) {
            float var8 = world.nightDebt.tideActive() ? 0.1F + 0.05F * (float)world.nightDebt.tideTier : 0.04F;
            var5 = Math.min(0.88F, var5 + var8);
         }
      }

      return var5;
   }

   /** STRATA 1.0 TREE MIGRATION: chunks saved by pre-flora builds restore as
    * already-DECORATED, so their world stays treeless forever. One-time pass
    * (ledger-gated): every restored chunk that carries no log, leaf or
    * flora_prop block gets the deterministic flora decoration it never had.
    * Chunks that already have flora are untouched - this can never double-
    * stamp. */
   private static void migrateFloraOnSavedWorlds() {
      if (state.ledger.getBool("flora.migrated.v1")) {
         return;
      }

      state.ledger.setBool("flora.migrated.v1", true);
      int var1 = 0;
      int var2 = 0;

      for (Chunk var3 : world.map.values()) {
         boolean var4 = false;

         for (int var5 = 0; var5 < 65536 && !var4; var5++) {
            int var6 = var3.blocks[var5] & 255;
            if (var6 != 0 && (World.isLog(var6) || World.isLeaf(var6) || var6 == bf.game.Blocks.FLORA_PROP)) {
               var4 = true;
            }
         }

         if (!var4 && world.gen.regionFlora != null) {
            world.gen.regionFlora.decorate(var3);
            var1++;
         } else if (var4) {
            var2++;
         }
      }

      System.out.println("[story] flora migration: " + var1 + " chunk(s) decorated, " + var2 + " already carried flora");
   }

   private static void loadFromSave() {
      Map<String, String> var0 = save.readMeta();
      if (var0.isEmpty()) {
         state.toast("No save found");
      } else {
         try {
            long var1 = Long.parseLong(var0.getOrDefault("seed", Long.toString(world.seed)));
            if (var1 != world.seed) {
               world.seed = var1;
               world.gen = new WorldGen(var1);
               world.rewireGen();
            }

            for (Chunk var4 : new ArrayList<>(world.map.values())) {
               renderer.deleteChunk(var4);
            }

            world.map.clear();
            world.savedChunks = save.loadChunks(world.seed);
            journal.clear();
            mobs.clear();
            defeatedFoundries.clear();
            defeatedForges.clear();
            valkorSlamSeq = -1L;
            state.ledger.loadFrom(save, world.seed);
            state.ledger.applyDefeats(defeatedFoundries, defeatedForges);
            wireStageC();
            wireStageD();
            world.electrical.machineState.clear();
            world.electrical.restoreMachines(save.readMachines(world.seed));
            if (var0.containsKey("day_time")) {
               world.dayTime = Math.clamp(Double.parseDouble((String)var0.get("day_time")), 0.0, 0.999);
            }

            if (var0.containsKey("weather")) {
               try {
                  world.weather.restore(
                     (String)var0.get("weather"),
                     Float.parseFloat((String)var0.getOrDefault("weather_intensity", "0")),
                     Boolean.parseBoolean((String)var0.getOrDefault("weather_auto", "true"))
                  );
               } catch (Exception var6w) {
                  System.out.println("[save] weather meta unreadable on /load (" + var6w + ")");
               }
            }

            applyPlayerMeta(save.readPlayerMeta(world.seed));
            player.deathTick = -1;
            state.respawnAt = -1.0;
            manager.ensureSpawn();
            migrateFloraOnSavedWorlds();
            // STRATA 1.0: safe-transition GC hint - world load completed.
            gcHint();
            state.toast("Loaded " + world.savedChunks.size() + " edited chunk(s) from the database");
         } catch (Exception var5) {
            state.toast("Load failed: " + var5.getMessage());
            System.err.println("[save] load failed: " + var5);
         }
      }
   }

   private static void regenerate(long var0) {
      for (Chunk var3 : new ArrayList<>(world.map.values())) {
         renderer.deleteChunk(var3);
      }

      world.regenerate(var0);
      journal.clear();
      mobs.clear();
      defeatedFoundries.clear();
      defeatedForges.clear();
      state.ledger.reset();
      valkorSlamSeq = -1L;
      wireStageC();
      wireStageD();
      manager.ensureSpawn();
      attachStorySystems();
      double[] var4 = findSpawn(world);
      state.spawnX = var4[0];
      state.spawnY = var4[1];
      state.spawnZ = var4[2];
      player.setPosition(var4[0], var4[1], var4[2]);
      player.health = 20;
      player.deathTick = -1;
      state.respawnAt = -1.0;
      state.toast("Regenerated world with seed " + var0);
   }

   /** STRATA 1.0 PHASE 5: (re)attach the story layer - 7 NPCs + 23 narrative
    * props - to the current world. Hub anchor = world spawn. */
   private static void attachStorySystems() {
      if (npcs == null) {
         npcs = new bf.entity.NpcManager();
      }

      if (props == null) {
         props = new bf.world.PropPlacer();
      }

      npcs.attach(world, state.ledger, state.spawnX, state.spawnZ);
      npcs.ensureSpawned(renderer != null ? renderer.designBridge : null);
      props.attach(world, state.spawnX, state.spawnZ);
      props.ensurePlaced();
      System.out.println(
         "[story] NPCs " + npcs.npcs().size() + "/" + npcs.defs().size() + " live, props " + props.props().size() + "/" + props.defs().size() + " placed"
      );
   }

   private static String footstepKind() {
      int var0 = (int)Math.floor(player.x);
      int var1 = (int)Math.floor(player.z);
      int var2 = world.getBlock(var0, (int)Math.floor(player.y), var1);
      if (var2 > 0 && Blocks.liquid(var2)) {
         return "footstep_water";
      } else {
         int var3 = world.getBlock(var0, (int)Math.floor(player.y - 0.1), var1);
         if (var3 <= 0) {
            return "footstep_stone";
         } else {
            String var4 = Blocks.key(var3);
            if (var4 == null || !var4.contains("sand") && !var4.contains("gravel")) {
               String var5 = Blocks.category(var3);

               return switch (var5) {
                  case "metal", "machine" -> "footstep_metal";
                  case "flora" -> "footstep_moss";
                  case "natural" -> "footstep_dirt";
                  case "decor" -> "footstep_grate";
                  default -> "footstep_stone";
               };
            } else {
               return "footstep_sand";
            }
         }
      }
   }

   private static double[] findSpawn(World var0) {
      for (byte var1 = 0; var1 <= 12; var1 += 2) {
         for (int var2 = 0; var2 < 12; var2++) {
            int var3 = (int)Math.round(Math.cos((double)var2 * 0.5236) * (double)var1);
            int var4 = (int)Math.round(Math.sin((double)var2 * 0.5236) * (double)var1);
            int var5 = surface(var0, var3, var4);
            if (var5 > 63 && var5 < 200) {
               return new double[]{(double)var3 + 0.5, (double)var5 + 0.02, (double)var4 + 0.5};
            }
         }
      }

      return new double[]{0.5, (double)Math.max(surface(var0, 0, 0), 70) + 0.02, 0.5};
   }

   private static int surface(World var0, int var1, int var2) {
      for (int var3 = 220; var3 >= 1; var3--) {
         int var4 = var0.getBlock(var1, var3, var2);
         if (var4 == -1) {
            return -1;
         }

         if (Blocks.solid(var4) && !Blocks.cross(var4) && var0.getBlock(var1, var3 + 1, var2) != 9) {
            return var3 + 1;
         }
      }

      return -1;
   }
}
