package bf.gfx;

import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import com.google.gson.JsonPrimitive;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import java.util.Map.Entry;

public final class Settings {
   private static final Path FILE = Path.of("settings.json");
   private static final Settings INSTANCE = new Settings();
   public static final String[] PRESETS = new String[]{"low", "medium", "high", "ultra"};
   final Map<String, Boolean> flags = new HashMap<>();
   final Map<String, Double> nums = new HashMap<>();
   int scalePct = 100;
   public final boolean loadedFromFile;
   // v5.6.1: first-run default is MEDIUM (GI off) - on mid GPUs voxel GI re-uploads
   // made water/relight frames crawl (~4 fps reports). Players can still pick HIGH/ULTRA.
   public String presetName = "medium";
   public boolean manualPreset;
   public boolean dirty;

   public static Settings get() {
      return INSTANCE;
   }

   private Settings() {
      this.loadedFromFile = Files.exists(FILE);
      this.load();
   }

   public boolean bool(String var1) {
      return this.flags.getOrDefault(var1, true);
   }

   public void set(String var1, boolean var2) {
      this.flags.put(var1, var2);
      this.markDirty();
      this.save();
   }

   public void set(String var1, String var2) {
      if ("scale".equals(var1)) {
         try {
            this.scalePct = Math.max(50, Math.min(100, Integer.parseInt(var2)));
         } catch (NumberFormatException var4) {
         }
      }

      this.markDirty();
      this.save();
   }

   public double num(String var1, double var2) {
      return this.nums.getOrDefault(var1, var2);
   }

   public boolean hasNum(String var1) {
      return this.nums.containsKey(var1);
   }

   public void setNum(String var1, double var2) {
      this.nums.put(var1, var2);
      this.markDirty();
      this.save();
   }

   public boolean hasBool(String var1) {
      return this.flags.containsKey(var1);
   }

   public void setBool(String var1, boolean var2) {
      this.flags.put(var1, var2);
      this.markDirty();
      this.save();
   }

   public int scalePct() {
      return this.scalePct;
   }

   public int presetIdx() {
      for (int var1 = 0; var1 < PRESETS.length; var1++) {
         if (PRESETS[var1].equals(this.presetName)) {
            return var1;
         }
      }

      return 1;
   }

   public boolean freshInstall() {
      return !this.loadedFromFile;
   }

   public String stepDownName() {
      int var1 = this.presetIdx();
      return var1 > 0 ? PRESETS[var1 - 1] : null;
   }

   public void cyclePreset() {
      int var1 = this.presetIdx();
      this.presetName = PRESETS[(var1 + 1) % PRESETS.length];
      this.applyPreset(this.presetName);
      this.markUserPreset();
   }

   public void markUserPreset() {
      this.manualPreset = true;
      this.flags.put("manualPreset", true);
      this.markDirty();
      this.save();
   }

   public void setScalePct(int var1) {
      this.scalePct = Math.max(50, Math.min(100, var1));
      this.markDirty();
      this.save();
   }

   public void applyPreset(String var1) {
      this.presetName = var1;
      this.markDirty();
      switch (var1) {
         case "low":
            this.flags.put("rtgi", false);
            this.flags.put("pom", false);
            this.flags.put("ssr", false);
            this.flags.put("shadows", false);
            this.flags.put("denoise", true);
            this.flags.put("bloom", false);
            break;
         case "medium":
            this.flags.put("rtgi", false);
            this.flags.put("pom", false);
            this.flags.put("ssr", true);
            this.flags.put("shadows", true);
            this.flags.put("denoise", true);
            this.flags.put("bloom", true);
            break;
         case "high":
            this.flags.put("rtgi", true);
            this.flags.put("pom", true);
            this.flags.put("ssr", true);
            this.flags.put("shadows", true);
            this.flags.put("denoise", true);
            this.flags.put("bloom", true);
            break;
         default:
            this.flags.put("rtgi", true);
            this.flags.put("pom", true);
            this.flags.put("ssr", true);
            this.flags.put("shadows", true);
            this.flags.put("denoise", true);
            this.flags.put("bloom", true);
      }
      // v5.6.1: presets NO LONGER touch renderScale - graphics quality and
      // resolution are two separate settings (user request). scalePct stays
      // exactly what the user set in the RENDER SCALE row.
   }

   public boolean apply(Renderer var1) {
      Renderer.Rtx var2 = var1.rtx;
      var2.gi = this.bool("rtgi") ? (this.presetName.equals("ultra") ? 2 : 1) : 0;
      if (var1.softwareGL) {
         var2.gi = 0;
      }

      var2.ssr = this.bool("ssr") && !var1.softwareGL;
      var2.shadows = this.bool("shadows");
      var2.denoise = this.bool("denoise");
      var2.bloom = this.bool("bloom");
      var2.bloomHigh = this.bool("bloomHigh");
      var1.pom = this.bool("pom");
      boolean var3 = var2.renderScale != this.scalePct;
      var2.renderScale = var1.softwareGL ? 50 : this.scalePct;
      if (var3) {
         var1.requestResize();
      }

      return var3;
   }

   private void markDirty() {
      this.dirty = true;
   }

   public void poll(Renderer var1) {
      if (this.dirty) {
         this.dirty = false;
         this.apply(var1);
      }
   }

   private void load() {
      try {
         if (Files.exists(FILE)) {
            JsonObject var1 = (JsonObject)new Gson().fromJson(Files.readString(FILE), JsonObject.class);
            if (var1 != null) {
               for (Entry var3 : var1.entrySet()) {
                  if (((JsonElement)var3.getValue()).isJsonPrimitive()) {
                     JsonPrimitive var4 = ((JsonElement)var3.getValue()).getAsJsonPrimitive();
                     if (var4.isBoolean()) {
                        this.flags.put((String)var3.getKey(), var4.getAsBoolean());
                        if ("manualPreset".equals(var3.getKey())) {
                           this.manualPreset = var4.getAsBoolean();
                        }
                     } else if (var4.isNumber()) {
                        if ("scalePct".equals(var3.getKey())) {
                           this.scalePct = var4.getAsInt();
                        } else if ("renderDistance".equals(var3.getKey())) {
                           this.flags.put("renderDistanceRd", var4.getAsInt() > 0);
                        } else {
                           this.nums.put((String)var3.getKey(), var4.getAsDouble());
                        }
                     } else if (var4.isString() && "preset".equals(var3.getKey())) {
                        this.presetName = var4.getAsString();
                     }
                  }
               }
            }
         }
      } catch (Exception var5) {
      }
   }

   private void save() {
      try {
         JsonObject var1 = new JsonObject();

         for (Entry var3 : this.flags.entrySet()) {
            var1.addProperty((String)var3.getKey(), (Boolean)var3.getValue());
         }

         for (Entry var6 : this.nums.entrySet()) {
            var1.addProperty((String)var6.getKey(), (Number)var6.getValue());
         }

         var1.addProperty("preset", this.presetName);
         var1.addProperty("scalePct", this.scalePct);
         Files.writeString(FILE, new Gson().toJson(var1));
      } catch (Exception var4) {
      }
   }
}
