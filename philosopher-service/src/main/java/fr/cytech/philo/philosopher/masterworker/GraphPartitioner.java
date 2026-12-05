package fr.cytech.philo.philosopher.masterworker;

import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;

public final class GraphPartitioner {

    private GraphPartitioner() {}

    public enum GraphMode {
        UNDIRECTED,
        DIRECTED
    }

    public record Edge(int source, int target) {}

    public record GraphData(
            int nodeCount,
            List<Edge> edges,
            GraphMode mode
    ) {
        public static GraphData of(int nodeCount, List<Edge> edges, GraphMode mode) {
            return new GraphData(nodeCount, List.copyOf(edges), mode);
        }
    }

    /** Données transmises à un Worker : ses sommets assignés + les arêtes qui touchent au moins un de ces sommets. */
    public record SubGraphPartition(
            int partitionId,
            List<Integer> assignedNodes,
            List<Edge> incidentEdges,
            GraphMode mode
    ) {}

    /** Tâche envoyée du Master vers un Worker. */
    public record DegreeTask(
            String jobId,
            int taskId,
            int attempt,
            String masterId,
            SubGraphPartition partition
    ) {}

    /** Résultat partiel renvoyé par le Worker au Master. */
    public record DegreeTaskResult(
            String jobId,
            int taskId,
            int attempt,
            String workerId,
            Map<Integer, Integer> outOrUndirectedDegree,
            Map<Integer, Integer> inDegree
    ) {}

    /**
     * Découpe les sommets [0 .. nodeCount-1] en `numPartitions` blocs contigus
     * et associe à chaque partition toutes les arêtes touchant au moins un sommet du bloc.
     */
    public static List<SubGraphPartition> partitionByNodes(GraphData graph, int numPartitions) {
        if (numPartitions <= 0) {
            throw new IllegalArgumentException("numPartitions doit être >= 1");
        }
        int n = graph.nodeCount();
        int effectiveParts = Math.min(numPartitions, Math.max(1, n));

        Map<Integer, Integer> ownerOfNode = new HashMap<>();
        List<List<Integer>> buckets = new ArrayList<>(effectiveParts);
        for (int p = 0; p < effectiveParts; p++) {
            buckets.add(new ArrayList<>());
        }

        for (int node = 0; node < n; node++) {
            int p = (node * effectiveParts) / n;
            buckets.get(p).add(node);
            ownerOfNode.put(node, p);
        }

        List<List<Edge>> edgeBuckets = new ArrayList<>(effectiveParts);
        for (int p = 0; p < effectiveParts; p++) {
            edgeBuckets.add(new ArrayList<>());
        }

        for (Edge e : graph.edges()) {
            Set<Integer> targetPartitions = new HashSet<>();
            Integer pSrc = ownerOfNode.get(e.source());
            Integer pDst = ownerOfNode.get(e.target());
            if (pSrc != null) targetPartitions.add(pSrc);
            if (pDst != null) targetPartitions.add(pDst);
            for (int p : targetPartitions) {
                edgeBuckets.get(p).add(e);
            }
        }

        List<SubGraphPartition> result = new ArrayList<>(effectiveParts);
        for (int p = 0; p < effectiveParts; p++) {
            result.add(new SubGraphPartition(
                    p,
                    List.copyOf(buckets.get(p)),
                    List.copyOf(edgeBuckets.get(p)),
                    graph.mode()
            ));
        }
        return result;
    }

    /** Utilitaire pour construire rapidement un petit graphe de test. */
    public static Map<Integer, Integer> emptyDegreeMap(List<Integer> nodes) {
        Map<Integer, Integer> map = new LinkedHashMap<>();
        for (int node : nodes) {
            map.put(node, 0);
        }
        return map;
    }
}