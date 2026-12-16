package bf.game;

/**
 * S7 TACTICAL OVERHAUL - SIMULATION settings state.
 *
 * The typed settings registry owns three SIMULATION rows (sim.timeScale,
 * sim.freezeTime, sim.autosaveSec); SettingsRegistry.applyOne() pushes the
 * applied values into these PUBLIC STATIC fields. Main-side consumers read
 * them (wired at integration - this class deliberately has no Main-side
 * coupling so the UI ships independently):
 *
 *   timeScale   - world tick multiplier. 0.5f..2.0f (50/75/100/150/200%).
 *                 The sim step multiplies its dt by this factor; 1.0f is
 *                 the canon 20 TPS feel. Values outside the range clamp.
 *   freezeTime  - when true the world clock, mob brains and machines idle
 *                 while the player + UI stay live (a creative/inspection
 *                 aid). Default false (canon: the grid never sleeps).
 *   autosaveSec - autosave cadence in seconds, 30..300 (the /autosave
 *                 command range). Default 60s.
 *
 * Headless-safe: pure static fields, no GL, no world refs.
 */
public final class SimSettings {
    /** world tick multiplier (0.5f..2.0f, default 1.0f = canon 20 TPS feel). */
    public static float timeScale = 1.0F;

    /** true = world clock/mobs/machines idle while the player stays live. */
    public static boolean freezeTime = false;

    /** autosave cadence in seconds (30..300, default 60). */
    public static int autosaveSec = 60;

    /** bumped on every settings-side write; Main pushes to world/state on change. */
    public static volatile int rev = 0;

    private SimSettings() {
    }

    /** clamped setter used by the registry consumer (never trust the slider). */
    public static void setTimeScale(float v) {
        timeScale = Math.max(0.5F, Math.min(2.0F, v));
        rev++;
    }

    /** clamped setter used by the registry consumer. */
    public static void setAutosaveSec(int v) {
        autosaveSec = Math.max(30, Math.min(300, v));
        rev++;
    }

    /** registry consumer path for the freeze toggle (bumps the rev). */
    public static void setFreezeTime(boolean v) {
        freezeTime = v;
        rev++;
    }
}
