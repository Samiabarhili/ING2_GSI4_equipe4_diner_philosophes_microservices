package fr.master.philo.supervisor;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.web.bind.annotation.*;
import java.util.Map;

@RestController
public class SupervisorController {
    private final ForkTable table;

    public SupervisorController(@Value("${supervisor.n:5}") int n,
                                @Value("${supervisor.locking:false}") boolean locking,
                                @Value("${supervisor.race-window-ms:2}") long window) {
        this.table = new ForkTable(n, locking, window);
    }

    @PostMapping("/forks/{f}/take")    public boolean take(@PathVariable int f, @RequestParam int philo) { return table.takeOne(f, philo); }
    @PostMapping("/forks/{f}/release") public boolean release(@PathVariable int f, @RequestParam int philo) { return table.release(f, philo); }
    @PostMapping("/eat/request")       public boolean eat(@RequestParam int philo) { return table.tryTakeBoth(philo); }
    @PostMapping("/eat/release")       public void eatDone(@RequestParam int philo) { table.releaseBoth(philo); }

    @GetMapping("/state")
    public Map<String, Object> state() {
        return Map.of("owners", table.snapshot(), "locking", table.locking(), "grants", table.grants(),
                      "doubleAttributions", table.overwrites(), "deadlocked", table.deadlocked());
    }
}
