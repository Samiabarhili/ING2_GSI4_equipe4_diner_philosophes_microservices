package fr.cytech.philo.philosopher.strategy;

import fr.cytech.philo.philosopher.PhilosopherProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

@Component
@ConditionalOnProperty(name = "philosopher.mode", havingValue = "naive")
public class NaiveSupervisorStrategy implements EatingStrategy {
    private static final Logger log = LoggerFactory.getLogger(NaiveSupervisorStrategy.class);

    private final RestClient http;
    private final PhilosopherProperties props;
    private final int first;
    private final int second;

    public NaiveSupervisorStrategy(PhilosopherProperties props) {
        this.props = props;
        this.http = RestClient.create(props.supervisorUrl());
        this.first = props.index();
        this.second = (props.index() + 1) % props.total();
    }

    @Override
    public void acquireForks() throws InterruptedException {
        acquire(first);    // 1re fourchette
        acquire(second);   // on garde la 1re pendant qu'on attend la 2e
    }

    @Override
    public void releaseForks() {
        release(first);
        release(second);
    }

    /** Interroge (« disponible ? »), puis demande si la réponse est positive. */
    private void acquire(int fork) throws InterruptedException {
        while (true) {
            try {
                Boolean free = http.get().uri("/fork/{i}/available", fork)
                        .retrieve().body(Boolean.class);
                if (Boolean.TRUE.equals(free)) {
                    boolean granted = http.post()
                            .uri("/fork/{i}/take?philosopher={p}", fork, props.id())
                            .exchange((req, res) -> res.getStatusCode().is2xxSuccessful());
                    if (granted) return;
                }
            } catch (RuntimeException e) {
                log.warn("{} : superviseur injoignable ({})", props.id(), e.toString());
            }
            Thread.sleep(props.retryMs());
        }
    }

    private void release(int fork) {
        try {
            http.post().uri("/fork/{i}/release?philosopher={p}", fork, props.id())
                    .retrieve().toBodilessEntity();
        } catch (RuntimeException e) {
            log.warn("{} : échec libération {} ({})", props.id(), fork, e.toString());
        }
    }
}