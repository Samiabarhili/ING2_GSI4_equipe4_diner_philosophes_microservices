package fr.cytech.philo.supervisor;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Étape 3.1 : prise des DEUX fourchettes en une opération, SANS verrou.
 * Vérifier puis réserver n'est pas atomique : section critique non protégée.
 */
@Component
public class UnlockedPairForkManager {

    private final String[] owners;
    private final long delayMs;
    private final AtomicInteger violations = new AtomicInteger();

    public UnlockedPairForkManager(@Value("${supervisor.forks:5}") int forks,
                                   @Value("${supervisor.naive-delay-ms:0}") long delayMs) {
        this.owners = new String[forks];
        this.delayMs = delayMs;
    }

    public boolean takeBoth(int a, int b, String philosopher) {
        if (owners[a] != null || owners[b] != null) return false;   // 1. vérifier
        pause();                                                    // fenêtre de course
        if (owners[a] != null || owners[b] != null) violations.incrementAndGet();
        owners[a] = philosopher;                                    // 2. réserver
        owners[b] = philosopher;
        return true;
    }

    public void releaseBoth(int a, int b, String philosopher) {
        owners[a] = null;
        owners[b] = null;
    }

    public boolean isFree(int fork) { return owners[fork] == null; }

    public Map<Integer, String> snapshot() {
        Map<Integer, String> m = new LinkedHashMap<>();
        for (int i = 0; i < owners.length; i++) m.put(i, owners[i]);
        return m;
    }

    public int violations() { return violations.get(); }

    private void pause() {
        if (delayMs > 0) {
            try { Thread.sleep(delayMs); }
            catch (InterruptedException e) { Thread.currentThread().interrupt(); }
        }
    }
}