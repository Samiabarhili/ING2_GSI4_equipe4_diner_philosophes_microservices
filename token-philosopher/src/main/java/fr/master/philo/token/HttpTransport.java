package fr.master.philo.token;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.web.client.RestTemplate;

import java.util.List;
import java.util.Map;
import java.util.Random;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;

/**
 * Transport HTTP asynchrone, au moins une fois (at-least-once) : chaque message est retransmis jusqu'a un ack 2xx.
 * Injection de fautes pour les tests de resilience : perte (dropRate), latence (delayMs), doublons (dupRate).
 */
public class HttpTransport implements Transport {
    private static final Logger log = LoggerFactory.getLogger(HttpTransport.class);
    private final List<String> peers;                // peers.get(i) = URL de base du philosophe i
    private final RestTemplate rest;
    private final ScheduledExecutorService sched;
    private final long retryMs;
    private final Random rnd = new Random();
    private volatile double dropRate, dupRate;
    private volatile long delayMs;

    public HttpTransport(List<String> peers, RestTemplate rest, ScheduledExecutorService sched, long retryMs) {
        this.peers = peers; this.rest = rest; this.sched = sched; this.retryMs = retryMs;
    }
    public void faults(double dropRate, double dupRate, long delayMs) { this.dropRate = dropRate; this.dupRate = dupRate; this.delayMs = delayMs; }

    @Override public void sendRequest(int to, long ts, int from) { post(to, "/request", Map.of("from", from, "ts", ts), 0); }
    @Override public void sendToken(int to, int fork, long epoch, int from) { post(to, "/token", Map.of("fork", fork, "epoch", epoch, "from", from), 0); }
    @Override public void sendDone(int to, int from, long ts) { post(to, "/done", Map.of("from", from, "ts", ts), 0); }

    private void post(int to, String path, Map<String, Object> body, int attempt) {
        sched.execute(() -> {
            boolean acked = false;
            try {
                if (delayMs > 0) Thread.sleep((long) (rnd.nextDouble() * delayMs));
                if (rnd.nextDouble() < dropRate) throw new RuntimeException("message perdu (injection)");
                rest.postForLocation(peers.get(to) + path, body);
                acked = true;
                if (rnd.nextDouble() < dupRate) rest.postForLocation(peers.get(to) + path, body); // retransmission parasite
            } catch (Exception e) {
                log.debug("echec envoi {}{} (tentative {}): {}", peers.get(to), path, attempt, e.getMessage());
            }
            if (!acked) sched.schedule(() -> post(to, path, body, attempt + 1), retryMs, TimeUnit.MILLISECONDS);
        });
    }
}
