package fr.cytech.philo.philosopher.masterworker;

import java.util.Collections;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

import fr.cytech.philo.philosopher.masterworker.GraphPartitioner.DegreeTask;
import fr.cytech.philo.philosopher.masterworker.GraphPartitioner.DegreeTaskResult;
import fr.cytech.philo.philosopher.masterworker.GraphPartitioner.Edge;
import fr.cytech.philo.philosopher.masterworker.GraphPartitioner.GraphMode;
import fr.cytech.philo.philosopher.masterworker.GraphPartitioner.SubGraphPartition;

public final class DegreeCalculator {

    private DegreeCalculator() {}

    /** Calcule les degrés uniquement pour les sommets assignés à la partition (évite tout double comptage). */
    public static DegreeTaskResult computeLocalDegrees(DegreeTask task, String workerId) {
        SubGraphPartition part = task.partition();
        Set<Integer> ownedNodes = new HashSet<>(part.assignedNodes());

        Map<Integer, Integer> primaryDeg = new LinkedHashMap<>();
        Map<Integer, Integer> inDeg = new LinkedHashMap<>();
        for (int node : part.assignedNodes()) {
            primaryDeg.put(node, 0);
            if (part.mode() == GraphMode.DIRECTED) {
                inDeg.put(node, 0);
            }
        }

        for (Edge e : part.incidentEdges()) {
            if (part.mode() == GraphMode.UNDIRECTED) {
                if (ownedNodes.contains(e.source())) {
                    primaryDeg.merge(e.source(), 1, Integer::sum);
                }
                if (ownedNodes.contains(e.target())) {
                    primaryDeg.merge(e.target(), 1, Integer::sum);
                }
            } else { // DIRECTED : arc source -> target
                if (ownedNodes.contains(e.source())) {
                    primaryDeg.merge(e.source(), 1, Integer::sum); // out-degree
                }
                if (ownedNodes.contains(e.target())) {
                    inDeg.merge(e.target(), 1, Integer::sum);      // in-degree
                }
            }
        }

        return new DegreeTaskResult(
                task.jobId(),
                task.taskId(),
                task.attempt(),
                workerId,
                primaryDeg,
                part.mode() == GraphMode.DIRECTED ? inDeg : Collections.emptyMap()
        );
    }

    public record AggregatedDegreeReport(
            String jobId,
            GraphMode mode,
            Map<Integer, Integer> outOrUndirectedDegree,
            Map<Integer, Integer> inDegree
    ) {}

    /** Rassemble les résultats partiels des Workers dans l'ordre des sommets [0 .. nodeCount-1]. */
    public static AggregatedDegreeReport aggregate(
            String jobId,
            int nodeCount,
            GraphMode mode,
            Iterable<DegreeTaskResult> results
    ) {
        Map<Integer, Integer> finalPrimary = new LinkedHashMap<>();
        Map<Integer, Integer> finalIn = new LinkedHashMap<>();
        for (int node = 0; node < nodeCount; node++) {
            finalPrimary.put(node, 0);
            if (mode == GraphMode.DIRECTED) {
                finalIn.put(node, 0);
            }
        }

        for (DegreeTaskResult res : results) {
            if (!res.jobId().equals(jobId)) {
                continue;
            }
            res.outOrUndirectedDegree().forEach((node, deg) -> {
                if (node >= 0 && node < nodeCount) {
                    finalPrimary.put(node, deg);
                }
            });
            if (mode == GraphMode.DIRECTED && res.inDegree() != null) {
                res.inDegree().forEach((node, deg) -> {
                    if (node >= 0 && node < nodeCount) {
                        finalIn.put(node, deg);
                    }
                });
            }
        }

        return new AggregatedDegreeReport(
                jobId,
                mode,
                finalPrimary,
                mode == GraphMode.DIRECTED ? finalIn : Collections.emptyMap()
        );
    }
}