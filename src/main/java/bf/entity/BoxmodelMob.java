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

    /** Live blended pose map the renderer + socket queries read. Persistent. */
    public final Map<String, float[]> livePose = new HashMap<>();
    /** Scratch clip-evaluation maps (reused every frame). */
    private final Map<String, float[]> primaryPose = new HashMap<>();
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

    private java.util.Set<String> myBones() {
        return BONES_BY_MODEL.getOrDefault(modelKey(), EMPTY_BONES);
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
        // exponential blend into the persistent live pose (crossfade)
        java.util.Set<String> boneSet = myBones();
        if (!boneSet.isEmpty()) {
            float k = 1f - (float) Math.exp(-dt * 12f);
            for (String bone : boneSet) {
                float[] tgt = primaryPose.get(bone);        // null = neutral rest
                float[] live = livePose.computeIfAbsent(bone, b -> new float[6]);
                for (int i = 0; i < 6; i++) {
                    float tv = tgt == null ? 0f : tgt[i];
                    live[i] += (tv - live[i]) * k;
                }
            }
        }
        return livePose;
    }
}
