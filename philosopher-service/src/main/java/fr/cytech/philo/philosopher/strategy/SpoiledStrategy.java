package fr.cytech.philo.philosopher.strategy;

import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

@Component
@ConditionalOnProperty(name = "philosopher.mode", havingValue = "spoiled", matchIfMissing = true)
public class SpoiledStrategy implements EatingStrategy {
    @Override public void acquireForks() { /* aucune ressource partagée */ }
    @Override public void releaseForks() { }
}