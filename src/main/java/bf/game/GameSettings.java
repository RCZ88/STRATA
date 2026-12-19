package bf.game;

import bf.gfx.Settings;

public final class GameSettings {
   private static volatile GameSettings.Live live = new GameSettings.SimpleLive();

   private GameSettings() {
   }

   public static void bind(GameSettings.Live var0) {
      live = (GameSettings.Live)(var0 == null ? new GameSettings.SimpleLive() : var0);
   }

   public static GameSettings.Live live() {
      return live;
   }

   public static boolean setAndApply(String var0, Object var1) {
      switch (var0) {
         case "fov":
            float var14 = clampf(toDouble(var1), 55.0F, 110.0F);
            live.fov(var14);
            Settings.get().setNum("fov", (double)var14);
            break;
         case "exposure":
            float var13 = (float)Math.round(clampf(toDouble(var1), 0.3F, 3.0F) * 100.0F) / 100.0F;
            live.exposure(var13);
            Settings.get().setNum("exposure", (double)var13);
            break;
         case "sens":
            float var12 = (float)Math.round(clampf(toDouble(var1), 0.25F, 3.0F) * 100.0F) / 100.0F;
            live.sensitivity(var12);
            Settings.get().setNum("sens", (double)var12);
            break;
         case "masterGain":
            float var11 = clampf(toDouble(var1), 0.0F, 1.0F);
            live.masterGain(var11);
            Settings.get().setNum("masterGain", (double)var11);
            break;
         case "radius":
            int var10 = Math.round(clampf(toDouble(var1), 2.0F, 16.0F));
            live.radius(var10);
            Settings.get().setNum("radius", (double)var10);
            break;
         case "gamemode":
            boolean var9 = toBoolean(var1);
            live.creative(var9);
            Settings.get().setBool("gamemode", var9);
            break;
         case "invertY":
            boolean var8 = toBoolean(var1);
            live.invertY(var8);
            Settings.get().setBool("invertY", var8);
            break;
         case "stepAssist":
            boolean var7 = toBoolean(var1);
            live.stepAssist(var7);
            Settings.get().setBool("stepAssist", var7);
            break;
         case "autosave":
            int var6 = (int)Math.round(toDouble(var1));
            live.autosaveSec(var6);
            Settings.get().setNum("autosave", (double)var6);
            break;
         case "timeOfDay":
            double var4 = clampd(toDouble(var1), 0.0, 1.0);
            live.timeOfDay(var4);
            Settings.get().setNum("timeOfDay", var4);
            break;
         default:
            return false;
      }

      return true;
   }

   public static void loadAndApply() {
      Settings var0 = Settings.get();
      if (var0.hasNum("fov")) {
         setAndApply("fov", var0.num("fov", 70.0));
      }

      if (var0.hasNum("exposure")) {
         setAndApply("exposure", var0.num("exposure", 1.0));
      }

      if (var0.hasNum("sens")) {
         setAndApply("sens", var0.num("sens", 1.0));
      }

      if (var0.hasNum("masterGain")) {
         setAndApply("masterGain", var0.num("masterGain", 1.0));
      }

      if (var0.hasBool("invertY")) {
         setAndApply("invertY", var0.bool("invertY") ? Boolean.TRUE : Boolean.FALSE);
      }

      if (var0.hasBool("stepAssist")) {
         setAndApply("stepAssist", var0.bool("stepAssist") ? Boolean.TRUE : Boolean.FALSE);
      }

      // STRATA 1.0: VIEW DISTANCE now restores at boot (it was saved but
      // never loaded, so the world radius silently reset every session).
      if (var0.hasNum("radius")) {
         setAndApply("radius", var0.num("radius", 8.0));
      }
   }

   private static double toDouble(Object var0) {
      if (var0 instanceof Number var3) {
         return var3.doubleValue();
      } else if (var0 instanceof Boolean var1) {
         return var1 ? 1.0 : 0.0;
      } else {
         try {
            return Double.parseDouble(String.valueOf(var0));
         } catch (Exception var2) {
            return 0.0;
         }
      }
   }

   private static boolean toBoolean(Object var0) {
      if (var0 instanceof Boolean var2) {
         return var2;
      } else {
         return var0 instanceof Number var1 ? var1.doubleValue() != 0.0 : Boolean.parseBoolean(String.valueOf(var0));
      }
   }

   private static float clampf(double var0, float var2, float var3) {
      return Math.max(var2, Math.min(var3, (float)var0));
   }

   private static double clampd(double var0, double var2, double var4) {
      return Math.max(var2, Math.min(var4, var0));
   }

   public interface Live {
      float fov();

      void fov(float var1);

      float exposure();

      void exposure(float var1);

      float sensitivity();

      void sensitivity(float var1);

      float masterGain();

      void masterGain(float var1);

      int radius();

      void radius(int var1);

      boolean creative();

      void creative(boolean var1);

      boolean invertY();

      void invertY(boolean var1);

      boolean stepAssist();

      void stepAssist(boolean var1);

      int autosaveSec();

      void autosaveSec(int var1);

      double timeOfDay();

      void timeOfDay(double var1);
   }

   public static final class SimpleLive implements GameSettings.Live {
      public float fov = 70.0F;
      public float exposure = 1.0F;
      public float sensitivity = 1.0F;
      public float masterGain = 1.0F;
      public int radius = 8;
      public int autosaveSec = 60;
      public boolean creative;
      public boolean invertY;
      public boolean stepAssist = true;
      public double timeOfDay;

      @Override
      public float fov() {
         return this.fov;
      }

      @Override
      public void fov(float var1) {
         this.fov = var1;
      }

      @Override
      public float exposure() {
         return this.exposure;
      }

      @Override
      public void exposure(float var1) {
         this.exposure = var1;
      }

      @Override
      public float sensitivity() {
         return this.sensitivity;
      }

      @Override
      public void sensitivity(float var1) {
         this.sensitivity = var1;
      }

      @Override
      public float masterGain() {
         return this.masterGain;
      }

      @Override
      public void masterGain(float var1) {
         this.masterGain = var1;
      }

      @Override
      public int radius() {
         return this.radius;
      }

      @Override
      public void radius(int var1) {
         this.radius = var1;
      }

      @Override
      public boolean creative() {
         return this.creative;
      }

      @Override
      public void creative(boolean var1) {
         this.creative = var1;
      }

      @Override
      public boolean invertY() {
         return this.invertY;
      }

      @Override
      public void invertY(boolean var1) {
         this.invertY = var1;
      }

      @Override
      public boolean stepAssist() {
         return this.stepAssist;
      }

      @Override
      public void stepAssist(boolean var1) {
         this.stepAssist = var1;
      }

      @Override
      public int autosaveSec() {
         return this.autosaveSec;
      }

      @Override
      public void autosaveSec(int var1) {
         this.autosaveSec = var1;
      }

      @Override
      public double timeOfDay() {
         return this.timeOfDay;
      }

      @Override
      public void timeOfDay(double var1) {
         this.timeOfDay = var1;
      }
   }
}
