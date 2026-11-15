package fr.master.philo.graph;

import java.util.*;
import java.util.concurrent.ConcurrentHashMap;

/** Calcul pur cote Worker (sans Spring) : testable directement. */
public class WorkerLogic {
    private final Map<String, Map<Integer, int[]>> stores = new ConcurrentHashMap<>();

    /**
     * Degre = nombre d'extremites d'aretes en un noeud (une boucle compte 2). Un Worker ne compte QUE les extremites qu'il possede :
     * une arete inter-partitions (u,v) est envoyee aux deux partitions, mais chacune n'incremente que son propre noeud
     * => aucun double comptage, et le resultat d'une tache est independant du Worker qui l'execute (idempotent).
     */
    public Messages.DegreeResult degrees(Messages.DegreeTask t) {
        Map<Integer, Integer> deg = new HashMap<>();
        for (int[] e : t.edges()) {
            if (Partitioner.owner(e[0], t.parts()) == t.partition()) deg.merge(e[0], 1, Integer::sum);
            if (Partitioner.owner(e[1], t.parts()) == t.partition()) deg.merge(e[1], 1, Integer::sum);
        }
        return new Messages.DegreeResult(t.taskId(), deg);
    }

    public void load(Messages.LoadMsg m) { stores.put(m.graphId() + ":" + m.partition(), new HashMap<>(m.adjacency())); }

    public int[] expand(Messages.ExpandMsg m) {
        Map<Integer, int[]> adj = stores.get(m.graphId() + ":" + m.partition());
        if (adj == null) throw new MissingPartitionException(m.graphId() + ":" + m.partition());
        Set<Integer> out = new HashSet<>();
        for (int u : m.nodes()) { int[] nb = adj.get(u); if (nb != null) for (int v : nb) out.add(v); }
        return out.stream().mapToInt(Integer::intValue).toArray();
    }
}
