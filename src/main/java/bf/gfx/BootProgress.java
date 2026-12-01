package bf.gfx;

/**
 * PHASE 1.2: the boot-progress contract. Renderer.init reports every heavy
 * stage (atlas bake, each shader compile, phase-7 resources) through this as
 * it runs, so the {@link BootOverlay} can draw a live, finite progress
 * indicator that never gets stuck and never blocks the render loop (the
 * overlay itself polls + swaps between steps).
 */
public interface BootProgress {
    /**
     * One boot stage finished / started.
     *
     * @param label          short human label ("SHADERS 7/20 - CHUNK")
     * @param totalStepsHint  running total-step estimate (grows as the boot
     *                       discovers more stages; the bar clamps to it)
     */
    void bootStep(String label, int totalStepsHint);
}
