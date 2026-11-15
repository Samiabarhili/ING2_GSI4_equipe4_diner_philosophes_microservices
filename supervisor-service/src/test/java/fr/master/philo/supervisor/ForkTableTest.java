package fr.master.philo.supervisor;

import org.junit.jupiter.api.Test;

import java.util.concurrent.*;
import static org.junit.jupiter.api.Assertions.*;

class ForkTableTest {

    /** Lance 16 threads : renvoie le nombre d'attributions. Lance `threads` demandes simultanees des deux fourchettes du philosophe 0 / 1 (elles partagent la fourchette 1). */
    private long hammer(ForkTable t) throws Exception {
        int threads = 16;
        ExecutorService pool = Executors.newFixedThreadPool(threads);
        CountDownLatch gate = new CountDownLatch(1);
        for (int i = 0; i < threads; i++) {
            final int philo = i % 2;                       // P0 et P1 se disputent la fourchette 1
            pool.submit(() -> { gate.await(); t.tryTakeBoth(philo); return null; });
        }
        gate.countDown(); pool.shutdown();
        assertTrue(pool.awaitTermination(10, TimeUnit.SECONDS));
        return t.grants();
    }

    @Test void withoutLockDoubleAttributionsAppear() throws Exception {
        ForkTable t = new ForkTable(5, false, 20);
        // P0 et P1 partagent la fourchette 1 et rien n'est libere : plus d'UNE attribution = fourchette double-attribuee
        assertTrue(hammer(t) > 1, "la course doit etre observee sans verrou");
    }

    @Test void withLockNoDoubleAttribution() throws Exception {
        ForkTable t = new ForkTable(5, true, 20);
        assertEquals(1, hammer(t), "un seul des deux voisins obtient la fourchette partagee");
        assertEquals(0, t.overwrites());
    }

    @Test void oneByOneAllocationDeadlocksEvenWithLock() {
        ForkTable t = new ForkTable(5, true, 0);
        for (int p = 0; p < 5; p++) assertTrue(t.takeOne(p, p));          // chacun prend sa gauche
        for (int p = 0; p < 5; p++) assertFalse(t.takeOne((p + 1) % 5, p)); // plus aucune droite libre
        assertTrue(t.deadlocked(), "attente circulaire : le verrou protege la coherence, pas la vivacite");
    }

    @Test void releaseOnlyByOwner() {
        ForkTable t = new ForkTable(3, true, 0);
        t.takeOne(0, 0);
        assertFalse(t.release(0, 1));
        assertTrue(t.release(0, 0));
    }
}
