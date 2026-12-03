package bf.world;

/**
 * G5.3c: AUTO-CONNECTING STAIRS & SLOPES (corner stitching).
 *
 * When a STAIR (form 3) or SLOPE (form 5 canonical slope 45, form 4) is placed
 * next to a perpendicular stair/slope carrying the SAME height offset, the
 * placed cell resolves to the shared CORNER form (form 5, slope_corner) so
 * staircases turn corners without jagged gaps.
 *
 * The resolution is a PURE function of world state + the candidate placement -
 * the placement path and the 3D ghost preview call the SAME method, so the
 * preview shows the exact corner mesh before the click.
 *
 * G3.2 CONTRACT: the resolver NEVER mutates the world, and only the NEWLY
 * PLACED cell's own shape word ever changes - neighboring cells are read-only.
 */
public final class ShapeStitcher {
    private ShapeStitcher() { }

    /** Canonical facing vector per yaw quarter (form 3 ascends toward +Z). */
    private static final int[][] QUARTER_DIR = {{0, 1}, {1, 0}, {0, -1}, {-1, 0}};

    /**
     * Resolves the shape word a stair/slope placement at (x,y,z) should carry.
     *
     * @param w          world (read-only)
     * @param x,y,z      the candidate cell
     * @param form       the armed form (3 stair / 4 slope)
     * @param orient     the armed orientation bits
     * @param fracSteps  the armed height offset in eighths (0/2/4/6)
     * @return the plain {@code form | orient<<6} word, or the corner-resolved
     *         word when a perpendicular neighbor stitches.
     */
    public static int resolveCornerWord(BlockView w, int x, int y, int z, int form, int orient, int fracSteps) {
        int plain = form | (orient << 6);
        if (form != 3 && form != 4) return plain;
        int myQuarter = orient & 3;
        int[] f = QUARTER_DIR[myQuarter];
        // probe the two perpendicular neighbor directions
        int[][] perp = {{f[1], -f[0]}, {-f[1], f[0]}};
        for (int[] p : perp) {
            int nx = x + p[0], nz = z + p[1];
            int nWord = w.shapeAt(nx, y, nz);
            int nForm = nWord & 0x3F;
            if (nForm != 3 && nForm != 4 && nForm != 5) continue;
            // height offsets must match (a stair at +0.50 never stitches to one at +0.00)
            if (w.fracStepsAt(nx, y, nz) != fracSteps) continue;
            int nQuarter = (nWord >> 6) & 3;
            int[] nf = QUARTER_DIR[nQuarter];
            // inner: the neighbor ascends TOWARD my cell; outer: away. Either
            // way the shared quadrant carries the corner geometry.
            boolean inner = (nf[0] == -p[0] && nf[1] == -p[1]);
            int[] a = f, b = p;                                    // inner: quadrant (facing, neighbor)
            if (!inner) { a = f; b = new int[]{-p[0], -p[1]}; }     // outer wrap: opposite quadrant
            int quarter = cornerQuarter(a, b);
            return 5 | (quarter << 6);
        }
        return plain;
    }

    /** Finds the rotation quarter that carries the canonical +X/+Z high
     *  quadrant onto the (a, b) edge pair; falls back to quarter 0. */
    private static int cornerQuarter(int[] a, int[] b) {
        for (int r = 0; r < 4; r++) {
            int[] rx = rotate(PLUS_X, r), rz = rotate(PLUS_Z, r);
            if (rx[0] == a[0] && rx[1] == a[1] && rz[0] == b[0] && rz[1] == b[1]) return r;
        }
        // swapped pairing (symmetric quadrant)
        for (int r = 0; r < 4; r++) {
            int[] rx = rotate(PLUS_X, r), rz = rotate(PLUS_Z, r);
            if (rx[0] == b[0] && rx[1] == b[1] && rz[0] == a[0] && rz[1] == a[1]) return r;
        }
        return 0;
    }

    private static final int[] PLUS_X = {1, 0}, PLUS_Z = {0, 1};

    /** Rotates a direction vector by r quarter turns ((dx,dz) -> (dz,-dx) per turn). */
    private static int[] rotate(int[] v, int r) {
        int dx = v[0], dz = v[1];
        for (int i = 0; i < r; i++) { int t = dx; dx = dz; dz = -t; }
        return new int[]{dx, dz};
    }
}
