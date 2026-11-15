package fr.master.philo.zk;

import org.apache.curator.framework.CuratorFramework;
import org.apache.curator.framework.CuratorFrameworkFactory;
import org.apache.curator.retry.ExponentialBackoffRetry;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.CommandLineRunner;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Bean;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

@SpringBootApplication
@RestController
public class ZkPhilosopherApplication {
    public static void main(String[] args) { SpringApplication.run(ZkPhilosopherApplication.class, args); }

    private ZkPhilosopher philosopher;

    @Bean(destroyMethod = "close")
    CuratorFramework curator(@Value("${zk.connect:localhost:2181}") String connect) {
        CuratorFramework c = CuratorFrameworkFactory.newClient(connect, new ExponentialBackoffRetry(500, 5));
        c.start(); return c;
    }

    @Bean CommandLineRunner run(CuratorFramework c, @Value("${philosopher.id:0}") int id, @Value("${philosopher.n:5}") int n) {
        return args -> { philosopher = new ZkPhilosopher(c, id, n, 0, 300, 300, null); Thread t = new Thread(philosopher, "zk-philo-" + id); t.setDaemon(true); t.start(); };
    }

    @GetMapping("/status") public Map<String, Object> status() {
        return philosopher == null ? Map.of("started", false) : Map.of("id", philosopher.id(), "state", philosopher.state(), "meals", philosopher.eaten());
    }
}
