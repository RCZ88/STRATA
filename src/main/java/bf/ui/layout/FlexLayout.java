package bf.ui.layout;

import java.util.ArrayList;
import java.util.List;

public final class FlexLayout {
   public static final int CHAR_W = 6;
   public static final int CHAR_H = 7;

   public static void layout(FlexNode var0, float var1, float var2) {
      if (var0 != null) {
         if (!YogaBackend.layout(var0, var1, var2)) {
            layoutPure(var0, var1, var2);
         }
      }
   }

   public static void layoutPure(FlexNode var0, float var1, float var2) {
      if (var0 != null) {
         var0.x = 0.0F;
         var0.y = 0.0F;
         var0.w = Math.max(0.0F, var1);
         var0.h = Math.max(0.0F, var2);
         measure(var0, var0.w, var0.h);
         place(var0, 0.0F, 0.0F, var0.w, var0.h);
      }
   }

   private static void measure(FlexNode var0, float var1, float var2) {
      if (!var0.text) {
         float var16 = Math.max(0.0F, var1 - var0.padLeft - var0.padRight);
         float var17 = Math.max(0.0F, var2 - var0.padTop - var0.padBottom);
         boolean var18 = var0.dir == FlexNode.Dir.ROW;
         float var19 = 0.0F;
         float var7 = 0.0F;
         float var8 = (float)var0.children.size();
         float var9 = 0.0F;

         for (FlexNode var11 : var0.children) {
            float var12 = var18 ? var16 / Math.max(1.0F, var8) : var16;
            float var13 = var18 ? var17 : var17 / Math.max(1.0F, var8);
            measure(var11, var12, var13);
            float var14 = var18 ? var11.intrinsicW : var11.intrinsicH;
            if (var11.basis > 0.0F && var11.grow <= 0.0F) {
               var14 = Math.max(var14, var11.basis);
            }

            float var15 = var18 ? var11.intrinsicH : var11.intrinsicW;
            if (var11.crossSize > 0.0F) {
               var15 = var11.crossSize;
            }

            var19 += var14;
            var7 = Math.max(var7, var15);
            var9 += var14;
         }

         var19 += Math.max(0.0F, var8 - 1.0F) * var0.gap;
         var9 += Math.max(0.0F, var8 - 1.0F) * var0.gap;
         var0.intrinsicW = (var18 ? var19 : var7) + (var18 ? var0.padLeft + var0.padRight : var0.padLeft + var0.padRight);
         var0.intrinsicH = (var18 ? var7 : var9) + var0.padTop + var0.padBottom;
         if (var18) {
            var0.measuredMain = Math.max(var19 + var0.padLeft + var0.padRight, var0.basis > 0.0F ? var0.basis : 0.0F);
            var0.measuredCross = var0.crossSize > 0.0F ? var0.crossSize : var7 + var0.padTop + var0.padBottom;
         } else {
            var0.measuredMain = Math.max(var0.intrinsicH, var0.basis > 0.0F ? var0.basis : 0.0F);
            var0.measuredCross = var0.crossSize > 0.0F ? var0.crossSize : var0.intrinsicW;
         }
      } else {
         var0.lines.clear();
         float var3 = Math.max(8.0F, var1 - var0.padLeft - var0.padRight);
         wrapText(var0.label, var3, var0.scale, var0.lines);
         float var4 = 0.0F;

         for (String var6 : var0.lines) {
            var4 = Math.max(var4, width(var6, var0.scale));
         }

         var0.intrinsicW = var4 + var0.padLeft + var0.padRight;
         var0.intrinsicH = (float)var0.lines.size() * lineHeight(var0.scale) + var0.padTop + var0.padBottom;
         var0.measuredMain = var0.intrinsicH;
         var0.measuredCross = var0.crossSize > 0.0F ? var0.crossSize : var0.intrinsicW;
      }
   }

   private static void place(FlexNode var0, float var1, float var2, float var3, float var4) {
      var0.x = var1;
      var0.y = var2;
      var0.w = Math.max(0.0F, var3);
      var0.h = Math.max(0.0F, var4);
      if (!var0.text && !var0.children.isEmpty()) {
         boolean var5 = var0.dir == FlexNode.Dir.ROW;
         float var6 = (var5 ? var0.w : var0.h) - (var5 ? var0.padLeft + var0.padRight : var0.padTop + var0.padBottom);
         float var7 = (var5 ? var0.h : var0.w) - (var5 ? var0.padTop + var0.padBottom : var0.padLeft + var0.padRight);
         ArrayList var8 = new ArrayList(var0.children.size());
         float var9 = 0.0F;
         float var10 = 0.0F;

         for (FlexNode var12 : var0.children) {
            float var13 = var5 ? var12.intrinsicW : var12.intrinsicH;
            float var14 = var12.grow > 0.0F ? Math.max(0.0F, var12.basis) : (var12.basis > 0.0F ? var12.basis : var13);
            var8.add(var14);
            if (var12.grow > 0.0F) {
               var10 += var12.grow;
            } else {
               var9 += var14;
            }
         }

         float var25 = (float)Math.max(0, var0.children.size() - 1) * var0.gap;
         float var26 = var6 - var9 - var25;
         float[] var27 = new float[var0.children.size()];

         for (int var28 = 0; var28 < var0.children.size(); var28++) {
            FlexNode var15 = var0.children.get(var28);
            float var16 = (Float)var8.get(var28);
            if (var15.grow > 0.0F && var10 > 0.0F && var26 > 0.0F) {
               var16 += var26 * (var15.grow / var10);
            }

            var27[var28] = Math.max(0.0F, var16);
         }

         float var29 = 0.0F;

         for (float var18 : var27) {
            var29 += var18;
         }

         var29 += var25;
         float var32 = var6 - var29;
         float var34 = var0.justify == FlexNode.Justify.BETWEEN && var0.children.size() > 1 ? Math.max(0.0F, var32 / (float)(var0.children.size() - 1)) : 0.0F;
         float var35 = var5 ? var0.padLeft : var0.padTop;

         for (int var36 = 0; var36 < var0.children.size(); var36++) {
            FlexNode var19 = var0.children.get(var36);

            float var20 = switch (var0.justify) {
               case CENTER -> Math.max(0.0F, var32) * 0.5F;
               case END -> Math.max(0.0F, var32);
               default -> 0.0F;
            };
            if (var36 == 0) {
               var35 += var20;
            }

            float var21 = var27[var36];
            float var22 = var5 ? var19.intrinsicH : var19.intrinsicW;
            float var23 = var19.crossSize > 0.0F ? var19.crossSize : (var0.align == FlexNode.Align.STRETCH ? var7 : var22);
            if (var19.crossSize > 0.0F) {
               var23 = Math.min(var23, var7 > 0.0F ? var7 : var23);
            } else {
               var23 = Math.min(var23, var7 > 0.0F ? Math.max(var7, var23) : var23);
            }

            var23 = Math.max(0.0F, var23);

            float var24 = switch (var0.align) {
               case CENTER -> (var7 - var23) * 0.5F;
               case END -> var7 - var23;
               default -> 0.0F;
            };
            if (var5) {
               place(var19, var0.x + var35, var0.y + var0.padTop + var24, var21, var23);
               var35 += var21 + var0.gap + var34;
            } else {
               place(var19, var0.x + var0.padLeft + var24, var0.y + var35, var23, var21);
               var35 += var21 + var0.gap + var34;
            }
         }
      }
   }

   public static float width(String var0, float var1) {
      return (float)(var0.length() * 6) * var1;
   }

   public static float lineHeight(float var0) {
      return 9.0F * var0;
   }

   public static List<String> wrapText(String var0, float var1, float var2, List<String> var3) {
      var3.clear();
      if (var0 != null && !var0.isEmpty()) {
         int var4 = Math.max(1, (int)(var1 / (6.0F * var2)));
         ArrayList<String> var5 = new ArrayList();

         for (String var9 : var0.split("\\s+")) {
            if (!var9.isEmpty()) {
               if (var9.length() <= var4) {
                  var5.add(var9);
               } else {
                  for (int var10 = 0; var10 < var9.length(); var10 += var4) {
                     var5.add(var9.substring(var10, Math.min(var9.length(), var10 + var4)));
                  }
               }
            }
         }

         for (String var12 : var5) {
            boolean var13 = false;
            if (!var3.isEmpty()) {
               String var14 = (String)var3.get(var3.size() - 1);
               if (!var14.isEmpty() && var14.length() + 1 + var12.length() <= var4) {
                  var3.set(var3.size() - 1, var14 + " " + var12);
                  var13 = true;
               }
            }

            if (!var13) {
               var3.add(var12);
            }
         }

         if (var3.isEmpty()) {
            var3.add("");
         }

         return var3;
      } else {
         var3.add("");
         return var3;
      }
   }

   public static String validate(FlexNode var0) {
      return validateNode(var0, 0.0F, 0.0F, Float.MAX_VALUE, Float.MAX_VALUE);
   }

   private static String validateNode(FlexNode var0, float var1, float var2, float var3, float var4) {
      String var5 = var0.id.isEmpty() ? (var0.label.isEmpty() ? "node" : "'" + var0.label + "'") : var0.id;
      if (!(var0.x < var1 - 0.5F) && !(var0.y < var2 - 0.5F) && !(var0.x + var0.w > var1 + var3 + 0.5F) && !(var0.y + var0.h > var2 + var4 + 0.5F)) {
         if (var0.text) {
            for (String var7 : var0.lines) {
               if (width(var7, var0.scale) > var0.w - var0.padLeft - var0.padRight + 0.5F) {
                  return var5 + ": wrapped line overflows node (" + var7 + ")";
               }
            }
         }

         FlexNode var10 = null;

         for (FlexNode var8 : var0.children) {
            if (var10 != null && var0.dir == FlexNode.Dir.COLUMN && var8.y < var10.y + var10.h - 0.5F) {
               return var8.id + " overlaps previous sibling " + var10.id;
            }

            if (var10 != null && var0.dir == FlexNode.Dir.ROW && var8.x < var10.x + var10.w - 0.5F) {
               return var8.id + " overlaps previous sibling " + var10.id;
            }

            var10 = var8;
         }

         for (FlexNode var13 : var0.children) {
            String var9 = validateNode(var13, var13.x, var13.y, var13.w, var13.h);
            if (var9 != null) {
               return var9;
            }
         }

         return null;
      } else {
         return var5
            + " escapes its viewport ("
            + (int)var0.x
            + ","
            + (int)var0.y
            + " "
            + (int)var0.w
            + "x"
            + (int)var0.h
            + " vs "
            + (int)var3
            + "x"
            + (int)var4
            + ")";
      }
   }

   private FlexLayout() {
   }
}
