package fr.master.philo.graphmaster;

import fr.master.philo.graph.*;
import fr.master.philo.graph.Messages.*;

import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Master : partitionne, distribue, collecte, relance. Aucun etat partage avec les Workers.
 * Tolerance aux pannes : timeout par appel + reattribution a un autre Worker (rotation) ; resultats indexes par taskId,
 * premier resultat gagnant => un resultat tardif/duplique est ignore sans effet sur la correction.
 */
public class GraphMaster {
    public record DegreesOutcome(Map<Integer, Integer> degrees, int retries, long millis) { }
    public record ReachOutcome(boolean reachable, int levels, int retries, long millis) { }

    private final List<WorkerClient> workers;
    private final long timeoutMs;
    private final ExecutorService pool = Executors.newCachedThreadPool();
    private final AtomicInteger retries = new AtomicInteger();

    public GraphMaster(List<WorkerClient> workers, long timeoutMs) { this.workers = workers; this.timeoutMs = timeoutMs; }
    public void close() { pool.shutdownNow(); }

    private <T> T callWithTimeout(java.util.function.Supplier<T> call) throws Exception {
        return CompletableFuture.supplyAsync(call, pool).orTimeout(timeoutMs, TimeUnit.MILLISECONDS).get();
    }

    // ------------------------------------------------------------------ degres
    public DegreesOutcome degrees(int[][] edges, int parts) throws Exception {
        long t0 = System.nanoTime(); retries.set(0);
        List<List<int[]>> perPart = new ArrayList<>();
        for (int p = 0; p < parts; p++) perPart.add(new ArrayList<>());
        for (int[] e : edges) {
            int a = Partitioner.owner(e[0], parts), b = Partitioner.owner(e[1], parts);
            perPart.get(a).add(e);
            if (b != a) perPart.get(b).add(e);      // arete inter-partitions : copiee aux deux, comptee une fois par proprietaire
        }
        ConcurrentMap<String, Map<Integer, Integer>> results = new ConcurrentHashMap<>();
        List<Future<?>> fs = new ArrayList<>();
        for (int p = 0; p < parts; p++) {
            final DegreeTask task = new DegreeTask("deg-" + p, p, parts, perPart.get(p).toArray(new int[0][]));
            fs.add(pool.submit(() -> { runDegreeTask(task, results); return null; }));
        }
        for (Future<?> f : fs) f.get();
        Map<Integer, Integer> merged = new HashMap<>();
        results.values().forEach(merged::putAll);            // noeuds possedes disjoints : pas de conflit
        return new DegreesOutcome(merged, retries.get(), (System.nanoTime() - t0) / 1_000_000);
    }

    private void runDegreeTask(DegreeTask task, ConcurrentMap<String, Map<Integer, Integer>> results) throws Exception {
        Exception last = null;
        for (int attempt = 0; attempt < workers.size() * 2; attempt++) {
            WorkerClient w = workers.get((task.partition() + attempt) % workers.size());
            try {
                DegreeResult r = callWithTimeout(() -> w.degrees(task));
                results.putIfAbsent(r.taskId(), r.degrees());        // premier gagnant
                return;
            } catch (Exception e) { last = e; retries.incrementAndGet(); }
        }
        throw new IllegalStateException("tache " + task.taskId() + " impossible apres reattributions", last);
    }

    // ------------------------------------------------------------------ accessibilite (BFS parallele par niveaux)
    public ReachOutcome reach(int[][] edges, int parts, int s, int t, String graphId) throws Exception {
        long t0 = System.nanoTime(); retries.set(0);
        List<Map<Integer, List<Integer>>> adj = new ArrayList<>();
        for (int p = 0; p < parts; p++) adj.add(new HashMap<>());
        for (int[] e : edges) adj.get(Partitioner.owner(e[0], parts)).computeIfAbsent(e[0], k -> new ArrayList<>()).add(e[1]);
        Set<Integer> visited = new HashSet<>(List.of(s));
        Set<Integer> frontier = new HashSet<>(List.of(s));
        int levels = 0;
        while (!frontier.isEmpty()) {
            if (frontier.contains(t)) return new ReachOutcome(true, levels, retries.get(), ms(t0));
            Map<Integer, List<Integer>> byOwner = new HashMap<>();
            for (int u : frontier) byOwner.computeIfAbsent(Partitioner.owner(u, parts), k -> new ArrayList<>()).add(u);
            List<Future<int[]>> fs = new ArrayList<>();
            for (var en : byOwner.entrySet()) {
                final int p = en.getKey(); final int[] nodes = en.getValue().stream().mapToInt(Integer::intValue).toArray();
                fs.add(pool.submit(() -> expandWithRetry(graphId, p, nodes, adj.get(p))));
            }
            Set<Integer> next = new HashSet<>();
            for (Future<int[]> f : fs) for (int v : f.get()) if (visited.add(v)) next.add(v);
            frontier = next; levels++;
        }
        return new ReachOutcome(false, levels, retries.get(), ms(t0));
    }

    private int[] expandWithRetry(String graphId, int p, int[] nodes, Map<Integer, List<Integer>> partAdj) throws Exception {
        Exception last = null;
        for (int attempt = 0; attempt < workers.size() * 2; attempt++) {
            WorkerClient w = workers.get((p + attempt) % workers.size());
            ExpandMsg msg = new ExpandMsg(graphId, p, nodes);
            try {
                try { return callWithTimeout(() -> w.expand(msg)); }
                catch (ExecutionException ee) {
                    if (!(rootCause(ee) instanceof MissingPartitionException)) throw ee;
                    Map<Integer, int[]> m = new HashMap<>();
                    partAdj.forEach((k, v) -> m.put(k, v.stream().mapToInt(Integer::intValue).toArray()));
                    callWithTimeout(() -> { w.load(new LoadMsg(graphId, p, m)); return null; });   // le Master detient la partition : rechargeable ailleurs
                    return callWithTimeout(() -> w.expand(msg));
                }
            } catch (Exception e) { last = e; retries.incrementAndGet(); }
        }
        throw new IllegalStateException("expansion impossible pour la partition " + p, last);
    }

    private static Throwable rootCause(Throwable t) { while (t.getCause() != null) t = t.getCause(); return t; }
    private static long ms(long t0) { return (System.nanoTime() - t0) / 1_000_000; }
}
