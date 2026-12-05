package fr.cytech.philo.supervisor;

import static org.junit.jupiter.api.Assertions.*;

import java.util.concurrent.*;
import org.junit.jupiter.api.Test;

class UnlockedPairFlawsTest {

    @Test
    void sequentiel_toutOuRien_pasDInterblocage() {
        var m = new UnlockedPairForkManager(5, 0);
        assertTrue(m.takeBoth(0, 1, "philo-0"));
        assertFalse(m.takeBoth(1, 2, "philo-1"));   // F1 prise : refus total, rien n'est gardé
        assertTrue(m.isFree(2));                    // F2 n'a pas été retenue
        assertTrue(m.takeBoth(2, 3, "philo-2"));
        assertFalse(m.takeBoth(3, 4, "philo-3"));
        assertFalse(m.takeBoth(4, 0, "philo-4"));
    }

    @Test
    void concurrent_deuxVoisinsObtiennentLaFourchetteCommune() throws Exception {
        var m = new UnlockedPairForkManager(5, 50);          // 50 ms de fenêtre de course
        var pool = Executors.newFixedThreadPool(2);
        var go = new CountDownLatch(1);
        var a = pool.submit(() -> { go.await(); return m.takeBoth(0, 1, "philo-0"); });
        var b = pool.submit(() -> { go.await(); return m.takeBoth(1, 2, "philo-1"); });
        go.countDown();

        assertTrue(a.get());
        assertTrue(b.get(), "philo-1 a aussi obtenu F1 : exclusion mutuelle violée");
        assertTrue(m.violations() >= 1);
        pool.shutdown();
    }
}