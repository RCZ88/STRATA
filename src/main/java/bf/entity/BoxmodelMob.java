package bf.entity;

import bf.gfx.DesignBridge;
import bf.util.Rng;
import java.util.HashMap;
import java.util.Map;
import java.util.Set;

public abstract class BoxmodelMob extends Mob {
   private static final Map<String, Map<String, DesignBridge.Clip>> CLIPS_BY_MODEL = new HashMap<>();
   private static final Map<String, Set<String>> BONES_BY_MODEL = new HashMap<>();
   private static final Set<String> EMPTY_BONES = Set.of();
   public final Map<String, float[]> livePose = new HashMap<>();
   private final Map<String, float[]> primaryPose = new HashMap<>();
   private final Map<String, float[]> clipLive = new HashMap<>();
   private final Map<String, float[]> offsets = new HashMap<>();
   protected String activeClip = "";
   protected float clipTime;
   /** R18 W3: cosmetic-lane clip-event cursor - fires sfx/camera events
    * exactly once per clip activation (and once per loop of a looping
    * clip). Gameplay-lane events (hit/telegraph/window/projectile) are
    * deliberately NOT consumed here: the bespoke machines and
    * MobManager/DangerVolume stay the damage authorities. */
   private String eventClip = "";
   private int eventCursor;
   private float eventLastLoopT = -1.0F;
   /** W1 OBSERVE (Law 7): forced clip for the deterministic scene runner.
    * Null in every ordinary run; pose() consults it behind a single
    * Observe.ENABLED branch, so it costs nothing when observe is off. */
   public volatile String observeForcedClip;
   /** STRATA 1.0 PHASE 6: live sub-part state (vine plates, coolant pipes,
    * dorsal capacitors, mirror petals); null on mobs without a part table. */
   public BossSubPart.PartState[] subparts;
   private float stridePhase;
   private float lookYaw;
   private float lookPitch;
   public static final float LOOK_YAW_LIMIT = (float)Math.toRadians(55.0);
   public static final float LOOK_PITCH_LIMIT = (float)Math.toRadians(30.0);

   protected BoxmodelMob(Mob.Kind var1, double var2, double var4, double var6, Rng var8) {
      super(var1, var2, var4, var6, var8);
   }

   public static void bindModel(DesignBridge.Model var0) {
      if (var0 != null) {
         CLIPS_BY_MODEL.put(var0.key, var0.clips);
         BONES_BY_MODEL.put(var0.key, var0.bones.keySet());
      }
   }

   public static void ensureBound(DesignBridge var0, String var1) {
      if (var0 != null && var1 != null && !CLIPS_BY_MODEL.containsKey(var1)) {
         DesignBridge.Model var2 = var0.model(var1);
         if (var2 != null) {
            CLIPS_BY_MODEL.put(var2.key, var2.clips);
            BONES_BY_MODEL.put(var2.key, var2.bones.keySet());
         }
      }
   }

   public static boolean bindOk(String var0) {
      return CLIPS_BY_MODEL.containsKey(var0);
   }

   public static boolean clipsBound(String var0) {
      Map var1 = CLIPS_BY_MODEL.get(var0);
      return var1 != null && !var1.isEmpty();
   }

   public abstract String modelKey();

   public abstract float renderScale();

   public float emisMult() {
      return 1.0F;
   }

   protected float clipSpeed() {
      boolean var1 = Math.abs(this.vx) + Math.abs(this.vz) > 0.02;
      return var1 ? 1.0F : 0.3F;
   }

   protected abstract String primaryClip();

   @Override
   public float worldScale() {
      return 1.0F;
   }

   private Set<String> myBones() {
      Set<String> var1 = BONES_BY_MODEL.getOrDefault(this.modelKey(), EMPTY_BONES);
      if (var1.isEmpty()) {
         String var2 = DesignBridge.MOB_MODEL_FALLBACK.get(this.modelKey());
         if (var2 != null) {
            var1 = BONES_BY_MODEL.getOrDefault(var2, EMPTY_BONES);
         }
      }

      return var1;
   }

   private static boolean boneIs(String var0, String... var1) {
      String var2 = var0.toLowerCase();

      for (String var6 : var1) {
         if (var2.contains(var6)) {
            return true;
         }
      }

      return false;
   }

   private static float wrapAngle(float var0) {
      while ((double)var0 > Math.PI) {
         var0 -= (float) (Math.PI * 2);
      }

      while ((double)var0 < -Math.PI) {
         var0 += (float) (Math.PI * 2);
      }

      return var0;
   }

   /** R18 W3: the cosmetic-lane consumer. Runs on the RENDER thread with
    * presentation dt (this method is called from pose()). sfx events queue
    * a positional cue on the pendingCue mailbox (drained by MobManager at
    * 20 TPS - bounded latency, no render-thread audio calls); camera events
    * queue trauma. Exactly-once per activation + per loop. */
   private void fireClipCosmeticEvents(DesignBridge.Clip clip) {
      if (clip.events.isEmpty()) {
         return;
      }
      if (!clip.name.equals(this.eventClip)) {
         this.eventClip = clip.name;
         this.eventCursor = 0;
         this.eventLastLoopT = -1.0F;
      }

      float tEff = this.clipTime;
      if (clip.loop && clip.duration > 1.0E-6F) {
         tEff = this.clipTime % clip.duration;
         if (tEff < this.eventLastLoopT) {
            this.eventCursor = 0;
         }

         this.eventLastLoopT = tEff;
      }

      while (this.eventCursor < clip.events.size()
         && (double)tEff >= clip.events.get(this.eventCursor).t) {
         DesignBridge.ClipEvent e = clip.events.get(this.eventCursor++);
         // W1 OBSERVE HOOK B: the ONE recordClipEvent call site. Records every
         // crossed event (cosmetic AND gameplay types) into the preallocated
         // observe ring - one predictable branch, off by default, zero alloc.
         // Without this record a capture can never tell "no events authored"
         // apart from "dispatcher unwired".
         bf.debug.Observe.recordClipEvent(System.identityHashCode(this), e.name, this.age);
         if ("sfx".equals(e.type)) {
            this.queueCue(e.paramS("sfx", e.name), 1.0F);
         } else if ("camera".equals(e.type)) {
            float strength = (float)e.paramD("strength", 0.3);
            this.pendingTrauma = Math.max(this.pendingTrauma, Math.min(0.5F, strength));
         }
      }
   }

   public Map<String, float[]> pose(float var1) {
      Map var6 = CLIPS_BY_MODEL.get(this.modelKey());
      if (var6 == null || var6.isEmpty()) {
         // STRATA 1.0 PHASE 4: fallback-rig mobs animate on their parent rig's
         // clips (bindModel bound the resolved key).
         String varfb = DesignBridge.MOB_MODEL_FALLBACK.get(this.modelKey());
         if (varfb != null) {
            var6 = CLIPS_BY_MODEL.get(varfb);
         }
      }

      String var7 = this.primaryClip();
      // W1 OBSERVE (hook D support): the deterministic scene runner forces a
      // known clip here - single branch, never taken when observe is off.
      if (bf.debug.Observe.ENABLED && this.observeForcedClip != null) {
         var7 = this.observeForcedClip;
      }

      if (!var7.equals(this.activeClip)) {
         this.activeClip = var7;
         this.clipTime = 0.0F;
      }

      DesignBridge.Clip var5 = var6 == null ? null : (DesignBridge.Clip)var6.get(this.activeClip);
      if (var5 != null) {
         this.clipTime = this.clipTime + var1 * this.clipSpeed();
         this.fireClipCosmeticEvents(var5);
      }

      this.primaryPose.clear();
      if (var5 != null) {
         DesignBridge.evalClip(var5, this.clipTime, this.primaryPose);
      }

      Set<String> var9 = this.myBones();
      this.offsets.clear();
      if (!var9.isEmpty()) {
         float var10 = 1.0F - (float)Math.exp((double)(-var1 * 12.0F));

         for (String var12 : var9) {
            float[] var4 = this.primaryPose.get(var12);
            float[] var3 = this.clipLive.computeIfAbsent(var12, var0 -> new float[6]);

            for (int var2 = 0; var2 < 6; var2++) {
               float var13 = var4 == null ? 0.0F : var4[var2];
               var3[var2] += (var13 - var3[var2]) * var10;
            }
         }
      }

      this.applyProceduralLocomotion(var1, var9, var5);
      this.applyLookAt(var1, var9);

      for (String var19 : var9) {
         float[] var20 = this.clipLive.get(var19);
         if (var20 != null) {
            float[] var17 = this.offsets.get(var19);
            float[] var16 = this.livePose.computeIfAbsent(var19, var0 -> new float[6]);

            for (int var15 = 0; var15 < 6; var15++) {
               var16[var15] = var20[var15] + (var17 == null ? 0.0F : var17[var15]);
            }
         }
      }

      return this.livePose;
   }

   private void applyProceduralLocomotion(float var1, Set<String> var2, DesignBridge.Clip var3) {
      boolean var4 = Math.abs(this.vx) + Math.abs(this.vz) > 0.05;
      if (!var4) {
         this.stridePhase *= 0.9F;
      } else {
         this.stridePhase += var1 * 7.0F;
         boolean var6 = false;
         if (var3 != null) {
            for (DesignBridge.Track var8 : var3.tracks.values()) {
               if (boneIs(var8.bone, "leg")) {
                  var6 = true;
                  break;
               }
            }
         }

         if (!var6 && !var2.isEmpty()) {
            float var12 = (float)Math.sin((double)this.stridePhase) * 9.0F;
            int var13 = 0;

            for (String var10 : var2) {
               if (boneIs(var10, "leg")) {
                  this.off(var10)[0] = var13++ % 2 == 0 ? var12 : -var12;
               }
            }

            float var14 = (1.0F - (float)Math.abs(Math.cos((double)this.stridePhase))) * 0.5F;

            for (String var11 : var2) {
               if (boneIs(var11, "body", "torso", "pelvis")) {
                  this.off(var11)[5] = -var14;
               }
            }
         }
      }
   }

   private float[] off(String var1) {
      return this.offsets.computeIfAbsent(var1, var0 -> new float[6]);
   }

   private void applyLookAt(float var1, Set<String> var2) {
      boolean var3 = false;

      for (String var5 : var2) {
         if (boneIs(var5, "head")) {
            var3 = true;
            break;
         }
      }

      if (var3 && this.playerSeen) {
         double var23 = this.lookX - this.x;
         double var6 = this.lookY + 1.6 - (this.y + 1.0);
         double var8 = this.lookZ - this.z;
         float var10 = (float)Math.atan2(var23, -var8);
         float var11 = wrapAngle(var10 - this.yaw);
         float var12 = Math.max(-LOOK_YAW_LIMIT, Math.min(LOOK_YAW_LIMIT, var11));
         double var13 = Math.max(0.05, Math.sqrt(var23 * var23 + var8 * var8));
         float var15 = (float)Math.atan2(var6, var13);
         float var16 = Math.max(-LOOK_PITCH_LIMIT, Math.min(LOOK_PITCH_LIMIT, var15));
         float var17 = 1.0F - (float)Math.exp((double)(-var1 * 10.0F));
         this.lookYaw = this.lookYaw + (var12 - this.lookYaw) * var17;
         this.lookPitch = this.lookPitch + (var16 - this.lookPitch) * var17;
         float var18 = (float)Math.toDegrees((double)this.lookYaw);
         float var19 = (float)Math.toDegrees((double)this.lookPitch);

         for (String var21 : var2) {
            if (boneIs(var21, "head")) {
               float[] var22 = this.off(var21);
               var22[1] = var18;
               var22[0] = var19;
            }
         }
      }
   }
}
