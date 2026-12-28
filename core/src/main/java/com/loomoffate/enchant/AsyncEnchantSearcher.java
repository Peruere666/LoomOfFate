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
import java.util.concurrent.ThreadFactory;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicReference;
import java.util.function.Consumer;
import java.util.function.IntBinaryOperator;

/**
 * Multi-threaded background searcher for future enchanting table results (Java 8 compatible).
 */
public final class AsyncEnchantSearcher {
    private static final int CHUNK_SIZE = 256;

    private final int workerThreads;
    private final ExecutorService executor;
    private final AtomicBoolean shutDown = new AtomicBoolean(false);
    private final Object sessionLock = new Object();
    private volatile SearchSession activeSession;

    public AsyncEnchantSearcher() {
        this(clampThreads(Runtime.getRuntime().availableProcessors() - 1));
    }

    AsyncEnchantSearcher(int workerThreads) {
        this.workerThreads = Math.max(1, workerThreads);
        final AtomicInteger threadId = new AtomicInteger(1);
        this.executor = Executors.newFixedThreadPool(this.workerThreads, new ThreadFactory() {
            @Override
            public Thread newThread(Runnable runnable) {
                Thread thread = new Thread(runnable, "LoomOfFate-Search-" + threadId.getAndIncrement());
                thread.setDaemon(true);
                return thread;
            }
        });
    }

    private static int clampThreads(int value) {
        if (value < 1) {
            return 1;
        }
        if (value > 4) {
            return 4;
        }
        return value;
    }

    public CompletableFuture<Optional<SearchPlan>> startSearch(
        SearchRequest request,
        Consumer<SearchProgress> progressCallback
    ) {
        Objects.requireNonNull(request, "request");

        if (shutDown.get()) {
            return CompletableFuture.completedFuture(Optional.<SearchPlan>empty());
        }

        int totalSteps = request.maxDrops() + 1;
        final SearchSession session = new SearchSession(totalSteps, progressCallback);
        synchronized (sessionLock) {
            if (shutDown.get()) {
                return CompletableFuture.completedFuture(Optional.<SearchPlan>empty());
            }
            SearchSession previous = this.activeSession;
            if (previous != null) {
                previous.cancel();
            }
            this.activeSession = session;
        }

        final long startNanos = System.nanoTime();
        final EnchantableItemSnapshot item = request.targetItem();
        EnchantmentRegistrySnapshot registry = request.registry();
        final SearchFilter filter = request.filter();
        final int clampedBookshelves = VanillaEnchantSimulator.clampBookshelves(request.bookshelfCount());
        final List<EnchantmentDef> legalDefs = VanillaEnchantSimulator.filterLegalDefinitions(item, registry);

        if (!item.isEnchantable() || filter.allowedSlotMask() == 0 || legalDefs.isEmpty()) {
            session.finish(false);
            return CompletableFuture.completedFuture(Optional.<SearchPlan>empty());
        }

        if (request.currentXpSeed() != null) {
            int currentSeed = request.currentXpSeed().intValue();
            EnchantmentSlotResult currentHit = VanillaEnchantSimulator.findFirstMatchingSlot(
                currentSeed,
                clampedBookshelves,
                item,
                legalDefs,
                filter,
                new LegacyLcg(0L),
                new int[3],
                new ArrayList<SimulatedEnchantment>(legalDefs.size()),
                new ArrayList<SimulatedEnchantment>(8)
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

        final int maxDrops = request.maxDrops();
        int totalChunks = (maxDrops / CHUNK_SIZE) + 1;
        int launchedWorkers = Math.min(workerThreads, totalChunks);
        final boolean evaluatePadCombo = request.mode() == SearchMode.DROP_AND_PAD_COMBO;
        final int padPenaltyDrops = request.padPenaltyDrops();
        final long startState = request.startInternalState();
        long[] jump4 = LegacyLcg.jumpParams(4L);
        final long jump4A = jump4[0];
        final long jump4C = jump4[1];

        session.notifyProgress(0);

        final CompletableFuture<Optional<SearchPlan>> resultFuture = new CompletableFuture<Optional<SearchPlan>>();
        final AtomicInteger remainingWorkers = new AtomicInteger(launchedWorkers);
        final AtomicReference<Throwable> firstError = new AtomicReference<Throwable>(null);

        Runnable workerTask = new Runnable() {
            @Override
            public void run() {
                LegacyLcg scratchRng = new LegacyLcg(0L);
                int[] scratchCosts = new int[3];
                List<SimulatedEnchantment> scratchAvailable = new ArrayList<SimulatedEnchantment>(legalDefs.size());
                List<SimulatedEnchantment> scratchResult = new ArrayList<SimulatedEnchantment>(8);

                try {
                    while (!session.cancelled.get()) {
                        int chunkIdx = session.nextChunkIndex.getAndIncrement();
                        long chunkStartLong = (long) chunkIdx * CHUNK_SIZE;
                        if (chunkStartLong > maxDrops) {
                            break;
                        }
                        int chunkStart = (int) chunkStartLong;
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
            if (d > session.bestScore.get()) {
                break;
            }

            localEvaluated++;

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
                break;
            }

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
            resultFuture.complete(Optional.<SearchPlan>empty());
            return;
        }
        CandidateHit best = session.bestCandidate.get();
        if (best == null) {
            resultFuture.complete(Optional.<SearchPlan>empty());
        } else {
            long elapsedMillis = (System.nanoTime() - startNanos) / 1_000_000L;
            resultFuture.complete(Optional.of(best.toSearchPlan(elapsedMillis)));
        }
    }

    public void cancelCurrent() {
        SearchSession session = this.activeSession;
        if (session != null) {
            session.cancel();
        }
    }

    public SearchProgress getProgress() {
        SearchSession session = this.activeSession;
        return session == null ? SearchProgress.IDLE : session.snapshot();
    }

    public void shutdown() {
        if (shutDown.compareAndSet(false, true)) {
            cancelCurrent();
            executor.shutdownNow();
        }
    }

    private static final class CandidateHit {
        final SearchPlan.PlanKind kind;
        final int prePadEnchants;
        final int dropsRequired;
        final long score;
        final int targetSlot;
        final int targetXpSeed;
        final EnchantmentSlotResult matchedResult;

        CandidateHit(
            SearchPlan.PlanKind kind,
            int prePadEnchants,
            int dropsRequired,
            long score,
            int targetSlot,
            int targetXpSeed,
            EnchantmentSlotResult matchedResult
        ) {
            this.kind = kind;
            this.prePadEnchants = prePadEnchants;
            this.dropsRequired = dropsRequired;
            this.score = score;
            this.targetSlot = targetSlot;
            this.targetXpSeed = targetXpSeed;
            this.matchedResult = matchedResult;
        }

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
        private static final IntBinaryOperator MIN_OP = new IntBinaryOperator() {
            @Override
            public int applyAsInt(int left, int right) {
                return Math.min(left, right);
            }
        };

        final int totalSteps;
        final Consumer<SearchProgress> progressCallback;
        final AtomicBoolean cancelled = new AtomicBoolean(false);
        final AtomicBoolean running = new AtomicBoolean(true);
        final AtomicInteger nextChunkIndex = new AtomicInteger(0);
        final AtomicInteger evaluatedSteps = new AtomicInteger(0);
        final AtomicInteger bestScore = new AtomicInteger(Integer.MAX_VALUE);
        final AtomicReference<CandidateHit> bestCandidate = new AtomicReference<CandidateHit>(null);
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
                    bestScore.accumulateAndGet(clampedScore, MIN_OP);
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
