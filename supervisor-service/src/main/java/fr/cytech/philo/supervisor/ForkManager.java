package fr.cytech.philo.supervisor;

import java.util.Map;

public interface ForkManager {
    boolean isAvailable(int fork);
    boolean take(int fork, String philosopher);
    void release(int fork, String philosopher);
    Map<Integer, String> snapshot();
}