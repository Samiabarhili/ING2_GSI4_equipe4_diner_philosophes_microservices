package fr.cytech.philo.supervisor;

import java.util.Map;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
public class ForkController {
    private final ForkManager forks;

    public ForkController(ForkManager forks) { this.forks = forks; }

    @GetMapping("/fork/{i}/available")
    public boolean available(@PathVariable int i) { return forks.isAvailable(i); }

    @PostMapping("/fork/{i}/take")
    public ResponseEntity<Void> take(@PathVariable int i, @RequestParam String philosopher) {
        return forks.take(i, philosopher)
                ? ResponseEntity.ok().build()
                : ResponseEntity.status(409).build();
    }

    @PostMapping("/fork/{i}/release")
    public ResponseEntity<Void> release(@PathVariable int i, @RequestParam String philosopher) {
        forks.release(i, philosopher);
        return ResponseEntity.ok().build();
    }

    @GetMapping("/forks")
    public Map<Integer, String> state() { return forks.snapshot(); }
}