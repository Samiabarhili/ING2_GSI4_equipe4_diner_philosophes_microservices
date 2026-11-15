package fr.master.philo.graph;

import java.util.*;

public final class GraphGen {
    private GraphGen() { }
    /** Graphe oriente pseudo-aleatoire reproductible (arcs u->v). */
    public static int[][] random(int nodes, int edges, long seed) {
        Random r = new Random(seed); int[][] e = new int[edges][2];
        for (int i = 0; i < edges; i++) { e[i][0] = r.nextInt(nodes); e[i][1] = r.nextInt(nodes); }
        return e;
    }
    public static Map<Integer, Integer> sequentialDegrees(int[][] edges) {
        Map<Integer, Integer> d = new HashMap<>();
        for (int[] e : edges) { d.merge(e[0], 1, Integer::sum); d.merge(e[1], 1, Integer::sum); }
        return d;
    }
    public static boolean sequentialReach(int[][] edges, int s, int t) {
        Map<Integer, List<Integer>> adj = new HashMap<>();
        for (int[] e : edges) adj.computeIfAbsent(e[0], k -> new ArrayList<>()).add(e[1]);
        Deque<Integer> q = new ArrayDeque<>(List.of(s)); Set<Integer> seen = new HashSet<>(List.of(s));
        while (!q.isEmpty()) { int u = q.poll(); if (u == t) return true;
            for (int v : adj.getOrDefault(u, List.of())) if (seen.add(v)) q.add(v); }
        return false;
    }
}
