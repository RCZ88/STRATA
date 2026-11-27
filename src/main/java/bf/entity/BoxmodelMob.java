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
 * pose) to the Wave 2 mobs:
 *  - gloom_stalker ("weld_hound" export): idle / lunge_slash / light_flinch,
 *    LIGHT-FLINCH gameplay coupling (a lit floodlight cone staggers it);
 *  - iron_colossus ("untitled_model_2ce3" export): idle / seismic_slam /
 *    thermal_overdrive / stagger_kneel, thermal emissive core.
 *
 * Subclasses pick the primary clip per tick state (see {@link #primaryClip});
 * the blended result accumulates exponentially into {@link #livePose}
 * (k = 1 - e^(-12 dt)) so every clip transition crossfades - no snapping.
 */
public abstract class BoxmodelMob extends Mob {

    /** Parsed clips (name -> Clip), bound once by Main via bindModel. */
    protected static Map<String, bf.gfx.DesignBridge.Clip> boundClips;
    /** Full bone-name set of the bound model (blend union). */
    protected static java.util.Set<String> boundBones = java.util.Set.of();

    /** Live blended pose map the renderer + socket queries read. Persistent. */
    public final Map<String, float[]> livePose = new HashMap<>();
    /** Scratch clip-evaluation maps (reused every frame). */
    private final Map<String, float[]> primaryPose = new HashMap<>();
    protected String activeClip = "";
    protected float clipTime;

    protected BoxmodelMob(Kind kind, double x, double y, double z, Rng rng) {
        super(kind, x, y, z, rng);
    }

    /** Binds the parsed model for this mob class (call after loadAll()). */
    public static void bindModel(bf.gfx.DesignBridge.Model model) {
        boundClips = model == null ? null : model.clips;
        boundBones = model == null ? java.util.Set.of() : model.bones.keySet();
    }

    /** Boot-gate query: is a parsed model bound? */
    public static boolean bindOk() { return boundClips != null && !boundClips.isEmpty(); }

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

    /** Live pose per render frame, fully clip-driven with clean blending. */
    public Map<String, float[]> pose(float dt) {
        String primary = primaryClip();
        if (!primary.equals(activeClip)) { activeClip = primary; clipTime = 0f; }
        if (boundClips != null && !boundClips.isEmpty()) {
            bf.gfx.DesignBridge.Clip c = boundClips.get(activeClip);
            if (c != null) clipTime += dt * clipSpeed();
        }
        primaryPose.clear();
        bf.gfx.DesignBridge.Clip pc = boundClips == null ? null : boundClips.get(activeClip);
        if (pc != null) bf.gfx.DesignBridge.evalClip(pc, clipTime, primaryPose);
        // exponential blend into the persistent live pose (crossfade)
        if (!boundBones.isEmpty()) {
            float k = 1f - (float) Math.exp(-dt * 12f);
            for (String bone : boundBones) {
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
