package fr.cytech.philo.philosopher.token;

import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.function.IntFunction;

/**
 * Banc d'essai : N philosophes (vrais TokenState) qui tournent dans des threads séparés,
 * reliés par un faux réseau en mémoire qui retarde, réordonne et duplique les messages.
 * Même logique d'envoi que TokenNode : on décide sous verrou (TokenState), on envoie après,
 * et completeTransfer n'est appelé qu'après la livraison (ack, éventuellement tardif).
 */
class TokenProtocolSimulation {

    final int n;
    final TokenState[] states;
    final Set<Integer>[] needed;

    private final ScheduledExecutorService net = Executors.newScheduledThreadPool(8);
    private final int maxDelayMs;
    private final double dupProb;

    // instruments de mesure
    final AtomicInteger[] holders;                 // nb de philosophes qui MANGENT avec chaque fourchette
    final AtomicInteger violations = new AtomicInteger();
    final AtomicInteger[] meals;
    final AtomicLong maxWaitMs = new AtomicLong();
    final AtomicInteger maxEaters = new AtomicInteger();
    private final AtomicInteger eatersNow = new AtomicInteger();
    volatile boolean timedOut = false;

    @SuppressWarnings("unchecked")
    TokenProtocolSimulation(int n, IntFunction<Set<Integer>> rule, int maxDelayMs, double dupProb) {
        this.n = n;
        this.maxDelayMs = maxDelayMs;
        this.dupProb = dupProb;
        this.states = new TokenState[n];
        this.needed = new Set[n];
        this.holders = new AtomicInteger[n];
        this.meals = new AtomicInteger[n];
        for (int i = 0; i < n; i++) {
            needed[i] = rule.apply(i);
            states[i] = new TokenState("philo-" + i, needed[i], Set.of(i));
            holders[i] = new AtomicInteger();
            meals[i] = new AtomicInteger();
        }
    }

    // ---------- faux réseau ----------

    private void send(Runnable r) {
        try {
            net.schedule(r, ThreadLocalRandom.current().nextInt(maxDelayMs + 1), TimeUnit.MILLISECONDS);
        } catch (RejectedExecutionException ignored) { /* simulation terminée */ }
    }

    private boolean duplicate() { return ThreadLocalRandom.current().nextDouble() < dupProb; }

    private static int idx(String id) { return Integer.parseInt(id.substring("philo-".length())); }

    private void dispatch(int from, List<Transfer> transfers) {
        for (Transfer t : transfers) {
            int to = idx(t.toId());
            send(() -> {
                dispatch(to, states[to].onGrant(t.forkId(), t.epoch(), states[from].clock()));
                send(() -> states[from].completeTransfer(t));          // ack : peut arriver en retard
            });
            if (duplicate()) {
                send(() -> dispatch(to, states[to].onGrant(t.forkId(), t.epoch(), 0)));   // doublon réseau
            }
        }
    }

    private void broadcastRequest(int me, ForkRequest r) {
        for (int j = 0; j < n; j++) {
            if (j == me) continue;
            int to = j;
            send(() -> dispatch(to, states[to].onRequest(r, states[me].clock())));
            if (duplicate()) send(() -> dispatch(to, states[to].onRequest(r, 0)));      // retransmission
        }
    }

    private void broadcastDone(int me, long servedTs) {
        for (int j = 0; j < n; j++) {
            if (j == me) continue;
            int to = j;
            send(() -> dispatch(to, states[to].onDone("philo-" + me, servedTs, states[me].clock())));
            if (duplicate()) send(() -> dispatch(to, states[to].onDone("philo-" + me, servedTs, 0)));
        }
    }

    // ---------- un philosophe ----------

    private void philosopher(int me, int rounds, CountDownLatch start, long deadlineNanos) throws Exception {
        TokenState s = states[me];
        ThreadLocalRandom rnd = ThreadLocalRandom.current();
        start.await();                                          // tous affamés au même instant
        for (int r = 0; r < rounds && !timedOut; r++) {
            long t0 = System.nanoTime();
            ForkRequest req = s.becomeHungry();
            broadcastRequest(me, req);
            dispatch(me, s.collectGrants());
            while (s.state() != PhilosopherState.EATING) {
                if (System.nanoTime() > deadlineNanos) { timedOut = true; return; }
                Thread.sleep(1);
            }
            maxWaitMs.accumulateAndGet(TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - t0), Math::max);

            for (int f : needed[me]) if (holders[f].incrementAndGet() > 1) violations.incrementAndGet();
            maxEaters.accumulateAndGet(eatersNow.incrementAndGet(), Math::max);
            Thread.sleep(rnd.nextInt(1, 4));                    // repas
            eatersNow.decrementAndGet();
            for (int f : needed[me]) holders[f].decrementAndGet();
            meals[me].incrementAndGet();

            long served = s.finishEating();
            broadcastDone(me, served);
            dispatch(me, s.collectGrants());
        }
    }

    /** Lance les n philosophes ; retourne true si tous ont fini avant le délai (sinon : blocage). */
    boolean run(int rounds, long timeoutSeconds) throws Exception {
        ExecutorService philos = Executors.newFixedThreadPool(n);
        CountDownLatch start = new CountDownLatch(1);
        long deadline = System.nanoTime() + TimeUnit.SECONDS.toNanos(timeoutSeconds);
        List<Future<?>> fs = new ArrayList<>();
        for (int i = 0; i < n; i++) {
            int me = i;
            fs.add(philos.submit(() -> { philosopher(me, rounds, start, deadline); return null; }));
        }
        start.countDown();
        for (Future<?> f : fs) f.get(timeoutSeconds + 5, TimeUnit.SECONDS);
        philos.shutdownNow();
        net.shutdownNow();
        return !timedOut;
    }

    int totalMeals() {
        int t = 0;
        for (AtomicInteger m : meals) t += m.get();
        return t;
    }
}