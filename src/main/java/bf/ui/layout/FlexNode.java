package bf.ui.layout;

import java.util.ArrayList;
import java.util.List;

public final class FlexNode {
   public final String id;
   public final boolean text;
   public FlexNode.Dir dir = FlexNode.Dir.COLUMN;
   public FlexNode.Justify justify = FlexNode.Justify.START;
   public FlexNode.Align align = FlexNode.Align.START;
   public float grow;
   public float basis = -1.0F;
   public float crossSize = -1.0F;
   public float padLeft;
   public float padRight;
   public float padTop;
   public float padBottom;
   public float gap;
   public String label = "";
   public float scale = 1.0F;
   public final List<String> lines = new ArrayList<>();
   public boolean scrollable;
   public float scrollY;
   public String style = "text";
   public float x;
   public float y;
   public float w;
   public float h;
   public float measuredMain;
   public float measuredCross;
   public float intrinsicW;
   public float intrinsicH;
   public final List<FlexNode> children = new ArrayList<>();

   private FlexNode(String var1, boolean var2) {
      this.id = var1 == null ? "" : var1;
      this.text = var2;
   }

   public static FlexNode column(String var0) {
      FlexNode var1 = new FlexNode(var0, false);
      var1.dir = FlexNode.Dir.COLUMN;
      return var1;
   }

   public static FlexNode row(String var0) {
      FlexNode var1 = new FlexNode(var0, false);
      var1.dir = FlexNode.Dir.ROW;
      return var1;
   }

   public static FlexNode text(String var0, String var1, float var2) {
      FlexNode var3 = new FlexNode(var0, true);
      var3.label = var1 == null ? "" : var1;
      var3.scale = var2;
      return var3;
   }

   public static FlexNode spacer(String var0, float var1) {
      FlexNode var2 = new FlexNode(var0, false);
      var2.basis = var1;
      var2.measuredMain = var1;
      return var2;
   }

   public FlexNode add(FlexNode var1) {
      this.children.add(var1);
      return this;
   }

   public FlexNode pad(float var1) {
      this.padLeft = this.padRight = this.padTop = this.padBottom = var1;
      return this;
   }

   public FlexNode pad(float var1, float var2) {
      this.padLeft = this.padRight = var1;
      this.padTop = this.padBottom = var2;
      return this;
   }

   public FlexNode gap(float var1) {
      this.gap = var1;
      return this;
   }

   public FlexNode setGrow(float var1) {
      this.grow = var1;
      return this;
   }

   public FlexNode basis(float var1) {
      this.basis = var1;
      return this;
   }

   public FlexNode cross(float var1) {
      this.crossSize = var1;
      return this;
   }

   public FlexNode center() {
      this.justify = FlexNode.Justify.CENTER;
      this.align = FlexNode.Align.CENTER;
      return this;
   }

   public float[] rect() {
      return new float[]{this.x, this.y, this.w, this.h};
   }

   public boolean hits(float var1, float var2) {
      return var1 >= this.x && var1 <= this.x + this.w && var2 >= this.y && var2 <= this.y + this.h;
   }

   public FlexNode hitTest(float var1, float var2) {
      for (int var3 = this.children.size() - 1; var3 >= 0; var3--) {
         FlexNode var4 = this.children.get(var3).hitTest(var1, var2);
         if (var4 != null) {
            return var4;
         }
      }

      return !this.id.isEmpty() && this.hits(var1, var2) ? this : null;
   }

   public float contentTop() {
      return this.padTop;
   }

   public static enum Align {
      START,
      CENTER,
      END,
      STRETCH;
   }

   public static enum Dir {
      ROW,
      COLUMN;
   }

   public static enum Justify {
      START,
      CENTER,
      END,
      BETWEEN;
   }
}
