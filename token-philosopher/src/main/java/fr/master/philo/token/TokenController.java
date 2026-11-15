package fr.master.philo.token;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.LinkedHashMap;
import java.util.Map;

@RestController
public class TokenController {
    public record RequestMsg(int from, long ts) { }
    public record TokenMsg(int fork, long epoch, int from) { }
    public record DoneMsg(int from, long ts) { }

    private final NodeService service;
    public TokenController(NodeService service) { this.service = service; }

    private ResponseEntity<Void> notReady() { return ResponseEntity.status(503).build(); }   // l'emetteur retransmettra

    @PostMapping("/request") public ResponseEntity<Void> request(@RequestBody RequestMsg m) {
        if (service.node() == null) return notReady();
        service.node().onRequest(m.from(), m.ts()); return ResponseEntity.ok().build();
    }
    @PostMapping("/token") public ResponseEntity<Void> token(@RequestBody TokenMsg m) {
        if (service.node() == null) return notReady();
        service.node().onToken(m.fork(), m.epoch(), m.from()); return ResponseEntity.ok().build(); // 200 meme pour un doublon
    }
    @PostMapping("/done") public ResponseEntity<Void> done(@RequestBody DoneMsg m) {
        if (service.node() == null) return notReady();
        service.node().onDone(m.from(), m.ts()); return ResponseEntity.ok().build();
    }
    @GetMapping("/status") public Map<String, Object> status() {
        Node nd = service.node(); Map<String, Object> s = new LinkedHashMap<>();
        if (nd == null) { s.put("configured", false); return s; }
        s.put("id", nd.id()); s.put("state", nd.state()); s.put("meals", nd.meals()); s.put("lamport", nd.clock());
        s.put("pending", nd.pending());
        return s;
    }
}
