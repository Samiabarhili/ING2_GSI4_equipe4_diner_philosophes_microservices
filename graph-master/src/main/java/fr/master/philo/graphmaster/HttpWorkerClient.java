package fr.master.philo.graphmaster;

import fr.master.philo.graph.*;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.HttpClientErrorException;
import org.springframework.web.client.RestTemplate;

public class HttpWorkerClient implements WorkerClient {
    private final String base;
    private final RestTemplate rest;

    public HttpWorkerClient(String base, int timeoutMs) {
        this.base = base;
        SimpleClientHttpRequestFactory f = new SimpleClientHttpRequestFactory();
        f.setConnectTimeout(timeoutMs); f.setReadTimeout(timeoutMs);
        this.rest = new RestTemplate(f);
    }
    @Override public Messages.DegreeResult degrees(Messages.DegreeTask t) { return rest.postForObject(base + "/degrees", t, Messages.DegreeResult.class); }
    @Override public void load(Messages.LoadMsg m) { rest.postForLocation(base + "/load", m); }
    @Override public int[] expand(Messages.ExpandMsg m) {
        try { return rest.postForObject(base + "/expand", m, int[].class); }
        catch (HttpClientErrorException.Conflict c) { throw new MissingPartitionException(m.partition() + ""); }
    }
}
