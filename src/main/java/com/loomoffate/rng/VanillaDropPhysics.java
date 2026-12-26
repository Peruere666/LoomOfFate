package com.loomoffate.rng;

/**
 * Pure-Java forward physics model for MC 26.4.1 {@code LivingEntity.createItemStackToDrop}
 * ({@code dropRandomly == false}) and {@code Mth.sin(double)} / {@code Mth.cos(double)}.
 */
public final class VanillaDropPhysics {
    private static final double SIN_SCALE = 10430.378350470453d;
    private static final float DEG_TO_RAD = 0.017453292f;
    private static final float TWO_PI_F = 6.2831855f;
    private static final float FLOAT_MULTIPLIER = 5.9604645E-8f;

    private static final float[] SIN = new float[65536];

    static {
        for (int i = 0; i < SIN.length; i++) {
            SIN[i] = (float) Math.sin((double) i / SIN_SCALE);
        }
        SIN[0] = 0.0f;
        SIN[16384] = 1.0f;
        SIN[32768] = 0.0f;
        SIN[49152] = -1.0f;
    }

    private VanillaDropPhysics() {
    }

    /**
     * Exact match for MC 26.4.1 {@code Mth.sin(double)}.
     */
    public static float mthSin(double rad) {
        if (rad >= 0.0d) {
            return SIN[(int) ((long) (rad * SIN_SCALE + 0.5d) & 65535L)];
        }
        return -SIN[(int) ((long) ((-rad) * SIN_SCALE + 0.5d) & 65535L)];
    }

    /**
     * Exact match for MC 26.4.1 {@code Mth.cos(double)}.
     */
    public static float mthCos(double rad) {
        if (rad >= 0.0d) {
            return SIN[(int) ((long) (rad * SIN_SCALE + 16384.0d + 0.5d) & 65535L)];
        }
        return SIN[(int) ((long) ((-rad) * SIN_SCALE + 16384.0d + 0.5d) & 65535L)];
    }

    /**
     * Simulates exact pre-network initial velocity {@code {dx, dy, dz}} of a normal player drop
     * ({@code dropRandomly == false}), consuming 4 LCG steps ({@code u1, u2, u3, u4}).
     */
    public static double[] simulateDropVelocity(long stateBeforeDrop, float xRotDeg, float yRotDeg) {
        float sinPitch = mthSin((double) (xRotDeg * DEG_TO_RAD));
        float cosPitch = mthCos((double) (xRotDeg * DEG_TO_RAD));
        float sinYaw = mthSin((double) (yRotDeg * DEG_TO_RAD));
        float cosYaw = mthCos((double) (yRotDeg * DEG_TO_RAD));

        long s1 = LegacyLcg.stepForward(stateBeforeDrop);
        float u1 = (float) (s1 >>> 24) * FLOAT_MULTIPLIER;
        float angle = u1 * TWO_PI_F;

        long s2 = LegacyLcg.stepForward(s1);
        float u2 = (float) (s2 >>> 24) * FLOAT_MULTIPLIER;
        float radius = 0.02f * u2;

        double dx = (double) (-sinYaw * cosPitch * 0.3f) + Math.cos((double) angle) * (double) radius;

        long s3 = LegacyLcg.stepForward(s2);
        float u3 = (float) (s3 >>> 24) * FLOAT_MULTIPLIER;
        long s4 = LegacyLcg.stepForward(s3);
        float u4 = (float) (s4 >>> 24) * FLOAT_MULTIPLIER;

        // Exact bytecode precision: dy is computed entirely in IEEE-754 float before widening to double.
        double dy = (double) ((-sinPitch * 0.3f + 0.1f) + (u3 - u4) * 0.1f);

        double dz = (double) (cosYaw * cosPitch * 0.3f) + Math.sin((double) angle) * (double) radius;
        return new double[] { dx, dy, dz };
    }

    /**
     * Simulates the exact unit-scale {@code LpVec3} quantized integer axes {@code {qx, qy, qz}}
     * for a normal player drop.
     */
    public static long[] simulateDropQuantized(long stateBeforeDrop, float xRotDeg, float yRotDeg) {
        double[] velocity = simulateDropVelocity(stateBeforeDrop, xRotDeg, yRotDeg);
        return LpVec3Codec.quantizeUnitScale(velocity[0], velocity[1], velocity[2]);
    }
}
