package bf.game;

import bf.world.save.WorldStateLedger;
import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

public final class RelayLogs {
   private static List<RelayLogs.LogEntry> logs = new ArrayList<>();

   public static void load() {
      ArrayList var0 = new ArrayList();

      try {
         InputStream var1 = RelayLogs.class.getResourceAsStream("/relay_logs.json");
         if (var1 == null) {
            throw new IllegalStateException("relay_logs.json not found");
         }

         JsonObject var2 = (JsonObject)new Gson().fromJson(new String(var1.readAllBytes(), StandardCharsets.UTF_8), JsonObject.class);

         for (JsonElement var5 : var2.getAsJsonArray("logs")) {
            JsonObject var6 = var5.getAsJsonObject();
            var0.add(new RelayLogs.LogEntry(var6.get("id").getAsString(), var6.get("speaker").getAsString(), var6.get("line").getAsString()));
         }
      } catch (Exception var7) {
         System.err.println("[logs] relay_logs.json load failed: " + var7);
      }

      logs = var0;
   }

   public static List<RelayLogs.LogEntry> all() {
      return logs;
   }

   public static int count() {
      return logs.size();
   }

   public static RelayLogs.LogEntry nextFor(WorldStateLedger var0) {
      for (RelayLogs.LogEntry var2 : logs) {
         if (!var0.getBool("log.heard." + var2.id)) {
            return var2;
         }
      }

      return logs.isEmpty() ? null : logs.get(logs.size() - 1);
   }

   public static void play(RelayLogs.LogEntry var0, WorldStateLedger var1) {
      if (var0 != null && var1 != null) {
         var1.setBool("log.heard." + var0.id, true);
         Barks.pushRadio(var0.speaker, var0.line, 4.0);
         System.out.println("[log] playing " + var0.id);
      }
   }

   private RelayLogs() {
   }

   public static record LogEntry(String id, String speaker, String line) {
      public String logId() {
         return this.id;
      }
   }
}
