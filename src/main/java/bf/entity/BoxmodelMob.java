package bf.entity;

import bf.util.Rng;
import bf.world.World;

import java.util.HashMap;
import java.util.Map;

/**
 * STRATA Phase 7: shared base for posed DesignBridge boxmodel MOBS.
 *
 * Generalizes Valkor's Phase 6 animation contract (clips bound at boot,
 * zero-GC scratch pose maps, exponential crossfade into a persistent live
 * pose) to the Wave 2/3 mobs:
 *  - gloom_stalker ("weld_hound" export): idle / lunge_slash / light_flinch,
 *    LIGHT-FLINCH gameplay coupling (a lit floodlight cone staggers it);
 *  - iron_colossus ("untitled_model_2ce3" export): idle / seismic_slam /
 *    thermal_overdrive / stagger_kneel, thermal emissive core;
 *  - feral_automaton (Wave 3): idle_twitch / walk_limp / arc_jab with dual
 *    thermal+voltage emissives;
 *  - untitled_45a1 (Wave 3): clipless rest-pose ambient critter.
 *
 * Phase 8 FIX (latent Phase 7 bug): boundClips used to be ONE shared static
 * on this base class - every subclass's bindModel(...) overwrote it, so only
 * the LAST-bound mob owned its clips and every other mob silently fell back
 * to the neutral rest pose. The registry is now keyed by MODEL KEY so each
 * mob class resolves its own clip set through modelKey().
 *
 * Subclasses pick the primary clip per tick state (see {@link #primaryClip});
 * the blended result accumulates exponentially into {@link #livePose}
 * (k = 1 - e^(-12 dt)) so every clip transition crossfades - no snapping.
 */
public abstract class BoxmodelMob extends Mob {

    /** Parsed clips per MODEL KEY (bound once by boot callers via bindModel). */
    private static final Map<String, Map<String, bf.gfx.DesignBridge.Clip>> CLIPS_BY_MODEL = new HashMap<>();
    /** Bone-name sets per MODEL KEY (blend union). */
    private static final Map<String, java.util.Set<String>> BONES_BY_MODEL = new HashMap<>();
    private static final java.util.Set<String> EMPTY_BONES = java.util.Set.of();

    /** Live blended pose map the renderer + socket queries read. Persistent.
     *  G5.2a: holds the TOTAL pose = clip-blend + procedural + look-at offsets. */
    public final Map<String, float[]> livePose = new HashMap<>();
    /** Scratch clip-evaluation maps (reused every frame). */
    private final Map<String, float[]> primaryPose = new HashMap<>();
    /** Persistent clip-only blend state (offsets are NOT folded in here). */
    private final Map<String, float[]> clipLive = new HashMap<>();
    /** Per-frame procedural + look-at offsets (recomputed, never accumulate). */
    private final Map<String, float[]> offsets = new HashMap<>();
    protected String activeClip = "";
    protected float clipTime;

    protected BoxmodelMob(Kind kind, double x, double y, double z, Rng rng) {
        super(kind, x, y, z, rng);
    }

    /** Binds the parsed model for EVERY mob class that uses its key (the
     *  registry is keyed by model key - no more shared-static clobbering). */
    public static void bindModel(bf.gfx.DesignBridge.Model model) {
        if (model == null) return;
        CLIPS_BY_MODEL.put(model.key, model.clips);
        BONES_BY_MODEL.put(model.key, model.bones.keySet());
    }

    /** Boot-gate query: is a model with this key bound? */
    public static boolean bindOk(String modelKey) {
        return CLIPS_BY_MODEL.containsKey(modelKey);
    }

    /** Boot-gate query: does this key have live clips (clipless models OK). */
    public static boolean clipsBound(String modelKey) {
        Map<String, bf.gfx.DesignBridge.Clip> c = CLIPS_BY_MODEL.get(modelKey);
        return c != null && !c.isEmpty();
    }

    /** Model registry key (file stem). */
    public abstract String modelKey();

    /** Per-kind render scale (authored voxel bounds -> gameplay silhouette). */
    public abstract float renderScale();

    /** Per-kind emissive multiplier (bounded 0.15..6 inside DesignBridge). */
    public float emisMult() { return 1f; }

    /** Movement-synced clip advance speed (charging = fast, idle = slow). */
    protected float clipSpeed() {
        boolean moving = Math.abs(vx) + Math.abs(vz) > 0.02;
        return moving ? 1f : 0.3f;
    }

    /** State-machine primary clip name for this tick. */
    protected abstract String primaryClip();

    /** G5.2: in-world scale multiplier (anchor bosses override; AABB + HUD scale). */
    public float worldScale() { return 1f; }

    // ------------------------------------------------------------- G5.2a animator
    /** Accumulated stride phase (radians) for the procedural locomotion fallback. */
    private float stridePhase;
    /** Smoothed clamped head look-at (radians). */
    private float lookYaw, lookPitch;
    /** Look-at clamps: yaw +-55 deg, pitch +-30 deg (the spec contract). */
    public static final float LOOK_YAW_LIMIT = (float) Math.toRadians(55);
    public static final float LOOK_PITCH_LIMIT = (float) Math.toRadians(30);

    private java.util.Set<String> myBones() {
        return BONES_BY_MODEL.getOrDefault(modelKey(), EMPTY_BONES);
    }

    private static boolean boneIs(String name, String... frags) {
        String n = name.toLowerCase();
        for (String f : frags) if (n.contains(f)) return true;
        return false;
    }

    /** Wrap to [-PI, PI]. */
    private static float wrapAngle(float a) {
        while (a > Math.PI) a -= 2f * (float) Math.PI;
        while (a < -Math.PI) a += 2f * (float) Math.PI;
        return a;
    }

    /** Live pose per render frame, fully clip-driven with clean blending. */
    public Map<String, float[]> pose(float dt) {
        Map<String, bf.gfx.DesignBridge.Clip> clips = CLIPS_BY_MODEL.get(modelKey());
        String primary = primaryClip();
        if (!primary.equals(activeClip)) { activeClip = primary; clipTime = 0f; }
        bf.gfx.DesignBridge.Clip pc = clips == null ? null : clips.get(activeClip);
        if (pc != null) clipTime += dt * clipSpeed();
        primaryPose.clear();
        if (pc != null) bf.gfx.DesignBridge.evalClip(pc, clipTime, primaryPose);
        // exponential blend into the persistent CLIP state (crossfade)
        java.util.Set<String> boneSet = myBones();
        offsets.clear();                       // G5.2a: offsets recomputed per frame
        if (!boneSet.isEmpty()) {
            float k = 1f - (float) Math.exp(-dt * 12f);
            for (String bone : boneSet) {
                float[] tgt = primaryPose.get(bone);        // null = neutral rest
                float[] cl = clipLive.computeIfAbsent(bone, b -> new float[6]);
                for (int i = 0; i < 6; i++) {
                    float tv = tgt == null ? 0f : tgt[i];
                    cl[i] += (tv - cl[i]) * k;
                }
            }
        }
        applyProceduralLocomotion(dt, boneSet, pc);
        applyLookAt(dt, boneSet);
        // publish the TOTAL pose: clip blend + procedural + look-at offsets
        for (String bone : boneSet) {
            float[] cl = clipLive.get(bone);
            if (cl == null) continue;
            float[] off = offsets.get(bone);
            float[] live = livePose.computeIfAbsent(bone, b -> new float[6]);
            for (int i = 0; i < 6; i++) live[i] = cl[i] + (off == null ? 0f : off[i]);
        }
        return livePose;
    }

    /**
     * G5.2a PROCEDURAL STRIDE FALLBACK: even models missing explicit walk
     * tracks get moving limbs. When the mob is moving AND the active clip
     * does not animate any leg bone, legs swing procedurally (alternating
     * phase) and the body bobs at stride frequency - fully deterministic
     * (a pure function of accumulated stride phase).
     */
    private void applyProceduralLocomotion(float dt, java.util.Set<String> boneSet, bf.gfx.DesignBridge.Clip pc) {
        boolean moving = Math.abs(vx) + Math.abs(vz) > 0.05;
        if (!moving) { stridePhase *= 0.9f; return; }
        stridePhase += dt * 7.0f;
        // does the clip itself animate legs? then authored keys own the limbs
        boolean clipOwnsLegs = false;
        if (pc != null)
            for (bf.gfx.DesignBridge.Track t : pc.tracks.values())
                if (boneIs(t.bone, "leg")) { clipOwnsLegs = true; break; }
        if (clipOwnsLegs || boneSet.isEmpty()) return;
        float swing = (float) Math.sin(stridePhase) * 9f;   // +-9 deg
        int legIdx = 0;
        for (String bone : boneSet) {
            if (!boneIs(bone, "leg")) continue;
            off(bone)[0] = (legIdx++ % 2 == 0 ? swing : -swing);   // alternate legs
        }
        // body bob: lowest at contact, highest with straight legs
        float bob = (1f - (float) Math.abs(Math.cos(stridePhase))) * 0.5f;
        for (String bone : boneSet) {
            if (!boneIs(bone, "body", "torso", "pelvis")) continue;
            off(bone)[5] = -bob;   // ty in voxels (down at contact)
        }
    }

    /** Offset scratch for a bone (offsets are rewritten per frame). */
    private float[] off(String bone) {
        return offsets.computeIfAbsent(bone, b -> new float[6]);
    }

    /**
     * G5.2a CLAMPED HEAD LOOK-AT: the head track aims at the last-seen player
     * position, yaw clamped to +-55 deg and pitch to +-30 deg relative to the
     * body heading, smoothed with the same exponential ease as the pose blend.
     */
    private void applyLookAt(float dt, java.util.Set<String> boneSet) {
        boolean anyHead = false;
        for (String bone : boneSet) if (boneIs(bone, "head")) { anyHead = true; break; }
        if (!anyHead || !playerSeen) return;
        double dx = lookX - x, dy = (lookY + 1.6) - (y + 1.0), dz = lookZ - z;
        float wantYaw = (float) Math.atan2(dx, -dz);          // Mob yaw convention
        float relYaw = wrapAngle(wantYaw - yaw);
        float targetYaw = Math.max(-LOOK_YAW_LIMIT, Math.min(LOOK_YAW_LIMIT, relYaw));
        double horiz = Math.max(0.05, Math.sqrt(dx * dx + dz * dz));
        float wantPitch = (float) Math.atan2(dy, horiz);
        float targetPitch = Math.max(-LOOK_PITCH_LIMIT, Math.min(LOOK_PITCH_LIMIT, wantPitch));
        float k = 1f - (float) Math.exp(-dt * 10f);
        lookYaw += (targetYaw - lookYaw) * k;
        lookPitch += (targetPitch - lookPitch) * k;
        float yawDeg = (float) Math.toDegrees(lookYaw);
        float pitchDeg = (float) Math.toDegrees(lookPitch);
        for (String bone : boneSet) {
            if (!boneIs(bone, "head")) continue;
            float[] o = off(bone);
            o[1] = yawDeg;    // ry: world-facing head yaw
            o[0] = pitchDeg;  // rx: engine convention - positive rx pitches UP
        }
    }
}
