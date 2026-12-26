package com.loomoffate.rng;

import java.util.Objects;

/**
 * Single observed item drop velocity (as decoded from {@code ClientboundAddEntityPacket})
 * paired with the player's pitch/yaw at drop time and its exact unit-scale {@code LpVec3} axes.
 */
public record DropObservation(
    double vx,
    double vy,
    double vz,
    float xRotDeg,
    float yRotDeg,
    long[] quantizedAxes
) {
    public DropObservation {
        Objects.requireNonNull(quantizedAxes, "quantizedAxes");
        if (quantizedAxes.length != 3) {
            throw new IllegalArgumentException("quantizedAxes must have length 3");
        }
        quantizedAxes = quantizedAxes.clone();
    }

    @Override
    public long[] quantizedAxes() {
        return quantizedAxes.clone();
    }

    public static DropObservation fromDecodedVelocity(
        double vx,
        double vy,
        double vz,
        float xRotDeg,
        float yRotDeg
    ) {
        return new DropObservation(
            vx,
            vy,
            vz,
            xRotDeg,
            yRotDeg,
            LpVec3Codec.quantizeUnitScale(vx, vy, vz)
        );
    }
}
