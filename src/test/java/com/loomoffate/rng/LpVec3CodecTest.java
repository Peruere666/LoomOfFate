package com.loomoffate.rng;

import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import net.minecraft.network.LpVec3;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class LpVec3CodecTest {

    @Test
    void zeroEncodesExactlyTo16383AndDecodesToExactZero() {
        assertEquals(16383L, LpVec3Codec.packAxis(0.0d));
        assertEquals(0.0d, LpVec3Codec.unpackAxis(16383L), 0.0d);
        assertArrayEquals(new long[] { 16383L, 16383L, 16383L }, LpVec3Codec.quantizeUnitScale(0.0d, 0.0d, 0.0d));
        assertArrayEquals(new long[] { 0L, 16383L, 16383L, 16383L }, LpVec3Codec.quantize(0.0d, 0.0d, 0.0d));
    }

    @Test
    void randomUnitScaleVelocitiesRespectMaxErrorBoundAndMatchVanillaLpVec3() {
        Random rng = new Random(20260401L);
        ByteBuf buf = Unpooled.buffer(16);

        for (int i = 0; i < 10_000; i++) {
            double vx = (rng.nextDouble() * 2.0d - 1.0d) * 0.99d;
            double vy = (rng.nextDouble() * 2.0d - 1.0d) * 0.99d;
            double vz = (rng.nextDouble() * 2.0d - 1.0d) * 0.99d;

            long[] q = LpVec3Codec.quantizeUnitScale(vx, vy, vz);
            double dx = LpVec3Codec.unpackAxis(q[0]);
            double dy = LpVec3Codec.unpackAxis(q[1]);
            double dz = LpVec3Codec.unpackAxis(q[2]);

            double maxBound = LpVec3Codec.SCALE1_MAX_ERROR + 1e-15d;
            assertTrue(Math.abs(dx - vx) <= maxBound, "vx error exceeded bound");
            assertTrue(Math.abs(dy - vy) <= maxBound, "vy error exceeded bound");
            assertTrue(Math.abs(dz - vz) <= maxBound, "vz error exceeded bound");

            // Cross-check exact decoded values against MC 26.4.1 LpVec3.write/read
            buf.clear();
            LpVec3.write(buf, new Vec3(vx, vy, vz));
            Vec3 decoded = LpVec3.read(buf);
            assertEquals(decoded.x(), dx, 0.0d);
            assertEquals(decoded.y(), dy, 0.0d);
            assertEquals(decoded.z(), dz, 0.0d);
        }
        buf.release();
    }

    @Test
    void scaleBoundariesAndLargeScalesMatchVanillaLpVec3() {
        double[][] vectors = {
            { 0.0d, 0.0d, 0.0d },
            { 1e-6d, -1e-6d, 2e-5d },             // below ABS_MIN_VALUE -> scale 0
            { 0.01d, -0.2d, -0.015d },            // scale 1 (drop velocity)
            { 1.0d, -0.5d, 0.25d },               // scale 1 exact boundary
            { 1.0001d, -0.5d, 0.25d },            // scale 2
            { -2.75d, 1.5d, 0.0d },               // scale 3
            { 3.5d, -1.2d, 2.8d },                // scale 4 (continuation flag boundary)
            { -4.0d, 4.0d, -3.99d },              // scale 4 exact
            { 15.3d, -12.7d, 42.9d },             // scale 43 (VarInt continuation)
            { Double.NaN, 0.5d, -0.5d },          // NaN sanitization
            { 2.0E10d, -2.0E10d, 100.0d }         // ABS_MAX_VALUE clamp
        };

        ByteBuf buf = Unpooled.buffer(32);
        for (double[] vec : vectors) {
            long[] encoded = LpVec3Codec.quantize(vec[0], vec[1], vec[2]);
            double[] decoded = LpVec3Codec.decode(encoded[0], encoded[1], encoded[2], encoded[3]);

            buf.clear();
            LpVec3.write(buf, new Vec3(vec[0], vec[1], vec[2]));
            Vec3 vanillaDecoded = LpVec3.read(buf);

            assertEquals(vanillaDecoded.x(), decoded[0], 0.0d);
            assertEquals(vanillaDecoded.y(), decoded[1], 0.0d);
            assertEquals(vanillaDecoded.z(), decoded[2], 0.0d);
        }
        buf.release();
    }
}
