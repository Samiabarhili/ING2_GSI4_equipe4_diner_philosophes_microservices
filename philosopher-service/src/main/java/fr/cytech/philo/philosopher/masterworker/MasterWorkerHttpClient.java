package fr.cytech.philo.philosopher.masterworker;

import java.time.Duration;

import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

import fr.cytech.philo.philosopher.masterworker.GraphPartitioner.DegreeTask;
import fr.cytech.philo.philosopher.masterworker.GraphPartitioner.DegreeTaskResult;

public class MasterWorkerHttpClient {

    private final RestClient restClient;

    public MasterWorkerHttpClient(Duration connectTimeout, Duration readTimeout) {
        var factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout((int) connectTimeout.toMillis());
        factory.setReadTimeout((int) readTimeout.toMillis());
        this.restClient = RestClient.builder()
                .requestFactory(factory)
                .build();
    }

    public DegreeTaskResult sendDegreeTask(String workerBaseUrl, DegreeTask task) {
        String normalizedBase = workerBaseUrl.endsWith("/")
                ? workerBaseUrl.substring(0, workerBaseUrl.length() - 1)
                : workerBaseUrl;

        DegreeTaskResult result = restClient.post()
                .uri(normalizedBase + "/mw/task/degree")
                .contentType(MediaType.APPLICATION_JSON)
                .body(task)
                .retrieve()
                .body(DegreeTaskResult.class);

        if (result == null) {
            throw new IllegalStateException("Réponse vide du Worker pour taskId=" + task.taskId());
        }
        return result;
    }
}