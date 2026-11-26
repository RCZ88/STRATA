package bf.field;

/**
 * CSG sculpt operation. U1: data only, never evaluated (edit list stays empty).
 * Evaluation + journaling land in U3. Sign convention: d < 0 = solid.
 */
public record Brush(byte op, byte shape,
                    float x, float y, float z,
                    float rx, float ry, float rz,
                    int material, float strength, float k, boolean natural) {

    public static final byte ADD = 0, SUBTRACT = 1, SMOOTH = 2;
    public static final byte SPHERE = 0, BOX = 1, CYLINDER = 2;
}