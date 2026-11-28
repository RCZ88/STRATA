package bf.world.save;

import bf.entity.Player;
import bf.world.Chunk;
import bf.world.World;
import org.sqlite.SQLiteConfig;

import java.io.ByteArrayOutputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.zip.DeflaterOutputStream;
import java.util.zip.InflaterInputStream;

/**
 * STRATA Phase 1 save system: a local SQLite database in {@code saves/strata.db}.
 *
 * Phase 3D upgrade: SCHEMA VERSION 3. Adds per-chunk columns `placed` (player-
 * placed BitSet) and `ghosts` (reconstruction ghost records) to the chunks table.
 * Migration is loss-free and on-the-fly: v1/v2 databases are detected via PRAGMA
 * table_info and ALTERed in place; missing columns read back as "none".
 *
 * Phase 5 upgrade: SCHEMA VERSION 4. Adds a separate additive `machines` table
 * (v3-style loss-free migration: CREATE TABLE IF NOT EXISTS) persisting every
 * machine cell's input/output buffers, active-recipe progress and counts keyed
 * by (seed, x, y, z), so industrial progress survives save/load/reload.
 *
 * Design: terrain is generated from a pure seed function, so UNTOUCHED chunks are
 * never stored - only chunks the player (or physics: falling sand, water flow,
 * tree crumble) actually changed. A save is therefore tiny and fast even for a
 * huge explored world. Player state (position, look, health, xp, game mode) and
 * the clock are stored in the {@code meta} table; edited chunks are zlib-deflated
 * byte images (blocks + flow levels + biomes) keyed by (seed, cx, cz) so several
 * seeds can coexist without clobbering each other.
 *
 * Commands: /save, /load, /autosave <seconds|off>. Autosave is on by default
 * (60 s) and only writes chunks that changed since the last save. The world is
 * also saved when the window closes.
 */
public final class SaveManager {
    private static final int CHUNK_BYTES = Chunk.SX * Chunk.SY * Chunk.SZ;   // 65536
    private static final int PAYLOAD_BYTES = CHUNK_BYTES * 2 + Chunk.SX * Chunk.SZ;

    private Connection db;
    private Path dbPath;
    public String lastError = "";
    private boolean disabled;

    // ------------------------------------------------------------------ lifecycle

    /** Opens (and creates) the local database at the default location
     *  ({@code saves/strata.db}). Never throws - a broken disk or missing
     *  SQLite must not crash the game; saving just degrades to a no-op. */
    public static SaveManager open() {
        return openAt(Path.of("saves", "strata.db"));
    }

    /** Opens the database at an explicit path (the headless test uses a temp
     *  directory so it never pollutes the project folder). */
    public static SaveManager openAt(Path path) {
        SaveManager s = new SaveManager();
        try {
            s.dbPath = path;
            Files.createDirectories(s.dbPath.getParent());
            // WAL keeps autosave writes cheap; locking defaults are fine single-threaded
            SQLiteConfig cfg = new SQLiteConfig();
            cfg.setJournalMode(SQLiteConfig.JournalMode.WAL);
            cfg.setSynchronous(SQLiteConfig.SynchronousMode.NORMAL);
            s.db = cfg.createConnection("jdbc:sqlite:" + s.dbPath);
            try (Statement st = s.db.createStatement()) {
                st.executeUpdate("CREATE TABLE IF NOT EXISTS meta (k TEXT PRIMARY KEY, v TEXT NOT NULL)");
                st.executeUpdate("CREATE TABLE IF NOT EXISTS chunks ("
                        + "seed INTEGER NOT NULL, cx INTEGER NOT NULL, cz INTEGER NOT NULL, data BLOB NOT NULL,"
                        + " PRIMARY KEY(seed, cx, cz))");
            }
            s.migrateToV3();
            s.migrateToV4();
            s.migrateToV5();
            System.out.println("[save] database ready: " + s.dbPath.toAbsolutePath());
        } catch (Exception e) {
            s.disabled = true;
            s.lastError = e.getMessage();
            System.err.println("[save] database unavailable, saving disabled: " + e);
        }
        return s;
    }

    /** Phase 3D migration: v1/v2 -> v3. Adds the placed/ghosts columns when a
     *  legacy database lacks them; existing rows keep their data (NULL extras
     *  read back as none). Idempotent and loss-free. */
    private void migrateToV3() {
        try (Statement st = db.createStatement()) {
            java.util.Set<String> cols = new java.util.HashSet<>();
            try (ResultSet rs = st.executeQuery("PRAGMA table_info(chunks)")) {
                while (rs.next()) cols.add(rs.getString(2));
            }
            if (!cols.contains("placed"))
                st.executeUpdate("ALTER TABLE chunks ADD COLUMN placed BLOB");
            if (!cols.contains("ghosts"))
                st.executeUpdate("ALTER TABLE chunks ADD COLUMN ghosts BLOB");
        } catch (Exception e) {
            System.err.println("[save] v3 migration warning (continuing): " + e);
        }
    }

    /** Phase 5 migration: -> v4. Additive `machines` table (buffers + progress
     *  per machine cell). CREATE IF NOT EXISTS - no existing row is touched,
     *  v3 databases upgrade in place, missing rows read back as empty. */
    private void migrateToV4() {
        try (Statement st = db.createStatement()) {
            st.executeUpdate("CREATE TABLE IF NOT EXISTS machines ("
                    + "seed INTEGER NOT NULL, x INTEGER NOT NULL, y INTEGER NOT NULL, z INTEGER NOT NULL,"
                    + " in_key TEXT NOT NULL DEFAULT '', in_count INTEGER NOT NULL DEFAULT 0,"
                    + " out_key TEXT NOT NULL DEFAULT '', out_count INTEGER NOT NULL DEFAULT 0,"
                    + " progress INTEGER NOT NULL DEFAULT 0,"
                    + " PRIMARY KEY(seed, x, y, z))");
        } catch (Exception e) {
            System.err.println("[save] v4 migration warning (continuing): " + e);
        }
    }

    /** Phase 9 migration: -> v5. Additive `shapes` BLOB column on chunks
     *  (non-cube shape/orientation sidecar). CREATE/ALTER IF NOT EXISTS style -
     *  existing rows read back as shapeless (full cubes), loss-free. */
    private void migrateToV5() {
        try (Statement st = db.createStatement()) {
            java.util.Set<String> cols = new java.util.HashSet<>();
            try (ResultSet rs = st.executeQuery("PRAGMA table_info(chunks)")) {
                while (rs.next()) cols.add(rs.getString(2));
            }
            if (!cols.contains("shapes"))
                st.executeUpdate("ALTER TABLE chunks ADD COLUMN shapes BLOB");
        } catch (Exception e) {
            System.err.println("[save] v5 migration warning (continuing): " + e);
        }
    }

    /** One persisted machine-cell buffer (v4). */
    public static final class MachineRow {
        public final int x, y, z;
        public final String inKey; public final int inCount;
        public final String outKey; public final int outCount;
        public final int progress;
        public MachineRow(int x, int y, int z, String inKey, int inCount, String outKey, int outCount, int progress) {
            this.x = x; this.y = y; this.z = z;
            this.inKey = inKey == null ? "" : inKey; this.inCount = inCount;
            this.outKey = outKey == null ? "" : outKey; this.outCount = outCount;
            this.progress = progress;
        }
    }

    /** Writes every live machine buffer for one seed (v4). Delete + insert
     *  keeps the row set exact without per-row upsert logic. */
    public void saveMachines(long seed, List<MachineRow> rows) {
        if (!available() || rows == null) return;
        try {
            try (PreparedStatement del = db.prepareStatement("DELETE FROM machines WHERE seed = ?")) {
                del.setLong(1, seed);
                del.executeUpdate();
            }
            try (PreparedStatement ps = db.prepareStatement(
                    "INSERT INTO machines(seed, x, y, z, in_key, in_count, out_key, out_count, progress) "
                            + "VALUES(?, ?, ?, ?, ?, ?, ?, ?, ?)")) {
                for (MachineRow r : rows) {
                    ps.setLong(1, seed);
                    ps.setInt(2, r.x); ps.setInt(3, r.y); ps.setInt(4, r.z);
                    ps.setString(5, r.inKey); ps.setInt(6, r.inCount);
                    ps.setString(7, r.outKey); ps.setInt(8, r.outCount);
                    ps.setInt(9, r.progress);
                    ps.addBatch();
                }
                ps.executeBatch();
            }
        } catch (Exception e) {
            lastError = e.getMessage();
            System.err.println("[save] machine rows write failed: " + e);
        }
    }

    /** Reads every persisted machine buffer for one seed (v4; empty if none). */
    public List<MachineRow> readMachines(long seed) {
        List<MachineRow> out = new java.util.ArrayList<>();
        if (!available()) return out;
        try (PreparedStatement ps = db.prepareStatement(
                "SELECT x, y, z, in_key, in_count, out_key, out_count, progress FROM machines WHERE seed = ?")) {
            ps.setLong(1, seed);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next())
                    out.add(new MachineRow(rs.getInt(1), rs.getInt(2), rs.getInt(3),
                            rs.getString(4), rs.getInt(5), rs.getString(6), rs.getInt(7), rs.getInt(8)));
            }
        } catch (Exception e) {
            lastError = e.getMessage();
            System.err.println("[save] machine rows read failed: " + e);
        }
        return out;
    }

    public boolean available() { return !disabled && db != null; }

    public void close() {
        try { if (db != null) db.close(); } catch (Exception ignored) { }
        db = null;
    }

    // ------------------------------------------------------------------ meta

    public boolean hasSave() {
        if (!available()) return false;
        try (Statement st = db.createStatement();
             ResultSet rs = st.executeQuery("SELECT COUNT(*) FROM meta")) {
            return rs.next() && rs.getInt(1) > 0;
        } catch (Exception e) { return false; }
    }

    /** Full meta snapshot (empty if the DB has none). */
    public Map<String, String> readMeta() {
        Map<String, String> out = new HashMap<>();
        if (!available()) return out;
        try (Statement st = db.createStatement();
             ResultSet rs = st.executeQuery("SELECT k, v FROM meta")) {
            while (rs.next()) out.put(rs.getString(1), rs.getString(2));
        } catch (Exception e) { lastError = e.getMessage(); }
        return out;
    }

    private void putMeta(String k, String v) throws Exception {
        try (PreparedStatement ps = db.prepareStatement("INSERT INTO meta(k, v) VALUES(?, ?) "
                + "ON CONFLICT(k) DO UPDATE SET v = excluded.v")) {
            ps.setString(1, k);
            ps.setString(2, v);
            ps.executeUpdate();
        }
    }

    // ------------------------------------------------------------------ player + clock

    /** Writes player state + clock + seed. Phase 2B schema: adds stamina,
     *  poise, selected slot and the full 36-slot inventory. Older Phase 1
     *  rows (no inventory keys) still load cleanly - restore synthesizes
     *  defaults for whatever a legacy database does not carry. */
    public void savePlayer(World w, Player p, bf.game.PlayerInventory inv, int selectedSlot) {
        if (!available()) return;
        try {
            putMeta("schema_version", "4");
            putMeta("seed", Long.toString(w.seed));
            putMeta("day_time", Double.toString(w.dayTime));
            putMeta("px", Double.toString(p.x));
            putMeta("py", Double.toString(p.y));
            putMeta("pz", Double.toString(p.z));
            putMeta("yaw", Float.toString(p.yaw));
            putMeta("pitch", Float.toString(p.pitch));
            putMeta("health", Integer.toString(p.health));
            putMeta("air", Integer.toString(p.air));
            putMeta("xp", Integer.toString(p.xp));
            putMeta("level", Integer.toString(p.level));
            putMeta("gamemode", p.isCreative() ? "creative" : "survival");
            putMeta("flying", Boolean.toString(p.flying));
            putMeta("stamina", Float.toString(p.stamina));
            putMeta("poise", Float.toString(p.poise));
            putMeta("selected_slot", Integer.toString(selectedSlot));
            if (inv != null)
                for (int i = 0; i < bf.game.PlayerInventory.SIZE; i++) {
                    bf.game.ItemStack s = inv.get(i);
                    putMeta("inv_" + i, s.isEmpty() ? "-" : s.itemId + "," + s.count + "," + s.durability + "," + s.maxDurability);
                }
            putMeta("saved_at", java.time.Instant.now().toString());
        } catch (Exception e) {
            lastError = e.getMessage();
            System.err.println("[save] meta write failed: " + e);
        }
    }

    /** Compatibility shim for Phase 1 call sites / tests. */
    public void savePlayer(World w, Player p) { savePlayer(w, p, null, 0); }

    /** Reads the saved 36-slot inventory; null when absent (Phase 1 database). */
    public List<bf.game.ItemStack> readInventory() {
        Map<String, String> meta = readMeta();
        if (!meta.containsKey("inv_0")) return null;
        List<bf.game.ItemStack> out = new java.util.ArrayList<>();
        for (int i = 0; i < bf.game.PlayerInventory.SIZE; i++) {
            String v = meta.getOrDefault("inv_" + i, "-");
            if (v == null || v.equals("-")) { out.add(new bf.game.ItemStack()); continue; }
            try {
                String[] p = v.split(",");
                bf.game.ItemStack s = new bf.game.ItemStack(Integer.parseInt(p[0]), Integer.parseInt(p[1]));
                s.durability = p.length > 2 ? Integer.parseInt(p[2]) : s.durability;
                s.maxDurability = p.length > 3 ? Integer.parseInt(p[3]) : s.maxDurability;
                out.add(s);
            } catch (NumberFormatException e) {
                out.add(new bf.game.ItemStack());
            }
        }
        return out;
    }

    public int readSelectedSlot() {
        Map<String, String> meta = readMeta();
        try { return Math.floorMod(Integer.parseInt(meta.getOrDefault("selected_slot", "0")), 9); }
        catch (NumberFormatException e) { return 0; }
    }

    // ------------------------------------------------------------------ chunks

    /** Serializes + stores one chunk image (deflate ~130 KB -> tens of KB) plus
     *  the Phase 3 playerPlaced bitset + reconstruction ghost records. Call
     *  only for chunks that actually changed since generation. */
    public void saveChunk(Chunk c) {
        if (!available()) return;
        try {
            byte[] raw = new byte[PAYLOAD_BYTES];
            System.arraycopy(c.blocks, 0, raw, 0, CHUNK_BYTES);
            System.arraycopy(c.flow, 0, raw, CHUNK_BYTES, CHUNK_BYTES);
            System.arraycopy(c.biome, 0, raw, CHUNK_BYTES * 2, Chunk.SX * Chunk.SZ);
            ByteArrayOutputStream bos = new ByteArrayOutputStream(raw.length / 4);
            try (DeflaterOutputStream dos = new DeflaterOutputStream(bos, new java.util.zip.Deflater(4))) {
                dos.write(raw);
            }
            byte[] packed = bos.toByteArray();
            byte[] placed = c.playerPlaced.isEmpty() ? null : c.playerPlaced.toByteArray();
            byte[] ghostBytes = ghostsToBytes(c);
            byte[] shapeBytes = shapesToBytes(c);
            try (PreparedStatement ps = db.prepareStatement(
                    "INSERT INTO chunks(seed, cx, cz, data, placed, ghosts, shapes) VALUES(?, ?, ?, ?, ?, ?, ?) "
                    + "ON CONFLICT(seed, cx, cz) DO UPDATE SET data = excluded.data, placed = excluded.placed, ghosts = excluded.ghosts, shapes = excluded.shapes")) {
                ps.setLong(1, c.worldSeed);
                ps.setInt(2, c.cx);
                ps.setInt(3, c.cz);
                ps.setBytes(4, packed);
                ps.setBytes(5, placed);
                ps.setBytes(6, ghostBytes);
                ps.setBytes(7, shapeBytes);
                ps.executeUpdate();
            }
        } catch (Exception e) {
            lastError = e.getMessage();
            System.err.println("[save] chunk " + c.cx + "," + c.cz + " write failed: " + e);
        }
    }

    /** Ghost records {lx, ly, lz, blockId} packed as 16 bytes each. */
    private static byte[] ghostsToBytes(Chunk c) {
        if (c.ghosts.isEmpty()) return null;
        java.nio.ByteBuffer b = java.nio.ByteBuffer.allocate(c.ghosts.size() * 16).order(java.nio.ByteOrder.nativeOrder());
        for (int[] g : c.ghosts) b.putInt(g[0]).putInt(g[1]).putInt(g[2]).putInt(g[3]);
        return b.array();
    }

    /** Phase 9 v5: sparse non-cube shape sidecar - {index:u16, form:u6,
     *  orient:u6} entries, 4 bytes each (index lo/hi + packed short). */
    private static byte[] shapesToBytes(Chunk c) {
        if (c.shapeData == null) return null;
        int n = 0;
        for (short s : c.shapeData) if (s != 0) n++;
        if (n == 0) return null;
        java.nio.ByteBuffer b = java.nio.ByteBuffer.allocate(n * 4).order(java.nio.ByteOrder.nativeOrder());
        for (int i = 0; i < c.shapeData.length; i++) {
            short s = c.shapeData[i];
            if (s == 0) continue;
            b.putShort((short) i).putShort(s);
        }
        return b.array();
    }

    /** Phase 9 v5: decodes the sparse shape sidecar into the per-chunk array. */
    private static short[] shapesFromBytes(byte[] data) {
        if (data == null || data.length == 0 || data.length % 4 != 0) return null;
        java.nio.ByteBuffer b = java.nio.ByteBuffer.wrap(data).order(java.nio.ByteOrder.nativeOrder());
        short[] out = new short[Chunk.SX * Chunk.SY * Chunk.SZ];
        for (int i = 0; i < data.length / 4; i++) {
            int idx = b.getShort() & 0xFFFF;
            short val = b.getShort();
            if (idx >= 0 && idx < out.length) out[idx] = val;
        }
        return out;
    }

    private static List<int[]> ghostsFromBytes(byte[] data) {
        if (data == null || data.length % 16 != 0) return null;
        java.nio.ByteBuffer b = java.nio.ByteBuffer.wrap(data).order(java.nio.ByteOrder.nativeOrder());
        List<int[]> out = new java.util.ArrayList<>(data.length / 16);
        for (int i = 0; i < data.length / 16; i++)
            out.add(new int[]{b.getInt(), b.getInt(), b.getInt(), b.getInt()});
        return out;
    }

    /** Phase 3D/9: per-chunk placement + ghost + SHAPE records for one seed. */
    public static final class ChunkExtras {
        public final java.util.BitSet placed;
        public final List<int[]> ghosts;
        public final short[] shapeData;
        ChunkExtras(java.util.BitSet p, List<int[]> g, short[] s) { placed = p; ghosts = g; shapeData = s; }
    }

    /** Loads playerPlaced + ghost + shape records for every saved chunk of one seed. */
    public Map<Long, ChunkExtras> loadExtras(long seed) {
        Map<Long, ChunkExtras> out = new HashMap<>();
        if (!available()) return out;
        try (PreparedStatement ps = db.prepareStatement(
                "SELECT cx, cz, placed, ghosts, shapes FROM chunks WHERE seed = ?")) {
            ps.setLong(1, seed);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    int cx = rs.getInt(1), cz = rs.getInt(2);
                    byte[] placed = rs.getBytes(3);
                    byte[] ghosts = rs.getBytes(4);
                    byte[] shapes = rs.getBytes(5);
                    java.util.BitSet p = placed == null ? null : java.util.BitSet.valueOf(placed);
                    List<int[]> g = ghostsFromBytes(ghosts);
                    short[] s = shapesFromBytes(shapes);
                    if (p != null || g != null || s != null) out.put(Chunk.key(cx, cz), new ChunkExtras(p, g, s));
                }
            }
        } catch (Exception e) {
            lastError = e.getMessage();
            System.err.println("[save] extras read failed: " + e);
        }
        return out;
    }

    /** Decompressed chunk images for one seed: key = Chunk.key(cx,cz), value = raw payload
     *  (blocks, flow, biome concatenated). */
    public Map<Long, byte[]> loadChunks(long seed) {
        Map<Long, byte[]> out = new HashMap<>();
        if (!available()) return out;
        try (PreparedStatement ps = db.prepareStatement("SELECT cx, cz, data FROM chunks WHERE seed = ?")) {
            ps.setLong(1, seed);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    int cx = rs.getInt(1), cz = rs.getInt(2);
                    byte[] packed = rs.getBytes(3);
                    try {
                        byte[] raw = new byte[PAYLOAD_BYTES];
                        try (InflaterInputStream in = new InflaterInputStream(new java.io.ByteArrayInputStream(packed))) {
                            int off = 0;
                            while (off < raw.length) {
                                int n = in.read(raw, off, raw.length - off);
                                if (n < 0) break;
                                off += n;
                            }
                        }
                        out.put(Chunk.key(cx, cz), raw);
                    } catch (Exception corrupt) {
                        System.err.println("[save] chunk " + cx + "," + cz + " corrupt, skipped");
                    }
                }
            }
        } catch (Exception e) {
            lastError = e.getMessage();
            System.err.println("[save] chunk read failed: " + e);
        }
        return out;
    }

    public int savedChunkCount(long seed) {
        if (!available()) return 0;
        try (PreparedStatement ps = db.prepareStatement("SELECT COUNT(*) FROM chunks WHERE seed = ?")) {
            ps.setLong(1, seed);
            try (ResultSet rs = ps.executeQuery()) { return rs.next() ? rs.getInt(1) : 0; }
        } catch (Exception e) { return 0; }
    }

    /** Removes all chunk rows of one seed (used by /load to drop superseded edits). */
    public void dropSeed(long seed) {
        if (!available()) return;
        try (PreparedStatement ps = db.prepareStatement("DELETE FROM chunks WHERE seed = ?")) {
            ps.setLong(1, seed);
            ps.executeUpdate();
        } catch (Exception ignored) { }
    }

    /** Persists the whole session: player + every chunk flagged modified. Returns
     *  the number of chunk images written, -1 on failure. */
    public int saveAll(World w, Player p) {
        return saveAll(w, p, null, 0);
    }

    /** Full session save (Phase 2B): chunks + player + inventory. */
    public int saveAll(World w, Player p, bf.game.PlayerInventory inv, int selectedSlot) {
        if (!available()) return -1;
        int n = 0;
        try {
            db.setAutoCommit(false);
            for (Chunk c : w.map.values()) {
                if (c.modified) { saveChunk(c); n++; }
            }
            savePlayer(w, p, inv, selectedSlot);
            // Phase 5 v4: machine buffers survive reloads (input/output/progress)
            if (w.electrical != null)
                saveMachines(w.seed, w.electrical.machineRows());
            db.commit();
            db.setAutoCommit(true);
        } catch (Exception e) {
            lastError = e.getMessage();
            try { db.rollback(); db.setAutoCommit(true); } catch (Exception ignored) { }
            System.err.println("[save] saveAll failed: " + e);
            return -1;
        }
        return n;
    }

    /** Saves one chunk immediately (used when a modified chunk is unloaded).
     *  Returns true if a write happened. */
    public boolean saveIfModified(Chunk c) {
        if (c == null || !c.modified || !available()) return false;
        saveChunk(c);
        return true;
    }
}
