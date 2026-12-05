package fr.cytech.philo.philosopher.token;

import java.util.Set;

public final class ProtocolMessages {
    private ProtocolMessages() {}

    public record RequestMessage(String requesterId, long timestamp, Set<Integer> forkIds, long clock) {}
    public record GrantMessage(String fromId, String toId, int forkId, long reqTs, long epoch, long clock) {}
    public record DoneMessage(String philosopherId, long requestTimestamp, long clock) {}
}