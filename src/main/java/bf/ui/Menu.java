package bf.ui;

import bf.audio.AudioBus;
import bf.game.GameSettings;
import bf.game.Keybinds;
import bf.gfx.GpuPrefs;
import bf.gfx.Hud;
import bf.gfx.Renderer;
import bf.gfx.Settings;
import bf.gfx.SettingsLayout;
import bf.gfx.Ui2D;
import bf.ui.layout.FlexLayout;
import bf.ui.layout.FlexNode;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;
import java.util.function.DoubleConsumer;
import java.util.function.IntConsumer;
import org.lwjgl.opengl.GL45C;

public final class Menu {
   public boolean open;
   private Menu.Page page = Menu.Page.MAIN;
   private final Hud hud;
   private final Renderer renderer;
   private final Menu.Host host;
   private double mx;
   private double my;
   private int w;
   private int h;
   private String seedInput = "";
   private boolean seedFocus = false;
   private final Runnable onClose;
   public int codexScroll = 0;
   public int rebindScroll = 0;
   public int guideTopic = 0;
   public int settingsTab = 0;
   public int settingsScroll = 0;
   private boolean thumbDrag = false;
   private boolean sliderDrag = false;
   private int sliderDragIdx = -1;
   private SettingsLayout lastLayout;
   private List<SettingsLayout.RowLayout> lastRowLayouts;
   private List<Menu.Entry> lastEntries;
   private float lastSc = 1.0F;
   private float lastMaxScroll = 0.0F;
   private FlexNode tree;
   private static final String[] GUIDE_TOPICS = new String[]{
      "GETTING STARTED",
      "CONTROLS",
      "CURRENT REGION + STRATA",
      "STRATA GUIDE",
      "ENEMIES + BOSSES",
      "MACHINES + POWER",
      "NON-CUBE SHAPES",
      "LIGHT + DARK",
      "TEMPLATES",
      "COMMANDS"
   };
   public static String[][] liveRegionBody = null;
   private static final String[] TABS = new String[]{"GRAPHICS", "AUDIO", "CONTROLS", "WORLD"};
   private static final String[] ASPECTS = new String[]{"MONITOR", "16:9", "16:10", "21:9", "4:3"};
   private static final int[][] RES_W = new int[][]{{-1}, {1280, 1600, 1920, 2560}, {1280, 1680, 1920}, {2560, 3440}, {1280, 1600}};
   private static final int[][] RES_H = new int[][]{{-1}, {720, 900, 1080, 1440}, {800, 1050, 1200}, {1080, 1440}, {960, 1200}};
   private int timeIdx = 1;
   public String rebindAction = null;

   public boolean settingsPanelOpen() {
      return this.open && (this.page == Menu.Page.SETTINGS || this.page == Menu.Page.GRAPHICS);
   }

   public Menu(Hud var1, Renderer var2, Menu.Host var3, Runnable var4) {
      this.hud = var1;
      this.renderer = var2;
      this.host = var3;
      this.onClose = var4;
   }

   public void toggle() {
      this.open = !this.open;
      this.page = Menu.Page.MAIN;
      this.seedFocus = false;
      if (!this.open) {
         this.onClose.run();
      }
   }

   public void close() {
      this.open = false;
      this.seedFocus = false;
      this.onClose.run();
   }

   public Menu.Page page() {
      return this.page;
   }

   public void gotoPage(Menu.Page var1) {
      this.page = var1;
   }

   public void mouseMove(double var1, double var3, int var5, int var6) {
      this.mouseMove(var1, var3, var5, var6, false);
   }

   public void mouseMove(double var1, double var3, int var5, int var6, boolean var7) {
      this.mx = var1;
      this.my = var3;
      this.w = var5;
      this.h = var6;
      if (!var7) {
         this.thumbDrag = false;
         this.sliderDrag = false;
         this.sliderDragIdx = -1;
      } else {
         if (this.thumbDrag && this.lastLayout != null) {
            this.dragThumbTo(this.my);
         }

         if (this.sliderDrag && this.lastEntries != null && this.sliderDragIdx >= 0 && this.sliderDragIdx < this.lastEntries.size()) {
            this.slideTo(this.sliderDragIdx, (float)this.mx);
         }
      }
   }

   public void type(int var1) {
      if (this.seedFocus) {
         if (var1 == 8) {
            if (!this.seedInput.isEmpty()) {
               this.seedInput = this.seedInput.substring(0, this.seedInput.length() - 1);
            }
         } else if ((var1 >= 48 && var1 <= 57 || var1 == 45 || var1 >= 97 && var1 <= 122 || var1 >= 65 && var1 <= 90) && this.seedInput.length() < 18) {
            this.seedInput = this.seedInput + (char)var1;
         }
      }
   }

   private boolean in(float var1, float var2, float var3, float var4) {
      return this.mx >= (double)var1 && this.mx <= (double)(var1 + var3) && this.my >= (double)var2 && this.my <= (double)(var2 + var4);
   }

   public void click(double var1, double var3, int var5, int var6) {
      this.w = var5;
      this.h = var6;
      this.mx = var1;
      this.my = var3;
      if (this.page == Menu.Page.MAIN) {
         FlexNode var7 = this.hitTestFlex((float)var1, (float)var3);
         if (var7 == null) {
            return;
         }

         String var8 = var7.id;
         switch (var8) {
            case "main.resume":
               this.close();
               break;
            case "main.settings":
               this.page = Menu.Page.SETTINGS;
               this.settingsTab = 0;
               this.settingsScroll = 0;
               break;
            case "main.graphics":
               this.page = Menu.Page.SETTINGS;
               this.settingsTab = 0;
               this.settingsScroll = 0;
               break;
            case "main.controls":
               this.page = Menu.Page.CONTROLS;
               break;
            case "main.guide":
               this.page = Menu.Page.GUIDE;
               this.codexScroll = 0;
               break;
            case "main.quit":
               this.host.quit();
         }
      } else if (this.page == Menu.Page.CONTROLS) {
         FlexNode var11 = this.hitTestFlex((float)var1, (float)var3);
         if (var11 == null) {
            return;
         }

         if ("controls.rebind".equals(var11.id)) {
            this.page = Menu.Page.REBIND;
         } else if ("controls.back".equals(var11.id)) {
            this.page = Menu.Page.MAIN;
         }
      } else if (this.page == Menu.Page.GUIDE) {
         this.clickGuide((float)var1, (float)var3);
      } else if (this.page == Menu.Page.REBIND) {
         FlexNode var13 = this.hitTestFlex((float)var1, (float)var3);
         if (var13 == null) {
            return;
         }

         String var14 = null;
         if (var13.id.startsWith("rebind.row.")) {
            var14 = var13.id.substring("rebind.row.".length());
         } else if (var13.id.startsWith("rebind.key.")) {
            var14 = var13.id.substring("rebind.key.".length());
         } else if (var13.id.startsWith("rebind.label.")) {
            var14 = var13.id.substring("rebind.label.".length());
         }

         if (var14 != null) {
            this.rebindAction = var14;
         } else if ("rebind.reset".equals(var13.id)) {
            Keybinds.resetDefaults();
            this.host.toastMsg("CONTROLS RESET TO DEFAULTS");
         } else if ("rebind.back".equals(var13.id)) {
            this.page = Menu.Page.CONTROLS;
         }
      } else if (this.page == Menu.Page.GRAPHICS) {
         this.page = Menu.Page.SETTINGS;
         this.settingsTab = 0;
         this.settingsScroll = 0;
      } else {
         this.clickSettingsPanel();
      }
   }

   private FlexNode hitTestFlex(float var1, float var2) {
      return this.tree == null ? null : this.hitScrolled(this.tree, var1, var2);
   }

   private FlexNode hitScrolled(FlexNode var1, float var2, float var3) {
      if (var1.scrollable) {
         float var4 = this.scrollOffset(var1);
         FlexNode var5 = null;

         for (int var6 = var1.children.size() - 1; var6 >= 0; var6--) {
            FlexNode var7 = var1.children.get(var6);
            var7.y += var4;
            FlexNode var8 = this.hitScrolled(var7, var2, var3);
            var7.y -= var4;
            if (var8 != null) {
               var5 = var8;
            }
         }

         if (var5 == null && !var1.id.isEmpty() && var1.hits(var2, var3)) {
            var5 = var1;
         }

         return var5;
      } else {
         return var1.hitTest(var2, var3);
      }
   }

   public FlexNode layoutPage(Menu.Page var1, int var2, int var3) {
      this.w = var2;
      this.h = var3;
      this.tree = this.buildTree(var2, var3, var1);
      FlexLayout.layoutPure(this.tree, (float)var2, (float)var3);
      return this.tree;
   }

   private float uiScale() {
      return Math.max(1.2F, (float)this.h / 620.0F);
   }

   FlexNode buildTree(int var1, int var2, Menu.Page var3) {
      this.w = var1;
      this.h = var2;
      if (var3 == Menu.Page.MAIN) {
         return this.buildMain();
      } else if (var3 == Menu.Page.CONTROLS) {
         return this.buildControls();
      } else {
         return var3 == Menu.Page.REBIND ? this.buildRebind() : FlexNode.column("settings");
      }
   }

   private FlexNode buildMain() {
      FlexNode var1 = FlexNode.column("main").pad(24.0F).center();
      FlexNode var2 = FlexNode.column("main.mast").cross(460.0F).center().gap(4.0F);
      FlexNode var3 = FlexNode.text("main.title", "STRATA", this.uiScale() * 1.95F);
      var3.style = "title";
      var2.add(var3);
      FlexNode var4 = FlexNode.text("main.subtitle", "ENGINE DEV - PHASE UI", this.uiScale() * 0.9F);
      var4.style = "hint";
      var2.add(var4);
      var1.add(var2);
      var1.add(FlexNode.spacer("main.spacer", 26.0F));
      String[] var5 = new String[]{"RESUME", "SETTINGS", "CONTROLS", "GUIDE / CODEX", "QUIT"};
      String[] var6 = new String[]{"main.resume", "main.settings", "main.controls", "main.guide", "main.quit"};

      for (int var7 = 0; var7 < var5.length; var7++) {
         var1.add(this.buttonNode(var6[var7], var5[var7], this.uiScale()));
      }

      var1.add(FlexNode.spacer("main.spacer2", 14.0F));
      FlexNode var8 = FlexNode.text("main.foot", "SETTINGS HOLDS THE GRAPHICS/AUDIO/CONTROLS/WORLD TABS", this.uiScale() * 0.62F);
      var8.style = "hint";
      var1.add(var8);
      return var1;
   }

   private FlexNode buttonNode(String var1, String var2, float var3) {
      FlexNode var4 = FlexNode.text(var1, var2, var3).cross(240.0F).pad(0.0F, 8.0F);
      var4.style = "button";
      var4.justify = FlexNode.Justify.CENTER;
      return var4;
   }

   private FlexNode rowButtonNode(String var1, String var2, float var3, float var4) {
      FlexNode var5 = FlexNode.text(var1, var2, var3).basis(var4).pad(0.0F, 8.0F);
      var5.style = "button";
      var5.justify = FlexNode.Justify.CENTER;
      return var5;
   }

   private FlexNode buildControls() {
      FlexNode var1 = FlexNode.column("controls").pad(24.0F).gap(10.0F);
      FlexNode var2 = FlexNode.text("controls.title", "CONTROLS", this.uiScale() * 1.3F);
      var2.style = "title";
      var1.add(var2);
      FlexNode var3 = FlexNode.column("controls.sheet").gap(6.0F).setGrow(1.0F);
      var3.style = "panel";
      var3.scrollable = true;

      for (String[] var7 : this.controlsSheet()) {
         FlexNode var8 = FlexNode.row("controls.row." + var7[0]).gap(10.0F);
         FlexNode var9 = FlexNode.text("controls.label." + var7[0], var7[0], this.uiScale()).setGrow(1.0F);
         FlexNode var10 = FlexNode.text("controls.key." + var7[0], var7[1], this.uiScale() * 0.85F).basis(150.0F);
         var10.style = "key";
         var8.add(var9);
         var8.add(var10);
         var3.add(var8);
      }

      var1.add(var3);
      var1.add(this.buttonNode("controls.rebind", "REBIND KEYS", this.uiScale()));
      var1.add(this.buttonNode("controls.back", "BACK", this.uiScale()));
      return var1;
   }

   private String[][] controlsSheet() {
      Keybinds.InputAction[] var1 = new Keybinds.InputAction[]{
         Keybinds.InputAction.FORWARD,
         Keybinds.InputAction.BACK,
         Keybinds.InputAction.LEFT,
         Keybinds.InputAction.RIGHT,
         Keybinds.InputAction.JUMP,
         Keybinds.InputAction.SPRINT,
         Keybinds.InputAction.SNEAK,
         Keybinds.InputAction.DODGE,
         Keybinds.InputAction.STEP_ASSIST,
         Keybinds.InputAction.ATTACK,
         Keybinds.InputAction.USE,
         Keybinds.InputAction.PICK,
         Keybinds.InputAction.INVENTORY,
         Keybinds.InputAction.CONSOLE,
         Keybinds.InputAction.PAUSE,
         Keybinds.InputAction.LANTERN,
         Keybinds.InputAction.ROTATE,
         Keybinds.InputAction.SHAPE,
         Keybinds.InputAction.FLY,
         Keybinds.InputAction.GAMEMODE,
         Keybinds.InputAction.VISOR,
         Keybinds.InputAction.REWIND,
         Keybinds.InputAction.DEBUG_OVERLAY,
         Keybinds.InputAction.SCREENSHOT
      };
      String[][] var2 = new String[var1.length][];

      for (int var3 = 0; var3 < var1.length; var3++) {
         var2[var3] = new String[]{var1[var3].display, Keybinds.keyName(Keybinds.key(var1[var3]))};
      }

      return var2;
   }

   // ------------------------------------------------------------------
   // v6.0 GUIDE REVAMP ("ICON EDITION"): the CODEX keeps its hand-rolled
   // rich renderer (topic tree + card content + live keybind chips +
   // bestiary meters + scissored scroll, all from guide.json) and gains:
   //   - a TWO-COLUMN topic index with a per-topic color accent + number,
   //   - a 32-40 px ICON TILE on every entry that references a block/item
   //     (block-face cube via Ui2D.icon, ItemIcons boxmodel/glyph for
   //     weapons + machines) or mob (colored letter badge, amber "B" for
   //     bosses),
   //   - full-width section header bars with generous spacing,
   //   - PageUp/PageDown page turning + a PAGE x/y indicator next to the
   //     scrollbar.
   // Content stays 100% guide.json-driven - zero Java changes to edit text.
   // ------------------------------------------------------------------
   private static final float GUIDE_W = 1440.0F;
   private static final float GUIDE_H = 780.0F;
   private static final float GUIDE_SIDE_X = 12.0F;
   private static final float GUIDE_SIDE_W = 300.0F;
   private static final float GUIDE_TOPIC_W = 140.0F;
   private static final float GUIDE_TOPIC_H = 40.0F;
   private static final float GUIDE_TOPIC_PITCH = 45.0F;
   private static final float GUIDE_TOPICS_Y = 56.0F;
   private static final float GUIDE_PANE_X = 316.0F;
   private static final float GUIDE_PANE_W = 1112.0F;
   private static final float GUIDE_PANE_H = 658.0F;
   private static final float GUIDE_TILE = 38.0F;
   private static final int GUIDE_PAGE_STEP = 560;
   private static final String[] GUIDE_ACCENTS = new String[]{"powerArc", "lumenCurrent", "runningOk", "gloomViolet", "thermalHeat"};
   private final float[] guideAmber = new float[]{1.0F, 0.72F, 0.19F};
   private final float[] guideCyan = new float[]{0.36F, 0.87F, 0.9F};
   private final float[] guideSoft = new float[]{0.66F, 0.72F, 0.8F};
   private final float[] guideDim = new float[]{0.45F, 0.5F, 0.58F};
   private int guideContentH;

   private float guideScale() {
      return Math.min((float)this.w * 0.96F / GUIDE_W, (float)this.h * 0.94F / GUIDE_H);
   }

   private java.util.List<GuideData.Topic> guideTopics() {
      return GuideData.topics();
   }

   /** The active guide topic with the LIVE region paragraphs merged in. */
   public java.util.List<GuideData.Entry> guideEntries() {
      java.util.List<GuideData.Topic> var1 = this.guideTopics();
      if (var1.isEmpty()) {
         return java.util.Collections.emptyList();
      } else {
         int var2 = Math.floorMod(this.guideTopic, var1.size());
         GuideData.Topic var3 = var1.get(var2);
         java.util.List<GuideData.Entry> var4 = var3.entries;
         if ("region".equals(var3.id) && Menu.liveRegionBody != null) {
            java.util.List<GuideData.Entry> var5 = new java.util.ArrayList<>();
            GuideData.Entry var6 = new GuideData.Entry(GuideData.Entry.HEADER);
            var6.text = "WHERE YOU ARE STANDING";
            var5.add(var6);

            for (String[] var7 : Menu.liveRegionBody) {
               GuideData.Entry var8 = new GuideData.Entry(var7[0].equals("h") ? GuideData.Entry.HEADER : GuideData.Entry.PARA);
               var8.text = var7[1];
               var5.add(var8);
            }

            var5.addAll(var4);
            return var5;
         } else {
            return var4;
         }
      }
   }

   private void renderGuide(float var1) {
      Hud var2 = this.hud;
      Ui2D var3 = var2.ui;
      float var4 = this.guideScale();
      float var5 = ((float)this.w - GUIDE_W * var4) / 2.0F;
      float var6 = ((float)this.h - GUIDE_H * var4) / 2.0F;
      var3.plate(var5, var6, GUIDE_W * var4, GUIDE_H * var4, 10.0F * var4);
      var3.text(var5 + 18.0F * var4, var6 + 14.0F * var4, "STRATA CODEX", this.guideAmber[0], this.guideAmber[1], this.guideAmber[2], 1.0F, 1.35F * var4);
      var3.text(var5 + 18.0F * var4, var6 + 34.0F * var4, "FIELD MANUAL / BESTIARY / GRID DOSSIER", this.guideDim[0], this.guideDim[1], this.guideDim[2], 0.9F, 0.62F * var4);
      java.util.List<GuideData.Topic> var7 = this.guideTopics();
      int var8 = var7.size();
      String var9 = "ICON EDITION / " + var8 + " TOPICS";
      var3.text(
         var5 + 1428.0F * var4 - (float)var3.textWidth(var9, 0.62F * var4),
         var6 + 16.0F * var4,
         var9,
         this.guideDim[0],
         this.guideDim[1],
         this.guideDim[2],
         0.9F,
         0.62F * var4
      );
      int var10 = Math.max(1, (var8 + 1) / 2);

      for (int var11 = 0; var11 < var8; var11++) {
         float var12 = var5 + (GUIDE_SIDE_X + (float)(var11 / var10) * (GUIDE_TOPIC_W + 8.0F)) * var4;
         float var13 = var6 + (GUIDE_TOPICS_Y + (float)(var11 % var10) * GUIDE_TOPIC_PITCH) * var4;
         if (var13 + GUIDE_TOPIC_H * var4 > var6 + (GUIDE_H - 66.0F) * var4) {
            break;
         }

         boolean var14 = var11 == Math.floorMod(this.guideTopic, Math.max(1, var8));
         boolean var15 = (float)this.mx > var12
            && (float)this.mx < var12 + GUIDE_TOPIC_W * var4
            && (float)this.my > var13
            && (float)this.my < var13 + GUIDE_TOPIC_H * var4;
         var3.chamferPanel(var12, var13, GUIDE_TOPIC_W * var4, GUIDE_TOPIC_H * var4, 5.0F * var4, var15);
         float[] var16 = UiTheme.rgba(GUIDE_ACCENTS[var11 % GUIDE_ACCENTS.length]);
         var3.rect(var12, var13 + 3.0F * var4, 3.0F * var4, (GUIDE_TOPIC_H - 6.0F) * var4, var16[0], var16[1], var16[2], var14 ? 1.0F : 0.7F);
         var3.text(var12 + 10.0F * var4, var13 + GUIDE_TOPIC_H * 0.5F - 3.5F * var4, String.format("%02d", var11 + 1), this.guideDim[0], this.guideDim[1], this.guideDim[2], 0.9F, 0.5F * var4);
         var3.text(
            var12 + 24.0F * var4,
            var13 + GUIDE_TOPIC_H * 0.5F - 4.0F * var4,
            var7.get(var11).title,
            var14 ? 0.98F : 0.8F,
            var14 ? 0.99F : 0.86F,
            var14 ? 1.0F : 0.92F,
            1.0F,
            0.62F * var4
         );
      }

      // back button + footer
      float var17 = var6 + (GUIDE_H - 56.0F) * var4;
      boolean var18 = (float)this.mx > var5 + GUIDE_SIDE_X * var4 && (float)this.mx < var5 + GUIDE_SIDE_W * var4 && (float)this.my > var17 && (float)this.my < var17 + 40.0F * var4;
      var3.chamferPanel(var5 + GUIDE_SIDE_X * var4, var17, 288.0F * var4, 40.0F * var4, 5.0F * var4, var18);
      var3.textC(var5 + 156.0F * var4, var17 + 12.0F * var4, "BACK", 0.92F, 0.95F, 1.0F, 1.0F, 0.8F * var4);
      var3.text(var5 + 320.0F * var4, var17 + 13.0F * var4, "WHEEL SCROLLS - PGUP / PGDN TURNS PAGES", this.guideDim[0], this.guideDim[1], this.guideDim[2], 0.85F, 0.6F * var4);
      // content pane
      float var19 = var5 + GUIDE_PANE_X * var4;
      float var20 = GUIDE_PANE_W * var4;
      float var21 = var6 + GUIDE_TOPICS_Y * var4;
      float var22 = GUIDE_PANE_H * var4;
      var3.chamferPanel(var19, var21, var20, var22, 6.0F * var4, false);
      var3.flush();
      GL45C.glEnable(3089);
      GL45C.glScissor((int)var19, (int)((float)this.h - var21 - var22), (int)var20, (int)var22);
      float var23 = var21 + 12.0F * var4;
      float var24 = var19 + 14.0F * var4;
      float var25 = var20 - 32.0F * var4;
      float var26 = var23 - (float)this.codexScroll * var4;
      this.guideContentH = 0;
      java.util.List<GuideData.Entry> var27 = this.guideEntries();

      for (GuideData.Entry var28 : var27) {
         var26 = this.drawGuideEntry(var28, var3, var24, var26, var25, var4);
      }

      this.guideContentH = (int)((var26 - var23) / var4 + 24.0F);
      var3.flush();
      GL45C.glDisable(3089);
      int var29 = Math.max(0, this.guideContentH - (int)GUIDE_PANE_H);
      if (var29 > 0) {
         float var30 = (float)this.codexScroll / (float)var29;
         var3.rect(var19 + var20 - 6.0F * var4, var21 + 4.0F * var4, 3.0F * var4, var22 - 8.0F * var4, 0.1F, 0.12F, 0.16F, 0.9F);
         float var31 = var22 * (var22 / ((float)this.guideContentH * var4));
         var3.rect(var19 + var20 - 6.0F * var4, var21 + 4.0F * var4 + (var22 - 8.0F * var4 - var31) * var30, 3.0F * var4, var31, this.guideAmber[0], this.guideAmber[1], this.guideAmber[2], 0.9F);
      }

      int var32 = var29 / GUIDE_PAGE_STEP + 1;
      int var33 = Math.min(var32, this.codexScroll / GUIDE_PAGE_STEP + 1);
      String var34 = "PAGE " + var33 + "/" + var32;
      var3.text(
         var5 + 1428.0F * var4 - (float)var3.textWidth(var34, 0.62F * var4),
         var17 + 13.0F * var4,
         var34,
         this.guideDim[0],
         this.guideDim[1],
         this.guideDim[2],
         0.9F,
         0.62F * var4
      );
   }

   /** True when the entry explicitly asks for an icon tile (any key but ""/"none"). */
   private boolean guideWantsIcon(GuideData.Entry var1) {
      return var1.icon != null && !var1.icon.isEmpty() && !"none".equalsIgnoreCase(var1.icon);
   }

   /** v6.0 icon tile: framed square with the CUBE / WEAPON / GLYPH art inset. */
   private void drawGuideIconTile(Ui2D var1, float var2, float var3, float var4, GuideData.IconDraw var5, float var6) {
      var1.rect(var2, var3, var4, var4, 0.09F, 0.11F, 0.15F, 0.96F);
      var1.rect(var2, var3, var4, 1.5F * var6, 0.24F, 0.3F, 0.38F, 0.9F);
      var1.rect(var2, var3 + var4 - 1.0F * var6, var4, 1.0F * var6, 0.0F, 0.0F, 0.0F, 0.6F);
      if (var5.kind == GuideData.IconDraw.NONE) {
         var1.textC(var2 + var4 / 2.0F, var3 + var4 / 2.0F - 5.0F * var6, "?", 0.55F, 0.6F, 0.66F, 1.0F, 1.1F * var6);
      } else if (var5.kind == GuideData.IconDraw.CUBE) {
         bf.game.BlockRegistry.Def var7 = bf.game.BlockRegistry.get().def(var5.id);
         bf.gfx.ItemIcons.draw(var1, var2 + 3.0F * var6, var3 + 3.0F * var6, var4 - 6.0F * var6, var5.id, var7.layerTop, var7.layerSide, -1);
      } else {
         bf.gfx.ItemIcons.draw(var1, var2 + 3.0F * var6, var3 + 3.0F * var6, var4 - 6.0F * var6, var5.id, -1, -1, -1);
      }

   }

   /** v6.0 mob badge tile: dark plate + class color bar + initials (amber "B" for bosses). */
   private void drawGuideBadge(Ui2D var1, float var2, float var3, float var4, GuideData.IconDraw var5, float var6) {
      float[] var7 = var5.color != null ? var5.color : this.guideAmber;
      var1.rect(var2, var3, var4, var4, 0.12F, 0.12F, 0.14F, 0.96F);
      var1.rect(var2, var3, var4, 2.0F * var6, var7[0], var7[1], var7[2], 0.95F);
      var1.rect(var2, var3 + var4 - 1.0F * var6, var4, 1.0F * var6, 0.0F, 0.0F, 0.0F, 0.6F);
      var1.textC(var2 + var4 / 2.0F, var3 + var4 * 0.5F - 6.0F * var6, var5.letters, var7[0], var7[1], var7[2], 1.0F, 1.4F * var6);
   }

   private float drawGuideEntry(GuideData.Entry var1, Ui2D var2, float var3, float var4, float var5, float var6) {
      int var7 = var1.type;
      if (var7 == 0) {
         // v6.0: full-width section header BAR (band + accent edge + rule)
         float var8 = 22.0F * var6;
         var2.rect(var3, var4, var5, var8, 0.07F, 0.09F, 0.12F, 0.94F);
         var2.rect(var3, var4, 4.0F * var6, var8, this.guideCyan[0], this.guideCyan[1], this.guideCyan[2], 0.95F);
         var2.text(var3 + 12.0F * var6, var4 + 7.0F * var6, var1.text, this.guideCyan[0], this.guideCyan[1], this.guideCyan[2], 1.0F, 0.85F * var6);
         var2.rect(var3, var4 + var8, var5, 1.0F * var6, 0.2F, 0.24F, 0.3F, 0.85F);
         return var4 + var8 + 16.0F * var6;
      } else if (var7 == 1) {
         if (this.guideWantsIcon(var1)) {
            // v6.0: icon tile left, wrapped text right
            GuideData.IconDraw var9 = GuideData.iconDraw(var1.icon);
            float var10 = GUIDE_TILE * var6;
            this.drawGuideIconTile(var2, var3, var4 + 2.0F * var6, var10, var9, var6);
            String[] var11 = SettingsLayout.wrap(var1.text, var5 - var10 - 12.0F * var6, 0.76F * var6);
            float var12 = var4 + 2.0F * var6;

            for (String var13 : var11) {
               var2.text(var3 + var10 + 12.0F * var6, var12, var13, this.guideSoft[0], this.guideSoft[1], this.guideSoft[2], 0.96F, 0.76F * var6);
               var12 += 16.0F * var6;
            }

            return var4 + Math.max(var10 + 4.0F * var6, var12 - var4) + 12.0F * var6;
         } else {
            String[] var14 = SettingsLayout.wrap(var1.text, var5, 0.78F * var6);

            for (String var15 : var14) {
               var2.text(var3, var4, var15, this.guideSoft[0], this.guideSoft[1], this.guideSoft[2], 0.96F, 0.78F * var6);
               var4 += 17.0F * var6;
            }

            return var4 + 10.0F * var6;
         }
      } else if (var7 == 2) {
         var2.text(var3, var4 + 2.0F * var6, var1.label, this.guideAmber[0], this.guideAmber[1], this.guideAmber[2], 1.0F, 0.75F * var6);
         float var16 = var3 + 170.0F * var6;

         for (int var17 = 0; var17 < var1.actions.length && var17 < 7; var17++) {
            String var18;
            try {
               Keybinds.InputAction var19 = Keybinds.InputAction.valueOf(var1.actions[var17]);
               var18 = Keybinds.keyName(Keybinds.key(var19));
            } catch (Exception var22) {
               var18 = var1.actions[var17];
            }

            float var20 = (6.0F * (float)var18.length() + 14.0F) * var6;
            var2.rect(var16, var4, var20, 20.0F * var6, 0.13F, 0.17F, 0.23F, 0.95F);
            var2.rect(var16, var4, var20, 1.5F * var6, 0.3F, 0.36F, 0.45F, 0.9F);
            var2.textC(var16 + var20 / 2.0F, var4 + 5.0F * var6, var18, 0.95F, 0.97F, 1.0F, 1.0F, 0.72F * var6);
            var16 += var20 + 6.0F * var6;
         }

         return var4 + 30.0F * var6;
      } else if (var7 == 3) {
         // v6.0: compact card - 32-40 px icon tile left, title + desc + stat chips right
         GuideData.IconDraw var23 = GuideData.iconDraw(var1.icon);
         boolean var24 = this.guideWantsIcon(var1);
         float var25 = var24 ? GUIDE_TILE * var6 : 0.0F;
         float var26 = var24 ? var25 + 12.0F * var6 : 0.0F;
         String[] var27 = SettingsLayout.wrap(var1.desc, var5 - var26 - 10.0F * var6, 0.68F * var6);
         int var28 = Math.min(3, var27.length);
         float var29 = 24.0F * var6 + (float)var28 * 15.0F * var6 + 22.0F * var6;
         var29 = Math.max(var29, GUIDE_TILE * var6 + 18.0F * var6);
         var2.chamferPanel(var3, var4, var5, var29, 6.0F * var6, false);
         if (var24) {
            this.drawGuideIconTile(var2, var3 + 10.0F * var6, var4 + (var29 - GUIDE_TILE * var6) / 2.0F, var25, var23, var6);
         }

         var2.text(var3 + var26 + 10.0F * var6, var4 + 9.0F * var6, var1.title, this.guideAmber[0], this.guideAmber[1], this.guideAmber[2], 1.0F, 0.85F * var6);

         for (int var30 = 0; var30 < var28; var30++) {
            var2.text(
               var3 + var26 + 10.0F * var6,
               var4 + (26.0F + (float)var30 * 15.0F) * var6,
               var27[var30],
               this.guideSoft[0],
               this.guideSoft[1],
               this.guideSoft[2],
               0.95F,
               0.68F * var6
            );
         }

         float var31 = var3 + var26 + 10.0F * var6;

         for (int var32 = 0; var32 < var1.stats.length; var32++) {
            float var33 = (6.0F * (float)var1.stats[var32].length() + 12.0F) * var6;
            var2.rect(var31, var4 + var29 - 18.0F * var6, var33, 13.0F * var6, 0.1F, 0.24F, 0.26F, 0.95F);
            var2.text(var31 + 6.0F * var6, var4 + var29 - 15.0F * var6, var1.stats[var32], this.guideCyan[0], this.guideCyan[1], this.guideCyan[2], 1.0F, 0.6F * var6);
            var31 += var33 + 6.0F * var6;
         }

         return var4 + var29 + 10.0F * var6;
      } else if (var7 == 4) {
         // v6.0: bestiary card - colored badge tile (amber "B" bosses) + meters
         GuideData.IconDraw var34 = GuideData.mobIconDraw(var1.title, var1.tag);
         float var35 = 92.0F * var6;
         var2.chamferPanel(var3, var4, var5, var35, 6.0F * var6, false);
         this.drawGuideBadge(var2, var3 + 10.0F * var6, var4 + 10.0F * var6, GUIDE_TILE * var6, var34, var6);
         float var36 = var3 + 60.0F * var6;
         var2.text(var36, var4 + 8.0F * var6, var1.title, this.guideAmber[0], this.guideAmber[1], this.guideAmber[2], 1.0F, 0.85F * var6);
         float var37 = (6.0F * (float)var1.tag.length() + 12.0F) * var6;
         var2.rect(var36, var4 + 24.0F * var6, var37, 12.0F * var6, var34.color[0] * 0.16F, var34.color[1] * 0.16F, var34.color[2] * 0.16F, 0.95F);
         var2.text(var36 + 6.0F * var6, var4 + 27.0F * var6, var1.tag, var34.color[0], var34.color[1], var34.color[2], 1.0F, 0.58F * var6);
         var2.meter(var36, var4 + 42.0F * var6, 110.0F * var6, 7.0F * var6, Math.min(1.0F, (float)var1.hp / 5000.0F), Ui2D.HAZARD);
         var2.text(var36 + 118.0F * var6, var4 + 40.0F * var6, "HP " + var1.hp, this.guideSoft[0], this.guideSoft[1], this.guideSoft[2], 1.0F, 0.62F * var6);
         var2.meter(var36, var4 + 55.0F * var6, 110.0F * var6, 7.0F * var6, Math.min(1.0F, (float)var1.dmg / 12.0F), this.guideAmber);
         var2.text(var36 + 118.0F * var6, var4 + 53.0F * var6, "DMG " + var1.dmg, this.guideSoft[0], this.guideSoft[1], this.guideSoft[2], 1.0F, 0.62F * var6);
         var2.meter(var36, var4 + 68.0F * var6, 110.0F * var6, 7.0F * var6, Math.min(1.0F, (float)var1.poise / 320.0F), this.guideCyan);
         var2.text(var36 + 118.0F * var6, var4 + 66.0F * var6, "POISE " + var1.poise, this.guideSoft[0], this.guideSoft[1], this.guideSoft[2], 1.0F, 0.62F * var6);
         String[] var38 = SettingsLayout.wrap(var1.desc, var5 - 60.0F * var6 - 200.0F * var6, 0.66F * var6);
         float var39 = var36 + 200.0F * var6;

         for (int var40 = 0; var40 < Math.min(4, var38.length); var40++) {
            var2.text(var39, var4 + (42.0F + (float)var40 * 15.0F) * var6, var38[var40], this.guideSoft[0], this.guideSoft[1], this.guideSoft[2], 0.95F, 0.66F * var6);
         }

         return var4 + var35 + 10.0F * var6;
      } else {
         return var4 + var1.gap * var6;
      }
   }

   private void clickGuide(float var1, float var2) {
      float var3 = this.guideScale();
      float var4 = ((float)this.w - GUIDE_W * var3) / 2.0F;
      float var5 = ((float)this.h - GUIDE_H * var3) / 2.0F;
      java.util.List<GuideData.Topic> var6 = this.guideTopics();
      int var7 = var6.size();
      int var8 = Math.max(1, (var7 + 1) / 2);

      for (int var9 = 0; var9 < var7; var9++) {
         float var10 = var4 + (GUIDE_SIDE_X + (float)(var9 / var8) * (GUIDE_TOPIC_W + 8.0F)) * var3;
         float var11 = var5 + (GUIDE_TOPICS_Y + (float)(var9 % var8) * GUIDE_TOPIC_PITCH) * var3;
         if (var11 + GUIDE_TOPIC_H * var3 > var5 + (GUIDE_H - 66.0F) * var3) {
            break;
         }

         if (var1 > var10 && var1 < var10 + GUIDE_TOPIC_W * var3 && var2 > var11 && var2 < var11 + GUIDE_TOPIC_H * var3) {
            this.guideTopic = var9;
            this.codexScroll = 0;
            return;
         }
      }

      float var12 = var5 + (GUIDE_H - 56.0F) * var3;
      if (var1 > var4 + GUIDE_SIDE_X * var3 && var1 < var4 + GUIDE_SIDE_W * var3 && var2 > var12 && var2 < var12 + 40.0F * var3) {
         this.page = Menu.Page.MAIN;
      }
   }

   private FlexNode buildRebind() {
      FlexNode var1 = FlexNode.column("rebind").pad(18.0F).gap(8.0F);
      FlexNode var2 = FlexNode.text("rebind.title", "REBIND KEYS", this.uiScale() * 1.25F);
      var2.style = "title";
      var1.add(var2);
      FlexNode var3 = FlexNode.text("rebind.hint", "CLICK A KEY BADGE, THEN PRESS A NEW KEY. ESC CANCELS. DUPLICATE KEYS ARE FLAGGED.", this.uiScale() * 0.7F);
      var3.style = "hint";
      var1.add(var3);
      FlexNode var4 = FlexNode.column("rebind.list").gap(5.0F).setGrow(1.0F);
      var4.style = "panel";
      var4.scrollable = true;
      ArrayList var5 = new ArrayList();

      for (Keybinds.InputAction var7 : Keybinds.conflicts()) {
         var5.add(var7.name());
      }

      for (Keybinds.InputAction var9 : Keybinds.InputAction.values()) {
         FlexNode var10 = FlexNode.row("rebind.row." + var9.name()).gap(10.0F);
         FlexNode var11 = FlexNode.text("rebind.label." + var9.name(), var9.display, this.uiScale() * 0.8F).setGrow(1.0F);
         var10.add(var11);
         String var12 = Keybinds.keyName(Keybinds.key(var9));
         FlexNode var13 = FlexNode.text(
               "rebind.key." + var9.name(), this.rebindAction != null && this.rebindAction.equals(var9.name()) ? "PRESS KEY" : var12, this.uiScale() * 0.8F
            )
            .basis(110.0F);
         var13.style = var5.contains(var9.name()) ? "conflict" : "key";
         var10.add(var13);
         var4.add(var10);
      }

      var1.add(var4);
      FlexNode var15 = FlexNode.row("rebind.footer").gap(10.0F);
      var15.add(this.rowButtonNode("rebind.reset", "RESET TO DEFAULTS", this.uiScale(), 260.0F));
      var15.add(this.rowButtonNode("rebind.back", "BACK", this.uiScale(), 140.0F));
      var1.add(var15);
      return var1;
   }

   private String[][] guideBody(int var1) {
      return switch (Math.floorMod(var1, GUIDE_TOPICS.length)) {
         case 0 -> new String[][]{
         {"h", "HOW TO SURVIVE THE STRATA"},
         {"p", "MINE ORE, CRUSH IT, SMELT IT, FORGE TOOLS. NIGHTS SPAWN HUSKS - SLAY THEM FOR XP. QUESTS ON THE TOP RIGHT LEVEL YOU UP AND LEVELS HEAL YOU."},
         {"h", "MOVEMENT"},
         {
               "p",
               "FORWARD/BACK/LEFT/RIGHT MOVE. JUMP JUMPS (1.27 BLOCKS). SPRINT HOLDS LEFT_SHIFT (RIGHT_SHIFT ALSO WORKS). SNEAK CROUCHES. DODGE GIVES I-FRAMES. FLY IS CREATIVE-ONLY (SHIFT DESCENDS WHILE FLYING)."
         },
         {"h", "COMBAT"},
         {
               "p",
               "ATTACK (LEFT MOUSE) MINES AND FIGHTS. USE (RIGHT MOUSE) PLACES AND OPERATES MACHINES. CRITS: FALLING STRIKES OR SPRINT STRIKES DEAL 1.75X. STAGGERED MOBS TAKE 1.5X RIPOSTE DAMAGE."
         }
      };
         case 1 -> new String[][]{
         {"h", "EVERY CONTROL, ONE PLACE"},
         {
               "p",
               "THE CONTROLS SCREEN LISTS EVERY LIVE BIND. PRESS ESC TO OPEN THE MENU, CHOOSE CONTROLS, THEN REBIND KEYS TO REMAP ANYTHING - THE SAME TABLE PERSISTS TO CONTROLS.JSON."
         },
         {"p", "DEFAULTS ARE LINUX-SAFE: NO CTRL CHORDS ANYWHERE, SO IBUS/FCTITX IME USERS NEVER LOSE A KEY."},
         {"p", "DEBUG: F3 PERF OVERLAY, F4 PROFILER GRAPHS, F9 PERF DUMP, F10 DEBUG VIEW, F2 SCREENSHOT, F11 FULLSCREEN, F1 HIDE HUD."}
      };
         case 2 -> liveRegionBody != null && liveRegionBody.length > 0
         ? liveRegionBody
         : new String[][]{
            {"h", "CURRENT REGION + STRATA"},
            {
                  "p",
                  "THE HUD TOP-RIGHT BADGE SHOWS THE STRATUM YOU ARE STANDING IN: S1 SPILLWAY SHELF, S2 SLAG FOUNDRY + BASALT QUARRY, S3 ABYSSAL TRENCH, S4 CLOUD SPIRE, S5 RIFT STRATA."
            },
            {"p", "EACH STRATUM HAS ITS OWN LANDFORM CHARACTER, FAUNA AND LANDMARKS - CROSS THE TRANSITION BELTS TO SEE THE WORLD CHANGE."}
         };
         case 3 -> new String[][]{
         {"h", "THE STRATA"},
         {
               "p",
               "THE WORLD IS FOUR STRATA STACKED DOWNWARD: THE OVERGROWN SHELF, THE SLAG FOUNDRY BASIN, THE ABYSSAL TRENCH AND THE CLOUDED SPIRE CROWN. EACH HOLDS A HERO LANDMARK, MEDIUM POIS AND RUIN SCATTER."
         },
         {"p", "TERRAIN IS FRACTIONAL: BLOCKS SIT AT EIGHTH-BLOCK HEIGHTS. STEP ASSIST CLIMBS THE FINE STEPS."},
         {"p", "STRUCTURAL PHYSICS ARE REAL: LONG CANTILEVERS STRAIN, WARN AND COLLAPSE. BUILD WITH PILLARS."}
      };
         case 4 -> new String[][]{
         {"h", "ENEMIES"},
         {
               "p",
               "MOSS STALKERS PROWL THE GREEN STRATA. GLOOM LURKERS HAUNT TRUE DARK. SLAG HOUNDS RUN THE FORGE COUNTRY IN PACKS. KILN WARDENS GUARD THE DEEP KILNS. RUSTED SCUTTLERS CHEW CABLES. CONDUIT EELS HAUNT THE FLOODED SHELF."
         },
         {"h", "BOSSES"},
         {
               "p",
               "THE BRAMBLE SENTINEL SEALS THE AQUEDUCT RELAY. VALKOR, THE IRON COLOSSUS, GUARDS THE BLAST HALL. THE ABYSSAL LEVIATHAN OPHIR RULES THE SHELF SEA. SOLIS ZERO WAITS AT THE SUNDERED PEAK. THE HUD BOSS LOCATOR POINTS THE TRUE BEARING + DISTANCE + ELEVATION."
         }
      };
         case 5 -> new String[][]{
         {"h", "THE PRODUCTION LINE"},
         {"p", "MINE ORE, FEED THE ORE CRUSHER, THEN THE THERMAL SMELTER, THEN THE BLAST FURNACE. FORGE TOOLS AND WEAPONS AT THE WORKBENCH."},
         {"h", "POWER"},
         {
               "p",
               "WATERWHEEL GENERATORS NEED A WATER HEAD ABOVE. DYNAMO CORES BURN FUEL. CAPACITOR BANKS BUFFER. RELAY PYLONS CARRY POWER ACROSS DISTANCE. MACHINES LINK BY PROXIMITY."
         },
         {"h", "THE MACHINE PANEL (G7)"},
         {
               "p",
               "RIGHT-CLICK ANY GRID MACHINE TO OPEN ITS SERVICE PANEL: LIVE POWER STATUS, INPUT + OUTPUT BUFFERS, RECIPE PROGRESS AND THE MACHINE'S OWN OPERATING INSTRUCTIONS. KEY 1 LOADS THE HELD ITEM, KEY 2 EXTRACTS THE OUTPUT, E OR ESC CLOSES."
         },
         {"p", "MACHINE STATES: HOLLOW SQUARE = EMPTY FEED. FILLED SQUARE = CLOG. SAGGING WAVE = LOW VOLTAGE. RED BURST = OVERHEAT."}
      };
         case 6 -> new String[][]{
         {"h", "NON-CUBE SHAPES"},
         {
               "p",
               "HOLD A BUILDING BLOCK AND CYCLE ITS FORM: FULL CUBE, HALF SLAB, QUARTER PLATE, STAIR, SLOPE 45, SLOPE CORNER, CHAMFER, COLUMN, GIRDER, CORBEL ARCH, CHANNEL, TRIM EDGE. ROTATE TURNS THE HELD SHAPE."
         },
         {"p", "SHAPED CELLS NEVER CULL NEIGHBOR FACES, SUPPORT WALK-UP COLLISION AND FIT THE RAYCAST SELECTION BOX."}
      };
         case 7 -> new String[][]{
         {"h", "THE LIGHT LAW"},
         {"p", "FIRE LETS YOU SEE. CURRENT KEEPS YOU SAFE. EVERY WATT YOU DRAW IS BORROWED FROM THE DARK."},
         {
               "p",
               "UNPOWERED PLAYER LIGHT (TORCH, LANTERN, SCONCE) ONLY ILLUMINATES. GRID-FED LAMPS AT LIGHT 12+ UNSUPPRESS GLOOM SPAWNS, STRIP GLOOM ARMOR AND BURN GLOOM MOBS."
         },
         {"p", "NIGHT DEBT RISES WITH DELIVERED WATTS; THE OSCILLOSCOPE'S RESIDUAL TRACE TRACKS IT. GLOOM TIDES GATHER ON THE FRONTIER."}
      };
         case 8 -> new String[][]{
         {"h", "TEMPLATES"},
         {
               "p",
               "THE TEMPLATE MANAGER SAVES AND REPLAYS REGIONS WITH SHAPES AND MACHINES. LOAD A TEMPLATE, A GHOST FOLLOWS THE CURSOR, ROTATE SPINS IT, RIGHT-CLICK STAMPS, UNDO REVERTS."
         },
         {"p", "BUILT-INS: HYDRO POWER STATION, FOUNDRY SMELTER BAY, PERIMETER FLOODLIGHT TOWER, STARTER WORKSHOP."}
      };
         case 9 -> new String[][]{
         {"h", "COMMAND CATALOG"},
         {
               "p",
               "THE CONSOLE OPENS WITH T OR /. TYPE / AND THE LIVE AUTOCOMPLETE LISTS EVERY SUBCOMMAND, MOB, BOSS, STRUCTURE AND BLOCK ID. TAB COMPLETES. UP/DOWN WALK HISTORY."
         },
         {
               "p",
               "CORE: SPAWN, PLACE, GIVE, UNDO, BOSS, GPU, PERF, TP. LEGACY: STAMP, LOCATE, PRESET, TEMPLATE, KEYBIND, DIFFICULTY, TONE, POWER, MACHINE, BREAKER."
         }
      };
         default -> new String[][]{
         {"h", "COMMAND CATALOG"},
         {
               "p",
               "THE CONSOLE OPENS WITH T OR /. TYPE / AND THE LIVE AUTOCOMPLETE LISTS EVERY SUBCOMMAND, MOB, BOSS, STRUCTURE AND BLOCK ID. TAB COMPLETES. UP/DOWN WALK HISTORY."
         }
      };
      };
   }

   public void key(int var1) {
      if (var1 == 259) {
         this.type(8);
      }

      // v6.0: PageUp / PageDown turn guide pages (560 guide-px per turn)
      if (this.page == Menu.Page.GUIDE) {
         if (var1 == 266) {
            this.guidePage(-1);
         } else if (var1 == 267) {
            this.guidePage(1);
         }
      }
   }

   public void render(int var1, int var2) {
      this.w = var1;
      this.h = var2;
      Hud var3 = this.hud;
      var3.ui.begin(var1, var2);
      float var4 = this.uiScale();
      var3.ui.rect(0.0F, 0.0F, (float)var1, (float)var2, 0.02F, 0.03F, 0.06F, 0.62F);
      if (this.page == Menu.Page.GUIDE) {
         this.renderGuide(var4);
      } else if (this.page == Menu.Page.REBIND || this.page == Menu.Page.CONTROLS || this.page == Menu.Page.MAIN) {
         this.tree = this.buildTree(var1, var2, this.page);
         FlexLayout.layout(this.tree, (float)var1, (float)var2);
         this.drawNode(this.tree, var3, var4);
      } else if (this.page == Menu.Page.GRAPHICS) {
         this.renderSettingsPanel(var4);
      } else {
         this.renderSettingsPanel(var4);
      }

      var3.ui.end();
   }

   private void drawNode(FlexNode var1, Hud var2, float var3) {
      boolean var4 = !var1.id.isEmpty() && var1.hits((float)this.mx, (float)this.my);
      String var5 = var1.style;
      switch (var5) {
         case "button":
            boolean var8 = "main.quit".equals(var1.id);
            float var9 = Math.max(var1.h, 26.0F * Math.max(1.0F, var3 * 0.9F));
            var2.ui.plate(var1.x, var1.y, var1.w, var9, 4.0F);
            if (var8) {
               var2.ui.hazardStripes(var1.x + var1.w - 40.0F, var1.y + var9 - 5.0F, 34.0F, 4.0F);
            }

            if (var4) {
               var2.ui.voltageRail(var1.x + 3.0F, var1.y + 3.0F, Math.min(20.0F, var9 - 6.0F));
            }

            float[] var10 = var8 ? Ui2D.HAZARD : (var4 ? Ui2D.VOLTAGE : Ui2D.CERAMIC);
            if (var1.text) {
               for (int var18 = 0; var18 < var1.lines.size(); var18++) {
                  var2.ui
                     .textC(
                        var1.x + var1.w / 2.0F,
                        var1.y + (float)var18 * FlexLayout.lineHeight(var1.scale) + 3.0F,
                        var1.lines.get(var18),
                        var10[0],
                        var10[1],
                        var10[2],
                        1.0F,
                        var1.scale
                     );
               }
            }

            return;
         case "title":
            for (int var17 = 0; var17 < var1.lines.size(); var17++) {
               var2.ui
                  .text(
                     var1.x,
                     var1.y + (float)var17 * FlexLayout.lineHeight(var1.scale) + 2.0F,
                     var1.lines.get(var17),
                     Ui2D.VOLTAGE[0],
                     Ui2D.VOLTAGE[1],
                     Ui2D.VOLTAGE[2],
                     1.0F,
                     var1.scale
                  );
            }

            return;
         case "hint":
            for (int var16 = 0; var16 < var1.lines.size(); var16++) {
               var2.ui
                  .text(var1.x, var1.y + (float)var16 * FlexLayout.lineHeight(var1.scale) + 2.0F, var1.lines.get(var16), 0.55F, 0.62F, 0.74F, 0.95F, var1.scale);
            }

            return;
         case "key":
         case "conflict":
            boolean var11 = var1.id.contains(".key.") && this.rebindAction != null && var1.id.endsWith(this.rebindAction);
            float[] var12 = var1.style.equals("conflict") ? Ui2D.HAZARD : (var11 ? new float[]{0.5F, 0.4F, 0.2F} : new float[]{0.16F, 0.2F, 0.26F});
            var2.ui.rect(var1.x - 3.0F, var1.y - 1.0F, var1.w + 6.0F, var1.h, var12[0], var12[1], var12[2], 0.95F);
            var2.ui.rect(var1.x - 3.0F, var1.y - 1.0F, var1.w + 6.0F, 1.0F, 0.28F, 0.3F, 0.34F, 0.9F);

            for (int var20 = 0; var20 < var1.lines.size(); var20++) {
               var2.ui
                  .textC(
                     var1.x + var1.w / 2.0F,
                     var1.y + (float)var20 * FlexLayout.lineHeight(var1.scale) + 2.0F,
                     var1.lines.get(var20),
                     var1.style.equals("conflict") ? 1.0F : 0.9F,
                     var1.style.equals("conflict") ? 0.85F : 0.94F,
                     var1.style.equals("conflict") ? 0.4F : 1.0F,
                     1.0F,
                     var1.scale
                  );
            }

            return;
         default:
            if (!var1.text) {
               if ("panel".equals(var1.style)) {
                  var2.ui.plate(var1.x, var1.y, var1.w, var1.h, 6.0F);
                  if (var1.scrollable) {
                     var2.ui.flush();
                     GL45C.glEnable(3089);
                     GL45C.glScissor((int)var1.x, (int)((float)this.h - var1.y - var1.h), (int)var1.w, (int)var1.h);
                  }
               }

               float var13 = var1.scrollable ? this.scrollOffset(var1) : 0.0F;

               for (FlexNode var15 : var1.children) {
                  if (var1.scrollable) {
                     this.drawScrolled(var15, var2, var13);
                  } else {
                     this.drawNode(var15, var2, var3);
                  }
               }

               if ("panel".equals(var1.style) && var1.scrollable) {
                  var2.ui.flush();
                  GL45C.glDisable(3089);
               }
            } else {
               for (int var19 = 0; var19 < var1.lines.size(); var19++) {
                  var2.ui
                     .text(
                        var1.x, var1.y + (float)var19 * FlexLayout.lineHeight(var1.scale) + 2.0F, var1.lines.get(var19), 0.86F, 0.9F, 0.96F, 0.96F, var1.scale
                     );
               }
            }
      }
   }

   private float scrollOffset(FlexNode var1) {
      return this.page == Menu.Page.REBIND && "rebind.list".equals(var1.id) ? (float)(-this.rebindScroll) : (float)(-this.codexScroll);
   }

   private void drawScrolled(FlexNode var1, Hud var2, float var3) {
      float var4 = var1.y;
      var1.y += var3;
      if (!(var1.y + var1.h < 0.0F) && !(var1.y > (float)this.h)) {
         this.drawNode(var1, var2, 1.0F);
         var1.y = var4;
      } else {
         var1.y = var4;
      }
   }

   private List<Menu.Entry> settingsEntries() {
      Renderer.Rtx var1 = this.renderer != null ? this.renderer.rtx : new Renderer.Rtx();
      ArrayList var2 = new ArrayList();
      switch (this.settingsTab) {
         case 0:
            var2.add(
               new Menu.Entry(
                  SettingsLayout.Row.info(
                     "ACTIVE GPU",
                     this.renderer != null
                        ? this.renderer.gpuName
                           + " | "
                           + this.renderer.glVendor
                           + " | "
                           + this.renderer.glVersion
                           + (GpuPrefs.looksIntegrated(this.renderer.gpuName) ? " | [!] INTEGRATED ADAPTER - SWITCH BELOW OR USE THE STRATA LAUNCHER" : "")
                        : "HEADLESS PANEL (no GPU)"
                  ),
                  null,
                  null,
                  null
               )
            );
            var2.add(
               new Menu.Entry(
                  SettingsLayout.Row.info(
                     "PREFERRED GPU (WINDOWS)",
                     "Windows hybrid systems only. On LINUX FEDORA / hybrid laptops use the LINUX GPU MODE toggle below (DRI_PRIME=1 or the NVIDIA PRIME offload - applied on restart)."
                  ),
                  null,
                  null,
                  null
               )
            );
            var2.add(
               new Menu.Entry(
                  SettingsLayout.Row.segment(
                     "PREFERRED GPU",
                     "Windows hybrid systems: which adapter the game gets on the NEXT launch. High Performance = the discrete RTX/AMD part.",
                     new String[]{"DEFAULT", "POWER SAVE", "HIGH PERF"},
                     gpuPrefIdx()
                  ),
                  var1x -> this.host.setGpuPref(gpuPrefValues()[var1x]),
                  null,
                  null
               )
            );
            // ROUND 10: the LINUX GPU toggle the settings menu never had -
            // previously three help rows told the player to go set env vars
            // by hand. The mode is saved and injected into the restart child
            // process (see Main.gpuRestart); the ACTIVE GPU row above shows
            // which adapter the driver actually picked.
            var2.add(
               new Menu.Entry(
                  SettingsLayout.Row.segment(
                     "LINUX GPU MODE",
                     "Linux/hybrid laptops: which GPU the game gets on the NEXT launch. NVIDIA OFFLOAD relaunches with __NV_PRIME_RENDER_OFFLOAD=1 + __GLX_VENDOR_LIBRARY_NAME=nvidia (the RTX part); DRI_PRIME 1 uses the Mesa hybrid default. Applied by APPLY GPU PREFERENCE below."
                     + (GpuPrefs.loadLinux().activeInCurrentProcess() ? " [RUNNING WITH THIS MODE NOW]" : ""),
                     new String[]{"DEFAULT", "DRI_PRIME 1", "NVIDIA OFFLOAD"},
                     GpuPrefs.loadLinux().ordinal()
                  ),
                  var1x -> {
                     GpuPrefs.LinuxGpu var2x = GpuPrefs.LinuxGpu.values()[var1x];
                     GpuPrefs.saveLinux(var2x);
                     this.host.toastMsg("LINUX GPU MODE SAVED - " + var2x.label() + " (PRESS APPLY GPU PREFERENCE TO RESTART)");
                  },
                  null,
                  null
               )
            );
            var2.add(
               new Menu.Entry(
                  SettingsLayout.Row.action("APPLY GPU PREFERENCE", "Saves the preference (Windows registry pref / Linux GPU mode) and relaunches the game with it (the session saves first)."), null, () -> {
                     if (!this.host.gpuRestart()) {
                        this.host.toastMsg("GPU PREFERENCE SAVED - RESTART THE GAME TO APPLY");
                     }
                  }, null
               )
            );
            var2.add(
               new Menu.Entry(
                  SettingsLayout.Row.segment(
                     "QUALITY PRESET",
                     "Overall graphics tier. Stepping down sheds RTGI, POM and SSR before resolution and distance. Your manual choice is never auto-lowered.",
                     new String[]{"LOW", "MEDIUM", "HIGH", "ULTRA"},
                     Settings.get().presetIdx()
                  ),
                  var1x -> {
                     Settings.get().applyPreset(Settings.PRESETS[var1x]);
                     Settings.get().markUserPreset();
                     Settings.get().poll(this.renderer);
                  },
                  null,
                  null
               )
            );
            int var3 = (int)Settings.get().num("aspectIdx", 0.0);
            int var4 = Math.clamp((long)var3, 0, ASPECTS.length - 1);
            String[] var5 = resOptions(var4);
            int var6 = (int)Settings.get().num("winW", (double)this.w);
            int var7 = (int)Settings.get().num("winH", (double)this.h);
            int var8 = -1;

            for (int var9 = 0; var9 < RES_W[var4].length; var9++) {
               if (RES_W[var4][var9] == var6 && RES_H[var4][var9] == var7) {
                  var8 = var9;
                  break;
               }
            }

            int var10 = var8 < 0 ? 0 : var8;
            var2.add(
               new Menu.Entry(
                  SettingsLayout.Row.segment(
                     "WINDOW ASPECT", "Monitor-native, or letter the window to a fixed ratio (16:9, 16:10, 21:9 ultrawide, 4:3 retro).", ASPECTS, var4
                  ),
                  var0 -> Settings.get().setNum("aspectIdx", (double)var0),
                  null,
                  null
               )
            );
            var2.add(
               new Menu.Entry(
                  SettingsLayout.Row.segment(
                     "RESOLUTION",
                     "Window size in pixels (at least Full HD 1920x1080 when the monitor allows it). Applies immediately + persists.",
                     var5,
                     var10
                  ),
                  var2x -> {
                     if (var2x < RES_W[var4].length) {
                        this.host.applyWindowMode(RES_W[var4][var2x], RES_H[var4][var2x]);
                     }
                  },
                  null,
                  null
               )
            );
            var2.add(
               new Menu.Entry(
                  SettingsLayout.Row.segment(
                     "RENDER SCALE",
                     "Internal resolution, FSR1-upscaled to the window. 77% is the sweet spot on weak GPUs.",
                     new String[]{"50%", "67%", "77%", "100%"},
                     renderScaleIdx(var1.renderScale)
                  ),
                  var2x -> {
                     int[] var3x = new int[]{50, 67, 77, 100};
                     var1.renderScale = var3x[var2x];
                     Settings.get().setScalePct(var3x[var2x]);
                     this.renderer.requestResize();
                  },
                  null,
                  null
               )
            );
            var2.add(
               new Menu.Entry(
                  SettingsLayout.Row.segment(
                     "GLOBAL ILLUM (RTX)",
                     "One-bounce voxel global illumination (indirect light) plus its edge-aware denoiser. Needs OpenGL 4.5+ (Mesa RADV/Intel or the NVIDIA driver); auto-OFF on software GL.",
                     new String[]{"OFF", "LOW", "HIGH"},
                     var1.gi
                  ),
                  var1x -> {
                     var1.gi = var1x;
                     Settings.get().setBool("rtgi", var1x > 0);
                     Settings.get().poll(this.renderer);
                  },
                  null,
                  null
               )
            );
            var2.add(
               new Menu.Entry(
                  SettingsLayout.Row.toggle("RT SHADOWS", "Ray-traced soft sun shadows (voxel DDA rays through the cascades).", var1.shadows),
                  null,
                  () -> {
                     var1.shadows = !var1.shadows;
                     Settings.get().setBool("shadows", var1.shadows);
                  },
                  null
               )
            );
            var2.add(
               new Menu.Entry(
                  SettingsLayout.Row.toggle("SSR", "Screen-space reflections on water and glass.", var1.ssr), null, () -> {
                     var1.ssr = !var1.ssr;
                     Settings.get().setBool("ssr", var1.ssr);
                  }, null
               )
            );
            var2.add(
               new Menu.Entry(
                  SettingsLayout.Row.toggle("DENOISER", "Edge-aware spatial filter smoothing the GI; costs a post pass.", var1.denoise),
                  null,
                  () -> {
                     var1.denoise = !var1.denoise;
                     Settings.get().setBool("denoise", var1.denoise);
                  },
                  null
               )
            );
            var2.add(
               new Menu.Entry(
                  SettingsLayout.Row.toggle("SHARPEN", "Contrast-adaptive sharpening after the upscale.", var1.sharpen),
                  null,
                  () -> {
                     var1.sharpen = !var1.sharpen;
                     Settings.get().setBool("sharpen", var1.sharpen);
                  },
                  null
               )
            );
            var2.add(
               new Menu.Entry(
                  SettingsLayout.Row.toggle(
                     "TAA", "Temporal anti-aliasing (sub-pixel jitter + history blend). Turn OFF if the image swims or you prefer raw pixels.", var1.taa
                  ),
                  null,
                  () -> {
                     var1.taa = !var1.taa;
                     Settings.get().setBool("taa", var1.taa);
                  },
                  null
               )
            );
            var2.add(
               new Menu.Entry(
                  SettingsLayout.Row.toggle("AMBIENT OCCLUSION", "Screen-space AO pass. Subtle contact shadows in corners.", var1.gtao),
                  null,
                  () -> {
                     var1.gtao = !var1.gtao;
                     Settings.get().setBool("gtao", var1.gtao);
                  },
                  null
               )
            );
            var2.add(
               new Menu.Entry(
                  SettingsLayout.Row.segment(
                     "BLOOM",
                     "Glow around emissive and strongly lit surfaces. OFF / LOW / HIGH glow strength.",
                     new String[]{"OFF", "LOW", "HIGH"},
                     !var1.bloom ? 0 : (var1.bloomHigh ? 2 : 1)
                  ),
                  var2x -> {
                     var1.bloom = var2x > 0;
                     var1.bloomHigh = var2x == 2;
                     Settings.get().setBool("bloom", var1.bloom);
                     Settings.get().setBool("bloomHigh", var1.bloomHigh);
                  },
                  null,
                  null
               )
            );
            var2.add(
               new Menu.Entry(
                  SettingsLayout.Row.toggle("FOG", "Distance and underwater fog.", var1.fog),
                  null,
                  () -> {
                     var1.fog = !var1.fog;
                     // STRATA 1.0: persists (used to silently revert every boot)
                     Settings.get().setBool("fog", var1.fog);
                  },
                  null
               )
            );
            var2.add(
               new Menu.Entry(
                  SettingsLayout.Row.toggle("VIGNETTE", "Subtle screen edge darkening.", var1.vignette),
                  null,
                  () -> {
                     var1.vignette = !var1.vignette;
                     Settings.get().setBool("vignette", var1.vignette);
                  },
                  null
               )
            );
            var2.add(
               new Menu.Entry(
                  SettingsLayout.Row.toggle("DARK-OUT BLIND", "Accessibility: the blind flash dims the screen instead of a white flash.", var1.darkOut),
                  null,
                  () -> {
                     var1.darkOut = !var1.darkOut;
                     Settings.get().setBool("darkOut", var1.darkOut);
                  },
                  null
               )
            );
            // v5.9.1: RTX / GPU help, readable IN GAME (the user asked for Linux
            // Fedora instructions directly in the settings screen).
            var2.add(
               new Menu.Entry(
                  SettingsLayout.Row.info(
                     "RTX + GPU HELP - WHAT RTX MEANS HERE",
                     "RTX/RTGI = voxel-DDA ray traced GLOBAL ILLUM in a compute shader. No NVIDIA-only hardware needed: any GPU with OpenGL 4.5+ works (AMD/Intel via Mesa, NVIDIA via the proprietary driver)."
                  ),
                  null,
                  null,
                  null
               )
            );
            var2.add(
               new Menu.Entry(
                  SettingsLayout.Row.info(
                     "RTX + GPU HELP - LINUX FEDORA: PICK THE DISCRETE GPU",
                     "AMD/Intel hybrid: launch with DRI_PRIME=1 (add it in front of the launch command, e.g. DRI_PRIME=1 ./play-linux-mac.sh). NVIDIA hybrid: __NV_PRIME_RENDER_OFFLOAD=1 __GLX_VENDOR_LIBRARY_NAME=nvidia ./play-linux-mac.sh. Desktop icon: copy the launcher and prefix the command line."
                  ),
                  null,
                  null,
                  null
               )
            );
            var2.add(
               new Menu.Entry(
                  SettingsLayout.Row.info(
                     "RTX + GPU HELP - IF GI STAYS OFF",
                     "If the ACTIVE GPU row shows llvmpipe/softpipe/swiftshader the game is on SOFTWARE GL: GI/SSR auto-disable and fps is low. Install mesa-vulkan-drivers + the discrete driver (dnf install akmod-nvidia xorg-x11-drv-nvidia), then check ACTIVE GPU again. Toggling GLOBAL ILLUM above to LOW/HIGH turns RTX on for the next frame."
                  ),
                  null,
                  null,
                  null
               )
            );
            var2.add(
               new Menu.Entry(
                  SettingsLayout.Row.toggle("VSYNC", "Cap frames to the monitor refresh (latency rises, power drops).", Settings.get().bool("vsync")),
                  null,
                  () -> this.host.setVsync(!Settings.get().bool("vsync")),
                  null
               )
            );
            var2.add(
               new Menu.Entry(
                  SettingsLayout.Row.slider(
                     "FIELD OF VIEW", "Camera FOV in degrees. 55 is narrow/tele, 110 is wide/fisheye.", 55.0F, 110.0F, (float)var1.fov, var1.fov + " DEG"
                  ),
                  null,
                  null,
                  var0 -> GameSettings.setAndApply("fov", var0)
               )
            );
            var2.add(
               new Menu.Entry(
                  SettingsLayout.Row.slider(
                     "EXPOSURE",
                     "HDR exposure before tone mapping. Raise for gloomy depths.",
                     0.3F,
                     3.0F,
                     var1.exposure,
                     String.format("%.2f EV", var1.exposure)
                  ),
                  null,
                  null,
                  var0 -> GameSettings.setAndApply("exposure", var0)
               )
            );
            break;
         case 1:
            var2.add(
               new Menu.Entry(
                  SettingsLayout.Row.slider(
                     "MASTER VOLUME",
                     "Bus gain applied to every spatial sound event. 0 mutes the world.",
                     0.0F,
                     1.0F,
                     this.audioBus().masterGain,
                     Math.round(this.audioBus().masterGain * 100.0F) + "%"
                  ),
                  null,
                  null,
                  var0 -> GameSettings.setAndApply("masterGain", var0)
               )
            );
            var2.add(
               new Menu.Entry(
                  SettingsLayout.Row.toggle("AUDIO DEBUG", "Print the ambient audio mix + listener state lines to the console.", this.audioBus().debug),
                  null,
                  () -> this.audioBus().debug = !this.audioBus().debug,
                  null
               )
            );
            break;
         case 2:
            var2.add(
               new Menu.Entry(
                  SettingsLayout.Row.slider(
                     "MOUSE SENSITIVITY",
                     "Look speed multiplier. 0.25 is precise, 3.0 is twitch.",
                     0.25F,
                     3.0F,
                     var1.sensMult,
                     String.format("%.2fX", var1.sensMult)
                  ),
                  null,
                  null,
                  var0 -> GameSettings.setAndApply("sens", var0)
               )
            );
            var2.add(
               new Menu.Entry(SettingsLayout.Row.toggle("INVERT Y", "Flip the vertical look axis (flight-sim style).", this.host.invertY()), null, () -> {
                  this.host.setInvertY(!this.host.invertY());
                  GameSettings.setAndApply("invertY", this.host.invertY());
               }, null)
            );
            var2.add(
               new Menu.Entry(
                  SettingsLayout.Row.toggle("STEP ASSIST", "Climb 1/8-block terrain steps smoothly (the O key toggles this in game).", this.host.stepAssist()),
                  null,
                  () -> {
                     this.host.setStepAssist(!this.host.stepAssist());
                     GameSettings.setAndApply("stepAssist", this.host.stepAssist());
                  },
                  null
               )
            );
            var2.add(
               new Menu.Entry(
                  SettingsLayout.Row.slider(
                     "FIELD OF VIEW", "Camera FOV in degrees (same slider as the GRAPHICS tab).", 55.0F, 110.0F, (float)var1.fov, var1.fov + " DEG"
                  ),
                  null,
                  null,
                  var0 -> GameSettings.setAndApply("fov", var0)
               )
            );
            var2.add(
               new Menu.Entry(
                  SettingsLayout.Row.action("REBIND KEYS", "Opens the full rebind page: click a badge, press a new key, ESC cancels."), null, () -> {
                     this.page = Menu.Page.REBIND;
                     this.rebindScroll = 0;
                  }, null
               )
            );
            break;
         default:
            var2.add(
               new Menu.Entry(
                  SettingsLayout.Row.segment(
                     "GAME MODE",
                     "Survival: hearts, timed mining, no flight. Creative: fly (F or double-tap SPACE) and instant break.",
                     new String[]{"SURVIVAL", "CREATIVE"},
                     this.host.creativeMode() ? 1 : 0
                  ),
                  var1x -> {
                     this.host.setGameMode(var1x == 1);
                     GameSettings.setAndApply("gamemode", var1x == 1);
                  },
                  null,
                  null
               )
            );
            var2.add(
               new Menu.Entry(
                  SettingsLayout.Row.slider(
                     "VIEW DISTANCE",
                     "Chunk radius kept generated around the player. Each step costs mesh + VRAM.",
                     2.0F,
                     16.0F,
                     (float)this.host.radius(),
                     this.host.radius() + " CH"
                  ),
                  null,
                  null,
                  var0 -> GameSettings.setAndApply("radius", var0)
               )
            );
            var2.add(
               new Menu.Entry(
                  SettingsLayout.Row.segment(
                     "TIME OF DAY",
                     "Sun position: drives light angle, color and the night spawns.",
                     new String[]{"DAWN", "NOON", "DUSK", "NIGHT"},
                     this.timeIdx
                  ),
                  var1x -> {
                     this.timeIdx = var1x;
                     this.host.setTime(new double[]{0.0, 0.25, 0.5, 0.75}[var1x]);
                     GameSettings.setAndApply("timeOfDay", new double[]{0.0, 0.25, 0.5, 0.75}[var1x]);
                  },
                  null,
                  null
               )
            );
            var2.add(
               new Menu.Entry(
                  SettingsLayout.Row.segment(
                     "AUTOSAVE",
                     "How often edited chunks + your position snapshot to the background save thread.",
                     new String[]{"30S", "60S", "120S", "OFF"},
                     this.autosaveIdx()
                  ),
                  var1x -> {
                     this.host.setAutosaveSec(new int[]{30, 60, 120, 0}[var1x]);
                     GameSettings.setAndApply("autosave", new int[]{30, 60, 120, 0}[var1x]);
                  },
                  null,
                  null
               )
            );
            var2.add(
               new Menu.Entry(
                  SettingsLayout.Row.textApply("WORLD SEED", "Type a seed then APPLY: empty means a random one. APPLY regenerates the world.", this.seedInput),
                  null,
                  null,
                  null
               )
            );
      }

      return var2;
   }

   private int autosaveIdx() {
      int var1 = this.host.autosaveSec();
      if (var1 == 30) {
         return 0;
      } else if (var1 == 60) {
         return 1;
      } else {
         return var1 == 120 ? 2 : 3;
      }
   }

   private static int gpuPrefIdx() {
      return switch (GpuPrefs.load()) {
         case POWER_SAVING -> 1;
         case HIGH_PERFORMANCE -> 2;
         default -> 0;
      };
   }

   private static int renderScaleIdx(int var0) {
      int[] var1 = new int[]{50, 67, 77, 100};

      for (int var2 = 0; var2 < var1.length; var2++) {
         if (var1[var2] == var0) {
            return var2;
         }
      }

      return 3;
   }

   private static GpuPrefs.Pref[] gpuPrefValues() {
      return new GpuPrefs.Pref[]{GpuPrefs.Pref.SYSTEM_DEFAULT, GpuPrefs.Pref.POWER_SAVING, GpuPrefs.Pref.HIGH_PERFORMANCE};
   }

   private AudioBus audioBus() {
      return this.host.audioBus();
   }

   private void renderSettingsPanel(float var1) {
      SettingsLayout var2 = SettingsLayout.of((float)this.w, (float)this.h);
      this.lastLayout = var2;
      this.lastSc = var1;
      List<Menu.Entry> var3 = this.settingsEntries();
      this.lastEntries = var3;
      ArrayList var4 = new ArrayList(var3.size());

      for (Menu.Entry var6 : var3) {
         var4.add(var6.row);
      }

      List var24 = SettingsLayout.layoutRows(var2, var4, var1);
      this.lastRowLayouts = var24;
      this.hud.ui.plate(var2.panelX, var2.panelY, var2.panelW, var2.panelH, 6.0F);
      this.hud.ui.text(var2.contentLeft, var2.tabY + 2.0F, "SETTINGS", Ui2D.VOLTAGE[0], Ui2D.VOLTAGE[1], Ui2D.VOLTAGE[2], 1.0F, var1 * 0.9F);
      this.hud
         .ui
         .rect(var2.contentLeft + 100.0F * var1, var2.tabY + 14.0F, 60.0F * var1, 1.0F, Ui2D.BRASS[0] * 0.6F, Ui2D.BRASS[1] * 0.6F, Ui2D.BRASS[2] * 0.6F, 0.8F);
      this.hud.ui.hazardStripes(var2.contentRight - 92.0F * var1, var2.tabY + 10.0F, 88.0F * var1, 4.0F);
      float var25 = (var2.contentW - (float)(TABS.length - 1) * 8.0F * var1) / (float)TABS.length;

      for (int var7 = 0; var7 < TABS.length; var7++) {
         float var8 = var2.contentLeft + (float)var7 * (var25 + 8.0F * var1);
         boolean var9 = var7 == this.settingsTab;
         float var10 = var2.tabY + 18.0F;
         this.hud.ui.plate(var8, var10, var25, 18.0F, 3.0F);
         if (var9) {
            this.hud.ui.voltageRail(var8 + 2.0F, var10 + 2.0F, 14.0F);
         }

         this.hud.ui.textC(var8 + var25 / 2.0F, var10 + 6.0F, TABS[var7], var9 ? 1.0F : 0.62F, var9 ? 1.0F : 0.66F, var9 ? 1.0F : 0.72F, 1.0F, var1 * 0.7F);
      }

      float var26 = 110.0F * var1;
      float var27 = 26.0F * var1;
      float var28 = 12.0F * var1;
      float var29 = var2.contentLeft;
      float var11 = var29 + var26 + var28;
      float var12 = var2.contentRight - var26;
      float var13 = var2.footerY + (46.0F - 26.0F * var1) / 2.0F;
      this.footerButton(var29, var13, var26, var27, "APPLY", var1);
      this.footerButton(var11, var13, var26, var27, "RESET", var1);
      this.footerButton(var12, var13, var26, var27, "BACK", var1);
      this.hud.ui.flush();
      GL45C.glEnable(3089);
      GL45C.glScissor((int)var2.scissorX, (int)var2.scissorY, (int)var2.scissorW, (int)var2.scissorH);

      try {
         float var14 = var2.viewportBottom() - var2.viewportTop();
         float var15 = SettingsLayout.contentHeight(var24);
         this.lastMaxScroll = Math.max(0.0F, var15 - var14);
         this.settingsScroll = (int)Math.clamp((float)this.settingsScroll, 0.0F, this.lastMaxScroll);
         float var16 = var2.viewportTop() - (float)this.settingsScroll;

         for (int var17 = 0; var17 < var24.size(); var17++) {
            SettingsLayout.RowLayout var18 = (SettingsLayout.RowLayout)var24.get(var17);
            float var19 = var16 + var18.top;
            if (!(var19 + var18.h < var2.viewportTop() - 4.0F)) {
               if (var19 > var2.viewportBottom() + 4.0F) {
                  break;
               }

               this.drawRow(var2, var18, var19, (Menu.Entry)var3.get(var17), var1);
            }
         }

         if (this.lastMaxScroll > 0.0F) {
            float var30 = var2.contentRight + 7.0F;
            float var31 = var2.viewportTop();
            this.hud.ui.rect(var30, var31, 10.0F, var14, 0.08F, 0.1F, 0.14F, 0.8F);
            float var32 = Math.max(24.0F, var14 * var14 / Math.max(1.0F, var15));
            float var20 = var31 + (var14 - var32) * ((float)this.settingsScroll / this.lastMaxScroll);
            this.hud.ui.rect(var30, var20, 10.0F, var32, 0.5F, 0.55F, 0.62F, 0.9F);
         }

         this.hud.ui.flush();
      } finally {
         GL45C.glDisable(3089);
      }
   }

   private void drawRow(SettingsLayout var1, SettingsLayout.RowLayout var2, float var3, Menu.Entry var4, float var5) {
      float var6 = var3 - var2.top;
      this.hud.ui.text(var1.contentLeft, var3 + 2.0F, var4.row.title, 0.92F, 0.94F, 1.0F, 1.0F, 0.78F * var5);
      float var7 = var3 + 2.0F + 10.0F * var5;

      for (String var11 : var2.descLines) {
         this.hud.ui.text(var1.contentLeft, var7, var11, 0.56F, 0.6F, 0.66F, 0.95F, 0.66F * var5);
         var7 += 10.0F * var5;
      }

      switch (SettingsLayout.Kind.valueOf(var4.row.kind)) {
         case SEGMENT:
            for (int var27 = 0; var27 < var4.row.options.length; var27++) {
               float var29 = var2.segX[var27];
               float var31 = var6 + var2.segY;
               float var33 = var2.segW;
               float var34 = var2.segH;
               boolean var35 = var27 == var4.row.selected;
               boolean var36 = !this.thumbDrag && this.in(var29, var31, var33, var34);
               this.hud.ui.plate(var29, var31, var33, var34, 3.0F);
               if (var35) {
                  this.hud.ui.voltageRail(var29 + 2.0F, var31 + 2.0F, Math.min(14.0F, var33 * 0.2F));
               }

               this.hud
                  .ui
                  .textC(
                     var29 + var33 / 2.0F,
                     var31 + var34 / 2.0F - 4.0F * var5,
                     var4.row.options[var27],
                     var35 ? 1.0F : (var36 ? 0.85F : 0.6F),
                     var35 ? 1.0F : (var36 ? 0.88F : 0.64F),
                     var35 ? 1.0F : (var36 ? 0.95F : 0.72F),
                     1.0F,
                     var5 * 0.62F
                  );
            }
            break;
         case TOGGLE:
            boolean var26 = var4.row.on;
            float var28 = var2.pillX;
            float var30 = var6 + var2.pillY;
            float var32 = var2.pillW;
            float var12 = var2.pillH;
            this.hud.ui.plate(var28, var30, var32, var12, 12.0F);
            this.hud.ui.rect(var28 + 2.0F, var30 + 2.0F, var32 - 4.0F, var12 - 4.0F, var26 ? 0.16F : 0.1F, var26 ? 0.42F : 0.13F, var26 ? 0.3F : 0.16F, 0.9F);
            float var13 = var26 ? var28 + var32 - var32 * 0.42F : var28 + 2.0F;
            this.hud.ui.rect(var13, var30 + 2.0F, var32 * 0.4F - 4.0F, var12 - 4.0F, 0.9F, 0.92F, 0.95F, 1.0F);
            this.hud
               .ui
               .textC(
                  var28 + var32 / 2.0F,
                  var30 + var12 / 2.0F - 4.0F * var5,
                  var26 ? "ON" : "OFF",
                  var26 ? 0.2F : 0.5F,
                  var26 ? 0.6F : 0.55F,
                  var26 ? 0.25F : 0.6F,
                  1.0F,
                  var5 * 0.62F
               );
            break;
         case SLIDER:
            float var14 = var2.trackX;
            float var15 = var6 + var2.trackY;
            this.hud.ui.rect(var14, var15, var2.trackW, var2.trackH, 0.08F, 0.1F, 0.14F, 0.95F);
            float var16 = var4.row.sliderMax > var4.row.sliderMin
               ? Math.clamp((var4.row.sliderValue - var4.row.sliderMin) / (var4.row.sliderMax - var4.row.sliderMin), 0.0F, 1.0F)
               : 0.0F;
            this.hud.ui.rect(var14, var15, var2.trackW * var16, var2.trackH, 0.42F, 0.66F, 0.86F, 0.95F);
            this.hud.ui.rect(var2.knobX, var15 - 2.0F * var5, 14.0F * var5, var2.trackH + 4.0F * var5, 0.92F, 0.94F, 0.98F, 1.0F);
            this.hud.ui.text(var2.valueX, var6 + var2.valueY, var4.row.valueText, 0.85F, 0.9F, 0.95F, 1.0F, var5 * 0.7F);
            break;
         case TEXT_APPLY:
            boolean var17 = this.seedFocus;
            float var18 = var6 + var2.fieldY;
            float var19 = var6 + var2.applyY;
            this.hud.ui.screenPanel(var2.fieldX, var18, var2.fieldW, var2.fieldH);
            this.hud.ui.text(var2.fieldX + 6.0F * var5, var18 + 8.0F * var5, "SEED:", Ui2D.BRASS[0], Ui2D.BRASS[1], Ui2D.BRASS[2], 1.0F, var5 * 0.7F);
            this.hud
               .ui
               .text(
                  var2.fieldX + 40.0F * var5,
                  var18 + 8.0F * var5,
                  var4.row.text + (var17 ? "_" : ""),
                  Ui2D.CYAN[0],
                  Ui2D.CYAN[1],
                  Ui2D.CYAN[2],
                  1.0F,
                  var5 * 0.7F
               );
            this.hud.ui.plate(var2.applyX, var19, var2.applyW, var2.applyH, 4.0F);
            this.hud.ui.voltageRail(var2.applyX + 3.0F, var19 + 3.0F, 16.0F);
            this.hud
               .ui
               .textC(var2.applyX + var2.applyW / 2.0F, var19 + 8.0F * var5, "APPLY", Ui2D.VOLTAGE[0], Ui2D.VOLTAGE[1], Ui2D.VOLTAGE[2], 1.0F, var5 * 0.7F);
            break;
         case ACTION:
            float var20 = var2.pillX;
            float var21 = var6 + var2.pillY;
            float var22 = var2.pillW;
            float var23 = var2.pillH;
            boolean var24 = !this.thumbDrag && this.in(var20, var21, var22, var23);
            float[] var25 = var24 ? Ui2D.VOLTAGE : Ui2D.CERAMIC;
            this.hud.ui.plate(var20, var21, var22, var23, 4.0F);
            this.hud.ui.voltageRail(var20 + 3.0F, var21 + 3.0F, 16.0F);
            this.hud.ui.textC(var20 + var22 / 2.0F, var21 + var23 / 2.0F - 4.0F * var5, var4.row.title, var25[0], var25[1], var25[2], 1.0F, var5 * 0.62F);
         case INFO:
      }
   }

   private void footerButton(float var1, float var2, float var3, float var4, String var5, float var6) {
      boolean var7 = this.in(var1, var2, var3, var4);
      this.hud.ui.plate(var1, var2, var3, var4, 4.0F);
      if (var7) {
         this.hud.ui.voltageRail(var1 + 3.0F, var2 + 3.0F, 18.0F);
      }

      if (var5.equals("BACK")) {
         this.hud.ui.hazardStripes(var1 + var3 - 40.0F, var2 + var4 - 6.0F, 34.0F, 3.0F);
      }

      this.hud
         .ui
         .textC(var1 + var3 / 2.0F, var2 + var4 / 2.0F - 4.0F * var6, var5, var7 ? 1.0F : 0.86F, var7 ? 1.0F : 0.9F, var7 ? 1.0F : 0.96F, 1.0F, var6 * 0.72F);
   }

   private void clickSettingsPanel() {
      SettingsLayout var1 = this.lastLayout;
      if (var1 != null && this.lastEntries != null && this.lastRowLayouts != null) {
         float var2 = this.lastSc;
         float var3 = (var1.contentW - (float)(TABS.length - 1) * 8.0F * var2) / (float)TABS.length;

         for (int var4 = 0; var4 < TABS.length; var4++) {
            float var5 = var1.contentLeft + (float)var4 * (var3 + 8.0F * var2);
            if (this.in(var5, var1.tabY + 18.0F, var3, 18.0F)) {
               this.settingsTab = var4;
               this.settingsScroll = 0;
               this.seedFocus = false;
               return;
            }
         }

         float var17 = 110.0F * var2;
         float var18 = 26.0F * var2;
         float var6 = 12.0F * var2;
         float var7 = var1.contentLeft;
         float var8 = var7 + var17 + var6;
         float var9 = var1.contentRight - var17;
         float var10 = var1.footerY + (46.0F - 26.0F * var2) / 2.0F;
         if (this.in(var7, var10, var17, var18)) {
            Settings.get().poll(this.renderer);
            this.host.toastMsg("SETTINGS APPLIED");
         } else if (this.in(var8, var10, var17, var18)) {
            this.resetTab();
         } else if (this.in(var9, var10, var17, var18)) {
            this.page = Menu.Page.MAIN;
            this.seedFocus = false;
         } else {
            if (this.lastMaxScroll > 0.0F) {
               float var11 = var1.contentRight + 7.0F;
               if (this.in(var11, var1.viewportTop(), 10.0F, var1.viewportBottom() - var1.viewportTop())) {
                  this.thumbDrag = true;
                  this.dragThumbTo(this.my);
                  return;
               }
            }

            if (!(this.my < (double)var1.viewportTop()) && !(this.my > (double)var1.viewportBottom())) {
               float var19 = var1.viewportTop() - (float)this.settingsScroll;
               float var12 = (float)this.my - var19;

               for (int var13 = 0; var13 < this.lastRowLayouts.size(); var13++) {
                  SettingsLayout.RowLayout var14 = this.lastRowLayouts.get(var13);
                  Menu.Entry var15 = this.lastEntries.get(var13);
                  if (!(var12 < var14.top) && !(var12 > var14.top + var14.h)) {
                     switch (SettingsLayout.Kind.valueOf(var15.row.kind)) {
                        case SEGMENT:
                           for (int var16 = 0; var16 < var14.segX.length; var16++) {
                              if (this.in(var14.segX[var16], var19 + var14.segY, var14.segW, var14.segH)) {
                                 if (var15.segment != null) {
                                    var15.segment.accept(var16);
                                 }

                                 return;
                              }
                           }
                           break;
                        case TOGGLE:
                           if (this.in(var14.pillX, var19 + var14.pillY, var14.pillW, var14.pillH)) {
                              if (var15.toggle != null) {
                                 var15.toggle.run();
                              }

                              return;
                           }
                           break;
                        case SLIDER:
                           if (this.in(var14.trackX - 4.0F, var19 + var14.trackY - 6.0F, var14.trackW + 8.0F, var14.trackH + 12.0F)) {
                              this.sliderDrag = true;
                              this.sliderDragIdx = var13;
                              this.slideTo(var13, (float)this.mx);
                              return;
                           }
                           break;
                        case TEXT_APPLY:
                           if (this.in(var14.fieldX, var19 + var14.fieldY, var14.fieldW, var14.fieldH)) {
                              this.seedFocus = true;
                              return;
                           }

                           if (this.in(var14.applyX, var19 + var14.applyY, var14.applyW, var14.applyH)) {
                              this.applySeed();
                              return;
                           }
                           break;
                        case ACTION:
                           if (this.in(var14.pillX, var19 + var14.pillY, var14.pillW, var14.pillH)) {
                              if (var15.toggle != null) {
                                 var15.toggle.run();
                              }

                              return;
                           }
                        case INFO:
                     }
                  }
               }

               this.seedFocus = false;
            } else {
               this.seedFocus = false;
            }
         }
      }
   }

   /**
    * GLGate test hook: drives the REAL user path (mouseMove -> click -> slideTo) against the
    * FIELD OF VIEW slider on the currently open settings tab, targeting a specific value.
    * Scrolls the row into view first if it sits below the fold. Returns false if no FOV row found.
    */
   public boolean glgateClickFovSlider(float targetValue) {
      SettingsLayout layout = this.lastLayout;
      if (layout == null || this.lastEntries == null || this.lastRowLayouts == null) {
         return false;
      }
      int idx = -1;
      for (int i = 0; i < this.lastEntries.size(); i++) {
         Menu.Entry e = this.lastEntries.get(i);
         if (e != null && e.row != null && "FIELD OF VIEW".equals(e.row.title)) {
            idx = i;
            break;
         }
      }
      if (idx < 0) {
         return false;
      }
      Menu.Entry entry = this.lastEntries.get(idx);
      SettingsLayout.RowLayout row = this.lastRowLayouts.get(idx);
      if (entry.slider == null || row == null) {
         return false;
      }
      // scroll so the row is fully inside the viewport (like a user would)
      float viewportTop = layout.viewportTop();
      float viewportBottom = layout.viewportBottom();
      float rowY = row.top - (float)this.settingsScroll + viewportTop;
      if (rowY < viewportTop + 4.0F || rowY + row.h > viewportBottom - 4.0F) {
         float target = row.top + row.h / 2.0F - (viewportBottom - viewportTop) / 2.0F;
         this.settingsScroll = Math.round(Math.max(0.0F, Math.min(this.lastMaxScroll, target)));
      }
      float y = row.top - (float)this.settingsScroll + viewportTop + row.h / 2.0F;
      float t = Math.clamp((targetValue - entry.row.sliderMin) / Math.max(0.001F, entry.row.sliderMax - entry.row.sliderMin), 0.0F, 1.0F);
      float x = row.trackX + t * row.trackW;
      // exact user path: hover, press, drag-release
      this.mouseMove((double)x, (double)y, this.w, this.h);
      this.click((double)x, (double)y, this.w, this.h);
      // while sliderDrag is latched, move the mouse like a drag then release via mouseMove(leftDown=false)
      this.mouseMove((double)(x + 2.0F), (double)y, this.w, this.h, true);
      this.mouseMove((double)x, (double)y, this.w, this.h, false);
      return true;
   }

   private void slideTo(int var1, float var2) {
      SettingsLayout var3 = this.lastLayout;
      if (var3 != null) {
         SettingsLayout.RowLayout var4 = this.lastRowLayouts.get(var1);
         Menu.Entry var5 = this.lastEntries.get(var1);
         if (var5.slider != null) {
            float var6 = Math.clamp((var2 - var4.trackX) / Math.max(1.0F, var4.trackW), 0.0F, 1.0F);
            var5.slider.accept((double)(var5.row.sliderMin + var6 * (var5.row.sliderMax - var5.row.sliderMin)));
         }
      }
   }

   private void dragThumbTo(double var1) {
      SettingsLayout var3 = this.lastLayout;
      if (var3 != null && !(this.lastMaxScroll <= 0.0F)) {
         float var4 = var3.viewportBottom() - var3.viewportTop();
         float var5 = var4 + this.lastMaxScroll;
         float var6 = Math.max(24.0F, var4 * var4 / Math.max(1.0F, var5));
         float var7 = (float)Math.clamp((var1 - (double)var3.viewportTop() - (double)(var6 / 2.0F)) / (double)Math.max(1.0F, var4 - var6), 0.0, 1.0);
         this.settingsScroll = Math.round(var7 * this.lastMaxScroll);
      }
   }

   private void applySeed() {
      try {
         long var1 = this.seedInput.isEmpty() ? new Random().nextLong() : Long.parseLong(this.seedInput, 36);
         this.seedInput = "";
         this.host.regenerate(var1);
      } catch (NumberFormatException var3) {
      }
   }

   private void resetTab() {
      Renderer.Rtx var1 = this.renderer.rtx;
      switch (this.settingsTab) {
         case 0:
            Settings.get().applyPreset("medium");
            Settings.get().setScalePct(67);
            Settings.get().poll(this.renderer);
            GameSettings.setAndApply("fov", 85);
            GameSettings.setAndApply("exposure", 1.0F);
            break;
         case 1:
            GameSettings.setAndApply("masterGain", 1.0F);
            break;
         case 2:
            GameSettings.setAndApply("sens", 1.0F);
            GameSettings.setAndApply("invertY", false);
            GameSettings.setAndApply("stepAssist", true);
            break;
         default:
            GameSettings.setAndApply("radius", 8);
            GameSettings.setAndApply("autosave", 60);
      }

      this.host.toastMsg("TAB RESET TO DEFAULTS");
   }

   private static String[] resOptions(int var0) {
      String[] var1 = new String[RES_W[var0].length];

      for (int var2 = 0; var2 < var1.length; var2++) {
         var1[var2] = RES_W[var0][var2] < 0 ? "NATIVE" : RES_W[var0][var2] + "X" + RES_H[var0][var2];
      }

      return var1;
   }

   public static String[] aspectsForTest() {
      return ASPECTS;
   }

   public static String[] resForTest(int var0) {
      return resOptions(Math.clamp((long)var0, 0, ASPECTS.length - 1));
   }

   public void scroll(int var1) {
      if (this.page == Menu.Page.GUIDE) {
         int var2 = Math.max(0, this.guideContentH - (int)GUIDE_PANE_H);
         this.codexScroll = Math.min(var2, Math.max(0, this.codexScroll - var1 * 26));
      } else if (this.page == Menu.Page.REBIND) {
         this.rebindScroll = Math.max(0, this.rebindScroll - var1 * 12);
      }
   }

   /** v6.0: page up/down for the CODEX reading pane (clamped to content). */
   private void guidePage(int var1) {
      int var2 = Math.max(0, this.guideContentH - (int)GUIDE_PANE_H);
      this.codexScroll = Math.min(var2, Math.max(0, this.codexScroll + var1 * GUIDE_PAGE_STEP));
   }

   private static final class Entry {
      final SettingsLayout.Row row;
      final IntConsumer segment;
      final Runnable toggle;
      final DoubleConsumer slider;

      Entry(SettingsLayout.Row var1, IntConsumer var2, Runnable var3, DoubleConsumer var4) {
         this.row = var1;
         this.segment = var2;
         this.toggle = var3;
         this.slider = var4;
      }
   }

   public interface Host {
      int radius();

      void setRadius(int var1);

      void setTime(double var1);

      void regenerate(long var1);

      void quit();

      boolean creativeMode();

      void setGameMode(boolean var1);

      void setVsync(boolean var1);

      boolean invertY();

      void setInvertY(boolean var1);

      boolean stepAssist();

      void setStepAssist(boolean var1);

      int autosaveSec();

      void setAutosaveSec(int var1);

      AudioBus audioBus();

      void toastMsg(String var1);

      void setGpuPref(GpuPrefs.Pref var1);

      boolean gpuRestart();

      void applyWindowMode(int var1, int var2);
   }

   public static enum Page {
      MAIN,
      SETTINGS,
      CONTROLS,
      GUIDE,
      REBIND,
      GRAPHICS;
   }
}
