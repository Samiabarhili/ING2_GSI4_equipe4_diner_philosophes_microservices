package fr.cytech.philo.philosopher.token;

import static org.junit.jupiter.api.Assertions.*;

import java.util.Set;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

/**
 * Tests de concurrence du protocole complet : plusieurs philosophes affamés au même instant,
 * messages retardés, réordonnés et dupliqués. On vérifie deux propriétés :
 *  - SÛRETÉ : une même fourchette n'est jamais utilisée par deux philosophes en même temps ;
 *  - VIVACITÉ : tout le monde finit tous ses repas (ni interblocage, ni famine) avant le délai.
 */
class TokenProtocolConcurrencyTest {

    private static final int REPETITIONS = 3;

    private static void verifier(TokenProtocolSimulation sim, int rounds, boolean fini) {
        assertEquals(0, sim.violations.get(), "une fourchette a été utilisée par deux philosophes à la fois");
        assertTrue(fini, "blocage : certains philosophes n'ont pas fini (interblocage ou famine)");
        for (int i = 0; i < sim.n; i++) {
            assertEquals(rounds, sim.meals[i].get(), "philo-" + i + " n'a pas fini tous ses repas");
        }
    }

    @Test
    @DisplayName("5 philosophes, règle +2, tous affamés en même temps : exclusion respectée et personne ne reste bloqué")
    void cinqPhilosophes_regle2() throws Exception {
        int rounds = 100;
        for (int k = 0; k < REPETITIONS; k++) {
            var sim = new TokenProtocolSimulation(5, i -> Set.of(i, (i + 2) % 5), 5, 0.2);
            boolean fini = sim.run(rounds, 30);
            verifier(sim, rounds, fini);
            assertTrue(sim.maxEaters.get() <= 2, "plus de 2 mangeurs avec 5 fourchettes");
        }
    }

    @Test
    @DisplayName("la règle d'attribution n'est pas figée : 7 philosophes, règle +3")
    void septPhilosophes_regle3() throws Exception {
        int rounds = 60;
        for (int k = 0; k < REPETITIONS; k++) {
            var sim = new TokenProtocolSimulation(7, i -> Set.of(i, (i + 3) % 7), 5, 0.2);
            verifier(sim, rounds, sim.run(rounds, 30));
        }
    }

    @Test
    @DisplayName("règle voisinage classique (Fi, Fi+1) : le protocole couvre aussi le cas du dîner des philosophes")
    void regleVoisinage() throws Exception {
        int rounds = 60;
        for (int k = 0; k < REPETITIONS; k++) {
            var sim = new TokenProtocolSimulation(5, i -> Set.of(i, (i + 1) % 5), 5, 0.2);
            verifier(sim, rounds, sim.run(rounds, 30));
        }
    }

    @Test
    @DisplayName("réseau très perturbé : forts retards (20 ms) et 50 % de messages dupliqués")
    void reseauTresPerturbe() throws Exception {
        int rounds = 40;
        for (int k = 0; k < REPETITIONS; k++) {
            var sim = new TokenProtocolSimulation(5, i -> Set.of(i, (i + 2) % 5), 20, 0.5);
            verifier(sim, rounds, sim.run(rounds, 60));
        }
    }

    @Test
    @DisplayName("fourchettes quelconques, sans contrainte de voisinage : paires tirées au hasard")
    void paires_quelconques() throws Exception {
        int rounds = 40;
        java.util.Random seed = new java.util.Random(42);
        for (int k = 0; k < REPETITIONS; k++) {
            int[] other = new int[6];
            for (int i = 0; i < 6; i++) {
                int j;
                do { j = seed.nextInt(6); } while (j == i);
                other[i] = j;
            }
            var sim = new TokenProtocolSimulation(6, i -> Set.of(i, other[i]), 5, 0.2);
            verifier(sim, rounds, sim.run(rounds, 30));
        }
    }
}