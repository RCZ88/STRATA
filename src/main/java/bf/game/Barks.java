package bf.game;

import bf.world.save.WorldStateLedger;
import com.google.gson.Gson;
import com.google.gson.JsonArray;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.List;

/**
 * STRATA PHASE 10: THE BARK SYSTEM - the 24 lines of hub dialogue
 * (Story and Script canon) delivered as diegetic subtitles.
 *
 * Canon rules implemented here:
 *  - each bark fires ONCE per seed, the first time its trigger is true
 *    (the fire-once flag is the ledger key {@code bark.heard.<id>}, so it
 *    persists across saves);
 *  - two barks never talk over each other - lines queue and play serially;
 *  - every line is short (canon cap: 12 words) and holds on screen roughly
 *    2.2 s + 0.22 s per word;
 *  - the hub NPC bodies do not exist yet (npc_kaelen / npc_unit07 /
 *    npc_okafor are Design Bridge briefs), so every line plays over the rig
 *    radio with the static-burst mark - the subtitle layer is exactly where
 *    spoken-aloud lines land once the bodies arrive.
 *
 * Triggers: {@code world_start} (fresh seeds), {@code ledger_bool},
 * {@code int_at_least} (Night Debt tiers, turbine repairs, reservoir
 * stages). Evaluation rides the ledger pub/sub bus, so a milestone firing
 * instantly queues its bark.
 */
public final class Barks {

    public record Bark(String id, String speaker, String kind, String key, int value, String line) { }

    /** One rendered subtitle line. */
    public static final class Line {
        public final String speaker, text;
        public final boolean radio;
        public final double showUntil;
        Line(String speaker, String text, boolean radio, double now, double durationSec) {
            this.speaker = speaker;
            this.text = text;
            this.radio = radio;
            this.showUntil = now + durationSec;
        }
    }

    private static List<Bark> barks = new ArrayList<>();
    private static final Deque<Line> queue = new ArrayDeque<>();
    private static Line current;
    private static WorldStateLedger ledger;
    private static DoubleSupplierCompat clock;

    /** Minimal time source so headless tests can drive the queue. */
    public interface DoubleSupplierCompat { double getAsDouble(); }

    // ------------------------------------------------------------------ loading

    /** Loads barks.json. Never throws - a broken file means a silent radio. */
    public static void load() {
        List<Bark> out = new ArrayList<>();
        try {
            String json;
            InputStream in = Barks.class.getResourceAsStream("/barks.json");
            if (in == null) throw new IllegalStateException("barks.json not found");
            json = new String(in.readAllBytes(), StandardCharsets.UTF_8);
            JsonObject root = new Gson().fromJson(json, JsonObject.class);
            JsonArray arr = root.getAsJsonArray("barks");
            for (JsonElement el : arr) {
                JsonObject o = el.getAsJsonObject();
                out.add(new Bark(
                        o.get("id").getAsString(),
                        o.has("speaker") ? o.get("speaker").getAsString() : "RADIO",
                        o.has("kind") ? o.get("kind").getAsString() : "ledger_bool",
                        o.has("key") ? o.get("key").getAsString() : "",
                        o.has("value") ? o.get("value").getAsInt() : 0,
                        o.get("line").getAsString()));
            }
        } catch (Exception e) {
            System.err.println("[barks] barks.json load failed: " + e);
        }
        barks = out;
    }

    public static List<Bark> all() { return barks; }

    public static int count() { return barks.size(); }

    // ------------------------------------------------------------------ wiring

    /** Binds the ledger + clock and evaluates immediately (boot restore). */
    public static void attach(WorldStateLedger led, DoubleSupplierCompat time) {
        ledger = led;
        clock = time;
        evaluate();
    }

    /** Evaluates every armed trigger; fires those satisfied (once each). */
    public static void evaluate() {
        if (ledger == null) return;
        for (Bark b : barks) {
            if (ledger.getBool("bark.heard." + b.id)) continue;
            if (!triggerMet(b)) continue;
            fire(b);
        }
    }

    /** A fresh seed: fires the game-start bark once per save. */
    public static void onWorldStart() {
        if (ledger == null) return;
        for (Bark b : barks) {
            if (!"world_start".equals(b.kind)) continue;
            if (ledger.getBool("bark.heard." + b.id)) continue;
            fire(b);
        }
    }

    private static boolean triggerMet(Bark b) {
        switch (b.kind) {
            case "world_start": return false;   // only via onWorldStart()
            case "ledger_bool": return ledger.getBool(b.key);
            case "int_at_least": return ledger.getInt(b.key, 0) >= b.value;
            default: return false;
        }
    }

    private static void fire(Bark b) {
        ledger.setBool("bark.heard." + b.id, true);
        double now = clock != null ? clock.getAsDouble() : 0;
        int words = b.line.trim().split("\\s+").length;
        queue.add(new Line(b.speaker, b.line, true, now, 2.2 + 0.22 * words));   // radio until hub bodies exist
        System.out.println("[bark] " + b.id + " (" + b.speaker + ")");
    }

    /** Queues an arbitrary radio line (relay-console logs use it).
     *  {@code minDuration} never shortens the canonical word-rate duration. */
    public static void pushRadio(String speaker, String text, double minDuration) {
        double now = clock != null ? clock.getAsDouble() : 0;
        int words = text.trim().split("\\s+").length;
        double dur = 2.2 + 0.22 * words;
        queue.add(new Line(speaker, text, true, now, Math.max(dur, minDuration)));
    }

    // ------------------------------------------------------------------ render pull

    /** Advances the queue; returns the line to draw right now (or null). */
    public static Line poll(double now) {
        if (current != null && now > current.showUntil) current = null;
        if (current == null && !queue.isEmpty()) current = queue.poll();
        return current;
    }

    /** Test hook: clears the queue and the active line. */
    public static void clearForTest() { queue.clear(); current = null; }

    /** Test hook: number of lines still waiting. */
    public static int queuedForTest() { return queue.size(); }

    private Barks() { }
}
