package com.loomoffate.rng;

import java.math.BigInteger;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashSet;
import java.util.List;
import java.util.Set;

/**
 * Recovers the exact 48-bit player internal LCG state from 2-6 item drop velocity observations
 * using a weighted modular lattice, exact BigInteger FP-LLL reduction, Schnorr-Euchner sphere
 * enumeration, and bit-exact {@link VanillaDropPhysics} + codec verification.
 *
 * <p>Supports both MC 1.21.9+/26.x {@link VelocityEncoding#LP_VEC3} and legacy MC 1.12.2~1.21.8
 * {@link VelocityEncoding#SHORT_8000}.</p>
 */
public final class DropVelocitySolver {
    private static final BigInteger MOD = BigInteger.ONE.shiftLeft(48);
    private static final double MOD_DOUBLE = (double) (1L << 48);
    private static final double LP_EPS = LpVec3Codec.SCALE1_MAX_ERROR + 1e-11d;
    private static final double TWO_PI_F = (double) 6.2831855f;
    private static final double RADIUS_SCALE = (double) 0.02f;
    private static final float DEG_TO_RAD = 0.017453292f;
    private static final double SCALE_DOWN = Math.scalb(1.0d, -35);
    private static final int MAX_LLL_ITERS = 20_000;
    private static final int MAX_ENUM_NODES = 250_000;
    private static final int MAX_CANDIDATES = 16;

    private DropVelocitySolver() {
    }

    public static SeedSolveResult solve(List<DropObservation> observations) {
        long totalStart = System.nanoTime();
        if (observations == null || observations.size() < 2) {
            return new SeedSolveResult(
                SeedSolveResult.Status.NO_SOLUTION,
                0L,
                0L,
                0,
                new int[0],
                System.nanoTime() - totalStart
            );
        }

        int count = observations.size();
        int[] defaultOffsets = new int[count];
        for (int i = 0; i < count; i++) {
            defaultOffsets[i] = 4 * i;
        }

        SeedSolveResult primary = solveWithOffsets(observations, defaultOffsets);
        if (primary.status() != SeedSolveResult.Status.NO_SOLUTION) {
            return primary;
        }

        SeedSolveResult firstMultiple = null;
        for (int[] candidateOffsets : generateFallbackOffsets(count)) {
            SeedSolveResult attempt = solveWithOffsets(observations, candidateOffsets);
            if (attempt.status() == SeedSolveResult.Status.UNIQUE) {
                return new SeedSolveResult(
                    SeedSolveResult.Status.UNIQUE,
                    attempt.internalStateAfterLastDrop(),
                    attempt.internalStateBeforeFirst(),
                    1,
                    candidateOffsets,
                    System.nanoTime() - totalStart
                );
            }
            if (attempt.status() == SeedSolveResult.Status.MULTIPLE && firstMultiple == null) {
                firstMultiple = attempt;
            }
        }

        if (firstMultiple != null) {
            return new SeedSolveResult(
                SeedSolveResult.Status.MULTIPLE,
                0L,
                0L,
                firstMultiple.candidateCount(),
                firstMultiple.matchedStepOffsets(),
                System.nanoTime() - totalStart
            );
        }

        return new SeedSolveResult(
            SeedSolveResult.Status.NO_SOLUTION,
            0L,
            0L,
            0,
            new int[0],
            System.nanoTime() - totalStart
        );
    }

    public static SeedSolveResult solveWithOffsets(List<DropObservation> observations, int[] stepOffsets) {
        long startNanos = System.nanoTime();
        if (observations == null || observations.size() < 2) {
            return new SeedSolveResult(
                SeedSolveResult.Status.NO_SOLUTION,
                0L,
                0L,
                0,
                new int[0],
                System.nanoTime() - startNanos
            );
        }
        if (stepOffsets == null || stepOffsets.length != observations.size()) {
            throw new IllegalArgumentException("stepOffsets length must match observations size");
        }

        List<Constraint> constraints = buildConstraints(observations, stepOffsets);
        if (constraints.size() < 2) {
            return new SeedSolveResult(
                SeedSolveResult.Status.NO_SOLUTION,
                0L,
                0L,
                0,
                new int[0],
                System.nanoTime() - startNanos
            );
        }

        int kDim = constraints.size();
        Constraint c0 = constraints.get(0);
        long m0Inv = LegacyLcg.modInverse2_48(c0.m);

        long[] mPrime = new long[kDim];
        long[] tPrime = new long[kDim];
        long[] errBounds = new long[kDim];
        long eMax = 1L;

        for (int i = 0; i < kDim; i++) {
            Constraint ci = constraints.get(i);
            long mi = (ci.m * m0Inv) & LegacyLcg.MASK;
            long bi = (ci.b - mi * c0.b) & LegacyLcg.MASK;
            long ti = (ci.target - bi) & LegacyLcg.MASK;
            mPrime[i] = mi;
            tPrime[i] = ti;
            errBounds[i] = Math.max(1L, ci.errBound);
            if (errBounds[i] > eMax) {
                eMax = errBounds[i];
            }
        }

        long[] weights = new long[kDim];
        double rSq = 0.0d;
        for (int i = 0; i < kDim; i++) {
            weights[i] = Math.max(1L, Math.round((double) eMax / (double) errBounds[i]));
            double ri = (double) weights[i] * (double) errBounds[i] * SCALE_DOWN;
            rSq += ri * ri;
        }
        rSq *= 1.0001d;

        BigInteger[][] basis = new BigInteger[kDim][kDim];
        for (int i = 0; i < kDim; i++) {
            Arrays.fill(basis[i], BigInteger.ZERO);
        }
        for (int j = 0; j < kDim; j++) {
            basis[0][j] = BigInteger.valueOf(weights[j]).multiply(BigInteger.valueOf(mPrime[j]));
        }
        for (int i = 1; i < kDim; i++) {
            basis[i][i] = BigInteger.valueOf(weights[i]).multiply(MOD);
        }

        double[][] bStar = new double[kDim][kDim];
        double[][] mu = new double[kDim][kDim];
        double[] dNormSq = new double[kDim];
        computeGso(basis, bStar, mu, dNormSq);

        int k = 1;
        int iter = 0;
        while (k < kDim && iter < MAX_LLL_ITERS) {
            iter++;
            for (int j = k - 1; j >= 0; j--) {
                if (Math.abs(mu[k][j]) > 0.5d) {
                    BigInteger q = BigInteger.valueOf(Math.round(mu[k][j]));
                    for (int col = 0; col < kDim; col++) {
                        basis[k][col] = basis[k][col].subtract(q.multiply(basis[j][col]));
                    }
                    computeGso(basis, bStar, mu, dNormSq);
                }
            }
            if (dNormSq[k] >= (0.99d - mu[k][k - 1] * mu[k][k - 1]) * dNormSq[k - 1]) {
                k++;
            } else {
                BigInteger[] tmp = basis[k];
                basis[k] = basis[k - 1];
                basis[k - 1] = tmp;
                computeGso(basis, bStar, mu, dNormSq);
                k = Math.max(k - 1, 1);
            }
        }

        double[] tVec = new double[kDim];
        for (int i = 0; i < kDim; i++) {
            tVec[i] = (double) weights[i] * (double) tPrime[i] * SCALE_DOWN;
        }
        double[] proj = new double[kDim];
        for (int i = 0; i < kDim; i++) {
            if (dNormSq[i] <= 1e-30d) {
                return new SeedSolveResult(
                    SeedSolveResult.Status.NO_SOLUTION,
                    0L,
                    0L,
                    0,
                    new int[0],
                    System.nanoTime() - startNanos
                );
            }
            double dot = 0.0d;
            for (int j = 0; j < kDim; j++) {
                dot += tVec[j] * bStar[i][j];
            }
            proj[i] = dot / dNormSq[i];
        }

        BigInteger[] col0 = new BigInteger[kDim];
        for (int r = 0; r < kDim; r++) {
            col0[r] = basis[r][0];
        }
        BigInteger w0Big = BigInteger.valueOf(weights[0]);

        EnumState enumState = new EnumState();
        long[] z = new long[kDim];
        enumerate(
            kDim - 1,
            0.0d,
            rSq,
            kDim,
            mu,
            dNormSq,
            proj,
            z,
            col0,
            w0Big,
            m0Inv,
            c0.b,
            observations,
            stepOffsets,
            enumState
        );

        long elapsed = System.nanoTime() - startNanos;
        int found = enumState.verifiedSeeds.size();
        if (found == 0) {
            return new SeedSolveResult(SeedSolveResult.Status.NO_SOLUTION, 0L, 0L, 0, new int[0], elapsed);
        }
        if (found == 1) {
            long s0 = enumState.verifiedSeeds.get(0);
            int lastOffset = stepOffsets[stepOffsets.length - 1];
            long afterLast = LegacyLcg.advance(s0, lastOffset + 4L);
            return new SeedSolveResult(
                SeedSolveResult.Status.UNIQUE,
                afterLast,
                s0,
                1,
                stepOffsets,
                elapsed
            );
        }
        return new SeedSolveResult(
            SeedSolveResult.Status.MULTIPLE,
            0L,
            0L,
            found,
            stepOffsets,
            elapsed
        );
    }

    private static final class Constraint {
        final long m;
        final long b;
        final long target;
        final long errBound;

        Constraint(long m, long b, long target, long errBound) {
            this.m = m;
            this.b = b;
            this.target = target;
            this.errBound = errBound;
        }
    }

    private static final class EnumState {
        final List<Long> verifiedSeeds = new ArrayList<Long>();
        final Set<Long> seenCandidates = new HashSet<Long>();
        int nodesVisited;
    }

    private static double clampD(double value, double min, double max) {
        if (value < min) {
            return min;
        }
        if (value > max) {
            return max;
        }
        return value;
    }

    private static List<Constraint> buildConstraints(List<DropObservation> observations, int[] stepOffsets) {
        List<Constraint> list = new ArrayList<Constraint>(observations.size() * 3);
        for (int j = 0; j < observations.size(); j++) {
            DropObservation obs = observations.get(j);
            int baseStep = stepOffsets[j];
            long[] q = obs.quantizedAxes();

            double vx;
            double vy;
            double vz;
            double epsX;
            double epsY;
            double epsZ;
            if (obs.encoding() == VelocityEncoding.SHORT_8000) {
                vx = ShortVelocityCodec.intervalMidpoint(q[0]);
                vy = ShortVelocityCodec.intervalMidpoint(q[1]);
                vz = ShortVelocityCodec.intervalMidpoint(q[2]);
                epsX = ShortVelocityCodec.intervalHalfWidth(q[0]) + 1e-11d;
                epsY = ShortVelocityCodec.intervalHalfWidth(q[1]) + 1e-11d;
                epsZ = ShortVelocityCodec.intervalHalfWidth(q[2]) + 1e-11d;
            } else {
                vx = LpVec3Codec.unpackAxis(q[0]);
                vy = LpVec3Codec.unpackAxis(q[1]);
                vz = LpVec3Codec.unpackAxis(q[2]);
                epsX = LP_EPS;
                epsY = LP_EPS;
                epsZ = LP_EPS;
            }

            TrigTableMode trigMode = obs.trigMode();
            float sinPitch = VanillaDropPhysics.mthSin((double) (obs.xRotDeg() * DEG_TO_RAD), trigMode);
            float cosPitch = VanillaDropPhysics.mthCos((double) (obs.xRotDeg() * DEG_TO_RAD), trigMode);
            float sinYaw = VanillaDropPhysics.mthSin((double) (obs.yRotDeg() * DEG_TO_RAD), trigMode);
            float cosYaw = VanillaDropPhysics.mthCos((double) (obs.yRotDeg() * DEG_TO_RAD), trigMode);

            double baseX = (double) (-sinYaw * cosPitch * 0.3f);
            double baseY = (double) (-sinPitch * 0.3f + 0.1f);
            double baseZ = (double) (cosYaw * cosPitch * 0.3f);

            double rx = vx - baseX;
            double ry = vy - baseY;
            double rz = vz - baseZ;

            double xMin = rx - epsX;
            double xMax = rx + epsX;
            double zMin = rz - epsZ;
            double zMax = rz + epsZ;

            double cx = clampD(0.0d, xMin, xMax);
            double cz = clampD(0.0d, zMin, zMax);
            double rMin = Math.hypot(cx, cz);
            double fx = Math.max(Math.abs(xMin), Math.abs(xMax));
            double fz = Math.max(Math.abs(zMin), Math.abs(zMax));
            double rMax = Math.hypot(fx, fz);

            double u2Min = Math.max(0.0d, rMin / RADIUS_SCALE - 1e-6d);
            double u2Max = Math.min(1.0d, rMax / RADIUS_SCALE + 1e-6d);
            if (u2Min > u2Max) {
                return Collections.emptyList();
            }
            double u2Mid = 0.5d * (u2Min + u2Max);
            double u2Half = 0.5d * (u2Max - u2Min);
            long[] p2 = LegacyLcg.jumpParams(baseStep + 2L);
            long t2 = Math.floorMod(Math.round(u2Mid * MOD_DOUBLE), 1L << 48);
            long e2 = (long) Math.ceil(u2Half * MOD_DOUBLE) + (1L << 24);
            list.add(new Constraint(p2[0], p2[1], t2, e2));

            if (rMin > 1e-5d) {
                double th0 = Math.atan2(rz, rx);
                double dMin = Double.POSITIVE_INFINITY;
                double dMax = Double.NEGATIVE_INFINITY;
                double[] xs = { xMin, xMax };
                double[] zs = { zMin, zMax };
                for (double x : xs) {
                    for (double z : zs) {
                        double d = wrapPi(Math.atan2(z, x) - th0);
                        if (d < dMin) {
                            dMin = d;
                        }
                        if (d > dMax) {
                            dMax = d;
                        }
                    }
                }
                double thMid = th0 + 0.5d * (dMin + dMax);
                if (thMid < 0.0d) {
                    thMid += 2.0d * Math.PI;
                }
                if (thMid >= 2.0d * Math.PI) {
                    thMid -= 2.0d * Math.PI;
                }
                double thHalf = 0.5d * (dMax - dMin) + 1e-6d;
                if (thHalf < 0.25d * Math.PI) {
                    double u1Mid = thMid / TWO_PI_F;
                    double u1Half = thHalf / TWO_PI_F;
                    long[] p1 = LegacyLcg.jumpParams(baseStep + 1L);
                    long t1 = Math.floorMod(Math.round(u1Mid * MOD_DOUBLE), 1L << 48);
                    long e1 = (long) Math.ceil(u1Half * MOD_DOUBLE) + (1L << 24);
                    list.add(new Constraint(p1[0], p1[1], t1, e1));
                }
            }

            double dObs = ry / 0.1d;
            double dHalf = epsY / 0.1d + 1e-6d;
            if (Math.abs(dObs) > 1.0d + dHalf) {
                return Collections.emptyList();
            }
            long[] p3 = LegacyLcg.jumpParams(baseStep + 3L);
            long[] p4 = LegacyLcg.jumpParams(baseStep + 4L);
            long m3 = (p3[0] - p4[0]) & LegacyLcg.MASK;
            long b3 = (p3[1] - p4[1]) & LegacyLcg.MASK;
            long t3 = Math.floorMod(Math.round(dObs * MOD_DOUBLE), 1L << 48);
            long e3 = (long) Math.ceil(dHalf * MOD_DOUBLE) + (1L << 24);
            list.add(new Constraint(m3, b3, t3, e3));
        }
        return list;
    }

    private static double wrapPi(double angle) {
        while (angle > Math.PI) {
            angle -= 2.0d * Math.PI;
        }
        while (angle <= -Math.PI) {
            angle += 2.0d * Math.PI;
        }
        return angle;
    }

    private static void computeGso(BigInteger[][] basis, double[][] bStar, double[][] mu, double[] dNormSq) {
        int kDim = basis.length;
        for (int i = 0; i < kDim; i++) {
            for (int col = 0; col < kDim; col++) {
                bStar[i][col] = basis[i][col].doubleValue() * SCALE_DOWN;
            }
            for (int j = 0; j < i; j++) {
                if (dNormSq[j] <= 1e-30d) {
                    mu[i][j] = 0.0d;
                    continue;
                }
                double dot = 0.0d;
                for (int col = 0; col < kDim; col++) {
                    dot += bStar[i][col] * bStar[j][col];
                }
                mu[i][j] = dot / dNormSq[j];
                for (int col = 0; col < kDim; col++) {
                    bStar[i][col] -= mu[i][j] * bStar[j][col];
                }
            }
            double normSq = 0.0d;
            for (int col = 0; col < kDim; col++) {
                normSq += bStar[i][col] * bStar[i][col];
            }
            dNormSq[i] = normSq;
        }
    }

    private static void enumerate(
        int level,
        double partialSq,
        double rSq,
        int kDim,
        double[][] mu,
        double[] dNormSq,
        double[] proj,
        long[] z,
        BigInteger[] col0,
        BigInteger w0Big,
        long m0Inv,
        long b0,
        List<DropObservation> observations,
        int[] stepOffsets,
        EnumState state
    ) {
        if (state.nodesVisited >= MAX_ENUM_NODES || state.verifiedSeeds.size() >= MAX_CANDIDATES) {
            return;
        }
        state.nodesVisited++;

        double center = proj[level];
        for (int j = level + 1; j < kDim; j++) {
            center -= mu[j][level] * (double) z[j];
        }
        double rem = rSq - partialSq;
        if (rem < 0.0d) {
            return;
        }
        double span = Math.sqrt(rem / dNormSq[level]);
        if (!Double.isFinite(span) || !Double.isFinite(center)) {
            return;
        }
        long lo = (long) Math.ceil(center - span - 1e-9d);
        long hi = (long) Math.floor(center + span + 1e-9d);

        long mid = Math.round(center);
        for (long delta = 0L; ; delta++) {
            if (state.nodesVisited >= MAX_ENUM_NODES || state.verifiedSeeds.size() >= MAX_CANDIDATES) {
                return;
            }
            boolean any = false;
            int count = (delta == 0L) ? 1 : 2;
            for (int idx = 0; idx < count; idx++) {
                long zi = (idx == 0) ? (mid + delta) : (mid - delta);
                if (zi < lo || zi > hi) {
                    continue;
                }
                any = true;
                double diff = (double) zi - center;
                double nextSq = partialSq + dNormSq[level] * diff * diff;
                if (nextSq > rSq) {
                    continue;
                }
                z[level] = zi;
                if (level == 0) {
                    BigInteger v0 = BigInteger.ZERO;
                    for (int r = 0; r < kDim; r++) {
                        if (z[r] != 0L) {
                            v0 = v0.add(col0[r].multiply(BigInteger.valueOf(z[r])));
                        }
                    }
                    long sPrime = v0.divide(w0Big).mod(MOD).longValue();
                    long s0 = (((sPrime - b0) & LegacyLcg.MASK) * m0Inv) & LegacyLcg.MASK;
                    if (state.seenCandidates.add(s0) && verifyExact(s0, observations, stepOffsets)) {
                        state.verifiedSeeds.add(s0);
                    }
                } else {
                    enumerate(
                        level - 1,
                        nextSq,
                        rSq,
                        kDim,
                        mu,
                        dNormSq,
                        proj,
                        z,
                        col0,
                        w0Big,
                        m0Inv,
                        b0,
                        observations,
                        stepOffsets,
                        state
                    );
                }
            }
            if (!any) {
                break;
            }
        }
    }

    private static boolean verifyExact(long s0, List<DropObservation> observations, int[] stepOffsets) {
        for (int j = 0; j < observations.size(); j++) {
            DropObservation obs = observations.get(j);
            long sj = LegacyLcg.advance(s0, stepOffsets[j]);
            long[] pred = VanillaDropPhysics.simulateDropQuantized(
                sj, obs.xRotDeg(), obs.yRotDeg(), obs.encoding(), obs.trigMode()
            );
            long[] expected = obs.quantizedAxes();
            if (pred[0] != expected[0] || pred[1] != expected[1] || pred[2] != expected[2]) {
                return false;
            }
        }
        return true;
    }

    private static List<int[]> generateFallbackOffsets(int count) {
        List<int[]> candidates = new ArrayList<int[]>();
        if (count == 2) {
            for (int g = 1; g <= 4; g++) {
                candidates.add(new int[] { 0, 4 + g });
            }
            return candidates;
        }
        if (count == 3) {
            int[] allowedGaps = { 0, 1, 2, 3, 4 };
            for (int g1 : allowedGaps) {
                for (int g2 : allowedGaps) {
                    if (g1 == 0 && g2 == 0) {
                        continue;
                    }
                    candidates.add(new int[] { 0, 4 + g1, 8 + g1 + g2 });
                }
            }
            Collections.sort(candidates, new Comparator<int[]>() {
                @Override
                public int compare(int[] a, int[] b) {
                    return Integer.compare(a[2] - 8, b[2] - 8);
                }
            });
            return candidates;
        }

        int gaps = count - 1;
        for (int g = 1; g <= 4; g++) {
            for (int pos = 0; pos < gaps; pos++) {
                int[] offsets = new int[count];
                int cur = 0;
                for (int i = 1; i < count; i++) {
                    cur += 4 + ((i - 1 == pos) ? g : 0);
                    offsets[i] = cur;
                }
                candidates.add(offsets);
            }
        }
        for (int p1 = 0; p1 < gaps; p1++) {
            for (int p2 = p1 + 1; p2 < gaps; p2++) {
                for (int g1 = 1; g1 <= 2; g1++) {
                    for (int g2 = 1; g2 <= 2; g2++) {
                        int[] offsets = new int[count];
                        int cur = 0;
                        for (int i = 1; i < count; i++) {
                            int extra = (i - 1 == p1) ? g1 : ((i - 1 == p2) ? g2 : 0);
                            cur += 4 + extra;
                            offsets[i] = cur;
                        }
                        candidates.add(offsets);
                    }
                }
            }
        }
        final int baseSpan = 4 * (count - 1);
        Collections.sort(candidates, new Comparator<int[]>() {
            @Override
            public int compare(int[] a, int[] b) {
                return Integer.compare(a[a.length - 1] - baseSpan, b[b.length - 1] - baseSpan);
            }
        });
        return candidates;
    }
}
