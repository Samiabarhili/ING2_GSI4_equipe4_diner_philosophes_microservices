package fr.cytech.philo.philosopher.strategy;

import fr.cytech.philo.philosopher.PhilosopherProperties;
import java.util.ArrayList;
import java.util.List;
import java.util.TreeSet;
import java.util.concurrent.TimeUnit;
import org.apache.curator.framework.CuratorFramework;
import org.apache.curator.framework.CuratorFrameworkFactory;
import org.apache.curator.framework.recipes.locks.InterProcessMutex;
import org.apache.curator.retry.ExponentialBackoffRetry;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.DisposableBean;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.stereotype.Component;

/**
 * Étape 3.4 : exclusion mutuelle par verrous distribués ZooKeeper (Curator).
 * Même règle d'attribution que le 3.3 : fourchettes {i, (i+2) mod n}.
 * Prise dans l'ordre croissant des indices : pas d'attente circulaire, donc pas d'interblocage.
 */
@Component
@ConditionalOnProperty(name = "philosopher.mode", havingValue = "zookeeper")
public class ZooKeeperStrategy implements EatingStrategy, DisposableBean {
    private static final Logger log = LoggerFactory.getLogger(ZooKeeperStrategy.class);
    private static final String ROOT = "/philosophers/locks/fork-";

    private final PhilosopherProperties props;
    private final CuratorFramework client;
    private final List<Integer> forks = new ArrayList<>();
    private final List<InterProcessMutex> mutexes = new ArrayList<>();

    public ZooKeeperStrategy(PhilosopherProperties props,
                             @Value("${philosopher.zookeeper-url:localhost:2181}") String url) {
        this.props = props;
        int i = props.index();
        int n = props.total();
        // TreeSet = ordre croissant garanti, doublons éliminés
        forks.addAll(new TreeSet<>(List.of(i, (i + 2) % n)));
        this.client = CuratorFrameworkFactory.newClient(url, new ExponentialBackoffRetry(200, 5));
        this.client.start();
        for (int f : forks) mutexes.add(new InterProcessMutex(client, ROOT + f));
    }

    @Override
    public void acquireForks() throws InterruptedException {
        long t0 = System.nanoTime();
        int taken = 0;
        try {
            for (InterProcessMutex m : mutexes) {
                m.acquire();
                taken++;
            }
        } catch (InterruptedException e) {
            releaseFirst(taken);
            throw e;
        } catch (Exception e) {
            releaseFirst(taken);
            throw new IllegalStateException(props.id() + " : échec verrou ZooKeeper", e);
        }
        log.info("{} ZK_WAIT {} ms forks={}", props.id(),
                TimeUnit.NANOSECONDS.toMillis(System.nanoTime() - t0), forks);
    }

    @Override
    public void releaseForks() {
        releaseFirst(mutexes.size());
    }

    /** Libère les `count` premiers verrous, dans l'ordre inverse de la prise. */
    private void releaseFirst(int count) {
        for (int k = count - 1; k >= 0; k--) {
            try {
                mutexes.get(k).release();
            } catch (Exception e) {
                log.warn("{} : échec libération fork {} ({})", props.id(), forks.get(k), e.toString());
            }
        }
    }

    @Override
    public void destroy() {
        client.close();
    }
}