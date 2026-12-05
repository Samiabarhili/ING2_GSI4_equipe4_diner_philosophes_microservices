package fr.cytech.philo.monitor;

import fr.cytech.philo.common.PhilosopherEvent;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.kafka.annotation.KafkaListener;
import org.springframework.stereotype.Service;
import reactor.core.publisher.Flux;
import reactor.core.publisher.Sinks;

@Service
public class MonitorEventService {
    private static final Logger log = LoggerFactory.getLogger(MonitorEventService.class);

    private final Map<String, State> states = new ConcurrentHashMap<>();
    private final Map<String, Long> lastClock = new ConcurrentHashMap<>();
    private final Map<String, List<PhilosopherEvent>> history = new ConcurrentHashMap<>();
    // directBestEffort : pas de rejeu d'anciens événements aux nouveaux abonnés
    private final Sinks.Many<PhilosopherEvent> sink = Sinks.many().multicast().directBestEffort();

    @KafkaListener(topics = "philosopher-events", groupId = "monitor")
    public void onEvent(PhilosopherEvent e) {
        long last = lastClock.getOrDefault(e.philosopherId(), 0L);
        if (e.clock() <= last) {
            log.debug("Doublon ignoré {} clock={}", e.philosopherId(), e.clock());
            return;
        }
        if (e.clock() > last + 1) {
            log.warn("Trou détecté pour {} : {} -> {}", e.philosopherId(), last, e.clock());
        }
        lastClock.put(e.philosopherId(), e.clock());
        states.put(e.philosopherId(), switch (e.type()) {
            case HUNGRY -> State.HUNGRY;
            case EATING -> State.EATING;
            case DONE   -> State.THINKING;
        });
        history.computeIfAbsent(e.philosopherId(), k -> new CopyOnWriteArrayList<>()).add(e);
        sink.tryEmitNext(e);
    }

    public Map<String, State> snapshot() { return Map.copyOf(states); }
    public List<PhilosopherEvent> history(String id) { return history.getOrDefault(id, List.of()); }
    public Flux<PhilosopherEvent> stream() { return sink.asFlux(); }
}