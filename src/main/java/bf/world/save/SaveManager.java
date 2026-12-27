package bf.world.save;

import bf.entity.Player;
import bf.game.ItemStack;
import bf.game.PlayerInventory;
import bf.world.Chunk;
import bf.world.World;
import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.file.Files;
import java.nio.file.Path;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.Statement;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.BitSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Map.Entry;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.zip.Deflater;
import java.util.zip.DeflaterOutputStream;
import java.util.zip.InflaterInputStream;
import org.sqlite.SQLiteConfig;
import org.sqlite.SQLiteConfig.JournalMode;
import org.sqlite.SQLiteConfig.SynchronousMode;

public final class SaveManager {
   private static final int CHUNK_BYTES = 65536;
   private static final int PAYLOAD_BYTES = 131328;
   private Connection db;
   private Path dbPath;
   public String lastError = "";
   private boolean disabled;
   private ExecutorService writer;
   private Connection writerDb;
   private final AtomicBoolean writerBusy = new AtomicBoolean(false);
   private final AtomicInteger pendingRows = new AtomicInteger();
   public static final int SNAPSHOT_CHUNKS_PER_SAVE = 16;

   public static SaveManager open() {
      return openAt(Path.of("saves", "strata.db"));
   }

   public static SaveManager openAt(Path var0) {
      SaveManager var1 = new SaveManager();

      try {
         var1.dbPath = var0;
         Files.createDirectories(var1.dbPath.getParent());
         SQLiteConfig var2 = new SQLiteConfig();
         var2.setJournalMode(JournalMode.WAL);
         var2.setSynchronous(SynchronousMode.NORMAL);
         var1.db = var2.createConnection("jdbc:sqlite:" + var1.dbPath);

         try (Statement var3 = var1.db.createStatement()) {
            var3.executeUpdate("CREATE TABLE IF NOT EXISTS meta (k TEXT PRIMARY KEY, v TEXT NOT NULL)");
            var3.executeUpdate(
               "CREATE TABLE IF NOT EXISTS chunks (seed INTEGER NOT NULL, cx INTEGER NOT NULL, cz INTEGER NOT NULL, data BLOB NOT NULL, PRIMARY KEY(seed, cx, cz))"
            );
         }

         var1.migrateToV3();
         var1.migrateToV4();
         var1.migrateToV5();
         var1.migrateToV6();
         var1.migrateToV7();
         String journal = "?";
         try (Statement js = var1.db.createStatement(); ResultSet jr = js.executeQuery("PRAGMA journal_mode")) {
            if (jr.next()) journal = jr.getString(1);
         } catch (Exception ignoreJournal) {
         }
         System.out.println("[save] database ready: " + var1.dbPath.toAbsolutePath() + " journal=" + journal);
      } catch (Exception var8) {
         var1.disabled = true;
         var1.lastError = var8.getMessage();
         System.err.println("[save] database unavailable, saving disabled: " + var8);
      }

      return var1;
   }

   private void migrateToV3() {
      try (Statement var1 = this.db.createStatement()) {
         HashSet var2 = new HashSet();

         try (ResultSet var3 = var1.executeQuery("PRAGMA table_info(chunks)")) {
            while (var3.next()) {
               var2.add(var3.getString(2));
            }
         }

         if (!var2.contains("placed")) {
            var1.executeUpdate("ALTER TABLE chunks ADD COLUMN placed BLOB");
         }

         if (!var2.contains("ghosts")) {
            var1.executeUpdate("ALTER TABLE chunks ADD COLUMN ghosts BLOB");
         }
      } catch (Exception var10) {
         System.err.println("[save] v3 migration warning (continuing): " + var10);
      }
   }

   private void migrateToV4() {
      try (Statement var1 = this.db.createStatement()) {
         var1.executeUpdate(
            "CREATE TABLE IF NOT EXISTS machines (seed INTEGER NOT NULL, x INTEGER NOT NULL, y INTEGER NOT NULL, z INTEGER NOT NULL, in_key TEXT NOT NULL DEFAULT '', in_count INTEGER NOT NULL DEFAULT 0, out_key TEXT NOT NULL DEFAULT '', out_count INTEGER NOT NULL DEFAULT 0, progress INTEGER NOT NULL DEFAULT 0, PRIMARY KEY(seed, x, y, z))"
         );
      } catch (Exception var6) {
         System.err.println("[save] v4 migration warning (continuing): " + var6);
      }
   }

   private void migrateToV5() {
      try (Statement var1 = this.db.createStatement()) {
         HashSet var2 = new HashSet();

         try (ResultSet var3 = var1.executeQuery("PRAGMA table_info(chunks)")) {
            while (var3.next()) {
               var2.add(var3.getString(2));
            }
         }

         if (!var2.contains("shapes")) {
            var1.executeUpdate("ALTER TABLE chunks ADD COLUMN shapes BLOB");
         }
      } catch (Exception var10) {
         System.err.println("[save] v5 migration warning (continuing): " + var10);
      }
   }

   private void migrateToV6() {
      try (Statement var1 = this.db.createStatement()) {
         var1.executeUpdate(
            "CREATE TABLE IF NOT EXISTS ledger (seed INTEGER NOT NULL, k TEXT NOT NULL, type TEXT NOT NULL, v_num REAL, v_str TEXT, PRIMARY KEY(seed, k))"
         );
      } catch (Exception var6) {
         System.err.println("[save] v6 migration warning (continuing): " + var6);
      }
   }

   private void migrateToV7() {
      try (Statement var1 = this.db.createStatement()) {
         HashSet var2 = new HashSet();

         try (ResultSet var3 = var1.executeQuery("PRAGMA table_info(chunks)")) {
            while (var3.next()) {
               var2.add(var3.getString(2));
            }
         }

         if (!var2.contains("heights")) {
            var1.executeUpdate("ALTER TABLE chunks ADD COLUMN heights BLOB");
         }
      } catch (Exception var10) {
         System.err.println("[save] v7 migration warning (continuing): " + var10);
      }
   }

   public List<String[]> readLedger(long var1) {
      ArrayList var3 = new ArrayList();
      if (!this.available()) {
         return var3;
      } else {
         try (PreparedStatement var4 = this.db.prepareStatement("SELECT k, type, v_num, v_str FROM ledger WHERE seed = ?")) {
            var4.setLong(1, var1);

            try (ResultSet var5 = var4.executeQuery()) {
               while (var5.next()) {
                  var3.add(
                     new String[]{
                        var5.getString(1), var5.getString(2), var5.getObject(3) == null ? null : Double.toString(var5.getDouble(3)), var5.getString(4)
                     }
                  );
               }
            }
         } catch (Exception var12) {
            this.lastError = var12.getMessage();
            System.err.println("[save] ledger read failed: " + var12);
         }

         return var3;
      }
   }

   public void saveMachines(long var1, List<SaveManager.MachineRow> var3) {
      if (this.available() && var3 != null) {
         try {
            try (PreparedStatement var4 = this.db.prepareStatement("DELETE FROM machines WHERE seed = ?")) {
               var4.setLong(1, var1);
               var4.executeUpdate();
            }

            try (PreparedStatement var12 = this.db
                  .prepareStatement("INSERT INTO machines(seed, x, y, z, in_key, in_count, out_key, out_count, progress) VALUES(?, ?, ?, ?, ?, ?, ?, ?, ?)")) {
               for (SaveManager.MachineRow var6 : var3) {
                  var12.setLong(1, var1);
                  var12.setInt(2, var6.x);
                  var12.setInt(3, var6.y);
                  var12.setInt(4, var6.z);
                  var12.setString(5, var6.inKey);
                  var12.setInt(6, var6.inCount);
                  var12.setString(7, var6.outKey);
                  var12.setInt(8, var6.outCount);
                  var12.setInt(9, var6.progress);
                  var12.addBatch();
               }

               var12.executeBatch();
            }
         } catch (Exception var11) {
            this.lastError = var11.getMessage();
            System.err.println("[save] machine rows write failed: " + var11);
         }
      }
   }

   public List<SaveManager.MachineRow> readMachines(long var1) {
      ArrayList var3 = new ArrayList();
      if (!this.available()) {
         return var3;
      } else {
         try (PreparedStatement var4 = this.db.prepareStatement("SELECT x, y, z, in_key, in_count, out_key, out_count, progress FROM machines WHERE seed = ?")) {
            var4.setLong(1, var1);

            try (ResultSet var5 = var4.executeQuery()) {
               while (var5.next()) {
                  var3.add(
                     new SaveManager.MachineRow(
                        var5.getInt(1), var5.getInt(2), var5.getInt(3), var5.getString(4), var5.getInt(5), var5.getString(6), var5.getInt(7), var5.getInt(8)
                     )
                  );
               }
            }
         } catch (Exception var12) {
            this.lastError = var12.getMessage();
            System.err.println("[save] machine rows read failed: " + var12);
         }

         return var3;
      }
   }

   public boolean available() {
      return !this.disabled && this.db != null;
   }

   public void close() {
      long totalStored = -1L;
      try {
         if (this.db != null) {
            try (Statement cs = this.db.createStatement(); ResultSet cr = cs.executeQuery("SELECT COUNT(*) FROM chunks")) {
               if (cr.next()) totalStored = cr.getLong(1);
            } catch (Exception ignoreCount) {
            }
            this.db.close();
         }
      } catch (Exception var2) {
      }

      this.db = null;
      System.out.println("[save] closed (db=" + (this.dbPath == null ? "<none>" : this.dbPath.toAbsolutePath())
         + ", total stored=" + (totalStored < 0 ? "?" : totalStored) + ")");
   }

   public boolean hasSave() {
      if (!this.available()) {
         return false;
      } else {
         try {
            boolean var1;
            try (
               Statement var2 = this.db.createStatement();
               ResultSet var3 = var2.executeQuery("SELECT COUNT(*) FROM meta");
            ) {
               var1 = var3.next() && var3.getInt(1) > 0;
            }

            return var1;
         } catch (Exception var10) {
            return false;
         }
      }
   }

   public Map<String, String> readMeta() {
      HashMap<String, String> var1 = new HashMap<>();
      if (!this.available()) {
         return var1;
      } else {
         try (
            Statement var2 = this.db.createStatement();
            ResultSet var3 = var2.executeQuery("SELECT k, v FROM meta");
         ) {
            while (var3.next()) {
               var1.put(var3.getString(1), var3.getString(2));
            }
         } catch (Exception var10) {
            this.lastError = var10.getMessage();
         }

         return var1;
      }
   }

   private void putMeta(String var1, String var2) throws Exception {
      try (PreparedStatement var3 = this.db.prepareStatement("INSERT INTO meta(k, v) VALUES(?, ?) ON CONFLICT(k) DO UPDATE SET v = excluded.v")) {
         var3.setString(1, var1);
         var3.setString(2, var2);
         var3.executeUpdate();
      }
   }

   // R30 (R29 report 7.8): player-profile meta keys are GLOBAL k/v, so a boot
   // into a seed that differs from the last-saved world applies the OTHER
   // world's position/inventory/rig. The fix is additive: every PLAYER key is
   // now written BOTH globally (the legacy law - last-played UX + old readers
   // keep working) AND seed-scoped ("p<seed>.<key>"); the restore side reads
   // the seed-scoped profile for the world being booted and falls back to the
   // legacy globals only when they belong to that seed. World/db-level keys
   // (schema, seed, clock, weather, saved_at) stay global-only.
   static final java.util.Set<String> META_WORLD_ONLY_KEYS = java.util.Set.of(
      "schema_version", "seed", "day_time", "weather", "weather_intensity",
      "weather_auto", "saved_at");

   static String playerMetaKey(long seed, String key) {
      return "p" + seed + "." + key;
   }

   private void putPlayerMeta(long var1, String var2, String var3) throws Exception {
      this.putMeta(var2, var3);
      this.putMeta(playerMetaKey(var1, var2), var3);
   }

   /** R30: the seed-scoped player profile for var1. Legacy global keys are
    * used as the base ONLY when they were written for this seed (meta.seed ==
    * var1); seed-scoped keys always win. A world that was never saved under
    * R30 AND is not the last-saved world yields an EMPTY profile (fresh
    * spawn) instead of a foreign world's player. */
   public Map<String, String> readPlayerMeta(long var1) {
      Map<String, String> var2 = this.readMeta();
      HashMap<String, String> var3 = new HashMap<>();
      String var4 = var2.get("seed");
      if (var4 != null && var4.equals(Long.toString(var1))) {
         var3.putAll(var2);
      }

      String var5 = playerMetaKey(var1, "");
      for (Entry<String, String> var6 : var2.entrySet()) {
         if (((String)var6.getKey()).startsWith(var5)) {
            var3.put(((String)var6.getKey()).substring(var5.length()), var6.getValue());
         }
      }

      return var3;
   }

   public void savePlayer(World var1, Player var2, PlayerInventory var3, int var4) {
      if (this.available()) {
         try {
            this.putMeta("schema_version", "7");
            this.putMeta("seed", Long.toString(var1.seed));
            this.putMeta("day_time", Double.toString(var1.dayTime));
            this.putMeta("weather", var1.weather.name());
            this.putMeta("weather_intensity", Float.toString(var1.weather.intensity));
            this.putMeta("weather_auto", Boolean.toString(var1.weather.autoCycle));
            // R30: every PLAYER key is dual-written - legacy global + seed-scoped
            long var0x = var1.seed;
            // STRATA 1.0 STUCK-SAVE GUARD: never persist a position below the
            // world floor (bedrock region / void lip). A player stuck at the
            // origin-bottom would otherwise poison every future boot; keep the
            // last valid meta position and let the restore-side heal handle it.
            if (var2.y >= 4.0) {
               this.putPlayerMeta(var0x, "px", Double.toString(var2.x));
               this.putPlayerMeta(var0x, "py", Double.toString(var2.y));
               this.putPlayerMeta(var0x, "pz", Double.toString(var2.z));
            } else {
               System.out.println("[save] player is below the world floor (y=" + var2.y + ") - keeping the last valid saved position");
            }
            this.putPlayerMeta(var0x, "yaw", Float.toString(var2.yaw));
            this.putPlayerMeta(var0x, "pitch", Float.toString(var2.pitch));
            this.putPlayerMeta(var0x, "health", Integer.toString(var2.health));
            this.putPlayerMeta(var0x, "air", Integer.toString(var2.air));
            this.putPlayerMeta(var0x, "xp", Integer.toString(var2.xp));
            this.putPlayerMeta(var0x, "level", Integer.toString(var2.level));
            this.putPlayerMeta(var0x, "gamemode", var2.isCreative() ? "creative" : "survival");
            this.putPlayerMeta(var0x, "flying", Boolean.toString(var2.flying));
            this.putPlayerMeta(var0x, "stamina", Float.toString(var2.stamina));
            this.putPlayerMeta(var0x, "poise", Float.toString(var2.poise));
            // R15 (S10): additive, old-save-compatible unlock persistence
            this.putPlayerMeta(var0x, bf.game.Progression.SAVE_KEY, bf.game.Progression.encode(var2.unlocks));
            this.putPlayerMeta(var0x, "selected_slot", Integer.toString(var4));
            // R30 PARITY: the sync path never persisted the worn rig (only the
            // async capturePlayerMeta did) - a sync save silently dropped the
            // equipment. Same key + codec as the async path.
            this.putPlayerMeta(var0x, "equipped", var2.equipment.encoded());
            if (var3 != null) {
               // S6: SIZE 45 - old saves get "-" (empty) for the new slots
               // through the getOrDefault read path (additive-safe).
               for (int var5 = 0; var5 < bf.game.PlayerInventory.SIZE; var5++) {
                  ItemStack var6 = var3.get(var5);
                  this.putPlayerMeta(var0x, "inv_" + var5, var6.isEmpty() ? "-" : var6.itemId + "," + var6.count + "," + var6.durability + "," + var6.maxDurability);
               }
            }

            this.putMeta("saved_at", Instant.now().toString());
         } catch (Exception var7) {
            this.lastError = var7.getMessage();
            System.err.println("[save] meta write failed: " + var7);
         }
      }
   }

   public void savePlayer(World var1, Player var2) {
      this.savePlayer(var1, var2, null, 0);
   }

   public List<ItemStack> readInventory() {
      return this.readInventoryFrom(this.readMeta());
   }

   /** R30: the seed-scoped inventory (the world being booted). */
   public List<ItemStack> readInventory(long var1) {
      return this.readInventoryFrom(this.readPlayerMeta(var1));
   }

   private List<ItemStack> readInventoryFrom(Map<String, String> var1) {
      if (!var1.containsKey("inv_0")) {
         return null;
      } else {
         ArrayList var2 = new ArrayList();

         for (int var3 = 0; var3 < bf.game.PlayerInventory.SIZE; var3++) {
            String var4 = var1.getOrDefault("inv_" + var3, "-");
            if (var4 != null && !var4.equals("-")) {
               try {
                  String[] var5 = var4.split(",");
                  ItemStack var6 = new ItemStack(Integer.parseInt(var5[0]), Integer.parseInt(var5[1]));
                  var6.durability = var5.length > 2 ? Integer.parseInt(var5[2]) : var6.durability;
                  var6.maxDurability = var5.length > 3 ? Integer.parseInt(var5[3]) : var6.maxDurability;
                  var2.add(var6);
               } catch (NumberFormatException var7) {
                  var2.add(new ItemStack());
               }
            } else {
               var2.add(new ItemStack());
            }
         }

         return var2;
      }
   }

   public int readSelectedSlot() {
      return this.readSelectedSlotFrom(this.readMeta());
   }

   /** R30: the seed-scoped selected slot (the world being booted). */
   public int readSelectedSlot(long var1) {
      return this.readSelectedSlotFrom(this.readPlayerMeta(var1));
   }

   private int readSelectedSlotFrom(Map<String, String> var1) {
      try {
         return Math.floorMod(Integer.parseInt(var1.getOrDefault("selected_slot", "0")), 9);
      } catch (NumberFormatException var3) {
         return 0;
      }
   }

   /** STRATA-1.0.1 W2: the worn-equipment ids saved by capturePlayerMeta
    * ("head,chest,legs,feet"). Null = the save predates equipment persistence
    * (nothing worn on restore - exactly the old behavior). */
   public int[] readEquipment() {
      return this.readEquipmentFrom(this.readMeta());
   }

   /** R30: the seed-scoped worn rig (the world being booted). */
   public int[] readEquipment(long var1) {
      return this.readEquipmentFrom(this.readPlayerMeta(var1));
   }

   private int[] readEquipmentFrom(Map<String, String> var1) {
      return bf.item.Equipment.decode(var1.get("equipped"));
   }

   public void saveChunk(Chunk var1) {
      if (this.available()) {
         try {
            byte[] var2 = new byte[131328];
            System.arraycopy(var1.blocks, 0, var2, 0, 65536);
            System.arraycopy(var1.flow, 0, var2, 65536, 65536);
            System.arraycopy(var1.biome, 0, var2, 131072, 256);
            ByteArrayOutputStream var3 = new ByteArrayOutputStream(var2.length / 4);

            try (DeflaterOutputStream var4 = new DeflaterOutputStream(var3, new Deflater(4))) {
               var4.write(var2);
            }

            byte[] var17 = var3.toByteArray();
            byte[] var5 = var1.playerPlaced.isEmpty() ? null : var1.playerPlaced.toByteArray();
            byte[] var6 = ghostsToBytes(var1);
            byte[] var7 = shapesToBytes(var1);
            byte[] var8 = heightsToBytes(var1);

            try (PreparedStatement var9 = this.db
                  .prepareStatement(
                     "INSERT INTO chunks(seed, cx, cz, data, placed, ghosts, shapes, heights) VALUES(?, ?, ?, ?, ?, ?, ?, ?) ON CONFLICT(seed, cx, cz) DO UPDATE SET data = excluded.data, placed = excluded.placed, ghosts = excluded.ghosts, shapes = excluded.shapes, heights = excluded.heights"
                  )) {
               var9.setLong(1, var1.worldSeed);
               var9.setInt(2, var1.cx);
               var9.setInt(3, var1.cz);
               var9.setBytes(4, var17);
               var9.setBytes(5, var5);
               var9.setBytes(6, var6);
               var9.setBytes(7, var7);
               var9.setBytes(8, var8);
               var9.executeUpdate();
            }

            var1.modified = false;
         } catch (Exception var16) {
            this.lastError = var16.getMessage();
            System.err.println("[save] chunk " + var1.cx + "," + var1.cz + " write failed: " + var16);
         }
      }
   }

   private static byte[] ghostsToBytes(Chunk var0) {
      if (var0.ghosts.isEmpty()) {
         return null;
      } else {
         ByteBuffer var1 = ByteBuffer.allocate(var0.ghosts.size() * 16).order(ByteOrder.nativeOrder());

         for (int[] var3 : var0.ghosts) {
            var1.putInt(var3[0]).putInt(var3[1]).putInt(var3[2]).putInt(var3[3]);
         }

         return var1.array();
      }
   }

   private static byte[] shapesToBytes(Chunk var0) {
      if (var0.shapeData == null) {
         return null;
      } else {
         int var1 = 0;

         for (short var5 : var0.shapeData) {
            if (var5 != 0) {
               var1++;
            }
         }

         if (var1 == 0) {
            return null;
         } else {
            ByteBuffer var6 = ByteBuffer.allocate(var1 * 4).order(ByteOrder.nativeOrder());

            for (int var7 = 0; var7 < var0.shapeData.length; var7++) {
               short var8 = var0.shapeData[var7];
               if (var8 != 0) {
                  var6.putShort((short)var7).putShort(var8);
               }
            }

            return var6.array();
         }
      }
   }

   private static short[] shapesFromBytes(byte[] var0) {
      if (var0 != null && var0.length != 0 && var0.length % 4 == 0) {
         ByteBuffer var1 = ByteBuffer.wrap(var0).order(ByteOrder.nativeOrder());
         short[] var2 = new short[65536];

         for (int var3 = 0; var3 < var0.length / 4; var3++) {
            int var4 = var1.getShort() & '\uffff';
            short var5 = var1.getShort();
            if (var4 >= 0 && var4 < var2.length) {
               var2[var4] = var5;
            }
         }

         return var2;
      } else {
         return null;
      }
   }

   private static byte[] heightsToBytes(Chunk var0) {
      if (var0.fracHeight == null) {
         return null;
      } else {
         int var1 = 0;

         for (byte var5 : var0.fracHeight) {
            if (var5 != 0) {
               var1++;
            }
         }

         if (var1 == 0) {
            return null;
         } else {
            ByteBuffer var6 = ByteBuffer.allocate(var1 * 3).order(ByteOrder.nativeOrder());

            for (int var7 = 0; var7 < var0.fracHeight.length; var7++) {
               byte var8 = var0.fracHeight[var7];
               if (var8 != 0) {
                  var6.putShort((short)var7).put(var8);
               }
            }

            return var6.array();
         }
      }
   }

   private static byte[] heightsFromBytes(byte[] var0) {
      if (var0 != null && var0.length != 0 && var0.length % 3 == 0) {
         ByteBuffer var1 = ByteBuffer.wrap(var0).order(ByteOrder.nativeOrder());
         byte[] var2 = new byte[65536];

         for (int var3 = 0; var3 < var0.length / 3; var3++) {
            int var4 = var1.getShort() & '\uffff';
            byte var5 = var1.get();
            if (var4 >= 0 && var4 < var2.length) {
               var2[var4] = var5;
            }
         }

         return var2;
      } else {
         return null;
      }
   }

   private static List<int[]> ghostsFromBytes(byte[] var0) {
      if (var0 != null && var0.length % 16 == 0) {
         ByteBuffer var1 = ByteBuffer.wrap(var0).order(ByteOrder.nativeOrder());
         ArrayList var2 = new ArrayList(var0.length / 16);

         for (int var3 = 0; var3 < var0.length / 16; var3++) {
            var2.add(new int[]{var1.getInt(), var1.getInt(), var1.getInt(), var1.getInt()});
         }

         return var2;
      } else {
         return null;
      }
   }

   public Map<Long, SaveManager.ChunkExtras> loadExtras(long var1) {
      HashMap var3 = new HashMap();
      if (!this.available()) {
         return var3;
      } else {
         try (PreparedStatement var4 = this.db.prepareStatement("SELECT cx, cz, placed, ghosts, shapes, heights FROM chunks WHERE seed = ?")) {
            var4.setLong(1, var1);

            try (ResultSet var5 = var4.executeQuery()) {
               while (var5.next()) {
                  int var6 = var5.getInt(1);
                  int var7 = var5.getInt(2);
                  byte[] var8 = var5.getBytes(3);
                  byte[] var9 = var5.getBytes(4);
                  byte[] var10 = var5.getBytes(5);
                  byte[] var11 = var5.getBytes(6);
                  BitSet var12 = var8 == null ? null : BitSet.valueOf(var8);
                  List var13 = ghostsFromBytes(var9);
                  short[] var14 = shapesFromBytes(var10);
                  byte[] var15 = heightsFromBytes(var11);
                  if (var12 != null || var13 != null || var14 != null || var15 != null) {
                     var3.put(Chunk.key(var6, var7), new SaveManager.ChunkExtras(var12, var13, var14, var15));
                  }
               }
            }
         } catch (Exception var20) {
            this.lastError = var20.getMessage();
            System.err.println("[save] extras read failed: " + var20);
         }

         return var3;
      }
   }

   public Map<Long, byte[]> loadChunks(long var1) {
      HashMap var3 = new HashMap();
      if (!this.available()) {
         return var3;
      } else {
         try (PreparedStatement var4 = this.db.prepareStatement("SELECT cx, cz, data FROM chunks WHERE seed = ?")) {
            var4.setLong(1, var1);

            try (ResultSet var5 = var4.executeQuery()) {
               while (var5.next()) {
                  int var6 = var5.getInt(1);
                  int var7 = var5.getInt(2);
                  byte[] var8 = var5.getBytes(3);

                  try {
                     byte[] var9 = new byte[131328];

                     try (InflaterInputStream var10 = new InflaterInputStream(new ByteArrayInputStream(var8))) {
                        int var11 = 0;

                        while (var11 < var9.length) {
                           int var12 = var10.read(var9, var11, var9.length - var11);
                           if (var12 < 0) {
                              break;
                           }

                           var11 += var12;
                        }
                     }

                     var3.put(Chunk.key(var6, var7), var9);
                  } catch (Exception var17) {
                     System.err.println("[save] chunk " + var6 + "," + var7 + " corrupt, skipped");
                  }
               }
            }
         } catch (Exception var20) {
            this.lastError = var20.getMessage();
            System.err.println("[save] chunk read failed: " + var20);
         }

         return var3;
      }
   }

   public int savedChunkCount(long var1) {
      if (!this.available()) {
         return 0;
      } else {
         try {
            int var3;
            try (PreparedStatement var4 = this.db.prepareStatement("SELECT COUNT(*) FROM chunks WHERE seed = ?")) {
               var4.setLong(1, var1);

               try (ResultSet var5 = var4.executeQuery()) {
                  var3 = var5.next() ? var5.getInt(1) : 0;
               }
            }

            return var3;
         } catch (Exception var12) {
            return 0;
         }
      }
   }

   public void dropSeed(long var1) {
      if (this.available()) {
         try (PreparedStatement var3 = this.db.prepareStatement("DELETE FROM chunks WHERE seed = ?")) {
            var3.setLong(1, var1);
            var3.executeUpdate();
         } catch (Exception var8) {
         }
      }
   }

   public int saveAll(World var1, Player var2) {
      return this.saveAll(var1, var2, null, 0);
   }

   public int saveAll(World var1, Player var2, PlayerInventory var3, int var4) {
      return this.saveAll(var1, var2, var3, var4, null);
   }

   /** R21 FRAME-DROP FIX (the periodic random freeze): when the async batch
    * writer is unavailable (sqlite-jdbc failure, WAL lock, classpath), the
    * old fallback wrote EVERY modified chunk in ONE call on the render thread
    * - a multi-hundred-ms hitch every autosave. The budgeted fallback
    * writes at most maxChunks images per call; the caller retries 2 s later
    * while edited chunks remain, so the same work spreads over a few frames
    * instead of one. Player/machine/ledger metadata still commits in FULL
    * every call (cheap, single rows). Returns chunks written this call
    * (negative on failure, as saveAll), and leaves var1 chunks modified until
    * they are actually persisted. */
   public int saveAllBudgeted(World var1, Player var2, PlayerInventory var3, int var4,
                              WorldStateLedger var5, int maxChunks) {
      if (!this.available()) {
         return -1;
      }
      if (this.writer != null) {
         // the async writer is live - the enqueue path is already hitch-free
         return this.saveAll(var1, var2, var3, var4, var5);
      }
      int written = 0;
      try {
         this.db.setAutoCommit(false);

         for (Chunk var8 : var1.map.values()) {
            if (written >= maxChunks) {
               break;
            }

            if (var8.modified) {
               this.saveChunk(var8);
               written++;
            }
         }

         this.savePlayer(var1, var2, var3, var4);
         if (var1.electrical != null) {
            this.saveMachines(var1.seed, var1.electrical.machineRows());
         }

         if (var5 != null) {
            var5.write(this.db, var1.seed);
         }

         this.db.commit();
         this.db.setAutoCommit(true);
         return written;
      } catch (Exception var10) {
         this.lastError = var10.getMessage();

         try {
            this.db.rollback();
            this.db.setAutoCommit(true);
         } catch (Exception var9) {
         }

         System.err.println("[save] budgeted saveAll failed: " + var10);
         return -1;
      }
   }

   public int saveAll(World var1, Player var2, PlayerInventory var3, int var4, WorldStateLedger var5) {
      if (!this.available()) {
         return -1;
      } else {
         int var6 = 0;

         try {
            this.db.setAutoCommit(false);

            for (Chunk var8 : var1.map.values()) {
               if (var8.modified) {
                  this.saveChunk(var8);
                  var6++;
               }
            }

            this.savePlayer(var1, var2, var3, var4);
            if (var1.electrical != null) {
               this.saveMachines(var1.seed, var1.electrical.machineRows());
            }

            if (var5 != null) {
               var5.write(this.db, var1.seed);
            }

            this.db.commit();
            this.db.setAutoCommit(true);
            return var6;
         } catch (Exception var10) {
            this.lastError = var10.getMessage();

            try {
               this.db.rollback();
               this.db.setAutoCommit(true);
            } catch (Exception var9) {
            }

            System.err.println("[save] saveAll failed: " + var10);
            return -1;
         }
      }
   }

   public boolean saveIfModified(Chunk var1) {
      if (var1 == null || !var1.modified || !this.available()) {
         return false;
      } else if (this.writer != null) {
         this.enqueueImages(new SaveManager.ChunkImage[]{capture(var1)});
         return true;
      } else {
         this.saveChunk(var1);
         return true;
      }
   }

   public synchronized void enableAsyncWriter() {
      if (this.writer == null && !this.disabled) {
         try {
            SQLiteConfig var1 = new SQLiteConfig();
            var1.setJournalMode(JournalMode.WAL);
            var1.setSynchronous(SynchronousMode.NORMAL);
            var1.setBusyTimeout(5000);
            this.writerDb = var1.createConnection("jdbc:sqlite:" + this.dbPath);
            this.writer = Executors.newSingleThreadExecutor(var0 -> {
               Thread var1x = new Thread(var0, "strata-save");
               var1x.setDaemon(true);
               var1x.setPriority(4);
               return var1x;
            });
            System.out.println("[save] async writer ready (single background thread, batched transactions)");
         } catch (Exception var2) {
            System.err.println("[save] async writer unavailable, autosave stays synchronous: " + var2);
            this.writer = null;
            this.writerDb = null;
         }
      }
   }

   public boolean asyncWriterLive() {
      return this.writer != null;
   }

   /** R14B (P0.6): is a background autosave batch writing right now? Feeds
    *  the HUD "SAVING" indicator so the player can SEE persistence state. */
   public boolean writerBusy() {
      return this.writerBusy.get();
   }

   private static SaveManager.ChunkImage capture(Chunk var0) {
      byte[] var1 = new byte[131328];
      System.arraycopy(var0.blocks, 0, var1, 0, 65536);
      System.arraycopy(var0.flow, 0, var1, 65536, 65536);
      System.arraycopy(var0.biome, 0, var1, 131072, 256);
      return new SaveManager.ChunkImage(
         var0.worldSeed,
         var0.cx,
         var0.cz,
         var1,
         var0.playerPlaced.isEmpty() ? null : var0.playerPlaced.toByteArray(),
         ghostsToBytes(var0),
         shapesToBytes(var0),
         heightsToBytes(var0),
         var0.editVersion,
         var0
      );
   }

   public int submitAutosave(World var1, Player var2, PlayerInventory var3, int var4, WorldStateLedger var5) {
      if (!this.available() || this.writer == null) {
         return -1;
      } else if (!this.writerBusy.compareAndSet(false, true)) {
         return -1;
      } else {
         ArrayList var6 = new ArrayList(16);

         for (Chunk var8 : var1.map.values()) {
            if (var6.size() >= 16) {
               break;
            }

            if (var8.modified) {
               var6.add(capture(var8));
            }
         }

         Map var12 = capturePlayerMeta(var1, var2, var3, var4);
         Map var13 = var5 != null ? var5.snapshotCopy() : null;
         List var9 = var1.electrical != null ? var1.electrical.machineRows() : null;
         long var10 = var1.seed;
         int queuedRows = var6.size();
         this.pendingRows.addAndGet(queuedRows);
         this.writer.submit(() -> {
            try {
               this.writeBatch(this.writerDb, var10, var6, var12, var9, var13, var5);
            } catch (Throwable var12x) {
               System.err.println("[save] async batch failed: " + var12x);
            } finally {
               this.pendingRows.addAndGet(-queuedRows);
               this.writerBusy.set(false);
            }
         });
         return var6.size();
      }
   }

   private void writeBatch(
      Connection var1,
      long var2,
      List<SaveManager.ChunkImage> var4,
      Map<String, String> var5,
      List<SaveManager.MachineRow> var6,
      Map<String, String[]> var7,
      WorldStateLedger var8
   ) throws Exception {
      var1.setAutoCommit(false);
      long batchT0 = System.currentTimeMillis();

      try {
         for (SaveManager.ChunkImage var10 : var4) {
            writeChunkImage(var1, var10);
         }

         if (var5 != null) {
            for (Entry var16 : var5.entrySet()) {
               putMetaOn(var1, (String)var16.getKey(), (String)var16.getValue());
               // R30: the async batch writes the seed-scoped twin for every
               // player key (same law as the sync savePlayer path)
               if (!META_WORLD_ONLY_KEYS.contains(var16.getKey())) {
                  putMetaOn(var1, playerMetaKey(var2, (String)var16.getKey()), (String)var16.getValue());
               }
            }
         }

         saveMachinesOn(var1, var2, var6);
         if (var7 != null) {
            WorldStateLedger.writeSnapshot(var1, var2, var7);
         }

         var1.commit();

         for (SaveManager.ChunkImage var17 : var4) {
            if (var17.live != null && var17.live.editVersion == var17.version) {
               var17.live.modified = false;
            }
         }
         System.out.println("[save] write chunks=" + var4.size() + " ms=" + (System.currentTimeMillis() - batchT0)
            + " db=" + (this.dbPath == null ? "<none>" : this.dbPath.toAbsolutePath()));
      } finally {
         var1.setAutoCommit(true);
      }
   }

   private static void writeChunkImage(Connection var0, SaveManager.ChunkImage var1) throws Exception {
      ByteArrayOutputStream var2 = new ByteArrayOutputStream(var1.raw.length / 4);

      try (DeflaterOutputStream var3 = new DeflaterOutputStream(var2, new Deflater(4))) {
         var3.write(var1.raw);
      }

      byte[] var11 = var2.toByteArray();

      try (PreparedStatement var4 = var0.prepareStatement(
            "INSERT INTO chunks(seed, cx, cz, data, placed, ghosts, shapes, heights) VALUES(?, ?, ?, ?, ?, ?, ?, ?) ON CONFLICT(seed, cx, cz) DO UPDATE SET data = excluded.data, placed = excluded.placed, ghosts = excluded.ghosts, shapes = excluded.shapes, heights = excluded.heights"
         )) {
         var4.setLong(1, var1.seed);
         var4.setInt(2, var1.cx);
         var4.setInt(3, var1.cz);
         var4.setBytes(4, var11);
         var4.setBytes(5, var1.placed);
         var4.setBytes(6, var1.ghosts);
         var4.setBytes(7, var1.shapes);
         var4.setBytes(8, var1.heights);
         var4.executeUpdate();
      }
   }

   private static void putMetaOn(Connection var0, String var1, String var2) throws Exception {
      try (PreparedStatement var3 = var0.prepareStatement("INSERT INTO meta(k, v) VALUES(?, ?) ON CONFLICT(k) DO UPDATE SET v = excluded.v")) {
         var3.setString(1, var1);
         var3.setString(2, var2);
         var3.executeUpdate();
      }
   }

   private static void saveMachinesOn(Connection var0, long var1, List<SaveManager.MachineRow> var3) throws Exception {
      if (var3 != null) {
         try (PreparedStatement var4 = var0.prepareStatement("DELETE FROM machines WHERE seed = ?")) {
            var4.setLong(1, var1);
            var4.executeUpdate();
         }

         if (!var3.isEmpty()) {
            try (PreparedStatement var11 = var0.prepareStatement(
                  "INSERT INTO machines(seed, x, y, z, in_key, in_count, out_key, out_count, progress) VALUES(?, ?, ?, ?, ?, ?, ?, ?, ?)"
               )) {
               for (SaveManager.MachineRow var6 : var3) {
                  var11.setLong(1, var1);
                  var11.setInt(2, var6.x);
                  var11.setInt(3, var6.y);
                  var11.setInt(4, var6.z);
                  var11.setString(5, var6.inKey);
                  var11.setInt(6, var6.inCount);
                  var11.setString(7, var6.outKey);
                  var11.setInt(8, var6.outCount);
                  var11.setInt(9, var6.progress);
                  var11.addBatch();
               }

               var11.executeBatch();
            }
         }
      }
   }

   private static Map<String, String> capturePlayerMeta(World var0, Player var1, PlayerInventory var2, int var3) {
      LinkedHashMap var4 = new LinkedHashMap();
      var4.put("schema_version", "7");
      var4.put("seed", Long.toString(var0.seed));
      var4.put("day_time", Double.toString(var0.dayTime));
      var4.put("weather", var0.weather.name());
      var4.put("weather_intensity", Float.toString(var0.weather.intensity));
      var4.put("weather_auto", Boolean.toString(var0.weather.autoCycle));
      var4.put("px", Double.toString(var1.x));
      var4.put("py", Double.toString(var1.y));
      var4.put("pz", Double.toString(var1.z));
      var4.put("yaw", Float.toString(var1.yaw));
      var4.put("pitch", Float.toString(var1.pitch));
      var4.put("health", Integer.toString(var1.health));
      var4.put("air", Integer.toString(var1.air));
      var4.put("xp", Integer.toString(var1.xp));
      var4.put("level", Integer.toString(var1.level));
      var4.put("gamemode", var1.isCreative() ? "creative" : "survival");
      var4.put("flying", Boolean.toString(var1.flying));
      var4.put("stamina", Float.toString(var1.stamina));
      var4.put("poise", Float.toString(var1.poise));
      var4.put(bf.game.Progression.SAVE_KEY, bf.game.Progression.encode(var1.unlocks));
      var4.put("selected_slot", Integer.toString(var3));
      // STRATA-1.0.1 W2 EQUIPMENT SAVE ROUND TRIP: the four worn armor ids.
      // Missing from every earlier build - the operator lost the whole rig on
      // restart. Worn pieces do NOT live in inv_N (equipping consumes them
      // from the pack), so they need their own meta key. The codec is
      // Equipment.encoded()/decode() - one authority.
      if (var1 != null) {
         var4.put("equipped", var1.equipment.encoded());
      }
      if (var2 != null) {
         for (int var5 = 0; var5 < bf.game.PlayerInventory.SIZE; var5++) {
            ItemStack var6 = var2.get(var5);
            var4.put("inv_" + var5, var6.isEmpty() ? "-" : var6.itemId + "," + var6.count + "," + var6.durability + "," + var6.maxDurability);
         }
      }

      var4.put("saved_at", Instant.now().toString());
      return var4;
   }

   private void enqueueImages(SaveManager.ChunkImage[] var1) {
      if (this.writer != null && var1 != null && var1.length > 0) {
         int queuedRows = var1.length;
         this.pendingRows.addAndGet(queuedRows);
         this.writer.submit(() -> {
            try {
               if (this.writerDb == null || this.writerDb.isClosed()) {
                  System.err.println("[save] async unload skipped: writer already closed (" + var1.length + " chunk(s) dropped to next save)");
                  return;
               }

               this.writeBatch(this.writerDb, var1[0].seed, Arrays.asList(var1), null, null, null, null);
            } catch (Throwable var3) {
               // v5.6: the old build spammed "async unload write failed: NullPointerException (meta is null)"
               // when unload writes raced shutdown. Everything in writeBatch is now null-guarded;
               // this catch is the last-resort fence so one bad image never kills the writer thread.
               String var4 = var3 == null ? "null" : var3 + "";
               System.err.println("[save] async unload write failed: " + var4 + " (chunk saves continue; the next autosave re-captures)");
            } finally {
               this.pendingRows.addAndGet(-queuedRows);
            }
         });
      }
   }

   public void awaitWriter(long var1) {
      if (this.writer != null) {
         long var3 = System.currentTimeMillis();
         boolean warned = false;

         while (this.writerBusy.get() && System.currentTimeMillis() - var3 < var1) {
            try {
               Thread.sleep(5L);
            } catch (InterruptedException var8) {
               break;
            }
         }
         if (this.writerBusy.get()) {
            System.err.println("[save] WARNING writer await timed out after " + var1 + "ms (pending="
               + this.pendingRows.get() + " rows) - proceeding");
            warned = true;
         }

         try {
            this.writer.shutdown();
            if (!this.writer.awaitTermination(Math.max(1L, var1), TimeUnit.MILLISECONDS) && !warned) {
               System.err.println("[save] WARNING writer await timed out after " + var1 + "ms (pending="
                  + this.pendingRows.get() + " rows) - proceeding");
            }
         } catch (Exception var7) {
         }

         this.writer = null;

         try {
            if (this.writerDb != null) {
               this.writerDb.close();
            }
         } catch (Exception var6) {
         }

         this.writerDb = null;
      }
   }

   public static final class ChunkExtras {
      public final BitSet placed;
      public final List<int[]> ghosts;
      public final short[] shapeData;
      public final byte[] fracHeight;

      ChunkExtras(BitSet var1, List<int[]> var2, short[] var3, byte[] var4) {
         this.placed = var1;
         this.ghosts = var2;
         this.shapeData = var3;
         this.fracHeight = var4;
      }
   }

   private static final class ChunkImage {
      final long seed;
      final int cx;
      final int cz;
      final byte[] raw;
      final byte[] placed;
      final byte[] ghosts;
      final byte[] shapes;
      final byte[] heights;
      final long version;
      final Chunk live;

      ChunkImage(long var1, int var3, int var4, byte[] var5, byte[] var6, byte[] var7, byte[] var8, byte[] var9, long var10, Chunk var12) {
         this.seed = var1;
         this.cx = var3;
         this.cz = var4;
         this.raw = var5;
         this.placed = var6;
         this.ghosts = var7;
         this.shapes = var8;
         this.heights = var9;
         this.version = var10;
         this.live = var12;
      }
   }

   public static final class MachineRow {
      public final int x;
      public final int y;
      public final int z;
      public final String inKey;
      public final int inCount;
      public final String outKey;
      public final int outCount;
      public final int progress;

      public MachineRow(int var1, int var2, int var3, String var4, int var5, String var6, int var7, int var8) {
         this.x = var1;
         this.y = var2;
         this.z = var3;
         this.inKey = var4 == null ? "" : var4;
         this.inCount = var5;
         this.outKey = var6 == null ? "" : var6;
         this.outCount = var7;
         this.progress = var8;
      }
   }
}
