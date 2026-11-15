package fr.master.philo.philosopher;

/** Horloge logique de Lamport (TP1) : tick() pour un evenement local, update(r) a la reception d'un message. */
public class LamportClock {
    private long time;
    public synchronized long tick() { return ++time; }
    public synchronized long update(long received) { time = Math.max(time, received) + 1; return time; }
    public synchronized long get() { return time; }
}
