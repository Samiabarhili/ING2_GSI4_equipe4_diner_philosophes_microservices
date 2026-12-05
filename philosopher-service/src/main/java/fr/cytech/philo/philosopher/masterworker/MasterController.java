package fr.cytech.philo.philosopher.masterworker;

import java.time.Duration;
import java.util.List;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.client.RestClient;

import fr.cytech.philo.philosopher.masterworker.DegreeCalculator.AggregatedDegreeReport;
import fr.cytech.philo.philosopher.masterworker.GraphPartitioner.Edge;
import fr.cytech.philo.philosopher.masterworker.GraphPartitioner.GraphData;
import fr.cytech.philo.philosopher.masterworker.ReachabilityJob.ReachabilityReport;
import fr.cytech.philo.philosopher.masterworker.ReachabilityJob.ReachabilityTask;
import fr.cytech.philo.philosopher.masterworker.ReachabilityJob.ReachabilityTaskResult;

@RestController
@RequestMapping("/mw")
public class MasterController {

    private final String masterId;
    private final List<String> workerUrls;
    private final MasterWorkerHttpClient httpClient;
    private final RestClient restClient;

    public MasterController(
            @Value("${philosopher.id:philo-0}") String masterId,
            @Value("${philosopher.mw.workers:}") List<String> workerUrls
    ) {
        this.masterId = masterId;
        this.workerUrls = workerUrls == null ? List.of() : workerUrls;
        this.httpClient = new MasterWorkerHttpClient(Duration.ofSeconds(1), Duration.ofSeconds(3));
        this.restClient = RestClient.create();
    }

    @PostMapping("/jobs/degree")
    public ResponseEntity<AggregatedDegreeReport> runDegree(
            @RequestBody GraphData graph,
            @RequestParam(defaultValue = "2") int partitions
    ) throws InterruptedException {
        var orchestrator = new MasterDegreeOrchestrator(
                masterId,
                workerUrls,
                httpClient::sendDegreeTask,
                Duration.ofSeconds(3),
                3
        );
        try {
            return ResponseEntity.ok(orchestrator.runDegreeJob(graph, partitions));
        } finally {
            orchestrator.shutdown();
        }
    }

    @PostMapping("/task/reachability")
    public ResponseEntity<ReachabilityTaskResult> executeReachabilityStep(@RequestBody ReachabilityTask task) {
        return ResponseEntity.ok(ReachabilityJob.computeStep(task, masterId));
    }

    @PostMapping("/jobs/reachability")
    public ResponseEntity<ReachabilityReport> runReachability(
            @RequestBody GraphData graph,
            @RequestParam int source,
            @RequestParam int target
    ) throws Exception {
        ReachabilityReport report = ReachabilityJob.runReachability(
                graph.nodeCount(),
                graph.edges(),
                source,
                target,
                workerUrls,
                (workerUrl, task) -> {
                    String base = workerUrl.endsWith("/")
                            ? workerUrl.substring(0, workerUrl.length() - 1)
                            : workerUrl;
                    return restClient.post()
                            .uri(base + "/mw/task/reachability")
                            .contentType(MediaType.APPLICATION_JSON)
                            .body(task)
                            .retrieve()
                            .body(ReachabilityTaskResult.class);
                }
        );
        return ResponseEntity.ok(report);
    }

    public record EdgeRequest(int nodeCount, List<Edge> edges, int source, int target) {}
}