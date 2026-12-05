package fr.cytech.philo.philosopher.token;

import java.util.*;
import java.util.concurrent.locks.ReentrantLock;

/**
 * État local d'un philosophe pour le protocole par jetons (étape 3.3).
 *
 * Règles :
 *  - AUCUN appel réseau ici : les méthodes décident sous verrou et RETOURNENT les
 *    transferts à expédier ; l'appelant les envoie hors verrou.
 *  - Priorité d'une demande : (timestamp, requesterId) le plus petit gagne.
 *  - myReqTs ne change jamais tant que le philosophe n'a pas mangé (pas de famine).
 */
public class TokenState {

    private final ReentrantLock lock = new ReentrantLock();

    private final String myId;
    private final Set<Integer> neededForks;

    private long clock = 0;
    private PhilosopherState state = PhilosopherState.THINKING;
    private long myReqTs = -1;

    private final Set<Integer> heldForks = new HashSet<>();
    private final Map<Integer, Transfer> inTransit = new HashMap<>();
    private final Map<Integer, Long> lastKnownEpoch = new HashMap<>();
    private final Map<String, Long> lastServed = new HashMap<>();
    private final Set<ForkRequest> pendingRequests = new HashSet<>();

    public TokenState(String myId, Set<Integer> neededForks, Set<Integer> initiallyHeld) {
        this.myId = myId;
        this.neededForks = Set.copyOf(neededForks);
        this.heldForks.addAll(initiallyHeld);
    }

    // ---------- (d) devenir HUNGRY ----------

    /** Passe HUNGRY, fixe l'horodatage de la demande. Retourne la demande à diffuser. */
    public ForkRequest becomeHungry() {
        lock.lock();
        try {
            if (state != PhilosopherState.THINKING) {
                throw new IllegalStateException("déjà " + state);
            }
            state = PhilosopherState.HUNGRY;
            clock++;
            myReqTs = clock;
            updateEating();
            return new ForkRequest(myId, myReqTs, neededForks);
        } finally {
            lock.unlock();
        }
    }

    // ---------- (a) réception d'une demande ----------

    public List<Transfer> onRequest(ForkRequest req, long msgClock) {
        lock.lock();
        try {
            clock = Math.max(clock, msgClock) + 1;
            if (req.requesterId().equals(myId)) return List.of();
            if (req.timestamp() <= lastServed.getOrDefault(req.requesterId(), 0L)) return List.of();
            pendingRequests.add(req);                       // dédupliqué par equals (record)
            return collectGrantsLocked();
        } finally {
            lock.unlock();
        }
    }

    // ---------- (b) réception d'un jeton ----------

    public List<Transfer> onGrant(int forkId, long epoch, long msgClock) {
        lock.lock();
        try {
            clock = Math.max(clock, msgClock) + 1;
            if (epoch <= lastKnownEpoch.getOrDefault(forkId, -1L)) return List.of(); // doublon
            lastKnownEpoch.put(forkId, epoch);
            // Un jeton d'epoch supérieur qui revient prouve que mon ancien envoi de ce jeton
            // a abouti (le 200 peut arriver en retard) : on clôt le transfert en transit,
            // sinon completeTransfer() retirerait ensuite un jeton que je détiens à nouveau.
            inTransit.remove(forkId);
            heldForks.add(forkId);
            updateEating();
            return collectGrantsLocked();
        } finally {
            lock.unlock();
        }
    }

    // ---------- (c) fin de repas / réception de DONE ----------

    /** Fin de MON repas. Retourne l'horodatage servi (à diffuser dans /done). */
    public long finishEating() {
        lock.lock();
        try {
            if (state != PhilosopherState.EATING) throw new IllegalStateException("pas EATING");
            long served = myReqTs;
            clock++;
            lastServed.merge(myId, served, Math::max);
            state = PhilosopherState.THINKING;
            myReqTs = -1;
            return served;
        } finally {
            lock.unlock();
        }
    }

    public List<Transfer> onDone(String philosopherId, long requestTimestamp, long msgClock) {
        lock.lock();
        try {
            clock = Math.max(clock, msgClock) + 1;
            lastServed.merge(philosopherId, requestTimestamp, Math::max);
            pendingRequests.removeIf(r -> r.requesterId().equals(philosopherId)
                    && r.timestamp() <= requestTimestamp);
            return collectGrantsLocked();
        } finally {
            lock.unlock();
        }
    }

    // ---------- envoi des jetons ----------

    /** Appelée après un 200 sur /grant. */
    public void completeTransfer(Transfer t) {
        lock.lock();
        try {
            if (inTransit.remove(t.forkId(), t)) {
                heldForks.remove(t.forkId());
                lastKnownEpoch.merge(t.forkId(), t.epoch(), Math::max);
            }
        } finally {
            lock.unlock();
        }
    }

    /** Transferts à servir : à appeler après un événement local (ex. fin de repas). */
    public List<Transfer> collectGrants() {
        lock.lock();
        try {
            return collectGrantsLocked();
        } finally {
            lock.unlock();
        }
    }

    // ---------- logique interne (verrou déjà pris) ----------

    private List<Transfer> collectGrantsLocked() {
        List<Transfer> out = new ArrayList<>();
        List<ForkRequest> sorted = new ArrayList<>(pendingRequests);
        sorted.sort(Comparator.comparingLong(ForkRequest::timestamp)
                .thenComparing(ForkRequest::requesterId));
        for (ForkRequest req : sorted) {
            for (int fork : req.forkIds()) {
                if (!heldForks.contains(fork) || inTransit.containsKey(fork)) continue;
                if (!canGive(fork, req.requesterId(), req.timestamp())) continue;
                long epoch = lastKnownEpoch.getOrDefault(fork, 0L) + 1;   // fixé une fois
                Transfer t = new Transfer(fork, req.requesterId(), req.timestamp(), epoch);
                inTransit.put(fork, t);
                out.add(t);
            }
        }
        return out;
    }

    private boolean canGive(int fork, String reqId, long reqTs) {
        if (!neededForks.contains(fork)) return true;        // ne me sert pas
        return switch (state) {
            case EATING -> false;                            // jamais couper un repas
            case THINKING -> true;
            case HUNGRY -> reqTs < myReqTs || (reqTs == myReqTs && reqId.compareTo(myId) < 0);
        };
    }

    private void updateEating() {
        if (state == PhilosopherState.HUNGRY && holdsAllNeeded()) state = PhilosopherState.EATING;
    }

    private boolean holdsAllNeeded() {
        for (int f : neededForks) {
            if (!heldForks.contains(f) || inTransit.containsKey(f)) return false;
        }
        return true;
    }

    // ---------- lecture (tests / dashboard) ----------

    public PhilosopherState state() {
        lock.lock();
        try { return state; } finally { lock.unlock(); }
    }

    public long clock() {
    lock.lock();
    try { return clock; } finally { lock.unlock(); }
}

    public Set<Integer> heldForks() {
        lock.lock();
        try { return Set.copyOf(heldForks); } finally { lock.unlock(); }
    }
}