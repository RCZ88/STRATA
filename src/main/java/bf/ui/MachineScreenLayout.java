package bf.ui;

import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;

/**
 * v5.7 (spec 6.4): the modular machine GUI schema.
 *
 * Every machine screen is authored in ui_screens/machine_&lt;key&gt;.ui.json using
 * the production schema from the spec: one unified 1440x780 split-pane window
 * (Left: Player Bag; Right: Standard Header + Left-to-Right Process Canvas +
 * Collapsible 6-Face I/O Port Cube & Hardware slots), declarative flex layout
 * (VERTICAL/HORIZONTAL, fixed width/height, flex:1 remaining-space split,
 * gap + padding), and bind strings ("machine.cycleProgress") resolved against
 * the LIVE machine state each frame.
 *
 * Parse cost is paid once per machine key (layouts are cached and immutable).
 * Per-frame work is layout-free: only bind resolution + a typed draw list.
 */
public final class MachineScreenLayout {
   public static final String FORMAT = "strata.machine.ui.v1";
   public static final int CANON_W = 1440;
   public static final int CANON_H = 780;

   // ---- widget kinds ------------------------------------------------------
   public static final int K_SPLIT_PANE = 0;
   public static final int K_SDF_PANEL = 1;
   public static final int K_ROW = 2;
   public static final int K_COLUMN = 3;
   public static final int K_SPACER = 4;
   public static final int K_INCLUDE_TEMPLATE = 5;
   public static final int K_TOGGLE_ICON_BUTTON = 6;
   public static final int K_EDITABLE_TITLE = 7;
   public static final int K_STATUS_PILL = 8;
   public static final int K_MONO_BADGE = 9;
   public static final int K_DROPDOWN = 10;
   public static final int K_SLIDER_NUMERIC = 11;
   public static final int K_FLUID_TANK = 12;
   public static final int K_ITEM_SLOT = 13;
   public static final int K_PROGRESS_ARROW = 14;
   public static final int K_MONO_METRIC = 15;
   public static final int K_HEAT_BAR = 16;
   public static final int K_TABBED_DRAWER = 17;
   public static final int K_CUBE_PORT_CONFIGURATOR = 18;
   public static final int K_SLOT_GRID = 19;
   public static final int KIND_COUNT = 20;

   /** flat, pre-allocated node pool - the parsed layout IS the data structure. */
   public static final class Node {
      public int kind;
      public String id = "";
      public int width = -1;
      public int height = -1;
      public float flex;
      public int gap;
      public int padding;
      public boolean vertical;
      public String surface = "layer0Base";
      public String bind = "";
      public String bindColor = "";
      public String bindLevel = "";
      public String label = "";
      public String format = "";
      public String icon = "";
      public int slotIndex = -1;
      public int startSlotIndex = -1;
      public int columns = 1;
      public int rows = 1;
      public String filterTag = "";
      public boolean readOnlyInput;
      public String colorToken = "";
      public float min;
      public float max = 100.0F;
      public int step = 1;
      public String suffix = "";
      public int maxChars = 28;
      public float warnAt = 0.8F;
      public String template = "";
      public final int[] children = new int[16];
      public int childCount;
      public int tabs;
      public final String[] tabIds = new String[4];
      public final String[] tabLabels = new String[4];
      public int activeTab;
      // resolved rect (canvas coordinates)
      public float x;
      public float y;
      public float w;
      public float h;
   }

   // ---- live machine binds (fed by the engine each frame) -----------------
   public static final class MachineBinds {
      public boolean powerOn;
      public String statusCode = "OFFLINE";
      public String customName = "";
      public float nightDebtDeltaKw;
      public String activeRecipeId = "";
      public float overclockPct = 100.0F;
      public float cycleProgress;
      public float flowRateLs;
      public float pressureBar;
      public float tempRatio;
      public String inKey = "";
      public int inCount;
      public String outKey = "";
      public int outCount;
      public int watts;
      public float gridRatio;
      public final int[] portModes = new int[6];
      public float fluidInRatio;
      public float fluidOutRatio;

      public void setStatusCode(boolean var1, boolean var2, boolean var3) {
         // RUNNING / IDLE / NO POWER / BROWNOUT - always paired with icon+text
         this.statusCode = !var1 ? "NO POWER" : (var3 ? "BROWNOUT" : (var2 ? "RUNNING" : "IDLE"));
      }
   }

   // ---- typed draw command list (reused across frames) ---------------------
   public static final int D_PANEL = 0;
   public static final int D_TEXT = 1;
   public static final int D_TANK = 2;
   public static final int D_BAR = 3;
   public static final int D_ARROW = 4;
   public static final int D_SLOT = 5;
   public static final int D_PILL = 6;
   public static final int D_METRIC = 7;
   public static final int D_TOGGLE = 8;
   public static final int D_BORDER = 9;
   public static final int DRAW_CMD_MAX = 256;

   public static final class DrawList {
      public final int[] cmd = new int[DRAW_CMD_MAX];
      public final float[] x = new float[DRAW_CMD_MAX];
      public final float[] y = new float[DRAW_CMD_MAX];
      public final float[] w = new float[DRAW_CMD_MAX];
      public final float[] h = new float[DRAW_CMD_MAX];
      /** per-command float payload (ratio / progress / value). */
      public final float[] f0 = new float[DRAW_CMD_MAX];
      public final float[] f1 = new float[DRAW_CMD_MAX];
      public final int[] i0 = new int[DRAW_CMD_MAX];
      /** per-command string payload (label / text / token). */
      public final String[] s0 = new String[DRAW_CMD_MAX];
      public final String[] s1 = new String[DRAW_CMD_MAX];
      public int count;

      void reset() {
         this.count = 0;
      }

      boolean push(int var1, float var2, float var3, float var4, float var5) {
         if (this.count >= DRAW_CMD_MAX) {
            return false;
         } else {
            this.cmd[this.count] = var1;
            this.x[this.count] = var2;
            this.y[this.count] = var3;
            this.w[this.count] = var4;
            this.h[this.count] = var5;
            this.s0[this.count] = null;
            this.s1[this.count] = null;
            this.f0[this.count] = 0.0F;
            this.f1[this.count] = 0.0F;
            this.i0[this.count] = 0;
            this.count++;
            return true;
         }
      }
   }

   // ---- the layout ----------------------------------------------------------
   private static final Map<String, MachineScreenLayout> CACHE = new HashMap<>();
   private static final List<Node> NODE_POOL = new ArrayList<>();
   public final String screenId;
   public final int root;
   public final int canvasW;
   public final int canvasH;
   private final DrawList draw = new DrawList();

   private MachineScreenLayout(String var1, int var2, int var3, int var4) {
      this.screenId = var1;
      this.root = var2;
      this.canvasW = var3;
      this.canvasH = var4;
   }

   public static MachineScreenLayout forMachine(String var0) {
      MachineScreenLayout var1 = CACHE.get(var0);
      if (var1 != null) {
         return var1;
      } else {
         String var2 = "ui_screens/machine_" + var0 + ".ui.json";

         try (InputStream var3 = MachineScreenLayout.class.getResourceAsStream("/" + var2)) {
            if (var3 == null) {
               return null;
            }

            JsonObject var4 = (JsonObject)new Gson().fromJson(new String(var3.readAllBytes(), StandardCharsets.UTF_8), JsonObject.class);
            if (!FORMAT.equals(var4.get("format").getAsString())) {
               System.err.println("[machine-ui] " + var2 + " wrong format " + var4.get("format").getAsString());
               return null;
            }

            int var5 = NODE_POOL.size();
            int var6 = parseNode(var4.getAsJsonObject("root"), null);
            if (var6 >= 0) {
               var1 = new MachineScreenLayout(var4.has("screenId") ? var4.get("screenId").getAsString() : var0, var6, CANON_W, CANON_H);
            }

            CACHE.put(var0, var1);
            return var1;
         } catch (Exception var7) {
            System.err.println("[machine-ui] " + var2 + " parse failed: " + var7);
            CACHE.put(var0, null);
            return null;
         }
      }
   }

   public static int loadedScreenCount() {
      return CACHE.size();
   }

   public static boolean hasScreen(String var0) {
      MachineScreenLayout var1 = CACHE.get(var0);
      return var1 != null || !CACHE.containsKey(var0) && forMachine(var0) != null;
   }

   private static int newNode() {
      if (NODE_POOL.size() >= 4096) {
         return -1;
      } else {
         NODE_POOL.add(new Node());
         return NODE_POOL.size() - 1;
      }
   }

   private static int parseNode(JsonObject var0, String var1) {
      int var2 = newNode();
      if (var2 < 0) {
         return -1;
      } else {
         Node var3 = NODE_POOL.get(var2);
         String var4 = str(var0, "type", "row");
         var3.id = str(var0, "id", var1 != null ? var1 + "/" + var4 : var4);
         if (var0.has("width")) {
            var3.width = var0.get("width").getAsInt();
         }

         if (var0.has("height")) {
            var3.height = var0.get("height").getAsInt();
         }

         if (var0.has("flex")) {
            var3.flex = var0.get("flex").getAsFloat();
         }

         var3.gap = intOr(var0, "gap", 0);
         var3.padding = intOr(var0, "padding", 0);
         String var5;
         switch (var4) {
            case "split_pane":
               var3.kind = K_SPLIT_PANE;
               var3.vertical = false;
               break;
            case "sdf_panel":
               var3.kind = K_SDF_PANEL;
               var3.vertical = "VERTICAL".equals(str(var0, "layout", "VERTICAL"));
               var3.surface = str(var0, "surface", "layer0Base");
               break;
            case "row":
               var3.kind = K_ROW;
               var3.vertical = false;
               break;
            case "column":
               var3.kind = K_COLUMN;
               var3.vertical = true;
               break;
            case "spacer":
               var3.kind = K_SPACER;
               var3.flex = Math.max(var3.flex, 1.0F);
               return var2;
            case "include_template":
               var3.kind = K_INCLUDE_TEMPLATE;
               var3.template = str(var0, "template", "");
               return var2;
            case "toggle_icon_button":
               var3.kind = K_TOGGLE_ICON_BUTTON;
               var3.bind = str(var0, "bind", "");
               var3.icon = str(var0, "icon", "ico_power");
               var3.height = 32;
               var3.width = 32;
               return var2;
            case "editable_title":
               var3.kind = K_EDITABLE_TITLE;
               var3.bind = str(var0, "bind", "");
               var3.maxChars = intOr(var0, "maxChars", 28);
               var3.height = 32;
               var3.flex = Math.max(var3.flex, 1.0F);
               return var2;
            case "status_pill":
               var3.kind = K_STATUS_PILL;
               var3.bind = str(var0, "bind", "");
               var3.height = 24;
               return var2;
            case "mono_badge":
               var3.kind = K_MONO_BADGE;
               var3.bind = str(var0, "bind", "");
               var3.format = str(var0, "format", "%s");
               var3.height = 24;
               return var2;
            case "dropdown":
               var3.kind = K_DROPDOWN;
               var3.bind = str(var0, "bind", "");
               var3.width = intOr(var0, "width", 200);
               var3.height = 32;
               return var2;
            case "slider_numeric":
               var3.kind = K_SLIDER_NUMERIC;
               var3.bind = str(var0, "bind", "");
               var3.min = flo(var0, "min", 0.0F);
               var3.max = flo(var0, "max", 100.0F);
               var3.step = intOr(var0, "step", 1);
               var3.suffix = str(var0, "suffix", "");
               var3.width = intOr(var0, "width", 150);
               var3.height = 32;
               return var2;
            case "fluid_tank":
               var3.kind = K_FLUID_TANK;
               var3.bindLevel = str(var0, "bindLevel", "");
               var3.bindColor = str(var0, "bindColor", "");
               var3.width = UiTheme.metric("tankWidthPx", 44);
               var3.height = UiTheme.metric("tankHeightPx", 168);
               return var2;
            case "item_slot":
               var3.kind = K_ITEM_SLOT;
               var3.slotIndex = intOr(var0, "slotIndex", 0);
               var3.filterTag = str(var0, "filterTag", "");
               var3.readOnlyInput = var0.has("readOnlyInput") && var0.get("readOnlyInput").getAsBoolean();
               var3.width = var3.height = UiTheme.metric("slotPx", 56);
               return var2;
            case "progress_arrow":
               var3.kind = K_PROGRESS_ARROW;
               var3.bind = str(var0, "bind", "");
               var3.colorToken = str(var0, "colorToken", "abyssalCryo");
               var3.height = 24;
               var3.flex = Math.max(var3.flex, 1.0F);
               return var2;
            case "mono_metric":
               var3.kind = K_MONO_METRIC;
               var3.label = str(var0, "label", "");
               var3.bind = str(var0, "bind", "");
               var3.format = str(var0, "format", "%s");
               var3.height = 20;
               return var2;
            case "heat_bar":
               var3.kind = K_HEAT_BAR;
               var3.bind = str(var0, "bind", "");
               var3.warnAt = flo(var0, "warnAt", 0.8F);
               var3.height = 16;
               return var2;
            case "slot_grid":
               var3.kind = K_SLOT_GRID;
               var3.columns = intOr(var0, "columns", 3);
               var3.rows = intOr(var0, "rows", 1);
               var3.startSlotIndex = intOr(var0, "startSlotIndex", 0);
               var3.filterTag = str(var0, "filterTag", "");
               break;
            case "cube_port_configurator":
               var3.kind = K_CUBE_PORT_CONFIGURATOR;
               var3.bind = str(var0, "bindFaces", "");
               var3.width = 200;
               var3.height = 200;
               return var2;
            case "tabbed_drawer":
               var3.kind = K_TABBED_DRAWER;
               var3.width = intOr(var0, "width", 256);
               if (var0.has("tabs")) {
                  JsonArray var9 = var0.getAsJsonArray("tabs");

                  for (int var10 = 0; var10 < var9.size() && var10 < 4; var10++) {
                     JsonObject var11 = var9.get(var10).getAsJsonObject();
                     var3.tabIds[var10] = str(var11, "id", "tab" + var10);
                     var3.tabLabels[var10] = str(var11, "label", "TAB");
                     if (var11.has("content")) {
                        int var12 = parseNode(var11.getAsJsonObject("content"), var3.id + "/" + var3.tabIds[var10]);
                        if (var12 >= 0) {
                           var3.children[var3.childCount++] = var12;
                        }
                     }
                  }

                  var3.tabs = Math.min(var9.size(), 4);
               }
               return var2;
            default:
               System.err.println("[machine-ui] unknown widget type '" + var4 + "'");
               return -1;
         }

         if (var0.has("children")) {
            JsonArray var6 = var0.getAsJsonArray("children");

            for (int var7 = 0; var7 < var6.size() && var3.childCount < 16; var7++) {
               JsonElement var8 = var6.get(var7);
               if (var8.isJsonObject()) {
                  int var13 = parseNode(var8.getAsJsonObject(), var3.id);
                  if (var13 >= 0) {
                     var3.children[var3.childCount++] = var13;
                  }
               }
            }
         }

         return var2;
      }
   }

   // ---- flex layout pass ----------------------------------------------------

   /** lay out the tree inside (0,0,var1,var2) canvas coordinates. */
   public void layout(float var1, float var2) {
      this.layoutNode(this.root, 0.0F, 0.0F, var1, var2);
   }

   private void layoutNode(int var1, float var2, float var3, float var4, float var5) {
      Node var6 = NODE_POOL.get(var1);
      var6.x = var2;
      var6.y = var3;
      var6.w = var4;
      var6.h = var5;
      if (var6.childCount == 0) {
         return;
      }

      boolean var7;
      if (var6.kind == K_SDF_PANEL || var6.kind == K_COLUMN) {
         var7 = true;
      } else if (var6.kind == K_ROW || var6.kind == K_SPLIT_PANE) {
         var7 = false;
      } else {
         var7 = var6.vertical;
      }

      float var8 = var4 - (float)(2 * var6.padding);
      float var9 = var5 - (float)(2 * var6.padding);
      float var10 = (float)(var6.childCount - 1) * (float)var6.gap;
      float var11 = 0.0F;
      float var12 = 0.0F;

      for (int var13 = 0; var13 < var6.childCount; var13++) {
         Node var14 = NODE_POOL.get(var6.children[var13]);
         if (var7) {
            var11 += var14.height > 0 ? (float)var14.height : 0.0F;
            var12 += var14.flex;
         } else {
            var11 += var14.width > 0 ? (float)var14.width : 0.0F;
            var12 += var14.flex;
         }
      }

      float var15 = Math.max(0.0F, (var7 ? var9 : var8) - var11 - var10);
      float var16 = var2 + (float)var6.padding;
      float var17 = var3 + (float)var6.padding;
      float var18 = var12 > 0.0F ? var15 / var12 : 0.0F;

      for (int var19 = 0; var19 < var6.childCount; var19++) {
         Node var20 = NODE_POOL.get(var6.children[var19]);
         float var21;
         float var22;
         if (var7) {
            var21 = var20.height > 0 ? (float)var20.height : var20.flex * var18;
            var22 = var8;
            this.layoutNode(var6.children[var19], var16, var17, var22, var21);
            var17 += var21 + (float)var6.gap;
         } else {
            var21 = var20.width > 0 ? (float)var20.width : var20.flex * var18;
            var22 = var9;
            this.layoutNode(var6.children[var19], var16, var17, var21, var22);
            var16 += var21 + (float)var6.gap;
         }
      }
   }

   // ---- bind resolution + draw pass ------------------------------------------

   /** resolve binds + emit the typed draw list for the current machine state. */
   public DrawList buildDrawList(MachineBinds var1) {
      this.draw.reset();
      this.emit(this.root, var1, true);
      return this.draw;
   }

   /** active tab only emission for tabbed drawers. */
   private void emit(int var1, MachineBinds var2, boolean var3) {
      if (this.draw.count >= DRAW_CMD_MAX) {
         return;
      }

      Node var4 = NODE_POOL.get(var1);
      switch (var4.kind) {
         case K_SPLIT_PANE:
         case K_ROW:
         case K_COLUMN:
            for (int var5 = 0; var5 < var4.childCount; var5++) {
               this.emit(var4.children[var5], var2, var3);
            }

            return;
         case K_SDF_PANEL:
            if (!this.draw.push(D_PANEL, var4.x, var4.y, var4.w, var4.h)) {
               return;
            }

            this.draw.s1[this.draw.count - 1] = var4.surface;
            this.draw.i0[this.draw.count - 1] = UiTheme.metric("chamferPx", 6);

            for (int var6 = 0; var6 < var4.childCount; var6++) {
               this.emit(var4.children[var6], var2, var3);
            }

            return;
         case K_INCLUDE_TEMPLATE:
            // the player inventory pane template renders via the legacy
            // inventory grid - emit a bordered panel + delegate marker
            if (this.draw.push(D_PANEL, var4.x, var4.y, var4.w, var4.h)) {
               this.draw.s1[this.draw.count - 1] = "layer1Panel";
               this.draw.i0[this.draw.count - 1] = 0;
            }
            return;
         case K_TABBED_DRAWER:
            if (this.draw.push(D_PANEL, var4.x, var4.y, var4.w, var4.h)) {
               this.draw.s1[this.draw.count - 1] = "layer2Elevated";
               this.draw.i0[this.draw.count - 1] = 4;
            }

            for (int var7 = 0; var7 < var4.tabs; var7++) {
               if (this.draw.push(D_TEXT, var4.x + 8.0F, var4.y + 6.0F + (float)(var7 * 22), 0.0F, 0.0F)) {
                  this.draw.s0[this.draw.count - 1] = var4.tabLabels[var7];
                  this.draw.s1[this.draw.count - 1] = var7 == var4.activeTab ? "lumenCurrent" : "borderSubtle";
               }
            }

            if (var4.childCount > 0) {
               this.emit(var4.children[var4.activeTab], var2, var3);
            }

            return;
         case K_TOGGLE_ICON_BUTTON:
            if (this.draw.push(D_TOGGLE, var4.x, var4.y, var4.w, var4.h)) {
               this.draw.f0[this.draw.count - 1] = var2.powerOn ? 1.0F : 0.0F;
            }

            return;
         case K_EDITABLE_TITLE:
            if (this.draw.push(D_TEXT, var4.x, var4.y, var4.w, var4.h)) {
               this.draw.s0[this.draw.count - 1] = var2.customName.isEmpty() ? var2.activeRecipeId : var2.customName;
               this.draw.s1[this.draw.count - 1] = "layer0Base";
            }

            return;
         case K_STATUS_PILL:
            if (this.draw.push(D_PILL, var4.x, var4.y, var4.w, var4.h)) {
               this.draw.s0[this.draw.count - 1] = var2.statusCode;
               this.draw.s1[this.draw.count - 1] = "runningOk".equals(var2.statusCode) ? "runningOk" : ("NO POWER".equals(var2.statusCode) ? "critJammed" : "warnFull");
            }

            return;
         case K_MONO_BADGE:
            if (this.draw.push(D_TEXT, var4.x, var4.y, var4.w, var4.h)) {
               this.draw.s0[this.draw.count - 1] = FastText.signedFloat1(var2.nightDebtDeltaKw).append(" kW DEBT").toString();
               this.draw.s1[this.draw.count - 1] = "warnFull";
            }

            return;
         case K_DROPDOWN:
            if (this.draw.push(D_BORDER, var4.x, var4.y, var4.w, var4.h)) {
               this.draw.s0[this.draw.count - 1] = var2.activeRecipeId.isEmpty() ? "- recipe -" : var2.activeRecipeId;
            }

            return;
         case K_SLIDER_NUMERIC:
            if (this.draw.push(D_BAR, var4.x, var4.y, var4.w, var4.h)) {
               this.draw.f0[this.draw.count - 1] = (var2.overclockPct - var4.min) / Math.max(1.0F, var4.max - var4.min);
               this.draw.s0[this.draw.count - 1] = FastText.int_((int)var2.overclockPct).append(var4.suffix).toString();
            }

            return;
         case K_FLUID_TANK:
            if (this.draw.push(D_TANK, var4.x, var4.y, var4.w, var4.h)) {
               this.draw.f0[this.draw.count - 1] = var2.fluidInRatio;
               this.draw.s0[this.draw.count - 1] = "abyssalCryo";
            }

            return;
         case K_ITEM_SLOT:
            if (this.draw.push(D_SLOT, var4.x, var4.y, var4.w, var4.h)) {
               this.draw.i0[this.draw.count - 1] = var4.slotIndex;
               this.draw.f0[this.draw.count - 1] = var4.readOnlyInput ? 1.0F : 0.0F;
               this.draw.s0[this.draw.count - 1] = var4.slotIndex == 0 ? var2.inKey : var2.outKey;
               this.draw.f1[this.draw.count - 1] = (float)(var4.slotIndex == 0 ? var2.inCount : var2.outCount);
            }

            return;
         case K_PROGRESS_ARROW:
            if (this.draw.push(D_ARROW, var4.x, var4.y, var4.w, var4.h)) {
               this.draw.f0[this.draw.count - 1] = var2.cycleProgress;
               this.draw.s0[this.draw.count - 1] = var4.colorToken;
            }

            return;
         case K_MONO_METRIC:
            if (this.draw.push(D_METRIC, var4.x, var4.y, var4.w, var4.h)) {
               float var10;
               if ("machine.flowRateLs".equals(var4.bind)) {
                  var10 = var2.flowRateLs;
               } else if ("machine.pressureBar".equals(var4.bind)) {
                  var10 = var2.pressureBar;
               } else if ("machine.tempRatio".equals(var4.bind)) {
                  var10 = var2.tempRatio;
               } else if ("machine.watts".equals(var4.bind)) {
                  var10 = (float)var2.watts;
               } else if ("machine.gridRatio".equals(var4.bind)) {
                  var10 = var2.gridRatio;
               } else if ("machine.overclockPct".equals(var4.bind)) {
                  var10 = var2.overclockPct;
               } else {
                  var10 = 0.0F;
               }

               this.draw.s0[this.draw.count - 1] = FastText.float1(var10).append(' ').append(var4.format).toString();
               this.draw.s1[this.draw.count - 1] = var4.label;
            }

            return;
         case K_HEAT_BAR:
            if (this.draw.push(D_BAR, var4.x, var4.y, var4.w, var4.h)) {
               this.draw.f0[this.draw.count - 1] = var2.tempRatio;
               this.draw.s0[this.draw.count - 1] = var2.tempRatio >= var4.warnAt ? "critJammed" : "thermalHeat";
            }

            return;
         case K_CUBE_PORT_CONFIGURATOR:
            if (this.draw.push(D_BORDER, var4.x, var4.y, var4.w, var4.h)) {
               this.draw.s0[this.draw.count - 1] = "I/O CUBE";
            }

            return;
         case K_SLOT_GRID:
            for (int var11 = 0; var11 < var4.rows * var4.columns; var11++) {
               if (this.draw.count >= DRAW_CMD_MAX) {
                  return;
               }

               float var12 = var4.x + (float)(var11 % var4.columns) * 60.0F;
               float var13 = var4.y + (float)(var11 / var4.columns) * 60.0F;
               if (this.draw.push(D_SLOT, var12, var13, 56.0F, 56.0F)) {
                  this.draw.i0[this.draw.count - 1] = var4.startSlotIndex + var11;
               }
            }

            return;
         default:
      }
   }

   // ---- JSON helpers ---------------------------------------------------------

   private static String str(JsonObject var0, String var1, String var2) {
      return var0.has(var1) && var0.get(var1).isJsonPrimitive() ? var0.get(var1).getAsString() : var2;
   }

   private static int intOr(JsonObject var0, String var1, int var2) {
      return var0.has(var1) && var0.get(var1).isJsonPrimitive() ? var0.get(var1).getAsInt() : var2;
   }

   private static float flo(JsonObject var0, String var1, float var2) {
      return var0.has(var1) && var0.get(var1).isJsonPrimitive() ? var0.get(var1).getAsFloat() : var2;
   }

   /** test hook: wipe the cache + node pool so each test parses fresh. */
   public static void resetForTest() {
      CACHE.clear();
      NODE_POOL.clear();
   }
}
