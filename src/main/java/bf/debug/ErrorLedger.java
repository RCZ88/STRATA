package bf.debug;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;

/**
 * R20.2 (2026.12.19-4 alignment): the ERROR LEDGER - SYSTEM and SYNTAX/ASSET
 * errors are reported SEPARATELY, never interleaved, so a load log can never
 * hide a broken engine behind a list of art problems (or vice versa).
 *
 * SYSTEM (the engine is unhealthy - a fix is mandatory before anything can be
 * trusted): missing/corrupt stamp template, loader crash, unclosed bundle,
 * determinism mismatch, a flora doc colliding with a landmark name (the
 * routing law), a structure/flora-name misroute.
 *
 * ASSET (the asset violates its contract - the art side fixes the named
 * field, the engine keeps running without the asset): missing block-id
 * mapping (unresolved material), over-budget FLORA_MESH species (>400 tris /
 * 15,600 floats per instance), over-budget VFX bank, audio clipping
 * telemetry warnings.
 *
 * Boot loaders append through the static API (headless-safe, no GL); the
 * console /errors and the HeadlessTest battery read the two lists. The ledger
 * is intentionally global-static like the other boot observability channels
 * (Observe, KitBudgetProbe counters) and is cleared by HeadlessTest between
 * boots.
 */
public final class ErrorLedger {
   public enum Kind { SYSTEM, ASSET }

   public static final class Entry {
      public final Kind kind;
      public final String channel;   // e.g. "structures", "flora", "vfx", "sfx"
      public final String key;       // the asset / template name
      public final String reason;    // one line, actionable, names the fix

      Entry(Kind kind, String channel, String key, String reason) {
         this.kind = kind;
         this.channel = channel;
         this.key = key;
         this.reason = reason;
      }

      @Override
      public String toString() {
         return "[" + kind + "/" + channel + "] " + key + ": " + reason;
      }
   }

   private static final List<Entry> ENTRIES = Collections.synchronizedList(new ArrayList<>());
   private static boolean quiet;

   private ErrorLedger() {
   }

   /** Record an error. Also prints unless silenced (battery batches clean runs). */
   public static void report(Kind kind, String channel, String key, String reason) {
      Entry e = new Entry(kind, channel, key, reason);
      ENTRIES.add(e);
      if (!quiet) {
         (kind == Kind.SYSTEM ? System.err : System.err).println("[ledger:" + kind + "/" + channel + "] " + key + ": " + reason);
      }
   }

   public static void quiet(boolean q) {
      quiet = q;
   }

   public static void clear() {
      ENTRIES.clear();
   }

   public static List<Entry> all() {
      synchronized (ENTRIES) {
         return new ArrayList<>(ENTRIES);
      }
   }

   public static List<Entry> system() {
      return of(Kind.SYSTEM);
   }

   public static List<Entry> asset() {
      return of(Kind.ASSET);
   }

   public static List<Entry> of(Kind kind) {
      List<Entry> out = new ArrayList<>();
      synchronized (ENTRIES) {
         for (Entry e : ENTRIES) {
            if (e.kind == kind) {
               out.add(e);
            }
         }
      }
      return out;
   }

   /** The one-line console summary (used by /errors). */
   public static String summary() {
      int sys = system().size();
      int ast = asset().size();
      return sys + " SYSTEM error(s), " + ast + " ASSET error(s)"
         + (sys > 0 ? " - SYSTEM errors must be fixed before anything else is trusted" : "")
         + (sys == 0 && ast > 0 ? " - engine healthy; the ASSET list names the art fixes" : "");
   }
}
