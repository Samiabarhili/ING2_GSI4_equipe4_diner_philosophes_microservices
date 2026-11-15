package fr.master.philo.supervisor;

import java.util.Arrays;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.locks.ReentrantLock;

/**
 * Table des fourchettes (TP2 - sections critiques).
 * locking=false : check-then-act NON atomique => conditions de course, doubles attributions (compteur "overwrites").
 * locking=true  : meme code protege par un ReentrantLock => attribution atomique.
 * raceWindowMs elargit artificiellement la fenetre entre le test (free ?) et l'ecriture (owner = p) pour rendre la course reproductible.
 */
public class ForkTable {
    public static final int FREE = -1;
    private final int n;
    private final int[] owner;                       // volontairement non volatile dans la version sans verrou
    private final boolean locking;
    private final long raceWindowMs;
    private final ReentrantLock lock = new ReentrantLock();
    private final AtomicLong overwrites = new AtomicLong();
    private final AtomicLong grants = new AtomicLong();

    public ForkTable(int n, boolean locking, long raceWindowMs) {
        this.n = n; this.locking = locking; this.raceWindowMs = raceWindowMs;
        this.owner = new int[n]; Arrays.fill(owner, FREE);
    }

    private void window() {
        if (raceWindowMs <= 0) { Thread.yield(); return; }
        try { Thread.sleep(raceWindowMs); } catch (InterruptedException e) { Thread.currentThread().interrupt(); }
    }

    private void lockIfNeeded() { if (locking) lock.lock(); }
    private void unlockIfNeeded() { if (locking) lock.unlock(); }

    /** Version naive : une seule fourchette, aucun controle global (TP1/TP2 etape 2). */
    public boolean takeOne(int fork, int philo) {
        lockIfNeeded();
        try {
            if (owner[fork] != FREE) return false;
            window();                                           // <-- un autre thread peut passer ici
            if (owner[fork] != FREE && owner[fork] != philo) overwrites.incrementAndGet(); // double attribution detectee
            owner[fork] = philo; grants.incrementAndGet();
            return true;
        } finally { unlockIfNeeded(); }
    }

    /** Reservation des deux fourchettes adjacentes i et (i+1)%n : tout ou rien. */
    public boolean tryTakeBoth(int philo) {
        int a = philo % n, b = (philo + 1) % n;
        lockIfNeeded();
        try {
            if (owner[a] != FREE || owner[b] != FREE) return false;
            window();
            if (owner[a] != FREE || owner[b] != FREE) overwrites.incrementAndGet();
            owner[a] = philo; owner[b] = philo; grants.incrementAndGet();
            return true;
        } finally { unlockIfNeeded(); }
    }

    public boolean release(int fork, int philo) {
        lockIfNeeded();
        try { if (owner[fork] == philo) { owner[fork] = FREE; return true; } return false; }
        finally { unlockIfNeeded(); }
    }

    public void releaseBoth(int philo) { release(philo % n, philo); release((philo + 1) % n, philo); }

    public int[] snapshot() { lockIfNeeded(); try { return owner.clone(); } finally { unlockIfNeeded(); } }

    /** Interblocage de type attente circulaire : toutes les fourchettes prises et personne n'en tient deux. */
    public boolean deadlocked() {
        int[] s = snapshot();
        int[] held = new int[n];
        for (int o : s) { if (o == FREE) return false; held[o]++; }
        return Arrays.stream(held).allMatch(h -> h == 1);
    }

    public long overwrites() { return overwrites.get(); }
    public long grants() { return grants.get(); }
    public int size() { return n; }
    public boolean locking() { return locking; }
}
