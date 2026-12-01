package bf.game;

import bf.world.save.WorldStateLedger;

import com.google.gson.Gson;
import com.google.gson.JsonElement;
import com.google.gson.JsonObject;

import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * STRATA Stage B: Module 4 - the CAMPAIGN STATE MACHINE. The whole
 * Act I -> Act V arc is driven by DATA-DRIVEN MILESTONE TRIGGERS loaded
 * from /worldgen/campaign_milestones.json - no scripted cutscenes, the
 * world IS the script. Each milestone declares:
 *   - a trigger condition against the WorldStateLedger (ledger_bool: a
 *     poi.cleared.* / boss.defeated.* key flipped by gameplay, or
 *     int_at_least: a counter crossing a threshold), and
 *   - the ledger keys it SETS when it fires (campaign.milestone.<id> flags,
 *     sector reclaims, clearance tiers, water-level overrides), plus
 *     the unlock keys recorded as bools.
 *
 * Fires at most once per seed: completion is itself a ledger key, so the
 * same world save never double-awards. Persistence rides the existing
 * SQLite ledger transaction (SaveManager.saveAll) - no new tables, no new
 * files. Main can hook {@link #evaluate} to the ledger's pub/sub bus so
 * milestones fire the instant gameplay satisfies them.
 */
public final class CampaignStateMachine {

    /** One milestone record. */
    public static final class Milestone {
        public String id = "", name = "", flavor = "";
        public int act = 1;
        public String triggerKind = "ledger_bool";
        public String triggerKey = "";
        public int triggerValue = 1;
        /** ledger key -> "bool" | "int:N" */
        public final List<String[]> sets = new ArrayList<>();
        public final List<String> unlocks = new ArrayList<>();
    }

    private final List<Milestone> milestones = new ArrayList<>();

    private CampaignStateMachine() { }

    // ------------------------------------------------------------------ loading

    public static CampaignStateMachine load() {
        CampaignStateMachine csm = new CampaignStateMachine();
        try (InputStream in = CampaignStateMachine.class.getResourceAsStream("/worldgen/campaign_milestones.json")) {
            if (in == null) throw new IllegalStateException("campaign_milestones.json missing from classpath");
            JsonObject root = new Gson().fromJson(new String(in.readAllBytes(), StandardCharsets.UTF_8), JsonObject.class);
            for (JsonElement el : root.getAsJsonArray("milestones")) {
                JsonObject o = el.getAsJsonObject();
                Milestone m = new Milestone();
                m.id = o.get("id").getAsString();
                m.name = o.has("name") ? o.get("name").getAsString() : m.id;
                m.act = o.has("act") ? o.get("act").getAsInt() : 1;
                m.flavor = o.has("flavor") ? o.get("flavor").getAsString() : "";
                JsonObject t = o.getAsJsonObject("trigger");
                m.triggerKind = t.has("kind") ? t.get("kind").getAsString() : "ledger_bool";
                m.triggerKey = t.has("key") ? t.get("key").getAsString() : "";
                m.triggerValue = t.has("value") ? t.get("value").getAsInt() : 1;
                if (o.has("sets"))
                    for (Map.Entry<String, JsonElement> s : o.getAsJsonObject("sets").entrySet())
                        m.sets.add(new String[]{s.getKey(), s.getValue().getAsString()});
                if (o.has("unlocks"))
                    for (JsonElement u : o.getAsJsonArray("unlocks"))
                        m.unlocks.add(u.getAsString());
                csm.milestones.add(m);
            }
        } catch (Exception e) {
            System.err.println("[campaign] milestone JSON failed: " + e);
        }
        return csm;
    }

    // ------------------------------------------------------------------ queries

    public int size() { return milestones.size(); }
    public List<Milestone> all() { return milestones; }
    public Milestone milestone(String id) {
        for (Milestone m : milestones) if (m.id.equals(id)) return m;
        return null;
    }
    public Milestone milestone(int i) { return milestones.get(Math.clamp(i, 0, milestones.size() - 1)); }

    /** Ledger key that records this milestone's completion. */
    public static String completionKey(Milestone m) { return "campaign.milestone." + m.id; }

    /** True once the milestone has fired (persisted in the ledger). */
    public boolean fired(Milestone m, WorldStateLedger led) {
        return led.getBool(completionKey(m));
    }

    /** True when the trigger condition is satisfied right now. */
    public boolean triggerSatisfied(Milestone m, WorldStateLedger led) {
        switch (m.triggerKind) {
            case "ledger_bool":
                return led.getBool(m.triggerKey);
            case "int_at_least":
                return led.getInt(m.triggerKey, 0) >= m.triggerValue;
            default:
                return false;
        }
    }

    /**
     * Evaluates every milestone; fires (once) those whose trigger is
     * satisfied. Returns the number fired this call.
     */
    public int evaluate(WorldStateLedger led) {
        int firedNow = 0;
        for (Milestone m : milestones) {
            if (fired(m, led)) continue;
            if (triggerSatisfied(m, led)) {
                fire(m, led);
                firedNow++;
            }
        }
        return firedNow;
    }

    /** Applies one milestone: sets its ledger keys and records its unlocks. */
    public void fire(Milestone m, WorldStateLedger led) {
        if (fired(m, led)) return;   // at most once per seed
        for (String[] kv : m.sets) {
            String key = kv[0], spec = kv[1];
            if (spec.startsWith("int:")) {
                led.setInt(key, Integer.parseInt(spec.substring(4)));
            } else if (spec.startsWith("str:")) {
                // Stage D1: string sets (night.philosophy, hub.<npc>.routine)
                led.setString(key, spec.substring(4));
            } else {
                led.setBool(key, true);
            }
        }
        for (String u : m.unlocks) led.setBool(u, true);
        led.setBool(completionKey(m), true);
        // PHASE 10: era unlocks are live - the recipe book re-filters the
        // moment a milestone raises the era (the ledger keys above are the
        // persisted form; Crafting.refreshEra is the live one).
        Crafting.refreshEra(led);
    }
}
