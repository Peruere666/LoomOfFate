package com.loomoffate.rng;

/**
 * Pure-Java implementation of Minecraft 26.4.1 / 1.21.9+ {@code net.minecraft.network.LpVec3}
 * quantization and decoding, matching vanilla bytecode exactly.
 */
public final class LpVec3Codec {
    public static final double MAX_QUANTIZED = 32766.0d;
    public static final double SCALE1_MAX_ERROR = 1.0d / 32766.0d;
    public static final double ABS_MAX_VALUE = 1.7179869183E10d;
    public static final double ABS_MIN_VALUE = 3.051944088384301E-5d;
    public static final long ZERO_AXIS_QUANTIZED = 16383L;

    private static final long DATA_BITS_MASK = 32767L;

    private LpVec3Codec() {
    }

    public static double sanitize(double value) {
        if (Double.isNaN(value)) {
            return 0.0d;
        }
        if (value < -ABS_MAX_VALUE) {
            return -ABS_MAX_VALUE;
        }
        if (value > ABS_MAX_VALUE) {
            return ABS_MAX_VALUE;
        }
        return value;
    }

    public static long packAxis(double norm) {
        return Math.round((norm * 0.5d + 0.5d) * MAX_QUANTIZED);
    }

    public static double unpackAxis(long q) {
        return Math.min((double) (q & DATA_BITS_MASK), MAX_QUANTIZED) * 2.0d / MAX_QUANTIZED - 1.0d;
    }

    public static long[] quantizeUnitScale(double vx, double vy, double vz) {
        double sx = sanitize(vx);
        double sy = sanitize(vy);
        double sz = sanitize(vz);
        double maxAbs = Math.max(Math.abs(sx), Math.max(Math.abs(sy), Math.abs(sz)));
        if (maxAbs < ABS_MIN_VALUE) {
            return new long[] { ZERO_AXIS_QUANTIZED, ZERO_AXIS_QUANTIZED, ZERO_AXIS_QUANTIZED };
        }
        return new long[] { packAxis(sx), packAxis(sy), packAxis(sz) };
    }

    public static long[] quantize(double vx, double vy, double vz) {
        double sx = sanitize(vx);
        double sy = sanitize(vy);
        double sz = sanitize(vz);
        double maxAbs = Math.max(Math.abs(sx), Math.max(Math.abs(sy), Math.abs(sz)));
        if (maxAbs < ABS_MIN_VALUE) {
            return new long[] { 0L, ZERO_AXIS_QUANTIZED, ZERO_AXIS_QUANTIZED, ZERO_AXIS_QUANTIZED };
        }
        long scale = (long) Math.ceil(maxAbs);
        double invScale = (double) scale;
        return new long[] {
            scale,
            packAxis(sx / invScale),
            packAxis(sy / invScale),
            packAxis(sz / invScale)
        };
    }

    public static double[] decode(long scale, long qx, long qy, long qz) {
        if (scale == 0L) {
            return new double[] { 0.0d, 0.0d, 0.0d };
        }
        double s = (double) scale;
        return new double[] {
            unpackAxis(qx) * s,
            unpackAxis(qy) * s,
            unpackAxis(qz) * s
        };
    }
}
