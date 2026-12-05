package fr.cytech.philo.philosopher.token;

import fr.cytech.philo.philosopher.PhilosopherProperties;
import fr.cytech.philo.philosopher.token.ProtocolMessages.*;
//import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

@Component
@ConditionalOnProperty(name = "philosopher.mode", havingValue = "token")
public class TokenNode {
    private static final Logger log = LoggerFactory.getLogger(TokenNode.class);

    private final TokenState state;
    private final PhilosopherProperties props;
    private final Map<String, RestClient> peers = new java.util.HashMap<>();

    public TokenNode(TokenState state, PhilosopherProperties props,
                     @Value("${philosopher.peer-host:localhost}") String host,
                     @Value("${philosopher.peer-base-port:8100}") int basePort) {
        this.state = state;
        this.props = props;
        for (int j = 0; j < props.total(); j++) {
            if (j == props.index()) continue;
            peers.put("philo-" + j, RestClient.create("http://" + host + ":" + (basePort + j)));
        }
    }

    // ---------- côté réception : décision sous verrou (dans TokenState), envoi après ----------

    public void handleRequest(RequestMessage m) {
        log.info("{} reçoit REQUEST de {} ts={} forks={}", props.id(), m.requesterId(), m.timestamp(), m.forkIds());
        sendAll(state.onRequest(new ForkRequest(m.requesterId(), m.timestamp(), m.forkIds()), m.clock()));
    }

    public void handleGrant(GrantMessage m) {
        log.info("{} reçoit GRANT fork={} epoch={} de {}", props.id(), m.forkId(), m.epoch(), m.fromId());
        sendAll(state.onGrant(m.forkId(), m.epoch(), m.clock()));
    }

    public void handleDone(DoneMessage m) {
        log.info("{} reçoit DONE de {} ts={}", props.id(), m.philosopherId(), m.requestTimestamp());
        sendAll(state.onDone(m.philosopherId(), m.requestTimestamp(), m.clock()));
    }

    // ---------- côté émission ----------

    public void broadcastRequest(ForkRequest r) {
        RequestMessage m = new RequestMessage(r.requesterId(), r.timestamp(), r.forkIds(), state.clock());
        log.info("{} diffuse REQUEST ts={} forks={}", props.id(), r.timestamp(), r.forkIds());
        peers.forEach((id, http) -> async(() -> post(http, "/protocol/request", m)));
    }

    public void broadcastDone(long servedTs) {
        DoneMessage m = new DoneMessage(props.id(), servedTs, state.clock());
        log.info("{} diffuse DONE ts={}", props.id(), servedTs);
        peers.forEach((id, http) -> async(() -> post(http, "/protocol/done", m)));
    }

    /** Envoie chaque jeton à céder, dans un thread à part, hors de tout verrou. */
    public void sendAll(List<Transfer> transfers) {
        for (Transfer t : transfers) {
            async(() -> sendGrant(t));
        }
    }

    private void sendGrant(Transfer t) {
        RestClient http = peers.get(t.toId());
        GrantMessage m = new GrantMessage(props.id(), t.toId(), t.forkId(), t.reqTs(), t.epoch(), state.clock());
        log.info("{} envoie GRANT fork={} epoch={} à {}", props.id(), t.forkId(), t.epoch(), t.toId());
        post(http, "/protocol/grant", m);          // même epoch à chaque essai
        state.completeTransfer(t);                 // 200 reçu : le jeton est parti
    }

    /** Réessaie jusqu'au succès. (Délais et limites : étape 5.) */
    private void post(RestClient http, String path, Object body) {
        while (true) {
            try {
                http.post().uri(path).contentType(MediaType.APPLICATION_JSON).body(body)
                        .retrieve().toBodilessEntity();
                return;
            } catch (RuntimeException e) {
                log.warn("{} échec POST {} ({}), nouvel essai", props.id(), path, e.toString());
                try { Thread.sleep(props.retryMs()); }
                catch (InterruptedException ie) { Thread.currentThread().interrupt(); return; }
            }
        }
    }

    private void async(Runnable r) {
        Thread.ofVirtual().start(r);
    }
}