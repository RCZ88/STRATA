package bf.world.save;

import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CopyOnWriteArrayList;

/**
 * STRATA Sprint 1: the WorldStateLedger - a typed key/value store for durable
 * CROSS-SESSION game state that is smaller and cheaper than a full chunk
 * image: clearance tier, POI completion marks, boss arena defeats, recipe and
 * blueprint unlocks. Lives in the same SQLite database as the chunks
 * (save schema v6 additive `ledger` table, keyed by seed so several worlds can
 * coexist without clobbering each other) and is written ATOMICALLY inside
 * {@link SaveManager#saveAll} - one transaction covers chunks + player +
 * machines + ledger.
 *
 * Data model: one row per key with a type tag and a value slot -
 * {@code int} and {@code bool} live in {@code v_num}, {@code str} lives in
 * {@code v_str}. The in-memory map is the live truth; the pub/sub listener bus
 * (matching {@link bf.audio.AudioBus}'s pluggable-backend style) fires on every
 * live mutation so UI/HUD/quest systems can react without polling.
 *
 * Sprint-3 reserved key prefixes (contract - do not repurpose):
 * {@code clearance.tier}, {@code poi.cleared.<id>}, {@code boss.defeated.<id>},
 * {@code recipe.unlocked.<id>}, {@code blueprint.unlocked.<id>}.
 */
public final class WorldStateLedger {
    /** Reserved Sprint-3 key prefixes (documented contract). */
    public static final String PREFIX_CLEARANCE = "clearance.tier";
    public static final String PREFIX_POI = "poi.cleared.";
    public static final String PREFIX_BOSS = "boss.defeated.";
    public static final String PREFIX_RECIPE = "recipe.unlocked.";
    public static final String PREFIX_BLUEPRINT = "blueprint.unlocked.";
    /** Sprint 2A: opened orbital loot pods record their grant under
     * {@code poi.loot.<id> = true} so re-opens never double-grant. */
    public static final String PREFIX_POI_LOOT = "poi.loot.";

    /** Key-prefix family used by the boss-arena defeat persistence. */
    public static final String KEY_FOUNDRY_DEFEAT = PREFIX_BOSS + "foundry.";
    public static final String KEY_FORGE_DEFEAT = PREFIX_BOSS + "forge.";

    /** Lightweight pub/sub: fires on every live set/increment (not on bulk load). */
    public interface Listener {
        void onLedgerChange(String key, String type, double vNum, String vStr);
    }

    /** One typed ledger entry. */
    private static final class Entry {
        final String type;
        final double vNum;
        final String vStr;
        Entry(String type, double vNum, String vStr) { this.type = type; this.vNum = vNum; this.vStr = vStr; }
    }

    private final Map<String, Entry> map = new HashMap<>();
    private final List<Listener> listeners = new CopyOnWriteArrayList<>();

    // ------------------------------------------------------------------ listener bus

    public void addListener(Listener l) { if (l != null && !listeners.contains(l)) listeners.add(l); }

    public void removeListener(Listener l) { listeners.remove(l); }

    private void fire(String key, Entry e) {
        for (Listener l : listeners)
            try { l.onLedgerChange(key, e.type, e.vNum, e.vStr); } catch (Throwable t) { /* never break the game on a listener bug */ }
    }

    // ------------------------------------------------------------------ typed accessors

    public int getInt(String k, int def) {
        Entry e = map.get(k);
        return e == null ? def : (int) e.vNum;
    }

    public void setInt(String k, int v) {
        Entry e = new Entry("int", v, null);
        map.put(k, e);
        fire(k, e);
    }

    public boolean getBool(String k) {
        Entry e = map.get(k);
        return e != null && e.vNum != 0;
    }

    public void setBool(String k, boolean v) {
        Entry e = new Entry("bool", v ? 1 : 0, null);
        map.put(k, e);
        fire(k, e);
    }

    public String getString(String k, String def) {
        Entry e = map.get(k);
        return e == null ? def : e.vStr;
    }

    public void setString(String k, String v) {
        Entry e = new Entry("str", 0, v);
        map.put(k, e);
        fire(k, e);
    }

    /** Increments an int key (creates it at 0) and returns the new value. */
    public int increment(String k) {
        int v = getInt(k, 0) + 1;
        setInt(k, v);
        return v;
    }

    /** Number of live entries (diagnostics + tests). */
    public int size() { return map.size(); }

    /** True when the key exists (any type). */
    public boolean has(String k) { return map.containsKey(k); }

    /** Forgets one key (live mutation, fires no event - removal is bookkeeping). */
    public void remove(String k) { map.remove(k); }

    /** Clears every in-memory entry (world switch: new seed, fresh state). */
    public void reset() { map.clear(); }

    // ------------------------------------------------------------------ boss-arena defeat persistence

    /**
     * Mirrors the live boss-arena defeat sets into ledger keys
     * ({@code boss.defeated.foundry.<packed>} / {@code boss.defeated.forge.<packed>}),
     * dropping stale keys first so re-defeats and /load cannot resurrect ghosts.
     */
    public void captureDefeats(Set<Long> foundries, Set<Long> forges) {
        map.keySet().removeIf(k -> k.startsWith(KEY_FOUNDRY_DEFEAT) || k.startsWith(KEY_FORGE_DEFEAT));
        for (Long key : foundries) setQuiet(KEY_FOUNDRY_DEFEAT + key, "int", 1, null);
        for (Long key : forges) setQuiet(KEY_FORGE_DEFEAT + key, "int", 1, null);
    }

    /** Rebuilds the live defeat sets from persisted ledger keys (post-load). */
    public void applyDefeats(Set<Long> foundries, Set<Long> forges) {
        for (Map.Entry<String, Entry> e : map.entrySet()) {
            if (!e.getValue().type.equals("int") || e.getValue().vNum == 0) continue;
            try {
                if (e.getKey().startsWith(KEY_FOUNDRY_DEFEAT))
                    foundries.add(Long.parseLong(e.getKey().substring(KEY_FOUNDRY_DEFEAT.length())));
                else if (e.getKey().startsWith(KEY_FORGE_DEFEAT))
                    forges.add(Long.parseLong(e.getKey().substring(KEY_FORGE_DEFEAT.length())));
            } catch (NumberFormatException ignored) { /* corrupt key: skip, never crash the boot */ }
        }
    }

    private void setQuiet(String k, String type, double vNum, String vStr) {
        map.put(k, new Entry(type, vNum, vStr));
    }

    // ------------------------------------------------------------------ SQLite round-trip

    /**
     * Loads every ledger row of one seed into memory (boot + /load). Bulk load
     * fires no listener events; call {@link #applyDefeats} afterwards to
     * rebuild the boss defeat sets.
     */
    public void loadFrom(SaveManager sm, long seed) {
        map.clear();
        if (!sm.available()) return;
        try {
            List<String[]> rows = sm.readLedger(seed);
            for (String[] r : rows) {
                String k = r[0], type = r[1];
                Double vNum = r[2] == null ? null : Double.parseDouble(r[2]);
                String vStr = r[3];
                switch (type) {
                    case "int", "bool" -> map.put(k, new Entry(type, vNum == null ? 0 : vNum, null));
                    case "str" -> map.put(k, new Entry(type, 0, vStr));
                    default -> { /* unknown type tag from a future schema: skip */ }
                }
            }
        } catch (Exception e) {
            System.err.println("[ledger] load failed: " + e);
        }
    }

    /**
     * Writes the whole ledger for one seed: DELETE + batch INSERT. Runs inside
     * the caller's open transaction (SaveManager.saveAll), so a crash rolls
     * back chunks + player + machines + ledger together.
     */
    void write(Connection db, long seed) throws Exception {
        try (PreparedStatement del = db.prepareStatement("DELETE FROM ledger WHERE seed = ?")) {
            del.setLong(1, seed);
            del.executeUpdate();
        }
        if (map.isEmpty()) return;
        try (PreparedStatement ps = db.prepareStatement(
                "INSERT INTO ledger(seed, k, type, v_num, v_str) VALUES(?, ?, ?, ?, ?)")) {
            for (Map.Entry<String, Entry> e : map.entrySet()) {
                ps.setLong(1, seed);
                ps.setString(2, e.getKey());
                ps.setString(3, e.getValue().type);
                Entry v = e.getValue();
                if (v.type.equals("str")) {
                    ps.setNull(4, java.sql.Types.REAL);
                    ps.setString(5, v.vStr);
                } else {
                    ps.setDouble(4, v.vNum);
                    ps.setNull(5, java.sql.Types.VARCHAR);
                }
                ps.addBatch();
            }
            ps.executeBatch();
        }
    }

    // ------------------------------------------------------------------ PART 2: async-writer snapshot

    /**
     * PART 2: immutable copy of the whole ledger for the background save
     * writer - the main thread copies under a short lock, the writer thread
     * serializes the copy without ever touching the live map. Entries are
     * {type, vNum-as-string, vStr} triples.
     */
    public Map<String, String[]> snapshotCopy() {
        synchronized (map) {
            Map<String, String[]> out = new java.util.LinkedHashMap<>(map.size());
            for (Map.Entry<String, Entry> e : map.entrySet())
                out.put(e.getKey(), new String[]{e.getValue().type,
                        Double.toString(e.getValue().vNum), e.getValue().vStr});
            return out;
        }
    }

    /** Writer thread: persists a snapshot copy (same DELETE + batch INSERT as
     *  write(), against the snapshot's own connection). */
    static void writeSnapshot(Connection db, long seed,
                              Map<String, String[]> copy) throws Exception {
        try (PreparedStatement del = db.prepareStatement("DELETE FROM ledger WHERE seed = ?")) {
            del.setLong(1, seed);
            del.executeUpdate();
        }
        if (copy == null || copy.isEmpty()) return;
        try (PreparedStatement ps = db.prepareStatement(
                "INSERT INTO ledger(seed, k, type, v_num, v_str) VALUES(?, ?, ?, ?, ?)")) {
            for (Map.Entry<String, String[]> e : copy.entrySet()) {
                String[] v = e.getValue();
                ps.setLong(1, seed);
                ps.setString(2, e.getKey());
                ps.setString(3, v[0]);
                if (v[0].equals("str")) {
                    ps.setNull(4, java.sql.Types.REAL);
                    ps.setString(5, v[2]);
                } else {
                    ps.setDouble(4, Double.parseDouble(v[1]));
                    ps.setNull(5, java.sql.Types.VARCHAR);
                }
                ps.addBatch();
            }
            ps.executeBatch();
        }
    }
}
