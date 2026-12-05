package fr.cytech.philo.philosopher.token;

import fr.cytech.philo.philosopher.token.ProtocolMessages.*;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

@RestController
@RequestMapping("/protocol")
@ConditionalOnProperty(name = "philosopher.mode", havingValue = "token")
public class ProtocolController {
    private final TokenNode node;

    public ProtocolController(TokenNode node) { this.node = node; }

    @PostMapping("/request")
    public ResponseEntity<Void> request(@RequestBody RequestMessage m) {
        node.handleRequest(m);
        return ResponseEntity.ok().build();
    }

    @PostMapping("/grant")
    public ResponseEntity<Void> grant(@RequestBody GrantMessage m) {
        node.handleGrant(m);
        return ResponseEntity.ok().build();
    }

    @PostMapping("/done")
    public ResponseEntity<Void> done(@RequestBody DoneMessage m) {
        node.handleDone(m);
        return ResponseEntity.ok().build();
    }
}