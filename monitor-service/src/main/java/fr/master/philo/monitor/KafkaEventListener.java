package fr.master.philo.monitor;

import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Component;

/** TP4 : consommation Kafka. Le topic est le meme que celui produit par philosopher-service (telemetry.mode=kafka). */
@Component
@ConditionalOnProperty(name = "telemetry.mode", havingValue = "kafka")
public class KafkaEventListener {
    private final EventStore store;
    private final ObjectMapper mapper = new ObjectMapper();
    public KafkaEventListener(EventStore store) { this.store = store; }

    @KafkaListener(topics = "philosopher-events", groupId = "monitor-group")
    public void onMessage(String json) throws Exception { store.add(mapper.readValue(json, Event.class)); }
}
