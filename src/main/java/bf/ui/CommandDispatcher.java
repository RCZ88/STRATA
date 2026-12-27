package bf.ui;

import bf.debug.PerfLogger;
import bf.entity.Mob;
import bf.entity.MobManager;
import bf.entity.Player;
import bf.game.BlockRegistry;
import bf.game.Blocks;
import bf.game.Crafting;
import bf.game.EggRegistry;
import bf.game.GameSettings;
import bf.game.GameState;
import bf.game.InputController;
import bf.game.ItemRegistry;
import bf.game.Keybinds;
import bf.game.RegionSectorState;
import bf.game.Tools;
import bf.gfx.GpuPrefs;
import bf.gfx.Renderer;
import bf.gfx.Settings;
import bf.gfx.ShaderCache;
import bf.util.Bearing;
import bf.world.Chunk;
import bf.world.ChunkManager;
import bf.world.TemplateManager;
import bf.world.World;
import bf.world.WorldGen;
import bf.world.gen.RuinGenerator;
import bf.world.gen.StrataLayout;
import bf.world.gen.StructureLoader;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.Map.Entry;
import java.util.function.Function;

public final class CommandDispatcher {
   private final GameState state;
   private final World world;
   private final Player player;
   private final Renderer renderer;
   private final ChunkManager manager;
   private final MobManager mobs;
   private final Console console;
   private final CommandDispatcher.Host host;

   public CommandDispatcher(
      GameState var1, World var2, Player var3, Renderer var4, ChunkManager var5, MobManager var6, Console var7, CommandDispatcher.Host var8
   ) {
      this.state = var1;
      this.world = var2;
      this.player = var3;
      this.renderer = var4;
      this.manager = var5;
      this.mobs = var6;
      this.console = var7;
      this.host = var8;
   }

   boolean structureExists(String var1) {
      String var2 = var1 == null ? "" : var1.toLowerCase();

      for (String var4 : EggRegistry.structureEggIds()) {
         if (var4.equals(var2)) {
            return true;
         }
      }

      return false;
   }

   String placeStructure(String var1, int var2, int[] var3) {
      StructureLoader var5 = this.world.gen.landmarks;
      TemplateManager var6 = TemplateManager.get();

      for (TemplateManager.Template var4 : var6.all()) {
         if (var4.key.equals(var1)) {
            var6.selected = var4;
            var6.ghostRot = var2 & 3;
            return "selected template '" + var1 + "' - RMB (creative) stamps at the cursor, R rotates, /undo reverts";
         }
      }

      StructureLoader.Landmark var8 = var5 == null ? null : var5.get(var1);
      if (var8 != null) {
         TemplateManager.Template var10 = this.templateFromLandmark(var8);
         var6.selected = var10;
         var6.ghostRot = var2 & 3;
         if (var3 != null) {
            String var9 = var6.stampAt(this.world, var3[0], var3[1], var3[2]);
            var6.selected = null;
            return "placed landmark '" + var1 + "' (" + var9 + ") - /undo reverts";
         } else {
            return "selected landmark '" + var1 + "' (" + var10.w + "x" + var10.h + "x" + var10.d + ") - RMB (creative) stamps, R rotates, /undo reverts";
         }
      } else {
         return "unknown structure '" + var1 + "' (autocomplete lists every id)";
      }
   }

   private TemplateManager.Template templateFromLandmark(StructureLoader.Landmark var1) {
      TemplateManager.Template var2 = new TemplateManager.Template();
      var2.key = var1.key;
      var2.name = var1.key;
      var2.w = var1.w;
      var2.h = var1.h;
      var2.d = var1.d;

      for (int var3 = 0; var3 < var1.count; var3++) {
         var2.cells
            .add(
               new int[]{
                  var1.cellX[var3],
                  var1.cellY[var3],
                  var1.cellZ[var3],
                  var1.matBlocks[var1.cellMat[var3]] & 0xFF,
                  var1.cellForm[var3] & 63 | (var1.cellOrient[var3] & 63) << 6
               }
            );
      }

      return var2;
   }

   public void dispatch(String var1) {
      String var3 = var1.trim();
      if (var3.startsWith("/")) {
         var3 = var3.substring(1);
      }

      String[] var2;
      if ((var2 = var3.split("\\s+")).length != 0 && !var2[0].isEmpty()) {
         try {
            String var4 = var2[0].toLowerCase();
            switch (var4) {
               case "fix":
                  boolean var80 = var2.length >= 2 && var2[1].equalsIgnoreCase("all");
                  if (!var80) {
                     this.console
                        .say(
                           "/fix all - runs every repair: settings sanity, grid rescan, breaker reset, relight drain, machine revalidate, player unstuck+heal, save flush"
                        );
                     this.console
                        .say(
                           "current: relightQ="
                              + this.world.relightQueueSize()
                              + " gridCells="
                              + (this.world.electrical == null ? 0 : this.world.electrical.knownCells.size())
                              + " breaker="
                              + (this.world.electrical != null && this.world.electrical.breakerTripped)
                              + " mobs="
                              + this.mobs.mobs.size()
                        );
                  } else {
                     int var111 = 0;

                     try {
                        float var140 = GameSettings.live().fov();
                        if (var140 < 55.0F || var140 > 110.0F) {
                           GameSettings.setAndApply("fov", 75.0);
                           var111++;
                           this.console.say("[fix] fov was out of range -> 75");
                        }
                     } catch (Throwable var36) {
                        this.console.say("[fix] settings check skipped: " + var36);
                     }

                     try {
                        if (this.world.electrical != null) {
                           this.world.electrical.resetBreaker();
                           this.world.electrical.rescanAll();
                           // v5.6: also reseed every machine that ever had state - so saved/loaded
                           // machines re-register in the grid even if their chunk was scanned empty
                           int var163m = this.world.electrical.revalidateAllMachineStates();
                           var111++;
                           this.console
                              .say(
                                 "[fix] grid breaker reset + full rescan queued + "
                                    + var163m
                                    + " machine state(s) reseeded (machines re-register within a few ticks)"
                              );
                        }
                     } catch (Throwable var33) {
                        this.console.say("[fix] grid rescan skipped: " + var33);
                     }

                     try {
                        int var141 = this.world.relightQueueSize();
                        int var163 = 0;

                        while (this.world.relightQueueSize() > 256 && var163++ < 200) {
                           this.world.processRelights(24);
                        }

                        this.console.say("[fix] relight backlog " + var141 + " -> " + this.world.relightQueueSize());
                        var111++;
                     } catch (Throwable var35) {
                        this.console.say("[fix] relight drain skipped: " + var35);
                     }

                     try {
                        double[] var142 = this.safeArrivalDeck((int)Math.floor(this.player.x), (int)Math.floor(this.player.z), (int)Math.floor(this.player.y));
                        if (this.player.y < 1.0
                           || this.world.getBlock((int)Math.floor(this.player.x), (int)Math.floor(this.player.y - 1.0), (int)Math.floor(this.player.z)) == 0
                              && this.player.y < var142[1] - 2.0) {
                           this.player.setPosition(var142[0], var142[1], var142[2]);
                           this.player.vx = 0.0;
                           this.player.vy = 0.0;
                           this.player.vz = 0.0;
                           this.console.say("[fix] player unstuck -> arrival deck " + (int)var142[0] + "," + (int)var142[1] + "," + (int)var142[2]);
                        }

                        this.player.health = 20;
                        var111++;
                     } catch (Throwable var34) {
                        this.console.say("[fix] player repair skipped: " + var34);
                     }

                     try {
                        this.host.saveNow();
                        this.console.say("[fix] session saved");
                        var111++;
                     } catch (Throwable var32) {
                        this.console.say("[fix] save skipped: " + var32);
                     }

                     this.console.say("[fix] BATCH REPAIR DONE - " + var111 + " repairs OK. Watch the perf line (F3) for grid/relight recovery.");
                  }
                  break;
               case "regions":
               case "sectors":
                  RegionSectorState var79 = RegionSectorState.load();
                  this.console.say("== REGIONS (strata rings) - /tp region <id> ==");

                  for (RegionSectorState.Sector var138 : var79.all()) {
                     this.console
                        .say(String.format("%-18s %-22s S%d  theta %d-%d", var138.id, var138.name, var138.stratum, (int)var138.thetaMin, (int)var138.thetaMax));
                  }

                  StructureLoader var110 = this.world.gen.landmarks;
                  if (var110 != null && !var110.all().isEmpty()) {
                     this.console.say("== LANDMARKS - /tp landmark <id> ==");
                     StringBuilder var139 = new StringBuilder();

                     for (StructureLoader.Landmark var178 : var110.all()) {
                        if (var139.length() > 0) {
                           var139.append(", ");
                        }

                        var139.append(var178.key);
                     }

                     this.console.say(var139.toString());
                  }

                  this.console.say("also: /tp stratum <1-5> (ring sample)   /tp <x> <y> <z>");
                  break;
               case "help":
                  this.console.say("/perf dump - write logs/perf_dump_<stamp>.log (F9 does the same)");
                  this.console.say("/gpu info - active adapter + shader binary cache + GPU preference");
                  this.console.say("/time day|night|noon|dawn|dusk|<0..1>");
                  this.console.say("/seed [n]   /tp <x> <y> <z>   /tp region <id>   /regions (list)   /gamemode survival|creative");
                  this.console.say("/give <block|tool|item>   /tools (list tools)   /craft <key>   /clear");
                  this.console.say("/fx <damage|stun|blind|gloom> <0..1>  (sensory FX QA)");
                  this.console.say("/rt on|off  /gi off|low|high  /ssr on|off  /bloom on|off");
                  this.console.say("/fog on|off /rd <2..32>   /fov <55..110>  /biome  /brightness <0.5..2.5>  /difficulty <p|e|n|h>  /gamemode <c|s>  /time <day|noon|night|set N>");
                  this.console.say("/time freeze|unfreeze|speed <0.05..50>|status   (day-cycle control)");
                  this.console.say("/weather clear|rain|storm [minutes|forever]   /weather cycle on|off   /weather next");
                  this.console.say("/heal  /kill (respawn)  /mobs (census)  /boss (summon)");
                  this.console.say("/scale <50|67|77|100>   /denoise on|off   /sharp on|off");
                  this.console.say("/vsync on|off   /darkout on|off   /save   /load   /autosave <seconds|off>");
                  this.console.say("/visor <off|current|stress>   /stress (inspect block + fluid head)   /ruin <id|list>");
                  this.console.say("/tone neutral|aces   /power (grid telemetry)   /machine (target status)");
                  this.console.say("/breaker [reset] - grid breaker status / manual reset");
                  break;
               case "visor":
                  int var77 = this.state.visorMode;
                  if (var2.length < 2) {
                     var77 = (var77 + 1) % 3;
                  } else {
                     String var108 = var2[1].toLowerCase();

                     var77 = switch (var108) {
                        case "current", "electrical", "1" -> 1;
                        case "stress", "structural", "2" -> 2;
                        default -> 0;
                     };
                  }

                  this.state.visorMode = var77;
                  this.renderer.visorLensMode = var77;

                  this.console.say("visor lens -> " + switch (var77) {
                     case 1 -> "CURRENT (electrical)";
                     case 2 -> "STRUCTURAL STRESS";
                     default -> "NORMAL";
                  });
                  break;
               case "tone":
                  Renderer var247 = this.renderer;
                  String var76 = var2.length >= 2 ? var2[1].toLowerCase() : "";

                  var247.toneMode = switch (var76) {
                     case "aces" -> 1;
                     case "neutral", "pbr" -> 0;
                     case "agx", "filmic", "" -> 2;
                     default -> this.renderer.toneMode;
                  };

                  this.console.say("tonemapper -> " + switch (this.renderer.toneMode) {
                     case 1 -> "ACES (filmic reference)";
                     case 2 -> "AGX FILMIC (Phase 7 default)";
                     default -> "PBR NEUTRAL (hue-preserving)";
                  });
                  break;
               case "power":
                  this.console.say(this.world.electrical.telemetry());
                  this.console
                     .say(
                        "grid cells: "
                           + this.world.electrical.knownCells.size()
                           + "  machines: "
                           + this.world.electrical.machineState.size()
                           + "  wattsPerHead="
                           + this.world.electrical.wattsPerHead
                           + "  lossPerHop="
                           + this.world.electrical.lossPerHop
                     );
                  break;
               case "breaker":
                  if (var2.length >= 2 && var2[1].equalsIgnoreCase("reset")) {
                     boolean var75 = this.world.electrical.breakerTripped;
                     this.world.electrical.resetBreaker();
                     if (var75) {
                        this.console.say("GRID BREAKER RESET - re-solving network");
                        this.state.audio.play(this.world, "breaker_reset", this.player.x, this.player.y, this.player.z);
                     } else {
                        this.console.say("breaker not tripped");
                     }
                  } else {
                     this.console
                        .say(
                           this.world.electrical.breakerTripped
                              ? "BREAKER TRIPPED (load shed)  |  streak " + this.world.electrical.brownoutStreak + "/40  |  /breaker reset"
                              : "breaker nominal  |  brownout streak " + this.world.electrical.brownoutStreak + "/40  (trips at ratio < 0.6)"
                        );
                  }
                  break;
               case "machine":
                  double var74 = this.player.x;
                  double var136 = this.player.y + this.player.eyeH();
                  double var177 = this.player.z;
                  double var191 = Math.cos((double)this.player.pitch);
                  double var206 = Math.sin((double)this.player.yaw) * var191;
                  double var223 = -Math.sin((double)this.player.pitch);
                  double var232 = -Math.cos((double)this.player.yaw) * var191;
                  int var236 = (int)Math.floor(var74);
                  int var237 = (int)Math.floor(var136);
                  int var238 = (int)Math.floor(var177);
                  int var239 = 0;

                  for (double var240 = 0.5; var240 <= 6.0; var240 += 0.25) {
                     int var243 = (int)Math.floor(var74 + var206 * var240);
                     int var241;
                     int var242;
                     int var244 = this.world
                        .getBlock(var243, var242 = (int)Math.floor(var136 + var223 * var240), var241 = (int)Math.floor(var177 + var232 * var240));
                     if (var244 > 0) {
                        var236 = var243;
                        var237 = var242;
                        var238 = var241;
                        var239 = var244;
                        break;
                     }
                  }

                  if (!this.world.electrical.isGridBlock(var239)) {
                     this.console.say("no machine in reach");
                  } else {
                     this.console
                        .say(
                           "["
                              + var236
                              + ","
                              + var237
                              + ","
                              + var238
                              + "] "
                              + Blocks.name(var239)
                              + "  load="
                              + this.world.electrical.powerAt(var236, var237, var238)
                              + "  "
                              + this.world.electrical.status(var236, var237, var238)
                        );
                     this.console.say("grid: " + this.world.electrical.telemetry());
                  }
                  break;
               case "stress":
                  double var73 = this.player.x;
                  double var135 = this.player.y + this.player.eyeH();
                  double var176 = this.player.z;
                  double var190 = Math.cos((double)this.player.pitch);
                  double var205 = Math.sin((double)this.player.yaw) * var190;
                  double var222 = -Math.sin((double)this.player.pitch);
                  double var231 = -Math.cos((double)this.player.yaw) * var190;
                  int var235 = (int)Math.floor(var73);
                  int var21 = (int)Math.floor(var135);
                  int var22 = (int)Math.floor(var176);
                  int var23 = 0;

                  for (double var24 = 0.5; var24 <= 6.0; var24 += 0.25) {
                     int var28 = (int)Math.floor(var73 + var205 * var24);
                     int var26;
                     int var27;
                     int var29 = this.world.getBlock(var28, var27 = (int)Math.floor(var135 + var222 * var24), var26 = (int)Math.floor(var176 + var231 * var24));
                     if (var29 > 0) {
                        var235 = var28;
                        var21 = var27;
                        var22 = var26;
                        var23 = var29;
                        break;
                     }
                  }

                  if (var23 <= 0) {
                     this.console.say("no block in reach");
                  } else {
                     this.console.say("[" + var235 + "," + var21 + "," + var22 + "] " + this.world.structural.describe(var235, var21, var22));
                     if (Blocks.liquid(var23)) {
                        this.console
                           .say(
                              "fluid: head pressure = "
                                 + this.world.getHeadPressure(var235, var21, var22)
                                 + "  flow lvl = "
                                 + this.world.getFlowAt(var235, var21, var22)
                           );
                     }

                     this.console
                        .say(
                           "solver: revalidations="
                              + this.world.structural.revalidationCount()
                              + "  pendingCollapses="
                              + this.world.structural.pendingCollapses()
                        );
                  }
                  break;
               case "ruin":
                  RuinGenerator var72 = this.world.gen.ruins;
                  if (var72 == null) {
                     this.console.say("ruin engine not wired");
                  } else if (var2.length < 2) {
                     this.console.say("ruins: " + var72.all().size() + " templates");

                     for (RuinGenerator.Template var133 : var72.all()) {
                        this.console.say("  " + var133.id + " - " + var133.name + " (" + var133.tier + ", chance " + var133.chance + ")");
                     }
                  } else {
                     int var106 = (int)Math.floor(this.player.x);
                     int var134 = (int)Math.floor(this.player.y);
                     int var161 = (int)Math.floor(this.player.z);
                     this.console.say(var72.spawnAt(var2[1].toLowerCase(), var106 + 6, Math.max(64, var134 + 1), var161 + 6));
                  }
                  break;
               case "stamp":
                  StructureLoader var71 = this.world.gen.landmarks;
                  if (var71 == null) {
                     this.console.say("structure loader not wired");
                  } else if (var2.length >= 2 && !var2[1].equalsIgnoreCase("list")) {
                     int var104 = (int)Math.floor(this.player.x);
                     int var132 = (int)Math.floor(this.player.y);
                     int var160 = (int)Math.floor(this.player.z);
                     this.console.say(var71.spawnAt(var2[1].toLowerCase(), var104 + 8, Math.max(64, var132 + 1), var160 + 8));
                  } else {
                     this.console.say("landmarks: " + var71.all().size() + " loaded");

                     for (StructureLoader.Landmark var131 : var71.all()) {
                        this.console
                           .say(
                              "  "
                                 + var131.key
                                 + " - "
                                 + var131.w
                                 + "x"
                                 + var131.h
                                 + "x"
                                 + var131.d
                                 + " ("
                                 + var131.count
                                 + " cells"
                                 + (var131.procedural ? ", procedural" : "")
                                 + ")"
                           );
                     }
                  }
                  break;
               case "spatial":
                  // ROUND 9 s7 SPATIAL DIAGNOSTICS: why is this object where
                  // it is? Prints the asset's JSON -> parsed -> occupied ->
                  // anchor chain (the same report SpatialProbe emits) straight
                  // into the console, from the ACTUAL parsed data.
                  if (var2.length < 2) {
                     this.console.say("/spatial <structure-or-boxmodel-key> - JSON/parsed/occupied/anchor chain");
                  } else {
                     String var9sp = var2[1].toLowerCase();
                     String var10sp = null;
                     StructureLoader var11sp = this.world.gen.landmarks;
                     if (var11sp != null) {
                        StructureLoader.Landmark var12sp = var11sp.get(var9sp);
                        if (var12sp != null) {
                           var10sp = bf.debug.SpatialProbe.structureReport(var12sp);
                        }
                     }

                     if (var10sp == null && this.renderer != null && this.renderer.designBridge != null) {
                        var10sp = bf.debug.SpatialProbe.boxmodelReport(this.renderer.designBridge.modelAny(var9sp));
                     }

                     if (var10sp == null) {
                        this.console.say("no structure or boxmodel named '" + var9sp + "'");
                     } else {
                        for (String var13sp : var10sp.split("\n")) {
                           this.console.say(var13sp);
                        }
                     }
                  }
                  break;
               case "errors":
                  // R20.2 (2026.12.19-4): the ERROR LEDGER - SYSTEM and ASSET
                  // errors are reported SEPARATELY so a load log can never
                  // hide a broken engine behind art problems (or vice versa).
                  this.console.say("[errors] " + bf.debug.ErrorLedger.summary());
                  for (bf.debug.ErrorLedger.Entry r20e : bf.debug.ErrorLedger.system()) {
                     this.console.say("SYSTEM/" + r20e.channel + " " + r20e.key + ": " + r20e.reason);
                  }
                  for (bf.debug.ErrorLedger.Entry r20e : bf.debug.ErrorLedger.asset()) {
                     this.console.say("ASSET  /" + r20e.channel + " " + r20e.key + ": " + r20e.reason);
                  }
                  this.console.say("vfx: " + bf.gfx.NatureFx.telemetryLine());
                  this.console.say("sfx: " + bf.audio.SfxV2.telemetryLine());
                  break;
               case "nature":
                  // R20.2: the NATURE SHOWCASE entry point (2026.12.19-2
                  // titans + converted props + FX telemetry). No args = build
                  // + enter; "mode N" switches the display mode.
                  if (var2.length >= 2 && var2[1].equalsIgnoreCase("mode") && var2.length >= 3) {
                     int r20mode;
                     try {
                        r20mode = Integer.parseInt(var2[2]);
                     } catch (NumberFormatException r20ex) {
                        r20mode = -1;
                     }
                     String r20modeMsg = bf.debug.NatureShowcase.setMode(r20mode);
                     this.console.say(r20modeMsg);
                  } else {
                     String r20sc = bf.debug.NatureShowcase.enter(this.world, this.player);
                     this.console.say(r20sc);
                     if (this.renderer != null) {
                        this.renderer.cullEnabled = true;
                     }
                  }
                  break;
               case "locate":
                  StructureLoader var130 = this.world.gen.landmarks;
                  if (var130 == null) {
                     this.console.say("structure loader not wired");
                  } else if (var2.length < 2) {
                     this.console.say("/locate <blast_hall_04|habitat_theta_7|hydro_substation>");
                  } else {
                     String var159 = var2[1].toLowerCase();
                     int var175 = (int)Math.floor(this.player.x);
                     int var182 = (int)Math.floor(this.player.z);
                     int var189 = Math.floorDiv(var175, 176);
                     int var196 = Math.floorDiv(var182, 176);
                     int var204 = Integer.MIN_VALUE;
                     int var213 = 0;
                     int var221 = 0;

                     for (int var101 = -2; var101 <= 2 && var204 == Integer.MIN_VALUE; var101++) {
                        for (int var69 = -2; var69 <= 2 && var204 == Integer.MIN_VALUE; var69++) {
                           int[] var229 = var130.locateNear(var159, var189 + var101, var196 + var69);
                           if (var229 != null) {
                              var204 = var229[0];
                              var213 = var229[1];
                              var221 = var229[2];
                           }
                        }
                     }

                     if (var204 == Integer.MIN_VALUE) {
                        this.console.say(var159 + " not found within ~5 regions");
                     } else {
                        int var102 = var204 - var175;
                        int var70 = var221 - var182;
                        double var230 = Math.sqrt((double)(var102 * var102 + var70 * var70));
                        String var234 = Math.abs(var102) < 8 && Math.abs(var70) < 8
                           ? "HERE"
                           : (Math.abs(var102) > Math.abs(var70) ? (var102 > 0 ? "EAST" : "WEST") : (var70 > 0 ? "SOUTH" : "NORTH"));
                        this.console
                           .say(
                              var159
                                 + " at "
                                 + var204
                                 + ","
                                 + var213
                                 + ","
                                 + var221
                                 + " - "
                                 + Math.round(var230)
                                 + "m "
                                 + var234
                                 + " (follow the compass marker)"
                           );
                     }
                  }
                  break;
               case "perf":
                  if (var2.length >= 2 && var2[1].equalsIgnoreCase("dump")) {
                     PerfLogger var68 = InputController.perfDump;
                     if (var68 != null) {
                        this.console.say(var68.dump());
                     } else {
                        this.console.say("perf logger is not running");
                     }
                  } else {
                     this.state.debug = var2.length < 2 || var2[1].equalsIgnoreCase("on");
                     this.console.say("perf overlay (F3) " + (this.state.debug ? "ON" : "OFF") + " - FPS/TPS/RAM/GPU/VRAM + pass breakdown (see /perf dump)");
                  }
                  break;
               case "preset":
                  Settings var67 = Settings.get();
                  if (var2.length < 2) {
                     this.console.say("preset: " + var67.presetName + "  (/preset low|medium|high|ultra)");
                  } else {
                     var67.applyPreset(var2[1].toLowerCase());
                     this.console
                        .say(
                           "graphics preset -> "
                              + var67.presetName.toUpperCase()
                              + " (rtgi "
                              + var67.bool("rtgi")
                              + ", pom "
                              + var67.bool("pom")
                              + ", ssr "
                              + var67.bool("ssr")
                              + ", shadows "
                              + var67.bool("shadows")
                              + ", scale "
                              + var67.scalePct()
                              + "%)"
                        );
                  }
                  break;
               case "pom":
                  this.renderer.pom = var2.length < 2 || var2[1].equalsIgnoreCase("on");
                  Settings.get().set("pom", this.renderer.pom);
                  this.console.say("POM parallax " + (this.renderer.pom ? "ON" : "OFF"));
                  break;
               case "gpu":
                  if (this.renderer == null) {
                     this.console.say("GPU: no GL context on this run (headless)");
                  } else {
                     this.console.say("GPU VENDOR   " + this.renderer.glVendor);
                     this.console.say("GPU RENDERER " + this.renderer.gpuName);
                     this.console.say("GL VERSION   " + this.renderer.glVersion);
                     this.console
                        .say("VRAM         " + (this.renderer.vramTotalMb > 0 ? this.renderer.vramUsedMb + "/" + this.renderer.vramTotalMb + " MB" : "N/A"));
                     this.console
                        .say(
                           "PREF (next launch) "
                              + GpuPrefs.label(GpuPrefs.load())
                              + "  - Settings > Graphics > PREFERRED GPU, or /gpu <default|power|performance>"
                        );
                     if (GpuPrefs.looksIntegrated(this.renderer.gpuName)) {
                        this.console.say("[!] INTEGRATED ADAPTER ACTIVE - " + GpuPrefs.bannerText(this.renderer.gpuName));
                     }

                     this.console.say(ShaderCache.telemetry());
                     if (var2.length >= 2 && var2[1].equalsIgnoreCase("verify")) {
                        this.console.say("== GPU VERIFY ==");
                        String var171 = GpuPrefs.currentJavaExe();
                        this.console.say("JVM EXE     " + (var171 == null ? "unknown" : var171));
                        boolean var172 = GpuPrefs.looksDiscrete(this.renderer.gpuName);
                        boolean var173 = GpuPrefs.looksIntegrated(this.renderer.gpuName);
                        this.console.say(
                           "ACTIVE ADAPTER " + this.renderer.gpuName + (var172 ? "  [DISCRETE - CORRECT]" : (var173 ? "  [INTEGRATED - WRONG GPU]" : "  [SOFTWARE/UNKNOWN]"))
                        );
                        this.console.say("SAVED PREF    " + GpuPrefs.label(GpuPrefs.load()));
                        if (GpuPrefs.isWindows()) {
                           String var174 = GpuPrefs.queryRegistry(var171);
                           this.console.say("REGISTRY      " + (var174 == null ? "no GpuPreference value set for this exe" : var174));
                           if (var173) {
                              this.console.say(
                                 "ACTION        run PLAY_WINDOWS.bat (it sets GpuPreference=2 for the full java.exe path), or Settings > GRAPHICS > PREFERRED GPU = HIGH PERFORMANCE + SAVE, then RESTART the game"
                              );
                           } else if (var172) {
                              this.console.say("RESULT        PASS - the discrete adapter is rendering this session");
                           }
                        } else {
                           this.console.say("REGISTRY      Windows-only feature - on this OS the driver picks the adapter");
                        }

                        return;
                     }

                     if (var2.length >= 2 && !var2[1].equalsIgnoreCase("info")) {
                        String var66 = var2[1].toLowerCase();
                        switch (var66) {
                           case "default":
                           case "0":
                              this.host.setGpuPref(GpuPrefs.Pref.SYSTEM_DEFAULT);
                              return;
                           case "power":
                           case "powersaving":
                           case "1":
                              this.host.setGpuPref(GpuPrefs.Pref.POWER_SAVING);
                              return;
                           case "performance":
                           case "high":
                           case "2":
                              this.host.setGpuPref(GpuPrefs.Pref.HIGH_PERFORMANCE);
                              return;
                           default:
                              this.console.say("/gpu <default|power|performance>");
                        }
                     }
                  }
                  break;
               case "vsync":
                  boolean var65 = var2.length < 2 || var2[1].equalsIgnoreCase("on") || var2[1].equalsIgnoreCase("1");
                  if (var2.length >= 2 && !var65 && !var2[1].equalsIgnoreCase("off") && !var2[1].equalsIgnoreCase("0")) {
                     this.console.say("/vsync on|off");
                  } else {
                     Settings.get().set("vsync", var65);
                     this.host.setVsync(var65);
                     this.console
                        .say(
                           "vsync "
                              + (var65 ? "ON (glfwSwapInterval 1)" : "OFF (glfwSwapInterval 0 - unlocked render rate)")
                              + " - persisted, 20 TPS sim unchanged"
                        );
                  }
                  break;
               case "template":
                  this.console.say(TemplateManager.get().command(var2, this.world, this.player, this.state));
                  break;
               case "lantern":
                  if (var2.length < 2) {
                     this.console.say("lantern is " + (this.player.lanternOn ? "ON" : "OFF") + "  (/lantern on|off, or the L key)");
                  } else {
                     this.player.lanternOn = var2[1].equalsIgnoreCase("on") || var2[1].equalsIgnoreCase("1");
                     this.console.say(this.player.lanternOn ? "Lantern lit" : "Lantern shuttered");
                  }
                  break;
               case "keybind":
                  if (var2.length < 2 || var2[1].equalsIgnoreCase("list")) {
                     this.console.say("keybinds (canon: LEFT CTRL = sprint, LEFT SHIFT = crouch/descend, SPACE = jump/ascend):");

                     for (Entry var99 : Keybinds.all().entrySet()) {
                        if ("scheme".equals(var99.getKey())) {
                           continue;
                        }

                        this.console
                           .say("  " + (String)var99.getKey() + " -> GLFW#" + var99.getValue() + " (" + Keybinds.nameOf((Integer)var99.getValue()) + ")");
                     }

                     this.console.say("/keybind <action> <KEY_NAME> to remap (e.g. /keybind sprint R)");
                  } else if (var2.length < 3) {
                     this.console.say("/keybind <action> <KEY_NAME>  (actions: jump sneak sprint sprintAlt dodge lantern)");
                  } else if (Keybinds.remap(var2[1].toLowerCase(), var2[2].toUpperCase())) {
                     this.console.say("keybind '" + var2[1] + "' -> GLFW#" + Keybinds.key(var2[1].toLowerCase()) + " (saved to keybinds.json)");
                  } else {
                     this.console.say("unknown action or key name");
                  }
                  break;
               case "difficulty":
                  if (var2.length < 2) {
                     this.console
                        .say(
                           "difficulty: "
                              + GameState.DIFFICULTY_NAMES[GameState.difficulty]
                              + "  (boss locator "
                              + (GameState.difficulty < 2 ? "ENABLED" : "DISABLED")
                              + ")"
                        );
                     this.console.say("/difficulty calm|standard|harsh");
                  } else {
                     String var98 = var2[1].toLowerCase();

                     GameState.difficulty = switch (var98) {
                        case "calm", "0", "peaceful", "easy" -> 0;
                        case "harsh", "2", "hard" -> 2;
                        default -> 1;
                     };
                     this.console
                        .say(
                           "difficulty set to "
                              + GameState.DIFFICULTY_NAMES[GameState.difficulty]
                              + "  (boss locator "
                              + (GameState.difficulty < 2 ? "ENABLED" : "DISABLED")
                              + ")"
                        );
                  }
                  break;
               case "sounddebug":
                  for (String var97 : this.state.audio.debugLines(this.world)) {
                     this.console.say(var97);
                  }
                  break;
               case "creative":
                  this.console.say("STRATA CREATIVE CATALOG  (mode: " + this.player.mode + ")");
                  this.console.say("blocks: " + bf.game.Blocks.COUNT + " registered");
                  this.console
                     .say(
                        "structures: /stamp "
                           + (
                              this.world.gen.landmarks == null
                                 ? "n/a"
                                 : String.join(" ", this.world.gen.landmarks.all().stream().map(var0 -> var0.key).toList())
                           )
                     );
                  this.console.say("mobs: husk grazer cinder stalker husk_king valkor gloom_stalker iron_colossus feral_automaton critter");
                  this.console.say("boss: /boss summons the Husk King; colossus rises at blast-hall arenas");
                  this.console.say("lighting toggles: /rt /gi /csm /taa /gtao /adapt /ssr /bloom /tone");
                  this.console.say("time presets: /time 0.05 dawn  0.30 noon  0.55 dusk  0.75 midnight");
                  this.console.say("give anything: /give <itemKey> <count>  (e.g. /give potion_enhanced 3)");
                  break;
               case "fx":
                  if (var2.length < 2) {
                     this.console.say("/fx <damage|stun|blind|gloom> <0..1>");
                  } else {
                     float var62 = var2.length >= 3 ? Math.clamp(Float.parseFloat(var2[2]), 0.0F, 1.0F) : 1.0F;
                     String var96 = var2[1].toLowerCase();
                     switch (var96) {
                        case "damage":
                           this.state.fx.damage = var62;
                           this.state
                              .fx
                              .onDamaged(
                                 this.player.x + (double)((float)Math.sin((double)this.player.yaw + Math.PI) * 2.0F),
                                 this.player.z,
                                 this.player.x,
                                 this.player.z
                              );
                           this.state.fx.damage = var62;
                           this.console.say("damage fx -> " + var62);
                           return;
                        case "stun":
                           this.state.fx.applyStun(var62);
                           this.console.say("stun fx -> " + var62);
                           return;
                        case "blind":
                           this.state.fx.applyBlind(var62);
                           this.console.say("blind fx -> " + var62);
                           return;
                        case "gloom":
                           this.state.fx.gloom = Math.clamp(var62, 0.0F, 1.0F);
                           this.console.say("gloom density -> " + var62);
                           return;
                        default:
                           this.console.say("unknown fx channel: " + var2[1]);
                     }
                  }
                  break;
               case "craft":
                  if (var2.length < 2) {
                     this.console.say("/craft <recipe_key>");
                  } else {
                     String var61 = var2[1].toLowerCase();

                     for (Crafting.Recipe var127 : Crafting.all()) {
                        if (var127.outKey.equals(var61)) {
                           boolean var158 = Crafting.craft(this.state.inventory, var127);
                           this.console.say(var158 ? "crafted " + var61 : "missing ingredients (or inventory full)");
                           return;
                        }
                     }

                     this.console.say("unknown recipe: " + var61);
                  }
                  break;
               case "tools":
                  for (Tools.Def var94 : Tools.all()) {
                     this.console.say(var94.key + " - " + var94.name + " (speed x" + (int)var94.speed + ", atk +" + var94.attack + ")");
                  }
                  break;
               case "canvas":
                  byte var93 = 24;
                  int var126 = (int)Math.floor(this.player.x);
                  int var157 = (int)Math.floor(this.player.y);
                  int var174 = (int)Math.floor(this.player.z);
                  String var59 = var2.length >= 2 ? var2[1].toLowerCase() : "";
                  if (var59.equals("palette")) {
                     int var185 = 1;
                     if (var2.length >= 3) {
                        try {
                           var185 = Integer.parseInt(var2[2].replace("s", "").replace("S", ""));
                        } catch (NumberFormatException var31) {
                           var185 = -1;
                        }
                     }

                     if (var185 >= 1 && var185 <= 5) {
                        short var193 = switch (var185) {
                           case 1 -> 233;
                           case 2 -> 236;
                           case 3 -> 209;
                           case 4 -> 210;
                           default -> 213;
                        };
                        int var201 = 0;
                        int var210 = (int)Math.floor(this.player.y - 0.5);

                        for (int var216 = var126 - var93; var216 <= var126 + var93; var216++) {
                           for (int var226 = var174 - var93; var226 <= var174 + var93; var226++) {
                              if (this.world.getBlock(var216, var210, var226) != 0 || this.world.getBlock(var216, var210 - 1, var226) != 0) {
                                 this.world.setBlock(var216, var210, var226, var193, false);
                                 var201++;
                              }
                           }
                        }

                        this.console.say("canvas palette -> S" + var185 + " (" + var201 + " deck cells repainted at y=" + var210 + ")");
                     } else {
                        this.console.say("/canvas palette <1|2|3|4|5>  (S1 moss, S2 basalt, S3 seabed, S4 ceramic, S5 rift)");
                     }
                  } else if (var59.equals("export")) {
                     String var194 = var2.length >= 3 ? var2[2].replaceAll("[^a-z0-9_-]", "") : "canvas_patch";
                     int[][] var202 = new int[(2 * var93 + 1) * (2 * var93 + 1)][3];
                     int var211 = 0;

                     for (int var217 = var126 - var93; var217 <= var126 + var93; var217++) {
                        for (int var186 = var174 - var93; var186 <= var174 + var93; var186++) {
                           int var227 = this.world.getBlock(var217, var157, var186);
                           if (var227 > 0) {
                              var202[var211++] = new int[]{var217 - var126 + var93, 0, var186 - var174 + var93, var227};
                           }
                        }
                     }

                     try {
                        StringBuilder var218 = new StringBuilder(
                           "{\"format\":\"strata.canvas.v1\",\"origin\":[" + var126 + "," + var157 + "," + var174 + "],\"half\":" + var93 + ",\"cells\":["
                        );

                        for (int var187 = 0; var187 < var211; var187++) {
                           if (var187 > 0) {
                              var218.append(',');
                           }

                           var218.append('[')
                              .append(var202[var187][0])
                              .append(',')
                              .append(var202[var187][1])
                              .append(',')
                              .append(var202[var187][2])
                              .append(',')
                              .append(var202[var187][3])
                              .append(']');
                        }

                        var218.append("]}");
                        Path var228 = Path.of("templates", var194 + ".json");
                        Files.createDirectories(var228.getParent());
                        Files.writeString(var228, var218.toString());
                        this.console
                           .say("canvas export -> templates/" + var194 + ".json (" + var211 + " cells, origin " + var126 + "," + var157 + "," + var174 + ")");
                     } catch (Exception var38) {
                        this.console.say("export failed: " + var38);
                     }
                  } else {
                     int var188 = 0;
                     int var195 = (int)Math.floor(this.player.y - 0.5);

                     for (int var203 = var126 - var93; var203 <= var126 + var93; var203++) {
                        for (int var212 = var174 - var93; var212 <= var174 + var93; var212++) {
                           for (int var219 = var195 + 1; var219 <= Math.min(254, var195 + 10); var219++) {
                              if (this.world.getBlock(var203, var219, var212) != 0) {
                                 this.world.setBlock(var203, var219, var212, 0, false);
                                 var188++;
                              }
                           }

                           this.world.setBlock(var203, var195, var212, 233, false);

                           for (int var220 = var195 - 1; var220 >= 2 && this.world.getBlock(var203, var220, var212) == 0; var220--) {
                              this.world.setBlock(var203, var220, var212, 233, false);
                           }
                        }
                     }

                     if (!this.player.isCreative()) {
                        this.player.setMode(Player.Mode.CREATIVE);
                        GameSettings.setAndApply("gamemode", true);
                     }

                     this.console
                        .say("canvas -> 49x49 m deck at y=" + var195 + " (" + var188 + " cells cleared) - /canvas palette <1-5>, /canvas export <name>");
                  }
                  break;
               case "weather":
                  if (var2.length < 2) {
                     this.console.say(this.weatherStatus());
                  } else {
                     String varWxSub = var2[1].toLowerCase();
                     switch (varWxSub) {
                        case "clear":
                        case "rain":
                        case "storm": {
                           int varWxId = varWxSub.equals("clear") ? 0 : (varWxSub.equals("rain") ? 1 : 2);
                           int varWxTicks = 12000;
                           boolean varWxForever = false;
                           if (var2.length >= 3) {
                              if (var2[2].equalsIgnoreCase("forever") || var2[2].equalsIgnoreCase("hold")) {
                                 varWxForever = true;
                              } else {
                                 try {
                                    varWxTicks = (int)Math.round(Math.clamp(Double.parseDouble(var2[2]) * 1200.0, 1.0, 14400.0));
                                 } catch (NumberFormatException var31) {
                                    this.console.say("/weather clear|rain|storm [minutes|forever]");
                                    return;
                                 }
                              }
                           }

                           this.world.weather.apply(varWxId, varWxForever ? -1 : varWxTicks, !varWxForever);
                           this.console
                              .say(
                                 "weather -> "
                                    + varWxSub.toUpperCase()
                                    + (varWxForever
                                       ? " (held until you change it)"
                                       : String.format(" (%.1f min, then the auto cycle resumes)", (double)varWxTicks / 1200.0))
                              );
                           break;
                        }
                        case "cycle":
                           if (var2.length >= 3 && var2[2].equalsIgnoreCase("off")) {
                              this.world.weather.autoCycle = false;
                              this.console.say("weather auto-cycle OFF (current weather holds)");
                           } else {
                              this.world.weather.autoCycle = true;
                              this.console.say("weather auto-cycle ON (clear 12-30 min, rain 4-10 min, storm 2-6 min)");
                           }
                           break;
                        case "next":
                           this.world.weather.skip();
                           this.console.say("weather -> " + this.world.weather.name().toUpperCase() + " (forced roll)");
                           break;
                        case "status":
                           this.console.say(this.weatherStatus());
                           break;
                        default:
                           this.console.say("/weather clear|rain|storm [minutes|forever]   /weather cycle on|off   /weather next   /weather status");
                     }
                  }
                  break;
               case "time": {
                  String varTsSub = var2.length >= 2 ? var2[1].toLowerCase() : "";
                  if (varTsSub.equals("freeze") || varTsSub.equals("pause")) {
                     this.world.timeFrozen = true;
                     this.console
                        .say("day cycle FROZEN at tick " + (int)Math.round(this.world.dayTime * 24000.0) + " (/time unfreeze to resume - the simulation itself keeps running)");
                  } else if (varTsSub.equals("unfreeze") || varTsSub.equals("resume")) {
                     this.world.timeFrozen = false;
                     this.console.say("day cycle resumed");
                  } else if (varTsSub.equals("speed") || varTsSub.equals("timescale")) {
                     if (var2.length < 3) {
                        this.console.say(String.format("time scale = %.2fx (1.00 = vanilla 20-minute day)", this.world.timeScale));
                     } else {
                        try {
                           this.world.timeScale = (float)Math.clamp(Double.parseDouble(var2[2]), 0.05, 50.0);
                           this.console
                              .say(
                                 String.format(
                                    "time scale -> %.2fx (a full day-cycle now takes %.1f minutes)", this.world.timeScale, 20.0 / (double)this.world.timeScale
                                 )
                              );
                        } catch (NumberFormatException var30) {
                           this.console.say("/time speed <0.05..50>   (1 = vanilla speed)");
                        }
                     }
                  } else if (varTsSub.equals("status")) {
                     this.console
                        .say(
                           String.format(
                              "dayTime = %.3f (tick %d)  %s  scale %.2fx",
                              this.world.dayTime,
                              (int)Math.round(this.world.dayTime * 24000.0),
                              this.world.timeFrozen ? "FROZEN" : "running",
                              this.world.timeScale
                           )
                        );
                  } else if (var2.length < 2) {
                     this.console.say(String.format("dayTime = %.3f (tick %d)", this.world.dayTime, (int)Math.round(this.world.dayTime * 24000.0)));
                  } else {
                     Function<String, Double> var156 = var0 -> {
                        String var1x = var0.toLowerCase();
                        switch (var1x) {
                           case "day":
                           case "dawn":
                              return 0.0;
                           case "noon":
                              return 0.25;
                           case "dusk":
                              return 0.5;
                           case "night":
                              return 0.68;
                           case "midnight":
                              return 0.78;
                           default:
                              try {
                                 double var4x = Double.parseDouble(var0);
                                 if (var4x >= 0.0 && var4x <= 24000.0) {
                                    return var4x / 24000.0;
                                 }
                              } catch (NumberFormatException var3x) {
                              }

                              return null;
                        }
                     };
                     String var173 = var2[1];
                     boolean var125 = var2.length >= 2 && var2[1].equalsIgnoreCase("add");
                     if (var125 && var2.length >= 3) {
                        var173 = var2[2];
                     } else if (var2.length >= 3 && var2[1].equalsIgnoreCase("set")) {
                        var173 = var2[2];
                     } else if (var2.length >= 3) {
                        var173 = var2[2];
                     }

                     Double var58d = var156.apply(var173);
                     double var58 = var58d == null ? Double.NaN : var58d;
                     if (Double.isNaN(var58)) {
                        this.console.say("/time set <day|noon|dusk|night|midnight|0..24000>   /time add <ticks>");
                     } else {
                        this.world.dayTime = var125 ? (this.world.dayTime + var58) % 1.0 : var58;
                        int var200 = (int)Math.floor(this.player.x);
                        int var209 = (int)Math.floor(this.player.z);

                        for (byte var215 = -8; var215 <= 8; var215 += 4) {
                           for (byte var225 = -8; var225 <= 8; var225 += 4) {
                              this.world.enqueueRelight(var200 + var215, (int)Math.ceil(this.player.y) + 12, var209 + var225);
                           }
                        }

                        this.console.say(String.format("time -> %.3f (tick %d)", this.world.dayTime, (int)Math.round(this.world.dayTime * 24000.0)));
                     }
                  }
                  break;
               }
               case "seed":
                  if (var2.length < 2) {
                     this.console.say("seed = " + this.world.seed);
                  } else {
                     this.host.regenerate(Long.parseLong(var2[1]));
                  }
                  break;
               case "tp":
                  if (var2.length >= 3 && var2[1].equalsIgnoreCase("stratum")) {
                     int var124;
                     try {
                        var124 = Integer.parseInt(var2[2]);
                     } catch (NumberFormatException var30) {
                        var124 = -1;
                     }

                     if (var124 >= 1 && var124 <= 5) {
                        int var57;
                        int var92;
                        if (var124 == 3) {
                           double var153 = Math.toRadians(60.0);
                           short var181 = 1800;
                           var92 = (int)Math.round((double)var181 * Math.cos(var153));
                           var57 = (int)Math.round((double)var181 * Math.sin(var153));
                        } else {
                           short var154 = switch (var124) {
                              case 1 -> 450;
                              case 2 -> 1500;
                              default -> 3600;
                              case 4 -> 2650;
                           };
                           double var171 = Math.toRadians(140.0);
                           var92 = (int)Math.round((double)var154 * Math.cos(var171));
                           var57 = (int)Math.round((double)var154 * Math.sin(var171));
                        }

                        this.manager.ensureAreaLIT(var92 + 4, var57 + 4);
                        double[] var155 = this.safeArrivalDeck(var92, var57, 90);
                        this.player.setPosition(var155[0], var155[1], var155[2]);
                        this.player.vz = 0.0;
                        this.player.vy = 0.0;
                        this.player.vx = 0.0;
                        int var172 = this.world.gen.getStratumAt(var92, var57);
                        this.console
                           .say(
                              "tp -> STRATUM "
                                 + var124
                                 + " (sample "
                                 + var92
                                 + ","
                                 + (int)var155[1]
                                 + ","
                                 + var57
                                 + ", region reads S"
                                 + var172
                                 + (var172 == var124 ? "" : " - RING MISMATCH, reporting")
                                 + ", arrival deck safe)"
                           );
                     } else {
                        this.console.say("/tp stratum <1|2|3|4|5>");
                     }
                  } else if (var2.length >= 3 && var2[1].equalsIgnoreCase("region")) {
                     RegionSectorState var56 = RegionSectorState.load();
                     String var91 = var2[2].toLowerCase().replace(' ', '_');
                     RegionSectorState.Sector var123 = null;

                     for (RegionSectorState.Sector var169 : var56.all()) {
                        if (var169.id.toLowerCase().equals(var91) || var169.name.toLowerCase().replace(' ', '_').equals(var91)) {
                           var123 = var169;
                           break;
                        }
                     }

                     if (var123 == null) {
                        this.console.say("unknown region '" + var2[2] + "' - /regions lists every sector id");
                     } else {
                        StrataLayout var152 = this.world.gen.strata;
                        StrataLayout.Stratum var170 = var152.stratum(var123.stratum);
                        int var180 = var170 != null ? (var170.rInner + var170.rOuter) / 2 : var123.stratum * 900;
                        double var184 = Math.toRadians((var123.thetaMin + var123.thetaMax) / 2.0);
                        int var199 = (int)Math.round((double)var180 * Math.cos(var184));
                        int var208 = (int)Math.round((double)var180 * Math.sin(var184));
                        this.manager.ensureAreaLIT(var199 + 4, var208 + 4);
                        double[] var214 = this.safeArrivalDeck(var199, var208, var170 != null ? var170.yMin + 8 : 90);
                        this.player.setPosition(var214[0], var214[1], var214[2]);
                        this.player.vz = 0.0;
                        this.player.vy = 0.0;
                        this.player.vx = 0.0;
                        this.console
                           .say(
                              "tp -> REGION "
                                 + var123.id
                                 + " '"
                                 + var123.name
                                 + "' (stratum "
                                 + var123.stratum
                                 + ", "
                                 + var199
                                 + ","
                                 + (int)var214[1]
                                 + ","
                                 + var208
                                 + ", arrival deck safe)"
                           );
                     }
                  } else if (var2.length >= 3 && var2[1].equalsIgnoreCase("landmark")) {
                     StructureLoader var55 = this.world.gen.landmarks;
                     if (var55 == null) {
                        this.console.say("structure loader not wired");
                     } else {
                        String var90 = var2[2].toLowerCase();
                        int var122 = (int)Math.floor(this.player.x);
                        int var150 = (int)Math.floor(this.player.z);
                        int var168 = Math.floorDiv(var122, 176);
                        int var179 = Math.floorDiv(var150, 176);
                        int[] var183 = null;

                        for (int var13 = -2; var13 <= 2 && var183 == null; var13++) {
                           for (int var198 = -2; var198 <= 2 && var183 == null; var198++) {
                              int[] var15 = var55.locateNear(var90, var168 + var13, var179 + var198);
                              if (var15 != null) {
                                 var183 = var15;
                              }
                           }
                        }

                        if (var183 == null) {
                           this.console.say(var90 + " not found within ~5 regions");
                        } else {
                           long var192 = var55.stampCount();
                           this.manager.ensureAreaLIT(var183[0] + 4, var183[2] + 4);
                           boolean var207 = var55.stampCount() > var192;
                           StructureLoader.Landmark var16 = var55.get(var90);
                           int var224 = var183[0] + (var16 != null ? var16.w / 2 : 2);
                           int var18 = var183[2] + (var16 != null ? var16.d / 2 : 2);
                           double[] var233 = this.safeArrivalDeck(var224, var18, var183[1]);
                           this.player.setPosition(var233[0], var233[1], var233[2]);
                           this.player.vz = 0.0;
                           this.player.vy = 0.0;
                           this.player.vx = 0.0;
                           this.console
                              .say(
                                 "tp -> "
                                    + var90
                                    + " at "
                                    + var183[0]
                                    + ","
                                    + var183[1]
                                    + ","
                                    + var183[2]
                                    + " (arrival deck "
                                    + (int)var233[0]
                                    + ","
                                    + (int)var233[1]
                                    + ","
                                    + (int)var233[2]
                                    + (var207 ? ", structure stamped" : ", pre-stamped")
                                    + ")"
                              );
                        }
                     }
                  } else if (var2.length < 4) {
                     this.console.say("/tp <x> <y> <z>   /tp region <sector>   /tp stratum <1-5>   /tp landmark <id>   (/regions lists sectors)");
                  } else {
                     this.player.setPosition(Double.parseDouble(var2[1]), Double.parseDouble(var2[2]), Double.parseDouble(var2[3]));
                     this.console.say("tp -> " + var2[1] + " " + var2[2] + " " + var2[3]);
                  }
                  break;
               case "fly":
                  if (this.player.isSurvival()) {
                     this.console.say("Flight requires CREATIVE mode (M to switch)");
                  } else {
                     this.player.flying = var2.length < 2 || var2[1].equalsIgnoreCase("on");
                     this.player.vy = 0.0;
                     this.console.say("fly " + (this.player.flying ? "ON" : "OFF"));
                  }
                  break;
               case "gamemode":
               case "gm":
                  Player.Mode var54;
                  if (var2.length < 2) {
                     var54 = null;
                  } else {
                     String var89 = var2[1].toLowerCase();
                     switch (var89) {
                        case "survival":
                        case "s":
                        case "0":
                           var54 = Player.Mode.SURVIVAL;
                           break;
                        case "creative":
                        case "c":
                        case "1":
                           var54 = Player.Mode.CREATIVE;
                           break;
                        default:
                           var54 = null;
                     }
                  }

                  if (var54 == null) {
                     this.console.say("/gamemode survival|creative|s|c|0|1");
                  } else {
                     this.player.setMode(var54);
                     GameSettings.setAndApply("gamemode", var54 == Player.Mode.CREATIVE);
                     this.console.say("mode -> " + var54 + " [applied+saved]");
                     this.state.toast(var54 == Player.Mode.CREATIVE ? "CREATIVE MODE" : "SURVIVAL MODE");
                  }
                  break;
               case "give":
                  if (var2.length >= 3 && var2[1].equalsIgnoreCase("egg")) {
                     String var53 = var2[2].toLowerCase();
                     String var88 = var2.length >= 4 ? var2[3].toLowerCase() : "";
                     String var120 = null;
                     switch (var53) {
                        case "mob":
                           if (MobManager.resolveMobId(var88) != null) {
                              var120 = EggRegistry.eggKey(EggRegistry.Kind.MOB, var88);
                           }
                           break;
                        case "boss":
                           if (MobManager.resolveBossId(var88) != null) {
                              var120 = EggRegistry.eggKey(EggRegistry.Kind.BOSS, var88);
                           }
                           break;
                        case "structure":
                           if (this.structureExists(var88)) {
                              var120 = EggRegistry.eggKey(EggRegistry.Kind.STRUCTURE, var88);
                           }
                           break;
                        default:
                           this.console.say("/give egg <mob|boss|structure> <id>");
                     }

                     if (var120 != null) {
                        int var149 = ItemRegistry.get().resolve(var120);
                        if (var149 > 0) {
                           int var167 = this.state.inventory.add(var149, 1);
                           this.console
                              .say(
                                 "gave "
                                    + ItemRegistry.get().name(var149)
                                    + " - right-click a surface: "
                                    + (var53.equals("structure") ? "ghost preview, R rotates, RMB stamps, /undo" : "spawns facing you")
                              );
                        } else {
                           this.console.say("egg item not registered: " + var120);
                        }
                     } else {
                        this.console.say("unknown " + var53 + " id '" + var88 + "' (autocomplete lists every valid id)");
                     }
                  } else if (var2.length < 2) {
                     this.console.say("/give <block_key | tool_key | item_key>  or  /give egg <mob|boss|structure> <id>");
                  } else {
                     int var52 = var2.length >= 3 ? Math.max(1, Integer.parseInt(var2[2])) : 1;
                     int var87 = ItemRegistry.get().resolve(var2[1]);
                     if (var87 <= 0) {
                        this.console.say("unknown key: " + var2[1]);
                     } else {
                        int var119 = this.state.inventory.add(var87, var52);
                        this.console
                           .say(
                              "gave "
                                 + ItemRegistry.get().name(var87)
                                 + " x"
                                 + (var52 - var119)
                                 + (var119 > 0 ? " (" + var119 + " lost - inventory full)" : "")
                           );
                     }
                  }
                  break;
               case "clear":
                  this.console.clear();
                  break;
               case "rt":
                  this.renderer.rtx.shadows = var2.length < 2 || var2[1].equalsIgnoreCase("on");
                  this.console.say("CSM shadows " + (this.renderer.rtx.shadows ? "ON" : "OFF"));
                  break;
               case "glass":
                  // R36: the modal backdrop-blur toggle (the pause/inventory
                  // glass pass, Renderer.drawUiGlass) - persisted + applied
                  // live on the next modal frame.
                  boolean varGlassOn = var2.length < 2 || var2[1].equalsIgnoreCase("on");
                  if (var2.length >= 2 && !varGlassOn && !var2[1].equalsIgnoreCase("off")) {
                     this.console.say("/glass on|off");
                  } else {
                     Settings.get().set("uiGlassBlur", varGlassOn);
                     this.console
                        .say(
                           "UI glass blur "
                              + (varGlassOn
                                 ? "ON (frosted backdrop behind modals - the world stays visible)"
                                 : "OFF (translucent tinted veil only)")
                        );
                  }
                  break;
               case "csm":
                  this.renderer.rtx.shadows = var2.length < 2 || var2[1].equalsIgnoreCase("on");
                  // R39: honest session-only note (a persisted row needs the
                  // SettingsRegistry schema - spec'd for OpenCode; see report).
                  this.console.say("CSM shadows " + (this.renderer.rtx.shadows ? "ON (3 cascades)" : "OFF") + " (session only)");
                  break;
               case "taa":
                  this.renderer.rtx.taa = var2.length < 2 || var2[1].equalsIgnoreCase("on");
                  Settings.get().setBool("taa", this.renderer.rtx.taa);
                  this.console.say("TAA " + (this.renderer.rtx.taa ? "ON" : "OFF") + " (persisted)");
                  break;
               case "gtao":
                  this.renderer.rtx.gtao = var2.length < 2 || var2[1].equalsIgnoreCase("on");
                  Settings.get().setBool("gtao", this.renderer.rtx.gtao);
                  this.console.say("GTAO " + (this.renderer.rtx.gtao ? "ON" : "OFF") + " (persisted)");
                  break;
               case "adapt":
                  this.renderer.rtx.eyeAdapt = var2.length < 2 || var2[1].equalsIgnoreCase("on");
                  this.console.say("eye adaptation " + (this.renderer.rtx.eyeAdapt ? "ON" : "OFF"));
                  break;
               case "gi":
                  // v5.9.1: the old body assigned throwaway locals and never wrote
                  // rtx.gi - /gi was dead code. It now applies AND persists.
                  if (var2.length >= 2) {
                     String var86 = var2[1].toLowerCase();
                     byte varGI;
                     switch (var86) {
                        case "off":
                        case "0":
                           varGI = 0;
                           break;
                        case "high":
                        case "2":
                           varGI = 2;
                           break;
                        case "low":
                        case "1":
                        default:
                           varGI = 1;
                     }

                     this.renderer.rtx.gi = varGI;
                     Settings.get().setBool("rtgi", varGI > 0);
                  }

                  this.console.say("GI " + (this.renderer.rtx.gi == 0 ? "OFF" : (this.renderer.rtx.gi == 1 ? "LOW" : "HIGH")) + " (persisted)");
                  break;
               case "ssr":
                  this.renderer.rtx.ssr = var2.length < 2 || var2[1].equalsIgnoreCase("on");
                  Settings.get().setBool("ssr", this.renderer.rtx.ssr);
                  this.console.say("SSR " + this.renderer.rtx.ssr + " (persisted)");
                  break;
               case "bloom":
                  this.renderer.rtx.bloom = var2.length < 2 || var2[1].equalsIgnoreCase("on");
                  Settings.get().setBool("bloom", this.renderer.rtx.bloom);
                  this.console.say("Bloom " + this.renderer.rtx.bloom + " (persisted)");
                  break;
               case "fog":
                  this.renderer.rtx.fog = var2.length < 2 || var2[1].equalsIgnoreCase("on");
                  this.console.say("Fog " + this.renderer.rtx.fog);
                  break;
               case "denoise":
                  this.renderer.rtx.denoise = var2.length < 2 || var2[1].equalsIgnoreCase("on");
                  Settings.get().setBool("denoise", this.renderer.rtx.denoise);
                  this.console.say("RT denoiser " + (this.renderer.rtx.denoise ? "ON" : "OFF") + " (persisted)");
                  break;
               case "sharp":
                  this.renderer.rtx.sharpen = var2.length < 2 || var2[1].equalsIgnoreCase("on");
                  Settings.get().setBool("sharpen", this.renderer.rtx.sharpen);
                  this.console.say("RCAS sharpening " + (this.renderer.rtx.sharpen ? "ON" : "OFF") + " (persisted)");
                  break;
               case "darkout":
                  this.renderer.rtx.darkOut = var2.length < 2 || var2[1].equalsIgnoreCase("on");
                  this.console.say("dark-out blindness " + (this.renderer.rtx.darkOut ? "ON" : "OFF"));
                  break;
               case "scale":
                  if (var2.length < 2) {
                     this.console.say("render scale = " + this.renderer.effectiveScale() + "%");
                  } else {
                     try {
                        int var50 = Integer.parseInt(var2[1].replace("%", ""));
                        int var85 = Math.clamp((long)var50, 25, 100);

                        for (int var11 : new int[]{50, 67, 77, 100}) {
                           if (Math.abs(var11 - var85) <= 2) {
                              var85 = var11;
                           }
                        }

                        this.renderer.rtx.renderScale = var85;
                        // STRATA 1.0: /scale now persists (the next
                        // Settings.apply() used to snap it back to the stale
                        // scalePct - "setting reverts itself" bug)
                        Settings.get().setScalePct(var85);
                        this.renderer.requestResize();
                        this.console.say("render scale -> " + var85 + "% (FSR1 EASU upscale + RCAS)");
                     } catch (NumberFormatException var37) {
                        this.console.say("/scale <50|67|77|100>");
                     }
                  }
                  break;
               case "save":
                  int var49 = this.host.saveNow();
                  this.console
                     .say(var49 >= 0 ? "saved " + var49 + " edited chunk(s) + player state to the local database" : "save failed: database unavailable");
                  break;
               case "load":
                  this.host.loadFromSave();
                  break;
               case "autosave":
                  if (var2.length >= 2 && !var2[1].equalsIgnoreCase("off") && !var2[1].equals("0")) {
                     int var48;
                     this.state.autosaveSec = var48 = Math.clamp((long)Integer.parseInt(var2[1]), 5, 3600);
                     // R39-A: /autosave now PERSISTS (the menu path did; the
                     // console twin silently reverted on the next boot).
                     bf.game.SimSettings.setAutosaveSec(var48);
                     this.console.say("autosave every " + var48 + "s (persisted)");
                  } else {
                     this.state.autosaveSec = 0;
                     bf.game.SimSettings.setAutosaveSec(0);
                     this.console.say("autosave OFF (persisted)");
                  }
                  break;
               case "rd":
                  int var47 = Math.clamp((long)Integer.parseInt(var2[1]), 2, 32);
                  this.manager.setRadius(var47);
                  // R39-A: /rd now PERSISTS (the in-game menu path already
                  // wrote the settings row; the console twin did not).
                  Settings.get().setNum("renderDistance", (double)var47);
                  this.console.say("render distance " + var47 + " chunks (persisted)" + (var47 > 16 ? "  (heavy - lower it if fps drops)" : ""));
                  break;
               case "brightness":
                  if (var2.length < 2) {
                     this.console.say(String.format("brightness = %.2f  (usage: /brightness 0.5..2.5, 1.0 = neutral)", this.renderer.rtx.exposure));
                  } else {
                     this.renderer.rtx.exposure = (float)Math.clamp((long)Math.round(Double.parseDouble(var2[1]) * 100.0), 50, 250) / 100.0F;
                     this.console.say(String.format("brightness -> %.2f", this.renderer.rtx.exposure));
                  }
                  break;
               case "fov":
                  this.renderer.rtx.fov = Math.clamp((long)Integer.parseInt(var2[1]), 55, 110);
                  // R39-A: honest session-only note - GameSettings owns the
                  // persisted fov row and restores it at boot (its key schema
                  // is not visible in this bundle; spec'd for OpenCode).
                  this.console.say("fov " + this.renderer.rtx.fov + " (session only - use the Settings screen to persist)");
                  break;
               case "biome":
                  int var46 = (int)Math.floor(this.player.x);
                  int var84 = (int)Math.floor(this.player.z);
                  this.console.say("biome: " + WorldGen.name(this.world.gen.biomeAt(var46, var84)));
                  break;
               case "heal":
                  this.player.health = 20;
                  this.console.say("healed");
                  break;
               case "kill":
                  this.player.damage(1000, "You chose to fall");
                  break;
               case "mobs":
                  this.console
                     .say(
                        "mobs alive: "
                           + this.mobs.mobs.size()
                           + " (husks "
                           + this.mobs.count(Mob.Kind.HUSK)
                           + ", grazers "
                           + this.mobs.count(Mob.Kind.GRAZER)
                           + ", cinders "
                           + this.mobs.count(Mob.Kind.CINDER)
                           + ", stalkers "
                           + this.mobs.count(Mob.Kind.STALKER)
                           + ", king "
                           + this.mobs.count(Mob.Kind.HUSK_KING)
                           + ")"
                     );
                  break;
               case "spawn":
                  if (var2.length >= 3 && (var2[1].equalsIgnoreCase("mob") || var2[1].equalsIgnoreCase("boss"))) {
                     double var116 = var2.length >= 5 ? Double.parseDouble(var2[var2.length - 3]) : this.player.x;
                     double var164 = var2.length >= 5 ? Double.parseDouble(var2[var2.length - 2]) : this.player.y + 0.02;
                     double var45 = var2.length >= 5 ? Double.parseDouble(var2[var2.length - 1]) : this.player.z;
                     if (var2[1].equalsIgnoreCase("mob")) {
                        int var17 = var2.length >= 4 && var2.length < 5 ? Math.max(1, Integer.parseInt(var2[3])) : 1;
                        if (var2.length >= 7) {
                           var17 = Math.max(1, Integer.parseInt(var2[3]));
                        }

                        int var19 = Math.min(64, var17);
                        int var20 = 0;

                        double var14;
                        while (
                           var20 < var19
                              && this.mobs
                                    .spawnMobById(
                                       var2[2],
                                       this.world,
                                       var14 = var116 + (var19 > 1 ? (double)(this.mobs.hashCode() % 7 - 3) + (double)var20 * 0.4 : 0.0),
                                       var164,
                                       var45
                                    )
                                 != null
                        ) {
                           var20++;
                        }

                        this.console.say("spawned " + var19 + "x " + var2[2].toLowerCase());
                     } else {
                        Mob var197 = this.mobs.spawnBossById(var2[2], this.world, var116, var164, var45);
                        if (var197 != null) {
                           this.state.bossRisen = true;
                           this.console.say("boss " + var197.kind + " rises (see the HUD locator - the bearing arrow under the boss bar)");
                        }
                     }
                  } else {
                     this.console.say("/spawn mob <mob_id> [count] [x y z]   |   /spawn boss <boss_id> [x y z]");
                  }
                  break;
               case "place":
                  if (var2.length < 3) {
                     this.console.say("/place structure <id> [0|90|180|270] [x y z]   |   /place block <id> [x y z]");
                  } else if (var2[1].equalsIgnoreCase("block")) {
                     int var43 = BlockRegistry.get().id(var2[2]);
                     if (var43 <= 0) {
                        this.console.say("unknown block id: " + var2[2]);
                     } else {
                        int var82 = var2.length >= 5 ? Integer.parseInt(var2[3]) : (int)Math.floor(this.player.x) + 2;
                        int var114 = var2.length >= 6 ? Integer.parseInt(var2[4]) : (int)Math.floor(this.player.y);
                        int var143 = var2.length >= 6 ? Integer.parseInt(var2[5]) : (int)Math.floor(this.player.z);
                        this.world.setBlock(var82, var114, var143, var43, true);
                        this.console.say("placed " + var2[2] + " at " + var82 + "," + var114 + "," + var143);
                     }
                  } else if (!var2[1].equalsIgnoreCase("structure")) {
                     this.console.say("/place structure|block ...");
                  } else {
                     String var44 = var2[2].toLowerCase();
                     int var83 = 0;
                     int[] var115 = null;
                     if (var2.length >= 4 && (var2[3].equals("0") || var2[3].equals("90") || var2[3].equals("180") || var2[3].equals("270"))) {
                        var83 = Integer.parseInt(var2[3]) / 90;
                     }

                     if (var2.length >= 7) {
                        var115 = new int[]{
                           Integer.parseInt(var2[var2.length - 3]), Integer.parseInt(var2[var2.length - 2]), Integer.parseInt(var2[var2.length - 1])
                        };
                     }

                     this.console.say(this.placeStructure(var44, var83, var115));
                  }
                  break;
               case "undo":
                  String[] var42 = new String[]{"template", "undo"};
                  this.console.say(TemplateManager.get().command(var42, this.world, this.player, this.state));
                  break;
               case "boss":
                  if (var2.length >= 2 && var2[1].equalsIgnoreCase("locate")) {
                     String var41 = var2.length >= 3 ? var2[2].toLowerCase() : "";
                     Mob var81 = null;

                     for (Mob var9 : this.mobs.mobs) {
                        if (!var9.dead && var9.boss && (var41.isEmpty() || var9.kind == MobManager.resolveBossId(var41))) {
                           var81 = var9;
                           break;
                        }
                     }

                     if (var81 == null) {
                        this.console.say("no live boss" + (var41.isEmpty() ? "" : " matching " + var41));
                     } else {
                        double var113 = var81.x - this.player.x;
                        double var10 = var81.z - this.player.z;
                        String var12 = Bearing.cardinal(Bearing.worldBearing(var113, var10));
                        this.console
                           .say(
                              String.format(
                                 "%s at %.0f,%.0f,%.0f - %.0f m %s of you",
                                 var81.kind,
                                 var81.x,
                                 var81.y,
                                 var81.z,
                                 Math.sqrt(var113 * var113 + var10 * var10),
                                 var12
                              )
                           );
                     }
                  } else if (var2.length >= 2 && var2[1].equalsIgnoreCase("tp")) {
                     String var40 = var2.length >= 3 ? var2[2].toLowerCase() : "";

                     for (Mob var8 : this.mobs.mobs) {
                        if (!var8.dead && var8.boss && (var40.isEmpty() || var8.kind == MobManager.resolveBossId(var40))) {
                           this.player.setPosition(var8.x, var8.y + 0.2, var8.z + 2.0);
                           this.manager.ensureSpawn();
                           this.console.say("tp -> " + var8.kind + " at " + (int)var8.x + "," + (int)var8.y + "," + (int)var8.z);
                           return;
                        }
                     }
                  } else {
                     Mob var6 = this.mobs.spawnBoss(this.world, this.player);
                     this.state.bossRisen = true;
                     this.console.say(String.format("the Bramble Sentinel rises at %.0f,%.0f,%.0f (1400 HP)", var6.x, var6.y, var6.z));
                     this.state.toast("THE BRAMBLE SENTINEL RISES. FELL IT.");
                  }
                  break;
               default:
                  this.console.say("unknown command: " + var2[0] + "   (/help)");
            }
         } catch (Exception var39) {
            this.console.say("error: " + var39);
         }
      }
   }

   private String weatherStatus() {
      return String.format(
         "weather: %s (intensity %d%%, %s, auto-cycle %s)",
         this.world.weather.name().toUpperCase(),
         (int)(this.world.weather.intensity * 100.0F),
         this.world.weather.ticksLeft < 0 ? "held" : String.format("%.1f min left", this.world.weather.minutesLeft()),
         this.world.weather.autoCycle ? "ON" : "OFF"
      )
         + "   -   /weather clear|rain|storm [minutes|forever]   /weather cycle on|off   /weather next";
   }

   private double[] safeArrivalDeck(int var1, int var2, int var3) {
      for (int var10 = Math.min(253, var3 + 6); var10 >= 1; var10--) {
         int var11 = this.world.getBlock(var1, var10, var2);
         int var8 = this.world.getBlock(var1, var10 + 1, var2);
         int var7 = this.world.getBlock(var1, var10 - 1, var2);
         boolean var6 = !Blocks.liquid(var11) && !Blocks.liquid(var8) && !Blocks.liquid(var7);
         boolean var5 = var11 == 0 && var8 == 0;
         boolean var4 = var7 > 0 && Blocks.solid(var7) && !Blocks.liquid(var7);
         if (var6 && var5 && var4) {
            return new double[]{(double)var1 + 0.5, (double)var10 + 0.02, (double)var2 + 0.5};
         }
      }

      int var19 = Math.max(2, var3);
      Chunk var20 = this.world.chunk(Math.floorDiv(var1, 16), Math.floorDiv(var2, 16));
      if (var20 != null) {
         int var18 = Math.floorMod(var1, 16);
         int var17 = Math.floorMod(var2, 16);
         var20.setBlockRaw(var18, var19, var17, 91);

         for (int var16 = -1; var16 <= 1; var16++) {
            for (int var15 = -1; var15 <= 1; var15++) {
               int var14 = Math.floorMod(var1 + var16, 16);
               int var12 = Math.floorMod(var2 + var15, 16);
               Chunk var13 = this.world.chunk(Math.floorDiv(var1 + var16, 16), Math.floorDiv(var2 + var15, 16));
               if (var13 != null) {
                  var13.setBlockRaw(var14, var19 + 1, var12, 0);
                  var13.setBlockRaw(var14, var19 + 2, var12, 0);
                  var13.setShape(var14, var19 + 1, var12, 0);
                  var13.setShape(var14, var19 + 2, var12, 0);
               }
            }
         }

         if (Math.floorMod(var1, 16) == var18 && Math.floorMod(var2, 16) == var17) {
            var20.setBlockRaw(var18, var19 + 2, var17, 103);
         }

         this.world.enqueueRelight(var1, var19 + 1, var2);
      }

      return new double[]{(double)var1 + 0.5, (double)var19 + 1.02, (double)var2 + 0.5};
   }

   public interface Host {
      void regenerate(long var1);

      void loadFromSave();

      int saveNow();

      void setVsync(boolean var1);

      void setGpuPref(GpuPrefs.Pref var1);
   }
}
