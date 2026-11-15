package fr.master.philo.token;

import org.junit.jupiter.api.Test;
import org.springframework.boot.builder.SpringApplicationBuilder;
import org.springframework.boot.web.servlet.context.ServletWebServerApplicationContext;
import org.springframework.context.ConfigurableApplicationContext;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static org.awaitility.Awaitility.await;
import static org.junit.jupiter.api.Assertions.*;

/**
 * Integration : N vrais microservices Spring (HTTP reel) dans la meme JVM.
 * CORRECTION de "PortInUseException: Port 8200 was already in use" :
 *  1. AUCUN port fixe : --server.port=0 passe en ARGUMENT DE COMMANDE (precedence maximale ; SpringApplicationBuilder.properties()
 *     n'est que defaultProperties, donc ecrase par application.properties => port 8200 reutilise par chaque contexte !).
 *  2. Le port reel est lu apres demarrage, puis les pairs sont injectes (configure) : decouverte dynamique.
 *  3. Tous les contextes sont fermes dans un bloc finally, meme en cas d'echec d'assertion.
 */
class TokenIntegrationTest {

    /** Verifie l'exclusion mutuelle : une fourchette n'est jamais utilisee par deux philosophes en meme temps. */
    static class MutexChecker implements Node.Listener {
        final AtomicInteger[] users; final AtomicInteger violations = new AtomicInteger();
        MutexChecker(int n) { users = new AtomicInteger[n]; for (int i = 0; i < n; i++) users[i] = new AtomicInteger(); }
        public void onEatStart(int id, int a, int b) {
            if (users[a].incrementAndGet() > 1) violations.incrementAndGet();
            if (users[b].incrementAndGet() > 1) violations.incrementAndGet();
        }
        public void onEatEnd(int id, int a, int b) { users[a].decrementAndGet(); users[b].decrementAndGet(); }
    }

    private void runCluster(int n, int meals, double drop, double dup, long delay) {
        List<ConfigurableApplicationContext> ctxs = new ArrayList<>();
        try {
            MutexChecker checker = new MutexChecker(n);
            List<String> urls = new ArrayList<>();
            for (int i = 0; i < n; i++) {
                ConfigurableApplicationContext ctx = new SpringApplicationBuilder(TokenPhilosopherApplication.class)
                        .run("--server.port=0", "--token.id=" + i, "--token.n=" + n, "--token.autostart=false",
                             "--token.eat-ms=30", "--token.think-min-ms=1", "--token.think-max-ms=20",
                             "--token.max-meals=" + meals, "--token.retry-ms=50", "--spring.main.banner-mode=off");
                ctxs.add(ctx);
                int port = ((ServletWebServerApplicationContext) ctx).getWebServer().getPort();
                urls.add("http://localhost:" + port);
            }
            for (ConfigurableApplicationContext ctx : ctxs) {
                NodeService svc = ctx.getBean(NodeService.class);
                svc.setListener(checker);
                svc.configure(urls);
                svc.transport().faults(drop, dup, delay);
            }
            for (ConfigurableApplicationContext ctx : ctxs) ctx.getBean(NodeService.class).start();

            await().atMost(Duration.ofSeconds(60)).pollInterval(Duration.ofMillis(100)).untilAsserted(() -> {
                for (ConfigurableApplicationContext ctx : ctxs)
                    assertTrue(ctx.getBean(NodeService.class).node().meals() >= meals, "famine ou interblocage : un philosophe n'a pas fini");
            });
            assertEquals(0, checker.violations.get(), "exclusion mutuelle violee");
        } finally {
            for (ConfigurableApplicationContext ctx : ctxs) { try { ctx.close(); } catch (Exception ignored) { } }
        }
    }

    @Test void fiveServicesNoFaults() { runCluster(5, 5, 0.0, 0.0, 0); }

    @Test void fiveServicesWithMessageLossDuplicationAndLatency() { runCluster(5, 4, 0.25, 0.25, 15); }
}
