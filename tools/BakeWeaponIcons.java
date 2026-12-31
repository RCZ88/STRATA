// ============================================================================
// tools/BakeWeaponIcons.java - R40 weapon icon baker (headless, no GL)
//
// WHAT IT DOES: bakes one staged inventory PNG per WEAPON-category item into
// src/main/resources/rmlui_prod/tex/items/<registry key>.png, using the
// weapon's OWN mk1 boxmodel through ItemIcons' EXACT resolution rules
// (WEAPON_MODEL_PREFIX -> <prefix>_mk1, projectModel projection). The icon is
// therefore the same shape the game itself draws in the legacy UI - real
// repo geometry, no invented art, no placeholder glyphs.
//
// WHY: RmlUi slots resolve icons from staged PNGs only
// (RmlUi.iconPath -> iconResourceExists). Weapon items have no staged PNG,
// so the creative catalog renders the _missing diagnostic texture for every
// weapon until this baker runs once.
//
// RUN (from the repo root, after a full source build):
//   javac -cp "build/classes:src/main/resources:lib/*" -d build/classes tools/BakeWeaponIcons.java
//   java  -cp "build/classes:src/main/resources:lib/*" bf.tools.BakeWeaponIcons
// Expected output: one line per baked icon, e.g.
//   [bake-icons] kinetic_rim_caster -> rmlui_prod/tex/items/kinetic_rim_caster.png (44 quads)
//   [bake-icons] baked N icons, skipped M weapon ids with no resolvable model
// Then REBUILD nothing - the PNGs are resources; a game restart re-stages them
// and buildIconIndex reports them: "[r22] icon index: <N> ids resolved...".
// ============================================================================

package bf.tools;

import bf.gfx.ItemIcons;
import java.awt.Graphics2D;
import java.awt.RenderingHints;
import java.awt.image.BufferedImage;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.List;
import javax.imageio.ImageIO;

public final class BakeWeaponIcons {

    /** icon art size in px - comfortably above the 44dp slot-icon box for a crisp downscale. */
    private static final int SIZE = 96;

    public static void main(String[] args) throws Exception {
        Path outDir = Path.of("src", "main", "resources", "rmlui_prod", "tex", "items");
        Files.createDirectories(outDir);
        int baked = 0, skipped = 0;
        // The registry walk order RmlUi.buildIconIndex itself uses (0..60000).
        for (int id = 0; id < 60000; id++) {
            var def = bf.game.ItemRegistry.get().def(id);
            if (def == null || def.key == null || def.key.isEmpty()) continue;
            if (bf.game.ItemRegistry.get().category(id) != bf.game.ItemRegistry.Category.WEAPON) continue;
            // Same resolution the game's own icon renderer uses:
            // family prefix -> <prefix>_mk1 boxmodel -> flat projection.
            String prefix = null;
            try {
                java.lang.reflect.Field f = ItemIcons.class.getDeclaredField("WEAPON_MODEL_PREFIX");
                f.setAccessible(true);
                @SuppressWarnings("unchecked")
                java.util.Map<String, String> m = (java.util.Map<String, String>) f.get(null);
                prefix = m.get(def.key);
            } catch (ReflectiveOperationException e) {
                throw new IllegalStateException("WEAPON_MODEL_PREFIX not reachable - ItemIcons changed?", e);
            }
            String modelKey = null;
            if (prefix != null) {
                for (String cand : new String[]{prefix + "_mk1", prefix + "_mk1_copy"}) {
                    if (ItemIcons.modelGeometry(cand) != null && !ItemIcons.modelGeometry(cand).isEmpty()) {
                        modelKey = cand;
                        break;
                    }
                }
            }
            List<ItemIcons.IconQuad> quads = modelKey != null
                ? ItemIcons.modelGeometry(modelKey)
                : ItemIcons.geometry(id);
            if (quads == null || quads.isEmpty()) {
                System.out.println("[bake-icons] SKIP (no resolvable model): " + def.key);
                skipped++;
                continue;
            }
            BufferedImage img = new BufferedImage(SIZE, SIZE, BufferedImage.TYPE_INT_ARGB);
            // bounds of the projected geometry -> fit into the box with margin
            float minX = Float.MAX_VALUE, minY = Float.MAX_VALUE, maxX = -Float.MAX_VALUE, maxY = -Float.MAX_VALUE;
            for (ItemIcons.IconQuad q : quads) {
                for (int i = 0; i < 4; i++) {
                    minX = Math.min(minX, q.xy[i * 2]);
                    minY = Math.min(minY, q.xy[i * 2 + 1]);
                    maxX = Math.max(maxX, q.xy[i * 2]);
                    maxY = Math.max(maxY, q.xy[i * 2 + 1]);
                }
            }
            float gw = Math.max(1e-4f, maxX - minX), gh = Math.max(1e-4f, maxY - minY);
            float scale = (SIZE - 8) / Math.max(gw, gh); // uniform fit, 4px margin
            float ox = (SIZE - gw * scale) / 2f, oy = (SIZE - gh * scale) / 2f;
            Graphics2D g = img.createGraphics();
            g.setRenderingHint(RenderingHints.KEY_ANTIALIASING, RenderingHints.VALUE_ANTIALIAS_ON);
            for (ItemIcons.IconQuad q : quads) {
                int n = 5;
                int[] xs = new int[n], ys = new int[n];
                for (int i = 0; i < 4; i++) {
                    xs[i] = Math.round(ox + (q.xy[i * 2] - minX) * scale);
                    ys[i] = Math.round(oy + (q.xy[i * 2 + 1] - minY) * scale);
                }
                xs[4] = xs[0];
                ys[4] = ys[0];
                g.setColor(new java.awt.Color(
                    clamp(q.r), clamp(q.g), clamp(q.b), clamp(q.a)));
                g.fillPolygon(xs, ys, n);
            }
            g.dispose();
            Path out = outDir.resolve(def.key + ".png");
            ImageIO.write(img, "png", out.toFile());
            System.out.println("[bake-icons] " + def.key + " -> " + out
                + " (" + quads.size() + " quads" + (modelKey != null ? ", model " + modelKey : ", item geometry") + ")");
            baked++;
        }
        System.out.println("[bake-icons] baked " + baked + " icons, skipped " + skipped
            + " weapon ids with no resolvable model");
        if (baked == 0) {
            System.err.println("[bake-icons] NO icons baked - check that ItemRegistry "
                + "reports WEAPON-category items and their mk1 boxmodels exist in boxmodels/");
            System.exit(2);
        }
    }

    private static float clampF(float v) { return Math.max(0f, Math.min(1f, v)); }
    private static int clamp(float v) { return Math.round(clampF(v) * 255f); }
}
