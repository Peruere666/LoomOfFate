package com.loomoffate.rng;

import io.netty.buffer.ByteBuf;
import io.netty.buffer.Unpooled;
import net.minecraft.network.LpVec3;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.Vec3;
import org.junit.jupiter.api.Test;

import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import static org.junit.jupiter.api.Assertions.assertArrayEquals;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class DropVelocitySolverTest {

    private static DropObservation simulateNetworkDrop(long stateBefore, float xRot, float yRot, ByteBuf buf) {
        double[] raw = VanillaDropPhysics.simulateDropVelocity(stateBefore, xRot, yRot);
        buf.clear();
        LpVec3.write(buf, new Vec3(raw[0], raw[1], raw[2]));
        Vec3 decoded = LpVec3.read(buf);
        return DropObservation.fromDecodedVelocity(decoded.x(), decoded.y(), decoded.z(), xRot, yRot);
    }

    @Test
    void mthTrigTablesMatchVanilla26_4_1Exactly() {
        for (int deg = -720; deg <= 720; deg++) {
            double rad = (double) (deg * 0.017453292f);
            assertEquals(Mth.sin(rad), VanillaDropPhysics.mthSin(rad));
            assertEquals(Mth.cos(rad), VanillaDropPhysics.mthCos(rad));
        }
        double pitch90 = (double) (90.0f * 0.017453292f);
        assertEquals(1.0f, VanillaDropPhysics.mthSin(pitch90));
        assertEquals(0.0f, VanillaDropPhysics.mthCos(pitch90));
    }

    @Test
    void solves120RandomSeedsWithThreeDrops100PercentUniqueAndFast() {
        Random rng = new Random(20260401L);
        ByteBuf buf = Unpooled.buffer(16);
        int trials = 120;
        long totalNanos = 0L;

        for (int t = 0; t < trials; t++) {
            long seed = rng.nextLong() & LegacyLcg.MASK;
            float yaw = (rng.nextFloat() * 360.0f) - 180.0f;
            List<DropObservation> obs = List.of(
                simulateNetworkDrop(seed, 90.0f, yaw, buf),
                simulateNetworkDrop(LegacyLcg.advance(seed, 4L), 90.0f, yaw, buf),
                simulateNetworkDrop(LegacyLcg.advance(seed, 8L), 90.0f, yaw, buf)
            );

            SeedSolveResult result = DropVelocitySolver.solve(obs);
            totalNanos += result.elapsedNanos();

            assertEquals(SeedSolveResult.Status.UNIQUE, result.status(), "Failed on trial " + t);
            assertEquals(seed, result.internalStateBeforeFirst());
            assertEquals(LegacyLcg.advance(seed, 12L), result.internalStateAfterLastDrop());
            assertEquals(1, result.candidateCount());
            assertArrayEquals(new int[] { 0, 4, 8 }, result.matchedStepOffsets());
        }

        double avgMillis = (totalNanos / (double) trials) / 1_000_000.0d;
        assertTrue(avgMillis < 50.0d, "Average solve time too slow: " + avgMillis + " ms");
        buf.release();
    }

    @Test
    void solvesAdversarialBoundaryCasesWithoutFalseNegatives() {
        Random rng = new Random(99887766L);
        ByteBuf buf = Unpooled.buffer(16);

        int tinyRadiusCount = 0;
        int angleWrapCount = 0;
        int zeroDyCount = 0;
        int targetPerClass = 30;

        for (int i = 0; i < 100_000 && (tinyRadiusCount < targetPerClass
                || angleWrapCount < targetPerClass
                || zeroDyCount < targetPerClass); i++) {
            long s0 = rng.nextLong() & LegacyLcg.MASK;
            LegacyLcg probe = new LegacyLcg(s0);
            float u1 = probe.nextFloat();
            float u2 = probe.nextFloat();
            float u3 = probe.nextFloat();
            float u4 = probe.nextFloat();

            boolean isTinyR = u2 < 0.002f && tinyRadiusCount < targetPerClass;
            boolean isAngleWrap = (u1 < 0.0005f || u1 > 0.9995f) && angleWrapCount < targetPerClass;
            boolean isZeroDy = Math.abs(u3 - u4) < 0.0005f && zeroDyCount < targetPerClass;
            if (!isTinyR && !isAngleWrap && !isZeroDy) {
                continue;
            }

            List<DropObservation> obs = List.of(
                simulateNetworkDrop(s0, 90.0f, 0.0f, buf),
                simulateNetworkDrop(LegacyLcg.advance(s0, 4L), 90.0f, 0.0f, buf),
                simulateNetworkDrop(LegacyLcg.advance(s0, 8L), 90.0f, 0.0f, buf)
            );
            SeedSolveResult result = DropVelocitySolver.solve(obs);
            assertEquals(SeedSolveResult.Status.UNIQUE, result.status());
            assertEquals(s0, result.internalStateBeforeFirst());

            if (isTinyR) tinyRadiusCount++;
            if (isAngleWrap) angleWrapCount++;
            if (isZeroDy) zeroDyCount++;
        }

        assertEquals(targetPerClass, tinyRadiusCount);
        assertEquals(targetPerClass, angleWrapCount);
        assertEquals(targetPerClass, zeroDyCount);
        buf.release();
    }

    @Test
    void recoversStrayStepGapsAndSupportsArbitraryPitchYawAndMultiSamples() {
        Random rng = new Random(135792468L);
        ByteBuf buf = Unpooled.buffer(16);

        // 1. Stray-step gap recovery for N=3: (0, 5, 9), (0, 4, 10), (0, 6, 12)
        int[][] gapCases = {
            { 0, 5, 9 },
            { 0, 4, 10 },
            { 0, 6, 12 },
            { 0, 4, 9, 13 }
        };
        for (int[] offsets : gapCases) {
            long s0 = rng.nextLong() & LegacyLcg.MASK;
            List<DropObservation> obs = new ArrayList<>();
            for (int off : offsets) {
                obs.add(simulateNetworkDrop(LegacyLcg.advance(s0, off), 90.0f, 37.5f, buf));
            }
            SeedSolveResult result = DropVelocitySolver.solve(obs);
            assertEquals(SeedSolveResult.Status.UNIQUE, result.status());
            assertEquals(s0, result.internalStateBeforeFirst());
            assertEquals(LegacyLcg.advance(s0, offsets[offsets.length - 1] + 4L), result.internalStateAfterLastDrop());
            assertArrayEquals(offsets, result.matchedStepOffsets());
        }

        // 2. Arbitrary pitch/yaw observations (non-90 pitch) and 4/5 drops
        float[][] angles = {
            { 25.5f, -137.2f },
            { -45.0f, 180.0f },
            { 0.0f, 45.25f }
        };
        for (float[] angle : angles) {
            long s0 = rng.nextLong() & LegacyLcg.MASK;
            List<DropObservation> obs = List.of(
                simulateNetworkDrop(s0, angle[0], angle[1], buf),
                simulateNetworkDrop(LegacyLcg.advance(s0, 4L), angle[0], angle[1], buf),
                simulateNetworkDrop(LegacyLcg.advance(s0, 8L), angle[0], angle[1], buf),
                simulateNetworkDrop(LegacyLcg.advance(s0, 12L), angle[0], angle[1], buf)
            );
            SeedSolveResult result = DropVelocitySolver.solve(obs);
            assertEquals(SeedSolveResult.Status.UNIQUE, result.status());
            assertEquals(s0, result.internalStateBeforeFirst());
            assertEquals(LegacyLcg.advance(s0, 16L), result.internalStateAfterLastDrop());
        }

        // 3. Impossible observation returns NO_SOLUTION cleanly
        List<DropObservation> bogus = List.of(
            DropObservation.fromDecodedVelocity(0.5d, 0.5d, 0.5d, 90.0f, 0.0f),
            DropObservation.fromDecodedVelocity(-0.5d, 0.5d, -0.5d, 90.0f, 0.0f),
            DropObservation.fromDecodedVelocity(0.4d, -0.5d, 0.4d, 90.0f, 0.0f)
        );
        SeedSolveResult bogusRes = DropVelocitySolver.solve(bogus);
        assertEquals(SeedSolveResult.Status.NO_SOLUTION, bogusRes.status());
        buf.release();
    }
}
