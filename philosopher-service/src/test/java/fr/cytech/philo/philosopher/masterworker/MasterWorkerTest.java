package fr.cytech.philo.philosopher.masterworker;

import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;
import org.junit.jupiter.api.Test;

import fr.cytech.philo.philosopher.masterworker.DegreeCalculator.AggregatedDegreeReport;
import fr.cytech.philo.philosopher.masterworker.GraphPartitioner.Edge;
import fr.cytech.philo.philosopher.masterworker.GraphPartitioner.GraphData;
import fr.cytech.philo.philosopher.masterworker.GraphPartitioner.GraphMode;
import fr.cytech.philo.philosopher.masterworker.ReachabilityJob.ReachabilityReport;

class MasterWorkerTest {

    @Test
    void degreesUndirected_noDoubleCountingAcrossPartitions() throws Exception {
        // Graphe non orienté : 0-1, 1-2, 2-3, 0-3 (cycle de 4 sommets)
        GraphData graph = GraphData.of(
                4,
                List.of(new Edge(0, 1), new Edge(1, 2), new Edge(2, 3), new Edge(0, 3)),
                GraphMode.UNDIRECTED
        );

        var orchestrator = new MasterDegreeOrchestrator(
                "philo-0",
                List.of("w1", "w2"),
                (worker, task) -> DegreeCalculator.computeLocalDegrees(task, worker),
                Duration.ofSeconds(2),
                2
        );

        try {
            AggregatedDegreeReport report = orchestrator.runDegreeJob(graph, 2);
            assertEquals(Map.of(0, 2, 1, 2, 2, 2, 3, 2), report.outOrUndirectedDegree());
        } finally {
            orchestrator.shutdown();
        }
    }

    @Test
    void degreesDirected_inAndOutDegrees() throws Exception {
        // 0 -> 1, 0 -> 2, 1 -> 2, 2 -> 3
        GraphData graph = GraphData.of(
                4,
                List.of(new Edge(0, 1), new Edge(0, 2), new Edge(1, 2), new Edge(2, 3)),
                GraphMode.DIRECTED
        );

        var orchestrator = new MasterDegreeOrchestrator(
                "philo-0",
                List.of("w1", "w2"),
                (worker, task) -> DegreeCalculator.computeLocalDegrees(task, worker),
                Duration.ofSeconds(2),
                2
        );

        try {
            AggregatedDegreeReport report = orchestrator.runDegreeJob(graph, 2);
            assertEquals(Map.of(0, 2, 1, 1, 2, 1, 3, 0), report.outOrUndirectedDegree());
            assertEquals(Map.of(0, 0, 1, 1, 2, 2, 3, 1), report.inDegree());
        } finally {
            orchestrator.shutdown();
        }
    }

    @Test
    void slowWorker_retriedAndLateResponseIgnored() throws Exception {
        GraphData graph = GraphData.of(
                4,
                List.of(new Edge(0, 1), new Edge(1, 2), new Edge(2, 3)),
                GraphMode.UNDIRECTED
        );

        AtomicInteger calls = new AtomicInteger(0);
        var orchestrator = new MasterDegreeOrchestrator(
                "philo-0",
                List.of("w1", "w2"),
                (worker, task) -> {
                    int c = calls.incrementAndGet();
                    if (c == 1) {
                        // Simule une réponse très lente sur la première tentative
                        Thread.sleep(600);
                    }
                    return DegreeCalculator.computeLocalDegrees(task, worker);
                },
                Duration.ofMillis(150),
                4
        );

        try {
            AggregatedDegreeReport report = orchestrator.runDegreeJob(graph, 2);
            assertTrue(calls.get() >= 2, "Une réassignation doit avoir eu lieu après timeout");
            assertEquals(Map.of(0, 1, 1, 2, 2, 2, 3, 1), report.outOrUndirectedDegree());
        } finally {
            orchestrator.shutdown();
        }
    }

    @Test
    void reachability_findsPathAndDetectsUnreachable() throws Exception {
        // 0 -> 1 -> 2 -> 3 ; le sommet 4 est isolé
        List<Edge> edges = List.of(new Edge(0, 1), new Edge(1, 2), new Edge(2, 3));
        List<String> workers = List.of("w1", "w2");

        ReachabilityReport reachable = ReachabilityJob.runReachability(
                5, edges, 0, 3, workers,
                (w, task) -> ReachabilityJob.computeStep(task, w)
        );
        assertTrue(reachable.reachable());
        assertEquals(3, reachable.stepsExecuted());

        ReachabilityReport unreachable = ReachabilityJob.runReachability(
                5, edges, 0, 4, workers,
                (w, task) -> ReachabilityJob.computeStep(task, w)
        );
        assertFalse(unreachable.reachable());
    }
}