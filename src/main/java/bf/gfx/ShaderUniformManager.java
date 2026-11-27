package bf.gfx;

import org.joml.Vector3f;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.FloatBuffer;

import static org.lwjgl.opengl.GL45C.*;

/**
 * Shared std140 uniform block (GL uniform buffer, binding = 0) carrying the
 * game-wide state every shading stage reads: chunk terrain, mobs (box), water,
 * the RT compute pass and the post shader. One upload per frame replaces a
 * growing pile of per-program uniforms and lets Phase 2 combat/gloom shaders
 * plug in without new plumbing.
 *
 * std140 layout (block size 80 bytes):
 *   offset  0: float u_time
 *   offset  4: float u_gloomDensity        (Phase 2 hook, zero-init)
 *   offset 16: vec3  u_sunDir              (vec3 is 16-aligned in std140)
 *   offset 28: float u_worldGravity
 *   offset 32: vec4  u_shockwaveOriginTime (Phase 2 hook, zero-init)
 *   offset 48: vec4  u_combatFeedback      (Phase 2 hook, zero-init)
 *   offset 64: int   u_visorLensMode       (Phase 2 hook, zero-init)
 *   offset 68: int   u_activePointLights   (Phase 2 hook, zero-init)
 *
 * Phase 7 adds a SECOND, cleanly separated std140 block at binding 1:
 *
 * DynamicLightsUBO (block size 784 bytes) - the socket-anchored light list:
 *   offset   0: vec4 u_lightPosRadius[16]   (xyz = world pos, w = radius)
 *   offset 256: vec4 u_lightColorInt[16]    (rgb = linear color, a = intensity)
 *   offset 512: vec4 u_lightDirCone[16]     (xyz = aim dir, w = coneCos; -2 = omni)
 *   offset 768: int  u_lightCount
 *
 * Binding 0 is bit-for-bit IDENTICAL to the Phase 6 contract (80 bytes, same
 * field order) - the lighting overhaul only ever grows NEW bindings.
 */
public final class ShaderUniformManager {
    public static final int BINDING = 0;
    public static final int BLOCK_SIZE = 80;
    /** Phase 7: binding-1 dynamic light list block size (std140). */
    public static final int BINDING_LIGHTS = 1;
    public static final int BLOCK_SIZE_LIGHTS = 784;
    public static final int MAX_LIGHTS = DynamicLights.MAX_LIGHTS;

    private final int ubo;
    private final int lightsUbo;
    private final FloatBuffer data = ByteBuffer.allocateDirect(BLOCK_SIZE)
            .order(ByteOrder.nativeOrder()).asFloatBuffer();
    private final FloatBuffer lightData = ByteBuffer.allocateDirect(BLOCK_SIZE_LIGHTS)
            .order(ByteOrder.nativeOrder()).asFloatBuffer();

    // live values (mirrored for Java-side consumers)
    public float time;                 // seconds, drives sway/bob/waves
    public float gloomDensity;         // Phase 2
    public final Vector3f sunDir = new Vector3f(0.4f, 0.8f, 0.2f);
    public float worldGravity = 0.08f; // Physics.GRAVITY
    public final float[] shockwaveOriginTime = new float[4];
    public final float[] combatFeedback = new float[4];
    public int visorLensMode;
    public int activePointLights;

    public ShaderUniformManager() {
        ubo = glGenBuffers();
        glBindBuffer(GL_UNIFORM_BUFFER, ubo);
        // direct byte buffers are zero-initialized: this also zeroes the block
        // so no stale combat/gloom garbage leaks into Phase 1 frames
        glBufferData(GL_UNIFORM_BUFFER, data.clear().limit(20), GL_DYNAMIC_DRAW);
        glBindBufferBase(GL_UNIFORM_BUFFER, BINDING, ubo);
        glBindBuffer(GL_UNIFORM_BUFFER, 0);
        // Phase 7: binding 1 - dynamic socket-anchored lights
        lightsUbo = glGenBuffers();
        glBindBuffer(GL_UNIFORM_BUFFER, lightsUbo);
        glBufferData(GL_UNIFORM_BUFFER, (long) BLOCK_SIZE_LIGHTS, GL_DYNAMIC_DRAW);
        glBindBufferBase(GL_UNIFORM_BUFFER, BINDING_LIGHTS, lightsUbo);
        glBindBuffer(GL_UNIFORM_BUFFER, 0);
    }

    /** Uploads the current values to the UBO. Call once per frame before the
     *  prepass; binding 0 stays attached for the whole frame. */
    public void update() {
        data.clear();
        data.put(0, time);            // offset 0
        data.put(1, gloomDensity);    // offset 4
        data.put(4, sunDir.x);        // offset 16 (float 4)
        data.put(5, sunDir.y);
        data.put(6, sunDir.z);
        data.put(7, worldGravity);    // offset 28
        data.put(8, shockwaveOriginTime[0]);  // offset 32
        data.put(9, shockwaveOriginTime[1]);
        data.put(10, shockwaveOriginTime[2]);
        data.put(11, shockwaveOriginTime[3]);
        data.put(12, combatFeedback[0]);      // offset 48
        data.put(13, combatFeedback[1]);
        data.put(14, combatFeedback[2]);
        data.put(15, combatFeedback[3]);
        data.put(16, Float.intBitsToFloat(visorLensMode));     // offset 64 (ints as raw bits)
        data.put(17, Float.intBitsToFloat(activePointLights)); // offset 68
        glBindBuffer(GL_UNIFORM_BUFFER, ubo);
        glBufferSubData(GL_UNIFORM_BUFFER, 0, data.position(0).limit(20));
        glBindBuffer(GL_UNIFORM_BUFFER, 0);
    }

    /**
     * Phase 7: uploads the live dynamic light list to the binding-1 block.
     * The cleared tail (count..15) writes coneCos = -2 (omni-off) so stale
     * entries never leak into shaders.
     */
    public void updateLights(DynamicLights l) {
        int f = 0;
        for (int i = 0; i < MAX_LIGHTS; i++) {
            boolean on = i < l.count;
            lightData.put(f++, on ? l.x[i] : 0f);
            lightData.put(f++, on ? l.y[i] : 0f);
            lightData.put(f++, on ? l.z[i] : 0f);
            lightData.put(f++, on ? l.radius[i] : 0f);            // w = radius
            lightData.put(f++, on ? l.r[i] : 0f);
            lightData.put(f++, on ? l.g[i] : 0f);
            lightData.put(f++, on ? l.b[i] : 0f);
            lightData.put(f++, on ? l.intensity[i] : 0f);        // a = intensity
            lightData.put(f++, on ? l.dirX[i] : 0f);
            lightData.put(f++, on ? l.dirY[i] : 0f);
            lightData.put(f++, on ? l.dirZ[i] : 0f);
            lightData.put(f++, on ? l.coneCos[i] : -2f);          // w = coneCos
        }
        lightData.put(f, Float.intBitsToFloat(l.count));
        glBindBuffer(GL_UNIFORM_BUFFER, lightsUbo);
        glBufferSubData(GL_UNIFORM_BUFFER, 0, lightData.position(0).limit(f + 1));
        glBindBuffer(GL_UNIFORM_BUFFER, 0);
        activePointLights = l.count;
    }

    public void shutdown() {
        glDeleteBuffers(ubo);
        glDeleteBuffers(lightsUbo);
    }
}
