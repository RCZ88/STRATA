package bf.gfx;

/**
 * R33B Ticket 5 - the dirty-subregion GI upload planner (design doc
 * docs/R33B_ENGINE_ROUND_DESIGN.md section 1.1).
 *
 * The R32 renderer re-uploaded the WHOLE 128x256x128 voxel GI volume
 * (vox 4 MB + lit 8 MB + col 16 MB = 28 MB) every time ANY chunk inside the
 * region changed - and the regionDirty path could trigger that up to 6x per
 * frame. This planner turns each dirty chunk into a clamped subregion rect
 * (16x256x16 fully inside, clipped at the region border) whose upload cost
 * is 1/61 of the full volume, and owns the per-frame budget law.
 *
 * Pure JDK, no GL - every rule here is pinned headlessly by R33BChecks
 * before the Renderer consumes it.
 */
public final class GiUploadPlanner {

   public static final int REGION = 128;
   public static final int HEIGHT = 256;
   public static final int CHUNK = 16;

   /** Bytes one full 16x256x16 chunk slab costs across the three volumes:
    * vox 1 B/cell + lit 2 B/cell + col 4 B/cell = 7 B/cell. */
   public static final int SUB_BYTES = CHUNK * HEIGHT * CHUNK * (1 + 2 + 4);

   /** The never-drop budget: at most this many subregion uploads per frame
    * (~1.8 MB) - leftovers stay queued in the dirty sets, never dropped. */
   public static final int MAX_CHUNKS_PER_FRAME = 4;

   /** Kill switch (PERFORMANCE_imrpov.md Ticket 5 rollback): BF_GI_FULLUPLOAD=1
    * restores the R32 full-volume upload on every dirty chunk. */
   public static final boolean FULL_UPLOAD_FORCED =
       "1".equals(System.getenv("BF_GI_FULLUPLOAD"))
       || "true".equals(System.getProperty("strata.gi.fullUpload"));

   /** A clamped subregion rect. x/z offsets are region-relative; w/d in
    * [1,16]. An empty overlap is w<=0 (caller skips). */
   public static final class Rect {
      public final int xOff, zOff, w, d;
      public final int xSkip, zSkip; // chunk-relative origin of the overlap

      Rect(int xOff, int zOff, int w, int d, int xSkip, int zSkip) {
         this.xOff = xOff;
         this.zOff = zOff;
         this.w = w;
         this.d = d;
         this.xSkip = xSkip;
         this.zSkip = zSkip;
      }

      public boolean empty() {
         return this.w <= 0 || this.d <= 0;
      }

      /** Upload byte cost: w * HEIGHT * d cells at 7 B/cell. */
      public long bytes() {
         return empty() ? 0L : (long) this.w * HEIGHT * this.d * (1 + 2 + 4);
      }
   }

   /** The overlap of chunk (cx,cz) with the region window
    * [minX, minX+128) x [minZ, minZ+128), clamped. */
   public static Rect rectFor(int cx, int cz, int minX, int minZ) {
      int cwx = cx * CHUNK;
      int cwz = cz * CHUNK;
      int loX = Math.max(cwx, minX);
      int hiX = Math.min(cwx + CHUNK, minX + REGION);
      int loZ = Math.max(cwz, minZ);
      int hiZ = Math.min(cwz + CHUNK, minZ + REGION);
      if (hiX <= loX || hiZ <= loZ) {
         return new Rect(0, 0, 0, 0, 0, 0);
      }
      return new Rect(loX - minX, loZ - minZ, hiX - loX, hiZ - loZ,
          loX - cwx, loZ - cwz);
   }

   /** True when the chunk's overlap rect is non-empty (the regionContains
    * law, expressed through the same clamping math). */
   public static boolean overlaps(int cx, int cz, int minX, int minZ) {
      return !rectFor(cx, cz, minX, minZ).empty();
   }

   /** Budget law: how many of 'pending' subregions may upload this frame.
    * Always in [0, MAX_CHUNKS_PER_FRAME]. */
   public static int grantThisFrame(int pending) {
      if (pending <= 0) {
         return 0;
      }
      return Math.min(pending, MAX_CHUNKS_PER_FRAME);
   }

   private GiUploadPlanner() {
   }
}
