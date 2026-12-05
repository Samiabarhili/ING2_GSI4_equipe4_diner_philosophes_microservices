package fr.cytech.philo.philosopher;

import org.springframework.boot.context.properties.ConfigurationProperties;

@ConfigurationProperties("philosopher")
public record PhilosopherProperties(
        String id, String mode,
        int index, int total, String supervisorUrl, long retryMs,
        long thinkMin, long thinkMax,
        long eatMin, long eatMax) {}