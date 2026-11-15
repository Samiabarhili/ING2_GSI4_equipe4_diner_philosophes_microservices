package fr.master.philo.philosopher;

import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestTemplate;

import java.util.Random;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Boucle d'un philosophe : PENSER -> AVOIR FAIM -> MANGER -> PENSER (ScheduledExecutorService, pas de thread bloque).
 * philosopher.mode :
 *   SPOILED = TP1 philosophes gates (aucune ressource partagee)
 *   NAIVE   = TP1/TP2 superviseur naif : une fourchette a la fois (=> interblocage possible)
 *   ATOMIC  = TP2 superviseur avec verrou : les deux fourchettes en une requete
 */
@Component
public class PhilosopherRunner {
    private static final Logger log = LoggerFactory.getLogger(PhilosopherRunner.class);
    public enum Mode { SPOILED, NAIVE, ATOMIC }

    private final EventPublisher publisher;
    private final LamportClock clock = new LamportClock();
    private final ScheduledExecutorService scheduler = Executors.newSingleThreadScheduledExecutor();
    private final RestTemplate rest = new RestTemplate();
    private final Random rnd = new Random();
    private final AtomicInteger meals = new AtomicInteger();
    private volatile String state = "THINKING";

    private final int id, n;
    private final Mode mode;
    private final String supervisorUrl;
    private final long thinkMin, thinkMax, eatMin, eatMax, interForkDelay;

    public PhilosopherRunner(EventPublisher publisher,
                             @Value("${philosopher.id:0}") int id,
                             @Value("${philosopher.n:5}") int n,
                             @Value("${philosopher.mode:SPOILED}") Mode mode,
                             @Value("${supervisor.url:http://localhost:8110}") String supervisorUrl,
                             @Value("${philosopher.think-min-ms:200}") long thinkMin,
                             @Value("${philosopher.think-max-ms:800}") long thinkMax,
                             @Value("${philosopher.eat-min-ms:100}") long eatMin,
                             @Value("${philosopher.eat-max-ms:400}") long eatMax,
                             @Value("${philosopher.inter-fork-delay-ms:100}") long interForkDelay) {
        this.publisher = publisher; this.id = id; this.n = n; this.mode = mode; this.supervisorUrl = supervisorUrl;
        this.thinkMin = thinkMin; this.thinkMax = thinkMax; this.eatMin = eatMin; this.eatMax = eatMax;
        this.interForkDelay = interForkDelay;
    }

    @EventListener(ApplicationReadyEvent.class)
    public void start() { think(); }

    public int meals() { return meals.get(); }
    public String state() { return state; }
    public int id() { return id; }
    public Mode mode() { return mode; }

    private long between(long a, long b) { return a + (long) (rnd.nextDouble() * Math.max(1, b - a)); }
    private void emit(String type) { publisher.publish(new PhilosopherEvent(id, type, clock.tick(), System.currentTimeMillis())); }

    private void think() { state = "THINKING"; scheduler.schedule(this::hungry, between(thinkMin, thinkMax), TimeUnit.MILLISECONDS); }

    private void hungry() {
        state = "HUNGRY"; emit("HUNGRY");
        switch (mode) {
            case SPOILED -> eat();
            case NAIVE -> takeFirst();
            case ATOMIC -> takeBoth();
        }
    }

    // ---- NAIVE : fourchette gauche (id) puis droite (id+1), sans aucune verification globale ----
    private void takeFirst() {
        if (post("/forks/" + id + "/take?philo=" + id)) scheduler.schedule(this::takeSecond, interForkDelay, TimeUnit.MILLISECONDS);
        else scheduler.schedule(this::takeFirst, 20, TimeUnit.MILLISECONDS);
    }
    private void takeSecond() {
        if (post("/forks/" + ((id + 1) % n) + "/take?philo=" + id)) eat();
        else scheduler.schedule(this::takeSecond, 20, TimeUnit.MILLISECONDS); // garde la 1re fourchette : hold-and-wait
    }

    // ---- ATOMIC : reservation atomique des deux fourchettes adjacentes ----
    private void takeBoth() {
        if (post("/eat/request?philo=" + id)) eat();
        else scheduler.schedule(this::takeBoth, 20 + rnd.nextInt(30), TimeUnit.MILLISECONDS);
    }

    private void eat() {
        state = "EATING"; emit("EATING");
        scheduler.schedule(this::done, between(eatMin, eatMax), TimeUnit.MILLISECONDS);
    }

    private void done() {
        switch (mode) {
            case NAIVE -> { post("/forks/" + id + "/release?philo=" + id); post("/forks/" + ((id + 1) % n) + "/release?philo=" + id); }
            case ATOMIC -> post("/eat/release?philo=" + id);
            default -> { }
        }
        meals.incrementAndGet(); emit("DONE"); think();
    }

    private boolean post(String path) {
        try { return Boolean.TRUE.equals(rest.postForObject(supervisorUrl + path, null, Boolean.class)); }
        catch (Exception e) { log.warn("superviseur injoignable: {}", e.getMessage()); return false; }
    }

    @PreDestroy void stop() { scheduler.shutdownNow(); }
}
