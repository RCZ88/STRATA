package bf.game;

import java.util.Arrays;
import java.util.function.DoubleSupplier;
import org.lwjgl.glfw.GLFW;

public final class InputBuffer {
   public static final double WINDOW_SEC = 0.15;
   private final double[] pressAt = new double[InputBuffer.Action.values().length];
   private DoubleSupplier clock = () -> GLFW.glfwGetTime();

   public InputBuffer() {
      Arrays.fill(this.pressAt, -1.0E9);
   }

   public void setClock(DoubleSupplier var1) {
      this.clock = var1;
   }

   public void press(InputBuffer.Action var1) {
      this.pressAt[var1.ordinal()] = this.clock.getAsDouble();
   }

   public boolean pending(InputBuffer.Action var1) {
      return this.clock.getAsDouble() - this.pressAt[var1.ordinal()] <= 0.15;
   }

   public boolean consume(InputBuffer.Action var1) {
      if (this.pending(var1)) {
         this.pressAt[var1.ordinal()] = -1.0E9;
         return true;
      } else {
         return false;
      }
   }

   public void clear() {
      Arrays.fill(this.pressAt, -1.0E9);
   }

   public static enum Action {
      JUMP,
      ATTACK,
      DODGE,
      BLOCK;
   }
}
