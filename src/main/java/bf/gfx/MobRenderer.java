package bf.gfx;

import bf.entity.Mob;
import bf.entity.Valkor;
import bf.world.World;
import org.joml.Matrix4f;
import org.joml.Vector3f;

import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.util.List;

import static org.lwjgl.opengl.GL45C.*;

/**
 * Renders mobs as animated blocky figures: one dynamic VBO per frame
 * (10 floats per vertex: pos3 + normal3 + rgba4 where a = emissive glow),
 * lit by the scene sun/ambient + fogged so mobs sit IN the world, not on
 * top of it. Kinds: HUSK, GRAZER, CINDER (lava imp), STALKER (cave
 * horror), HUSK_KING (boss).
 *
 * Phase 5: VALKOR does NOT render here as cubes - his posed boxmodel
 * ("valkor", PBR + sun + fog + live bones) is drawn through the owning
 * Renderer's chunk-shader path instead. The owner + world are handed
 * over by Main (setBossPath); only the SCENE pass draws him - the RT
 * prepass would smear emissive chunk-shader output into the g-buffer.
 */
public final class MobRenderer {
    private final Shader shader;
    private final Shader prepassShader;   // boxprepass: depth + world normals into the g-buffer
    private final int vao, vbo;
    private final ByteBuffer buf = ByteBuffer.allocateDirect(1 << 17).order(ByteOrder.nativeOrder());
    private int quads;

    // Phase 5: Valkor boxmodel pass hook (set once by Main)
    private Renderer owner;
    private World world;
    private boolean scenePass;

    public MobRenderer() {
        shader = new Shader("box");
        prepassShader = new Shader("boxprepass");
        vao = glGenVertexArrays();
        vbo = glGenBuffers();
        glBindVertexArray(vao);
        glBindBuffer(GL_ARRAY_BUFFER, vbo);
        VertexFormat.applyMobLayout();
        glBindBuffer(GL_ARRAY_BUFFER, 0);
        glBindVertexArray(0);
    }

    /** Phase 5: wires the Valkor boxmodel pass (chunk shader + live world). */
    public void setBossPath(Renderer owner, World world) {
        this.owner = owner;
        this.world = world;
    }

    /** STRATA Phase 1A prepass: writes mob depth + world normals into the g-buffer so
     *  rt.comp shades mobs with the SAME current-frame depth/normal data as terrain. */
    public void renderPrepass(List<Mob> mobs, Matrix4f vp) {
        scenePass = false;
        buf.clear();
        quads = 0;
        for (Mob m : mobs) drawMob(m);
        if (quads == 0) return;
        buf.flip();
        prepassShader.bind();
        prepassShader.set("uVP", vp);
        glBindVertexArray(vao);
        glBindBuffer(GL_ARRAY_BUFFER, vbo);
        glBufferData(GL_ARRAY_BUFFER, buf, GL_STREAM_DRAW);
        glDisable(GL_CULL_FACE);
        glDrawArrays(GL_TRIANGLES, 0, quads);
        glBindBuffer(GL_ARRAY_BUFFER, 0);
        glBindVertexArray(0);
    }

    /** Called from inside the scene pass (Renderer.render): mobs get correct
     *  depth vs terrain, fog, sun lighting and now sample the ray-traced
     *  lighting buffer (uRT) so they sit in RT shadows + bounce light. */
    public void render(List<Mob> mobs, Matrix4f vp, Vector3f sunColor,
                       Vector3f skyAmbient, Vector3f fogColor, float fogDensity,
                       double camX, double camY, double camZ,
                       int rtTex, int sceneW, int sceneH, float shadow, float gi) {
        if (mobs.isEmpty()) return;
        scenePass = true;
        buf.clear();
        quads = 0;
        for (Mob m : mobs) drawMob(m);
        if (quads == 0) return;
        buf.flip();
        shader.bind();
        shader.set("uVP", vp);
        // u_sunDir comes from the shared GameplayStateUBO (binding 0)
        shader.set("uRT", 3);   // texture unit 3 is bound by Renderer before this call
        shader.set("uSceneRes", (float) Math.max(sceneW, 1), (float) Math.max(sceneH, 1));
        shader.set("uSunColor", sunColor);
        shader.set("uSkyAmbient", skyAmbient);
        shader.set("uFogColor", fogColor);
        shader.set("uFogDensity", fogDensity);
        shader.set("uCamPos", (float) camX, (float) camY, (float) camZ);
        shader.set("uShadow", shadow);
        shader.set("uGI", gi);
        glBindVertexArray(vao);
        glBindBuffer(GL_ARRAY_BUFFER, vbo);
        glBufferData(GL_ARRAY_BUFFER, buf, GL_STREAM_DRAW);
        glDisable(GL_CULL_FACE);
        glDrawArrays(GL_TRIANGLES, 0, quads);
        glBindBuffer(GL_ARRAY_BUFFER, 0);
        glBindVertexArray(0);
        scenePass = false;
    }

    // ------------------------------------------------------------------ geometry

    private void drawMob(Mob m) {
        float flash = m.hurtFlash > 0 ? Math.min(1f, m.hurtFlash / 8f) : 0f;
        switch (m.kind) {
            case HUSK -> drawHusk(m, flash, 1.0f);
            case GRAZER -> drawGrazer(m, flash);
            case CINDER -> drawCinder(m, flash);
            case STALKER -> drawStalker(m, flash);
            case HUSK_KING -> drawHuskKing(m, flash);
            // Phase 5/6: Valkor is a posed boxmodel entity, not cube limbs - the
            // scene pass draws him through the owner Renderer's chunk shader.
            // Phase 6: keyframe clips (prowl_stride / slam_telegraph /
            // phase2_overdrive / thermal_stun) drive the pose with clean
            // crossfading; RENDER_SCALE fits the 4x5.5x9-block v1 model into
            // the 2.0 x 2.75 x 4.5 gameplay silhouette.
            case VALKOR -> {
                if (scenePass && owner != null && world != null && !m.dead)
                    owner.renderBoxmodelEntity(world, "valkor", m.x, m.y, m.z,
                            (float) Math.toDegrees(-m.yaw), ((Valkor) m).pose(1f / 60f),
                            ((Valkor) m).emisMult(), Valkor.RENDER_SCALE);
            }
        }
    }

    private void drawHusk(Mob m, float flash, float s) {
        float swing = (float) Math.sin(m.walkAnim) * 0.55f;
        float[] skin = {0.38f, 0.50f, 0.34f};
        float[] shirt = {0.18f, 0.30f, 0.42f};
        float[] pants = {0.25f, 0.24f, 0.38f};
        double x = m.x, y = m.y, z = m.z;
        float yaw = m.yaw;
        limb(x, y, z, -0.12 * s, 0.75 * s, 0.24 * s, 0.0, swing, pants, flash, yaw, 0.75 * s);
        limb(x, y, z, 0.12 * s, 0.75 * s, 0.24 * s, 0.0, -swing, pants, flash, yaw, 0.75 * s);
        boxAt(x, y + 0.75 * s, z, 0.56 * s, 0.60 * s, 0.30 * s, shirt, 0, flash, yaw);
        limb(x, y + 1.30 * s, z, -0.36 * s, 0.55 * s, 0.20 * s, 0.0, 0.9f + swing * 0.15f, skin, flash, yaw, 0.55 * s);
        limb(x, y + 1.30 * s, z, 0.36 * s, 0.55 * s, 0.20 * s, 0.0, 0.9f - swing * 0.15f, skin, flash, yaw, 0.55 * s);
        boxAt(x, y + 1.35 * s, z, 0.50 * s, 0.50 * s, 0.50 * s, skin, 0, flash, yaw);
        boxAt(x, y + 1.55 * s, z, 0.52 * s, 0.08 * s, 0.52 * s, new float[]{0.05f, 0.02f, 0.02f}, 0.0f, flash, yaw);
    }

    private void drawHuskKing(Mob m, float flash) {
        float s = 1.8f;
        drawHusk(m, flash, s);
        double x = m.x, y = m.y, z = m.z;
        float yaw = m.yaw;
        // iron pauldrons
        boxAt(x, y + 1.28 * s, z, 0.86 * s, 0.22 * s, 0.42 * s, new float[]{0.32f, 0.33f, 0.38f}, 0, flash, yaw);
        // burning eyes
        boxAt(x, y + 1.48 * s, z, 0.55 * s, 0.09 * s, 0.55 * s, new float[]{1.0f, 0.35f, 0.05f}, 1.0f, flash, yaw);
        // crown
        boxAt(x, y + 1.62 * s, z, 0.40 * s, 0.14 * s, 0.40 * s, new float[]{0.95f, 0.78f, 0.15f}, 0.5f, flash, yaw);
        for (int i = 0; i < 4; i++) {
            double a = yaw + Math.PI / 2 * i;
            boxAt(x + Math.cos(a) * 0.26 * s, y + 1.72 * s, z - Math.sin(a) * 0.26 * s,
                    0.09 * s, 0.16 * s, 0.09 * s, new float[]{1.0f, 0.85f, 0.25f}, 0.8f, flash, yaw);
        }
    }

    private void drawCinder(Mob m, float flash) {
        float swing = (float) Math.sin(m.walkAnim * 1.8f) * 0.7f;
        float[] body = {0.30f, 0.13f, 0.08f};
        float[] head = {0.22f, 0.10f, 0.06f};
        float[] ember = {1.0f, 0.45f, 0.08f};
        double x = m.x, y = m.y, z = m.z;
        float yaw = m.yaw;
        // stubby legs
        limb(x, y, z, -0.10, 0.30, 0.16, 0.0, swing, body, flash, yaw, 0.30);
        limb(x, y, z, 0.10, 0.30, 0.16, 0.0, -swing, body, flash, yaw, 0.30);
        // body 0.3..0.72
        boxAt(x, y + 0.30, z, 0.46, 0.42, 0.34, body, 0.25f, flash, yaw);
        // cracks glowing on the chest
        boxAt(x, y + 0.44, z, 0.20, 0.16, 0.36, ember, 0.9f, flash, yaw);
        // head 0.72..1.05
        boxAt(x, y + 0.72, z, 0.38, 0.33, 0.38, head, 0, flash, yaw);
        // ember eyes
        boxAt(x, y + 0.86, z, 0.40, 0.08, 0.40, new float[]{1.0f, 0.55f, 0.1f}, 1.0f, flash, yaw);
        // horn nubs
        boxAt(x, y + 0.98, z, 0.34, 0.10, 0.34, ember, 0.4f, flash, yaw);
        // little arms
        limb(x, y + 0.62, z, -0.26, 0.24, 0.12, 0.0, -swing * 0.8f, body, flash, yaw, 0.24);
        limb(x, y + 0.62, z, 0.26, 0.24, 0.12, 0.0, swing * 0.8f, body, flash, yaw, 0.24);
    }

    private void drawStalker(Mob m, float flash) {
        float swing = (float) Math.sin(m.walkAnim * 1.15f) * 0.35f;
        float[] hide = {0.12f, 0.11f, 0.17f};
        float[] eye = {0.25f, 0.9f, 1.0f};
        double x = m.x, y = m.y, z = m.z;
        float yaw = m.yaw;
        // long thin legs
        limb(x, y, z, -0.10, 1.05, 0.13, 0.0, swing, hide, flash, yaw, 1.05);
        limb(x, y, z, 0.10, 1.05, 0.13, 0.0, -swing, hide, flash, yaw, 1.05);
        // narrow torso 1.05..1.95
        boxAt(x, y + 1.05, z, 0.34, 0.90, 0.22, hide, 0, flash, yaw);
        // arms hang to the ground
        limb(x, y + 1.85, z, -0.26, 0.95, 0.11, 0.0, -swing * 0.4f + 0.12f, hide, flash, yaw, 0.95);
        limb(x, y + 1.85, z, 0.26, 0.95, 0.11, 0.0, swing * 0.4f - 0.12f, hide, flash, yaw, 0.95);
        // small head
        boxAt(x, y + 1.95, z, 0.30, 0.28, 0.30, hide, 0, flash, yaw);
        // glowing cyan eyes
        boxAt(x, y + 2.06, z, 0.32, 0.06, 0.32, eye, 1.0f, flash, yaw);
    }

    private void drawGrazer(Mob m, float flash) {
        float swing = (float) Math.sin(m.walkAnim) * 0.5f;
        float[] body = {0.62f, 0.47f, 0.36f};
        float[] head = {0.72f, 0.58f, 0.46f};
        float[] leg = {0.50f, 0.38f, 0.28f};
        double x = m.x, y = m.y, z = m.z;
        float yaw = m.yaw;
        limb(x, y, z, -0.26, 0.55, 0.18, -0.32, swing, leg, flash, yaw, 0.55);
        limb(x, y, z, 0.26, 0.55, 0.18, -0.32, -swing, leg, flash, yaw, 0.55);
        limb(x, y, z, -0.26, 0.55, 0.18, 0.32, -swing, leg, flash, yaw, 0.55);
        limb(x, y, z, 0.26, 0.55, 0.18, 0.32, swing, leg, flash, yaw, 0.55);
        boxAt(x, y + 0.55, z, 0.78, 0.50, 1.05, body, 0, flash, yaw);
        boxAt(x, y + 0.85, z, 0.46, 0.42, 0.42, head, 0, flash, yaw);
    }

    /** A limb pivot: box hanging from (y+h), offset (ox, oz) rotated by yaw, swung around X. */
    private void limb(double cx, double cy, double cz, double ox, double h, double w, double oz,
                      float swing, float[] col, float flash, float yaw, double limbLen) {
        double px = cx + ox, py = cy + h, pz = cz + oz;
        float cs = (float) Math.cos(swing), sn = (float) Math.sin(swing);
        double dirY = -cs, dirZ = sn;
        double sy = Math.sin(yaw), cyw = Math.cos(yaw);
        double wdx = dirZ * sy, wdz = -dirZ * cyw;
        double midx = px + wdx * (limbLen * 0.5), midz = pz + wdz * (limbLen * 0.5), midy = py + dirY * (limbLen * 0.5);
        boxAt(midx, midy, midz, w, limbLen, w, col, 0, flash, yaw);
    }

    /** Axis-aligned box centered at (cx,cy,cz) rotated around Y by yaw. glow = emissive strength. */
    private void boxAt(double cx, double cy, double cz, double sx, double sy, double sz,
                       float[] col, float glow, float flash, float yaw) {
        double cs = Math.cos(yaw), sn = Math.sin(yaw);
        double[][] c = new double[8][3];
        int i = 0;
        for (int dyi = -1; dyi <= 1; dyi += 2)
            for (int dzi = -1; dzi <= 1; dzi += 2)
                for (int dxi = -1; dxi <= 1; dxi += 2) {
                    double lx = dxi * sx * 0.5, ly = dyi * sy * 0.5, lz = dzi * sz * 0.5;
                    c[i][0] = cx + lx * cs + lz * sn;
                    c[i][1] = cy + ly;
                    c[i][2] = cz + (-lx * sn + lz * cs);
                    i++;
                }
        // corners: 0(-y,-z,-x) 1(-y,-z,+x) 2(-y,+z,-x) 3(-y,+z,+x) 4(+y,-z,-x) 5(+y,-z,+x) 6(+y,+z,-x) 7(+y,+z,+x)
        face(col, glow, flash, c[0], c[1], c[5], c[4], 0.78f, 0, 0, -1);
        face(col, glow, flash, c[2], c[3], c[7], c[6], 0.78f, 0, 0, 1);
        face(col, glow, flash, c[0], c[1], c[3], c[2], 0.55f, 0, -1, 0);
        face(col, glow, flash, c[4], c[5], c[7], c[6], 1.0f, 0, 1, 0);
        face(col, glow, flash, c[0], c[2], c[6], c[4], 0.66f, -1, 0, 0);
        face(col, glow, flash, c[1], c[3], c[7], c[5], 0.66f, 1, 0, 0);
    }

    private void face(float[] col, float glow, float flash, double[] a, double[] b, double[] c, double[] d,
                      float shade, int nx, int ny, int nz) {
        float r = Math.min(1, col[0] * shade + flash * 0.7f);
        float g = Math.max(0, col[1] * shade * (1 - flash * 0.75f));
        float bl = Math.max(0, col[2] * shade * (1 - flash * 0.75f));
        vert(a, r, g, bl, glow, nx, ny, nz);
        vert(b, r, g, bl, glow, nx, ny, nz);
        vert(c, r, g, bl, glow, nx, ny, nz);
        vert(a, r, g, bl, glow, nx, ny, nz);
        vert(c, r, g, bl, glow, nx, ny, nz);
        vert(d, r, g, bl, glow, nx, ny, nz);
    }

    private void vert(double[] p, float r, float g, float b, float glow, int nx, int ny, int nz) {
        if (buf.remaining() < 40) return;
        buf.putFloat((float) p[0]).putFloat((float) p[1]).putFloat((float) p[2]);
        buf.putFloat(nx).putFloat(ny).putFloat(nz);
        buf.putFloat(r).putFloat(g).putFloat(b).putFloat(glow);
        quads++;
    }
}
