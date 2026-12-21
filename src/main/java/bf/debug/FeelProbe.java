package bf.debug;

import java.io.IOException;
import java.io.OutputStream;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;

/**
 * R23 W6 (A6 FEEL PROBE): a fixed-capacity, zero-allocation recorder at the
 * twelve feel sites, BUILD ONLY - no tuning, no consumption; the baseline
 * table is ROUND 4's deliverable. The discipline is the observe module's
 * (bf.debug.Observe) five-rule Law 7 contract:
 *
 *   1. OFF BY DEFAULT: ENABLED is false; every hook is ONE predictable
 *      branch that falls straight through when disabled.
 *   2. ZERO ALLOCATION on the hot path: all rings are PREALLOCATED parallel
 *      primitive arrays (fixed capacity, oldest-record overwrite); the
 *      serialization buffer exists from class init. Strings are never built
 *      at record time - the probe stores the references the sites already
 *      hold (clip/cue keys) or pre-hashed ids.
 *   3. SINGLE PREDICTABLE BRANCH per site (JIT-inlinable, never-taken path
 *      costs one test).
 *   4. FIXED CAPACITY: every lane is CAPACITY records; an overflowing lane
 *      overwrites the oldest slot (count keeps climbing so a flush report
 *      can say "overflowed" honestly - never silently dropped-counter).
 *   5. SERIALIZATION ONLY ON FLUSH: nothing touches the disk until
 *      flush(dir) runs (the gate / scene-runner exit path).
 *
 * THE TWELVE SITES (one record call each; see Main / PlayerActions / Combat
 * / MobManager / Player / AudioBus / AnimRuntime / GameState / CombatClock
 * for the call points - each marked "R23 W6"):
 *   input          - InputController: the accepted action request
 *   action-start   - PlayerActions: an FSM action ACCEPTED (age 0)
 *   active-frame   - PlayerActions: the def's active window entered
 *   hit-resolve    - Combat.resolveHit: post-hit geometry result
 *   damage         - MobManager.playerHit: the central player-damage hook
 *   poise          - Player: poise crossed a threshold (break/recover)
 *   stamina        - Player: a stamina spend / refusal
 *   audio          - AudioBus: a gameplay cue fired
 *   pose           - AnimRuntime: the active clip + cursor (pose lane)
 *   camera         - GameState: trauma add (pre-integrate)
 *   hitstop        - CombatClock: a hit-stop armed (presentation only)
 *   (the twelfth lane, frame-boundary timing, is Observe's own lane and is
 *    not duplicated here - one probe owner per site, no second dispatcher)
 *
 * Round 4 reads flush() output to build the feel baseline table. No gate
 * consumes this yet by design (BUILD ONLY).
 */
public final class FeelProbe {
   public static final boolean ENABLED = false;
   public static final int CAPACITY = 4096;
   public static final int LANES = 11;

   // lane ids (the flush report names them)
   static final int L_INPUT = 0, L_ACTION_START = 1, L_ACTIVE_FRAME = 2,
      L_HIT_RESOLVE = 3, L_DAMAGE = 4, L_POISE = 5, L_STAMINA = 6,
      L_AUDIO = 7, L_POSE = 8, L_CAMERA = 9, L_HITSTOP = 10;

   // preallocated parallel rings: [lane] = {tick, a, b, c, head, count}
   static final long[] tick = new long[CAPACITY];
   static final int[] lane = new int[CAPACITY];
   static final float[] a = new float[CAPACITY];
   static final float[] b = new float[CAPACITY];
   static final float[] c = new float[CAPACITY];
   // fixed string reference table: sites may pre-register keys at boot
   // (off the hot path) and record the SLOT; no per-frame hashing, no alloc.
   static final String[] refTable = new String[256];
   static int refCount;
   static final int[] refSlot = new int[CAPACITY];
   static int head;
   static long count;
   static final long[] laneCount = new long[LANES];

   /** Boot-time (off hot path) slot registration for a clip/cue/action key. */
   public static synchronized int slot(String key) {
      if (key == null) return -1;
      for (int i = 0; i < refCount; i++) {
         if (refTable[i].equals(key)) return i;
      }
      if (refCount >= refTable.length) return -1;
      refTable[refCount] = key;
      return refCount++;
   }

   /** The ONE record path: fixed slot overwrite, no allocation, one branch
    * at each call site via the ENABLED guard the caller checks (or the JIT
    * hoists). Stores (lane, tick, 3 floats, 1 ref-slot). */
   static void record(int ln, long t, float fa, float fb, float fc, int slotRef) {
      int idx = head;
      tick[idx] = t;
      lane[idx] = ln;
      a[idx] = fa;
      b[idx] = fb;
      c[idx] = fc;
      refSlot[idx] = slotRef;
      head = (idx + 1) % CAPACITY;
      count++;
      laneCount[ln]++;
   }

   // ---- the twelve site hooks (public, one branch each) ------------------
   public static void noteInput(long t, int actionSlot, float arg) {
      if (ENABLED) record(L_INPUT, t, actionSlot, arg, 0f, -1);
   }

   public static void noteActionStart(long t, int stateOrdinal, int weaponSlot) {
      if (ENABLED) record(L_ACTION_START, t, stateOrdinal, weaponSlot, 0f, -1);
   }

   public static void noteActiveFrame(long t, int defSlot, float elapsedMs) {
      if (ENABLED) record(L_ACTIVE_FRAME, t, defSlot, elapsedMs, 0f, -1);
   }

   public static void noteHitResolve(long t, int defSlot, float dist, float poiseDmg) {
      if (ENABLED) record(L_HIT_RESOLVE, t, defSlot, dist, poiseDmg, -1);
   }

   public static void noteDamage(long t, float amount, float fromDirX, float fromDirZ) {
      if (ENABLED) record(L_DAMAGE, t, amount, fromDirX, fromDirZ, -1);
   }

   public static void notePoise(long t, float cur, float max) {
      if (ENABLED) record(L_POISE, t, cur, max, 0f, -1);
   }

   public static void noteStamina(long t, float cur, float spent) {
      if (ENABLED) record(L_STAMINA, t, cur, spent, 0f, -1);
   }

   public static void noteAudio(long t, int cueSlot, float gain) {
      if (ENABLED) record(L_AUDIO, t, cueSlot, gain, 0f, -1);
   }

   public static void notePose(long t, int clipSlot, float cursorMs) {
      if (ENABLED) record(L_POSE, t, clipSlot, cursorMs, 0f, -1);
   }

   public static void noteCamera(long t, float traumaAdd, float traumaAfter, float fovKick) {
      if (ENABLED) record(L_CAMERA, t, traumaAdd, traumaAfter, fovKick, -1);
   }

   public static void noteHitstop(long t, float ms) {
      if (ENABLED) record(L_HITSTOP, t, ms, 0f, 0f, -1);
   }

   // ---- flush (the gate / scene exit path; never the hot path) -----------
   public static final String[] LANE_NAMES = {
      "input", "action-start", "active-frame", "hit-resolve", "damage",
      "poise", "stamina", "audio", "pose", "camera", "hitstop"
   };

   public static void flush(Path dir) throws IOException {
      Files.createDirectories(dir);
      StringBuilder sb = new StringBuilder(64 * 1024);
      sb.append("{\"note\":\"R23 W6 feel probe (BUILD ONLY - Round 4 builds the baseline table)\",");
      sb.append("\"capacity\":").append(CAPACITY);
      sb.append(",\"records\":").append(count);
      sb.append(",\"overflowed\":").append(count > CAPACITY);
      sb.append(",\"laneCounts\":{");
      for (int i = 0; i < LANES; i++) {
         if (i > 0) sb.append(',');
         sb.append('"').append(LANE_NAMES[i]).append("\":").append(laneCount[i]);
      }
      sb.append("},\"refs\":[");
      for (int i = 0; i < refCount; i++) {
         if (i > 0) sb.append(',');
         sb.append('"').append(refTable[i]).append('"');
      }
      sb.append("],\"events\":[");
      int n = (int) Math.min(count, CAPACITY);
      for (int k = 0; k < n; k++) {
         int idx = (count <= CAPACITY) ? k : (head + k) % CAPACITY;
         if (k > 0) sb.append(',');
         sb.append("{\"t\":").append(tick[idx])
            .append(",\"lane\":\"").append(LANE_NAMES[lane[idx]])
            .append("\",\"a\":").append(a[idx])
            .append(",\"b\":").append(b[idx])
            .append(",\"c\":").append(c[idx]);
         if (refSlot[idx] >= 0) {
            sb.append(",\"ref\":\"").append(refTable[refSlot[idx]]).append('"');
         }
         sb.append('}');
      }
      sb.append("]}\n");
      try (OutputStream os = Files.newOutputStream(dir.resolve("feel_probe.json"))) {
         os.write(sb.toString().getBytes(StandardCharsets.UTF_8));
      }
   }

   /** test/gate hook: reset the rings (call sites are compile-verified; the
    * smoke check records + flushes + resets without touching the game). */
   static void resetForTest() {
      head = 0;
      count = 0;
      for (int i = 0; i < LANES; i++) laneCount[i] = 0;
   }
}
