package com.loomoffate.rng;

/**
 * Pure-Java forward physics model for player normal item drops ({@code dropRandomly == false}),
 * supporting both MC 26.4.1 {@code Mth.sin(double)} rounding table and classic 1.12.2 ~ 1.21.x
 * {@code Mth.sin(float)} / {@code MathHelper.sin(float)} truncation table, plus both
 * {@link VelocityEncoding#LP_VEC3} and {@link VelocityEncoding#SHORT_8000}.
 */
public final class VanillaDropPhysics {
    private static final double SIN_SCALE_D = 10430.378350470453d;
    private static final float SIN_SCALE_F = 10430.378f;
    private static final float DEG_TO_RAD = 0.017453292f;
    private static final float TWO_PI_F = 6.2831855f;
    private static final float FLOAT_MULTIPLIER = 5.9604645E-8f;

    private static final float[] SIN_MODERN = new float[65536];
    private static final float[] SIN_DOUBLE_TRUNC = new float[65536];
    private static final float[] SIN_CLASSIC = new float[65536];

    static {
        for (int i = 0; i < SIN_MODERN.length; i++) {
            SIN_CLASSIC[i] = (float) Math.sin((double) i * Math.PI * 2.0d / 65536.0d);
            float modernVal = (float) Math.sin((double) i / SIN_SCALE_D);
            SIN_DOUBLE_TRUNC[i] = modernVal;
            SIN_MODERN[i] = modernVal;
        }
        SIN_MODERN[0] = 0.0f;
        SIN_MODERN[16384] = 1.0f;
        SIN_MODERN[32768] = 0.0f;
        SIN_MODERN[49152] = -1.0f;
    }

    private VanillaDropPhysics() {
    }

    public static float mthSin(double rad) {
        return mthSin(rad, TrigTableMode.MODERN_DOUBLE_ROUND);
    }

    public static float mthCos(double rad) {
        return mthCos(rad, TrigTableMode.MODERN_DOUBLE_ROUND);
    }

    public static float mthSin(double rad, TrigTableMode mode) {
        if (mode == TrigTableMode.CLASSIC_FLOAT_TRUNC) {
            float f = (float) rad;
            return SIN_CLASSIC[(int) (f * SIN_SCALE_F) & 65535];
        }
        if (mode == TrigTableMode.MODERN_DOUBLE_TRUNC) {
            return SIN_DOUBLE_TRUNC[(int) ((long) (rad * SIN_SCALE_D) & 65535L)];
        }
        if (rad >= 0.0d) {
            return SIN_MODERN[(int) ((long) (rad * SIN_SCALE_D + 0.5d) & 65535L)];
        }
        return -SIN_MODERN[(int) ((long) ((-rad) * SIN_SCALE_D + 0.5d) & 65535L)];
    }

    public static float mthCos(double rad, TrigTableMode mode) {
        if (mode == TrigTableMode.CLASSIC_FLOAT_TRUNC) {
            float f = (float) rad;
            return SIN_CLASSIC[(int) (f * SIN_SCALE_F + 16384.0f) & 65535];
        }
        if (mode == TrigTableMode.MODERN_DOUBLE_TRUNC) {
            return SIN_DOUBLE_TRUNC[(int) ((long) (rad * SIN_SCALE_D + 16384.0d) & 65535L)];
        }
        if (rad >= 0.0d) {
            return SIN_MODERN[(int) ((long) (rad * SIN_SCALE_D + 16384.0d + 0.5d) & 65535L)];
        }
        return SIN_MODERN[(int) ((long) ((-rad) * SIN_SCALE_D + 16384.0d + 0.5d) & 65535L)];
    }

    public static double[] simulateDropVelocity(long stateBeforeDrop, float xRotDeg, float yRotDeg) {
        return simulateDropVelocity(stateBeforeDrop, xRotDeg, yRotDeg, TrigTableMode.MODERN_DOUBLE_ROUND);
    }

    public static double[] simulateDropVelocity(
        long stateBeforeDrop,
        float xRotDeg,
        float yRotDeg,
        TrigTableMode trigMode
    ) {
        float sinPitch = mthSin((double) (xRotDeg * DEG_TO_RAD), trigMode);
        float cosPitch = mthCos((double) (xRotDeg * DEG_TO_RAD), trigMode);
        float sinYaw = mthSin((double) (yRotDeg * DEG_TO_RAD), trigMode);
        float cosYaw = mthCos((double) (yRotDeg * DEG_TO_RAD), trigMode);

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

        double dy = (double) ((-sinPitch * 0.3f + 0.1f) + (u3 - u4) * 0.1f);
        double dz = (double) (cosYaw * cosPitch * 0.3f) + Math.sin((double) angle) * (double) radius;
        return new double[] { dx, dy, dz };
    }

    public static long[] simulateDropQuantized(long stateBeforeDrop, float xRotDeg, float yRotDeg) {
        return simulateDropQuantized(
            stateBeforeDrop,
            xRotDeg,
            yRotDeg,
            VelocityEncoding.LP_VEC3,
            TrigTableMode.MODERN_DOUBLE_ROUND
        );
    }

    public static long[] simulateDropQuantized(
        long stateBeforeDrop,
        float xRotDeg,
        float yRotDeg,
        VelocityEncoding encoding,
        TrigTableMode trigMode
    ) {
        double[] velocity = simulateDropVelocity(stateBeforeDrop, xRotDeg, yRotDeg, trigMode);
        if (encoding == VelocityEncoding.SHORT_8000) {
            return ShortVelocityCodec.quantize(velocity[0], velocity[1], velocity[2]);
        }
        return LpVec3Codec.quantizeUnitScale(velocity[0], velocity[1], velocity[2]);
    }
}
