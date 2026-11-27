package bf.gfx;

import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector4f;

/**
 * STRATA Phase 7: 3-cascade directional shadow-map (CSM) fitting.
 *
 * For every cascade the camera frustum slice [prevSplit, split] is bounded by
 * a rotation-invariant sphere; the light view aims at the sphere center from
 * pullBack = radius + 96 along the sun direction (captures tall occluders
 * behind the frustum), and the ortho window is TEXEL-SNAPPED in light-view
 * space so the shadow map never swims while the camera translates:
 *  - bounding SPHERE (not AABB) -> zero rotational swimming,
 *  - texel snapping (worldUnitsPerTexel = 2r / mapSize) -> zero translational
 *    swimming,
 *  - GL_DEPTH_CLAMP in the render pass handles the near-plane clip.
 */
public final class CascadeShadowSystem {
    public static final int CASCADES = 3;
    /** View-distance splits (blocks): near detail -> mid -> far. */
    public static final float[] SPLITS = {18.0f, 52.0f, 150.0f};

    private final Matrix4f invViewProj = new Matrix4f();
    private final Matrix4f lightView = new Matrix4f();
    private final Matrix4f lightProj = new Matrix4f();
    private final Vector3f[] corners = new Vector3f[8];
    private final Vector3f center = new Vector3f();
    private final Vector3f up = new Vector3f();
    private final Vector3f eye = new Vector3f();
    private final Vector4f tmp = new Vector4f();

    public CascadeShadowSystem() {
        for (int i = 0; i < 8; i++) corners[i] = new Vector3f();
    }

    /**
     * Computes the per-cascade light view-projection matrices + texel world size.
     *
     * @param camView       camera view matrix (unjittered)
     * @param fovRad       vertical FOV (radians)
     * @param aspect        width / height
     * @param camNear       camera near plane
     * @param sunDir       NORMALIZED direction TO the sun
     * @param shadowMapSize cascade map resolution (2048 hardware, 1024 software)
     * @param outLightVP    output[CASCADES] matrices (reused, not reallocated)
     * @param outTexelWorld output[CASCADES] world units per shadow texel
     */
    public void updateCascades(Matrix4f camView, float fovRad, float aspect, float camNear,
                              Vector3f sunDir, int shadowMapSize,
                              Matrix4f[] outLightVP, float[] outTexelWorld) {
        float prevNear = Math.max(camNear, 0.05f);
        for (int c = 0; c < CASCADES; c++) {
            float cFar = SPLITS[c];

            // 1. frustum corners of [prevNear, cFar] in world space
            new Matrix4f().perspective(fovRad, aspect, prevNear, cFar).mul(camView, invViewProj).invert();
            center.zero();
            int idx = 0;
            for (int x = 0; x < 2; x++)
                for (int y = 0; y < 2; y++)
                    for (int z = 0; z < 2; z++) {
                        tmp.set(x * 2f - 1f, y * 2f - 1f, z * 2f - 1f, 1f).mul(invViewProj);
                        corners[idx].set(tmp.x / tmp.w, tmp.y / tmp.w, tmp.z / tmp.w);
                        center.add(corners[idx]);
                        idx++;
                    }
            center.div(8.0f);

            // 2. rotation-invariant bounding sphere radius (16ths to kill fp drift)
            float radius = 0.0f;
            for (int i = 0; i < 8; i++) radius = Math.max(radius, corners[i].distance(center));
            radius = (float) (Math.ceil(radius * 16.0) / 16.0);

            // 3. light view: eye pulled back along the sun so tall cliffs behind
            //    the frustum still land inside the ortho near bound
            if (Math.abs(sunDir.y) > 0.98f) up.set(0f, 0f, 1f);
            else up.set(0f, 1f, 0f);
            float pullBack = radius + 96.0f;
            eye.set(center).fma(pullBack, sunDir);
            lightView.setLookAt(eye, center, up);

            // 4. texel snapping in light-view space (zero translational swimming)
            float worldUnitsPerTexel = (radius * 2.0f) / shadowMapSize;
            outTexelWorld[c] = worldUnitsPerTexel;
            tmp.set(center.x, center.y, center.z, 1.0f).mul(lightView);
            float snapX = (float) Math.floor(tmp.x / worldUnitsPerTexel) * worldUnitsPerTexel;
            float snapY = (float) Math.floor(tmp.y / worldUnitsPerTexel) * worldUnitsPerTexel;
            float dx = tmp.x - snapX;
            float dy = tmp.y - snapY;

            lightProj.setOrtho(-radius - dx, radius - dx,
                    -radius - dy, radius - dy,
                    0.5f, pullBack + radius + 64.0f);
            lightProj.mul(lightView, outLightVP[c]);
            prevNear = cFar;
        }
    }
}
