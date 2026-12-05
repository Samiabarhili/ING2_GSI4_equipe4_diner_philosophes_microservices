package fr.cytech.philo.philosopher.strategy;

public interface EatingStrategy {
    /** Bloque jusqu'à ce que le philosophe ait le droit de manger. */
    void acquireForks() throws InterruptedException;
    void releaseForks();
}