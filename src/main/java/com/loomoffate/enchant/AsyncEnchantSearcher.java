package com.loomoffate.enchant;

import com.loomoffate.rng.LegacyLcg;

import java.util.ArrayList;
import java.util.List;
import java.util.Objects;
import java.util.Optional;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.RejectedExecutionException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;

/**
 * Multi-threaded background searcher for future enchanting table results.
 *
 * <p>Evaluates:
 * <ul>
 *   <li>{@link SearchPlan.PlanKind#CURRENT_TABLE}: score 0, checked first with immediate return</li>
 *   <li>{@link SearchPlan.PlanKind#DROP_THEN_REFRESH}: LCG offset {@code 4*d + 1}, score {@code d}</li>
 *   <li>{@link SearchPlan.PlanKind#PAD_AND_DROP} (when {@link SearchMode#DROP_AND_PAD_COMBO}):
 *       LCG offset {@code 4*d + 2}, score {@code d + padPenaltyDrops}</li>
 * </ul>
 *
 * <p>Tie-breaking is strictly deterministic regardless of thread scheduling:
 * lowest score &rarr; fewer pre-pad enchants (0 beats 1) &rarr; smaller {@code d} &rarr; smaller slot index (0 &lt; 1 &lt; 2).
 */
public final class AsyncEnchantSearcher {
    private static final int CHUNK_SIZE = 256;

    private final int workerThreads;
    private final ExecutorService executor;
    private final AtomicBoolean shutDown = new AtomicBoolean(false);
    private final Object sessionLock = new Object();
    private volatile SearchSession activeSession;

    public AsyncEnchantSearcher() {
        this(Math.clamp(Runtime.getRuntime().availableProcessors() - 1, 1, 4));
    }

    AsyncEnchantSearcher(int workerThreads) {
        this.workerThreads = Math.max(1, workerThreads);
        AtomicInteger threadId = new AtomicInteger(1);
        this.executor = Executors.newFixedThreadPool(this.workerThreads, runnable -> {
            Thread thread = new Thread(runnable, "LoomOfFate-Search-" + threadId.getAndIncrement());
            thread.setDaemon(true);
            return thread;
        });
    }

    /**
     * Starts an asynchronous search, cancelling any previously running search first.
     */
    public CompletableFuture<Optional<SearchPlan>> startSearch(
        SearchRequest request,
        Consumer<SearchProgress> progressCallback
    ) {
        Objects.requireNonNull(request, "request");

        if (shutDown.get()) {
            return CompletableFuture.completedFuture(Optional.empty());
        }

        int totalSteps = request.maxDrops() + 1;
        SearchSession session = new SearchSession(totalSteps, progressCallback);
        synchronized (sessionLock) {
            if (shutDown.get()) {
                return CompletableFuture.completedFuture(Optional.empty());
            }
            SearchSession previous = this.activeSession;
            if (previous != null) {
                previous.cancel();
            }
            this.activeSession = session;
        }

        long startNanos = System.nanoTime();
        EnchantableItemSnapshot item = request.targetItem();
        EnchantmentRegistrySnapshot registry = request.registry();
        SearchFilter filter = request.filter();
        int clampedBookshelves = VanillaEnchantSimulator.clampBookshelves(request.bookshelfCount());
        List<EnchantmentDef> legalDefs = VanillaEnchantSimulator.filterLegalDefinitions(item, registry);

        if (!item.isEnchantable() || filter.allowedSlotMask() == 0 || legalDefs.isEmpty()) {
            session.finish(false);
            return CompletableFuture.completedFuture(Optional.empty());
        }

        // 1. Always evaluate CURRENT_TABLE first (cost 0, no drops, no refresh enchant).
        if (request.currentXpSeed() != null) {
            int currentSeed = request.currentXpSeed();
            EnchantmentSlotResult currentHit = VanillaEnchantSimulator.findFirstMatchingSlot(
                currentSeed,
                clampedBookshelves,
                item,
                legalDefs,
                filter,
                new LegacyLcg(0L),
                new int[3],
                new ArrayList<>(legalDefs.size()),
                new ArrayList<>(8)
            );
            if (currentHit != null) {
                long elapsedMillis = (System.nanoTime() - startNanos) / 1_000_000L;
                SearchPlan plan = new SearchPlan(
                    SearchPlan.PlanKind.CURRENT_TABLE,
                    0,
                    0,
                    false,
                    currentHit.slot(),
                    currentSeed,
                    currentHit,
                    elapsedMillis
                );
                session.evaluatedSteps.set(1);
                session.finish(false);
                return CompletableFuture.completedFuture(Optional.of(plan));
            }
        }

        // 2. Partition [0..maxDrops] into chunks of 256 claimed in ascending cost order.
        int maxDrops = request.maxDrops();
        int totalChunks = (maxDrops / CHUNK_SIZE) + 1;
        int launchedWorkers = Math.min(workerThreads, totalChunks);
        boolean evaluatePadCombo = request.mode() == SearchMode.DROP_AND_PAD_COMBO;
        int padPenaltyDrops = request.padPenaltyDrops();
        long startState = request.startInternalState();
        long[] jump4 = LegacyLcg.jumpParams(4L);
        long jump4A = jump4[0];
        long jump4C = jump4[1];

        session.notifyProgress(0);

        CompletableFuture<Optional<SearchPlan>> resultFuture = new CompletableFuture<>();
        AtomicInteger remainingWorkers = new AtomicInteger(launchedWorkers);
        AtomicReference<Throwable> firstError = new AtomicReference<>(null);

        Runnable workerTask = () -> {
            LegacyLcg scratchRng = new LegacyLcg(0L);
            int[] scratchCosts = new int[3];
            List<SimulatedEnchantment> scratchAvailable = new ArrayList<>(legalDefs.size());
            List<SimulatedEnchantment> scratchResult = new ArrayList<>(8);

            try {
                while (!session.cancelled.get()) {
                    int chunkIdx = session.nextChunkIndex.getAndIncrement();
                    long chunkStartLong = (long) chunkIdx * CHUNK_SIZE;
                    if (chunkStartLong > maxDrops) {
                        break;
                    }
                    int chunkStart = (int) chunkStartLong;
                    // Since every drop d >= chunkStart has DROP score >= chunkStart and
                    // PAD score = d + padPenaltyDrops >= chunkStart, chunkStart > bestScore
                    // guarantees nothing in this or any later chunk can beat bestCandidate.
                    if (chunkStart > session.bestScore.get()) {
                        break;
                    }
                    int chunkEnd = (int) Math.min(chunkStartLong + CHUNK_SIZE - 1L, maxDrops);
                    evaluateChunk(
                        session,
                        startState,
                        jump4A,
                        jump4C,
                        chunkStart,
                        chunkEnd,
                        clampedBookshelves,
                        item,
                        legalDefs,
                        filter,
                        evaluatePadCombo,
                        padPenaltyDrops,
                        scratchRng,
                        scratchCosts,
                        scratchAvailable,
                        scratchResult
                    );
                }
            } catch (Throwable t) {
                firstError.compareAndSet(null, t);
                session.cancel();
            } finally {
                if (remainingWorkers.decrementAndGet() == 0) {
                    finalizeSession(session, resultFuture, firstError.get(), startNanos);
                }
            }
        };

        for (int i = 0; i < launchedWorkers; i++) {
            try {
                executor.execute(workerTask);
            } catch (RejectedExecutionException rejected) {
                session.cancel();
                if (remainingWorkers.decrementAndGet() == 0) {
                    finalizeSession(session, resultFuture, firstError.get(), startNanos);
                }
            }
        }

        return resultFuture;
    }

    private static void evaluateChunk(
        SearchSession session,
        long startState,
        long jump4A,
        long jump4C,
        int chunkStart,
        int chunkEnd,
        int clampedBookshelves,
        EnchantableItemSnapshot item,
        List<EnchantmentDef> legalDefs,
        SearchFilter filter,
        boolean evaluatePadCombo,
        int padPenaltyDrops,
        LegacyLcg scratchRng,
        int[] scratchCosts,
        List<SimulatedEnchantment> scratchAvailable,
        List<SimulatedEnchantment> scratchResult
    ) {
        long stateDrop = LegacyLcg.advance(startState, 4L * chunkStart + 1L);
        int localEvaluated = 0;

        for (int d = chunkStart; d <= chunkEnd; d++) {
            if (session.cancelled.get()) {
                break;
            }
            // Note: use strictly '>' so a DROP_THEN_REFRESH(d) with prePad=0 can still
            // beat an equal-score PAD_AND_DROP with prePad=1 found by another worker.
            if (d > session.bestScore.get()) {
                break;
            }

            localEvaluated++;

            // Phase 4d + 1: DROP_THEN_REFRESH (score = d, prePad = 0)
            int xpSeedDrop = (int) (stateDrop >>> 16);
            EnchantmentSlotResult dropHit = VanillaEnchantSimulator.findFirstMatchingSlot(
                xpSeedDrop,
                clampedBookshelves,
                item,
                legalDefs,
                filter,
                scratchRng,
                scratchCosts,
                scratchAvailable,
                scratchResult
            );
            if (dropHit != null) {
                session.recordCandidate(new CandidateHit(
                    SearchPlan.PlanKind.DROP_THEN_REFRESH,
                    0,
                    d,
                    d,
                    dropHit.slot(),
                    xpSeedDrop,
                    dropHit
                ));
                // DROP_THEN_REFRESH(d) strictly beats PAD_AND_DROP(d) (prePad 0 < 1)
                // and every d' > d in this chunk (score d < d').
                break;
            }

            // Phase 4d + 2: PAD_AND_DROP (score = d + padPenaltyDrops, prePad = 1)
            // Strict '<' is exact: no PAD_AND_DROP can tie-break ahead of any already-found
            // candidate at the same score (either prePad=0 wins, or same d cannot occur twice).
            if (evaluatePadCombo) {
                long padScore = (long) d + (long) padPenaltyDrops;
                if (padScore < session.bestScore.get()) {
                    long statePad = LegacyLcg.stepForward(stateDrop);
                    int xpSeedPad = (int) (statePad >>> 16);
                    EnchantmentSlotResult padHit = VanillaEnchantSimulator.findFirstMatchingSlot(
                        xpSeedPad,
                        clampedBookshelves,
                        item,
                        legalDefs,
                        filter,
                        scratchRng,
                        scratchCosts,
                        scratchAvailable,
                        scratchResult
                    );
                    if (padHit != null) {
                        session.recordCandidate(new CandidateHit(
                            SearchPlan.PlanKind.PAD_AND_DROP,
                            1,
                            d,
                            padScore,
                            padHit.slot(),
                            xpSeedPad,
                            padHit
                        ));
                    }
                }
            }

            stateDrop = (jump4A * stateDrop + jump4C) & LegacyLcg.MASK;
        }

        if (localEvaluated > 0) {
            int evaluated = session.evaluatedSteps.addAndGet(localEvaluated);
            session.notifyProgress(evaluated);
        }
    }

    private static void finalizeSession(
        SearchSession session,
        CompletableFuture<Optional<SearchPlan>> resultFuture,
        Throwable error,
        long startNanos
    ) {
        boolean wasCancelled = session.cancelled.get();
        session.finish(wasCancelled);
        if (error != null) {
            resultFuture.completeExceptionally(error);
            return;
        }
        if (wasCancelled) {
            resultFuture.complete(Optional.empty());
            return;
        }
        CandidateHit best = session.bestCandidate.get();
        if (best == null) {
            resultFuture.complete(Optional.empty());
        } else {
            long elapsedMillis = (System.nanoTime() - startNanos) / 1_000_000L;
            resultFuture.complete(Optional.of(best.toSearchPlan(elapsedMillis)));
        }
    }

    /**
     * Requests immediate cancellation of the currently active search, if any.
     */
    public void cancelCurrent() {
        SearchSession session = this.activeSession;
        if (session != null) {
            session.cancel();
        }
    }

    /**
     * Returns a snapshot of the current (or most recent) search progress.
     */
    public SearchProgress getProgress() {
        SearchSession session = this.activeSession;
        return session == null ? SearchProgress.IDLE : session.snapshot();
    }

    /**
     * Cancels active work and shuts down the background daemon thread pool.
     */
    public void shutdown() {
        if (shutDown.compareAndSet(false, true)) {
            cancelCurrent();
            executor.shutdownNow();
        }
    }

    private record CandidateHit(
        SearchPlan.PlanKind kind,
        int prePadEnchants,
        int dropsRequired,
        long score,
        int targetSlot,
        int targetXpSeed,
        EnchantmentSlotResult matchedResult
    ) {
        boolean isBetterThan(CandidateHit other) {
            if (this.score != other.score) {
                return this.score < other.score;
            }
            if (this.prePadEnchants != other.prePadEnchants) {
                return this.prePadEnchants < other.prePadEnchants;
            }
            if (this.dropsRequired != other.dropsRequired) {
                return this.dropsRequired < other.dropsRequired;
            }
            return this.targetSlot < other.targetSlot;
        }

        SearchPlan toSearchPlan(long elapsedMillis) {
            return new SearchPlan(
                kind,
                prePadEnchants,
                dropsRequired,
                true,
                targetSlot,
                targetXpSeed,
                matchedResult,
                elapsedMillis
            );
        }
    }

    private static final class SearchSession {
        final int totalSteps;
        final Consumer<SearchProgress> progressCallback;
        final AtomicBoolean cancelled = new AtomicBoolean(false);
        final AtomicBoolean running = new AtomicBoolean(true);
        final AtomicInteger nextChunkIndex = new AtomicInteger(0);
        final AtomicInteger evaluatedSteps = new AtomicInteger(0);
        final AtomicInteger bestScore = new AtomicInteger(Integer.MAX_VALUE);
        final AtomicReference<CandidateHit> bestCandidate = new AtomicReference<>(null);
        private final Object callbackLock = new Object();

        SearchSession(int totalSteps, Consumer<SearchProgress> progressCallback) {
            this.totalSteps = totalSteps;
            this.progressCallback = progressCallback;
        }

        void cancel() {
            cancelled.set(true);
        }

        void recordCandidate(CandidateHit hit) {
            while (true) {
                CandidateHit current = bestCandidate.get();
                if (current != null && !hit.isBetterThan(current)) {
                    return;
                }
                if (bestCandidate.compareAndSet(current, hit)) {
                    int clampedScore = (int) Math.min(hit.score, Integer.MAX_VALUE);
                    bestScore.accumulateAndGet(clampedScore, Math::min);
                    return;
                }
            }
        }

        SearchProgress snapshot() {
            return new SearchProgress(
                Math.min(evaluatedSteps.get(), totalSteps),
                totalSteps,
                running.get(),
                cancelled.get()
            );
        }

        void notifyProgress(int evaluated) {
            if (progressCallback == null) {
                return;
            }
            SearchProgress progress = new SearchProgress(
                Math.min(evaluated, totalSteps),
                totalSteps,
                running.get(),
                cancelled.get()
            );
            synchronized (callbackLock) {
                progressCallback.accept(progress);
            }
        }

        void finish(boolean wasCancelled) {
            running.set(false);
            if (progressCallback != null) {
                SearchProgress finalProgress = new SearchProgress(
                    Math.min(evaluatedSteps.get(), totalSteps),
                    totalSteps,
                    false,
                    wasCancelled
                );
                synchronized (callbackLock) {
                    progressCallback.accept(finalProgress);
                }
            }
        }
    }
}
