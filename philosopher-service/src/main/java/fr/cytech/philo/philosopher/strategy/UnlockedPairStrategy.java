package fr.cytech.philo.philosopher.strategy;

import fr.cytech.philo.philosopher.PhilosopherProperties;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

@Component
@ConditionalOnProperty(name = "philosopher.mode", havingValue = "pair-unlocked")
public class UnlockedPairStrategy implements EatingStrategy {
    private static final Logger log = LoggerFactory.getLogger(UnlockedPairStrategy.class);

    private final RestClient http;
    private final PhilosopherProperties props;
    private final int first;
    private final int second;

    public UnlockedPairStrategy(PhilosopherProperties props) {
        this.props = props;
        this.http = RestClient.create(props.supervisorUrl());
        this.first = props.index();
        this.second = (props.index() + 1) % props.total();
    }

    @Override
    public void acquireForks() throws InterruptedException {
        while (true) {
            try {
                boolean granted = http.post()
                        .uri("/pair/take?first={a}&second={b}&philosopher={p}", first, second, props.id())
                        .exchange((req, res) -> res.getStatusCode().is2xxSuccessful());
                if (granted) return;
            } catch (RuntimeException e) {
                log.warn("{} : superviseur injoignable ({})", props.id(), e.toString());
            }
            Thread.sleep(props.retryMs());
        }
    }

    @Override
    public void releaseForks() {
        try {
            http.post().uri("/pair/release?first={a}&second={b}&philosopher={p}", first, second, props.id())
                    .retrieve().toBodilessEntity();
        } catch (RuntimeException e) {
            log.warn("{} : échec libération ({})", props.id(), e.toString());
        }
    }
}