package bf.gfx;

import java.util.ArrayList;
import java.util.List;

public final class SettingsLayout {
   public static final float PAD_X = 24.0F;
   public static final float PAD_Y = 18.0F;
   public static final float GAP = 20.0F;
   public static final float LEFT_COL_FRAC = 0.54F;
   public static final float TAB_H = 36.0F;
   public static final float FOOTER_H = 46.0F;
   public static final float ROW_PAD_Y = 10.0F;
   public static final float CTRL_H = 28.0F;
   public static final float BTN_GAP = 8.0F;
   public static final float SCROLLBAR_W = 10.0F;
   public static final float TITLE_SC = 0.78F;
   public static final float DESC_SC = 0.66F;
   public static final float LINE_H = 10.0F;
   public final float vw;
   public final float vh;
   public final float panelX;
   public final float panelY;
   public final float panelW;
   public final float panelH;
   public final float contentLeft;
   public final float contentTop;
   public final float contentRight;
   public final float contentBottom;
   public final float contentW;
   public final float leftColW;
   public final float rightColX;
   public final float rightColW;
   public final float tabY;
   public final float footerY;
   public final float scissorX;
   public final float scissorY;
   public final float scissorW;
   public final float scissorH;

   private SettingsLayout(float var1, float var2) {
      this.vw = var1;
      this.vh = var2;
      this.panelW = Math.clamp(var1 * 0.74F, 680.0F, 980.0F);
      this.panelH = Math.clamp(var2 * 0.8F, 480.0F, 720.0F);
      this.panelX = (var1 - this.panelW) / 2.0F;
      this.panelY = (var2 - this.panelH) / 2.0F;
      this.contentLeft = this.panelX + 24.0F;
      this.contentTop = this.panelY + 18.0F;
      this.contentRight = this.panelX + this.panelW - 24.0F;
      this.contentBottom = this.panelY + this.panelH - 18.0F;
      this.contentW = this.contentRight - this.contentLeft;
      this.leftColW = this.contentW * 0.54F;
      this.rightColX = this.contentLeft + this.leftColW + 20.0F;
      this.rightColW = this.contentRight - this.rightColX;
      this.tabY = this.contentTop;
      this.footerY = this.contentBottom - 46.0F;
      this.scissorX = this.panelX;
      this.scissorW = this.panelW;
      this.scissorH = this.footerY - (this.tabY + 36.0F);
      this.scissorY = var2 - this.footerY;
   }

   public static SettingsLayout of(float var0, float var1) {
      return new SettingsLayout(var0, var1);
   }

   public float viewportTop() {
      return this.tabY + 36.0F;
   }

   public float viewportBottom() {
      return this.footerY;
   }

   public static List<SettingsLayout.RowLayout> layoutRows(SettingsLayout var0, List<SettingsLayout.Row> var1, float var2) {
      ArrayList<SettingsLayout.RowLayout> var3 = new ArrayList<>(var1.size());
      float var4 = 0.0F;
      float var5 = 10.0F * var2;

      for (SettingsLayout.Row var7 : var1) {
         String[] var8 = wrap(var7.desc, var0.leftColW, 0.66F * var2);
         float var9 = var5 + (float)var8.length * 10.0F * var2;
         float var10 = Math.max(28.0F * var2, var9) + 10.0F * var2;
         float var11 = var4 + (var10 - 28.0F * var2) / 2.0F;
         float[] var12 = null;
         float var13 = 0.0F;
         float var14 = 0.0F;
         float var15 = 0.0F;
         float var16 = 0.0F;
         float var17 = 0.0F;
         float var18 = 0.0F;
         float var19 = 0.0F;
         float var20 = 0.0F;
         float var21 = 0.0F;
         float var22 = 0.0F;
         float var23 = 0.0F;
         float var24 = 0.0F;
         float var25 = 0.0F;
         float var26 = 0.0F;
         float var27 = 0.0F;
         float var28 = 0.0F;
         float var29 = 0.0F;
         float var30 = 0.0F;
         float var31 = 0.0F;
         float var32 = 0.0F;
         float var33 = 0.0F;
         float var34 = 0.0F;
         switch (SettingsLayout.Kind.valueOf(var7.kind)) {
            case SEGMENT:
               int var37 = var7.options.length;
               var13 = (var0.rightColW - (float)(var37 - 1) * 8.0F * var2) / (float)var37;
               var12 = new float[var37];

               for (int var38 = 0; var38 < var37; var38++) {
                  var12[var38] = var0.rightColX + (float)var38 * (var13 + 8.0F * var2);
               }

               var14 = var11;
               var15 = 28.0F * var2;
               break;
            case TOGGLE:
               var18 = 64.0F * var2;
               var19 = 28.0F * var2;
               var16 = var0.contentRight - var18;
               var17 = var11;
               break;
            case SLIDER:
               float var35 = (float)textW(var7.valueText, 0.7F * var2) + 6.0F * var2;
               var22 = var0.rightColW - var35 - 8.0F * var2;
               var20 = var0.rightColX;
               var21 = var11 + (28.0F * var2 - 10.0F * var2) / 2.0F;
               var23 = 10.0F * var2;
               float var36 = var7.sliderMax > var7.sliderMin
                  ? Math.clamp((var7.sliderValue - var7.sliderMin) / (var7.sliderMax - var7.sliderMin), 0.0F, 1.0F)
                  : 0.0F;
               var24 = var20 + var36 * Math.max(0.0F, var22 - 14.0F * var2);
               var25 = var0.rightColX + var22 + 8.0F * var2;
               var26 = var11 + 10.0F * var2;
               break;
            case TEXT_APPLY:
               var33 = Math.max(90.0F * var2, Math.min(140.0F * var2, var0.rightColW * 0.38F));
               var29 = var0.rightColW - var33 - 8.0F * var2;
               var30 = 28.0F * var2;
               var27 = var0.rightColX;
               var28 = var11;
               var31 = var0.rightColX + var29 + 8.0F * var2;
               var32 = var11;
               var34 = 28.0F * var2;
               break;
            case ACTION:
               var18 = Math.min(190.0F * var2, var0.rightColW);
               var19 = 28.0F * var2;
               var16 = var0.contentRight - var18;
               var17 = var11;
            case INFO:
         }

         var3.add(
            new SettingsLayout.RowLayout(
               var7,
               var4,
               var10,
               var8,
               var12,
               var13,
               var14,
               var15,
               var16,
               var17,
               var18,
               var19,
               var20,
               var21,
               var22,
               var23,
               var24,
               var25,
               var26,
               var27,
               var28,
               var29,
               var30,
               var31,
               var32,
               var33,
               var34
            )
         );
         var4 += var10;
      }

      return var3;
   }

   public static float contentHeight(List<SettingsLayout.RowLayout> var0) {
      float var1 = 0.0F;

      for (SettingsLayout.RowLayout var3 : var0) {
         var1 += var3.h;
      }

      return var1;
   }

   public static int textW(String var0, float var1) {
      return (int)((float)(var0.length() * 6) * var1);
   }

   public static String[] wrap(String var0, float var1, float var2) {
      if (var0 != null && !var0.isEmpty()) {
         ArrayList<String> var3 = new ArrayList<>();

         for (String var7 : var0.split("\\s+")) {
            if (!var7.isEmpty()) {
               int var8 = Math.max(1, (int)(var1 / (6.0F * var2)));
               ArrayList<String> var9 = new ArrayList();
               if (var7.length() <= var8) {
                  var9.add(var7);
               } else {
                  for (int var10 = 0; var10 < var7.length(); var10 += var8) {
                     var9.add(var7.substring(var10, Math.min(var7.length(), var10 + var8)));
                  }
               }

               for (String var11 : var9) {
                  boolean var12 = false;
                  if (!var3.isEmpty()) {
                     String var13 = (String)var3.get(var3.size() - 1);
                     if (!var13.isEmpty() && (float)(var13.length() + 1 + var11.length()) * 6.0F * var2 <= var1) {
                        var3.set(var3.size() - 1, var13 + " " + var11);
                        var12 = true;
                     }
                  }

                  if (!var12) {
                     var3.add(var11);
                  }
               }
            }
         }

         return var3.toArray(new String[0]);
      } else {
         return new String[0];
      }
   }

   public static String validate(SettingsLayout var0, float var1, List<SettingsLayout.RowLayout>... var2) {
      if (var0.panelX < 0.0F || var0.panelY < 0.0F || var0.panelX + var0.panelW > var0.vw + 0.5F || var0.panelY + var0.panelH > var0.vh + 0.5F) {
         return "panel " + (int)var0.panelW + "x" + (int)var0.panelH + " off-screen at " + (int)var0.vw + "x" + (int)var0.vh;
      } else if (var0.scissorH <= 0.0F) {
         return "scissor height " + var0.scissorH + " <= 0";
      } else if (!(var0.scissorY < -0.5F) && !(var0.scissorY + var0.scissorH > var0.vh + 0.5F)) {
         for (List<SettingsLayout.RowLayout> var6 : var2) {
            float var7 = 0.0F;

            for (SettingsLayout.RowLayout var9 : var6) {
               String var10 = validateRow(var0, var9, var7, var1);
               if (var10 != null) {
                  return var10;
               }

               var7 = var9.top + var9.h;
            }
         }

         return null;
      } else {
         return "scissor exceeds viewport";
      }
   }

   private static String validateRow(SettingsLayout var0, SettingsLayout.RowLayout var1, float var2, float var3) {
      String var4 = var1.row.title;

      for (String var8 : var1.descLines) {
         if ((float)var8.length() * 6.0F * 0.66F * var3 > var0.leftColW + 0.5F) {
            return var4 + ": description line overflows left column (" + var8 + ")";
         }
      }

      if ((float)var1.row.title.length() * 6.0F * 0.78F * var3 > var0.leftColW + 0.5F) {
         return var4 + ": title overflows left column";
      } else if (var1.top + 0.5F < var2) {
         return var4 + ": overlaps previous row";
      } else {
         switch (SettingsLayout.Kind.valueOf(var1.row.kind)) {
            case SEGMENT:
               for (int var9 = 0; var9 < var1.segX.length; var9++) {
                  if (var1.segX[var9] < var0.rightColX - 0.5F || var1.segX[var9] + var1.segW > var0.contentRight + 0.5F) {
                     return var4 + ": segment " + var9 + " escapes right column";
                  }
               }

               for (int var10 = 1; var10 < var1.segX.length; var10++) {
                  if (var1.segX[var10] < var1.segX[var10 - 1] + var1.segW - 0.5F) {
                     return var4 + ": segments overlap";
                  }
               }
               break;
            case TOGGLE:
               if (var1.pillX + var1.pillW > var0.contentRight + 0.5F) {
                  return var4 + ": pill past right edge";
               }

               if (var1.pillX < var0.rightColX - 0.5F) {
                  return var4 + ": pill before right column";
               }
               break;
            case SLIDER:
               if (var1.trackX + var1.trackW > var0.contentRight + 0.5F) {
                  return var4 + ": track past right edge";
               }

               if (var1.valueX + (float)textW(var1.row.valueText, 0.7F * var3) > var0.contentRight + 0.5F) {
                  return var4 + ": value readout past right edge";
               }

               if (var1.knobX < var1.trackX - 0.5F || var1.knobX + 14.0F * var3 > var1.trackX + var1.trackW + 0.5F) {
                  return var4 + ": knob escapes track";
               }
               break;
            case TEXT_APPLY:
               if (var1.fieldX + var1.fieldW + 8.0F * var3 + var1.applyW > var0.contentRight + 0.5F) {
                  return var4 + ": field+apply past right edge";
               }

               if (var1.fieldW < 40.0F) {
                  return var4 + ": field too narrow";
               }
               break;
            case ACTION:
               if (var1.pillX + var1.pillW > var0.contentRight + 0.5F) {
                  return var4 + ": action button past right edge";
               }

               if (var1.pillX < var0.rightColX - 0.5F) {
                  return var4 + ": action button before right column";
               }
            case INFO:
         }
         float var11 = switch (SettingsLayout.Kind.valueOf(var1.row.kind)) {
            case SEGMENT -> var1.segY;
            case TOGGLE -> var1.pillY;
            case SLIDER -> var1.trackY;
            case TEXT_APPLY -> var1.fieldY;
            case ACTION -> var1.pillY;
            case INFO -> var1.top;
         };
         return !(var11 < var1.top - 0.5F) && !(var11 > var1.top + var1.h + 0.5F) ? null : var4 + ": control escapes its row vertically";
      }
   }

   public static enum Kind {
      SEGMENT,
      TOGGLE,
      SLIDER,
      TEXT_APPLY,
      ACTION,
      INFO;
   }

   public static final class Row {
      public final String title;
      public final String desc;
      public final String kind;
      public final String[] options;
      public final int selected;
      public final boolean on;
      public final float sliderMin;
      public final float sliderMax;
      public final float sliderValue;
      public final String valueText;
      public final String text;

      private Row(String var1, String var2, String var3, String[] var4, int var5, boolean var6, float var7, float var8, float var9, String var10, String var11) {
         this.title = var1;
         this.desc = var2;
         this.kind = var3;
         this.options = var4;
         this.selected = var5;
         this.on = var6;
         this.sliderMin = var7;
         this.sliderMax = var8;
         this.sliderValue = var9;
         this.valueText = var10;
         this.text = var11;
      }

      public static SettingsLayout.Row segment(String var0, String var1, String[] var2, int var3) {
         return new SettingsLayout.Row(var0, var1, "SEGMENT", var2, var3, false, 0.0F, 0.0F, 0.0F, "", "");
      }

      public static SettingsLayout.Row toggle(String var0, String var1, boolean var2) {
         return new SettingsLayout.Row(var0, var1, "TOGGLE", null, 0, var2, 0.0F, 0.0F, 0.0F, "", "");
      }

      public static SettingsLayout.Row slider(String var0, String var1, float var2, float var3, float var4, String var5) {
         return new SettingsLayout.Row(var0, var1, "SLIDER", null, 0, false, var2, var3, var4, var5, "");
      }

      public static SettingsLayout.Row textApply(String var0, String var1, String var2) {
         return new SettingsLayout.Row(var0, var1, "TEXT_APPLY", null, 0, false, 0.0F, 0.0F, 0.0F, "", var2);
      }

      public static SettingsLayout.Row action(String var0, String var1) {
         return new SettingsLayout.Row(var0, var1, "ACTION", null, 0, false, 0.0F, 0.0F, 0.0F, "", "");
      }

      public static SettingsLayout.Row info(String var0, String var1) {
         return new SettingsLayout.Row(var0, var1, "INFO", null, 0, false, 0.0F, 0.0F, 0.0F, "", "");
      }
   }

   public static final class RowLayout {
      public final SettingsLayout.Row row;
      public final float top;
      public final float h;
      public final String[] descLines;
      public final float[] segX;
      public final float segW;
      public final float segY;
      public final float segH;
      public final float pillX;
      public final float pillY;
      public final float pillW;
      public final float pillH;
      public final float trackX;
      public final float trackY;
      public final float trackW;
      public final float trackH;
      public final float knobX;
      public final float valueX;
      public final float valueY;
      public final float fieldX;
      public final float fieldY;
      public final float fieldW;
      public final float fieldH;
      public final float applyX;
      public final float applyY;
      public final float applyW;
      public final float applyH;

      RowLayout(
         SettingsLayout.Row var1,
         float var2,
         float var3,
         String[] var4,
         float[] var5,
         float var6,
         float var7,
         float var8,
         float var9,
         float var10,
         float var11,
         float var12,
         float var13,
         float var14,
         float var15,
         float var16,
         float var17,
         float var18,
         float var19,
         float var20,
         float var21,
         float var22,
         float var23,
         float var24,
         float var25,
         float var26,
         float var27
      ) {
         this.row = var1;
         this.top = var2;
         this.h = var3;
         this.descLines = var4;
         this.segX = var5;
         this.segW = var6;
         this.segY = var7;
         this.segH = var8;
         this.pillX = var9;
         this.pillY = var10;
         this.pillW = var11;
         this.pillH = var12;
         this.trackX = var13;
         this.trackY = var14;
         this.trackW = var15;
         this.trackH = var16;
         this.knobX = var17;
         this.valueX = var18;
         this.valueY = var19;
         this.fieldX = var20;
         this.fieldY = var21;
         this.fieldW = var22;
         this.fieldH = var23;
         this.applyX = var24;
         this.applyY = var25;
         this.applyW = var26;
         this.applyH = var27;
      }
   }
}
