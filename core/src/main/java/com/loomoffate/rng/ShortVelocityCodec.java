package com.loomoffate.rng;

/**
 * Pure-Java codec for legacy Minecraft (1.12.2 ~ 1.21.8) {@code short} * 8000 network velocity encoding
 * ({@code ClientboundAddEntityPacket} / {@code SPacketSpawnObject}).
 *
 * <p>Vanilla truncates {@code clamp(v, -3.9, 3.9) * 8000.0} toward zero via {@code (int)} cast,
 * then sends it as a signed 16-bit {@code short}. Decoded value is {@code q / 8000.0}.</p>
 */
public final class ShortVelocityCodec {
    public static final double SCALE = 8000.0d;
    public static final double MAX_COMPONENT = 3.9d;
    /** Step size between consecutive quantized values. */
    public static final double STEP = 1.0d / SCALE;
    /** Half-step when constraining against the midpoint of the truncation interval. */
    public static final double HALF_STEP = 0.5d / SCALE;

    private ShortVelocityCodec() {
    }

    public static double clamp(double value) {
        if (Double.isNaN(value)) {
            return 0.0d;
        }
        if (value < -MAX_COMPONENT) {
            return -MAX_COMPONENT;
        }
        if (value > MAX_COMPONENT) {
            return MAX_COMPONENT;
        }
        return value;
    }

    /** Exact vanilla truncation quantization: {@code (int) (clamp(v, -3.9, 3.9) * 8000.0)}. */
    public static int packAxis(double value) {
        return (int) (clamp(value) * SCALE);
    }

    public static double unpackAxis(long q) {
        return (double) q / SCALE;
    }

    /**
     * Returns the midpoint of the pre-quantization real interval that truncates toward zero to {@code q}.
     * For {@code q > 0}: {@code [q/8000, (q+1)/8000)};
     * for {@code q < 0}: {@code ((q-1)/8000, q/8000]};
     * for {@code q == 0}: {@code (-1/8000, +1/8000)}.
     */
    public static double intervalMidpoint(long q) {
        if (q > 0L) {
            return ((double) q + 0.5d) / SCALE;
        }
        if (q < 0L) {
            return ((double) q - 0.5d) / SCALE;
        }
        return 0.0d;
    }

    public static double intervalHalfWidth(long q) {
        return (q == 0L) ? STEP : HALF_STEP;
    }

    public static long[] quantize(double vx, double vy, double vz) {
        return new long[] { packAxis(vx), packAxis(vy), packAxis(vz) };
    }

    public static double[] decode(long qx, long qy, long qz) {
        return new double[] { unpackAxis(qx), unpackAxis(qy), unpackAxis(qz) };
    }
}
