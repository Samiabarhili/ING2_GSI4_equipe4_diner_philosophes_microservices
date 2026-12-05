package fr.cytech.philo.philosopher.masterworker;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import fr.cytech.philo.philosopher.masterworker.GraphPartitioner.DegreeTask;
import fr.cytech.philo.philosopher.masterworker.GraphPartitioner.DegreeTaskResult;

@RestController
@RequestMapping("/mw")
public class WorkerController {

    private final String workerId;

    public WorkerController(@Value("${philosopher.id:worker-unknown}") String workerId) {
        this.workerId = workerId;
    }

    @PostMapping("/task/degree")
    public ResponseEntity<DegreeTaskResult> executeDegreeTask(@RequestBody DegreeTask task) {
        DegreeTaskResult result = DegreeCalculator.computeLocalDegrees(task, workerId);
        return ResponseEntity.ok(result);
    }
}