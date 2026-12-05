package fr.cytech.philo.philosopher.token;

import java.util.Set;

/** Demande diffusée. Identifiée de façon unique par (requesterId, timestamp). */
public record ForkRequest(String requesterId, long timestamp, Set<Integer> forkIds) {
    public ForkRequest {
        forkIds = Set.copyOf(forkIds);
    }
}