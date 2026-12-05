package fr.cytech.philo.monitor;

import fr.cytech.philo.common.PhilosopherEvent;
import java.util.List;
import java.util.Map;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.*;
import reactor.core.publisher.Flux;

@RestController
@RequestMapping("/api")
public class DashboardController {
    private final MonitorEventService svc;

    public DashboardController(MonitorEventService svc) { this.svc = svc; }

    @GetMapping("/state")
    public Map<String, State> state() { return svc.snapshot(); }

    @GetMapping("/history/{id}")
    public List<PhilosopherEvent> history(@PathVariable String id) { return svc.history(id); }

    @GetMapping(value = "/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public Flux<PhilosopherEvent> stream() { return svc.stream(); }
}