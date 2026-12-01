package bf.gfx;

import bf.game.BlockRegistry;
import bf.game.Blocks;
import org.lwjgl.opengl.GL45C;

import javax.imageio.ImageIO;
import java.awt.image.BufferedImage;
import java.io.InputStream;
import java.nio.ByteBuffer;
import java.nio.ByteOrder;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;

import static org.lwjgl.opengl.GL45C.*;

/**
 * 100% procedural texture atlas: albedo + material layers (RG = tangent normal,
 * B = metallic, A = roughness) are painted in code from blocks.json recipes.
 * No external image files anywhere in the project.
 */
public final class Atlas {
    public static final int TILE = 16;

    private int layers;
    private int[] albedo;      // packed 0xAARRGGBB per pixel, layer-major
    private int[] mat;         // 0xAARRGGBB: A=roughness, B=metallic, RG=normal
    private int[] avg;         // per-layer average color
    private float[] heightArr; // Phase 8: per-pixel relief height (POM source)
    private int albedoTex = 0, matTex = 0, heightTex = 0;

    /** Phase 8 PNG tile cache: texture stem -> ARGB pixels (TILE*TILE).
     *  Loaded from resources/textures/ or a sibling textures/ dir at bake
     *  time only (boot, zero per-frame parsing). */
    private final Map<String, int[]> pngCache = new HashMap<>();

    /** Sprint 1 companion `_material.png` cache: texture stem -> ARGB pixels
     *  (RG = tangent normal.xy, B = metallic, A = roughness). Only textures
     *  that SHIP a companion land here; everyone else keeps the synthesized
     *  sobel-from-luma material (full backward compatibility). */
    private final Map<String, int[]> matPngCache = new HashMap<>();

    /** Sprint 1: layer index -> companion material pixels for layers whose
     *  "png" tile shipped a `<name>_material.png`. Filled during bake(),
     *  consumed by the material synthesis pass. */
    private final Map<Integer, int[]> layerMaterialOverride = new HashMap<>();

    /** PART 1 (Design Bridge ingest): standalone MATERIAL texture stems -
     *  textures NOT referenced by any block def but bound by a
     *  strata.materials.v1 manifest (boxmodel color->texture slots). Baked as
     *  extra atlas layers so every boxmodel cuboid resolves real texels. */
    private static final String[] DEFAULT_MATERIAL_STEMS = {
            "cast_iron_plate", "shadow_steel", "brushed_brass", "pressure_glass",
            "warm_lantern_glass", "mirror_reflector", "oxidized_fiber", "abyssal_chitin",
            "cut_timber", "wet_soot_recess"
    };
    /** stem -> atlas layer (this bake). Static: DesignBridge resolves through
     *  {@link #materialLayer(String)} without holding an Atlas instance. */
    private static final Map<String, Integer> MATERIAL_LAYERS = new HashMap<>();
    /** True when the stem is a baked standalone material layer. */
    public static boolean hasMaterialLayer(String stem) { return MATERIAL_LAYERS.containsKey(stem); }
    /** Atlas layer for a standalone material texture stem, or -1. */
    public static int materialLayer(String stem) { Integer i = MATERIAL_LAYERS.get(stem); return i == null ? -1 : i; }
    /** Headless diagnostic: how many standalone material textures baked. */
    public static int materialLayersBaked() { return MATERIAL_LAYERS.size(); }

    /** PART 1: block "png" texture stems -> the atlas layer that block baked
     *  (filled during bake) - the OTHER half of texture resolution. */
    private static final Map<String, Integer> BLOCK_TEXTURE_LAYERS = new HashMap<>();

    /** PART 1: the atlas layer a texture stem renders as - standalone material
     *  layer first, then any block that paints the same png stem, else -1. */
    public static int textureLayerAny(String stem) {
        Integer i = MATERIAL_LAYERS.get(stem);
        if (i != null) return i;
        i = BLOCK_TEXTURE_LAYERS.get(stem);
        return i == null ? -1 : i;
    }

    public int layers() { return layers; }
    public int albedoTexture() { return albedoTex; }
    public int matTexture() { return matTex; }
    /** Phase 8: GL_R8 height/relief texture array (POM source). */
    public int heightTexture() { return heightTex; }

    public int avgColor(int layer) { return avg[layer]; }

    /** Compat alias: atlas tile (side layer) for a block id. Static so both
     *  {@code Atlas.tiles(id)} and {@code atlas.tiles(id)} call styles compile. */
    public static int tiles(int id) { return sideLayer(id); }

    /** Side-layer tile id of a block (for icons/particles). */
    public static int sideLayer(int id) {
        BlockRegistry.Def d = BlockRegistry.get().def(id);
        return d.layerSide >= 0 ? d.layerSide : d.layerTop;
    }

    // ------------------------------------------------------------------ painting

    /** Phase 8: loads one shipped PNG tile (16x16 ARGB) from textures/<key>.png
     *  on disk next to the game or from the classpath. Cached per key; any
     *  failure falls back to null (flat gray tile) - the boot never breaks on
     *  a missing asset. Called ONLY from the bake loop (boot-time). */
    private int[] pngPixels(String key) {
        if (key == null || key.isEmpty()) return null;
        if (pngCache.containsKey(key)) return pngCache.get(key);
        int[] px = loadPngTile(key + ".png");
        pngCache.put(key, px);
        return px;
    }

    /** Sprint 1: loads the companion material tile textures/<key>_material.png
     *  (RG = tangent normal.xy, B = metallic, A = roughness) for a "png"-kind
     *  texture. Same loader, same cache rules, same never-break fallback
     *  (null = no companion shipped, synthesize as before). */
    private int[] materialPixels(String key) {
        if (key == null || key.isEmpty()) return null;
        if (matPngCache.containsKey(key)) return matPngCache.get(key);
        int[] px = loadPngTile(key + "_material.png");
        matPngCache.put(key, px);
        return px;
    }

    /** Shared 16x16 ARGB tile loader: disk textures/<rel> first, then the
     *  classpath /textures/<rel>. Resamples to TILE x TILE (never upscales). */
    private int[] loadPngTile(String rel) {
        try {
            BufferedImage img = null;
            Path p = Path.of("textures", rel);
            if (Files.exists(p)) {
                img = ImageIO.read(p.toFile());
            } else {
                try (InputStream in = Atlas.class.getResourceAsStream("/textures/" + rel)) {
                    if (in != null) img = ImageIO.read(in);
                }
            }
            if (img != null) {
                int[] px = new int[TILE * TILE];
                // resample if the shipped tile is not 16x16 (never upscale)
                BufferedImage src = img;
                if (img.getWidth() != TILE || img.getHeight() != TILE) {
                    src = new BufferedImage(TILE, TILE, BufferedImage.TYPE_INT_ARGB);
                    java.awt.Graphics2D g = src.createGraphics();
                    g.setRenderingHint(java.awt.RenderingHints.KEY_INTERPOLATION,
                            java.awt.RenderingHints.VALUE_INTERPOLATION_NEAREST_NEIGHBOR);
                    g.drawImage(img, 0, 0, TILE, TILE, null);
                    g.dispose();
                }
                int[] rgb = src.getRGB(0, 0, TILE, TILE, null, 0, TILE);
                System.arraycopy(rgb, 0, px, 0, TILE * TILE);
                return px;
            }
        } catch (Exception ignored) {
        }
        return null;
    }

    /** Headless diagnostic: number of PNG tiles actually loaded. */
    public int pngTilesLoaded() {
        int n = 0;
        for (int[] v : pngCache.values()) if (v != null) n++;
        return n;
    }

    /** Sprint 1 headless diagnostic: number of `_material.png` companions
     *  actually loaded (layers that bake real PBR data instead of the
     *  synthesized-from-luma default). */
    public int companionTilesLoaded() {
        int n = 0;
        for (int[] v : matPngCache.values()) if (v != null) n++;
        return n;
    }

    // ------------------------------------------------------------------ tool sprites

    private static final int HANDLE = 0xFF6b4423; // wood brown (opaque)

    private static int toolHeadColor(bf.game.Tools.Tier tier, boolean bright) {
        int base = switch (tier) {
            case WOOD -> 0x9a6b32;
            case STONE -> 0x9a9a9a;
            case COPPER -> 0xe08a4a;
            case IRON -> 0xd8d8e0;
            case DIAMOND -> 0x4fd8d2;
        };
        float f = bright ? 1.35f : 0.62f;
        int r = (int) Math.clamp(((base >> 16) & 255) * f, 0, 255);
        int g = (int) Math.clamp(((base >> 8) & 255) * f, 0, 255);
        int b = (int) Math.clamp((base & 255) * f, 0, 255);
        return 0xFF000000 | (r << 16) | (g << 8) | b;
    }

    private static void putToolPx(int[] dst, float[] height, int off, int x, int y, int c) {
        if (x < 0 || x >= TILE || y < 0 || y >= TILE) return;
        dst[off + y * TILE + x] = c;
        height[off + y * TILE + x] = 0.6f;
    }

    private static void handle(int[] dst, float[] height, int off, int x0, int y0, int x1, int y1) {
        int dx = Integer.signum(x1 - x0), dy = Integer.signum(y1 - y0);
        int x = x0, y = y0;
        putToolPx(dst, height, off, x, y, shade(HANDLE, 0.8f));
        while (x != x1 || y != y1) {
            if (x != x1) x += dx;
            if (y != y1) y += dy;
            putToolPx(dst, height, off, x, y, HANDLE);
            putToolPx(dst, height, off, x + 1, y, shade(HANDLE, 0.75f)); // 2px thick handle
        }
    }

    /** Paints one 16x16 tool sprite (transparent background, diagonal handle, top-right head). */
    private void paintToolIcon(bf.game.Tools.Def td, int[] albedo, float[] height, int off) {
        int head = toolHeadColor(td.tier, false);
        int headHi = toolHeadColor(td.tier, true);
        switch (td.kind) {
            case PICKAXE -> {
                // curved head arc across the top-right, tips bending down
                int[][] arc = {{3, 5}, {3, 6}, {4, 4}, {4, 5}, {5, 4}, {6, 3}, {7, 3}, {8, 3}, {8, 2},
                        {9, 2}, {9, 3}, {10, 3}, {11, 4}, {12, 4}, {12, 5}, {13, 5}, {13, 6}, {14, 6}};
                for (int[] p : arc) {
                    putToolPx(albedo, height, off, p[0], p[1], head);
                    putToolPx(albedo, height, off, p[0], p[1] - 1, p[1] <= 3 ? head : headHi);
                }
                handle(albedo, height, off, 3, 13, 10, 4);
            }
            case AXE -> {
                int[][] blade = {{7, 2}, {8, 2}, {9, 2}, {10, 2}, {11, 2},
                        {6, 3}, {7, 3}, {8, 3}, {9, 3}, {10, 3}, {11, 3}, {12, 3},
                        {6, 4}, {7, 4}, {8, 4}, {9, 4}, {10, 4}, {11, 4}, {12, 4}, {13, 4},
                        {7, 5}, {8, 5}, {9, 5}, {10, 5}, {11, 5}, {12, 5},
                        {8, 6}, {9, 6}, {10, 6}};
                for (int[] p : blade) putToolPx(albedo, height, off, p[0], p[1], head);
                for (int[] p : blade) if (p[0] >= 11) putToolPx(albedo, height, off, p[0], p[1], headHi);
                handle(albedo, height, off, 2, 14, 7, 6);
            }
            case SHOVEL -> {
                int[][] scoop = {{9, 2}, {10, 2}, {11, 2},
                        {8, 3}, {9, 3}, {10, 3}, {11, 3}, {12, 3},
                        {8, 4}, {9, 4}, {10, 4}, {11, 4}, {12, 4},
                        {9, 5}, {10, 5}, {11, 5}, {10, 6}};
                for (int[] p : scoop) putToolPx(albedo, height, off, p[0], p[1], head);
                putToolPx(albedo, height, off, 10, 4, headHi);
                putToolPx(albedo, height, off, 9, 4, headHi);
                handle(albedo, height, off, 3, 14, 9, 6);
            }
            case SWORD -> {
                // blade: bright diagonal, tip at top-right
                for (int t = 0; t <= 7; t++) {
                    int x = 5 + t, y = 10 - t;
                    putToolPx(albedo, height, off, x, y, headHi);
                    putToolPx(albedo, height, off, x + 1, y, head);
                    putToolPx(albedo, height, off, x, y + 1, toolHeadColor(td.tier, false));
                }
                putToolPx(albedo, height, off, 13, 2, headHi);   // tip
                // crossguard perpendicular to the blade
                putToolPx(albedo, height, off, 4, 9, shade(HANDLE, 1.2f));
                putToolPx(albedo, height, off, 5, 11, shade(HANDLE, 1.2f));
                putToolPx(albedo, height, off, 6, 12, shade(HANDLE, 1.2f));
                putToolPx(albedo, height, off, 4, 10, HANDLE);
                putToolPx(albedo, height, off, 3, 11, HANDLE);
                putToolPx(albedo, height, off, 2, 12, HANDLE);
                putToolPx(albedo, height, off, 2, 13, shade(HANDLE, 0.75f));
                putToolPx(albedo, height, off, 3, 12, HANDLE);
            }
            default -> { }
        }
    }

    private static float hash(int a, int b, int c) {
        long h = (long) a * 0x9E3779B97F4A7C15L ^ (long) b * 0xC2B2AE3D27D4EB4FL ^ (long) c * 0x165667B19E3779F9L;
        h ^= h >>> 33; h *= 0xff51afd7ed558ccdL; h ^= h >>> 33;
        return ((h >>> 40) & 0xFFFFFF) / 16777215f;
    }

    /** Phase 7 layers-paint scratch: [0] = color ARGB, [1] = height float bits. */
    private final int[] layersOut = new int[2];

    /** Evaluates the authored layer stack for one pixel into layersOut.
     *  Layer kinds: fill | brick | noise | veins | scatter | bevel | gradient
    *  | outline - each blended over the running color with its authored alpha. */
    private void paintLayers(BlockRegistry.Tex t, int x, int y) {
        int c = 0xFF3A3F45;
        float h = 0.5f;
        for (BlockRegistry.Tex.Layer l : t.layers) {
            switch (l.kind) {
                case "fill" -> {
                    c = mix(c, l.color, l.colorAlpha);
                    h = 0.5f;
                }
                case "brick" -> {
                    // jittered row offsets so walls read weathered, not tiled
                    int row = y / l.h;
                    int jx = (int) (hash(l.seed + row, row, 77) * l.jitter * l.w);
                    int bx = (x + jx) % l.w;
                    boolean mortar = bx < l.line || (y % l.h) < l.line;
                    if (mortar) { c = mix(c, l.mortar, 0.95f); h = 0.30f; }
                    else { c = mix(c, shade(l.color, 0.92f + hash(l.seed, x, y) * 0.16f), 0.9f); h = 0.62f; }
                }
                case "noise" -> {
                    float n = vnoise2(l.seed, x / (float) Math.max(1, l.scale), y / (float) Math.max(1, l.scale));
                    int nc = mix(l.dark, l.light, Math.clamp(n / Math.max(0.05f, l.amount) * l.amount, 0f, 1f));
                    c = mix(c, nc, Math.min(1f, l.amount * (l.darkAlpha + l.lightAlpha) * 0.5f));
                    h += (n - 0.5f) * 0.10f;
                }
                case "veins" -> {
                    // thresholded value-noise ridge: thin mineral veins
                    float n = vnoise2(l.seed + 31, x / (float) Math.max(1, l.scale), y / (float) Math.max(1, l.scale));
                    float d = Math.abs(n - 0.5f);
                    if (d < l.amount * 0.5f) {
                        float w = 1f - d / Math.max(0.02f, l.amount * 0.5f);
                        c = mix(c, l.color, l.colorAlpha * w * 0.9f);
                        h += w * 0.05f;
                    }
                }
                case "scatter" -> {
                    if (hash(l.seed, x / Math.max(1, l.size), y / Math.max(1, l.size)) < l.amount) {
                        c = mix(c, l.color, l.colorAlpha * 0.9f);
                        h = 0.7f;
                    }
                }
                case "bevel" -> {
                    int b = Math.min(Math.min(x, y), Math.min(TILE - 1 - x, TILE - 1 - y));
                    if (b < l.width) {
                        boolean top = (x < y);   // top-left lit, bottom-right shaded
                        c = mix(c, top ? l.light : l.dark, (top ? l.lightAlpha : l.darkAlpha) * (1f - b / (float) l.width));
                        h = top ? 0.75f : 0.25f;
                    }
                }
                case "gradient" -> {
                    float g = "v".equals(l.dir) ? y / (float) (TILE - 1) : x / (float) (TILE - 1);
                    int gc = mix(l.from, l.to, g);
                    c = mix(c, gc, (l.fromAlpha + l.toAlpha) * 0.5f);
                }
                case "outline" -> {
                    int b = Math.min(Math.min(x, y), Math.min(TILE - 1 - x, TILE - 1 - y));
                    if (b == 0) { c = mix(c, l.color, l.colorAlpha); h = 0.4f; }
                }
                // Sprint 2A: DesignBridge v5 recipe export kinds (highbay panel,
                // forge grate, grate/bars...) - horizontal plank courses with
                // mortar seams (steel mesh reads as grating at h=2/line=1).
                case "planks" -> {
                    int row = y / Math.max(1, l.h);
                    int jx = (int) (hash(l.seed + row, row, 31) * l.jitter * Math.max(1, l.w));
                    int px = (x + jx) % Math.max(1, l.w);
                    boolean seam = (y % Math.max(1, l.h)) < l.line || px < l.line;
                    if (seam) { c = mix(c, l.mortar, 0.95f); h = 0.28f; }
                    else {
                        c = mix(c, shade(l.color, 0.92f + hash(l.seed + row * 17, x, y) * 0.18f), l.colorAlpha);
                        h = 0.62f;
                    }
                }
                // alternating bands of two colors with period `scale` px along dir.
                case "stripes" -> {
                    float g = "v".equals(l.dir) ? x / (float) Math.max(1, l.scale) : y / (float) Math.max(1, l.scale);
                    boolean bandA = ((int) Math.floor(g)) % 2 == 0;
                    int sc = bandA ? l.from : l.to;
                    c = mix(c, sc, 0.92f);
                    h = bandA ? 0.66f : 0.5f;
                    // soft band edge so the seam never aliases at distance
                    float frac = g - (float) Math.floor(g);
                    if (frac < 0.12f || frac > 0.88f) c = mix(c, shade(sc, 0.85f), 0.5f);
                }
                // sparse ordered dither sprinkle of one color at density `amount`.
                case "dither" -> {
                    if (hash(l.seed + 91, x, y) < l.amount) {
                        c = mix(c, l.color, l.colorAlpha * 0.85f);
                        h = 0.72f;
                    }
                }
                default -> { }
            }
        }
        layersOut[0] = 0xFF000000 | (c & 0xFFFFFF);
        layersOut[1] = Float.floatToIntBits(Math.clamp(h, 0.05f, 0.95f));
    }

    /** Smooth 2D value noise for the authored recipe layers (bilinear hash lattice). */
    private static float vnoise2(int seed, float x, float y) {
        int xi = (int) Math.floor(x), yi = (int) Math.floor(y);
        float fx = x - xi, fy = y - yi;
        fx = fx * fx * (3 - 2 * fx);
        fy = fy * fy * (3 - 2 * fy);
        float a = hash(seed, xi, yi), b = hash(seed, xi + 1, yi);
        float c2 = hash(seed, xi, yi + 1), d = hash(seed, xi + 1, yi + 1);
        return a + (b - a) * fx + (c2 - a) * fy + (a - b - c2 + d) * fx * fy;
    }

    private static int rgb(int r, int g, int b) {
        r = Math.clamp(r, 0, 255); g = Math.clamp(g, 0, 255); b = Math.clamp(b, 0, 255);
        return 0xFF000000 | (r << 16) | (g << 8) | b;
    }

    private static int mix(int a, int b, float t) {
        int ar = (a >> 16) & 255, ag = (a >> 8) & 255, ab = a & 255;
        int br = (b >> 16) & 255, bg = (b >> 8) & 255, bb = b & 255;
        return rgb((int) (ar + (br - ar) * t), (int) (ag + (bg - ag) * t), (int) (ab + (bb - ab) * t));
    }

    private static int shade(int c, float f) {
        int r = (int) (((c >> 16) & 255) * f), g = (int) (((c >> 8) & 255) * f), b = (int) ((c & 255) * f);
        return rgb(r, g, b);
    }

    /** Paints one 16x16 tile into dst at pixel offset. Returns rough height field via heightOut. */
    private void paint(String style, BlockRegistry.Tex t, int[] dst, int off, float[] height) {
        int base = t.base, accent = t.accent;
        float spread = Math.max(1, t.spread);
        int seed = t.seed;
        for (int y = 0; y < TILE; y++)
            for (int x = 0; x < TILE; x++) {
                float n = hash(seed, x, y);
                int c = base;
                float h = 0.5f;
                switch (style) {
                    case "flat" -> { c = base; h = 0.5f; }
                    case "speckle" -> {
                        c = mix(base, accent, Math.min(1, n * 32f / spread));
                        c = shade(c, 0.92f + hash(seed + 7, x, y) * 0.16f);
                        h = 0.45f + n * 0.2f;
                    }
                    case "grass_side" -> {
                        int edge = 3 + (int) (hash(seed + 3, x, 0) * 3);
                        if (y < edge) { c = mix(base, accent, n * 24f / spread); h = 0.75f; }
                        else { c = mix(base, accent, Math.min(1, hash(seed, x, y) * 26f / spread)); h = 0.4f; }
                        if (y == edge) c = shade(c, 0.8f);
                    }
                    case "snow_side" -> {
                        int edge = 3 + (int) (hash(seed + 3, x, 0) * 3);
                        if (y < edge) { c = mix(base, accent, n * 10f / spread); h = 0.8f; }
                        else { c = mix(base, accent, hash(seed, x, y) * 22f / spread); h = 0.4f; }
                    }
                    case "log_top" -> {
                        float dx = x - 7.5f, dy = y - 7.5f;
                        float r = (float) Math.sqrt(dx * dx + dy * dy);
                        c = ((int) (r * 0.9f) % 2 == 0) ? base : accent;
                        c = mix(c, shade(accent, 1.25f), r > 6.5f ? 1f : 0f);
                        c = shade(c, 0.94f + hash(seed, x, y) * 0.12f);
                        h = 0.6f - r * 0.02f;
                    }
                    case "log_side" -> {
                        float streak = hash(seed + x * 13, 0, 0);
                        c = streak < 0.22f ? accent : base;
                        if (hash(seed + 5, x, y) < 0.05f) c = shade(accent, 0.8f);
                        c = shade(c, 0.9f + hash(seed + 11, x, y / 3) * 0.2f);
                        h = streak < 0.22f ? 0.35f : 0.55f;
                    }
                    case "planks" -> {
                        int row = y / 4;
                        c = mix(base, accent, hash(seed + row * 17, x, 0) * 30f / spread);
                        if (y % 4 == 0) c = shade(accent, 0.7f);
                        int joint = (row % 2 == 0 ? 4 : 12);
                        if (x == joint) c = shade(accent, 0.72f);
                        c = shade(c, 0.95f + hash(seed, x, y) * 0.1f);
                        h = (y % 4 == 0) ? 0.2f : 0.55f + hash(seed, x, y) * 0.1f;
                    }
                    case "cobble" -> {
                        int cx = (x / 5) * 5, cy = (y / 5) * 5;
                        float cell = hash(seed, cx, cy);
                        boolean edgeX = (x % 5 == 0 || y % 5 == 0);
                        c = edgeX ? shade(accent, 0.9f) : mix(base, accent, cell * 20f / spread);
                        float dx = x - cx - 2, dy = y - cy - 2;
                        h = edgeX ? 0.25f : 0.7f - (dx * dx + dy * dy) * 0.012f;
                        c = shade(c, 0.94f + hash(seed, x, y) * 0.12f);
                    }
                    case "gravel" -> {
                        c = hash(seed + x / 2, y / 2, 0) < 0.5f ? base : accent;
                        c = shade(c, 0.85f + hash(seed, x, y) * 0.3f);
                        h = 0.5f + hash(seed, x, y) * 0.25f;
                    }
                    case "leaves" -> {
                        float hole = hash(seed, x, y);
                        if (hole < 0.08f) { dst[off + y * TILE + x] = 0; height[off + y * TILE + x] = 0; continue; }
                        c = mix(base, accent, Math.min(1, hole * 40f / spread));
                        if (hash(seed + 9, x, y) < 0.18f) c = shade(c, 1.18f);
                        h = 0.55f + hash(seed + 2, x, y) * 0.25f;
                    }
                    case "water" -> {
                        float wave = (float) Math.sin((x + y * 0.6) * 0.8 + hash(seed, 0, 0) * 6.28f) * 0.5f + 0.5f;
                        c = mix(base, accent, wave * 0.6f);
                        h = 0.5f + wave * 0.2f;
                    }
                    case "glass" -> {
                        boolean border = x == 0 || y == 0 || x == TILE - 1 || y == TILE - 1;
                        boolean shine = (x + y) == 6 || (x + y) == 7;
                        if (border) { c = shade(base, 1.1f); h = 0.9f; }
                        else if (shine) { c = mix(base, accent, 0.8f); h = 0.7f; }
                        else { c = base; h = 0.4f; }
                    }
                    case "chaos" -> {
                        float v = 0;
                        for (int o = 1; o <= 3; o++) v += hash(seed + o, x / o, y / o) / o;
                        c = mix(base, accent, Math.min(1, v * 40f / spread));
                        h = 0.5f + v * 0.25f;
                    }
                    case "ore" -> {
                        c = mix(base, shade(accent, 0.4f), hash(seed, x, y) * 26f / spread);
                        // ore blobs
                        float blob = 0;
                        for (int k = 0; k < 5; k++) {
                            float bx = hash(seed + k * 3, 1, 0) * 14, by = hash(seed + k * 3, 0, 1) * 14;
                            float d = (x - bx) * (x - bx) + (y - by) * (y - by);
                            blob = Math.max(blob, 4.5f - d);
                        }
                        if (blob > 0) { c = accent; h = 0.85f; } else h = 0.4f + hash(seed, x, y) * 0.15f;
                    }
                    case "gem" -> {
                        c = mix(base, shade(accent, 0.4f), hash(seed, x, y) * 26f / spread);
                        float blob = 0;
                        for (int k = 0; k < 4; k++) {
                            float bx = 2 + hash(seed + k * 5, 1, 0) * 11, by = 2 + hash(seed + k * 5, 0, 1) * 11;
                            float d = Math.abs(x - bx) + Math.abs(y - by);
                            blob = Math.max(blob, 2.2f - d);
                        }
                        if (blob > 0) { c = shade(accent, 0.9f + hash(seed, x, y) * 0.4f); h = 0.9f; }
                        else h = 0.4f;
                    }
                    case "glow" -> {
                        float v = 0;
                        for (int k = 0; k < 4; k++) {
                            float bx = hash(seed + k, 1, 0) * 15, by = hash(seed + k, 0, 1) * 15;
                            float d = (float) Math.sqrt((x - bx) * (x - bx) + (y - by) * (y - by));
                            v = Math.max(v, Math.max(0, 5 - d) / 5f);
                        }
                        c = mix(base, accent, 0.35f + v * 0.65f);
                        h = 0.5f + v * 0.3f;
                    }
                    case "bricks" -> {
                        int row = y / 4;
                        boolean mortar = (y % 4 == 3) || ((x + (row % 2) * 4) % 8 == 7);
                        c = mortar ? accent : mix(base, shade(accent, 1.1f), hash(seed + row, x, 0) * 22f / spread);
                        h = mortar ? 0.25f : 0.65f;
                        c = shade(c, 0.95f + hash(seed, x, y) * 0.1f);
                    }
                    case "striated" -> {
                        float band = (float) Math.sin(y * 0.9 + hash(seed + x / 4, 0, 0) * 2.2f) * 0.5f + 0.5f;
                        c = mix(base, accent, band * 0.7f + hash(seed, x, y) * 18f / spread * 0.3f);
                        h = 0.45f + band * 0.15f;
                    }
                    case "mossy" -> {
                        int cx = (x / 5) * 5, cy = (y / 5) * 5;
                        float cell = hash(seed, cx, cy);
                        boolean edgeX = (x % 5 == 0 || y % 5 == 0);
                        c = edgeX ? shade(accent, 0.85f) : mix(base, accent, cell * 16f / spread);
                        float m = hash(seed + 21, x / 2, y / 2);
                        if (m > 0.6f) c = mix(c, accent, 0.75f);
                        h = edgeX ? 0.25f : 0.68f;
                    }
                    case "stonebrick" -> {
                        boolean mortar = (y % 8 == 7) || (x % 8 == 7) || ((x / 8 + y / 8) % 2 == 1 && (y % 8 == 3));
                        c = mortar ? accent : mix(base, shade(accent, 1.2f), hash(seed + x / 8, y / 8, 0) * 14f / spread);
                        if (!mortar && hash(seed, x, y) < 0.1f) c = shade(c, 0.85f);
                        h = mortar ? 0.22f : 0.62f;
                    }
                    case "lantern" -> {
                        boolean frame = x < 2 || y < 2 || x > 13 || y > 13 || (x % 4 == 0 && y % 4 == 0);
                        c = frame ? base : mix(accent, shade(accent, 1.3f), hash(seed, x, y) * 0.5f);
                        h = frame ? 0.8f : 0.5f;
                    }
                    case "crystal" -> {
                        float d = (x * 3 + y * 2) % 9;
                        c = mix(base, accent, d / 9f * 0.8f + hash(seed, x, y) * 0.2f);
                        if ((x + y) % 7 == 0) c = shade(accent, 1.35f);
                        h = 0.5f + d / 18f;
                    }
                    case "metal" -> {
                        c = mix(base, accent, hash(seed + x, 0, 0) * 40f / spread);
                        if (x % 5 == 2 && y % 5 == 2) c = shade(accent, 1.2f);
                        if (x == 0 || x == 15) c = shade(base, 0.85f);
                        h = 0.55f + hash(seed + x, y, 0) * 0.06f;
                    }
                    case "wool" -> {
                        c = mix(base, accent, hash(seed + x / 2, y / 2, 0) * 50f / spread);
                        c = shade(c, 0.96f + hash(seed, x, y) * 0.08f);
                        h = 0.5f + hash(seed + x / 2, y / 2, 1) * 0.1f;
                    }
                    case "concrete" -> {
                        c = mix(base, accent, hash(seed, x, y) * 12f / spread);
                        h = 0.5f;
                    }
                    case "prismarine" -> {
                        int cx = (x / 8) * 8, cy = (y / 8) * 8;
                        c = mix(base, accent, hash(seed + cx, cy, 0) * 26f / spread);
                        if (x % 8 == 0 || y % 8 == 0) c = shade(c, 0.85f);
                        if (hash(seed + 3, x, y) < 0.08f) c = shade(c, 0.8f);
                        h = (x % 8 == 0 || y % 8 == 0) ? 0.3f : 0.55f;
                    }
                    case "sea_lantern" -> {
                        int cx = (x / 4) * 4, cy = (y / 4) * 4;
                        float d = Math.max(Math.abs(x - cx - 1.5f), Math.abs(y - cy - 1.5f));
                        c = d > 1.2f ? base : mix(accent, shade(accent, 1.35f), 1 - d / 1.5f);
                        h = 0.6f - d * 0.1f;
                    }
                    case "coral" -> {
                        boolean branch = ((x * 7 + y * 5) % 11 < 2) || ((x * 5 + y * 13) % 9 < 2);
                        c = branch ? shade(accent, 1.1f) : mix(base, accent, hash(seed, x, y) * 30f / spread);
                        h = branch ? 0.8f : 0.45f;
                    }
                    case "lava" -> {
                        float v = 0;
                        for (int o = 1; o <= 3; o++)
                            v += hash(seed + o, x / (4 - o), y / (4 - o)) / o;
                        c = mix(base, accent, Math.min(1, v * 60f / spread));
                        if (hash(seed + 9, x / 2, y / 2) > 0.82f) c = shade(accent, 1.4f);
                        h = 0.4f + v * 0.2f;
                    }
                    case "grass_blades", "seagrass" -> {
                        float blade = hash(seed + x, 0, 0);
                        int bh = (int) (4 + blade * 9);
                        if (blade > 0.28f && (TILE - 1 - y) < bh && (x % 3 == (int) (blade * 3) % 3)) {
                            c = mix(base, accent, hash(seed, x, y) * 0.8f);
                            h = 0.6f;
                        } else { dst[off + y * TILE + x] = 0; height[off + y * TILE + x] = 0; continue; }
                    }
                    case "flower" -> {
                        boolean stem = x == 7 && y > 9;
                        boolean stem2 = (x == 6 || x == 8) && y > 11;
                        float dx = x - 7.5f, dy = y - 4.5f;
                        boolean blossom = dx * dx + dy * dy < 9;
                        if (stem || stem2) { c = base; h = 0.6f; }
                        else if (blossom) { c = (Math.abs(dx) < 1 && Math.abs(dy) < 1) ? shade(accent, 0.5f) : accent; h = 0.9f; }
                        else { dst[off + y * TILE + x] = 0; height[off + y * TILE + x] = 0; continue; }
                    }
                    case "vine" -> {
                        int wig = 7 + (int) (Math.sin(y * 0.55 + hash(seed, 0, 0) * 5) * 4);
                        boolean on = Math.abs(x - wig) < 1 || (hash(seed + y, x, 0) > 0.93f && y % 3 == 0);
                        if (on) { c = mix(base, accent, hash(seed, x, y) * 0.7f); h = 0.6f; }
                        else { dst[off + y * TILE + x] = 0; height[off + y * TILE + x] = 0; continue; }
                    }
                    case "lily_pad" -> {
                        float dx = x - 7.5f, dy = y - 7.5f;
                        float r = (float) Math.sqrt(dx * dx + dy * dy);
                        boolean notch = dy > 0 && Math.abs(dx) < 1.6f && r < 6.5f;
                        if (r < 6.8f && !notch) { c = mix(base, accent, r / 7f * 0.8f); h = 0.7f; }
                        else { dst[off + y * TILE + x] = 0; height[off + y * TILE + x] = 0; continue; }
                    }
                    case "cactus_top" -> {
                        float dx = x - 7.5f, dy = y - 7.5f;
                        float r = (float) Math.sqrt(dx * dx + dy * dy);
                        c = r < 6.6f ? base : shade(base, 0.8f);
                        if (r < 2.2f) c = accent;
                        if (hash(seed, x, y) > 0.9f) c = shade(accent, 1.3f);
                        h = 0.6f;
                    }
                    case "cactus_side" -> {
                        int rib = x % 4;
                        c = rib == 0 ? shade(base, 0.85f) : mix(base, accent, hash(seed, x, y) * 0.5f);
                        if (rib == 2 && y % 5 == 2) c = shade(accent, 1.4f);
                        h = rib == 0 ? 0.35f : 0.65f;
                    }
                    case "sugar_cane" -> {
                        boolean stalk = x == 3 || x == 8 || x == 12;
                        if (stalk) { c = mix(base, accent, (y % 5) / 5f * 0.6f); h = 0.65f; }
                        else { dst[off + y * TILE + x] = 0; height[off + y * TILE + x] = 0; continue; }
                    }
                    case "wheat" -> {
                        boolean stalk = (x % 4 == 1);
                        boolean head = stalk && y < 5;
                        if (stalk) { c = head ? accent : base; h = 0.6f; }
                        else if ((x % 4 == 0 || x % 4 == 2) && y < 6 && y > 1) { c = shade(accent, 1.15f); h = 0.7f; }
                        else { dst[off + y * TILE + x] = 0; height[off + y * TILE + x] = 0; continue; }
                    }
                    case "pumpkin_top" -> {
                        float dx = x - 7.5f, dy = y - 7.5f;
                        float r = (float) Math.sqrt(dx * dx + dy * dy);
                        boolean rib = ((int) (Math.atan2(dy, dx) * 2.5f + 8)) % 2 == 0;
                        c = mix(base, accent, rib ? 0.55f : 0.1f);
                        if (r < 2) c = rgb(90, 70, 40);
                        h = 0.6f + (2 - r) * 0.05f;
                    }
                    case "pumpkin_side" -> {
                        boolean rib = x % 5 == 0;
                        c = rib ? shade(accent, 0.9f) : mix(base, accent, hash(seed, x, y) * 0.3f);
                        c = shade(c, 0.95f + hash(seed + 1, x, y) * 0.1f);
                        h = rib ? 0.3f : 0.6f;
                    }
                    case "melon_top" -> {
                        c = mix(base, accent, hash(seed + x / 3, y / 3, 0) * 0.7f);
                        h = 0.5f + hash(seed, x, y) * 0.15f;
                    }
                    case "melon_side" -> {
                        boolean stripe = (x / 3) % 2 == 0;
                        c = stripe ? base : accent;
                        c = shade(c, 0.96f + hash(seed, x, y) * 0.08f);
                        h = stripe ? 0.55f : 0.45f;
                    }
                    case "hay_top" -> {
                        boolean cross = x % 8 == 0 || y % 8 == 0;
                        c = cross ? shade(accent, 0.8f) : mix(base, accent, hash(seed, x, y) * 0.5f);
                        h = cross ? 0.35f : 0.6f;
                    }
                    case "hay_side" -> {
                        c = mix(base, accent, hash(seed + x, y / 4, 0) * 0.6f);
                        if (y % 4 == 0) c = shade(c, 0.85f);
                        h = 0.5f + hash(seed, x, y) * 0.15f;
                    }
                    case "kelp" -> {
                        int wig = 7 + (int) (Math.sin(y * 0.4 + hash(seed, 0, 0) * 4) * 3);
                        boolean stem = Math.abs(x - wig) <= 1;
                        boolean leaf = (y % 3 == 1) && Math.abs(x - wig) <= 3 && !stem;
                        if (stem || leaf) { c = mix(base, accent, (leaf ? 0.7f : 0.3f) + hash(seed, x, y) * 0.2f); h = 0.6f; }
                        else { dst[off + y * TILE + x] = 0; height[off + y * TILE + x] = 0; continue; }
                    }
                    case "dead_bush" -> {
                        boolean trunk = x == 7 && y > 6;
                        boolean branch = (Math.abs(x - 7) + Math.abs(y - 12)) % 5 == 0 && y < 12 && Math.abs(x - 7) < 5 && y > 6;
                        if (trunk || branch) { c = mix(base, accent, hash(seed, x, y) * 0.6f); h = 0.5f; }
                        else { dst[off + y * TILE + x] = 0; height[off + y * TILE + x] = 0; continue; }
                    }
                    case "fern" -> {
                        int mid = 7 + (int) (Math.sin(y * 0.7) * 2);
                        boolean frond = (y > 3) && Math.abs(x - mid) < (y / 3) && (y % 2 == 0 || Math.abs(x - mid) < 1);
                        if (frond) { c = mix(base, accent, hash(seed, x, y) * 0.6f); h = 0.6f; }
                        else { dst[off + y * TILE + x] = 0; height[off + y * TILE + x] = 0; continue; }
                    }
                    case "mushroom" -> {
                        float dx = x - 7.5f;
                        boolean stem = Math.abs(dx) < 1.6f && y > 7;
                        boolean cap = y >= 3 && y <= 8 && Math.abs(dx) < (9 - y);
                        if (cap) { c = (hash(seed + x, y / 2, 0) > 0.75f) ? shade(accent, 1.25f) : accent; h = 0.85f; }
                        else if (stem) { c = shade(base, 0.95f + hash(seed, x, y) * 0.1f); h = 0.5f; }
                        else { dst[off + y * TILE + x] = 0; height[off + y * TILE + x] = 0; continue; }
                    }
                    case "torch" -> {
                        boolean stick = x >= 7 && x <= 8 && y >= 4;
                        boolean tip = y >= 2 && y <= 4 && x >= 6 && x <= 9;
                        if (tip) { c = mix(accent, shade(accent, 1.5f), hash(seed, x, y) * 0.6f); h = 0.95f; }
                        else if (stick) { c = mix(base, shade(accent, 0.9f), hash(seed, x, y) * 0.3f); h = 0.5f; }
                        else { dst[off + y * TILE + x] = 0; height[off + y * TILE + x] = 0; continue; }
                    }
                    // Phase 3A: resonance-locked monolith plating - dark engineered
                    // slate with faint cyan resonance ridges (boss arena shell)
                    case "monolith" -> {
                        boolean ridge = (x + (y % 8 < 4 ? 0 : 1)) % 8 == 0;
                        boolean edge = x == 0 || y == 0 || x == TILE - 1 || y == TILE - 1;
                        if (edge || ridge) c = mix(base, accent, 0.45f + hash(seed, x, y) * 0.15f);
                        else c = mix(base, shade(base, 0.85f), hash(seed, x, y) * 0.5f);
                        h = ridge ? 0.8f : edge ? 0.9f : 0.55f;
                    }
                    // Phase 3A: structural collapse debris - broken grey chunks
                    case "rubble" -> {
                        float rn = hash(seed + (x / 3), y / 3, 0);
                        boolean chunkEdge = hash(seed, x * 3 + 1, y * 3 + 1) > 0.55f
                                && (x % 3 == 0 || y % 3 == 0);
                        c = chunkEdge ? shade(accent, 0.85f) : mix(base, accent, n * 0.7f);
                        c = shade(c, 0.9f + hash(seed, x, y) * 0.25f);
                        h = 0.45f + n * 0.3f;
                    }
                    // Phase 4: oxidized metal - rust blooms over dark iron
                    case "weathered" -> {
                        float rust = hash(seed + x / 3, y / 3, 2);
                        c = rust > 0.55f ? mix(base, accent, (rust - 0.55f) * 2.2f) : base;
                        if (hash(seed + 5, x, y) < 0.06f) c = accent;   // pitting
                        c = shade(c, 0.9f + hash(seed, x, y) * 0.2f);
                        h = rust > 0.55f ? 0.62f : 0.5f;
                    }
                    // Phase 4: industrial warning stripes (amber / near-black diagonal)
                    case "hazard" -> {
                        boolean stripe = ((x + y) / 3) % 2 == 0;
                        c = stripe ? base : accent;
                        if ((x + y) % 3 == 0) c = shade(c, 0.85f);   // worn groove
                        c = shade(c, 0.94f + hash(seed, x, y) * 0.12f);
                        h = stripe ? 0.6f : 0.3f;
                    }
                    // Phase 4: emissive machine panel (faction language: the
                    // albedo tile itself is the glow color; vEmis=1 in the mesh
                    // multiplies it to HDR through the chunk shader)
                    case "machine_glow" -> {
                        boolean frame = x < 1 || y < 1 || x > 14 || y > 14 || (x % 5 == 0 && y % 5 == 0);
                        float core = Math.max(0, 6 - Math.abs(x - 7.5f) - Math.abs(y - 7.5f)) / 6f;
                        if (frame) { c = accent; h = 0.7f; }
                        else { c = mix(base, shade(base, 1.35f), core * 0.8f); h = 0.55f; }
                    }
                    // Phase 7: authored DesignBridge Studio texture recipe -
                    // fill/brick/noise/veins/scatter/bevel/gradient/outline layers
                    case "layers" -> {
                        paintLayers(t, x, y);
                        c = layersOut[0];
                        h = Float.intBitsToFloat(layersOut[1]);
                    }
                    // Phase 8: shipped 16x16 PNG tile (Wave 3 texture export)
                    case "png" -> {
                        int[] px = pngPixels(t.png != null ? t.png : t.paint);
                        if (px != null) {
                            int argb = px[y * TILE + x];
                            int a = (argb >>> 24) & 255;
                            if (a == 0) { // transparent cutout texel
                                dst[off + y * TILE + x] = 0;
                                height[off + y * TILE + x] = 0;
                                continue;
                            }
                            c = argb;
                            // relief height from luma (0..1) - feeds POM
                            h = Math.clamp((0.2126f * ((c >> 16) & 255)
                                    + 0.7152f * ((c >> 8) & 255)
                                    + 0.0722f * (c & 255)) / 255f, 0f, 1f);
                        } else {
                            c = base; h = 0.5f; // missing file: flat fallback
                        }
                    }
                    default -> {
                        c = base;
                        h = 0.5f;
                    }
                }
                // Round 4 Issue B hardening: when the tile is fully opaque,
                // FORCE the 0xFF alpha nibble no matter what the paint style
                // produced (raw base/accent assignments must never leak
                // alpha-0 pixels into an opaque block - see-through holes).
                dst[off + y * TILE + x] = (t.alpha < 255) ? (t.alpha << 24 | (c & 0xFFFFFF))
                        : (0xFF000000 | (c & 0xFFFFFF));
                height[off + y * TILE + x] = h;
            }
    }

    /** Bakes all block tiles (+ crack overlays + tool icons + data-item sprites + hand); assigns layer indices. */
    public void bake(BlockRegistry reg) {
        layerMaterialOverride.clear();   // Sprint 1: fresh bake, fresh companion set
        MATERIAL_LAYERS.clear();         // PART 1: fresh bake, fresh material-stem set
        BLOCK_TEXTURE_LAYERS.clear();   // PART 1: fresh bake, fresh block-texture map
        java.util.List<String> materialStems = new java.util.ArrayList<>();
        for (String stem : materialStemList())
            if (loadPngTile(stem + ".png") != null) materialStems.add(stem);
        bf.game.ItemRegistry ir = bf.game.ItemRegistry.get();   // ensure items.json is loaded
        int n = BlockRegistry.CRACK_STAGES + bf.game.Tools.all().size() + 1; // cracks + tool icons + hand layer
        for (BlockRegistry.Def d : reg.all()) n += (d.top != d.side || d.bottom != d.side) ? 3 : 1;
        n += ir.explicitItems().size();                        // data items (stick, coal, strata_core...)
        n += materialStems.size();                             // PART 1: standalone material textures
        layers = Math.max(1, n);
        albedo = new int[layers * TILE * TILE];
        mat = new int[layers * TILE * TILE];
        avg = new int[layers];
        float[] height = new float[layers * TILE * TILE];
        this.heightArr = height;

        int li = 0;
        for (BlockRegistry.Def d : reg.all()) {
            boolean multi = (d.top != d.side) || (d.bottom != d.side);
            if (!multi) {
                captureMaterialCompanion(d.top, li);
                if ("png".equals(d.top.paint) && d.top.png != null) BLOCK_TEXTURE_LAYERS.put(d.top.png, li);
                paint(d.top.paint, d.top, albedo, li * TILE * TILE, height);
                d.layerTop = d.layerBottom = d.layerSide = li;
                finishLayer(li, d, false);
                li++;
            } else {
                captureMaterialCompanion(d.top, li);
                paint(d.top.paint, d.top, albedo, li * TILE * TILE, height);
                d.layerTop = li; finishLayer(li, d, false); li++;
                captureMaterialCompanion(d.bottom, li);
                paint(d.bottom.paint, d.bottom, albedo, li * TILE * TILE, height);
                d.layerBottom = li; finishLayer(li, d, false); li++;
                captureMaterialCompanion(d.side, li);
                paint(d.side.paint, d.side, albedo, li * TILE * TILE, height);
                d.layerSide = li; finishLayer(li, d, true); li++;
            }
        }

        // break-stage crack overlays (used by HandRenderer): transparent bg, growing cracks
        BlockRegistry.setCrackBase(li);
        for (int stage = 0; stage < BlockRegistry.CRACK_STAGES; stage++) {
            int off = li * TILE * TILE;
            for (int i = 0; i < TILE * TILE; i++) { albedo[off + i] = 0; height[off + i] = 0; }
            java.util.Random cr = new java.util.Random(9000 + stage * 131);
            int branches = 2 + stage;
            for (int b = 0; b < branches; b++) {
                int cx = 3 + cr.nextInt(10), cy = 3 + cr.nextInt(10);
                int len = 3 + stage + cr.nextInt(3);
                int dx = cr.nextInt(3) - 1, dy = cr.nextInt(3) - 1;
                for (int k = 0; k < len; k++) {
                    int px = Math.clamp(cx + dx * k, 0, TILE - 1);
                    int py = Math.clamp(cy + dy * k, 0, TILE - 1);
                    albedo[off + py * TILE + px] = 0xB4141414; // dark translucent crack
                    height[off + py * TILE + px] = 0.15f;
                    if (cr.nextInt(3) == 0) dx = cr.nextInt(3) - 1;
                    if (cr.nextInt(3) == 0) dy = cr.nextInt(3) - 1;
                }
            }
            long r = 0, g = 0, bl = 0; int cnt = 0;
            for (int i = 0; i < TILE * TILE; i++) {
                int c2 = albedo[off + i];
                if ((c2 >>> 24) == 0) continue;
                r += (c2 >> 16) & 255; g += (c2 >> 8) & 255; bl += c2 & 255; cnt++;
            }
            if (cnt == 0) { avg[li] = 0xFF141414; }
            else avg[li] = 0xFF000000 | (((int) (r / cnt)) << 16) | (((int) (g / cnt)) << 8) | (int) (bl / cnt);
            layerOwner = Blocks.STONE;
            li++;
        }

        // tool icons (item id space >= 1000): hand-drawn procedural sprites
        for (bf.game.Tools.Def td : bf.game.Tools.all()) {
            int off = li * TILE * TILE;
            for (int i = 0; i < TILE * TILE; i++) { albedo[off + i] = 0; height[off + i] = 0; }
            paintToolIcon(td, albedo, height, off);
            td.layer = li;
            long r = 0, g = 0, bl = 0; int cnt = 0;
            for (int i = 0; i < TILE * TILE; i++) {
                int c2 = albedo[off + i];
                if ((c2 >>> 24) == 0) continue;
                r += (c2 >> 16) & 255; g += (c2 >> 8) & 255; bl += c2 & 255; cnt++;
            }
            avg[li] = cnt == 0 ? 0xFF888888
                    : 0xFF000000 | (((int) (r / cnt)) << 16) | (((int) (g / cnt)) << 8) | (int) (bl / cnt);
            layerOwner = Blocks.STONE;
            li++;
        }

        // Phase 2B data-item sprites (stick, coal, strata_core, ...)
        for (bf.game.ItemRegistry.ItemDef id2 : ir.explicitItems()) {
            int off = li * TILE * TILE;
            for (int i = 0; i < TILE * TILE; i++) { albedo[off + i] = 0; height[off + i] = 0; }
            paintItemIcon(id2, albedo, height, off);
            id2.layer = li;
            avg[li] = avgOf(off);
            layerOwner = Blocks.STONE;
            li++;
        }

        // first-person empty-hand sprite (forearm silhouette, warm skin tone)
        handLayerIdx = li;
        paintHandSprite(albedo, height, li * TILE * TILE);
        avg[li] = avgOf(li * TILE * TILE);
        layerOwner = Blocks.STONE;
        li++;

        // PART 1: standalone Design Bridge MATERIAL textures (the 10-PNG
        // batch): real texels + luma relief, luma-synthesized PBR (no
        // _material.png companions ship with this batch - verified).
        for (String stem : materialStems) {
            int off = li * TILE * TILE;
            int[] px = loadPngTile(stem + ".png");
            for (int y = 0; y < TILE; y++)
                for (int x = 0; x < TILE; x++) {
                    int i = y * TILE + x;
                    if (px != null) {
                        int argb = px[i];
                        albedo[off + i] = (argb >>> 24) == 0 ? 0 : (0xFF000000 | (argb & 0xFFFFFF));
                        height[off + i] = Math.clamp((0.2126f * ((argb >> 16) & 255)
                                + 0.7152f * ((argb >> 8) & 255) + 0.0722f * (argb & 255)) / 255f, 0f, 1f);
                    } else {
                        albedo[off + i] = 0xFF888888;
                        height[off + i] = 0.5f;
                    }
                }
            MATERIAL_LAYERS.put(stem, li);
            avg[li] = avgOf(off);
            layerOwner = Blocks.STONE;
            li++;
        }

        // material map from heights: sobel normals + roughness/metallic.
        // Sprint 1: a layer whose "png" tile shipped a `<name>_material.png`
        // companion bakes THAT data directly (RG = tangent normal.xy,
        // B = metallic, A = roughness) - no synthesis. The shader sampler
        // contract in chunk.frag is untouched: the companion simply replaces
        // the texel data inside the same uMat texture-array layer.
        for (int l = 0; l < layers; l++) {
            int off = l * TILE * TILE;
            int[] comp = layerMaterialOverride.get(l);
            if (comp != null) {
                for (int i = 0; i < TILE * TILE; i++) {
                    int m = comp[i];
                    // companion ARGB: A=rough, R=nx, G=ny, B=metal -> repack
                    // into the int layout the upload loop maps onto GPU RGBA
                    // (int B field -> GPU R, G -> G, int R field -> GPU B, A -> A)
                    mat[off + i] = ((m >>> 24) << 24) | ((m & 0xFF) << 16) | (m & 0xFF00) | ((m >> 16) & 0xFF);
                }
                continue;
            }
            float rough = reg.def(blockIdOfLayer(l)).roughness();
            float metal = reg.def(blockIdOfLayer(l)).metallic();
            // PART 1: standalone material layers carry their own heuristic PBR
            // (the synthesized path below reads the owning BLOCK's values)
            if (blockIdOfLayer(l) <= 0) { rough = 0.72f; metal = 0.08f; }
            if (blockIdOfLayer(l) == Blocks.STONE && layerMaterialOverride.get(l) == null) {
                // standalone/tool/hand/crack layers all carry layerOwner=STONE:
                // give the metallic material stems their steel/brass character
                String owner = stemOfLayer(l);
                if (owner != null && (owner.contains("steel") || owner.contains("iron")
                        || owner.contains("brass") || owner.contains("mirror"))) {
                    rough = 0.38f; metal = 0.85f;
                } else if (owner != null && (owner.contains("glass") || owner.contains("lantern"))) {
                    rough = 0.12f; metal = 0.0f;
                }
            }
            for (int y = 0; y < TILE; y++)
                for (int x = 0; x < TILE; x++) {
                    float hl = height[off + y * TILE + ((x + TILE - 1) % TILE)];
                    float hr = height[off + y * TILE + ((x + 1) % TILE)];
                    float hu = height[off + ((y + TILE - 1) % TILE) * TILE + x];
                    float hd = height[off + ((y + 1) % TILE) * TILE + x];
                    float nx = (hl - hr) * 2.2f, ny = (hu - hd) * 2.2f;
                    int mx = (int) Math.clamp(128 + nx * 60, 0, 255);
                    int my = (int) Math.clamp(128 + ny * 60, 0, 255);
                    int mb = (int) (metal * 255);
                    int ma = (int) Math.clamp((rough + (hash(l, x, y) - 0.5f) * 0.16f) * 255, 8, 255);
                    mat[off + y * TILE + x] = (ma << 24) | (mb << 16) | (my << 8) | mx;
                }
        }
    }

    /** Sprint 1: registers the `<name>_material.png` companion of a "png"
     *  paint-kind tile for one atlas layer. No companion on disk = no entry
     *  (the layer keeps the fully backward-compatible synthesized material). */
    private void captureMaterialCompanion(BlockRegistry.Tex t, int layer) {
        layerMaterialOverride.remove(layer);
        if (t == null || !"png".equals(t.paint)) return;
        String key = t.png != null ? t.png : t.paint;   // same key resolution as pngPixels
        int[] comp = materialPixels(key);
        if (comp != null) layerMaterialOverride.put(layer, comp);
    }

    /** PART 1: the standalone material texture stem owning a layer, or null
     *  (used by the PBR heuristic above). */
    private String stemOfLayer(int layer) {
        for (var e : MATERIAL_LAYERS.entrySet())
            if (e.getValue() == layer) return e.getKey();
        return null;
    }

    /** PART 1: the standalone material stem list - textures/materials.txt on
     *  disk first (future batches), else the shipped 10-texture batch. */
    private static java.util.List<String> materialStemList() {
        java.util.List<String> out = new java.util.ArrayList<>();
        try {
            Path f = Path.of("textures", "materials.txt");
            InputStream in = null;
            if (Files.exists(f)) {
                in = Files.newInputStream(f);
            } else {
                in = Atlas.class.getResourceAsStream("/textures/materials.txt");
            }
            if (in != null) {
                String txt = new String(in.readAllBytes(), StandardCharsets.UTF_8);
                in.close();
                for (String line : txt.split("\\s+"))
                    if (!line.isBlank()) out.add(line.trim());
                if (!out.isEmpty()) return out;
            }
        } catch (Exception ignored) { }
        out.addAll(java.util.Arrays.asList(DEFAULT_MATERIAL_STEMS));
        return out;
    }

    private int layerOwner; // filled during bake scan

    /** Average color of a baked tile (for GI albedo + diagnostics). */
    private int avgOf(int off) {
        long r = 0, g = 0, b = 0; int cnt = 0;
        for (int i = 0; i < TILE * TILE; i++) {
            int c2 = albedo[off + i];
            if ((c2 >>> 24) == 0) continue;
            r += (c2 >> 16) & 255; g += (c2 >> 8) & 255; b += c2 & 255; cnt++;
        }
        return cnt == 0 ? 0xFF888888
                : 0xFF000000 | (((int) (r / cnt)) << 16) | (((int) (g / cnt)) << 8) | (int) (b / cnt);
    }

    private static int hex(String s, int def) {
        try { return 0xFF000000 | (int) Long.parseLong(s.startsWith("#") ? s.substring(1) : s, 16); }
        catch (Exception e) { return def; }
    }

    /** Paints one 16x16 data-item sprite (stick / coal / core...). */
    private void paintItemIcon(bf.game.ItemRegistry.ItemDef d, int[] albedo, float[] height, int off) {
        int base = hex(d.paintBase, 0xFF8a8a8a);
        int accent = hex(d.paintAccent, 0xFF5a5a5a);
        switch (d.category) {
            case CORE -> {
                // glowing octahedron: bright diamond with halo
                for (int y = 2; y < 14; y++)
                    for (int x = 2; x < 14; x++) {
                        int ad = Math.abs(x - 8) + Math.abs(y - 8);
                        if (ad <= 5) {
                            int c = (ad <= 2) ? 0xFFFFFFFF : accent;
                            if (ad == 5 || ad == 4) c = base;
                            putToolPx(albedo, height, off, x, y, c);
                        }
                    }
            }
            case MATERIAL -> {
                // diagonal rod / lump: 3px thick diagonal band
                for (int i = 2; i < 12; i++) {
                    putToolPx(albedo, height, off, i, 13 - i, base);
                    putToolPx(albedo, height, off, i + 1, 13 - i, accent);
                    putToolPx(albedo, height, off, i, 14 - i, base);
                }
                // tip highlight
                putToolPx(albedo, height, off, 12, 3, accent);
                putToolPx(albedo, height, off, 13, 2, 0xFFFFFFFF);
            }
            default -> {
                for (int y = 4; y < 12; y++)
                    for (int x = 4; x < 12; x++)
                        putToolPx(albedo, height, off, x, y, (x + y) % 3 == 0 ? accent : base);
            }
        }
    }

    /** Paints the empty first-person forearm: rounded warm-skin rectangle. */
    private void paintHandSprite(int[] albedo, float[] height, int off) {
        int skin = 0xFFC99B76, skinDark = 0xFFA87B5C, sleeve = 0xFF3C4A5C;
        for (int y = 5; y < 16; y++) {
            int half = 3 + Math.min(2, (y - 5) / 4);
            for (int x = 8 - half; x <= 8 + half; x++) {
                int c = y >= 11 ? sleeve : ((x == 8 - half || x == 8 + half) ? skinDark : skin);
                putToolPx(albedo, height, off, x, y, c);
            }
        }
        // knuckle shading
        putToolPx(albedo, height, off, 7, 6, skinDark);
        putToolPx(albedo, height, off, 9, 7, skinDark);
    }

    /** Atlas layer of the empty-hand forearm sprite. */
    public int handLayer() { return handLayerIdx; }

    private int handLayerIdx = -1;
    private int blockIdOfLayer(int layer) {
        // approximate owner: search defs
        for (BlockRegistry.Def d : BlockRegistry.get().all()) {
            if (d.layerTop == layer || d.layerBottom == layer || d.layerSide == layer) return d.id;
        }
        return layerOwner >= 0 ? layerOwner : Blocks.STONE;
    }

    private void finishLayer(int layer, BlockRegistry.Def d, boolean side) {
        long r = 0, g = 0, b = 0; int n = 0;
        int off = layer * TILE * TILE;
        for (int i = 0; i < TILE * TILE; i++) {
            int c = albedo[off + i];
            if ((c >>> 24) == 0) continue;
            r += (c >> 16) & 255; g += (c >> 8) & 255; b += c & 255; n++;
        }
        if (n == 0) { avg[layer] = 0xFF888888; return; }
        avg[layer] = 0xFF000000 | (((int) (r / n)) << 16) | (((int) (g / n)) << 8) | (int) (b / n);
        layerOwner = d.id;
    }

    /** Uploads to GPU (call with GL context current). The ALBEDO atlas is an
     *  sRGB texture (GL_SRGB8_ALPHA8): GL decodes sampled texels to linear, so
     *  the lighting math runs in the same space the post pass gamma-encodes
     *  back from. The material atlas (normals/roughness) stays linear RGBA8.
     *  Mipmapped: NEAREST mag keeps texels crisp up close, mipmap-linear min
     *  filters away the distant shimmering; anisotropy keeps grazing floors
     *  sharp. All data is painted in code - mip generation is a GL op, no
     *  external images involved. */
    public void upload() {
        albedoTex = glGenTextures();
        glBindTexture(GL_TEXTURE_2D_ARRAY, albedoTex);
        glTexImage3D(GL_TEXTURE_2D_ARRAY, 0, GL_SRGB8_ALPHA8, TILE, TILE, layers, 0, GL_RGBA, GL_UNSIGNED_BYTE, (ByteBuffer) null);
        for (int l = 0; l < layers; l++) {
            ByteBuffer buf = ByteBuffer.allocateDirect(TILE * TILE * 4).order(ByteOrder.nativeOrder());
            int off = l * TILE * TILE;
            for (int i = 0; i < TILE * TILE; i++) {
                int c = albedo[off + i];
                buf.put((byte) ((c >> 16) & 255)).put((byte) ((c >> 8) & 255)).put((byte) (c & 255)).put((byte) ((c >>> 24) & 255));
            }
            buf.flip();
            glTexSubImage3D(GL_TEXTURE_2D_ARRAY, 0, 0, 0, l, TILE, TILE, 1, GL_RGBA, GL_UNSIGNED_BYTE, buf);
        }
        applyMipmapSampling();

        // Phase 8: relief/height atlas (GL_R8) - the POM source. Zero when the
        // slot was never painted (flat 0.5 stays visually neutral).
        heightTex = glGenTextures();
        glBindTexture(GL_TEXTURE_2D_ARRAY, heightTex);
        glTexImage3D(GL_TEXTURE_2D_ARRAY, 0, GL_R8, TILE, TILE, layers, 0, GL_RED, GL_UNSIGNED_BYTE, (ByteBuffer) null);
        for (int l = 0; l < layers; l++) {
            ByteBuffer buf = ByteBuffer.allocateDirect(TILE * TILE).order(ByteOrder.nativeOrder());
            int off = l * TILE * TILE;
            for (int i = 0; i < TILE * TILE; i++) {
                buf.put((byte) (int) Math.round(Math.clamp(heightArr != null ? heightArr[off + i] : 0.5f, 0f, 1f) * 255f));
            }
            buf.flip();
            glTexSubImage3D(GL_TEXTURE_2D_ARRAY, 0, 0, 0, l, TILE, TILE, 1, GL_RED, GL_UNSIGNED_BYTE, buf);
        }
        applyMipmapSampling();

        matTex = glGenTextures();
        glBindTexture(GL_TEXTURE_2D_ARRAY, matTex);
        glTexImage3D(GL_TEXTURE_2D_ARRAY, 0, GL_RGBA8, TILE, TILE, layers, 0, GL_RGBA, GL_UNSIGNED_BYTE, (ByteBuffer) null);
        for (int l = 0; l < layers; l++) {
            ByteBuffer buf = ByteBuffer.allocateDirect(TILE * TILE * 4).order(ByteOrder.nativeOrder());
            int off = l * TILE * TILE;
            for (int i = 0; i < TILE * TILE; i++) {
                int c = mat[off + i];
                buf.put((byte) (c & 255)).put((byte) ((c >> 8) & 255)).put((byte) ((c >> 16) & 255)).put((byte) ((c >>> 24) & 255));
            }
            buf.flip();
            glTexSubImage3D(GL_TEXTURE_2D_ARRAY, 0, 0, 0, l, TILE, TILE, 1, GL_RGBA, GL_UNSIGNED_BYTE, buf);
        }
        applyMipmapSampling();
        glBindTexture(GL_TEXTURE_2D_ARRAY, 0);
    }

    /** Mipmap + anisotropic filter setup shared by the albedo and material atlases.
     *  Must be called with the target atlas bound to GL_TEXTURE_2D_ARRAY. */
    private void applyMipmapSampling() {
        glGenerateMipmap(GL_TEXTURE_2D_ARRAY);
        // NEAREST mag = crisp pixel-art texels up close; mipmap-linear min = stable distance detail
        glTexParameteri(GL_TEXTURE_2D_ARRAY, GL_TEXTURE_MIN_FILTER, GL_NEAREST_MIPMAP_LINEAR);
        glTexParameteri(GL_TEXTURE_2D_ARRAY, GL_TEXTURE_MAG_FILTER, GL_NEAREST);
        glTexParameteri(GL_TEXTURE_2D_ARRAY, GL_TEXTURE_WRAP_S, GL_REPEAT);
        glTexParameteri(GL_TEXTURE_2D_ARRAY, GL_TEXTURE_WRAP_T, GL_REPEAT);
        // EXT_texture_filter_anisotropic: query the capability flag instead of
        // probing the enum (probing an unsupported pname raises GL_INVALID_ENUM)
        try {
            if (org.lwjgl.opengl.GL.getCapabilities().GL_EXT_texture_filter_anisotropic) {
                float[] max = new float[1];
                glGetFloatv(0x84FF /* GL_MAX_TEXTURE_MAX_ANISOTROPY_EXT */, max);
                if (max[0] >= 2.0f) glTexParameterf(GL_TEXTURE_2D_ARRAY, 0x84FE /* GL_TEXTURE_MAX_ANISOTROPY_EXT */, Math.min(8.0f, max[0]));
            }
        } catch (Throwable ignored) {
            // capability probe unavailable in this driver build: plain trilinear is fine
        }
    }

    // ------------------------------------------------------------------ Phase 4 audits

    /** True when every layer owned by an OPAQUE block has full alpha coverage
     *  (no see-through texels). Used by HeadlessTest - Issue B regression lock. */
    public boolean auditOpaqueAlpha() {
        for (BlockRegistry.Def d : BlockRegistry.get().all()) {
            if (!d.opaque() || d.id == 0) continue;
            int[] layers = {d.layerTop, d.layerBottom, d.layerSide};
            for (int l : layers) {
                if (l < 0) continue;
                int off = l * TILE * TILE;
                for (int i = 0; i < TILE * TILE; i++)
                    if ((albedo[off + i] >>> 24) < 255) return false;
            }
        }
        return true;
    }

    /** Raw albedo pixel accessor (headless diagnostics). */
    public int albedoPixel(int layer, int i) { return albedo[layer * TILE * TILE + i]; }

    /** Sprint 1 headless diagnostic: one material texel in GPU CHANNEL ORDER
     *  (r = tangent normal.x, g = tangent normal.y, b = metallic, a =
     *  roughness) - exactly what chunk.frag samples from uMat. */
    public int[] matChannels(int layer, int x, int y) {
        int c = mat[layer * TILE * TILE + y * TILE + x];
        return new int[]{c & 255, (c >> 8) & 255, (c >> 16) & 255, (c >>> 24) & 255};
    }

    /** Sprint 1 headless diagnostic: true when this atlas layer baked a
     *  `_material.png` companion instead of the synthesized default. */
    public boolean layerHasCompanion(int layer) { return layerMaterialOverride.containsKey(layer); }
}
