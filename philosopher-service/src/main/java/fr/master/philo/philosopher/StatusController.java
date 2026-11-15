package fr.master.philo.philosopher;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;
import java.util.Map;

@RestController
public class StatusController {
    private final PhilosopherRunner runner;
    public StatusController(PhilosopherRunner runner) { this.runner = runner; }
    @GetMapping("/status")
    public Map<String, Object> status() {
        return Map.of("id", runner.id(), "mode", runner.mode(), "state", runner.state(), "meals", runner.meals());
    }
}
