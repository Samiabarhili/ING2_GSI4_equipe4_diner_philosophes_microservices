package fr.cytech.philo.philosopher;

import static org.junit.jupiter.api.Assertions.*;

import fr.cytech.philo.philosopher.strategy.ZooKeeperStrategy;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import org.apache.curator.test.TestingServer;
import org.junit.jupiter.api.Test;

class ZooKeeperStrategyTest {

    @Test
    void uneFourchetteNEstJamaisTenueParDeuxPhilosophes() throws Exception {
        int n = 5;
        int rounds = 30;
        try (TestingServer zk = new TestingServer()) {
            AtomicInteger[] holders = new AtomicInteger[n];
            for (int i = 0; i < n; i++) holders[i] = new AtomicInteger();
            AtomicInteger violations = new AtomicInteger();

            ExecutorService pool = Executors.newFixedThreadPool(n);
            List<ZooKeeperStrategy> strategies = new ArrayList<>();
            List<Future<?>> futures = new ArrayList<>();

            for (int i = 0; i < n; i++) {
                var props = new PhilosopherProperties("philo-" + i, "zookeeper", i, n,
                        "http://unused", 200, 0, 0, 0, 0);
                var s = new ZooKeeperStrategy(props, zk.getConnectString());
                strategies.add(s);
                int me = i;
                futures.add(pool.submit(() -> {
                    int[] mine = {me, (me + 2) % n};
                    for (int r = 0; r < rounds; r++) {
                        s.acquireForks();
                        for (int f : mine) if (holders[f].incrementAndGet() > 1) violations.incrementAndGet();
                        Thread.sleep(5);
                        for (int f : mine) holders[f].decrementAndGet();
                        s.releaseForks();
                    }
                    return null;
                }));
            }

            for (Future<?> f : futures) f.get(60, TimeUnit.SECONDS); // échoue si interblocage
            assertEquals(0, violations.get(), "une fourchette a été tenue par deux philosophes");

            pool.shutdown();
            strategies.forEach(ZooKeeperStrategy::destroy);
        }
    }
}