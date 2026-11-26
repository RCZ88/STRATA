package bf.gfx;

import bf.entity.Player;
import bf.phys.Raycast;
import bf.world.Chunk;
import bf.world.Mesher;
import bf.world.World;
import org.joml.FrustumIntersection;
import org.joml.Matrix4f;

import java.util.ArrayList;
import java.util.List;

import static org.lwjgl.opengl.GL45.*;

public final class Renderer {
    public int atlas;
    public Shader chunkShader, lineShader, skyShader;
    private int skyVao;
    private final Matrix4f invVP = new Matrix4f();
    private float clock;
    public final Particles particles = new Particles();
    public final HandRenderer hand = new HandRenderer();
    public float dayLight = 1f;
    public int debugChannel = 0;
    public boolean cullEnabled = true;
    public final Matrix4f vp = new Matrix4f();

    private int lineVao, lineVbo;
    private final float[] lineBuf = new float[72];
    private final Matrix4f proj = new Matrix4f(), view = new Matrix4f();
    private final FrustumIntersection frustum = new FrustumIntersection();
    private final List<Chunk> waterChunks = new ArrayList<>();
    private float fovCur = 70f;
    public boolean smoothMode = false;

    public void init() {
        chunkShader = new Shader(Shader.CHUNK_VS, Shader.CHUNK_FS);
        chunkShader.require("uTex", GL_SAMPLER_2D_ARRAY);
        lineShader = new Shader(Shader.LINE_VS, Shader.LINE_FS);
        skyShader = new Shader(Shader.SKY_VS, Shader.SKY_FS);
        skyVao = glGenVertexArrays();
        atlas = Atlas.create();
        particles.init();
        hand.init(chunkShader);
        lineVao = glGenVertexArrays(); lineVbo = glGenBuffers();
        glBindVertexArray(lineVao);
        glBindBuffer(GL_ARRAY_BUFFER, lineVbo);
        glBufferData(GL_ARRAY_BUFFER, lineBuf.length * 4L, GL_DYNAMIC_DRAW);
        glEnableVertexAttribArray(0);
        glVertexAttribPointer(0, 3, GL_FLOAT, false, 12, 0);
        glBindVertexArray(0);
    }

    public void upload(Chunk c, Mesher.MeshResult r) {
        if (c.vaoO == 0) { c.vaoO = glGenVertexArrays(); c.vboO = glGenBuffers(); }
        glBindVertexArray(c.vaoO);
        glBindBuffer(GL_ARRAY_BUFFER, c.vboO);
        glBufferData(GL_ARRAY_BUFFER, r.opaque(), GL_STATIC_DRAW);
        chunkAttribs();
        c.cntO = r.opaque().length / Mesher.FLOATS;
        if (c.vaoW == 0) { c.vaoW = glGenVertexArrays(); c.vboW = glGenBuffers(); }
        glBindVertexArray(c.vaoW);
        glBindBuffer(GL_ARRAY_BUFFER, c.vboW);
        glBufferData(GL_ARRAY_BUFFER, r.water(), GL_STATIC_DRAW);
        chunkAttribs();
        c.cntW = r.water().length / Mesher.FLOATS;
        if (c.vaoF == 0) { c.vaoF = glGenVertexArrays(); c.vboF = glGenBuffers(); }
        glBindVertexArray(c.vaoF);
        glBindBuffer(GL_ARRAY_BUFFER, c.vboF);
        glBufferData(GL_ARRAY_BUFFER, r.flora(), GL_STATIC_DRAW);
        chunkAttribs();
        c.cntF = r.flora().length / Mesher.FLOATS;
        if (c.vaoF == 0) { c.vaoF = glGenVertexArrays(); c.vboF = glGenBuffers(); }
        glBindVertexArray(c.vaoF);
        glBindBuffer(GL_ARRAY_BUFFER, c.vboF);
        glBufferData(GL_ARRAY_BUFFER, r.flora(), GL_STATIC_DRAW);
        chunkAttribs();
        c.cntF = r.flora().length / Mesher.FLOATS;
        glBindVertexArray(0);
    }
    public void uploadSmooth(Chunk c, float[] v, int[] indices) {
        if (c.vaoS == 0) { c.vaoS = glGenVertexArrays(); c.vboS = glGenBuffers(); c.eboS = glGenBuffers(); }
        glBindVertexArray(c.vaoS);
        glBindBuffer(GL_ARRAY_BUFFER, c.vboS);
        glBufferData(GL_ARRAY_BUFFER, v, GL_STATIC_DRAW);
        chunkAttribs();
        glBindBuffer(GL_ELEMENT_ARRAY_BUFFER, c.eboS);
        glBufferData(GL_ELEMENT_ARRAY_BUFFER, indices, GL_STATIC_DRAW);
        c.cntS = indices.length;
        glBindVertexArray(0);
    }

    private static void chunkAttribs() {
        glEnableVertexAttribArray(0); glVertexAttribPointer(0, 3, GL_FLOAT, false, 36, 0);
        glEnableVertexAttribArray(1); glVertexAttribPointer(1, 2, GL_FLOAT, false, 36, 12);
        glEnableVertexAttribArray(2); glVertexAttribPointer(2, 1, GL_FLOAT, false, 36, 20);
        glEnableVertexAttribArray(3); glVertexAttribPointer(3, 1, GL_FLOAT, false, 36, 24);
        glEnableVertexAttribArray(4); glVertexAttribPointer(4, 1, GL_FLOAT, false, 36, 28);
        glEnableVertexAttribArray(5); glVertexAttribPointer(5, 1, GL_FLOAT, false, 36, 32);
    }

    public void deleteChunk(Chunk c) {
        if (c.vaoO != 0) { glDeleteVertexArrays(c.vaoO); glDeleteBuffers(c.vboO); c.vaoO = c.vboO = 0; }
        if (c.vaoW != 0) { glDeleteVertexArrays(c.vaoW); glDeleteBuffers(c.vboW); c.vaoW = c.vboW = 0; }
        if (c.vaoF != 0) { glDeleteVertexArrays(c.vaoF); glDeleteBuffers(c.vboF); c.vaoF = c.vboF = 0; }
        c.cntF = 0;
        if (c.vaoF != 0) { glDeleteVertexArrays(c.vaoF); glDeleteBuffers(c.vboF); c.vaoF = c.vboF = 0; }
        c.cntF = 0;
        c.cntO = c.cntW = 0;
        if (c.vaoS != 0) {
            glDeleteVertexArrays(c.vaoS); glDeleteBuffers(c.vboS); glDeleteBuffers(c.eboS);
            c.vaoS = c.vboS = c.eboS = 0;
        }
        c.cntS = 0; c.smoothDirty = true;
    }

    private static float lerp(float a, float b, float t) { return a + (b - a) * t; }
    private static float smooth(float a, float b, float x) {
        float t = Math.max(0, Math.min(1, (x - a) / (b - a))); return t * t * (3 - 2 * t);
    }

    public void render(World world, Player p, float alpha, double dayTime, int w, int h,
                       Raycast.Hit hit, int rd, int heldId, boolean showHand) {
        double ex = p.px + (p.x - p.px) * alpha;
        double ey = p.py + (p.y - p.py) * alpha + p.eyeH();
        double ez = p.pz + (p.z - p.pz) * alpha;

        fovCur += ((p.sprinting() ? 78f : 70f) - fovCur) * 0.15f;
        proj.setPerspective((float) Math.toRadians(fovCur), (float) w / h, 0.05f, 1000f);
        view.identity().rotateX(p.pitch).rotateY(p.yaw).translate((float) -ex, (float) -ey, (float) -ez);
        proj.mul(view, vp);
        frustum.set(vp);

        double sun = Math.sin(dayTime * 2 * Math.PI);
        float dl = smooth(-0.10f, 0.16f, (float) sun);
        dayLight = 0.12f + 0.88f * dl;
        float sr = lerp(0.015f, 0.47f, dl), sg = lerp(0.02f, 0.66f, dl), sb = lerp(0.045f, 1.0f, dl);
        float dusk = Math.max(0, 1 - Math.abs((float) sun) / 0.22f) * dl * 0.55f;
        sr = lerp(sr, 1.0f, dusk); sg = lerp(sg, 0.55f, dusk); sb = lerp(sb, 0.28f, dusk);
        boolean under = p.headUnder();
        if (under) { sr *= 0.25f; sg *= 0.45f; sb *= 0.85f; }
        glClearColor(sr, sg, sb, 1);
        glClear(GL_COLOR_BUFFER_BIT | GL_DEPTH_BUFFER_BIT);
        clock += 0.016f;
        double sa = dayTime * 2 * Math.PI;
        float sunX = (float) Math.cos(sa), sunY = (float) Math.sin(sa), sunZ = 0.30f;
        float sl = (float) Math.sqrt(sunX*sunX + sunY*sunY + sunZ*sunZ);
        sunX/=sl; sunY/=sl; sunZ/=sl;
        float zenR = sr*0.55f, zenG = sg*0.62f, zenB = sb*0.85f;
        float exposure = 1.25f + (1f - dl) * 0.55f;
        glDisable(GL_DEPTH_TEST); glDepthMask(false); glDisable(GL_CULL_FACE);
        skyShader.use();
        vp.invert(invVP);
        skyShader.setMat4("uInvVP", invVP);
        skyShader.set3f("uCam", (float) ex, (float) ey, (float) ez);
        skyShader.set3f("uSunDir", sunX, sunY, sunZ);
        skyShader.set3f("uSunCol", 1.0f, 0.94f - dusk*0.30f, 0.86f - dusk*0.45f);
        skyShader.set3f("uZenith", zenR, zenG, zenB);
        skyShader.set3f("uHorizon", sr, sg, sb);
        skyShader.set1f("uDay", dl);
        skyShader.set1f("uTime", clock);
        skyShader.set1f("uExposure", exposure);
        glBindVertexArray(skyVao);
        glDrawArrays(GL_TRIANGLES, 0, 3);
        glBindVertexArray(0);
        glDepthMask(true);
        glEnable(GL_DEPTH_TEST);
        if (cullEnabled) glEnable(GL_CULL_FACE); else glDisable(GL_CULL_FACE);
        glDisable(GL_BLEND);

        float fogEnd = under ? 22f : rd * 16 - 12, fogStart = under ? 2f : fogEnd * 0.6f;
        chunkShader.use();
        chunkShader.setMat4("uVP", vp);
        chunkShader.set3f("uCam", (float) ex, (float) ey, (float) ez);
        chunkShader.set1f("uDay", dayLight);
        chunkShader.set3f("uFog", sr, sg, sb);
        chunkShader.set1f("uFogStart", fogStart);
        chunkShader.set1f("uFogEnd", fogEnd);
        chunkShader.set1i("uTex", 0);
        chunkShader.set1i("uAlphaTest", 1);
        chunkShader.set1i("uDebug", debugChannel);
        chunkShader.set3f("uSunDir", sunX, sunY, sunZ);
        chunkShader.set3f("uSunCol", 1.0f, 0.94f - dusk*0.30f, 0.86f - dusk*0.45f);
        chunkShader.set3f("uSkyCol", zenR*1.1f, zenG*1.1f, zenB*1.15f);
        chunkShader.set1f("uTime", clock);
        chunkShader.set1f("uExposure", exposure);
        chunkShader.set1i("uWaterLayer", bf.game.Blocks.tiles(bf.game.Blocks.WATER)[1]);
        glActiveTexture(GL_TEXTURE0);
        glBindTexture(GL_TEXTURE_2D_ARRAY, atlas);

        waterChunks.clear();
        for (Chunk c : world.map.values()) {
            if (!c.meshed) continue;
            float minX = c.cx * 16, minZ = c.cz * 16;
            if (!frustum.testAab(minX - 1, 0, minZ - 1, minX + 17, 256, minZ + 17)) continue;
            chunkShader.set3f("uChunk", minX, 0, minZ);
            if (smoothMode && c.cntS > 0) {
                glBindVertexArray(c.vaoS);
                glDrawElements(GL_TRIANGLES, c.cntS, GL_UNSIGNED_INT, 0L);
            } else if (c.cntO > 0) {
                glBindVertexArray(c.vaoO);
                glDrawArrays(GL_TRIANGLES, 0, c.cntO);
            }
            if (c.cntF > 0) { glBindVertexArray(c.vaoF); glDrawArrays(GL_TRIANGLES, 0, c.cntF); }
            if (c.cntF > 0) { glBindVertexArray(c.vaoF); glDrawArrays(GL_TRIANGLES, 0, c.cntF); }
            if (c.cntW > 0) waterChunks.add(c);
        }

        if (!waterChunks.isEmpty()) {
            waterChunks.sort((a, b) -> Double.compare(dist2(b, ex, ez), dist2(a, ex, ez)));
            glEnable(GL_BLEND); glBlendFunc(GL_SRC_ALPHA, GL_ONE_MINUS_SRC_ALPHA);
            glDepthMask(false); glDisable(GL_CULL_FACE);
            chunkShader.set1i("uAlphaTest", 0);
            for (Chunk c : waterChunks) {
                chunkShader.set3f("uChunk", c.cx * 16f, 0, c.cz * 16f);
                glBindVertexArray(c.vaoW);
                glDrawArrays(GL_TRIANGLES, 0, c.cntW);
            }
            glDepthMask(true);
            if (cullEnabled) glEnable(GL_CULL_FACE); else glDisable(GL_CULL_FACE);
            glDisable(GL_BLEND);
            chunkShader.set1i("uAlphaTest", 1);
        }

        if (hit != null) {
            float e = 0.004f;
            float x0 = hit.x() - e, y0 = hit.y() - e, z0 = hit.z() - e;
            float x1 = hit.x() + 1 + e, y1 = hit.y() + 1 + e, z1 = hit.z() + 1 + e;
            float[][] c8 = {{x0,y0,z0},{x1,y0,z0},{x1,y0,z1},{x0,y0,z1},{x0,y1,z0},{x1,y1,z0},{x1,y1,z1},{x0,y1,z1}};
            int[][] edges = {{0,1},{1,2},{2,3},{3,0},{4,5},{5,6},{6,7},{7,4},{0,4},{1,5},{2,6},{3,7}};
            int i = 0;
            for (int[] ed : edges) for (int vv : ed) { lineBuf[i++]=c8[vv][0]; lineBuf[i++]=c8[vv][1]; lineBuf[i++]=c8[vv][2]; }
            lineShader.use();
            lineShader.setMat4("uVP", vp);
            lineShader.set4f("uColor", 0.02f, 0.03f, 0.04f, 0.75f);
            glEnable(GL_BLEND); glBlendFunc(GL_SRC_ALPHA, GL_ONE_MINUS_SRC_ALPHA);
            glLineWidth(1f);
            glBindVertexArray(lineVao);
            glBindBuffer(GL_ARRAY_BUFFER, lineVbo);
            glBufferSubData(GL_ARRAY_BUFFER, 0, lineBuf);
            glDrawArrays(GL_LINES, 0, 24);
            glDisable(GL_BLEND);
            if (p.breaking) hand.renderCrack(hit.x(), hit.y(), hit.z(), p.breakProgress, vp);
        }

        float cp = (float) Math.cos(p.pitch), sp2 = (float) Math.sin(p.pitch);
        float cy2 = (float) Math.cos(p.yaw), sy2 = (float) Math.sin(p.yaw);
        float rightX = cy2, rightY = 0, rightZ = sy2;
        float upX = -sy2 * sp2, upY = cp, upZ = cy2 * sp2;
        chunkShader.set1i("uAlphaTest", 1);
        particles.render(vp, (float) ex, (float) ey, (float) ez, rightX, rightY, rightZ, upX, upY, upZ,
                atlas, world, dayLight);

        glBindVertexArray(0);
        if (showHand) hand.renderHeld(heldId, p.swing, p.bob, w, h, dayLight, under);
    }

    private static double dist2(Chunk c, double ex, double ez) {
        double dx = c.cx * 16 + 8 - ex, dz = c.cz * 16 + 8 - ez;
        return dx * dx + dz * dz;
    }
}