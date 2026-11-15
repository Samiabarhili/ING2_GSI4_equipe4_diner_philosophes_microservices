package fr.master.philo.graphworker;

import fr.master.philo.graph.*;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@SpringBootApplication
@RestController
public class GraphWorkerApplication {
    public static void main(String[] args) { SpringApplication.run(GraphWorkerApplication.class, args); }

    private final WorkerLogic logic = new WorkerLogic();
    private volatile long delayMs;       // injection de lenteur (tests de resilience)
    private volatile boolean failing;    // injection de panne (HTTP 500)

    public GraphWorkerApplication(@Value("${worker.delay-ms:0}") long delayMs) { this.delayMs = delayMs; }

    private void chaos() throws InterruptedException {
        if (failing) throw new IllegalStateException("panne simulee");
        if (delayMs > 0) Thread.sleep(delayMs);
    }

    @PostMapping("/degrees") public Messages.DegreeResult degrees(@RequestBody Messages.DegreeTask t) throws Exception { chaos(); return logic.degrees(t); }
    @PostMapping("/load")    public void load(@RequestBody Messages.LoadMsg m) throws Exception { chaos(); logic.load(m); }
    @PostMapping("/expand")  public ResponseEntity<int[]> expand(@RequestBody Messages.ExpandMsg m) throws Exception {
        chaos();
        try { return ResponseEntity.ok(logic.expand(m)); }
        catch (MissingPartitionException e) { return ResponseEntity.status(409).build(); }
    }
    @PostMapping("/admin/delay") public void delay(@RequestParam long ms) { this.delayMs = ms; }
    @PostMapping("/admin/fail")  public void fail(@RequestParam boolean on) { this.failing = on; }
}
