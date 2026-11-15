package fr.master.philo.zk;

import org.apache.curator.framework.CuratorFramework;
import org.apache.curator.framework.recipes.locks.InterProcessMutex;

import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Philosophe avec verrous distribues ZooKeeper (TP2 bis) : un InterProcessMutex par fourchette, chemin /forks/{i}.
 * Prevention de l'interblocage par ORDRE TOTAL des ressources : on prend toujours min(i, i+1 mod n) d'abord (casse l'attente circulaire).
 * Les verrous sont des noeuds ephemeres sequentiels : si le client meurt, la session expire et le verrou est libere.
 */
public class ZkPhilosopher implements Runnable {
    public interface Listener { void onEatStart(int id, int a, int b); void onEatEnd(int id, int a, int b); }

    private final CuratorFramework client;
    private final int id, n, meals;
    private final long eatMs, thinkMs;
    private final Listener listener;
    private final AtomicInteger eaten = new AtomicInteger();
    private volatile String state = "THINKING";

    public ZkPhilosopher(CuratorFramework client, int id, int n, int meals, long thinkMs, long eatMs, Listener listener) {
        this.client = client; this.id = id; this.n = n; this.meals = meals; this.thinkMs = thinkMs; this.eatMs = eatMs; this.listener = listener;
    }

    public static String path(int fork) { return "/forks/" + fork; }
    public int eaten() { return eaten.get(); }
    public String state() { return state; }
    public int id() { return id; }

    @Override public void run() {
        int a = id, b = (id + 1) % n;
        int first = Math.min(a, b), second = Math.max(a, b);            // ordre global croissant
        InterProcessMutex m1 = new InterProcessMutex(client, path(first));
        InterProcessMutex m2 = new InterProcessMutex(client, path(second));
        try {
            while (meals <= 0 || eaten.get() < meals) {
                state = "THINKING"; Thread.sleep(thinkMs);
                state = "HUNGRY";
                m1.acquire(); 
                try {
                    m2.acquire();
                    try {
                        state = "EATING";
                        if (listener != null) listener.onEatStart(id, a, b);
                        Thread.sleep(eatMs);
                        if (listener != null) listener.onEatEnd(id, a, b);
                        eaten.incrementAndGet();
                    } finally { m2.release(); }
                } finally { m1.release(); }
            }
            state = "DONE";
        } catch (InterruptedException e) { Thread.currentThread().interrupt(); }
        catch (Exception e) { state = "ERROR: " + e.getMessage(); }
    }
}
