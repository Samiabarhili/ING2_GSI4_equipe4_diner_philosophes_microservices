package fr.cytech.philo.supervisor;

import static org.junit.jupiter.api.Assertions.*;

import java.util.concurrent.*;
import org.junit.jupiter.api.Test;

class NaiveFlawsTest {

    @Test
    void faille1_deuxPhilosophesObtiennentLaMemeFourchette() throws Exception {
        var m = new NaiveForkManager(5, 50);          // 50 ms de fenêtre de course
        var pool = Executors.newFixedThreadPool(2);
        var go = new CountDownLatch(1);
        var a = pool.submit(() -> { go.await(); return m.take(0, "philo-0"); });
        var b = pool.submit(() -> { go.await(); return m.take(0, "philo-4"); });
        go.countDown();

        assertTrue(a.get(), "philo-0 a obtenu F0");
        assertTrue(b.get(), "philo-4 a AUSSI obtenu F0 : exclusion mutuelle violée");
        pool.shutdown();
    }

    @Test
    void faille2_reponseDisponibleDevientPerimee() {
        var m = new NaiveForkManager(5, 0);
        assertTrue(m.isAvailable(0));                 // A demande : libre
        assertTrue(m.isAvailable(0));                 // B demande : libre
        assertTrue(m.take(0, "philo-0"));             // A prend
        assertFalse(m.take(0, "philo-4"));            // B, qui avait reçu « libre », échoue
    }

    @Test
    void faille3_interblocage() {
        var m = new NaiveForkManager(5, 0);
        for (int i = 0; i < 5; i++) assertTrue(m.take(i, "philo-" + i));             // chacun prend Fi
        for (int i = 0; i < 5; i++) assertFalse(m.take((i + 1) % 5, "philo-" + i));  // personne n'obtient F(i+1)
        // état stable : personne ne mangera jamais
    }

    @Test
    void faille4_liberationParUnNonProprietaire() {
        var m = new NaiveForkManager(5, 0);
        m.take(1, "philo-1");
        m.release(1, "philo-3");
        assertTrue(m.isAvailable(1), "philo-3 a libéré la fourchette de philo-1");
    }
}