package fr.cytech.philo.philosopher.masterworker;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.Set;
import java.util.UUID;

import fr.cytech.philo.philosopher.masterworker.GraphPartitioner.Edge;
import fr.cytech.philo.philosopher.masterworker.GraphPartitioner.SubGraphPartition;

public final class ReachabilityJob {

    private ReachabilityJob() {}

    public record ReachabilityTask(
            String jobId,
            int step,
            int attempt,
            int targetNode,
            Set<Integer> frontier,
            Set<Integer> alreadyVisited,
            SubGraphPartition partition
    ) {}

    public record ReachabilityTaskResult(
            String jobId,
            int step,
            int attempt,
            String workerId,
            boolean targetReached,
            Set<Integer> discoveredNeighbors
    ) {}

    public record ReachabilityReport(
            String jobId,
            int source,
            int target,
            boolean reachable,
            int stepsExecuted,
            List<Integer> pathWitnessIfDirect
    ) {}

    /** Exécuté côté Worker : explore les arcs sortants des sommets possédés présents dans `frontier`. */
    public static ReachabilityTaskResult computeStep(ReachabilityTask task, String workerId) {
        SubGraphPartition part = task.partition();
        Set<Integer> ownedNodes = new HashSet<>(part.assignedNodes());

        // Construit la liste d'adjacence sortante uniquement pour les sommets possédés par ce Worker
        Map<Integer, List<Integer>> outAdj = new HashMap<>();
        for (Edge e : part.incidentEdges()) {
            if (ownedNodes.contains(e.source())) {
                outAdj.computeIfAbsent(e.source(), k -> new ArrayList<>()).add(e.target());
            }
        }

        Set<Integer> discovered = new LinkedHashSet<>();
        boolean reached = false;

        for (int u : task.frontier()) {
            if (!ownedNodes.contains(u)) {
                continue;
            }
            List<Integer> neighbors = outAdj.getOrDefault(u, List.of());
            for (int v : neighbors) {
                if (v == task.targetNode()) {
                    reached = true;
                }
                if (!task.alreadyVisited().contains(v)) {
                    discovered.add(v);
                }
            }
        }

        return new ReachabilityTaskResult(
                task.jobId(),
                task.step(),
                task.attempt(),
                workerId,
                reached,
                discovered
        );
    }

    @FunctionalInterface
    public interface StepTaskSender {
        ReachabilityTaskResult send(String workerUrl, ReachabilityTask task) throws Exception;
    }

    /** Orchestré côté Master : exécute le BFS par fronts en parallèle sur les Workers. */
    public static ReachabilityReport runReachability(
            int nodeCount,
            List<Edge> edges,
            int source,
            int target,
            List<String> workerUrls,
            StepTaskSender sender
    ) throws Exception {
        Objects.requireNonNull(workerUrls);
        Objects.requireNonNull(sender);
        if (source < 0 || source >= nodeCount || target < 0 || target >= nodeCount) {
            throw new IllegalArgumentException("source ou target hors bornes [0, " + (nodeCount - 1) + "]");
        }

        String jobId = "reach-" + UUID.randomUUID();
        if (source == target) {
            return new ReachabilityReport(jobId, source, target, true, 0, List.of(source));
        }

        List<SubGraphPartition> partitions = GraphPartitioner.partitionByNodes(
                GraphPartitioner.GraphData.of(nodeCount, edges, GraphPartitioner.GraphMode.DIRECTED),
                workerUrls.size()
        );

        Set<Integer> visited = new HashSet<>();
        visited.add(source);

        Set<Integer> frontier = new LinkedHashSet<>();
        frontier.add(source);

        int step = 0;
        while (!frontier.isEmpty()) {
            step++;
            Set<Integer> nextFrontier = new LinkedHashSet<>();
            boolean targetReached = false;

            for (int i = 0; i < partitions.size(); i++) {
                String workerUrl = workerUrls.get(i % workerUrls.size());
                ReachabilityTask task = new ReachabilityTask(
                        jobId,
                        step,
                        1,
                        target,
                        Set.copyOf(frontier),
                        Set.copyOf(visited),
                        partitions.get(i)
                );
                ReachabilityTaskResult res = sender.send(workerUrl, task);
                if (res.targetReached()) {
                    targetReached = true;
                }
                for (int v : res.discoveredNeighbors()) {
                    if (!visited.contains(v)) {
                        nextFrontier.add(v);
                    }
                }
            }

            if (targetReached) {
                return new ReachabilityReport(jobId, source, target, true, step, List.of());
            }

            visited.addAll(nextFrontier);
            frontier = nextFrontier;
        }

        return new ReachabilityReport(jobId, source, target, false, step, List.of());
    }
}