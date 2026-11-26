package bf.phys;

/** Axis-aligned box in world space. */
public final class Aabb {
    public final double x1, y1, z1, x2, y2, z2;

    public Aabb(double x1, double y1, double z1, double x2, double y2, double z2) {
        this.x1 = Math.min(x1, x2); this.y1 = Math.min(y1, y2);
        this.z1 = Math.min(z1, z2); this.x2 = Math.max(x1, x2);
        this.y2 = Math.max(y1, y2); this.z2 = Math.max(z1, z2);
    }

    public static Aabb block(int x, int y, int z) { return new Aabb(x, y, z, x + 1, y + 1, z + 1); }

    public Aabb offset(double dx, double dy, double dz) {
        return new Aabb(x1 + dx, y1 + dy, z1 + dz, x2 + dx, y2 + dy, z2 + dz);
    }

    public Aabb grow(double gx, double gy, double gz) {
        return new Aabb(x1 - gx, y1 - gy, z1 - gz, x2 + gx, y2 + gy, z2 + gz);
    }

    public boolean intersects(Aabb o) {
        return x1 < o.x2 && x2 > o.x1 && y1 < o.y2 && y2 > o.y1 && z1 < o.z2 && z2 > o.z1;
    }

    public double centerX() { return (x1 + x2) * 0.5; }
    public double centerY() { return (y1 + y2) * 0.5; }
    public double centerZ() { return (z1 + z2) * 0.5; }
}
