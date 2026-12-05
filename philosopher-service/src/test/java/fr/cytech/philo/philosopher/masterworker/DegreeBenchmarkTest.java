package fr.cytech.philo.philosopher.masterworker;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Random;

import org.junit.jupiter.api.Test;

import fr.cytech.philo.philosopher.masterworker.GraphPartitioner.Edge;
import fr.cytech.philo.philosopher.masterworker.GraphPartitioner.GraphData;
import fr.cytech.philo.philosopher.masterworker.GraphPartitioner.GraphMode;

class DegreeBenchmarkTest {

    private static GraphData generateGraph(int nodes, int edgesCount, GraphMode mode, long seed) {
        Random rnd = new Random(seed);
        List<Edge> edges = new ArrayList<>(edgesCount);
        for (int i = 0; i < edgesCount; i++) {
            int u = rnd.nextInt(nodes);
            int v = rnd.nextInt(nodes);
            edges.add(new Edge(u, v));
        }
        return GraphData.of(nodes, edges, mode);
    }

    @Test
    void benchmarkWorkersAndGraphSizes() throws Exception {
        int[][] sizes = {
                {1_000, 5_000},
                {10_000, 50_000},
                {50_000, 250_000}
        };
        int[] workerCounts = {1, 2, 4};

        for (int[] size : sizes) {
            GraphData graph = generateGraph(size[0], size[1], GraphMode.DIRECTED, 42L);
            for (int w : workerCounts) {
                List<String> workers = new ArrayList<>();
                for (int i = 0; i < w; i++) {
                    workers.add("local-worker-" + i);
                }

                var orchestrator = new MasterDegreeOrchestrator(
                        "philo-0",
                        workers,
                        (workerUrl, task) -> DegreeCalculator.computeLocalDegrees(task, workerUrl),
                        Duration.ofSeconds(5),
                        2
                );

                // Warm-up
                orchestrator.runDegreeJob(graph, w);

                long totalNs = 0;
                int runs = 5;
                for (int r = 0; r < runs; r++) {
                    long start = System.nanoTime();
                    orchestrator.runDegreeJob(graph, w);
                    totalNs += System.nanoTime() - start;
                }
                orchestrator.shutdown();

                double avgMs = (totalNs / (double) runs) / 1_000_000.0;
                System.out.printf("Nodes=%d, Edges=%d, Workers=%d -> avg=%.2f ms%n",
                        size[0], size[1], w, avgMs);
            }
        }
    }
}