package fr.master.philo.philosopher;

import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.kafka.core.KafkaTemplate;
import org.springframework.stereotype.Component;

/** TP4 : ingestion asynchrone via Kafka. Cle = philosopherId => ordre conserve par philosophe (meme partition). */
@Component
@ConditionalOnProperty(name = "telemetry.mode", havingValue = "kafka")
public class KafkaEventPublisher implements EventPublisher {
    public static final String TOPIC = "philosopher-events";
    private final KafkaTemplate<String, String> kafka;
    private final ObjectMapper mapper = new ObjectMapper();

    public KafkaEventPublisher(KafkaTemplate<String, String> kafka) { this.kafka = kafka; }

    @Override public void publish(PhilosopherEvent e) {
        try { kafka.send(TOPIC, String.valueOf(e.philosopherId()), mapper.writeValueAsString(e)); }
        catch (JsonProcessingException ex) { throw new IllegalStateException(ex); }
    }
}
