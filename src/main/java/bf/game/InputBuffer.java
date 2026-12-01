package bf.game;

import java.util.function.DoubleSupplier;

import static org.lwjgl.glfw.GLFW.glfwGetTime;

/**
 * STRATA Phase 2B: a small 150 ms input buffer for moment-to-moment actions.
 * Presses that land slightly early (mid-swing, mid-dodge, mid-stagger) are
 * remembered and consumed on the first tick the action becomes legal, so
 * combat feels responsive instead of eating inputs.
 */
public final class InputBuffer {
    public enum Action { JUMP, ATTACK, DODGE, BLOCK }

    public static final double WINDOW_SEC = 0.150;

    private final double[] pressAt = new double[Action.values().length];
    private DoubleSupplier clock = () -> glfwGetTime();

    public InputBuffer() {
        java.util.Arrays.fill(pressAt, -1e9);
    }

    /** Tests inject a deterministic clock; production uses glfwGetTime(). */
    public void setClock(DoubleSupplier seconds) { clock = seconds; }

    /** Record a press edge. */
    public void press(Action a) {
        pressAt[a.ordinal()] = clock.getAsDouble();
    }

    /** True when the action was pressed within the 150 ms window (not consumed). */
    public boolean pending(Action a) {
        return clock.getAsDouble() - pressAt[a.ordinal()] <= WINDOW_SEC;
    }

    /** Consume a buffered press: true exactly once per press. */
    public boolean consume(Action a) {
        if (pending(a)) {
            pressAt[a.ordinal()] = -1e9;
            return true;
        }
        return false;
    }

    public void clear() { java.util.Arrays.fill(pressAt, -1e9); }
}
