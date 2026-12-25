package bf.gfx;

/**
 * R18 W4 — THE FEEL SETTINGS (accessibility knobs).
 *
 * Scales every motion channel of the R18 camera feel stack. THE
 * PHOTOSENSITIVITY CONTRACT: `flashClamp` caps ONLY the roll channel and
 * screen flashes — it can never reduce the translational shake (which
 * carries combat information); a photosensitive player keeps full impact
 * legibility with the spinning/strobing removed.
 *
 * Values sync from the SettingsRegistry rows (camera.* rows, persisted
 * flat keys) at boot, APPLY and test time. Defaults = 1.0 (canon feel).
 */
public final class FeelSettings {
   /** R2-a (A3): the MASTER feel clamp (0..1.5) - scales every camera
    * channel's gain (the camera applies it inside addTrauma; the six
    * per-channel clamps below stay independent). */
   public static volatile float masterIntensity = 1.0F;
   /** translational shake amplitude scale (0..1.5). 0 = motion sickness off. */
   public static volatile float shakeScale = 1.0F;
   /** camera roll amplitude scale (0..1.5) */
   public static volatile float rollScale = 1.0F;
   /** FOV kick scale (0..1.5). 0 disables the punch entirely. */
   public static volatile float fovKickScale = 1.0F;
   /** walk/land bob amplitude scale (0..1.5) */
   public static volatile float bobScale = 1.0F;
   /** hit-stop duration scale (0..1.5). 0 = no hit-stop. */
   public static volatile float hitstopScale = 1.0F;
   /** PHOTOSensitivity clamp (0..1): caps roll + flash ONLY (never shake). */
   public static volatile float flashClamp = 1.0F;
   /** TP shoulder offset (meters, 0..0.6) */
   public static volatile float tpShoulder = 0.32F;
   /** TP boom distance (meters). R28 W5: 3.2 -> 5.0 default (row range
    * 3.0..8.0) — the operator's "camera too close" report. */
   public static volatile float tpDistance = 5.0F;
   /** TP combat zoom (boom * 0.75 while attacking/locked on a close target) */
   public static volatile boolean tpCombatZoom = true;

   /** sync from the live Settings singleton (boot, APPLY, tests). Never throws. */
   public static void syncFromSettings() {
      try {
         Settings s = Settings.get();
         masterIntensity = (float) s.num("feelMasterIntensity", 1.0);
         shakeScale = (float) s.num("feelShakeScale", 1.0);
         rollScale = (float) s.num("feelRollScale", 1.0);
         fovKickScale = (float) s.num("feelFovKickScale", 1.0);
         bobScale = (float) s.num("feelBobScale", 1.0);
         hitstopScale = (float) s.num("feelHitstopScale", 1.0);
         flashClamp = (float) s.num("feelFlashClamp", 1.0);
         tpShoulder = (float) s.num("tpShoulder", 0.32);
         tpDistance = (float) s.num("tpDistance", 5.0);
         tpCombatZoom = s.bool("tpCombatZoom");
      } catch (Throwable ignored) {
         // headless / pre-boot: the canon defaults stand
      }
   }

   /** test override (restores canon on null) */
   public static void overrideForTest(float shake, float roll, float fovKick, float flash) {
      shakeScale = shake;
      rollScale = roll;
      fovKickScale = fovKick;
      flashClamp = flash;
   }

   /** R2 test override for the master clamp (restores canon on 1). */
   public static void overrideMasterForTest(float master) {
      masterIntensity = master;
   }

   private FeelSettings() {
   }
}
