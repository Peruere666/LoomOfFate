package com.loomoffate.rng;

import java.util.Arrays;
import java.util.Objects;

/**
 * Single observed item drop velocity (as decoded from spawn entity packet) paired with player
 * pitch/yaw at drop time, encoding mode, trig table mode, and exact quantized integer axes.
 */
public final class DropObservation {
    private final double vx;
    private final double vy;
    private final double vz;
    private final float xRotDeg;
    private final float yRotDeg;
    private final long[] quantizedAxes;
    private final VelocityEncoding encoding;
    private final TrigTableMode trigMode;

    public DropObservation(
        double vx,
        double vy,
        double vz,
        float xRotDeg,
        float yRotDeg,
        long[] quantizedAxes,
        VelocityEncoding encoding,
        TrigTableMode trigMode
    ) {
        Objects.requireNonNull(quantizedAxes, "quantizedAxes");
        Objects.requireNonNull(encoding, "encoding");
        Objects.requireNonNull(trigMode, "trigMode");
        if (quantizedAxes.length != 3) {
            throw new IllegalArgumentException("quantizedAxes must have length 3");
        }
        this.vx = vx;
        this.vy = vy;
        this.vz = vz;
        this.xRotDeg = xRotDeg;
        this.yRotDeg = yRotDeg;
        this.quantizedAxes = quantizedAxes.clone();
        this.encoding = encoding;
        this.trigMode = trigMode;
    }

    public DropObservation(
        double vx,
        double vy,
        double vz,
        float xRotDeg,
        float yRotDeg,
        long[] quantizedAxes
    ) {
        this(vx, vy, vz, xRotDeg, yRotDeg, quantizedAxes, VelocityEncoding.LP_VEC3, TrigTableMode.MODERN_DOUBLE_ROUND);
    }

    public static DropObservation fromDecodedVelocity(
        double vx,
        double vy,
        double vz,
        float xRotDeg,
        float yRotDeg
    ) {
        return fromDecodedVelocity(
            vx, vy, vz, xRotDeg, yRotDeg,
            VelocityEncoding.LP_VEC3,
            TrigTableMode.MODERN_DOUBLE_ROUND
        );
    }

    public static DropObservation fromDecodedVelocity(
        double vx,
        double vy,
        double vz,
        float xRotDeg,
        float yRotDeg,
        VelocityEncoding encoding,
        TrigTableMode trigMode
    ) {
        long[] q = (encoding == VelocityEncoding.SHORT_8000)
            ? ShortVelocityCodec.quantize(vx, vy, vz)
            : LpVec3Codec.quantizeUnitScale(vx, vy, vz);
        return new DropObservation(vx, vy, vz, xRotDeg, yRotDeg, q, encoding, trigMode);
    }

    public static DropObservation fromRawShortAxes(
        int rawX,
        int rawY,
        int rawZ,
        float xRotDeg,
        float yRotDeg,
        TrigTableMode trigMode
    ) {
        return new DropObservation(
            ShortVelocityCodec.unpackAxis(rawX),
            ShortVelocityCodec.unpackAxis(rawY),
            ShortVelocityCodec.unpackAxis(rawZ),
            xRotDeg,
            yRotDeg,
            new long[] { rawX, rawY, rawZ },
            VelocityEncoding.SHORT_8000,
            trigMode
        );
    }

    public double vx() {
        return vx;
    }

    public double vy() {
        return vy;
    }

    public double vz() {
        return vz;
    }

    public float xRotDeg() {
        return xRotDeg;
    }

    public float yRotDeg() {
        return yRotDeg;
    }

    public long[] quantizedAxes() {
        return quantizedAxes.clone();
    }

    public VelocityEncoding encoding() {
        return encoding;
    }

    public TrigTableMode trigMode() {
        return trigMode;
    }

    @Override
    public boolean equals(Object o) {
        if (this == o) {
            return true;
        }
        if (!(o instanceof DropObservation)) {
            return false;
        }
        DropObservation that = (DropObservation) o;
        return Double.compare(that.vx, vx) == 0
            && Double.compare(that.vy, vy) == 0
            && Double.compare(that.vz, vz) == 0
            && Float.compare(that.xRotDeg, xRotDeg) == 0
            && Float.compare(that.yRotDeg, yRotDeg) == 0
            && encoding == that.encoding
            && trigMode == that.trigMode
            && Arrays.equals(quantizedAxes, that.quantizedAxes);
    }

    @Override
    public int hashCode() {
        int result = Objects.hash(vx, vy, vz, xRotDeg, yRotDeg, encoding, trigMode);
        return 31 * result + Arrays.hashCode(quantizedAxes);
    }
}
