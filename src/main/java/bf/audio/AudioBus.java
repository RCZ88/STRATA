package bf.audio;

import bf.game.Blocks;
import bf.world.World;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ThreadLocalRandom;

public final class AudioBus {
   private final Map<String, AudioBus.SoundKind> kinds = new HashMap<>();
   private AudioBus.Backend backend = new AudioBus.SilentBackend();
   public boolean debug;
   public volatile float masterGain = 1.0F;
   /** R14 B3: per-category faders, consumed by play()/setWeatherAmbient().
   *  1.0 = unity; the sliders in the audio settings own these. */
   public volatile float sfxGain = 1.0F;
   public volatile float ambientGain = 1.0F;
   public volatile float uiGain = 1.0F;
   /** last gain dispatched (audio regression evidence, never fabricated). */
   public volatile float lastDispatchGain;
   public volatile String lastDispatchCategory;
   public int dispatched;
   private final HashMap<Long, Long> waterSfxBucketCd = new HashMap<>();
   private final ArrayDeque<Long> waterVoiceTimes = new ArrayDeque<>();
   public int waterSfxDropped;
   public double listenerX;
   public double listenerY;
   public double listenerZ;
   public boolean underwaterListener;
   public float[] ambientMix = new float[4];

   public void setBackend(AudioBus.Backend var1) {
      if (var1 != null) {
         this.backend = var1;
      }
   }

   public AudioBus.Backend backend() {
      return this.backend;
   }

   /** R14 B3: clip-name -> fader category (the settings consumers).
   *  ui_* / hotbar_switch / inventory_click = UI; rain/weather/ambient loops
   *  = AMBIENT; everything else = SFX (the game ships no music system, so
   *  no fake music fader - tracked in the register as blocked). */
   public float categoryGain(String clip) {
      String c = clip == null ? "" : clip.toLowerCase();
      if (c.startsWith("ui_") || c.equals("hotbar_switch") || c.equals("inventory_click")
          || c.equals("ui_click")) {
         return uiGain;
      }
      if (c.startsWith("rain") || c.startsWith("weather") || c.startsWith("ambient")
          || c.contains("drip")) {
         return ambientGain;
      }
      return sfxGain;
   }

   public String categoryOf(String clip) {
      String c = clip == null ? "" : clip.toLowerCase();
      if (c.startsWith("ui_") || c.equals("hotbar_switch") || c.equals("inventory_click")
          || c.equals("ui_click")) {
         return "ui";
      }
      if (c.startsWith("rain") || c.startsWith("weather") || c.startsWith("ambient")
          || c.contains("drip")) {
         return "ambient";
      }
      return "sfx";
   }

   public void setWeatherAmbient(float var1, float var2) {
      float var3 = Math.max(0.0F, Math.min(1.0F, Math.max(var1, var2 * 0.7F)));
      if (var3 <= 0.005F) {
         this.backend.setWeatherLoop(null, 0.0F);
      } else {
         this.backend.setWeatherLoop("rain_loop", var3 * 0.55F * this.ambientGain);
      }
   }

   public int eventsPlayed() {
      return this.dispatched;
   }

   public void register(String var1, String... var2) {
      this.kinds.put(var1, new AudioBus.SoundKind(var2));
   }

   public void play(World var1, String var2, double var3, double var5, double var7) {
      this.play(var1, var2, var3, var5, var7, 1.0F);
   }

   // R20.2 (strata.sfx.v2 telemetry): a rolling 1-second VOICE WINDOW -
   // plays dispatched inside the window (the audible voice load) with the
   // peak, so the showcase HUD + the battery can read the voice budget.
   private long r20voiceWindowStart;
   private int r20voicesThisWindow;
   public int r20voicesPeak;

   public int voices() {
      return this.r20voicesThisWindow;
   }

   public int voicesPeak() {
      return this.r20voicesPeak;
   }

   private void r20CountVoice(String clip) {
      long now = System.currentTimeMillis();
      if (now - this.r20voiceWindowStart >= 1000L) {
         this.r20voiceWindowStart = now;
         this.r20voicesPeak = Math.max(this.r20voicesPeak, this.r20voicesThisWindow);
         this.r20voicesThisWindow = 0;
      }

      this.r20voicesThisWindow++;
      bf.audio.SfxV2.ensureLoaded();
      if (bf.audio.SfxV2.recipe(clip) != null) {
         bf.audio.SfxV2.voicesUsed = this.r20voicesThisWindow;
         bf.audio.SfxV2.peakVoices = Math.max(bf.audio.SfxV2.peakVoices, this.r20voicesThisWindow);
      }
   }

   public void play(World var1, String var2, double var3, double var5, double var7, float var9) {
      play(var1, var2, var3, var5, var7, var9, 1.0F);
   }

   /**
    * R25 (R24 W-E, handoff §5/§8): the rate-carrying dispatch - the playback
    * rate multiplier scales the natural per-cue pitch jitter (the parry
    * chime law is 1 + 0.04 x refineRank; rate 1.0 = the legacy behavior
    * bit-identical). Every other caller stays on the 6-arg overload.
    */
   public void play(World var1, String var2, double var3, double var5, double var7, float var9, float rateMultiplier) {
      // R23 W6 (A6 feel probe, BUILD ONLY): audio site - a gameplay cue
      // dispatched (pre gate; the water-gate below is part of the feel).
      if (bf.debug.FeelProbe.ENABLED) {
         bf.debug.FeelProbe.noteAudio(System.nanoTime(),
            bf.debug.FeelProbe.slot(var2), var9);
      }
      if (!isWaterEvent(var2) || this.waterSfxAllowed(var2, var3, var5, var7)) {
         AudioBus.SoundKind var10 = this.kinds.get(var2);
         String var11 = var2;
         if (var10 != null && var10.clips.length > 0) {
            if (var10.clips.length > 1 && var10.clips[var10.next % var10.clips.length].equals(var10.last)) {
               var10.next++;
            }

            var11 = var10.clips[var10.next++ % var10.clips.length];
            var10.last = var11;
         }

         Acoustics.ReverbProbe var12 = Acoustics.probe(var1, var3, var5, var7, this.listenerX, this.listenerY, this.listenerZ);
         boolean var13 = this.underwaterListener;
         float var14 = (0.92F + (float)ThreadLocalRandom.current().nextDouble() * 0.16F)
            * Math.max(0.1F, rateMultiplier);
         float var15 = 0.9F + (float)ThreadLocalRandom.current().nextDouble() * 0.2F;
         if (var13) {
            var14 *= 0.82F;
            var15 *= 0.55F;
         }

         var15 *= var9;
         var15 *= this.categoryGain(var2);
         this.lastDispatchGain = var15;
         this.lastDispatchCategory = this.categoryOf(var2);
         Double var16 = var12.directBlocked ? var12.centroidX : null;
         Double var17 = var12.directBlocked ? var12.centroidY : null;
         Double var18 = var12.directBlocked ? var12.centroidZ : null;
         this.dispatched++;
         this.r20CountVoice(var11);
         this.backend.play(var11, var3, var5, var7, var14, var15, var12.directOcclusion, var12.slot, var16, var17, var18, var13);
      }
   }

   private static boolean isWaterEvent(String var0) {
      String var1 = var0 == null ? "" : var0.toLowerCase();
      return var1.contains("splash") || var1.contains("footstep_water") || var1.equals("water");
   }

   // R19 W3: single-owner surface-crossing audio duck (A7's ruling: A7 raises
   // consumeAudioDuckRequest, the AUDIO BUS executes it — never double-duck).
   private float duckRemainingSec;
   private float duckAmount01;

   /** amount01 = 0..1 gain reduction, durationMs = recovery time. */
   public void duck(float var1, float var2) {
      if (!(var1 < 0.05F) && !(var1 > 1.0F) && !(var2 <= 0.0F)) {
         this.duckAmount01 = Math.max(this.duckAmount01, var1);
         this.duckRemainingSec = Math.max(this.duckRemainingSec, var2 / 1000.0F);
      }
   }

   private boolean waterSfxAllowed(String var1, double var2, double var4, double var6) {
      long var8 = System.currentTimeMillis();
      long var10 = (long)Math.floor(var2 / 8.0) << 40 ^ (long)Math.floor(var4 / 8.0) << 20 ^ (long)Math.floor(var6 / 8.0);
      Long var12 = this.waterSfxBucketCd.get(var10);
      if (var12 != null && var8 - var12 < 350L) {
         this.waterSfxDropped++;
         return false;
      } else {
         while (!this.waterVoiceTimes.isEmpty() && var8 - this.waterVoiceTimes.peekFirst() > 350L) {
            this.waterVoiceTimes.pollFirst();
         }

         if (this.waterVoiceTimes.size() >= 3) {
            this.waterSfxDropped++;
            return false;
         } else {
            this.waterSfxBucketCd.put(var10, var8);
            this.waterVoiceTimes.addLast(var8);
            return true;
         }
      }
   }

   public void updateListener(World var1, double var2, double var4, double var6) {
      this.listenerX = var2;
      this.listenerY = var4;
      this.listenerZ = var6;
      this.backend.updateListener(var2, var4, var6);
      // R19 W3: the single-owner audio duck (A7 raises a one-shot request;
      // the bus executes it). Linear recovery; masterGain itself untouched.
      float varDuck = 1.0F;
      if (this.duckRemainingSec > 0.0F) {
         this.duckRemainingSec -= 0.05F; // updateListener runs at 20 TPS
         varDuck = 1.0F - this.duckAmount01;
      } else {
         this.duckAmount01 = 0.0F;
      }

      this.backend.setMaster(this.masterGain * varDuck);
      int var8 = (int)Math.floor(var2);
      int var9 = (int)Math.floor(var4);
      int var10 = (int)Math.floor(var6);
      int var11 = var1.getBlock(var8, var9, var10);
      this.underwaterListener = var11 > 0 && Blocks.liquid(var11);
      int var12 = var1.getSky(var8, var9 + 1, var10);
      boolean var13 = var12 >= 12;
      this.ambientMix[0] = var13 ? 1.0F : 0.0F;
      this.ambientMix[1] = !var13 && var9 > 40 ? 1.0F : 0.0F;
      this.ambientMix[2] = var9 < 40 ? 1.0F : 0.0F;
      this.ambientMix[3] = var9 < 30 ? 0.6F : 0.0F;
   }

   public float waterRush(World var1) {
      float var2 = 0.0F;
      int var3 = (int)Math.floor(this.listenerX);
      int var4 = (int)Math.floor(this.listenerY);
      int var5 = (int)Math.floor(this.listenerZ);

      for (byte var6 = -4; var6 <= 4; var6 += 2) {
         for (byte var7 = -3; var7 <= 3; var7 += 2) {
            for (byte var8 = -4; var8 <= 4; var8 += 2) {
               float var9 = var1.fluid.getFlowSpeed(var3 + var6, var4 + var7, var5 + var8);
               var2 = Math.max(var2, var9);
            }
         }
      }

      return Math.min(1.0F, var2 / 7.0F);
   }

   public List<String> debugLines(World var1) {
      ArrayList var2 = new ArrayList<>(Acoustics.debugReport(var1, this.listenerX, this.listenerY, this.listenerZ));
      var2.add("  bus: eventsPlayed=" + this.eventsPlayed() + " kinds=" + this.kinds.size() + " underwater=" + this.underwaterListener);
      var2.add("  water rush=" + String.format("%.2f", this.waterRush(var1)));
      var2.add("  ambient: wind=" + this.ambientMix[0] + " room=" + this.ambientMix[1] + " drone=" + this.ambientMix[2] + " drips=" + this.ambientMix[3]);
      return var2;
   }

   public interface Backend {
      void play(
         String var1,
         double var2,
         double var4,
         double var6,
         float var8,
         float var9,
         float var10,
         int var11,
         Double var12,
         Double var13,
         Double var14,
         boolean var15
      );

      default void updateListener(double var1, double var3, double var5) {
      }

      default void setMaster(float var1) {
      }

      /** v5.6.2: looping weather ambience (null id = stop). Default = silent. */
      default void setWeatherLoop(String var1, float var2) {
      }
   }

   public static final class SilentBackend implements AudioBus.Backend {
      public int played;

      @Override
      public void play(
         String var1,
         double var2,
         double var4,
         double var6,
         float var8,
         float var9,
         float var10,
         int var11,
         Double var12,
         Double var13,
         Double var14,
         boolean var15
      ) {
         this.played++;
      }
   }

   private static final class SoundKind {
      final String[] clips;
      int next;
      String last;

      SoundKind(String... var1) {
         this.clips = var1;
      }
   }
}
