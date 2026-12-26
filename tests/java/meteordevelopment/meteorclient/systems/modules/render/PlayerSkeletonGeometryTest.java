package meteordevelopment.meteorclient.systems.modules.render;

public final class PlayerSkeletonGeometryTest {
    public static void main(String[] args) {
        var geometry = new PlayerSkeletonGeometry();
        check(geometry.set(12, 64, -8, 1.8, 0, 0, 0, 1), "standing geometry is valid");
        check(close(geometry.feet[0].y, 64) && close(geometry.feet[1].y, 64), "standing feet reach the base");
        check(close(geometry.shoulders[0].x + geometry.shoulders[1].x, 24), "shoulders are symmetric");

        for (double height : new double[] {0.9, 1.8, 3.6}) {
            for (double yaw : new double[] {0, 90, -145}) {
                for (double phase : new double[] {0, 1, 2.3, 10}) {
                    check(geometry.set(12, 64, -8, height, yaw, phase, 1, 1), "walking geometry is valid");
                    for (int side = 0; side < 2; side++) {
                        check(close(distance(geometry.shoulders[side], geometry.hands[side]), height * 0.30), "arm length is constant");
                        check(close(distance(geometry.hips[side], geometry.feet[side]), height * 0.50), "leg length is constant");
                    }
                }
            }
        }
        check(geometry.set(0, 0, 0, 1.8, 0, Math.PI / (2 * 0.6662), 1, 1), "swing is valid");
        check(geometry.hands[0].z < 0 && geometry.hands[1].z > 0, "arms swing in opposite directions");
        check(geometry.feet[0].z > 0 && geometry.feet[1].z < 0, "legs counter-swing against arms");
        check(geometry.set(0, 0, 0, 1.8, 0, Math.PI / (2 * 0.6662), 1, 0), "zero motion is valid");
        check(close(geometry.feet[0].z, geometry.hips[0].z) && close(geometry.hands[1].z, geometry.shoulders[1].z),
            "zero motion keeps both sides upright");
        check(geometry.set(0, 0, 0, 1.8, 0, Math.PI / (2 * 0.6662), 100, 1.5), "large speed is valid");
        check(Math.abs(geometry.feet[0].z - geometry.hips[0].z) <= 0.9 * Math.sin(0.7) + 1e-9,
            "swing stays bounded even for extreme speeds");
        check(!geometry.set(0, 0, 0, 0, 0, 0, 0, 1), "zero height is rejected");
        check(!geometry.set(0, 0, 0, 1.8, Double.NaN, 0, 0, 1), "invalid yaw is rejected");
        check(!geometry.set(0, 0, 0, 1.8, 0, Double.POSITIVE_INFINITY, 0, 1), "invalid animation is rejected");
        check(!geometry.set(0, 0, 0, 1.8, 0, 0, 0, -1), "negative motion is rejected");
    }

    private static double distance(PlayerSkeletonGeometry.Point a, PlayerSkeletonGeometry.Point b) {
        return Math.sqrt(Math.pow(a.x - b.x, 2) + Math.pow(a.y - b.y, 2) + Math.pow(a.z - b.z, 2));
    }

    private static boolean close(double a, double b) { return Math.abs(a - b) < 1e-9; }
    private static void check(boolean condition, String message) { if (!condition) throw new AssertionError(message); }
}
