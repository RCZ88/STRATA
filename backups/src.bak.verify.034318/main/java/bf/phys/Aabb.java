package bf.phys;

/** Immutable axis-aligned box with Minecraft-style per-axis motion clipping. */
public final class Aabb {
    public final double minX, minY, minZ, maxX, maxY, maxZ;

    public Aabb(double minX, double minY, double minZ, double maxX, double maxY, double maxZ) {
        this.minX = minX; this.minY = minY; this.minZ = minZ;
        this.maxX = maxX; this.maxY = maxY; this.maxZ = maxZ;
    }

    public static Aabb block(int x, int y, int z) { return new Aabb(x, y, z, x + 1, y + 1, z + 1); }

    public Aabb move(double dx, double dy, double dz) {
        return new Aabb(minX + dx, minY + dy, minZ + dz, maxX + dx, maxY + dy, maxZ + dz);
    }

    public boolean intersects(Aabb o) {
        return maxX > o.minX && minX < o.maxX && maxY > o.minY && minY < o.maxY && maxZ > o.minZ && minZ < o.maxZ;
    }

    public double clipY(Aabb block, double dy) {
        if (maxX <= block.minX || minX >= block.maxX || maxZ <= block.minZ || minZ >= block.maxZ) return dy;
        if (dy > 0 && minY >= block.maxY) dy = Math.min(dy, minY - block.maxY);
        if (dy < 0 && maxY <= block.minY) dy = Math.max(dy, maxY - block.minY);
        return dy;
    }

    public double clipX(Aabb block, double dx) {
        if (maxY <= block.minY || minY >= block.maxY || maxZ <= block.minZ || minZ >= block.maxZ) return dx;
        if (dx > 0 && minX >= block.maxX) dx = Math.min(dx, minX - block.maxX);
        if (dx < 0 && maxX <= block.minX) dx = Math.max(dx, maxX - block.minX);
        return dx;
    }

    public double clipZ(Aabb block, double dz) {
        if (maxX <= block.minX || minX >= block.maxX || maxY <= block.minY || minY >= block.maxY) return dz;
        if (dz > 0 && minZ >= block.maxZ) dz = Math.min(dz, minZ - block.maxZ);
        if (dz < 0 && maxZ <= block.minZ) dz = Math.max(dz, maxZ - block.minZ);
        return dz;
    }
}