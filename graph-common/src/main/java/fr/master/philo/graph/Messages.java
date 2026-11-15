package fr.master.philo.graph;

import java.util.Map;

/** DTO echanges Master <-> Worker (JSON). */
public final class Messages {
    private Messages() { }
    /** Tache de calcul de degres pour une partition : edges = aretes incidentes a au moins un noeud possede par la partition. */
    public record DegreeTask(String taskId, int partition, int parts, int[][] edges) { }
    public record DegreeResult(String taskId, Map<Integer, Integer> degrees) { }
    /** Adjacence sortante des noeuds possedes par la partition (pour l'accessibilite). */
    public record LoadMsg(String graphId, int partition, Map<Integer, int[]> adjacency) { }
    public record ExpandMsg(String graphId, int partition, int[] nodes) { }
}
