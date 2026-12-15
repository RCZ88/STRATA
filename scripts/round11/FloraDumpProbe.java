package bf.debug;

import bf.gfx.DesignBridge;
import bf.gfx.FloraMesh;
import com.google.gson.Gson;
import com.google.gson.JsonObject;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;

/** ROUND 11 bisect probe: dumps the Java FloraMesh rebuild for one asset so
 * it can be diffed numerically against the Python florabridge build. */
public final class FloraDumpProbe {
   public static void main(String[] args) throws Exception {
      String key = args.length > 0 ? args[0] : "flora_grove_duskcap_fern";
      bf.game.BlockRegistry.load();
      bf.gfx.Atlas atlas = new bf.gfx.Atlas();
      atlas.bake(bf.game.BlockRegistry.get());
      DesignBridge db = new DesignBridge();
      db.loadAll();
      FloraMesh m = db.floraMesh(key);
      if (m == null) { System.out.println("NOT LOADED: " + key); return; }
      System.out.println("key=" + m.key + " tris=" + m.triangles + " authored=" + m.authoredTriangles);
      System.out.printf("min %.4f %.4f %.4f%n", m.minP[0], m.minP[1], m.minP[2]);
      System.out.printf("max %.4f %.4f %.4f%n", m.maxP[0], m.maxP[1], m.maxP[2]);
      for (int p = 0; p < m.partKinds.length; p++) {
         System.out.printf("part %d kind=%s id=%s start=%d count=%d mat=%s tex=%s%n",
            p, m.partKinds[p], m.partIds[p], m.partTriStart[p], m.partTriCount[p], m.partMaterials[p], m.partTextures[p]);
      }
      int n = Math.min(8, m.triangles);
      for (int t = 0; t < n; t++) {
         System.out.printf("tri %d: (%.5f,%.5f,%.5f) (%.5f,%.5f,%.5f) (%.5f,%.5f,%.5f) col %.0f,%.0f,%.0f uv %.5f,%.5f layer %d%n",
            t,
            m.pos[t*9], m.pos[t*9+1], m.pos[t*9+2],
            m.pos[t*9+3], m.pos[t*9+4], m.pos[t*9+5],
            m.pos[t*9+6], m.pos[t*9+7], m.pos[t*9+8],
            m.triColor[t*3], m.triColor[t*3+1], m.triColor[t*3+2],
            m.uv[t*6], m.uv[t*6+1], m.layer[t]);
      }
      // dump all triangle verts for the numeric diff
      if (args.length > 1) {
         StringBuilder sb = new StringBuilder();
         for (int t = 0; t < m.triangles; t++) {
            for (int c = 0; c < 3; c++) {
               sb.append(String.format("%.6f %.6f %.6f%n", m.pos[t*9+c*3], m.pos[t*9+c*3+1], m.pos[t*9+c*3+2]));
            }
         }
         java.nio.file.Files.write(java.nio.file.Path.of(args[1]), sb.toString().getBytes(StandardCharsets.UTF_8));
         System.out.println("wrote " + m.triangles * 3 + " verts to " + args[1]);
         return;
      }
      // also dump the worst triangle (farthest from the declared volume centre)
      double cx = m.w / 2.0, cz = m.d / 2.0;
      int worst = -1; double wd = 0;
      for (int t = 0; t < m.triangles; t++) {
         double dx = m.pos[t*9] - cx, dz = m.pos[t*9+2] - cz;
         double d = Math.max(Math.abs(dx), Math.abs(dz));
         if (d > wd) { wd = d; worst = t; }
      }
      if (worst >= 0) {
         System.out.printf("worst tri %d (%.3f from centre): (%.5f,%.5f,%.5f) (%.5f,%.5f,%.5f) (%.5f,%.5f,%.5f) part=%d%n",
            worst, wd,
            m.pos[worst*9], m.pos[worst*9+1], m.pos[worst*9+2],
            m.pos[worst*9+3], m.pos[worst*9+4], m.pos[worst*9+5],
            m.pos[worst*9+6], m.pos[worst*9+7], m.pos[worst*9+8],
            m.triPart[worst]);
      }
   }
}
