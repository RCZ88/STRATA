package bf.debug;

import bf.gfx.DesignBridge;

import bf.game.BlockRegistry;
import bf.game.ItemRegistry;
import bf.game.Crafting;
import bf.world.World;
import bf.world.ElectricalSystem;

/** Measures machine model sizes through the real DesignBridge + applyInstanceScale path. */
public final class MachineSizeProbe {
    public static void main(String[] args) throws Exception {
        BlockRegistry.load();
        ItemRegistry.load();
        Crafting.load();
        DesignBridge db = new DesignBridge();
        db.loadAll();
        World world = new World(1337L);
        world.electrical.loadDefs();
        String[] keys = {"ore_crusher", "thermal_smelter", "blast_furnace", "waterwheel_generator",
                         "capacitor_bank", "catenary_power_pylon", "conveyor_belt", "arc_brazier"};
        System.out.printf("%-24s %8s %10s %12s %12s%n", "key", "blockId", "visScale", "rawHeight", "scaledHeight");
        float minH = Float.MAX_VALUE, maxH = -Float.MAX_VALUE;
        for (String key : keys) {
            int id = BlockRegistry.get().id(key);
            ElectricalSystem.MachineDef def = id > 0 ? world.electrical.machineDef(id) : null;
            float scale = def != null ? def.visualScale : -1;
            DesignBridge.Model m = db.model(key);
            if (m == null) {
                System.out.printf("%-24s NO MODEL%n", key);
                continue;
            }
            double minY = Double.MAX_VALUE, maxY = -Double.MAX_VALUE;
            for (DesignBridge.Cuboid c : m.cuboids) {
                if (c.rFrom == null || c.rTo == null) continue;
                minY = Math.min(minY, Math.min(c.rFrom[1], c.rTo[1]));
                maxY = Math.max(maxY, Math.max(c.rFrom[1], c.rTo[1]));
            }
            float rawH = (float)(maxY - minY);
            db.applyInstanceScale(key, scale);
            double sMinY = Double.MAX_VALUE, sMaxY = -Double.MAX_VALUE;
            for (DesignBridge.Cuboid c : m.cuboids) {
                if (c.rFrom == null || c.rTo == null) continue;
                sMinY = Math.min(sMinY, Math.min(c.rFrom[1], c.rTo[1]));
                sMaxY = Math.max(sMaxY, Math.max(c.rFrom[1], c.rTo[1]));
            }
            float scaledH = (float)(sMaxY - sMinY);
            minH = Math.min(minH, scaledH);
            maxH = Math.max(maxH, scaledH);
            System.out.printf("%-24s %8d %10.2f %12.2f %12.2f%n", key, id, scale, rawH, scaledH);
        }
        System.out.println("scaled height spread: " + (maxH - minH) + " blocks (min " + minH + " max " + maxH + ")");
    }
}
