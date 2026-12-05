package bf.ui.layout;

import java.util.ArrayList;
import java.util.IdentityHashMap;
import java.util.Map;
import org.lwjgl.util.yoga.YGSize;
import org.lwjgl.util.yoga.Yoga;

public final class YogaBackend {
   private static volatile Boolean probed;
   private static volatile boolean available;
   public static int layoutsComputed;

   public static boolean available() {
      if (probed == null) {
         synchronized (YogaBackend.class) {
            if (probed == null) {
               try {
                  long var1 = Yoga.YGNodeNew();
                  Yoga.YGNodeFree(var1);
                  available = true;
               } catch (Throwable var4) {
                  available = false;
               }

               probed = true;
            }
         }
      }

      return available;
   }

   public static boolean layout(FlexNode var0, float var1, float var2) {
      if (var0 != null && available()) {
         try {
            IdentityHashMap var3 = new IdentityHashMap();
            long var4 = build(var0, var3);
            Yoga.YGNodeStyleSetWidth(var4, var1);
            Yoga.YGNodeStyleSetHeight(var4, var2);
            Yoga.YGNodeCalculateLayout(var4, Float.NaN, Float.NaN, 1);
            copyBack(var0, var4, var3, 0.0F, 0.0F);
            freeTree(var4, var3);
            layoutsComputed++;
            return true;
         } catch (Throwable var6) {
            return false;
         }
      } else {
         return false;
      }
   }

   private static long build(FlexNode var0, Map<FlexNode, Long> var1) {
      long var2 = Yoga.YGNodeNew();
      var1.put(var0, var2);
      if (var0.dir == FlexNode.Dir.ROW) {
         Yoga.YGNodeStyleSetFlexDirection(var2, 2);
      } else {
         Yoga.YGNodeStyleSetFlexDirection(var2, 0);
      }

      switch (var0.justify) {
         case CENTER:
            Yoga.YGNodeStyleSetJustifyContent(var2, 1);
            break;
         case END:
            Yoga.YGNodeStyleSetJustifyContent(var2, 2);
            break;
         case BETWEEN:
            Yoga.YGNodeStyleSetJustifyContent(var2, 3);
      }

      switch (var0.align) {
         case CENTER:
            Yoga.YGNodeStyleSetAlignItems(var2, 2);
            break;
         case END:
            Yoga.YGNodeStyleSetAlignItems(var2, 3);
            break;
         case STRETCH:
            Yoga.YGNodeStyleSetAlignItems(var2, 4);
      }

      if (var0.grow > 0.0F) {
         Yoga.YGNodeStyleSetFlexGrow(var2, var0.grow);
      }

      if (var0.gap > 0.0F) {
         Yoga.YGNodeStyleSetGap(var2, 2, var0.gap);
      }

      if (var0.padLeft > 0.0F || var0.padRight > 0.0F || var0.padTop > 0.0F || var0.padBottom > 0.0F) {
         Yoga.YGNodeStyleSetPadding(var2, 0, var0.padLeft);
      }

      Yoga.YGNodeStyleSetPadding(var2, 2, var0.padRight);
      Yoga.YGNodeStyleSetPadding(var2, 1, var0.padTop);
      Yoga.YGNodeStyleSetPadding(var2, 3, var0.padBottom);
      if (var0.basis > 0.0F) {
         Yoga.YGNodeStyleSetFlexBasis(var2, var0.basis);
      }

      if (var0.crossSize > 0.0F) {
         if (var0.dir == FlexNode.Dir.ROW) {
            Yoga.YGNodeStyleSetHeight(var2, var0.crossSize);
         } else {
            Yoga.YGNodeStyleSetWidth(var2, var0.crossSize);
         }
      }

      if (var0.text) {
         Yoga.YGNodeSetMeasureFunc(var2, (var1x, var3, var4, var5x, var6x, var7) -> {
            float var8 = var3 == var3 && var3 >= 0.0F ? var3 : 100.0F;
            YGSize var9 = measureNode(var0, var8);
            var7.set(var9.width(), var9.height());
         });
      } else {
         for (FlexNode var5 : var0.children) {
            long var6 = build(var5, var1);
            Yoga.YGNodeInsertChild(var2, var6, Yoga.YGNodeGetChildCount(var2));
         }
      }

      return var2;
   }

   private static YGSize measureNode(FlexNode var0, float var1) {
      ArrayList<String> var2 = new ArrayList();
      float var3 = Math.max(8.0F, var1 - var0.padLeft - var0.padRight);
      FlexLayout.wrapText(var0.label, var3, var0.scale, var2);
      float var4 = 0.0F;

      for (String var6 : var2) {
         var4 = Math.max(var4, FlexLayout.width(var6, var0.scale));
      }

      YGSize var7 = YGSize.malloc();
      var7.set(
         var0.crossSize > 0.0F ? var0.crossSize : var4 + var0.padLeft + var0.padRight,
         (float)var2.size() * FlexLayout.lineHeight(var0.scale) + var0.padTop + var0.padBottom
      );
      return var7;
   }

   private static void copyBack(FlexNode var0, long var1, Map<FlexNode, Long> var3, float var4, float var5) {
      var0.x = var4 + Yoga.YGNodeLayoutGetLeft(var1);
      var0.y = var5 + Yoga.YGNodeLayoutGetTop(var1);
      var0.w = Yoga.YGNodeLayoutGetWidth(var1);
      var0.h = Yoga.YGNodeLayoutGetHeight(var1);
      if (var0.text) {
         var0.lines.clear();
         FlexLayout.wrapText(var0.label, Math.max(8.0F, var0.w - var0.padLeft - var0.padRight), var0.scale, var0.lines);
      }

      for (int var6 = 0; var6 < var0.children.size(); var6++) {
         FlexNode var7 = var0.children.get(var6);
         long var8 = (Long)var3.get(var7);
         copyBack(var7, var8, var3, var0.x, var0.y);
      }
   }

   private static void freeTree(long var0, Map<FlexNode, Long> var2) {
      for (Long var4 : var2.values()) {
         if (var4 != var0) {
            Yoga.YGNodeFree(var4);
         }
      }

      Yoga.YGNodeFree(var0);
   }

   private YogaBackend() {
   }
}
