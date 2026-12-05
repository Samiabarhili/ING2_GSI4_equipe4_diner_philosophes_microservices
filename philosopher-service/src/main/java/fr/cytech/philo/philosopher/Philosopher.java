package fr.cytech.philo.philosopher;

import fr.cytech.philo.common.EventType;
import fr.cytech.philo.philosopher.strategy.EatingStrategy;
import jakarta.annotation.PreDestroy;
import java.util.concurrent.ThreadLocalRandom;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;

@Component
public class Philosopher {
    private static final Logger log = LoggerFactory.getLogger(Philosopher.class);

    private final EventPublisher events;
    private final EatingStrategy strategy;
    private final PhilosopherProperties props;
    private volatile boolean running = true;

    public Philosopher(EventPublisher events, EatingStrategy strategy, PhilosopherProperties props) {
        this.events = events;
        this.strategy = strategy;
        this.props = props;
    }

    @EventListener(ApplicationReadyEvent.class)
    public void start() {
        log.info("Démarrage du philosophe {} (think={}..{}ms, eat={}..{}ms)",
                props.id(), props.thinkMin(), props.thinkMax(), props.eatMin(), props.eatMax());
        Thread.ofVirtual().name("philo-" + props.id()).start(this::loop);
    }

    @PreDestroy
    void stop() {
        running = false;
    }

    private void loop() {
        try {
            while (running) {
                log.debug("{} pense...", props.id());
                sleepRandom(props.thinkMin(), props.thinkMax());   // PENSER

                events.emit(EventType.HUNGRY);                     // AVOIR FAIM
                strategy.acquireForks();

                events.emit(EventType.EATING);                     // MANGER
                sleepRandom(props.eatMin(), props.eatMax());
                
                events.emit(EventType.DONE); 
                strategy.releaseForks();
                      // retour à la pensée
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            log.info("Arrêt du philosophe {}", props.id());
        } catch (Exception e) {
            log.error("Erreur inattendue dans la boucle de {}", props.id(), e);
        }
    }

    private void sleepRandom(long min, long max) throws InterruptedException {
        long safeMin = Math.max(0L, min);
        long safeMax = Math.max(safeMin, max);
        Thread.sleep(ThreadLocalRandom.current().nextLong(safeMin, safeMax + 1));
    }
}
