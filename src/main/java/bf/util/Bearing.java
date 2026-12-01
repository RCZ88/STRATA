package bf.util;

/**
 * PHASE 3.1: the BOSS COMPASS bearing math - the "indicator doesn't respond
 * when I turn" fix.
 *
 * ROOT CAUSE (found in Hud): the heading was computed through a DOUBLE
 * Math.toDegrees() - floorMod(yawDeg*100, 36000)/100 was fed back through
 * Math.toDegrees again, so the "heading" was the true heading times 57.3.
 * The locator arrow and the whole compass strip rotated essentially at random
 * as the player turned (correct only near yaw 0).
 *
 * This class is the pure, headless-testable fix: the relative bearing comes
 * from the camera's ACTUAL forward + right vectors projected onto the XZ plane
 *
 *      rel = atan2(dot(dirXZ, camRightXZ), dot(dirXZ, camForwardXZ))
 *
 * so boss dead ahead = 0 deg, to the right = +90, behind = +/-180 - and
 * turning right moves the indicator smoothly left (rel strictly decreases as
 * the yaw grows). The camera basis here is the engine's:
 *
 *      forward = (sin yaw, 0, -cos yaw)     right = (cos yaw, 0, sin yaw)
 */
public final class Bearing {

    /** Camera-forward azimuth of a world direction: 0 = dead ahead, +90 = to
     *  the right, -90 = left, +/-180 = behind. Pure function of the camera yaw. */
    public static float relative(double camYaw, double dx, double dz) {
        double fx = Math.sin(camYaw), fz = -Math.cos(camYaw);   // camera forward (XZ)
        double rx = Math.cos(camYaw), rz = Math.sin(camYaw);    // camera right (XZ)
        double len = Math.sqrt(dx * dx + dz * dz);
        if (len < 1e-9) return 0f;
        dx /= len;
        dz /= len;
        double fwd = dx * fx + dz * fz;
        double right = dx * rx + dz * rz;
        return (float) Math.toDegrees(Math.atan2(right, fwd));
    }

    /** Camera COMPASS heading in [0, 360): 0 = north (-Z), 90 = east (+X).
     *  Handles unbounded + negative yaw through proper wrapping (the old
     *  int-cast path also overflowed after ~596 full turns). */
    public static float heading(double camYaw) {
        double deg = Math.toDegrees(camYaw);
        double h = deg - Math.floor(deg / 360.0) * 360.0;
        return (float) (h < 0 ? h + 360.0 : h);
    }

    /** World compass bearing of a direction in (-180, 180]: 0 = north (-Z),
     *  +90 = east (+X), +/-180 = south. */
    public static float worldBearing(double dx, double dz) {
        return (float) Math.toDegrees(Math.atan2(dx, -dz));
    }

    /** Cardinal label of a heading/bearing (N/NE/E/...), 8-way. */
    public static String cardinal(float deg) {
        String[] names = {"N", "NE", "E", "SE", "S", "SW", "W", "NW"};
        int i = (int) Math.floorMod(Math.round(deg / 45f), 8);
        return names[i];
    }

    private Bearing() { }
}
