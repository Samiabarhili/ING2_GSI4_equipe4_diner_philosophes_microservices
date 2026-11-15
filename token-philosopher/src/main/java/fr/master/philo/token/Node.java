package fr.master.philo.token;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import java.util.*;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.locks.ReentrantLock;

/**
 * Philosophe du protocole a jetons (TP2 pair-a-pair). Aucun superviseur.
 * Philosophe i gere la fourchette i et detient initialement son jeton (epoch 0). Il a besoin des fourchettes i et (i+1)%n.
 * Priorite d'une demande = (timestamp Lamport, id), ordre total ; plus petit = plus prioritaire.
 * Regle de cession : le detenteur d'un jeton le cede a la demande la plus prioritaire qui en a besoin, sauf s'il MANGE avec,
 * ou s'il est lui-meme affame, a besoin de ce jeton et a une priorite meilleure.
 * Jeton = (fork, epoch) ; epoch strictement croissant a chaque transfert => reception idempotente (doublons ignores).
 */
public class Node {
    private static final Logger log = LoggerFactory.getLogger(Node.class);

    public enum State { THINKING, HUNGRY, EATING }
    public interface Listener { void onEatStart(int id, int forkA, int forkB); void onEatEnd(int id, int forkA, int forkB); }

    private final int id, n;
    private final Transport tx;
    private final ScheduledExecutorService sched;
    private final long eatMs, thinkMinMs, thinkMaxMs;
    private final int maxMeals;                         // 0 = infini
    private final Listener listener;

    private final ReentrantLock lock = new ReentrantLock();
    private final LamportClock clock = new LamportClock();
    private final boolean[] holds;
    private final long[] epoch;                         // plus grand epoch connu par fourchette
    private final Map<Integer, Long> pending = new HashMap<>();   // demandes memorisees : demandeur -> timestamp
    private final Random rnd = new Random();
    private State state = State.THINKING;
    private long myTs = -1;
    private volatile boolean running;
    private final AtomicInteger meals = new AtomicInteger();

    public Node(int id, int n, Transport tx, ScheduledExecutorService sched,
                long eatMs, long thinkMinMs, long thinkMaxMs, int maxMeals, Listener listener) {
        this.id = id; this.n = n; this.tx = tx; this.sched = sched; this.eatMs = eatMs;
        this.thinkMinMs = thinkMinMs; this.thinkMaxMs = thinkMaxMs; this.maxMeals = maxMeals; this.listener = listener;
        holds = new boolean[n]; epoch = new long[n];
        holds[id] = true;                               // jeton initial de la fourchette i chez Pi
    }

    public int forkA() { return id; }
    public int forkB() { return (id + 1) % n; }
    private static boolean needs(int philo, int fork, int n) { return fork == philo || fork == (philo + 1) % n; }
    /** true si (ts1,id1) est strictement plus prioritaire que (ts2,id2). */
    static boolean higher(long ts1, int id1, long ts2, int id2) { return ts1 < ts2 || (ts1 == ts2 && id1 < id2); }

    // ---------------------------------------------------------------- cycle de vie
    public void start() { running = true; scheduleHungry(); }
    public void stop() { running = false; }
    private void scheduleHungry() {
        if (!running || (maxMeals > 0 && meals.get() >= maxMeals)) return;
        long d = thinkMinMs + (long) (rnd.nextDouble() * Math.max(1, thinkMaxMs - thinkMinMs));
        sched.schedule(this::becomeHungry, d, TimeUnit.MILLISECONDS);
    }

    /** THINKING -> HUNGRY : horodate, diffuse la demande a tous les autres. */
    public void becomeHungry() {
        List<Runnable> out = new ArrayList<>();
        lock.lock();
        try {
            if (state != State.THINKING) return;
            state = State.HUNGRY;
            myTs = clock.tick();
            final long ts = myTs;
            log.info("[P{}] HUNGRY (ts={}, holds=[{},{}])", id, ts, holds[forkA()], holds[forkB()]);
            for (int p = 0; p < n; p++) if (p != id) { final int to = p; out.add(() -> tx.sendRequest(to, ts, id)); }
            checkEat(out);
        } finally { lock.unlock(); }
        out.forEach(Runnable::run);
    }

    /** Reception d'une demande horodatee : mise a jour de l'horloge, memorisation (idempotente), eventuelle cession. */
    public void onRequest(int from, long ts) {
        List<Runnable> out = new ArrayList<>();
        lock.lock();
        try {
            clock.update(ts);
            Long old = pending.get(from);
            if (old == null || ts > old) {
                pending.put(from, ts);
                log.debug("[P{}] RECV REQUEST from P{} (ts={}, clock={})", id, from, ts, clock.get());
            }
            grant(out);
        } finally { lock.unlock(); }
        out.forEach(Runnable::run);
    }

    /** Reception d'un jeton : accepte seulement si son epoch est plus recent que celui connu (idempotence). */
    public boolean onToken(int fork, long ep, int from) {
        List<Runnable> out = new ArrayList<>();
        boolean accepted = false;
        lock.lock();
        try {
            if (ep > epoch[fork]) {
                epoch[fork] = ep;
                holds[fork] = true;
                accepted = true;
                log.info("[P{}] RECV TOKEN fork={} (epoch={}) from P{}", id, fork, ep, from);
            } else {
                log.debug("[P{}] IGNORE DUPLICATE TOKEN fork={} (epoch={} <= {}) from P{}", id, fork, ep, epoch[fork], from);
            }
            checkEat(out);
            grant(out);
        } finally { lock.unlock(); }
        out.forEach(Runnable::run);
        return accepted;
    }

    /** Le demandeur `from` a fini son repas : on oublie sa demande (si c'est bien celle-la). */
    public void onDone(int from, long ts) {
        List<Runnable> out = new ArrayList<>();
        lock.lock();
        try {
            Long cur = pending.get(from);
            if (cur != null && cur <= ts) {
                pending.remove(from);
                log.debug("[P{}] RECV DONE from P{} (ts={})", id, from, ts);
            }
            grant(out);
        } finally { lock.unlock(); }
        out.forEach(Runnable::run);
    }

    // ---------------------------------------------------------------- coeur du protocole (verrou detenu)
    private void checkEat(List<Runnable> out) {
        if (state == State.HUNGRY && holds[forkA()] && holds[forkB()]) {
            state = State.EATING;
            final int a = forkA(), b = forkB();
            log.info("[P{}] EATING START (forks=[{},{}], ts={})", id, a, b, myTs);
            if (listener != null) listener.onEatStart(id, a, b);
            sched.schedule(this::finishEating, eatMs, TimeUnit.MILLISECONDS);
        }
    }

    private void grant(List<Runnable> out) {
        for (int f = 0; f < n; f++) {
            if (!holds[f]) continue;
            if (state == State.EATING && needs(id, f, n)) continue;            // jamais cede en mangeant
            int best = -1; long bestTs = 0;
            for (Map.Entry<Integer, Long> e : pending.entrySet()) {
                int r = e.getKey(); long ts = e.getValue();
                if (r == id || !needs(r, f, n)) continue;
                if (best == -1 || higher(ts, r, bestTs, best)) { best = r; bestTs = ts; }
            }
            if (best == -1) continue;                                          // personne n'en veut : jeton conserve (paresseux)
            if (state == State.HUNGRY && needs(id, f, n) && higher(myTs, id, bestTs, best)) continue; // j'ai la priorite
            holds[f] = false; final long ep = ++epoch[f]; final int to = best, fork = f;
            log.info("[P{}] GRANT TOKEN fork={} (epoch={}) -> P{} (reqTs={})", id, fork, ep, to, bestTs);
            out.add(() -> tx.sendToken(to, fork, ep, id));                       // retransmis par le transport jusqu'a l'ack
        }
    }

    private void finishEating() {
        List<Runnable> out = new ArrayList<>();
        lock.lock();
        try {
            if (state != State.EATING) return;
            if (listener != null) listener.onEatEnd(id, forkA(), forkB());
            state = State.THINKING;
            int total = meals.incrementAndGet();
            final long ts = myTs; clock.tick();
            log.info("[P{}] EATING END (meals={}, clock={})", id, total, clock.get());
            for (int p = 0; p < n; p++) if (p != id) { final int to = p; out.add(() -> tx.sendDone(to, id, ts)); }
            grant(out);
        } finally { lock.unlock(); }
        out.forEach(Runnable::run);
        scheduleHungry();
    }

    // ---------------------------------------------------------------- observation
    public int id() { return id; }
    public int meals() { return meals.get(); }
    public State state() { lock.lock(); try { return state; } finally { lock.unlock(); } }
    public boolean holds(int fork) { lock.lock(); try { return holds[fork]; } finally { lock.unlock(); } }
    public long epoch(int fork) { lock.lock(); try { return epoch[fork]; } finally { lock.unlock(); } }
    public long clock() { return clock.get(); }
    public Map<Integer, Long> pending() { lock.lock(); try { return new HashMap<>(pending); } finally { lock.unlock(); } }
}