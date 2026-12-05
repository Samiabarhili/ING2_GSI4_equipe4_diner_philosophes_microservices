package fr.cytech.philo.supervisor;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.locks.ReentrantLock;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Étape 3.2 : prise des DEUX fourchettes en une opération, AVEC verrou.
 * Le bloc « vérifier + réserver » est une section critique protégée par un
 * ReentrantLock : un seul thread à la fois peut la traverser.
 */
@Component
public class LockedPairForkManager {

    private final String[] owners;
    private final long delayMs;
    private final ReentrantLock lock = new ReentrantLock(true); // équitable : FIFO
    private final AtomicInteger violations = new AtomicInteger();

    public LockedPairForkManager(@Value("${supervisor.forks:5}") int forks,
                                 @Value("${supervisor.naive-delay-ms:0}") long delayMs) {
        this.owners = new String[forks];
        this.delayMs = delayMs;
    }

    public boolean takeBoth(int a, int b, String philosopher) {
        lock.lock();
        try {
            if (owners[a] != null || owners[b] != null) return false;   // 1. vérifier
            pause();                                                    // délai gardé exprès
            if (owners[a] != null || owners[b] != null) violations.incrementAndGet(); // doit rester à 0
            owners[a] = philosopher;                                    // 2. réserver
            owners[b] = philosopher;
            return true;
        } finally {
            lock.unlock();
        }
    }

    /** Ne libère que les fourchettes réellement détenues par ce philosophe. */
    public void releaseBoth(int a, int b, String philosopher) {
        lock.lock();
        try {
            if (philosopher.equals(owners[a])) owners[a] = null;
            if (philosopher.equals(owners[b])) owners[b] = null;
        } finally {
            lock.unlock();
        }
    }

    public Map<Integer, String> snapshot() {
        lock.lock();
        try {
            Map<Integer, String> m = new LinkedHashMap<>();
            for (int i = 0; i < owners.length; i++) m.put(i, owners[i]);
            return m;
        } finally {
            lock.unlock();
        }
    }

    public int violations() { return violations.get(); }

    private void pause() {
        if (delayMs > 0) {
            try { Thread.sleep(delayMs); }
            catch (InterruptedException e) { Thread.currentThread().interrupt(); }
        }
    }
}