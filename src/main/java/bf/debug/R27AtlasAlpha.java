package bf.debug;

import bf.game.BlockRegistry;
import bf.gfx.Atlas;

public final class R27AtlasAlpha {
    public static void main(String[] args) throws Exception {
        // boot registries exactly like BootProbe does (no GL needed for bake)
        BlockRegistry.load();
        Atlas atlas = new Atlas();
        atlas.bake(BlockRegistry.get());
        int[] albedo = atlas.debugAlbedo();
        int layers = atlas.layers();
        System.out.println("baked layers=" + layers);
        int transparentLayers = 0;
        for (BlockRegistry.Def def : BlockRegistry.get().all()) {
            int[] l = { def.layerTop, def.layerBottom, def.layerSide };
            String names = "top/bottom/side";
            for (int f = 0; f < 3; f++) {
                int layer = l[f];
                if (layer < 0 || layer >= layers) {
                    System.out.printf("UNBAKED id=%d key=%s %s layer=%d%n", def.id, def.key, names, layer);
                    continue;
                }
                int below = 0, zero = 0, minA = 255;
                for (int px = 0; px < 256; px++) {
                    int a = (albedo[layer * 256 + px] >>> 24) & 255;
                    if (a < 102) below++;
                    if (a == 0) zero++;
                    if (a < minA) minA = a;
                }
                if (below > 0) {
                    transparentLayers++;
                    System.out.printf("CUTOUT id=%d key=%s renderType=%d face=%d layer=%d belowCutout=%d/256 fullyClear=%d minA=%d%n",
                        def.id, def.key, def.renderType, f, layer, below, zero, minA);
                }
            }
        }
        System.out.println("layers with sub-cutout alpha: " + transparentLayers);
        System.out.println("crackBase=" + BlockRegistry.crackBase());
    }
}
