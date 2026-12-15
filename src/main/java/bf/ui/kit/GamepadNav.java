package bf.ui.kit;

import org.lwjgl.glfw.GLFW;
import org.lwjgl.glfw.GLFWGamepadState;

/**
 * R14 C1 - GAME CONTROLLER NAVIGATION.
 *
 * Polls GLFW gamepads once per frame and drives the UiKit focus model:
 *   left stick / dpad  -> directional focus moves (with repeat ramping)
 *   A (cross)          -> activate the focused control
 *   B (circle)         -> cancel / back (host screen stack)
 *   Y (triangle)       -> cycle focus forward (like TAB)
 *   X (square)         -> cycle focus backward (like Shift+TAB)
 *   LB / RB            -> prev / next tab group
 *   right stick Y      -> scroll the hovered/last scroll-area
 *   RT (as a button)   -> click (toggles/sliders)
 *
 * Works through the SAME KitApp.activate path as mouse clicks, so a
 * production screen needs zero controller-specific code.
 */
public final class GamepadNav {
    private static boolean present;
    private static String name = "";
    private static final float[] axisPrev = new float[8];
    private static int dpadRepeatCooldown;
    private static boolean aHeld, bHeld, yHeld, xHeld, lbHeld, rbHeld;

    private GamepadNav() {
    }

    /** scan joysticks for a mapped gamepad (call at boot + on connect). */
    public static void rescan() {
        present = false;
        for (int j = GLFW.GLFW_JOYSTICK_1; j <= GLFW.GLFW_JOYSTICK_LAST; j++) {
            if (GLFW.glfwJoystickPresent(j) && GLFW.glfwJoystickIsGamepad(j)) {
                present = true;
                name = GLFW.glfwGetGamepadName(j);
                return;
            }
        }
    }

    public static boolean present() {
        return present;
    }

    public static String name() {
        return name;
    }

    /** live button test (used for the in-UI controller detection chip). */
    public static boolean connectedNow() {
        for (int j = GLFW.GLFW_JOYSTICK_1; j <= GLFW.GLFW_JOYSTICK_LAST; j++) {
            if (GLFW.glfwJoystickPresent(j) && GLFW.glfwJoystickIsGamepad(j)) {
                return true;
            }
        }
        return false;
    }

    private static boolean pressed(GLFWGamepadState st, int button) {
        return st.buttons(button) == GLFW.GLFW_PRESS;
    }

    /** edge-triggered helper: fires only on press transitions. */
    private static boolean edge(boolean held, boolean now) {
        return now && !held;
    }

    /** one poll tick. All dispatch goes through KitApp (never gameplay). */
    public static void poll(float dt) {
        if (!connectedNow()) {
            if (present) {
                present = false;
                KitApp.onGamepad(false, name);
            }
            return;
        }
        if (!present) {
            present = true;
            KitApp.onGamepad(true, name);
        }
        GLFWGamepadState st = GLFWGamepadState.malloc();
        try {
            for (int j = GLFW.GLFW_JOYSTICK_1; j <= GLFW.GLFW_JOYSTICK_LAST; j++) {
                if (GLFW.glfwJoystickPresent(j) && GLFW.glfwJoystickIsGamepad(j)) {
                    GLFW.glfwGetGamepadState(j, st);
                    pollState(st, dt);
                    return;
                }
            }
        } finally {
            st.free();
        }
    }

    private static void pollState(GLFWGamepadState st, float dt) {
        if (!KitApp.active()) {
            clearHeld();
            return;
        }
        float lx = st.axes(GLFW.GLFW_GAMEPAD_AXIS_LEFT_X);
        float ly = st.axes(GLFW.GLFW_GAMEPAD_AXIS_LEFT_Y);
        float dead = 0.35F;

        // focus moves: dpad edges + stick deflection with repeat ramping
        dpadRepeatCooldown -= (int)(dt * 1000);
        boolean dpadL = pressed(st, GLFW.GLFW_GAMEPAD_BUTTON_DPAD_LEFT) || lx < -dead;
        boolean dpadR = pressed(st, GLFW.GLFW_GAMEPAD_BUTTON_DPAD_RIGHT) || lx > dead;
        boolean dpadU = pressed(st, GLFW.GLFW_GAMEPAD_BUTTON_DPAD_UP) || ly < -dead;
        boolean dpadD = pressed(st, GLFW.GLFW_GAMEPAD_BUTTON_DPAD_DOWN) || ly > dead;
        boolean anyDir = dpadL || dpadR || dpadU || dpadD;
        if (anyDir && dpadRepeatCooldown <= 0) {
            if (dpadL) KitApp.gamepadFocus(263);
            if (dpadR) KitApp.gamepadFocus(262);
            if (dpadU) KitApp.gamepadFocus(265);
            if (dpadD) KitApp.gamepadFocus(264);
            // first move immediately, repeats ease in for held directions
            dpadRepeatCooldown = firstOrRepeat();
        }
        if (!anyDir) dpadRepeatCooldown = 0;

        boolean aNow = pressed(st, GLFW.GLFW_GAMEPAD_BUTTON_A);
        boolean bNow = pressed(st, GLFW.GLFW_GAMEPAD_BUTTON_B);
        boolean yNow = pressed(st, GLFW.GLFW_GAMEPAD_BUTTON_Y);
        boolean xNow = pressed(st, GLFW.GLFW_GAMEPAD_BUTTON_X);
        boolean lbNow = pressed(st, GLFW.GLFW_GAMEPAD_BUTTON_LEFT_BUMPER);
        boolean rbNow = pressed(st, GLFW.GLFW_GAMEPAD_BUTTON_RIGHT_BUMPER);

        if (edge(aHeld, aNow)) KitApp.gamepadActivate();
        if (edge(bHeld, bNow)) KitApp.gamepadCancel();
        if (edge(yHeld, yNow)) KitApp.gamepadTab(true);
        if (edge(xHeld, xNow)) KitApp.gamepadTab(false);
        if (edge(lbHeld, lbNow)) KitApp.gamepadTabGroup(-1);
        if (edge(rbHeld, rbNow)) KitApp.gamepadTabGroup(1);

        aHeld = aNow;
        bHeld = bNow;
        yHeld = yNow;
        xHeld = xNow;
        lbHeld = lbNow;
        rbHeld = rbNow;

        // right stick Y -> scroll (continuous, eased)
        float ry = st.axes(GLFW.GLFW_GAMEPAD_AXIS_RIGHT_Y);
        if (Math.abs(ry) > 0.3F) {
            KitApp.gamepadScroll(-ry * dt * 600.0F);
        }
    }

    private static int firstOrRepeat() {
        return dpadRepeatCooldown == 0 ? 320 : 130;
    }

    private static void clearHeld() {
        aHeld = bHeld = yHeld = xHeld = lbHeld = rbHeld = false;
    }
}
