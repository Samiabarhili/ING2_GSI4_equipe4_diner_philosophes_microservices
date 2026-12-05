package fr.cytech.philo.philosopher.masterworker;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Objects;
import java.util.UUID;
import java.util.concurrent.Callable;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.Future;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicInteger;

import fr.cytech.philo.philosopher.masterworker.GraphPartitioner.DegreeTask;
import fr.cytech.philo.philosopher.masterworker.GraphPartitioner.DegreeTaskResult;
import fr.cytech.philo.philosopher.masterworker.GraphPartitioner.GraphData;
import fr.cytech.philo.philosopher.masterworker.GraphPartitioner.SubGraphPartition;

public class MasterDegreeOrchestrator {

    @FunctionalInterface
    public interface WorkerTaskSender {
        DegreeTaskResult send(String workerUrl, DegreeTask task) throws Exception;
    }

    private enum TaskStatus {
        IN_FLIGHT,
        COMPLETED
    }

    private static final class TaskTracker {
        final int taskId;
        final SubGraphPartition partition;
        int activeAttempt;
        TaskStatus status;
        DegreeTaskResult acceptedResult;

        TaskTracker(int taskId, SubGraphPartition partition) {
            this.taskId = taskId;
            this.partition = partition;
            this.activeAttempt = 1;
            this.status = TaskStatus.IN_FLIGHT;
        }
    }

    private final String masterId;
    private final List<String> workerUrls;
    private final WorkerTaskSender sender;
    private final Duration taskTimeout;
    private final int maxAttemptsPerTask;
    private final ExecutorService executor;

    public MasterDegreeOrchestrator(
            String masterId,
            List<String> workerUrls,
            WorkerTaskSender sender,
            Duration taskTimeout,
            int maxAttemptsPerTask
    ) {
        if (workerUrls == null || workerUrls.isEmpty()) {
            throw new IllegalArgumentException("Au moins un Worker est requis");
        }
        this.masterId = Objects.requireNonNull(masterId);
        this.workerUrls = List.copyOf(workerUrls);
        this.sender = Objects.requireNonNull(sender);
        this.taskTimeout = Objects.requireNonNull(taskTimeout);
        this.maxAttemptsPerTask = Math.max(1, maxAttemptsPerTask);
        this.executor = Executors.newVirtualThreadPerTaskExecutor();
    }

    public DegreeCalculator.AggregatedDegreeReport runDegreeJob(GraphData graph, int numPartitions)
            throws InterruptedException {
        String jobId = "job-" + UUID.randomUUID();
        List<SubGraphPartition> partitions = GraphPartitioner.partitionByNodes(graph, numPartitions);

        Map<Integer, TaskTracker> trackers = new ConcurrentHashMap<>();
        AtomicInteger rrCursor = new AtomicInteger(0);

        List<Future<Void>> futures = new ArrayList<>(partitions.size());
        for (int taskId = 0; taskId < partitions.size(); taskId++) {
            TaskTracker tracker = new TaskTracker(taskId, partitions.get(taskId));
            trackers.put(taskId, tracker);
            futures.add(executor.submit(dispatchWithRetry(jobId, tracker, rrCursor)));
        }

        for (Future<Void> f : futures) {
            try {
                f.get();
            } catch (ExecutionException e) {
                Throwable cause = e.getCause();
                if (cause instanceof RuntimeException re) {
                    throw re;
                }
                throw new IllegalStateException("Échec définitif d'une tâche du job " + jobId, cause);
            }
        }

        List<DegreeTaskResult> validResults = new ArrayList<>(trackers.size());
        for (int taskId = 0; taskId < partitions.size(); taskId++) {
            validResults.add(trackers.get(taskId).acceptedResult);
        }

        return DegreeCalculator.aggregate(jobId, graph.nodeCount(), graph.mode(), validResults);
    }

    private Callable<Void> dispatchWithRetry(String jobId, TaskTracker tracker, AtomicInteger rrCursor) {
        return () -> {
            while (true) {
                int attempt;
                String targetWorker;
                synchronized (tracker) {
                    if (tracker.status == TaskStatus.COMPLETED) {
                        return null;
                    }
                    if (tracker.activeAttempt > maxAttemptsPerTask) {
                        throw new IllegalStateException(
                                "Tâche " + tracker.taskId + " abandonnée après " + maxAttemptsPerTask + " tentatives");
                    }
                    attempt = tracker.activeAttempt;
                    int idx = Math.floorMod(rrCursor.getAndIncrement(), workerUrls.size());
                    targetWorker = workerUrls.get(idx);
                }

                DegreeTask task = new DegreeTask(jobId, tracker.taskId, attempt, masterId, tracker.partition);
                Future<DegreeTaskResult> callFuture = executor.submit(() -> sender.send(targetWorker, task));

                try {
                    DegreeTaskResult res = callFuture.get(taskTimeout.toMillis(), TimeUnit.MILLISECONDS);
                    if (res != null && acceptIfValid(tracker, res)) {
                        return null;
                    }
                } catch (TimeoutException | InterruptedException | ExecutionException ex) {
                    callFuture.cancel(true);
                    synchronized (tracker) {
                        if (tracker.status != TaskStatus.COMPLETED && tracker.activeAttempt == attempt) {
                            tracker.activeAttempt = attempt + 1;
                        }
                    }
                }
            }
        };
    }

    private boolean acceptIfValid(TaskTracker tracker, DegreeTaskResult res) {
        synchronized (tracker) {
            if (tracker.status == TaskStatus.COMPLETED) {
                return true;
            }
            if (res.jobId() == null || res.jobId().isBlank() || res.taskId() != tracker.taskId) {
                return false;
            }
            if (res.attempt() != tracker.activeAttempt) {
                return false;
            }
            tracker.acceptedResult = res;
            tracker.status = TaskStatus.COMPLETED;
            return true;
        }
    }

    public void shutdown() {
        executor.shutdownNow();
    }
}