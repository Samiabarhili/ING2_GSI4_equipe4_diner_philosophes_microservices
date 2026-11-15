package fr.master.philo.token;

public class LamportClock {
    private long time;
    public synchronized long tick() { return ++time; }
    public synchronized long update(long received) { time = Math.max(time, received) + 1; return time; }
    public synchronized long get() { return time; }
}
