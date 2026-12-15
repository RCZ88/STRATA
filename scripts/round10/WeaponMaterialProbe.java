import bf.game.BlockRegistry;
import bf.gfx.Atlas;
import bf.gfx.DesignBridge;
import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import java.util.*;

/**
 * POST-R10 S5: per-rig weapon material/texture audit, from the LIVE objects.
 *
 * For every wpn_* boxmodel the probe records, per cuboid: hex color, resolved
 * palette material name, the game's ACTUAL resolved atlas layers
 * (layerTop/Side/Bottom), emissive flag - plus whether a
 * strata.materials.v1 sidecar exists for the rig (none do today; the
 * audit must show it).
 *
 * For every distinct palette material actually used by a weapon it also
 * records materialBlockKey(name) -> block id -> that block's registry
 * layers AND texture stems, so the Python side can verify:
 *   - cuboid layers == the borrowed BLOCK's layers (the sampling path),
 *   - every bound texture stem resolves to an existing 16x16 PNG,
 *   - no weapon silently degraded to block 3.
 *
 * Output: JSON on stdout.
 */
public class WeaponMaterialProbe {
   public static void main(String[] args) throws Exception {
      BlockRegistry.load();
      // Boot order as the game does it: the atlas bake assigns every def its
      // layerTop/Side/Bottom FIRST, then DesignBridge.loadAll's
      // resolveMaterials can resolve cuboid layers from those defs.
      Atlas atlas = new Atlas();
      atlas.bake(BlockRegistry.get());
      DesignBridge db = new DesignBridge();
      db.loadAll();
      Gson g = new GsonBuilder().setPrettyPrinting().create();
      Map<String, Object> out = new LinkedHashMap<>();
      List<Map<String, Object>> rigs = new ArrayList<>();
      Set<String> usedMaterials = new TreeSet<>();

      for (String key : db.modelKeys()) {
         if (!key.startsWith("wpn_")) {
            continue;
         }
         DesignBridge.Model m = db.modelForRender(key);
         Map<String, Object> rig = new LinkedHashMap<>();
         rig.put("key", key);
         rig.put("cuboids", m.cuboids.size());
         rig.put("sidecar", DesignBridge.class.getResourceAsStream(
               "/boxmodels/materials/" + key + ".json") != null);
         List<Map<String, Object>> cols = new ArrayList<>();
         for (DesignBridge.Cuboid c : m.cuboids) {
            Map<String, Object> cc = new LinkedHashMap<>();
            cc.put("hex", c.hexColor);
            cc.put("material", c.material);
            cc.put("emissive", c.emissive);
            cc.put("layers", new int[]{c.layerTop, c.layerSide, c.layerBottom});
            cols.add(cc);
            if (c.material != null) {
               usedMaterials.add(c.material);
            }
         }
         rig.put("cells", cols);
         rigs.add(rig);
      }
      out.put("rigs", rigs);

      List<Map<String, Object>> mats = new ArrayList<>();
      for (String name : usedMaterials) {
         Map<String, Object> p = new LinkedHashMap<>();
         p.put("name", name);
         String blockKey = DesignBridge.materialBlockKey(name);
         p.put("blockKey", blockKey);
         int bid = BlockRegistry.get().id(blockKey);
         p.put("blockId", bid);
         if (bid > 0) {
            BlockRegistry.Def d = BlockRegistry.get().def(bid);
            p.put("blockLayers", new int[]{d.layerTop, d.layerSide, d.layerBottom});
            p.put("texTop", d.top == null ? null : d.top.paint);
            p.put("texSide", d.side == null ? null : d.side.paint);
            p.put("texBottom", d.bottom == null ? null : d.bottom.paint);
         } else {
            p.put("blockLayers", null);
            p.put("texTop", null);
            p.put("texSide", null);
            p.put("texBottom", null);
         }
         mats.add(p);
      }
      out.put("materials", mats);

      BlockRegistry.Def b3 = BlockRegistry.get().def(3);
      out.put("block3Layers", new int[]{b3.layerTop, b3.layerSide, b3.layerBottom});
      System.out.println(g.toJson(out));
   }
}
