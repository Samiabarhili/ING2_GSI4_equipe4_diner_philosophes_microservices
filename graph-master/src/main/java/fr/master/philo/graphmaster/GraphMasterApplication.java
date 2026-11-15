package fr.master.philo.graphmaster;

import fr.master.philo.graph.GraphGen;
import fr.master.philo.graph.WorkerClient;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.context.annotation.Bean;
import org.springframework.web.bind.annotation.*;

import java.util.Arrays;
import java.util.List;
import java.util.Map;

@SpringBootApplication
@RestController
public class GraphMasterApplication {
    public static void main(String[] args) { SpringApplication.run(GraphMasterApplication.class, args); }

    @Bean
    public static GraphMaster master(@Value("${graph.workers:http://localhost:8301}") String workers,
                                     @Value("${graph.timeout-ms:2000}") int timeout) {
        List<WorkerClient> ws = Arrays.stream(workers.split(",")).<WorkerClient>map(u -> new HttpWorkerClient(u.trim(), timeout)).toList();
        return new GraphMaster(ws, timeout);
    }

    private final GraphMaster master;
    public GraphMasterApplication(GraphMaster master) { this.master = master; }

    @GetMapping("/degrees")
    public Map<String, Object> degrees(@RequestParam(defaultValue = "1000") int nodes, @RequestParam(defaultValue = "5000") int edges,
                                       @RequestParam(defaultValue = "4") int partitions, @RequestParam(defaultValue = "1") long seed) throws Exception {
        int[][] g = GraphGen.random(nodes, edges, seed);
        var out = master.degrees(g, partitions);
        boolean ok = out.degrees().equals(GraphGen.sequentialDegrees(g));
        return Map.of("matchesSequential", ok, "retries", out.retries(), "millis", out.millis(), "nodesWithDegree", out.degrees().size());
    }

    @GetMapping("/reach")
    public Map<String, Object> reach(@RequestParam(defaultValue = "1000") int nodes, @RequestParam(defaultValue = "3000") int edges,
                                     @RequestParam(defaultValue = "4") int partitions, @RequestParam(defaultValue = "1") long seed,
                                     @RequestParam(defaultValue = "0") int s, @RequestParam(defaultValue = "1") int t) throws Exception {
        int[][] g = GraphGen.random(nodes, edges, seed);
        var out = master.reach(g, partitions, s, t, "g-" + nodes + "-" + edges + "-" + seed);
        return Map.of("reachable", out.reachable(), "matchesSequential", out.reachable() == GraphGen.sequentialReach(g, s, t),
                      "levels", out.levels(), "retries", out.retries(), "millis", out.millis());
    }
}