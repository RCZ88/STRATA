package bf.gfx;

import bf.game.BlockRegistry;

import java.util.List;
import java.util.Random;

import static org.lwjgl.opengl.EXTTextureFilterAnisotropic.GL_MAX_TEXTURE_MAX_ANISOTROPY_EXT;
import static org.lwjgl.opengl.EXTTextureFilterAnisotropic.GL_TEXTURE_MAX_ANISOTROPY_EXT;
import static org.lwjgl.opengl.GL45.*;
import org.lwjgl.opengl.GL;

/**
 * GL_TEXTURE_2D_ARRAY: one independent 16x16 layer per texture spec.
 * Cross-tile bleeding is structurally impossible; mipmaps are per-layer.
 */
public final class Atlas {
    private static final int T = BlockRegistry.TILE;

    private static int[] px;
    private static int c(int v) { return Math.max(0, Math.min(255, v)); }
    private static void put(int x, int y, int rgb, int a) {
        int r = (rgb >> 16) & 255, g = (rgb >> 8) & 255, b = rgb & 255;
        px[y * T + x] = c(r) | (c(g) << 8) | (c(b) << 16) | (c(a) << 24);
    }
    private static int r(int rgb) { return (rgb >> 16) & 255; }
    private static int g(int rgb) { return (rgb >> 8) & 255; }
    private static int b(int rgb) { return rgb & 255; }
    private static int mix(int a, int bb, double t) {
        return (c((int) (r(a) + (r(bb) - r(a)) * t)) << 16)
                | (c((int) (g(a) + (g(bb) - g(a)) * t)) << 8)
                |  c((int) (b(a) + (b(bb) - b(a)) * t));
    }
    private static int shade(int rgb, int d) { return (c(r(rgb) + d) << 16) | (c(g(rgb) + d) << 8) | c(b(rgb) + d); }

    private static void paint(BlockRegistry.Tex s) {
        px = new int[T * T];
        Random rnd = new Random(s.seed() * 2654435761L);
        int base = s.base(), acc = s.accent(), sp = s.spread(), al = s.alpha();
        switch (s.paint()) {
            case "flat" -> { for (int y = 0; y < T; y++) for (int x = 0; x < T; x++) put(x, y, base, al); }
            case "speckle", "chaos" -> {
                for (int y = 0; y < T; y++) for (int x = 0; x < T; x++) {
                    double t = rnd.nextDouble();
                    int col = mix(base, acc, t * 0.7);
                    put(x, y, shade(col, rnd.nextInt(sp * 2 + 1) - sp), al);
                }
            }
            case "striated" -> {
                for (int y = 0; y < T; y++) {
                    int band = shade(base, (y % 5 == 0) ? -18 : 0);
                    for (int x = 0; x < T; x++)
                        put(x, y, shade(mix(band, acc, rnd.nextDouble() * 0.4), rnd.nextInt(sp + 1) - sp / 2), al);
                }
            }
            case "grass_side", "snow_side" -> {
                for (int y = 0; y < T; y++) for (int x = 0; x < T; x++)
                    put(x, y, shade(base, rnd.nextInt(sp * 2 + 1) - sp), al);
                for (int x = 0; x < T; x++) {
                    int fringe = 2 + rnd.nextInt(3);
                    for (int y = 0; y < fringe; y++) put(x, y, shade(acc, rnd.nextInt(14) - 7), al);
                }
            }
            case "cobble", "mossy", "stonebrick" -> {
                int cell = s.paint().equals("stonebrick") ? 8 : 4;
                for (int cy = 0; cy < T / cell; cy++) for (int cx = 0; cx < T / cell; cx++) {
                    int tone = shade(base, rnd.nextInt(34) - 17);
                    for (int y = 0; y < cell; y++) for (int x = 0; x < cell; x++) {
                        boolean edge = x == 0 || y == 0;
                        int col = edge ? acc : shade(tone, rnd.nextInt(sp + 1) - sp / 2);
                        if (s.paint().equals("mossy") && rnd.nextDouble() < 0.22) col = mix(col, acc, 0.75);
                        put(cx * cell + x, cy * cell + y, col, al);
                    }
                }
            }
            case "log_side" -> {
                for (int y = 0; y < T; y++) for (int x = 0; x < T; x++) {
                    int col = (x % 4 == 0) ? acc : base;
                    put(x, y, shade(col, rnd.nextInt(sp + 1) - sp / 2), al);
                }
            }
            case "log_top" -> {
                for (int y = 0; y < T; y++) for (int x = 0; x < T; x++) {
                    double d = Math.hypot(x - 7.5, y - 7.5);
                    int col = d > 7.0 ? acc : (((int) (d * 1.4)) % 2 == 0 ? base : mix(base, acc, 0.55));
                    put(x, y, shade(col, rnd.nextInt(sp + 1) - sp / 2), al);
                }
            }
            case "leaves" -> {
                for (int y = 0; y < T; y++) for (int x = 0; x < T; x++)
                    put(x, y, shade(mix(base, acc, rnd.nextDouble()), rnd.nextInt(sp + 1) - sp / 2),
                            rnd.nextDouble() < 0.14 ? 0 : 255);
            }
            case "planks" -> {
                for (int y = 0; y < T; y++) for (int x = 0; x < T; x++)
                    put(x, y, shade(base, rnd.nextInt(sp + 1) - sp / 2), al);
                for (int y = 3; y < T; y += 4) for (int x = 0; x < T; x++) put(x, y, acc, al);
                for (int row = 0; row < 4; row++) {
                    int sx = rnd.nextInt(T);
                    for (int y = row * 4; y < row * 4 + 3; y++) put(sx, y, shade(acc, 10), al);
                }
            }
            case "water" -> {
                for (int y = 0; y < T; y++) for (int x = 0; x < T; x++) {
                    double w = Math.sin((x + y * 0.6) * 0.9) * 0.5 + 0.5;
                    put(x, y, shade(mix(base, acc, w * 0.5), rnd.nextInt(sp + 1) - sp / 2), al);
                }
            }
            case "glass" -> {
                for (int y = 0; y < T; y++) for (int x = 0; x < T; x++) {
                    boolean border = x == 0 || y == 0 || x == T - 1 || y == T - 1;
                    put(x, y, base, border ? 235 : 0);
                }
                for (int i = 0; i < 5; i++) { int s2 = 2 + rnd.nextInt(9); put(s2, s2 + 1, acc, 110); put(s2 + 1, s2, acc, 110); }
            }
            case "ore", "gem" -> {
                for (int y = 0; y < T; y++) for (int x = 0; x < T; x++)
                    put(x, y, shade(base, rnd.nextInt(sp * 2 + 1) - sp), al);
                for (int i = 0; i < 5; i++) {
                    int ox = 1 + rnd.nextInt(T - 3), oy = 1 + rnd.nextInt(T - 3);
                    put(ox, oy, acc, al);
                    put(ox + 1, oy, shade(acc, -26), al);
                    put(ox, oy + 1, shade(acc, -26), al);
                    if (s.paint().equals("gem") || rnd.nextBoolean()) put(ox + 1, oy + 1, shade(acc, 18), al);
                }
            }
            case "gravel" -> {
                int[] pal = {base, acc, shade(base, 16), shade(acc, -14)};
                for (int y = 0; y < T; y++) for (int x = 0; x < T; x++)
                    put(x, y, shade(pal[rnd.nextInt(4)], rnd.nextInt(sp + 1) - sp / 2), al);
            }
            case "glow", "lantern" -> {
                for (int y = 0; y < T; y++) for (int x = 0; x < T; x++) {
                    double f = rnd.nextDouble();
                    int col = f < 0.32 ? acc : f < 0.55 ? shade(base, -60) : shade(base, rnd.nextInt(sp + 1) - sp / 2);
                    if (s.paint().equals("lantern")) {
                        boolean frame = x < 2 || x > T - 3 || y < 2 || y > T - 3;
                        col = frame ? base : (Math.hypot(x - 7.5, y - 7.5) < 5 ? acc : shade(acc, -40));
                    }
                    put(x, y, col, al);
                }
            }
            case "bricks" -> {
                for (int y = 0; y < T; y++) for (int x = 0; x < T; x++) {
                    boolean mortar = y % 4 == 3 || ((x + (y / 4) * 4) % 8) == 7;
                    put(x, y, shade(mortar ? acc : base, rnd.nextInt(sp + 1) - sp / 2), al);
                }
            }
            case "metal" -> {
                for (int y = 0; y < T; y++) for (int x = 0; x < T; x++) {
                    boolean rim = x == 0 || y == 0 || x == T - 1 || y == T - 1;
                    double sheen = Math.max(0, 1 - Math.abs(x - y) / 6.0);
                    put(x, y, shade(mix(rim ? shade(base, -30) : base, acc, sheen * 0.6),
                            rnd.nextInt(sp + 1) - sp / 2), al);
                }
            }
            case "crystal" -> {
                for (int y = 0; y < T; y++) for (int x = 0; x < T; x++) {
                    double f = Math.abs(Math.sin((x * 0.7 + y * 1.3))) * 0.8 + rnd.nextDouble() * 0.2;
                    put(x, y, shade(mix(base, acc, f), rnd.nextInt(sp + 1) - sp / 2), al);
                }
            }
            case "grass_blades" -> {
                for (int y = 0; y < T; y++) for (int x = 0; x < T; x++) put(x, y, base, 0);
                for (int i = 0; i < 9; i++) {
                    int x0 = 1 + rnd.nextInt(T - 2), h = 6 + rnd.nextInt(8);
                    int col = shade(mix(base, acc, rnd.nextDouble()), rnd.nextInt(sp + 1) - sp / 2);
                    for (int k = 0; k < h; k++) {
                        int xx = Math.max(0, Math.min(T - 1, x0 + (k > h - 3 ? (rnd.nextBoolean() ? 1 : -1) : 0)));
                        put(xx, T - 1 - k, col, 255);
                    }
                }
            }
            case "flower" -> {
                for (int y = 0; y < T; y++) for (int x = 0; x < T; x++) put(x, y, base, 0);
                for (int k = 0; k < 9; k++) put(7 + (k > 6 ? 1 : 0), T - 1 - k, base, 255);
                put(5, 10, base, 255); put(9, 8, base, 255);
                int[][] petal = {{6,3},{7,3},{8,3},{5,4},{9,4},{6,5},{7,5},{8,5},{7,2},{7,4}};
                for (int[] p : petal) put(p[0], p[1], acc, 255);
                put(7, 4, 0xf7e04a, 255);
            }
            case "crack" -> {
                int stage = sp;
                for (int y = 0; y < T; y++) for (int x = 0; x < T; x++) put(x, y, 0, 0);
                Random cr = new Random(4242);
                int branches = 2 + stage;
                for (int i = 0; i < branches; i++) {
                    int x = 2 + cr.nextInt(T - 4), y = 2 + cr.nextInt(T - 4);
                    int len = 3 + stage * 2;
                    for (int k = 0; k < len; k++) {
                        if (x < 0 || y < 0 || x >= T || y >= T) break;
                        put(x, y, 0x101010, 200);
                        if (cr.nextBoolean()) x += cr.nextInt(3) - 1; else y += cr.nextInt(3) - 1;
                    }
                }
            }
            case "vine" -> {
            for (int y = 0; y < T; y++) for (int x = 0; x < T; x++) put(x, y, base, 0);
            for (int i = 0; i < 12; i++) {
                int x0 = rnd.nextInt(T), y0 = rnd.nextInt(T);
                int len = 4 + rnd.nextInt(8);
                for (int k = 0; k < len; k++) {
                    if (y0 + k < T) put(x0, y0 + k, shade(mix(base, acc, rnd.nextDouble()), rnd.nextInt(sp + 1) - sp / 2), 255);
                }
            }
        }
        case "lily_pad" -> {
            for (int y = 0; y < T; y++) for (int x = 0; x < T; x++) put(x, y, base, 0);
            for (int y = 2; y < T - 2; y++) for (int x = 2; x < T - 2; x++) {
                double d = Math.hypot(x - 7.5, y - 7.5);
                if (d < 6 && d > 1) put(x, y, shade(mix(base, acc, rnd.nextDouble()), rnd.nextInt(sp + 1) - sp / 2), 255);
            }
        }
        case "cactus_top" -> {
            for (int y = 0; y < T; y++) for (int x = 0; x < T; x++) {
                boolean rim = x < 2 || x > T - 3 || y < 2 || y > T - 3;
                put(x, y, shade(rim ? acc : base, rnd.nextInt(sp + 1) - sp / 2), al);
            }
        }
        case "cactus_side" -> {
            for (int y = 0; y < T; y++) for (int x = 0; x < T; x++) {
                boolean stripe = x % 4 == 0;
                put(x, y, shade(stripe ? acc : base, rnd.nextInt(sp + 1) - sp / 2), al);
            }
        }
        case "sugar_cane" -> {
            for (int y = 0; y < T; y++) for (int x = 0; x < T; x++) put(x, y, base, 0);
            for (int x = 6; x < 10; x++) {
                for (int y = 0; y < T; y++) {
                    boolean joint = y % 5 == 0;
                    put(x, y, shade(joint ? acc : base, rnd.nextInt(sp + 1) - sp / 2), 255);
                }
            }
        }
        case "pumpkin_top", "melon_top" -> {
            for (int y = 0; y < T; y++) for (int x = 0; x < T; x++) {
                double d = Math.hypot(x - 7.5, y - 7.5);
                boolean segment = Math.abs(Math.sin(Math.atan2(y - 7.5, x - 7.5) * 4)) > 0.7;
                put(x, y, shade(segment ? acc : base, rnd.nextInt(sp + 1) - sp / 2), al);
            }
        }
        case "pumpkin_side", "melon_side" -> {
            for (int y = 0; y < T; y++) for (int x = 0; x < T; x++) {
                boolean stripe = x % 4 < 2;
                put(x, y, shade(stripe ? acc : base, rnd.nextInt(sp + 1) - sp / 2), al);
            }
        }
        case "hay_top" -> {
            for (int y = 0; y < T; y++) for (int x = 0; x < T; x++) {
                double d = Math.hypot(x - 7.5, y - 7.5);
                boolean ring = ((int) (d * 2)) % 2 == 0;
                put(x, y, shade(ring ? acc : base, rnd.nextInt(sp + 1) - sp / 2), al);
            }
        }
        case "hay_side" -> {
            for (int y = 0; y < T; y++) for (int x = 0; x < T; x++) {
                boolean strand = (x + y) % 3 == 0;
                put(x, y, shade(strand ? acc : base, rnd.nextInt(sp + 1) - sp / 2), al);
            }
        }
        case "wool" -> {
            for (int y = 0; y < T; y++) for (int x = 0; x < T; x++) {
                double noise = Math.sin(x * 0.8) * Math.cos(y * 0.8) * 0.5 + 0.5;
                put(x, y, shade(mix(base, acc, noise), rnd.nextInt(sp + 1) - sp / 2), al);
            }
        }
        case "concrete" -> {
            for (int y = 0; y < T; y++) for (int x = 0; x < T; x++) {
                put(x, y, shade(mix(base, acc, rnd.nextDouble() * 0.1), rnd.nextInt(sp + 1) - sp / 2), al);
            }
        }
        case "prismarine" -> {
            for (int y = 0; y < T; y++) for (int x = 0; x < T; x++) {
                double wave = Math.sin(x * 0.5 + y * 0.3) * 0.5 + 0.5;
                put(x, y, shade(mix(base, acc, wave), rnd.nextInt(sp + 1) - sp / 2), al);
            }
        }
        case "sea_lantern" -> {
            for (int y = 0; y < T; y++) for (int x = 0; x < T; x++) {
                boolean gem = (x + y) % 4 == 0;
                put(x, y, shade(gem ? acc : base, rnd.nextInt(sp + 1) - sp / 2), al);
            }
        }
        case "coral" -> {
            for (int y = 0; y < T; y++) for (int x = 0; x < T; x++) put(x, y, base, 0);
            for (int i = 0; i < 8; i++) {
                int x0 = 2 + rnd.nextInt(T - 4), y0 = T - 1;
                int branches = 2 + rnd.nextInt(3);
                for (int b = 0; b < branches; b++) {
                    int bx = x0, by = y0;
                    for (int k = 0; k < 6; k++) {
                        put(bx, by, shade(mix(base, acc, rnd.nextDouble()), rnd.nextInt(sp + 1) - sp / 2), 255);
                        by--;
                        if (by < 0) break;
                        bx += rnd.nextInt(3) - 1;
                        if (bx < 0 || bx >= T) break;
                    }
                }
            }
        }
        case "kelp" -> {
            for (int y = 0; y < T; y++) for (int x = 0; x < T; x++) put(x, y, base, 0);
            for (int x = 6; x < 10; x++) {
                for (int y = 0; y < T; y++) {
                    double wave = Math.sin(y * 0.3 + x * 0.2) * 0.5;
                    put(x, y, shade(mix(base, acc, wave), rnd.nextInt(sp + 1) - sp / 2), 255);
                }
            }
        }
        case "seagrass" -> {
            for (int y = 0; y < T; y++) for (int x = 0; x < T; x++) put(x, y, base, 0);
            for (int i = 0; i < 6; i++) {
                int x0 = 2 + rnd.nextInt(T - 4), y0 = T - 1;
                int h = 5 + rnd.nextInt(6);
                for (int k = 0; k < h; k++) {
                    double wave = Math.sin(k * 0.5) * 0.5;
                    int xx = Math.max(0, Math.min(T - 1, (int) (x0 + wave)));
                    put(xx, y0 - k, shade(mix(base, acc, rnd.nextDouble()), rnd.nextInt(sp + 1) - sp / 2), 255);
                }
            }
        }
        case "dead_bush" -> {
            for (int y = 0; y < T; y++) for (int x = 0; x < T; x++) put(x, y, base, 0);
            for (int i = 0; i < 8; i++) {
                int x0 = rnd.nextInt(T), y0 = T - 1;
                int len = 3 + rnd.nextInt(5);
                for (int k = 0; k < len; k++) {
                    int xx = Math.max(0, Math.min(T - 1, x0 + (k > 2 ? (rnd.nextBoolean() ? 1 : -1) : 0)));
                    int yy = Math.max(0, y0 - k);
                    put(xx, yy, shade(mix(base, acc, rnd.nextDouble()), rnd.nextInt(sp + 1) - sp / 2), 255);
                }
            }
        }
        case "fern" -> {
            for (int y = 0; y < T; y++) for (int x = 0; x < T; x++) put(x, y, base, 0);
            for (int i = 0; i < 5; i++) {
                int x0 = 4 + rnd.nextInt(T - 8), y0 = T - 1;
                int h = 8 + rnd.nextInt(5);
                for (int k = 0; k < h; k++) {
                    int yy = y0 - k;
                    if (yy < 0) break;
                    put(x0, yy, shade(mix(base, acc, rnd.nextDouble()), rnd.nextInt(sp + 1) - sp / 2), 255);
                    if (k > 2 && k % 2 == 0) {
                        put(Math.max(0, x0 - 1), yy, shade(mix(base, acc, rnd.nextDouble()), rnd.nextInt(sp + 1) - sp / 2), 255);
                        put(Math.min(T - 1, x0 + 1), yy, shade(mix(base, acc, rnd.nextDouble()), rnd.nextInt(sp + 1) - sp / 2), 255);
                    }
                }
            }
        }
        default -> { for (int y = 0; y < T; y++) for (int x = 0; x < T; x++) put(x, y, base, al); }
        }
    }

    public static int create() {
        List<BlockRegistry.Tex> specs = BlockRegistry.get().layers();
        int tex = glGenTextures();
        glBindTexture(GL_TEXTURE_2D_ARRAY, tex);
        glTexImage3D(GL_TEXTURE_2D_ARRAY, 0, GL_RGBA8, T, T, specs.size(), 0, GL_RGBA, GL_UNSIGNED_BYTE, (java.nio.ByteBuffer) null);
        for (int i = 0; i < specs.size(); i++) {
            paint(specs.get(i));
            glTexSubImage3D(GL_TEXTURE_2D_ARRAY, 0, 0, 0, i, T, T, 1, GL_RGBA, GL_UNSIGNED_BYTE, px);
        }
        glGenerateMipmap(GL_TEXTURE_2D_ARRAY);
        glTexParameteri(GL_TEXTURE_2D_ARRAY, GL_TEXTURE_MIN_FILTER, GL_NEAREST_MIPMAP_LINEAR);
        glTexParameteri(GL_TEXTURE_2D_ARRAY, GL_TEXTURE_MAG_FILTER, GL_NEAREST);
        glTexParameteri(GL_TEXTURE_2D_ARRAY, GL_TEXTURE_WRAP_S, GL_REPEAT);
        glTexParameteri(GL_TEXTURE_2D_ARRAY, GL_TEXTURE_WRAP_T, GL_REPEAT);
        glTexParameteri(GL_TEXTURE_2D_ARRAY, GL_TEXTURE_MAX_LEVEL, 4);
        if (GL.getCapabilities().GL_EXT_texture_filter_anisotropic)
            glTexParameterf(GL_TEXTURE_2D_ARRAY, GL_TEXTURE_MAX_ANISOTROPY_EXT,
                    Math.min(4f, glGetFloat(GL_MAX_TEXTURE_MAX_ANISOTROPY_EXT)));
        glBindTexture(GL_TEXTURE_2D_ARRAY, 0);
        return tex;
    }
    private Atlas() {}
}