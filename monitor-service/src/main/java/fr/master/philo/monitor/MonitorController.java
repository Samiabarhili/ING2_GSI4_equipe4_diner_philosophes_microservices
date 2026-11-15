package fr.master.philo.monitor;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;
import java.util.List;
import java.util.Map;

@RestController
public class MonitorController {
    private final EventStore store;
    public MonitorController(EventStore store) { this.store = store; }

    @PostMapping("/events") public ResponseEntity<Void> receive(@RequestBody Event e) { store.add(e); return ResponseEntity.accepted().build(); }
    @GetMapping("/arrival")  public List<Event> arrival()  { return store.arrival(); }
    @GetMapping("/timeline") public List<Event> timeline() { return store.timeline(); }
    @GetMapping("/dashboard") public Map<Integer, Map<String, Object>> dashboard() { return store.dashboard(); }
    @DeleteMapping("/events") public void reset() { store.clear(); }
}
