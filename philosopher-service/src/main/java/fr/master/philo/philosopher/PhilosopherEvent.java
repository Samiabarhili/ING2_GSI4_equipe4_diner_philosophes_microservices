package fr.master.philo.philosopher;

/** Evenement de telemetrie : type in {HUNGRY, EATING, DONE}; lamport = horloge LOCALE au philosophe. */
public record PhilosopherEvent(int philosopherId, String type, long lamport, long wallMillis) { }
