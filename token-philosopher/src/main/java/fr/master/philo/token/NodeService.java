package fr.master.philo.token;

import jakarta.annotation.PreDestroy;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestTemplate;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.Executors;
import java.util.concurrent.ScheduledExecutorService;

/**
 * Cree le Node a partir de la configuration. Deux modes de decouverte des pairs :
 *  - token.peers = "http://h0:8200,http://h1:8200,..." (compose)
 *  - token.peer-template = "http://token-philosopher-%d.token-philosopher:8200" + token.n (Kubernetes StatefulSet)
 * token.id < 0 => ordinal deduit du HOSTNAME (token-philosopher-3 -> 3).
 * Dans les tests, on lance avec server.port=0 puis on appelle configure(peers) quand tous les ports sont connus.
 */
@Service
public class NodeService {
    private final ScheduledExecutorService sched = Executors.newScheduledThreadPool(6);
    private final int configuredId, n;
    private final String peers, peerTemplate;
    private final long eatMs, thinkMin, thinkMax, retryMs;
    private final int maxMeals;
    private final boolean autostart;
    private volatile Node node;
    private volatile HttpTransport transport;
    private volatile Node.Listener listener;

    public NodeService(@Value("${token.id:-1}") int id, @Value("${token.n:5}") int n,
                       @Value("${token.peers:}") String peers, @Value("${token.peer-template:}") String peerTemplate,
                       @Value("${token.eat-ms:200}") long eatMs, @Value("${token.think-min-ms:100}") long thinkMin,
                       @Value("${token.think-max-ms:500}") long thinkMax, @Value("${token.retry-ms:200}") long retryMs,
                       @Value("${token.max-meals:0}") int maxMeals, @Value("${token.autostart:true}") boolean autostart) {
        this.configuredId = id; this.n = n; this.peers = peers; this.peerTemplate = peerTemplate;
        this.eatMs = eatMs; this.thinkMin = thinkMin; this.thinkMax = thinkMax; this.retryMs = retryMs;
        this.maxMeals = maxMeals; this.autostart = autostart;
    }

    int resolveId() {
        if (configuredId >= 0) return configuredId;
        String host = System.getenv().getOrDefault("HOSTNAME", "x-0");
        return Integer.parseInt(host.substring(host.lastIndexOf('-') + 1));
    }

    @EventListener(ApplicationReadyEvent.class)
    public void onReady() {
        List<String> urls = new ArrayList<>();
        if (!peers.isBlank()) urls.addAll(Arrays.asList(peers.split(",")));
        else if (!peerTemplate.isBlank()) for (int i = 0; i < n; i++) urls.add(String.format(peerTemplate, i));
        if (urls.size() == n && autostart) { configure(urls); start(); }
    }

    public void setListener(Node.Listener l) { this.listener = l; }

    public synchronized void configure(List<String> urls) {
        SimpleClientHttpRequestFactory f = new SimpleClientHttpRequestFactory();
        f.setConnectTimeout(1000); f.setReadTimeout(2000);
        transport = new HttpTransport(urls, new RestTemplate(f), sched, retryMs);
        node = new Node(resolveId(), urls.size(), transport, sched, eatMs, thinkMin, thinkMax, maxMeals, listener);
    }
    public void start() { node.start(); }
    public Node node() { return node; }
    public HttpTransport transport() { return transport; }

    @PreDestroy public void close() { if (node != null) node.stop(); sched.shutdownNow(); }
}
