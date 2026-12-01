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
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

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
 * Sprint 1 upgrade: SCHEMA VERSION 6 (Phase 9's v5 shapes column is the direct
 * predecessor). Adds the additive `ledger` table - the WorldStateLedger's typed
 * key/value store (clearance tier, POI marks, boss defeats, unlocks) keyed by
 * (seed, k) - and persists it ATOMICALLY inside saveAll's existing transaction.
 * Boss-arena defeats now survive save/reload (the live boss-respawn bug).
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
            s.migrateToV6();
            s.migrateToV7();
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

    /** Sprint 1 migration: -> v6. Additive `ledger` table for the
     *  WorldStateLedger (typed key/value rows keyed by seed). CREATE TABLE IF
     *  NOT EXISTS - v5 databases upgrade in place, missing rows read back as
     *  an empty ledger, loss-free. */
    private void migrateToV6() {
        try (Statement st = db.createStatement()) {
            st.executeUpdate("CREATE TABLE IF NOT EXISTS ledger ("
                    + "seed INTEGER NOT NULL, k TEXT NOT NULL, type TEXT NOT NULL, v_num REAL, v_str TEXT,"
                    + " PRIMARY KEY(seed, k))");
        } catch (Exception e) {
            System.err.println("[save] v6 migration warning (continuing): " + e);
        }
    }

    /** Wave 1 (nonflat terrain) migration: -> v7. Additive `heights` BLOB
     *  column on chunks (the fractional-height sidecar), the direct sibling
     *  of the v5 `shapes` column. ALTER-in-place, loss-free: existing v6 rows
     *  read back as flat (null sidecar = every cell full 8/8). */
    private void migrateToV7() {
        try (Statement st = db.createStatement()) {
            java.util.Set<String> cols = new java.util.HashSet<>();
            try (ResultSet rs = st.executeQuery("PRAGMA table_info(chunks)")) {
                while (rs.next()) cols.add(rs.getString(2));
            }
            if (!cols.contains("heights"))
                st.executeUpdate("ALTER TABLE chunks ADD COLUMN heights BLOB");
        } catch (Exception e) {
            System.err.println("[save] v7 migration warning (continuing): " + e);
        }
    }

    /** Sprint 1: reads every ledger row of one seed as {k, type, v_num, v_str}. */
    public List<String[]> readLedger(long seed) {
        List<String[]> out = new java.util.ArrayList<>();
        if (!available()) return out;
        try (PreparedStatement ps = db.prepareStatement(
                "SELECT k, type, v_num, v_str FROM ledger WHERE seed = ?")) {
            ps.setLong(1, seed);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next())
                    out.add(new String[]{rs.getString(1), rs.getString(2),
                            rs.getObject(3) == null ? null : Double.toString(rs.getDouble(3)), rs.getString(4)});
            }
        } catch (Exception e) {
            lastError = e.getMessage();
            System.err.println("[save] ledger read failed: " + e);
        }
        return out;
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
            putMeta("schema_version", "7");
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
            byte[] heightBytes = heightsToBytes(c);
            try (PreparedStatement ps = db.prepareStatement(
                    "INSERT INTO chunks(seed, cx, cz, data, placed, ghosts, shapes, heights) VALUES(?, ?, ?, ?, ?, ?, ?, ?) "
                    + "ON CONFLICT(seed, cx, cz) DO UPDATE SET data = excluded.data, placed = excluded.placed, ghosts = excluded.ghosts, shapes = excluded.shapes, heights = excluded.heights")) {
                ps.setLong(1, c.worldSeed);
                ps.setInt(2, c.cx);
                ps.setInt(3, c.cz);
                ps.setBytes(4, packed);
                ps.setBytes(5, placed);
                ps.setBytes(6, ghostBytes);
                ps.setBytes(7, shapeBytes);
                ps.setBytes(8, heightBytes);
                ps.executeUpdate();
            }
            // LAG FIX (Stage E): the row is durably on disk - drop the modified
            // flag so the NEXT autosave writes only chunks changed since this
            // write. Without this every autosave rewrote every ever-edited
            // chunk (observed 147 -> 184 rows per minute - a growing main-thread
            // SQLite+deflate stall every 60 s that reads as the window freezing).
            // Any post-write edit re-flags the chunk through Chunk.setBlockRaw.
            c.modified = false;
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

    /** Wave 1 v7: sparse fractional-height sidecar - {index:u16, raw:u8}
     *  entries, 3 bytes each (only cells with a non-zero raw word). */
    private static byte[] heightsToBytes(Chunk c) {
        if (c.fracHeight == null) return null;
        int n = 0;
        for (byte b : c.fracHeight) if (b != 0) n++;
        if (n == 0) return null;
        java.nio.ByteBuffer b = java.nio.ByteBuffer.allocate(n * 3).order(java.nio.ByteOrder.nativeOrder());
        for (int i = 0; i < c.fracHeight.length; i++) {
            byte v = c.fracHeight[i];
            if (v == 0) continue;
            b.putShort((short) i).put(v);
        }
        return b.array();
    }

    /** Wave 1 v7: decodes the sparse fractional-height sidecar into the
     *  per-chunk array (null when the blob is absent/empty/corrupt = flat). */
    private static byte[] heightsFromBytes(byte[] data) {
        if (data == null || data.length == 0 || data.length % 3 != 0) return null;
        java.nio.ByteBuffer b = java.nio.ByteBuffer.wrap(data).order(java.nio.ByteOrder.nativeOrder());
        byte[] out = new byte[Chunk.SX * Chunk.SY * Chunk.SZ];
        for (int i = 0; i < data.length / 3; i++) {
            int idx = b.getShort() & 0xFFFF;
            byte val = b.get();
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

    /** Phase 3D/9/v7: per-chunk placement + ghost + SHAPE + HEIGHT records for
     *  one seed. null fields mean "none restored" (v6 rows / pristine chunks). */
    public static final class ChunkExtras {
        public final java.util.BitSet placed;
        public final List<int[]> ghosts;
        public final short[] shapeData;
        /** Wave 1 v7: fractional-height sidecar (null = every cell full 8/8). */
        public final byte[] fracHeight;
        ChunkExtras(java.util.BitSet p, List<int[]> g, short[] s, byte[] h) {
            placed = p; ghosts = g; shapeData = s; fracHeight = h;
        }
    }

    /** Loads playerPlaced + ghost + shape + height records for every saved
     *  chunk of one seed. */
    public Map<Long, ChunkExtras> loadExtras(long seed) {
        Map<Long, ChunkExtras> out = new HashMap<>();
        if (!available()) return out;
        try (PreparedStatement ps = db.prepareStatement(
                "SELECT cx, cz, placed, ghosts, shapes, heights FROM chunks WHERE seed = ?")) {
            ps.setLong(1, seed);
            try (ResultSet rs = ps.executeQuery()) {
                while (rs.next()) {
                    int cx = rs.getInt(1), cz = rs.getInt(2);
                    byte[] placed = rs.getBytes(3);
                    byte[] ghosts = rs.getBytes(4);
                    byte[] shapes = rs.getBytes(5);
                    byte[] heights = rs.getBytes(6);
                    java.util.BitSet p = placed == null ? null : java.util.BitSet.valueOf(placed);
                    List<int[]> g = ghostsFromBytes(ghosts);
                    short[] s = shapesFromBytes(shapes);
                    byte[] h = heightsFromBytes(heights);
                    if (p != null || g != null || s != null || h != null)
                        out.put(Chunk.key(cx, cz), new ChunkExtras(p, g, s, h));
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
        return saveAll(w, p, inv, selectedSlot, null);
    }

    /** Sprint 1 full session save: chunks + player + inventory + the
     *  WorldStateLedger, all inside ONE transaction (atomic commit/rollback). */
    public int saveAll(World w, Player p, bf.game.PlayerInventory inv, int selectedSlot,
                       WorldStateLedger ledger) {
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
            // Sprint 1 v6: typed world-state ledger rides the SAME transaction
            if (ledger != null)
                ledger.write(db, w.seed);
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
     *  Returns true if a write happened. When the async writer is live this
     *  only snapshots the chunk (memcpy) and hands it to the writer thread. */
    public boolean saveIfModified(Chunk c) {
        if (c == null || !c.modified || !available()) return false;
        if (writer != null) { enqueueImages(new ChunkImage[]{ capture(c) }); return true; }
        saveChunk(c);
        return true;
    }

    // ------------------------------------------------------------------ PART 2: async autosave writer

    /**
     * PART 2 (the <5 s freeze fix, save side): a DEDICATED single background
     * thread owns its own SQLite connection and does every autosave write -
     * zlib compression, the batched single transaction, disk I/O - entirely
     * off the main thread. The main thread's only job per autosave event is a
     * bounded snapshot: copy up to 16 modified chunks' arrays (~0.3 ms of
     * memcpy for 16 x 192 KB) plus the player meta strings, the ledger copy
     * and the machine rows. The monotonic {@link Chunk#editVersion} captured
     * with each image guarantees atomicity: a chunk edited WHILE its older
     * image is being written keeps modified=true and simply re-saves next
     * round - edits are never lost, and chunks are never re-saved forever.
     *
     * The writer connection runs WAL + synchronous=NORMAL, so its commits
     * stay cheap and never block the main connection's reads.
     */
    private ExecutorService writer;
    private Connection writerDb;
    private final AtomicBoolean writerBusy = new AtomicBoolean(false);
    /** Chunks copied per autosave snapshot (bounded main-thread cost). */
    public static final int SNAPSHOT_CHUNKS_PER_SAVE = 16;

    /** Enables the background writer (Main after boot). Idempotent. */
    public synchronized void enableAsyncWriter() {
        if (writer != null || disabled) return;
        try {
            SQLiteConfig cfg = new SQLiteConfig();
            cfg.setJournalMode(SQLiteConfig.JournalMode.WAL);
            cfg.setSynchronous(SQLiteConfig.SynchronousMode.NORMAL);
            cfg.setBusyTimeout(5000);
            writerDb = cfg.createConnection("jdbc:sqlite:" + dbPath);
            writer = Executors.newSingleThreadExecutor(r -> {
                Thread t = new Thread(r, "strata-save");
                t.setDaemon(true);
                t.setPriority(Thread.NORM_PRIORITY - 1);
                return t;
            });
            System.out.println("[save] async writer ready (single background thread, batched transactions)");
        } catch (Exception e) {
            System.err.println("[save] async writer unavailable, autosave stays synchronous: " + e);
            writer = null;
            writerDb = null;
        }
    }

    /** True when the async writer is live. */
    public boolean asyncWriterLive() { return writer != null; }

    /** One chunk's immutable save image + the editVersion it was taken at. */
    private static final class ChunkImage {
        final long seed; final int cx, cz;
        final byte[] raw;          // blocks | flow | biome
        final byte[] placed, ghosts, shapes, heights;
        final long version;
        final Chunk live; // the live object to re-flag (modified=false) after commit
        ChunkImage(long seed, int cx, int cz, byte[] raw, byte[] placed, byte[] ghosts,
                   byte[] shapes, byte[] heights, long version, Chunk live) {
            this.seed = seed; this.cx = cx; this.cz = cz; this.raw = raw;
            this.placed = placed; this.ghosts = ghosts; this.shapes = shapes;
            this.heights = heights; this.version = version; this.live = live;
        }
    }

    /** Main thread: copies one chunk's save payload (the ONLY cost on the frame). */
    private static ChunkImage capture(Chunk c) {
        byte[] raw = new byte[PAYLOAD_BYTES];
        System.arraycopy(c.blocks, 0, raw, 0, CHUNK_BYTES);
        System.arraycopy(c.flow, 0, raw, CHUNK_BYTES, CHUNK_BYTES);
        System.arraycopy(c.biome, 0, raw, CHUNK_BYTES * 2, Chunk.SX * Chunk.SZ);
        return new ChunkImage(c.worldSeed, c.cx, c.cz, raw,
                c.playerPlaced.isEmpty() ? null : c.playerPlaced.toByteArray(),
                ghostsToBytes(c), shapesToBytes(c), heightsToBytes(c),
                c.editVersion, c);
    }

    /**
     * Main thread autosave entry: snapshots up to {@link #SNAPSHOT_CHUNKS_PER_SAVE}
     * modified chunks plus player/ledger/machines and hands ONE job to the writer.
     * Skips when the writer is still busy (the next autosave picks up the rest -
     * skipped chunks keep modified=true). Returns the number of chunks snapshotted.
     */
    public int submitAutosave(World w, Player p, bf.game.PlayerInventory inv, int selectedSlot,
                              WorldStateLedger ledger) {
        if (!available() || writer == null) return -1;
        if (!writerBusy.compareAndSet(false, true)) return -1;   // previous batch still writing
        List<ChunkImage> images = new java.util.ArrayList<>(SNAPSHOT_CHUNKS_PER_SAVE);
        for (Chunk c : w.map.values()) {
            if (images.size() >= SNAPSHOT_CHUNKS_PER_SAVE) break;
            if (c.modified) images.add(capture(c));
        }
        Map<String, String> meta = capturePlayerMeta(w, p, inv, selectedSlot);
        Map<String, String[]> ledgerCopy = ledger != null ? ledger.snapshotCopy() : null;
        List<MachineRow> machines = w.electrical != null ? w.electrical.machineRows() : null;
        final long seed = w.seed;
        writer.submit(() -> {
            try {
                writeBatch(writerDb, seed, images, meta, machines, ledgerCopy, ledger);
            } catch (Throwable t) {
                System.err.println("[save] async batch failed: " + t);
            } finally {
                writerBusy.set(false);
            }
        });
        return images.size();
    }

    /** Writer thread: ONE transaction for the whole batch. */
    private void writeBatch(Connection c, long seed, List<ChunkImage> images,
                            Map<String, String> meta, List<MachineRow> machines,
                            Map<String, String[]> ledgerCopy, WorldStateLedger ledger)
            throws Exception {
        c.setAutoCommit(false);
        try {
            for (ChunkImage img : images) writeChunkImage(c, img);
            for (Map.Entry<String, String> e : meta.entrySet()) putMetaOn(c, e.getKey(), e.getValue());
            saveMachinesOn(c, seed, machines);
            if (ledgerCopy != null) WorldStateLedger.writeSnapshot(c, seed, ledgerCopy);
            c.commit();
            // post-commit: only now drop the dirty flags of chunks NOT edited since capture
            for (ChunkImage img : images)
                if (img.live != null && img.live.editVersion == img.version) img.live.modified = false;
        } finally {
            c.setAutoCommit(true);
        }
    }

    /** Deflates + upserts one image on the given connection. */
    private static void writeChunkImage(Connection c, ChunkImage img) throws Exception {
        ByteArrayOutputStream bos = new ByteArrayOutputStream(img.raw.length / 4);
        try (DeflaterOutputStream dos = new DeflaterOutputStream(bos, new java.util.zip.Deflater(4))) {
            dos.write(img.raw);
        }
        byte[] packed = bos.toByteArray();
        try (PreparedStatement ps = c.prepareStatement(
                "INSERT INTO chunks(seed, cx, cz, data, placed, ghosts, shapes, heights) VALUES(?, ?, ?, ?, ?, ?, ?, ?) "
                        + "ON CONFLICT(seed, cx, cz) DO UPDATE SET data = excluded.data, placed = excluded.placed, "
                        + "ghosts = excluded.ghosts, shapes = excluded.shapes, heights = excluded.heights")) {
            ps.setLong(1, img.seed);
            ps.setInt(2, img.cx);
            ps.setInt(3, img.cz);
            ps.setBytes(4, packed);
            ps.setBytes(5, img.placed);
            ps.setBytes(6, img.ghosts);
            ps.setBytes(7, img.shapes);
            ps.setBytes(8, img.heights);
            ps.executeUpdate();
        }
    }

    /** putMeta on an explicit connection (writer thread). */
    private static void putMetaOn(Connection c, String k, String v) throws Exception {
        try (PreparedStatement ps = c.prepareStatement("INSERT INTO meta(k, v) VALUES(?, ?) "
                + "ON CONFLICT(k) DO UPDATE SET v = excluded.v")) {
            ps.setString(1, k);
            ps.setString(2, v);
            ps.executeUpdate();
        }
    }

    /** saveMachines on an explicit connection (writer thread). */
    private static void saveMachinesOn(Connection c, long seed, List<MachineRow> rows) throws Exception {
        if (rows == null) return;
        try (PreparedStatement del = c.prepareStatement("DELETE FROM machines WHERE seed = ?")) {
            del.setLong(1, seed);
            del.executeUpdate();
        }
        if (rows.isEmpty()) return;
        try (PreparedStatement ps = c.prepareStatement(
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
    }

    /** Main thread: builds the player meta map (same keys savePlayer writes). */
    private static Map<String, String> capturePlayerMeta(World w, Player p,
                                                                   bf.game.PlayerInventory inv, int selectedSlot) {
        Map<String, String> m = new java.util.LinkedHashMap<>();
        m.put("schema_version", "7");
        m.put("seed", Long.toString(w.seed));
        m.put("day_time", Double.toString(w.dayTime));
        m.put("px", Double.toString(p.x));
        m.put("py", Double.toString(p.y));
        m.put("pz", Double.toString(p.z));
        m.put("yaw", Float.toString(p.yaw));
        m.put("pitch", Float.toString(p.pitch));
        m.put("health", Integer.toString(p.health));
        m.put("air", Integer.toString(p.air));
        m.put("xp", Integer.toString(p.xp));
        m.put("level", Integer.toString(p.level));
        m.put("gamemode", p.isCreative() ? "creative" : "survival");
        m.put("flying", Boolean.toString(p.flying));
        m.put("stamina", Float.toString(p.stamina));
        m.put("poise", Float.toString(p.poise));
        m.put("selected_slot", Integer.toString(selectedSlot));
        if (inv != null)
            for (int i = 0; i < bf.game.PlayerInventory.SIZE; i++) {
                bf.game.ItemStack s = inv.get(i);
                m.put("inv_" + i, s.isEmpty() ? "-" : s.itemId + "," + s.count + "," + s.durability + "," + s.maxDurability);
            }
        m.put("saved_at", java.time.Instant.now().toString());
        return m;
    }

    /** Enqueues an ad-hoc image set (chunk-unload path) on the writer thread. */
    private void enqueueImages(ChunkImage[] images) {
        if (writer == null) return;
        writer.submit(() -> {
            try {
                writeBatch(writerDb, images[0].seed, java.util.Arrays.asList(images), null, null, null, null);
            } catch (Throwable t) {
                System.err.println("[save] async unload write failed: " + t);
            }
        });
    }

    /** Blocks until the async writer drained (shutdown path). */
    public void awaitWriter(long timeoutMs) {
        if (writer == null) return;
        long t0 = System.currentTimeMillis();
        while (writerBusy.get() && System.currentTimeMillis() - t0 < timeoutMs) {
            try { Thread.sleep(5); } catch (InterruptedException e) { break; }
        }
        try { writer.shutdown(); writer.awaitTermination(timeoutMs, java.util.concurrent.TimeUnit.MILLISECONDS); }
        catch (Exception ignored) { }
        writer = null;
        try { if (writerDb != null) writerDb.close(); } catch (Exception ignored) { }
        writerDb = null;
    }
}
