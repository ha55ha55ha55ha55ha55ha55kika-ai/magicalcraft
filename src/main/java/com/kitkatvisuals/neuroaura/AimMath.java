package com.kitkatvisuals.neuroaura;

/**
 * Minecraft angle conventions: yaw 0 looks along +Z, yaw 90 looks along -X (south = 0, west = 90),
 * pitch -90 is straight up, +90 straight down. All angles in degrees.
 */
public final class AimMath {
    private AimMath() {}

    public static double wrapDegrees(double a) {
        a %= 360.0;
        if (a >= 180.0) a -= 360.0;
        if (a < -180.0) a += 360.0;
        return a;
    }

    public static double yawTo(double dx, double dz) {
        return Math.toDegrees(Math.atan2(-dx, dz));
    }

    public static double pitchTo(double dx, double dy, double dz) {
        double horizontal = Math.sqrt(dx * dx + dz * dz);
        return -Math.toDegrees(Math.atan2(dy, horizontal));
    }

    /** Moves current toward goal by at most maxStep degrees along the shortest arc. */
    public static double stepToward(double current, double goal, double maxStep) {
        double diff = wrapDegrees(goal - current);
        if (Math.abs(diff) <= maxStep) return current + diff;
        return current + Math.copySign(maxStep, diff);
    }

    /** Splits a target velocity (blocks per tick, x/z) into speed away from us and speed across our line to it. */
    public static double[] relativeSpeeds(double toTargetX, double toTargetZ, double velX, double velZ) {
        double len = Math.sqrt(toTargetX * toTargetX + toTargetZ * toTargetZ);
        if (len < 1e-6) return new double[] {0.0, 0.0};
        double fx = toTargetX / len;
        double fz = toTargetZ / len;
        double forward = velX * fx + velZ * fz;
        double lateral = velX * (-fz) + velZ * fx;
        return new double[] {forward, lateral};
    }

    /** Network input vector. Scales are fixed so saved weights stay valid. */
    public static double[] features(double distance, double forwardSpeed, double lateralSpeed,
                                    double ownYawSpeed, double pitch) {
        return new double[] {
            clamp(distance / 6.0, 0, 2),
            clamp(forwardSpeed / 0.5, -2, 2),
            clamp(lateralSpeed / 0.5, -2, 2),
            clamp(ownYawSpeed / 30.0, -3, 3),
            clamp(pitch / 90.0, -1, 1)
        };
    }

    public static double clamp(double v, double lo, double hi) {
        return Math.max(lo, Math.min(hi, v));
    }
}
