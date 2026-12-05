package fr.cytech.philo.supervisor;

import java.util.Map;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/locked")
public class LockedPairForkController {
    private final LockedPairForkManager forks;

    public LockedPairForkController(LockedPairForkManager forks) { this.forks = forks; }

    @PostMapping("/take")
    public ResponseEntity<Void> take(@RequestParam int first, @RequestParam int second,
                                     @RequestParam String philosopher) {
        return forks.takeBoth(first, second, philosopher)
                ? ResponseEntity.ok().build()
                : ResponseEntity.status(409).build();
    }

    @PostMapping("/release")
    public ResponseEntity<Void> release(@RequestParam int first, @RequestParam int second,
                                        @RequestParam String philosopher) {
        forks.releaseBoth(first, second, philosopher);
        return ResponseEntity.ok().build();
    }

    @GetMapping("/forks")
    public Map<String, Object> state() {
        return Map.of("owners", forks.snapshot(), "violations", forks.violations());
    }
}