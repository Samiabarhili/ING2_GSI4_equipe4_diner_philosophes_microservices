package fr.cytech.philo.philosopher;

import fr.cytech.philo.common.EventType;
import fr.cytech.philo.common.PhilosopherEvent;
import java.time.Instant;
import java.util.concurrent.atomic.AtomicLong;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Component;

@Component
public class EventPublisher {
    private static final Logger log = LoggerFactory.getLogger(EventPublisher.class);
    public static final String TOPIC = "philosopher-events";

    private final KafkaTemplate<String, PhilosopherEvent> kafka;
    private final PhilosopherProperties props;
    private final AtomicLong clock = new AtomicLong();

    public EventPublisher(KafkaTemplate<String, PhilosopherEvent> kafka, PhilosopherProperties props) {
        this.kafka = kafka;
        this.props = props;
    }

    public PhilosopherEvent emit(EventType type) {
        var e = new PhilosopherEvent(props.id(), type, clock.incrementAndGet(), Instant.now());
        log.info("Émission {} clock={} vers {}", e.type(), e.clock(), TOPIC);
        kafka.send(TOPIC, props.id(), e).whenComplete((res, ex) -> {
            if (ex != null) {
                log.error("Échec envoi Kafka pour {} clock={}", e.philosopherId(), e.clock(), ex);
            }
        });
        return e;
    }
}
