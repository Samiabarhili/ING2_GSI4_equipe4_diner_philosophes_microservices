package fr.master.philo.philosopher;

import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestTemplate;

import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** Envoi ASYNCHRONE (fire-and-forget) vers monitor-service : le philosophe ne bloque jamais sur le moniteur. */
@Component
@ConditionalOnProperty(name = "telemetry.mode", havingValue = "http", matchIfMissing = true)
public class HttpEventPublisher implements EventPublisher {
    private static final Logger log = LoggerFactory.getLogger(HttpEventPublisher.class);
    private final RestTemplate rest = new RestTemplate();
    private final ExecutorService pool = Executors.newSingleThreadExecutor();
    private final String url;

    public HttpEventPublisher(@Value("${monitor.url:http://localhost:8100}") String monitorUrl) {
        this.url = monitorUrl + "/events";
    }

    @Override public void publish(PhilosopherEvent e) {
        pool.submit(() -> {
            try { rest.postForLocation(url, e); }
            catch (Exception ex) { log.warn("monitor injoignable ({}): {}", url, ex.getMessage()); }
        });
    }

    @PreDestroy void close() { pool.shutdown(); }
}
