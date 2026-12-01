package bf.game;

import bf.world.save.WorldStateLedger;
import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;

/**
 * STRATA PHASE 10: THE 12 BLACK-BOX LOGS (Story canon, verbatim text).
 *
 * One Relay Console per log. A console plays only when its local grid is
 * powered - every log is a reward for engineering. Reading a console plays
 * the next unheard log (ascending stratum order) as a subtitle and marks it
 * heard in the ledger ({@code log.heard.<id>}, persisted). Re-reading a
 * console with everything heard replays the last stratum-appropriate log.
 */
public final class RelayLogs {

    public record LogEntry(String id, String speaker, String line) { public String logId() { return id; } }

    private static List<LogEntry> logs = new ArrayList<>();

    /** Loads relay_logs.json. Never throws - a broken file means a quiet grid. */
    public static void load() {
        List<LogEntry> out = new ArrayList<>();
        try {
            InputStream in = RelayLogs.class.getResourceAsStream("/relay_logs.json");
            if (in == null) throw new IllegalStateException("relay_logs.json not found");
            JsonObject root = new Gson().fromJson(
                    new String(in.readAllBytes(), StandardCharsets.UTF_8), JsonObject.class);
            JsonArray arr = root.getAsJsonArray("logs");
            for (JsonElement el : arr) {
                JsonObject o = el.getAsJsonObject();
                out.add(new LogEntry(o.get("id").getAsString(),
                        o.get("speaker").getAsString(), o.get("line").getAsString()));
            }
        } catch (Exception e) {
            System.err.println("[logs] relay_logs.json load failed: " + e);
        }
        logs = out;
    }

    public static List<LogEntry> all() { return logs; }

    public static int count() { return logs.size(); }

    /**
     * The next unheard log for a console, or (when everything is heard) the
     * final log - consoles are replayable archives.
     *
     * @param heardStratumMax the highest stratum the console may draw from
     *                        (relay pylons read their own stratum; field
     *                        consoles read everything heard so far)
     */
    public static LogEntry nextFor(WorldStateLedger ledger) {
        for (LogEntry l : logs)
            if (!ledger.getBool("log.heard." + l.id)) return l;
        return logs.isEmpty() ? null : logs.get(logs.size() - 1);
    }

    /** Marks a log heard (ledger-persisted) and queues its subtitle. */
    public static void play(LogEntry l, WorldStateLedger ledger) {
        if (l == null || ledger == null) return;
        ledger.setBool("log.heard." + l.id, true);
        Barks.pushRadio(l.speaker, l.line, 4.0);
        System.out.println("[log] playing " + l.id);
    }

    private RelayLogs() { }
}
