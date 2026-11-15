package fr.master.philo.zk;

import org.apache.curator.framework.CuratorFramework;
import org.apache.curator.framework.CuratorFrameworkFactory;
import org.apache.curator.retry.RetryOneTime;
import org.apache.curator.test.TestingServer;
import org.junit.jupiter.api.Test;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.concurrent.atomic.AtomicInteger;

import static org.awaitility.Awaitility.await;
import static org.junit.jupiter.api.Assertions.*;

/** Serveur ZooKeeper embarque (curator-test) sur port libre : pas de collision de port. */
class ZkPhilosopherTest {
    @Test void noForkSharedAndNoStarvation() throws Exception {
        int n = 5, meals = 4;
        AtomicInteger[] users = new AtomicInteger[n]; for (int i = 0; i < n; i++) users[i] = new AtomicInteger();
        AtomicInteger violations = new AtomicInteger();
        ZkPhilosopher.Listener l = new ZkPhilosopher.Listener() {
            public void onEatStart(int id, int a, int b) { if (users[a].incrementAndGet() > 1) violations.incrementAndGet(); if (users[b].incrementAndGet() > 1) violations.incrementAndGet(); }
            public void onEatEnd(int id, int a, int b) { users[a].decrementAndGet(); users[b].decrementAndGet(); }
        };
        List<CuratorFramework> clients = new ArrayList<>(); List<Thread> threads = new ArrayList<>(); List<ZkPhilosopher> ps = new ArrayList<>();
        try (TestingServer zk = new TestingServer(true)) {          // port aleatoire
            for (int i = 0; i < n; i++) {
                CuratorFramework c = CuratorFrameworkFactory.newClient(zk.getConnectString(), new RetryOneTime(200)); c.start(); clients.add(c);
                ZkPhilosopher p = new ZkPhilosopher(c, i, n, meals, 5, 20, l); ps.add(p);
                Thread t = new Thread(p); threads.add(t); t.start();
            }
            await().atMost(Duration.ofSeconds(60)).untilAsserted(() -> ps.forEach(p -> assertTrue(p.eaten() >= meals)));
            assertEquals(0, violations.get());
        } finally {
            threads.forEach(Thread::interrupt); clients.forEach(CuratorFramework::close);
        }
    }
}
