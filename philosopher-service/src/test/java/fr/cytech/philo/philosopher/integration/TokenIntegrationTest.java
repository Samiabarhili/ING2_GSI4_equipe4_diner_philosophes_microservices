package fr.cytech.philo.philosopher.integration;

import java.io.IOException;
import java.net.ServerSocket;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.Comparator;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Queue;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.function.BooleanSupplier;

import org.junit.jupiter.api.AfterEach;
import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import org.springframework.boot.autoconfigure.EnableAutoConfiguration;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.ComponentScan;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.FilterType;
import org.springframework.context.annotation.Import;
import org.springframework.kafka.core.KafkaTemplate;

import fr.cytech.philo.common.EventType;
import fr.cytech.philo.common.PhilosopherEvent;
import fr.cytech.philo.philosopher.PhilosopherApplication;

/**
 * Test d'intégration : N vrais microservices philosophes (un contexte Spring Boot chacun, serveur HTTP réel,
 * mode "token"), qui s'échangent de vrais messages HTTP. Kafka est remplacé par un enregistreur
 * d'événements en mémoire (aucun broker, aucun Docker) ; on vérifie ensuite l'exclusion mutuelle
 * à partir des événements EATING / DONE, comme le fait scripts/check_exclusion.py.
 */
class TokenIntegrationTest {

    private static final int N = 5;
    /** Événements publiés par tous les philosophes (remplace le topic Kafka). */
    static final Queue<PhilosopherEvent> EVENTS = new ConcurrentLinkedQueue<>();

    /** Application de test : même scan que PhilosopherApplication, sans les classes @TestConfiguration (Testcontainers). */
    @Configuration
    @EnableAutoConfiguration
    @ConfigurationPropertiesScan(basePackageClasses = PhilosopherApplication.class)
    @ComponentScan(basePackageClasses = PhilosopherApplication.class, excludeFilters = {
            @ComponentScan.Filter(type = FilterType.ANNOTATION, classes = TestConfiguration.class),
            @ComponentScan.Filter(type = FilterType.ASSIGNABLE_TYPE, classes = PhilosopherApplication.class)})
    @Import(RecordingKafkaConfig.class)
    static class TestApp { }

    @TestConfiguration
    static class RecordingKafkaConfig {
        @Bean
        @SuppressWarnings("unchecked")
        KafkaTemplate<String, PhilosopherEvent> kafkaTemplate() {
            KafkaTemplate<String, PhilosopherEvent> kafka = mock(KafkaTemplate.class);
            when(kafka.send(anyString(), anyString(), any(PhilosopherEvent.class))).thenAnswer(inv -> {
                EVENTS.add(inv.getArgument(2));
                return CompletableFuture.completedFuture(null);
            });
            return kafka;
        }
    }

    private final List<ConfigurableApplicationContext> contexts = new ArrayList<>();

    @AfterEach
    void arret() {
        contexts.forEach(c -> { try { c.close(); } catch (RuntimeException ignored) { } });
        contexts.clear();
        EVENTS.clear();
    }

    // ---------- outils ----------

    private static int freeBasePort(int count) throws IOException {
        for (int base = 22000; base < 40000; base += 20) {
            List<ServerSocket> sockets = new ArrayList<>();
            try {
                for (int j = 0; j < count; j++) sockets.add(new ServerSocket(base + j));
                return base;
            } catch (IOException busy) {
                // base suivante
            } finally {
                for (ServerSocket s : sockets) s.close();
            }
        }
        throw new IOException("aucun port libre");
    }

   /*  private ConfigurableApplicationContext demarrer(int i, int base) {
        return new SpringApplicationBuilder(TestApp.class)
                .properties(
                        "server.port=" + (base + i),
                        "philosopher.mode=token",
                        "philosopher.index=" + i,
                        "philosopher.total=" + N,
                        "philosopher.id=philo-" + i,
                        "philosopher.peer-base-port=" + base,
                        "philosopher.retry-ms=50",
                        "philosopher.think-min=10", "philosopher.think-max=60",
                        "philosopher.eat-min=10", "philosopher.eat-max=60",
                        "spring.kafka.admin.auto-create=false",
                        "spring.main.banner-mode=off")
                .run();
    }*/
        private ConfigurableApplicationContext demarrer(int i, int base) {
        // Arguments de ligne de commande : priorité la plus haute, ils l'emportent sur application.yaml
        return new SpringApplicationBuilder(TestApp.class).run(
                "--server.port=" + (base + i),
                "--philosopher.mode=token",
                "--philosopher.index=" + i,
                "--philosopher.total=" + N,
                "--philosopher.id=philo-" + i,
                "--philosopher.peer-base-port=" + base,
                "--philosopher.retry-ms=50",
                "--philosopher.think-min=10", "--philosopher.think-max=60",
                "--philosopher.eat-min=10", "--philosopher.eat-max=60",
                "--spring.kafka.admin.auto-create=false",
                "--spring.main.banner-mode=off");
    }
    private void demarrerTous(int base) {
        for (int i = 0; i < N; i++) contexts.add(demarrer(i, base));
    }

    private static long repas(String id) {
        return EVENTS.stream().filter(e -> e.philosopherId().equals(id) && e.type() == EventType.DONE).count();
    }

    private static void attendre(BooleanSupplier condition, long timeoutMs) throws InterruptedException {
        long end = System.currentTimeMillis() + timeoutMs;
        while (!condition.getAsBoolean() && System.currentTimeMillis() < end) Thread.sleep(50);
    }

    /** Règle de test du projet : P_i utilise les fourchettes {i, (i+2) mod N}. */
    private static Set<Integer> fourchettes(int i) { return Set.of(i, (i + 2) % N); }

    /** Intervalles [EATING, DONE] de chaque philosophe, reconstitués depuis les événements. */
    private static Map<Integer, List<Instant[]>> intervalles(List<PhilosopherEvent> events) {
        Map<Integer, List<Instant[]>> result = new HashMap<>();
        for (int i = 0; i < N; i++) {
            String id = "philo-" + i;
            List<PhilosopherEvent> mine = events.stream().filter(e -> e.philosopherId().equals(id))
                    .sorted(Comparator.comparingLong(PhilosopherEvent::clock)).toList();
            List<Instant[]> list = new ArrayList<>();
            Instant start = null;
            for (PhilosopherEvent e : mine) {
                if (e.type() == EventType.EATING) start = e.at();
                else if (e.type() == EventType.DONE && start != null) { list.add(new Instant[]{start, e.at()}); start = null; }
            }
            result.put(i, list);
        }
        return result;
    }

    /** Nombre de chevauchements entre deux philosophes qui partagent une fourchette. */
    private static int chevauchements(List<PhilosopherEvent> events) {
        Map<Integer, List<Instant[]>> iv = intervalles(events);
        int violations = 0;
        for (int a = 0; a < N; a++) {
            for (int b = a + 1; b < N; b++) {
                if (Collections.disjoint(fourchettes(a), fourchettes(b))) continue;
                for (Instant[] x : iv.get(a)) {
                    for (Instant[] y : iv.get(b)) {
                        Instant debut = x[0].isAfter(y[0]) ? x[0] : y[0];
                        Instant fin = x[1].isBefore(y[1]) ? x[1] : y[1];
                        if (debut.isBefore(fin)) violations++;
                    }
                }
            }
        }
        return violations;
    }

    // ---------- tests ----------

    @Test
    @DisplayName("5 microservices philosophes : demandes diffusées, jetons transférés, aucune fourchette partagée, tout le monde mange")
    void cinqMicroservices() throws Exception {
        demarrerTous(freeBasePort(N));

        attendre(() -> {
            for (int i = 0; i < N; i++) if (repas("philo-" + i) < 5) return false;
            return true;
        }, 60_000);

        List<PhilosopherEvent> events = List.copyOf(EVENTS);
        for (int i = 0; i < N; i++) {
            assertTrue(repas("philo-" + i) >= 5, "philo-" + i + " n'a pas mangé 5 fois (blocage ?)");
        }
        assertEquals(0, chevauchements(events),
                "deux philosophes qui partagent une fourchette ont mangé en même temps");
    }

    @Test
    @DisplayName("RÉSILIENCE : un microservice tombe en cours de route, l'exclusion mutuelle reste respectée pour les autres")
    void panneD_unPhilosophe_exclusionPreservee() throws Exception {
        demarrerTous(freeBasePort(N));

        attendre(() -> {
            for (int i = 0; i < N; i++) if (repas("philo-" + i) < 3) return false;
            return true;
        }, 60_000);

        contexts.get(2).close();                              // panne de philo-2 (son serveur HTTP s'arrête)
        Thread.sleep(3000);                                    // les autres continuent, ou se bloquent

        List<PhilosopherEvent> events = List.copyOf(EVENTS);
        assertEquals(0, chevauchements(events),
                "la panne d'un pair ne doit jamais provoquer une violation d'exclusion mutuelle");
        // Note : on ne vérifie PAS la vivacité après la panne. Le protocole ne la garantit pas
        // si le pair en panne détenait des jetons (limite documentée dans le rapport).
    }
}