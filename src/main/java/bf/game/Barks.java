package bf.game;

import bf.world.save.WorldStateLedger;
import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;

public final class Barks {
   private static List<Barks.Bark> barks = new ArrayList<>();
   private static final Deque<Barks.Line> queue = new ArrayDeque<>();
   private static Barks.Line current;
   private static WorldStateLedger ledger;
   private static Barks.DoubleSupplierCompat clock;

   public static void load() {
      ArrayList var0 = new ArrayList();

      try {
         InputStream var2 = Barks.class.getResourceAsStream("/barks.json");
         if (var2 == null) {
            throw new IllegalStateException("barks.json not found");
         }

         String var1 = new String(var2.readAllBytes(), StandardCharsets.UTF_8);
         JsonObject var3 = (JsonObject)new Gson().fromJson(var1, JsonObject.class);

         for (JsonElement var6 : var3.getAsJsonArray("barks")) {
            JsonObject var7 = var6.getAsJsonObject();
            var0.add(
               new Barks.Bark(
                  var7.get("id").getAsString(),
                  var7.has("speaker") ? var7.get("speaker").getAsString() : "RADIO",
                  var7.has("kind") ? var7.get("kind").getAsString() : "ledger_bool",
                  var7.has("key") ? var7.get("key").getAsString() : "",
                  var7.has("value") ? var7.get("value").getAsInt() : 0,
                  var7.get("line").getAsString()
               )
            );
         }
      } catch (Exception var8) {
         System.err.println("[barks] barks.json load failed: " + var8);
      }

      barks = var0;
   }

   public static List<Barks.Bark> all() {
      return barks;
   }

   public static int count() {
      return barks.size();
   }

   public static void attach(WorldStateLedger var0, Barks.DoubleSupplierCompat var1) {
      ledger = var0;
      clock = var1;
      evaluate();
   }

   public static void evaluate() {
      if (ledger != null) {
         for (Barks.Bark var1 : barks) {
            if (!ledger.getBool("bark.heard." + var1.id) && triggerMet(var1)) {
               fire(var1);
            }
         }
      }
   }

   public static void onWorldStart() {
      if (ledger != null) {
         for (Barks.Bark var1 : barks) {
            if ("world_start".equals(var1.kind) && !ledger.getBool("bark.heard." + var1.id)) {
               fire(var1);
            }
         }
      }
   }

   private static boolean triggerMet(Barks.Bark var0) {
      String var1 = var0.kind;
      switch (var1) {
         case "world_start":
            return false;
         case "ledger_bool":
            return ledger.getBool(var0.key);
         case "int_at_least":
            return ledger.getInt(var0.key, 0) >= var0.value;
         default:
            return false;
      }
   }

   private static void fire(Barks.Bark var0) {
      ledger.setBool("bark.heard." + var0.id, true);
      double var1 = clock != null ? clock.getAsDouble() : 0.0;
      int var3 = var0.line.trim().split("\\s+").length;
      queue.add(new Barks.Line(var0.speaker, var0.line, true, var1, 2.2 + 0.22 * (double)var3));
      System.out.println("[bark] " + var0.id + " (" + var0.speaker + ")");
   }

   public static void pushRadio(String var0, String var1, double var2) {
      double var4 = clock != null ? clock.getAsDouble() : 0.0;
      int var6 = var1.trim().split("\\s+").length;
      double var7 = 2.2 + 0.22 * (double)var6;
      queue.add(new Barks.Line(var0, var1, true, var4, Math.max(var7, var2)));
   }

   public static Barks.Line poll(double var0) {
      if (current != null && var0 > current.showUntil) {
         current = null;
      }

      if (current == null && !queue.isEmpty()) {
         current = queue.poll();
      }

      return current;
   }

   public static void clearForTest() {
      queue.clear();
      current = null;
   }

   public static int queuedForTest() {
      return queue.size();
   }

   private Barks() {
   }

   public static record Bark(String id, String speaker, String kind, String key, int value, String line) {
   }

   public interface DoubleSupplierCompat {
      double getAsDouble();
   }

   public static final class Line {
      public final String speaker;
      public final String text;
      public final boolean radio;
      public final double showUntil;

      Line(String var1, String var2, boolean var3, double var4, double var6) {
         this.speaker = var1;
         this.text = var2;
         this.radio = var3;
         this.showUntil = var4 + var6;
      }
   }
}
