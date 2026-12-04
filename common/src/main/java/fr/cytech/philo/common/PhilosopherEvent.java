package fr.cytech.philo.common;

import java.time.Instant;

public record PhilosopherEvent(
        String philosopherId,
        EventType type,
        long clock,      // horloge logique locale
        Instant at) {}   // temps physique, informatif seulement