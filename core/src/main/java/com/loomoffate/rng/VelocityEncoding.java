package com.loomoffate.rng;

/**
 * Network velocity encoding used by {@code ClientboundAddEntityPacket} / {@code SPacketSpawnObject}.
 */
public enum VelocityEncoding {
    /** MC 1.21.9+ / 26.x {@code LpVec3} (15-bit per axis, round, max error 1/32766). */
    LP_VEC3,
    /** MC 1.12.2 ~ 1.21.8 legacy signed {@code short} * 8000 (truncate toward zero, step 1/8000). */
    SHORT_8000
}
